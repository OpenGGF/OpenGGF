package com.openggf.tests;

import com.openggf.camera.Camera;
import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.objects.IczPathFollowPlatformObjectInstance;
import com.openggf.game.sonic3k.objects.Sonic3kSpringObjectInstance;
import com.openggf.game.sonic3k.objects.Sonic3kObjectRegistry;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.StubObjectServices;
import com.openggf.level.objects.SolidContact;
import com.openggf.level.objects.SolidObjectParams;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.physics.ObjectTerrainUtils;
import com.openggf.physics.TerrainCheckResult;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tools.Sonic3kObjectProfile;
import org.mockito.MockedStatic;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.anyInt;

class TestS3kIczPathFollowPlatformObject {

    // Clear any gameplay session leaked by a prior test in this fork so the registry
    // resolves the S3KL zone set (not a leaked SKL zone). Parallel-suite flake fix.
    @BeforeEach
    void clearLeakedGameplaySession() {
        TestEnvironment.resetAll();
    }

    @Test
    void registryCreatesIczPathFollowPlatformInstance() {
        ObjectInstance instance = new IczRegistry().create(
                new ObjectSpawn(0x1200, 0x0700, Sonic3kObjectIds.ICZ_PATH_FOLLOW_PLATFORM, 0, 0, false, 0));

        assertInstanceOf(IczPathFollowPlatformObjectInstance.class, instance);
    }

    @Test
    void objectUsesRomSolidDimensionsAndArt() {
        IczPathFollowPlatformObjectInstance platform = create(0);

        SolidObjectParams params = platform.getSolidParams();
        assertEquals(0x2B, params.halfWidth());
        assertEquals(0x14, params.airHalfHeight());
        assertEquals(0x14, params.groundHalfHeight());
        assertEquals(0, platform.getMappingFrameForTesting());
        assertEquals(Sonic3kObjectArtKeys.ICZ_PLATFORMS, platform.getArtKeyForTesting());
        assertEquals(5, platform.getPriorityBucket());
        assertTrue(platform.usesInclusiveRightEdge(),
                "SolidObjectFull includes the exact +$2B right edge");
        assertTrue(platform.usesInstanceSolidStateLatchKey(),
                "moving spawn coordinates must not change the native SST latch identity");
    }

    @Test
    void subtypePairsMapToRomRoutineBytes() {
        assertEquals(0x02, create(0).getRoutineByteForTesting());
        assertEquals(0x02, create(1).getRoutineByteForTesting());
        assertEquals(0x06, create(2).getRoutineByteForTesting());
        assertEquals(0x06, create(3).getRoutineByteForTesting());
        assertEquals(0x0C, create(4).getRoutineByteForTesting());
        assertEquals(0x0C, create(5).getRoutineByteForTesting());
        assertEquals(0x0E, create(6).getRoutineByteForTesting());
        assertEquals(0x0E, create(7).getRoutineByteForTesting());
    }

    @Test
    void subtypeZeroStandTriggerJittersThenStartsFalling() {
        IczPathFollowPlatformObjectInstance platform = create(0);
        PlayableEntity player = mock(PlayableEntity.class);

        platform.onSolidContact(player, standingContact(), 0);
        platform.update(0, player);

        assertEquals(0x04, platform.getRoutineByteForTesting());
        assertEquals(0x0F, platform.getWaitTimerForTesting());

        for (int frame = 1; frame <= 16; frame++) {
            platform.update(frame, player);
        }

        assertEquals(0x0A, platform.getRoutineByteForTesting());
        platform.update(17, player);
        assertEquals(0x38, platform.getYVelocityForTesting());
    }

    @Test
    void subtypeZeroJitterMovesLeftOnOddResolvedVintPhase() {
        IczPathFollowPlatformObjectInstance platform = create(0);
        platform.setServices(new StubObjectServices() {
            @Override
            public int resolveVIntRunCount(int vIntRunCountAtObservation) {
                return vIntRunCountAtObservation;
            }
        });
        PlayableEntity player = mock(PlayableEntity.class);

        platform.onSolidContact(player, standingContact(), 0);
        platform.update(0, player);

        platform.update(1, player);
        assertEquals(0x11FF, platform.getX(),
                "loc_89FD6 negates its one-pixel step when V_int_run_count+3 is odd");
    }

