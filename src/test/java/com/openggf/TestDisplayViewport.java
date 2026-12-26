package com.openggf;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TestDisplayViewport {
    @Test void maximizedDesktopUsesSquareIntegerPixelsAndCenteredBorders() {
        assertEquals(new DisplayViewport.Bounds(320, 92, 1280, 896),
                DisplayViewport.fit(1920, 1080, 320, 224, true));
        assertEquals(new DisplayViewport.Bounds(480, 72, 2880, 2016),
                DisplayViewport.fit(3840, 2160, 320, 224, true));
    }
    @Test void fitUsesAvailableHeightWithoutStretching() {
        var bounds = DisplayViewport.fit(1920, 1080, 320, 224, false);
        assertEquals(1080, bounds.height());
        assertEquals(1542, bounds.width());
        assertEquals(189, bounds.x());
        assertEquals(0, bounds.y());
        assertTrue(Math.abs(bounds.width() / 320.0 - bounds.height() / 224.0) < 1.0 / 224);
    }
    @Test void phoneFitsTheFullFramebufferHeightWithBalancedPixels() {
        assertEquals(new DisplayViewport.Bounds(236, 0, 1928, 1080),
                DisplayViewport.fitEdgeToEdge(2400, 1080, 400, 224, false));
        assertEquals(new DisplayViewport.Bounds(0, 2, 1920, 1075),
                DisplayViewport.fitEdgeToEdge(1920, 1080, 400, 224, false));
    }
    @Test void narrowAndSubNativeWindowsDoNotCrop() {
        assertEquals(new DisplayViewport.Bounds(0, 30, 200, 140),
                DisplayViewport.fit(200, 200, 320, 224, true));
        assertEquals(new DisplayViewport.Bounds(0, 388, 800, 224),
                DisplayViewport.fit(800, 1000, 800, 224, true));
    }
    @Test void minimizedWindowHasEmptyViewport() {
        assertEquals(new DisplayViewport.Bounds(0, 0, 0, 0), DisplayViewport.fit(0, 0, 320, 224, true));
    }
    @Test void safeAreaCentersOnDisplayUnlessInsetIntersects() {
        var asymmetric = new com.openggf.platform.HostWindow.Insets(108, 96, 36, 34);
        var bounds = DisplayViewport.fitInSafeArea(1600, 720, asymmetric, 400, 224, false, true);
        // 590px usable height at 400:224 => 1053x590; centred x = (1600 - 1053) / 2 = 273, well inside [108, 1564].
        assertEquals(new DisplayViewport.Bounds(273, 34, 1053, 590), bounds);

        // When a deep left cutout pushes past the centred left edge, clamp minimally to safe.left().
        var deepCutout = new com.openggf.platform.HostWindow.Insets(400, 0, 0, 0);
        var clamped = DisplayViewport.fitInSafeArea(1600, 720, deepCutout, 400, 224, false, true);
        assertEquals(new DisplayViewport.Bounds(400, 24, 1200, 672), clamped);
    }
    @Test void menuLogicalWidthWidensOnWideScreensWithoutShrinkingHeight() {
        assertEquals(400, DisplayViewport.menuLogicalWidth(
                1600, 720, new com.openggf.platform.HostWindow.Insets(108, 96, 36, 34), 320, 224));
        assertEquals(352, DisplayViewport.menuLogicalWidth(
                1280, 800, new com.openggf.platform.HostWindow.Insets(48, 32, 0, 24), 320, 224));
        assertEquals(352, DisplayViewport.menuLogicalWidth(
                1340, 800, new com.openggf.platform.HostWindow.Insets(48, 32, 0, 24), 320, 224));
        assertEquals(400, DisplayViewport.menuLogicalWidth(
                2400, 1080, new com.openggf.platform.HostWindow.Insets(110, 0, 32, 48), 320, 224));
        assertEquals(400, DisplayViewport.menuLogicalWidth(
                3200, 1440, new com.openggf.platform.HostWindow.Insets(140, 0, 40, 64), 320, 224));
        assertEquals(320, DisplayViewport.menuLogicalWidth(
                640, 480, com.openggf.platform.HostWindow.Insets.NONE, 320, 224));
    }
}
