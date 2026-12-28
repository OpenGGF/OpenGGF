package com.openggf.game;

import com.openggf.graphics.OrthoMatrix;
import com.openggf.graphics.TitleScreenArt;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.graphics.TexturedQuadRenderer;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import static com.openggf.platform.gl.GL.*;
import static org.junit.jupiter.api.Assertions.*;

@Isolated
class TestMasterTitleAnimationPixels {
    @Test
    void smoothHeaderAndPixelFlightAnimateAtNativeAndWideSizes() throws Exception {
        try (var context = PresentationOffscreenTestContext.openConfigured(640, 448,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            var renderer = new TexturedQuadRenderer();
            renderer.init();
            var art = new TitleScreenArt();
            try {
                art.initialize();
                glEnable(GL_BLEND);
                glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
                glClearColor(0, 0, 0, 1);
                glViewport(0, 0, 320, 224);
                renderer.setProjectionMatrix(OrthoMatrix.ortho2D(0, 320, 0, 224));
                var start = header(renderer, art, 0);
                var idle = header(renderer, art, 2);
                var wag = header(renderer, art, 3);
                assertTrue(changed(start, idle, 8, 16) > 8, "quills spin in");
                assertTrue(changed(start, idle, 85, 99) > 20, "tails spring out");
                assertTrue(changed(idle, wag, 8, 16) > 0);
                assertTrue(changed(idle, wag, 85, 99) > 0);
                assertEquals(0, changed(start, wag, 30, 73), "central letters stay still");
                assertArrayEquals(idle.pixels(), header(renderer, art, 6).pixels());
                glViewport(0, 0, 640, 448);
                // At idle keys 6 and 15 of the README SVG the two outer tips bend in opposite directions.
                var apart = header2x(renderer, art, 6);
                var together = header2x(renderer, art, 15);
                assertTrue(tipY(apart, 6) + 1 < tipY(together, 6), "upper quill moves down");
                assertTrue(tipY(apart, 26) > tipY(together, 26) + 1, "lower quill moves up");
                assertTrue(splitPixels(together) > 100,
                        "smooth logo edges resolve extra detail at 2x");
                art.drawScreensaver(renderer, 320, 0);
                assertEquals(0, splitPixels(ScreenshotCapture.captureFramebuffer(640, 448)),
                        "the entire saver stays on the native grid at 2x");

                for (int width : new int[]{320, 528}) {
                    glViewport(0, 0, width, 224);
                    renderer.setProjectionMatrix(OrthoMatrix.ortho2D(0, width, 0, 224));
                    art.drawScreensaver(renderer, width, 0);
                    var first = ScreenshotCapture.captureFramebuffer(width, 224);
                    int white = 0, gold = 0;
                    for (int pixel : first.pixels()) {
                        int r = pixel >> 16 & 255, g = pixel >> 8 & 255, b = pixel & 255;
                        if (r > 225 && g > 225 && b > 225) white++;
                        if (r > 225 && g > 150 && b < 100) gold++;
                    }
                    assertTrue(white > 150 && gold > 80, "both O and F are visible");
                    art.drawScreensaver(renderer, width, 1.0 / 6);
                    var down = ScreenshotCapture.captureFramebuffer(width, 224);
                    // The foreground O has moved eight pixels right during the downstroke.
                    assertTrue(wingY(first, 48, 70) + 6 < wingY(down, 56, 78), "left wing flaps");
                    assertTrue(wingY(first, 110, 127) + 6 < wingY(down, 118, 135), "right wing flaps");
                    art.drawScreensaver(renderer, width, 1);
                    var second = ScreenshotCapture.captureFramebuffer(width, 224);
                    assertTrue(changed(first, second, 0, width) > 1000);
                    if (width == 528) {
                        checkSuperFlight(renderer, art);
                    } else {
                        // The golden O is 88 pixels past the edge, but its last echo is still visible.
                        art.drawScreensaver(renderer, width, 5 * 320.0 / 49);
                        assertTrue(rimContrast(ScreenshotCapture.captureFramebuffer(width, 224), 300, 102) > 25,
                                "the trail crosses the edge after the Super O");
                    }
                    assertEquals(GL_NO_ERROR, glGetError());
                }
            } finally {
                art.cleanup();
                renderer.cleanup();
            }
        }
    }

    private double wingY(RgbaImage image, int left, int right) {
        int sum = 0, count = 0;
        for (int y = 48; y < 104; y++) {
            for (int x = left; x < right; x++) {
                int rgb = image.argb(x, y);
                if ((rgb >> 16 & 255) > 155 && (rgb & 255) > 210) {
                    sum += y;
                    count++;
                }
            }
        }
        // Ignore isolated stars. A missing wing has no centre and cannot pass the motion check.
        return count < 24 ? Double.NaN : (double) sum / count;
    }

    private void checkSuperFlight(TexturedQuadRenderer renderer, TitleScreenArt art) {
        // At 528 pixels wide the previous O is still visible as the next one enters.
        int sightings = 0;
        for (int pass = 0; pass < 9; pass++) {
            art.drawScreensaver(renderer, 528, pass * 320.0 / 49);
            var picture = ScreenshotCapture.captureFramebuffer(528, 224);
            if (yellow(picture, 0, 160, 110) == 0) continue;
            sightings++;
            assertTrue(Double.isNaN(wingY(picture, 48, 70)) && Double.isNaN(wingY(picture, 110, 127)),
                    "the Super O glides without wings");
            assertEquals(0, yellow(picture, 0, 160, 32), "short crest stays close to the rim");
            assertTrue(yellow(picture, 0, 160, 42) > 30, "quills curl up above the O");
            assertEquals(0, yellow(picture, 320, 528, 224), "the neighbouring O is blue");
            art.drawScreensaver(renderer, 528, (pass + 1) * 320.0 / 49);
            var later = ScreenshotCapture.captureFramebuffer(528, 224);
            assertTrue(yellow(later, 320, 528, 224) > 400, "same O stays gold past the native edge");
            // The three earlier positions along the glide are all visible together here.
            int near = rimContrast(later, 372, 109);
            int middle = rimContrast(later, 336, 102);
            int far = rimContrast(later, 300, 102);
            assertTrue(near > middle && middle > far && far > 25, "each hollow echo fades with distance");
            assertTrue(rimContrast(picture, 16, 57) > 60 && rimContrast(later, 16, 57) < 20,
                    "only the golden O leaves an echo behind it");
        }
        assertEquals(1, sightings, "only one Super O in nine foreground flights");
    }

    // Compare the lower rim to the sky in the hole. Average over 4x4 to ignore individual stars.
    private int rimContrast(RgbaImage image, int centreX, int centreY) {
        int sum = 0;
        for (int y = centreY - 2; y < centreY + 2; y++) {
            for (int x = centreX - 2; x < centreX + 2; x++) {
                sum += (image.argb(x, y + 8) >> 16 & 255) - (image.argb(x, y) >> 16 & 255);
            }
        }
        return sum / 16;
    }

    private int yellow(RgbaImage image, int left, int right, int bottom) {
        int count = 0;
        for (int y = 0; y < bottom; y++) {
            for (int x = left; x < right; x++) {
                // The F's rotor is a darker gold.
                if ((image.argb(x, y) & 0xffffff) == 0xffe211) count++;
            }
        }
        return count;
    }

    private RgbaImage header(TexturedQuadRenderer renderer, TitleScreenArt art, long seconds) {
        glClear(GL_COLOR_BUFFER_BIT);
        art.drawLogo(renderer, 100, seconds * 1_000_000_000L);
        return ScreenshotCapture.captureFramebuffer(110, 224);
    }

    private RgbaImage header2x(TexturedQuadRenderer renderer, TitleScreenArt art, int idleKey) {
        glClear(GL_COLOR_BUFFER_BIT);
        art.drawLogo(renderer, 100, (52L + 4L * idleKey) * 1_000_000_000L / 30);
        return ScreenshotCapture.captureFramebufferRegion(0, 448 - 44, 220, 44);
    }

    private double tipY(RgbaImage logo, int top) {
        int weighted = 0, total = 0;
        for (int y = top; y < top + 12; y++) {
            for (int x = 20; x < 24; x++) {
                int blue = logo.argb(x, y) & 255;
                weighted += y * blue;
                total += blue;
            }
        }
        return (double) weighted / total;
    }

    private int splitPixels(RgbaImage image) {
        int count = 0;
        for (int y = 0; y < image.height(); y += 2) {
            for (int x = 0; x < image.width(); x += 2) {
                int pixel = image.argb(x, y);
                if (pixel != image.argb(x + 1, y) || pixel != image.argb(x, y + 1)
                        || pixel != image.argb(x + 1, y + 1)) count++;
            }
        }
        return count;
    }

    private int changed(RgbaImage a, RgbaImage b, int left, int right) {
        int count = 0;
        for (int y = 0; y < a.height(); y++) {
            for (int x = left; x < right; x++) {
                if (a.argb(x, y) != b.argb(x, y)) count++;
            }
        }
        return count;
    }
}
