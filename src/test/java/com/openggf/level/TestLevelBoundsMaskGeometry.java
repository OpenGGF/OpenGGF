package com.openggf.level;

import com.openggf.camera.Camera;
import com.openggf.camera.CameraPresentationAccess;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.camera.CameraBoundaryPresentation;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameServices;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestLevelBoundsMaskGeometry {
    @org.junit.jupiter.api.io.TempDir java.nio.file.Path configDir;

    /** Built-in defaults: the worktree's config.yaml is the user's own and may be widescreen. */
    private com.openggf.configuration.SonicConfigurationService defaultConfig() {
        return com.openggf.configuration.SonicConfigurationService.createStandalone(configDir);
    }

    @ParameterizedTest
    @CsvSource({
            "0, 1, 8032, 930, 800",  // Green Hill 2 ends at x=8448
            "3, 0, 6736, 232, 800",  // Labyrinth 1 floor starts in the next row
            "5, 1, 7904, 1444, 800", // Scrap Brain 2 continues into the corridor
            "5, 1, 7904, 1444, 528"
    })
    @RequiresRom(SonicGame.SONIC_1)
    void signpostCoverFollowsTheExit(int zone, int act, int signX, int signY, int width) throws Exception {
        var settings = new GameplayCaptureSession.Settings(width, "sonic", "", "off", null,
                signX - (zone == 5 ? 128 : 48), signY - 8,
                null, false, false, null, null, false, null, false, false, zone == 5 ? "NATIVE" : "EDGE", "NORMAL");
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic1RomAvailable().toPath(), zone, act, settings);
            var camera = GameServices.camera();
            camera.setMaxY((short) Math.max(camera.getMaxY(), signY - 112));
            camera.updatePosition(true);
            var run = new Bk2FrameInput(0, AbstractPlayableSprite.INPUT_RIGHT, 0, false, "R");
            if (zone == 5) {
                // Signpost art preloads and raises the left limit before contact.
                for (int i = 0; i < 80 && camera.getMinX() == 0; i++) session.step(run);
                assertEquals(camera.getMaxX() - 0x100, camera.getMinX());
                assertTrue(session.player().getCentreX() < signX);
                assertEquals(0, LevelScrollPresentation.captureArenaMask(GameServices.level()).left());
            }
            for (int i = 0; i < 320; i++) session.step(run);
            assertTrue(GameServices.gameState().isActCompletionSignalActive());
            assertEquals(camera.getMaxX(), camera.getMinX());
            var mask = LevelScrollPresentation.captureArenaMask(GameServices.level());
            assertEquals(0, mask.left());
            assertEquals(width, mask.right());
            if (zone == 3) {
                // The water crosses the tally. Clearing only the margin must leave
                // the entire uncovered picture in the same sprite order.
                var transition = GameServices.level().spritePresentationRenderer().boundsMask;
                int right = 617;
                transition.reset();
                transition.advance(new com.openggf.graphics.ArenaMaskState(0, right, 0), camera.getX(), width);
                var covered = session.render();
                transition.reset();
                transition.advance(new com.openggf.graphics.ArenaMaskState(0, 800, 0), camera.getX(), 800);
                var clear = session.render();
                assertNotEquals(covered.argb(790, 0), clear.argb(790, 0));
                for (int y = 0; y < covered.height(); y++) {
                    for (int x = 0; x < right; x++) assertEquals(clear.argb(x, y), covered.argb(x, y));
                }
            }
            if (zone == 5) {
                // The oval has left by the first scroll step, while the results
                // controller is still live. Its $20C exit X is inside this viewport.
                int lock = camera.getMaxX();
                for (int i = 0; i < 1200 && camera.getMaxX() == lock; i++) session.step(run);
                assertEquals(lock + 2, camera.getMaxX());
                int ovalX = (width - 320) / 2 + 0x20C - 128;
                assertTrue((session.render().argb(ovalX, 76) & 0xff) < 64, "oval still visible during scroll");

                // Got_SBZ2_Boundary reaches $2100 after the boss lock and sign unload.
                int left = CameraPresentationAccess.leftWithShake(camera);
                for (int i = 0; i < 400 && camera.getMaxX() < 0x2100; i++) {
                    session.step(run);
                    var corridor = LevelScrollPresentation.captureArenaMask(GameServices.level());
                    assertEquals(0, corridor.left());
                    assertEquals(width, corridor.right());
                    int next = CameraPresentationAccess.leftWithShake(camera);
                    assertTrue(next >= left && next <= left + 4, "the opening corridor must not jump");
                    left = next;
                }
                assertEquals(0x2100, camera.getMaxX());
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"400,NATIVE", "528,NATIVE", "800,NATIVE", "800,EDGE"})
    void palmtreePanicHoldsAtTheLastColumnAcrossRewind(int width, String mode) throws Exception {
        var settings = new GameplayCaptureSession.Settings(width, "sonic", "", "off", null, 10290, 456,
                null, false, false, null, null, false, null, false, false, mode, "NORMAL");
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var session = new GameplayCaptureSession(settings)) {
            session.boot(disc, new SonicCdGameModule(), 0, 0, settings);
            var run = new Bk2FrameInput(0, AbstractPlayableSprite.INPUT_RIGHT, 0, false, "R");
            var camera = GameServices.camera();
            for (int i = 0; i < 175; i++) session.step(run);
            var registry = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var approach = registry.capture();
            int[] positions = new int[140];
            for (int pass = 0; pass < 2; pass++) {
                if (pass == 1) registry.restore(approach);
                for (int i = 0; i < positions.length; i++) {
                    session.step(run);
                    int left = CameraPresentationAccess.leftWithShake(camera);
                    if (pass == 0) positions[i] = left;
                    else assertEquals(positions[i], left);
                    assertTrue(left + width <= 10752);
                    if (i > 0) assertTrue(Math.abs(left - positions[i - 1]) <= 6);
                }
                assertTrue(GameServices.gameState().isActCompletionSignalActive());
                assertFalse(LevelScrollPresentation.captureArenaMask(GameServices.level()).visible(width));
            }
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void slidingResultsLettersCrossTheCoveredMargin() throws Exception {
        var settings = new GameplayCaptureSession.Settings(800, "sonic", "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 3, 1, settings);
            for (int i = 0; i < 200; i++) session.step(null);
            var camera = GameServices.camera();
            camera.setMinX((short) (session.player().getCentreX() - 160));
            camera.setMaxX(camera.getMinX());
            com.openggf.camera.NativeViewportFraming.frameArena(camera);
            camera.updatePosition(true);
            GameServices.level().getObjectManager().createDynamicObject(() ->
                    new com.openggf.game.sonic3k.objects.S3kResultsScreenObjectInstance(
                            com.openggf.game.PlayerCharacter.SONIC_ALONE, 0));
            for (int i = 0; i <= 40; i++) session.step(null);
            var picture = session.render();
            int edge = LevelScrollPresentation.captureArenaMask(GameServices.level()).right();
            assertTrue(edge < 700);
            for (int x = edge; x < picture.width(); x++) {
                for (int y = 48; y < 116; y++) {
                    if ((picture.argb(x, y) & 0xffffff) == 0xffffff) return;
                }
            }
            fail("the incoming white letters were hidden by the cover");
        }
    }

    @Test void twoPlayerSignKeepsBothCameraLimits() {
        var f = new com.openggf.sprites.playable.Sonic2CompetitionObjectFixture();
        var camera = spy(f.cameras[0]);
        doReturn((short) 800).when(camera).getWidth();
        camera.setX((short) 800);
        camera.setMinX((short) 800);
        camera.setMaxX((short) 800);
        f.level.camera = camera;
        f.level.level = mock(Level.class);
        when(f.level.level.getBlockPixelSize()).thenReturn(128);
        f.level.objectManager = f.objects;
        var spawn = new com.openggf.level.objects.ObjectSpawn(960, 64, 0x0D, 0, 0, false, 0);
        f.objects.addDynamicObject(new com.openggf.game.sonic2.objects.SignpostObjectInstance(spawn, "Signpost"));
        assertEquals(new LevelBoundsMaskGeometry.Bounds(800, 800), LevelBoundsMaskGeometry.select(f.level, 800, true));
    }

    /** An entrance limit stops the camera without a border over the act behind it; an arena wall keeps its own. */
    @Test void hostedEntranceLimitAddsNoBorderToAWidePicture() {
        var config = defaultConfig();
        config.setConfigValue(com.openggf.configuration.SonicConfiguration.DISPLAY_ASPECT, "SUPER_32_9");
        config.resolveDisplayAspect();
        config.setConfigValue(com.openggf.configuration.SonicConfiguration.WIDESCREEN_DRAW_MODE, "NATIVE");
        var level = mock(LevelManager.class);
        var camera = new Camera(config);
        level.camera = camera;
        camera.setMaxX((short) 2000);
        com.openggf.camera.NativeViewportFraming.shutEntrance(camera, 1000, 760);
        camera.setX((short) 1000);
        assertEquals(0, LevelScrollPresentation.captureArenaMask(level).left());
        com.openggf.camera.NativeViewportFraming.openEntrance(camera);
        assertEquals(0, camera.getMinX(), "a fight without a wall gets the act's own limit back");

        com.openggf.camera.NativeViewportFraming.shutEntrance(camera, 1000, 760);
        camera.setMinX((short) 1000);
        com.openggf.camera.NativeViewportFraming.openEntrance(camera);
        assertEquals(1000, camera.getMinX(), "an arena wall at the same place stays");
        camera.setX((short) 1900);
        camera.setMinX((short) 1900);
        assertTrue(LevelScrollPresentation.captureArenaMask(level).left() > 0);
    }

    @Test void earlierBoundaryRemainsAuthoritativeUntilFinalLockArrives() {
        var level = mock(LevelManager.class);
        var camera = spy(new Camera(defaultConfig()));
        doReturn((short) 800).when(camera).getWidth();
        camera.setMinX((short) 800);
        camera.setMaxX((short) 1200);
        CameraBoundaryPresentation.approach(camera, 1000, 1000);
        var leader = mock(com.openggf.sprites.playable.AbstractPlayableSprite.class);
        when(leader.getRenderCentreX()).thenReturn((short) 1100);
        camera.setFocusedSprite(leader);
        camera.setX((short) 760);
        level.camera = camera;
        assertEquals(40, LevelScrollPresentation.captureArenaMask(level).left(),
                "entering the destination must not hide the earlier playable strip");
        assertEquals(760, LevelScrollPresentation.captureArenaMask(level).right());
        camera.setMinX((short) 940);
        CameraBoundaryPresentation.approach(camera, 1000, 1000);
        assertEquals(180, LevelScrollPresentation.captureArenaMask(level).left());
        camera.setMinX((short) 1000);
        camera.setMaxX((short) 1000);
        assertEquals(240, LevelScrollPresentation.captureArenaMask(level).left());
        assertEquals(560, LevelScrollPresentation.captureArenaMask(level).right());
    }

    /** Palmtree Panic act 1: the camera stops at 10391 and the map ends at 10752. */
    @Test void extraWalkOutRoomIsShownOnlyWhereTheMapGoesOn() {
        assertEquals(384, rightEdgeAtTheLastCameraStop(16384), "the $40 pixels past the camera stop are playable");
        assertEquals(361, rightEdgeAtTheLastCameraStop(10752), "bare background past the last column is covered");
        assertEquals(320, rightEdgeAtTheLastCameraStop(10700), "the native picture is never covered");
    }

    private int rightEdgeAtTheLastCameraStop(int mapWidth) {
        var level = mock(LevelManager.class);
        var camera = spy(new Camera(defaultConfig()));
        doReturn((short) 400).when(camera).getWidth();
        camera.setMinX((short) 0);
        camera.setMaxX((short) 10391);
        camera.setX((short) 10391);
        level.camera = camera;
        level.level = mock(Level.class);
        // Sonic 1, 2 and CD movement: the player may walk $40 pixels past the camera's stop.
        level.gameModule = mock(com.openggf.game.GameModule.class, RETURNS_DEEP_STUBS);
        when(level.gameModule.getPolicies().rules().playerMovement().levelBoundaryRightStrict()).thenReturn(false);
        when(level.boundaryGameState()).thenReturn(mock(com.openggf.game.GameStateManager.class));
        when(level.getLayerLevelWidthPx((byte) 0)).thenReturn(mapWidth);
        return LevelScrollPresentation.captureArenaMask(level).right();
    }

    @Test void rawWallsCoverOnlyTheColumnsExposedByShake() {
        var config = defaultConfig();
        config.setSessionOverride(com.openggf.configuration.SonicConfiguration.SCREEN_WIDTH_PIXELS, 426);
        config.setSessionOverride(com.openggf.configuration.SonicConfiguration.WIDESCREEN_DRAW_MODE, "EDGE");
        var level = mock(LevelManager.class);
        var camera = level.camera = new Camera(config);
        camera.setMinX((short) 1000);
        camera.setMaxX((short) 1106);
        camera.setX((short) 1000);
        var transition = new LevelBoundsMaskTransition();
        for (int dx : new int[]{-3, 0, 2, 0}) {
            level.frameCounter++;
            camera.setShakeOffsets(dx, 0);
            LevelScrollPresentation.advanceArenaMask(level, transition);
            var sample = transition.sample();
            assertEquals(Math.max(0, -dx), sample.left());
            assertEquals(426 - Math.max(0, dx), sample.right());
            assertEquals(dx != 0, sample.visible(426));
            assertEquals(1000, camera.getX());
        }
    }

    @Test void invertedCurrentDomainRemainsUnmasked() {
        var level = mock(LevelManager.class);
        var camera = spy(new Camera(defaultConfig()));
        doReturn((short) 800).when(camera).getWidth();
        camera.setMinX((short) 1200);
        camera.setMaxX((short) 1000);
        camera.setX((short) 760);
        level.camera = camera;
        assertFalse(LevelScrollPresentation.captureArenaMask(level).visible(800));
    }

    @Test void screenCoordinatePresentationUsesItsWindowWithoutRewritingWorldBounds() {
        var level=mock(LevelManager.class);var camera=spy(new Camera(defaultConfig()));
        doReturn((short)800).when(camera).getWidth();
        camera.setMinX((short)459);camera.setMaxX((short)459);camera.setX((short)0);
        level.camera=camera;
        var provider=mock(com.openggf.game.ZoneFeatureProvider.class,
                withSettings().extraInterfaces(com.openggf.game.internal.NativeArenaCameraFraming.class));
        when(level.getZoneFeatureProvider()).thenReturn(provider);
        var framing=(com.openggf.game.internal.NativeArenaCameraFraming)provider;
        when(framing.presentationNativeHorizontalOrigin()).thenReturn(java.util.OptionalInt.of(240));
        var mask=LevelScrollPresentation.captureArenaMask(level);
        assertEquals(240,mask.left());assertEquals(560,mask.right());
        assertEquals(459,camera.getMinX());assertEquals(459,camera.getMaxX());assertEquals(0,camera.getX());
        when(framing.presentationNativeHorizontalOrigin()).thenReturn(java.util.OptionalInt.empty());
        mask=LevelScrollPresentation.captureArenaMask(level);
        assertEquals(459,mask.left());assertEquals(779,mask.right());
    }
    @Test void sceneOwningItsWidescreenMarginsIsNotMaskedAtLockedNativeBounds() {
        var level=mock(LevelManager.class);var camera=spy(new Camera(defaultConfig()));
        doReturn((short)800).when(camera).getWidth();
        // A lock to one native window (min == max) masks both 240px wings by default.
        camera.setMinX((short)0x500);camera.setMaxX((short)0x500);camera.setX((short)(0x500-240));
        level.camera=camera;
        var provider=mock(com.openggf.game.ZoneFeatureProvider.class,
                withSettings().extraInterfaces(com.openggf.game.internal.NativeArenaCameraFraming.class));
        when(level.getZoneFeatureProvider()).thenReturn(provider);
        var framing=(com.openggf.game.internal.NativeArenaCameraFraming)provider;
        when(framing.presentationNativeHorizontalOrigin()).thenReturn(java.util.OptionalInt.empty());
        var mask=LevelScrollPresentation.captureArenaMask(level);
        assertEquals(240,mask.left());assertEquals(560,mask.right());
        when(framing.ownsWidescreenMargins()).thenReturn(true);
        for(int x:new int[]{-0x8000,0,0x500-240,0x7FFF}){
            camera.setX((short)x);
            assertFalse(LevelScrollPresentation.captureArenaMask(level).visible(800),"camera "+x);
        }
        assertEquals(0x500,camera.getMinX());assertEquals(0x500,camera.getMaxX());
    }
    /**
     * AIZ2_DoShipLoop (sonic3k.asm:105251-105272): the camera advances 4px a frame, both
     * bounds equal it, and at Events_bg+$02 everything moves back $200. In a 400px picture
     * the native window sits 40px in. Without the auto-scroll exemption the world-anchored
     * fade trails into the native window, and the wrap (a jump wider than the picture)
     * drops the fade history and snaps both margins to opaque static.
     */
    @Test void autoScrollLockFollowingTheCameraNeverMasksTheMarginsAcrossItsLoopWrap() {
        assertTrue(maxShipLoopMaskOpacity(false, 40, 360) > 0.5f,
                "negative control: the moving lock must darken the native window without the exemption");
        assertEquals(1f, maxShipLoopWrapMarginOpacity(false), 0.0001f,
                "negative control: the wrap must snap the margins opaque without the exemption");
        assertEquals(0f, maxShipLoopMaskOpacity(true, 0, 400), "auto-scroll lock must leave the whole picture unmasked");
        assertEquals(0f, maxShipLoopWrapMarginOpacity(true));
    }

    private float maxShipLoopMaskOpacity(boolean followsAutoScroll, int fromX, int toX) {
        float max = 0;
        for (float[] row : shipLoopSamples(followsAutoScroll))
            for (int x = fromX; x < toX; x++) max = Math.max(max, row[x]);
        return max;
    }

    private float maxShipLoopWrapMarginOpacity(boolean followsAutoScroll) {
        float[] wrap = shipLoopSamples(followsAutoScroll).get(SHIP_LOOP_WRAP_FRAME);
        float max = 0;
        for (int x = 0; x < 40; x++) max = Math.max(max, Math.max(wrap[x], wrap[399 - x]));
        return max;
    }

    private static final int SHIP_LOOP_WRAP_FRAME = 60;

    private java.util.List<float[]> shipLoopSamples(boolean followsAutoScroll) {
        // NATIVE 400px draw mode from an isolated configuration, never the user's config.yaml.
        var config = defaultConfig();
        config.setSessionOverride(com.openggf.configuration.SonicConfiguration.SCREEN_WIDTH_PIXELS, 400);
        config.setSessionOverride(com.openggf.configuration.SonicConfiguration.WIDESCREEN_DRAW_MODE, "NATIVE");
        var camera = new Camera(config);
        assertEquals(320, camera.getWidth());
        assertEquals(400, com.openggf.camera.CameraPresentationAccess.width(camera));
        var level = mock(LevelManager.class);
        level.camera = camera;
        var provider = mock(com.openggf.game.ZoneFeatureProvider.class,
                withSettings().extraInterfaces(com.openggf.game.internal.NativeArenaCameraFraming.class));
        when(level.getZoneFeatureProvider()).thenReturn(provider);
        var framing = (com.openggf.game.internal.NativeArenaCameraFraming) provider;
        when(framing.presentationNativeHorizontalOrigin()).thenReturn(java.util.OptionalInt.empty());
        when(framing.nativeBoundsFollowAutoScroll()).thenReturn(followsAutoScroll);
        var transition = new LevelBoundsMaskTransition();
        var samples = new java.util.ArrayList<float[]>();
        int nativeX = 0x4440 - 4 * (SHIP_LOOP_WRAP_FRAME + 1);
        for (int frame = 0; frame < 120; frame++) {
            nativeX += 4;
            if (nativeX >= 0x4440) nativeX -= 0x200;
            camera.setMinX((short) nativeX);
            camera.setMaxX((short) nativeX);
            camera.setX((short) nativeX);
            camera.copyLivePositionToScreenEventWords();
            assertEquals(40, com.openggf.camera.CameraPresentationAccess.inset(camera));
            level.frameCounter = frame;
            // LevelSpritePresentation.prepare's call.
            transition.advance(LevelScrollPresentation.captureArenaMask(level),
                    com.openggf.camera.CameraPresentationAccess.leftWithShake(camera),
                    com.openggf.camera.CameraPresentationAccess.width(camera));
            float[] row = new float[400];
            for (int x = 0; x < 400; x++) row[x] = transition.sample().opacityAt(x);
            samples.add(row);
            assertEquals(nativeX, camera.getMinX());
            assertEquals(nativeX, camera.getMaxX());
        }
        return samples;
    }

    @Test void nativeScreenProjectionUsesPublishedCopiesAndShakeAtEveryPresetWidth() {
        int[] widths={320,352,400,528,800},insets={0,16,40,104,240};
        for(int i=0;i<widths.length;i++){
            var camera=spy(new Camera(defaultConfig()));doReturn((short)widths[i]).when(camera).getWidth();
            camera.setX((short)0);camera.setY((short)204);
            camera.setXCopy((short)608);camera.setYCopy((short)269);camera.setShakeOffsets(3,-2);
            assertEquals(611+insets[i],com.openggf.game.sonic3k.ending.EndingScreenProjection.nativeHorizontalOrigin(camera));
            assertEquals(128+insets[i],com.openggf.game.sonic3k.ending.EndingScreenProjection.worldX(camera,256)-camera.getXWithShake());
            assertEquals(96,com.openggf.game.sonic3k.ending.EndingScreenProjection.worldY(camera,224)-camera.getYWithShake());
            assertEquals(0,camera.getX());assertEquals(204,camera.getY());
            assertEquals(608,camera.getXCopy());assertEquals(269,camera.getYCopy());
        }
    }
}
