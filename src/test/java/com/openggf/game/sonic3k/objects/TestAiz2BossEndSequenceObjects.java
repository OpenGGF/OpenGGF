package com.openggf.game.sonic3k.objects;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.tests.TestEnvironment;

import com.openggf.camera.Camera;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameStateManager;
import com.openggf.game.rewind.identity.PlayerRefId;
import com.openggf.game.rewind.identity.RewindIdentityTable;
import com.openggf.game.rewind.schema.CompactFieldCapturer;
import com.openggf.game.rewind.schema.RewindCaptureContext;
import com.openggf.game.rewind.schema.RewindObjectStateBlob;
import com.openggf.game.save.SaveReason;
import com.openggf.game.session.SessionManager;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.Sonic3kLoadBootstrap;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.events.Sonic3kAIZEvents;
import com.openggf.game.sonic3k.runtime.AizZoneRuntimeState;
import com.openggf.game.sonic3k.objects.bosses.HczEndBossEggCapsuleInstance;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.EggPrisonAnimalInstance;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ResultsHardwareTimingFixture;
import com.openggf.level.objects.SolidContact;
import com.openggf.level.SeamlessLevelTransitionRequest;
import com.openggf.game.solid.ObjectSolidExecutionContext;
import com.openggf.game.solid.PlayerStandingState;
import com.openggf.game.solid.SolidCheckpointBatch;
import com.openggf.game.solid.SolidExecutionRegistry;
import com.openggf.level.objects.SolidObjectParams;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.ObjectControlState;
import com.openggf.sprites.playable.SidekickCpuController;
import com.openggf.tests.TestablePlayableSprite;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

@RequiresRom(SonicGame.SONIC_3K)
class TestAiz2BossEndSequenceObjects {
    @BeforeEach
    void setUp() {
        GameModuleRegistry.setCurrent(new Sonic3kGameModule());
    }

    @AfterEach
    void tearDown() {
        Aiz2BossEndSequenceState.reset();
        SessionManager.clear();
    }

    @Test
    void route8FloatingCapsulesShareNeutralBaseWithoutGroundCapsules() throws Exception {
        Class<?> floatingBase = Class.forName(
                "com.openggf.game.sonic3k.objects.AbstractS3kFloatingEndEggCapsuleInstance");

        assertEquals(floatingBase, Aiz2EndEggCapsuleInstance.class.getSuperclass());
        assertEquals(floatingBase, Mgz2EndEggCapsuleInstance.class.getSuperclass());
        assertFalse(floatingBase.isAssignableFrom(CnzEggCapsuleInstance.class));
        assertFalse(floatingBase.isAssignableFrom(HczEndBossEggCapsuleInstance.class));
    }

    @Test
    void floatingCapsuleBaseUsesPlainAnimalsWhileAizOptsIntoHighPriorityAnimals() {
        ObjectSpawn spawn = new ObjectSpawn(0x1000, 0x0200, 0x28, 0, 0, false, 0);
        NeutralFloatingCapsuleForTest neutral = new NeutralFloatingCapsuleForTest();
        AizFloatingCapsuleForTest aiz = new AizFloatingCapsuleForTest();

        AbstractObjectInstance neutralAnimal = neutral.createAnimal(spawn);
        AbstractObjectInstance aizAnimal = aiz.createAnimal(spawn);

        assertTrue(neutralAnimal instanceof EggPrisonAnimalInstance);
        assertFalse(neutralAnimal.isHighPriority(),
                "The shared floating capsule base should not encode AIZ waterfall foreground priority");
        assertTrue(aizAnimal instanceof EggPrisonAnimalInstance);
        assertTrue(aizAnimal.isHighPriority(),
                "AIZ keeps its local high-priority animal behavior for foreground waterfall tiles");
    }

    @Test
    void cutsceneButtonRetainsConsumedUpHistoryAndUnlocksNextPlayerDispatch() throws Exception {
        S3kCutsceneButtonObjectInstance button =
                new S3kCutsceneButtonObjectInstance(new ObjectSpawn(0x4B18, 0x0189, 0x83, 0, 0, false, 0));
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        var services = new TestObjectServices().withCamera(camera);
        var manager = new com.openggf.level.objects.ObjectManager(List.of(),
                new Sonic3kObjectRegistry(), 0, null, null,
                com.openggf.game.GameServices.graphics(), camera, services);
        services.withDirectObjectManager(manager);
        manager.addDynamicObjectAtSlot(button, 7);

        TestablePlayableSprite sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        sonic.setControlLocked(true);
        sonic.setForcedInputMask(AbstractPlayableSprite.INPUT_UP);
        sonic.setLogicalInputState(true, false, false, false, false);
        sonic.recordFollowerHistoryForTick();
        short consumedInput = sonic.getInputHistory(0);

        CutsceneKnucklesAiz2Instance knuckles = CutsceneKnucklesAiz2Instance.createDefault();
        manager.addDynamicObjectAtSlot(knuckles, 6);
        knuckles.update(0, sonic); // arm _unkFAA4 through its native initializer
        setField(knuckles, "currentX", 0x4B10);
        setField(knuckles, "currentY", 0x0188);
        // Check_InMyRange has no animation/phase requirement.

        button.update(0, sonic);

        assertTrue(Aiz2BossEndSequenceState.isButtonPressed());
        assertFalse(sonic.isControlLocked(),
                "loc_65C56 clears Ctrl_1_locked in the button's own SST slot");
        assertEquals(0, sonic.getForcedInputMask(),
                "Player_1 already ran in slot 0; the next dispatch consumes unlocked raw input");
        assertEquals(consumedInput, sonic.getInputHistory(0),
                "the late unlock must retain Sonic_RecordPos's already-consumed UP history");
    }

    @Test
    void aizResultsUseAllocateObjectBelowTheCapsuleOwner() {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.setX((short) 0x4880);
        TestObjectServices services = new TestObjectServices().withCamera(camera)
                .withGameState(new GameStateManager());
        var manager = new com.openggf.level.objects.ObjectManager(List.of(),
                new Sonic3kObjectRegistry(), 0, null, null,
                com.openggf.game.GameServices.graphics(), camera, services);
        services.withDirectObjectManager(manager);
        Aiz2EndEggCapsuleInstance capsule = new Aiz2EndEggCapsuleInstance(0x49E9, 0x0163) {
            @Override public void update(int vIntRunCount, com.openggf.game.PlayableEntity player) {
                spawnResultsScreen();
            }
        };
        manager.addDynamicObjectAtSlot(capsule, 30);

        manager.update(camera.getX(), null, List.of(), 1);

        var results = manager.getActiveObjects().stream()
                .filter(S3kResultsScreenObjectInstance.class::isInstance)
                .map(S3kResultsScreenObjectInstance.class::cast).findFirst().orElseThrow();
        assertTrue(results.getSlotIndex() < 30,
                "sub_86984 uses AllocateObject, which may reuse a lower free slot");
    }

    @Test
    void countdownOnlyBridgeKeepsItsNativeRiderLatchAfterAJump() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.setX((short) 0x4A00);
        TestObjectServices services = new TestObjectServices().withCamera(camera)
                .withSolidExecutionRegistry(new com.openggf.game.solid.DefaultSolidExecutionRegistry());
        var manager = new com.openggf.level.objects.ObjectManager(List.of(),
                new Sonic3kObjectRegistry(), 0, null, null,
                com.openggf.game.GameServices.graphics(), camera, services);
        services.withDirectObjectManager(manager);
        AizDrawBridgeObjectInstance bridge = new AizDrawBridgeObjectInstance(
                new ObjectSpawn(0x4B48, 0x0218, 0x32, 0, 2, false, 0));
        setField(bridge, "settled", 1);
        setField(bridge, "dropStarted", 1);
        setField(bridge, "currentX", 0x4AE0);
        setField(bridge, "currentY", 0x0218);
        manager.addDynamicObjectAtSlot(bridge, 6);
        TestablePlayableSprite rider = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        rider.setCentreX((short) 0x4AD9);
        rider.setCentreY((short) (0x0218 - 8 - rider.getYRadius()));
        rider.setOnObject(true);
        manager.forceRidingObjectForBootstrap(rider, bridge);
        manager.update(camera.getX(), rider, List.of(), 1);
        assertFalse(bridge.isDestroyed(), "normal contact must stay inside the bridge's range window");
        assertTrue(manager.isRidingObject(rider, bridge));
        setField(bridge, "collapseStarted", 1);
        setField(bridge, "collapseTimer", 14);
        rider.setAir(true);
        rider.setOnObject(false);
        rider.setAnimationId(Sonic3kAnimationIds.ROLL);

