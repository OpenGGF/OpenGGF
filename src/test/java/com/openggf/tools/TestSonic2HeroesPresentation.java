package com.openggf.tools;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic2.scroll.Sonic2ZoneConstants;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@Isolated
@RequiresRom(SonicGame.SONIC_2)
class TestSonic2HeroesPresentation {
    private static final Bk2FrameInput RIGHT =
            new Bk2FrameInput(0, AbstractPlayableSprite.INPUT_RIGHT, 0, false, "");

    @Test
    void switchedLeadersKeepTheirPortraitsAtTheFinish() throws Exception {
        var sonic = finish(0, "sonic");
        var tails = finish(1, "tails");
        var knuckles = finish(-1, "knuckles");
        // The first two letters sit over the same background for all three leaders.
        assertAll(
                () -> assertTrue(hasRed(knuckles.hud(), 16, 200, 16, 16), "Knuckles lives"),
                () -> assertTrue(hasOrange(tails.card(), 138, 68, 44, 24), "Tails sign"),
                () -> assertTrue(hasRed(knuckles.card(), 138, 72, 44, 24), "Knuckles sign"),
                () -> assertFalse(sameLetters(sonic.card(), tails.card()), "Tails card"),
                () -> assertFalse(sameLetters(sonic.card(), knuckles.card()), "Knuckles card"),
                () -> assertFalse(sameLetters(tails.card(), knuckles.card()), "distinct names"),
                () -> assertTrue(hasOrange(tails.icons(), 130, 80, 60, 24), "Tails continues"),
                () -> assertTrue(hasRed(knuckles.icons(), 130, 80, 60, 24), "Knuckles continues"));
    }

    @Test
    void sonicPilotsWhenTailsEntersSkyChaseAsLeader() throws Exception {
        // A direct Sky Chase start retires the followers before the first switch.
        try (var session = switchInEmeraldHill(1, "tails")) {
            GameServices.level().loadZoneAndAct(Sonic2ZoneConstants.ZONE_SCZ, 0);
            GameServices.level().skipPendingInitialTitleCardPresentation();
            for (int i = 0; i < 60; i++) session.step(null);
            assertEquals("tails", session.player().characterKey().persisted());
            var sky = session.render();
            assertAll(
                    () -> assertTrue(hasOrange(sky, 136, 118, 30, 28), "Tails rides"),
                    () -> assertTrue(hasOrange(sky, 16, 200, 16, 16), "Tails lives after the reload"),
                    () -> assertFalse(hasOrange(sky, 102, 154, 26, 11), "no second Tails in the cockpit"));
        }
    }

    private record Finish(RgbaImage hud, RgbaImage card, RgbaImage icons) {}

    private static Finish finish(int direction, String leader) throws Exception {
        try (var session = switchInEmeraldHill(direction, leader)) {
            var hud = session.render();
            for (int i = 0; i < 310; i++) session.step(RIGHT);
            var card = session.render();
            var screen = GameServices.module().createContinueScreenProvider();
            screen.initialize(4);
            GameServices.camera().setX((short) 0);
            GameServices.camera().setY((short) 0);
            org.lwjgl.opengl.GL11.glClear(org.lwjgl.opengl.GL11.GL_COLOR_BUFFER_BIT);
            screen.draw();
            GameServices.graphics().flushScreenSpace();
            var icons = ScreenshotCapture.captureFramebuffer(320, 224);
            return new Finish(hud, card, icons);
        }
    }

    private static GameplayCaptureSession switchInEmeraldHill(int direction, String leader) throws Exception {
        var donor = RomTestUtils.ensureSonic3kRomAvailable();
        assumeTrue(donor != null, "S3K donor ROM required");
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "tails,knuckles", "s3k",
                donor.toPath(), 0x2960, 0x2D0);
        var session = new GameplayCaptureSession(settings);
        try {
            GameServices.configuration().setSessionOverride(SonicConfiguration.HEROES_MODE, true);
            GameServices.configuration().setSessionOverride(SonicConfiguration.TRACE_SHOW_GAME_HUD, true);
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            var heroes = SessionManager.getCurrentGameplayMode().getHeroesMode();
            for (int i = 0; i < 50; i++) {
                if (i == 30 && direction != 0) heroes.requestSwitch(direction);
                session.step(null);
            }
            assertEquals(leader, session.player().characterKey().persisted());
            return session;
        } catch (Exception | AssertionError failure) {
            session.close();
            throw failure;
        }
    }

    private static boolean sameLetters(RgbaImage a, RgbaImage b) {
        for (int y = 56; y < 72; y++)
            for (int x = 96; x < 128; x++) if (a.argb(x, y) != b.argb(x, y)) return false;
        return true;
    }

    private static boolean hasOrange(RgbaImage image, int x, int y, int w, int h) {
        return contains(image, x, y, w, h, false);
    }

    private static boolean hasRed(RgbaImage image, int x, int y, int w, int h) {
        return contains(image, x, y, w, h, true);
    }

    private static boolean contains(RgbaImage image, int x, int y, int w, int h, boolean red) {
        int count = 0;
        for (int row = y; row < y + h; row++) {
            for (int col = x; col < x + w; col++) {
                int pixel = image.argb(col, row);
                int r = pixel >> 16 & 255, g = pixel >> 8 & 255, b = pixel & 255;
                if (r > 170 && b < 65 && (red ? g < 40 && b > 10 : g > 100 && g < 170)) count++;
            }
        }
        return count >= 12;
    }
}
