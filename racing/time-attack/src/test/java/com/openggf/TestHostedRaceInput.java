package com.openggf;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.GamepadStateSource;
import com.openggf.control.InputHandler;
import com.openggf.control.InputHandlerInternalAccess;
import com.openggf.control.PhysicalGamepad;
import com.openggf.control.PlayerInputState;
import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.mods.run.RunEndReason;
import com.openggf.mods.run.RunLevelStart;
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
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

class TestHostedRaceInput {
    private static final class Pad implements GamepadStateSource {
        final boolean[] buttons = new boolean[15];

        @Override public List<DeviceState> pollDevices() {
            return List.of(DeviceState.connected(3, "Xbox", buttons.clone(), new float[]{0, 0, 0, 0, -1, -1}));
        }
    }

    private final List<PlayerInputState> live = new ArrayList<>();

    @AfterEach void clear() { SessionManager.clear(); }

    @Test
    void recordsRepressAcrossPauseAndPadShortcutAliases(@TempDir Path root) throws Exception {
        TestEnvironment.resetAll();
        var config = SonicConfigurationService.createStandalone();
        config.setConfigValue(SonicConfiguration.CONTROLLER_ENABLED, true);
        config.setConfigValue(SonicConfiguration.CONTROLLER_PLAYER1, "auto");
        config.setConfigValue(SonicConfiguration.RIGHT, config.getInt(SonicConfiguration.DEBUG_MODE_KEY));
        config.setConfigValue(SonicConfiguration.P1_A, config.getInt(SonicConfiguration.FRAME_STEP_KEY));
        var pad = new Pad();
        var input = new InputHandler(InputBindingFactory.supplier(config), pad);
        var host = new HostedRunController(config);
        var store = new GhostStore(root);
        var runtime = new TimeAttackRuntime(store, root.resolve("id"), () -> false);
        runtime.armForLaunch(new TimeAttackLaunchRequest("s3k", 1, 0, "sonic", List.of()));
        GameServices.sprites().addSprite(new TestablePlayableSprite("sonic", (short) 160, (short) 100));
        host.begin(runtime.runSpec(), runtime);
        runtime.onLevelReady(new RunLevelStart(runtime.runSpec(), "fp", false, 4096, 1024, false));

        input.handleKeyEvent(GLFW_KEY_LEFT, GLFW_PRESS);
        step(input, host);
        host.suspendInput();
        input.handleKeyEvent(GLFW_KEY_LEFT, GLFW_RELEASE);
        try (var pass = InputHandlerInternalAccess.openInputPass(input)) {
            input.refreshLogicalSnapshot();
            input.update(); // Release while paused. No host step.
        }
        input.handleKeyEvent(GLFW_KEY_LEFT, GLFW_PRESS);
        step(input, host);
        assertEquals(4, live.get(1).pressedMask());
        input.handleKeyEvent(GLFW_KEY_LEFT, GLFW_RELEASE);
        // InputHandler.isKeyPressed substitutes Y and RB for shortcut keys. When
        // gameplay bindings share those keys, these edges have no keyboard hold.
        pad.buttons[PhysicalGamepad.BUTTON_Y] = true;
        pad.buttons[PhysicalGamepad.BUTTON_RIGHT_BUMPER] = true;
        step(input, host);
        step(input, host);
        assertTrue(live.stream().anyMatch(p -> p.heldMask() == 0 && p.pressedMask() == 0x18));
        GameServices.gameState().setEndOfLevelActive(true);
        step(input, host);
        host.end(RunEndReason.LEFT);

        var best = store.loadBest("s3k", 1, 0, "sonic").orElseThrow().header();
        var upload = store.findInputRecording(HexFormat.of().formatHex(best.inputRecordingHash())).orElseThrow();
        var recording = AttemptInputRecording.decodeChecked(upload);
        assertEquals(live.size(), recording.frameCount());
        for (int i = 0; i < live.size(); i++) {
            assertEquals(live.get(i).heldMask(), recording.heldMaskAt(i), "hold at " + i);
            assertEquals(live.get(i).pressedMask(), recording.pressedMaskAt(i), "press at " + i);
        }
    }

    private void step(InputHandler input, HostedRunController host) {
        input.pollPhysicalGamepads();
        try (var pass = InputHandlerInternalAccess.openInputPass(input)) {
            input.refreshLogicalSnapshot();
            assertTrue(host.admitStep(input));
            host.beforeStep(input);
            live.add(input.logical().player1());
            host.afterStep();
            input.update();
        }
    }
}
