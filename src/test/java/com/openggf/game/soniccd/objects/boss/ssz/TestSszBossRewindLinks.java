package com.openggf.game.soniccd.objects.boss.ssz;

import com.openggf.game.GameModule;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.StubObjectServices;
import com.openggf.tests.TestEnvironment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/**
 * When the player wins the Stardust Speedway race, Metal Sonic breaks at the door and deletes himself while Eggman
 * flies on. Eggman's rewind capture must not name the deleted slot (R73C/R73D win replays captured
 * {@code SszBossEggman#metalLink} after Metal Sonic's deletion).
 */
class TestSszBossRewindLinks {
    @AfterEach
    void tearDown() {
        TestEnvironment.resetAll();
    }

    @Test
    void eggmanCapturesAfterMetalSonicIsDestroyedAtTheDoor() {
        TestEnvironment.resetAll();
        var objects = new StubObjectServices() {
            private final GameModule module = mock(GameModule.class);
            @Override public GameModule gameModule() { return module; }
        }.withIsolatedObjectManager().objectManager();
        var eggman = objects.createDynamicObject(() -> new SszBossEggman(new ObjectSpawn(0xCC0, 0x130, 0x2C, 0, 0, false, 0)));
        var metal = objects.createDynamicObject(() -> new SszMetalSonic(eggman));
        eggman.metalLink = metal;
        eggman.finish = 0x81;                                       // the player won; settled
        // MetalSonicObject_0_Routine12 at its last frame: $F0 frames after the pieces and the blast.
        metal.setRoutine(0x12);
        metal.step = 1;
        metal.timer = 0xF0;
        metal.update(0, null);
        assertTrue(metal.isDestroyed());
        objects.removeDynamicObject(metal);

        var snapshot = assertDoesNotThrow(() -> objects.rewindSnapshottable().capture());
        objects.rewindSnapshottable().restore(snapshot);
        var restored = objects.activeObjectsOfType(SszBossEggman.class);
        assertEquals(1, restored.size());
        assertEquals(0x81, restored.getFirst().finish());
    }
}
