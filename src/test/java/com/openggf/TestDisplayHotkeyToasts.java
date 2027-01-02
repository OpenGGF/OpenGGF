package com.openggf;

import com.openggf.graphics.DisplayHotkeyNotice;
import com.openggf.graphics.PixelFontTextRenderer;
import com.openggf.graphics.color.DisplayColorProfile;
import com.openggf.graphics.shaderlib.DisplayShaderPresetRef;
import com.openggf.i18n.UiMessages;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

/** Display hotkey facts from graphics become complete catalog toasts; the shader file name stays exact. */
class TestDisplayHotkeyToasts {
    @BeforeEach @AfterEach void english() { UiMessages.selectLanguage("en"); }

    @Test
    void affectedDriverLogsTheBuildAndShowsOneTimedWarningStartingAtFirstDraw() {
        var now = new AtomicLong();
        var toasts = new DisplayHotkeyToasts(now::get);
        var warnings = new ArrayList<String>();
        DisplayDriverDiagnostics.warnIfAffected("Windows 10", "Intel(R) HD Graphics 4000",
                "4.0.0 - Build 10.18.10.4885", warnings::add, toasts);
        assertEquals(1, warnings.size());
        assertTrue(warnings.getFirst().contains("10.18.10.4885"));
        assertTrue(warnings.getFirst().contains("15.33.47.5059"));

        now.set(TimeUnit.SECONDS.toNanos(30));
        String warning = toasts.text(null);
        assertEquals("Update Intel GPU driver to 10.18.10.5059+", warning);
        assertTrue(PixelFontTextRenderer.compactMenu().measureWidth(warning) <= 320 - 8);
        now.addAndGet(TimeUnit.SECONDS.toNanos(8) - 1);
        assertSame(warning, toasts.text(null));
        now.incrementAndGet();
        assertNull(toasts.text(null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"10.18.10.5058", "15.33.4653", "15.33.45.4653", "15.33.45.64.4653"})
    void displayHotkeyReplacesTheStartupWarning(String build) {
        var toasts = new DisplayHotkeyToasts();
        DisplayDriverDiagnostics.warnIfAffected("Windows 10", "Intel HD Graphics 2500",
                "4.0.0 - Build " + build, unused -> { }, toasts);
        assertNotNull(toasts.text(null));
        assertEquals("Interpolation: On", toasts.text(new DisplayHotkeyNotice.Interpolation(true)));
        assertNull(toasts.text(null));
    }

    @ParameterizedTest
    @CsvSource({
            "Windows 10, Intel(R) HD Graphics 4000, 4.0.0 - Build 10.18.10.5059",
            "Windows 10, Intel(R) HD Graphics 4000, 4.0.0 - Build 10.18.10.5161",
            "Windows 10, Intel(R) HD Graphics 4000, 4.0.0 - Build 15.33.47.5059",
            "Windows 10, Intel(R) HD Graphics 4400, 4.3.0 - Build 10.18.10.4653",
            "Windows 10, Intel(R) HD Graphics 4000, 4.0.0 - Build 10.18.14.4653",
            "Windows 10, Intel(R) HD Graphics 4000, 4.0.0 - Build 10.18.10.46531",
            "Windows 10, Intel(R) HD Graphics 4000, 4.0.0",
            "Windows 10, Intel(R) HD Graphics 4000,",
            "Windows 10, , 4.0.0 - Build 10.18.10.4653",
            "Windows 11, Intel(R) HD Graphics 4000, 4.0.0 - Build 10.18.10.4653",
            "Linux, Intel(R) HD Graphics 4000, 4.0.0 - Build 10.18.10.4653",
            "Mac OS X, Intel HD Graphics 4000, 4.1 INTEL-18.7.4"
    })
    void otherDriversAndUnknownBuildsStayQuiet(String os, String renderer, String version) {
        var toasts = new DisplayHotkeyToasts(() -> fail("Idle toasts must not poll the clock"));
        DisplayDriverDiagnostics.warnIfAffected(os, renderer, version, message -> fail(message), toasts);
        assertNull(toasts.text(null));
    }

    @Test
    void everyNoticeFormatsAsOneCompleteMessage() {
        var crt = new DisplayShaderPresetRef(DisplayShaderPresetRef.Kind.GLSLP, "crt/crt-easymode.glslp",
                Path.of("crt/crt-easymode.glslp"));
        assertEquals("Interpolation: On", DisplayHotkeyToasts.format(new DisplayHotkeyNotice.Interpolation(true)));
        assertEquals("Interpolation: Off", DisplayHotkeyToasts.format(new DisplayHotkeyNotice.Interpolation(false)));
        assertEquals("Special stage: Original", DisplayHotkeyToasts.format(new DisplayHotkeyNotice.SpecialStage("ORIGINAL")));
        assertEquals("Special stage: 3D (H)", DisplayHotkeyToasts.format(new DisplayHotkeyNotice.SpecialStage("3D_HIGH")));
        assertEquals("Special stage: Modern", DisplayHotkeyToasts.format(new DisplayHotkeyNotice.SpecialStage("MODERN")));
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