    @Test
    void subtypeZeroJitterMovesRightOnEvenResolvedVintPhase() {
        IczPathFollowPlatformObjectInstance platform = create(0);
        platform.setServices(new StubObjectServices() {
            @Override
            public int resolveVIntRunCount(int vIntRunCountAtObservation) {
                return vIntRunCountAtObservation + 1;
            }
        });
        PlayableEntity player = mock(PlayableEntity.class);

        platform.onSolidContact(player, standingContact(), 0);
        platform.update(0, player);

        platform.update(1, player);
        assertEquals(0x1201, platform.getX(),
                "loc_89FD6 retains its positive one-pixel step when the resolved phase is even");
    }

    @Test
    void outOfRangeReferenceUsesLiveXLikeSpriteOnScreenTest() {
        IczPathFollowPlatformObjectInstance platform = create(0);
        PlayableEntity player = mock(PlayableEntity.class);

        platform.onSolidContact(player, standingContact(), 0);
        platform.update(0, player);
        platform.update(1, player);

        assertEquals(platform.getX(), platform.getOutOfRangeReferenceX());
    }

    @Test
    void subtypeTwoPushTriggerStartsRightWhenPushedFromLeftAfterRomDelay() {
        IczPathFollowPlatformObjectInstance platform = create(2);
        AbstractPlayableSprite player = pushingMain(0x1180);

        for (int frame = 0; frame < 16; frame++) {
            platform.onSolidContact(player, pushingContact(), frame);
            platform.update(frame, player);
        }

        assertEquals(0x08, platform.getRoutineByteForTesting());
        assertEquals(0x80, platform.getXVelocityForTesting());
    }

    @Test
    void pushContactWithoutHorizontalInputResetsTheActivationCounter() {
        IczPathFollowPlatformObjectInstance platform = create(2);
        AbstractPlayableSprite player = pushingMain(0x1280);
        for (int frame = 0; frame < 15; frame++) {
            platform.onSolidContact(player, pushingContact(), frame);
            platform.update(frame, player);
        }
        when(player.isLeftPressed()).thenReturn(false);
        platform.onSolidContact(player, pushingContact(), 15);
        platform.update(15, player);
        assertEquals(0x06, platform.getRoutineByteForTesting());

        when(player.isLeftPressed()).thenReturn(true);
        for (int frame = 16; frame < 31; frame++) {
            platform.onSolidContact(player, pushingContact(), frame);
            platform.update(frame, player);
        }
        assertEquals(0x06, platform.getRoutineByteForTesting());
        platform.onSolidContact(player, pushingContact(), 31);
        platform.update(31, player);
        assertEquals(0x08, platform.getRoutineByteForTesting());
    }

    @Test
    void floorFollowUsesRomSlopeAcceleration() {
        IczPathFollowPlatformObjectInstance platform = create(2);
        AbstractPlayableSprite player = pushingMain(0x1180);

        for (int frame = 0; frame < 16; frame++) {
            platform.onSolidContact(player, pushingContact(), frame);
            platform.update(frame, player);
        }

        try (MockedStatic<ObjectTerrainUtils> terrain = mockStatic(ObjectTerrainUtils.class)) {
            terrain.when(() -> ObjectTerrainUtils.checkFloorDistWithFlipAwareAngle(anyInt(), anyInt(), anyInt()))
                    .thenReturn(new TerrainCheckResult(0, (byte) 0x10, 0));
            terrain.when(() -> ObjectTerrainUtils.checkRightWallDist(anyInt(), anyInt()))
                    .thenReturn(new TerrainCheckResult(1, (byte) 0, 0));

            platform.update(16, player);
        }

        assertEquals(0x90, platform.getXVelocityForTesting());
    }

