package com.openggf;

import com.openggf.control.NativeTouchMenu;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.DataSelectProvider;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.save.SaveManager;
import com.openggf.game.save.SavePaths;
import com.openggf.graphics.PaletteUploadPresentation;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Regression test for GitHub #1148: entering S3K save select a second time after
 * returning to the title screen must restore all four CRAM palette lines and
 * render the same picture as the first visit.
 */
@Isolated
@RequiresRom(SonicGame.SONIC_3K)
class TestS3kDataSelectTitleReentry {
    private static final String OUT_DIR_PROP = "openggf.test.s3k.reentry.outDir";

    @TempDir
    Path saves;

    @Test
    void secondVisitFromTitleMatchesFirstVisitPalettesAndPicture() throws Exception {
        String previous = System.getProperty(SavePaths.ROOT_PROPERTY);
        System.setProperty(SavePaths.ROOT_PROPERTY, saves.toString());
        SaveManager saveManager = new SaveManager(saves);
        saveManager.writeSlot("s3k", 1, Map.of(
                "zone", 0,
                "act", 0,
                "mainCharacter", "sonic",
                "sidekicks", List.of("tails"),
                "lives", 3,
                "continues", 0,
                "chaosEmeralds", List.of(),
                "clear", false
        ));
        saveManager.writeSlot("s3k", 2, Map.of(
                "zone", 0,
                "act", 0,
                "mainCharacter", "knuckles",
                "sidekicks", List.of(),
                "lives", 3,
                "continues", 0,
                "chaosEmeralds", List.of(),
                "clear", false
        ));

        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off",
                null, null, null, null, false, false);
        try (var session = new GameplayCaptureSession(settings)) {
            session.startAtTitle();
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 0, 0, settings);
            VisitSnapshot first = visitSaveSelectFromTitle(session, "visit1");

            // Leave save select back to the title screen through the real touch/back route.
            session.loop().touchMenus.backFromTouchScreen();
            for (int i = 0; i < 120 && session.loop().getCurrentGameMode() != GameMode.TITLE_SCREEN; i++) {
                session.step(null);
                session.renderFrame();
            }
            assertEquals(GameMode.TITLE_SCREEN, session.loop().getCurrentGameMode(),
                    "Back from data select should return to the S3K title screen");

            VisitSnapshot second = visitSaveSelectFromTitle(session, "visit2");

