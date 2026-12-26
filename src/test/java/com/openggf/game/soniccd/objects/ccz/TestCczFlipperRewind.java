package com.openggf.game.soniccd.objects.ccz;

import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.player.CdPlayerStage;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ReevaluatingSolidObject;
import com.openggf.physics.Direction;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Behavioural rewind coverage for Collision Chaos Zone's pinball flipper ({@code $1E},
 * {@link CczFlipperObject}): true contact survives destructive rewind without static/global lookup,
 * retains launch velocity/direction, horizontal bias, positioning and live binding, does not
 * double-move the player, and preserves released or superseded contacts.
 */
class TestCczFlipperRewind {
    private static final int FLIPPER_OBJECT_ID = 0x1E;

    @Test
    void bumperLaunchesClearTheRollJumpBitButSideStopsKeepIt() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            var scene = new CczRewindStage(boot, disc, CdStagePayload.R31A);
            var player = scene.sonic;
            var platform = new CczBumperPlatform(scene.level.getObjects().stream()
                    .filter(o -> o.objectId() == 0x2A).findFirst().orElseThrow());
            var round = new CczBumper(scene.level.getObjects().stream()
                    .filter(o -> o.objectId() == 0x1D).findFirst().orElseThrow());
            scene.objects.addDynamicObject(platform);
            scene.objects.addDynamicObject(round);
            player.setAir(true);
            player.setRolling(true);
            player.setRollingJump(true);
            player.setCentreX((short) platform.getX());
            player.setCentreY((short) platform.getY());
            platform.onTouchResponse(player, null, 0);
            platform.update(0, player);
            assertTrue(player.getRollingJump());
            player.setCentreY((short) (platform.getY() - 12));
            platform.onTouchResponse(player, null, 1);
            platform.update(1, player);
            assertEquals(-0x700, player.getYSpeed());
            assertFalse(player.getRollingJump());
            player.setRollingJump(true);
            player.setCentreX((short) round.getX());
            player.setCentreY((short) (round.getY() - 12));
            round.onTouchResponse(player, null, 2);
            round.update(2, player);
            assertFalse(player.getRollingJump());
            assertTrue(player.getRolling());
        }
    }

    @Test
    void destructiveRewindOntoFlipperRetainsBindingBiasPositioningAndJumpLaunch() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            var scene = new CczRewindStage(boot, disc, CdStagePayload.R31B);
            var camera = scene.camera;
            var sonic = scene.sonic;
            var level = scene.level;
            var objects = scene.objects;
            var runner = scene.runner;

            // Test both an unflipped flipper (flags=0, bias -$100) and a flipped flipper (flags=1, bias +$100).
            ObjectSpawn unflippedSpawn = level.getObjects().stream()
                    .filter(o -> (o.objectId() & 0xFF) == FLIPPER_OBJECT_ID && o.x() == 4180 && o.y() == 576)
                    .findFirst()
                    .orElseThrow();
            ObjectSpawn flippedSpawn = level.getObjects().stream()
                    .filter(o -> (o.objectId() & 0xFF) == FLIPPER_OBJECT_ID && o.x() == 8224 && o.y() == 1004)
                    .findFirst()
                    .orElseThrow();
            verifyDestructiveRewindRoundTrip(sonic, camera, objects, runner, unflippedSpawn, false);
            verifyDestructiveRewindRoundTrip(sonic, camera, objects, runner, flippedSpawn, true);
        }
    }

    private static void verifyDestructiveRewindRoundTrip(AbstractPlayableSprite sonic,
                                                         com.openggf.camera.Camera camera,
                                                         ObjectManager objects,
                                                         HeadlessTestRunner runner,
                                                         ObjectSpawn flipperSpawn,
                                                         boolean expectedFlipped) {
        objects.setRewindInPlaceRestoreEnabledForTest(true);
        CczFlipperObject originalFlipper = landOnFlipper(sonic, camera, objects, runner, flipperSpawn);
        assertEquals(expectedFlipped, originalFlipper.flipperFlippedHorizontally());
        int originalSlot = originalFlipper.getSlotIndex();
        assertTrue(originalSlot >= 0, "Placed flipper must own a real SST slot");
        assertTrue(sonic.isOnObject());
        assertFalse(sonic.getAir());
        assertTrue(originalFlipper.holding());
        assertSame(originalFlipper, CczFlipperObject.standingOn(sonic));
        assertSame(originalFlipper, sonic.getLatchedSolidObjectInstance());
        assertEquals(FLIPPER_OBJECT_ID, sonic.getLatchedSolidObjectId());
        assertEquals(originalSlot, sonic.getInteractSlotIndex());
        assertNull(objects.getRidingObject(sonic), "Flipper contact must not leave a stale solid ride");

        var stage = CdPlayerStage.of(sonic);
        assertNotNull(stage);
        int expectedBias = expectedFlipped ? 0x100 : -0x100;
        assertEquals(expectedBias, stage.standingObjectMoveXBias(sonic));
        assertTrue(stage.standingObjectHoldsWalk(sonic));

        var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
        var contactSnapshot = rewind.capture();

        // Forward baseline: idle slide on flipper (verify exact ROM MoveObject bias, no double-move).
        int preSlideX = sonic.getCentreX();
        int preSlideXSub = sonic.getXSubpixelRaw();
        short preSlideXVel = sonic.getXSpeed();
        runner.stepIdleFrames(1);
        int expectedSlideX = (((preSlideX << 16) | preSlideXSub) + (((short) (preSlideXVel + expectedBias)) << 8)) >> 16;
        assertEquals(expectedSlideX, sonic.getCentreX(), "Single MoveObject bias without double-move");
        int baselineAfterSlideX = sonic.getCentreX();
        int baselineAfterSlideY = sonic.getCentreY();

        // Restore once to capture clean forward jump baseline from exact contactSnapshot.
        rewind.restore(contactSnapshot);
        CczFlipperLaunch.Result expectedLaunch = CczFlipperLaunch.compute(
                CczFlipperObject.standingOn(sonic), sonic.getCentreX(), sonic.getCentreY());
        short preJumpXVel = sonic.getXSpeed();
        short preJumpYVel = sonic.getYSpeed();
        runner.stepFrame(false, false, false, false, true);
        int baselineJumpX = sonic.getCentreX();
        int baselineJumpY = sonic.getCentreY();
        short baselineJumpXVel = sonic.getXSpeed();
        short baselineJumpYVel = sonic.getYSpeed();
        assertTrue(sonic.getAir());
        assertTrue(sonic.isJumping());
        short expectedLaunchXVel = (short) (preJumpXVel
                + ((expectedLaunch.speed() * com.openggf.physics.TrigLookupTable.cosHex(expectedLaunch.angle())) >> 8));
        short expectedLaunchYVel = (short) (preJumpYVel
                + ((expectedLaunch.speed() * com.openggf.physics.TrigLookupTable.sinHex(expectedLaunch.angle())) >> 8));
        assertEquals(expectedLaunchXVel, baselineJumpXVel, "Flipper launch X velocity must match ObjSonic_ChkFlipper");
        assertEquals(expectedLaunchYVel, baselineJumpYVel, "Flipper launch Y velocity must match ObjSonic_ChkFlipper");

        // Capture a mid-swing snapshot as well so we verify animator state survives destructive rewind.
        var midSwingSnapshot = rewind.capture();
        runner.stepIdleFrames(2);
        int baselinePost2X = sonic.getCentreX();
        int baselinePost2Y = sonic.getCentreY();
        short baselinePost2XVel = sonic.getXSpeed();
        short baselinePost2YVel = sonic.getYSpeed();

        // Let the flipper finish swinging and release contact before rewinding.
        for (int i = 0; i < 16 && CczFlipperObject.standingOn(sonic) != null; i++) {
            runner.stepIdleFrames(1);
        }
        assertNull(CczFlipperObject.standingOn(sonic), "Contact must be lost before destructive rewind");

        // Destructive rewind (in-place restore disabled): recreates a brand-new CczFlipperObject.
        objects.setRewindInPlaceRestoreEnabledForTest(false);
        rewind.restore(contactSnapshot);

        CczFlipperObject restoredFlipper = findFlipperAtSlot(objects, originalSlot);
        assertNotNull(restoredFlipper, "Flipper must be recreated in its original SST slot");
        assertNotSame(originalFlipper, restoredFlipper, "Destructive rewind must recreate the flipper instance");
        assertTrue(restoredFlipper.holding());
        assertTrue(sonic.isOnObject());
        assertFalse(sonic.getAir());
        assertSame(restoredFlipper, CczFlipperObject.standingOn(sonic));
        assertSame(restoredFlipper, sonic.getLatchedSolidObjectInstance());
        assertEquals(originalSlot, sonic.getInteractSlotIndex());
        assertEquals(expectedBias, stage.standingObjectMoveXBias(sonic));
        assertTrue(stage.standingObjectHoldsWalk(sonic));

        // Verify idle movement positioning after destructive rewind matches baseline (no double-move).
        runner.stepIdleFrames(1);
        assertEquals(baselineAfterSlideX, sonic.getCentreX());
        assertEquals(baselineAfterSlideY, sonic.getCentreY());

        // Discard a later walk-off loss of contact, destructively rewind again, then jump through gameplay owners.
        boolean walkRight = expectedFlipped;
        for (int i = 0; i < 40 && sonic.isOnObject(); i++) {
            runner.stepFrame(false, false, !walkRight, walkRight, false);
        }
        assertFalse(sonic.isOnObject(), "Walking off flipper must clear contact before second rewind");
        assertNull(CczFlipperObject.standingOn(sonic));

        rewind.restore(contactSnapshot);
        CczFlipperObject secondRestored = findFlipperAtSlot(objects, originalSlot);
        assertNotNull(secondRestored);
        assertNotSame(restoredFlipper, secondRestored);
        assertSame(secondRestored, CczFlipperObject.standingOn(sonic));

        runner.stepFrame(false, false, false, false, true);
        assertEquals(baselineJumpX, sonic.getCentreX(), "Post-rewind launch X position");
        assertEquals(baselineJumpY, sonic.getCentreY(), "Post-rewind launch Y position");
        assertEquals(baselineJumpXVel, sonic.getXSpeed(), "Post-rewind launch X velocity");
        assertEquals(baselineJumpYVel, sonic.getYSpeed(), "Post-rewind launch Y velocity");
        assertTrue(secondRestored.mapFrame() != 0, "Live restored flipper must swing on jump");

        runner.stepIdleFrames(2);
        assertEquals(baselinePost2X, sonic.getCentreX(), "Post-rewind trajectory X");
        assertEquals(baselinePost2Y, sonic.getCentreY(), "Post-rewind trajectory Y");
        assertEquals(baselinePost2XVel, sonic.getXSpeed(), "Post-rewind trajectory X velocity");
        assertEquals(baselinePost2YVel, sonic.getYSpeed(), "Post-rewind trajectory Y velocity");

        // Destructively rewind to mid-swing snapshot and verify the recreated flipper keeps swinging without re-clamping.
        rewind.restore(midSwingSnapshot);
        CczFlipperObject midSwingFlipper = findFlipperAtSlot(objects, originalSlot);
        assertNotNull(midSwingFlipper);
        assertNotSame(secondRestored, midSwingFlipper);
        runner.stepIdleFrames(2);
        assertEquals(baselinePost2X, sonic.getCentreX(), "Mid-swing rewind trajectory X");
        assertEquals(baselinePost2Y, sonic.getCentreY(), "Mid-swing rewind trajectory Y");
        assertEquals(baselinePost2XVel, sonic.getXSpeed(), "Mid-swing rewind trajectory X velocity");
        assertEquals(baselinePost2YVel, sonic.getYSpeed(), "Mid-swing rewind trajectory Y velocity");
    }

    @Test
    void releasedContactAndSupersededSolidRideStayReleasedAcrossDestructiveRewind() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            var scene = new CczRewindStage(boot, disc, CdStagePayload.R31B);
            var camera = scene.camera;
            var sonic = scene.sonic;
            var level = scene.level;
            var objects = scene.objects;
            var runner = scene.runner;

            ObjectSpawn flipperSpawn = level.getObjects().stream()
                    .filter(o -> (o.objectId() & 0xFF) == FLIPPER_OBJECT_ID && o.x() == 4180 && o.y() == 576)
                    .findFirst()
                    .orElseThrow();
            CczFlipperObject flipper = landOnFlipper(sonic, camera, objects, runner, flipperSpawn);
            int slot = flipper.getSlotIndex();
            var stage = CdPlayerStage.of(sonic);
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();

            // 1) Release via GetOffObject (walk off flipper): snapshot released state, re-land, then destructively rewind.
            for (int i = 0; i < 40 && sonic.isOnObject(); i++) {
                runner.stepFrame(false, false, true, false, false);
            }
            assertFalse(sonic.isOnObject());
            assertFalse(flipper.holding());
            assertNull(CczFlipperObject.standingOn(sonic));
            assertNull(sonic.getLatchedSolidObjectInstance());
            var releasedSnapshot = rewind.capture();

            CczFlipperObject relanded = dropOntoActiveFlipper(sonic, runner, flipperSpawn);
            assertSame(reloadedFlipper(objects, slot, relanded), CczFlipperObject.standingOn(sonic));

            objects.setRewindInPlaceRestoreEnabledForTest(false);
            rewind.restore(releasedSnapshot);
            assertNull(CczFlipperObject.standingOn(sonic), "Released contact must not re-bind on destructive rewind");
            assertNull(sonic.getLatchedSolidObjectInstance());
            assertFalse(sonic.isOnObject());
            CczFlipperObject restoredAfterRelease = findFlipperAtSlot(objects, slot);
            if (restoredAfterRelease != null) {
                assertFalse(restoredAfterRelease.holding());
            }

            // 2) Destroyed/unloaded flipper owner stays released across destructive rewind even with slot present.
            CczFlipperObject held = dropOntoActiveFlipper(sonic, runner, flipperSpawn);
            assertSame(held, CczFlipperObject.standingOn(sonic));
            held.setDestroyed(true);
            assertNull(CczFlipperObject.standingOn(sonic), "Destroyed flipper must not report standing contact");
            assertTrue(sonic.isLatchedSolidObjectReleased());
            var destroyedSnapshot = rewind.capture();

            // Rewind destructively to destroyedSnapshot: released provenance must survive even if slot exists.
            rewind.restore(destroyedSnapshot);
            assertNull(CczFlipperObject.standingOn(sonic), "Destroyed contact must stay released after destructive rewind");
            assertNull(sonic.getLatchedSolidObjectInstance());
            assertTrue(sonic.isLatchedSolidObjectReleased());

            // 3) Superseding ride on a ReevaluatingSolidObject blocks stale flipper bias/launch; landing back on
            // flipper releases the superseded riding object.
            CczFlipperObject activeFlipper = landOnFlipper(sonic, camera, objects, runner, flipperSpawn);
            ObjectInstance otherSolid = objects.getActiveObjects().stream()
                    .filter(o -> o instanceof ReevaluatingSolidObject && o != activeFlipper)
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("Expected a nearby ReevaluatingSolidObject in R31B"));
            objects.forceRidingObjectForBootstrap(sonic, otherSolid);
            // Simulate ReevaluatingSolidRoutine setting ridingObject without overwriting latchedSolidObject.
            sonic.setLatchedSolidObject(FLIPPER_OBJECT_ID, activeFlipper);
            assertSame(otherSolid, objects.getRidingObject(sonic));
            assertNull(CczFlipperObject.standingOn(sonic),
                    "Active non-flipper riding object must supersede flipper standing");
            assertEquals(0, stage.standingObjectMoveXBias(sonic),
                    "Superseded flipper must not add horizontal bias");
            assertFalse(CczFlipperLaunch.launch(sonic, objects.getObjectServices()),
                    "Superseded flipper must not fire flipper launch");

            // Re-landing on the flipper clears the previous riding object from ObjectManager.
            dropOntoActiveFlipper(sonic, runner, flipperSpawn);
            assertSame(activeFlipper, CczFlipperObject.standingOn(sonic));
            assertNull(objects.getRidingObject(sonic),
                    "StandOnObject on flipper must release previous non-flipper solid ride");
        }
    }

    private static CczFlipperObject reloadedFlipper(ObjectManager objects, int slot, CczFlipperObject fallback) {
        CczFlipperObject found = findFlipperAtSlot(objects, slot);
        return found != null ? found : fallback;
    }

    private static CczFlipperObject landOnFlipper(AbstractPlayableSprite sonic,
                                                    com.openggf.camera.Camera camera,
                                                    ObjectManager objects,
                                                    HeadlessTestRunner runner,
                                                    ObjectSpawn flipperSpawn) {
        positionAboveFlipper(sonic, flipperSpawn);
        camera.updatePosition(true);
        objects.reset(camera.getX());
        return stepUntilStandingOnFlipper(sonic, runner, flipperSpawn);
    }

    private static CczFlipperObject dropOntoActiveFlipper(AbstractPlayableSprite sonic,
                                                            HeadlessTestRunner runner,
                                                            ObjectSpawn flipperSpawn) {
        positionAboveFlipper(sonic, flipperSpawn);
        return stepUntilStandingOnFlipper(sonic, runner, flipperSpawn);
    }

    private static void positionAboveFlipper(AbstractPlayableSprite sonic, ObjectSpawn flipperSpawn) {
        sonic.setAir(true);
        sonic.setOnObject(false);
        sonic.setJumping(false);
        sonic.setRolling(false);
        sonic.setXSpeed((short) 0);
        sonic.setGSpeed((short) 0);
        sonic.setYSpeed((short) 0x100);
        sonic.setDirection(Direction.RIGHT);
        sonic.setCentreX((short) flipperSpawn.x());
        sonic.setCentreY((short) (flipperSpawn.y() - sonic.getYRadius() - 6));
    }

    private static CczFlipperObject stepUntilStandingOnFlipper(AbstractPlayableSprite sonic,
                                                               HeadlessTestRunner runner,
                                                               ObjectSpawn flipperSpawn) {
        for (int i = 0; i < 16 && CczFlipperObject.standingOn(sonic) == null; i++) {
            runner.stepIdleFrames(1);
        }
        CczFlipperObject standing = CczFlipperObject.standingOn(sonic);
        assertNotNull(standing, "Sonic should land on flipper at (" + flipperSpawn.x() + "," + flipperSpawn.y() + ")");
        return standing;
    }

    private static CczFlipperObject findFlipperAtSlot(ObjectManager objects, int slot) {
        for (ObjectInstance obj : objects.getActiveObjects()) {
            if (obj instanceof CczFlipperObject flipper && !flipper.isDestroyed() && flipper.getSlotIndex() == slot) {
                return flipper;
            }
        }
        return null;
    }
}
