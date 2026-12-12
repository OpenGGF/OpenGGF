package com.openggf;

import com.openggf.audio.synth.FmCoreSelection;
import com.openggf.configuration.SettingTiming;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.InputHandler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_F;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_F8;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_CONTROL;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_SHIFT;

class TestFmCoreToggleDebugShortcut {

    @TempDir
    Path tempDir;

    @Test
    void defaultsToUnboundAndAppliesImmediately() {
        SonicConfigurationService config = SonicConfigurationService.createStandalone(tempDir);
        assertEquals("", config.getString(SonicConfiguration.AUDIO_FM_CORE_TOGGLE_KEY));
        assertFalse(config.getKeyChord(SonicConfiguration.AUDIO_FM_CORE_TOGGLE_KEY).isBound());
        assertEquals(SettingTiming.NOW, SettingTiming.of(SonicConfiguration.AUDIO_FM_CORE_TOGGLE_KEY));

        InputHandler input = new InputHandler();
        input.handleKeyEvent(GLFW_KEY_F8, 1);
        assertNull(GameLoopDebugShortcuts.handleFmCoreToggleShortcut(input, config));
        assertEquals("fast", config.getString(SonicConfiguration.AUDIO_FM_CORE));
    }

    @Test
    void plainKeyBindingFlipsFastAndAccurateLive() {
        SonicConfigurationService config = SonicConfigurationService.createStandalone(tempDir);
        config.setConfigValue(SonicConfiguration.AUDIO_FM_CORE_TOGGLE_KEY, "F8");
        InputHandler input = new InputHandler();

        input.handleKeyEvent(GLFW_KEY_F8, 1);
        assertEquals(FmCoreSelection.ACCURATE,
                GameLoopDebugShortcuts.handleFmCoreToggleShortcut(input, config));
        assertEquals("accurate", config.getString(SonicConfiguration.AUDIO_FM_CORE));

        // Held key on the next frame must not re-trigger.
        input.update();
        assertNull(GameLoopDebugShortcuts.handleFmCoreToggleShortcut(input, config));
        assertEquals("accurate", config.getString(SonicConfiguration.AUDIO_FM_CORE));

        // Release and press again flips back to fast.
        input.handleKeyEvent(GLFW_KEY_F8, 0);
        input.update();
        input.handleKeyEvent(GLFW_KEY_F8, 1);
        assertEquals(FmCoreSelection.FAST,
                GameLoopDebugShortcuts.handleFmCoreToggleShortcut(input, config));
        assertEquals("fast", config.getString(SonicConfiguration.AUDIO_FM_CORE));
    }

    @Test
    void chordBindingRequiresExactModifiers() {
        SonicConfigurationService config = SonicConfigurationService.createStandalone(tempDir);
        config.setConfigValue(SonicConfiguration.AUDIO_FM_CORE_TOGGLE_KEY, "CTRL+SHIFT+F");
        InputHandler input = new InputHandler();

        // Plain F must not fire.
        input.handleKeyEvent(GLFW_KEY_F, 1);
        assertNull(GameLoopDebugShortcuts.handleFmCoreToggleShortcut(input, config));
        assertEquals("fast", config.getString(SonicConfiguration.AUDIO_FM_CORE));

        // Release F, hold Ctrl+Shift, press F -> fires.
        input.handleKeyEvent(GLFW_KEY_F, 0);
        input.update();
        input.handleKeyEvent(GLFW_KEY_LEFT_CONTROL, 1);
        input.handleKeyEvent(GLFW_KEY_LEFT_SHIFT, 1);
        input.handleKeyEvent(GLFW_KEY_F, 1);
        assertEquals(FmCoreSelection.ACCURATE,
                GameLoopDebugShortcuts.handleFmCoreToggleShortcut(input, config));
        assertEquals("accurate", config.getString(SonicConfiguration.AUDIO_FM_CORE));
    }
}
