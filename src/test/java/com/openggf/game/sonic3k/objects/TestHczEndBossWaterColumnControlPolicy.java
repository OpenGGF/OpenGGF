package com.openggf.game.sonic3k.objects;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.identity.PlayerRefId;
import com.openggf.game.rewind.identity.RewindIdentityTable;
import com.openggf.game.rewind.schema.CompactFieldCapturer;
import com.openggf.game.rewind.schema.RewindCaptureContext;
import com.openggf.game.solid.DefaultSolidExecutionRegistry;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.game.sonic3k.objects.bosses.HczEndBossInstance;
import com.openggf.game.sonic3k.objects.bosses.HczEndBossBlade;
import com.openggf.game.sonic3k.objects.bosses.HczEndBossBladeImpactExplosion;
import com.openggf.game.sonic3k.objects.bosses.HczEndBossBladeWaterChute;
import com.openggf.game.sonic3k.objects.bosses.HczEndBossTurbine;
import com.openggf.game.sonic3k.objects.bosses.HczEndBossWaterColumn;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.WaterSystem;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.sprites.playable.SolidContactActorFixture;
import com.openggf.sprites.playable.Tails;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Method;
import java.lang.reflect.Field;
import java.util.IdentityHashMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertSame;

class TestHczEndBossWaterColumnControlPolicy {

    @Test
    void freshPlatformReachesRawAnimationCallbackAfterTwentyFiveDispatches() throws Exception {
        HczEndBossWaterColumn column = newWaterColumn();
        invokeNoArgPrivate(column, "updateInit");
        for (int i = 1; i < 25; i++) {
            invokeNoArgPrivate(column, "updateAnimate");
            assertEquals(2, getIntField(column, "routine"), "premature callback at tick " + i);
        }
        invokeNoArgPrivate(column, "updateAnimate");
        assertEquals(4, getIntField(column, "routine"),
                "Animate_Raw starts with cleared anim_frame_timer: ticks 1,5,9,13,17,21,25");
    }

    @Test
    void descendingPlatformKeepsItsMovedHeightAndFractionWhenItStops() throws Exception {
        var platform = newWaterColumn();
        setIntField(platform, "routine", 8);
        setIntField(platform, "waterBaseY", 0x07D8);
        setIntField(platform, "yFixed", 0x07D8C0);
        setIntField(platform, "yVel", 0x80);
        var descend = HczEndBossWaterColumn.class.getDeclaredMethod("updateRiseDescend", PlayableEntity.class);
        descend.setAccessible(true);
        descend.invoke(platform, (PlayableEntity) null);

        assertEquals(10, getIntField(platform, "routine"), "the moved Y passes the native base");
        assertEquals(0x07D9, platform.getY(), "SolidObjectTop reads the descended Y");
        assertEquals(0x07D940, getIntField(platform, "yFixed"), "the callback retains the moved fraction");
    }

