package com.openggf.game.sonic2.objects.badniks;

import com.openggf.camera.Camera;
import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestObj98ProjectileLifetime {
    @Test
    void turtloidShotRetainsItsLoadBitUntilTheFirstDisplay() {
        var camera = new Camera();
        var services = new TestObjectServices().withCamera(camera).withIsolatedObjectManager();
        var manager = services.objectManager();
        var spawn = new ObjectSpawn(0x144, 0x80, Sonic2ObjectIds.PROJECTILE, 0, 0, false, 0);
        var shot = new BadnikProjectileInstance(spawn, BadnikProjectileInstance.ProjectileType.TURTLOID_SHOT,
                spawn.x(), spawn.y(), -0x100, 0, false, false);
        shot.setServices(services);
        manager.addDynamicObject(shot);
        shot.update(0, null);
        manager.refreshPostCameraRenderState();
        assertTrue(shot.isWithinSolidContactBounds(), "the init pass submitted no native display");

        shot.update(1, null);
        assertFalse(shot.isDestroyed());
        assertEquals(0x143, shot.getX());
        manager.refreshPostCameraRenderState();
        assertTrue(shot.isWithinSolidContactBounds(), "the first move enters the native render extent");
    }

    @ParameterizedTest
    @CsvSource({
            "ASTERON_SPIKE, 4", "CLUCKER_SHOT, 4", "COCONUT, 8", "NEBULA_BOMB, 8",
            "REXON_FIREBALL, 4", "SPINY_SPIKE, 4", "TURTLOID_SHOT, 4"
    })
    void offscreenBitDeletesBeforeMovement(BadnikProjectileInstance.ProjectileType type, int width) {
        var spawn = new ObjectSpawn(0x140, 0x80, Sonic2ObjectIds.PROJECTILE, 0, 0, false, 0);
        var shot = new BadnikProjectileInstance(spawn, type, spawn.x(), spawn.y(), 0x100, 0, false, false);
        shot.deferFirstMovementForLoadSubObjectInit();
        shot.restoreRewindState(shot.captureRewindState().withRenderFlagOnScreen(true, false));
        shot.update(0, null);
        assertEquals(width, shot.getOnScreenHalfWidth());
        assertEquals(0x140, shot.getX());
        shot.update(1, null);
        assertFalse(shot.isDestroyed(), "LoadSubObject sets the initial on-screen bit");
        assertEquals(0x141, shot.getX());

        shot.restoreRewindState(shot.captureRewindState().withRenderFlagOnScreen(true, false));
        shot.update(2, null);
        assertEquals(0x141, shot.getX());
        assertTrue(shot.isDestroyed());
        assertFalse(shot.isDestroyedRespawnable());
    }
}
