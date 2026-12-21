package com.kuronami.compasstomap.event;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.kuronami.compasstomap.CompassToMap;
import com.kuronami.compasstomap.Config;
import com.kuronami.compasstomap.network.BiomeFoundPayload;
import com.kuronami.compasstomap.network.StructureFoundPayload;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Explorer's Compass / Nature's Compass の DataComponent を監視して
 * 構造物・バイオーム発見を検出する。
 *
 * 設計 (v2.0+):
 *  - **EC / NC とも optional**: どちらか片方、両方、いずれの構成でも起動可能
 *  - 各 MOD への参照は Inner class (ECInner / NCInner) に分離して NoClassDefFoundError 回避
 *  - サーバ側 PlayerTickEvent.Post で各 player の inventory を 1 回走査して両方検出
 *  - dedupe key は {@link DedupeKeys}（種別で座標の扱いが違う。理由はそちらの javadoc）
 *  - 各検出パスは独立 try-catch + 永久サスペンドフラグで他方の障害から隔離
 *  - C2M 自体は EC / NC どちらも無くても起動するが、機能はしない (ログだけ出る)
 */
@EventBusSubscriber(modid = CompassToMap.MODID)
public final class CompassWatcher {

    /** 各 player の観測状態 (dedupe / ログイン時持ち越しの判定用)。ログアウト時に破棄。 */
    private static final Map<UUID, PlayerState> STATES = new ConcurrentHashMap<>();