    @Test
    void solidWaitReleasesStandingPlayerOnUnderflowAndDeletesNextDispatch() throws Exception {
        var config = SonicConfigurationService.createStandalone();
        var camera = new Camera(config);
        var services = new TestObjectServices().withConfiguration(config).withCamera(camera)
                .withSolidExecutionRegistry(new DefaultSolidExecutionRegistry()).withIsolatedObjectManager();
        var manager = services.objectManager();
        var platform = newWaterColumn();
        platform.setServices(services);
        manager.addDynamicObject(platform);
        setIntField(platform, "routine", 10);
        setIntField(platform, "platformWait", 1);
        var player = SolidContactActorFixture.construct(
                () -> new TestablePlayableSprite("sonic", (short) 0x4000, (short) 0x033A));
        player.setCentreX((short) platform.getX());
        int solidHeight = platform.getSolidParams().groundHalfHeight();
        player.setCentreY((short) (platform.getY() - solidHeight - player.getYRadius()));
        camera.setY((short) (player.getCentreY() - 0x60));
        player.setAir(false);
        manager.forceRidingObjectForBootstrap(player, platform);
        assertTrue(manager.hasObjectStandingBit(player, platform));

        manager.update(0x3F80, player, List.of(), 1, false, true, true);
        assertTrue(manager.hasObjectStandingBit(player, platform), "zero is still a valid wait word");
        assertTrue(player.isOnObject());
        assertFalse(platform.isDestroyed());

        manager.update(0x3F80, player, List.of(), 2, false, true, true);
        assertTrue(player.getAir());
        assertFalse(player.isOnObject());
        assertEquals(0, player.getYSpeed(), "the rider is released without a launch");
        assertFalse(manager.hasObjectStandingBit(player, platform));
        assertFalse(platform.isDestroyed(), "the delete routine waits for the next slot dispatch");

        manager.update(0x3F80, player, List.of(), 3, false, true, true);
        assertTrue(platform.isDestroyed());
        assertFalse(manager.getActiveObjects().contains(platform));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void turbineSpawnsRisingPlatformAndSprayThrowsAfterLanding(boolean defeat) throws Exception {
        int waterY = 0x600;
        int platformX = 0x500;
        var configuration = SonicConfigurationService.createStandalone();
        var camera = new Camera(configuration);
        var services = new TestObjectServices()
                .withConfiguration(configuration)
                .withCamera(camera)
                .withSolidExecutionRegistry(new DefaultSolidExecutionRegistry())
                .withWaterSystem(new WaterSystem() {
                    @Override public boolean hasWater(int zone, int act) { return true; }
                    @Override public int getWaterLevelY(int zone, int act) { return waterY; }
                });
        var manager = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0,
                null, null, null, camera, services);
        services.withDirectObjectManager(manager);
        manager.reset(0);
        var boss = manager.createDynamicObject(() -> new HczEndBossInstance(
                new ObjectSpawn(platformX, waterY - 0x60, 0x9A, 0, 0, false, 0)) {
            @Override protected void updateBossLogic(int vIntRunCount, PlayableEntity player) { }
        });
        boss.setPropellerActive(true);
        // Leave a free slot between the boss and turbine. Native Child1 scans
        // from the turbine, so the platform initializer still runs this pass.
        var turbine = manager.createDynamicObjectAtSlot(() -> new HczEndBossTurbine(boss, 0, 0x24),
                boss.getSlotIndex() + 2);
        setIntField(turbine, "routine", 4);
        setIntField(turbine, "animFrame", 3);
        setIntField(turbine, "accelerationDelay", 0);
        setIntField(turbine, "accelerationLoops", 7);

        var p1 = SolidContactActorFixture.construct(() -> new TestablePlayableSprite("sonic",
                (short) (platformX - 0x100), (short) (waterY - 0x100)));
        var p2 = SolidContactActorFixture.construct(() -> new Tails("tails",
                (short) (platformX + 8), (short) (waterY - 0x60)));
        p2.setAir(true);
        p2.setRolling(true);
        p2.setYSpeed((short) 0x100);
        services.withSidekicks(List.of(p2));
        List<PlayableEntity> sidekicks = List.of(p2);

        for (int frame = 1; frame <= 27; frame++) {
            manager.update(platformX - 0x80, p1, sidekicks, frame, false, true, true);
        }
        var platform = (HczEndBossWaterColumn) getObjectField(turbine, "waterColumn");

        // Spawn/init, 25 Animate_Raw dispatches, then two MoveSprite2 rises.
        int raisedY = waterY - 8 - 2;
        p2.setCentreX((short) (platformX + 8));
        p2.setCentreY((short) (raisedY - 0xC - 14));
        p2.setSubpixelRaw(0x4C00, 0xAC00);
        manager.update(platformX - 0x80, p1, sidekicks, 28, false, true, true);

        // loc_1E45A seats one pixel above the surface using the incoming
        // radius. Tails_TouchFloor then displaces the centre by 14 - 15.
        int landedY = raisedY - 0xC - 15 - 1;
        assertEquals(landedY, p2.getCentreY(), "P2 must land against the second rise position");
        assertEquals(raisedY, platform.getY());
        assertTrue(platform.getSlotIndex() > turbine.getSlotIndex());
        assertFalse(p2.getRolling());
        assertFalse(p2.getAir());
        assertEquals(15, p2.getYRadius());
        assertEquals(0xAC00, p2.getYSubpixelRaw());
        assertTrue(manager.isRidingObject(p2, platform));

        manager.update(platformX - 0x80, p1, sidekicks, 29, false, true, true);

        // MvSonicOnPtfm uses the new platform Y and has no fresh-landing bias.
        assertEquals(raisedY - 1, platform.getY());
        assertEquals(landedY, p2.getCentreY());
        assertEquals(0xAC00, p2.getYSubpixelRaw());
        assertTrue(manager.isRidingObject(p2, platform));

        p2.setCentreX((short) (platformX - 0x100));
        for (int frame = 30; frame <= 107; frame++) {
            manager.update(platformX - 0x80, p1, sidekicks, frame, false, true, true);
        }
        assertEquals(6, getIntField(platform, "routine"), "platform is hovering at its maximum rise");

        int landingX = platform.getX() + 0x10;
        int landingY = platform.getY() - 0xC - p1.getYRadius() - 1;
        p1.setCentreX((short) landingX);
        p1.setCentreY((short) (platform.getY() - 0x14));
        p1.setSubpixelRaw(0x8F00, 0x2400);
        invokeGrab(platform, p1, true);
        p1.setXSpeed((short) 0x100);

        manager.update(platformX - 0x80, p1, sidekicks, 108, false, true, true);

        assertAll(
                () -> assertEquals(landingX, p1.getCentreX(), "landing precedes horizontal spray carry"),
                () -> assertEquals(0x8F00, p1.getXSubpixelRaw()),
                () -> assertEquals(landingY, p1.getCentreY(), "the platform seats P1 before the spray checks its top"),
                () -> assertEquals((short) -0x200, p1.getYSpeed()),
                () -> assertFalse(p1.isObjectControlled()));

        boss.setPropellerActive(false);
        int waterX = platform.getX() + 0x40;
        p1.setCentreX((short) waterX);
        p1.setCentreY((short) (waterY + 0x40));
        if (defeat) {
            var defeatSignal = HczEndBossInstance.class.getDeclaredField("defeatSignal");
            defeatSignal.setAccessible(true);
            defeatSignal.setBoolean(boss, true);
            p1.setYSpeed((short) 0);
            p2.setYSpeed((short) 0);
            p2.setInvulnerableFrames(10);
            int expectedY = platform.getY();

            manager.update(platformX - 0x80, p1, sidekicks, 109, false, true, true);

            assertEquals(expectedY, platform.getY(), "defeat changes the platform routine before it begins falling");
            assertEquals((short) -0x200, p1.getYSpeed(), "the final Idle pass throws unheld P1");
            assertEquals((short) -0x200, p2.getYSpeed(), "the defeat branch precedes P2's hurt-timer check");
            assertEquals(waterX - 2, p1.getCentreX(), "the final Idle pass still applies water pressure");

            p1.setYSpeed((short) 0);
            manager.update(platformX - 0x80, p1, sidekicks, 110, false, true, true);
            assertEquals(expectedY + 1, platform.getY());
            assertEquals(0, p1.getYSpeed(), "the release movement has no further player processing");
            return;
        }
        manager.update(platformX - 0x80, p1, sidekicks, 109, false, true, true);
        assertEquals(8, getIntField(platform, "routine"));
        assertEquals(waterX - 2, p1.getCentreX(), "the spray retains its final Idle interaction");

        manager.update(platformX - 0x80, p1, sidekicks, 110, false, true, true);
        assertEquals(waterX - 2, p1.getCentreX(), "the release movement has no further suction");
    }

