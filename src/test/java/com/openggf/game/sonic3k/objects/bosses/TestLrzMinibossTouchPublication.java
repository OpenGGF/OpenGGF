package com.openggf.game.sonic3k.objects.bosses;

import com.openggf.game.GameStateManager;
import com.openggf.game.session.SessionManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.tests.TestEnvironment;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestLrzMinibossTouchPublication {
    @Test
    void theDropArmsWithoutPublishingUntilItsOwnDispatch() {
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
        while (boss.getState().routine != 0x10 && frame < 1200) {
            boss.update(frame++, null);
        }
        assertEquals(0x10, boss.getState().routine);
        assertEquals(0xB5, boss.getCollisionFlags(), "loc_786BC arms the hurt byte");
        assertFalse(boss.publishesTouchResponseListEntryThisFrame(),
                "loc_786BC never submits the body to TouchResponse");

        int initialY = boss.getY();
        for (int step = 1; step <= 3; step++) {
            boss.update(frame++, null);
            assertEquals(initialY + 4 * step, boss.getY());
            assertTrue(boss.publishesTouchResponseListEntryThisFrame(),
                    "loc_786DA publishes on each drop pass, including impact");
        }
        assertEquals(0x12, boss.getState().routine);
        assertEquals(6, boss.getCollisionFlags());

        while (boss.getState().routine == 0x12 && frame < 1400) {
            boss.update(frame++, null);
            assertTrue(boss.publishesTouchResponseListEntryThisFrame(), "loc_7871A publishes before its wait");
        }
        assertEquals(0x14, boss.getState().routine);
        boss.update(frame++, null);
        assertTrue(boss.publishesTouchResponseListEntryThisFrame(), "early loc_78768 still publishes");
        while (boss.getCollisionFlags() != 0 && frame < 1450) {
            boss.update(frame++, null);
        }
        assertEquals(0, boss.getCollisionFlags());
        assertFalse(boss.publishesTouchResponseListEntryThisFrame(),
                "loc_78784 clears the hurt byte without publishing");
    }
}
