package com.openggf.tests;

import com.openggf.game.session.SessionManager;
import com.openggf.game.GameServices;
import com.openggf.game.LevelGamestate;
import com.openggf.game.rules.GameRules;
import com.openggf.game.ShieldType;
import com.openggf.game.rewind.snapshot.RingSnapshot;
import com.openggf.game.rules.GameRules;
import com.openggf.game.rules.PlayerCapabilityRules;
import com.openggf.game.rules.RingRules;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.LevelManager;
import com.openggf.level.Pattern;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectRegistry;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.rings.RingFrame;
import com.openggf.level.rings.RingFramePiece;
import com.openggf.level.rings.LostRingObjectInstance;
import com.openggf.level.rings.RingManager;
import com.openggf.level.rings.RingSpawn;
import com.openggf.level.rings.RingSpriteSheet;
import com.openggf.physics.Sensor;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.ObjectControlState;
import com.openggf.sprites.playable.Tails;
import com.openggf.tests.rules.SonicGame;

import java.lang.reflect.Field;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertNull;

public class TestRingManager {
    @BeforeEach
    public void setUp() {
        TestEnvironment.resetAll();
        GameServices.level().resetLevelGamestate(new LevelGamestate());
    }

    @AfterEach
    public void tearDown() {
        SessionManager.clear();
    }

    @Test
    public void replacingPlacedRingsWithEmptyListRetiresOldActiveIndicesImmediately() {
        var manager = buildRingManager(List.of(new RingSpawn(100, 100), new RingSpawn(110, 100)));
        manager.reset(0);
        assertEquals(2, manager.getActiveSpawns().size());
        manager.resyncSpawnList(List.of());
        assertTrue(manager.getActiveSpawns().isEmpty());
        manager.update(0, null, 1, false);
        assertTrue(manager.getActiveSpawns().isEmpty());
    }

    @Test
    public void testRingCollectionAndSparkleLifecycle() {
        RingSpawn spawn = new RingSpawn(100, 100);
        RingManager ringManager = buildRingManager(List.of(spawn));
        ringManager.reset(0);
        TestPlayableSprite player = new TestPlayableSprite((short) 100, (short) 100);

        ringManager.update(0, player, 0);

        assertTrue(ringManager.isCollected(spawn));
        assertEquals(1, player.getRingCount());
        assertEquals(0, ringManager.getSparkleStartFrame(spawn));
        assertTrue(ringManager.isRenderable(spawn, 1));

        assertFalse(ringManager.isRenderable(spawn, 2));
        assertFalse(ringManager.isCollectedAndSparkleDone(spawn, 2),
                "Ani_Ring's afRoutine has not reached Ring_Delete until the next object update");
        assertTrue(ringManager.isCollectedAndSparkleDone(spawn, 3));
    }

    @Test
    public void testCollectedRingsPersistOffscreen() {
        RingSpawn spawn = new RingSpawn(100, 100);
        RingManager ringManager = buildRingManager(List.of(spawn));
        ringManager.reset(0);
        TestPlayableSprite player = new TestPlayableSprite((short) 100, (short) 100);

        ringManager.update(0, player, 0);

        assertTrue(ringManager.isCollected(spawn));

        ringManager.update(10000, player, 1);
        assertTrue(ringManager.isCollected(spawn));
        assertEquals(1, player.getRingCount());

        ringManager.update(0, player, 2);
        assertTrue(ringManager.isCollected(spawn));
        assertEquals(1, player.getRingCount());
    }

    @Test
    public void testS1RingCollectionUsesTouchWindowInsteadOfSpriteBounds() {
        RingSpawn spawn = new RingSpawn(0x0098, 0x0248);
        RingManager ringManager = buildRingManagerWithSpinPiece(List.of(spawn),
                new RingFramePiece(-16, -16, 4, 4, 0, false, false, 0));
        ringManager.reset(0);

        TestPlayableSprite player = new TestPlayableSprite((short) 0x0087, (short) 0x025B);
        player.setRolling(false);

        ringManager.update(0, player, 0);

        assertFalse(ringManager.isCollected(spawn),
                "Ring should not collect at the MZ1 frame-71 trace position");
        assertEquals(0, player.getRingCount());

        player.setCentreX((short) 0x008B);
        player.setCentreY((short) 0x024F);

        ringManager.update(0, player, 1);

        assertTrue(ringManager.isCollected(spawn),
                "Ring should collect once the ROM touch window overlaps");
        assertEquals(1, player.getRingCount());
    }

    @Test
    public void testS3kNormalStageRingUsesSixPixelTouchHalfSize() {
        RingSpawn spawn = new RingSpawn(116, 100);
        RingManager ringManager = buildRingManager(List.of(spawn));
        ringManager.reset(0);

        TestPlayableSprite player = new TestPlayableSprite((short) 100, (short) 100);
        player.useGameRules(GameRules.SONIC_3K);

        ringManager.collectStageRings(player, 0);

        assertFalse(ringManager.isCollected(spawn),
                "S3K Test_Ring_Collisions normal path uses d1=6/d6=$C, not the attracted-ring 8px object radius");
        assertEquals(0, player.getRingCount());

        player.setCentreX((short) 102);

        ringManager.collectStageRings(player, 1);

        assertTrue(ringManager.isCollected(spawn));
        assertEquals(1, player.getRingCount());
    }

    @Test
    public void testS2StageRingDuckBoxUsesMappingFrameInsteadOfCrouchingState() {
        RingSpawn upperRing = new RingSpawn(100, 78);
        RingManager nonDuckFrameManager = buildRingManager(List.of(upperRing));
        nonDuckFrameManager.reset(0);

        TestPlayableSprite crouchingPlayer = new TestPlayableSprite((short) 100, (short) 100);
        crouchingPlayer.useGameRules(GameRules.SONIC_2);
        crouchingPlayer.setCrouching(true);
        crouchingPlayer.setMappingFrame(0x4C);

        nonDuckFrameManager.collectStageRings(crouchingPlayer, 0);

        assertTrue(nonDuckFrameManager.isCollected(upperRing),
                "S2 FixBugs=0 ignores the semantic crouching flag outside mapping_frame $4D");

        RingSpawn matchingFrameRing = new RingSpawn(100, 78);
        RingManager duckFrameManager = buildRingManager(List.of(matchingFrameRing));
        duckFrameManager.reset(0);

        TestPlayableSprite standingPlayer = new TestPlayableSprite((short) 100, (short) 100);
        standingPlayer.useGameRules(GameRules.SONIC_2);
        standingPlayer.setCrouching(false);
        standingPlayer.setMappingFrame(0x4D);

        duckFrameManager.collectStageRings(standingPlayer, 0);

        assertFalse(duckFrameManager.isCollected(matchingFrameRing),
                "S2 Touch_Rings applies the 12px-down/20px-high box on mapping_frame $4D itself");
    }

