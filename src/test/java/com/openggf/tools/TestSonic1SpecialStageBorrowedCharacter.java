package com.openggf.tools;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.CrossGameFeatureInternalAccess;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.graphics.RgbaImage;
import com.openggf.level.Palette;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Sonic 1's special stage shows the borrowed leader in their own colours and changes nothing else. */
@Isolated
@RequiresRom(SonicGame.SONIC_1)
class TestSonic1SpecialStageBorrowedCharacter {
    /** Long enough for the white fade to finish and the player to fall into the maze. */
    private static final int FRAMES = 200;
    /** Half the widest body plus Tails's trailing tails. */
    private static final int REACH = 40;

    private record Shot(RgbaImage picture, Set<Integer> characterColours) { }

    @Test
    void theStageShowsThePickedCharacterAndKeepsItsOwnColours() throws Exception {
        assumeTrue(RomTestUtils.ensureSonic2RomAvailable() != null && RomTestUtils.ensureSonic3kRomAvailable() != null,
                "Sonic 2 and Sonic 3 & Knuckles ROMs not available");
        for (int width : new int[]{320, 528}) {
            var nativeShot = play(width, "sonic", "", "off", "");
            check("Sonic 2's Sonic", nativeShot, play(width, "sonic", "", "s2", ""));
            check("Tails", nativeShot, play(width, "tails", "", "s3k", ""));
        }
        var nativeShot = play(320, "sonic", "", "off", "");
        check("Sonic 2's Tails", nativeShot, play(320, "tails", "", "s2", ""));
        check("Knuckles", nativeShot, play(320, "knuckles", "", "s3k", ""));
        check("a mixed team's Knuckles", nativeShot, play(320, "knuckles", "tails", "custom", "s3k,s2"));
        // A leader in the host's own art stays native, whatever the followers borrow.
        assertEquals(0, differences(nativeShot.picture(),
                play(320, "sonic", "tails", "custom", "s1,s2").picture(), false));
    }

    private static void check(String who, Shot expected, Shot actual) {
        assertEquals(0, differences(expected.picture(), actual.picture(), true), who + " changed the stage");
        var seen = colours(expected.picture());
        int own = 0;
        for (int y = 0; y < actual.picture().height(); y++) {
            for (int x = 0; x < actual.picture().width(); x++) {
                int colour = actual.picture().argb(x, y) & 0xFFFFFF;
                if (actual.characterColours().contains(colour) && !seen.contains(colour)) own++;
            }
        }
        assertTrue(own > 100, who + " drew only " + own + " pixels in their own colours");
    }

    private static Shot play(int width, String main, String partners, String donor, String donations) throws Exception {
        var settings = new GameplayCaptureSession.Settings(width, main, partners, donor, null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            var config = GameServices.configuration();
            config.setSessionOverride(SonicConfiguration.SONIC_2_ROM,
                    RomTestUtils.ensureSonic2RomAvailable().getAbsolutePath());
            config.setSessionOverride(SonicConfiguration.SONIC_3K_ROM,
                    RomTestUtils.ensureSonic3kRomAvailable().getAbsolutePath());
            config.setSessionOverride(SonicConfiguration.CROSS_GAME_DONATIONS, donations);
            session.boot(RomTestUtils.ensureSonic1RomAvailable().toPath(), 0, 0, settings);
            session.step(null);
            session.loop().enterSpecialStage();
            for (int frame = 0; frame < FRAMES; frame++) session.step(null);
            assertEquals(GameMode.SPECIAL_STAGE, session.loop().getCurrentGameMode());
            Set<Integer> colours = new HashSet<>();
            var source = CrossGameFeatureInternalAccess.mainArt();
            Palette palette = source == null ? null : source.loadCharacterPalette(main);
            for (int i = 1; palette != null && i < 16; i++) {
                var colour = palette.getColor(i);
                colours.add((colour.r & 0xFF) << 16 | (colour.g & 0xFF) << 8 | colour.b & 0xFF);
            }
            return new Shot(session.render(), colours);
        }
    }

    /** The camera keeps the player on the centre column, 112 pixels down. */
    private static int differences(RgbaImage expected, RgbaImage actual, boolean ignorePlayer) {
        assertEquals(expected.width(), actual.width());
        int count = 0;
        for (int y = 0; y < expected.height(); y++) {
            for (int x = 0; x < expected.width(); x++) {
                boolean player = Math.abs(x - expected.width() / 2) < REACH && Math.abs(y - 112) < REACH;
                if (!(ignorePlayer && player) && expected.argb(x, y) != actual.argb(x, y)) count++;
            }
        }
        return count;
    }

    private static Set<Integer> colours(RgbaImage image) {
        Set<Integer> seen = new HashSet<>();
        for (int y = 0; y < image.height(); y++) {
            for (int x = 0; x < image.width(); x++) seen.add(image.argb(x, y) & 0xFFFFFF);
        }
        return seen;
    }
}
