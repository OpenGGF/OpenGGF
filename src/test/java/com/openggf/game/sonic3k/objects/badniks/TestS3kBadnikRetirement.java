package com.openggf.game.sonic3k.objects.badniks;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.objects.Sonic3kObjectRegistry;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TestS3kBadnikRetirement {
    @Test
    void mantisHeadStopsDrawingBeforeItsSlotIsReusable() {
        var manager = createManager(new Camera(SonicConfigurationService.createStandalone()));
        var spawn = new ObjectSpawn(128, 128, Sonic3kObjectIds.MANTIS, 0, 0, false, 0);
        var body = manager.createDynamicObject(() -> new MantisBadnikInstance(spawn));
        AbstractObjectInstance.updateCameraBounds(0, 0, 320, 224, 0);
        try {
            body.update(0, null);
            body.refreshPostCameraRenderState();
            body.update(1, null);
            body.update(2, null);
            var head = manager.getActiveObjects().stream().filter(o -> o != body).findFirst().orElseThrow();
            head.update(2, null);
            body.setDestroyed(true);
            body.onUnload();
            head.update(3, null);
            assertFalse(head.isDestroyed());
            head.appendRenderCommands(new java.util.ArrayList<>());
            head.update(4, null);
            assertTrue(head.isDestroyed());
        } finally {
            AbstractObjectInstance.resetCameraBoundsForTests();
        }
    }

    @Test
    void skorpTailStopsHurtingBeforeItFreesItsSlots() {
        var manager = createManager(new Camera(SonicConfigurationService.createStandalone()));
        // SKL uses the same ID as S3's Blastoid.
        var spawn = new ObjectSpawn(128, 128, Sonic3kObjectIds.BLASTOID, 1, 0, false, 0);
        var body = manager.createDynamicObject(() -> new SkorpBadnikInstance(spawn));
        AbstractObjectInstance.updateCameraBounds(0, 0, 320, 224, 0);
        try {
            body.update(0, null);
            body.refreshPostCameraRenderState();
            body.update(1, null);
            body.update(2, null);
            var links = manager.activeObjectsOfType(SkorpBadnikInstance.Tail.class);
            assertEquals(6, links.size());
            for (var link : links) link.update(2, null);
            assertEquals(1, links.stream().filter(link -> link.getCollisionFlags() != 0).count());
            manager.removeDynamicObject(body);
            for (var link : links) {
                link.update(3, null);
                assertFalse(link.isDestroyed());
                assertEquals(0, link.getCollisionFlags());
                assertFalse(link.publishesTouchResponseListEntryThisFrame());
                link.update(4, null);
                assertTrue(link.isDestroyed());
            }
        } finally {
            AbstractObjectInstance.resetCameraBoundsForTests();
        }
    }

    @Test
    void penguinatorRestoresItsEntryBeforeStartingPatrolEvenAfterRewind() {
        var camera = new Camera(SonicConfigurationService.createStandalone());
        var manager = createManager(camera);
        var spawn = new ObjectSpawn(320 + 0x20, 128, Sonic3kObjectIds.PENGUINATOR, 0, 0, false, 0);
        var body = manager.createDynamicObject(() -> new PenguinatorBadnikInstance(spawn));
        try {
            manager.update(0, null, List.of(), 0, false);
            manager.refreshPostCameraRenderState();
            manager.update(0, null, List.of(), 1, false);
            assertEquals(0, body.getCollisionFlags());

            // Only the shaken sprite pass sees the placeholder's leftmost pixel.
            camera.setShakeOffsets(1, 0);
            manager.refreshPostCameraRenderState();
            camera.setShakeOffsets(0, 0);
            var rewind = manager.rewindSnapshottable();
            var visible = rewind.capture();
            manager.setRewindInPlaceRestoreEnabledForTest(false);
            for (int pass = 0; pass < 2; pass++) {
                if (pass != 0) rewind.restore(visible);
                var enemy = manager.activeObjectsOfType(PenguinatorBadnikInstance.class).getFirst();
                manager.update(0, null, List.of(), 2, false);
                assertFalse(enemy.publishesTouchResponseListEntryThisFrame());
                assertEquals(0, enemy.getCollisionFlags(), "restoring the caller has no touch response");
                manager.refreshPostCameraRenderState();
                manager.update(0, null, List.of(), 3, false);
                assertTrue(enemy.publishesTouchResponseListEntryThisFrame());
                assertEquals(0x1A, enemy.getCollisionFlags());
                assertEquals(spawn.x(), enemy.getX(), "initialization has no acceleration");
                manager.update(0, null, List.of(), 4, false);
                assertEquals(spawn.x() - 1, enemy.getX(), "first leftward patrol step");
            }
        } finally {
            AbstractObjectInstance.resetCameraBoundsForTests();
        }
    }

    private ObjectManager createManager(Camera camera) {
        var services = new TestObjectServices().withCamera(camera).withGameModule(new Sonic3kGameModule());
        var manager = new ObjectManager(List.of(), new Sonic3kObjectRegistry(),
                0, null, null, null, camera, services);
        services.withDirectObjectManager(manager);
        manager.reset(0);
        return manager;
    }

    @Test
    void activePairAndWaitingBodyRetireOnDifferentDispatches() {
        var camera = new Camera(SonicConfigurationService.createStandalone());
        var manager = createManager(camera);
        var spawn = new ObjectSpawn(128, 128, Sonic3kObjectIds.TECHNOSQUEEK, 0, 0, false, 0);
        var body = manager.createDynamicObject(() -> new TechnoSqueekBadnikInstance(spawn));
        AbstractObjectInstance.updateCameraBounds(0, 0, 320, 224, 0);
        try {
            body.update(0, null);
            body.refreshPostCameraRenderState();
            body.update(1, null);
            body.update(2, null);
            var child = body.attachment();
            assertNotNull(child);
            child.update(2, null);
            assertNotEquals(0, body.getCollisionFlags());

            var waiting = manager.createDynamicObject(() -> new TechnoSqueekBadnikInstance(spawn));
            camera.setX((short) 0x400);
            AbstractObjectInstance.updateCameraBounds(0x400, 0, 0x540, 224, 0);
            waiting.update(3, null);
            assertTrue(waiting.isDestroyed());
            body.update(3, null);
            child.update(3, null);
            assertFalse(body.isDestroyed());
            assertFalse(child.isDestroyed());
            assertEquals(0, body.getCollisionFlags());
            body.update(4, null);
            child.update(4, null);
            assertTrue(body.isDestroyed());
            assertTrue(child.isDestroyed());
        } finally {
            AbstractObjectInstance.resetCameraBoundsForTests();
        }
    }
}