    @Test
    void nativePairRetainsSuctionDisplacementAcrossBothPlayers() throws Exception {
        TestablePlayableSprite p1 = new TestablePlayableSprite("sonic", (short) 0x4100, (short) 0x1100);
        TestablePlayableSprite p2 = new TestablePlayableSprite("tails", (short) 0x4200, (short) 0x1100);
        HczEndBossWaterColumn column = newWaterColumn();
        column.setServices(new TestObjectServices() {
            @Override public ObjectPlayerQuery playerQuery() {
                return new ObjectPlayerQuery(() -> p1, () -> List.of(p2));
            }
        }.withConfiguration(SonicConfigurationService.createStandalone()));
        assertEquals(0x4000, column.getX());
        invokeSpraySuction(column, p1);
        assertEquals(0x40FE, p1.getCentreX() & 0xFFFF);
        assertEquals(0x4202, p2.getCentreX() & 0xFFFF,
                "P2 negates the displacement already negated by P1");

        p1.setCentreY((short) 0); // skipped P1 must leave d2 positive
        p2.setCentreX((short) 0x4200);
        invokeSpraySuction(column, p1);
        assertEquals(0x41FE, p2.getCentreX() & 0xFFFF);

        p2.setCentreX((short) 0x4000);
        invokeSpraySuction(column, p1);
        assertEquals(0x4002, p2.getCentreX() & 0xFFFF,
                "native bhs includes equality in the positive-displacement path");
    }