    @Test
    void floorFollowClearsOddRomFloorAnglesBeforeAcceleration() {
        IczPathFollowPlatformObjectInstance platform = create(2);
        AbstractPlayableSprite player = pushingMain(0x1180);

        for (int frame = 0; frame < 16; frame++) {
            platform.onSolidContact(player, pushingContact(), frame);
            platform.update(frame, player);
        }

        try (MockedStatic<ObjectTerrainUtils> terrain = mockStatic(ObjectTerrainUtils.class)) {
            terrain.when(() -> ObjectTerrainUtils.checkFloorDistWithFlipAwareAngle(anyInt(), anyInt(), anyInt()))
                    .thenReturn(new TerrainCheckResult(0, (byte) 0x01, 0));
            terrain.when(() -> ObjectTerrainUtils.checkRightWallDist(anyInt(), anyInt()))
                    .thenReturn(new TerrainCheckResult(1, (byte) 0, 0));

            platform.update(16, player);
        }

        assertEquals(0x80, platform.getXVelocityForTesting());
    }

    @Test
    void floorFollowLeftWallStopDoesNotShiftX() {
        IczPathFollowPlatformObjectInstance platform = create(2);
        AbstractPlayableSprite player = pushingMain(0x1280);

        for (int frame = 0; frame < 16; frame++) {
            platform.onSolidContact(player, pushingContact(), frame);
            platform.update(frame, player);
        }

        int xBeforeWallStop = platform.getX();
        try (MockedStatic<ObjectTerrainUtils> terrain = mockStatic(ObjectTerrainUtils.class)) {
            terrain.when(() -> ObjectTerrainUtils.checkFloorDistWithFlipAwareAngle(anyInt(), anyInt(), anyInt()))
                    .thenReturn(new TerrainCheckResult(0, (byte) 0, 0));
            terrain.when(() -> ObjectTerrainUtils.checkLeftWallDist(anyInt(), anyInt()))
                    .thenReturn(new TerrainCheckResult(-5, (byte) 0, 0));

            platform.update(16, player);
        }

        assertEquals(0x0C, platform.getRoutineByteForTesting());
        assertEquals(xBeforeWallStop - 1, platform.getX());
        assertEquals(0, platform.getXVelocityForTesting());
        assertEquals(0, platform.getYVelocityForTesting());
    }

    @Test
    void floorFollowRightWallStopDestroysSubtypeTwoAndSpawnsSpring() {
        ObjectManager objectManager = mock(ObjectManager.class);
        IczPathFollowPlatformObjectInstance platform = create(2);
        AbstractPlayableSprite player = pushingMain(0x1180);
        platform.setServices(new StubObjectServices() {
            @Override
            public ObjectPlayerQuery playerQuery() {
                return new ObjectPlayerQuery(() -> player, java.util.List::of);
            }

            @Override
            public ObjectManager objectManager() {
                return objectManager;
            }
        });

        for (int frame = 0; frame < 16; frame++) {
            platform.onSolidContact(player, pushingContact(), frame);
            platform.update(frame, player);
        }

        try (MockedStatic<ObjectTerrainUtils> terrain = mockStatic(ObjectTerrainUtils.class)) {
            terrain.when(() -> ObjectTerrainUtils.checkFloorDistWithFlipAwareAngle(anyInt(), anyInt(), anyInt()))
                    .thenReturn(new TerrainCheckResult(0, (byte) 0, 0));
            terrain.when(() -> ObjectTerrainUtils.checkRightWallDist(anyInt(), anyInt()))
                    .thenReturn(new TerrainCheckResult(-5, (byte) 0, 0));

            platform.update(16, player);
        }

        // loc_8A0AA spawns 6 break-debris pieces (ChildObjDat_8A42A) then the revealed spring.
        ArgumentCaptor<ObjectInstance> captor = ArgumentCaptor.forClass(ObjectInstance.class);
        verify(objectManager, org.mockito.Mockito.times(7)).addDynamicObjectAfterCurrent(captor.capture());
        java.util.List<ObjectInstance> spawned = captor.getAllValues();
        long debrisCount = spawned.stream()
                .filter(o -> "IczPlatformBreakDebris".equals(o.getClass().getSimpleName()))
                .count();
        assertEquals(6, debrisCount, "platform shatters into 6 debris pieces");
        Sonic3kSpringObjectInstance spring = spawned.stream()
                .filter(o -> o instanceof Sonic3kSpringObjectInstance)
                .map(o -> (Sonic3kSpringObjectInstance) o)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Missing revealed spring"));
        assertEquals(0x5D5A, spring.getX());
        assertEquals(0x027A, spring.getY());
        assertEquals(0, spring.getSpawn().subtype());
        assertTrue(platform.isDestroyed());
        assertFalse(platform.isSolidFor(player));
    }

