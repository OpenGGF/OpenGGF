package com.openggf.widescreen;

import com.openggf.camera.CameraPresentationAccess;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.runtime.DdzZoneRuntimeState;
import com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageManager;
import com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageProvider;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.level.render.PlaneRasterizer;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

/** Native boss-room crops and Blue Spheres' scrolling edges in real gameplay. */
@Isolated
@RequiresRom(SonicGame.SONIC_3K)
class TestS3kWidescreenRightEdge {
    private static final String OUT_DIR_PROP = "openggf.test.s3k.widescreen.outDir";

    @Test
    void lavaReefBossKeepsTheNativeArenaAcrossTheFullWidth() throws Exception {
        var nativeView = lavaReefOpening(320);
        var wideView = lavaReefOpening(800);
        // The 240px margin must not push the right of the arena past the loaded plane.
        for (int row = 0; row < nativeView.height(); row++) {
            int left = row * nativeView.width();
            int inset = row * wideView.width() + 240;
            int difference = Arrays.mismatch(nativeView.pixels(), left, left + 320,
                    wideView.pixels(), inset, inset + 320);
            assertEquals(-1, difference, "first changed column on native row " + row);
        }
    }

    private RgbaImage lavaReefOpening(int width) throws Exception {
        var settings = new GameplayCaptureSession.Settings(width, "sonic", "", "off", null, null, null,
                null, false, false, null, null, false, null, false, false, "NATIVE", "NORMAL");
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), Sonic3kZoneIds.ZONE_LRZ_BOSS_HPZ, 0, settings);
            for (int i = 0; i < 100; i++) session.step(null);
            return session.render(false);
        }
    }

    @Test
    void doomsdayKeepsTheBossPlaneWithItsSpritesDuringOrdinaryFlight() throws Exception {
        var rom = RomTestUtils.ensureSonic3kRomAvailable().toPath();
        var movie = new Bk2MovieLoader().load(Path.of("src/test/resources/routes/s3k/ddz-super-fresh-320.bk2"));
        var settings = new GameplayCaptureSession.Settings(352, "sonic", "", "off", null, null, null,
                "1111111", false, false, null, null, false, null, false, false, "NATIVE", "NORMAL");
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(rom, Sonic3kZoneIds.ZONE_DDZ, 0, settings);
            var flight = (DdzZoneRuntimeState) GameServices.zoneRuntimeState();
            var level = GameServices.level().getCurrentLevel();
            // sub_59648 (sonic3k.asm:118965-118976) scrolls the ship independently of the
            // flight camera. Follow its first layout block into the native window.
            int size = 128;
            for (var input : movie.getFrames()) {
                session.step(input);
                int left = flight.foregroundWindowBase() - flight.displayedForegroundX();
                int top = 0x100 - flight.displayedForegroundY();
                if (flight.foregroundWindowBase() != 0x200 || left < 0 || left > 320 - size
                        || top < 0 || top > 224 - size) continue;

                int[] ship = PlaneRasterizer.rasterize(level, (layer, index, x) -> level.getPattern(index),
                        PlaneRasterizer.FOREGROUND, flight.foregroundWindowBase(), 0x100, size, size, 0);
                var frame = session.render();
                left += CameraPresentationAccess.inset(GameServices.camera());
                int matches = 0;
                for (int i = 0; i < ship.length; i++) {
                    // Black also matches empty sky. Ignore it and allow sprites to cover the hull.
                    if ((ship[i] & 0xffffff) != 0 && frame.argb(left + i % size, top + i / size) == ship[i]) {
                        matches++;
                    }
                }
                assertTrue(matches > 1000, "visible ship pixels " + matches);
                return;
            }
            fail("Doomsday ship never entered the window");
        }
    }

    @ParameterizedTest
    @CsvSource({
            "2, 1, 0x3C00, 0x73C, 320",  // Marble Garden, after the lift
            "11, 1, 0x3480, 0x32C, 192", // Death Egg, gravity pads
            "23, 0, 0x30, 0xCD, 320"    // Final arena, planet and robot
    })
    void nativeBossRoomSurvivesWidening(int zone, int act, int x, int y, int columns) throws Exception {
        var rom = RomTestUtils.ensureSonic3kRomAvailable().toPath();
        var nativeFrame = approach(rom, zone, act, x, y, 320);
        var wide = approach(rom, zone, act, x, y, 400);
        // The right wall already holds Death Egg 2's camera. Its pillars and floor
        // follow the world, so compare only the unobstructed planet there. Elsewhere
        // compare both planes and the sprites across the full HUD-free strip.
        for (int row = 56; row < 180; row++) {
            int left = nativeFrame.width() * row;
            int insetLeft = wide.width() * row + (wide.width() - nativeFrame.width()) / 2;
            int difference = Arrays.mismatch(nativeFrame.pixels(), left, left + columns,
                    wide.pixels(), insetLeft, insetLeft + columns);
            assertEquals(-1, difference, "first changed column on native row " + row);
        }
    }

    private static RgbaImage approach(Path rom, int zone, int act, int x, int y, int width)
            throws Exception {
        var settings = new GameplayCaptureSession.Settings(width, "sonic", "", "off", null, x, y,
                null, false, false, null, null, false, 10, false, false, "NATIVE", "NORMAL");
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(rom, zone, act, settings);
            for (int i = 0; i < 130; i++) {
                session.step(new Bk2FrameInput(i, AbstractPlayableSprite.INPUT_RIGHT, 0, false, ""));
            }
            assertFalse(session.player().getDead());
            assertEquals(320, GameServices.camera().getWidth());
            var frame = session.render();
            assertEquals(width, frame.width());
            assertTrue(Arrays.stream(frame.pixels()).anyMatch(pixel -> pixel != frame.argb(0, 0)), "blank room");
            return frame;
        }
    }

    @Test
    void blueSpheresKeepsTheNativePictureAndFillsBothSidesEvenWhileTurning() throws Exception {
        Path rom = RomTestUtils.ensureSonic3kRomAvailable().toPath();
        RgbaImage nativeStraight = null, nativeTurn = null;
        var nativeAhead = new ArrayList<RgbaImage>();
        var up = new Bk2FrameInput(0, AbstractPlayableSprite.INPUT_UP, 0, false, "");
        var upAndRight = new Bk2FrameInput(0,
                AbstractPlayableSprite.INPUT_UP | AbstractPlayableSprite.INPUT_RIGHT, 0, false, "");

        for (int width : new int[]{320, 352, 400, 528, 800}) {
            var settings = new GameplayCaptureSession.Settings(width, "sonic", "", "off",
                    null, null, null, null, false, false, null, null, false, null, false, false,
                    width == 528 ? "NATIVE" : "EDGE", "NORMAL");
            try (var session = new GameplayCaptureSession(settings)) {
                var config = GameServices.configuration();
                config.setSessionOverride(SonicConfiguration.DISPLAY_HUD_ANCHOR, "DEFAULT");
                session.boot(rom, 0, 0, settings);
                session.loop().enterSpecialStage();
                // Step past entry fade-in while facing straight (hScrollPx == 0).
                for (int f = 0; f < 60; f++) {
                    session.step(null);
                    session.renderFrame();
                }
                RgbaImage straight = session.render();
                saveIfRequested("s3k-bluespheres-" + width + "-straight.png", straight);

                if (width == 320) nativeStraight = straight;
                else assertEquals(0, checkWiderPicture(nativeStraight, straight), "no sphere stands on an old edge here");

                // Run past the next row. Its spheres stay whole, and on their paths, across the old edges.
                int crossing = 0;
                for (int f = 0; f < 24; f++) {
                    session.step(up);
                    RgbaImage ahead = session.render();
                    if (width == 320) nativeAhead.add(ahead);
                    else crossing += crossing(nativeAhead.get(f), ahead);
                }
                assertTrue(width == 320 || crossing > 100, "spheres stop at the old edge at width " + width);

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
                if (width == 320) nativeTurn = turning;
                else checkWiderPicture(nativeTurn, turning);

                config.setSessionOverride(SonicConfiguration.DISPLAY_HUD_ANCHOR, "LEFT_EDGE");
                checkCounterMove(turning, session.render());
            }
        }
    }

    /** A sphere on its way past an old edge can cover the outer 16 columns. Nothing else may change. */
    private static int crossing(RgbaImage original, RgbaImage wide) {
        int side = (wide.width() - original.width()) / 2, changed = 0;
        for (int y = 0; y < original.height(); y++) {
            int src = y * original.width(), dest = y * wide.width() + side;
            assertTrue(Arrays.equals(original.pixels(), src + 16, src + 304, wide.pixels(), dest + 16, dest + 304),
                    "native picture changed on line " + y + " at width " + wide.width());
            for (int x = 0; x < 16; x++) {
                if (original.argb(x, y) != wide.argb(side + x, y)) changed++;
                if (original.argb(319 - x, y) != wide.argb(side + 319 - x, y)) changed++;
            }
        }
        return changed;
    }

    private static int checkWiderPicture(RgbaImage original, RgbaImage wide) {
        int side = (wide.width() - original.width()) / 2;
        int left = 0, right = 0, leftJoin = 0, rightJoin = 0;
        for (int y = 0; y < original.height(); y++) {
            if (wide.argb(side - 1, y) == original.argb(0, y)) leftJoin++;
            if (wide.argb(side + 320, y) == original.argb(319, y)) rightJoin++;
            for (int x = 0; x < side; x++) {
                if ((wide.argb(x, y) & 0xFFFFFF) != 0) left++;
                if ((wide.argb(wide.width() - 1 - x, y) & 0xFFFFFF) != 0) right++;
            }
        }
        assertTrue(Math.min(left, right) > side * 200, "black bars or missing tiles at width " + wide.width());
        // A sky-only extension also fills both sides, but would miss the lower 160 lines here.
        assertTrue(Math.min(leftJoin, rightJoin) > 160, "checkerboard missing at width " + wide.width());
        return crossing(original, wide);
    }

    private static void checkCounterMove(RgbaImage centred, RgbaImage corners) {
        int width = centred.width(), side = (width - 320) / 2;
        int left = 0, right = 0;
        for (int y = 0; y < centred.height(); y++) for (int x = 0; x < width; x++) {
            if (centred.argb(x, y) == corners.argb(x, y)) continue;
            int d = Math.min(x, width - 1 - x);
            assertTrue(y >= 8 && y < 32 && (d >= 16 && d < 96 || d >= side + 16 && d < side + 96),
                    "picture changed outside the counters at " + x + "," + y);
            if (x < width / 2) left++;
            else right++;
        }
        if (side == 0) assertEquals(0, left + right);
        else assertTrue(Math.min(left, right) > 500, "both counters should move at width " + width);
    }

    private static void saveIfRequested(String name, RgbaImage img) throws Exception {
        String outDir = System.getProperty(OUT_DIR_PROP);
        if (outDir == null || outDir.isBlank()) return;
        Path dir = Path.of(outDir);
        Files.createDirectories(dir);
        ScreenshotCapture.savePNG(img, dir.resolve(name));
    }
}