    @Test
    void carriedP1ConsumesTheRangeWordBeforeP2Bounds() throws Exception {
        TestablePlayableSprite p1 = new TestablePlayableSprite("sonic", (short) 0x4000, (short) 0x0FD8);
        TestablePlayableSprite p2 = new TestablePlayableSprite("tails", (short) 0x4000, (short) 0x1000);
        HczEndBossWaterColumn column = newWaterColumn();
        column.setServices(new TestObjectServices() {
            @Override public ObjectPlayerQuery playerQuery() {
                return new ObjectPlayerQuery(() -> p1, () -> List.of(p2));
            }
        }.withConfiguration(SonicConfigurationService.createStandalone()));
        setIntField(column, "segmentCount", 4);
        invokeGrab(column, p1, true);
        invokeSpraySuction(column, p1);
        assertTrue(p1.isObjectControlled());
        assertFalse(p2.isObjectControlled(),
                "P1 consumes -$38; P2 top uses the next word +$88, excluding this player");
        assertEquals(0x1000, p2.getCentreY() & 0xFFFF);
    }

    @Test
    void captureChecksHurtTimerIndependentlyOfTheInvincibilityPowerUp() throws Exception {
        HczEndBossWaterColumn column = newWaterColumn();
        TestablePlayableSprite player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        player.setCentreX((short) (column.getX() - 15));
        player.setCentreY((short) 0x07C0);
        player.setInvincibleFrames(60);
        player.setInvulnerableFrames(1);
        var capture = HczEndBossWaterColumn.class.getDeclaredMethod(
                "applyGrabAndCarry", com.openggf.sprites.playable.AbstractPlayableSprite.class,
                int.class, int.class, int.class, int.class);
        capture.setAccessible(true);

        capture.invoke(column, player, 0, column.getX(), 0x07B8, 0);

        assertFalse(player.isObjectControlled(), "the hurt timer blocks capture");
        assertEquals(0x07C0, player.getCentreY());
        player.setInvulnerableFrames(0);

        capture.invoke(column, player, 0, column.getX(), 0x07B8, 0);

        assertTrue(player.isObjectControlled(), "invincibility alone permits capture");
        assertEquals(0x07BE, player.getCentreY(), "capture immediately lifts the player");
        assertEquals(0x80, player.getXSpeed());
        assertEquals(60, player.getInvincibleFrames());
    }

    @Test
    void bladeImpactUsesNativeHarmfulCollisionDuringFirstThreeFrames() throws Exception {
        HczEndBossImpactFixture fixture = newImpactFixture();
        HczEndBossBladeImpactExplosion impact = fixture.impact();

        assertAll(
                () -> assertEquals(0x8B, impact.getCollisionFlags()),
                () -> assertFalse(impact.requiresRenderFlagForTouch(),
                        "loc_6B7A2 adds the impact directly to Collision_response_list"));

        for (int i = 0; i < 25; i++) {
            impact.update(i, null);
        }
        assertEquals(0, impact.getCollisionFlags(),
                "mapping frame 3 is the first non-hurting impact frame");
    }

    @Test
    void bladeSlowdownAdvancesRawAnimationOnItsFirstDispatch() throws Exception {
        HczEndBossBlade blade = newBlade();
        invokeNoArgPrivate(blade, "transitionToSpinDown");

        invokeNoArgPrivate(blade, "updateSpinDown");
        assertEquals(7, getIntField(blade, "mappingFrame"),
                "Animate_RawGetFaster advances from cleared timer/anim_frame to script frame 7 immediately");

        invokeNoArgPrivate(blade, "updateSpinDown");
        assertEquals(7, getIntField(blade, "mappingFrame"),
                "subsequent dispatches retain the script's delay");
    }

    @Test
    void bladeWaterChuteDefersZeroWaitUntilAfterSetupDispatch() throws Exception {
        HczEndBossImpactFixture fixture = newImpactFixture();
        HczEndBossBladeWaterChute chute = fixture.chute();
        TestablePlayableSprite player = new TestablePlayableSprite(
                "sonic", (short) 0x4000, (short) chute.getY());
        player.setYSpeed((short) 0x123);

        chute.update(0, player);
        chute.update(1, player);
        assertEquals((short) 0x123, player.getYSpeed(),
                "loc_6B4C4 setup and the following Obj_Wait callback do not run loc_6B502");

        chute.update(2, player);
        assertEquals((short) -0x800, player.getYSpeed());
    }

