package com.openggf.level;

import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameServices;
import com.openggf.game.sonic2.Sonic2ObjectArtKeys;
import com.openggf.game.sonic2.scroll.Sonic2ZoneConstants;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.SpritePresentation;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_2)
class TestChemicalPlantPresentation {
    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void movingCameraPublishesBothPlanesAndTheEarlierPylonTogether(int act) throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.enableInterpolation();
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), Sonic2ZoneConstants.ZONE_CPZ, act, settings);
            var camera = GameServices.camera();
            var level = GameServices.level();
            var tables = level.spritePresentationRenderer().spriteTables;
            int x = camera.getX(), y = camera.getY(), beforeX = x, beforeY = y;
            // Both routes cross this point on a slope. Skip all intermediate draws.
            for (int tick = 0; camera.getX() < 176; tick++) {
                assertTrue(tick < 160, "Reach the first steelwork");
                beforeX = x;
                beforeY = y;
                x = camera.getX();
                y = camera.getY();
                session.step(new Bk2FrameInput(tick, AbstractPlayableSprite.INPUT_RIGHT, 0, false, "R"));
            }
            assertNotEquals(x, camera.getX());
            assertNotEquals(y, camera.getY());
            var scroll = tables.publishedScroll();
            assertNotNull(scroll);
            assertEquals(x, scroll.registers().cameraX());
            assertEquals(y, scroll.registers().foregroundY());
            assertEquals(y >> 2, scroll.registers().backgroundY());
            assertEquals(-x, scroll.horizontal()[0] >> 16);
            assertEquals(-(x >> 3), (short) scroll.horizontal()[0]);

            var map = level.getCurrentLevel().getMap();
            assertNotEquals(map.getValue(1, 0, 1), map.getValue(1, 4, 1));
            assertEquals(map.getValue(1, 0, 1), map.getValue(1, 6, 1));
            assertEquals(6 * LevelConstants.BLOCK_WIDTH, scroll.registers().backgroundPeriod());

            // RunObjects used the camera before that same loop's deformation.
            int left = 512 - 128 - 16 - (beforeX >> 1) - (beforeX >> 2);
            int top = -((beforeY >> 1) & 63);
            int base = level.getObjectRenderManager().getRenderer(Sonic2ObjectArtKeys.CPZ_PYLON).getPatternBase();
            var pylon = tables.published().tiles().stream()
                    .filter(t -> t.layer() == SpritePresentation.Layer.OBJECT
                            && t.patternId() >= base && t.patternId() < base + 16).toList();
            assertTrue(pylon.stream().anyMatch(t -> t.x() == left && t.y() == top + 64));
            assertTrue(pylon.stream().allMatch(t -> t.palette() == 3 && !t.priority()));

            session.render(PictureSelection.between(.5));
            assertEquals("BLENDED", session.lastMotionOutcome());
            var shown = session.render(PictureSelection.LATEST);
            var background = session.render(false);
            int steel = 0;
            for (int row = 0; row < 40; row++) {
                for (int col = left; col < left + 32; col++) {
                    if (shown.argb(col, row) != background.argb(col, row)) steel++;
                }
            }
            assertTrue(steel > 0, "Visible steelwork above the track");
            assertArrayEquals(shown.pixels(), session.render(PictureSelection.LATEST).pixels());
            assertSame(scroll, tables.publishedScroll());

            var registry = com.openggf.game.session.SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var checkpoint = registry.capture();
            session.step(new Bk2FrameInput(level.getFrameCounter(), AbstractPlayableSprite.INPUT_RIGHT, 0, false, "R"));
            var next = session.render(PictureSelection.LATEST);
            registry.restore(checkpoint);
            var restored = session.render(PictureSelection.between(.5));
            assertEquals("INACTIVE", session.lastMotionOutcome(), "A real restore drops the previous motion pair");
            assertArrayEquals(shown.pixels(), restored.pixels());
            session.step(new Bk2FrameInput(level.getFrameCounter(), AbstractPlayableSprite.INPUT_RIGHT, 0, false, "R"));
            assertArrayEquals(next.pixels(), session.render(PictureSelection.LATEST).pixels());
        }
    }

    @Test
    void nativeWidescreenKeepsThePlayerOverTheTrackAsTheLeftMarginOpens() throws Exception {
        var standard = leavingStart(320);
        var wide = leavingStart(400);
        assertEquals(standard.x(), wide.x());
        assertTrue(wide.x() > 0 && wide.x() < 40, "Moving between the bound and the centred margin");
        int compared = 0;
        // On the starting straight the player is centred at (160,96). The
        // wider sky can differ, so compare only the visible sprite pixels.
        for (int y = 72; y < 120; y++) {
            for (int x = 136; x < 184; x++) {
                int pixel = standard.scene().argb(x, y);
                if (pixel == standard.terrain().argb(x, y)) continue;
                assertEquals(pixel, wide.scene().argb(x + wide.x(), y));
                compared++;
            }
        }
        assertTrue(compared > 100, "Visible player in the native picture");
    }

    private record Shot(int x, RgbaImage scene, RgbaImage terrain) { }

    private static Shot leavingStart(int width) throws Exception {
        var settings = new GameplayCaptureSession.Settings(width, "sonic", "", "off", null, null, null,
                null, false, false, null, null, false, null, false, false, "NATIVE", "NORMAL");
        try (var session = new GameplayCaptureSession(settings)) {
            session.enableInterpolation();
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), Sonic2ZoneConstants.ZONE_CPZ, 0, settings);
            var camera = GameServices.camera();
            int start = session.player().getCentreX();
            boolean checked = false;
            int x = 0;
            for (int tick = 0; x < 16; tick++) {
                assertTrue(tick < 100, "Camera leaves the starting bound");
                x = camera.getX();
                session.step(new Bk2FrameInput(tick, AbstractPlayableSprite.INPUT_RIGHT, 0, false, "R"));
                if (!checked && session.player().getCentreX() > start) {
                    // Native widescreen is still preparing dormant objects at
                    // the left bound. This is ordinary play, not a rewind.
                    session.render(PictureSelection.between(.5));
                    assertEquals("BLENDED", session.lastMotionOutcome());
                    checked = true;
                }
            }
            assertTrue(checked);
            assertNotEquals(x, camera.getX());
            return new Shot(x, session.render(PictureSelection.LATEST), session.render(false));
        }
    }
}
