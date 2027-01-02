package com.openggf.game;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.ghost.GhostFrameSampler;
import com.openggf.game.launch.DonationPlan;
import com.openggf.game.sonic2.Sonic2LevelEventManager;
import com.openggf.game.sonic2.constants.Sonic2AnimationIds;
import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.game.sonic2.objects.badniks.SpikerDrillObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.objects.AizGiantRideVineObjectInstance;
import com.openggf.game.sonic3k.objects.AizRideVineObjectInstance;
import com.openggf.game.sonic3k.objects.MGZPulleyObjectInstance;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.render.SpritePieceRenderer;
import com.openggf.physics.Direction;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.art.UprightHangArt;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.PlayableSpriteInternalAccess;
import com.openggf.sprites.render.PlayerResidentBanks;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks borrowed Sonic on S3K object-controlled poses and Sonic 2's scripted grips.
 */
@Isolated
class TestS1DonorPosesInS3k {
    private static final String OUT_DIR_PROP = "openggf.test.s1.donor.poses.outDir";

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void carnivalNightCarryDrawsTheHostMappingOnBorrowedHostArt() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "tails", "s2",
                RomTestUtils.ensureSonic2RomAvailable().toPath(), null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), Sonic3kZoneIds.ZONE_CNZ, 0, settings);
            var sonic = session.player();
            for (int i = 0; i < 100 && sonic.getMappingFrame() != 0x92; i++) {
                session.step(null);
            }
            assertTrue(sonic.isObjectMappingFrameControl());
            assertEquals(0x11, sonic.getAnimationId(), "Recordings keep Sonic 2's carried animation ID");
            assertEquals(0x92, sonic.getMappingFrame());
            assertEquals(sonic.getMappingFrame(), PlayableSpriteInternalAccess.drawnMappingFrame(sonic));
        }
    }

    /** A Player 2 grab follows Sonic's Animate call, so its first picture precedes the first carry mapping. */
    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void playerTwoGrabDrawsTheFirstGripBeforeTheCarryWritesAMapping() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "tails", "s2",
                RomTestUtils.ensureSonic2RomAvailable().toPath(), null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            // Only a native Tails can fly to Sonic; a whole-team Sonic 2 donation disables the grab.
            var config = GameServices.configuration();
            config.setSessionOverride(SonicConfiguration.CROSS_GAME_SOURCE, DonationPlan.CUSTOM);
            config.setSessionOverride(SonicConfiguration.CROSS_GAME_DONATIONS, "s2,s3k");
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), Sonic3kZoneIds.ZONE_AIZ, 0, settings);
            var sonic = session.player();
            var tails = GameServices.sprites().getSidekicks().getFirst();
            for (int i = 0; i < 120 && !sonic.isObjectControlled(); i++) {
                if (tails.getDoubleJumpFlag() != 0) {
                    NativePositionOps.writeXPosPreserveSubpixel(sonic, tails.getCentreX());
                    NativePositionOps.writeYPosPreserveSubpixel(sonic, tails.getCentreY() + 0x26);
                    sonic.setAir(true);
                    sonic.setXSpeed((short) 0);
                    sonic.setYSpeed((short) 0);
                }
                int jump = (i & 4) != 0 ? AbstractPlayableSprite.INPUT_JUMP : 0;
                session.step(new Bk2FrameInput(i, 0, 0, false, jump, jump != 0 ? 1 : 0, false, "P2 flight"));
            }
            assertTrue(tails.getTailsCarryController().isCarrying(sonic), "Player 2 picks Sonic up");
            assertNotEquals(0x91, sonic.getMappingFrame(), "The carry has not written a mapping yet");
            assertEquals(0x91, PlayableSpriteInternalAccess.drawnMappingFrame(sonic));
            session.step(null);
            assertEquals(0x91, sonic.getMappingFrame(), "The next carry pass writes the same grip");
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void borrowedS1SonicIsVisibleOnAizVineAndAllS3kObjectPoses() throws Exception {
        Path s3kRom = RomTestUtils.ensureSonic3kRomAvailable().toPath();
        Path s1Rom = RomTestUtils.ensureSonic1RomAvailable().toPath();
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "s1",
                s1Rom, null, null, null, false, false);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(s3kRom, 0, 0, settings);
            assertTrue(CrossGameFeatureProvider.isActive(), "S1 donor should be active");
            AbstractPlayableSprite player = session.player();
            assertNotNull(player);

            // Find the first real AIZ1 ride vine in the ROM object layout.
            var level = GameServices.level();
            var vineSpawn = level.getCurrentLevel().getObjects().stream()
                    .filter(s -> s.objectId() == 0x06 || s.objectId() == 0x0C)
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("No AIZ1 ride vine found in layout"));

            // Move Sonic next to the vine and snap the camera so ObjectManager spawns it immediately.
            NativePositionOps.writeXPosPreserveSubpixel(player, vineSpawn.x());
            NativePositionOps.writeYPosPreserveSubpixel(player, vineSpawn.y() + 0x40);
            player.setAir(true);
            var camera = GameServices.camera();
            camera.updatePosition(true);
            level.getObjectManager().reset(camera.getX());
            for (int i = 0; i < 6; i++) {
                session.step(null);
                session.renderFrame();
            }

            ObjectInstance vine = level.getObjectManager().getActiveObjects().stream()
                    .filter(o -> o instanceof AizRideVineObjectInstance || o instanceof AizGiantRideVineObjectInstance)
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("AIZ1 ride vine did not activate near " + vineSpawn));

            // Place Sonic right onto the vine's grab point so AizVineHandleLogic captures him organically.
            var homingVine = (com.openggf.level.objects.homing.HomingTargetSource) vine;
            var target = homingVine.homingTarget(player);
            int grabX = target != null ? target.x() : vineSpawn.x();
            int grabY = target != null ? target.y() - 8 : vineSpawn.y() + 0x54;
            NativePositionOps.writeXPosPreserveSubpixel(player, grabX);
            NativePositionOps.writeYPosPreserveSubpixel(player, grabY);
            player.setXSpeed((short) 0);
            player.setYSpeed((short) 0);
            player.setAir(true);

            boolean grabbed = false;
            for (int i = 0; i < 30; i++) {
                session.step(null);
                if (player.isObjectMappingFrameControl()) {
                    grabbed = true;
                    break;
                }
                var updatedTarget = homingVine.homingTarget(player);
                if (updatedTarget != null) {
                    NativePositionOps.writeXPosPreserveSubpixel(player, updatedTarget.x());
                    NativePositionOps.writeYPosPreserveSubpixel(player, updatedTarget.y() - 8);
                    player.setXSpeed((short) 0);
                    player.setYSpeed((short) 0);
                }
            }
            assertTrue(grabbed, "AIZ vine should grab Sonic and set objectMappingFrameControl");

            // Advance a few frames while swinging so the vine drives raw S3K hang frames (0x90..0x92).
            for (int i = 0; i < 6; i++) {
                session.step(null);
                session.renderFrame();
            }
            assertTrue(player.isObjectMappingFrameControl(), "Sonic should still be hanging on the vine");
            int rawVineFrame = player.getMappingFrame();
            assertTrue(rawVineFrame >= 0x78, "Expected raw S3K vine mapping frame, got 0x"
                    + Integer.toHexString(rawVineFrame));

            RgbaImage withSonic = session.render();
            saveIfRequested("aiz-vine-s1-sonic.png", withSonic);
            int vineScreenX = player.getCentreX() - camera.getX();
            int vineScreenY = player.getCentreY() - camera.getY();

            int vineDiffPixels = measureDrawnSonicPixelsOnSameTick(
                    session, level, player, vineScreenX - 24, vineScreenY - 24, 48, 48);
            assertTrue(vineDiffPixels >= 80,
                    "Borrowed S1 Sonic on AIZ vine (raw frame 0x" + Integer.toHexString(rawVineFrame)
                            + ") drew only " + vineDiffPixels + " visible pixels (expected visible hanging sprite)");
            int drawnVineFrame = com.openggf.sprites.playable.PlayableSpriteInternalAccess.drawnMappingFrame(player);
            assertHangsUpright(player, drawnVineFrame, "S3K vine pose 0x" + Integer.toHexString(rawVineFrame));

            // Unload the vine so no stage object overwrites Sonic's position or mappingFrame
            // while we verify real SAT + DPLC rendering for frame 0 and every S3K object pose.
            level.getObjectManager().reset(camera.getX() + 0x2000);
            player.setObjectControlled(true);
            player.setObjectMappingFrameControl(true);
            player.setXSpeed((short) 0);
            player.setYSpeed((short) 0);
            int parkScreenX = player.getCentreX() - camera.getX();
            int parkScreenY = player.getCentreY() - camera.getY();

            player.setMappingFrame(0);
            assertEquals(0, com.openggf.sprites.playable.PlayableSpriteInternalAccess.drawnMappingFrame(player),
                    "Frame 0 (MS_Null hide pose) must resolve to 0");
            session.step(null);
            session.step(null);
            assertEquals(0, measureDrawnSonicPixelsOnSameTick(
                            session, level, player, parkScreenX - 24, parkScreenY - 24, 48, 48),
                    "Frame 0 (MS_Null hide pose) must remain blank");

            int[] spotChecks = {
                    0x24, // bar/release
                    0x31, 0x3C, // gravity-loop
                    0x49, 0x54, // cage-entry
                    0x55, 0x5B, // twist
                    0x5C, 0x62, // pole
                    0x63, 0x68, // bar
                    0x69, 0x77, // tumble
                    0x78, 0x7F, // swing
                    0x80, 0x85, // chain
                    0x8A, 0x8D, // carry
                    0x90, 0x91, 0x92, 0x93, // hang (AIZ vine / SOZ wire)
                    0x94, 0x95, // bar-end
                    0x96, 0x9A, // roll
                    0xB0, // emerald/look-tails
                    0xB4, 0xB5, // cutscene-hurt
                    0xBA, // ride/stand
                    0xC0, // crane/release
                    0xC4, // emerald/look
                    0xCA, // crane/fall
                    0xCB, // hang/crane
                    0xD6, // emerald/look-knux
                    0xDA, // DEZ gravity tube extra
                    0xDF, 0xE3, // wall-run
                    0xE4, 0xE5, 0xE9, 0xEA, // parachute / SSZ elevator bar
                    0xEF, 0xFA, // corkscrew
                    0xFE, // unmapped out-of-range fallback safety net
            };
            var artFrames = com.openggf.sprites.render.PlayerResidentBanks
                    .presentationArt(player.getSpriteRenderer()).mappingFrames();
            for (int hostFrame : spotChecks) {
                player.setObjectMappingFrameControl(true);
                player.setMappingFrame(hostFrame);
                int resolved = com.openggf.sprites.playable.PlayableSpriteInternalAccess.drawnMappingFrame(player);
                assertTrue(resolved > 0 && resolved < artFrames.size()
                                && !artFrames.get(resolved).pieces().isEmpty(),
                        "S3K pose 0x" + Integer.toHexString(hostFrame)
                                + " resolved to non-drawable S1 frame 0x" + Integer.toHexString(resolved));
                // Step through the V-int DPLC + SAT publication pipeline so the resolved pose renders live.
                session.step(null);
                session.step(null);
                session.step(null);
                int visible = measureDrawnSonicPixelsOnSameTick(
                        session, level, player, parkScreenX - 24, parkScreenY - 24, 48, 48);
                assertTrue(visible >= 40,
                        "Borrowed S1 Sonic drew only " + visible + " pixels for S3K object pose 0x"
                                + Integer.toHexString(hostFrame) + " (resolved 0x" + Integer.toHexString(resolved) + ")");
            }

            // Around a full swing his hands stay on the handle, which sits opposite his offset from it.
            int[][] handle = {{0, -0x18}, {-0x12, -0x13}, {-0x18, 0}, {-0x12, 0x13},
                    {0, 0x18}, {0x12, 0x13}, {0x18, 0}, {0x12, -0x13}};
            for (int step = 0; step < handle.length; step++) {
                player.setMappingFrame(0x78 + step);
                int drawn = com.openggf.sprites.playable.PlayableSpriteInternalAccess.drawnMappingFrame(player);
                var bounds = com.openggf.level.render.SpritePieceRenderer
                        .computeFrameBounds(artFrames.get(drawn).pieces(), false, false);
                int x = handle[step][0], y = handle[step][1];
                assertTrue(x >= bounds.minX() - 8 && x <= bounds.maxX() + 8
                                && y >= bounds.minY() - 8 && y <= bounds.maxY() + 8,
                        "Swing pose " + step + " lets go of the handle: " + bounds);
            }

            // Semantic pose spot checks (existing S1 ROM frames, no new art):
            player.setObjectMappingFrameControl(true);
            player.setMappingFrame(0x55); // CNZ/HCZ/MGZ twist -> S1 FLOAT2 twirl (0x3C/0x3D/0x53/0x3E/0x54)
            int twistFrame = com.openggf.sprites.playable.PlayableSpriteInternalAccess.drawnMappingFrame(player);
            assertTrue(twistFrame == 0x3C || twistFrame == 0x3D || twistFrame == 0x3E
                            || twistFrame == 0x53 || twistFrame == 0x54,
                    "Expected S1 FLOAT2 twirl frame for S3K twist 0x55, got 0x" + Integer.toHexString(twistFrame));
            player.setMappingFrame(0xDA); // DEZ gravity tube -> S1 ROLL (0x2E..0x32)
            int tubeFrame = com.openggf.sprites.playable.PlayableSpriteInternalAccess.drawnMappingFrame(player);
            assertTrue(tubeFrame >= 0x2E && tubeFrame <= 0x32,
                    "Expected S1 ROLL frame for S3K gravity tube 0xDA, got 0x" + Integer.toHexString(tubeFrame));

            // Raw out-of-range S3K frame written without objectMappingFrameControl (e.g. Tails carry 0x90..0x92):
            player.setObjectMappingFrameControl(false);
            player.setMappingFrame(0x91);
            int carriedFrame = com.openggf.sprites.playable.PlayableSpriteInternalAccess.drawnMappingFrame(player);
            assertHangsUpright(player, carriedFrame, "carried raw frame 0x91");

            // Exhaustive safety net: every non-zero frame byte (1..0xFF) under objectMappingFrameControl
            // must resolve to a valid, non-empty S1 frame so borrowed Sonic can never turn invisible.
            player.setObjectMappingFrameControl(true);
            for (int f = 1; f <= 0xFF; f++) {
                player.setMappingFrame(f);
                int resolved = com.openggf.sprites.playable.PlayableSpriteInternalAccess.drawnMappingFrame(player);
                assertTrue(resolved > 0 && resolved < artFrames.size()
                                && !artFrames.get(resolved).pieces().isEmpty(),
                        "Non-zero host frame 0x" + Integer.toHexString(f)
                                + " resolved to non-drawable S1 frame 0x" + Integer.toHexString(resolved));
            }
        }
    }

    /** The Labyrinth grip lies along a pole. On a vine his hands go above him and his feet below. */
    private static void assertHangsUpright(AbstractPlayableSprite player, int drawn, String pose) {
        var frames = com.openggf.sprites.render.PlayerResidentBanks
                .presentationArt(player.getSpriteRenderer()).mappingFrames();
        assertTrue(drawn > 0xFF && drawn < frames.size(), pose + " drew 0x" + Integer.toHexString(drawn));
        var hanging = com.openggf.level.render.SpritePieceRenderer
                .computeFrameBounds(frames.get(drawn).pieces(), false, false);
        var sideways = com.openggf.level.render.SpritePieceRenderer
                .computeFrameBounds(frames.get(0x41 + (drawn & 1)).pieces(), false, false);
        assertEquals(sideways.width(), hanging.height(), pose);
        assertEquals(sideways.height(), hanging.width(), pose);
        assertEquals(sideways.minX(), hanging.minY(), pose + " keeps the grip at the same reach");
    }

    @ParameterizedTest
    @RequiresRom(SonicGame.SONIC_2)
    @ValueSource(strings = {"s1", "scd"})
    void sonic2VinesUseTheUprightGripButPolesKeepTheSidewaysScript(String donor) throws Exception {
        Path source = donor.equals("s1") ? RomTestUtils.ensureSonic1RomAvailable().toPath() : CdTestMedia.usaCue();
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", donor, source, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            var player = session.player();
            var frames = PlayerResidentBanks.presentationArt(player.getSpriteRenderer()).mappingFrames();
            for (var direction : new Direction[]{Direction.LEFT, Direction.RIGHT}) {
                player.setDirection(direction);
                player.setAnimationId(Sonic2AnimationIds.HANG2);
                var grip = player.getAnimationSet().getScript(player.getAnimationId()).frames();
                for (int phase = 0; phase < grip.size(); phase++) {
                    int raw = grip.get(phase);
                    player.setAnimationId(Sonic2AnimationIds.HANG2);
                    player.setMappingFrame(raw);
                    int drawn = PlayableSpriteInternalAccess.drawnMappingFrame(player);
                    assertEquals(UprightHangArt.hanging(frames, phase), drawn);
                    var bounds = SpritePieceRenderer.computeFrameBounds(frames.get(drawn).pieces(),
                            direction == Direction.LEFT, false);
                    assertTrue(bounds.height() > bounds.width() && bounds.minY() <= -20, bounds.toString());
                    assertEquals(raw, GhostFrameSampler.sample(player, false).mappingFrame());
                    player.setAnimationId(Sonic2AnimationIds.HANG);
                    assertEquals(raw, PlayableSpriteInternalAccess.drawnMappingFrame(player));
                }
            }
            if (donor.equals("s1")) assertEquals("s1", player.getSpriteRenderer().headProfileId());
        }
    }

    @ParameterizedTest
    @RequiresRom(SonicGame.SONIC_2)
    @CsvSource({"s1, 0", "scd, 1"})
    void hurtOnVineKeepsThePublishedGripForOneTick(String donor, int act) throws Exception {
        Path source = donor.equals("s1") ? RomTestUtils.ensureSonic1RomAvailable().toPath() : CdTestMedia.usaCue();
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", donor, source, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), Sonic2LevelEventManager.ZONE_MCZ, act, settings);
            var player = session.player();
            var level = GameServices.level();
            int id = act == 0 ? Sonic2ObjectIds.VINE_SWITCH : Sonic2ObjectIds.MOVING_VINE;
            var vine = level.getCurrentLevel().getObjects().stream().filter(o -> o.objectId() == id).findFirst().orElseThrow();
            player.setCentreX((short) vine.x());
            player.setCentreY((short) (vine.y() + (act == 0 ? 0x2C : 0x90)));
            player.setAir(true);
            GameServices.camera().updatePosition(true);
            var objects = level.getObjectManager();
            objects.reset(GameServices.camera().getX());
            for (int i = 0; i < 8; i++) session.step(null);
            assertTrue(player.isObjectControlled());
            var grip = player.getAnimationSet().getScript(player.getAnimationId()).frames();
            player.addRings(10);
            int x = player.getCentreX(), y = player.getCentreY();
            var spawn = new ObjectSpawn(x, y, Sonic2ObjectIds.SPIKER_DRILL, 0, 0, false, 0);
            objects.createDynamicObject(() -> new SpikerDrillObjectInstance(spawn, x, y, false, false));
            for (int i = 0; i < 4 && !player.isHurt(); i++) session.step(null);
            assertTrue(player.isHurt());
            assertFalse(player.isObjectControlled());
            var frames = PlayerResidentBanks.presentationArt(player.getSpriteRenderer()).mappingFrames();
            int phase = grip.indexOf(player.getMappingFrame());
            assertTrue(phase >= 0);
            assertEquals(UprightHangArt.hanging(frames, phase), PlayableSpriteInternalAccess.drawnMappingFrame(player));
            session.step(null);
            assertFalse(grip.contains(player.getMappingFrame()));
            assertEquals(player.getMappingFrame(), PlayableSpriteInternalAccess.drawnMappingFrame(player));
        }
    }

    /** Obj_MGZPulley's ring hangs ahead of the rider, not over his head. Sonic 2's own overhead pose stays as drawn. */
    @ParameterizedTest
    @RequiresRom(SonicGame.SONIC_3K)
    @ValueSource(strings = {"s1", "scd", "s2"})
    void marbleGardenPulleyRingIsInBothHands(String donor) throws Exception {
        Path source = switch (donor) {
            case "s1" -> RomTestUtils.ensureSonic1RomAvailable().toPath();
            case "s2" -> RomTestUtils.ensureSonic2RomAvailable().toPath();
            default -> CdTestMedia.usaCue();
        };
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", donor, source, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), Sonic3kZoneIds.ZONE_MGZ, 1, settings);
            var player = session.player();
            var level = GameServices.level();
            var objects = level.getObjectManager();
            var frames = PlayerResidentBanks.presentationArt(player.getSpriteRenderer()).mappingFrames();
            for (int i = 0; i < 60; i++) session.step(null);
            for (int flip = 0; flip < 2; flip++) {
                int side = flip == 0 ? 1 : -1, flag = flip;
                var spawn = level.getCurrentLevel().getObjects().stream().filter(o ->
                        o.objectId() == Sonic3kObjectIds.MGZ_PULLEY && (o.renderFlags() & 1) == flag).findFirst().orElseThrow();
                int extension = (spawn.subtype() & 0xFF) << 3;
                for (int i = 0; i < 40 && !player.isObjectControlled(); i++) {
                    player.setCentreX((short) (spawn.x() - side * (0x26 + extension / 2)));
                    player.setCentreY((short) (spawn.y() + 0x2E + extension));
                    player.setXSpeed((short) (-side * 0x100));
                    player.setYSpeed((short) 0);
                    player.setAir(true);
                    GameServices.camera().updatePosition(true);
                    if (i == 0) objects.reset(GameServices.camera().getX());
                    session.step(null);
                }
                for (int i = 0; i < 4; i++) session.step(null);
                assertTrue(player.isObjectControlled());
                int raw = player.getMappingFrame(), drawn = PlayableSpriteInternalAccess.drawnMappingFrame(player);
                if (donor.equals("s2")) {
                    assertEquals(raw, drawn);
                    player.setObjectControlled(false);
                    continue;
                }
                var ring = objects.getActiveObjects().stream().filter(MGZPulleyObjectInstance.class::isInstance)
                        .map(o -> ((MGZPulleyObjectInstance) o).attachmentOf(player)).flatMap(java.util.Optional::stream)
                        .findFirst().orElseThrow();
                var bounds = SpritePieceRenderer.computeFrameBounds(frames.get(drawn).pieces(), player.getRenderHFlip(), false);
                int ringX = ring.anchorX() - player.getCentreX(), ringY = ring.anchorY() - player.getCentreY();
                assertTrue(bounds.height() > bounds.width() && bounds.minY() < ringY, donor + " " + bounds);
                // On a vine the hands meet above his centre, so here they move over by the ring's distance.
                int phase = player.getAnimationSet().getScript(player.getAnimationId()).frames().indexOf(raw);
                var overhead = SpritePieceRenderer.computeFrameBounds(
                        frames.get(UprightHangArt.hanging(frames, phase)).pieces(), player.getRenderHFlip(), false);
                assertEquals(overhead.minX() + ringX, bounds.minX(), donor + " hangs under the ring");

                // The jump changes the animation at once, but the grip stays on screen for that tick.
                player.setJumpInputPressed(true);
                objects.update(GameServices.camera().getX(), player, java.util.List.of(), 0);
                player.setJumpInputPressed(false);
                assertFalse(player.isObjectControlled());
                assertEquals(UprightHangArt.hanging(frames, player.getAnimationSet()
                                .getScript(player.resolveAnimationId(CanonicalAnimation.HANG2)).frames().indexOf(player.getMappingFrame())),
                        PlayableSpriteInternalAccess.drawnMappingFrame(player));
            }
        }
    }

    private static int measureDrawnSonicPixelsOnSameTick(
            GameplayCaptureSession session, com.openggf.level.LevelManager level,
            AbstractPlayableSprite player, int boxX, int boxY, int boxW, int boxH) {
        com.openggf.level.LevelSpritePresentation.prepare(level, GameServices.sprites());
        com.openggf.level.LevelSpritePresentation.publishPreparedScene(level);
        RgbaImage withPlayer = session.render();
        player.setHidden(true);
        com.openggf.level.LevelSpritePresentation.prepare(level, GameServices.sprites());
        com.openggf.level.LevelSpritePresentation.publishPreparedScene(level);
        RgbaImage withoutPlayer = session.render();
        player.setHidden(false);
        com.openggf.level.LevelSpritePresentation.prepare(level, GameServices.sprites());
        com.openggf.level.LevelSpritePresentation.publishPreparedScene(level);
        return countDifferingPixelsInBox(withPlayer, withoutPlayer, boxX, boxY, boxW, boxH);
    }

    private static int countDifferingPixelsInBox(RgbaImage a, RgbaImage b, int x0, int y0, int w, int h) {
        int diff = 0;
        int xStart = Math.max(0, x0);
        int yStart = Math.max(0, y0);
        int xEnd = Math.min(a.width(), x0 + w);
        int yEnd = Math.min(a.height(), y0 + h);
        for (int y = yStart; y < yEnd; y++) {
            for (int x = xStart; x < xEnd; x++) {
                if ((a.argb(x, y) & 0xFFFFFF) != (b.argb(x, y) & 0xFFFFFF)) {
                    diff++;
                }
            }
        }
        return diff;
    }

    private static void saveIfRequested(String name, RgbaImage img) throws Exception {
        String outDir = System.getProperty(OUT_DIR_PROP);
        if (outDir == null || outDir.isBlank()) return;
        Path dir = Path.of(outDir);
        Files.createDirectories(dir);
        ScreenshotCapture.savePNG(img, dir.resolve(name));
    }
}
