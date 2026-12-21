package com.kuronami.compasstomap.event;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.kuronami.compasstomap.CompassToMap;
import com.kuronami.compasstomap.Config;
import com.kuronami.compasstomap.network.BiomeFoundPayload;
import com.kuronami.compasstomap.network.CompassToMapNetwork;
import com.kuronami.compasstomap.network.StructureFoundPayload;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

/**
 * Compass to Map detection (Forge 1.20.1, NBT-based EC/NC API).
 *
 * 1.21.1 との差分：
 *  - DataComponents 未導入 → instance method 経由でアクセス
 *    EC: ExplorersCompass.explorersCompass.getStructureKey/getFoundStructureX/Y(stack)
 *    NC: NaturesCompass.naturesCompass.getBiomeKey/getFoundBiomeX/Y(stack)
 *  - getState(stack) は CompassState 型を直接返す (1.21 は Integer)
 */
@Mod.EventBusSubscriber(modid = CompassToMap.MODID)
public final class CompassWatcher {

    /** 各 player の観測状態 (dedupe / ログイン時持ち越しの判定用)。ログアウト時に破棄。 */
    private static final Map<UUID, PlayerState> STATES = new ConcurrentHashMap<>();

    private static volatile boolean ecApiBroken = false;
    private static volatile boolean ncApiBroken = false;
    private static volatile boolean scApiBroken = false;

    private CompassWatcher() {}

    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        STATES.put(event.getEntity().getUUID(), new PlayerState());
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        STATES.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (!Config.ENABLED.get()) return;
        if (!(event.player instanceof ServerPlayer player)) return;
        if (!(player.level() instanceof ServerLevel serverLevel)) return;

        // ログイン event を取りこぼした場合の受け皿。新規に作った state は必ず priming から始まる。
        PlayerState state = STATES.computeIfAbsent(player.getUUID(), k -> new PlayerState());
        boolean priming = state.consumePrimingTick();

        if (!ecApiBroken && Config.ENABLE_STRUCTURE.get() && ModList.get().isLoaded("explorerscompass")) {
            try {
                ECInner.tickCheck(player, serverLevel, state, priming);
            } catch (LinkageError | RuntimeException t) {
                ecApiBroken = true;
                CompassToMap.LOGGER.warn(
                        "Explorer's Compass API mismatch or class missing. Structure detection disabled until restart.", t);
            }
        }

        if (!ncApiBroken && Config.ENABLE_BIOME.get() && ModList.get().isLoaded("naturescompass")) {
            try {
                NCInner.tickCheck(player, serverLevel, state, priming);
            } catch (LinkageError | RuntimeException t) {
                ncApiBroken = true;
                CompassToMap.LOGGER.warn(
                        "Nature's Compass API mismatch or class missing. Biome detection disabled until restart.", t);
            }
        }