    @Test
    void bossPublishesItsPostMovementTouchCoordinate() {
        HczEndBossBlade blade = newBlade();
        HczEndBossInstance boss = (HczEndBossInstance) getObjectFieldUnchecked(blade, "boss");

        assertTrue(boss.usesCurrentTouchResponseState(),
                "loc_6AF0C moves before Draw_And_Touch_Sprite publishes the boss");
    }

    @Test
    void firingBladeUsesNativePreLaunchOffsetAndLightGravityOrder() throws Exception {
        HczEndBossBlade blade = newBlade();
        HczEndBossInstance boss = (HczEndBossInstance) getObjectField(blade, "boss");
        setBooleanField(boss, "bladeFireSignal", true);
        setBooleanField(boss, "facingRight", true);
        setIntField(blade, "waitTimer", 3);

        for (int i = 0; i < 4; i++) {
            invokeNoArgPrivate(blade, "updatePreLaunch");
        }

        assertEquals(0x27, getIntField(blade, "xOffset"),
                "loc_6B678 adds one to child_dx on all four Obj_Wait dispatches");

        setIntField(blade, "xFixed", 0x10000);
        setIntField(blade, "yFixed", 0x20000);
        setIntField(blade, "xVel", -0x100);
        setIntField(blade, "yVel", 0x80);
        invokeNoArgPrivate(blade, "moveWithLightGravity");

        assertAll(
                () -> assertEquals(0x0FF00, getIntField(blade, "xFixed")),
                () -> assertEquals(0x20080, getIntField(blade, "yFixed"),
                        "MoveSprite_LightGravity moves with the old y_vel"),
                () -> assertEquals(0xA0, getIntField(blade, "yVel"),
                        "MoveSprite_LightGravity adds $20 after movement"));
    }

    @Test
    void turbineRetainsHurtCollisionUntilSlowdownCallback() throws Exception {
        HczEndBossTurbine turbine = newTurbine();
        setIntField(turbine, "routine", 8);
        turbine.setCollisionFlags(0xA6);
        setIntField(turbine, "animFrame", 0);
        setIntField(turbine, "animCounter", 0);
        assertFalse(turbine.usesCurrentTouchResponseState(),
                "routine 8 consumes the frame-start response-list coordinate");

        invokeNoArgPrivate(turbine, "updateStopping");

        assertEquals(0xA6, turbine.getCollisionFlags(),
                "loc_6B244 does not clear collision_flags while Animate_RawGetSlower is active");

        int slowdownTicks = 1;
        while (turbine.getCollisionFlags() != 0 && slowdownTicks < 256) {
            invokeNoArgPrivate(turbine, "updateStopping");
            slowdownTicks++;
        }

        assertEquals(0, turbine.getCollisionFlags(),
                "loc_6B262 clears collision_flags only after the slowdown callback");
        assertEquals(2, getIntField(turbine, "routine"));
        assertEquals(141, slowdownTicks,
                "starting at cursor and timer zero, the second wrap uses three delay-six intervals");
        assertTrue(turbine.usesCurrentTouchResponseState(),
                "the idle/active child helpers retain refreshed-coordinate touch");
    }

    @Test
    void turbineRetainsFinalSlowdownTimerIntoTheNextSpinUp() throws Exception {
        HczEndBossTurbine turbine = newTurbine();
        var boss = (HczEndBossInstance) field(turbine, "boss").get(turbine);
        setIntField(turbine, "routine", 8);
        setIntField(turbine, "animFrame", 3);
        setIntField(turbine, "accelerationDelay", 6);
        setIntField(turbine, "accelerationLoops", 1);
        turbine.update(0, null);

        assertEquals(2, getIntField(turbine, "routine"));
        assertEquals(7, getIntField(turbine, "animCounter"),
                "Animate_RawGetSlower stores the timer before HCZEndBossFan_ResetWait");

        boss.setPropellerActive(true);
        turbine.update(1, null);
        assertEquals(4, getIntField(turbine, "routine"));
        for (int spinUpTick = 1; spinUpTick < 172; spinUpTick++) {
            turbine.update(spinUpTick + 1, null);
            assertEquals(4, getIntField(turbine, "routine"), "early platform callback at " + spinUpTick);
        }
        turbine.update(173, null);
        assertEquals(6, getIntField(turbine, "routine"),
                "the retained seven timer passes precede the 165-pass acceleration");
    }

