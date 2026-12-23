package com.openggf;

import com.openggf.game.MenuChrome;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Files;
import java.nio.file.Path;

import static com.openggf.platform.gl.GL.*;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The media check screen drawn by the production renderer: the gold meter fills its measured share at
 * the narrowest and a wide picture width, the name has ink above it, and every piece of GL state the
 * renderer touches is put back. Set {@code OPENGGF_MEDIA_CHECK_PICTURES} to a folder to keep the pictures.
 */
@Isolated
class TestMediaCheckRendering {
    @ParameterizedTest
    @ValueSource(ints = {320, 528})
    void theMeterShowsTheCheckedShareAndRestoresGlState(int width) throws Exception {
        try (var context = PresentationOffscreenTestContext.openConfigured(width, 224,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            MediaCheckRenderer renderer = new MediaCheckRenderer();
            try {
                int[] target = new int[1];
                glGetIntegerv(GL_DRAW_FRAMEBUFFER_BINDING, target);
                glViewport(5, 6, 7, 8);
                glScissor(1, 2, 3, 4);
                glEnable(GL_SCISSOR_TEST);
                glDisable(GL_BLEND);
                glClearColor(.1f, .2f, .3f, .4f);
                renderer.paint(new MediaCheckRenderer.Frame(target[0], width, 224, 0, 0, width, 224, width, 224),
                        "Sonic CD", 0.5);
                assertEquals(GL_NO_ERROR, glGetError());

                int[] viewport = new int[4], scissor = new int[4];
                float[] clear = new float[4];
                glGetIntegerv(GL_VIEWPORT, viewport);
                glGetIntegerv(GL_SCISSOR_BOX, scissor);
                glGetFloatv(GL_COLOR_CLEAR_VALUE, clear);
                assertArrayEquals(new int[] {5, 6, 7, 8}, viewport);
                assertArrayEquals(new int[] {1, 2, 3, 4}, scissor);
                assertArrayEquals(new float[] {.1f, .2f, .3f, .4f}, clear, 1e-3f);
                assertTrue(glIsEnabled(GL_SCISSOR_TEST));
                assertFalse(glIsEnabled(GL_BLEND));

                glDisable(GL_SCISSOR_TEST);
                RgbaImage picture = ScreenshotCapture.captureFramebuffer(width, 224);
                export(picture, width);
                int barWidth = MediaCheckPresentation.barWidth(width);
                int barX = (width - barWidth) / 2;
                int row = MediaCheckPresentation.barY() + MediaCheckPresentation.BAR_HEIGHT / 2;
                int gold = 0;
                for (int x = 0; x < width; x++) if (near(picture.argb(x, row), MenuChrome.GOLD)) gold++;
                assertEquals(MediaCheckPresentation.filledWidth(barWidth, 0.5), gold, "gold pixels on the meter row");
                assertTrue(near(picture.argb(barX + 1, row), MenuChrome.GOLD), "the fill starts inside the edge");
                assertTrue(near(picture.argb(barX + barWidth - 2, row), MenuChrome.NAVY), "the rest is the track");
                assertTrue(near(picture.argb(barX, row), MenuChrome.EDGE), "the meter has its edge");
                assertTrue(near(picture.argb(0, 0), MenuChrome.INK), "the matte is the menu ink");
                int nameInk = 0;
                for (int y = MediaCheckPresentation.nameY(); y < MediaCheckPresentation.barY(); y++) {
                    for (int x = barX; x < barX + barWidth; x++) {
                        if (near(picture.argb(x, y), MenuChrome.TEXT)) nameInk++;
                    }
                }
                assertTrue(nameInk > 40, "the name is drawn above the meter: " + nameInk + " pixels");
            } finally {
                renderer.close();
            }
        }
    }

    private static boolean near(int argb, float[] rgb) {
        return Math.abs((argb >> 16 & 255) - Math.round(rgb[0] * 255)) <= 2
                && Math.abs((argb >> 8 & 255) - Math.round(rgb[1] * 255)) <= 2
                && Math.abs((argb & 255) - Math.round(rgb[2] * 255)) <= 2;
    }

    private static void export(RgbaImage picture, int width) throws Exception {
        String folder = System.getenv("OPENGGF_MEDIA_CHECK_PICTURES");
        if (folder == null || folder.isBlank()) return;
        Path root = Files.createDirectories(Path.of(folder));
        ScreenshotCapture.savePNG(picture, root.resolve("media-check-" + width + ".png"));
    }
}
