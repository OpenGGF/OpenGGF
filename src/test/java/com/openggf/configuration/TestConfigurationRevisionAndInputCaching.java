package com.openggf.configuration;

import com.openggf.InputBindingFactory;
import com.openggf.control.GamepadStateSource;
import com.openggf.control.InputBindings;
import com.openggf.control.InputHandler;
import com.openggf.control.PhysicalInput;
import com.openggf.control.PhysicalInputEvent;
import com.openggf.control.TouchControlContext;
import com.openggf.control.TouchControls;
import com.openggf.platform.HostWindow;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pins same-frame visibility for revision-cached configuration lookups,
 * InputBindingFactory caching, and controller plug/unplug/touch handoff.
 */
class TestConfigurationRevisionAndInputCaching {

    @Test
    void everyMutationPathAdvancesRevisionAndUpdatesAllResolvedGettersImmediately(@TempDir Path tempDir)
            throws Exception {
        SonicConfigurationService config = SonicConfigurationService.createStandalone(tempDir);
        long rev0 = ConfigurationInternalAccess.revision(config);

        // Prime all caches.
        String origLang = config.getString(SonicConfiguration.UI_LANGUAGE);
        double origDeadzone = config.getDouble(SonicConfiguration.CONTROLLER_DEADZONE);
        int origUp = config.getInt(SonicConfiguration.UP);
        boolean origRewind = config.getBoolean(SonicConfiguration.LIVE_REWIND_ENABLED);
        assertEquals(origLang, config.getString(SonicConfiguration.UI_LANGUAGE));
        assertEquals(origDeadzone, config.getDouble(SonicConfiguration.CONTROLLER_DEADZONE));
        assertEquals(origUp, config.getInt(SonicConfiguration.UP));
        assertEquals(origRewind, config.getBoolean(SonicConfiguration.LIVE_REWIND_ENABLED));

        // setConfigValue
        config.setConfigValue(SonicConfiguration.CONTROLLER_DEADZONE, 0.42d);
        long rev1 = ConfigurationInternalAccess.revision(config);
        assertTrue(rev1 > rev0);
        assertEquals(0.42d, config.getDouble(SonicConfiguration.CONTROLLER_DEADZONE));

        // Cross-key dependency: REWIND_BUDGET_SCOPE = "off" disables LIVE_REWIND_ENABLED
        config.setConfigValue(SonicConfiguration.LIVE_REWIND_ENABLED, true);
        config.setConfigValue(SonicConfiguration.REWIND_BUDGET_SCOPE, "act");
        assertTrue(config.getBoolean(SonicConfiguration.LIVE_REWIND_ENABLED));
        config.setConfigValue(SonicConfiguration.REWIND_BUDGET_SCOPE, "off");
        assertFalse(config.getBoolean(SonicConfiguration.LIVE_REWIND_ENABLED));

        // Cross-key dependency: FPS = "AUTO" follows REGION
        config.setConfigValue(SonicConfiguration.FPS, "AUTO");
        config.setConfigValue(SonicConfiguration.REGION, "NTSC");
        assertEquals(60, config.getInt(SonicConfiguration.FPS));
        config.setConfigValue(SonicConfiguration.REGION, "PAL");
        assertEquals(50, config.getInt(SonicConfiguration.FPS));

        // Session override + clearSessionOverride + clearSessionOverrides
        long revBeforeOverride = ConfigurationInternalAccess.revision(config);
        config.setSessionOverride(SonicConfiguration.UI_LANGUAGE, "fr");
        assertTrue(ConfigurationInternalAccess.revision(config) > revBeforeOverride);
        assertEquals("fr", config.getString(SonicConfiguration.UI_LANGUAGE));
        config.clearSessionOverride(SonicConfiguration.UI_LANGUAGE);
        assertEquals(origLang, config.getString(SonicConfiguration.UI_LANGUAGE));

        config.setSessionOverride(SonicConfiguration.UP, GLFW.GLFW_KEY_W);
        assertEquals(GLFW.GLFW_KEY_W, config.getInt(SonicConfiguration.UP));
        config.clearSessionOverrides();
        assertEquals(origUp, config.getInt(SonicConfiguration.UP));

        // applySettings (used by settings menus / Android settings)
        long revBeforeApply = ConfigurationInternalAccess.revision(config);
        config.applySettings(Map.of(
                SonicConfiguration.REWIND_BUDGET_SCOPE, "zone",
                SonicConfiguration.CONTROLLER_DEADZONE, 0.35d));
        assertTrue(ConfigurationInternalAccess.revision(config) > revBeforeApply);
        assertEquals("zone", config.getString(SonicConfiguration.REWIND_BUDGET_SCOPE));
        assertTrue(config.getBoolean(SonicConfiguration.LIVE_REWIND_ENABLED));
        assertEquals(0.35d, config.getDouble(SonicConfiguration.CONTROLLER_DEADZONE));

        // resolveDisplayAspect
        config.setConfigValue(SonicConfiguration.DISPLAY_ASPECT, "WIDE_16_9");
        long revBeforeAspect = ConfigurationInternalAccess.revision(config);
        config.resolveDisplayAspect();
        assertTrue(ConfigurationInternalAccess.revision(config) > revBeforeAspect);
        assertEquals(400, config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS));

