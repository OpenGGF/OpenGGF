package com.openggf.game.sonic3k.objects;

import com.openggf.camera.Camera;
import com.openggf.game.rules.GameRules;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.game.sonic3k.objects.bosses.HczEndBossInstance;
import com.openggf.game.sonic3k.objects.bosses.HczEndBossEggCapsuleButton;
import com.openggf.game.sonic3k.objects.bosses.HczEndBossEggCapsuleInstance;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.SolidContact;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestHczEndBossInstance {
    @Test
    void cameraCallbackLeavesInitializationForTheNextObjectDispatch() throws Exception {
        TestObjectServices services = new TestObjectServices()
                .withConfiguration(SonicConfigurationService.createStandalone());
        HczEndBossInstance boss = ObjectConstructionContext.construct(services,
                () -> new HczEndBossInstance(new ObjectSpawn(0x4050, 0x0738, 0x9A, 0, 0, false, 0)));
        boss.setServices(services);
        int y = boss.getState().y;
        Method callback = HczEndBossInstance.class.getDeclaredMethod("onCameraLockComplete");
        callback.setAccessible(true);
        callback.invoke(boss);
        assertEquals(0, boss.getState().yVel,
                "HCZEndBoss_StartMain only replaces the code pointer; HCZEndBoss_Init runs next pass");
        assertEquals(y, boss.getState().y);
    }

    @Test
    void postRiseSwingUsesLiveVelocityAndRetainsPositionFraction() throws Exception {
        TestObjectServices services = new TestObjectServices()
                .withConfiguration(SonicConfigurationService.createStandalone());
        HczEndBossInstance boss = ObjectConstructionContext.construct(services,
                () -> new HczEndBossInstance(new ObjectSpawn(0x4050, 0x0758, 0x9A, 0, 0, false, 0)));
        boss.setServices(services);
        Field hover = HczEndBossInstance.class.getDeclaredField("hoverCentreY");
        hover.setAccessible(true);
        hover.setInt(boss, 0x0758);
        boss.getState().yFixed = 0x075AD000;
        boss.getState().yVel = -0x100;
        Method callback = HczEndBossInstance.class.getDeclaredMethod("onStRiseComplete");
        callback.setAccessible(true);
        callback.invoke(boss);
        assertEquals(0x0758D000, boss.getState().yFixed);
        assertEquals(-0x100, boss.getState().yVel);
        Method swing = HczEndBossInstance.class.getDeclaredMethod("updateSwingAndWait");
        swing.setAccessible(true);
        swing.invoke(boss);
        assertEquals(0x0757D000, boss.getState().yFixed,
                "the first Swing_UpAndDown reverses acceleration without replacing the live velocity");
        assertEquals(-0x100, boss.getState().yVel);
    }

    @Test
    void capsuleButtonRetainsItsSeparateSolidObjectFullGeometry() {
        HczEndBossEggCapsuleInstance capsule = new HczEndBossEggCapsuleInstance(0x4250, 0x07E0);
        HczEndBossEggCapsuleButton button = new HczEndBossEggCapsuleButton(
                capsule, 0x4250, 0x07BC);

        assertEquals(0x4250, button.getX());
        assertEquals(0x07BC, button.getY());
        assertEquals(0x1B, button.getSolidParams().halfWidth());
        assertEquals(4, button.getSolidParams().airHalfHeight());
        assertEquals(6, button.getSolidParams().groundHalfHeight());
    }

    @Test
    void capsuleResultsKeepTheExistingBodyRideWithoutCarryingSonic() {
        var services = new TestObjectServices().withIsolatedObjectManager();
        var manager = services.objectManager();
        var capsule = new HczEndBossEggCapsuleInstance(0x4250, 0x07E0);
        capsule.setServices(services);
        manager.addDynamicObject(capsule);
        var sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        sonic.setGameRulesForTest(GameRules.SONIC_3K);
        sonic.setCentreX((short) (capsule.getX() + 0x1A));
        int landingY = capsule.getY() - 0x18 - sonic.getYRadius() - 1;
        sonic.setCentreY((short) landingY);
        sonic.setAir(false);
        sonic.setOnObject(true);
        manager.forceRidingObjectForBootstrap(sonic, capsule);

        capsule.onPieceContact(1, sonic, new SolidContact(true, false, false, true, false), 1);
        for (int dispatch = 1; dispatch <= 0x42; dispatch++) {
            capsule.update(dispatch, sonic);
        }
        assertTrue(sonic.isObjectControlled(), "Set_PlayerEndingPose has run");
        manager.processImmediateInlineSolidCheckpoint(capsule, sonic, List.of());

        assertSame(capsule, manager.getRidingObject(sonic));
        assertTrue(manager.hasObjectStandingBit(sonic, capsule));
        assertTrue(sonic.isOnObject());
        assertFalse(sonic.getAir());
        assertEquals(landingY, sonic.getCentreY(), "loc_1E1CA returns before writing the rider position");
    }

    @Test
    void gradualMaxXHelperUsesNativeQuarterPixelAcceleration() {
        TestObjectServices services = new TestObjectServices()
                .withConfiguration(SonicConfigurationService.getInstance())
                .withCamera(new Camera(SonicConfigurationService.getInstance()));
        services.camera().setMaxX((short) 0x4050);
        services.camera().setMaxXTarget((short) 0x4180);
        S3kIncLevelEndXGradualInstance extender = ObjectConstructionContext.construct(
                services, () -> new S3kIncLevelEndXGradualInstance(0x4178, 0x07E0));
        extender.setServices(services);

        extender.update(0, null);
        extender.update(1, null);
        extender.update(2, null);
        assertEquals(0x4050, services.camera().getMaxX() & 0xFFFF);

        extender.update(3, null);
        assertEquals(0x4051, services.camera().getMaxX() & 0xFFFF,
                "Obj_IncLevEndXGradual adds the swapped $4000 accumulator");
        assertEquals(0x4180, services.camera().getMaxXTarget() & 0xFFFF,
                "the worker writes Camera_max_X_pos without corrupting Camera_stored_max_X_pos");

        services.camera().setMaxXTarget((short) 0x4060);
        extender.update(4, null);
        assertEquals(0x4060, services.camera().getMaxXTarget() & 0xFFFF,
                "an already-live Child6 observes the mutable global stored target");
        services.camera().updateBoundaryEasing();
        assertEquals(0x4052, services.camera().getMaxX() & 0xFFFF,
                "custom object easing suppresses the generic +2 boundary tail for this frame");
    }

    @Test
    void fleeUsesConstantMoveSpriteVelocityAndObjWaitUnderflow() throws Exception {
        TestObjectServices services = new TestObjectServices()
                .withConfiguration(SonicConfigurationService.getInstance());
        HczEndBossInstance boss = ObjectConstructionContext.construct(
                services,
                () -> new HczEndBossInstance(
                        new ObjectSpawn(0x4050, 0x0738, 0x9A, 0, 0, false, 0x0738)));
        boss.setServices(services);
        boss.getState().routine = 16;
        boss.getState().yVel = -0x200;
        setIntField(boss, "fleeTimer", 2);

        Method updateFlee = HczEndBossInstance.class.getDeclaredMethod("updateFlee");
        updateFlee.setAccessible(true);
        updateFlee.invoke(boss);

        assertEquals(-0x200, boss.getState().yVel,
                "loc_6B0CC calls MoveSprite without gravity");
        assertEquals(1, getIntField(boss, "fleeTimer"));
    }
    @Test
    void preAttackWaitRunsItsCallbackOnUnderflowWithoutAnExtraSwingStep() throws Exception {
        TestObjectServices services = new TestObjectServices()
                .withConfiguration(SonicConfigurationService.getInstance());
        HczEndBossInstance boss = ObjectConstructionContext.construct(
                services,
                () -> new HczEndBossInstance(
                        new ObjectSpawn(0x4050, 0x0738, 0x9A, 0, 0, false, 0x0738)));
        boss.setServices(services);

        Method callback = HczEndBossInstance.class.getDeclaredMethod("onStRiseComplete");
        callback.setAccessible(true);
        callback.invoke(boss);

        Field waitTimer = HczEndBossInstance.class.getDeclaredField("waitTimer");
        waitTimer.setAccessible(true);
        assertEquals(0xFF, waitTimer.getInt(boss),
                "loc_6B01E stores the native $FF Obj_Wait countdown");
        Field stateY = boss.getState().getClass().getField("y");
        int setupY = stateY.getInt(boss.getState());
        waitTimer.setInt(boss, 0);

        Method tickWait = HczEndBossInstance.class.getDeclaredMethod("tickWait");
        tickWait.setAccessible(true);
        tickWait.invoke(boss);

        assertEquals(12, boss.getState().routine,
                "Obj_Wait invokes HCZEndBoss_StartSidePass in the underflow dispatch");
        assertEquals(0xBF, waitTimer.getInt(boss));
        assertEquals(setupY, stateY.getInt(boss.getState()),
                "the callback configures attack without another swing/movement step");
    }

    @Test
    void bossPersistsWhileFleeingSoDefeatHandoffCanUnlockCamera() {
        TestObjectServices services = new TestObjectServices()
                .withConfiguration(SonicConfigurationService.getInstance());
        HczEndBossInstance boss = ObjectConstructionContext.construct(
                services,
                () -> new HczEndBossInstance(
                        new ObjectSpawn(0x4050, 0x0738, 0x9A, 0, 0, false, 0x0738)));
        boss.setServices(services);

        assertFalse(boss.isPersistent(), "inactive HCZ boss should keep normal placement lifetime");

        boss.getState().routine = 16;

        assertTrue(boss.isPersistent(),
                "ROUTINE_FLEE must survive off-screen culling until loc_6B0E8 clears Boss_flag, "
                        + "widens the camera, and spawns the egg capsule");
    }

    @Test
    void capsuleResultsClearTheBodyPushBeforeTheSignedSolidPass() throws Exception {
        var services = new TestObjectServices().withIsolatedObjectManager();
        var objects = services.objectManager();
        var capsule = new HczEndBossEggCapsuleInstance(0x4760, 0x0360);
        capsule.setServices(services);
        objects.addDynamicObject(capsule);
        var knuckles = new TestablePlayableSprite("knuckles", (short) 0, (short) 0);
        knuckles.setGameRulesForTest(GameRules.SONIC_3K);
        knuckles.setCentreX((short) (capsule.getX() + 0x2B));
        knuckles.setCentreY((short) (capsule.getY() + 0x0C));
        knuckles.setAir(false);
        knuckles.setPushing(true);
        // Seed the previous dispatch's object-side push independently of its side geometry.
        var contacts = objects.solidContacts();
        Method setPushLatch = contacts.getClass().getDeclaredMethod("setPushLatch",
                com.openggf.game.PlayableEntity.class, com.openggf.level.objects.ObjectInstance.class);
        setPushLatch.setAccessible(true);
        setPushLatch.invoke(contacts, knuckles, capsule);
        assertTrue(objects.hasObjectPushingBit(knuckles), "the body must own the side push");

        capsule.onPieceContact(1, knuckles, new SolidContact(true, false, false, true, false), 1);
        for (int dispatch = 1; dispatch <= 0x42; dispatch++) {
            capsule.update(dispatch, knuckles);
        }
        assertTrue(knuckles.isObjectControlled(), "Set_PlayerEndingPose has run");
        objects.processImmediateInlineSolidCheckpoint(capsule, knuckles, List.of());

        assertEquals(Sonic3kAnimationIds.VICTORY.id(), knuckles.getAnimationId(),
                "the signed solid tail must retain the native ending pose");
        assertFalse(objects.hasObjectPushingBit(knuckles));
    }

    private static void setIntField(Object target, String name, int value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.setInt(target, value);
    }

    private static int getIntField(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.getInt(target);
    }
}