    @Test
    void initialGrabUsesNativeBit0ObjectControlPolicy() throws Exception {
        HczEndBossWaterColumn column = newWaterColumn();
        TestablePlayableSprite player = new TestablePlayableSprite("sonic", (short) 0x4000, (short) 0x0738);
        player.setXSpeed((short) 0x180);
        player.setYSpeed((short) -0x100);
        player.setGSpeed((short) 0x200);

        invokeGrab(column, player, true);

        assertAll(
                () -> assertTrue(player.isObjectControlled(),
                        "HCZ water column ROM move.b #1,object_control should own the player"),
                () -> assertTrue(player.isObjectControlAllowsCpu(),
                        "object_control bits 0-6 allow CPU-side object-control handling"),
                () -> assertTrue(player.isObjectControlSuppressesMovement(),
                        "the water column carry suppresses normal player movement"),
                () -> assertFalse(player.isTouchResponseSuppressedByObjectControl(),
                        "bit-0 object control must not suppress touch response like bit 7"),
                () -> assertEquals(0, player.getXSpeed(), "grab clears x_vel"),
                () -> assertEquals(0, player.getYSpeed(), "grab clears y_vel"),
                () -> assertEquals(0, player.getGSpeed(), "grab clears ground_vel"),
                () -> assertEquals(Sonic3kAnimationIds.DEATH.id(), player.getAnimationId(),
                        "grab writes the native anim byte"),
                () -> assertEquals(Sonic3kAnimationIds.DEATH.id(), player.getForcedAnimationId(),
                        "grab forces the water-column tumble animation"));
    }

    @Test
    void releaseClearsWaterColumnObjectControlPolicy() throws Exception {
        HczEndBossWaterColumn column = newWaterColumn();
        TestablePlayableSprite player = new TestablePlayableSprite("sonic", (short) 0x4000, (short) 0x0738);
        invokeGrab(column, player, true);

        invokeRelease(column, player, true);

        assertAll(
                () -> assertFalse(player.isObjectControlled(), "release clears object control ownership"),
                () -> assertFalse(player.isObjectControlAllowsCpu(), "release clears CPU object-control allowance"),
                () -> assertFalse(player.isObjectControlSuppressesMovement(), "release clears movement suppression"),
                () -> assertFalse(player.isTouchResponseSuppressedByObjectControl(), "release clears touch suppression"),
                () -> assertTrue(player.getAir(), "release leaves the player airborne"),
                () -> assertEquals((short) -0x200, player.getYSpeed(), "release applies ROM upward launch velocity"),
                () -> assertEquals(Sonic3kAnimationIds.ROLL.id(), player.getAnimationId(),
                        "release writes the native roll anim byte"),
                () -> assertEquals(-1, player.getForcedAnimationId(),
                        "release allows Tails_TouchFloor to replace the native Roll byte"));
    }

    @Test
    void unloadReleasesIdentityOwnedExtensionGrab() throws Exception {
        HczEndBossWaterColumn column = newWaterColumn();
        TestablePlayableSprite extension = new TestablePlayableSprite(
                "knuckles", (short) 0x4000, (short) 0x0738);
        Method grab = HczEndBossWaterColumn.class.getDeclaredMethod(
                "doInitialGrab", com.openggf.sprites.playable.AbstractPlayableSprite.class, int.class);
        grab.setAccessible(true);
        grab.invoke(column, extension, -1);

        column.onUnload();

        assertFalse(extension.isObjectControlled());
    }

    @Test
    void bladeWaterChuteLaunchesAllExtensionSidekicks() throws Exception {
        ObjectSpawn spawn = new ObjectSpawn(0x4000, 0x0738, 0x9A, 0, 0, false, 0);
        TestablePlayableSprite main = new TestablePlayableSprite("sonic", (short) 0x3000, (short) 0);
        TestablePlayableSprite nativeP2 = new TestablePlayableSprite("tails", (short) 0x3000, (short) 0);
        TestablePlayableSprite firstExtension = new TestablePlayableSprite("knuckles", (short) 0x4000, (short) -8);
        TestablePlayableSprite secondExtension = new TestablePlayableSprite("sonic", (short) 0x4000, (short) -8);
        ObjectServices services = new TestObjectServices() {
            @Override
            public ObjectPlayerQuery playerQuery() {
                return new ObjectPlayerQuery(
                        () -> main, () -> List.of(nativeP2, firstExtension, secondExtension));
            }
        }.withConfiguration(SonicConfigurationService.createStandalone());
        HczEndBossInstance boss = withConstructionContext(services, () -> new HczEndBossInstance(spawn));
        boss.setServices(services);
        HczEndBossBladeWaterChute chute = withConstructionContext(
                services, () -> new HczEndBossBladeWaterChute(boss, 0x4000, 0));
        chute.setServices(services);
        firstExtension.setCentreX((short) chute.getX());
        firstExtension.setCentreY((short) chute.getY());
        secondExtension.setCentreX((short) chute.getX());
        secondExtension.setCentreY((short) chute.getY());
        Method check = HczEndBossBladeWaterChute.class.getDeclaredMethod("checkPlayerLaunch", PlayableEntity.class);
        check.setAccessible(true);

        check.invoke(chute, main);

        assertEquals((short) -0x800, firstExtension.getYSpeed());
        assertEquals((short) -0x800, secondExtension.getYSpeed());
    }

