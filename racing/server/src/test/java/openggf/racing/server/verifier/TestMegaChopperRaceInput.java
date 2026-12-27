package openggf.racing.server.verifier;

import com.openggf.control.InputHandler;
import com.openggf.control.InputHandlerInternalAccess;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.objects.badniks.MegaChopperBadnikInstance;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.StubObjectServices;
import com.openggf.level.objects.TouchCategory;
import com.openggf.level.objects.TouchResponseResult;
import com.openggf.mods.run.PlayerPose;
import com.openggf.mods.run.RunInput;
import com.openggf.mods.run.RunLevelStart;
import com.openggf.mods.run.RunStep;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.TestablePlayableSprite;
import openggf.timeattack.AttemptInputRecording;
import openggf.timeattack.GhostStore;
import openggf.timeattack.TimeAttackLaunchRequest;
import openggf.timeattack.TimeAttackRuntime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.HexFormat;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

class TestMegaChopperRaceInput {
    @AfterEach void clear() { SessionManager.clear(); }

    private record Pad(LogicalInputSnapshot input, boolean resumedAfterPause) implements RunInput {
        @Override public boolean keyDown(int key) { return false; }
        @Override public boolean keyPressed(int key) { return false; }
    }

    private static LogicalInputSnapshot poll(InputHandler input) {
        try (var pass = InputHandlerInternalAccess.openInputPass(input)) {
            input.refreshLogicalSnapshot();
            var snapshot = input.logical();
            input.update();
            return snapshot;
        }
    }

    @Test
    void leftPressedDuringPauseDoesNotCountTowardsShakeEscape(@TempDir Path root) throws Exception {
        TestEnvironment.resetAll();
        var store = new GhostStore(root);
        var runtime = new TimeAttackRuntime(store, root.resolve("id"), () -> false);
        runtime.armForLaunch(new TimeAttackLaunchRequest("s3k", 1, 0, "sonic", List.of()));
        runtime.onLevelReady(new RunLevelStart(runtime.runSpec(), "fp", false, 4096, 1024, false));
        var keyboard = new InputHandler();
        var live = new Capture();
        // Check_LRControllerShake (sonic3k.asm:179972-179993) needs six alternating presses.
        // The first Left belongs to a paused poll, which takes no gameplay step.
        for (int i = 0; i < 8; i++) {
            if (i > 0) {
                boolean left = i % 2 == 1;
                keyboard.handleKeyEvent(left ? GLFW_KEY_RIGHT : GLFW_KEY_LEFT, GLFW_RELEASE);
                keyboard.handleKeyEvent(left ? GLFW_KEY_LEFT : GLFW_KEY_RIGHT, GLFW_PRESS);
            }
            if (i == 1) assertEquals(4, poll(keyboard).player1().pressedMask());
            var pad = poll(keyboard);
            assertTrue(runtime.admitStep(new Pad(pad, i == 1)));
            assertEquals(i < 7, live.step(pad), "live lock at " + i);
            runtime.afterStep(new RunStep(i, pad.player1().heldMask(), false,
                    new PlayerPose(160, 100, 0, false, false, 2, false), i == 7, -1, false));
        }
        var best = store.loadBest("s3k", 1, 0, "sonic").orElseThrow().header();
        var upload = store.findInputRecording(HexFormat.of().formatHex(best.inputRecordingHash())).orElseThrow();
        var recording = AttemptInputRecording.decodeChecked(upload);
        var replay = new Capture();
        assertEquals(8, recording.frameCount());
        for (int i = 0; i < recording.frameCount(); i++) {
            var pad = AttemptReplayHarness.replayInput(recording, i);
            assertEquals(i < 7, replay.step(LogicalInputSnapshot.ofPlayers(pad, PlayerInputState.neutral())),
                    "replay lock at " + i);
        }
    }

    private static final class Capture {
        private final TestablePlayableSprite player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        private final SpriteManager sprites = new SpriteManager();
        private final InputHandler input = new InputHandler();
        private final MegaChopperBadnikInstance chopper =
                new MegaChopperBadnikInstance(new ObjectSpawn(160, 100, 0, 0, 0, false, 0));
        private int tick;

        Capture() {
            AbstractObjectInstance.updateCameraBounds(0, 0, 319, 223, 0);
            player.setCentreX((short) 160);
            player.setCentreY((short) 100);
            chopper.setServices(new StubObjectServices() {
                @Override public SpriteManager spriteManager() { return sprites; }
                @Override public ObjectPlayerQuery playerQuery() { return new ObjectPlayerQuery(() -> player, List::of); }
            });
            chopper.update(tick++, player);
            chopper.refreshPostCameraRenderState();
            chopper.update(tick++, player);
            chopper.update(tick++, player);
            chopper.onTouchResponse(player, new TouchResponseResult(0x17, 20, 16, TouchCategory.SPECIAL), tick);
            chopper.update(tick++, player);
            assertTrue(player.isControlLocked());
        }

        boolean step(LogicalInputSnapshot pad) {
            input.setLogicalOverride(pad);
            sprites.update(input);
            chopper.update(tick++, player);
            return player.isControlLocked();
        }
    }
}