    @Test
    public void testS1StageRingDuckBoxUsesFrDuckMappingFrame() {
        RingSpawn upperRing = new RingSpawn(100, 78);
        RingManager ringManager = buildRingManager(List.of(upperRing));
        ringManager.reset(0);

        TestPlayableSprite player = new TestPlayableSprite((short) 100, (short) 100);
        player.useGameRules(GameRules.SONIC_1);
        player.setCrouching(false);
        player.setMappingFrame(0x39);

        ringManager.collectStageRings(player, 0);

        assertFalse(ringManager.isCollected(upperRing),
                "S1 FixBugs=0 ReactToItem applies the duck box on fr_Duck=$39, independent of animation state");
    }

    @Test
    public void testS3kStageRingsNeverUseLegacyDuckTouchBox() {
        RingSpawn upperRing = new RingSpawn(100, 78);
        RingManager ringManager = buildRingManager(List.of(upperRing));
        ringManager.reset(0);

        TestPlayableSprite player = new TestPlayableSprite((short) 100, (short) 100);
        player.useGameRules(GameRules.SONIC_3K);
        player.setCrouching(true);
        player.setMappingFrame(0x4D);

        ringManager.collectStageRings(player, 0);

        assertTrue(ringManager.isCollected(upperRing),
                "S3K Test_Ring_Collisions_NoAttraction removed the S1/S2 duck-box adjustment");
    }

    @Test
    public void testS2TailsCrouchingFlagDoesNotSubstituteForSonicDuckMappingFrame() throws Exception {
        Tails tails = new Tails("tails", (short) 100, (short) 100);
        Field rules = AbstractPlayableSprite.class.getDeclaredField("gameRules");
        rules.setAccessible(true);
        rules.set(tails, GameRules.SONIC_2);
        tails.setCentreX((short) 100);
        tails.setCentreY((short) 100);
        tails.setCrouching(true);
        tails.setMappingFrame(0);

        int normalPlayerTop = tails.getCentreY() - Math.max(1, tails.getYRadius() - 3);
        RingSpawn upperRing = new RingSpawn(100,
                normalPlayerTop + GameRules.SONIC_2.ring().ringCollisionHeight());
        RingManager ringManager = buildRingManager(List.of(upperRing));
        ringManager.reset(0);

        ringManager.collectStageRings(tails, 0);

        assertTrue(ringManager.isCollected(upperRing),
                "Tails' semantic crouch must not trigger Sonic's mapping_frame $4D retail bug");
    }

    @Test
    public void testDuplicatePlacedRingsAtSameCoordinateCollectIndependently() {
        RingSpawn first = new RingSpawn(100, 100);
        RingSpawn second = new RingSpawn(100, 100);
        RingManager ringManager = buildRingManager(List.of(first, second));
        ringManager.reset(0);

        TestPlayableSprite player = new TestPlayableSprite((short) 100, (short) 100);

        ringManager.collectStageRings(player, 0);

        assertTrue(ringManager.isCollected(first));
        assertTrue(ringManager.isCollected(second));
        assertEquals(2, player.getRingCount());
    }

    @Test
    public void testS3kStageRingSweepSkipsDuringHighPostHitInvulnerability() {
        RingSpawn spawn = new RingSpawn(100, 100);
        RingManager ringManager = buildRingManager(List.of(spawn));
        ringManager.reset(0);

        TestPlayableSprite player = new TestPlayableSprite((short) 100, (short) 100);
        player.useGameRules(GameRules.SONIC_3K);
        player.setInvulnerableFrames(90);

        ringManager.collectStageRings(player, 0);

        assertFalse(ringManager.isCollected(spawn),
                "S3K Test_Ring_Collisions returns while invulnerability_timer >= 90");
        assertEquals(0, player.getRingCount());

        player.setInvulnerableFrames(89);
        ringManager.collectStageRings(player, 1);

        assertTrue(ringManager.isCollected(spawn));
        assertEquals(1, player.getRingCount());
    }

    @Test
    public void testCanonicalCoordinateLookupKeepsFirstDuplicateAcrossReplacement() {
        RingSpawn first = new RingSpawn(100, 100);
        RingSpawn second = new RingSpawn(100, 100);
        RingManager ringManager = buildRingManager(List.of(first, second));

        assertSame(first, ringManager.resolveCanonicalSpawn(100, 100));

        RingSpawn replacement = new RingSpawn(100, 100);
        ringManager.resyncSpawnList(List.of(replacement));

        assertSame(replacement, ringManager.resolveCanonicalSpawn(100, 100));
        assertNull(ringManager.resolveCanonicalSpawn(200, 200));
    }

    @Test
    public void testCanonicalCoordinateIndexResolvesDistinctKeysAcrossNearCapacityCollisionChain() {
        List<RingSpawn> collisions = new ArrayList<>();
        int targetBucket = -1;
        for (int x = 1; collisions.size() < 4; x++) {
            int y = x * 17;
            int bucket = coordinateHash(x, y) & 7;
            if (targetBucket < 0) targetBucket = bucket;
            if (bucket == targetBucket) collisions.add(new RingSpawn(x, y));
        }
        RingManager ringManager = buildRingManager(collisions);

        for (RingSpawn spawn : collisions) {
            assertSame(spawn, ringManager.resolveCanonicalSpawn(spawn.x(), spawn.y()));
        }
        assertNull(ringManager.resolveCanonicalSpawn(0x7FFF, 0x7FFE));
    }

    private static int coordinateHash(int x, int y) {
        long key = ((long) x << 32) ^ (y & 0xFFFF_FFFFL);
        key ^= key >>> 33;
        key *= 0xff51afd7ed558ccdl;
        key ^= key >>> 33;
        return (int) key;
    }

    @Test
    public void testStageRingCollectionUsesTypedRingRules() {
        RingSpawn spawn = new RingSpawn(120, 100);
        RingManager ringManager = buildRingManager(List.of(spawn));
        ringManager.reset(0);

        TypedOnlyRulesSprite player = new TypedOnlyRulesSprite((short) 100, (short) 100,
                customRingCollisionRules(12));

        ringManager.collectStageRings(player, 0);

        assertTrue(ringManager.isCollected(spawn),
                "Ring geometry should come from typed ring rules");
        assertEquals(1, player.getRingCount());
    }

    @Test
    public void testLightningAttractionUsesTypedRingRules() {
        RingSpawn spawn = new RingSpawn(175, 100);
        RingManager ringManager = buildRingManager(List.of(spawn));
        ringManager.reset(0);

        TypedOnlyRulesSprite player = new TypedOnlyRulesSprite((short) 100, (short) 100,
                customRingCollisionRules(12));
        player.giveShield(ShieldType.LIGHTNING);

        ringManager.update(0, player, 0);

        assertTrue(ringManager.isCollected(spawn),
                "Lightning attraction geometry should come from typed ring rules");
    }

