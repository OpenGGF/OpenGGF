package com.openggf.tools;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.sonic1.objects.badniks.Sonic1MotobugBadnikInstance;
import com.openggf.graphics.RgbaImage;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Knuckles' lives icon follows his own colours without changing the host's shared line. */
@Isolated
class TestBorrowedKnucklesLivesIcon {
    /** Pal_Sonic colours 12 and 13, $00E and $008. The badniks share this line. */
    private static final Set<Integer> SONIC_1_REDS = Set.of(0xFF0000, 0x920000);
    /** Pal_Knuckles colours 2 to 4. */
    private static final Set<Integer> KNUCKLES_REDS = Set.of(0xFF496D, 0xDB0024, 0x6D0024);

    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void motobugStaysRedBesideHisIcon() throws Exception {
        var donor = RomTestUtils.ensureSonic3kRomAvailable();
        assumeTrue(donor != null, "S3K donor ROM required");
        var settings = new GameplayCaptureSession.Settings(400, "knuckles", "", "s3k",
                donor.toPath(), 0x2D0, 0x37C, null, false, false);
        try (var session = new GameplayCaptureSession(settings)) {
            GameServices.configuration().setSessionOverride(SonicConfiguration.DISPLAY_HUD_ANCHOR, "DEFAULT");
            session.boot(RomTestUtils.ensureSonic1RomAvailable().toPath(), 0, 0, settings);
            for (int i = 0; i < 40; i++) session.step(null);
            // The icon draws last, so a colour it leaves behind shows from the second picture on.
            session.render();
            var image = session.render();
            var motobug = GameServices.level().getObjectManager().getActiveObjects().stream()
                    .filter(Sonic1MotobugBadnikInstance.class::isInstance).findFirst().orElseThrow();
            int x = motobug.getX() - GameServices.camera().getX() - 24;
            int y = motobug.getY() - GameServices.camera().getY() - 20;
            assertTrue(count(image, x, y, 48, 40, SONIC_1_REDS) > 100, "the shell is Sonic 1's red");
            assertEquals(0, count(image, x, y, 48, 40, KNUCKLES_REDS), "the shell borrows nothing from Knuckles");
            assertTrue(count(image, 56, 200, 16, 16, KNUCKLES_REDS) > 100, "the icon still has his own reds");
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void aquaticRuinUsesTheBorrowedKnucklesWaterShadesForHisFace() throws Exception {
        var donor = RomTestUtils.ensureSonic3kRomAvailable();
        assumeTrue(donor != null, "S3K donor ROM required");
        var settings = new GameplayCaptureSession.Settings(400, "knuckles", "tails", "custom", null, 3016, 1131);
        try (var session = new GameplayCaptureSession(settings)) {
            var config = GameServices.configuration();
            config.setSessionOverride(SonicConfiguration.SONIC_3K_ROM, donor.getAbsolutePath());
            config.setSessionOverride(SonicConfiguration.CROSS_GAME_DONATIONS, "s3k,s3k");
            config.setSessionOverride(SonicConfiguration.DISPLAY_HUD_ANCHOR, "DEFAULT");
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(),
                    com.openggf.game.sonic2.scroll.Sonic2ZoneConstants.ZONE_ARZ, 0, settings);
            for (int i = 0; i < 40; i++) session.step(null);
            var water = session.player().getSpriteRenderer().getRenderContext().getUnderwaterPalette(0);
            var reds = java.util.stream.IntStream.rangeClosed(2, 4).mapToObj(i ->
                    (water.red(i) & 255) << 16 | (water.green(i) & 255) << 8 | (water.blue(i) & 255))
                    .collect(java.util.stream.Collectors.toSet());
            assertTrue(count(session.render(), 56, 200, 16, 16, reds) > 100, "the face follows Knuckles underwater");
        }
    }

    private static int count(RgbaImage image, int left, int top, int width, int height, Set<Integer> colours) {
        int found = 0;
        for (int y = Math.max(0, top); y < Math.min(image.height(), top + height); y++) {
            for (int x = Math.max(0, left); x < Math.min(image.width(), left + width); x++) {
                if (colours.contains(image.argb(x, y) & 0xFFFFFF)) found++;
            }
        }
        return found;
    }
}
