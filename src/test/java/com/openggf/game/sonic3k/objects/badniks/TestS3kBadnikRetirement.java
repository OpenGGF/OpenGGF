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