        manager.update(camera.getX(), rider, List.of(), 2);
        assertTrue(manager.isRidingObject(rider, bridge),
                "loc_2B452 only counts down; it does not call the solid helper's airborne-unseat path");
        assertFalse(rider.isOnObject(), "the countdown does not rewrite the player's jump status");
        assertTrue(rider.getAir());
        for (int entry = 0; entry < 14; entry++) bridge.update(entry + 2, rider);
        assertEquals(Sonic3kAnimationIds.HURT_FALL.id(), rider.getAnimationId(),
                "loc_2B45E consumes the retained native standing latch even after the player jumped");
    }

    @Test
    void nativeDrawBridgeRetainsABit7ControlledRiderWithoutRepositioning() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.setX((short) 0x4880);
        TestObjectServices services = new TestObjectServices().withCamera(camera);
        var manager = new com.openggf.level.objects.ObjectManager(List.of(),
                new Sonic3kObjectRegistry(), 0, null, null,
                com.openggf.game.GameServices.graphics(), camera, services);
        services.withDirectObjectManager(manager);
        AizDrawBridgeObjectInstance bridge = new AizDrawBridgeObjectInstance(
                new ObjectSpawn(0x4B48, 0x0218, 0x32, 0, 2, false, 0));
        bridge.setServices(services);
        setField(bridge, "dropStarted", 1);
        setField(bridge, "settled", 1);
        setField(bridge, "currentX", 0x4AE0);
        setField(bridge, "currentY", 0x0218);
        manager.addDynamicObjectAtSlot(bridge, 6);
        TestablePlayableSprite rider = new TestablePlayableSprite("tails", (short) 0, (short) 0);
        rider.setCentreX((short) 0x4AA8);
        rider.setCentreY((short) 0x0201);
        rider.setAir(false);
        manager.forceRidingObjectForBootstrap(rider, bridge);
        ObjectControlState.nativeBit7FullControl().applyTo(rider);

        manager.processImmediateInlineSolidCheckpoint(bridge, rider, List.of());

        assertTrue(manager.isRidingObject(rider, bridge),
                "SolidObjectFull2 keeps the standing owner when MvSonicOnPtfm rejects signed control");
        assertTrue(rider.isOnObject());
        assertFalse(rider.getAir());
        assertEquals(0x4AA8, rider.getCentreX() & 0xFFFF);
        assertEquals(0x0201, rider.getCentreY() & 0xFFFF);
    }

    @Test
    void drawBridgeDropsPlayersIntoHurtFallAfterButtonPress() {
        AizDrawBridgeObjectInstance bridge =
                new AizDrawBridgeObjectInstance(new ObjectSpawn(0x4B48, 0x0218, 0x32, 0, 2, false, 0));
        bridge.setServices(new TestObjectServices().withGameState(new GameStateManager()));

        TestablePlayableSprite player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        player.setCentreX((short) 0x4B48);
        player.setCentreY((short) 0x0210);
        player.setOnObject(true);
        bridge.onSolidContact(player, new SolidContact(true, false, false, true, false), 0);

        Aiz2BossEndSequenceState.triggerBridgeDrop();
        for (int i = 0; i < 40; i++) {
            bridge.update(i, player);
        }
        assertTrue(bridge.isSolidFor(player));

        Aiz2BossEndSequenceState.pressButton();
        for (int i = 0; i < 14; i++) {
            bridge.update(40 + i, player);
        }

        assertTrue(bridge.isSolidFor(player),
                "The parent retains its existing rider latch through the $0E collapse countdown");
        assertFalse(player.getAir(),
                "Players stay ride-supported until loc_2B45E ejects them and deletes the parent object");

        bridge.update(54, player);

        assertTrue(bridge.isSolidFor(player),
                "The earlier button slot starts collapse before the bridge slot consumes its first countdown entry");

        bridge.update(55, player);

        assertFalse(bridge.isSolidFor(player));
        assertTrue(player.getAir());
        assertEquals(Sonic3kAnimationIds.HURT_FALL.id(), player.getAnimationId());
        assertEquals(Sonic3kAnimationIds.HURT_FALL.id(), player.getForcedAnimationId());
    }

    @Test
    void drawBridgeRecreatesItsDisplayGroupsAndReusesBothSlotsForFallingLogs() {
        var camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.setX((short) 0x4A38);
        var services = new TestObjectServices().withCamera(camera);
        var manager = new com.openggf.level.objects.ObjectManager(List.of(), new Sonic3kObjectRegistry(),
                0, null, null, com.openggf.game.GameServices.graphics(), camera, services);
        services.withDirectObjectManager(manager);
        var bridge = AizDrawBridgeObjectInstance.createCutsceneOverride();
        manager.addDynamicObjectAtSlot(bridge, 6);
        bridge.update(0, null);

        var displays = manager.getActiveObjects().stream()
                .filter(o -> o.getClass().getSimpleName().equals("DisplayGroup"))
                .map(AbstractObjectInstance.class::cast)
                .toList();
        assertEquals(List.of(7, 8), displays.stream().map(AbstractObjectInstance::getSlotIndex).toList());
        assertEquals(List.of(0x4AF8, 0x4AB8), displays.stream().map(AbstractObjectInstance::getX).toList());
        assertEquals(List.of(0x0218, 0x0218), displays.stream().map(AbstractObjectInstance::getY).toList());
        var rewind = manager.rewindSnapshottable();
        var snapshot = rewind.capture();

        manager.removeDynamicObject(bridge);
        for (int slot : List.of(7, 8)) {
            assertNull(com.openggf.level.objects.NativeSstSlotAccess.currentOwner(manager, slot));
        }
        rewind.restore(snapshot);
        var restored = (AizDrawBridgeObjectInstance)
                com.openggf.level.objects.NativeSstSlotAccess.currentOwner(manager, 6);
        assertNotSame(bridge, restored);
        for (int slot : List.of(7, 8)) {
            var display = com.openggf.level.objects.NativeSstSlotAccess.currentOwner(manager, slot);
            assertEquals("DisplayGroup", display.getClass().getSimpleName());
        }

        Aiz2BossEndSequenceState.pressButton();
        restored.update(1, null);
        for (int slot : List.of(7, 8)) {
            var log = com.openggf.level.objects.NativeSstSlotAccess.currentOwner(manager, slot);
            assertEquals("FallingBridgeSegment", log.getClass().getSimpleName());
        }
    }

    @Test
    void drawBridgeFlatSupportStartsOnRoutineEntryAfterSettledAngleIsReached() {
        AizDrawBridgeObjectInstance bridge =
                new AizDrawBridgeObjectInstance(new ObjectSpawn(0x4B48, 0x0218, 0x32, 0, 2, false, 0));
        bridge.setServices(new TestObjectServices().withGameState(new GameStateManager()));
        TestablePlayableSprite player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);

        Aiz2BossEndSequenceState.triggerBridgeDrop();
        for (int i = 0; i < 32; i++) {
            bridge.update(i, player);
        }

        assertFalse(bridge.isSolidFor(player),
                "ROM Obj_AIZDrawBridge reaches $38=$80 after the loc_2B2B0 settled check; "
                        + "flat/full bridge support starts on the next routine entry");

        bridge.update(32, player);

        assertTrue(bridge.isSolidFor(player));
    }

    @Test
    void drawBridgeUsesSolidObjectFull2ProfileForLandingWidthPixels() {
        AizDrawBridgeObjectInstance bridge =
                new AizDrawBridgeObjectInstance(new ObjectSpawn(0x4B48, 0x0218, 0x32, 0, 2, false, 0));

        SolidObjectParams params = bridge.getSolidParams();
        assertFalse(bridge.isTopSolidOnly(),
                "ROM Obj_AIZDrawBridge calls SolidObjectFull2, so new landings narrow d1=$6B "
                        + "back to width_pixels=$60 instead of using a top-only full-width landing");
        assertTrue(bridge.bypassesOffscreenSolidGate());
        assertTrue(bridge.suppressesObjectEdgeBalance(),
                "ROM bridge status bit 7 skips Sonic_Move's object-edge balance branch");
        assertEquals(0x6B, params.halfWidth());
        assertEquals(8, params.airHalfHeight());
        assertEquals(8, params.groundHalfHeight());
    }

    @Test
    void drawBridgeUsesSavedPivotForTheUnconditionalRomRangeTail() {
        AizDrawBridgeObjectInstance bridge =
                new AizDrawBridgeObjectInstance(new ObjectSpawn(0x4B48, 0x0218, 0x32, 0, 2, true, 0));

        assertFalse(bridge.isPersistent(),
                "Obj_AIZDrawBridge normal/wait routines reach the Camera_X_pos_coarse_back tail");
        assertTrue(bridge.checksOutOfRangeAfterRoutine(),
                "the wait routine consumes _unkFAA9 before choosing the range tail or loc_2B452");
        assertTrue(bridge.usesCustomOutOfRangeCheck(),
                "sonic3k.asm:59649-59676 uses saved pivot $30 and the fixed native $280 threshold");
        assertFalse(bridge.isCustomOutOfRange(0x4900),
                "pivot bucket $4B00 minus coarse-back $4880 is exactly the in-range $280 boundary");
        assertTrue(bridge.isCustomOutOfRange(0x4D80),
                "after the camera passes the saved pivot, the unsigned coarse distance wraps out of range");
    }

    @Test
    void settledCutsceneBridgeSurvivesUntilItsTimedCollapse() {
        AizDrawBridgeObjectInstance bridge = AizDrawBridgeObjectInstance.createCutsceneOverride();

        assertTrue(bridge.isPersistent(),
                "the folded settled layout owner must not range-delete before Sonic reaches it");
    }

    @Test
    void aizBossArenaBridgesRemainOccludedByPriorityTerrain() {
        AizDrawBridgeObjectInstance drawBridge =
                new AizDrawBridgeObjectInstance(new ObjectSpawn(0x4B48, 0x0218, 0x32, 0, 1, false, 0));
        AizCollapsingLogBridgeObjectInstance fireBridge =
                new AizCollapsingLogBridgeObjectInstance(new ObjectSpawn(0x48E0, 0x0218, 0x2C, 0x88, 0, false, 0));

        assertFalse(drawBridge.isHighPriority(),
                "The draw bridge must not bypass all priority terrain");
        assertFalse(fireBridge.isHighPriority(),
                "The fire bridge must not bypass all priority terrain");
    }

    @Test
    void aizBossArenaBridgesMaskOnlyTerrainPalettes() {
        AizDrawBridgeObjectInstance drawBridge = AizDrawBridgeObjectInstance.createCutsceneOverride();
        AizCollapsingLogBridgeObjectInstance fireBridge =
                new AizCollapsingLogBridgeObjectInstance(new ObjectSpawn(0x48E0, 0x0218, 0x2C, 0x88, 0, false, 0));
        AizCollapsingLogBridgeObjectInstance normalBridge =
                new AizCollapsingLogBridgeObjectInstance(new ObjectSpawn(0x2000, 0x0218, 0x2C, 0x08, 0, false, 0));

        assertEquals(0b0111, drawBridge.getTileOcclusionPaletteMask());
        assertEquals(0b0111, fireBridge.getTileOcclusionPaletteMask());
        assertEquals(0b1111, normalBridge.getTileOcclusionPaletteMask());
        assertEquals(0, drawBridge.getTileOcclusionPaletteMask() & (1 << 3),
                "Palette-line 3 waterfall pixels must remain behind the bridge");
        assertTrue((drawBridge.getTileOcclusionPaletteMask() & (1 << 2)) != 0,
                "Palette-line 2 terrain pixels must remain in front of the bridge");
    }

    @Test
    void drawBridgeCollapseCountdownSuppressesTheNormalRangeTailUntilTimedDeletion() {
        AizDrawBridgeObjectInstance bridge = AizDrawBridgeObjectInstance.createCutsceneOverride();
        bridge.setServices(new TestObjectServices().withGameState(new GameStateManager()));

        // The button owns the lower AIZ2 layout slot, so it has published
        // _unkFAA9 by the time this bridge entry runs in the same scan.
        Aiz2BossEndSequenceState.pressButton();
        bridge.update(0, null);

        assertTrue(bridge.isPersistent(),
                "loc_2B452 counts $34 down without branching through AIZDrawBridge_Solid's range tail");
    }

    @Test
    void earlierButtonOwnerPreservesTheInitializedCollapseCountThroughBridgeEntry() {
        AizDrawBridgeObjectInstance bridge = AizDrawBridgeObjectInstance.createCutsceneOverride();
        bridge.setServices(new TestObjectServices().withGameState(new GameStateManager()));

        TestablePlayableSprite player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        player.setOnObject(true);
        bridge.onSolidContact(player, new SolidContact(true, false, false, true, false), 0);

        Aiz2BossEndSequenceState.pressButton();
        bridge.update(0, player);
        for (int i = 0; i < 14; i++) {
            bridge.update(i + 1, player);
        }

        assertTrue(bridge.isSolidFor(player),
                "loc_2B2E8 returns with $34=$E before loc_2B452 begins decrementing");
        assertFalse(player.getAir());

        bridge.update(15, player);

        assertFalse(bridge.isSolidFor(player));
        assertTrue(player.getAir());
    }

    @Test
    void eggCapsuleReleasesControllerAfterResultsFinish() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();
        camera.setX((short) 0x4880);
        camera.setY((short) 0x0100);

        GameStateManager gameState = new GameStateManager();
        TestObjectServices services = new TestObjectServices()
                .withCamera(camera)
                .withGameState(gameState);

        Aiz2EndEggCapsuleInstance capsule = Aiz2EndEggCapsuleInstance.createForCamera(
                camera.getX() & 0xFFFF, camera.getY() & 0xFFFF);
        capsule.setServices(services);

        assertFalse(Aiz2BossEndSequenceState.isEggCapsuleReleased());
        setField(capsule, "currentY", 0x0140);
        setField(capsule, "opened", 1);
        setField(capsule, "resultsStarted", 1);
        gameState.setEndOfLevelFlag(true);
        capsule.update(0, null);

        assertTrue(Aiz2BossEndSequenceState.isEggCapsuleReleased());
    }

    @Test
    void aizCapsuleButtonTriggerDefersParentOpenUntilNextRoutineEntry() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();
        camera.setX((short) 0x48E0);
        camera.setY((short) 0x0122);

        GameStateManager gameState = new GameStateManager();
        TestablePlayableSprite sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        sonic.setCentreX((short) 0x49EB);
        sonic.setCentreY((short) 0x0186);
        sonic.setYSpeed((short) -1);
        sonic.setAir(true);
        sonic.setAnimationId(Sonic3kAnimationIds.ROLL);

        Aiz2EndEggCapsuleInstance capsule = new Aiz2EndEggCapsuleInstance(0x49EA, 0x0162);
        capsule.setServices(new TestObjectServices()
                .withCamera(camera)
                .withGameState(gameState));

        capsule.update(0, sonic);

        assertTrue(getBooleanField(capsule, "buttonTriggered"),
                "ROM loc_86770 sets the parent trigger bit from the button child first");
        assertFalse(getBooleanField(capsule, "opened"),
                "Obj_EggCapsule does not run sub_865DE until the parent object's next routine entry "
                        + "(sonic3k.asm:181739-181767,181556-181570)");

        capsule.update(1, sonic);

        assertTrue(getBooleanField(capsule, "opened"),
                "The parent sees the child-set bit on the next routine entry and runs sub_865DE "
                        + "(sonic3k.asm:181556-181570)");
    }

    @Test
    void floatingCapsuleTraceDetailsExposeParentRoutineAnalogs() throws Exception {
        Aiz2EndEggCapsuleInstance capsule = new Aiz2EndEggCapsuleInstance(0x49EA, 0x0162);
        setField(capsule, "buttonTriggered", 1);
        setField(capsule, "opened", 1);
        setField(capsule, "postOpenTimer", 0x20);
        setField(capsule, "mappingFrame", 1);
        setField(capsule, "buttonRecess", 8);
        setField(capsule, "buttonTriggerSource", 2);
        setField(capsule, "buttonTriggerVIntRunCount", 0x1234);
        setField(capsule, "openFrame", 0x1235);

        assertEquals("cap=open/0020 t=1 o=1 r=0 mf=01 btn=08 src=p2 tf=1234 of=1235",
                capsule.traceDebugDetails(),
                "Trace context should expose the Obj_EggCapsule routine-8/$0A/$0C progression "
                        + "and $2E countdown without mutating replay state");

        setField(capsule, "resultsStarted", 1);

        assertEquals("cap=results/0020 t=1 o=1 r=1 mf=01 btn=08 src=p2 tf=1234 of=1235",
                capsule.traceDebugDetails());
    }

    @Test
    void floatingCapsuleRoute8MovesRealCoordinatesWithRomLongwordAndSwing() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();
        camera.setX((short) 0x4800);
        camera.setY((short) 0x0100);

        Aiz2EndEggCapsuleInstance capsule = Aiz2EndEggCapsuleInstance.createForCamera(
                camera.getX() & 0xFFFF, camera.getY() & 0xFFFF);
        capsule.setServices(new TestObjectServices()
                .withCamera(camera)
                .withGameState(new GameStateManager()));
        setField(capsule, "xDirection", 0);

        capsule.update(0, null);

        assertEquals(0x00C0, capsule.getY(),
                "A child-spawned route-8 Obj_EggCapsule first runs loc_8657A setup; "
                        + "loc_8662A motion starts on a later routine entry "
                        + "(sonic3k.asm:181496-181545,181588-181647)");

        for (int i = 1; i <= 4; i++) {
            capsule.update(i, null);
        }

        assertEquals(0x00C3, capsule.getY(),
                "Obj_EggCapsule route 8 mutates real y_pos: add.l #$4000,y_pos, "
                        + "Swing_UpAndDown, then MoveSprite2 (sonic3k.asm:181626-181647)");
        assertEquals(0x6000, getIntField(capsule, "ySubpixel"));
        assertEquals(0x80, getIntField(capsule, "yVelocity"));
        assertEquals(0x00E7, capsule.getPieceY(1),
                "The button child follows refreshed parent y_pos, not a render-only bob");
    }

    @Test
    void floatingCapsuleRoute8SetupRefreshesFromLiveCameraOnFirstRoutineEntry() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();
        camera.setX((short) 0x4800);
        camera.setY((short) 0x0100);

        Aiz2EndEggCapsuleInstance capsule = Aiz2EndEggCapsuleInstance.createForCamera(
                camera.getX() & 0xFFFF, camera.getY() & 0xFFFF);
        capsule.setServices(new TestObjectServices()
                .withCamera(camera)
                .withGameState(new GameStateManager()));

        camera.setX((short) 0x48E0);
        camera.setY((short) 0x0122);
        setField(capsule, "currentX", 0x4A08);
        setField(capsule, "currentY", 0x011A);
        setField(capsule, "xDirection", -1);
        setField(capsule, "yVelocity", 0x20);
        setField(capsule, "ySubpixel", 0x8000);
        setField(capsule, "swingDescending", 1);

        capsule.update(0, null);

        assertEquals(0x4980, capsule.getX(),
                "Route-8 init loc_86592 writes x_pos from the live camera before later movement "
                        + "(sonic3k.asm:181522-181545)");
        assertEquals(0x00E2, capsule.getY(),
                "Route-8 init loc_86592 writes y_pos=Camera_Y_pos-$40 on its own routine entry");
        assertEquals(1, getIntField(capsule, "xDirection"),
                "loc_86592 initializes parent $3A to +1 before loc_8662A starts patrolling");
        assertEquals(0xC0, getIntField(capsule, "yVelocity"),
                "Swing_Setup1 initializes y_vel=$00C0 for the route-8 capsule");
        assertEquals(0, getIntField(capsule, "ySubpixel"));
        assertFalse(getBooleanField(capsule, "swingDescending"));
    }

    @Test
    void floatingCapsuleRoute8XPatrolUsesRomCompareBeforeAdd() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();
        camera.setX((short) 0x4800);
        camera.setY((short) 0x0100);

        Aiz2EndEggCapsuleInstance capsule = new Aiz2EndEggCapsuleInstance(0x4910, 0x00C0);
        capsule.setServices(new TestObjectServices()
                .withCamera(camera)
                .withGameState(new GameStateManager()));
        setField(capsule, "xDirection", 1);

        capsule.update(0, null);

        assertEquals(0x4911, capsule.getX(),
                "ROM loc_8662A compares against Camera_X_pos+$110 before adding $3A; equality "
                        + "does not reverse or clamp the capsule this frame (sonic3k.asm:181604-181625)");
        assertEquals(1, getIntField(capsule, "xDirection"));
        assertEquals(0x4910, capsule.getPieceX(0),
                "The parent SolidObjectFull call uses the x_pos saved before routine movement");
        assertEquals(0x4911, capsule.getPieceX(1),
                "The separate button child refreshes from the moved parent x_pos");

        capsule.update(1, null);

        assertEquals(0x4910, capsule.getX());
        assertEquals(-1, getIntField(capsule, "xDirection"));
        assertEquals(0x4911, capsule.getPieceX(0));
        assertEquals(0x4910, capsule.getPieceX(1));

        setField(capsule, "currentX", 0x4830);
        setField(capsule, "xDirection", -1);

        capsule.update(2, null);

        assertEquals(0x4831, capsule.getX(),
                "The negative-$3A branch reverses only once x_pos reaches Camera_X_pos+$30");
        assertEquals(1, getIntField(capsule, "xDirection"));
    }

    @Test
    void mgzFloatingCapsuleUsesRaisedRoute8HoverTarget() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();
        camera.setX((short) 0x3C80);
        camera.setY((short) 0x0100);

        Mgz2EndEggCapsuleInstance capsule = new Mgz2EndEggCapsuleInstance(0x3D20, 0x0130);
        capsule.setServices(new TestObjectServices()
                .withCamera(camera)
                .withGameState(new GameStateManager()));
        setField(capsule, "xDirection", 0);

        capsule.update(0, null);

        assertEquals(0x7000, getIntField(capsule, "ySubpixel"),
                "MGZ loc_8664E subtracts $20 from the shared camera+$40 target before its $4000 Y step");
    }

    @Test
    void floatingCapsulePostOpenRoutineStillSwingsAndMovesBeforeResults() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();

        GameStateManager gameState = new GameStateManager();
        TestablePlayableSprite sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        TimingFloatingCapsuleForTest capsule = new TimingFloatingCapsuleForTest();
        capsule.setServices(new TestObjectServices()
                .withCamera(camera)
                .withGameState(gameState));
        setField(capsule, "opened", 1);
        setField(capsule, "postOpenTimer", 0x40);
        setField(capsule, "currentY", 0x0100);

        capsule.update(0, sonic);

        assertEquals(0x3F, getIntField(capsule, "postOpenTimer"));
        assertEquals(0x0100, capsule.getY());
        assertEquals(0xB000, getIntField(capsule, "ySubpixel"),
                "AIZ routine $0A runs sub_868F8, then Swing_UpAndDown and MoveSprite2 "
                        + "while waiting for results (sonic3k.asm:181656-181667)");
        assertEquals(0xB0, getIntField(capsule, "yVelocity"));
        assertEquals(0, capsule.getX(),
                "the shared AIZ/MGZ route must not inherit LBZ's post-open leftward writer");
    }

    @Test
    void aizCapsuleButtonRangeUsesRawChildPositionBeforeSwing() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();
        camera.setX((short) 0x48E0);
        camera.setY((short) 0x0114);

        TestablePlayableSprite tails = new TestablePlayableSprite("tails", (short) 0, (short) 0);
        tails.setCentreX((short) 0x4A13);
        tails.setCentreY((short) 0x01B2);
        tails.setYSpeed((short) -1);
        tails.setAir(true);

        Aiz2EndEggCapsuleInstance capsule = new Aiz2EndEggCapsuleInstance(0x4A1B, 0x0154);
        capsule.setServices(new TestObjectServices()
                .withCamera(camera)
                .withGameState(new GameStateManager()));
        setField(capsule, "xDirection", 0);

        capsule.update(0, tails);

        assertFalse(getBooleanField(capsule, "buttonTriggered"),
                "ROM loc_86770 checks the refreshed child y_pos from the real parent position "
                        + "(sonic3k.asm:181739-181767,181604-181647)");
        assertEquals(0x0178, capsule.getPieceY(1),
                "The button solid child uses parent y_pos + child_dy");
    }

    @Test
    void aizCapsuleInstallsSignedSidekickLockOnlyWhenParentConsumesButtonTrigger() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();
        camera.setX((short) 0x48E0);
        camera.setY((short) 0x0122);

        TestablePlayableSprite sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        sonic.setCentreX((short) 0x49EB);
        sonic.setCentreY((short) 0x0186);
        sonic.setYSpeed((short) -1);
        sonic.setAir(true);
        sonic.setAnimationId(Sonic3kAnimationIds.ROLL);
        TestablePlayableSprite tails = new TestablePlayableSprite("tails", (short) 0, (short) 0);
        SidekickCpuController tailsCpu = new SidekickCpuController(tails, sonic);
        tails.setCpuController(tailsCpu);

        Aiz2EndEggCapsuleInstance capsule = new Aiz2EndEggCapsuleInstance(0x49EA, 0x0162);
        capsule.setServices(new QueryOnlyServices(camera, sonic, List.of(tails))
                .withGameState(new GameStateManager()));
        setField(capsule, "xDirection", 0);

        capsule.update(0, sonic);

        assertTrue(getBooleanField(capsule, "buttonTriggered"));
        assertFalse(getBooleanField(capsule, "opened"));
        assertFalse(tailsCpu.isController2SignedLocked(),
                "loc_86770 only sets parent $38 bit 1; sub_865DE has not run yet");

        capsule.update(1, sonic);

        assertTrue(getBooleanField(capsule, "opened"));
        assertFalse(tailsCpu.isController2SignedLocked(),
                "sub_865DE publishes the signed Player 2 lock for the following capsule entry");

        capsule.update(2, sonic);

        assertTrue(tailsCpu.isController2SignedLocked(),
                "sub_865DE installs Ctrl_2_locked=$FF when the parent changes to routine $0A "
                        + "(sonic3k.asm:181556-181570,181604-181647)");
    }

    @Test
    void floatingCapsuleDefersEligibilityCreatedByCurrentParentMovement() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();

        TestablePlayableSprite sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        sonic.setCentreX((short) 0x4800);
        TestablePlayableSprite tails = new TestablePlayableSprite("tails", (short) 0, (short) 0);
        tails.setCentreX((short) 0x49CF);
        tails.setCentreY((short) 0x0186);
        tails.setYSpeed((short) -1);
        tails.setInteractSlotIndex(8);

        Aiz2EndEggCapsuleInstance capsule = new Aiz2EndEggCapsuleInstance(0x49EA, 0x0162);
        capsule.setSlotIndex(7);
        capsule.setServices(new QueryOnlyServices(camera, sonic, List.of(tails))
                .withGameState(new GameStateManager()));
        setField(capsule, "xDirection", -1);

        capsule.update(0, sonic);

        assertFalse(getBooleanField(capsule, "buttonTriggered"),
                "The collapsed child cannot consume eligibility created by this parent movement entry");

        capsule.update(1, sonic);

        assertTrue(getBooleanField(capsule, "buttonTriggered"),
                "The next capsule entry observes the parent's previously published position");
    }

    @Test
    void floatingCapsuleDoesNotDeferPlayerAlreadyEligibleBeforeParentMovement() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();

        TestablePlayableSprite sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        sonic.setCentreX((short) 0x4800);
        TestablePlayableSprite tails = new TestablePlayableSprite("tails", (short) 0, (short) 0);
        tails.setCentreX((short) 0x49EA);
        tails.setCentreY((short) 0x0186);
        tails.setYSpeed((short) -1);
        tails.setAir(true);
        tails.setOnObject(false);
        tails.setInteractSlotIndex(8);

        Aiz2EndEggCapsuleInstance capsule = new Aiz2EndEggCapsuleInstance(0x49EA, 0x0162);
        capsule.setSlotIndex(7);
        capsule.setServices(new QueryOnlyServices(camera, sonic, List.of(tails))
                .withGameState(new GameStateManager()));
        setField(capsule, "xDirection", -1);

        capsule.update(0, sonic);

        assertTrue(getBooleanField(capsule, "buttonTriggered"),
                "A player inside the range at both parent positions needs no collapsed-child delay");
        assertFalse(getBooleanField(capsule, "parentMotionEligibilityDeferred"));
    }

    @Test
    void floatingCapsuleResultsWaitUsesRomPredecrementCounter() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();

        GameStateManager gameState = new GameStateManager();
        TestablePlayableSprite sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        sonic.setAir(false);
        TimingFloatingCapsuleForTest capsule = new TimingFloatingCapsuleForTest();
        capsule.setServices(new TestObjectServices()
                .withCamera(camera)
                .withGameState(gameState));
        setField(capsule, "opened", 1);
        setField(capsule, "postOpenTimer", 0x40);

        for (int i = 0; i < 0x40; i++) {
            capsule.update(i, sonic);
            assertFalse(getBooleanField(capsule, "resultsStarted"),
                    "ROM sub_868F8 branches while --$2E is non-negative");
        }

        capsule.update(0x40, sonic);

        assertTrue(getBooleanField(capsule, "resultsStarted"),
                "sub_865DE writes $2E=$40 and sub_868F8 starts results on the 65th routine entry "
                        + "(sonic3k.asm:181556-181570,181900-181918)");
    }

    @Test
    void floatingCapsuleResultsWaitForResidualGroundVelocityToSettle() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();

        GameStateManager gameState = new GameStateManager();
        TestablePlayableSprite sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        sonic.setAir(false);
        sonic.setXSpeed((short) 0x0014);
        sonic.setGSpeed((short) 0x0014);
        TimingFloatingCapsuleForTest capsule = new TimingFloatingCapsuleForTest();
        capsule.setServices(new TestObjectServices()
                .withCamera(camera)
                .withGameState(gameState));
        setField(capsule, "opened", 1);
        setField(capsule, "postOpenTimer", 0);

        capsule.update(0, sonic);

        assertFalse(getBooleanField(capsule, "resultsStarted"),
                "The collapsed engine object pass must let the ROM-style ground deceleration "
                        + "settle before applying Set_PlayerEndingPose");

        sonic.setXSpeed((short) 0);
        sonic.setGSpeed((short) 0);
        capsule.update(1, sonic);

        assertTrue(getBooleanField(capsule, "resultsStarted"));
    }

    @Test
    void floatingCapsuleResultsClearStaleEndOfLevelFlagBeforeWaitingForExit() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();

        GameStateManager gameState = new GameStateManager();
        gameState.setEndOfLevelFlag(true);
        TestablePlayableSprite sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        sonic.setAir(false);
        TimingFloatingCapsuleForTest capsule = new TimingFloatingCapsuleForTest();
        capsule.setServices(new TestObjectServices()
                .withCamera(camera)
                .withGameState(gameState));
        setField(capsule, "opened", 1);
        setField(capsule, "postOpenTimer", 0);

        capsule.update(0, sonic);

        assertTrue(getBooleanField(capsule, "resultsStarted"));
        assertFalse(gameState.isEndOfLevelFlag(),
                "AIZ2 results must not consume the in-level title-card End_of_level_flag; "
                        + "Obj_LevelResults owns the next flag write on exit");
        assertFalse(Aiz2BossEndSequenceState.isEggCapsuleReleased());
    }

    @Test
    void aizCapsuleResultsStartLocksSonicButDefersSidekickEndingPoseCheck() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();

        GameStateManager gameState = new GameStateManager();
        TestablePlayableSprite sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        sonic.setAir(false);
        TestablePlayableSprite tails = new TestablePlayableSprite("tails", (short) 0, (short) 0);
        SidekickCpuController tailsCpu = new SidekickCpuController(tails, sonic);
        tailsCpu.setController2SignedLocked(true);
        tails.setCpuController(tailsCpu);

        AizFloatingCapsuleForTest capsule = new AizFloatingCapsuleForTest();
        capsule.setServices(new QueryOnlyServices(camera, sonic, List.of(tails))
                .withGameState(gameState));
        setField(capsule, "opened", 1);
        setField(capsule, "postOpenTimer", 0);

        capsule.update(0, sonic);

        assertTrue(getBooleanField(capsule, "resultsStarted"));
        assertTrue(sonic.isObjectControlled(),
                "sub_868F8 calls Set_PlayerEndingPose for Player_1 when results start "
                        + "(sonic3k.asm:181900-181918)");
        assertTrue(tailsCpu.isController2SignedLocked(),
                "AIZ Player_2 remains under Ctrl_2_locked until Check_TailsEndPose runs "
                        + "(sonic3k.asm:181919-181939)");
        assertFalse(tails.isObjectControlled(),
                "Check_TailsEndPose owns Player_2's Set_PlayerEndingPose call, so results "
                        + "start must not pre-emptively set object_control=$81.");
    }

    @Test
    void aizCapsuleResultsActiveWaitRunsTailsEndingPoseBeforeResultsExit() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();

        GameStateManager gameState = new GameStateManager();
        TestablePlayableSprite sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        TestablePlayableSprite tails = new TestablePlayableSprite("tails", (short) 0, (short) 0);
        SidekickCpuController tailsCpu = new SidekickCpuController(tails, sonic);
        tailsCpu.setController2SignedLocked(true);
        tails.setCpuController(tailsCpu);

        Aiz2EndEggCapsuleInstance capsule = new Aiz2EndEggCapsuleInstance(0x49E9, 0x0163);
        capsule.setServices(new QueryOnlyServices(camera, sonic, List.of(tails))
                .withGameState(gameState));
        setField(capsule, "opened", 1);
        setField(capsule, "resultsStarted", 1);
        setField(capsule, "resultsActiveWaitEntries", 5);

        capsule.update(0, sonic);

        assertFalse(Aiz2BossEndSequenceState.isEggCapsuleReleased(),
                "Obj_LevelResults has not cleared _unkFAA8 / set End_of_level_flag yet");
        assertFalse(tailsCpu.isController2SignedLocked(),
                "The capsule owner runs Check_TailsEndPose on its first active-results entry.");
        assertTrue(tails.isObjectControlled());
    }

    @Test
    void aizCapsuleEndingPoseExtendsToEverySidekickAfterNativeP2() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();
        GameStateManager gameState = new GameStateManager();
        TestablePlayableSprite sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        TestablePlayableSprite nativeP2 = new TestablePlayableSprite("tails", (short) 0, (short) 0);
        TestablePlayableSprite extension1 = new TestablePlayableSprite("tails-extra", (short) 0, (short) 0);
        TestablePlayableSprite extension2 = new TestablePlayableSprite("knuckles-extra", (short) 0, (short) 0);
        SidekickCpuController nativeCpu = new SidekickCpuController(nativeP2, sonic);
        nativeCpu.setController2SignedLocked(true);
        nativeP2.setCpuController(nativeCpu);

        Aiz2EndEggCapsuleInstance capsule = new Aiz2EndEggCapsuleInstance(0x49E9, 0x0163);
        capsule.setServices(new QueryOnlyServices(camera, sonic,
                List.of(nativeP2, extension1, extension2)).withGameState(gameState));
        setField(capsule, "opened", 1);
        setField(capsule, "resultsStarted", 1);
        setField(capsule, "resultsActiveWaitEntries", 5);

        capsule.update(0, sonic);

        assertFalse(nativeCpu.isController2SignedLocked(),
                "native P2 must retain Check_TailsEndPose timing and controller-2 cleanup");
        for (TestablePlayableSprite sidekick : List.of(nativeP2, extension1, extension2)) {
            assertTrue(sidekick.isObjectControlled(),
                    "third-plus sidekicks must receive independent ending-pose ownership");
            assertEquals(Sonic3kAnimationIds.VICTORY.id(), sidekick.getAnimationId());
        }
    }

    @Test
    void aizCapsuleExtensionCleanupHandlesDeathOmissionReorderAndRelease() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();
        GameStateManager gameState = new GameStateManager();
        TestablePlayableSprite sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        TestablePlayableSprite nativeP2 = new TestablePlayableSprite("tails", (short) 0, (short) 0);
        TestablePlayableSprite extension = new TestablePlayableSprite("tails-extra", (short) 0, (short) 0);
        TestablePlayableSprite omitted = new TestablePlayableSprite("sonic-extra", (short) 0, (short) 0);
        TestablePlayableSprite replacement = new TestablePlayableSprite("replacement", (short) 0, (short) 0);
        TestablePlayableSprite unrelated = new TestablePlayableSprite("unrelated", (short) 0, (short) 0);
        replacement.setAir(true);
        SidekickCpuController nativeCpu = new SidekickCpuController(nativeP2, sonic);
        nativeP2.setCpuController(nativeCpu);
        QueryOnlyServices services = new QueryOnlyServices(
                camera, sonic, List.of(nativeP2, extension, omitted));
        services.withGameState(gameState);
        AizZoneRuntimeState aizState = new AizZoneRuntimeState(
                0, PlayerCharacter.SONIC_AND_TAILS, new Sonic3kAIZEvents(Sonic3kLoadBootstrap.NORMAL));
        services.zoneRuntimeRegistry().install(aizState);
        Aiz2EndEggCapsuleInstance capsule = new Aiz2EndEggCapsuleInstance(0x49E9, 0x0163);
        capsule.setServices(services);
        setField(capsule, "opened", 1);
        setField(capsule, "resultsStarted", 1);
        setField(capsule, "resultsActiveWaitEntries", 5);
        capsule.update(0, sonic);
        ObjectControlState.nativeBit7FullControl().applyTo(unrelated);

        services.setSidekicks(List.of(extension, nativeP2, replacement));
        extension.setDead(true);
        capsule.update(1, sonic);

        assertFalse(extension.isObjectControlled(), "dead extension must release after reorder");
        assertFalse(omitted.isObjectControlled(), "omitted extension must release");
        assertFalse(replacement.isObjectControlled(), "replacement must not inherit omitted state");
        assertTrue(nativeP2.isObjectControlled(), "live identity must retain ending-pose ownership after reorder");
        assertTrue(unrelated.isObjectControlled(), "cleanup must not clear unrelated control");

        extension.setDead(false);
        extension.setAir(false);
        aizState.scheduleTailsControlRelease(0);
        capsule.update(2, sonic);

        assertFalse(nativeP2.isObjectControlled());
        assertFalse(extension.isObjectControlled());
        assertTrue(unrelated.isObjectControlled());
    }

    @Test
    void aizCapsuleNonEmptyExtensionPoseMapRewindsThroughPlayerRefs() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();
        TestablePlayableSprite oldMain = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        TestablePlayableSprite oldP2 = new TestablePlayableSprite("tails", (short) 0, (short) 0);
        TestablePlayableSprite oldExtension = new TestablePlayableSprite("extra", (short) 0, (short) 0);
        oldP2.setCpuController(new SidekickCpuController(oldP2, oldMain));
        Aiz2EndEggCapsuleInstance capsule = new Aiz2EndEggCapsuleInstance(0x49E9, 0x0163);
        capsule.setServices(new QueryOnlyServices(camera, oldMain, List.of(oldP2, oldExtension))
                .withGameState(new GameStateManager()));
        setField(capsule, "opened", 1);
        setField(capsule, "resultsStarted", 1);
        setField(capsule, "resultsActiveWaitEntries", 5);
        capsule.update(0, oldMain);
        RewindObjectStateBlob snapshot = CompactFieldCapturer.capture(
                capsule, rewindContext(oldMain, oldP2, oldExtension));

        TestablePlayableSprite newMain = new TestablePlayableSprite("sonic-new", (short) 0, (short) 0);
        TestablePlayableSprite newP2 = new TestablePlayableSprite("tails-new", (short) 0, (short) 0);
        TestablePlayableSprite newExtension = new TestablePlayableSprite("extra-new", (short) 0, (short) 0);
        newP2.setCpuController(new SidekickCpuController(newP2, newMain));
        capsule.setServices(new QueryOnlyServices(camera, newMain, List.of(newP2, newExtension))
                .withGameState(new GameStateManager()));
        CompactFieldCapturer.restore(capsule, snapshot, rewindContext(newMain, newP2, newExtension));
        Object restoredNativeP2Owner = getObjectField(capsule, "nativeP2EndingPoseOwner");
        assertSame(newP2, restoredNativeP2Owner,
                "captured capsule owner must relink through PlayerRefId.sidekick(0)");
        assertNotSame(oldP2, restoredNativeP2Owner,
                "stale pre-rewind native P2 instance must be absent after compact restore");
        ObjectControlState.nativeBit7FullControl().applyTo(newExtension);
        newExtension.setControlLocked(true);
        newExtension.setDead(true);

        capsule.update(1, newMain);

        assertFalse(newExtension.isObjectControlled(),
                "restored extension pose key must resolve to the replacement PlayerRef identity");
        assertFalse(newExtension.isControlLocked());
    }

    @Test
    void aizCapsuleResultsActiveWaitRequiresEligibleGroundedSidekick() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();

        GameStateManager gameState = new GameStateManager();
        TestablePlayableSprite sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        TestablePlayableSprite tails = new TestablePlayableSprite("tails", (short) 0, (short) 0);
        tails.setAir(true);
        SidekickCpuController tailsCpu = new SidekickCpuController(tails, sonic);
        tailsCpu.setController2SignedLocked(true);
        tails.setCpuController(tailsCpu);

        Aiz2EndEggCapsuleInstance capsule = new Aiz2EndEggCapsuleInstance(0x49E9, 0x0163);
        capsule.setServices(new QueryOnlyServices(camera, sonic, List.of(tails))
                .withGameState(gameState));
        setField(capsule, "opened", 1);
        setField(capsule, "resultsStarted", 1);
        setField(capsule, "resultsActiveWaitEntries", 5);

        capsule.update(0, sonic);

        assertTrue(tailsCpu.isController2SignedLocked(),
                "Check_TailsEndPose returns while Player_2 still has Status_InAir "
                        + "(sonic3k.asm:181919-181939).");
        assertFalse(tails.isObjectControlled());

        tails.setDead(true);
        tails.setAir(false);
        capsule.update(1, sonic);

        assertTrue(tailsCpu.isController2SignedLocked(),
                "Check_TailsEndPose also rejects Player_2 object routines >= 6; "
                        + "the engine mirror for that gate is a dead sidekick.");
        assertFalse(tails.isObjectControlled());

        tails.setDead(false);
        capsule.update(2, sonic);

        assertFalse(tailsCpu.isController2SignedLocked(),
                "Check_TailsEndPose clears the signed lock as soon as Player 2 becomes eligible.");
        assertTrue(tails.isObjectControlled());
    }

    @Test
    void aizCapsuleEndingPosePreservesCompletedCpuWordUntilNextPlayerTwoDispatch() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();

        GameStateManager gameState = new GameStateManager();
        gameState.setEndOfLevelFlag(true);
        TestablePlayableSprite sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        TestablePlayableSprite tails = new TestablePlayableSprite("tails", (short) 0, (short) 0);
        SidekickCpuController tailsCpu = new SidekickCpuController(tails, sonic);
        short[] xHistory = new short[64];
        short[] yHistory = new short[64];
        short[] inputHistory = new short[64];
        byte[] statusHistory = new byte[64];
        Arrays.fill(xHistory, (short) tails.getCentreX());
        Arrays.fill(yHistory, (short) tails.getCentreY());
        Arrays.fill(inputHistory, (short) (AbstractPlayableSprite.INPUT_RIGHT
                | AbstractPlayableSprite.INPUT_JUMP));
        sonic.hydrateRecordedHistory(xHistory, yHistory, inputHistory, statusHistory, 20);
        tailsCpu.setInitialState(SidekickCpuController.State.NORMAL);
        tailsCpu.update(0);
        assertEquals(0x18, tailsCpu.getDiagnosticGeneratedHeldInput(),
                "The completed Player_2 CPU slot must expose the delayed leader word.");
        tailsCpu.setController2SignedLocked(true);
        tails.setCpuController(tailsCpu);
        tails.setXSpeed((short) 0x0120);
        tails.setYSpeed((short) 0xFFE0);
        tails.setGSpeed((short) 0x0100);

        Aiz2EndEggCapsuleInstance capsule = new Aiz2EndEggCapsuleInstance(0x49E9, 0x0163);
        capsule.setServices(new QueryOnlyServices(camera, sonic, List.of(tails))
                .withGameState(gameState));
        setField(capsule, "opened", 1);
        setField(capsule, "resultsStarted", 1);

        capsule.update(0, sonic);

        assertFalse(tailsCpu.isController2SignedLocked(),
                "Check_TailsEndPose clears Ctrl_2_locked before Set_PlayerEndingPose "
                        + "(sonic3k.asm:181919-181939)");
        assertEquals(0x18, tailsCpu.getDiagnosticGeneratedHeldInput(),
                "The late capsule slot must not rewrite the Ctrl_2_logical word already "
                        + "published by this frame's Player_2 CPU slot; Check_TailsEndPose "
                        + "and Set_PlayerEndingPose do not write that word "
                        + "(sonic3k.asm:181919-181992).");
        assertTrue(tails.isObjectControlled(),
                "Check_TailsEndPose immediately applies Set_PlayerEndingPose to Player_2.");
        assertFalse(tails.isObjectControlAllowsCpu());
        assertEquals(0, tails.getXSpeed());
        assertEquals(0, tails.getYSpeed());
        assertEquals(0, tails.getGSpeed());
        assertEquals(Sonic3kAnimationIds.VICTORY.id(), tails.getAnimationId());

        tailsCpu.update(1);

        assertEquals(0, tailsCpu.getDiagnosticGeneratedHeldInput(),
                "On the following Player_2 dispatch, unlocked Tails_Control copies raw "
                        + "Ctrl_2=0 before object_control=$81 blocks CPU steering "
                        + "(sonic3k.asm:26195-26212,26668-26675).");
    }

    @Test
    void lastResultsChildDoesNotPublishTheParentsCapsuleRelease() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        TestablePlayableSprite sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        QueryOnlyServices services = new QueryOnlyServices(camera, sonic, List.of());
        services.withGameState(new GameStateManager());
        Aiz2EndEggCapsuleInstance capsule = new Aiz2EndEggCapsuleInstance(0x49E9, 0x0163);
        capsule.setServices(services);
        S3kResultsScreenObjectInstance results = (S3kResultsScreenObjectInstance)
                ObjectConstructionContext.construct(services, capsule::createResultsScreen);
        results.setServices(services);
        setField(results, "act", 1);
        setField(results, "childrenRemaining", 1);
        Aiz2BossEndSequenceState.reset();

        results.childExited(null);

        assertFalse(Aiz2BossEndSequenceState.isEggCapsuleReleased(),
                "the last child clears $30; only the parent's next Obj_LevelResultsWait2 entry clears _unkFAA8");
        results.onExitReady();
        assertTrue(Aiz2BossEndSequenceState.isEggCapsuleReleased());
    }

    @Test
    void aizResultsExitRetainsTheNativeBossArenaWithoutSyntheticOverrides() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.setMinX((short) 0x4880);
        camera.setMaxX((short) 0x4880);
        camera.setMinY((short) 0);
        camera.setMaxY((short) 0x0300);
        var level = org.mockito.Mockito.mock(com.openggf.level.Level.class);
        org.mockito.Mockito.when(level.getMinX()).thenReturn(0);
        org.mockito.Mockito.when(level.getMaxX()).thenReturn(0x5000);
        org.mockito.Mockito.when(level.getMinY()).thenReturn(0);
        org.mockito.Mockito.when(level.getMaxY()).thenReturn(0x1000);
        TestablePlayableSprite sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        QueryOnlyServices services = new QueryOnlyServices(camera, sonic, List.of()) {
            @Override public com.openggf.level.Level currentLevel() { return level; }
        };
        services.withGameState(new GameStateManager());
        Aiz2EndEggCapsuleInstance capsule = new Aiz2EndEggCapsuleInstance(0x49E9, 0x0163);
        capsule.setServices(services);
        S3kResultsScreenObjectInstance results = (S3kResultsScreenObjectInstance)
                ObjectConstructionContext.construct(services, capsule::createResultsScreen);
        results.setServices(services);
        setField(results, "act", 1);
        Aiz2BossEndSequenceState.reset();

        results.onExitReady();

        assertEquals(0x4880, camera.getMinX() & 0xFFFF,
                "Obj_LevelResultsWait2 leaves the retained boss's arena words untouched");
        assertEquals(0x4880, camera.getMaxX() & 0xFFFF);
        assertEquals(0, camera.getMinY() & 0xFFFF);
        assertEquals(0x0300, camera.getMaxY() & 0xFFFF);
    }

    @Test
    void aizResultsExitDoesNotScheduleACapsuleAnimationRestore() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        GameStateManager gameState = new GameStateManager();
        TestablePlayableSprite sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        TestablePlayableSprite tails = new TestablePlayableSprite("tails", (short) 0, (short) 0);
        QueryOnlyServices services = new QueryOnlyServices(camera, sonic, List.of(tails));
        services.withGameState(gameState);
        services.zoneRuntimeRegistry().install(new AizZoneRuntimeState(
                1, PlayerCharacter.SONIC_AND_TAILS,
                new Sonic3kAIZEvents(Sonic3kLoadBootstrap.NORMAL)));
        Aiz2EndEggCapsuleInstance capsule = new Aiz2EndEggCapsuleInstance(0x49E9, 0x0163);
        capsule.setServices(services);
        S3kResultsScreenObjectInstance results =
                (S3kResultsScreenObjectInstance) ObjectConstructionContext.construct(
                        services, capsule::createResultsScreen);
        results.setServices(services);
        setField(results, "act", 1);
        results.onExitReady();

        // AIZEndBoss_StartPostDefeatCutscene is the restore owner. Once that
        // owner has released control, the floating capsule's loc_866CC only
        // checks the ending-pose gate and swings; it must not overwrite the
        // playables again (sonic3k.asm:138328-138341,181766-181770).
        sonic.setAnimationId(Sonic3kAnimationIds.WALK);
        tails.setAnimationId(Sonic3kAnimationIds.ROLL);
        sonic.setAir(true);
        tails.setAir(true);
        sonic.setAnimationFrameIndex(3);
        sonic.setAnimationTick(7);
        for (int i = 0; i < 8; i++) capsule.onBeforeCapsuleUpdate();

        assertEquals(Sonic3kAnimationIds.WALK.id(), sonic.getAnimationId());
        assertEquals(Sonic3kAnimationIds.ROLL.id(), tails.getAnimationId());
        assertTrue(sonic.getAir());
        assertTrue(tails.getAir());
        assertEquals(3, sonic.getAnimationFrameIndex());
        assertEquals(7, sonic.getAnimationTick());
    }

    @Test
    void aizCapsulePublishesRestorePlayerControlAnimationWordAfterResultsExitDelay() {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();

        GameStateManager gameState = new GameStateManager();
        TestablePlayableSprite sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        sonic.setAir(true);
        sonic.setObjectControlled(true);
        sonic.setAnimationId(Sonic3kAnimationIds.VICTORY);
        TestablePlayableSprite tails = new TestablePlayableSprite("tails", (short) 0, (short) 0);
        tails.setAir(true);
        tails.setObjectControlled(true);
        tails.setAnimationId(Sonic3kAnimationIds.VICTORY);

        Aiz2EndEggCapsuleInstance capsule = new Aiz2EndEggCapsuleInstance(0x49E9, 0x0163);
        QueryOnlyServices services = new QueryOnlyServices(camera, sonic, List.of(tails));
        services.withGameState(gameState);
        AizZoneRuntimeState aizState = new AizZoneRuntimeState(
                0, PlayerCharacter.SONIC_AND_TAILS,
                new Sonic3kAIZEvents(Sonic3kLoadBootstrap.NORMAL));
        services.zoneRuntimeRegistry().install(aizState);
        capsule.setServices(services);
        aizState.scheduleTailsControlRelease(0);

        capsule.update(0, sonic);

        assertFalse(sonic.getAir());
        assertFalse(tails.getAir());
        assertFalse(sonic.isObjectControlled());
        assertFalse(tails.isObjectControlled());
        assertEquals(Sonic3kAnimationIds.WAIT.id(), sonic.getAnimationId());
        assertEquals(Sonic3kAnimationIds.WAIT.id(), tails.getAnimationId());
        assertEquals(0, sonic.getAnimationFrameIndex());
        assertEquals(0, sonic.getAnimationTick());
        assertEquals(0, tails.getAnimationFrameIndex());
        assertEquals(0, tails.getAnimationTick());
    }

    @Test
    void aizCapsuleButtonRequiresSonicRollAnimationBeforeParentTrigger() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();
        camera.setX((short) 0x48E0);
        camera.setY((short) 0x0122);

        TestablePlayableSprite sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        sonic.setCentreX((short) 0x49EB);
        sonic.setCentreY((short) 0x0186);
        sonic.setYSpeed((short) -1);
        sonic.setAnimationId(Sonic3kAnimationIds.WALK);

        Aiz2EndEggCapsuleInstance capsule = new Aiz2EndEggCapsuleInstance(0x49EA, 0x0162);
        capsule.setServices(new TestObjectServices()
                .withCamera(camera)
                .withGameState(new GameStateManager()));

        capsule.update(0, sonic);
        assertFalse(getBooleanField(capsule, "buttonTriggered"),
                "ROM loc_86770 rejects Sonic unless anim(a1) == #2 before setting parent $38 bit 1 "
                        + "(sonic3k.asm:181749-181761)");

        sonic.setAnimationId(Sonic3kAnimationIds.ROLL);
        capsule.update(1, sonic);

        assertTrue(getBooleanField(capsule, "buttonTriggered"));
    }

    @Test
    void aizCapsuleNativeP2TriggersFromUpwardVelocityWithoutRollAnimation() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();
        camera.setX((short) 0x48E0);
        camera.setY((short) 0x0122);

        TestablePlayableSprite sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        sonic.setCentreX((short) 0x4900);
        sonic.setCentreY((short) 0x0186);
        sonic.setYSpeed((short) 0);
        sonic.setAnimationId(Sonic3kAnimationIds.WALK);

        TestablePlayableSprite p2 = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        p2.setCentreX((short) 0x49EB);
        p2.setCentreY((short) 0x0186);
        p2.setYSpeed((short) -1);
        p2.setAnimationId(Sonic3kAnimationIds.WALK);

        Aiz2EndEggCapsuleInstance capsule = new Aiz2EndEggCapsuleInstance(0x49EA, 0x0162);
        capsule.setServices(new QueryOnlyServices(camera, sonic, List.of(p2))
                .withGameState(new GameStateManager()));

        capsule.update(0, sonic);

        assertTrue(getBooleanField(capsule, "buttonTriggered"),
                "ROM loc_86770 checks native Player 2 after native Player 1 is absent/rejected, "
                        + "then triggers immediately after upward y_vel without an anim #2 test "
                        + "(sonic3k.asm:181777-181800)");
        assertEquals(2, getIntField(capsule, "buttonTriggerSource"));
        assertFalse(getBooleanField(capsule, "opened"));
    }

    @Test
    void aizCapsuleButtonRunsSolidHelperBeforeVelocityTriggerCheck() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();
        camera.setX((short) 0x48E0);
        camera.setY((short) 0x0122);

        TestablePlayableSprite sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        sonic.setCentreX((short) 0x4900);
        sonic.setCentreY((short) 0x0186);
        sonic.setYSpeed((short) 0);
        sonic.setAnimationId(Sonic3kAnimationIds.WALK);

        TestablePlayableSprite p2 = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        p2.setCentreX((short) 0x49EB);
        p2.setCentreY((short) 0x0186);
        p2.setYSpeed((short) -1);
        p2.setAnimationId(Sonic3kAnimationIds.WALK);

        Aiz2EndEggCapsuleInstance capsule = new Aiz2EndEggCapsuleInstance(0x49EA, 0x0162);
        VelocityCancellingSolidRegistry solidRegistry =
                new VelocityCancellingSolidRegistry(capsule, p2);
        capsule.setServices(new QueryOnlyServices(camera, sonic, List.of(p2))
                .withGameState(new GameStateManager())
                .withSolidExecutionRegistry(solidRegistry));

        capsule.update(0, sonic);

        assertTrue(solidRegistry.resolved,
                "ROM loc_86770 refreshes the child and runs sub_86A54 before Check_PlayerInRange "
                        + "(sonic3k.asm:181739-181767,182049-182054)");
        assertFalse(getBooleanField(capsule, "buttonTriggered"),
                "The button trigger must observe y_vel after the child solid helper; if sub_86A54 "
                        + "has cancelled upward velocity, loc_86770 does not set parent $38 bit 1");
    }

    @Test
    void controllerWaitsForEggCapsuleBeforeStartingWalkAndHydrocityTransition() {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();
        camera.setMaxX((short) 0x4880);
        camera.setMaxY((short) 0x0200);
        camera.setX((short) 0x4880);
        camera.setY((short) 0x0100);

        TestablePlayableSprite player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        player.setCentreX((short) 0x4A60);
        player.setCentreY((short) 0x0210);
        player.setTestY((short) 0x0170);
        player.setSubpixelRaw(0x5900, 0xA300);

        RecordingServices services = new RecordingServices();
        services.withCamera(camera);
        services.withGameState(new GameStateManager());

        Aiz2BossEndSequenceController controller = new Aiz2BossEndSequenceController(0x4880, 0x0000);
        controller.setServices(services);

        controller.update(0, player);
        assertEquals(0x4880, camera.getMaxXTarget() & 0xFFFF);
        assertFalse(player.isControlLocked());
        assertFalse(player.isForceInputRight());

        Aiz2BossEndSequenceState.releaseEggCapsule();
        controller.update(1, player);
        assertEquals(0x4880, camera.getMaxXTarget() & 0xFFFF);
        // This controller occupies a lower SST slot than the capsule that
        // publishes the release, so its first entry that observes the release
        // is already loc_694D4's Restore_PlayerControl pass; Ctrl_1_locked
        // stays asserted for loc_69526 (sonic3k.asm:138328-138337).
        assertTrue(player.isControlLocked());
        assertFalse(player.isObjectControlled());
        assertFalse(player.isForceInputRight());

        for (int i = 0; i < 10; i++) {
            controller.update(i + 2, player);
        }

        assertEquals(camera.getMaxX() & 0xFFFF, camera.getMaxXTarget() & 0xFFFF);
        assertTrue(player.isControlLocked());
        assertFalse(player.isObjectControlled());
        assertTrue(player.isForcedInputActive(AbstractPlayableSprite.INPUT_RIGHT));
        assertEquals(0, player.getXSpeed(),
                "loc_69526 only publishes Ctrl_1_logical; the next player slot owns acceleration");
        assertEquals(0, player.getGSpeed());
        assertEquals(0x5900, player.getXSubpixelRaw());

        player.setCentreX((short) 0x4A80);
        Aiz2BossEndSequenceState.pressButton();
        player.setTestY((short) 0x01F0);
        controller.update(100, player);
        assertEquals(-1, services.requestedZone,
                "unlock first installs the Y-check routine for the following object dispatch");
        controller.update(101, player);

        assertEquals(Sonic3kZoneIds.ZONE_HCZ, services.requestedZone);
        assertEquals(0, services.requestedAct);
        assertTrue(services.requestedDeactivateLevelNow,
                "AIZ2 -> HCZ1 is a full StartNewLevel-style zone transition; the level should freeze for fade/title card");
        assertNull(services.lastSeamlessRequest,
                "AIZ2 -> HCZ1 must not use the in-place seamless reload path, which preserves AIZ coordinates");
        assertEquals(SaveReason.PROGRESSION_SAVE, services.lastSaveReason);
    }

    @Test
    void controllerLocksAllEngineSidekicksFromPlayerQueryDuringCutsceneWalk() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();
        camera.setMaxX((short) 0x4880);
        camera.setX((short) 0x4880);

        TestablePlayableSprite player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        player.setCentreX((short) 0x4900);
        TestablePlayableSprite firstSidekick = new TestablePlayableSprite("tails", (short) 0, (short) 0);
        TestablePlayableSprite extraSidekick = new TestablePlayableSprite("knuckles", (short) 0, (short) 0);

        Aiz2BossEndSequenceController controller = new Aiz2BossEndSequenceController(0x4880, 0x0000);
        controller.setServices(new QueryOnlyServices(camera, player, List.of(firstSidekick, extraSidekick)));
        setField(controller, "postResultsControlRestoreDelay", 0);
        Aiz2BossEndSequenceState.releaseEggCapsule();

        controller.update(1, player);

        assertTrue(firstSidekick.isControlLocked());
        assertTrue(extraSidekick.isControlLocked());
    }

    @Test
    void controllerLeavesSidekickEndingPoseOwnershipWithCapsuleDuringPostResultsHold() {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();
        camera.setMaxX((short) 0x4880);
        camera.setX((short) 0x4880);

        TestablePlayableSprite player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        TestablePlayableSprite tails = new TestablePlayableSprite("tails", (short) 0, (short) 0);
        tails.setXSpeed((short) 0x0120);
        tails.setYSpeed((short) 0xFFE0);
        tails.setGSpeed((short) 0x0100);

        Aiz2BossEndSequenceController controller = new Aiz2BossEndSequenceController(0x4880, 0x0000);
        controller.setServices(new QueryOnlyServices(camera, player, List.of(tails)));
        Aiz2BossEndSequenceState.releaseEggCapsule();

        controller.update(1, player);

        assertFalse(tails.isObjectControlled(),
                "The capsule owner, not the later post-boss controller slot, owns Check_TailsEndPose");
        assertEquals(0x0120, tails.getXSpeed() & 0xFFFF);
        assertEquals(0xFFE0, tails.getYSpeed() & 0xFFFF);
        assertEquals(0x0100, tails.getGSpeed() & 0xFFFF);
    }

    @Test
    void controllerRestoreTimingDoesNotBranchOnRidingSidekick() {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();
        camera.setMaxX((short) 0x4880);
        camera.setX((short) 0x4880);

        TestablePlayableSprite player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        player.setObjectControlled(true);
        player.setAnimationId(Sonic3kAnimationIds.VICTORY);
        TestablePlayableSprite tails = new TestablePlayableSprite("tails", (short) 0, (short) 0);
        tails.setOnObject(true);

        Aiz2BossEndSequenceController controller = new Aiz2BossEndSequenceController(0x4880, 0x0000);
        controller.setServices(new QueryOnlyServices(camera, player, List.of(tails)));
        Aiz2BossEndSequenceState.releaseEggCapsule();

        controller.update(1, player);
        assertFalse(player.isObjectControlled(),
                "The next controller entry is loc_694D4 regardless of Player 2's Status_OnObj bit");
        assertEquals(Sonic3kAnimationIds.WAIT.id(), player.getAnimationId());
        assertFalse(player.isForceInputRight());

        controller.update(2, player);
        assertFalse(player.isObjectControlled(),
                "loc_69526 keeps native player control restored");
        assertEquals(Sonic3kAnimationIds.WAIT.id(), player.getAnimationId());
        assertTrue(player.isForcedInputActive(AbstractPlayableSprite.INPUT_RIGHT));
    }

    @Test
    void controllerUsesAllocateObjectForCutsceneKnuckles() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.setX((short) 0x4880);
        TestablePlayableSprite player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        player.setCentreX((short) 0x4A78);
        QueryOnlyServices services = new QueryOnlyServices(camera, player, List.of());
        services.withGameState(new GameStateManager());
        services.withCamera(camera);
        services.withGraphicsManager(com.openggf.game.GameServices.graphics());
        var manager = new com.openggf.level.objects.ObjectManager(
                List.of(), new Sonic3kObjectRegistry(), 0, null, null,
                com.openggf.game.GameServices.graphics(), camera, services);
        services.withDirectObjectManager(manager);
        Aiz2BossEndSequenceController controller = new Aiz2BossEndSequenceController(0x4880, 0);
        setField(controller, "initialized", 1);
        setField(controller, "postResultsControlRestoreDelay", 0);
        setField(controller, "postCapsuleSequenceStarted", 1);
        manager.addDynamicObjectAtSlot(controller, 30);
        Aiz2BossEndSequenceState.releaseEggCapsule();

        manager.update(0x4880, player, List.of(), 0);

        var knuckles = manager.getActiveObjects().stream()
                .filter(CutsceneKnucklesAiz2Instance.class::isInstance)
                .map(CutsceneKnucklesAiz2Instance.class::cast).findFirst().orElseThrow();
        assertTrue(knuckles.getSlotIndex() < controller.getSlotIndex(),
                "AIZEndBoss_StopPlayer uses AllocateObject, which fills an earlier free slot");
        assertEquals(false, getObjectField(knuckles, "initialized"),
                "an earlier SST slot must wait for the next object scan");
    }

    @Test
    void controllerReleasesButtonUpWordOnFollowingOwnerEntry() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();
        camera.setMaxX((short) 0x4880);
        camera.setX((short) 0x4880);

        TestablePlayableSprite player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        player.setControlLocked(true);
        player.setForcedInputMask(AbstractPlayableSprite.INPUT_UP);

        Aiz2BossEndSequenceController controller = new Aiz2BossEndSequenceController(0x4880, 0x0000);
        controller.setServices(new QueryOnlyServices(camera, player, List.of()));
        setField(controller, "initialized", 1);
        setField(controller, "postResultsControlRestoreDelay", 0);
        setField(controller, "postCapsuleSequenceStarted", 1);
        setField(controller, "knucklesSpawned", 1);
        Aiz2BossEndSequenceState.releaseEggCapsule();
        Aiz2BossEndSequenceState.pressButton();

        controller.update(1, player);
        assertFalse(player.isControlLocked());
        assertEquals(AbstractPlayableSprite.INPUT_UP, player.getForcedInputMask(),
                "the later Player_1 slot still consumes the retained logical UP word");

        controller.update(2, player);
        assertEquals(0, player.getForcedInputMask(),
                "the following loc_695A8 entry exposes unlocked physical input");
    }

    @Test
    void postResultsGradualMaxXWorkerOwnsItsRomAccumulator() {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();
        camera.setMaxX((short) 0x4880);

        Aiz2BossEndSequenceController.PostResultsGradualMaxX worker =
                new Aiz2BossEndSequenceController.PostResultsGradualMaxX(0x49D8);
        worker.setServices(new TestObjectServices().withCamera(camera));

        worker.update(0, null);
        worker.update(1, null);
        worker.update(2, null);
        assertEquals(0x4880, camera.getMaxX() & 0xFFFF);

        worker.update(3, null);
        assertEquals(0x4881, camera.getMaxX() & 0xFFFF,
                "Obj_IncLevEndXGradual publishes the accumulator's high word on its own SST dispatch");
    }

    @Test
    void controllerRestoresSidekickObjectControlWhenPostCapsuleWalkBegins() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();
        camera.setMaxX((short) 0x4880);
        camera.setX((short) 0x4880);

        TestablePlayableSprite player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        player.setCentreX((short) 0x4900);
        TestablePlayableSprite tails = new TestablePlayableSprite("tails", (short) 0, (short) 0);
        SidekickCpuController tailsCpu = new SidekickCpuController(tails, player);
        tails.setCpuController(tailsCpu);
        setField(tailsCpu, "diagnosticCtrl2HeldLatch", AbstractPlayableSprite.INPUT_UP);
        setField(tailsCpu, "diagnosticCtrl2PressedLatch", AbstractPlayableSprite.INPUT_UP);
        tails.setObjectControlled(true);
        tails.setObjectControlAllowsCpu(false);
        tails.setObjectControlSuppressesMovement(true);
        tails.setAnimationId(Sonic3kAnimationIds.VICTORY);

        Aiz2BossEndSequenceController controller = new Aiz2BossEndSequenceController(0x4880, 0x0000);
        controller.setServices(new QueryOnlyServices(camera, player, List.of(tails)));
        setField(controller, "postResultsControlRestoreDelay", 0);
        Aiz2BossEndSequenceState.releaseEggCapsule();

        controller.update(1, player);

        assertFalse(tails.isObjectControlled(),
                "ROM loc_7D078 runs Restore_PlayerControl2 once _unkFAA8 clears, "
                        + "before the AIZ2 post-capsule walk takes over "
                        + "(sonic3k.asm:166696-166703).");
        assertTrue(tails.isControlLocked(),
                "The AIZ2 controller still holds Player 2 input during Sonic's "
                        + "walk-right sequence.");
        assertEquals(0, tailsCpu.getDiagnosticGeneratedHeldInput(),
                "loc_863C0's positive Ctrl_2 lock clears the post-CPU logical word");
        assertEquals(0, tailsCpu.getDiagnosticGeneratedPressedInput());
    }

    @Test
    void postResultsDelayClearsPositiveLockedSidekickLogicalWordAfterCpu() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();
        camera.setMaxX((short) 0x4880);
        camera.setX((short) 0x4880);

        TestablePlayableSprite player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        player.setXSpeed((short) 0x0200);
        player.setYSpeed((short) 0x0100);
        player.setGSpeed((short) 0x0180);
        TestablePlayableSprite tails = new TestablePlayableSprite("tails", (short) 0, (short) 0);
        SidekickCpuController tailsCpu = new SidekickCpuController(tails, player);
        tails.setCpuController(tailsCpu);
        setField(tailsCpu, "diagnosticCtrl2HeldLatch", AbstractPlayableSprite.INPUT_UP);
        setField(tailsCpu, "diagnosticCtrl2PressedLatch", AbstractPlayableSprite.INPUT_UP);

        Aiz2BossEndSequenceController controller = new Aiz2BossEndSequenceController(0x4880, 0x0000);
        controller.setServices(new QueryOnlyServices(camera, player, List.of(tails)));
        setField(controller, "postResultsControlRestoreDelay", 2);
        Aiz2BossEndSequenceState.releaseEggCapsule();

        controller.update(1, player);

        assertEquals(1, getIntField(controller, "postResultsControlRestoreDelay"));
        assertTrue(player.isObjectControlled(),
                "The results-delay owner must continue holding Sonic's ending pose");
        assertTrue(player.isControlLocked());
        assertEquals(0, player.getXSpeed());
        assertEquals(0, player.getYSpeed());
        assertEquals(0, player.getGSpeed());
        assertEquals(0, tailsCpu.getDiagnosticGeneratedHeldInput(),
                "ROM slot 8 loc_863D6 clears Ctrl_2_logical after Player_2 even while "
                        + "the earlier results-delay owner remains active "
                        + "(sonic3k.asm:181354-181372).");
        assertEquals(0, tailsCpu.getDiagnosticGeneratedPressedInput());
    }

    @Test
    void aiz2ResultsExitKeepsEndingPoseUntilOwnerRestoresControl() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();

        TestablePlayableSprite player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        TestablePlayableSprite tails = new TestablePlayableSprite("tails", (short) 0, (short) 0);
        tails.setObjectControlled(true);
        tails.setObjectControlAllowsCpu(false);
        tails.setObjectControlSuppressesMovement(true);
        tails.setControlLocked(true);

        Aiz2Act2QueryServices services = new Aiz2Act2QueryServices(camera, player, List.of(tails));
        Aiz2EndEggCapsuleInstance capsule = new Aiz2EndEggCapsuleInstance(0x4A08, 0x011A);
        capsule.setServices(services);
        S3kResultsScreenObjectInstance results = (S3kResultsScreenObjectInstance)
                ObjectConstructionContext.withRewindActiveRestore(
                        () -> ObjectConstructionContext.construct(
                                services, capsule::createResultsScreen));
        results.setServices(services);

        Method onExitReady = S3kResultsScreenObjectInstance.class.getDeclaredMethod("onExitReady");
        onExitReady.setAccessible(true);
        onExitReady.invoke(results);

        assertTrue(tails.isObjectControlled(),
                "Obj_LevelResultsWait2 clears _unkFAA8 and deletes itself for Act 2, but AIZ2 "
                        + "does not run Restore_PlayerControl2 until loc_7D078 after "
                        + "Check_TailsEndPose (sonic3k.asm:62693-62705,166696-166703).");
        assertFalse(tails.isObjectControlAllowsCpu());
        assertTrue(tails.isObjectControlSuppressesMovement());
        assertTrue(tails.isControlLocked());
    }

    @Test
    void hydrocityTransitionWaitsForTheDispatchAfterButtonUnlock() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();
        TestablePlayableSprite player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        player.setCentreX((short) 0x4AD8);
        player.setCentreY((short) 0x0342);
        RecordingServices services = new RecordingServices();
        services.withCamera(camera).withGameState(new GameStateManager());
        Aiz2BossEndSequenceController controller = new Aiz2BossEndSequenceController(0x4880, 0x015A);
        controller.setServices(services);
        setField(controller, "postResultsControlRestoreDelay", 0);
        Aiz2BossEndSequenceState.releaseEggCapsule();
        Aiz2BossEndSequenceState.pressButton();

        controller.update(100, player);
        assertEquals(-1, services.requestedZone,
                "AIZEndBoss_StartLevelTransitionCheck changes routine and returns without testing Y");
        controller.update(101, player);
        assertEquals(Sonic3kZoneIds.ZONE_HCZ, services.requestedZone);
    }

    @Test
    void hydrocityTransitionUsesRomCentreYRatherThanSpriteTopY() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();
        camera.setMaxX((short) 0x49D8);
        camera.setX((short) 0x49D8);
        camera.setY((short) 0x0100);

        TestablePlayableSprite player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        player.setHeight(38);
        player.setCentreX((short) 0x4A80);
        player.setTestY((short) 0x01D4);

        RecordingServices services = new RecordingServices();
        services.withCamera(camera);
        services.withGameState(new GameStateManager());

        Aiz2BossEndSequenceController controller = new Aiz2BossEndSequenceController(0x4880, 0x0000);
        controller.setServices(services);
        setField(controller, "postResultsControlRestoreDelay", 0);
        Aiz2BossEndSequenceState.releaseEggCapsule();
        Aiz2BossEndSequenceState.pressButton();

        controller.update(100, player);
        controller.update(101, player);

        assertEquals(Sonic3kZoneIds.ZONE_HCZ, services.requestedZone,
                "ROM y_pos maps to centre Y; top-left/test Y must not delay the HCZ transition");
        assertNull(services.lastSeamlessRequest);
    }

    @Test
    void hydrocityTransitionKeepsPrePhysicsCameraTargetForHandoffFrame() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();
        camera.setX((short) 0x4A38);
        camera.setY((short) 0x029F);

        TestablePlayableSprite player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        player.setCentreX((short) 0x4AD8);
        player.setCentreY((short) 0x0336);
        player.capturePrePhysicsSnapshot();
        player.setCentreY((short) 0x0342);

        RecordingServices services = new RecordingServices();
        services.withCamera(camera);
        services.withGameState(new GameStateManager());

        Aiz2BossEndSequenceController controller = new Aiz2BossEndSequenceController(0x4880, 0x015A);
        controller.setServices(services);
        setField(controller, "postResultsControlRestoreDelay", 0);
        Aiz2BossEndSequenceState.releaseEggCapsule();
        Aiz2BossEndSequenceState.pressButton();

        controller.update(100, player);
        controller.update(101, player);

        assertEquals(0x02B6, camera.getY() & 0xFFFF,
                "StartNewLevel preserves the camera target from the pre-physics player position");
        assertTrue(camera.getFrozen(),
                "the ordinary post-object camera pass must not overwrite the handoff sample");
        assertEquals(Sonic3kZoneIds.ZONE_HCZ, services.requestedZone);
    }

    @Test
    void controllerButtonStartsGradualLevelEndYChild() throws Exception {
        Camera camera = TestEnvironment.activeGameplayMode().getCamera();
        camera.resetState();
        camera.setMaxX((short) 0x49D8);
        camera.setX((short) 0x49D8);
        camera.setMaxY((short) 0x015A);
        camera.setY((short) 0x0100);

        TestablePlayableSprite player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        player.setCentreX((short) 0x4A80);
        player.setCentreY((short) 0x01D0);

        Aiz2BossEndSequenceController controller = new Aiz2BossEndSequenceController(0x4880, 0x0000);
        controller.setServices(new RecordingServices()
                .withCamera(camera)
                .withGameState(new GameStateManager()));
        setField(controller, "postResultsControlRestoreDelay", 0);
        Aiz2BossEndSequenceState.releaseEggCapsule();
        Aiz2BossEndSequenceState.pressButton();

        controller.update(100, player);

        assertEquals(0x015A, camera.getMaxY() & 0xFFFF,
                "Obj_IncLevEndYGradual's first $8000 accumulator tick has no integer delta");
        assertEquals(0x1000, camera.getMaxYTarget() & 0xFFFF,
                "loc_65C56 writes Camera_target_max_Y_pos before creating the gradual level-end child");

        controller.update(101, player);

        assertEquals(0x015B, camera.getMaxY() & 0xFFFF,
                "The child object adds the accumulator high word to Camera_max_Y_pos on later updates");
        assertEquals(0x1000, camera.getMaxYTarget() & 0xFFFF);
    }

    private static void setField(Object target, String fieldName, int value) throws Exception {
        Field field = findField(target.getClass(), fieldName);
        field.setAccessible(true);
        if (field.getType() == boolean.class) {
            field.setBoolean(target, value != 0);
        } else {
            field.setInt(target, value);
        }
    }

    @SuppressWarnings("unchecked")
    private static <E extends Enum<E>> void setPhase(Object target, String enumName) throws Exception {
        Field field = target.getClass().getDeclaredField("phase");
        field.setAccessible(true);
        Class<E> enumType = (Class<E>) field.getType();
        field.set(target, Enum.valueOf(enumType, enumName));
    }

    private static Field findField(Class<?> type, String fieldName) throws NoSuchFieldException {
        Class<?> current = type;
        while (current != null) {
            try {
                return current.getDeclaredField(fieldName);
            } catch (NoSuchFieldException e) {
                current = current.getSuperclass();
            }
        }
        throw new NoSuchFieldException(fieldName);
    }

    private static boolean getBooleanField(Object target, String fieldName) throws Exception {
        Field field = findField(target.getClass(), fieldName);
        field.setAccessible(true);
        return field.getBoolean(target);
    }

    private static int getIntField(Object target, String fieldName) throws Exception {
        Field field = findField(target.getClass(), fieldName);
        field.setAccessible(true);
        return field.getInt(target);
    }

    private static Object getObjectField(Object target, String fieldName) throws Exception {
        Field field = findField(target.getClass(), fieldName);
        field.setAccessible(true);
        return field.get(target);
    }

    private static RewindCaptureContext rewindContext(
            AbstractPlayableSprite main,
            AbstractPlayableSprite nativeP2,
            AbstractPlayableSprite extension) {
        RewindIdentityTable identities = new RewindIdentityTable();
        identities.registerPlayer(main, PlayerRefId.mainPlayer());
        identities.registerPlayer(nativeP2, PlayerRefId.sidekick(0));
        identities.registerPlayer(extension, PlayerRefId.sidekick(1));
        return RewindCaptureContext.withIdentityTable(identities);
    }

    private static final class NeutralFloatingCapsuleForTest extends AbstractS3kFloatingEndEggCapsuleInstance {
        NeutralFloatingCapsuleForTest() {
            super(0, 0, "NeutralFloatingCapsuleForTest");
        }

        AbstractObjectInstance createAnimal(ObjectSpawn spawn) {
            return createCapsuleAnimal(spawn, 0, 0, 0);
        }

        @Override
        protected AbstractObjectInstance createResultsScreen() {
            return new EggPrisonAnimalInstance(new ObjectSpawn(0, 0, 0x28, 0, 0, false, 0), 0, 0);
        }
    }

    private static final class AizFloatingCapsuleForTest extends Aiz2EndEggCapsuleInstance {
        AizFloatingCapsuleForTest() {
            super(0, 0);
        }

        AbstractObjectInstance createAnimal(ObjectSpawn spawn) {
            return createCapsuleAnimal(spawn, 0, 0, 0);
        }

        @Override
        protected AbstractObjectInstance createResultsScreen() {
            return new EggPrisonAnimalInstance(new ObjectSpawn(0, 0, 0x28, 0, 0, false, 0), 0, 0);
        }
    }

    private static final class TimingFloatingCapsuleForTest extends AbstractS3kFloatingEndEggCapsuleInstance {
        TimingFloatingCapsuleForTest() {
            super(0, 0, "TimingFloatingCapsuleForTest");
        }

        @Override
        protected AbstractObjectInstance createResultsScreen() {
            return new EggPrisonAnimalInstance(new ObjectSpawn(0, 0, 0x28, 0, 0, false, 0), 0, 0);
        }
    }

    private static final class RecordingServices extends TestObjectServices {
        int requestedZone = -1;
        int requestedAct = -1;
        boolean requestedDeactivateLevelNow;
        SaveReason lastSaveReason;
        SeamlessLevelTransitionRequest lastSeamlessRequest;

        @Override
        public void requestZoneAndAct(int zone, int act) {
            requestedZone = zone;
            requestedAct = act;
        }

        @Override
        public void requestZoneAndAct(int zone, int act, boolean deactivateLevelNow) {
            requestedZone = zone;
            requestedAct = act;
            requestedDeactivateLevelNow = deactivateLevelNow;
        }

        @Override
        public void requestSessionSave(SaveReason reason) {
            lastSaveReason = reason;
        }

        @Override
        public void requestSeamlessTransition(SeamlessLevelTransitionRequest request) {
            lastSeamlessRequest = request;
        }
    }

    private static class QueryOnlyServices extends TestObjectServices {
        private final ResultsHardwareTimingFixture resultsTiming = new ResultsHardwareTimingFixture();
        private final Camera camera;
        private final ObjectPlayerQuery playerQuery;
        private List<TestablePlayableSprite> sidekicks;

        QueryOnlyServices(Camera camera, TestablePlayableSprite main, List<TestablePlayableSprite> sidekicks) {
            this.camera = camera;
            this.sidekicks = sidekicks;
            this.playerQuery = new ObjectPlayerQuery(() -> main, () -> this.sidekicks);
        }

        void setSidekicks(List<TestablePlayableSprite> sidekicks) {
            this.sidekicks = sidekicks;
        }

        @Override
        public Camera camera() {
            return camera;
        }

        @Override
        public ObjectPlayerQuery playerQuery() {
            return playerQuery;
        }

        @Override
        public List<com.openggf.game.PlayableEntity> sidekicks() {
            throw new AssertionError("AIZ2 end sequence should use ObjectPlayerQuery for cutscene sidekick control");
        }

        @Override
        public com.openggf.game.timing.HardwareTimingService hardwareTiming() {
            return resultsTiming.hardwareTiming();
        }
    }

    private static final class Aiz2Act2QueryServices extends QueryOnlyServices {
        Aiz2Act2QueryServices(Camera camera, TestablePlayableSprite main, List<TestablePlayableSprite> sidekicks) {
            super(camera, main, sidekicks);
            withGameState(new GameStateManager());
            withConfiguration(SonicConfigurationService.createStandalone());
        }

        @Override
        public int romZoneId() {
            return 0;
        }

        @Override
        public int currentAct() {
            return 1;
        }

        @Override
        public com.openggf.data.Rom rom() {
            return TestEnvironment.currentRom();
        }

        @Override
        public com.openggf.data.RomByteReader romReader() {
            try {
                return com.openggf.data.RomByteReader.fromRom(rom());
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }
    }

    private static final class VelocityCancellingSolidRegistry implements SolidExecutionRegistry {
        private final AbstractObjectInstance object;
        private final TestablePlayableSprite playerToStop;
        private boolean resolved;

        VelocityCancellingSolidRegistry(AbstractObjectInstance object, TestablePlayableSprite playerToStop) {
            this.object = object;
            this.playerToStop = playerToStop;
        }

        @Override
        public void beginFrame(int frameCounter, List<? extends com.openggf.game.PlayableEntity> players) {
        }

        @Override
        public void beginObject(com.openggf.level.objects.ObjectInstance object,
                ObjectSolidExecutionContext.Resolver resolver) {
        }

        @Override
        public ObjectSolidExecutionContext currentObject() {
            return new ObjectSolidExecutionContext(this, object, call -> {
                resolved = true;
                playerToStop.setYSpeed((short) 0);
                return new SolidCheckpointBatch(object, Map.of());
            });
        }

        @Override
        public PlayerStandingState previousStanding(com.openggf.level.objects.ObjectInstance object,
                com.openggf.game.PlayableEntity player) {
            return PlayerStandingState.NONE;
        }

        @Override
        public void publishCheckpoint(SolidCheckpointBatch batch) {
        }

        @Override
        public void endObject(com.openggf.level.objects.ObjectInstance object) {
        }

        @Override
        public void finishFrame() {
        }

        @Override
        public void clearTransientState() {
        }
    }
}
