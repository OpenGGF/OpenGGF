package com.openggf.widescreen;

import com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageManager;
import com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageProvider;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies that Sonic 3 &amp; Knuckles Blue Spheres clips its sub-tile scrolling
 * background strictly to the centred 320px native raster in widescreen, leaving
 * clean black pillarbox margins with no 8-pixel blue right-edge strip (straight
 * or turning) while keeping native 320px unchanged.
 */
@Isolated
@RequiresRom(SonicGame.SONIC_3K)
class TestS3kWidescreenRightEdge {
    private static final String OUT_DIR_PROP = "openggf.test.s3k.widescreen.outDir";

    @Test
    void blueSpheresClipsStarfieldToCentred320pxRasterInWidescreen() throws Exception {
        Path rom = RomTestUtils.ensureSonic3kRomAvailable().toPath();
        StringBuilder failures = new StringBuilder();
        var upAndRight = new com.openggf.debug.playback.Bk2FrameInput(
                0,
                com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_UP
                        | com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT,
                0, false, 0, 0, false, false, false, false, false, false, "");

        for (int width : new int[]{320, 400, 528, 800}) {
            var settings = new GameplayCaptureSession.Settings(width, "sonic", "", "off",
                    null, null, null, null, false, false);
            try (var session = new GameplayCaptureSession(settings)) {
                session.boot(rom, 0, 0, settings);
                session.loop().enterSpecialStage();
                // Step past entry fade-in while facing straight (hScrollPx == 0).
                for (int f = 0; f < 60; f++) {
                    session.step(null);
                    session.renderFrame();
                }
                RgbaImage straight = session.render();
                saveIfRequested("s3k-bluespheres-" + width + "-straight.png", straight);

                int ox = (width - 320) / 2;
                if (ox > 0) {
                    int leftNonBlack = countNonBlack(straight, 0, ox);
                    int rightNonBlack = countNonBlack(straight, ox + 320, width);
                    if (leftNonBlack > 0 || rightNonBlack > 0) {
                        failures.append(String.format(
                                "Blue Spheres straight width=%d: leftNonBlack=%d rightNonBlack=%d (x=%d..%d sample=#%06X)%n",
                                width, leftNonBlack, rightNonBlack, ox + 320, Math.min(width, ox + 328) - 1,
                                rgb(straight, ox + 322, 40)));
                    }
                    // Verify the native 320px stage itself still rendered blue sky inside the box.
                    assertTrue(countNonBlack(straight, ox, ox + 320) > 20_000,
                            "Expected visible Blue Spheres playfield inside 320px box at width=" + width);
                }

                // Drive forward and turn so both VScroll and HScroll change actively.
                Sonic3kSpecialStageManager manager =
                        ((Sonic3kSpecialStageProvider) session.loop().getActiveSpecialStageProvider()).getManager();
                int initialHScroll = manager.getBackground().getHScroll();
                boolean observedTurn = false;
                for (int f = 0; f < 120; f++) {
                    session.step(upAndRight);
                    session.renderFrame();
                    if (manager.getBackground().getHScroll() != initialHScroll) {
                        observedTurn = true;
                        break;
                    }
                }
                assertTrue(observedTurn,
                        "Expected Blue Spheres turning to change background HScroll at width=" + width);

                RgbaImage turning = session.render();
                saveIfRequested("s3k-bluespheres-" + width + "-turning.png", turning);
                if (ox > 0) {
                    int leftNonBlack = countNonBlack(turning, 0, ox);
                    int rightNonBlack = countNonBlack(turning, ox + 320, width);
                    if (leftNonBlack > 0 || rightNonBlack > 0) {
                        failures.append(String.format(
                                "Blue Spheres turning width=%d: leftNonBlack=%d rightNonBlack=%d (leftSample=#%06X rightSample=#%06X)%n",
                                width, leftNonBlack, rightNonBlack,
                                rgb(turning, ox - 1, 40), rgb(turning, ox + 320, 40)));
                    }
                }
            }
        }
        assertTrue(failures.isEmpty(), "S3K Blue Spheres leaked pixels outside 320px box:\n" + failures);
    }

    private static int countNonBlack(RgbaImage img, int x0, int x1) {
        int count = 0;
        for (int y = 0; y < img.height(); y++) {
            for (int x = x0; x < x1; x++) {
                if (rgb(img, x, y) != 0x000000) {
                    count++;
                }
            }
        }
        return count;
    }

    private static int rgb(RgbaImage img, int x, int y) {
        return img.argb(x, y) & 0xFFFFFF;
    }

    private static void saveIfRequested(String name, RgbaImage img) throws Exception {
        String outDir = System.getProperty(OUT_DIR_PROP);
        if (outDir == null || outDir.isBlank()) return;
        Path dir = Path.of(outDir);
        Files.createDirectories(dir);
        ScreenshotCapture.savePNG(img, dir.resolve(name));
    }
}
