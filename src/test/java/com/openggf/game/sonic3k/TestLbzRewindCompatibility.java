package com.openggf.game.sonic3k;

import com.openggf.game.rewind.RewindDeterminismAuditor;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.events.Sonic3kLBZEvents;
import com.openggf.game.sonic3k.runtime.LbzZoneRuntimeState;
import com.openggf.route.PadRow;
import com.openggf.route.PhysicalButton;
import com.openggf.route.PlayerSlot;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.ByteBuffer;
import java.util.Arrays;

import static com.openggf.game.PlayerCharacter.KNUCKLES;
import static com.openggf.game.PlayerCharacter.SONIC_AND_TAILS;
import static com.openggf.game.sonic3k.constants.Sonic3kZoneIds.ZONE_LBZ;
import static org.junit.jupiter.api.Assertions.*;

class TestLbzRewindCompatibility {
    @Test
    void restoringIntoAnUnboundOwnerEstablishesTheRequiredActAndPlayer() {
        var events = new Sonic3kLBZEvents();
        byte[] unbound = events.captureLbzState();
        assertTrue(events.hasCompatibleLbzState(unbound));

        var source = new LbzZoneRuntimeState(1, SONIC_AND_TAILS);
        source.setLaunchActive(true);
        byte[] saved = source.captureBytes();
        events.restoreLbzState(saved);
        assertArrayEquals(saved, events.captureLbzState());

        for (byte[] other : new byte[][]{unbound, new LbzZoneRuntimeState(0, SONIC_AND_TAILS).captureBytes(),
                new LbzZoneRuntimeState(1, KNUCKLES).captureBytes()}) {
            assertTrue(Sonic3kLBZEvents.hasValidLbzState(other));
            assertRejected(events, other);
        }
        var runtime = events.runtimePublication(1, SONIC_AND_TAILS);
        runtime.setLaunchActive(false);
        events.restoreLbzState(saved);
        assertTrue(runtime.isLaunchActive(), "restore must update the bound runtime in place");
        assertArrayEquals(saved, events.captureLbzState());
    }

    @Test
    void boundAndUnboundOwnersRejectMalformedStateBeforeApplyingIt() {
        var detached = new Sonic3kLBZEvents();
        var bound = new Sonic3kLBZEvents();
        var runtime = bound.runtimePublication(1, SONIC_AND_TAILS);
        byte[] valid = bound.captureLbzState();
        byte[] wrongVersion = ByteBuffer.wrap(valid.clone()).putInt(4, 2).array();
        byte[] badLength = ByteBuffer.wrap(valid.clone()).putInt(8, -1).array();
        runtime.setLaunchYDelta(Short.MAX_VALUE + 1);
        byte[] badRuntime = bound.captureLbzState();
        runtime.setLaunchYDelta(1);
        for (byte[] bad : new byte[][]{null, new byte[0], new byte[valid.length], wrongVersion, badLength,
                Arrays.copyOf(valid, valid.length - 1), Arrays.copyOf(valid, valid.length + 1), badRuntime}) {
            assertRejected(detached, bad);
            assertRejected(bound, bad);
        }
    }

    private static void assertRejected(Sonic3kLBZEvents owner, byte[] bad) {
        byte[] before = owner.captureLbzState();
        assertFalse(owner.hasCompatibleLbzState(bad));
        assertThrows(IllegalArgumentException.class, () -> owner.restoreLbzState(bad));
        assertArrayEquals(before, owner.captureLbzState());
    }

    @Test
    void incompatiblePlayerStopsBothManagerRestoresBeforeMutation() {
        var manager = new Sonic3kLevelEventManager();
        manager.initLevel(ZONE_LBZ, 1);
        var events = manager.getLbzEvents();
        events.runtimePublication(1, KNUCKLES);
        var other = manager.capture();

        events.runtimePublication(1, SONIC_AND_TAILS).setLaunchActive(true);
        manager.setBossActive(true);
        var before = manager.capture();
        manager.restore(other);
        assertTrue(manager.isBossActive());
        assertArrayEquals(before.extra(), manager.capture().extra());
        manager.restoreExtra(other.extra());
        assertArrayEquals(before.extra(), manager.capture().extra());
    }

    @RequiresRom(SonicGame.SONIC_3K)
    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void releasingRewindReplaysTheSameWorld(int act) throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "tails", "off", null, null, null);
        try (var game = new GameplayCaptureSession(settings)) {
            game.enableLiveRewind();
            game.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), ZONE_LBZ, act, settings);
            var right = PadRow.of(PlayerSlot.P1, PhysicalButton.RIGHT).toEngine(0);
            for (int i = 0; i < 180; i++) game.step(right);
            var mode = SessionManager.getCurrentGameplayMode();
            var controller = mode.getRewindController();
            var registry = mode.getRewindRegistry();
            // Exercise both stored checkpoints and the frames between them.
            int steps = 23;
            int from = controller.currentFrame();
            var start = registry.capture();
            for (int i = 0; i < steps; i++) game.step(right);
            assertEquals(from + steps, controller.currentFrame());
            var finish = registry.capture();
            var audit = new RewindDeterminismAuditor(message -> fail(message));

            game.holdLiveRewind(true);
            for (int i = 0; i < steps; i++) game.step(right);
            game.holdLiveRewind(false);
            assertEquals(from, controller.currentFrame());
            audit.report(from + steps, from, start, registry.capture());
            for (int i = 0; i < steps; i++) game.step(right);
            assertEquals(from + steps, controller.currentFrame());
            audit.report(from, from + steps, finish, registry.capture());
        }
    }
}
