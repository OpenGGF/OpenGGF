package com.openggf.level;

import com.openggf.camera.CameraPresentationAccess;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameServices;
import com.openggf.game.sonic2.Sonic2LevelEventManager;
import com.openggf.game.sonic2.runtime.HtzRuntimeState;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.objects.SozAct1ArenaController;
import com.openggf.game.sonic3k.objects.SozMinibossInstance;
import com.openggf.game.sonic3k.runtime.HczZoneRuntimeState;
import com.openggf.graphics.RgbaImage;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * High-priority Plane B tiles are replayed over the floor. In a wide picture they must land on the
 * tiles the main pass drew, so the 320-pixel window inside it equals the 320-pixel game exactly.
 */
class TestNativeWidescreenFrontPlanes {
    /** Between the HUD's score block and its lives icon, whose anchors differ by draw mode. */
    private static final int TOP = 64, BOTTOM = 190;
    /** The Golem room: camera minimum $4180, right edge $4310 + 320. */
    private static final int ROOM_LEFT = 0x4180, ROOM_RIGHT = 0x4450;

    private record Picture(RgbaImage image, int worldLeft, int nativeLeft) { }

    @FunctionalInterface private interface Check { void at(int frame); }

    @RequiresRom(SonicGame.SONIC_3K)
    @ParameterizedTest
    @ValueSource(ints = {352, 400, 528, 800})
    void golemRoomDoorwayStaysWithItsDoorAndFloor(int width) throws Exception {
        // The pyramid rising and shaking, its door sliding open, and the Golem in the doorway.
        int[] frames = {840, 1030, 1200};
        Check present = frame -> {
            var objects = GameServices.level().getObjectManager();
            if (frame == 1030) assertFalse(objects.activeObjectsOfType(SozAct1ArenaController.Door.class).isEmpty());
            if (frame == 1200) assertFalse(objects.activeObjectsOfType(SozMinibossInstance.class).isEmpty());
        };
        var rom = RomTestUtils.ensureSonic3kRomAvailable();
        var original = play(rom, 320, "EDGE", Sonic3kZoneIds.ZONE_SOZ, 0, 0x43B0, 0x8E0, 0, present, frames);
        var edge = play(rom, width, "EDGE", Sonic3kZoneIds.ZONE_SOZ, 0, 0x43B0, 0x8E0, 0, present, frames);
        var held = play(rom, width, "NATIVE", Sonic3kZoneIds.ZONE_SOZ, 0, 0x43B0, 0x8E0, 0, present, frames);
        for (int i = 0; i < frames.length; i++) {
            String at = width + " at frame " + frames[i];
            assertWindow(original.get(i), edge.get(i), 0x4310, ROOM_RIGHT, "Edge " + at);
            assertWindow(original.get(i), held.get(i), 0x4310, ROOM_RIGHT, "Native " + at);
            // The margins too: a picture wider than the 512-pixel plane must not repeat it.
            int left = Math.max(ROOM_LEFT, Math.max(edge.get(i).worldLeft(), held.get(i).worldLeft()));
            assertWindow(edge.get(i), held.get(i), left, ROOM_RIGHT, "Native margins " + at);
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void crushingWallIsDrawnWhereItPushes() throws Exception {
        Check chasing = frame -> assertTrue(GameServices.zoneRuntimeRegistry()
                .currentAs(HczZoneRuntimeState.class).orElseThrow().wallChaseBgOverlayActive());
        assertNativeWindow(RomTestUtils.ensureSonic3kRomAvailable(), Sonic3kZoneIds.ZONE_HCZ, 1, 0x690, 0x6A0,
                chasing, 240, 300);
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void earthquakeCeilingStaysWithTheCave() throws Exception {
        Check shaking = frame -> assertTrue(GameServices.zoneRuntimeRegistry()
                .currentAs(HtzRuntimeState.class).orElseThrow().earthquakeActive());
        assertNativeWindow(RomTestUtils.ensureSonic2RomAvailable(), Sonic2LevelEventManager.ZONE_HTZ, 0,
                0x1920, 0x480, shaking, 180, 240);
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void casinoNightReelsStayInsideTheFrameOnEveryDraw() throws Exception {
        // Act 1's linked cage at (1728,480). Draw the same
        // sprite table twice without stepping the machine or the camera.
        var rom = RomTestUtils.ensureSonic2RomAvailable();
        var reference = casinoNight(rom, 320, "EDGE").getFirst();
        assertEquals(0, reference.image().argb(116, 162) & 0xffffff, "black BAR on the first reel");
        var nativeView = casinoNight(rom, 400, "NATIVE");
        var edgeView = casinoNight(rom, 528, "EDGE");
        assertAll(
                () -> assertWindow(reference, nativeView.getFirst(), 1664, 1792, "Native"),
                () -> assertWindow(reference, nativeView.getLast(), 1664, 1792, "Native redraw"),
                () -> assertWindow(reference, edgeView.getFirst(), 1664, 1792, "Edge"),
                () -> assertWindow(reference, edgeView.getLast(), 1664, 1792, "Edge redraw"));
    }

    private static List<Picture> casinoNight(File rom, int width, String mode) throws Exception {
        var settings = new GameplayCaptureSession.Settings(width, "sonic", "tails", "off", null, 1728, 420, null,
                false, false, null, null, false, null, false, false, mode, "NORMAL");
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(rom.toPath(), Sonic2LevelEventManager.ZONE_CNZ, 0, settings);
            for (int i = 0; i < 60; i++) {
                session.step(null);
                session.renderFrame();
            }
            session.step(null);
            return List.of(picture(session), picture(session));
        }
    }

    private static void assertNativeWindow(File rom, int zone, int act, int x, int y, Check check,
                                           int... frames) throws Exception {
        int right = AbstractPlayableSprite.INPUT_RIGHT;
        var original = play(rom, 320, "EDGE", zone, act, x, y, right, check, frames);
        var wide = play(rom, 400, "NATIVE", zone, act, x, y, right, check, frames);
        for (int i = 0; i < frames.length; i++) {
            int left = original.get(i).nativeLeft();
            assertEquals(left, wide.get(i).nativeLeft(), "the draw mode never changes play");
            assertWindow(original.get(i), wide.get(i), left, left + 320, "frame " + frames[i]);
        }
    }

    /** Pictures of a continuous run. Its last stretch repeats exactly after a rewind. */
    private static List<Picture> play(File rom, int width, String mode, int zone, int act, int x, int y,
                                      int input, Check check, int... frames) throws Exception {
        var settings = new GameplayCaptureSession.Settings(width, "sonic", "", "off", null, x, y, null,
                false, false, null, null, false, 50, false, false, mode, "NORMAL");
        var pictures = new ArrayList<Picture>();
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(rom.toPath(), zone, act, settings);
            int frame = 0;
            for (int target : frames) {
                while (frame <= target) {
                    session.step(new Bk2FrameInput(frame++, input, 0, false, ""));
                    // Draw along the way, as play does: the underwater palette settles over early pictures.
                    if (frame % 60 == 0) session.renderFrame();
                }
                check.at(target);
                pictures.add(picture(session));
            }
            var registry = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var before = registry.capture();
            for (int i = 0; i < 40; i++) session.step(new Bk2FrameInput(frame + i, input, 0, false, ""));
            var later = picture(session);
            registry.restore(before);
            for (int i = 0; i < 40; i++) session.step(new Bk2FrameInput(frame + i, input, 0, false, ""));
            assertArrayEquals(later.image().pixels(), picture(session).image().pixels(),
                    mode + " " + width + " picture after rewind");
        }
        return pictures;
    }

    private static Picture picture(GameplayCaptureSession session) {
        var camera = GameServices.camera();
        return new Picture(session.render(), camera.getX() - CameraPresentationAccess.inset(camera), camera.getX());
    }

    private static void assertWindow(Picture expected, Picture actual, int worldLeft, int worldRight, String message) {
        int wrong = 0;
        for (int row = TOP; row < BOTTOM; row++) {
            for (int x = worldLeft; x < worldRight; x++) {
                if (expected.image().argb(x - expected.worldLeft(), row)
                        != actual.image().argb(x - actual.worldLeft(), row)) wrong++;
            }
        }
        assertEquals(0, wrong, "different pixels, " + message);
    }
}