            for (int line = 0; line < 4; line++) {
                assertArrayEquals(first.noSavePalettes[line], second.noSavePalettes[line],
                        "NO SAVE CRAM palette line " + line + " drifted on second visit");
                assertArrayEquals(first.slot1Palettes[line], second.slot1Palettes[line],
                        "Slot 1 CRAM palette line " + line + " drifted on second visit");
                assertArrayEquals(first.slot2Palettes[line], second.slot2Palettes[line],
                        "Slot 2 CRAM palette line " + line + " drifted on second visit");
            }
            assertImageEquals("NO SAVE picture on second visit", first.noSaveImage, second.noSaveImage);
            assertImageEquals("Slot 1 picture on second visit", first.slot1Image, second.slot1Image);
            assertImageEquals("Slot 2 picture on second visit", first.slot2Image, second.slot2Image);
        } finally {
            if (previous == null) System.clearProperty(SavePaths.ROOT_PROPERTY);
            else System.setProperty(SavePaths.ROOT_PROPERTY, previous);
        }
    }

    private VisitSnapshot visitSaveSelectFromTitle(
            GameplayCaptureSession session,
            String tag) throws Exception {
        GameLoop loop = session.loop();
        assertEquals(GameMode.TITLE_SCREEN, loop.getCurrentGameMode());

        // Advance the S3K title screen until the interactive menu is shown, rendering
        // along the way so title palettes (emblem/sky/Sonic) actually hit GPU CRAM.
        for (int i = 0; i < 600; i++) {
            var title = loop.getTitleScreenProvider();
            if (title instanceof NativeTouchMenu menu && menu.showsChoices() && !loop.resolveFadeManager().isActive()) {
                break;
            }
            // Press Start periodically during intro/animation to reach the interactive title faster.
            Bk2FrameInput frameInput = (i == 40 || i == 80 || i == 120) ? startPress() : null;
            session.step(frameInput);
            session.renderFrame();
        }
        assertTrue(loop.getTitleScreenProvider() instanceof NativeTouchMenu menu && menu.showsChoices(),
                "Title screen should reach interactive choices on " + tag);
        // Render interactive title frames so final title palettes are uploaded to CRAM lines 0..3.
        for (int i = 0; i < 8; i++) {
            session.step(null);
            session.renderFrame();
        }

        // Confirm 1 PLAYER (Start) to enter Data Select.
        session.step(startPress());
        session.renderFrame();
        for (int i = 0; i < 180 && loop.getCurrentGameMode() != GameMode.DATA_SELECT; i++) {
            session.step(null);
            session.renderFrame();
        }
        assertEquals(GameMode.DATA_SELECT, loop.getCurrentGameMode(),
                "Confirming title 1 PLAYER should enter DATA_SELECT on " + tag);

        // Wait a fixed number of frames past fade-in so animation counters match between visits.
        for (int i = 0; i < 48; i++) {
            session.step(null);
            session.renderFrame();
        }
        assertEquals(DataSelectProvider.State.ACTIVE, loop.getDataSelectProvider().getState());
        assertFalse(loop.resolveFadeManager().isActive(), "Entry fade should be finished on " + tag);

        RgbaImage noSaveImage = session.render();
        int[][] noSavePalettes = capturePalettes();

        // Move right from NO SAVE (0) to Slot 1 (Sonic & Tails, ZONE 1).
        session.step(dirPress(AbstractPlayableSprite.INPUT_RIGHT));
        for (int i = 0; i < 24; i++) {
            session.step(null);
            session.renderFrame();
        }
        RgbaImage slot1Image = session.render();
        int[][] slot1Palettes = capturePalettes();

        // Move right to Slot 2 (Knuckles, ZONE 1) to mirror color1148.jpg.
        session.step(dirPress(AbstractPlayableSprite.INPUT_RIGHT));
        for (int i = 0; i < 24; i++) {
            session.step(null);
            session.renderFrame();
        }
        RgbaImage slot2Image = session.render();
        int[][] slot2Palettes = capturePalettes();

        maybeSave(tag + "-nosave.png", noSaveImage);
        maybeSave(tag + "-slot1.png", slot1Image);
        maybeSave(tag + "-slot2.png", slot2Image);
        return new VisitSnapshot(noSaveImage, noSavePalettes, slot1Image, slot1Palettes, slot2Image, slot2Palettes);
    }

    private static int[][] capturePalettes() {
        int[][] palettes = new int[4][];
        for (int line = 0; line < 4; line++) {
            palettes[line] = PaletteUploadPresentation.copyDisplayedPaletteArgb(GameServices.graphics(), line);
            assertNotNull(palettes[line], "CRAM palette line " + line + " should be populated");
        }
        return palettes;
    }

    private static void maybeSave(String name, RgbaImage image) throws Exception {
        String outDir = System.getProperty(OUT_DIR_PROP);
        if (outDir == null || outDir.isBlank()) {
            return;
        }
        Path dir = Path.of(outDir);
        Files.createDirectories(dir);
        ScreenshotCapture.savePNG(image, dir.resolve(name));
    }

    private static void assertImageEquals(String label, RgbaImage expected, RgbaImage actual) {
        assertEquals(expected.width(), actual.width(), label + " width");
        assertEquals(expected.height(), actual.height(), label + " height");
        int diffPixels = 0;
        for (int y = 0; y < expected.height(); y++) {
            for (int x = 0; x < expected.width(); x++) {
                if (expected.argb(x, y) != actual.argb(x, y)) {
                    diffPixels++;
                }
            }
        }
        assertEquals(0, diffPixels, label + " differed in " + diffPixels + " pixels");
    }

    private static Bk2FrameInput startPress() {
        return new Bk2FrameInput(0, 0, 0, true, "title/save reentry start");
    }

    private static Bk2FrameInput dirPress(int direction) {
        return new Bk2FrameInput(0, direction, 0, false, "title/save reentry dir");
    }

    private record VisitSnapshot(
            RgbaImage noSaveImage,
            int[][] noSavePalettes,
            RgbaImage slot1Image,
            int[][] slot1Palettes,
            RgbaImage slot2Image,
            int[][] slot2Palettes) { }
}
