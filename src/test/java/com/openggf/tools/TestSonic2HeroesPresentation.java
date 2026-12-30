package com.openggf.tools;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.data.RomByteReader;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic2.constants.Sonic2Constants;
import com.openggf.game.sonic2.credits.Sonic2EndingArt;
import com.openggf.game.sonic2.objects.TornadoObjectInstance;
import com.openggf.game.sonic2.scroll.Sonic2ZoneConstants;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.util.PatternDecompressor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@Isolated
@RequiresRom(SonicGame.SONIC_2)
class TestSonic2HeroesPresentation {
    private static final Bk2FrameInput RIGHT =
            new Bk2FrameInput(0, AbstractPlayableSprite.INPUT_RIGHT, 0, false, "");

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void switchedLeadersKeepTheirPortraitsAtTheFinish(boolean limitSprites) throws Exception {
        var sonic = finish(0, "sonic", limitSprites);
        var tails = finish(1, "tails", limitSprites);
        var knuckles = finish(-1, "knuckles", limitSprites);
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
    void switchedTailsGetsHisOwnEndingEvenWithAllEmeralds() throws Exception {
        try (var session = switchInEmeraldHill(1, "tails")) {
            GameServices.level().loadZoneAndAct(Sonic2ZoneConstants.ZONE_DEZ, 0);
            GameServices.level().skipPendingInitialTitleCardPresentation();
            session.step(null);
            assertEquals("tails", session.player().characterKey().persisted());
            for (int i = 0; i < 7; i++) GameServices.gameState().markEmeraldCollected(i);
            assertEquals(Sonic2EndingArt.EndingRoutine.TAILS, Sonic2EndingArt.determineEndingRoutine());
        }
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
                    () -> assertTrue(hasOrange(sky, 16, 200, 16, 16), "Tails lives after the reload"));
            checkPilot(session, true);
        }
    }

    @Test
    void sonicCdCanRideWithTheHostTailsPilot() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "scd", CdTestMedia.usaCue(), null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            GameServices.configuration().setSessionOverride(SonicConfiguration.DISPLAY_COLOR_PROFILE, "RAW_RGB");
            GameServices.configuration().setSessionOverride(SonicConfiguration.DISPLAY_COLOR_EXPANSION, "FULL");
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), Sonic2ZoneConstants.ZONE_SCZ, 0, settings);
            for (int i = 0; i < 60; i++) session.step(null);
            checkPilot(session, false);
        }
    }

    @ParameterizedTest
    @CsvSource({"tails, ''", "sonic, ''", "sonic, tails"})
    void stockTeamsAnimateThePilot(String main, String sidekick) throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, main, sidekick, "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            GameServices.configuration().setSessionOverride(SonicConfiguration.HEROES_MODE, false);
            GameServices.configuration().setSessionOverride(SonicConfiguration.DISPLAY_COLOR_PROFILE, "RAW_RGB");
            GameServices.configuration().setSessionOverride(SonicConfiguration.DISPLAY_COLOR_EXPANSION, "FULL");
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), Sonic2ZoneConstants.ZONE_SCZ, 0, settings);
            for (int i = 0; i < 60; i++) session.step(null);
            checkPilot(session, main.equals("tails"));
        }
    }

    private static void checkPilot(GameplayCaptureSession session, boolean sonic) throws Exception {
        // Sonic_pilot_frames and Tails_pilot_frames (s2.asm:79682-79714). $2F and $30
        // repeat the heads from $2D and $2E. Read the art independently of the plane sheet.
        var cycle = sonic ? List.of(0x2D, 0x2E, 0x2D, 0x2E)
                : List.of(16, 16, 16, 16, 1, 2, 3, 2, 1, 1, 16, 16, 16, 16, 1, 2, 3, 2, 1, 1, 4, 4, 1, 1);
        var rom = RomByteReader.fromRom(GameServices.rom().getRom());
        var heads = new HashMap<Integer, Pattern[]>();
        for (int frame : cycle) heads.computeIfAbsent(frame, f -> pilotHead(rom, sonic, f));
        var plane = GameServices.level().getObjectManager().getActiveObjects().stream()
                .filter(TornadoObjectInstance.class::isInstance).map(TornadoObjectInstance.class::cast)
                .filter(t -> t.getSpawn().subtype() == 0x50).findFirst().orElseThrow();
        var observed = new ArrayList<Integer>();
        for (int i = 0; i < cycle.size(); i++) {
            for (int tick = 0; tick < 9; tick++) session.step(null);
            var image = session.render();
            int x = plane.getX() - GameServices.camera().getXWithShake() - (sonic ? 50 : 48);
            int y = plane.getY() - GameServices.camera().getYWithShake() - 8;
            var palette = GameServices.level().getCurrentLevel().getPalette(0);
            observed.add(heads.entrySet().stream()
                    .filter(e -> matchesHead(image, x, y, e.getValue(), palette))
                    .map(java.util.Map.Entry::getKey).findFirst().orElseThrow(
                            () -> new AssertionError("Incomplete pilot after " + observed.size() + " poses")));
        }
        // Title card and direct starts can enter the same animation at different phases.
        var repeated = new ArrayList<>(cycle);
        repeated.addAll(cycle);
        assertTrue(Collections.indexOfSubList(repeated, observed) >= 0, "Unexpected pilot cycle " + observed);
    }

    private static Pattern[] pilotHead(RomByteReader rom, boolean sonic, int frame) {
        int base = sonic ? Sonic2Constants.MAP_R_UNC_SONIC_ADDR : Sonic2Constants.MAP_R_UNC_TAILS_ADDR;
        int art = sonic ? Sonic2Constants.ART_UNC_SONIC_ADDR : Sonic2Constants.ART_UNC_TAILS_ADDR;
        int tile = rom.readU16BE(base + rom.readU16BE(base + 2 * frame) + 2) & 0xfff;
        return PatternDecompressor.fromBytes(rom.slice(art + tile * 32, 6 * 32));
    }

    private static boolean matchesHead(RgbaImage image, int x, int y, Pattern[] tiles, Palette palette) {
        for (int dx = 0; dx < 24; dx++) {
            for (int dy = 0; dy < 16; dy++) {
                int index = tiles[dx / 8 * 2 + dy / 8].getPixel(dx % 8, dy % 8);
                if (index == 0) continue;
                var colour = palette.getColor(index);
                int rgb = (colour.r & 255) << 16 | (colour.g & 255) << 8 | (colour.b & 255);
                if ((image.argb(x + dx, y + dy) & 0xffffff) != rgb) return false;
            }
        }
        return true;
    }

    private record Finish(RgbaImage hud, RgbaImage card, RgbaImage icons) {}

    private static Finish finish(int direction, String leader, boolean limitSprites) throws Exception {
        try (var session = switchInEmeraldHill(direction, leader)) {
            GameServices.configuration().setSessionOverride(SonicConfiguration.DISPLAY_SPRITE_SCANLINE_LIMIT, limitSprites);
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
            GameServices.configuration().setSessionOverride(SonicConfiguration.DISPLAY_COLOR_PROFILE, "RAW_RGB");
            GameServices.configuration().setSessionOverride(SonicConfiguration.DISPLAY_COLOR_EXPANSION, "FULL");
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
