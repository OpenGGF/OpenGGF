package com.openggf.game.sonic3k.objects;

import com.openggf.camera.CameraPresentationAccess;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameServices;
import com.openggf.game.rewind.RewindDeterminismAuditor;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.route.RouteFiles;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestSszActOnePresentation {
    private static GameplayCaptureSession.Settings settings(int width, boolean launch) {
        return new GameplayCaptureSession.Settings(width, "sonic", "tails,knuckles", "off", null,
                launch ? 0x1A40 : null, launch ? 0x66C : null, null, false, false,
                launch ? null : 4344, null, launch, 50, false, false, "NATIVE", "NORMAL");
    }

    private static void boot(GameplayCaptureSession game, GameplayCaptureSession.Settings settings) throws Exception {
        game.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), Sonic3kZoneIds.ZONE_SSZ, 0, settings);
    }

    private static void startLaunch(GameplayCaptureSession game, GameplayCaptureSession.Settings settings)
            throws Exception {
        boot(game, settings);
        // sub_575EA suspends Y wrapping before the results flag. Starting straight
        // on that flag would wrap the parked $7FFF and delay Obj_583BE's crumble.
        var camera = GameServices.camera();
        for (int i = 0; i < 130 && (camera.getMinY() != 0x5C0 || camera.getY() != 0x5C0); i++) {
            game.step(null);
        }
        assertEquals(0x5C0, camera.getMinY());
        assertEquals(0x5C0, camera.getY());
        GameServices.gameState().setEndOfLevelFlag(true);
    }

    @Test
    void wideArrivalKeepsTheEntireCloudStrip() throws Exception {
        var settings = settings(400, false);
        try (var game = new GameplayCaptureSession(settings)) {
            boot(game, settings);
            for (int i = 0; i < 300; i++) game.step(null);
            game.render();
            // loc_5786A fills 32 blocks starting at layout X $1C00, even as the bands drift.
            var tiles = GameServices.level().getTilemapManager();
            assertEquals(0x1C00, tiles.getBgTilemapBaseX());
            assertEquals(64, tiles.getBackgroundTilemapWidthTiles());
        }
    }

    @Test
    void crouchingBesideTheSwitchMakesKnucklesWaveSonicOn() throws Exception {
        var settings = settings(400, false);
        var route = RouteFiles.read(Path.of(
                "src/test/resources/routes/s3k/ssz1-sonic-tails-first-post-320.route.json"));
        try (var game = new GameplayCaptureSession(settings)) {
            boot(game, settings);
            for (int i = 0; i < 1427; i++) game.step(route.tape().row(i).toEngine(i));
            var knuckles = GameServices.level().getObjectManager().getActiveObjects().stream()
                    .filter(CutsceneKnucklesSszInstance.class::isInstance)
                    .map(CutsceneKnucklesSszInstance.class::cast).findFirst().orElseThrow();
            for (int i = 0; i < 27; i++) game.step(new Bk2FrameInput(i, AbstractPlayableSprite.INPUT_LEFT, 0, false, ""));
            assertTrue(knuckles.mappingFrameForTest() < 4);
            for (int i = 0; i < 50; i++) game.step(new Bk2FrameInput(i, AbstractPlayableSprite.INPUT_DOWN, 0, false, ""));
            assertEquals(4, knuckles.mappingFrameForTest());
            for (int i = 0; i < 8; i++) game.step(null);
            assertEquals(5, knuckles.mappingFrameForTest());
        }
    }

    @Test
    void towerStaysInFrontOfTheDeathEgg() throws Exception {
        for (int width : new int[]{320, 400}) {
            var settings = settings(width, true);
            try (var game = new GameplayCaptureSession(settings)) {
                startLaunch(game, settings);
                for (int i = 0; i <= 1125; i++) game.step(null);
                var picture = game.render();
                int centre = 160 + CameraPresentationAccess.inset(GameServices.camera());
                // Bright green tower tiles on both sides of its centre, above the front ramp.
                for (int dx : new int[]{-40, 40}) {
                    int green = 0;
                    for (int y = 84; y < 124; y++) {
                        int rgb = picture.argb(centre + dx, y);
                        if (((rgb >> 8) & 255) > (rgb & 255)) green++;
                    }
                    assertTrue(green > 16, "Missing tower at " + dx + " in " + width);
                }
            }
        }
    }

    @Test
    void thirdRunnerFollowsTheSameSpiralBehindTails() throws Exception {
        var settings = settings(400, true);
        try (var game = new GameplayCaptureSession(settings)) {
            game.enableLiveRewind();
            startLaunch(game, settings);
            for (int i = 0; i < 130; i++) game.step(null);
            var team = GameServices.sprites().getRegisteredSidekicks();
            var tails = team.getFirst();
            var knuckles = team.get(1);
            assertTrue(knuckles.getYSpeed() < 0, "The third runner jumps off the platform too");
            for (int i = 130; i < 600; i++) game.step(null);
            int x = tails.getCentreX(), y = tails.getCentreY();
            for (int i = 0; i < 8; i++) game.step(null);
            assertEquals(x, knuckles.getCentreX());
            assertEquals(y - 4, knuckles.getCentreY(), "Only Tails has the short sprite offset");

            var level = GameServices.level();
            int end = level.getFrameCounter();
            var registry = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var picture = game.render().pixels().clone();
            var expected = registry.capture();
            game.holdLiveRewind(true);
            for (int i = 0; i < 90 && level.getFrameCounter() > end - 50; i++) game.step(null);
            game.holdLiveRewind(false);
            assertEquals(end - 50, level.getFrameCounter());
            for (int i = 0; i < 90 && level.getFrameCounter() < end; i++) game.step(null);
            assertEquals(end, level.getFrameCounter());
            assertArrayEquals(picture, game.render().pixels());
            new RewindDeterminismAuditor(message -> fail(message)).report(end - 50, end, expected, registry.capture());
        }
    }
}
