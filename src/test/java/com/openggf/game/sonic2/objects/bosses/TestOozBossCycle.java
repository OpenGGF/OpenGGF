package com.openggf.game.sonic2.objects.bosses;

import com.openggf.game.GameRng;
import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TestOozBossCycle {
    @Test
    void eighthWaveEndsTheChain() {
        var services = new TestObjectServices().withIsolatedObjectManager();
        var wave = new Sonic2OOZBossInstance(new ObjectSpawn(
                0x2988, 0x250, Sonic2ObjectIds.OOZ_BOSS, 8, 1, false, 4));
        wave.setServices(services);
        for (int segment = 0; segment < 8; segment++) {
            for (int tick = 0; tick < 6; tick++) wave.update(segment * 5 + tick, null);
            var children = services.objectManager().getActiveObjects();
            assertEquals(Math.min(segment + 1, 7), children.size());
            if (segment < 7) {
                int x = wave.getX() + 0x10;
                wave = children.stream().filter(o -> o.getX() == x)
                        .map(Sonic2OOZBossInstance.class::cast).findFirst().orElseThrow();
            }
        }
    }

    @Test
    void finalAnimationCommandLeavesOneLastActivePicture() {
        var wave = new Sonic2OOZBossInstance(new ObjectSpawn(
                0x2988, 0x250, Sonic2ObjectIds.OOZ_BOSS, 8, 1, false, 4));
        wave.setServices(new TestObjectServices());
        for (int tick = 1; tick <= 33; tick++) wave.update(tick, null);
        assertEquals(false, wave.isDestroyed());
        assertEquals(0x8B, wave.getCollisionFlags());
        assertEquals(0x0D, wave.getMainFrameForTesting());
        wave.update(34, null);
        assertEquals(true, wave.isDestroyed());
    }

    @Test
    void firstShotAtBaseHeightMovesDownDespitePositiveWind() {
        var boss = new Sonic2OOZBossInstance(new ObjectSpawn(
                0x2940, 0x2D0, Sonic2ObjectIds.OOZ_BOSS, 0, 0, false, 0));
        boss.setServices(new TestObjectServices().withRng(new GameRng(GameRng.Flavour.S1_S2, 1)));
        for (int tick = 0; tick < 900; tick++) {
            boss.update(tick, null);
            if (boss.getMainFrameForTesting() == 6) {
                assertEquals(0x241, boss.getState().yFixed >> 16);
                return;
            }
        }
        throw new AssertionError("Gun never fired");
    }

    @Test
    void podAlternatesThenReactsToDamage() {
        var boss = new Sonic2OOZBossInstance(new ObjectSpawn(
                0x2940, 0x2D0, Sonic2ObjectIds.OOZ_BOSS, 0, 0, false, 0));
        boss.setServices(new TestObjectServices());
        int tick = 0;
        while (boss.getState().routineSecondary != 4 && tick < 200) boss.update(++tick, null);
        assertEquals(4, boss.getState().routineSecondary);
        for (int wait = 1; wait <= 80; wait++) {
            boss.update(++tick, null);
            assertEquals(wait >= 40 && wait < 80 ? 9 : 8, boss.getMainFrameForTesting());
        }
        boss.onPlayerAttack(null, null);
        boss.update(++tick, null);
        assertEquals(0x0A, boss.getMainFrameForTesting());
    }
}
