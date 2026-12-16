package com.openggf.game.sonic3k.objects;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.objects.AizCollapsingLogBridgeObjectInstance.CollapsingLogSegment;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.SolidContact;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class TestS3kChildDispatch {
    private final Camera camera = new Camera(SonicConfigurationService.createStandalone());

    private ObjectManager manager() {
        var services = new TestObjectServices().withCamera(camera).withGameModule(new Sonic3kGameModule());
        var manager = new ObjectManager(List.of(), new Sonic3kObjectRegistry(),
                0, null, null, null, camera, services);
        services.withDirectObjectManager(manager);
        manager.reset(0);
        return manager;
    }

    @Test
    void abandonedPlatformFallsOnTheFirstPassAfterTheSolidCountdown() {
        var manager = manager();
        var rider = mock(AbstractPlayableSprite.class);
        camera.setFocusedSprite(rider);
        var spawn = new ObjectSpawn(128, 96, Sonic3kObjectIds.COLLAPSING_PLATFORM, 0, 0, false, 96);
        var platform = manager.createDynamicObject(() -> new Sonic3kCollapsingPlatformObjectInstance(spawn));
        try {
            manager.forceRidingObjectForBootstrap(rider, platform);
            platform.update(0, rider);
            manager.clearRidingObject(rider);
            // $38 starts at 7. Fragment zero then retains support for $30 dispatches.
            for (int frame = 1; frame <= 8 + 0x30; frame++) {
                platform.update(frame, rider);
                manager.refreshPostCameraRenderState();
            }
            assertTrue(platform.isSolidFor(rider));
            // MoveSprite adds the old velocity before applying $38 gravity.
            for (int deltaY : new int[] {0, 0, 0, 1, 2}) {
                platform.update(0, rider);
                assertFalse(platform.isSolidFor(rider));
                assertEquals(spawn.y() + deltaY, platform.getY());
                manager.refreshPostCameraRenderState();
            }
            camera.setX((short) (spawn.x() + 0x3C));
            manager.refreshPostCameraRenderState();
            camera.setX((short) (camera.getX() + 1));
            platform.update(0, rider);
            assertFalse(platform.isDestroyed(), "previous render box still included the edge");
            manager.refreshPostCameraRenderState();
            int lastY = platform.getY();
            platform.update(0, rider);
            assertTrue(platform.isDestroyed());
            assertEquals(lastY, platform.getY(), "offscreen fragment deletes before movement");
        } finally {
            AbstractObjectInstance.resetCameraBoundsForTests();
        }
    }

    @Test
    void launchedChildSurvivesHorizontalUnloadAndRunsExplosionInItsOwnSlot() {
        var manager = manager();
        var spawn = new ObjectSpawn(128, 96, Sonic3kObjectIds.FBZ_MISSILE_LAUNCHER, 0, 0, false, 96);
        var child = manager.createDynamicObject(() -> new FbzMissileLauncherProjectileObjectInstance(
                spawn, null, 0x100));
        int slot = child.getSlotIndex();
        camera.setX((short) 0x500);
        manager.update(0x500, null, List.of(), 1, false);
        assertEquals(90, child.getY());
        child.impact();
        manager.update(0x500, null, List.of(), 2, false);
        var explosion = manager.activeObjectsOfType(com.openggf.level.objects.ExplosionObjectInstance.class).getFirst();
        assertEquals(slot, explosion.getSlotIndex());
        for (int step = 1; step < 35; ++step) {
            manager.update(0x500, null, List.of(), step + 2, false);
        }
        assertFalse(explosion.isDestroyed());
        manager.update(0x500, null, List.of(), 37, false);
        assertTrue(explosion.isDestroyed());
    }

    @Test
    void firstVisiblePassEnablesTheLauncherEvenAfterItLeavesTheScreen() {
        var manager = manager();
        var spawn = new ObjectSpawn(128, 96, Sonic3kObjectIds.FBZ_MISSILE_LAUNCHER, 0, 0, false, 96);
        var launcher = manager.createDynamicObject(() -> new FbzMissileLauncherObjectInstance(spawn));
        AbstractObjectInstance.updateCameraBounds(0, 0, 320, 224, 0);
        try {
            launcher.update(0, null);
            assertTrue(manager.activeObjectsOfType(FbzMissileLauncherProjectileObjectInstance.class).isEmpty());
            com.openggf.level.objects.ObjectDrawInternalAccess.seedObjectRenderVisibility(launcher);
            launcher.update(1, null);
            com.openggf.level.objects.ObjectDrawInternalAccess.clearObjectRenderVisibility(launcher);
            AbstractObjectInstance.updateCameraBounds(0, 320, 320, 224, 0);
            launcher.update(0xFF, null);
            assertTrue(manager.activeObjectsOfType(FbzMissileLauncherProjectileObjectInstance.class).isEmpty());
            launcher.update(0x100, null);
            assertEquals(1, manager.activeObjectsOfType(FbzMissileLauncherProjectileObjectInstance.class).size());
        } finally {
            AbstractObjectInstance.resetCameraBoundsForTests();
        }
    }

    @Test
    void fallingLauncherRearmsItsPlacementWithoutTakingTheReleasedTopWithIt() {
        var manager = manager();
        var rider = mock(AbstractPlayableSprite.class);
        org.mockito.Mockito.when(rider.getCentreX()).thenReturn((short) 128);
        camera.setFocusedSprite(rider);
        var spawn = new ObjectSpawn(128, 96, Sonic3kObjectIds.MGZ_TOP_LAUNCHER, 0, 0, false, 96);
        var launcher = manager.createDynamicObject(() -> new MGZTopLauncherObjectInstance(spawn));
        launcher.update(0, rider);
        var top = manager.activeObjectsOfType(MGZTopPlatformObjectInstance.class).getFirst();
        top.onSolidContact(rider, new SolidContact(true, false, false, true, false), 0);
        assertTrue(top.isPlayerGrabbed(rider));
        launcher.update(1, rider);
        for (int i = 2; i <= 16; i++) {
            launcher.update(i, rider);
        }
        assertFalse(launcher.isDestroyed());
        launcher.update(17, rider);
        assertTrue(launcher.isDestroyedRespawnable());
        launcher.onUnload();
        assertFalse(top.isDestroyed());
    }

    @Test
    void platformSupportWaitsForP1AndFallsOnTheFollowingPass() {
        var manager = manager();
        var main = mock(AbstractPlayableSprite.class);
        var other = mock(AbstractPlayableSprite.class);
        camera.setFocusedSprite(main);
        var spawn = new ObjectSpawn(128, 96, Sonic3kObjectIds.ICZ_PATH_FOLLOW_PLATFORM, 1, 1, false, 96);
        var platform = manager.createDynamicObject(() -> new IczPathFollowPlatformObjectInstance(spawn));
        var standing = new SolidContact(true, false, false, true, false);
        AbstractObjectInstance.updateCameraBounds(0, 0, 320, 224, 0);
        try {
            platform.update(0, main);
            assertFalse(platform.isSolidFor(main));
            platform.refreshPostCameraRenderState();
            platform.update(1, main);
            assertEquals(1, manager.getActiveObjects().size());
            platform.update(2, main);
            assertTrue(platform.isSolidFor(main));
            var support = manager.getActiveObjects().stream().filter(o -> o != platform).findFirst().orElseThrow();
            assertEquals(112, support.getX());
            support.update(2, main);
            platform.onSolidContact(other, standing, 3);
            for (int i = 3; i <= 8; i++) {
                support.update(i, main);
            }
            assertEquals(112, support.getY());
            platform.onSolidContact(main, standing, 9);
            for (int i = 9; i <= 12; i++) {
                support.update(i, main);
            }
            // Three moves with old velocities $00, $38 and $70 still total less than one pixel.
            assertEquals(112, support.getY());
            support.update(13, main);
            assertEquals(113, support.getY());
        } finally {
            AbstractObjectInstance.resetCameraBoundsForTests();
        }
    }

    @ParameterizedTest
    @ValueSource(shorts = {64, 65})
    void freezerChecksTheCurrentPlayerCentreOnlyAfterSetup(short initialX) {
        var manager = manager();
        var player = mock(AbstractPlayableSprite.class);
        camera.setFocusedSprite(player);
        var spawn = new ObjectSpawn(128, 96, Sonic3kObjectIds.ICZ_FREEZER, 0, 0, false, 96);
        var freezer = manager.createDynamicObject(() -> new IczFreezerObjectInstance(spawn));
        try {
            org.mockito.Mockito.when(player.getCentreX()).thenReturn(initialX);
            org.mockito.Mockito.when(player.getXSpeed()).thenReturn((short) 0x100);
            manager.refreshPostCameraRenderState();
            int tick = 0;
            freezer.update(tick++, player); // Obj_WaitOffscreen resumes the freezer.
            freezer.update(tick++, player); // SetUp_ObjAttributes only.
            if (initialX == 64) {
                freezer.update(tick++, player); // Currently at $40, moving inward.
                org.mockito.Mockito.when(player.getCentreX()).thenReturn((short) 65);
            }
            freezer.update(tick++, player);
            assertTrue(manager.activeObjectsOfType(IczFreezerObjectInstance.CaptureCloud.class).isEmpty(),
                    "only the first in-range check after setup starts the cycle");
            org.mockito.Mockito.when(player.getXSpeed()).thenReturn((short) -0x100);
            freezer.update(tick, player);
            assertEquals(1, manager.activeObjectsOfType(IczFreezerObjectInstance.CaptureCloud.class).size(),
                    "at $3F the next movement cannot cancel the first puff");
        } finally {
            AbstractObjectInstance.resetCameraBoundsForTests();
        }
    }

    @Test
    void fallingLogsRetireAfterTheSpritePassAndReplayTheRelease() {
        var manager = manager();
        try {
            // loc_1AD54 (sonic3k.asm:36376-36410) accepts X < 320 + width and Y < 224 + height.
            // AIZCollapsingLogBridge_InitPiece copies the display's full extents, even for one log.
            var edge = logPiece(manager, 409, false);
            var outside = logPiece(manager, 410, false);
            var fire = logPiece(manager, 410, true);
            manager.update(0, null, List.of(), 1, false);
            manager.refreshPostCameraRenderState();
            assertFalse(outside.isDestroyed(), "the last delay tick still draws an offscreen piece");
            manager.update(0, null, List.of(), 2, false);
            assertTrue(outside.isDestroyed(), "$5A wide normal log is beyond the right edge");
            assertFalse(edge.isDestroyed());
            assertFalse(fire.isDestroyed(), "$60 wide fire log is still visible at the same X");
            for (int frame = 3; frame <= 5; frame++) {
                manager.refreshPostCameraRenderState();
                manager.update(0, null, List.of(), frame, false);
            }
            // Four MoveSprite passes add 0 + $38 + $70 + $A8 in 8.8 units.
            assertEquals(232, fire.getY());
            assertFalse(fire.isDestroyed(), "crossing the bottom edge still submits this turn");
            manager.refreshPostCameraRenderState();
            var rewind = manager.rewindSnapshottable();
            var snapshot = rewind.capture();
            camera.setY((short) 32);
            for (int attempt = 0; attempt < 2; attempt++) {
                if (attempt != 0) rewind.restore(snapshot);
                var live = manager.activeObjectsOfType(CollapsingLogSegment.class);
                assertEquals(2, live.size());
                manager.update(0, null, List.of(), 6, false);
                for (var piece : live) {
                    assertEquals(233, piece.getY(), "the last move precedes retirement");
                    assertTrue(piece.isDestroyed(), "a live camera change cannot undo the completed pass");
                }
                assertTrue(manager.occupiedDynamicSlotIdsWithReservations().isEmpty());
            }
        } finally {
            AbstractObjectInstance.resetCameraBoundsForTests();
        }
    }

    private static CollapsingLogSegment logPiece(ObjectManager manager, int x, boolean fire) {
        String art = fire ? Sonic3kObjectArtKeys.AIZ_DRAW_BRIDGE_FIRE : Sonic3kObjectArtKeys.AIZ_COLLAPSING_LOG_BRIDGE;
        return manager.createDynamicObject(() -> new CollapsingLogSegment(x, 231, 0, 1, art, fire));
    }

    @Test
    void zeroDelayFirePieceUsesTheDisplaySlotsPreviousVisibility() {
        boolean previous = AizCollapsingLogBridgeObjectInstance.isDrawBridgeBurnActive();
        try {
            for (int x : new int[] {415, 416}) {
                var manager = manager();
                var spawn = new ObjectSpawn(x, 96, Sonic3kObjectIds.AIZ_COLLAPSING_LOG_BRIDGE, 0x80, 0, false, 96);
                AizCollapsingLogBridgeObjectInstance.setDrawBridgeBurnActive(false);
                manager.createDynamicObject(() -> new AizCollapsingLogBridgeObjectInstance(spawn));
                manager.update(0, null, List.of(), 1, false);
                manager.refreshPostCameraRenderState();
                int displaySlot = manager.activeObjectsOfType(AizCollapsingLogBridgeObjectInstance.DisplayChild.class)
                        .getFirst().getSlotIndex();
                AizCollapsingLogBridgeObjectInstance.setDrawBridgeBurnActive(true);
                manager.update(0, null, List.of(), 2, false);
                // Both first logs land inside the screen at x - $50. Only the display at 415 was visible.
                assertEquals(x == 415, manager.occupiedDynamicSlotIds().containsKey(displaySlot));
                assertEquals(x == 415 ? 6 : 5, manager.activeObjectsOfType(CollapsingLogSegment.class).size());
            }
        } finally {
            AizCollapsingLogBridgeObjectInstance.setDrawBridgeBurnActive(previous);
            AbstractObjectInstance.resetCameraBoundsForTests();
        }
    }

    @Test
    void freezerBreakPlacesEachShardBeforeItsFirstMove() {
        var manager = manager();
        var block = manager.createDynamicObject(() ->
                new IczFreezerObjectInstance.FrozenPlayerBlock(null, 128, 96, 64, true));
        for (int i = 0; i < 128; i++) {
            block.update(i, null);
        }
        assertTrue(block.isDestroyed());
        var shards = manager.getActiveObjects().stream().filter(child -> child != block).toList();
        assertEquals(12, shards.size());
        int[] columns = {-12, -4, 4, 12};
        int[] rows = {-8, 0, 8};
        for (var shard : shards) {
            int i = shard.getSpawn().subtype() / 2;
            assertEquals(block.getX() + columns[i % 4], shard.getX());
            assertEquals(block.getY() + rows[i / 4], shard.getY());
        }
    }
}
