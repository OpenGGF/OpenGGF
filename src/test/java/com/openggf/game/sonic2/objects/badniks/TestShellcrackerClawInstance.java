package com.openggf.game.sonic2.objects.badniks;

import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TestShellcrackerClawInstance {

    @Test
    void closerSidekickInFrontStartsClawAttack() {
        var sonic = mock(AbstractPlayableSprite.class);
        var tails = mock(AbstractPlayableSprite.class);
        when(sonic.getCentreX()).thenReturn((short) 0x0480);
        when(tails.getCentreX()).thenReturn((short) 0x03E0);
        var services = new TestObjectServices() {
            @Override
            public ObjectPlayerQuery playerQuery() {
                return new ObjectPlayerQuery(() -> sonic, () -> List.of(tails));
            }
        }.withIsolatedObjectManager();
        var shellcracker = new ShellcrackerBadnikInstance(
                new ObjectSpawn(0x0400, 0x0200, 0x9F, 0x24, 0, false, 0x0200));
        shellcracker.setServices(services);
        shellcracker.setSlotIndex(16);
        services.objectManager().addDynamicObject(shellcracker);

        for (int tick = 0; tick <= 9; tick++) {
            shellcracker.updateMovement(tick, sonic);
        }

        assertEquals(8, services.objectManager().getActiveObjects().stream()
                .filter(ShellcrackerClawInstance.class::isInstance).count());
    }

    @Test
    void firstExecutionAfterSpawnRunsInitOnlyBeforeActiveDelayAndMovement() {
        ObjectSpawn parentSpawn = new ObjectSpawn(0x063F, 0x01F3, 0x9F, 0x24, 0, false, 0x01F3);
        ShellcrackerBadnikInstance parent = new ShellcrackerBadnikInstance(parentSpawn);
        ShellcrackerClawInstance claw = new ShellcrackerClawInstance(
                parentSpawn, parent, 0x0617, 0x01EB, 0, false);

        claw.update(0, null);
        assertEquals(0x0617, claw.getX(),
                "ObjA0_Init same-frame execution should only run setup/MarkObjGone");

        claw.update(1, null);
        assertEquals(0x0617, claw.getX(),
                "Initial-delay completion sets velocity but does not ObjectMove");

        claw.update(2, null);
        assertEquals(0x0613, claw.getX(),
                "First active ObjectMove happens on the following ExecuteObjects pass");
    }

    @Test
    void missingParentEntersIndependentFallAfterTheInitExecution() throws ReflectiveOperationException {
        ObjectSpawn parentSpawn = new ObjectSpawn(0x063F, 0x01F3, 0x9F, 0x24, 0, false, 0x01F3);
        ShellcrackerClawInstance claw = new ShellcrackerClawInstance(
                parentSpawn, null, 0x0617, 0x01EB, 0, false);

        claw.update(0, null);
        assertDoesNotThrow(() -> claw.update(1, null),
                "an absent reconstructed body must take the ordinary parent-loss path");
        assertFalse(claw.isDestroyed(), "parent loss must not delete an independently falling claw");
        var state = ShellcrackerClawInstance.class.getDeclaredField("state");
        state.setAccessible(true);
        assertEquals("FALLING", state.get(claw).toString());
        // The separate native parent-loss-row motion/timer discrepancy is intentionally unpinned here.
    }
}
