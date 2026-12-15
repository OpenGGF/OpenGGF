package com.openggf.level;

import com.openggf.game.GameServices;
import com.openggf.game.resources.PlcLifecyclePhase;
import com.openggf.graphics.GraphicsSceneInternalAccess;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.opentest4j.AssertionFailedError;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.opengl.GL11.*;

@RequiresRom(SonicGame.SONIC_1)
class TestEncounterDissolveSpritePixels {
    @Test
    void onlyLiveSonicDrawsAtNativeTilePriorityThroughoutTheDissolve() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, 64, 136);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic1RomAvailable().toPath(), 0, 0, settings);
            session.step(null);
            var level = GameServices.level();
            var camera = GameServices.camera();
            var sonic = session.player();
            var tilesOnly = LevelManager.LevelRenderOptions.tilesOnly();
            var playerOnly = new LevelManager.LevelRenderOptions(true, false, false, false, false, false, false);
            publishSprites(level);
            int installFrame = level.getFrameCounter();
            var retaining = new LevelRunway.State(null, 0, true, -1);
            level.runway.restore(new LevelRunway.Snapshot(retaining, null, -1, -1));
            RgbaImage outgoingTiles = draw(level, tilesOnly);
            RgbaImage outgoing = draw(level, playerOnly);

            // The right side of the Green Hill loop has opaque priority tiles and gaps.
            // Use the same incoming scene with Sonic given both tile priority settings
            // to identify the pixels that must remain covered during the dissolve.
            camera.setX((short) 5520);
            camera.setY((short) 550);
            level.parallaxManager.update(0, 0, camera, installFrame);
            var installed = new LevelRunway.State(null, 0, false, installFrame);
            level.runway.restore(new LevelRunway.Snapshot(installed, null, -1, -1));

            level.setFrameCounter(installFrame + LevelRunway.DISSOLVE_FRAMES);
            RgbaImage incomingTiles = draw(level, tilesOnly);
            var priority = findPartlyOccludedSonic(level, sonic, playerOnly, incomingTiles);
            RgbaImage live = priority.normal();
            RgbaImage inFront = priority.inFront();

            // The old frame-zero blend replaced the incoming picture with the
            // entire outgoing one, including Sonic. Feed that picture to the oracle.
            var failure = assertThrows(AssertionFailedError.class,
                    () -> assertDissolve(0, outgoingTiles, outgoing, incomingTiles, live, inFront, outgoing));
            assertTrue(failure.getMessage().startsWith("tile shows through at frame 0")
                    || failure.getMessage().startsWith("live Sonic keeps his colour at frame 0"),
                    failure::getMessage);
            for (int frame : new int[]{0, 11, LevelRunway.DISSOLVE_FRAMES}) {
                level.setFrameCounter(installFrame + frame);
                assertDissolve(frame, outgoingTiles, outgoing, incomingTiles, live, inFront, draw(level, playerOnly));
            }
        }
    }

    private record PriorityPictures(RgbaImage normal, RgbaImage inFront) { }

    private static PriorityPictures findPartlyOccludedSonic(LevelManager level, AbstractPlayableSprite sonic,
                                                            LevelManager.LevelRenderOptions playerOnly,
                                                            RgbaImage tiles) {
        // Find an overlap along the loop using the real mask. Sonic's mapping
        // need not overlap the exact priority pixels covered by another object.
        for (int y = 664; y <= 704; y += 8) {
            NativePositionOps.writeYPosResetSubpixel(sonic, y);
            for (int x = 5580; x <= 5804; x += 8) {
                NativePositionOps.writeXPosResetSubpixel(sonic, x);
                sonic.setHighPriority(true);
                publishSprites(level);
                RgbaImage inFront = draw(level, playerOnly);
                sonic.setHighPriority(false);
                publishSprites(level);
                RgbaImage normal = draw(level, playerOnly);
                int visible = 0;
                int occluded = 0;
                for (int i = 0; i < normal.pixels().length; i++) {
                    if (normal.pixels()[i] != tiles.pixels()[i]) visible++;
                    else if (inFront.pixels()[i] != tiles.pixels()[i]) occluded++;
                }
                if (visible > 20 && occluded > 20) return new PriorityPictures(normal, inFront);
            }
        }
        return fail("Green Hill loop must cover some visible Sonic pixels with high-priority tiles");
    }

    private static void publishSprites(LevelManager level) {
        var sprites = GameServices.sprites();
        sprites.refreshPlayableRenderFlags(GameServices.camera());
        LevelSpritePresentation.prepare(level, sprites);
        LevelSpritePresentation.publish(level, PlcLifecyclePhase.ORDINARY_LEVEL);
    }

    private static RgbaImage draw(LevelManager level, LevelManager.LevelRenderOptions options) {
        level.setClearColor();
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        level.drawWithRenderOptions(GameServices.sprites(), options);
        GraphicsSceneInternalAccess.flushHostScene(GameServices.graphics());
        return ScreenshotCapture.captureFramebuffer(320, 224);
    }

    private static void assertDissolve(int frame, RgbaImage outgoingTiles, RgbaImage outgoing,
                                       RgbaImage incomingTiles, RgbaImage live, RgbaImage inFront, RgbaImage actual) {
        int retired = 0;
        int visible = 0;
        int occluded = 0;
        float opacity = 1 - frame / (float) LevelRunway.DISSOLVE_FRAMES;
        int tolerance = frame == 11 ? 1 : 0;
        for (int i = 0; i < actual.pixels().length; i++) {
            int source = outgoingTiles.pixels()[i];
            int target = incomingTiles.pixels()[i];
            int sprite = live.pixels()[i];
            int pixel = actual.pixels()[i];
            if (sprite != target) {
                visible++;
                assertEquals(sprite, pixel, "live Sonic keeps his colour at frame " + frame + ", pixel " + i);
            } else if (inFront.pixels()[i] != target || outgoing.pixels()[i] != source) {
                if (inFront.pixels()[i] != target) occluded++;
                if (outgoing.pixels()[i] != source) retired++;
                for (int shift = 0; shift <= 16; shift += 8) {
                    int expected = Math.round(((source >>> shift) & 255) * opacity
                            + ((target >>> shift) & 255) * (1 - opacity));
                    assertEquals(expected, (pixel >>> shift) & 255, tolerance,
                            "tile shows through at frame " + frame + ", pixel " + i);
                }
            }
        }
        assertTrue(retired > 20 && visible > 20 && occluded > 20,
                "test requires visible pixels at both positions and partial tile occlusion: retired="
                        + retired + ", visible=" + visible + ", occluded=" + occluded);
        if (frame == LevelRunway.DISSOLVE_FRAMES) {
            assertArrayEquals(live.pixels(), actual.pixels(), "the final frame matches the stock scene");
        }
    }
}