        if (!scApiBroken && Config.ENABLE_STRUCTURE_COMPASS.get() && ModList.get().isLoaded("structurecompass")) {
            scanStructureCompass(player, state, priming);
        }
    }

    // ─────────────────────────────────────────────────────────────
    // Explorer's Compass (NBT-based)
    // ─────────────────────────────────────────────────────────────
    private static final class ECInner {
        static void tickCheck(ServerPlayer player, ServerLevel serverLevel,
                              PlayerState state, boolean priming) {
            Inventory inv = player.getInventory();
            for (int i = 0; i < inv.items.size(); i++) {
                ItemStack stack = inv.items.get(i);
                if (isFound(stack)) processFound(stack, player, serverLevel, state, priming);
            }
            ItemStack off = inv.offhand.get(0);
            if (isFound(off)) processFound(off, player, serverLevel, state, priming);
        }

        private static void processFound(ItemStack found, ServerPlayer player, ServerLevel serverLevel,
                                         PlayerState state, boolean priming) {

            // EC 1.20.1: instance method 経由 (DataComponents 未導入)
            ResourceLocation structureKey = com.chaosthedude.explorerscompass.ExplorersCompass.explorersCompass.getStructureKey(found);
            if (structureKey == null) return;
            int x = com.chaosthedude.explorerscompass.ExplorersCompass.explorersCompass.getFoundStructureX(found);
            int z = com.chaosthedude.explorerscompass.ExplorersCompass.explorersCompass.getFoundStructureZ(found);
            String structureId = structureKey.toString();

            String key = DedupeKeys.structure(structureId, x, z);
            if (!state.shouldRegister(key, x, z, priming)) return;

            int y = estimateY(serverLevel, x, z, structureId, false);
            BlockPos pos = new BlockPos(x, y, z);

            CompassToMapNetwork.sendToPlayer(player,
                    new StructureFoundPayload(structureId, pos, serverLevel.dimension()));

            if (Config.NOTIFY_ON_FOUND.get()) {
                String prettyName = com.kuronami.compasstomap.compat.jm.JourneyMapClientHook
                        .prettifyResourceName(structureId);
                sendChatNotification(player, "message.compasstomap.structure_found", prettyName, x, y, z);
            }

            CompassToMap.LOGGER.info("Structure found by {}: {} @ ({}, ~{}, {})",
                    player.getName().getString(), structureId, x, y, z);
        }

        private static boolean isFound(ItemStack stack) {
            if (stack.isEmpty()) return false;
            if (!(stack.getItem() instanceof com.chaosthedude.explorerscompass.items.ExplorersCompassItem)) return false;
            com.chaosthedude.explorerscompass.util.CompassState state =
                    com.chaosthedude.explorerscompass.ExplorersCompass.explorersCompass.getState(stack);
            return state == com.chaosthedude.explorerscompass.util.CompassState.FOUND;
        }
    }

    // ─────────────────────────────────────────────────────────────
    // Nature's Compass (NBT-based)
    // ─────────────────────────────────────────────────────────────
    private static final class NCInner {
        static void tickCheck(ServerPlayer player, ServerLevel serverLevel,
                              PlayerState state, boolean priming) {
            Inventory inv = player.getInventory();
            for (int i = 0; i < inv.items.size(); i++) {
                ItemStack stack = inv.items.get(i);
                if (isFound(stack)) processFound(stack, player, serverLevel, state, priming);
            }
            ItemStack off = inv.offhand.get(0);
            if (isFound(off)) processFound(off, player, serverLevel, state, priming);
        }

        private static void processFound(ItemStack found, ServerPlayer player, ServerLevel serverLevel,
                                         PlayerState state, boolean priming) {

            ResourceLocation biomeKey = com.chaosthedude.naturescompass.NaturesCompass.naturesCompass.getBiomeKey(found);
            if (biomeKey == null) return;
            int x = com.chaosthedude.naturescompass.NaturesCompass.naturesCompass.getFoundBiomeX(found);
            int z = com.chaosthedude.naturescompass.NaturesCompass.naturesCompass.getFoundBiomeZ(found);
            String biomeId = biomeKey.toString();

            String key = DedupeKeys.biome(biomeId);
            if (!state.shouldRegister(key, x, z, priming)) return;

            int y = estimateY(serverLevel, x, z, biomeId, true);
            BlockPos pos = new BlockPos(x, y, z);

            CompassToMapNetwork.sendToPlayer(player,
                    new BiomeFoundPayload(biomeId, pos, serverLevel.dimension()));

            if (Config.NOTIFY_ON_FOUND.get()) {
                String prettyName = com.kuronami.compasstomap.compat.jm.JourneyMapClientHook
                        .prettifyResourceName(biomeId);
                sendChatNotification(player, "message.compasstomap.biome_found", prettyName, x, y, z);
            }

            CompassToMap.LOGGER.info("Biome found by {}: {} @ ({}, ~{}, {})",
                    player.getName().getString(), biomeId, x, y, z);
        }

        private static boolean isFound(ItemStack stack) {
            if (stack.isEmpty()) return false;
            if (!(stack.getItem() instanceof com.chaosthedude.naturescompass.items.NaturesCompassItem)) return false;
            com.chaosthedude.naturescompass.util.CompassState state =
                    com.chaosthedude.naturescompass.NaturesCompass.naturesCompass.getState(stack);
            return state == com.chaosthedude.naturescompass.util.CompassState.FOUND;
        }
    }

    // ─────────────────────────────────────────────────────────────
    // Structure Compass (NBT-based) - API 読み出しのみ Inner class で isolation
    // ─────────────────────────────────────────────────────────────
    private record ScReading(String structureId, int x, int z,
                             net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension) {}

    private static void scanStructureCompass(ServerPlayer player, PlayerState state, boolean priming) {
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.items.size(); i++) {
            checkStructureCompassStack(inv.items.get(i), player, state, priming);
            if (scApiBroken) return;
        }
        checkStructureCompassStack(inv.offhand.get(0), player, state, priming);
    }

    private static void checkStructureCompassStack(ItemStack stack, ServerPlayer player,
                                                   PlayerState state, boolean priming) {
        if (stack.isEmpty()) return;
        ScReading reading;
        try {
            reading = SCInner.readFound(stack);
        } catch (LinkageError | RuntimeException t) {
            scApiBroken = true;
            CompassToMap.LOGGER.warn(
                    "Structure Compass API mismatch or class missing. Structure Compass detection disabled until restart.", t);
            return;
        }
        if (reading == null) return;

        try {
            String dimId = reading.dimension().location().toString();
            boolean onCooldown = player.getCooldowns().isOnCooldown(stack.getItem());
            if (!state.shouldRegisterStructureCompass(
                    dimId, reading.structureId(), reading.x(), reading.z(), priming, onCooldown)) {
                if (!priming && !onCooldown && state.shouldLogNoCooldown(dimId, reading.x(), reading.z())) {
                    CompassToMap.LOGGER.debug(
                            "Ignoring Structure Compass info for {} at ({}, {}) in {} for {} (not on locate cooldown)",
                            player.getName().getString(), reading.x(), reading.z(), dimId, reading.structureId());
                }
                return;
            }

            // SC の保存座標は getLocatePos 由来で Y=0 固定。保存次元のレベルで安全な Y を推定する。
            ServerLevel targetLevel = player.getServer() != null ? player.getServer().getLevel(reading.dimension()) : null;
            int y = targetLevel != null
                    ? estimateY(targetLevel, reading.x(), reading.z(), reading.structureId(), false)
                    : PlayerState.fallbackY(dimId, reading.structureId(), false);
            BlockPos resolvedPos = new BlockPos(reading.x(), y, reading.z());

            CompassToMapNetwork.sendToPlayer(player,
                    new StructureFoundPayload(reading.structureId(), resolvedPos, reading.dimension()));

            if (Config.NOTIFY_ON_FOUND.get()) {
                String prettyName = com.kuronami.compasstomap.compat.jm.JourneyMapClientHook
                        .prettifyResourceName(reading.structureId());
                sendChatNotification(player, "message.compasstomap.structure_found",
                        prettyName, resolvedPos.getX(), resolvedPos.getY(), resolvedPos.getZ());
            }

            CompassToMap.LOGGER.info("Structure Compass found by {}: {} @ ({}, ~{}, {}) in {}",
                    player.getName().getString(), reading.structureId(),
                    resolvedPos.getX(), resolvedPos.getY(), resolvedPos.getZ(), dimId);
        } catch (RuntimeException t) {
            CompassToMap.LOGGER.warn("Structure Compass waypoint dispatch failed: {}", t.toString());
        }
    }

    private static final class SCInner {
        static ScReading readFound(ItemStack stack) {
            if (!(stack.getItem() instanceof com.mrbysco.structurecompass.items.StructureCompassItem)) return null;
            net.minecraft.nbt.CompoundTag tag = stack.getTag();
            if (tag == null
                    || !tag.getBoolean("structurecompass:structureFound")
                    || !tag.contains("structurecompass:structurePosition", net.minecraft.nbt.Tag.TAG_LONG)) {
                return null;
            }

            String structureId = tag.getString("structurecompass:structureName");
            String dimStr = tag.getString("structurecompass:structureDimension");
            if (structureId.isEmpty() || dimStr.isEmpty()) return null;

            ResourceLocation dimRl = ResourceLocation.tryParse(dimStr);
            if (dimRl == null) return null;
            net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> scDim =
                    net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, dimRl);

            BlockPos pos = BlockPos.of(tag.getLong("structurecompass:structurePosition"));
            return new ScReading(structureId, pos.getX(), pos.getZ(), scDim);
        }
    }

    // ─────────────────────────────────────────────────────────────
    // 共通
    // ─────────────────────────────────────────────────────────────

    private static int estimateY(ServerLevel level, int x, int z, String resourceId, boolean isBiome) {
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        if (y <= level.getMinBuildHeight() + 1) {
            return PlayerState.fallbackY(level.dimension().location().toString(), resourceId, isBiome);
        }
        return y;
    }

    private static void sendChatNotification(ServerPlayer player, String translationKey,
                                              String prettyName, int x, int y, int z) {
        final boolean isOp = player.hasPermissions(2);
        final String tpCmd = "/tp @s " + x + " " + y + " " + z;
        Component coord = Component.literal(x + ", " + z)
                .withStyle(s -> {
                    s = s.withColor(ChatFormatting.LIGHT_PURPLE);
                    if (isOp) {
                        s = s.withUnderlined(true)
                                .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, tpCmd))
                                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                        Component.literal("Click to insert /tp command")));
                    }
                    return s;
                });
        player.displayClientMessage(
                Component.translatable(translationKey, prettyName, coord),
                false
        );
    }
}