    @Test
    public void testS3kRawRingWindowExcludesRecordAtUpperPointer() {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_3K);
        RingSpawn spawn = new RingSpawn(0x0248, 0x0100);
        RingManager ringManager = buildRingManager(List.of(spawn));
        ringManager.reset(0x0100);

        TestPlayableSprite player = new TestPlayableSprite((short) 0x0208, (short) 0x0100);
        player.useGameRules(GameRules.SONIC_3K);
        player.giveShield(ShieldType.LIGHTNING);

        ringManager.update(0x0100, player, 0);

        assertFalse(ringManager.isCollected(spawn),
                "Ring_end_addr_ROM is exclusive when a record equals camera_x-$8+$150");

        ringManager.update(0x0101, player, 1);

        assertTrue(ringManager.isCollected(spawn),
                "Advancing the camera one pixel should bring the boundary record into the native window");
    }

    @Test
    public void lightningAllocationDoesNotAlsoCollectLaterOverlappingPlacements() {
        RingSpawn first = new RingSpawn(60, 100);
        RingSpawn overlapping = new RingSpawn(100, 100);
        RingManager ringManager = buildRingManager(List.of(first, overlapping));
        ringManager.reset(0);
        TestPlayableSprite player = new TestPlayableSprite((short) 100, (short) 100);
        player.useGameRules(GameRules.SONIC_3K);
        player.giveShield(ShieldType.LIGHTNING);

        ringManager.attractStageRings(player);
        ringManager.collectStageRings(player, 7);

        assertTrue(ringManager.isCollected(first));
        assertFalse(ringManager.isCollected(overlapping));
        assertEquals(0, player.getRingCount());
        assertEquals(1, ringManager.capture().attractedRings().length);
        player.giveShield(ShieldType.FIRE);
        ringManager.collectStageRings(player, 8);
        assertEquals(1, player.getRingCount(), "ordinary collection resumes without lightning");
    }

    @Test
    public void exhaustedAttractionPoolGivesRemainingRingsInTheAttractionBox() {
        List<RingSpawn> rings = new ArrayList<>();
        for (int i = 0; i < 34; i++) {
            rings.add(new RingSpawn(60 + i, 100));
        }
        RingManager ringManager = buildRingManager(rings);
        ringManager.reset(0);
        TestPlayableSprite player = new TestPlayableSprite((short) 100, (short) 100);
        player.useGameRules(GameRules.SONIC_3K);
        player.giveShield(ShieldType.LIGHTNING);
        for (int i = 0; i < 32; i++) {
            ringManager.attractStageRings(player);
        }
        assertEquals(0, player.getRingCount());

        ringManager.attractStageRings(player);

        assertEquals(2, player.getRingCount(), "loc_EB16 gives each unallocated ring directly");
        assertEquals(32, ringManager.capture().attractedRings().length);
        assertTrue(rings.stream().allMatch(ringManager::isCollected));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void suppressedLightningTouchPreservesSourcesAndAllocation(boolean cpuPlayer) throws Exception {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_3K);
        var objects = emptyS3kRingObjectManager();
        setField(GameServices.level(), "objectManager", objects);
        // Equal coordinates are distinct native placement records.
        var first = new RingSpawn(100, 100, 101);
        var second = new RingSpawn(100, 100, 102);
        var rings = buildRingManagerWithLevelManager(List.of(first, second), GameServices.level());
        rings.reset(0);
        var player = lightningPlayer(cpuPlayer);
        player.setObjectControlled(true);
        player.setObjectControlAllowsCpu(false);

        rings.attractStageRings(player);
        rings.assignPendingAttractedRingSlots();
        rings.collectAttractedRing(player, 0);
        rings.collectStageRings(player, 0);
        assertFalse(rings.isCollected(first), "suppressed touch cannot consume its source record");
        assertFalse(rings.isCollected(second));
        assertEquals(0, rings.capture().attractedRings().length);
        assertEquals(0, objects.getAllocatedSlotCount());
        assertEquals(0, player.getRingCount());

        // ROM lower object_control bits suppress movement without suppressing touch.
        player.setObjectControlAllowsCpu(true);
        player.setObjectControlSuppressesMovement(true);
        rings.attractStageRings(player);
        rings.assignPendingAttractedRingSlots();
        assertEquals(0, rings.capture().attractedRings()[0].sourceIndex());
        assertTrue(rings.isCollected(first));
        assertFalse(rings.isCollected(second));
        rings.attractStageRings(player);
        rings.assignPendingAttractedRingSlots();
        assertEquals(List.of(0, 1), java.util.Arrays.stream(rings.capture().attractedRings())
                .map(RingSnapshot.AttractedRingEntry::sourceIndex).toList());
        assertEquals(2, objects.getAllocatedSlotCount());
        assertEquals(0, player.getRingCount(), "attraction alone does not award a ring");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void suppressedLightningTouchCannotEnterAllocationFailureFallback(boolean cpuPlayer) throws Exception {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_3K);
        var objects = emptyS3kRingObjectManager();
        setField(GameServices.level(), "objectManager", objects);
        var first = new RingSpawn(100, 100, 101);
        var second = new RingSpawn(100, 100, 102);
        var rings = buildRingManagerWithLevelManager(List.of(first, second), GameServices.level());
        rings.reset(0);
        int freed = -1;
        for (int slot; (slot = objects.allocateDynamicSlot()) >= 0;) freed = slot;
        assertEquals(90, objects.getAllocatedSlotCount(), "real S3K allocator exhaustion");
        var player = lightningPlayer(cpuPlayer);
        player.setObjectControlled(true);
        rings.attractStageRings(player);
        assertFalse(rings.isCollected(first));
        assertFalse(rings.isCollected(second));
        assertEquals(0, player.getRingCount());

        objects.releaseDynamicSlot(freed);
        rings.attractStageRings(player);
        rings.assignPendingAttractedRingSlots();
        assertEquals(0, rings.capture().attractedRings().length,
                "a newly free SST must remain free while touch is suppressed");
        assertEquals(89, objects.getAllocatedSlotCount());
        player.setObjectControlled(false);
        rings.attractStageRings(player);
        rings.assignPendingAttractedRingSlots();
        assertEquals(freed, rings.capture().attractedRings()[0].objectSlotIndex());
        rings.attractStageRings(player);
        assertTrue(rings.isCollected(first));
        assertTrue(rings.isCollected(second));
        assertEquals(1, rings.capture().attractedRings().length);
        assertEquals(1, player.getRingCount(), "admitted EB16 fallback still gives only the unallocated source");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void suppressedTouchDoesNotPauseExistingAttractedRingLifetime(boolean cpuPlayer) {
        var first = new RingSpawn(140, 100);
        var second = new RingSpawn(160, 100);
        var rings = buildRingManager(List.of(first, second));
        rings.reset(0);
        var player = lightningPlayer(cpuPlayer);
        rings.attractStageRings(player);
        player.setCentreX((short) 140);
        player.setObjectControlled(true);
        rings.prepareAttractedRingTouchSnapshot();
        rings.collectAttractedRing(player, 1);
        rings.update(0, player, 1);
        var active = rings.capture().attractedRings();
        assertEquals(1, active.length, "suppression stops new attraction, not the existing owner pass");
        assertEquals(0x30, active[0].xVel());
        assertFalse(active[0].collected(), "suppressed collision must not accept the overlapping ring");
        assertFalse(rings.isCollected(second));
        rings.update(1000, player, 2, false);
        assertEquals(0, rings.capture().attractedRings().length, "native offscreen deletion still executes");
        assertTrue(rings.isCollected(first), "FixBugs=0 retains the attracted source's consumed marker");
        assertEquals(0, player.getRingCount());
    }

    private TestPlayableSprite lightningPlayer(boolean cpuPlayer) {
        var player = new TestPlayableSprite((short) 100, (short) 100);
        player.useGameRules(GameRules.SONIC_3K);
        player.setCpuControlled(cpuPlayer);
        player.giveShield(ShieldType.LIGHTNING);
        return player;
    }

    private ObjectManager emptyS3kRingObjectManager() {
        // configureGameModuleFixture resets the @BeforeEach ledger too.
        GameServices.level().resetLevelGamestate(new LevelGamestate());
        var registry = org.mockito.Mockito.mock(ObjectRegistry.class);
        org.mockito.Mockito.when(registry.objectSlotLayout())
                .thenReturn(com.openggf.level.objects.ObjectSlotLayout.SONIC_3K);
        return new ObjectManager(List.of(), registry, 0, null, null);
    }

    @Test
    public void testLightningAttractionAllocatesOneRingPerPlayerTouchPass() {
        RingSpawn first = new RingSpawn(140, 100);
        RingSpawn second = new RingSpawn(164, 100);
        RingManager ringManager = buildRingManager(List.of(first, second));
        ringManager.reset(0);

        TestPlayableSprite player = new TestPlayableSprite((short) 100, (short) 100);
        player.useGameRules(GameRules.SONIC_3K);
        player.giveShield(ShieldType.LIGHTNING);

        ringManager.update(0, player, 0);

        assertTrue(ringManager.isCollected(first));
        assertFalse(ringManager.isCollected(second),
                "Test_Ring_Collisions returns after allocating one Obj_Attracted_Ring");
        assertEquals(1, ringManager.capture().attractedRings().length);

        ringManager.update(0, player, 1);

        assertTrue(ringManager.isCollected(second));
        assertEquals(2, ringManager.capture().attractedRings().length);
    }

    @Test
    public void testLightningAttractionUsesTypedCapabilityRulesWithoutLegacyGameRules() {
        RingSpawn spawn = new RingSpawn(169, 100);
        RingManager ringManager = buildRingManager(List.of(spawn));
        ringManager.reset(0);

        TypedOnlyRulesSprite player = new TypedOnlyRulesSprite((short) 100, (short) 100,
                gameRulesWithLightningShieldCapability(true));
        player.giveShield(ShieldType.LIGHTNING);

        ringManager.update(0, player, 0);

        assertTrue(ringManager.isCollected(spawn),
                "Typed player capability rules should enable lightning attraction without a legacy game rules");
    }

    @Test
    public void testLightningAttractionDisabledByTypedCapabilityRulesWithoutLegacyGameRules() {
        RingSpawn spawn = new RingSpawn(169, 100);
        RingManager ringManager = buildRingManager(List.of(spawn));
        ringManager.reset(0);

        TypedOnlyRulesSprite player = new TypedOnlyRulesSprite((short) 100, (short) 100,
                gameRulesWithLightningShieldCapability(false));
        player.giveShield(ShieldType.LIGHTNING);

        ringManager.update(0, player, 0);

        assertFalse(ringManager.isCollected(spawn),
                "Typed player capability rules should disable lightning attraction without a legacy game rules");
    }

    @Test
    public void testS1ObjectTouchPlacedRingSkipsDuringHighPostHitInvulnerability() {
        RingSpawn spawn = new RingSpawn(100, 100);
        RingManager ringManager = buildRingManager(List.of(spawn));
        ringManager.reset(0);

        TestPlayableSprite player = new TestPlayableSprite((short) 100, (short) 100);
        player.useGameRules(GameRules.SONIC_1);
        player.setInvulnerableFrames(90);

        assertFalse(ringManager.collectPlacedRing(spawn, player, 0),
                "S1 ReactToItem .preventRingCollect returns while flashtime >= 90");
        assertFalse(ringManager.isCollected(spawn));
        assertEquals(0, player.getRingCount());

        player.setInvulnerableFrames(89);

        assertTrue(ringManager.collectPlacedRing(spawn, player, 1),
                "S1 Obj25 should collect once flashtime drops below 90");
        assertTrue(ringManager.isCollected(spawn));
        assertEquals(1, player.getRingCount());
        assertEquals(2, ringManager.getSparkleStartFrame(spawn),
                "S1 Obj25 Ring_Sparkle starts on the next object execution after ReactToItem collection");
        assertFalse(ringManager.isCollectedAndSparkleDone(spawn, 4),
                "Ring_Delete has not run while the deferred Obj25 sparkle cadence is still one frame short");
        assertTrue(ringManager.isCollectedAndSparkleDone(spawn, 5),
                "Ring_Delete frees the Obj25 slot after Ani_Ring's afRoutine frame has displayed");
    }

    @Test
    public void testCpuSidekickObjectControlledRecoveryCannotCollectStageRings() {
        RingSpawn spawn = new RingSpawn(100, 100);
        RingManager ringManager = buildRingManager(List.of(spawn));
        ringManager.reset(0);

        TestPlayableSprite tails = new TestPlayableSprite((short) 100, (short) 100);
        tails.setCpuControlled(true);
        tails.setObjectControlled(true);
        tails.setControlLocked(true);

        ringManager.collectStageRings(tails, 0);

        assertFalse(ringManager.isCollected(spawn),
                "CPU Tails recovery flight keeps object_control set and must not collect stage rings");
        assertEquals(0, tails.getRingCount());
    }

    @Test
    public void testCpuSidekickHeldByNativeObjectCanCollectPlacedRing() {
        RingSpawn spawn = new RingSpawn(100, 118);
        RingManager ringManager = buildRingManager(List.of(spawn));
        ringManager.reset(0);

        TestPlayableSprite tails = new TestPlayableSprite((short) 100, (short) 100);
        tails.useGameRules(GameRules.SONIC_3K);
        tails.setCpuControlled(true);
        tails.applyCustomRadii(9, 15);
        ObjectControlState.nativeBits0To6CpuAllowedMovementSuppressed().applyTo(tails);

        ringManager.collectStageRings(tails, 0);

        assertTrue(ringManager.isCollected(spawn),
                "loc_138E4 reaches the placed-ring scan while the wire owns movement");
        assertEquals(1, tails.getRingCount());
    }

    @Test
    public void testNativeBit7ObjectControlSuppressesStageRingCollection() {
        RingSpawn spawn = new RingSpawn(100, 100);
        RingManager ringManager = buildRingManager(List.of(spawn));
        ringManager.reset(0);

        TestPlayableSprite player = new TestPlayableSprite((short) 100, (short) 100);
        ObjectControlState.nativeBit7FullControl().applyTo(player);

        ringManager.collectStageRings(player, 0);

        assertFalse(ringManager.isCollected(spawn),
                "ROM skips TouchResponse/Test_Ring_Collisions while object_control bit 7 suppresses touch");
        assertEquals(0, player.getRingCount());

        ObjectControlState.none().applyTo(player);
        ringManager.collectStageRings(player, 1);

        assertTrue(ringManager.isCollected(spawn));
        assertEquals(1, player.getRingCount());
    }

    @Test
    public void testNativeLowBitObjectControlAllowsStageRingCollection() {
        RingSpawn spawn = new RingSpawn(100, 100);
        RingManager ringManager = buildRingManager(List.of(spawn));
        ringManager.reset(0);

        TestPlayableSprite player = new TestPlayableSprite((short) 100, (short) 100);
        ObjectControlState.nativeBits0To6CpuAllowedMovementActive().applyTo(player);

        ringManager.collectStageRings(player, 0);

        assertTrue(ringManager.isCollected(spawn),
                "ROM object_control bits 0-6 do not suppress Test_Ring_Collisions");
        assertEquals(1, player.getRingCount());
    }

    @Test
    public void testLateRingManagerUpdateCanSkipStageRingCollection() {
        RingSpawn spawn = new RingSpawn(100, 100);
        RingManager ringManager = buildRingManager(List.of(spawn));
        ringManager.reset(0);

        TestPlayableSprite player = new TestPlayableSprite((short) 100, (short) 100);

        ringManager.update(0, player, 0, false);

        assertFalse(ringManager.isCollected(spawn),
                "LevelManager's late post-object update must not run a second placed-ring sweep");
        assertEquals(0, player.getRingCount());

        ringManager.update(0, player, 1, true);

        assertTrue(ringManager.isCollected(spawn));
        assertEquals(1, player.getRingCount());
    }

    // NOTE: legacy per-ring lost-ring lifecycle (collected-ring sparkle expiry and
    // on-expiry slot release) was retired with the legacy LostRingPool.updatePhysics
    // loop — per-ring physics/lifetime now runs in the object exec loop
    // (LostRingObjectInstance). Per-ring round-trip is covered by
    // com.openggf.level.rings.TestLostRingRewindGenericRestore; the object-loop expiry/slot
    // release lands with the Stage-5 object physics relocation. updateLostRingPhysics
    // now only advances the shared decelerating spin (Ring_spill_anim_*).

    @Test
    public void testLostRingSpawnReservesDynamicSlots() throws Exception {
        LevelManager levelManager = GameServices.level();
        LevelGamestate levelState = new LevelGamestate();
        levelState.setRings(100);
        levelState.setRingExtraLifeFlags(0x02);
        setField(levelManager, "levelGamestate", levelState);
        ObjectManager objectManager = new ObjectManager(List.of(), new NoOpObjectRegistry(), 0, null, null);
        setField(levelManager, "objectManager", objectManager);

        RingManager ringManager = buildRingManagerWithLevelManager(List.of(), levelManager);
        setField(levelManager, "ringManager", ringManager);

        TestPlayableSprite player = new TestPlayableSprite((short) 100, (short) 100);

        ringManager.spawnLostRings(player, 3, 0);

        assertEquals(3, objectManager.getAllocatedSlotCount(),
                "Spilled lost rings should reserve real dynamic slots while active");
        assertEquals(0, levelState.getRings());
        assertEquals(0, levelState.getRingExtraLifeFlags(),
                "Obj37 owner clears Extra_life_flags with Ring_count on spill");
    }

    @Test
    public void testS3kLightningAttractedRingReservesSlotThroughSparkle() throws Exception {
        LevelManager levelManager = GameServices.level();
        ObjectManager objectManager = new ObjectManager(List.of(), new NoOpObjectRegistry(), 0, null, null);
        setField(levelManager, "objectManager", objectManager);

        RingManager ringManager = buildRingManagerWithLevelManager(List.of(), levelManager);
        setField(levelManager, "ringManager", ringManager);
        RingSnapshot base = ringManager.capture();
        int reservedSlot = objectManager.allocateDynamicSlot();
        objectManager.releaseDynamicSlot(reservedSlot);
        ringManager.restore(new RingSnapshot(
                base.collected(),
                base.sparkleTimers(),
                base.placementCursorIndex(),
                base.placementLastCameraX(),
                base.lostRingActiveCount(),
                base.spillAnimCounter(),
                base.spillAnimAccum(),
                base.spillAnimFrame(),
                base.lostRingFrameCounter(),
                base.lostRings(),
                new RingSnapshot.AttractedRingEntry[] {
                        new RingSnapshot.AttractedRingEntry(
                                true, 0, 100, 100, 0, 0, 0, 0,
                                0, reservedSlot, false, -1)
                }));

        TestPlayableSprite player = new TestPlayableSprite((short) 100, (short) 100);
        player.useGameRules(GameRules.SONIC_3K);
        player.giveShield(ShieldType.LIGHTNING);

        ringManager.prepareAttractedRingTouchSnapshot();
        ringManager.collectAttractedRing(player, 0);
        ringManager.update(0, player, 0);

        assertEquals(1, player.getRingCount());
        assertEquals(1, objectManager.getAllocatedSlotCount(),
                "S3K Obj_Attracted_Ring keeps its SST slot for loc_1A920 sparkle after collection");

        ringManager.update(0, player, 1);
        assertEquals(1, objectManager.getAllocatedSlotCount(),
                "Attracted-ring sparkle should keep occupying the dynamic slot before Ani_RingSparkle finishes");

        ringManager.update(0, player, 2);
        assertEquals(1, objectManager.getAllocatedSlotCount(),
                "The second sparkle mapping keeps the attracted-ring slot occupied");

        ringManager.update(0, player, 3);
        assertEquals(1, objectManager.getAllocatedSlotCount(),
                "Animate_Sprite retains each mapping for delay+1 object passes");

        ringManager.update(0, player, 4);
        assertEquals(1, objectManager.getAllocatedSlotCount(),
                "$FC only advances the attracted ring to its delete routine");

        ringManager.update(0, player, 5);
        assertEquals(0, objectManager.getAllocatedSlotCount(),
                "The object pass after $FC releases the attracted-ring slot");
    }

    @Test
    public void testAttractedRingRestoreRereservesObjectSlot() throws Exception {
        LevelManager levelManager = GameServices.level();
        ObjectManager objectManager = new ObjectManager(List.of(), new NoOpObjectRegistry(), 0, null, null);
        setField(levelManager, "objectManager", objectManager);

        RingManager ringManager = buildRingManagerWithLevelManager(List.of(), levelManager);
        setField(levelManager, "ringManager", ringManager);
        RingSnapshot base = ringManager.capture();

        int reservedSlot = objectManager.allocateDynamicSlot();
        objectManager.releaseDynamicSlot(reservedSlot);

        RingSnapshot snapshot = new RingSnapshot(
                base.collected(),
                base.sparkleTimers(),
                base.placementCursorIndex(),
                base.placementLastCameraX(),
                base.lostRingActiveCount(),
                base.spillAnimCounter(),
                base.spillAnimAccum(),
                base.spillAnimFrame(),
                base.lostRingFrameCounter(),
                base.lostRings(),
                new RingSnapshot.AttractedRingEntry[] {
                        new RingSnapshot.AttractedRingEntry(
                                true, 0, 0x200, 0x180, 0, 0, 0, 0,
                                0, reservedSlot, false, -1)
                });

        ringManager.restore(snapshot);

        assertEquals(1, objectManager.getAllocatedSlotCount(),
                "Restoring an active Obj_Attracted_Ring snapshot must also restore its SST slot reservation");
        assertFalse(reservedSlot == objectManager.allocateDynamicSlot(),
                "The restored attracted-ring slot must not be reallocated to the next dynamic object");
    }

    @Test
    public void testAttractedRingRestoreDoesNotFreeRestoredObjectSlot() throws Exception {
        LevelManager levelManager = GameServices.level();
        ObjectManager objectManager = new ObjectManager(List.of(), new NoOpObjectRegistry(), 0, null, null);
        setField(levelManager, "objectManager", objectManager);
        RingManager ringManager = buildRingManagerWithLevelManager(List.of(), levelManager);
        RingSnapshot beforeAttraction = ringManager.capture();
        int slot = objectManager.allocateDynamicSlot();
        objectManager.releaseDynamicSlot(slot);
        ringManager.restore(new RingSnapshot(
                beforeAttraction.collected(), beforeAttraction.sparkleTimers(),
                beforeAttraction.placementCursorIndex(), beforeAttraction.placementLastCameraX(),
                beforeAttraction.lostRingActiveCount(), beforeAttraction.spillAnimCounter(),
                beforeAttraction.spillAnimAccum(), beforeAttraction.spillAnimFrame(),
                beforeAttraction.lostRingFrameCounter(), beforeAttraction.lostRings(),
                new RingSnapshot.AttractedRingEntry[] {
                        new RingSnapshot.AttractedRingEntry(
                                true, 0, 0x200, 0x180, 0, 0, 0, 0, 0, slot, false, -1)
                }));
        // Model the preceding object-manager restore: its saved occupant now owns
        // the same numeric SST that an attracted ring used in the future timeline.
        objectManager.releaseDynamicSlot(slot);
        assertEquals(slot, objectManager.allocateDynamicSlot());
        ringManager.restore(beforeAttraction);
        assertEquals(1, objectManager.getAllocatedSlotCount(),
                "Discarding future ring state must not free the restored object's SST");
        assertFalse(slot == objectManager.allocateDynamicSlot());
        assertEquals(0, ringManager.capture().attractedRings().length);
    }

    @Test
    public void testS3kAttractedRingBecomesBouncingRingWhenLightningShieldIsLost() throws Exception {
        LevelManager levelManager = GameServices.level();
        ObjectManager objectManager = new ObjectManager(List.of(), new NoOpObjectRegistry(), 0, null, null);
        setField(levelManager, "objectManager", objectManager);

        RingManager ringManager = buildRingManagerWithLevelManager(List.of(), levelManager);
        setField(levelManager, "ringManager", ringManager);
        RingSnapshot base = ringManager.capture();
        int reservedSlot = objectManager.allocateDynamicSlot();
        objectManager.releaseDynamicSlot(reservedSlot);
        ringManager.restore(new RingSnapshot(
                base.collected(),
                base.sparkleTimers(),
                base.placementCursorIndex(),
                base.placementLastCameraX(),
                base.lostRingActiveCount(),
                7,
                0x1234,
                2,
                base.lostRingFrameCounter(),
                base.lostRings(),
                new RingSnapshot.AttractedRingEntry[] {
                        new RingSnapshot.AttractedRingEntry(
                                true, 0, 100, 100, 0x1200, 0x3400, 0, 0,
                                0, reservedSlot, false, -1)
                }));

        TestPlayableSprite player = new TestPlayableSprite((short) 120, (short) 100);
        player.useGameRules(GameRules.SONIC_3K);
        ringManager.update(0, player, 10);

        assertEquals(0, ringManager.capture().attractedRings().length,
                "loc_1A88C stops running Obj_Attracted_Ring after the shield is gone");
        List<LostRingObjectInstance> bouncingRings =
                objectManager.activeObjectsOfType(LostRingObjectInstance.class);
        assertEquals(1, bouncingRings.size());
        LostRingObjectInstance bouncingRing = bouncingRings.getFirst();
        assertEquals(reservedSlot, bouncingRing.getSlotIndex(),
                "The ROM changes the existing SST code pointer instead of allocating another slot");
        assertEquals(0x30, bouncingRing.getXVelForTest(),
                "AttractedRing_Move runs before the shield-loss conversion");
        assertEquals((100 << 8) | 0x42, bouncingRing.getXSubpixelForTest(),
                "The conversion must preserve the attracted ring's fixed-point position");
        assertEquals(0xFF, ringManager.getSpillAnimationState().counter());
        assertEquals(0x1234, ringManager.getSpillAnimationState().accum(),
                "The ROM restarts only Ring_spill_anim_counter");
        assertEquals(2, ringManager.getSpillAnimationState().frame());
    }

    @Test
    public void testS3kAttractedRingUsesTouchResponseBoundsForCollection() {
        RingManager ringManager = buildRingManager(List.of());
        RingSnapshot base = ringManager.capture();
        RingSnapshot snapshot = new RingSnapshot(
                base.collected(),
                base.sparkleTimers(),
                base.placementCursorIndex(),
                base.placementLastCameraX(),
                base.lostRingActiveCount(),
                base.spillAnimCounter(),
                base.spillAnimAccum(),
                base.spillAnimFrame(),
                base.lostRingFrameCounter(),
                base.lostRings(),
                new RingSnapshot.AttractedRingEntry[] {
                        new RingSnapshot.AttractedRingEntry(
                                true, 0, 0x0A4F, 0x0C5D, 0, 0, 0, 0,
                                0, -1, false, -1)
                });
        ringManager.restore(snapshot);

        TestPlayableSprite player = new TestPlayableSprite((short) 0x0A4A, (short) 0x0C4B);
        player.useGameRules(GameRules.SONIC_3K);
        player.giveShield(ShieldType.LIGHTNING);
        player.setRolling(true);

        ringManager.prepareAttractedRingTouchSnapshot();
        ringManager.collectAttractedRing(player, 2388);
        ringManager.update(0x0A00, player, 2388);

        assertEquals(0, player.getRingCount(),
                "S3K collision_flags $47 uses TouchResponse bounds; this frame-2388 geometry is near but not overlapping");
        assertTrue(ringManager.capture().attractedRings()[0].active(),
                "The attracted ring should remain active until the ROM touch box overlaps");
    }

    @Test
    public void testS3kAttractedRingCanBeCollectedBySidekick() {
        RingManager ringManager = buildRingManager(List.of());
        RingSnapshot base = ringManager.capture();
        ringManager.restore(new RingSnapshot(
                base.collected(),
                base.sparkleTimers(),
                base.placementCursorIndex(),
                base.placementLastCameraX(),
                base.lostRingActiveCount(),
                base.spillAnimCounter(),
                base.spillAnimAccum(),
                base.spillAnimFrame(),
                base.lostRingFrameCounter(),
                base.lostRings(),
                new RingSnapshot.AttractedRingEntry[] {
                        new RingSnapshot.AttractedRingEntry(
                                true, 0, 0x0200, 0x0200, 0, 0, 0, 0,
                                0, -1, false, -1)
                }));

        TestPlayableSprite main = new TestPlayableSprite((short) 0x0100, (short) 0x0100);
        TestPlayableSprite sidekick = new TestPlayableSprite((short) 0x0200, (short) 0x0200);
        sidekick.setCpuControlled(true);
        GameServices.sprites().addSprite(sidekick);

        ringManager.prepareAttractedRingTouchSnapshot();
        ringManager.collectAttractedRing(main, 0);
        ringManager.collectAttractedRing(sidekick, 0);
        ringManager.update(0, main, 0);

        assertEquals(1, sidekick.getRingCount(),
                "S3K collision-response passes let P2 collect an attracted ring");
        assertTrue(ringManager.capture().attractedRings()[0].collected());
    }

    @Test
    public void testS3kAttractedRingKeepsUnsignedDirectionAfterPositionWordWrap() {
        RingManager ringManager = buildRingManager(List.of());
        RingSnapshot base = ringManager.capture();
        ringManager.restore(new RingSnapshot(
                base.collected(),
                base.sparkleTimers(),
                base.placementCursorIndex(),
                base.placementLastCameraX(),
                base.lostRingActiveCount(),
                base.spillAnimCounter(),
                base.spillAnimAccum(),
                base.spillAnimFrame(),
                base.lostRingFrameCounter(),
                base.lostRings(),
                new RingSnapshot.AttractedRingEntry[] {
                        new RingSnapshot.AttractedRingEntry(
                                true, 0, 0x0200, 0x0001, 0, 0, 0, 0xFE00,
                                0, -1, false, -1)
                }));

        TestPlayableSprite player = new TestPlayableSprite((short) 0x0200, (short) 0x0100);
        player.useGameRules(GameRules.SONIC_3K);
        player.giveShield(ShieldType.LIGHTNING);

        ringManager.update(0, player, 0);
        RingSnapshot.AttractedRingEntry wrapped = ringManager.capture().attractedRings()[0];
        assertEquals(0xFFFF, wrapped.y() & 0xFFFF,
                "MoveSprite2 stores the wrapped high position as a native word");

        ringManager.update(0, player, 1);
        RingSnapshot.AttractedRingEntry continued = ringManager.capture().attractedRings()[0];
        assertEquals(0xFE90, continued.yVel() & 0xFFFF,
                "unsigned bhs treats wrapped $FFFF as beyond player $0100 and keeps accelerating upward");
    }

    @Test
    public void testS3kAttractedRingTargetsPlayerTouchPhaseBeforeLaterObjectCarry() {
        RingManager ringManager = buildRingManager(List.of());
        RingSnapshot base = ringManager.capture();
        ringManager.restore(new RingSnapshot(
                base.collected(),
                base.sparkleTimers(),
                base.placementCursorIndex(),
                base.placementLastCameraX(),
                base.lostRingActiveCount(),
                base.spillAnimCounter(),
                base.spillAnimAccum(),
                base.spillAnimFrame(),
                base.lostRingFrameCounter(),
                base.lostRings(),
                new RingSnapshot.AttractedRingEntry[] {
                        new RingSnapshot.AttractedRingEntry(
                                true, 0, 0x0100, 0x0100, 0, 0, 0, 0,
                                0, -1, false, -1)
                }));

        TestPlayableSprite player = new TestPlayableSprite((short) 0x0080, (short) 0x0100);
        player.useGameRules(GameRules.SONIC_3K);
        player.giveShield(ShieldType.LIGHTNING);

        ringManager.prepareAttractedRingTouchSnapshot();
        ringManager.attractStageRings(player);
        player.setCentreX((short) 0x0180); // Simulate a later-slot platform carry.
        ringManager.update(0, player, 0, false);

        RingSnapshot.AttractedRingEntry moved = ringManager.capture().attractedRings()[0];
        assertEquals(0xFF40, moved.xVel() & 0xFFFF,
                "Obj_Attracted_Ring must target Player 1's player-slot X before later object slots carry him");
        assertEquals(0x00FF, moved.x() & 0xFFFF);
    }

    @Test
    public void testAttractedRingTargetPhaseFollowsNativeSstSlotOrder() throws Exception {
        LevelManager levelManager = GameServices.level();
        ObjectManager objectManager = new ObjectManager(List.of(), new NoOpObjectRegistry(), 0, null, null);
        setField(levelManager, "objectManager", objectManager);
        RingManager ringManager = buildRingManagerWithLevelManager(List.of(), levelManager);
        RingSnapshot base = ringManager.capture();
        ringManager.restore(new RingSnapshot(
                base.collected(),
                base.sparkleTimers(),
                base.placementCursorIndex(),
                base.placementLastCameraX(),
                base.lostRingActiveCount(),
                base.spillAnimCounter(),
                base.spillAnimAccum(),
                base.spillAnimFrame(),
                base.lostRingFrameCounter(),
                base.lostRings(),
                new RingSnapshot.AttractedRingEntry[] {
                        new RingSnapshot.AttractedRingEntry(
                                true, 0, 0x0100, 0x0100, 0, 0, 0, 0,
                                0, 39, false, -1),
                        new RingSnapshot.AttractedRingEntry(
                                true, 1, 0x0100, 0x0120, 0, 0, 0, 0,
                                1, 42, false, -1)
                }));
        assertEquals(2, ringManager.capture().attractedRings().length);

        Field xField = ObjectManager.class.getDeclaredField("playerCentreXAtSlotStart");
        Field yField = ObjectManager.class.getDeclaredField("playerCentreYAtSlotStart");
        Field validField = ObjectManager.class.getDeclaredField("playerCentreAtSlotStartValid");
        xField.setAccessible(true);
        yField.setAccessible(true);
        validField.setAccessible(true);
        int[] xBySlot = (int[]) xField.get(objectManager);
        int[] yBySlot = (int[]) yField.get(objectManager);
        boolean[] validBySlot = (boolean[]) validField.get(objectManager);
        xBySlot[39] = 0x0080;
        yBySlot[39] = 0x0100;
        validBySlot[39] = true;
        xBySlot[42] = 0x0180;
        yBySlot[42] = 0x0120;
        validBySlot[42] = true;

        TestPlayableSprite player = new TestPlayableSprite((short) 0x0180, (short) 0x0120);
        player.useGameRules(GameRules.SONIC_3K);
        player.giveShield(ShieldType.LIGHTNING);
        ringManager.update(0, player, 0, false);

        RingSnapshot.AttractedRingEntry[] moved = ringManager.capture().attractedRings();
        assertEquals(0xFF40, moved[0].xVel() & 0xFFFF,
                "slot 7 must target Player 1 before a later carrier moves him");
        assertEquals(0x0030, moved[1].xVel() & 0xFFFF,
                "slot 10 must target Player 1 after the earlier carrier moves him");
    }

    private RingManager buildRingManager(List<RingSpawn> spawns) {
        return buildRingManagerWithSpinPiece(spawns, new RingFramePiece(0, 0, 1, 1, 0, false, false, 0));
    }

    private RingManager buildRingManagerWithLevelManager(List<RingSpawn> spawns, LevelManager levelManager) {
        return buildRingManagerWithLevelManagerAndSpinPiece(spawns, levelManager,
                new RingFramePiece(0, 0, 1, 1, 0, false, false, 0));
    }

    private RingManager buildRingManagerWithSpinPiece(List<RingSpawn> spawns, RingFramePiece piece) {
        return buildRingManagerWithLevelManagerAndSpinPiece(spawns, null, piece);
    }

    private RingManager buildRingManagerWithLevelManagerAndSpinPiece(List<RingSpawn> spawns,
                                                                     LevelManager levelManager,
                                                                     RingFramePiece piece) {
        Pattern pattern = new Pattern();
        pattern.setPixel(0, 0, (byte) 1);

        RingFrame frame = new RingFrame(List.of(piece));
        List<RingFrame> frames = new ArrayList<>();
        frames.add(frame);
        frames.add(frame);
        frames.add(frame);

        Pattern[] patterns = new Pattern[16];
        for (int i = 0; i < patterns.length; i++) {
            patterns[i] = pattern;
        }

        RingSpriteSheet spriteSheet = new RingSpriteSheet(patterns, frames, 1, 1, 1, 2);
        RingManager ringManager = new RingManager(
                spawns,
                spriteSheet,
                levelManager,
                null,
                GameServices.audio());
        ringManager.ensurePatternsCached(GraphicsManager.getInstance(), 0);
        return ringManager;
    }

    private void setField(Object target, String fieldName, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }

    private GameRules customRingCollisionRules(int ringCollisionHalfSize) {
        GameRules source = GameRules.SONIC_3K;
        RingRules ringRules = source.ring();
        RingRules customRingRules = new RingRules(
                ringRules.ringFloorCheckMask(),
                ringRules.ringFloorCheckCounterPhase(),
                ringRules.ringFloorProbeRequiresRenderFlag(),
                ringRules.lostRingBoundaryChecksOnlyOnProbeCadence(),
                ringRules.lostRingRenderYMargin(),
                ringCollisionHalfSize,
                ringCollisionHalfSize,
                ringRules.stageRingsUseObjectTouchCollection(),
                ringRules.stageRingSweepUsesRawCameraWindow(),
                ringRules.checkpointRestoresSavedRings());
        return new GameRules(
                source.playerMovement(),
                source.playerCapability(),
                source.collision(),
                source.playerAnimation(),
                source.camera(),
                customRingRules,
                source.objectInteraction(),
                source.sidekickCpu(),
                source.powerUp(),
                source.drowningBubble());
    }

    private GameRules gameRulesWithLightningShieldCapability(boolean enabled) {
        GameRules base = GameRules.SONIC_3K;
        PlayerCapabilityRules capability = base.playerCapability();
        PlayerCapabilityRules playerCapability = new PlayerCapabilityRules(
                capability.spindashEnabled(),
                capability.spindashSpeedTable(),
                capability.elementalShieldsEnabled(),
                capability.instaShieldEnabled(),
                capability.tailsFlightEnabled(),
                capability.jumpRepressClearsRollJumpBeforeAbility(),
                enabled,
                capability.superSpindashSpeedTable(), capability.glideAttacksEnabled(),
                capability.timedChargeMoves(), capability.rollEntryRaisesForwardSpeedToMinimum());
        return new GameRules(
                base.playerMovement(),
                playerCapability,
                base.collision(),
                base.playerAnimation(),
                base.camera(),
                base.ring(),
                base.objectInteraction(),
                base.sidekickCpu(),
                base.powerUp(),
                base.drowningBubble());
    }

    private static final class NoOpObjectRegistry implements ObjectRegistry {
        @Override
        public ObjectInstance create(ObjectSpawn spawn) {
            return null;
        }

        @Override
        public void reportCoverage(List<ObjectSpawn> spawns) {
        }

        @Override
        public String getPrimaryName(int objectId) {
            return "noop";
        }
    }

    private static class TestPlayableSprite extends AbstractPlayableSprite {
        private TestPlayableSprite(short x, short y) {
            super("TEST", x, y);
            setWidth(16);
            setHeight(32);
            setCentreX(x);
            setCentreY(y);
        }

        private void useGameRules(GameRules featureSet) {
            super.setGameRulesForTest(featureSet);
        }

        @Override
        protected void defineSpeeds() {
            runAccel = 0;
            runDecel = 0;
            friction = 0;
            max = 0;
            jump = 0;
            angle = 0;
            slopeRunning = 0;
            slopeRollingDown = 0;
            slopeRollingUp = 0;
            rollDecel = 0;
            minStartRollSpeed = 0;
            minRollSpeed = 0;
            maxRoll = 0;
            rollHeight = 0;
            runHeight = 0;
        }

        @Override
        protected void createSensorLines() {
            groundSensors = new Sensor[0];
            ceilingSensors = new Sensor[0];
            pushSensors = new Sensor[0];
        }

        @Override
        public void draw() {

        }
    }

    private static final class TypedOnlyRulesSprite extends TestPlayableSprite {
        private final GameRules gameRules;

        private TypedOnlyRulesSprite(short x, short y, GameRules gameRules) {
            super(x, y);
            this.gameRules = gameRules;
        }

        @Override
        public GameRules getGameRules() {
            return gameRules;
        }
    }
}
