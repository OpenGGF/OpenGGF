package com.openggf;

import com.openggf.graphics.DisplayHotkeyNotice;
import com.openggf.graphics.color.DisplayColorProfile;
import com.openggf.graphics.shaderlib.DisplayShaderPresetRef;
import com.openggf.i18n.UiMessages;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Display hotkey facts from graphics become complete catalog toasts; the shader file name stays exact. */
class TestDisplayHotkeyToasts {
    @BeforeEach @AfterEach void english() { UiMessages.selectLanguage("en"); }

    @Test
    void everyNoticeFormatsAsOneCompleteMessage() {
        var crt = new DisplayShaderPresetRef(DisplayShaderPresetRef.Kind.GLSLP, "crt/crt-easymode.glslp",
                Path.of("crt/crt-easymode.glslp"));
        assertEquals("Interpolation: On", DisplayHotkeyToasts.format(new DisplayHotkeyNotice.Interpolation(true)));
        assertEquals("Interpolation: Off", DisplayHotkeyToasts.format(new DisplayHotkeyNotice.Interpolation(false)));
        assertEquals("Colour: Mega Drive analogue",
                DisplayHotkeyToasts.format(new DisplayHotkeyNotice.ColorProfile(DisplayColorProfile.MD_ANALOG)));
        for (DisplayColorProfile profile : DisplayColorProfile.values())
            assertFalse(DisplayHotkeyToasts.format(new DisplayHotkeyNotice.ColorProfile(profile)).isBlank(), profile.name());
        assertEquals("Shader: crt-easymode", DisplayHotkeyToasts.format(new DisplayHotkeyNotice.Shader(crt, false)));
        assertEquals("Shader failed: crt-easymode", DisplayHotkeyToasts.format(new DisplayHotkeyNotice.Shader(crt, true)));
        assertEquals("Shader: Off", DisplayHotkeyToasts.format(
                new DisplayHotkeyNotice.Shader(DisplayShaderPresetRef.OFF, false)));
    }

    @Test
    void heldToastReusesItsTextUntilTheNoticeChanges() {
        var toasts = new DisplayHotkeyToasts();
        var on = new DisplayHotkeyNotice.Interpolation(true);
        String first = toasts.text(on);
        assertSame(first, toasts.text(on));
        assertEquals("Interpolation: Off", toasts.text(new DisplayHotkeyNotice.Interpolation(false)));
        assertNull(toasts.text(null));
    }
}