    @Test
    void compactRewindRestoresOwnersAndExtensionsThroughPlayerRefIds() throws Exception {
        HczEndBossWaterColumn column = newWaterColumn();
        TestablePlayableSprite capturedMain = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        TestablePlayableSprite capturedExtension = new TestablePlayableSprite("knuckles", (short) 0, (short) 0);
        field(column, "player1Owner").set(column, capturedMain);
        field(column, "player1Grabbed").setBoolean(column, true);
        extensionMap(column).put(capturedExtension, true);
        RewindIdentityTable captureIds = new RewindIdentityTable();
        captureIds.registerPlayer(capturedMain, PlayerRefId.mainPlayer());
        captureIds.registerPlayer(capturedExtension, PlayerRefId.sidekick(1));
        var blob = CompactFieldCapturer.captureDefaultObjectSubclassScalars(
                column, RewindCaptureContext.withIdentityTable(captureIds));

        TestablePlayableSprite restoredMain = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        TestablePlayableSprite restoredExtension = new TestablePlayableSprite("knuckles", (short) 0, (short) 0);
        field(column, "player1Owner").set(column, null);
        extensionMap(column).clear();
        RewindIdentityTable restoreIds = new RewindIdentityTable();
        restoreIds.registerPlayer(restoredMain, PlayerRefId.mainPlayer());
        restoreIds.registerPlayer(restoredExtension, PlayerRefId.sidekick(1));
        CompactFieldCapturer.restoreDefaultObjectSubclassScalars(
                column, blob, RewindCaptureContext.withIdentityTable(restoreIds));

        assertSame(restoredMain, field(column, "player1Owner").get(column));
        assertTrue(extensionMap(column).containsKey(restoredExtension));
    }

    private static HczEndBossWaterColumn newWaterColumn() {
        ObjectSpawn spawn = new ObjectSpawn(0x4000, 0x0738, 0x9A, 0, 0, false, 0);
        ObjectServices services = new TestObjectServices()
                .withConfiguration(SonicConfigurationService.createStandalone());
        HczEndBossInstance boss = withConstructionContext(services, () -> new HczEndBossInstance(spawn));
        boss.setServices(services);
        HczEndBossTurbine turbine = withConstructionContext(services, () -> new HczEndBossTurbine(boss, 0, 0x24));
        turbine.setServices(services);
        HczEndBossWaterColumn column = withConstructionContext(services, () -> new HczEndBossWaterColumn(boss, turbine));
        column.setServices(services);
        return column;
    }

    private static HczEndBossTurbine newTurbine() {
        ObjectSpawn spawn = new ObjectSpawn(0x4000, 0x0738, 0x9A, 0, 0, false, 0);
        ObjectServices services = new TestObjectServices()
                .withConfiguration(SonicConfigurationService.createStandalone());
        HczEndBossInstance boss = withConstructionContext(services, () -> new HczEndBossInstance(spawn));
        boss.setServices(services);
        HczEndBossTurbine turbine = withConstructionContext(
                services, () -> new HczEndBossTurbine(boss, 0, 0x24));
        turbine.setServices(services);
        return turbine;
    }

    private static HczEndBossBlade newBlade() {
        ObjectSpawn spawn = new ObjectSpawn(0x4000, 0x0738, 0x9A, 0, 0, false, 0);
        ObjectServices services = new TestObjectServices()
                .withConfiguration(SonicConfigurationService.createStandalone());
        HczEndBossInstance boss = withConstructionContext(services, () -> new HczEndBossInstance(spawn));
        boss.setServices(services);
        HczEndBossBlade blade = withConstructionContext(
                services, () -> new HczEndBossBlade(boss, 0, 0x23, 0x12));
        blade.setServices(services);
        return blade;
    }

