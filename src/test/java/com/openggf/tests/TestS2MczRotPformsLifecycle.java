package com.openggf.tests;

import com.openggf.game.GameServices;
import com.openggf.game.sonic2.objects.MCZRotPformsObjectInstance;
import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.game.sonic2.scroll.Sonic2ZoneConstants;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.sprites.NativePositionOps;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Collection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

@RequiresRom(SonicGame.SONIC_2)
class TestS2MczRotPformsLifecycle {
    private static SharedLevel sharedLevel;

    private HeadlessTestFixture fixture;

    @BeforeAll
    static void loadLevel() throws Exception {
        sharedLevel = SharedLevel.load(SonicGame.SONIC_2, Sonic2ZoneConstants.ZONE_MCZ, 0);
    }

    @AfterAll
    static void cleanup() {
        if (sharedLevel != null) {
            sharedLevel.dispose();
        }
    }

    @BeforeEach
    void setUp() {
        fixture = HeadlessTestFixture.builder()
                .withSharedLevel(sharedLevel)
                .build();
    }

    @Test
    void subtype18SpawnsChildrenAfterObjectManagerServicesAreAvailable() {
        ObjectManager objectManager = GameServices.level().getObjectManager();
        assertNotNull(objectManager, "MCZ ObjectManager should be available");

        ObjectSpawn parentSpawn = objectManager.getAllSpawns().stream()
                .filter(spawn -> spawn.objectId() == Sonic2ObjectIds.MCZ_ROT_PFORMS)
                .filter(spawn -> spawn.subtype() == 0x18)
                .findFirst()
                .orElseThrow(() -> new AssertionError("MCZ should contain subtype 0x18 rotating platform parent"));

        GameServices.camera().setX((short) Math.max(0, parentSpawn.x() - 160));
        GameServices.camera().setY((short) Math.max(0, parentSpawn.y() - 96));
        objectManager.reset(GameServices.camera().getX());

        fixture.stepIdleFrames(1);

        Collection<ObjectInstance> activeObjects = objectManager.getActiveObjects();
        boolean xFlip = (parentSpawn.renderFlags() & 0x01) != 0;
        int rightChildSubtype = xFlip ? 0x0C : 0x06;
        int leftChildSubtype = xFlip ? 0x06 : 0x0C;
        assertTrue(hasLiveRotPformAt(activeObjects, parentSpawn.x() + 0x40, parentSpawn.y() + 0x40, rightChildSubtype),
                () -> "Subtype 0x18 should spawn child 1 at +64,+64 with the ROM subtype selected by x-flip. "
                        + describeRotPforms(activeObjects));
        assertTrue(hasLiveRotPformAt(activeObjects, parentSpawn.x() - 0x40, parentSpawn.y() + 0x40, leftChildSubtype),
                () -> "Subtype 0x18 should spawn child 2 at -64,+64 with the ROM subtype selected by x-flip. "
                        + describeRotPforms(activeObjects));
    }

    @Test
    void crateCarriesItsRiderOnlyWithThePublishedRenderBit() {
        var camera = GameServices.camera();
        var objects = GameServices.level().getObjectManager();
        var rider = fixture.sprite();
        int crateX = 0x200;
        int crateY = 0x300;
        int offscreenCameraY = crateY - camera.getHeight() - 32;
        camera.setX((short) (crateX - 160));
        camera.setY((short) offscreenCameraY);
        objects.reset(camera.getX());

        // Subtype 0 starts by moving straight down at one pixel per pass.
        var crate = new MCZRotPformsObjectInstance(
                new ObjectSpawn(crateX, crateY, Sonic2ObjectIds.MCZ_ROT_PFORMS, 0, 0, false, crateY),
                "Crate");
        objects.addDynamicObject(crate);
        objects.update(camera.getX(), rider, List.of(), 0, false, true, true);
        assertEquals(crateY, crate.getY());
        objects.refreshPostCameraRenderState();
        assertFalse(crate.isWithinSolidContactBounds(), "the lower render boundary is exclusive");

        int seatOffset = crate.getSolidParams().groundHalfHeight() + rider.getYRadius();
        NativePositionOps.writeXPosPreserveSubpixel(rider, crateX);
        NativePositionOps.writeYPosPreserveSubpixel(rider, crateY - seatOffset);
        objects.forceRidingObjectForBootstrap(rider, crate);

        // Move the camera into range without publishing a new BuildSprites bit.
        camera.setY((short) (offscreenCameraY + 2));
        objects.update(camera.getX(), rider, List.of(), 1, false, true, true);
        assertEquals(crateY + 1, crate.getY(), "off-screen crates still move");
        assertEquals(crateY - seatOffset, rider.getCentreY(), "carry waits for a published render bit");
        assertSame(crate, objects.getRidingObject(rider));
        assertTrue(objects.hasObjectStandingBit(rider, crate));
        assertTrue(rider.isOnObject());

        objects.refreshPostCameraRenderState();
        assertTrue(crate.isWithinSolidContactBounds());
        objects.update(camera.getX(), rider, List.of(), 2, false, true, true);
        assertEquals(crateY + 2, crate.getY());
        assertEquals(crate.getY() - seatOffset, rider.getCentreY(),
                "the admitted call seats the rider at the post-move height");
        assertSame(crate, objects.getRidingObject(rider));
    }

    private static boolean hasLiveRotPformAt(Collection<ObjectInstance> objects, int x, int y, int subtype) {
        return objects.stream()
                .filter(object -> !object.isDestroyed())
                .map(ObjectInstance::getSpawn)
                .anyMatch(spawn -> spawn.objectId() == Sonic2ObjectIds.MCZ_ROT_PFORMS
                        && spawn.x() == x
                        && spawn.y() == y
                        && spawn.subtype() == subtype);
    }

    private static String describeRotPforms(Collection<ObjectInstance> objects) {
        return objects.stream()
                .filter(object -> object.getSpawn().objectId() == Sonic2ObjectIds.MCZ_ROT_PFORMS)
                .map(object -> {
                    ObjectSpawn spawn = object.getSpawn();
                    return String.format("Obj6A{x=%d,y=%d,sub=0x%02X,destroyed=%s}",
                            spawn.x(), spawn.y(), spawn.subtype(), object.isDestroyed());
                })
                .toList()
                .toString();
    }
}