        // resetToDefaults
        long revBeforeReset = ConfigurationInternalAccess.revision(config);
        config.resetToDefaults();
        assertTrue(ConfigurationInternalAccess.revision(config) > revBeforeReset);
        assertEquals(320, config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS));
    }

    @Test
    void inputBindingSupplierReusesUnchangedAndReflectsRebindSameFrame(@TempDir Path tempDir) {
        SonicConfigurationService config = SonicConfigurationService.createStandalone(tempDir);
        var supplier = InputBindingFactory.supplier(config);

        InputBindings first = supplier.get();
        InputBindings second = supplier.get();
        assertSame(first, second, "unchanged revision reuses InputBindings instance");

        config.setConfigValue(SonicConfiguration.P1_A, GLFW.GLFW_KEY_K);
        InputBindings afterRebind = supplier.get();
        assertNotSame(first, afterRebind);
        assertEquals(GLFW.GLFW_KEY_K, afterRebind.p1A());
        assertSame(afterRebind, supplier.get());

        config.setSessionOverride(SonicConfiguration.CONTROLLER_ENABLED, false);
        InputBindings afterOverride = supplier.get();
        assertFalse(afterOverride.controllerEnabled());
    }

    @Test
    void touchAndSimultaneousHardwarePadsPlugUnplugPreserveSceneEventsAndMappings(@TempDir Path tempDir) {
        SonicConfigurationService config = SonicConfigurationService.createStandalone(tempDir);
        config.setConfigValue(SonicConfiguration.CONTROLLER_ENABLED, true);

        AtomicReference<List<GamepadStateSource.DeviceState>> hw = new AtomicReference<>(List.of());
        TouchControls touch = new TouchControls(hw::get);
        touch.context(TouchControlContext.GAMEPLAY);
        InputHandler input = new InputHandler(InputBindingFactory.supplier(config), touch);

        // Steady-state touch idle: multiple polls produce no spurious events.
        input.pollPhysicalGamepads();
        input.refreshLogicalSnapshot();
        input.capturePhysicalInput();
        input.update();

        input.pollPhysicalGamepads();
        input.refreshLogicalSnapshot();
        PhysicalInput steady = input.capturePhysicalInput();
        assertTrue(steady.events().isEmpty());
        assertEquals(1, steady.gamepads().size(), "touch virtual pad is present");
        input.update();

        // Tap touch jump: takes effect immediately on the same frame.
        var layout = TouchControls.Layout.fit(800, 448, 0, 800, 448, new HostWindow.Insets(0, 0, 0, 0), 0, true);
        touch.touch(1, HostWindow.TouchAction.DOWN, layout, layout.jump().x(), layout.jump().y(), false);
        input.pollPhysicalGamepads();
        input.refreshLogicalSnapshot();
        assertTrue(input.logical().player1().actionHeld(com.openggf.control.PlayerInputState.Action.A));
        touch.touch(1, HostWindow.TouchAction.UP, layout, layout.jump().x(), layout.jump().y(), false);
        input.update();

        // Plug in two simultaneous hardware pads: P1 presses Right, P2 presses Left.
        boolean[] p1Buttons = new boolean[15];
        p1Buttons[GLFW.GLFW_GAMEPAD_BUTTON_DPAD_RIGHT] = true;
        boolean[] p2Buttons = new boolean[15];
        p2Buttons[GLFW.GLFW_GAMEPAD_BUTTON_DPAD_LEFT] = true;
        var pad1 = GamepadStateSource.DeviceState.connected(0, "Xbox Controller", p1Buttons, 0, 0);
        var pad2 = GamepadStateSource.DeviceState.connected(1, "DualSense Wireless Controller", p2Buttons, 0, 0);
        // Mutable list verifies defensive copy safety when hardware list is mutated later.
        List<GamepadStateSource.DeviceState> mutable = new ArrayList<>(List.of(pad1, pad2));
        hw.set(mutable);

        input.pollPhysicalGamepads();
        input.refreshLogicalSnapshot();
        assertTrue((input.logical().player1().heldMask() & com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT) != 0);
        assertTrue((input.logical().player2().heldMask() & com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_LEFT) != 0);
        input.capturePhysicalInput();
        input.update();

        // Press A on P1 while P2 stays held: scene event fires for button A on device 0.
        boolean[] p1ButtonsA = p1Buttons.clone();
        p1ButtonsA[GLFW.GLFW_GAMEPAD_BUTTON_A] = true;
        mutable.set(0, GamepadStateSource.DeviceState.connected(0, "Xbox Controller", p1ButtonsA, 0, 0));
        input.pollPhysicalGamepads();
        input.refreshLogicalSnapshot();
        PhysicalInput withPress = input.capturePhysicalInput();
        assertTrue(withPress.events().stream().anyMatch(e ->
                e.kind() == PhysicalInputEvent.Kind.BUTTON && e.deviceId() == 0
                        && e.code() == GLFW.GLFW_GAMEPAD_BUTTON_A && e.pressed()));
        input.update();

        // Unplug both hardware pads: disconnect events fire and touch pad resumes.
        hw.set(List.of());
        input.pollPhysicalGamepads();
        input.refreshLogicalSnapshot();
        PhysicalInput unplugged = input.capturePhysicalInput();
        assertTrue(unplugged.events().stream().anyMatch(e ->
                e.kind() == PhysicalInputEvent.Kind.BUTTON && e.deviceId() == 0 && !e.pressed()));
        assertTrue(unplugged.events().stream().anyMatch(e ->
                e.kind() == PhysicalInputEvent.Kind.BUTTON && e.deviceId() == 1 && !e.pressed()));
        assertEquals(0, input.logical().player1().heldMask() & com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT);
        assertEquals(0, input.logical().player2().heldMask() & com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_LEFT);
        assertEquals(1, unplugged.gamepads().size(), "touch virtual pad returns after hardware unplug");
        input.update();
    }
}
