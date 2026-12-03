package com.openggf.game.sonic2.objects;

import com.openggf.game.sonic2.ButtonVineTriggerManager;
import com.openggf.game.sonic2.constants.Sonic2AnimationIds;
import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.game.sonic2.scroll.Sonic2ZoneConstants;
import com.openggf.game.sonic2.Sonic2ObjectArtKeys;
import com.openggf.game.sonic2.objects.badniks.GrabberBadnikInstance;
import com.openggf.game.sonic2.objects.bosses.ARZBossArrow;
import com.openggf.game.sonic2.objects.bosses.ARZBossPillar;
import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.rules.GameRules;
import com.openggf.game.DamageCause;
import com.openggf.game.PlayableEntity;
import com.openggf.game.solid.ObjectSolidExecutionContext;
import com.openggf.game.solid.SolidCheckpointBatch;
import com.openggf.graphics.GLCommand;
import com.openggf.level.LevelManager;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.ParallaxManager;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectRegistry;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.SolidContact;
import com.openggf.level.objects.SolidRoutineKind;
import com.openggf.level.objects.SolidRoutineProfile;
import com.openggf.level.objects.StubObjectServices;
import com.openggf.level.objects.SubpixelMotion;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.physics.Direction;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TestSonic2ObjectBugFixes {
    @Test
    void drawbridgeWidensNewLandingOnlyAfterLoweringCompletes() {
        var spawn = new ObjectSpawn(0x300, 0x200, Sonic2ObjectIds.MCZ_DRAWBRIDGE, 0, 0, false, 0);
        var bridge = new MCZDrawbridgeObjectInstance(spawn, "Drawbridge");
        bridge.setServices(new StubObjectServices());
        var player = new TestablePlayableSprite("knuckles", (short) 0, (short) 0);
        var savedTriggers = ButtonVineTriggerManager.snapshot();
        try {
            ButtonVineTriggerManager.setTrigger(0, true);
            for (int tick = 0; tick < 64; tick++) {
                bridge.update(tick, player);
            }
            assertEquals(spawn.x(), bridge.getX());
            assertEquals(0x4B, bridge.getSolidParams().halfWidth());
            assertEquals(8, bridge.getTopLandingHalfWidth(player, 0x4B),
                    "Angle zero selects the wide solid before width_pixels is widened");

            bridge.update(64, player);
            assertEquals(spawn.x() + 0x48, bridge.getX());
            assertEquals(0x40, bridge.getTopLandingHalfWidth(player, 0x4B));
        } finally {
            ButtonVineTriggerManager.restore(savedTriggers);
        }
    }

    @Test
    void grabberCompletesTheTimedAscentPastItsInitialY() {
        var spawn = new ObjectSpawn(0x200, 0x180, Sonic2ObjectIds.GRABBER, 0, 0, false, 0);
        var grabber = new GrabberBadnikInstance(spawn);
        grabber.setServices(new StubObjectServices());
        var player = new TestablePlayableSprite("knuckles", (short) 0, (short) 0);
        player.setGameRulesForTest(GameRules.SONIC_2);
        NativePositionOps.writeXPosPreserveSubpixel(player, spawn.x());
        NativePositionOps.writeYPosPreserveSubpixel(player, spawn.y() + 0x30);
        grabber.update(0, player);

        // Let the Grabber dive and return to the top without catching the player.
        NativePositionOps.writeXPosPreserveSubpixel(player, spawn.x() + 0x80);
        for (int tick = 1; tick <= 17 + 61; tick++) {
            grabber.update(tick, player);
        }
        assertEquals(spawn.y() + 4, grabber.getY());

        NativePositionOps.writeXPosPreserveSubpixel(player, spawn.x());
        NativePositionOps.writeYPosPreserveSubpixel(player, grabber.getY() + 0x10);
        grabber.update(79, player);
        grabber.update(80, player);
        assertTrue(player.isObjectControlSuppressesMovement());
        assertEquals(spawn.y(), grabber.getY());

        grabber.update(81, player);
        assertEquals(spawn.y() - 2, grabber.getY(),
                "The ascent timer still allows one move past the initial Y");
        assertEquals(spawn.y() + 0x0E, player.getCentreY());
        grabber.update(82, player);
        assertEquals(spawn.y() - 2, grabber.getY());
    }

    @Test
    void barrierKeepsStandardSolidObjectExactRightEdgeContact() {
        BarrierObjectInstance barrier = new BarrierObjectInstance(
                new ObjectSpawn(0x1678, 0x0720, Sonic2ObjectIds.BARRIER, 0, 0, false, 0),
                "Barrier");

        assertTrue(barrier.getSolidRoutineProfile().inclusiveRightEdge(),
                "Obj2D's standard SolidObject BHI gate accepts relX == 2*d1");
        assertTrue(barrier.preservesEdgeSubpixelMotion(),
                "Obj2D exact-edge d0=0 must bypass StopCharacter velocity clearing");
    }

    @Test
    void eggPrisonBodyKeepsStandardSolidObjectExactRightEdgeContact() {
        EggPrisonObjectInstance prison = new EggPrisonObjectInstance(
                new ObjectSpawn(0x3202, 0x04C2, Sonic2ObjectIds.EGG_PRISON, 0, 0, false, 0),
                "EggPrison");

        assertTrue(prison.getSolidRoutineProfile().inclusiveRightEdge(),
                "Obj3E's standard SolidObject BHI gate accepts relX == 2*d1");
        assertEquals(0x20, prison.getBalanceWidthPixels(),
                "Obj3E balance uses body width_pixels, not the $B-expanded collision d1");
    }

    @Test
    void eggPrisonButtonKeepsStandardSolidObjectExactRightEdgeContact() {
        EggPrisonButtonObjectInstance button = new EggPrisonButtonObjectInstance(
                new ObjectSpawn(0x2AC0, 0x0240, Sonic2ObjectIds.EGG_PRISON, 0, 0, false, 0));

        assertTrue(button.getSolidRoutineProfile().inclusiveRightEdge(),
                "Obj3E routine 4 accepts the button's exact +$1B edge through SolidObject's BHI gate");
        assertTrue(button.preservesEdgeSubpixelMotion(),
                "the exact edge publishes push without StopCharacter clearing subpixel motion");
    }

    @Test
    void oozLauncherBallCaptureUsesObjectControlWithoutGlobalControlLockedLatch() {
        LauncherBallObjectInstance.clearActiveCaptures();
        ObjectSpawn spawn = new ObjectSpawn(0x1240, 0x02E0, Sonic2ObjectIds.LAUNCHER_BALL, 0x00, 0, false, 0);
        TestablePlayableSprite player = new TestablePlayableSprite("sonic", (short) spawn.x(), (short) spawn.y());
        player.setGameRulesForTest(GameRules.SONIC_2);
        player.setLogicalInputState(false, false, true, false, false);
        player.endOfTick();
        assertEquals(AbstractPlayableSprite.INPUT_LEFT, player.getInputHistory(0));

        LauncherBallObjectInstance launcherBall = new LauncherBallObjectInstance(spawn, "LauncherBall");
        launcherBall.setServices(new StubObjectServices()
                .withPlayerQuery(new ObjectPlayerQuery(() -> player, () -> List.of())));

        launcherBall.update(0, player);

        assertTrue(player.isObjectControlled(),
                "Obj48 writes obj_control=$81, so launcher-ball capture must suppress normal movement.");
        assertFalse(player.isControlLocked(),
                "Obj48 loc_2535E writes obj_control(a1), not global Control_Locked; Obj01_Control must keep "
                        + "refreshing Ctrl_1_Logical before Sonic_RecordPos stores the follower-history word "
                        + "(docs/s2disasm/s2.asm:51341-51367,36233-36252,36342-36353).");

        player.setLogicalInputState(false, false, false, false, false);
        player.endOfTick();
        assertEquals(0, player.getInputHistory(0),
                "With Control_Locked untouched, raw neutral input refreshes Ctrl_1_Logical instead of preserving "
                        + "stale pre-capture LEFT for TailsCPU_Normal's delayed read.");
    }

    @Test
    void oozInvisibleLauncherCaptureUsesObjectControlWithoutGlobalControlLockedLatch() throws Exception {
        ObjectSpawn spawn = new ObjectSpawn(0x1110, 0x0298, Sonic2ObjectIds.OOZ_LAUNCHER, 0x00, 0, false, 0);
        TestablePlayableSprite player = new TestablePlayableSprite("sonic", (short) spawn.x(), (short) spawn.y());
        player.setGameRulesForTest(GameRules.SONIC_2);
        player.setLogicalInputState(false, false, true, false, false);
        player.endOfTick();
        assertEquals(AbstractPlayableSprite.INPUT_LEFT, player.getInputHistory(0));

        OOZLauncherObjectInstance launcher = new OOZLauncherObjectInstance(spawn, "OOZLauncher");
        launcher.setServices(new StubObjectServices());
        Method proximity = OOZLauncherObjectInstance.class.getDeclaredMethod(
                "processProximityDetection", AbstractPlayableSprite.class);
        proximity.setAccessible(true);

        int nextState = (int) proximity.invoke(launcher, player);

        assertEquals(2, nextState, "Obj3D loc_24FC2 advances the per-player launcher state to tracking.");
        assertTrue(player.isObjectControlled(),
                "Obj3D writes obj_control=$81, so invisible-launcher tracking must suppress normal movement.");
        assertFalse(player.isControlLocked(),
                "Obj3D loc_24FC2 writes obj_control(a1), not global Control_Locked; Obj01_Control must keep "
                        + "refreshing Ctrl_1_Logical before Sonic_RecordPos stores the follower-history word "
                        + "(docs/s2disasm/s2.asm:51123-51158,36233-36252,36342-36353).");

        player.setLogicalInputState(false, false, false, false, false);
        player.endOfTick();
        assertEquals(0, player.getInputHistory(0),
                "With Control_Locked untouched, raw neutral input refreshes Ctrl_1_Logical while Obj3D owns "
                        + "movement through obj_control.");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void oozLauncherBallCapturesAtItsSlotWhenThePlayerIsInRange(boolean entryLauncherRunsFirst)
            throws Exception {
        TestEnvironment.resetAll();
        LauncherBallObjectInstance.clearActiveCaptures();
        ObjectSpawn launcherSpawn = new ObjectSpawn(0x0100, 0x0130,
                Sonic2ObjectIds.OOZ_LAUNCHER, 0x01, 0, false, 0);
        ObjectSpawn ballSpawn = new ObjectSpawn(0x0100, 0x0080,
                Sonic2ObjectIds.LAUNCHER_BALL, 0x00, 0, false, 0);
        TestablePlayableSprite player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        player.setGameRulesForTest(GameRules.SONIC_2);
        player.setCentreX((short) launcherSpawn.x());
        player.setCentreY((short) (launcherSpawn.y() - 8));

        var constructor = OOZLauncherObjectInstance.class.getDeclaredConstructor(
                ObjectSpawn.class, String.class, boolean.class);
        constructor.setAccessible(true);
        OOZLauncherObjectInstance launcher = constructor.newInstance(launcherSpawn, "OOZLauncher", true);
        LauncherBallObjectInstance ball = new LauncherBallObjectInstance(ballSpawn, "LauncherBall");
        StubObjectServices services = new StubObjectServices()
                .withPlayerQuery(new ObjectPlayerQuery(() -> player, () -> List.of()));
        launcher.setServices(services);
        ball.setServices(services);
        launcher.update(0, player);
        assertEquals(-0x0800, player.getYSpeed());

        player.setCentreY((short) 0x0092);
        if (!entryLauncherRunsFirst) {
            ball.update(1, player);
            assertEquals(0x0092, player.getCentreY() & 0xFFFF);
        }
        launcher.update(1, player);
        assertEquals(0x008A, player.getCentreY() & 0xFFFF);
        assertEquals(0x0800, player.getGSpeed() & 0xFFFF);

        ball.update(entryLauncherRunsFirst ? 1 : 2, player);

        assertEquals(ballSpawn.y(), player.getCentreY() & 0xFFFF);
        assertEquals(0, player.getYSpeed());
        assertEquals(0x1000, player.getGSpeed() & 0xFFFF);
        assertSame(ball, player.getLatchedSolidObjectInstance());
    }

    @Test
    void steamSpringLaunchClearsObjectRideState() throws Exception {
        ObjectManager objectManager = mock(ObjectManager.class);
        SteamSpringObjectInstance spring = new SteamSpringObjectInstance(
                new ObjectSpawn(0x2000, 0x0400, Sonic2ObjectIds.STEAM_SPRING, 0x00, 0, false, 0));
        spring.setServices(new StubObjectServices() {
            @Override
            public ObjectManager objectManager() {
                return objectManager;
            }
        });

        TestablePlayableSprite player = new TestablePlayableSprite("sonic", (short) 0x2000, (short) 0x0400);
        player.setOnObject(true);
        player.setAir(false);

        Method applySpring = SteamSpringObjectInstance.class.getDeclaredMethod(
                "applySpring", com.openggf.sprites.playable.AbstractPlayableSprite.class);
        applySpring.setAccessible(true);
        applySpring.invoke(spring, player);

        assertFalse(player.isOnObject(),
                "Obj42 spring launch must clear status.player.on_object like ROM loc_26798");
        verify(objectManager).clearRidingObject(player);
    }

    @Test
    void steamSpringRendersPistonMappingFrameSeven() {
        PatternSpriteRenderer renderer = mock(PatternSpriteRenderer.class);
        when(renderer.isReady()).thenReturn(true);
        ObjectRenderManager renderManager = mock(ObjectRenderManager.class);
        when(renderManager.getRenderer(Sonic2ObjectArtKeys.MTZ_STEAM_PISTON)).thenReturn(renderer);

        SteamSpringObjectInstance spring = new SteamSpringObjectInstance(
                new ObjectSpawn(0x2000, 0x0400, Sonic2ObjectIds.STEAM_SPRING, 0x00, 0, false, 0));
        spring.setServices(new StubObjectServices() {
            @Override
            public ObjectRenderManager renderManager() {
                return renderManager;
            }
        });

        spring.appendRenderCommands(new ArrayList<GLCommand>());

        verify(renderer).drawFrameIndex(7, 0x2000, 0x0410, false, false);
    }

    @Test
    void steamSpringRightEdgeUsesRomInclusiveSolidObjectGate() {
        SteamSpringObjectInstance spring = new SteamSpringObjectInstance(
                new ObjectSpawn(0x04B0, 0x0140, Sonic2ObjectIds.STEAM_SPRING, 0x00, 0, false, 0));
        spring.snapshotPreUpdatePosition();
        ObjectManager manager = buildSingleObjectManager(spring);

        TestablePlayableSprite tails = new TestablePlayableSprite("tails", (short) 0, (short) 0);
        tails.setWidth(18);
        tails.setHeight(18);
        tails.setAir(false);
        tails.setXSpeed((short) -0x100);
        tails.setGSpeed((short) -0x100);
        tails.setCentreX((short) 0x04CB);
        tails.setCentreY((short) 0x0150);

        com.openggf.level.objects.SolidObjectPassTestSupport.resolveSolidCheckpoints(manager, tails);

        assertTrue(tails.getPushing(),
                "Obj42 SolidObject_cont uses bhi, so relX == $1B*2 must still set Status_Push");
        assertEquals(0, tails.getXSpeed());
        assertEquals(0, tails.getGSpeed());
        assertEquals(0x04CB, tails.getCentreX(),
                "Exact right-edge contact has zero shove distance and should not move Tails");
    }

    @Test
    void steamSpringReleasesItsPushLatchAfterRising() {
        SteamSpringObjectInstance spring = new SteamSpringObjectInstance(
                new ObjectSpawn(0x0140, 0x0400, Sonic2ObjectIds.STEAM_SPRING, 0, 0, false, 0));
        spring.setServices(new StubObjectServices());
        ObjectManager manager = buildSingleObjectManager(spring);
        TestablePlayableSprite player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        player.setGameRulesForTest(GameRules.SONIC_2);

        spring.update(0, player);
        player.setCentreX((short) (spring.getX() - spring.getSolidParams().halfWidth() + 1));
        player.setCentreY((short) spring.getY());
        player.setAir(false);
        player.setXSpeed((short) 0x0080);
        spring.snapshotPreUpdatePosition();
        com.openggf.level.objects.SolidObjectPassTestSupport.resolveSolidCheckpoints(manager, player, true);
        assertTrue(player.getPushing());

        int oldY = spring.getY();
        spring.update(1, player);
        assertEquals(oldY - 8, spring.getY());
        player.setCentreX((short) (spring.getX() - spring.getSolidParams().halfWidth() - 1));
        spring.snapshotPreUpdatePosition();
        com.openggf.level.objects.SolidObjectPassTestSupport.resolveSolidCheckpoints(manager, player, true);

        assertFalse(player.getPushing(), "The same Obj42 slot still owns the push bit after rising");
    }

    @Test
    void arzBossPillarKeepsSolidLatchInItsMovingSstSlot() {
        ARZBossPillar pillar = new ARZBossPillar(
                new ObjectSpawn(0x2B70, 0x0510, Sonic2ObjectIds.ARZ_BOSS, 0x04, 1, false, 0),
                null);

        assertTrue(pillar.usesInstanceSolidStateLatchKey(),
                "Obj89 pillar movement rewrites y_pos while its push bit remains owned by the same SST slot");
    }

    @Test
    void springboardSuppressesNativeObjectEdgeBalance() {
        SpringboardObjectInstance springboard = new SpringboardObjectInstance(
                new ObjectSpawn(0x07A4, 0x02E9, Sonic2ObjectIds.SPRINGBOARD, 0x00, 0, false, 0),
                "Springboard");

        assertTrue(springboard.suppressesObjectEdgeBalance(),
                "Obj40_Init sets status.npc.no_balancing before entering the sloped-solid routine");
    }

    @Test
    void mczDrawbridgeSuppressesNativeObjectEdgeBalance() {
        MCZDrawbridgeObjectInstance bridge = new MCZDrawbridgeObjectInstance(
                new ObjectSpawn(0x0308, 0x0588, Sonic2ObjectIds.MCZ_DRAWBRIDGE, 0, 0, false, 0),
                "MCZDrawbridge");

        assertTrue(bridge.suppressesObjectEdgeBalance(),
                "Obj81_Init sets the no_balancing bit on the solid drawbridge parent");
    }

    @Test
    void loweredMczDrawbridgeRetiresAgainstItsHinge() throws Exception {
        var bridge = new MCZDrawbridgeObjectInstance(
                new ObjectSpawn(0x0278, 0x0500, Sonic2ObjectIds.MCZ_DRAWBRIDGE, 0, 0, false, 0),
                "MCZDrawbridge");
        setIntField(bridge, "collisionX", 0x0278 + 0x48);

        assertFalse(S2ObjectWindowing.markObjGone(bridge.getX(), 0x0300));
        assertTrue(S2ObjectWindowing.markObjGone(bridge.getOutOfRangeReferenceX(), 0x0300));
    }

    @Test
    void swingingPlatformUsesNativeHeightForBothLandingAndRiding() {
        SwingingPlatformObjectInstance platform = new SwingingPlatformObjectInstance(
                new ObjectSpawn(0x0400, 0x0300, Sonic2ObjectIds.SWINGING_PLATFORM, 1, 0, false, 0),
                "SwingingPlatform");

        var params = platform.getSolidParams();
        assertEquals(0x11, params.airHalfHeight(), "Obj15 passes y_radius + 1 for a new landing");
        assertEquals(0x11, params.groundHalfHeight(), "PlatformObject2 reuses d3 for a rider");
    }

    @Test
    void mczStomperKeepsSolidLatchInItsMovingSstSlot() {
        StomperObjectInstance stomper = new StomperObjectInstance(
                new ObjectSpawn(0x1230, 0x06A0, Sonic2ObjectIds.STOMPER, 0x00, 0, false, 0),
                "Stomper");

        assertTrue(stomper.usesInstanceSolidStateLatchKey(),
                "Obj2A changes y_pos throughout its cycle while one SST slot owns its contact bits");
        assertTrue(stomper.getSolidRoutineProfile().inclusiveRightEdge(),
                "Obj2A's standard SolidObject BHI gate accepts relX == 2*d1");
        assertTrue(stomper.preservesEdgeSubpixelMotion(),
                "Obj2A exact-edge AtEdge contact must preserve velocity and x_sub");
    }

    @Test
    void arzBossPillarUsesStandardSolidObjectRightEdge() {
        ARZBossPillar pillar = new ARZBossPillar(
                new ObjectSpawn(0x2A50, 0x0488, Sonic2ObjectIds.ARZ_BOSS, 0x04, 0, false, 0),
                null);

        assertTrue(pillar.usesInclusiveRightEdge(),
                "Obj89's standard SolidObject BHI gate accepts relX == 2*d1");
        assertTrue(pillar.preservesEdgeSubpixelMotion(),
                "Obj89's exact-edge d0=0 correction preserves the native x_sub low word");
    }

    @Test
    void arzBossArrowKeepsClearedNativeBalanceWidth() {
        ARZBossArrow arrow = new ARZBossArrow(
                new ObjectSpawn(0x2A77, 0x0481, Sonic2ObjectIds.ARZ_BOSS, 0x06, 0, false, 0),
                null, null, false);

        assertEquals(0, arrow.getBalanceWidthPixels(),
                "Obj89's arrow allocation leaves width_pixels cleared even though its solid collision is wider");
    }

    @Test
    void steamPuffDoesNotUseMarkObjGoneUnloadWindow() {
        SteamPuffObjectInstance puff = new SteamPuffObjectInstance(0x0208, 0x0270, true);

        assertTrue(puff.usesCustomOutOfRangeCheck(),
                "Obj42 routine 4 tails to DisplaySprite, not MarkObjGone");
        assertFalse(puff.isCustomOutOfRange(0x0306),
                "Obj42 steam puffs must survive off-screen until their animation deletes them");
    }

    @Test
    void spikyBlockRendersParentBlockMappingFrameFour() {
        PatternSpriteRenderer renderer = mock(PatternSpriteRenderer.class);
        when(renderer.isReady()).thenReturn(true);
        ObjectRenderManager renderManager = mock(ObjectRenderManager.class);
        when(renderManager.getRenderer(Sonic2ObjectArtKeys.MTZ_SPIKE_BLOCK)).thenReturn(renderer);

        SpikyBlockObjectInstance block = new SpikyBlockObjectInstance(
                new ObjectSpawn(0x1800, 0x0500, Sonic2ObjectIds.SPIKY_BLOCK, 0x00, 0, false, 0),
                "SpikyBlock");
        block.setServices(new StubObjectServices() {
            @Override
            public ObjectRenderManager renderManager() {
                return renderManager;
            }
        });

        block.appendRenderCommands(new ArrayList<GLCommand>());

        verify(renderer).drawFrameIndex(4, 0x1800, 0x0500, false, false);
    }

    @Test
    void extendedSpikyBlockSpikeRetiresAgainstItsOrigin() {
        var spike = new SpikyBlockSpikeInstance(
                new ObjectSpawn(0x1770, 0x0700, Sonic2ObjectIds.SPIKY_BLOCK, 0, 0, false, 0),
                "SpikyBlock-Spike", 1, 0);
        spike.setServices(new TestObjectServices());

        spike.update(1, null);
        spike.update(2, null);

        assertEquals(0x1780, spike.getX());
        assertFalse(S2ObjectWindowing.markObjGone(spike.getOutOfRangeReferenceX(), 0x1520));
    }

    @Test
    void signpostSurvivesMetropolisAct2WhenServicesUseRomZoneId() {
        ObjectManager objectManager = mock(ObjectManager.class);
        SonicConfigurationService config = mock(SonicConfigurationService.class);
        when(config.getString(SonicConfiguration.MAIN_CHARACTER_CODE)).thenReturn("sonic");
        SignpostObjectInstance signpost = new SignpostObjectInstance(
                new ObjectSpawn(0x2800, 0x0300, 0x0D, 0x00, 0, true, 0),
                "Signpost");
        signpost.setServices(new ZoneActServices(objectManager, Sonic2ZoneConstants.ROM_ZONE_MTZ, 1, config));

        signpost.update(0, new TestablePlayableSprite("sonic", (short) 0x2700, (short) 0x0300));

        assertFalse(signpost.isDestroyed(),
                "Obj0D must keep the MTZ Act 2 signpost when currentZone is the ROM zone id");
        verify(objectManager, never()).markRemembered(signpost.getSpawn());
    }

    @Test
    void mtzAct3LongPlatformUsesRomZoneIdForTwoStopConveyor() throws Exception {
        MTZLongPlatformObjectInstance platform = new MTZLongPlatformObjectInstance(
                new ObjectSpawn(0x1CBE, 0x0300, Sonic2ObjectIds.MTZ_LONG_PLATFORM, 0x05, 0, false, 0));
        platform.setServices(new ZoneActServices(null, Sonic2ZoneConstants.ROM_ZONE_MTZ_3, 0, null));

        platform.update(0, new TestablePlayableSprite("sonic", (short) 0x1CBE, (short) 0x02E0));

        assertEquals(0, intField(platform, "moveSubtype"),
                "MTZ Act 3 subtype-5 conveyor must stop at the first MTZ3 stop point");
        assertEquals(0x1CC0, platform.getX(),
                "Regression setup should land exactly on the first MTZ3 stop point");
    }

    @Test
    void mtzAct3LongPlatformKeepsMovingRightThroughMtz12StopPoint() throws Exception {
        MTZLongPlatformObjectInstance platform = new MTZLongPlatformObjectInstance(
                new ObjectSpawn(0x1BBE, 0x04C8, Sonic2ObjectIds.MTZ_LONG_PLATFORM, 0x05, 0, false, 0));
        platform.setServices(new ZoneActServices(null, Sonic2ZoneConstants.ROM_ZONE_MTZ_3, 0, null));

        platform.update(0, new TestablePlayableSprite("sonic", (short) 0x1BBE, (short) 0x04AC));
        platform.update(1, new TestablePlayableSprite("sonic", (short) 0x1BC0, (short) 0x04AC));

        assertEquals(0x1BC2, platform.getX(),
                "ROM Obj65 loc_26E4A only treats $1BC0 as a reverse point outside metropolis_zone_2");
        assertEquals(5, intField(platform, "moveSubtype"),
                "MTZ3 must continue subtype-5 conveyor motion until $1CC0 or $2940");
    }

    @Test
    void mtzLongPlatformProximityChecksNativeSidekick() throws Exception {
        MTZLongPlatformObjectInstance platform = new MTZLongPlatformObjectInstance(
                new ObjectSpawn(0x0AA0, 0x076C, Sonic2ObjectIds.MTZ_LONG_PLATFORM, 0x13, 0, false, 0x076C));
        TestablePlayableSprite sonic = new TestablePlayableSprite("sonic", (short) 0x0A40, (short) 0x076E);
        TestablePlayableSprite tails = new TestablePlayableSprite("tails", (short) 0x0A85, (short) 0x076E);
        tails.setCpuControlled(true);
        platform.setServices(new StubObjectServices().withPlayerQuery(
                new ObjectPlayerQuery(() -> sonic, () -> List.of(tails))));
        setIntField(platform, "currentDist", 0x40);
        setIntField(platform, "x", 0x0A60);

        platform.update(0, sonic);

        assertEquals(0x40, intField(platform, "currentDist"),
                "Obj65 loc_26D94 checks Sidekick after MainCharacter before retracting");
        assertEquals(0x0A60, platform.getX(),
                "A native P2/Tails inside the proximity box must keep the fully extended platform stationary");
    }

    @Test
    void mtzLongPlatformDefersBit7ChildCogUntilFirstRoutinePass() {
        ObjectManager objectManager = mock(ObjectManager.class);
        StubObjectServices services = new StubObjectServices() {
            @Override
            public ObjectManager objectManager() {
                return objectManager;
            }
        };

        MTZLongPlatformObjectInstance platform = ObjectConstructionContext.construct(services,
                () -> new MTZLongPlatformObjectInstance(
                        new ObjectSpawn(0x0600, 0x01B0, Sonic2ObjectIds.MTZ_LONG_PLATFORM, 0x80, 0, false, 0)));
        platform.setServices(services);

        verify(objectManager, never()).addDynamicObjectAfterCurrent(
                org.mockito.ArgumentMatchers.any(AbstractObjectInstance.class));

        platform.update(0, new TestablePlayableSprite("sonic", (short) 0x0600, (short) 0x01B0));

        verify(objectManager).addDynamicObjectAfterCurrent(
                org.mockito.ArgumentMatchers.argThat(MTZLongPlatformCogInstance.class::isInstance));
    }

    @Test
    void mtzLongPlatformLandingWidthUsesRomWidthPixels() {
        MTZLongPlatformObjectInstance platform = new MTZLongPlatformObjectInstance(
                new ObjectSpawn(0x0B20, 0x076C, Sonic2ObjectIds.MTZ_LONG_PLATFORM, 0x13, 1, false, 0x276C));

        assertEquals(0x25, platform.getSolidParams().halfWidth(),
                "Obj65 passes width_pixels+$5 to SolidObject");
        assertEquals(0x20, platform.getTopLandingHalfWidth(null, platform.getSolidParams().halfWidth()),
                "SolidObject_Landed re-reads Obj65 width_pixels, not the common width_pixels+$B default");
    }

    @Test
    void mtzLongPlatformMappingFrameOneSuppressesObjectEdgeBalance() {
        MTZLongPlatformObjectInstance normalPlatform = new MTZLongPlatformObjectInstance(
                new ObjectSpawn(0x0B20, 0x076C, Sonic2ObjectIds.MTZ_LONG_PLATFORM, 0x00, 0, false, 0));
        MTZLongPlatformObjectInstance noBalancePlatform = new MTZLongPlatformObjectInstance(
                new ObjectSpawn(0x0B20, 0x076C, Sonic2ObjectIds.MTZ_LONG_PLATFORM, 0x10, 0, false, 0));

        assertFalse(normalPlatform.suppressesObjectEdgeBalance(),
                "Obj65 mapping_frame 0 leaves status.npc.no_balancing clear");
        assertTrue(noBalancePlatform.suppressesObjectEdgeBalance(),
                "Obj65_Init sets status.npc.no_balancing when mapping_frame == 1 (s2.asm:52865-52870)");
    }

    @Test
    void mtzLongPlatformBalanceUsesRomWidthPixels() {
        MTZLongPlatformObjectInstance mtz3Conveyor = new MTZLongPlatformObjectInstance(
                new ObjectSpawn(0x19C0, 0x04C8, Sonic2ObjectIds.MTZ_LONG_PLATFORM, 0x04, 1, false, 0));
        MTZLongPlatformObjectInstance widePlatform = new MTZLongPlatformObjectInstance(
                new ObjectSpawn(0x0B20, 0x076C, Sonic2ObjectIds.MTZ_LONG_PLATFORM, 0x10, 0, false, 0));

        assertEquals(0x40, mtz3Conveyor.getBalanceWidthPixels(),
                "MTZ3 Obj65 subtype $04 balances against its $40 width_pixels, not rendered bounds");
        assertEquals(0x20, widePlatform.getBalanceWidthPixels(),
                "Obj65 subtype $10 balances against the width selected by its ROM property offset");
    }

    @Test
    void mtzLongPlatformOptsIntoZeroXSpeedLeftSideStopCharacter() {
        MTZLongPlatformObjectInstance platform = new MTZLongPlatformObjectInstance(
                new ObjectSpawn(0x1090, 0x01EC, Sonic2ObjectIds.MTZ_LONG_PLATFORM, 0x00, 0, false, 0));

        assertTrue(platform.zeroXSpeedStopsOnLeftSideContact(),
                "Obj65 reaches S2 SolidObject_InsideLeft with x_vel == 0; that falls through to "
                        + "SolidObject_StopCharacter and clears inertia (docs/s2disasm/s2.asm:35424-35439)");
    }

    @Test
    void mczRotPformsUseSolidObjectContStatusTiming() {
        MCZRotPformsObjectInstance platform = new MCZRotPformsObjectInstance(
                new ObjectSpawn(0x0E80, 0x05A0, Sonic2ObjectIds.MCZ_ROT_PFORMS, 0x00, 0, false, 0),
                "MCZRotPforms");
        TestablePlayableSprite sonic = new TestablePlayableSprite("sonic", (short) 0x0EAB, (short) 0x05F0);
        TestablePlayableSprite tails = new TestablePlayableSprite("tails", (short) 0x0EAB, (short) 0x05F0);
        tails.setCpuControlled(true);

        assertTrue(platform.usesInclusiveRightEdge(),
                "Obj6A reaches JmpTo13_SolidObject, and SolidObject_cont rejects the right edge with bhi "
                        + "(docs/s2disasm/s2.asm:54276,54301,35344-35354)");
        assertTrue(platform.usesInstanceSolidStateLatchKey(),
                "Obj6A rewrites dynamic spawn coordinates while ROM keeps standing/pushing bits in the live SST slot");
        assertEquals(0x20, platform.getBalanceWidthPixels(),
                "Obj6A balancing consumes the native MTZ width_pixels field");
    }

    @Test
    void slidingSpikesExposeNativeBalanceWidth() {
        SlidingSpikesObjectInstance spikes = new SlidingSpikesObjectInstance(
                new ObjectSpawn(0x0DF7, 0x04B0, Sonic2ObjectIds.SLIDING_SPIKES, 0, 0, false, 0),
                "SlidingSpikes");

        assertEquals(0x40, spikes.getBalanceWidthPixels(),
                "Obj76 balancing uses its $40 width_pixels rather than rendered bounds");
    }

    @Test
    void cpzStaircasePreservesRidingPushOnlyAtLowerStepSideOverlap() {
        CPZStaircaseObjectInstance staircase = new CPZStaircaseObjectInstance(
                new ObjectSpawn(0x2090, 0x0350, Sonic2ObjectIds.CPZ_STAIRCASE, 0x01, 1, false, 0),
                "CPZStaircase");
        for (int frame = 0; frame < 0x20; frame++) {
            staircase.update(frame, null);
        }

        TestablePlayableSprite tails = new TestablePlayableSprite(
                "tails", (short) staircase.getPieceX(2), (short) staircase.getPieceY(2));
        tails.setCpuControlled(true);
        tails.setDirection(Direction.RIGHT);

        assertFalse(staircase.preservesRidingPushStatus(tails),
                "CPZ1 f4351 has Tails near the centre of Obj78 slot 0x1F; ROM has no Status_Push, "
                        + "so TailsCPU_Normal must still consume the +1 FollowRight nudge");

        tails.setDirection(Direction.LEFT);

        tails.setDirection(Direction.RIGHT);
        tails.setCentreX((short) (staircase.getPieceX(3) - staircase.getPieceParams(3).halfWidth()));
        assertTrue(staircase.preservesRidingPushStatus(tails),
                "Obj78's folded multi-piece latch is still needed when the rider is actually pressed "
                        + "into the lower neighbouring child slot's side");

        tails.setCentreY((short) (staircase.getPieceY(3)
                - staircase.getPieceParams(3).airHalfHeight() - tails.getYRadius() - 5));
        assertFalse(staircase.preservesRidingPushStatus(tails),
                "CPZ2 f5296 is horizontally inside the next child edge but vertically above its "
                        + "SolidObject box, so the distant step cannot preserve Status_Push");

        TestablePlayableSprite sonic = new TestablePlayableSprite(
                "sonic", (short) staircase.getPieceX(2), (short) staircase.getPieceY(2));
    }

    @Test
    void cpzStaircaseKeepsStandardSolidObjectExactRightEdgeContact() {
        CPZStaircaseObjectInstance staircase = new CPZStaircaseObjectInstance(
                new ObjectSpawn(0x1510, 0x0702, Sonic2ObjectIds.CPZ_STAIRCASE, 0x01, 1, false, 0),
                "CPZStaircase");

        assertTrue(staircase.getSolidRoutineProfile().inclusiveRightEdge(),
                "Obj78's SolidObject BHI gate accepts relX == 2*d1");
    }

    @Test
    void mtzPlatformKeepsStandardSolidObjectExactRightEdgeContact() {
        MTZPlatformObjectInstance platform = new MTZPlatformObjectInstance(
                new ObjectSpawn(0x1ECE, 0x0670, Sonic2ObjectIds.MTZ_PLATFORM, 0x04, 0, false, 0),
                "CPZSquarePform");

        assertTrue(platform.getSolidRoutineProfile().inclusiveRightEdge(),
                "Obj6B's SolidObject BHI gate accepts relX == 2*d1");
    }

    @Test
    void cpzStaircaseKeepsCurrentPushWhenFacingHigherAdjacentStep() {
        CPZStaircaseObjectInstance staircase = new CPZStaircaseObjectInstance(
                new ObjectSpawn(0x1510, 0x0702, Sonic2ObjectIds.CPZ_STAIRCASE, 0x01, 1, false, 0),
                "CPZStaircase");
        for (int frame = 0; frame < 0x20; frame++) {
            staircase.update(frame, null);
        }

        TestablePlayableSprite tails = new TestablePlayableSprite(
                "tails", (short) (staircase.getPieceX(1) - 5), (short) staircase.getPieceY(1));
        tails.setCpuControlled(true);
        tails.setDirection(Direction.LEFT);

        assertTrue(staircase.preservesRidingPushStatus(tails),
                "CPZ2 f5285 has Tails on the lower Obj78 child facing the higher child slot; "
                        + "the ROM child SolidObject pass leaves Tails' current Status_Push visible "
                        + "for TailsCPU_Normal's push bypass");

        TestablePlayableSprite sonic = new TestablePlayableSprite(
                "sonic", (short) (staircase.getPieceX(1) - 5), (short) staircase.getPieceY(1));
        sonic.setDirection(Direction.LEFT);
        assertTrue(staircase.preservesRidingPushStatus(sonic),
                "The same folded child-slot push is visible to Sonic_Stat_Record_Buf when Sonic is "
                        + "also pressed into the higher Obj78 child slot, as at CPZ2 f5221");

        tails.setCentreX((short) (staircase.getPieceX(3) - 5));
    }

    @Test
    void mtzConveyorUsesPlatformObjectD3ForLandingSnap() {
        ConveyorObjectInstance conveyor = new ConveyorObjectInstance(
                new ObjectSpawn(0x1720, 0x0519, Sonic2ObjectIds.CONVEYOR, 0x01, 0, false, 0),
                "Conveyor");

        assertEquals(8, conveyor.getSolidParams().groundHalfHeight(),
                "Obj6C_Main passes d3=8 to PlatformObject for both ChkYRange and MvSonicOnPtfm");
    }

    @Test
    void mtzLongPlatformOutOfRangeUsesStoredBaseX() throws Exception {
        MTZLongPlatformObjectInstance platform = new MTZLongPlatformObjectInstance(
                new ObjectSpawn(0x0B20, 0x076C, Sonic2ObjectIds.MTZ_LONG_PLATFORM, 0x13, 1, false, 0x276C));
        setIntField(platform, "x", 0x0AE0);

        assertEquals(0x0B20, platform.getOutOfRangeReferenceX(),
                "Obj65 loc_26C1C checks objoff_34, not moving x_pos(a0), for MarkObjGone");
    }

    @Test
    void genericPlatformOutOfRangeUsesStoredOriginX() throws Exception {
        ARZPlatformObjectInstance platform = new ARZPlatformObjectInstance(
                new ObjectSpawn(0x1940, 0x06C8, Sonic2ObjectIds.GENERIC_PLATFORM_A, 0x01, 0, false, 0x06C8),
                "GenericPlatform");
        setIntField(platform, "x", 0x190D);

        assertEquals(0x1940, platform.getOutOfRangeReferenceX(),
                "Obj18_Despawn checks obj18_x_origin, not moving x_pos(a0), before deleting");
    }

    @Test
    void largeRotPformOutOfRangeUsesStoredBaseX() throws Exception {
        LargeRotPformObjectInstance platform = new LargeRotPformObjectInstance(
                new ObjectSpawn(0x0BC0, 0x06C0, Sonic2ObjectIds.LARGE_ROT_PFORM, 0x20, 1, false, 0x26C0),
                "LargeRotPform");
        setIntField(platform, "x", 0x0B9A);

        assertEquals(0x0BC0, platform.getOutOfRangeReferenceX(),
                "Obj6E loc_28466 checks objoff_34, not moving x_pos(a0), for MarkObjGone");
    }

    @Test
    void largeRotPformUsesSubtypeWidthForRiderBalance() {
        LargeRotPformObjectInstance platform = new LargeRotPformObjectInstance(
                new ObjectSpawn(0x0400, 0x0240, Sonic2ObjectIds.LARGE_ROT_PFORM, 0x10, 0, false, 0),
                "LargeRotPform");

        assertEquals(0x28, platform.getBalanceWidthPixels());
        assertEquals(0x33, platform.getSolidParams().halfWidth());
    }

    @Test
    void mtzPlatformOutOfRangeUsesStoredBaseX() throws Exception {
        MTZPlatformObjectInstance platform = new MTZPlatformObjectInstance(
                new ObjectSpawn(0x0BC0, 0x0630, Sonic2ObjectIds.MTZ_PLATFORM, 0x02, 1, false, 0x2630),
                "MTZPlatform");
        setIntField(platform, "x", 0x0B63);

        assertEquals(0x0BC0, platform.getOutOfRangeReferenceX(),
                "Obj6B_Main checks objoff_34, not moving x_pos(a0), for MarkObjGone2");
    }

    @Test
    void cnzRectBlockExposesLiveNativePositionAndBalanceWidth() {
        CNZRectBlocksObjectInstance block = new CNZRectBlocksObjectInstance(
                new ObjectSpawn(0x1380, 0x0410, Sonic2ObjectIds.CNZ_RECT_BLOCKS, 0x00, 0, false, 0),
                "CNZRectBlocks");

        assertEquals(0x1358, block.getX());
        assertEquals(0x0428, block.getY());
        assertEquals(0x08, block.getBalanceWidthPixels());
        assertEquals(0, block.getSolidParams().offsetX());
        assertEquals(0, block.getSolidParams().offsetY());
        assertEquals(block.getX(), block.tailCallD4(block.getX() + 8));
        assertEquals(0x1380, block.getOutOfRangeReferenceX(),
                "ObjD2 unloads against objoff_30 rather than its moving x_pos");
        assertFalse(block.suppressesObjectEdgeBalance());
    }

    @Test
    void mtzPlatformExposesSubtypeWidthToObjectBalance() {
        MTZPlatformObjectInstance widePlatform = new MTZPlatformObjectInstance(
                new ObjectSpawn(0x0460, 0x052C, Sonic2ObjectIds.MTZ_PLATFORM, 0x07, 0, false, 0),
                "MTZPlatform");
        MTZPlatformObjectInstance narrowPlatform = new MTZPlatformObjectInstance(
                new ObjectSpawn(0x0460, 0x052C, Sonic2ObjectIds.MTZ_PLATFORM, 0x10, 0, false, 0),
                "MTZPlatform");

        assertEquals(0x20, widePlatform.getBalanceWidthPixels());
        assertEquals(0x10, narrowPlatform.getBalanceWidthPixels());
        assertFalse(widePlatform.suppressesObjectEdgeBalance());
    }

    @Test
    void s2SpikesExposeNativeBalanceWidth() {
        SpikeObjectInstance spikes = new SpikeObjectInstance(
                new ObjectSpawn(0x100, 0x100, Sonic2ObjectIds.SPIKES, 0x30, 0, false, 0),
                "Spikes");

        assertEquals(0x40, spikes.getBalanceWidthPixels());
        assertEquals(0x4B, spikes.getSolidParams().halfWidth());
    }

    @Test
    void s2SpikesUseLiveRollingRadiusForBottomOverlap() {
        SpikeObjectInstance spikes = new SpikeObjectInstance(
                new ObjectSpawn(0x0C40, 0x0650, Sonic2ObjectIds.SPIKES, 0x30, 2, false, 0x4650),
                "Spikes");

        assertTrue(spikes.fullSolidBottomOverlapUsesCurrentYRadiusOnly(null),
                "Obj36 SolidObject_cont doubles live y_radius(a1), so rolling underside contact must not use stand radius");
    }

    @Test
    void s2SpikesUseSolidObjectAirborneStaleStandingBitReturn() {
        SpikeObjectInstance spikes = new SpikeObjectInstance(
                new ObjectSpawn(0x0C40, 0x0650, Sonic2ObjectIds.SPIKES, 0x30, 2, false, 0x4650),
                "Spikes");

        assertTrue(spikes.airborneStaleStandingBitReturnsNoContact(null),
                "Obj36 calls the shared SolidObject path; an airborne stale standing bit returns before new contact");
    }

    @Test
    void spikeTouchChkHurt2RewindsCurrentYVelocityBeforeHurt() {
        ObjectManager objectManager = mock(ObjectManager.class);
        when(objectManager.getPreContactYSpeed()).thenReturn((short) 0xFE30);
        SpikeObjectInstance spikes = new SpikeObjectInstance(
                new ObjectSpawn(0x0C40, 0x0650, Sonic2ObjectIds.SPIKES, 0x30, 2, false, 0x4650),
                "Spikes");
        spikes.setServices(new StubObjectServices() {
            @Override
            public ObjectManager objectManager() {
                return objectManager;
            }
        });
        PlayableEntity tails = mock(PlayableEntity.class);
        when(tails.isCpuControlled()).thenReturn(true);
        when(tails.getYSpeed()).thenReturn((short) 0xFE68);

        spikes.onSolidContact(tails, new SolidContact(false, false, true, false, false), 0);

        InOrder order = inOrder(tails);
        order.verify(tails).move((short) 0, (short) 0x0198);
        order.verify(tails).applyHurt(0x0C40, DamageCause.SPIKE);
        verify(tails, never()).applyHurt(0x0C40);
        verify(objectManager, never()).getPreContactYSpeed();
    }

    @Test
    void spikeTouchChkHurt2SkipsAfterSolidObjectCrushDeath() {
        SpikeObjectInstance spikes = new SpikeObjectInstance(
                new ObjectSpawn(0x0C40, 0x0650, Sonic2ObjectIds.SPIKES, 0x30, 2, false, 0x4650),
                "Spikes");
        spikes.setServices(new StubObjectServices());
        PlayableEntity tails = mock(PlayableEntity.class);
        when(tails.getDead()).thenReturn(true);
        when(tails.isCpuControlled()).thenReturn(true);
        when(tails.getYSpeed()).thenReturn((short) 0xFE68);

        spikes.onSolidContact(tails, new SolidContact(false, false, true, false, false), 0);

        verify(tails, never()).move((short) 0, (short) 0x0198);
        verify(tails, never()).applyHurt(0x0C40);
        verify(tails, never()).applyHurtOrDeath(0x0C40, true, false);
    }

    @Test
    void mtzPlatformsExposeFullSolidRoutineProfiles() {
        MTZPlatformObjectInstance platform = new MTZPlatformObjectInstance(
                new ObjectSpawn(0x1000, 0x0300, Sonic2ObjectIds.MTZ_PLATFORM, 0x00, 0, false, 0),
                "MTZPlatform");
        MTZLongPlatformObjectInstance longPlatform = new MTZLongPlatformObjectInstance(
                new ObjectSpawn(0x1400, 0x0300, Sonic2ObjectIds.MTZ_LONG_PLATFORM, 0x00, 0, false, 0));

        SolidRoutineProfile profile = platform.getSolidRoutineProfile();
        SolidRoutineProfile longProfile = longPlatform.getSolidRoutineProfile();

        assertEquals(SolidRoutineKind.FULL_SOLID, profile.kind());
        assertEquals(platform.isTopSolidOnly(), profile.topSolidOnly());
        assertEquals(platform.usesStickyContactBuffer(), profile.stickyContactBuffer());
        assertEquals(SolidRoutineKind.FULL_SOLID, longProfile.kind());
        assertEquals(longPlatform.isTopSolidOnly(), longProfile.topSolidOnly());
        assertEquals(longPlatform.usesStickyContactBuffer(), longProfile.stickyContactBuffer());
        assertEquals(longPlatform.tailCallD4(0x1234) == 0x1234,
                longProfile.carriesAirborneRiderAfterExitPlatform());
    }

    @Test
    void mtzPlatformType5StandingContactPreservesYSubpixelWhenArmingFall() throws Exception {
        MTZPlatformObjectInstance platform = new MTZPlatformObjectInstance(
                new ObjectSpawn(0x0460, 0x04EC, Sonic2ObjectIds.MTZ_PLATFORM, 0x05, 0, false, 0),
                "MTZPlatform");
        TestablePlayableSprite player = new TestablePlayableSprite("sonic", (short) 0x0460, (short) 0x052C);
        setIntField(platform, "yFixed", (0x04EC << 16) | 0xF000);

        platform.onSolidContact(player, new SolidContact(true, false, false, true, false), 0);
        platform.update(1, player);

        assertEquals(6, intField(platform, "moveType"),
                "Obj6B type 5 must consume the standing bit on the following Obj6B dispatch");
        assertEquals(platform.getY() << 16 | 0xF000, intField(platform, "yFixed"),
                "Obj6B type 5 uses move.w y_pos and must preserve y_sub for the following ObjectMove");
    }

    @Test
    void mtzPlatformFallingUsesRomSixteenBitSubpixelCarry() throws Exception {
        MTZPlatformObjectInstance platform = new MTZPlatformObjectInstance(
                new ObjectSpawn(0x0460, 0x04EC, Sonic2ObjectIds.MTZ_PLATFORM, 0x06, 0, false, 0),
                "MTZPlatform");
        platform.setServices(new StubObjectServices());
        setIntField(platform, "yFixed", (0x052C << 16) | 0xF000);
        setIntField(platform, "y", 0x052C);
        setIntField(platform, "yVel", 0x0010);

        platform.update(0, new TestablePlayableSprite("sonic", (short) 0x0460, (short) 0x052C));

        assertEquals(0x052D, platform.getY(),
                "ROM loc_27EE2 adds y_vel<<8 to y_pos.w:y_sub.w, so the preserved low word can carry");
        assertEquals(0x0018, intField(platform, "yVel"));
    }

    @Test
    void mtzPlatformBouncyContactArmsBounceBeforeNextDispatch() throws Exception {
        MTZPlatformObjectInstance platform = new MTZPlatformObjectInstance(
                new ObjectSpawn(0x0460, 0x052C, Sonic2ObjectIds.MTZ_PLATFORM, 0x07, 0, false, 0),
                "MTZPlatform");
        platform.setServices(new StubObjectServices());
        TestablePlayableSprite player = new TestablePlayableSprite("sonic", (short) 0x0460, (short) 0x050C);

        platform.onSolidContact(player, new SolidContact(true, false, false, true, false), 0);
        platform.update(1, player);

        assertEquals(8, intField(platform, "bounceAccel"),
                "ROM Obj6B type 7 consumes the standing bit before the following ObjectMove dispatch");
        assertEquals(8, intField(platform, "yVel"),
                "The first post-contact bouncy dispatch must run ObjectMove with old y_vel then add objoff_38");
    }

    @Test
    void mtzTwinStomperMovesOnDispatchAndRestartsAfterItsNativeCycle() {
        var spawn = new ObjectSpawn(0x0290, 0x05A0, Sonic2ObjectIds.MTZ_TWIN_STOMPERS, 0x01, 0, false, 0);
        var camera = mock(Camera.class);
        var services = new com.openggf.level.objects.TestObjectServices().withCamera(camera);
        var objects = new ObjectManager(List.of(spawn), new Sonic2ObjectRegistry(), 0,
                null, null, null, camera, services);
        services.withDirectObjectManager(objects);
        objects.enableExecThenLoadPlacement();
        objects.reset(0);
        assertTrue(objects.getActiveObjects().isEmpty());

        objects.update(0, null, List.of(), 0, false);
        when(camera.getX()).thenReturn((short) 0x80);
        objects.postCameraPlacementUpdate(0x80);
        var stomper = (MTZTwinStompersObjectInstance) objects.getActiveObjects().iterator().next();

        assertEquals(0x05A0, stomper.getY());
        objects.update(0x80, null, List.of(), 1, false);
        assertEquals(0x05A8, stomper.getY());

        for (int pass = 2; pass <= 197; pass++) {
            objects.update(0x80, null, List.of(), pass, false);
        }
        assertEquals(0x05A0, stomper.getY());
        objects.update(0x80, null, List.of(), 198, false);
        assertEquals(0x05A8, stomper.getY());
    }

    @Test
    void skyChaseCloudKeepsSixteenBitSubpixelAccumulator() throws Exception {
        Camera camera = mock(Camera.class);
        when(camera.getX()).thenReturn((short) 0);
        ParallaxManager parallaxManager = mock(ParallaxManager.class);
        when(parallaxManager.getTornadoVelocityX()).thenReturn(0);
        CloudObjectInstance cloud = new CloudObjectInstance(
                new ObjectSpawn(0x0300, 0x0120, Sonic2ObjectIds.CLOUD, 0x60, 0, false, 0));
        cloud.setServices(new StubObjectServices() {
            @Override
            public Camera camera() {
                return camera;
            }

            @Override
            public ParallaxManager parallaxManager() {
                return parallaxManager;
            }
        });

        cloud.update(0, new TestablePlayableSprite("sonic", (short) 0x0300, (short) 0x0120));

        SubpixelMotion.State motionState = (SubpixelMotion.State) objectField(cloud, "motionState");
        assertEquals(0x02FF, cloud.getX(),
                "ObjB3 ObjectMove should apply the negative fractional carry on the first frame");
        assertEquals(0xC000, motionState.xSub,
                "ObjB3 must preserve the ROM 16.16 low word instead of truncating it to 8 bits");
    }

    @Test
    void collapsingPlatformDefersItsNextSolidCallUntilTheFragmentRoutine() throws Exception {
        var player = new TestablePlayableSprite("knuckles", (short) 0, (short) 0);
        player.setAir(false);
        player.setOnObject(true);
        ObjectSolidExecutionContext solid = mock(ObjectSolidExecutionContext.class);
        StubObjectServices services = new StubObjectServices() {
            @Override
            public ObjectSolidExecutionContext solidExecution() {
                return solid;
            }
        };
        var platform = ObjectConstructionContext.construct(services,
                () -> new CollapsingPlatformObjectInstance(
                        new ObjectSpawn(0x0110, 0x0200, Sonic2ObjectIds.COLLAPSING_PLATFORM, 0, 0, false, 0),
                        "CollapsPform"));
        platform.setServices(services);
        setBooleanField(platform, "stoodOnFlag", true);
        setIntField(platform, "delayCounter", 0);
        when(solid.resolveSolidNowAll()).thenAnswer(call -> {
            player.setOnObject(false);
            player.setAir(true);
            return new SolidCheckpointBatch(platform, Map.of());
        });

        platform.update(0, player);

        verify(solid, never()).resolveSolidNowAll();
        assertTrue(player.isOnObject());
        assertFalse(player.getAir());

        platform.update(1, player);

        verify(solid).resolveSolidNowAll();
        assertFalse(player.isOnObject());
        assertTrue(player.getAir());
    }

    @Test
    void collapsingPlatformFragmentFallDeletesUsingFallingParentY() throws Exception {
        StubObjectServices services = new StubObjectServices();
        CollapsingPlatformObjectInstance platform = ObjectConstructionContext.construct(services,
                () -> new CollapsingPlatformObjectInstance(
                        new ObjectSpawn(0x0240, 0x05D0, Sonic2ObjectIds.COLLAPSING_PLATFORM, 0x00, 0, false, 0),
                        "CollapsPform"));
        platform.setServices(services);
        setBooleanField(platform, "collapsed", true);
        setIntField(platform, "parentY", 0x0700);

        AbstractObjectInstance.updateCameraBounds(0x0200, 0x052C, 0x0340, 0x060C, 0);

        platform.snapshotPreUpdatePosition();
        platform.update(222, new TestablePlayableSprite("sonic", (short) 0x0330, (short) 0x058C));

        assertTrue(platform.isDestroyed(),
                "Obj1F_FragmentFall must delete from the falling parent y_pos, not the original spawn y_pos");
    }

    @Test
    void collapsingPlatformFragmentFallDeletesWhenRenderBoxLeavesScreenLeft() throws Exception {
        StubObjectServices services = new StubObjectServices();
        CollapsingPlatformObjectInstance platform = ObjectConstructionContext.construct(services,
                () -> new CollapsingPlatformObjectInstance(
                        new ObjectSpawn(0x0240, 0x05D0, Sonic2ObjectIds.COLLAPSING_PLATFORM, 0x00, 0, false, 0),
                        "CollapsPform"));
        platform.setServices(services);
        setBooleanField(platform, "collapsed", true);
        setIntField(platform, "parentY", 0x05ED);

        AbstractObjectInstance.updateCameraBounds(0x0285, 0x052C, 0x03C5, 0x060C, 0);

        platform.snapshotPreUpdatePosition();
        platform.update(221, new TestablePlayableSprite("sonic", (short) 0x0330, (short) 0x058C));

        assertTrue(platform.isDestroyed(),
                "Obj1F_FragmentFall must observe DisplaySprite render_flags, not MarkObjGone's 0x80 unload margin");
    }

    @Test
    void collapsingPlatformFragmentFallUsesApproximateRenderHeight() throws Exception {
        StubObjectServices services = new StubObjectServices();
        CollapsingPlatformObjectInstance platform = ObjectConstructionContext.construct(services,
                () -> new CollapsingPlatformObjectInstance(
                        new ObjectSpawn(0x0441, 0x05B0, Sonic2ObjectIds.COLLAPSING_PLATFORM, 0x00, 0, false, 0),
                        "CollapsPform"));
        platform.setServices(services);
        AbstractObjectInstance.updateCameraBounds(0x0428, 0x0506, 0x0568, 0x05E6, 0);
        platform.update(320, new TestablePlayableSprite("sonic", (short) 0x04C0, (short) 0x0555));

        setBooleanField(platform, "collapsed", true);
        setIntField(platform, "parentY", 0x05FA);

        platform.snapshotPreUpdatePosition();
        platform.update(321, new TestablePlayableSprite("sonic", (short) 0x04C0, (short) 0x0555));

        assertFalse(platform.isDestroyed(),
                "Obj1F lacks render_flags.explicit_height, so BuildSprites keeps it through the 32px approximate Y band");
    }

    @Test
    void collapsingPlatformFragmentFallDeletesOnFirstVerticallyOffscreenBuildResult() throws Exception {
        StubObjectServices services = new StubObjectServices();
        CollapsingPlatformObjectInstance platform = ObjectConstructionContext.construct(services,
                () -> new CollapsingPlatformObjectInstance(
                        new ObjectSpawn(0x0441, 0x05B0, Sonic2ObjectIds.COLLAPSING_PLATFORM, 0x00, 0, false, 0),
                        "CollapsPform"));
        platform.setServices(services);
        setBooleanField(platform, "collapsed", true);
        setIntField(platform, "parentY", 0x0606);

        AbstractObjectInstance.updateCameraBounds(0x0428, 0x0506, 0x0568, 0x05E6, 0);

        platform.snapshotPreUpdatePosition();
        platform.update(324, new TestablePlayableSprite("sonic", (short) 0x04C0, (short) 0x0555));
        assertTrue(platform.isDestroyed(),
                "Obj1F_FragmentFall consumes the prior BuildSprites on-screen bit without an artificial CPU grace period");
    }

    @Test
    void collapsingPlatformDelayExpiryReleasesBothCharactersOnAnyObject() throws Exception {
        TestablePlayableSprite sonic = new TestablePlayableSprite("sonic", (short) 0x0330, (short) 0x058C);
        TestablePlayableSprite tails = new TestablePlayableSprite("tails", (short) 0x029D, (short) 0x06FF);
        TestablePlayableSprite extraSidekick = new TestablePlayableSprite("knuckles", (short) 0x0200, (short) 0x0600);
        tails.setAir(true);
        tails.setOnObject(true);
        extraSidekick.setOnObject(true);
        StubObjectServices services = new StubObjectServices()
                .withPlayerQuery(new ObjectPlayerQuery(() -> sonic, () -> List.of(tails, extraSidekick)));
        CollapsingPlatformObjectInstance platform = ObjectConstructionContext.construct(services,
                () -> new CollapsingPlatformObjectInstance(
                        new ObjectSpawn(0x0340, 0x06D0, Sonic2ObjectIds.COLLAPSING_PLATFORM, 0x00, 0, false, 0),
                        "CollapsPform"));
        platform.setServices(services);
        setBooleanField(platform, "inFragmentPhase", true);
        setIntField(platform, "fragmentPhaseDelay", 1);

        platform.update(448, sonic);

        assertFalse(tails.isOnObject(),
                "sub_10B36 clears Sidekick's Status_OnObj whatever object set it");
        assertFalse(sonic.isOnObject());
        assertTrue(extraSidekick.isOnObject(),
                "sub_10B36 runs for MainCharacter and Sidekick only");
    }

    @Test
    void collapsingPlatformFragmentsReuseParentAsFragmentZero() throws Exception {
        ObjectManager objectManager = mock(ObjectManager.class);
        StubObjectServices services = new StubObjectServices() {
                    @Override
                    public ObjectManager objectManager() {
                        return objectManager;
                    }
                };
        CollapsingPlatformObjectInstance platform = ObjectConstructionContext.construct(
                services,
                () -> new CollapsingPlatformObjectInstance(
                        new ObjectSpawn(0x0441, 0x05B0, Sonic2ObjectIds.COLLAPSING_PLATFORM, 0x00, 0, false, 0),
                        "CollapsPform"));
        platform.setServices(services);

        Method collapse = CollapsingPlatformObjectInstance.class.getDeclaredMethod("collapse");
        collapse.setAccessible(true);
        collapse.invoke(platform);

        verify(objectManager, times(6)).addDynamicObject(
                org.mockito.ArgumentMatchers.any(CollapsingPlatformObjectInstance.CollapsingPlatformFragmentInstance.class));
        verify(objectManager).markRemembered(platform.getSpawn());
    }

    @Test
    void mtzCogRotationUsesRomVisibleLevelFrameCounter() {
        LevelManager levelManager = mock(LevelManager.class);
        CogObjectInstance cog = new CogObjectInstance(
                new ObjectSpawn(0x0800, 0x0680, Sonic2ObjectIds.COG, 0x00, 0, false, 0),
                "Cog");
        cog.setServices(new StubObjectServices() {
            @Override
            public LevelManager levelManager() {
                return levelManager;
            }
        });

        // LevelManager now advances at the loop top as the ROM does, so its
        // counter IS the ROM-visible Level_frame_counter during the object pass.
        when(levelManager.getFrameCounter()).thenReturn(0x07EF);
        cog.update(0x6CC1, new TestablePlayableSprite("sonic", (short) 0x0800, (short) 0x0600));
        assertEquals(0x0800, cog.getPieceX(0),
                "ROM-visible Level_frame_counter $07EF is not a $10 boundary, so Obj70 must not rotate yet");

        when(levelManager.getFrameCounter()).thenReturn(0x07F0);
        cog.update(0x6CC2, new TestablePlayableSprite("sonic", (short) 0x0800, (short) 0x0600));
        assertEquals(0x080D, cog.getPieceX(0),
                "ROM-visible Level_frame_counter $07F0 advances Obj70 to the next tooth phase");
    }

    @Test
    void mtzCogTeethSuppressNativeObjectEdgeBalance() {
        CogObjectInstance cog = new CogObjectInstance(
                new ObjectSpawn(0x0100, 0x0100, Sonic2ObjectIds.COG, 0x00, 0, false, 0),
                "Cog");

        assertTrue(cog.suppressesObjectEdgeBalance(),
                "Obj70 copies status.npc.no_balancing to every cog tooth");
    }

    @Test
    void mtzCogFirstMainExecutionRotatesOnCurrentRomLowByteZero() {
        LevelManager levelManager = mock(LevelManager.class);
        CogObjectInstance cog = new CogObjectInstance(
                new ObjectSpawn(0x0380, 0x0400, Sonic2ObjectIds.COG, 0x00, 0, false, 0),
                "Cog");
        cog.setServices(new StubObjectServices() {
            @Override
            public LevelManager levelManager() {
                return levelManager;
            }
        });

        when(levelManager.getFrameCounter()).thenReturn(0x0520);
        cog.update(0x3751, new TestablePlayableSprite("sonic", (short) 0x0380, (short) 0x03A0));

        assertEquals(0x038D, cog.getPieceX(0),
                "A just-streamed Obj70 whose first Main pass lands on Level_frame_counter low byte zero "
                        + "must take the same rotation tick as the copied ROM tooth slots");
        assertEquals(0x03B8, cog.getPieceY(0));
    }

    @Test
    void mtzCogLandingUsesFullRomWidthPixelsWindow() {
        LevelManager levelManager = mock(LevelManager.class);
        when(levelManager.getFrameCounter()).thenReturn(0x04DB);
        CogObjectInstance cog = new CogObjectInstance(
                new ObjectSpawn(0x0480, 0x0480, Sonic2ObjectIds.COG, 0x00, 0, false, 0),
                "Cog");
        cog.setServices(new StubObjectServices() {
            @Override
            public LevelManager levelManager() {
                return levelManager;
            }
        });
        cog.update(0, new TestablePlayableSprite("sonic", (short) 0x0480, (short) 0x0400));
        cog.snapshotPreUpdatePosition();
        ObjectManager manager = buildSingleObjectManager(cog);

        TestablePlayableSprite sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        sonic.setWidth(18);
        sonic.setHeight(38);
        sonic.setAir(false);
        sonic.setAngle((byte) 0x34);
        sonic.setGroundMode(com.openggf.game.GroundMode.LEFTWALL);
        sonic.setXSpeed((short) 0x014B);
        sonic.setYSpeed((short) 0x0444);
        sonic.setGSpeed((short) 0x047A);
        sonic.setCentreX((short) 0x04D0);
        sonic.setCentreY((short) 0x0464);

        com.openggf.level.objects.SolidObjectPassTestSupport.resolveSolidCheckpoints(manager, sonic);

        assertTrue(sonic.isOnObject(),
                "Obj70 SolidObject_Landed re-checks width_pixels=$10, so x_pos +8 from tooth centre must land");
        assertFalse(sonic.getAir());
        assertEquals(0, sonic.getAngle() & 0xFF);
        assertEquals(0, sonic.getYSpeed());
        assertEquals(0x014B, sonic.getGSpeed());
    }

    @Test
    void monitorTopLandingUsesPostMoveCrossingWhenFallingFast() {
        OOZLauncherObjectInstance.clearActiveLaunchers();
        MonitorObjectInstance monitor = new MonitorObjectInstance(
                new ObjectSpawn(0x28F0, 0x0391, Sonic2ObjectIds.MONITOR, 0x00, 0, false, 0),
                "Monitor");
        monitor.snapshotPreUpdatePosition();
        ObjectManager manager = buildSingleObjectManager(monitor);

        TestablePlayableSprite sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0) {
            @Override
            public void setAir(boolean air) {
                setAirForTest(air);
            }
        };
        sonic.setGameRulesForTest(GameRules.SONIC_2);
        sonic.setWidth(18);
        sonic.setHeight(28);
        sonic.setAir(true);
        sonic.setRolling(true);
        sonic.setAnimationId(Sonic2AnimationIds.WALK.id());
        sonic.setXSpeed((short) -0x0060);
        sonic.setYSpeed((short) 0x0690);
        sonic.setGSpeed((short) 0x0001);
        sonic.setCentreX((short) 0x28F4);
        sonic.setCentreY((short) 0x0363);
        sonic.endOfTick();
        // Obj01 has applied this frame's y_vel ($690) before Obj26's slot.
        sonic.setCentreY((short) 0x0370);

        com.openggf.level.objects.SolidObjectPassTestSupport.resolveSolidCheckpoints(manager, sonic, true);

        assertFalse(sonic.getAir(),
                "OOZ1 f7671: Obj26 runs after Sonic movement, so SolidObject_cont sees the top crossing "
                        + "(docs/s2disasm/s2.asm:25617-25623,35344-35500)");
        assertTrue(sonic.isOnObject());
        assertFalse(sonic.getRolling(),
                "SolidObject_Landed reaches Sonic_ResetOnFloor and restores standing radii "
                        + "(docs/s2disasm/s2.asm:35588-35625)");
        assertEquals(0x036E, sonic.getCentreY() & 0xFFFF);
        assertEquals(0, sonic.getYSpeed());
        assertEquals(0xFFA0, sonic.getGSpeed() & 0xFFFF);
    }

    @Test
    void monitorTopLandingTreatsNearbyOozLauncherRollResidueAsRomWalkAnim() {
        OOZLauncherObjectInstance.clearActiveLaunchers();
        MonitorObjectInstance monitor = new MonitorObjectInstance(
                new ObjectSpawn(0x28F0, 0x0391, Sonic2ObjectIds.MONITOR, 0x00, 0, false, 0),
                "Monitor");
        OOZLauncherObjectInstance launcher = new OOZLauncherObjectInstance(
                new ObjectSpawn(0x28C0, 0x0370, Sonic2ObjectIds.OOZ_LAUNCHER, 0x00, 0, false, 0),
                "OOZLauncher");
        monitor.snapshotPreUpdatePosition();
        launcher.snapshotPreUpdatePosition();
        ObjectManager manager = buildObjectManager(monitor, launcher);

        TestablePlayableSprite sonic = ooz1LauncherReleaseMonitorPlayer();
        sonic.setAnimationId(Sonic2AnimationIds.ROLL.id());
        // Obj01 has applied this frame's y_vel ($690) before Obj26's slot.
        sonic.setCentreY((short) 0x0370);

        com.openggf.level.objects.SolidObjectPassTestSupport.resolveSolidCheckpoints(manager, sonic, true);

        assertFalse(sonic.getAir(),
                "OOZ1 f7671: Obj3D has just cleared obj_control/on_object without writing anim; "
                        + "Obj26 samples the ROM anim byte as Walk before the monitor landing "
                        + "(docs/s2disasm/s2.asm:51159-51170,25617-25623)");
        assertEquals(0x036E, sonic.getCentreY() & 0xFFFF);
        assertEquals(Sonic2AnimationIds.WALK.id(), sonic.getAnimationId());
    }

    @Test
    void nearbyOozLauncherDoesNotChangeRollWhenMonitorContactMisses() {
        OOZLauncherObjectInstance.clearActiveLaunchers();
        var monitor = new MonitorObjectInstance(
                new ObjectSpawn(0x300, 0x380, Sonic2ObjectIds.MONITOR, 0, 0, false, 0), "Monitor");
        var launcher = new OOZLauncherObjectInstance(
                new ObjectSpawn(0x2D0, 0x360, Sonic2ObjectIds.OOZ_LAUNCHER, 0, 0, false, 0), "OOZLauncher");
        monitor.snapshotPreUpdatePosition();
        launcher.snapshotPreUpdatePosition();
        ObjectManager manager = buildObjectManager(monitor, launcher);
        TestablePlayableSprite sonic = ooz1LauncherReleaseMonitorPlayer();
        sonic.setCentreX((short) 0x2B0);
        sonic.setCentreY((short) 0x340);
        sonic.endOfTick();
        sonic.setAnimationId(Sonic2AnimationIds.ROLL.id());

        com.openggf.level.objects.SolidObjectPassTestSupport.resolveSolidCheckpoints(manager, sonic, true);

        assertTrue(sonic.getAir());
        assertFalse(sonic.isOnObject());
        assertEquals(Sonic2AnimationIds.ROLL.id(), sonic.getAnimationId());
    }

    @Test
    void monitorTopLandingStillRejectsOrdinaryRollingAirContactWithoutOozLauncherRelease() {
        OOZLauncherObjectInstance.clearActiveLaunchers();
        MonitorObjectInstance monitor = new MonitorObjectInstance(
                new ObjectSpawn(0x2590, 0x00F1, Sonic2ObjectIds.MONITOR, 0x00, 0, false, 0),
                "Monitor");
        monitor.snapshotPreUpdatePosition();
        ObjectManager manager = buildSingleObjectManager(monitor);

        TestablePlayableSprite sonic = ooz1LauncherReleaseMonitorPlayer();
        sonic.setCentreX((short) 0x2594);
        sonic.setCentreY((short) 0x00CA);
        sonic.endOfTick();
        sonic.setCentreY((short) 0x00D0);
        sonic.setAnimationId(Sonic2AnimationIds.ROLL.id());

        com.openggf.level.objects.SolidObjectPassTestSupport.resolveSolidCheckpoints(manager, sonic);

        assertTrue(sonic.getAir(),
                "Without a live Obj3D off-screen release residue, Obj26's Sonic path must keep "
                        + "rejecting Roll animation contacts (docs/s2disasm/s2.asm:25611-25616)");
        assertEquals(0x00D0, sonic.getCentreY() & 0xFFFF);
    }

    @Test
    void monitorTopLandingRejectsRollAgainAfterOozLauncherResidueEnds() {
        OOZLauncherObjectInstance.clearActiveLaunchers();
        MonitorObjectInstance monitor = new MonitorObjectInstance(
                new ObjectSpawn(0x28F0, 0x0391, Sonic2ObjectIds.MONITOR, 0x00, 0, false, 0),
                "Monitor");
        OOZLauncherObjectInstance launcher = new OOZLauncherObjectInstance(
                new ObjectSpawn(0x28C0, 0x0370, Sonic2ObjectIds.OOZ_LAUNCHER, 0x00, 0, false, 0),
                "OOZLauncher");
        monitor.snapshotPreUpdatePosition();
        launcher.snapshotPreUpdatePosition();
        ObjectManager manager = buildObjectManager(monitor, launcher);

        TestablePlayableSprite sonic = ooz1LauncherReleaseMonitorPlayer();
        sonic.setCentreX((short) 0x28F0);
        sonic.setCentreY((short) 0x036F);
        sonic.setXSpeed((short) -0x00F0);
        sonic.setYSpeed((short) 0x0568);
        sonic.setGSpeed((short) 0);
        sonic.endOfTick();
        sonic.setCentreY((short) 0x0374);
        sonic.setAnimationId(Sonic2AnimationIds.ROLL.id());

        com.openggf.level.objects.SolidObjectPassTestSupport.resolveSolidCheckpoints(manager, sonic);

        assertTrue(sonic.getAir(),
                "OOZ1 f7731: the ROM has returned Sonic's anim byte to Roll before Obj26 samples it, "
                        + "so the nearby Obj3D fragment must not make SolidObject_Monitor_Sonic solid "
                        + "(docs/s2disasm/s2.asm:25617-25623; BizHawk probe f7731 anim=02/status=07)");
        assertEquals(0x0374, sonic.getCentreY() & 0xFFFF);
        assertEquals(0x0568, sonic.getYSpeed() & 0xFFFF);
    }

    @Test
    void mtzCogGroundedCpuSideContactWithoutStandingBitReachesRomStopCharacterPath() {
        LevelManager levelManager = mock(LevelManager.class);
        when(levelManager.getFrameCounter()).thenReturn(0x04E7);
        CogObjectInstance cog = new CogObjectInstance(
                new ObjectSpawn(0x0480, 0x0480, Sonic2ObjectIds.COG, 0x00, 0, false, 0),
                "Cog");
        cog.setServices(new StubObjectServices() {
            @Override
            public LevelManager levelManager() {
                return levelManager;
            }
        });
        cog.update(0, new TestablePlayableSprite("sonic", (short) 0x0480, (short) 0x0400));
        cog.snapshotPreUpdatePosition();
        ObjectManager manager = buildSingleObjectManager(cog);

        TestablePlayableSprite tails = new TestablePlayableSprite("tails", (short) 0x047D, (short) 0x0431);
        tails.setWidth(18);
        tails.setHeight(18);
        tails.setCpuControlled(true);
        // SolidObject skips an off-screen Sidekick (s2.asm:35023-35025).
        tails.setRenderFlagOnScreen(true);
        tails.setAir(false);
        tails.setXSpeed((short) 0x01E7);
        tails.setGSpeed((short) 0x01EB);

        com.openggf.level.objects.SolidObjectPassTestSupport.resolveSolidCheckpoints(manager, tails);

        assertTrue(tails.getPushing(),
                "Grounded Obj70 side contact without a standing bit must set Status_Push");
    }

    @Test
    void mtzCogStopsGroundSpeedAtZeroXSpeedInsideLeftFace() {
        assertMtzCogLeftFaceContact(1, 0);
    }

    @Test
    void mtzCogRetainsGroundSpeedAtExactLeftEdge() {
        assertMtzCogLeftFaceContact(0, -0x02C0);
    }

    private static void assertMtzCogLeftFaceContact(int overlap, int expectedGroundSpeed) {
        LevelManager levelManager = mock(LevelManager.class);
        when(levelManager.getFrameCounter()).thenReturn(1);
        CogObjectInstance cog = new CogObjectInstance(
                new ObjectSpawn(0x0480, 0x0480, Sonic2ObjectIds.COG, 0, 0, false, 0), "Cog");
        cog.setServices(new StubObjectServices() {
            @Override
            public LevelManager levelManager() {
                return levelManager;
            }
        });
        TestablePlayableSprite player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        cog.update(0, player);
        cog.snapshotPreUpdatePosition();
        ObjectManager manager = buildSingleObjectManager(cog);

        int leftEdge = cog.getPieceX(0) - cog.getPieceParams(0).halfWidth();
        player.setCentreX((short) (leftEdge + overlap));
        player.setCentreY((short) cog.getPieceY(0));
        player.setAir(false);
        player.setXSpeed((short) 0);
        player.setGSpeed((short) -0x02C0);

        com.openggf.level.objects.SolidObjectPassTestSupport.resolveSolidCheckpoints(manager, player, true);

        assertEquals(leftEdge, player.getCentreX());
        assertTrue(player.getPushing());
        assertEquals(expectedGroundSpeed, player.getGSpeed());
    }

    @Test
    void mtzCogLeftwardGroundedCpuSideContactWithoutStandingBitStillPushes() {
        LevelManager levelManager = mock(LevelManager.class);
        when(levelManager.getFrameCounter()).thenReturn(0x04E7);
        CogObjectInstance cog = new CogObjectInstance(
                new ObjectSpawn(0x0480, 0x0480, Sonic2ObjectIds.COG, 0x00, 0, false, 0),
                "Cog");
        cog.setServices(new StubObjectServices() {
            @Override
            public LevelManager levelManager() {
                return levelManager;
            }
        });
        cog.update(0, new TestablePlayableSprite("sonic", (short) 0x0480, (short) 0x0400));
        cog.snapshotPreUpdatePosition();
        ObjectManager manager = buildSingleObjectManager(cog);

        TestablePlayableSprite tails = new TestablePlayableSprite("tails", (short) 0x04B2, (short) 0x042E);
        tails.setWidth(18);
        tails.setHeight(18);
        tails.setCpuControlled(true);
        // SolidObject skips an off-screen Sidekick (s2.asm:35023-35025).
        tails.setRenderFlagOnScreen(true);
        tails.setAir(false);
        tails.setXSpeed((short) -0x0080);
        tails.setGSpeed((short) -0x0080);

        com.openggf.level.objects.SolidObjectPassTestSupport.resolveSolidCheckpoints(manager, tails);

        assertTrue(tails.getPushing(),
                "Obj70 reaches SolidObject_cont with no standing bit; moving left must not be mistaken "
                        + "for the stale-standing d4=0 branch (s2.asm:35021-35044, 55080-55141)");
    }

    @Test
    void mtzCogHighSpeedLeftwardReleaseStillSkipsFoldedSiblingSideStop() {
        LevelManager levelManager = mock(LevelManager.class);
        when(levelManager.getFrameCounter()).thenReturn(0x04E7);
        CogObjectInstance cog = new CogObjectInstance(
                new ObjectSpawn(0x0480, 0x0480, Sonic2ObjectIds.COG, 0x00, 0, false, 0),
                "Cog");
        cog.setServices(new StubObjectServices() {
            @Override
            public LevelManager levelManager() {
                return levelManager;
            }
        });
        cog.update(0, new TestablePlayableSprite("sonic", (short) 0x0480, (short) 0x0400));
        cog.snapshotPreUpdatePosition();
        ObjectManager manager = buildSingleObjectManager(cog);

        TestablePlayableSprite tails = new TestablePlayableSprite("tails", (short) 0x04B2, (short) 0x042E);
        tails.setWidth(18);
        tails.setHeight(18);
        tails.setCpuControlled(true);
        // This fixture runs the contact pass without BuildSprites.
        tails.setRenderFlagOnScreen(true);
        tails.setAir(false);
        tails.setXSpeed((short) -0x0700);
        tails.setGSpeed((short) -0x0700);

        com.openggf.level.objects.SolidObjectPassTestSupport.resolveSolidCheckpoints(manager, tails);

        assertFalse(tails.getPushing(),
                "A high-speed leftward Obj70 release is stale folded-slot geometry, not a fresh grounded push");
        assertEquals(-0x0700, tails.getXSpeed(),
                "The folded sibling side path must not run SolidObject_StopCharacter for the stale release");
    }

    @Test
    void mtzCogAirborneHurtCpuSideContactWithoutStandingBitReachesRomStopCharacterPath() {
        LevelManager levelManager = mock(LevelManager.class);
        when(levelManager.getFrameCounter()).thenReturn(0x04E7);
        CogObjectInstance cog = new CogObjectInstance(
                new ObjectSpawn(0x0480, 0x0480, Sonic2ObjectIds.COG, 0x00, 0, false, 0),
                "Cog");
        cog.setServices(new StubObjectServices() {
            @Override
            public LevelManager levelManager() {
                return levelManager;
            }
        });
        cog.update(0, new TestablePlayableSprite("sonic", (short) 0x0480, (short) 0x0400));
        cog.snapshotPreUpdatePosition();
        ObjectManager manager = buildSingleObjectManager(cog);

        TestablePlayableSprite tails = new TestablePlayableSprite("tails", (short) 0x04B2, (short) 0x042E);
        tails.setWidth(18);
        tails.setHeight(18);
        tails.setCpuControlled(true);
        // SolidObject skips an off-screen Sidekick (s2.asm:35023-35025).
        tails.setRenderFlagOnScreen(true);
        tails.setAir(true);
        tails.setHurt(true);
        tails.setXSpeed((short) -0x0200);
        tails.setYSpeed((short) 0x0170);
        tails.setGSpeed((short) -0x0200);

        com.openggf.level.objects.SolidObjectPassTestSupport.resolveSolidCheckpoints(manager, tails);

        assertEquals(0, tails.getXSpeed(),
                "Obj02_Hurt does not self-clear x_vel until landing; an airborne clear-bit Obj70 side hit "
                        + "must still reach SolidObject_StopCharacter (s2.asm:41063-41110,35413-35436)");
        assertEquals(0, tails.getGSpeed(),
                "SolidObject_StopCharacter clears inertia/g_speed together with x_vel");
    }

    private static TestablePlayableSprite ooz1LauncherReleaseMonitorPlayer() {
        TestablePlayableSprite sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0) {
            @Override
            public void setAir(boolean air) {
                setAirForTest(air);
            }
        };
        sonic.setGameRulesForTest(GameRules.SONIC_2);
        sonic.setWidth(18);
        sonic.setHeight(28);
        sonic.setAir(true);
        sonic.setRolling(true);
        sonic.setXSpeed((short) -0x0060);
        sonic.setYSpeed((short) 0x0690);
        sonic.setGSpeed((short) 0x0001);
        sonic.setCentreX((short) 0x28F4);
        sonic.setCentreY((short) 0x0363);
        sonic.endOfTick();
        sonic.setCentreY((short) 0x036A);
        return sonic;
    }

    private static int intField(Object target, String fieldName) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        return field.getInt(target);
    }

    private static Object objectField(Object target, String fieldName) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        return field.get(target);
    }

    private static void setIntField(Object target, String fieldName, int value) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.setInt(target, value);
    }

    private static void setBooleanField(Object target, String fieldName, boolean value) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.setBoolean(target, value);
    }

    private static ObjectManager buildSingleObjectManager(ObjectInstance instance) {
        return buildObjectManager(instance);
    }

    private static ObjectManager buildObjectManager(ObjectInstance... instances) {
        ObjectRegistry registry = new ObjectRegistry() {
            @Override
            public ObjectInstance create(ObjectSpawn spawn) {
                return instances[0];
            }

            @Override
            public void reportCoverage(List<ObjectSpawn> spawns) {
                // No-op for tests.
            }

            @Override
            public String getPrimaryName(int objectId) {
                return "TEST";
            }
        };

        ObjectManager[] holder = new ObjectManager[1];
        StubObjectServices services = new StubObjectServices() {
            @Override
            public ObjectManager objectManager() {
                return holder[0];
            }
        };
        ObjectManager objectManager = new ObjectManager(List.of(), registry, 0, null, null,
                null, null, services);
        holder[0] = objectManager;
        objectManager.reset(0);
        for (ObjectInstance instance : instances) {
            objectManager.addDynamicObject(instance);
        }
        return objectManager;
    }

    private static final class ZoneActServices extends StubObjectServices {
        private final ObjectManager objectManager;
        private final int romZoneId;
        private final int currentAct;
        private final SonicConfigurationService configuration;

        private ZoneActServices(ObjectManager objectManager, int romZoneId, int currentAct,
                                SonicConfigurationService configuration) {
            this.objectManager = objectManager;
            this.romZoneId = romZoneId;
            this.currentAct = currentAct;
            this.configuration = configuration;
        }

        @Override
        public ObjectManager objectManager() {
            return objectManager;
        }

        @Override
        public int romZoneId() {
            return romZoneId;
        }

        @Override
        public int currentAct() {
            return currentAct;
        }

        @Override
        public SonicConfigurationService configuration() {
            return configuration;
        }
    }
}