    private static HczEndBossImpactFixture newImpactFixture() {
        ObjectSpawn spawn = new ObjectSpawn(0x4000, 0x0738, 0x9A, 0, 0, false, 0);
        ObjectServices services = new TestObjectServices()
                .withConfiguration(SonicConfigurationService.createStandalone());
        HczEndBossInstance boss = withConstructionContext(services, () -> new HczEndBossInstance(spawn));
        boss.setServices(services);
        HczEndBossBladeImpactExplosion impact = withConstructionContext(
                services, () -> new HczEndBossBladeImpactExplosion(boss, 0x4000, 0x07F7));
        impact.setServices(services);
        HczEndBossBladeWaterChute chute = withConstructionContext(
                services, () -> new HczEndBossBladeWaterChute(boss, 0x4000, 0));
        chute.setServices(services);
        return new HczEndBossImpactFixture(impact, chute);
    }

    private record HczEndBossImpactFixture(
            HczEndBossBladeImpactExplosion impact,
            HczEndBossBladeWaterChute chute) {
    }

    private static void invokeSpraySuction(HczEndBossWaterColumn column, TestablePlayableSprite player)
            throws Exception {
        Method method = HczEndBossWaterColumn.class.getDeclaredMethod(
                "applySuction", PlayableEntity.class, int.class, int.class);
        Method sprayY = HczEndBossWaterColumn.class.getDeclaredMethod("getSprayY");
        method.setAccessible(true);
        sprayY.setAccessible(true);
        method.invoke(column, player, column.getX(), sprayY.invoke(column));
    }

    private static void invokeNoArgPrivate(Object target, String name) throws Exception {
        Method method = target.getClass().getDeclaredMethod(name);
        method.setAccessible(true);
        method.invoke(target);
    }

    private static void setIntField(Object target, String name, int value) throws Exception {
        var field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.setInt(target, value);
    }

    private static int getIntField(Object target, String name) throws Exception {
        var field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.getInt(target);
    }

    private static boolean getBooleanField(Object target, String name) throws Exception {
        var field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.getBoolean(target);
    }

    private static Object getObjectField(Object target, String name) throws Exception {
        var field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static Object getObjectFieldUnchecked(Object target, String name) {
        try {
            return getObjectField(target, name);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private static void setBooleanField(Object target, String name, boolean value) throws Exception {
        var field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.setBoolean(target, value);
    }


    private static void invokeGrab(HczEndBossWaterColumn column, TestablePlayableSprite player, boolean isPlayer1)
            throws Exception {
        Method method = HczEndBossWaterColumn.class.getDeclaredMethod(
                "doInitialGrab", com.openggf.sprites.playable.AbstractPlayableSprite.class, boolean.class);
        method.setAccessible(true);
        method.invoke(column, player, isPlayer1);
    }

    private static void invokeRelease(HczEndBossWaterColumn column, TestablePlayableSprite player, boolean isPlayer1)
            throws Exception {
        Method method = HczEndBossWaterColumn.class.getDeclaredMethod(
                "releasePlayer", com.openggf.sprites.playable.AbstractPlayableSprite.class, boolean.class);
        method.setAccessible(true);
        method.invoke(column, player, isPlayer1);
    }

    private static <T> T withConstructionContext(ObjectServices services, ThrowingSupplier<T> supplier) {
        try {
            Method set = AbstractObjectInstance.class.getDeclaredMethod("setConstructionContext", ObjectServices.class);
            set.setAccessible(true);
            set.invoke(null, services);
            return supplier.get();
        } catch (Exception e) {
            throw new AssertionError(e);
        } finally {
            try {
                Method clear = AbstractObjectInstance.class.getDeclaredMethod("clearConstructionContext");
                clear.setAccessible(true);
                clear.invoke(null);
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        }
    }

    private static Field field(Object target, String name) throws NoSuchFieldException {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    @SuppressWarnings("unchecked")
    private static IdentityHashMap<PlayableEntity, Boolean> extensionMap(HczEndBossWaterColumn column)
            throws Exception {
        return (IdentityHashMap<PlayableEntity, Boolean>) field(column, "extensionGrabbed").get(column);
    }

    @FunctionalInterface
    private interface ThrowingSupplier<T> {
        T get() throws Exception;
    }
}
