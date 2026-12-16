package com.openggf.game.sonic1.objects;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.sonic1.constants.Sonic1ObjectIds;
import com.openggf.game.sonic1.objects.badniks.Sonic1NewtronBadnikInstance;
import com.openggf.game.sonic1.objects.badniks.Sonic1NewtronMissileInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.StubObjectServices;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestSonic1GreenNewtron {
    private static final int X = 0x100;
    private static final int STEP = 19 + 1; // .fires (_anim/Newtron.asm:32-34)

    @Test
    void firesOnceOnTheUpdateAfterTheFourthFrameAppears() {
        var services = new StubObjectServices().withIsolatedObjectManager();
        var enemy = new Sonic1NewtronBadnikInstance(placement());
        enemy.setServices(services);
        var sonic = new TestPlayableSprite();
        sonic.setCentreX((short) (X - 127));

        for (int age = 0; age <= 3 * STEP; age++) {
            enemy.update(age, sonic);
            assertTrue(services.objectManager().getActiveObjects().isEmpty(), "early shot at age " + age);
        }
        for (int age = 3 * STEP + 1; age <= 7 * STEP; age++) {
            enemy.update(age, sonic);
            assertEquals(1, services.objectManager().getActiveObjects().size(), "shots at age " + age);
        }
        assertInstanceOf(Sonic1NewtronMissileInstance.class,
                services.objectManager().getActiveObjects().iterator().next());
    }

    @Test
    void deletesOnTheNextPassAfterAfRoutineAndKeepsThePlacementBlockedAcrossRewind() {
        var camera = new Camera(SonicConfigurationService.createStandalone());
        var manager = managerWith(camera, placement());
        var sonic = new TestPlayableSprite();
        sonic.setCentreX((short) (X - 127));
        var enemy = (Sonic1NewtronBadnikInstance) manager.getActiveObjects().iterator().next();
        int slot = enemy.getSlotIndex();

        for (int age = 0; age <= 7 * STEP; age++) {
            manager.update(0, sonic, List.of(), age);
            assertEquals(Sonic1ObjectIds.NEWTRON, manager.objectIdInSlot(slot), "lost parent at age " + age);
        }
        var rewind = manager.rewindSnapshottable();
        var pendingDelete = rewind.capture();
        manager.update(0, sonic, List.of(), 7 * STEP + 1);
        assertEquals(-1, manager.objectIdInSlot(slot));
        assertTrue(enemy.isDestroyed());
        assertFalse(enemy.isDestroyedRespawnable());

        rewind.restore(pendingDelete);
        assertEquals(Sonic1ObjectIds.NEWTRON, manager.objectIdInSlot(slot));
        manager.update(0, sonic, List.of(), 7 * STEP + 1);
        assertEquals(-1, manager.objectIdInSlot(slot));
        leaveAndReturn(camera, manager);
        assertFalse(manager.occupiedDynamicSlotIds().containsValue(Sonic1ObjectIds.NEWTRON));
    }

    @Test
    void leavingBeforeTheAnimationFinishesAllowsReentry() {
        var camera = new Camera(SonicConfigurationService.createStandalone());
        var manager = managerWith(camera, placement());
        var sonic = new TestPlayableSprite();
        sonic.setCentreX((short) (X - 127));
        manager.update(0, sonic, List.of(), 0);
        leaveAndReturn(camera, manager);
        assertTrue(manager.occupiedDynamicSlotIds().containsValue(Sonic1ObjectIds.NEWTRON));
    }

    private static void leaveAndReturn(Camera camera, ObjectManager manager) {
        for (int x = 0x80; x <= 0x300; x += 0x80) {
            camera.setX((short) x);
            manager.postCameraPlacementUpdate(x);
            manager.update(x, null, List.of(), x / 0x80);
        }
        assertFalse(manager.occupiedDynamicSlotIds().containsValue(Sonic1ObjectIds.NEWTRON));
        for (int x = 0x280; x >= 0; x -= 0x80) {
            camera.setX((short) x);
            manager.postCameraPlacementUpdate(x);
        }
    }

    @Test
    void missileInitializesEvenOffscreenThenDeletesBeforeMoving() {
        var camera = new Camera(SonicConfigurationService.createStandalone());
        var manager = managerWith(camera);
        var missile = new Sonic1NewtronMissileInstance(X, 0x300, 0x200, false);
        manager.addDynamicObject(missile);
        int slot = missile.getSlotIndex();
        assertEquals(0, missile.getCollisionFlags());

        manager.update(0, null, List.of(), 1);
        assertEquals(0x23, manager.objectIdInSlot(slot));
        assertEquals(X, missile.getX());
        assertEquals(0x87, missile.getCollisionFlags());
        manager.refreshPostCameraRenderState();

        camera.setY((short) 0x280);
        manager.update(0, null, List.of(), 2);
        assertEquals(-1, manager.objectIdInSlot(slot));
        assertEquals(X, missile.getX());
    }

    @Test
    void missileUsesTheLastSpritePassIncludingItsEightPixelEdgeAfterRewind() {
        var camera = new Camera(SonicConfigurationService.createStandalone());
        var manager = managerWith(camera);
        var missile = new Sonic1NewtronMissileInstance(X, 0x80, -0x200, true);
        manager.addDynamicObject(missile);
        int slot = missile.getSlotIndex();
        manager.update(0, null, List.of(), 1);
        assertEquals(X, missile.getX());
        camera.setX((short) (X + 8));
        manager.refreshPostCameraRenderState();
        var rewind = manager.rewindSnapshottable();
        var visible = rewind.capture();

        for (int pass = 0; pass < 2; pass++) {
            if (pass != 0) rewind.restore(visible);
            var shot = assertInstanceOf(Sonic1NewtronMissileInstance.class,
                    manager.getActiveObjects().iterator().next());
            camera.setX((short) (X + 40));
            manager.update(camera.getX(), null, List.of(), 2);
            assertEquals(0x23, manager.objectIdInSlot(slot));
            assertEquals(X - 2, shot.getX());
            camera.setX((short) (shot.getX() + 9));
            manager.refreshPostCameraRenderState();
            camera.setX((short) 0);
            manager.update(0, null, List.of(), 3);
            assertEquals(-1, manager.objectIdInSlot(slot));
            assertEquals(X - 2, shot.getX());
        }
    }

    private static ObjectManager managerWith(Camera camera, ObjectSpawn... spawns) {
        camera.resetState();
        var manager = new ObjectManager(List.of(spawns), new Sonic1ObjectRegistry(), 0,
                null, null, null, camera, new StubObjectServices() {
                    @Override public Camera camera() { return camera; }
                });
        manager.enableCounterBasedRespawn();
        manager.reset(0);
        return manager;
    }

    private static ObjectSpawn placement() {
        return new ObjectSpawn(X, 0x80, Sonic1ObjectIds.NEWTRON, 1, 0, true, 0x80);
    }
}
