package com.openggf.game.sonic2.kis2;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.RomByteReader;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameMode;
import com.openggf.game.GameModule;
import com.openggf.game.GameServices;
import com.openggf.game.TitleScreenProvider;
import com.openggf.game.patch.PatchContext;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.sonic2.scroll.Sonic2Ripple;
import com.openggf.game.sonic2.titlecard.TitleCardManager;
import com.openggf.graphics.RgbaImage;
import com.openggf.level.Pattern;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@Isolated
class TestKis2Title {
    @Test void chipTitleMappingsAddressUploadedArtAndUseKnucklesPalette() {
        RomByteReader dump = Kis2TestRoms.lockOnDumpOrNull();
        assumeTrue(dump != null, "KiS2 lock-on dump required");
        var rom = LockOnAddressSpace.tierTwo(dump.window(0, 0x200000), dump.window(0x200000, 0x100000), dump);
        var data = new Kis2TitleData(rom);
        assertEquals(40 * 28, data.foreground.length);
        assertEquals(8, data.knuckles.size());
        assertEquals(4, data.stars.size());
        assertEquals(3, data.text.size());
        assertEquals(1, data.banner.size());
        for (var frames : java.util.List.of(data.knuckles, data.stars, data.emblem, data.text, data.banner)) {
            for (var frame : frames) for (var piece : frame.pieces()) {
                assertTrue(piece.tileIndex() >= 0);
                assertTrue(piece.tileIndex() + piece.widthTiles() * piece.heightTiles() <= data.patterns.length);
            }
        }
        var expected = new com.openggf.level.Palette();
        expected.fromSegaFormat(dump.slice(0x3106A8, 32));
        for (int i = 0; i < 16; i++) assertEquals(expected.colors[i].r, data.palettes[0].colors[i].r);
    }
    @Test void naturalIntroRaisesHandLowersEmblemThenBouncesBanner() {
        var state = new Kis2TitleAnimation();
        for (int i = 0; i < 128; i++) state.tick(false);
        assertFalse(state.handVisible());
        for (int i = 128; i < 270; i++) state.tick(false);
        assertTrue(state.handVisible());
        assertEquals(-24, state.scroll);
        assertFalse(state.complete);
        while (state.frame < 288) state.tick(false);
        assertTrue(state.complete);
        assertFalse(state.bannerVisible);
        while (state.frame < 400) state.tick(false);
        assertTrue(state.bannerVisible);
        assertTrue(state.bannerSettled);
        assertEquals(36, state.bannerY);
        assertEquals(42, state.y);
        assertEquals(90, state.handY);
        assertEquals(4, state.bodyFrame);
    }
    @Test void skippingPreservesRomDifferentBannerPositionAndStopsPendingGestures() {
        var state = new Kis2TitleAnimation();
        for (int i = 0; i < 180; i++) state.tick(false);
        state.tick(true);
        assertTrue(state.complete);
        assertEquals(32, state.bannerY);
        assertEquals(116, state.x);
        assertEquals(42, state.y);
        for (int i = 0; i < 400; i++) state.tick(false);
        assertEquals(32, state.bannerY);
        assertEquals(90, state.handY);
    }
    @Test void maskingSpriteFollowsTheEmblemDrop() {
        var state = new Kis2TitleAnimation();
        for (int i = 0; i < 128; i++) state.tick(false);
        assertEquals(112, state.maskTop());
        while (state.frame < 400) state.tick(false);
        assertEquals(136, state.maskTop());
    }
    @Test void emblemTopLowPriorityStripCoversTheFinalPoseUnderAnOpaqueLogo() {
        RomByteReader dump = Kis2TestRoms.lockOnDumpOrNull();
        assumeTrue(dump != null, "KiS2 lock-on dump required");
        var rom = LockOnAddressSpace.tierTwo(dump.window(0, 0x200000), dump.window(0x200000, 0x100000), dump);
        var data = new Kis2TitleData(rom);
        var state = new Kis2TitleAnimation();
        while (state.frame < 400) state.tick(false);
        int emblemY = 104 - state.scroll;
        var desc = new com.openggf.level.PatternDesc();
        int strips = 0;
        for (var piece : data.emblem.get(0).pieces()) {
            if (piece.priority()) continue;
            strips++;
            int left = 160 + piece.xOffset(), right = left + piece.widthTiles() * 8;
            // The filler tile would show if the logo plane were transparent or low priority beneath it.
            for (int column = left / 8; column < right / 8; column++) {
                desc.set(data.foreground[(emblemY + state.scroll) / 8 * 40 + column]);
                assertTrue(desc.getPriority(), "logo column " + column);
                var tile = data.patterns[desc.getPatternIndex()];
                for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) assertNotEquals(0, tile.getPixel(x, y));
            }
        }
        assertEquals(2, strips);
        // The final hand reaches that strip, so drawing the filler on top shows the tile over the logo.
        boolean reaches = false;
        for (var piece : data.knuckles.get(state.handFrame).pieces()) {
            int top = state.handY + piece.yOffset(), bottom = top + piece.heightTiles() * 8;
            reaches |= top < emblemY + 8 && bottom > emblemY;
        }
        assertTrue(reaches);
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void kis2TitleCardOverridesBackgroundFillTilesToPaletteIndexFour(@TempDir Path tempDir) {
        RomByteReader dump = Kis2TestRoms.lockOnDumpOrNull();
        assumeTrue(dump != null, "KiS2 lock-on dump required");
        Sonic2GameModule stock = new Sonic2GameModule();
        PatchContext context = new PatchContext(rom -> switch (rom) {
            case KIS2 -> dump;
            case SK -> dump.window(0, 0x200000);
            default -> throw new IllegalStateException("Unexpected ROM " + rom);
        }, SonicConfigurationService.createStandalone(tempDir));
        GameModule kis2 = new Kis2GamePatch().apply(stock, context);

        TitleCardManager stockCard = assertInstanceOf(TitleCardManager.class, stock.getTitleCardProvider());
        TitleCardManager kis2Card = assertInstanceOf(TitleCardManager.class, kis2.getTitleCardProvider());
        stockCard.prepareLevelDisplayArt(0);
        kis2Card.prepareLevelDisplayArt(0);

        Pattern[] stockPatterns = stockCard.capture().combinedPatterns();
        Pattern[] kis2Patterns = kis2Card.capture().combinedPatterns();
        for (int tile : new int[]{0x5A, 0x5B}) {
            for (int y = 0; y < Pattern.PATTERN_HEIGHT; y++) {
                for (int x = 0; x < Pattern.PATTERN_WIDTH; x++) {
                    assertEquals((byte) 4, kis2Patterns[tile].getPixel(x, y),
                            "KiS2 LoadTitleCard0 overwrites tile 0x" + Integer.toHexString(tile) + " with index 4");
                    assertEquals((byte) 3, stockPatterns[tile].getPixel(x, y),
                            "Stock Sonic 2 keeps tile 0x" + Integer.toHexString(tile) + " at index 3");
                }
            }
        }
        // Adjacent ArtNem_TitleCard stripe tile ($58) remains identical to stock Sonic 2.
        for (int y = 0; y < Pattern.PATTERN_HEIGHT; y++) {
            for (int x = 0; x < Pattern.PATTERN_WIDTH; x++) {
                assertEquals(stockPatterns[0x58].getPixel(x, y), kis2Patterns[0x58].getPixel(x, y));
            }
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void kis2TitleScreenKeepsDrawingArtDuringExitFade() throws Exception {
        TestEnvironment.resetAll();
        Kis2TestRoms.configureExplicitCatalogue(SonicConfigurationService.getInstance());
        assumeTrue(Kis2TestRoms.lockOnDumpOrNull() != null, "KiS2 lock-on dump required");

        var settings = new GameplayCaptureSession.Settings(320, "knuckles", "",
                "off", null, null, null, null, true, false);
        try (var session = new GameplayCaptureSession(settings)) {
            session.startAtTitle();
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            assertInstanceOf(Kis2GameModule.class, GameServices.module());

            Kis2TitleScreen title = assertInstanceOf(Kis2TitleScreen.class,
                    session.loop().getTitleScreenProvider());
            int frame = 0;
            while (frame < 1200 && title.getState() != TitleScreenProvider.State.ACTIVE) {
                session.step(null);
                frame++;
            }
            assertEquals(TitleScreenProvider.State.ACTIVE, title.getState());
            // Skip reveal animation on first Start edge, then let the settled title draw.
            if (!title.animation().complete) {
                session.step(new Bk2FrameInput(frame++, 0, 0, true, "Start"));
                session.step(null);
                frame++;
            }
            assertTrue(title.animation().complete);
            var ripple = GameServices.module().getGameService(Sonic2Ripple.class);
            int phase = ripple.phase();
            for (int i = 0; i < 8; i++) session.step(null);
            frame += 8;
            assertEquals(phase - 1, ripple.phase(), "The settled chip title keeps scrolling after a skip");
            RgbaImage activeFrame = session.render();
            int activeNonBackdrop = countNonBackdropPixels(activeFrame);
            assertTrue(activeNonBackdrop > activeFrame.width() * activeFrame.height() / 3,
                    "Active KiS2 title should draw substantial foreground art, got " + activeNonBackdrop);

            // Second Start edge enters State.EXITING while the exit fade-to-black runs.
            session.step(new Bk2FrameInput(frame++, 0, 0, true, "Start"));
            assertTrue(title.isExiting(), "Start on settled KiS2 title must enter EXITING");
            assertEquals(GameMode.TITLE_SCREEN, session.loop().getCurrentGameMode(),
                    "Title screen remains the active mode during the exit fade");
            int exitPhase = ripple.phase();
            for (int i = 0; i < 8; i++) session.step(null);
            assertEquals(exitPhase, ripple.phase(), "Exit fade holds the chip title's last scroll");
            assertTrue(title.isExiting());
            assertEquals(GameMode.TITLE_SCREEN, session.loop().getCurrentGameMode());

            RgbaImage exitingFrame = session.render();
            int exitingNonBackdrop = countNonBackdropPixels(exitingFrame);
            assertTrue(exitingNonBackdrop > activeFrame.width() * activeFrame.height() / 3,
                    "KiS2 title must keep drawing artwork during EXITING fade rather than flat clear colour; "
                            + "non-backdrop pixels=" + exitingNonBackdrop);
        }
    }

    private static int countNonBackdropPixels(RgbaImage image) {
        int backdrop = image.argb(0, 0) & 0xFFFFFF;
        int count = 0;
        for (int pixel : image.pixels()) {
            if ((pixel & 0xFFFFFF) != backdrop) {
                count++;
            }
        }
        return count;
    }
}
