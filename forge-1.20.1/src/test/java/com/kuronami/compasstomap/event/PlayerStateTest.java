package com.kuronami.compasstomap.event;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * ログイン直後の持ち越し判定・重複抑制・Structure Compass infoOwner ガードを固定する。
 */
class PlayerStateTest {

    private static final String BAMBOO = DedupeKeys.biome("minecraft:bamboo_jungle");

    private static void runPriming(PlayerState s, Runnable duringEachTick) {
        for (int i = 0; i < PlayerState.PRIMING_TICKS; i++) {
            assertTrue(s.consumePrimingTick(), "窓の中のはず: tick " + i);
            duringEachTick.run();
        }
        assertFalse(s.consumePrimingTick(), "窓は PRIMING_TICKS で閉じる");
    }

    @Test
    @DisplayName("ログイン時に出ていた結果は登録しない")
    void carriedOverResultIsNotRegistered() {
        PlayerState s = new PlayerState();
        runPriming(s, () -> assertFalse(s.shouldRegister(BAMBOO, 419, -315, true)));
        assertFalse(s.shouldRegister(BAMBOO, 419, -315, false));
    }

    @Test
    @DisplayName("ログイン後に検索し直せば登録される（座標が動く＝新しい検索）")
    void researchAfterLoginRegisters() {
        PlayerState s = new PlayerState();
        runPriming(s, () -> s.shouldRegister(BAMBOO, 419, -315, true));
        assertTrue(s.shouldRegister(BAMBOO, 415, -279, false));
    }

    @Test
    @DisplayName("Structure Compass: クールダウン必須・未検証sentinel（2本目共有CD対策）・ログ間引き・クールダウン中target変更拒否・別次元受理・再ログインでリセット")
    void structureCompassGuardsStaleAndTargetSwitchAndResetsOnNewSession() {
        PlayerState session1 = new PlayerState();
        assertFalse(session1.shouldRegisterStructureCompass(
                "minecraft:overworld", "minecraft:stronghold", 100, -200, true, false));
        assertFalse(session1.shouldRegisterStructureCompass(
                "minecraft:overworld", "minecraft:stronghold", 100, -200, false, false));
        assertFalse(session1.shouldRegisterStructureCompass(
                "minecraft:overworld", "minecraft:stronghold", 100, -200, false, true));
        assertTrue(session1.shouldLogNoCooldown("minecraft:overworld", 100, -200));
        assertFalse(session1.shouldLogNoCooldown("minecraft:overworld", 100, -200));

        assertTrue(session1.shouldRegisterStructureCompass(
                "minecraft:overworld", "minecraft:village_plains", 300, -400, false, true));
        assertFalse(session1.shouldRegisterStructureCompass(
                "minecraft:overworld", "minecraft:village_plains", 300, -400, false, true));
        assertFalse(session1.shouldRegisterStructureCompass(
                "minecraft:overworld", "minecraft:stronghold", 300, -400, false, true));
        assertTrue(session1.shouldRegisterStructureCompass(
                "minecraft:the_nether", "minecraft:ruined_portal", 300, -400, false, true));
        assertTrue(session1.shouldRegisterStructureCompass(
                "minecraft:overworld", "minecraft:stronghold", 500, 800, false, true));

        PlayerState session2 = new PlayerState();
        assertTrue(session2.shouldRegisterStructureCompass(
                "minecraft:overworld", "minecraft:stronghold", 100, -200, false, true));
    }

    @Test
    @DisplayName("fallbackY はどの次元・構造物でも Y=0 を返さない")
    void fallbackYNeverReturnsZero() {
        assertTrue(PlayerState.fallbackY("minecraft:overworld", "minecraft:village_plains", false) > 0);
        assertTrue(PlayerState.fallbackY("minecraft:overworld", "minecraft:stronghold", false) > 0);
        assertTrue(PlayerState.fallbackY("minecraft:the_nether", "minecraft:fortress", false) > 0);
        assertTrue(PlayerState.fallbackY("minecraft:the_end", "minecraft:end_city", false) > 0);
    }
}
