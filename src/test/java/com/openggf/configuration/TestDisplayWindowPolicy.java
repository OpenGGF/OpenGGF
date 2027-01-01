package com.openggf.configuration;

import com.openggf.DisplayViewport;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TestDisplayWindowPolicy {

    @Test
    void bestFitUsesTheRenderedPixelShapeOnPhonesTabletsAndWideDisplays() {
        assertEquals(WidescreenAspect.NATIVE_4_3, DisplayWindowPolicy.bestFit(1920, 1440, false));
        assertEquals(WidescreenAspect.NATIVE_4_3, DisplayWindowPolicy.bestFit(900, 1200, false));
        assertEquals(WidescreenAspect.WIDE_16_10, DisplayWindowPolicy.bestFit(2560, 1600, false));
        assertEquals(WidescreenAspect.WIDE_16_9, DisplayWindowPolicy.bestFit(1920, 1080, false));
        assertEquals(WidescreenAspect.FILL_SCREEN, DisplayWindowPolicy.bestFit(2160, 1080, false));
        assertEquals(WidescreenAspect.FILL_SCREEN, DisplayWindowPolicy.bestFit(2340, 1080, false));
        assertEquals(WidescreenAspect.FILL_SCREEN, DisplayWindowPolicy.bestFit(2400, 1080, false));
        assertEquals(WidescreenAspect.SUPER_32_9, DisplayWindowPolicy.bestFit(3840, 1080, false));
        assertEquals(WidescreenAspect.NATIVE_4_3, DisplayWindowPolicy.bestFit(1200, 900, false));
        assertEquals(WidescreenAspect.WIDE_16_9, DisplayWindowPolicy.bestFit(1200, 900, true));
    }

    @Test
    void fillUsesTheAvailablePictureWithoutChangingTheWindow() {
        var fill = WidescreenAspect.FILL_SCREEN;
        assertEquals(new DisplayWindowPolicy.Resolved(496, 1600, 720),
                DisplayWindowPolicy.resolve(fill, true, 1600, 720));
        assertEquals(new DisplayViewport.Bounds(3, 0, 1594, 720),
                DisplayWindowPolicy.gameplayBounds(1600, 720, fill, false));
        assertEquals(496, DisplayWindowPolicy.fillWidth(2400, 1080, false));
        assertEquals(368, DisplayWindowPolicy.fillWidth(1300, 800, false));
        assertEquals(368, DisplayWindowPolicy.fillWidth(1340, 800, false));
        assertEquals(320, DisplayWindowPolicy.fillWidth(720, 1600, false));
        assertEquals(800, DisplayWindowPolicy.fillWidth(5000, 900, false));
        assertEquals(320, DisplayWindowPolicy.fillWidth(1920, 0, false));
        assertEquals(528, DisplayWindowPolicy.fillWidth(1600, 720, true));
        assertEquals(400, DisplayWindowPolicy.fillWidth(1200, 900, true));
    }

    @Test
    void integerKeepsWholePixelsWheneverTheNativePictureFits() {
        var fill = WidescreenAspect.FILL_SCREEN;
        assertEquals(new DisplayViewport.Bounds(7, 37, 480, 224),
                DisplayWindowPolicy.gameplayBounds(495, 298, fill, true));
        assertEquals(fill, DisplayWindowPolicy.bestFit(399, 224, true),
                "the guide must not recommend shrinking 400 pixels to 399");
        assertEquals(384, DisplayWindowPolicy.fillWidth(399, 224, true));
        assertEquals(400, DisplayWindowPolicy.fillWidth(399, 224, false));
        assertEquals(new DisplayViewport.Bounds(0, 0, 248, 112),
                DisplayWindowPolicy.gameplayBounds(248, 112, fill, true), "sub-native windows still scale down");
    }

    @Test
    void autosizeWidescreenDerivesWindowFromPixelWidth() {
        DisplayWindowPolicy.Resolved r =
                DisplayWindowPolicy.resolve(WidescreenAspect.WIDE_16_9, true, 640, 448);
        assertEquals(400, r.pixelWidth());
        assertEquals(800, r.windowWidth());
        assertEquals(448, r.windowHeight());
    }

    @Test
    void autosizeNativeIsUnchangedFromToday() {
        DisplayWindowPolicy.Resolved r =
                DisplayWindowPolicy.resolve(WidescreenAspect.NATIVE_4_3, true, 640, 448);
        assertEquals(320, r.pixelWidth());
        assertEquals(640, r.windowWidth());
        assertEquals(448, r.windowHeight());
    }

    @Test
    void autosizeAtNativePreservesCustomWindow() {
        // A user with a custom 1280x768 window at NATIVE_4_3 must NOT be stomped.
        DisplayWindowPolicy.Resolved r =
                DisplayWindowPolicy.resolve(WidescreenAspect.NATIVE_4_3, true, 1280, 768);
        assertEquals(320, r.pixelWidth());
        assertEquals(1280, r.windowWidth());
        assertEquals(768, r.windowHeight());
    }

    @Test
    void autosizeOffPreservesProvidedWindowButStillSetsPixelWidth() {
        DisplayWindowPolicy.Resolved r =
                DisplayWindowPolicy.resolve(WidescreenAspect.WIDE_16_9, false, 1024, 768);
        assertEquals(400, r.pixelWidth());
        assertEquals(1024, r.windowWidth());
        assertEquals(768, r.windowHeight());
    }

    @Test
    void autosizeWidescreenIsDataDrivenAcrossPresets() {
        DisplayWindowPolicy.Resolved r =
                DisplayWindowPolicy.resolve(WidescreenAspect.ULTRA_21_9, true, 640, 448);
        assertEquals(528, r.pixelWidth());
        assertEquals(1056, r.windowWidth());
        assertEquals(448, r.windowHeight());
    }
}