    @Test
    void fallingWallStopAppliesWallDistanceAndContinuesFalling() {
        IczPathFollowPlatformObjectInstance platform = create(2);
        AbstractPlayableSprite player = pushingMain(0x1180);

        for (int frame = 0; frame < 16; frame++) {
            platform.onSolidContact(player, pushingContact(), frame);
            platform.update(frame, player);
        }

        try (MockedStatic<ObjectTerrainUtils> terrain = mockStatic(ObjectTerrainUtils.class)) {
            terrain.when(() -> ObjectTerrainUtils.checkFloorDistWithFlipAwareAngle(anyInt(), anyInt(), anyInt()))
                    .thenReturn(new TerrainCheckResult(0, (byte) 0xE2, 0));
            terrain.when(() -> ObjectTerrainUtils.checkRightWallDist(anyInt(), anyInt()))
                    .thenReturn(new TerrainCheckResult(1, (byte) 0, 0));

            platform.update(16, player);
        }

        try (MockedStatic<ObjectTerrainUtils> terrain = mockStatic(ObjectTerrainUtils.class)) {
            terrain.when(() -> ObjectTerrainUtils.checkFloorDistWithFlipAwareAngle(anyInt(), anyInt(), anyInt()))
                    .thenReturn(new TerrainCheckResult(8, (byte) 0x20, 0));

            platform.update(17, player);
        }

        int xBeforeWallStop = platform.getX();
        try (MockedStatic<ObjectTerrainUtils> terrain = mockStatic(ObjectTerrainUtils.class)) {
            terrain.when(() -> ObjectTerrainUtils.checkFloorDistWithFlipAwareAngle(anyInt(), anyInt(), anyInt()))
                    .thenReturn(new TerrainCheckResult(4, (byte) 0, 0));
            terrain.when(() -> ObjectTerrainUtils.checkRightWallDist(anyInt(), anyInt()))
                    .thenReturn(new TerrainCheckResult(-5, (byte) 0, 0));

            platform.update(18, player);
        }

        assertEquals(0x0A, platform.getRoutineByteForTesting());
        assertEquals(xBeforeWallStop - 4, platform.getX());
        assertEquals(0, platform.getXVelocityForTesting());
        assertEquals(0x44, platform.getXSubpixelForTesting(),
                "loc_8A154 corrects x_pos and x_vel without clearing x_sub");
        assertTrue(platform.getYVelocityForTesting() > 0);
    }

