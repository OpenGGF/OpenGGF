package com.openggf.tests;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.Sonic3kLevelTriggerManager;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.Sonic3kPlcArtRegistry;
import com.openggf.game.sonic3k.Sonic3kPlcArtRegistry.LevelArtEntry;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.objects.MGZDashTriggerObjectInstance;
import com.openggf.game.sonic3k.objects.MGZTriggerPlatformObjectInstance;
import com.openggf.game.sonic3k.objects.Sonic3kObjectRegistry;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.SolidObjectParams;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.physics.Direction;
import com.openggf.sprites.playable.SolidContactActorFixture;
import com.openggf.sprites.playable.Knuckles;
import com.openggf.sprites.playable.Sonic;
import com.openggf.tools.Sonic3kObjectProfile;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TestS3kMgzTriggerPlatformObject {

    @Test
    void registryCreatesMgzTriggerPlatformInstance() {
        Sonic3kLevelTriggerManager.reset();
        ObjectInstance instance = new Sonic3kObjectRegistry().create(
                new ObjectSpawn(0x1200, 0x0600, Sonic3kObjectIds.MGZ_TRIGGER_PLATFORM, 0x00, 0x00, false, 0));
        assertInstanceOf(MGZTriggerPlatformObjectInstance.class, instance);
    }

    @Test
    void horizontalSubtypeUsesWideFullSolidHitbox() {
        Sonic3kLevelTriggerManager.reset();
        MGZTriggerPlatformObjectInstance instance = new MGZTriggerPlatformObjectInstance(
                new ObjectSpawn(0x1200, 0x0600, Sonic3kObjectIds.MGZ_TRIGGER_PLATFORM, 0x00, 0x00, false, 0));

        SolidObjectParams params = instance.getSolidParams();
        assertEquals(0x4B, params.halfWidth());
        assertEquals(0x1E, params.airHalfHeight());
        assertEquals(0x1F, params.groundHalfHeight());
        assertTrue(instance.usesInclusiveRightEdge(),
                "SolidObjectFull retains the exact d1*2 right edge");
        assertTrue(instance.airborneStaleStandingBitReturnsNoContact(null),
                "SolidObjectFull must return before new contact for an airborne stale rider");
        assertEquals(instance.getX(), instance.tailCallD4(instance.getX() + 8),
                "SolidObjectFull receives the trigger platform's post-move X as d4");
        assertEquals(0x0003, instance.romObjectCodePointerHighWord());
        assertEquals(5, instance.getPriorityBucket());
    }

    @Test
    void horizontalSubtypeSlidesRightAndDeletesAfterSixtyFourFrames() {
        Sonic3kLevelTriggerManager.reset();
        MGZTriggerPlatformObjectInstance instance = new MGZTriggerPlatformObjectInstance(
                new ObjectSpawn(0x1200, 0x0600, Sonic3kObjectIds.MGZ_TRIGGER_PLATFORM, 0x03, 0x00, false, 0));

        for (int frame = 0; frame < 8; frame++) {
            instance.update(frame, null);
        }
        assertEquals(0x1200, instance.getX(), "Object must wait for its trigger");

        Sonic3kLevelTriggerManager.setAll(3);
        instance.update(8, null);
        assertEquals(0x1202, instance.getX(),
                "Horizontal movement must begin on the pass that observes the trigger");
        for (int frame = 9; frame < 72; frame++) {
            instance.update(frame, null);
        }

        assertEquals(0x1200 + (64 * 2), instance.getX());
        assertTrue(instance.isDestroyed(), "Horizontal variant should delete when its timer expires");
    }

    @Test
    void verticalSubtypeWaitsForTriggerThenMovesOnePixelPerFrame() {
        Sonic3kLevelTriggerManager.reset();
        MGZTriggerPlatformObjectInstance instance = new MGZTriggerPlatformObjectInstance(
                new ObjectSpawn(0x1200, 0x0600, Sonic3kObjectIds.MGZ_TRIGGER_PLATFORM, 0x10, 0x00, false, 0));

        instance.update(0, null);
        assertEquals(0x0600, instance.getY());

        Sonic3kLevelTriggerManager.setBit(0, 0);
        instance.update(1, null);
        assertEquals(0x0600, instance.getY(),
                "A later-slot vertical trigger becomes visible on the following pass");
        for (int frame = 2; frame < 66; frame++) {
            instance.update(frame, null);
        }

        assertEquals(0x0600 + 0x40, instance.getY());
        assertFalse(instance.isDestroyed(), "Vertical variant stays in place after moving");
    }

    @Test
    void verticalPlatformsConsumeTunnelbotReleaseDuringTheCurrentPass() {
        Sonic3kLevelTriggerManager.reset();
        var fast = new MGZTriggerPlatformObjectInstance(
                new ObjectSpawn(0x1200, 0x0600, Sonic3kObjectIds.MGZ_TRIGGER_PLATFORM, 0x28, 0, false, 0));
        var slow = new MGZTriggerPlatformObjectInstance(
                new ObjectSpawn(0x1240, 0x0600, Sonic3kObjectIds.MGZ_TRIGGER_PLATFORM, 0x18, 0, false, 0));

        // Tunnelbot_SetTriggerAndDelete publishes $FF before either platform dispatch.
        Sonic3kLevelTriggerManager.setAll(8);
        fast.update(0, null);
        slow.update(0, null);

        assertEquals(0x0602, fast.getY());
        assertEquals(0x0601, slow.getY());
    }

    @Test
    void triggeredVerticalSubtypeStartsAtFinalTravelPosition() {
        Sonic3kLevelTriggerManager.reset();
        Sonic3kLevelTriggerManager.setAll(5);

        MGZTriggerPlatformObjectInstance instance = new MGZTriggerPlatformObjectInstance(
                new ObjectSpawn(0x1200, 0x0600, Sonic3kObjectIds.MGZ_TRIGGER_PLATFORM, 0x25, 0x01, false, 0));

        assertEquals(0x0600 - 0x80, instance.getY());
    }

    @Test
    void fastVerticalSubtypeObservesEarlierDashTriggerSlotImmediately() {
        Sonic3kLevelTriggerManager.reset();
        MGZTriggerPlatformObjectInstance platform = new MGZTriggerPlatformObjectInstance(
                new ObjectSpawn(0x34A0, 0x0694, Sonic3kObjectIds.MGZ_TRIGGER_PLATFORM,
                        0x2A, 0x00, false, 0));
        MGZDashTriggerObjectInstance dash = new MGZDashTriggerObjectInstance(
                new ObjectSpawn(0x34D0, 0x0700, Sonic3kObjectIds.MGZ_DASH_TRIGGER,
                        0x0A, 0x00, false, 0));
        platform.setSlotIndex(12);
        dash.setSlotIndex(11);
        ObjectServices services = mock(ObjectServices.class);
        ObjectManager objectManager = mock(ObjectManager.class);
        when(services.objectManager()).thenReturn(objectManager);
        when(objectManager.activeObjectsOfType(MGZDashTriggerObjectInstance.class))
                .thenReturn(List.of(dash));
        platform.setServices(services);

        Sonic3kLevelTriggerManager.setAll(0x0A);
        platform.update(0, null);

        assertEquals(0x0696, platform.getY(),
                "The later fast platform must see the earlier native trigger write in the same pass");
    }

    @Test
    void slowVerticalSubtypeConsumesEarlierDashTriggerWriteImmediately() {
        Sonic3kLevelTriggerManager.reset();
        MGZTriggerPlatformObjectInstance platform = new MGZTriggerPlatformObjectInstance(
                new ObjectSpawn(0x34A0, 0x0694, Sonic3kObjectIds.MGZ_TRIGGER_PLATFORM,
                        0x1A, 0x01, false, 0));
        MGZDashTriggerObjectInstance dash = new MGZDashTriggerObjectInstance(
                new ObjectSpawn(0x34D0, 0x0700, Sonic3kObjectIds.MGZ_DASH_TRIGGER,
                        0x0A, 0x00, false, 0));
        platform.setSlotIndex(12);
        dash.setSlotIndex(11);
        ObjectServices services = mock(ObjectServices.class);
        ObjectManager objectManager = mock(ObjectManager.class);
        when(services.objectManager()).thenReturn(objectManager);
        when(objectManager.activeObjectsOfType(MGZDashTriggerObjectInstance.class))
                .thenReturn(List.of(dash));
        platform.setServices(services);

        Sonic3kLevelTriggerManager.setBit(0x0A, 0);
        platform.update(0, null);

        assertEquals(0x0693, platform.getY(),
                "The slow platform consumes the earlier dash slot write before moving");
    }

    @Test
    void slowVerticalSubtypeConsumesPriorPassWriteFromLaterDashTriggerSlot() {
        Sonic3kLevelTriggerManager.reset();
        MGZTriggerPlatformObjectInstance platform = new MGZTriggerPlatformObjectInstance(
                new ObjectSpawn(0x09C0, 0x0E54, Sonic3kObjectIds.MGZ_TRIGGER_PLATFORM,
                        0x14, 0x01, false, 0));
        MGZDashTriggerObjectInstance dash = new MGZDashTriggerObjectInstance(
                new ObjectSpawn(0x0950, 0x0E04, Sonic3kObjectIds.MGZ_DASH_TRIGGER,
                        0x04, 0x00, false, 0));
        platform.setSlotIndex(6);
        dash.setSlotIndex(11);
        ObjectServices services = mock(ObjectServices.class);
        ObjectManager objectManager = mock(ObjectManager.class);
        when(services.objectManager()).thenReturn(objectManager);
        when(objectManager.activeObjectsOfType(MGZDashTriggerObjectInstance.class))
                .thenReturn(List.of(dash));
        platform.setServices(services);

        // The later dash slot published this byte on the preceding ExecuteObjects
        // pass; the earlier platform slot must consume it immediately now.
        Sonic3kLevelTriggerManager.setAll(0x04);
        platform.update(0, null);

        assertEquals(0x0E53, platform.getY());
    }

    @Test
    void movingVerticalPlatformClearsPushWhenPlayerLeavesItsSide() {
        Sonic3kLevelTriggerManager.reset();
        var configuration = SonicConfigurationService.createStandalone();
        var camera = new Camera(configuration);
        camera.setX((short) 0x1160);
        camera.setY((short) 0x0600);
        var services = new TestObjectServices().withConfiguration(configuration).withCamera(camera)
                .withGameModule(new Sonic3kGameModule());
        var manager = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0,
                null, null, null, camera, services);
        services.withDirectObjectManager(manager);
        manager.reset(camera.getX());
        var platform = manager.createDynamicObjectAtSlot(() -> new MGZTriggerPlatformObjectInstance(
                new ObjectSpawn(0x122B, 0x0610, Sonic3kObjectIds.MGZ_TRIGGER_PLATFORM,
                        0x28, 0, false, 0)), 9);

        var player = SolidContactActorFixture.construct(() -> new Knuckles("knuckles", (short) 0, (short) 0));
        player.setAir(false);
        player.setDirection(Direction.LEFT);
        player.setCentreX((short) 0x1200);
        player.setCentreY((short) 0x065F);
        player.setXSpeed((short) -0x9B);
        player.setGSpeed((short) -0x9C);
        Sonic3kLevelTriggerManager.setAll(8);
        manager.refreshPostCameraRenderState();

        manager.update(camera.getX(), player, List.of(), 1, false, true, true);
        assertTrue(player.getPushing(), "The edge establishes Push on the first contact");
        assertEquals(0x0612, platform.getY());

        player.setCentreX((short) 0x11FF);
        manager.update(camera.getX(), player, List.of(), 2, false, true, true);
        assertEquals(0x0614, platform.getY());
        assertFalse(player.getPushing(), "The moving slot must release its previous Push bit on the miss");
        assertEquals(0x11FF, player.getCentreX());
        assertEquals(-0x9B, player.getXSpeed());
        assertEquals(-0x9C, player.getGSpeed());
    }

    @Test
    void sideContactBeforeLandingWaitsForTheFollowingPass() {
        assertPushOrder(5, 8, false);
    }

    @Test
    void sideContactAfterLandingPushesOnTheSamePass() {
        assertPushOrder(7, 5, true);
    }

    private void assertPushOrder(int sideSlot, int landingSlot, boolean pushesOnLanding) {
        Sonic3kLevelTriggerManager.reset();
        var configuration = SonicConfigurationService.createStandalone();
        var camera = new Camera(configuration);
        camera.setX((short) 0x1C93);
        camera.setY((short) 0x02A0);
        var module = new Sonic3kGameModule();
        var services = new TestObjectServices().withConfiguration(configuration).withCamera(camera)
                .withGameModule(module);
        var manager = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0,
                null, null, null, camera, services);
        services.withDirectObjectManager(manager);
        manager.reset(camera.getX());
        manager.createDynamicObjectAtSlot(() -> new MGZTriggerPlatformObjectInstance(
                new ObjectSpawn(0x1CE0, 0x0314, Sonic3kObjectIds.MGZ_TRIGGER_PLATFORM,
                        0x24, 0, false, 132)), sideSlot);
        var landing = manager.createDynamicObjectAtSlot(() -> new MGZTriggerPlatformObjectInstance(
                new ObjectSpawn(0x1D20, 0x0354, Sonic3kObjectIds.MGZ_TRIGGER_PLATFORM,
                        0x14, 0, false, 133)), landingSlot);

        var player = SolidContactActorFixture.construct(() -> new Sonic("sonic", (short) 0, (short) 0));
        player.setCentreX((short) 0x1D0B);
        player.setAir(true);
        player.setRolling(true);
        player.setCentreY((short) 0x0305);
        player.setDirection(Direction.LEFT);
        player.setXSpeed((short) -0x30);
        player.setYSpeed((short) 0x03F0);

        manager.refreshPostCameraRenderState();

        // loc_346BE calls SolidObjectFull exactly once at each platform's slot
        // (sonic3k.asm:71061-71070). Only the later side check sees a grounded Sonic.
        manager.update(camera.getX(), player, List.of(), 1, false, true, true);

        assertTrue(manager.isRidingObject(player, landing), "Sonic must land on the slower platform");
        assertEquals(pushesOnLanding, player.getPushing());
        manager.update(camera.getX(), player, List.of(), 2, false, true, true);
        assertTrue(player.getPushing());
    }

    @Test
    void artRegistryProvidesMgzTriggerPlatformSheet() {
        LevelArtEntry entry = findLevelEntry(Sonic3kPlcArtRegistry.getPlan(0x02, 0).levelArt(),
                Sonic3kObjectArtKeys.MGZ_TRIGGER_PLATFORM);

        assertEquals(Sonic3kConstants.MAP_MGZ_TRIGGER_PLATFORM_ADDR, entry.mappingAddr());
        assertEquals(1, entry.artTileBase());
        assertEquals(2, entry.palette());
    }

    @Test
    void profileMarksMgzTriggerPlatformImplemented() {
        Sonic3kObjectProfile profile = new Sonic3kObjectProfile();
        assertTrue(profile.getImplementedIds().contains(Sonic3kObjectIds.MGZ_TRIGGER_PLATFORM));
    }

    private static LevelArtEntry findLevelEntry(List<LevelArtEntry> entries, String key) {
        return entries.stream()
                .filter(entry -> key.equals(entry.key()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Missing art entry: " + key));
    }
}
