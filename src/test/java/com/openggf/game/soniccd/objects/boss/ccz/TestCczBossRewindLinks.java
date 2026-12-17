package com.openggf.game.soniccd.objects.boss.ccz;

import com.openggf.game.GameModule;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.StubObjectServices;
import com.openggf.tests.TestEnvironment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/**
 * The third hit splits the Collision Chaos machine and Eggman: Eggman escapes on his own while the machine waits
 * for its last barrier, and either slot can be deleted first. The survivor's rewind capture must not name the
 * deleted slot (R33C/R33D boss replays captured {@code CczBossEggman#machine} after the machine's exit).
 */
class TestCczBossRewindLinks {
    private ObjectManager objects;
    private CczBossMachine machine;
    private CczBossEggman eggman;

    @BeforeEach
    void defeatTheMachine() {
        TestEnvironment.resetAll();
        var services = new StubObjectServices() {
            private final GameModule module = mock(GameModule.class);
            @Override public GameModule gameModule() { return module; }
        }.withIsolatedObjectManager();
        objects = services.objectManager();
        machine = objects.createDynamicObject(() -> new CczBossMachine(new ObjectSpawn(0x380, 0x1C0, 0x31, 0, 0, false, 0)));
        eggman = objects.createDynamicObject(() -> new CczBossEggman(0x380, 0x190, machine));
        machine.eggman = eggman;
        // BossMachine_Combat with the last hit's touch: collision cleared, one hit left, two hits taken.
        machine.setRoutine(4);
        machine.phase = 2;
        machine.setCollision(0, 1);
        machine.update(0, null);
        assertEquals(6, eggman.routine(), "the third hit starts Eggman's escape");
    }

    @AfterEach
    void tearDown() {
        TestEnvironment.resetAll();
    }

    @Test
    void escapingEggmanCapturesAfterTheMachineExits() {
        machine.flags |= CczBossPiece.DONE;
        machine.attackCount = CczBossMachine.BARRIERS;
        machine.setRoutine(0xA);
        machine.update(0, null);                                    // BossMachine_ExitEncounter
        assertTrue(machine.isDestroyed());
        objects.removeDynamicObject(machine);
        eggman.update(0, null);
        assertFalse(eggman.isDestroyed());

        var snapshot = assertDoesNotThrow(() -> objects.rewindSnapshottable().capture());
        objects.rewindSnapshottable().restore(snapshot);
        var restored = objects.activeObjectsOfType(CczBossEggman.class);
        assertEquals(1, restored.size());
        assertEquals(6, restored.getFirst().routine(), "the escape survives the restore");
    }

    @Test
    void waitingMachineCapturesAfterEggmanLeaves() {
        eggman.setRoutine(8);
        eggman.target = eggman.xWord();                             // Eggman_EscapeRight: at its end X
        eggman.update(0, null);
        assertTrue(eggman.isDestroyed());
        objects.removeDynamicObject(eggman);

        var snapshot = assertDoesNotThrow(() -> objects.rewindSnapshottable().capture());
        objects.rewindSnapshottable().restore(snapshot);
        assertEquals(1, objects.activeObjectsOfType(CczBossMachine.class).size());
    }
}