    @Test
    void followFloorAppliesS3kVerticalWrapBeforeMoving() {
        Camera camera = mock(Camera.class);
        when(camera.isVerticalWrapEnabled()).thenReturn(true);
        when(camera.getVerticalWrapRange()).thenReturn(0x800);
        IczPathFollowPlatformObjectInstance platform = new IczPathFollowPlatformObjectInstance(
                new ObjectSpawn(0x1200, 0x0807, Sonic3kObjectIds.ICZ_PATH_FOLLOW_PLATFORM,
                        2, 0, false, 0));
        AbstractPlayableSprite player = pushingMain(0x1180);
        platform.setServices(new StubObjectServices() {
            @Override
            public ObjectPlayerQuery playerQuery() {
                return new ObjectPlayerQuery(() -> player, java.util.List::of);
            }

            @Override
            public Camera camera() {
                return camera;
            }
        });

        for (int frame = 0; frame < 16; frame++) {
            platform.onSolidContact(player, pushingContact(), frame);
            platform.update(frame, player);
        }

        try (MockedStatic<ObjectTerrainUtils> terrain = mockStatic(ObjectTerrainUtils.class)) {
            terrain.when(() -> ObjectTerrainUtils.checkFloorDistWithFlipAwareAngle(anyInt(), anyInt(), anyInt()))
                    .thenReturn(new TerrainCheckResult(0, (byte) 0, 0));
            terrain.when(() -> ObjectTerrainUtils.checkRightWallDist(anyInt(), anyInt()))
                    .thenReturn(new TerrainCheckResult(1, (byte) 0, 0));

            platform.update(16, player);
        }

        assertEquals(0x0007, platform.getY());
    }

    @Test
    void movingPlatformRequestsFastVerticalCameraScrollWhenRidden() {
        Camera camera = mock(Camera.class);
        IczPathFollowPlatformObjectInstance platform = create(2);
        AbstractPlayableSprite player = pushingMain(0x1180);
        platform.setServices(new StubObjectServices() {
            @Override
            public ObjectPlayerQuery playerQuery() {
                return new ObjectPlayerQuery(() -> player, java.util.List::of);
            }

            @Override
            public Camera camera() {
                return camera;
            }
        });

        for (int frame = 0; frame < 16; frame++) {
            platform.onSolidContact(player, riddenPushingContact(), frame);
            platform.update(frame, player);
        }

        platform.onSolidContact(mock(PlayableEntity.class), standingContact(), 16);
        verify(camera, never()).requestFastVerticalScroll();
        platform.onSolidContact(player, standingContact(), 16);

        verify(camera).requestFastVerticalScroll();
    }

    @Test
    void laterStationaryPlatformClearsFastVerticalScroll() {
        Camera camera = new Camera();
        AbstractPlayableSprite player = mock(AbstractPlayableSprite.class);
        when(player.getCentreY()).thenReturn((short) 200);
        camera.setFocusedSprite(player);
        camera.setMaxY((short) 400);
        camera.setFastScrollCap(24);

        IczPathFollowPlatformObjectInstance platform = create(6);
        platform.setServices(new StubObjectServices() {
            @Override
            public Camera camera() {
                return camera;
            }
        });

        camera.requestFastVerticalScroll();
        platform.update(0, player);
        camera.updatePosition();

        assertEquals(6, camera.getY(), "The later platform replaces the earlier slot's fast scroll request");
    }

    @Test
    void subtypeSixSinksWhileRiddenThenReboundsToStartY() {
        IczPathFollowPlatformObjectInstance platform = create(6);
        PlayableEntity player = mock(PlayableEntity.class);

        platform.onSolidContact(player, standingContact(), 0);
        platform.update(0, player);
        assertEquals(0x10, platform.getRoutineByteForTesting());

        for (int frame = 1; frame <= 3; frame++) {
            platform.onSolidContact(player, standingContact(), frame);
            platform.update(frame, player);
        }
        assertEquals(0x0703, platform.getY());

        platform.update(4, player);
        assertEquals(0x12, platform.getRoutineByteForTesting());

        for (int frame = 5; frame < 40; frame++) {
            platform.update(frame, player);
        }

        assertEquals(0x0E, platform.getRoutineByteForTesting());
        assertEquals(0x0700, platform.getY());

        platform.onSolidContact(player, standingContact(), 40);
        platform.update(40, player);
        platform.onSolidContact(player, standingContact(), 41);
        platform.update(41, player);
        platform.update(42, player);
        platform.update(43, player);

        assertEquals(0x12, platform.getRoutineByteForTesting());
        assertEquals(0x0701, platform.getY(),
                "loc_8A1C6 preserves the fraction, so the next $20 rebound step has no integer borrow");
    }

