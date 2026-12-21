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
    @DisplayName("Structure Compass: target 変更で旧 found 情報が残っても偽 waypoint を通さず、ログアウト後（新インスタンス）でリセット")
    void infoOwnerRejectsStaleTargetSwitchAndResetsOnNewSession() {
        PlayerState session1 = new PlayerState();
        assertTrue(session1.acceptStructureInfo(100, 64, -200, "minecraft:overworld", "minecraft:village_plains"));
        assertTrue(session1.acceptStructureInfo(100, 64, -200, "minecraft:overworld", "minecraft:village_plains"));
        assertFalse(session1.acceptStructureInfo(100, 64, -200, "minecraft:overworld", "minecraft:stronghold"));
        assertTrue(session1.acceptStructureInfo(100, 64, -200, "minecraft:the_nether", "minecraft:stronghold"));
        assertTrue(session1.acceptStructureInfo(500, 32, 800, "minecraft:overworld", "minecraft:stronghold"));

        PlayerState session2 = new PlayerState();
        assertTrue(session2.acceptStructureInfo(100, 64, -200, "minecraft:overworld", "minecraft:stronghold"));
    }
}