    /** EC API 不一致時に EC 監視を止めるフラグ (再起動まで再開しない) */
    private static volatile boolean ecApiBroken = false;
    /** NC API 不一致時に NC 監視を止めるフラグ */
    private static volatile boolean ncApiBroken = false;
    /** SC API 不一致時に SC 監視を止めるフラグ */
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
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!Config.ENABLED.get()) return;
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (!(player.level() instanceof ServerLevel serverLevel)) return;

        // ログイン event を取りこぼした場合の受け皿。新規に作った state は必ず priming から始まる。
        PlayerState state = STATES.computeIfAbsent(player.getUUID(), k -> new PlayerState());
        boolean priming = state.consumePrimingTick();

        // ── Explorer's Compass (構造物、optional) ──
        if (!ecApiBroken && Config.ENABLE_STRUCTURE.get() && ModList.get().isLoaded("explorerscompass")) {
            try {
                ECInner.tickCheck(player, serverLevel, state, priming);
            } catch (LinkageError | RuntimeException t) {
                ecApiBroken = true;
                CompassToMap.LOGGER.warn(
                        "Explorer's Compass API mismatch or class missing. Structure detection disabled until restart.",
                        t);
            }
        }

        // ── Nature's Compass (バイオーム、optional) ──
        if (!ncApiBroken && Config.ENABLE_BIOME.get() && ModList.get().isLoaded("naturescompass")) {
            try {
                NCInner.tickCheck(player, serverLevel, state, priming);
            } catch (LinkageError | RuntimeException t) {
                ncApiBroken = true;
                CompassToMap.LOGGER.warn(
                        "Nature's Compass API mismatch or class missing. Biome detection disabled until restart.",
                        t);
            }
        }

        // ── Structure Compass (構造物、optional) ──
        if (!scApiBroken && Config.ENABLE_STRUCTURE_COMPASS.get() && ModList.get().isLoaded("structurecompass")) {
            try {
                SCInner.tickCheck(player, state, priming);
            } catch (LinkageError | RuntimeException t) {
                scApiBroken = true;
                CompassToMap.LOGGER.warn(
                        "Structure Compass API mismatch or class missing. Structure Compass detection disabled until restart.",
                        t);
            }
        }
    }

    // ─────────────────────────────────────────────────────────────
    // Explorer's Compass (構造物検出) - Inner class で isolation
    // ─────────────────────────────────────────────────────────────

    /**
     * EC API への参照を Inner class に閉じ込めることで、EC が classpath に無い時に
     * CompassWatcher 自体のクラスロードを失敗させない。
     */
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

            String structureId = found.get(com.chaosthedude.explorerscompass.ExplorersCompass.STRUCTURE_ID_COMPONENT);
            Integer x = found.get(com.chaosthedude.explorerscompass.ExplorersCompass.FOUND_X_COMPONENT);
            Integer z = found.get(com.chaosthedude.explorerscompass.ExplorersCompass.FOUND_Z_COMPONENT);
            if (structureId == null || x == null || z == null) return;

            String key = DedupeKeys.structure(structureId, x, z);
            if (!state.shouldRegister(key, x, z, priming)) return;

            int y = estimateY(serverLevel, x, z, structureId, /*isBiome=*/false);
            BlockPos pos = new BlockPos(x, y, z);

            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(
                    player,
                    new StructureFoundPayload(structureId, pos, serverLevel.dimension())
            );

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
            Integer state = stack.get(com.chaosthedude.explorerscompass.ExplorersCompass.COMPASS_STATE_COMPONENT);
            return state != null && state == com.chaosthedude.explorerscompass.util.CompassState.FOUND.getID();
        }
    }

    // ─────────────────────────────────────────────────────────────
    // Nature's Compass (バイオーム検出) - Inner class で isolation
    // ─────────────────────────────────────────────────────────────

    /**
     * NC API への参照を Inner class に閉じ込めることで、NC が classpath に無い時に
     * CompassWatcher 自体のクラスロードを失敗させない。
     */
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

            String biomeId = found.get(com.chaosthedude.naturescompass.NaturesCompass.BIOME_ID);
            Integer x = found.get(com.chaosthedude.naturescompass.NaturesCompass.FOUND_X);
            Integer z = found.get(com.chaosthedude.naturescompass.NaturesCompass.FOUND_Z);
            if (biomeId == null || x == null || z == null) return;

            String key = DedupeKeys.biome(biomeId);
            if (!state.shouldRegister(key, x, z, priming)) return;

            int y = estimateY(serverLevel, x, z, biomeId, /*isBiome=*/true);
            BlockPos pos = new BlockPos(x, y, z);

            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(
                    player,
                    new BiomeFoundPayload(biomeId, pos, serverLevel.dimension())
            );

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
            Integer state = stack.get(com.chaosthedude.naturescompass.NaturesCompass.COMPASS_STATE);
            return state != null && state == com.chaosthedude.naturescompass.util.CompassState.FOUND.getID();
        }
    }

    // ─────────────────────────────────────────────────────────────
    // Structure Compass (構造物検出) - Inner class で isolation
    // ─────────────────────────────────────────────────────────────

    /**
     * Structure Compass API への参照を Inner class に閉じ込めることで、SC が classpath に無い時に
     * CompassWatcher 自体のクラスロードを失敗させない。
     */
    private static final class SCInner {

        static void tickCheck(ServerPlayer player, PlayerState state, boolean priming) {
            Inventory inv = player.getInventory();
            for (int i = 0; i < inv.items.size(); i++) {
                ItemStack stack = inv.items.get(i);
                if (isFound(stack)) processFound(stack, player, state, priming);
            }
            ItemStack off = inv.offhand.get(0);
            if (isFound(off)) processFound(off, player, state, priming);
        }

        private static void processFound(ItemStack found, ServerPlayer player,
                                         PlayerState state, boolean priming) {
            com.mrbysco.structurecompass.component.StructureInfo info =
                    found.get(com.mrbysco.structurecompass.registry.StructureComponents.STRUCTURE_INFO.get());
            net.minecraft.resources.ResourceLocation structureRl =
                    found.get(com.mrbysco.structurecompass.registry.StructureComponents.STRUCTURE.get());
            if (info == null || structureRl == null) return;

            BlockPos pos = info.pos();
            net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> scDim = info.dimension();
            if (pos == null || scDim == null) return;

            String structureId = structureRl.toString();
            if (structureId.isEmpty()) return;

            String dimId = scDim.location().toString();
            if (!state.acceptStructureInfo(pos.getX(), pos.getY(), pos.getZ(), dimId, structureId)) {
                CompassToMap.LOGGER.debug(
                        "Ignoring stale Structure Compass info for {} at {} in {} for {} (already owned by another target)",
                        player.getName().getString(), pos, dimId, structureId);
                return;
            }

            String key = DedupeKeys.structureCompass(dimId, structureId, pos.getX(), pos.getZ());
            if (!state.shouldRegister(key, pos.getX(), pos.getZ(), priming)) return;

            BlockPos immutablePos = pos.immutable();
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(
                    player,
                    new StructureFoundPayload(structureId, immutablePos, scDim)
            );

            if (Config.NOTIFY_ON_FOUND.get()) {
                String prettyName = com.kuronami.compasstomap.compat.jm.JourneyMapClientHook
                        .prettifyResourceName(structureId);
                sendChatNotification(player, "message.compasstomap.structure_found",
                        prettyName, immutablePos.getX(), immutablePos.getY(), immutablePos.getZ());
            }

            CompassToMap.LOGGER.info("Structure Compass found by {}: {} @ ({}, {}, {}) in {}",
                    player.getName().getString(), structureId,
                    immutablePos.getX(), immutablePos.getY(), immutablePos.getZ(), dimId);
        }

        private static boolean isFound(ItemStack stack) {
            if (stack.isEmpty()) return false;
            if (!(stack.getItem() instanceof com.mrbysco.structurecompass.items.StructureCompassItem)) return false;
            return stack.has(com.mrbysco.structurecompass.registry.StructureComponents.STRUCTURE_INFO.get());
        }
    }

    // ─────────────────────────────────────────────────────────────
    // 共通ヘルパー
    // ─────────────────────────────────────────────────────────────

    /**
     * Y 座標を Heightmap で推定。チャンク未ロード時は dimension/種別ごとの安全な Y を返す
     * (奈落落ち防止)。
     */
    private static int estimateY(ServerLevel level, int x, int z, String resourceId, boolean isBiome) {
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        if (y <= level.getMinBuildHeight() + 1) {
            String dim = level.dimension().location().toString();
            if ("minecraft:the_end".equals(dim)) return 64;
            if ("minecraft:the_nether".equals(dim)) return 96;
            if (isBiome) return 96;
            String lower = resourceId.toLowerCase();
            if (lower.contains("mineshaft") || lower.contains("dungeon")
                    || lower.contains("stronghold") || lower.contains("ancient_city")
                    || lower.contains("trial_chambers")) return 40;
            if (lower.contains("ocean_monument") || lower.contains("shipwreck")
                    || lower.contains("buried_treasure")) return 80;
            return 96;
        }
        return y;
    }

    /**
     * チャット通知 (構造物・バイオーム共通)。
     * 表示は X, Z のみ (Y は構造物の実位置とズレるため非表示)。
     * OP のみ /tp コマンド提案を有効化。
     */
    private static void sendChatNotification(ServerPlayer player, String translationKey,
                                              String prettyName, int x, int y, int z) {
        final boolean isOp = player.hasPermissions(2);
        final String tpCmd = "/tp @s " + x + " " + y + " " + z;
        Component coord = Component.literal(x + ", " + z)
                .withStyle(s -> {
                    s = s.withColor(net.minecraft.ChatFormatting.LIGHT_PURPLE);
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
