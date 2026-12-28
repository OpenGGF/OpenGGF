package com.openggf.tools;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.CrossGameFeatureInternalAccess;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.TitleScreenProvider;
import com.openggf.game.sonic2.constants.Sonic2Constants;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.graphics.PaletteUploadPresentation;
import com.openggf.graphics.RgbaImage;
import com.openggf.level.Pattern;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.util.PatternDecompressor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Exercise the real level and special-stage draw paths with both graphic selections. */
class TestJapaneseGraphics {
    @ParameterizedTest
    @ValueSource(strings = {"s2", "s3k"})
    @RequiresRom(SonicGame.SONIC_1)
    void sonic1UsesTheDonorsFaceAndRegionalNameForTails(String source) throws Exception {
        var donor = source.equals("s2") ? RomTestUtils.ensureSonic2RomAvailable()
                : RomTestUtils.ensureSonic3kRomAvailable();
        assumeTrue(donor != null, "Tails donor cartridge");
        var settings = new GameplayCaptureSession.Settings(320, "tails", "", source, donor.toPath(), null, null);
        for (boolean japanese : new boolean[]{false, true}) {
            try (var session = new GameplayCaptureSession(settings)) {
                GameServices.configuration().setSessionOverride(SonicConfiguration.DISPLAY_JAPANESE_GRAPHICS, japanese);
                GameServices.configuration().setSessionOverride(SonicConfiguration.TRACE_SHOW_GAME_HUD, true);
                session.boot(RomTestUtils.ensureSonic1RomAvailable().toPath(), 0, 0, settings);
                for (int frame = 0; frame < 120; frame++) session.step(null);
                var picture = session.render();
                var art = CrossGameFeatureInternalAccess.mainArt();
                var expected = CrossGameFeatureInternalAccess.loadLifeArt(art, "tails");
                var hud = GameServices.module().getObjectArtProvider().getHudStaticArt();
                int line = art.getDonorRenderContext().getEffectivePaletteLine(0);
                var colours = PaletteUploadPresentation.copyDisplayedPaletteArgb(GameServices.graphics(), line);
                for (int y = 0; y < 16; y++) {
                    for (int x = 0; x < 16; x++) {
                        int pixel = expected[x / 8 * 2 + y / 8].getPixel(x % 8, y % 8);
                        assertEquals(colours[pixel], picture.argb(16 + x, 200 + y), "donor face");
                    }
                }
                // S1 recolours the donor's glyphs. Compare their shape independently of the palette.
                int start = hud.livesFrame().pieces().getLast().tileIndex();
                for (int tile = 0; tile < 8; tile += 2) {
                    for (int pixel = 0; pixel < 64; pixel++) {
                        int from = expected[4 + tile].getPixel(pixel % 8, pixel / 8);
                        int to = hud.patterns()[start + tile].getPixel(pixel % 8, pixel / 8);
                        assertEquals(from == 0, to == 0, "name glyph");
                    }
                }
            }
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void sonic2UsesTheSelectedLifeBankAndKeepsTheSamePlayer() throws Exception {
        var rom = RomTestUtils.ensureSonic2RomAvailable().toPath();
        var tails = boot(rom, false, Sonic2Constants.ART_NEM_TAILS_LIFE_ADDR);
        var miles = boot(rom, true, Sonic2Constants.ART_NEM_MILES_LIFE_ADDR);
        checkNames(tails, miles);
        assertTrue(differs(tails.results(), miles.results(), 64, 160, 40, 16), "solo ring row");
        assertFalse(differs(tails.results(), miles.results(), 224, 160, 32, 16), "ring count");
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void sonic3kUsesTheSelectedLifeBankAndKeepsTheSamePlayer() throws Exception {
        var rom = RomTestUtils.ensureSonic3kRomAvailable().toPath();
        checkNames(boot(rom, false, Sonic3kConstants.ART_NEM_TAILS_LIFE_ICON_ADDR),
                boot(rom, true, Sonic3kConstants.ART_NEM_MILES_LIFE_ICON_ADDR));
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void lockedOnTitleUsesBothJapaneseTrademarkGates() throws Exception {
        var overseas = title(false);
        var japan = title(true);
        // TitleSonic_LoadFrame clears two 8px cells at $3AC in the 40-column map.
        assertTrue(differs(overseas.sega(), japan.sega(), 240, 88, 16, 8), "SEGA trademark");
        assertTrue(differs(overseas.banner(), japan.banner(), 252, 104, 24, 8), "title trademark");
        assertFalse(differs(overseas.banner(), japan.banner(), 0, 104, 252, 8), "title banner");
    }

    private record Title(RgbaImage sega, RgbaImage banner) { }

    private static Title title(boolean japanese) throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            GameServices.configuration().setSessionOverride(SonicConfiguration.DISPLAY_JAPANESE_GRAPHICS, japanese);
            session.startAtTitle();
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 0, 0, settings);
            for (int i = 0; i < 120; i++) session.step(null);
            var sega = session.render();
            var provider = session.loop().getTitleScreenProvider();
            for (int i = 0; i < 1000 && provider.getState() != TitleScreenProvider.State.ACTIVE; i++) {
                session.step(null);
            }
            assertEquals(TitleScreenProvider.State.ACTIVE, provider.getState());
            // The TM child appears once the title banner has stopped bouncing.
            for (int i = 0; i < 120; i++) session.step(null);
            return new Title(sega, session.render());
        }
    }

    private record Pictures(RgbaImage hud, RgbaImage results) { }

    private static void checkNames(Pictures tails, Pictures miles) {
        // The stock row is at (16, 200). Only the four tiles right of the face change.
        assertTrue(differs(tails.hud(), miles.hud(), 32, 200, 32, 8), "HUD name");
        assertFalse(differs(tails.hud(), miles.hud(), 16, 200, 16, 16), "face");
        assertFalse(differs(tails.hud(), miles.hud(), 32, 208, 32, 8), "life count");
        // Both results cards put the character name on the top line above CHAOS EMERALD.
        assertTrue(differs(tails.results(), miles.results(), 84, 24, 80, 16), "emerald results heading");
    }

    private static boolean differs(RgbaImage a, RgbaImage b, int x, int y, int width, int height) {
        for (int row = y; row < y + height; row++) {
            for (int col = x; col < x + width; col++) {
                if (a.argb(col, row) != b.argb(col, row)) return true;
            }
        }
        return false;
    }

    private static Pictures boot(Path rom, boolean japanese, int expectedAddress) throws Exception {
        // Let the session request completion once the stage's entry fade releases.
        var settings = new GameplayCaptureSession.Settings(320, "tails", "", "off",
                null, null, null, null, false, true);
        try (var session = new GameplayCaptureSession(settings)) {
            var config = GameServices.configuration();
            config.setSessionOverride(SonicConfiguration.DISPLAY_JAPANESE_GRAPHICS, japanese);
            config.setSessionOverride(SonicConfiguration.TRACE_SHOW_GAME_HUD, true);
            session.boot(rom, 0, 0, settings);
            for (int i = 0; i < 60; i++) session.step(null);
            assertEquals("tails", session.player().getCode());
            var expected = PatternDecompressor.nemesis(GameServices.rom().getRom(), expectedAddress);
            var actual = GameServices.module().getObjectArtProvider().getHudLivesPatterns();
            assertEquals(expected.length, actual.length);
            for (int i = 0; i < expected.length; i++) {
                var source = new byte[Pattern.PATTERN_SIZE_IN_MEM];
                var installed = new byte[source.length];
                expected[i].copyInto(source, 0);
                actual[i].copyInto(installed, 0);
                assertArrayEquals(source, installed, "life tile " + i);
            }
            var hud = session.render();
            session.loop().enterSpecialStage();
            await(session, GameMode.SPECIAL_STAGE);
            await(session, GameMode.SPECIAL_STAGE_RESULTS);
            for (int i = 0; i < 120; i++) session.step(null);
            assertEquals(GameMode.SPECIAL_STAGE_RESULTS, session.loop().getCurrentGameMode());
            return new Pictures(hud, session.render());
        }
    }

    private static void await(GameplayCaptureSession session, GameMode mode) {
        for (int i = 0; i < 600 && session.loop().getCurrentGameMode() != mode; i++) {
            session.step(null);
        }
        assertEquals(mode, session.loop().getCurrentGameMode());
    }
}
