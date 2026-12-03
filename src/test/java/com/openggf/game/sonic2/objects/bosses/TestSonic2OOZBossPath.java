package com.openggf.game.sonic2.objects.bosses;

import com.openggf.game.GameStateManager;
import com.openggf.game.sonic2.Sonic2ObjectArtKeys;
import com.openggf.game.sonic2.Sonic2PlcArtRegistry;
import com.openggf.game.sonic2.constants.Sonic2Constants;
import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.game.sonic2.objects.Sonic2ObjectRegistry;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestSonic2OOZBossPath {

    @Test
    void registryCreatesObj55OozBoss() {
        Sonic2ObjectRegistry registry = new Sonic2ObjectRegistry();

        assertEquals(0x55, Sonic2ObjectIds.OOZ_BOSS);
        assertTrue(registry.hasRegisteredFactory(Sonic2ObjectIds.OOZ_BOSS));

        ObjectInstance instance = registry.create(new ObjectSpawn(
                0, 0, Sonic2ObjectIds.OOZ_BOSS, 0, 0, false, 0));

        assertInstanceOf(Sonic2OOZBossInstance.class, instance);
    }

    @Test
    void plcRegistryMapsOozBossArtToObj55Sheet() {
        Sonic2PlcArtRegistry.ArtRegistration registration =
                Sonic2PlcArtRegistry.lookup(Sonic2Constants.ART_NEM_OOZ_BOSS_ADDR);

        assertNotNull(registration);
        assertEquals(Sonic2ObjectArtKeys.OOZ_BOSS, registration.key());
    }

    @Test
    void mainVehicleInitialStateMatchesObj55MainInit() {
        Sonic2OOZBossInstance boss = new Sonic2OOZBossInstance(new ObjectSpawn(
                0, 0, Sonic2ObjectIds.OOZ_BOSS, 0, 0, false, 0));
        boss.setServices(new TestObjectServices());

        assertEquals(0, boss.getCollisionFlags());
        boss.update(0, null);

        // Obj55_Init returns with the main vehicle selected and its move pending.
        assertEquals(0x02, boss.getBossSubtypeForTesting());
        assertEquals(0, boss.getState().routineSecondary);
        assertEquals(0, boss.getState().y);
        assertEquals(0xCF, boss.getCollisionFlags());
        boss.update(1, null);

        assertEquals(0x2940, boss.getState().x);
        assertEquals(0x02D0, boss.getState().y);
        assertEquals(0x02, boss.getBossSubtypeForTesting());
        assertEquals(0x02, boss.getState().routineSecondary);
        assertEquals(-0x80, boss.getState().yVel);
        assertEquals(8, boss.getState().hitCount);
        assertEquals(8, boss.getMainFrameForTesting());
        assertEquals(1, boss.getChildSpriteCountForTesting());
        assertEquals(0, boss.getStatusForTesting());
        assertEquals(0xCF, boss.getCollisionFlags());
    }

    @Test
    void mainSurfaceWaitsUntilBossYHighWordDropsBelowSurfaceTarget() {
        Sonic2OOZBossInstance boss = new Sonic2OOZBossInstance(new ObjectSpawn(
                0, 0, Sonic2ObjectIds.OOZ_BOSS, 0, 0, false, 0));
        boss.setServices(new TestObjectServices());

        // Run Obj55_Init and Obj55_Main_Init before seeding the surface-rise state.
        boss.update(0, null);
        boss.update(1, null);

        boss.getState().yFixed = 0x0291_0000;
        boss.getState().y = 0x0291;
        boss.getState().yVel = -0x80;

        boss.update(2, null);

        assertEquals(0x02, boss.getState().routineSecondary);
        assertEquals(0x0290_8000, boss.getState().yFixed);

        boss.update(3, null);
        assertEquals(0x02, boss.getState().routineSecondary);
        assertEquals(0x0290_0000, boss.getState().yFixed);

        boss.update(4, null);
        assertEquals(0x04, boss.getState().routineSecondary);
        assertEquals(0x0290_8000, boss.getState().yFixed);
    }

    @Test
    void mainDiveWaitsUntilBossYHighWordDropsBelowPeakTargetBeforeFalling() {
        Sonic2OOZBossInstance boss = new Sonic2OOZBossInstance(new ObjectSpawn(
                0, 0, Sonic2ObjectIds.OOZ_BOSS, 0, 0, false, 0));
        boss.setServices(new TestObjectServices());
        boss.update(0, null);

        boss.getState().routineSecondary = 0x06;
        boss.getState().yFixed = 0x028C_4000;
        boss.getState().y = 0x028C;
        boss.getState().yVel = -0x40;

        boss.update(1, null);

        assertEquals(0x06, boss.getState().routineSecondary);
        assertEquals(-0x40, boss.getState().yVel);
        assertEquals(0, boss.getStatusForTesting());
        assertEquals(0x028C_0000, boss.getState().yFixed);

        boss.update(2, null);

        assertEquals(0x06, boss.getState().routineSecondary);
        assertEquals(0x80, boss.getState().yVel);
        assertEquals(0x40, boss.getStatusForTesting());
        assertEquals(0x028C_C000, boss.getState().yFixed);
    }

    @Test
    void mainVehicleResumesRetainedHitTimerAfterTheOtherPhases() {
        var boss = new Sonic2OOZBossInstance(new ObjectSpawn(
                0, 0, Sonic2ObjectIds.OOZ_BOSS, 0, 0, false, 0));
        boss.setServices(new TestObjectServices());
        var state = boss.getState();
        boss.update(0, null);
        boss.update(1, null);

        state.routineSecondary = 0x06;
        state.yFixed = 0x028B_8000;
        boss.update(2, null);
        boss.onPlayerAttack(null, null);
        for (int frame = 3; frame < 19; frame++) {
            boss.update(frame, null);
        }
        state.yFixed = 0x02CF_8000;
        boss.update(19, null);
        assertEquals(0x06, boss.getBossSubtypeForTesting());
        assertEquals(0x0F, state.invulnerabilityTimer);
        assertEquals(0, boss.getCollisionFlags());

        boss.update(20, null);
        assertEquals(0x0F, state.invulnerabilityTimer);
        state.sineCounter = 0xFD;
        boss.update(21, null);
        boss.update(22, null);
        assertEquals(0x04, boss.getBossSubtypeForTesting());
        assertEquals(0x0F, state.invulnerabilityTimer);

        state.routineSecondary = 0x08;
        state.yFixed = 0x02AF_8000;
        state.yVel = 0x80;
        boss.update(23, null);
        assertEquals(0x8A, boss.getCollisionFlags());
        boss.update(24, null);
        assertEquals(0xCF, boss.getCollisionFlags());
        assertEquals(0x0F, state.invulnerabilityTimer);
        boss.update(25, null);
        assertEquals(0x0F, state.invulnerabilityTimer);

        boss.onPlayerAttack(null, null);
        assertEquals(6, state.hitCount);
        assertEquals(0, boss.getCollisionFlags());
        boss.update(26, null);
        assertEquals(0x0E, state.invulnerabilityTimer);
        assertEquals(0, boss.getStatusForTesting());
        for (int frame = 27; frame < 41; frame++) {
            boss.update(frame, null);
        }
        assertEquals(0xCF, boss.getCollisionFlags());
        boss.onPlayerAttack(null, null);
        boss.update(41, null);
        assertEquals(5, state.hitCount);
        assertEquals(0x1F, state.invulnerabilityTimer);
        assertEquals(0x80, boss.getStatusForTesting());
    }

    @Test
    void lastHitStartsDefeatAtTheTailOfTheCurrentVehiclePass() {
        var boss = new Sonic2OOZBossInstance(new ObjectSpawn(
                0, 0, Sonic2ObjectIds.OOZ_BOSS, 0, 0, false, 0));
        boss.setServices(new TestObjectServices().withGameState(new GameStateManager()));
        var state = boss.getState();
        boss.update(0, null);
        boss.update(1, null);
        state.hitCount = 1;

        boss.onPlayerAttack(null, null);
        assertFalse(state.defeated);
        assertEquals(0, boss.getCollisionFlags());
        boss.update(2, null);

        assertTrue(state.defeated);
        assertEquals(0x02CF_8000, state.yFixed);
        setIntField(boss, "bossCountdown", 0x1E);
        boss.update(3, null);
        assertEquals(0x0B, boss.getMainFrameForTesting());
    }

    @Test
    void spikeChainTouchSamplesThePositionLeftByTheLastObjectPass() {
        var boss = new Sonic2OOZBossInstance(new ObjectSpawn(
                0x2940, 0x02D0, Sonic2ObjectIds.OOZ_BOSS, 0, 0, false, 0));
        boss.setServices(new TestObjectServices());
        setIntField(boss, "bossSubtype", 0x06);
        boss.update(0, null);
        boss.snapshotTouchResponseState();
        boss.snapshotPreUpdatePosition();
        boss.update(1, null);

        boss.snapshotTouchResponseState();

        assertEquals(boss.getX(), boss.getPreUpdateCollisionX());
        assertEquals(boss.getY(), boss.getPreUpdateCollisionY());
    }

    @Test
    void laserShooterRiseWaitsUntilBossYHighWordDropsBelowTopTarget() {
        Sonic2OOZBossInstance boss = new Sonic2OOZBossInstance(new ObjectSpawn(
                0, 0, Sonic2ObjectIds.OOZ_BOSS, 0, 0, false, 0));
        boss.setServices(new TestObjectServices());

        setIntField(boss, "bossSubtype", 0x04);
        boss.getState().routineSecondary = 0x00;
        boss.update(1, null);
        assertEquals(0x04, boss.getBossSubtypeForTesting());
        assertEquals(0x02, boss.getState().routineSecondary);

        boss.getState().yFixed = 0x0240_8000;
        boss.getState().y = 0x0240;
        boss.getState().yVel = -0x80;

        boss.update(2, null);

        assertEquals(0x02, boss.getState().routineSecondary);
        assertEquals(0x0240_0000, boss.getState().yFixed);
        assertEquals(-0x80, boss.getState().yVel);

        boss.update(3, null);

        assertEquals(0x04, boss.getState().routineSecondary);
        assertEquals(0x0240_8000, boss.getState().yFixed);
        assertEquals(0, boss.getState().yVel);
    }

    @Test
    void obj55RetainsBossYFractionAcrossSpikeLaserAndMainPhases() {
        Sonic2OOZBossInstance boss = new Sonic2OOZBossInstance(new ObjectSpawn(
                0, 0, Sonic2ObjectIds.OOZ_BOSS, 0, 0, false, 0));
        boss.setServices(new TestObjectServices());

        var state = boss.getState();
        state.yFixed = 0x02D0_4000;
        setIntField(boss, "bossSubtype", 0x06);
        boss.update(0, null);
        assertEquals(0x02A0_4000, state.yFixed);

        // The final orbit pass updates the display position while Boss_Y_pos holds.
        state.sineCounter = 0xFD;
        boss.update(1, null);
        assertEquals(0x02A0_4000, state.yFixed);
        assertEquals(0x04, boss.getBossSubtypeForTesting());

        boss.update(2, null);
        assertEquals(0x02B0_4000, state.yFixed);

        // The laser's last descent returns to the main vehicle init routine.
        state.routineSecondary = 0x08;
        state.yFixed = 0x02AF_C000;
        state.yVel = 0x80;
        boss.update(3, null);
        assertEquals(0x02B0_4000, state.yFixed);
        assertEquals(0x02, boss.getBossSubtypeForTesting());
        boss.update(4, null);
        assertEquals(0x02D0_4000, state.yFixed);
    }

    @Test
    void laserShooterInitKeepsTheSineCountLeftByThePreviousPhase() {
        // Obj55_LaserShooter_Init (s2.asm:68640-68671) has no boss_sine_count write.
        Sonic2OOZBossInstance boss = new Sonic2OOZBossInstance(new ObjectSpawn(
                0, 0, Sonic2ObjectIds.OOZ_BOSS, 0, 0, false, 0));
        boss.setServices(new TestObjectServices());
        setIntField(boss, "bossSubtype", 0x04);
        boss.getState().sineCounter = 0x5C;

        boss.update(0, null);
        assertEquals(0x5C, boss.getState().sineCounter);

        boss.update(1, null);
        assertEquals(0x5E, boss.getState().sineCounter);
    }

    @Test
    void laserInitializesInTheFiringPassFromTheParentsWindPosition() {
        var camera = new com.openggf.camera.Camera();
        camera.setX((short) 0x28C0);
        camera.setY((short) 0x01D8);
        var services = new TestObjectServices().withCamera(camera).withIsolatedObjectManager();
        Sonic2OOZBossInstance boss = services.objectManager().createDynamicObject(
                () -> new Sonic2OOZBossInstance(new ObjectSpawn(
                        0x2940, 0x0238, Sonic2ObjectIds.OOZ_BOSS, 0, 0, false, 0)));
        setIntField(boss, "bossSubtype", 0x04);
        setIntField(boss, "bossCountdown", 0x0238);
        var state = boss.getState();
        state.routineSecondary = 0x06;
        state.y = 0x0238;
        state.yFixed = 0x0238_0000;
        state.yVel = -0x80;
        state.sineCounter = 0x40;

        services.objectManager().update(0x28C0, null, java.util.List.of(), 0);

        Sonic2OOZBossInstance laser = services.objectManager().getActiveObjects().stream()
                .filter(object -> object.getSpawn().subtype() == 0x08)
                .map(Sonic2OOZBossInstance.class::cast).findFirst().orElseThrow();
        // Wind wrote x_pos/y_pos before the later slot ran Obj55_Laser_Init.
        assertEquals(boss.getX() - 0x20, laser.getX());
        assertEquals(boss.getY(), laser.getY());
        assertEquals(0xAF, laser.getCollisionFlags());
    }

    @Test
    void laserTouchUsesThePositionLeftByTheLastObjectPass() {
        Sonic2OOZBossInstance laser = new Sonic2OOZBossInstance(new ObjectSpawn(
                0x2940, 0x0210, Sonic2ObjectIds.OOZ_BOSS, 0x08, 0, false, 0));
        laser.setServices(new TestObjectServices());
        laser.update(0, null);
        assertEquals(0x2920, laser.getX());

        laser.snapshotTouchResponseState();
        laser.snapshotPreUpdatePosition();
        laser.update(1, null);
        assertEquals(0x291C, laser.getX());

        laser.snapshotTouchResponseState();
        assertEquals(0x291C, laser.getPreUpdateCollisionX());
        assertEquals(0x0210, laser.getPreUpdateCollisionY());
    }

    private static void setIntField(Object target, String fieldName, int value) {
        try {
            var field = target.getClass().getDeclaredField(fieldName);
            field.setAccessible(true);
            field.setInt(target, value);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Unable to set field " + fieldName, e);
        }
    }
}