    @Test
    void renderUsesSharedIczPlatformLevelArt() {
        PatternSpriteRenderer renderer = mock(PatternSpriteRenderer.class);
        TestableIczPathFollowPlatform platform = new TestableIczPathFollowPlatform(
                new ObjectSpawn(0x1200, 0x0700, Sonic3kObjectIds.ICZ_PATH_FOLLOW_PLATFORM, 0, 0, false, 0),
                renderer);

        platform.appendRenderCommands(new ArrayList<GLCommand>());

        verify(renderer).drawFrameIndex(0, 0x1200, 0x0700, false, false, 2);
    }

    @Test
    void breakDebrisSpecsMatchChildObjDatAndVelocityIndex() {
        // byte_8A200 offsets + Obj_VelocityIndex entries 2..7 (Set_IndexedVelocity d0=8),
        // spawned at the platform's crash position (parent x/y).
        int[][] specs = IczPathFollowPlatformObjectInstance.breakDebrisSpecsForTesting(0x1200, 0x0700);
        int[][] expected = {
                {0,  0x11EC, 0x06F7, -0x200, -0x200},
                {2,  0x1214, 0x06F4,  0x200, -0x200},
                {4,  0x1214, 0x0700, -0x300, -0x200},
                {6,  0x120C, 0x070C,  0x300, -0x200},
                {8,  0x11F8, 0x0709, -0x200, -0x200},
                {10, 0x11FC, 0x06FA,  0x000, -0x200},
        };
        assertEquals(expected.length, specs.length);
        for (int i = 0; i < expected.length; i++) {
            assertEquals(expected[i][0], specs[i][0], "subtype " + i);
            assertEquals(expected[i][1], specs[i][1], "x " + i);
            assertEquals(expected[i][2], specs[i][2], "y " + i);
            assertEquals((short) expected[i][3], (short) specs[i][3], "xVel " + i);
            assertEquals((short) expected[i][4], (short) specs[i][4], "yVel " + i);
        }
    }

    @Test
    void profileMarksIczPathFollowPlatformImplementedForS3klOnly() {
        Sonic3kObjectProfile profile = new Sonic3kObjectProfile();

        assertTrue(profile.getImplementedIds().contains(Sonic3kObjectIds.ICZ_PATH_FOLLOW_PLATFORM));
    }

    private static IczPathFollowPlatformObjectInstance create(int subtype) {
        return new IczPathFollowPlatformObjectInstance(
                new ObjectSpawn(0x1200, 0x0700, Sonic3kObjectIds.ICZ_PATH_FOLLOW_PLATFORM,
                        subtype, 0, false, 0));
    }

    private static SolidContact standingContact() {
        return new SolidContact(true, false, false, true, false);
    }

    private static AbstractPlayableSprite pushingMain(int x) {
        AbstractPlayableSprite player = mock(AbstractPlayableSprite.class);
        when(player.getCentreX()).thenReturn((short) x);
        when(player.isLeftPressed()).thenReturn(x > 0x1200);
        when(player.isRightPressed()).thenReturn(x < 0x1200);
        return player;
    }

    private static SolidContact pushingContact() {
        return new SolidContact(false, true, false, false, true);
    }

    private static SolidContact riddenPushingContact() {
        return new SolidContact(true, true, false, true, true);
    }

    private static final class TestableIczPathFollowPlatform extends IczPathFollowPlatformObjectInstance {
        private final PatternSpriteRenderer renderer;

        private TestableIczPathFollowPlatform(ObjectSpawn spawn, PatternSpriteRenderer renderer) {
            super(spawn);
            this.renderer = renderer;
        }

        @Override
        protected PatternSpriteRenderer getRenderer(String artKey) {
            assertEquals(Sonic3kObjectArtKeys.ICZ_PLATFORMS, artKey);
            return renderer;
        }
    }

    private static final class IczRegistry extends Sonic3kObjectRegistry {
        @Override
        protected com.openggf.level.Level currentLevel() {
            return null;
        }

        @Override
        protected int currentRomZoneId() {
            return Sonic3kZoneIds.ZONE_ICZ;
        }
    }
}
