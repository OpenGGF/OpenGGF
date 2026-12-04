package com.openggf.game.sonic3k.objects.bosses;

import com.openggf.game.GameStateManager;
import com.openggf.game.session.SessionManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.tests.TestEnvironment;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestLrzMinibossDropPosition {
    @Test
    void theSecondSlamKeepsTheFirstSwingsFraction() {
        TestEnvironment.resetAll();
        SessionManager.clear();
        var camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();
        camera.setX((short) 0x2C00);
        camera.setY((short) 0x0710);
        var boss = new LrzMinibossInstance(new ObjectSpawn(0x2C00, 0x0810, 0x9D, 0, 0, false, 0));
        boss.setServices(new TestObjectServices().withIsolatedObjectManager()
                .withCamera(camera).withGameState(new GameStateManager()));

        int frame = 0;
        while (!boss.isArenaGateComplete() && frame < 600) {
            boss.update(frame++, null);
        }
        assertTrue(boss.isArenaGateComplete());
        while (boss.getState().routine != 0x12 && frame < 1200) {
            boss.update(frame++, null);
        }
        assertEquals(0x12, boss.getState().routine);
        assertEquals(0x07B7, boss.getY(), "the first slam starts from the integral initial position");

        while (boss.getState().routine == 0x12 && frame < 1400) {
            boss.update(frame++, null);
        }
        assertEquals(0x14, boss.getState().routine);
        while (boss.getState().routine != 0x12 && frame < 2400) {
            boss.update(frame++, null);
        }
        assertEquals(0x12, boss.getState().routine);
        assertEquals(0x07B8, boss.getY(), "the next swing carries the first swing's fractional Y");
        assertEquals(0x8000, boss.getState().yFixed & 0xFFFF,
                "the drop's addq.w updates only the position word");
    }
}
