package com.openggf.level.objects;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.session.SessionManager;
import com.openggf.game.mutators.PlayableAudioEvents;
import com.openggf.game.soniccd.objects.ccz.CczBumperPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.parallel.Isolated;
import com.openggf.game.GameModule;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.OscillationManager;
import com.openggf.game.rules.GameRules;
import com.openggf.game.solid.DefaultSolidExecutionRegistry;
import com.openggf.game.solid.PlayerSolidContactResult;
import com.openggf.game.solid.SolidExecutionRegistry;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.objects.common.CdSpring;
import com.openggf.game.soniccd.objects.ppz.ObjSpinningDisc;
import com.openggf.game.soniccd.objects.shared.SharedAttachedSpring;
import com.openggf.game.soniccd.objects.ttz.TtzSwitch;
import com.openggf.game.soniccd.objects.wwz.ObjLauncher;
import com.openggf.game.soniccd.objects.wwz.ObjSpinPlatform;
import com.openggf.sprites.playable.Sonic;
import com.openggf.sprites.playable.Tails;
import com.openggf.game.sonic1.Sonic1GameModule;
import com.openggf.game.sonic1.constants.Sonic1AnimationIds;
import com.openggf.game.sonic1.objects.Sonic1BreakableWallObjectInstance;
import com.openggf.game.sonic1.objects.Sonic1ConveyorBeltObjectInstance;
import com.openggf.game.sonic1.objects.Sonic1FanObjectInstance;
import com.openggf.game.sonic1.objects.Sonic1SpinPlatformObjectInstance;
import com.openggf.game.sonic1.objects.Sonic1TeleporterObjectInstance;
import com.openggf.game.sonic1.objects.bosses.Sonic1FalseFloorInstance;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.game.sonic2.objects.EggPrisonObjectInstance;
import com.openggf.game.sonic2.objects.MTZPlatformObjectInstance;
import com.openggf.game.sonic2.objects.badniks.TurtloidBadnikInstance;
import com.openggf.game.sonic2.objects.OOZPoppingPlatformObjectInstance;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.Sonic3kLevelTriggerManager;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.game.sonic3k.objects.AizLrzRockObjectInstance;
import com.openggf.game.sonic3k.objects.badniks.IwamodokiBadnikInstance;
import com.openggf.game.sonic3k.objects.CnzCylinderInstance;
import com.openggf.game.sonic1.objects.Sonic1CollapsingLedgeObjectInstance;
import com.openggf.game.sonic3k.objects.AizTransitionFloorObjectInstance;
import com.openggf.game.sonic3k.objects.CnzTrapDoorInstance;
import com.openggf.game.sonic3k.objects.IczPathFollowPlatformObjectInstance;
import com.openggf.game.sonic3k.objects.IczTensionPlatformObjectInstance;
import com.openggf.game.sonic3k.objects.LbzSpinLauncherObjectInstance;
import com.openggf.game.sonic3k.objects.LrzCollapsingBridgeInstance;
import com.openggf.game.sonic3k.objects.LrzFallingSpikeObjectInstance;
import com.openggf.game.sonic3k.objects.SozSpawningSandBlocksObjectInstance;
import com.openggf.game.sonic3k.objects.LrzDoorObjectInstance;
import com.openggf.game.sonic3k.objects.LrzSolidMovingPlatformObjectInstance;
import com.openggf.graphics.GLCommand;
import com.openggf.level.ParallaxManager;
import com.openggf.physics.CollisionEvent;
import com.openggf.physics.CollisionSystem;
import com.openggf.physics.RecordingCollisionTrace;
import com.openggf.physics.Sensor;
import com.openggf.physics.ObjectTerrainUtils;
import com.openggf.physics.TerrainCheckResult;
import com.openggf.sprites.animation.SpriteAnimationEndAction;
import com.openggf.sprites.animation.SpriteAnimationScript;
import com.openggf.sprites.animation.SpriteAnimationSet;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.game.PlayableEntity;
import com.openggf.tests.TestEnvironment;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.mockito.MockedStatic;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Isolated
public class TestSolidObjectManager {

    @BeforeEach
    public void setUp() {
        TestEnvironment.resetAll();
    }

    @AfterEach
    public void tearDown() {
        SessionManager.clear();
        GameModuleRegistry.reset();
    }

    @Test
    void bumperPlatformLaunchesEachToucherOnItsNextTurn() {
        var sonic = new Sonic("sonic", (short) 0, (short) 0);
        var tails = new Tails("tails", (short) 0, (short) 0);
        tails.setCpuControlled(true);
        var platform = new CczBumperPlatform(new ObjectSpawn(120, 100, 0, 0, 0, false, 0));
        platform.setServices(new TestObjectServices().withGameModule(new SonicCdGameModule()));
        platform.update(0, sonic);
        var touch = new TouchResponseResult(0x27, 32, 16, TouchCategory.SPECIAL);
        tails.setCentreX((short) 120);
        tails.setCentreY((short) 86);
        sonic.setYSpeed((short) 123);
        platform.onTouchResponse(tails, touch, 1);
        platform.update(1, sonic);
        assertEquals(123, sonic.getYSpeed());
        assertEquals(-0x700, tails.getYSpeed());

        sonic.setCentreX((short) 120);
        sonic.setCentreY((short) 110);
        tails.setYSpeed((short) 0);
        platform.onTouchResponse(sonic, touch, 2);
        platform.onTouchResponse(tails, touch, 2);
        platform.update(2, sonic);
        assertEquals(0x700, sonic.getYSpeed());
        assertEquals(-0x700, tails.getYSpeed());
    }

    @Test
    void tearDownRestoresSonic2BootstrapAfterSonic1SolidCoverage() {
        GameModuleRegistry.setCurrent(new Sonic1GameModule());

        tearDown();

        assertInstanceOf(Sonic2GameModule.class, GameModuleRegistry.getBootstrapDefault(),
                "a following class must not inherit Sonic 1 unified-collision rules");
    }

    @ParameterizedTest
    @CsvSource({
            "0, -76, false", "0, -67, true", "0, 67, true", "0, 76, false",
            "128, -17, false", "128, -16, true", "128, 15, true", "128, 16, false"
    })
    void s1SpinPlatformChecksBothTheSolidSpanAndTheVariantLandingWidth(
            int subtype, int dx, boolean lands) {
        var platform = new Sonic1SpinPlatformObjectInstance(
                new ObjectSpawn(100, 100, 0x69, subtype | 1, 0, false, 0));
        var manager = s1ContactManager(platform);
        // Spin_Main starts the trapdoor on its closing animation. Wait for
        // frame zero before probing a landing. The spinner starts flat.
        var player = s1ContactPlayer(100, 10);
        if (subtype == 0) {
            for (int tick = 0; tick < 8; tick++) {
                manager.update(0, player, List.of(), tick, false, true, false);
            }
        }
        ((AbstractObjectInstance) platform).captureNativeDisplayVisibility(true);
        int height = subtype == 0 ? 12 : 7;
        player.setCentreX((short) (100 + dx));
        player.setCentreY((short) (100 - height - 19));
        player.setAir(true);
        player.setYSpeed((short) 0x100);
        manager.update(0, player, List.of(), 8, false, true, false);
        assertTrue(platform.isSolidFor(player));
        assertTrue(platform.isWithinSolidContactBounds());
        assertEquals(lands, player.isOnObject());
        assertEquals(!lands, player.getAir());
    }

    @ParameterizedTest
    @CsvSource({"-1, false", "0, true", "223, true", "224, false"})
    void s1FirstFloorBreakMovesTheLeftLandingEdgeButKeepsTheRightEdge(int dx, boolean lands) {
        var floor = new Sonic1FalseFloorInstance(new ObjectSpawn(0x2080, 0x5D0, 0x83, 0, 0, false, 0));
        var manager = s1ContactManager(floor);
        var player = s1ContactPlayer(0x2000, 0x500);
        manager.update(0x2000, player, List.of(), 0, false, true, false);
        floor.signalDisintegrate();
        manager.update(0x2000, player, List.of(), 1, false, true, false);

        // The first $20-wide block disappears on the next dispatch. The
        // remaining seven span [$2020, $2100) before the extra $B of reach.
        player.setCentreX((short) (0x2020 + dx));
        player.setCentreY((short) (floor.getY() - 16 - 19));
        player.setAir(true);
        player.setYSpeed((short) 0x100);
        manager.update(0x2000, player, List.of(), 2, false, true, false);
        assertEquals(lands, player.isOnObject());
        assertEquals(!lands, player.getAir());
    }

    @ParameterizedTest
    @ValueSource(ints = {-0x100, 0x100})
    void s1FalseFloorStopsOnlyARisingPlayerUnderneath(int speed) {
        var floor = new Sonic1FalseFloorInstance(new ObjectSpawn(0x2080, 0x5D0, 0x83, 0, 0, false, 0));
        var manager = s1ContactManager(floor);
        var player = s1ContactPlayer(0x2080, 0x500);
        manager.update(0x2000, player, List.of(), 0, false, true, false);

        // Solid_Below (_incObj/sub SolidObject.asm:278-301), FixBugs=0.
        // Only upward motion corrects the overlap and cancels Y speed.
        int overlapY = floor.getY() + 24;
        player.setCentreY((short) overlapY);
        player.setYSpeed((short) speed);
        player.setAir(true);
        manager.update(0x2000, player, List.of(), 1, false, true, false);
        assertEquals(Math.max(speed, 0), player.getYSpeed());
        assertEquals(speed < 0, player.getCentreY() > overlapY);
        if (speed > 0) assertEquals(overlapY, player.getCentreY());
        assertTrue(player.getAir());
        assertFalse(player.isOnObject());
    }

    @ParameterizedTest
    @ValueSource(ints = {0x47F, 0x480, -0x480})
    void s1SmashClearsTheContactPushOnlyWhenTheWallBreaks(int speed) {
        var wall = new Sonic1BreakableWallObjectInstance(new ObjectSpawn(100, 100, 0x3C, 0, 0, false, 0));
        var manager = s1ContactManager(wall);
        var player = s1ContactPlayer(speed < 0 ? 126 : 74, 100);
        player.setRolling(true);
        player.setAnimationId(Sonic1AnimationIds.ROLL.id());
        player.setXSpeed((short) speed);
        player.setGSpeed((short) speed);
        manager.update(0, player, List.of(), 0, false, true, false);

        boolean broken = Math.abs(speed) >= 0x480;
        assertEquals(broken, wall.isDestroyed());
        assertEquals(!broken, player.getPushing());
        assertEquals(broken ? speed : 0, player.getXSpeed());
        assertEquals(broken ? speed : 0, player.getGSpeed());
    }

    @Test
    void s1TeleporterClearsPushOnlyAtCaptureAndPreservesTheStandingBit() {
        var teleporter = new Sonic1TeleporterObjectInstance(new ObjectSpawn(100, 100, 0x72, 0, 0, false, 0));
        var player = s1ContactPlayer(116, 100);
        teleporter.setServices(new TestObjectServices().withGameModule(new Sonic1GameModule()));
        player.setPushing(true);
        player.setOnObject(true);
        teleporter.update(0, player);
        assertTrue(player.getPushing());
        assertFalse(player.isObjectControlled());

        player.setCentreX((short) 115);
        teleporter.update(1, player);
        assertTrue(player.isObjectControlled());
        assertFalse(player.getPushing());
        assertTrue(player.isOnObject());
        assertTrue(player.getAir());
        assertEquals(100, player.getCentreX());
    }

    @ParameterizedTest
    @CsvSource({"0x5D, 0x02, -6", "0x68, 0xD0, -3"})
    void s1PushesEachEligiblePlayerOnce(int id, int subtype, int push) {
        var spawn = new ObjectSpawn(164, 100, id, subtype, 0, false, 0);
        var object = id == 0x5D ? new Sonic1FanObjectInstance(spawn)
                : new Sonic1ConveyorBeltObjectInstance(spawn);
        var lead = s1ContactPlayer(100, 81);
        var first = s1ContactPlayer(100, 81);
        var second = s1ContactPlayer(100, 81);
        var excluded = s1ContactPlayer(100, 81);
        var partners = List.of(first, second, excluded);
        partners.forEach(p -> p.setCpuControlled(true));
        var manager = s1ContactManager(object, first, second, excluded);
        manager.getObjectServices().camera().setFocusedSprite(lead);
        if (id == 0x5D) {
            // Re-seat across the fan boundary in both directions after the pass starts.
            lead.setCentreY((short) 115);
            excluded.setCentreY((short) 116);
            manager.solidContacts().captureExecStartPlayerCentreY(lead, partners);
            lead.setCentreY((short) 116);
            excluded.setCentreY((short) 115);
        } else {
            excluded.setAir(true);
        }
        var eligible = List.of(lead, first, second);
        eligible.forEach(p -> p.setSubpixelRaw(0x2800, 0));
        object.update(0, lead);
        for (var player : eligible) {
            assertEquals(100 + push, player.getCentreX());
            assertEquals(0x2800, player.getXSubpixelRaw());
        }
        assertEquals(100, excluded.getCentreX());
    }

    private ObjectManager s1ContactManager(ObjectInstance object, TestPlayableSprite... partners) {
        var module = new Sonic1GameModule();
        GameModuleRegistry.setCurrent(module);
        var services = new TestObjectServices().withGameModule(module)
                .withSidekicks(List.of(partners))
                .withCamera(new Camera(SonicConfigurationService.createStandalone()))
                .withSolidExecutionRegistry(new DefaultSolidExecutionRegistry());
        var manager = buildManager(object, services);
        services.withDirectObjectManager(manager);
        return manager;
    }

    private static TestPlayableSprite s1ContactPlayer(int x, int y) {
        var player = new TestPlayableSprite((short) 0, (short) 0);
        player.useGameRules(GameRules.SONIC_1);
        player.setWidth(20);
        player.setHeight(38);
        player.applyCustomRadii(9, 19);
        player.setCentreX((short) x);
        player.setCentreY((short) y);
        player.setAir(false);
        return player;
    }

    @ParameterizedTest
    @CsvSource({
            "up,       0,       -4096",
            "down,     0,        4096",
            "diagonal, 2896,    -2896",
            "side,     4096,        0",
            "attached, 0,       -4096",
            "launcher, 0,           0",
            "disc,     0,           0",
            "spin,     0,           0",
            "switch,   0,           0",
            "both,     0,       -4096",
            "solo,     0,       -4096"
    })
    void cdSpringRespondsToItsOwnRider(String kind, int vx, int vy) {
        var sonic = new Sonic("sonic", (short) 10, (short) 50);
        var tails = new Tails("tails", (short) 0, (short) 0);
        var partners = kind.equals("solo") ? List.<Tails>of() : List.of(tails);
        var camera = new Camera(SonicConfigurationService.createStandalone());
        camera.setFocusedSprite(sonic);
        var objects = new TestObjectServices().withGameModule(new SonicCdGameModule())
                .withCamera(camera).withSidekicks(partners)
                .withSolidExecutionRegistry(new DefaultSolidExecutionRegistry()).withIsolatedObjectManager()
                .objectManager();
        int subtype = switch (kind) {
            case "side" -> 4;
            case "diagonal" -> 8;
            default -> 0;
        };
        var spawn = new ObjectSpawn(120, 100, 0x0A, subtype, kind.equals("down") ? 2 : 0, false, 0);
        var object = objects.createDynamicObject(() -> switch (kind) {
            case "attached" -> new SharedAttachedSpring(spawn, new CdSpring(spawn), 0, 0);
            case "launcher" -> new ObjLauncher(spawn);
            case "disc" -> new ObjSpinningDisc(spawn);
            case "spin" -> new ObjSpinPlatform(spawn);
            case "switch" -> new TtzSwitch(spawn);
            default -> new CdSpring(spawn);
        });
        object.snapshotPreUpdatePosition();
        object.refreshPostCameraRenderState();

        int leadX = sonic.getCentreX();
        int leadY = sonic.getCentreY();
        boolean leadLands = partners.isEmpty() || kind.equals("both");
        if (leadLands) {
            sonic.setCentreX((short) spawn.x());
            sonic.setCentreY((short) (spawn.y() - 8 - sonic.getYRadius()));
            sonic.setAir(true);
        }
        int offset = switch (kind) {
            case "side" -> 0;
            case "down" -> 8 + tails.getYRadius();
            case "launcher" -> -4 - tails.getYRadius();
            default -> -8 - tails.getYRadius();
        };
        tails.setCentreX((short) (spawn.x() + (kind.equals("side") ? 16 : 0)));
        tails.setCentreY((short) (spawn.y() + offset));
        tails.setAir(!kind.equals("side"));
        if (kind.equals("side")) tails.setXSpeed((short) -0x100);
        objects.update(0, sonic, partners, 1, false);

        assertEquals(leadLands ? spawn.x() : leadX, sonic.getCentreX());
        assertEquals(0, sonic.getXSpeed());
        assertEquals(leadLands ? -0x1000 : 0, sonic.getYSpeed());
        assertEquals(leadLands ? spawn.y() - sonic.getYRadius() : leadY, sonic.getCentreY());
        assertFalse(sonic.isObjectControlled());
        if (!partners.isEmpty()) {
            assertEquals(vx, tails.getXSpeed());
            assertEquals(vy, tails.getYSpeed());
            if (vx == 0 && vy == 0) assertTrue(tails.isOnObject(), "Partner must have landed on the object");
        }
        if (object instanceof TtzSwitch) {
            int pressedY = tails.getCentreY();
            tails.setCentreX((short) 220);
            objects.update(0, sonic, partners, 2, false);
            assertEquals(leadY, sonic.getCentreY());
            assertEquals(pressedY - 8, tails.getCentreY());
        }
    }

    @Test
    public void manualCheckpointObjectSeesStandingStateInsideUpdate() {
        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.setWidth(20);
        player.setHeight(20);
        player.setCentreX((short) 100);
        player.setCentreY((short) 83);
        player.setYSpeed((short) 0x100);
        player.setAir(true);

        ManualCheckpointProbeObject object = new ManualCheckpointProbeObject(100, 100);
        ObjectManager manager = buildManager(object);

        manager.update(0, player, List.of(), 0, false, true, false);

        assertTrue(object.standingSeenInsideUpdate);
        assertEquals(1, object.manualCheckpointCount);
        assertEquals(0, object.compatibilityCallbackCount);
    }

    @Test
    public void legacyAutoObjectStillReceivesOnePostUpdateCompatibilityCallback() {
        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.setWidth(20);
        player.setHeight(20);
        player.setCentreX((short) 100);
        player.setCentreY((short) 83);
        player.setYSpeed((short) 0x100);
        player.setAir(true);

        AutoCheckpointProbeObject object = new AutoCheckpointProbeObject(100, 100);
        ObjectManager manager = buildManager(object);

        manager.update(0, player, List.of(), 0, false, true, false);

        assertEquals(1, object.compatibilityCallbackCount);
    }

    @Test
    void aRecordingTraceNamesTheObjectOfEachSolidCheckpoint() {
        var collision = new CollisionSystem();
        var trace = new RecordingCollisionTrace();
        collision.setTrace(trace);
        var object = new AutoCheckpointProbeObject(100, 100);
        var manager = buildManager(object, new TestObjectServices()
                .withCamera(GameServices.camera()).withCollisionSystem(collision));

        manager.update(0, createStandingProbePlayer(), List.of(), 0, false, true, false);

        var checkpoints = trace.getEvents().stream().filter(event ->
                event.type() == CollisionEvent.EventType.SOLID_CHECKPOINT_START
                        || event.type() == CollisionEvent.EventType.SOLID_CHECKPOINT_RESULT).toList();
        assertEquals(List.of("AutoCheckpointProbeObject", "AutoCheckpointProbeObject:main:TOP"),
                checkpoints.stream().map(CollisionEvent::description).toList());
        assertEquals(100, checkpoints.getFirst().x());
        assertEquals(100, checkpoints.getFirst().y());
    }

    @Test
    void transitionContactsExcludeObjectsWhoseSstDidNotSurvive() {
        TestPlayableSprite player = createStandingProbePlayer();
        TestSolidObject removed = new TestSolidObject(100, 100, new SolidObjectParams(16, 8, 8));
        TestSolidObject retained = new TestSolidObject(200, 100, new SolidObjectParams(16, 8, 8));
        ObjectManager source = buildManager(removed);
        source.addDynamicObject(retained);
        source.forceRidingObjectForBootstrap(player, removed);
        assertTrue(source.hasObjectStandingBit(player, removed));
        ObjectManager target = buildManager(retained);

        ObjectTransitionContacts.inherit(target, source, List.of(retained));

        assertFalse(target.isRidingObject(player));
        assertFalse(target.hasObjectStandingBit(player, removed));
        assertFalse(target.hasObjectStandingBit(player, retained));
        assertTrue(source.isRidingObject(player, removed), "the old world's state must remain independent");
    }

    @Test
    public void nativeFloorReleaseDetachesRideAtNonPositiveDistance() {
        TestPlayableSprite player = createStandingProbePlayer();
        TestSolidObject object = new TestSolidObject(
                100, 100, new SolidObjectParams(16, 8, 8));
        ObjectManager manager = buildManager(object);
        manager.forceRidingObjectForBootstrap(player, object);

        try (MockedStatic<ObjectTerrainUtils> terrain = mockStatic(ObjectTerrainUtils.class)) {
            terrain.when(() -> ObjectTerrainUtils.checkFloorDist(
                            player.getCentreX(), player.getCentreY(), player.getYRadius()))
                    .thenReturn(new TerrainCheckResult(0, (byte) 0, 1));

            assertTrue(manager.checkPlayerReleaseFromObjectFloor(player));
        }

        assertFalse(manager.isRidingObject(player));
        assertFalse(manager.hasObjectStandingBit(player, object));
        assertFalse(player.isOnObject());
        assertTrue(player.getAir());
    }

    @Test
    public void nativeFloorReleaseKeepsRideAtPositiveDistance() {
        TestPlayableSprite player = createStandingProbePlayer();
        TestSolidObject object = new TestSolidObject(
                100, 100, new SolidObjectParams(16, 8, 8));
        ObjectManager manager = buildManager(object);
        manager.forceRidingObjectForBootstrap(player, object);

        try (MockedStatic<ObjectTerrainUtils> terrain = mockStatic(ObjectTerrainUtils.class)) {
            terrain.when(() -> ObjectTerrainUtils.checkFloorDist(
                            player.getCentreX(), player.getCentreY(), player.getYRadius()))
                    .thenReturn(new TerrainCheckResult(1, (byte) 0, 1));

            assertFalse(manager.checkPlayerReleaseFromObjectFloor(player));
        }

        assertTrue(manager.isRidingObject(player));
        assertTrue(manager.hasObjectStandingBit(player, object));
        assertTrue(player.isOnObject());
        assertFalse(player.getAir());
    }

    @Test
    public void compatibilityAutoObjectPreservesPerPlayerCallbackTimingWithSidekickMutation() {
        TestPlayableSprite player = createStandingProbePlayer();
        TestPlayableSprite sidekick = createStandingProbePlayer();

        FirstContactDisablesSolidityProbeObject object =
                new FirstContactDisablesSolidityProbeObject(100, 100);
        ObjectManager manager = buildManager(object);

        manager.update(0, player, List.of(sidekick), 0, false, true, false);

        assertEquals(1, object.compatibilityCallbackCount);
        assertEquals(player, object.firstCallbackPlayer);
        assertTrue(object.mainPlayerSawCallback);
        assertFalse(object.sidekickSawCallback);
    }

    @Test
    public void testStandingContactOnFlatObject() {
        SolidObjectParams params = new SolidObjectParams(16, 8, 8);
        TestSolidObject object = new TestSolidObject(100, 100, params);
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.setWidth(20);
        player.setHeight(20);
        player.setCentreX((short) 100);
        int centreY = 100 - params.groundHalfHeight() - player.getYRadius();
        player.setCentreY((short) centreY);
        player.setYSpeed((short) 0);

        runObjectPass(manager, player);
        assertTrue(manager.isRidingObject(player, object));
        assertTrue(player.isOnObject());
    }

    @Test
    public void walkingPastRidingBoundsClearsOnObjectAndSetsAirEvenWithLatchedInteract() {
        SolidObjectParams params = new SolidObjectParams(16, 8, 8);
        TestSolidObject object = new TestSolidObject(100, 100, params);
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.setWidth(20);
        player.setHeight(20);
        player.setCentreX((short) 100);
        int centreY = 100 - params.groundHalfHeight() - player.getYRadius();
        player.setCentreY((short) centreY);
        player.setYSpeed((short) 0);
        player.setAir(true);

        runObjectPass(manager, player);
        assertTrue(player.isOnObject());
        assertFalse(player.getAir());

        player.setLatchedSolidObject(object.getSpawn().objectId(), object);
        player.setCentreX((short) (100 + (params.halfWidth() * 2) + 1));

        runObjectPass(manager, player);

        assertFalse(player.isOnObject(),
                "S3K SolidObjectFull_1P/SolidObjectTop_1P clear Status_OnObj when riding bounds are left");
        assertTrue(player.getAir(),
                "S3K SolidObjectFull_1P/SolidObjectTop_1P set Status_InAir on riding walkoff");
        assertEquals(object.getSpawn().objectId(), player.getLatchedSolidObjectId(),
                "The ROM interact slot can remain latched after Status_OnObj is cleared");
    }

    @Test
    public void offscreenS3kCpuSidekickSkipsFullSolidBeforeRidingBoundsUnseat() {
        SolidObjectParams params = new SolidObjectParams(16, 8, 8);
        TestSolidObject object = new TestSolidObject(100, 100, params);
        ObjectManager manager = buildManager(object);

        TestPlayableSprite sidekick = new TestPlayableSprite((short) 0, (short) 0);
        sidekick.useGameRules(GameRules.SONIC_3K);
        sidekick.setCpuControlled(true);
        sidekick.setRenderFlagOnScreen(true);
        sidekick.setWidth(20);
        sidekick.setHeight(20);
        sidekick.setCentreX((short) 100);
        int centreY = 100 - params.groundHalfHeight() - sidekick.getYRadius();
        sidekick.setCentreY((short) centreY);
        sidekick.setYSpeed((short) 0);
        sidekick.setAir(true);

        runObjectPass(manager, sidekick);
        assertTrue(sidekick.isOnObject());
        assertFalse(sidekick.getAir());

        sidekick.setRenderFlagOnScreen(false);
        sidekick.setCentreX((short) (100 - params.halfWidth() - 1));

        runObjectPass(manager, sidekick);

        assertTrue(sidekick.isOnObject(),
                "S3K SolidObjectFull gates offscreen Player_2 before the standing bounds branch");
        assertFalse(sidekick.getAir(),
                "Skipping the offscreen Player_2 pass preserves the existing ROM standing state");
    }

    @ParameterizedTest
    @CsvSource({"0, false, 4", "0, true, 2", "6, true, 16"})
    void iceCapPlatformReadsItsOwnStandingBitsBeforeCheckingTheRiders(
            int subtype, boolean sidekickRides, int triggeredRoutine) {
        var main = new TestPlayableSprite((short) 0, (short) 0);
        var sidekick = new TestPlayableSprite((short) 0, (short) 0);
        main.useGameRules(GameRules.SONIC_3K);
        sidekick.useGameRules(GameRules.SONIC_3K);
        sidekick.setCpuControlled(true);
        sidekick.setRenderFlagOnScreen(true);
        var camera = new Camera(SonicConfigurationService.createStandalone());
        camera.setFocusedSprite(main);
        var partners = List.of(sidekick);
        var services = new TestObjectServices().withGameModule(new Sonic3kGameModule())
                .withCamera(camera).withSidekicks(partners)
                .withSolidExecutionRegistry(new DefaultSolidExecutionRegistry());
        var platform = new IczPathFollowPlatformObjectInstance(new ObjectSpawn(
                128, 96, Sonic3kObjectIds.ICZ_PATH_FOLLOW_PLATFORM, subtype, 0, false, 96));
        var manager = buildManager(platform, services);
        services.withDirectObjectManager(manager);
        AbstractObjectInstance.updateCameraBounds(0, 0, 320, 224, 0);
        try {
            platform.refreshPostCameraRenderState();
            manager.update(0, main, partners, 0, false, true, false);
            var rider = sidekickRides ? sidekick : main;
            rider.setWidth(20);
            rider.setHeight(38);
            rider.setCentreX((short) platform.getX());
            rider.setCentreY((short) (platform.getY() - platform.getSolidParams().groundHalfHeight()
                    - rider.getYRadius()));
            rider.setYSpeed((short) 0x100);
            rider.setAir(true);
            manager.update(0, main, partners, 1, false, true, false);
            assertTrue(manager.hasObjectStandingBit(rider, platform));
            int seatedY = rider.getCentreY();

            // The first variant tests only P1. The sinking variant tests both
            // bits even when the P2 solid pass returns without a new contact.
            sidekick.setRenderFlagOnScreen(false);
            manager.update(0, main, partners, 2, false, true, false);
            assertEquals(triggeredRoutine, platform.getRoutineByteForTesting());
            if (subtype == 6) {
                manager.update(0, main, partners, 3, false, true, false);
                assertEquals(97, platform.getY());
                assertEquals(seatedY, rider.getCentreY(), "no carry during the skipped P2 pass");
                assertTrue(manager.hasObjectStandingBit(rider, platform));

                sidekick.setRenderFlagOnScreen(true);
                sidekick.setCentreX((short) 220);
                manager.update(0, main, partners, 4, false, true, false);
                assertEquals(98, platform.getY(), "the move precedes the contact check");
                assertFalse(manager.hasObjectStandingBit(rider, platform));
                manager.update(0, main, partners, 5, false, true, false);
                assertEquals(0x12, platform.getRoutineByteForTesting());
                assertEquals(98, platform.getY());
            }
        } finally {
            AbstractObjectInstance.resetCameraBoundsForTests();
        }
    }

    @Test
    public void offscreenS3kCpuSidekickSkipsFullSolidBeforeAirUnseat() {
        SolidObjectParams params = new SolidObjectParams(16, 8, 8);
        TestSolidObject object = new TestSolidObject(100, 100, params);
        ObjectManager manager = buildManager(object);

        TestPlayableSprite sidekick = new TestPlayableSprite((short) 0, (short) 0);
        sidekick.useGameRules(GameRules.SONIC_3K);
        sidekick.setCpuControlled(true);
        sidekick.setRenderFlagOnScreen(true);
        sidekick.setWidth(20);
        sidekick.setHeight(20);
        sidekick.setCentreX((short) 100);
        int centreY = 100 - params.groundHalfHeight() - sidekick.getYRadius();
        sidekick.setCentreY((short) centreY);
        sidekick.setYSpeed((short) 0);
        sidekick.setAir(true);

        runObjectPass(manager, sidekick);
        assertTrue(sidekick.isOnObject());
        assertFalse(sidekick.getAir());
        assertTrue(manager.isRidingObject(sidekick));

        sidekick.setRenderFlagOnScreen(false);
        sidekick.setOnObject(true);
        sidekick.setAir(true);

        runObjectPass(manager, sidekick);

        assertTrue(sidekick.isOnObject(),
                "S3K SolidObjectFull gates offscreen Player_2 before the in-air riding unseat branch");
        assertTrue(sidekick.getAir(),
                "Skipping the offscreen Player_2 pass preserves the current ROM Status_InAir bit");
        assertTrue(manager.isRidingObject(sidekick),
                "The latched ride persists when ROM skips the offscreen Player_2 solid pass");
    }

    @Test
    public void offscreenLbzSpinLauncherStillLaunchesCpuSidekick() {
        int launcherX = 0x1800;
        int launcherY = 0x05A0;
        AbstractObjectInstance launcher = new LbzSpinLauncherObjectInstance(
                new ObjectSpawn(launcherX, launcherY, Sonic3kObjectIds.LBZ_SPIN_LAUNCHER,
                        0, 0, false, 0));
        ObjectManager manager = buildManager(launcher);
        launcher.captureNativeDisplayVisibility(false);

        TestPlayableSprite main = new TestPlayableSprite((short) 0, (short) 0);
        TestPlayableSprite sidekick = new TestPlayableSprite((short) 0, (short) 0);
        sidekick.useGameRules(GameRules.SONIC_3K);
        sidekick.setCpuControlled(true);
        sidekick.setRenderFlagOnScreen(false);
        sidekick.setAir(true);
        sidekick.applyCustomRadii(7, 15);
        sidekick.setCentreX((short) (launcherX + 0x15));
        sidekick.setCentreY((short) (launcherY + 7));
        sidekick.setSubpixelRaw(0xEE00, 0x4F00);
        sidekick.setXSpeed((short) 0x48);
        sidekick.setYSpeed((short) -0x478);

        manager.update(0, main, List.of(sidekick), 0, false, true, false);

        assertEquals(launcherX + 0x10, sidekick.getCentreX());
        assertEquals(launcherY, sidekick.getCentreY());
        assertEquals(-0xA00, sidekick.getYSpeed());
        assertEquals(0, sidekick.getXSpeed());
        assertEquals(0x800, sidekick.getGSpeed());
        assertTrue(sidekick.getRolling());
        assertEquals(0xEE00, sidekick.getXSubpixelRaw());
        assertEquals(0x4F00, sidekick.getYSubpixelRaw());
    }

    @Test
    public void inlineOffscreenS3kCpuSidekickSkipsFullSolidBeforeAirUnseat() {
        SolidObjectParams params = new SolidObjectParams(16, 8, 8);
        TestSolidObject object = new TestSolidObject(100, 100, params);
        ObjectManager manager = buildManager(object);
        TestPlayableSprite main = new TestPlayableSprite((short) 0, (short) 0);
        main.setCentreX((short) 0);
        main.setCentreY((short) 0);

        TestPlayableSprite sidekick = new TestPlayableSprite((short) 0, (short) 0);
        sidekick.useGameRules(GameRules.SONIC_3K);
        sidekick.setCpuControlled(true);
        sidekick.setRenderFlagOnScreen(true);
        sidekick.setWidth(20);
        sidekick.setHeight(20);
        sidekick.setCentreX((short) 100);
        int centreY = 100 - params.groundHalfHeight() - sidekick.getYRadius();
        sidekick.setCentreY((short) centreY);
        sidekick.setYSpeed((short) 0);
        sidekick.setAir(true);

        manager.update(0, main, List.of(sidekick), 0, false, true, false);
        assertTrue(sidekick.isOnObject());
        assertFalse(sidekick.getAir());
        assertTrue(manager.isRidingObject(sidekick));

        sidekick.setRenderFlagOnScreen(false);
        sidekick.setOnObject(true);
        sidekick.setAir(true);

        manager.update(1, main, List.of(sidekick), 0, false, true, false);

        assertTrue(sidekick.isOnObject(),
                "Inline object updates must mirror the S3K offscreen Player_2 gate before air unseat");
        assertTrue(sidekick.getAir(),
                "Skipping the inline offscreen Player_2 pass preserves Status_InAir");
        assertTrue(manager.isRidingObject(sidekick),
                "Inline processing keeps the ride latched when ROM skips the offscreen Player_2 solid pass");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void rockRetainsOffscreenSidekickPushUntilAnActiveSolidMiss(boolean rockOffscreenWhenSidekickReturns) {
        var module = new Sonic3kGameModule();
        var rock = new AizLrzRockObjectInstance(new ObjectSpawn(
                100, 100, Sonic3kObjectIds.AIZLRZ_ROCK, 0x40, 0, false, 0));
        var main = new TestPlayableSprite((short) 0, (short) 0);
        var sidekick = new TestPlayableSprite((short) 0, (short) 0);
        var camera = new Camera(SonicConfigurationService.createStandalone());
        var services = new TestObjectServices().withGameModule(module)
                .withCamera(camera)
                .withSolidExecutionRegistry(new DefaultSolidExecutionRegistry())
                .withSidekicks(List.of(sidekick));
        ObjectManager manager = buildManager(rock, services);
        services.withDirectObjectManager(manager);
        sidekick.useGameRules(GameRules.SONIC_3K);
        sidekick.setCpuControlled(true);
        sidekick.setRenderFlagOnScreen(true);
        sidekick.setWidth(20);
        sidekick.setHeight(38);
        sidekick.setCentreX((short) (100 - rock.getSolidParams().halfWidth() + 1));
        sidekick.setCentreY((short) 100);
        sidekick.setAir(false);
        sidekick.setXSpeed((short) 0x100);
        sidekick.setAnimationId(Sonic3kAnimationIds.PUSH.id());

        manager.update(0, main, List.of(sidekick), 0, false, true, false);
        assertTrue(sidekick.getPushing());
        assertTrue(ObjectManagerInternalAccess.objectPushedBy(manager, sidekick, rock));

        sidekick.setCentreX((short) 60);
        sidekick.setRenderFlagOnScreen(false);
        manager.update(0, main, List.of(sidekick), 1, false, true, false);
        assertTrue(sidekick.getPushing(), "offscreen Player_2 skips SolidObjectFull_1P");
        assertTrue(ObjectManagerInternalAccess.objectPushedBy(manager, sidekick, rock));
        assertEquals(Sonic3kAnimationIds.PUSH.id(), sidekick.getAnimationId());

        if (rockOffscreenWhenSidekickReturns) {
            // The player can leave Push during a skipped pass while the rock retains its latch.
            sidekick.setPushing(false);
            sidekick.setAnimationId(Sonic3kAnimationIds.WALK.id());
            sidekick.getAnimationManager().publishPreviousAnimationId(Sonic3kAnimationIds.WALK.id());
            ((AbstractObjectInstance) rock).captureNativeDisplayVisibility(false);
        }
        sidekick.setMappingFrame(0x07);
        sidekick.setRenderFlagOnScreen(true);
        manager.update(0, main, List.of(sidekick), 2, false, true, false);
        assertFalse(sidekick.getPushing(), "an active solid miss clears Status_Push");
        assertFalse(ObjectManagerInternalAccess.objectPushedBy(manager, sidekick, rock));
        assertEquals(Sonic3kAnimationIds.WALK.id(), sidekick.getAnimationId());
        assertEquals(Sonic3kAnimationIds.RUN.id(), sidekick.getAnimationManager().captureRewindState().lastAnimationId(),
                "the retained rock push latch publishes previous Run on the first dispatched miss");
        assertEquals(0x07, sidekick.getMappingFrame(), "the miss leaves the current mapping for this dispatch");
    }

    @Test
    void pushedRockKeepsItsPushLatchAfterMovingSoTheNextMissReleasesPush() {
        // AIZLRZEMZRock_UpdatePlayerPushOffset moves the SST one pixel
        // (sonic3k.asm:44513-44539); the push bit stays in that SST's status
        // byte, so the next out-of-range SolidObjectFull pass clears Status_Push
        // through loc_1E0A2 / sub_1E0C2 (41557-41577).
        var module = new Sonic3kGameModule();
        var rock = new AizLrzRockObjectInstance(new ObjectSpawn(
                100, 100, Sonic3kObjectIds.AIZLRZ_ROCK, 0x02, 0, false, 0));
        var main = new TestPlayableSprite((short) 0, (short) 0);
        var camera = new Camera(SonicConfigurationService.createStandalone());
        var services = new TestObjectServices().withGameModule(module)
                .withCamera(camera)
                .withSolidExecutionRegistry(new DefaultSolidExecutionRegistry());
        ObjectManager manager = buildManager(rock, services);
        services.withDirectObjectManager(manager);
        main.useGameRules(GameRules.SONIC_3K);
        main.setRenderFlagOnScreen(true);
        main.setWidth(20);
        main.setHeight(38);
        main.setCentreX((short) (100 + rock.getSolidParams().halfWidth() - 1));
        main.setCentreY((short) 100);
        main.setAir(false);
        main.setAnimationId(Sonic3kAnimationIds.PUSH.id());

        int frame = 0;
        while (!rockMoved(rock) && frame < 0x30) {
            main.setXSpeed((short) -0x100);
            manager.update(0, main, List.of(), frame++, false, true, false);
        }
        assertTrue(rockMoved(rock), "a sustained side push moves the rock");
        assertTrue(main.getPushing());
        assertTrue(ObjectManagerInternalAccess.objectPushedBy(manager, main, rock),
                "moving the rock keeps the same SST's pushing bit");

        main.setXSpeed((short) 0);
        main.setCentreX((short) (main.getCentreX() + 0x10));
        manager.update(0, main, List.of(), frame, false, true, false);
        assertFalse(main.getPushing(), "the out-of-range miss clears Status_Push");
        assertFalse(ObjectManagerInternalAccess.objectPushedBy(manager, main, rock));
        assertEquals(Sonic3kAnimationIds.WALK.id(), main.getAnimationId());
    }

    private static boolean rockMoved(AizLrzRockObjectInstance rock) {
        return rock.getX() != 100;
    }

    @Test
    void fallingSpikeResolvesSideContactOnTheDispatchAfterLanding() {
        var spike = new LrzFallingSpikeObjectInstance(new ObjectSpawn(
                100, 100, Sonic3kObjectIds.LBZ_CUP_ELEVATOR, 4, 0, false, 0));
        var main = new TestPlayableSprite((short) 0, (short) 0);
        main.setCentreX((short) 100);
        var sidekick = new TestPlayableSprite((short) 0, (short) 0);
        sidekick.useGameRules(GameRules.SONIC_3K);
        sidekick.setCpuControlled(true);
        sidekick.setRenderFlagOnScreen(true);
        sidekick.setCentreX((short) 88);
        sidekick.setCentreY((short) 78);
        sidekick.applyCustomRadii(7, 14);
        sidekick.setAir(true);
        sidekick.setXSpeed((short) -0x200);
        var services = new TestObjectServices().withGameModule(new Sonic3kGameModule())
                .withCamera(new Camera(SonicConfigurationService.createStandalone()))
                .withSolidExecutionRegistry(new DefaultSolidExecutionRegistry())
                .withSidekicks(List.of(sidekick));
        ObjectManager manager = buildManager(spike, services);
        services.withDirectObjectManager(manager);

        manager.update(0, main, List.of(sidekick), 0, false, true, false);
        assertTrue(spike.isFalling());
        try (var terrain = mockStatic(ObjectTerrainUtils.class)) {
            terrain.when(() -> ObjectTerrainUtils.checkFloorDist(100, 100, 12))
                    .thenReturn(new TerrainCheckResult(-1, (byte) 0, 1));
            manager.update(0, main, List.of(sidekick), 1, false, true, false);
        }

        assertTrue(spike.isLanded());
        assertEquals(0, spike.getCollisionFlags());
        assertEquals(88, sidekick.getCentreX(), "the landing dispatch does not call SolidObjectFull");

        manager.update(0, main, List.of(sidekick), 2, false, true, false);
        assertEquals(100 - spike.getSolidParams().halfWidth(), sidekick.getCentreX(),
                "loc_42904 resolves the side contact on the following dispatch");
    }

    @Test
    void pachinkoTriangleBumperBouncesAnOffscreenSidekick() {
        var bumper = new com.openggf.game.sonic3k.objects.PachinkoTriangleBumperObjectInstance(
                new ObjectSpawn(0x100, 0x100, 0xE6, 0, 0, false, 0));
        ObjectManager manager = buildManager(bumper);
        bumper.snapshotPreUpdatePosition();
        TestPlayableSprite main = new TestPlayableSprite((short) 0, (short) 0);
        TestPlayableSprite sidekick = new TestPlayableSprite((short) 0, (short) 0);
        sidekick.useGameRules(GameRules.SONIC_3K);
        sidekick.setCpuControlled(true);
        sidekick.setRenderFlagOnScreen(false);
        sidekick.setCentreX((short) (0x100 + bumper.getSolidParams().halfWidth() - 3));
        sidekick.setCentreY((short) 0x100);
        sidekick.setAir(false);
        sidekick.setXSpeed((short) -0x100);

        manager.update(0, main, List.of(sidekick), 0, false, true, false);

        assertEquals(0x800, sidekick.getXSpeed());
        assertEquals(1, sidekick.getGSpeed());
        assertTrue(sidekick.getAir());
    }

    @Test
    void pachinkoTriangleRetiresAfterItsLastSolidPass() {
        var bumper = new com.openggf.game.sonic3k.objects.PachinkoTriangleBumperObjectInstance(
                new ObjectSpawn(0x100, 0x200, 0xE6, 0, 0, false, 0));
        ObjectManager manager = buildManager(bumper);
        Camera camera = new Camera();
        camera.setY((short) 0x80);
        bumper.setServices(new TestObjectServices().withCamera(camera));
        bumper.snapshotPreUpdatePosition();
        int slotCount = manager.getAllocatedSlotCount();
        TestPlayableSprite main = new TestPlayableSprite((short) 0, (short) 0);
        TestPlayableSprite sidekick = new TestPlayableSprite((short) 0, (short) 0);
        sidekick.useGameRules(GameRules.SONIC_3K);
        sidekick.setCpuControlled(true);
        sidekick.setRenderFlagOnScreen(false);

        manager.update(0, main, List.of(sidekick), 0, false, true, false);
        assertTrue(manager.getActiveObjects().contains(bumper), "$200 is inside the vertical band");

        camera.setY((short) 0);
        sidekick.setCentreX((short) (0x100 + bumper.getSolidParams().halfWidth() - 3));
        sidekick.setCentreY((short) 0x200);
        sidekick.setAir(false);
        sidekick.setXSpeed((short) -0x100);
        manager.update(0, main, List.of(sidekick), 1, false, true, false);

        assertEquals(0x800, sidekick.getXSpeed(), "the retirement pass still performs contact");
        assertFalse(manager.getActiveObjects().contains(bumper), "the tail removes a triangle beyond $200");
        assertEquals(slotCount - 1, manager.getAllocatedSlotCount(), "the retired slot is available to the next owner");
    }

    @Test
    public void offscreenS2AirborneSidekickRideLatchIsNotGroundingSupport() {
        SolidObjectParams params = new SolidObjectParams(16, 8, 8);
        TestSolidObject object = new StaleStandingBitFullSolidObject(100, 100, params);
        ObjectManager manager = buildManager(object);

        TestPlayableSprite sidekick = new TestPlayableSprite((short) 0, (short) 0);
        sidekick.useGameRules(GameRules.SONIC_2);
        sidekick.setCpuControlled(true);
        sidekick.setRenderFlagOnScreen(true);
        sidekick.setWidth(20);
        sidekick.setHeight(20);
        sidekick.setCentreX((short) 100);
        int centreY = 100 - params.groundHalfHeight() - sidekick.getYRadius();
        sidekick.setCentreY((short) centreY);
        sidekick.setYSpeed((short) 0);
        sidekick.setAir(true);

        runObjectPass(manager, sidekick);
        assertTrue(manager.isRidingObject(sidekick));

        sidekick.setRenderFlagOnScreen(false);
        sidekick.setOnObject(true);
        sidekick.setAir(true);
        sidekick.setYSpeed((short) 0x0038);

        assertTrue(manager.isRidingObject(sidekick),
                "S2 SolidObject preserves the stale P2 ride latch when render_flags.on_screen is clear");

        runObjectPass(manager, sidekick);

        assertTrue(sidekick.isOnObject(),
                "Skipping offscreen P2 SolidObject preserves Status_OnObj");
        assertTrue(sidekick.getAir(),
                "Skipping offscreen P2 SolidObject preserves Status_InAir");
        assertTrue(manager.isRidingObject(sidekick));
        assertEquals(0x0038, sidekick.getYSpeed() & 0xFFFF,
                "No SolidObject_cont support pass should zero the airborne sidekick's y_vel");
    }

    @Test
    public void s3kNormalSolidSupportClearsStaleObjectControlBitSixWallSuppression() {
        SolidObjectParams params = new SolidObjectParams(16, 8, 8);
        TestSolidObject object = new TestSolidObject(100, 100, params);
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.useGameRules(GameRules.SONIC_3K);
        player.setWidth(20);
        player.setHeight(38);
        player.setCentreX((short) 100);
        int centreY = 100 - params.groundHalfHeight() - player.getYRadius();
        player.setCentreY((short) centreY);
        player.setYSpeed((short) 0);
        player.setAir(true);
        player.setSuppressGroundWallCollision(true);
        player.setObjectControlled(false);

        runObjectPass(manager, player);

        assertTrue(player.isOnObject());
        assertFalse(player.getAir());
        assertFalse(player.isObjectControlled());
        assertFalse(player.isSuppressGroundWallCollision(),
                "Normal S3K SolidObject support must not preserve stale object_control bit-6 wall suppression");
    }

    // ROM: SolidObjectFull's top-slice clamp (sonic3k.asm loc_1E154:41611) reads
    // width_pixels(a0) for its landing X gate, which is NOT always the collision
    // half-width minus $B. The MHZ1 cutscene button passes collision d1 = $1B but
    // has width_pixels = $80, so a rising rolling-jump graze at the exact right
    // edge (relX == width*2) must still receive the top-slice lift (MHZ1 trace
    // F966). isWithinTopLandingWidth must honor an explicitly wider configured
    // landing width, and the S3K upward-velocity lift must fire without latching a
    // ride (loc_1E154 writes y_pos before tst.w y_vel / bmi loc_1E198).
    @Test
    public void s3kRisingGrazeGetsTopSliceLiftWhenLandingWidthWiderThanCollisionBox() {
        GameModule previous = GameModuleRegistry.getCurrent();
        GameModuleRegistry.setCurrent(new Sonic3kGameModule());
        try {
            SolidObjectParams params = new SolidObjectParams(27, 4, 5);
            // topLandingHalfWidth 128 mirrors the button's ROM width_pixels = $80,
            // wider than the $1B (27) side-collision half-width.
            TestSolidObject object = new TestSolidObject(100, 100, params, false, 128);
            ObjectManager manager = buildManager(object);

            TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
            player.useGameRules(GameRules.SONIC_3K);
            player.setWidth(20);
            player.setHeight(38);
            int maxTop = params.airHalfHeight() + player.getYRadius();
            // Right-edge graze: relX = 2*halfWidth - 1 (just inside), distY = 0.
            player.setCentreX((short) (100 - params.halfWidth() + (params.halfWidth() * 2 - 1)));
            player.setCentreY((short) (100 - 4 - maxTop));
            player.setYSpeed((short) -0x100);
            player.setAir(true);

            int startCentreY = player.getCentreY();
            try (var events = mockStatic(PlayableAudioEvents.class)) {
                runObjectPass(manager, player);
                events.verifyNoInteractions();
            }

            assertEquals(startCentreY + 3, player.getCentreY(),
                    "loc_1E154 lifts the rising graze by +3 (distY=0) even at the right edge");
            assertEquals((short) -0x100, player.getYSpeed(),
                    "Rising player keeps its upward velocity (tst.w y_vel / bmi loc_1E198 skips the ride)");
            assertFalse(player.isOnObject(),
                    "loc_1E154 returns d4=0 for the rising graze: no RideObject_SetRide latch");
            assertTrue(player.getAir(),
                    "Rising graze must not be grounded by the top-slice lift");
        } finally {
            GameModuleRegistry.setCurrent(previous);
        }
    }

    // loc_1E154 lifts a rising player and branches to loc_1E198 on y_vel < 0
    // (sonic3k.asm:41651-41681). That return never reaches loc_1E0A2 or
    // sub_1E0C2 (41557-41577), so the object's pushing bit and the player's
    // anim word survive. LRZ miniboss f24581: native keeps Tails's Hurt $1A
    // until the next pass misses and releases the hit-flash latch.
    @Test
    public void s3kRisingTopLiftKeepsTheObjectPushLatchAndAnimWord() {
        GameModule previous = GameModuleRegistry.getCurrent();
        GameModuleRegistry.setCurrent(new Sonic3kGameModule());
        try {
            SolidObjectParams params = new SolidObjectParams(0x33, 4, 4);
            TestSolidObject object = new TestSolidObject(100, 100, params, false, 0x33);
            ObjectManager manager = buildManager(object);

            TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
            player.useGameRules(GameRules.SONIC_3K);
            player.setWidth(20);
            player.setHeight(38);
            int maxTop = params.airHalfHeight() + player.getYRadius();
            player.setCentreX((short) 100);
            player.setCentreY((short) (100 - 4 - maxTop + 1));
            player.setYSpeed((short) -0x100);
            player.setAir(true);
            player.setAnimationId(Sonic3kAnimationIds.HURT.id());
            manager.solidContacts().setPushLatch(player, object);

            int startCentreY = player.getCentreY();
            runObjectPass(manager, player);

            assertEquals(startCentreY + 2, player.getCentreY(), "loc_1E154 lifts the rising player");
            assertFalse(player.isOnObject(), "loc_1E198 returns d4=0 without RideObject_SetRide");
            assertTrue(ObjectManagerInternalAccess.objectPushedBy(manager, player, object),
                    "loc_1E198 skips sub_1E0C2, so the object's pushing bit survives");
            assertEquals(Sonic3kAnimationIds.HURT.id(), player.getAnimationId(),
                    "loc_1E198 skips loc_1E0A2's Walk/Run anim word");
        } finally {
            GameModuleRegistry.setCurrent(previous);
        }
    }

    // loc_2588C (sonic3k.asm:51075-51089) moves Obj_LRZSolidMovingPlatforms and then
    // runs SolidObjectFull on the same SST. The edge contact's pushing bit lives in that
    // slot's status byte (loc_1E06E, 41533-41545), so the next miss still finds and
    // clears it at loc_1E0A2 / sub_1E0C2 (41557-41577) after the platform has moved.
    // S+T LRZ f27911-f27912: Tails touches the edge, steps off, and the ROM clears
    // Status_Push.
    @Test
    void s3kLrzMovingPlatformReleasesItsSidePushAfterItMoves() {
        var module = new Sonic3kGameModule();
        // Mover 6 is loc_25938, the $5F ramp on y: still for ten frames, then one pixel.
        var platform = new LrzSolidMovingPlatformObjectInstance(
                new ObjectSpawn(0xA0, 0x100, 0x2D, 0x06, 0, false, 0));
        var main = new TestPlayableSprite((short) 0, (short) 0);
        var sidekick = new TestPlayableSprite((short) 0, (short) 0);
        var camera = new Camera(SonicConfigurationService.createStandalone());
        var services = new TestObjectServices().withGameModule(module)
                .withCamera(camera)
                .withSolidExecutionRegistry(new DefaultSolidExecutionRegistry())
                .withSidekicks(List.of(sidekick));
        ObjectManager manager = buildManager(platform, services);
        services.withDirectObjectManager(manager);
        sidekick.useGameRules(GameRules.SONIC_3K);
        sidekick.setCpuControlled(true);
        sidekick.setRenderFlagOnScreen(true);
        sidekick.setWidth(20);
        sidekick.setHeight(38);
        int edgeX = 0xA0 + platform.getSolidParams().halfWidth();
        sidekick.setCentreX((short) edgeX);
        sidekick.setCentreY((short) (0x100 - 0x60));
        sidekick.setAir(false);

        manager.update(0, main, List.of(sidekick), 0, false, true, false);
        assertTrue(sidekick.getPushing(), "loc_1E06E: bset #Status_Push on the edge contact");
        assertTrue(ObjectManagerInternalAccess.objectPushedBy(manager, sidekick, platform),
                "loc_1E06E: bset d4,status(a0)");

        // Step off every other frame; stop on the step-off frame where loc_25938 also moves
        // the platform, so the miss has to find the bit the moved slot still owns.
        int beforeY = platform.getCentreY();
        for (int frame = 1; frame < 64; frame++) {
            beforeY = platform.getCentreY();
            sidekick.setCentreX((short) (edgeX + 1));
            sidekick.setXSpeed((short) 0x80);
            sidekick.setGSpeed((short) 0x80);
            manager.update(0, main, List.of(sidekick), frame, false, true, false);
            if (platform.getCentreY() != beforeY) {
                break;
            }
            // Still frames: put the sidekick back on the edge, so the bit is set again.
            sidekick.setCentreX((short) edgeX);
            sidekick.setXSpeed((short) 0);
            sidekick.setGSpeed((short) 0);
            manager.update(0, main, List.of(sidekick), ++frame, false, true, false);
            assertTrue(sidekick.getPushing(), "frame " + frame);
        }
        assertNotEquals(beforeY, platform.getCentreY(), "loc_25938 moved the platform on the step-off frame");
        assertFalse(ObjectManagerInternalAccess.objectPushedBy(manager, sidekick, platform),
                "sub_1E0C2 clears the moved slot's pushing bit");
        assertFalse(sidekick.getPushing(),
                "sub_1E0C2: bclr #Status_Push, because the slot still owns the bit");
    }

    @Test
    public void s3kRisingGrazeAtRightEdgeIsNotLiftedWithDefaultNarrowLandingWidth() {
        GameModule previous = GameModuleRegistry.getCurrent();
        GameModuleRegistry.setCurrent(new Sonic3kGameModule());
        try {
            SolidObjectParams params = new SolidObjectParams(27, 4, 5);
            // Default landing width: engine narrows to width_pixels = collision d1 - $B,
            // which rejects the exact-edge graze (this is the pre-button-fix behavior
            // and must be preserved for ordinary full solids that pass d1 = obActWid + $B).
            TestSolidObject object = new TestSolidObject(100, 100, params, false);
            ObjectManager manager = buildManager(object);

            TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
            player.useGameRules(GameRules.SONIC_3K);
            player.setWidth(20);
            player.setHeight(38);
            int maxTop = params.airHalfHeight() + player.getYRadius();
            player.setCentreX((short) (100 - params.halfWidth() + (params.halfWidth() * 2 - 1)));
            player.setCentreY((short) (100 - 4 - maxTop));
            player.setYSpeed((short) -0x100);
            player.setAir(true);

            int startCentreY = player.getCentreY();
            runObjectPass(manager, player);

            assertEquals(startCentreY, player.getCentreY(),
                    "Narrow default landing width rejects the right-edge graze: no lift");
            assertFalse(player.isOnObject());
        } finally {
            GameModuleRegistry.setCurrent(previous);
        }
    }

    @Test
    public void walkingToExactRightRidingBoundaryClearsOnObjectWithoutStickyExtension() {
        SolidObjectParams params = new SolidObjectParams(16, 8, 8);
        TestSolidObject object = new TestSolidObject(100, 100, params);
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.setWidth(20);
        player.setHeight(20);
        player.setCentreX((short) 100);
        int centreY = 100 - params.groundHalfHeight() - player.getYRadius();
        player.setCentreY((short) centreY);
        player.setYSpeed((short) 0);
        player.setAir(true);

        runObjectPass(manager, player);
        assertTrue(player.isOnObject());
        assertFalse(player.getAir());

        player.setCentreX((short) (100 + params.halfWidth()));

        runObjectPass(manager, player);

        assertFalse(player.isOnObject(),
                "S3K SolidObjectFull_1P/SolidObjectTop_1P treat relX == width*2 as outside ride bounds");
        assertTrue(player.getAir(),
                "Leaving exact ride bounds sets Status_InAir instead of extending support with a sticky buffer");
    }

    @Test
    public void testCollapsingLedgeUsesSlopedSurfaceProfile() {
        ObjectSpawn spawn = new ObjectSpawn(100, 100, 0x1A, 0, 0, false, 0);
        Sonic1CollapsingLedgeObjectInstance ledge = new Sonic1CollapsingLedgeObjectInstance(spawn);
        ObjectManager manager = buildManager(ledge);
        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.setWidth(20);
        player.setHeight(20);
        player.setAir(true);
        player.setYSpeed((short) 0);

        // ROM: SlopeObject uses absolute slope â€” surfaceY = objectY - slopeSample.
        // Stable centreY on surface = surfaceY - yRadius - 1 (where Platform3's +3 offset
        // cancels the +4 in the relY formula, leaving distY=3, newY = centreY - 3 + 3 = centreY).

        // Left-side sample (heightmap value 0x20=32): surfaceY=100-32=68, stable centreY=48.
        // Use an interior X so top resolution wins over side resolution.
        player.setCentreX((short) 64);
        player.setCentreY((short) 48);
        runObjectPass(manager, player);
        int leftCenterY = player.getCentreY();
        assertEquals(48, leftCenterY);

        // Right-side sample (heightmap value 0x30=48): surfaceY=100-48=52, stable centreY=32.
        player.setAir(true);
        player.setYSpeed((short) 0);
        player.setCentreX((short) 136);
        player.setCentreY((short) 32);
        runObjectPass(manager, player);
        int rightCenterY = player.getCentreY();
        assertEquals(32, rightCenterY);

        // Shape must not be flat: right edge is 16px higher than left edge.
        assertEquals(16, leftCenterY - rightCenterY);
    }

    @Test
    public void testCollapsingLedgeFragmentWalkOffWindowRemainsSolid() throws Exception {
        ObjectSpawn spawn = new ObjectSpawn(100, 100, 0x1A, 0, 0, false, 0);
        Sonic1CollapsingLedgeObjectInstance ledge = new Sonic1CollapsingLedgeObjectInstance(spawn);

        setPrivateInt(ledge, "routine", 6);
        setPrivateBoolean(ledge, "collapseFlag", true);
        assertTrue(ledge.isSolidFor(null));

        // Disassembly parity: once collapse flag is cleared in routine 6, the ledge no longer
        // runs walk-off collision and should not remain solid.
        setPrivateBoolean(ledge, "collapseFlag", false);
        assertFalse(ledge.isSolidFor(null));
    }

    @Test
    public void collapsingLedgeForcedReleasePublishesRunAsPreviousAnimation() throws Exception {
        GameModuleRegistry.setCurrent(new Sonic1GameModule());
        ObjectSpawn spawn = new ObjectSpawn(100, 100, 0x1A, 0, 1, false, 0);
        Sonic1CollapsingLedgeObjectInstance ledge = new Sonic1CollapsingLedgeObjectInstance(spawn);
        ObjectManager manager = buildManager(ledge);
        ledge.setServices(new StubObjectServices() {
            @Override
            public ObjectManager objectManager() {
                return manager;
            }
        });

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.useGameRules(GameRules.SONIC_1);
        player.setWidth(20);
        player.setHeight(20);
        player.applyCustomRadii(9, 19);
        player.setCentreX((short) 71);
        player.setCentreY((short) 34);
        player.setYSpeed((short) 0x100);
        player.setAir(true);
        SpriteAnimationSet animations = new SpriteAnimationSet();
        animations.addScript(0, new SpriteAnimationScript(5,
                List.of(0x08, 0x09, 0x0A), SpriteAnimationEndAction.LOOP, 0));
        player.setAnimationSet(animations);
        player.setAnimationId(0);
        player.getAnimationManager().update(0);
        player.setMappingFrame(0x0A);
        player.setAnimationFrameIndex(2);
        player.setAnimationTick(5);

        manager.forceRidingObjectForBootstrap(player, ledge);
        assertTrue(player.isOnObject(), "Fixture should establish the collapsing ledge ride");
        setPrivateInt(ledge, "routine", 6);
        setPrivateBoolean(ledge, "collapseFlag", true);
        setPrivateInt(ledge, "collapseDelay", 1);

        manager.update(0, player, List.of(), 1, false, true, true);
        assertFalse(player.isOnObject());
        assertEquals(33, player.getCentreY(),
                "The release checkpoint must apply the final flipped-slope sample before detaching Sonic");
        assertEquals(1, player.getAnimationManager().captureRewindState().lastAnimationId(),
                "Ledge_TimeZero writes canonical Run to prev_anim");
        player.getAnimationManager().update(2);
        assertEquals(0x08, player.getMappingFrame(),
                "Walk restarts at its first mapping on the next player slot");
    }

    @Test
    public void collapsingLedgeDelayExpiryTestsSonicAfterExitPlatform() throws Exception {
        // .delayCollapse runs Ledge_WalkOff -> ExitPlatform before btst #3
        // (_incObj/1A, 53 Collapsing Ledges and Floors.asm:94-110): a Sonic who
        // jumped this frame is released there and gets no obPrevAni restart,
        // while a Sonic still standing gets the forced release.
        assertEquals(-1, delayExpiryPreviousAnimation(true),
                "airborne Sonic leaves through ExitPlatform; obPrevAni is not rewritten");
        assertEquals(1, delayExpiryPreviousAnimation(false),
                "standing Sonic takes the timer-zero release that writes Run to obPrevAni");
    }

    private int delayExpiryPreviousAnimation(boolean airborne) throws Exception {
        GameModuleRegistry.setCurrent(new Sonic1GameModule());
        ObjectSpawn spawn = new ObjectSpawn(100, 100, 0x1A, 0, 1, false, 0);
        Sonic1CollapsingLedgeObjectInstance ledge = new Sonic1CollapsingLedgeObjectInstance(spawn);
        ObjectManager manager = buildManager(ledge);
        ledge.setServices(new StubObjectServices() {
            @Override
            public ObjectManager objectManager() {
                return manager;
            }
        });
        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.useGameRules(GameRules.SONIC_1);
        player.setWidth(20);
        player.setHeight(20);
        player.applyCustomRadii(9, 19);
        player.setCentreX((short) 100);
        player.setCentreY((short) 34);
        SpriteAnimationSet animations = new SpriteAnimationSet();
        animations.addScript(0, new SpriteAnimationScript(5,
                List.of(0x08, 0x09, 0x0A), SpriteAnimationEndAction.LOOP, 0));
        player.setAnimationSet(animations);
        player.setAnimationId(0);
        player.getAnimationManager().update(0);
        player.getAnimationManager().resetLastAnimationId();
        manager.forceRidingObjectForBootstrap(player, ledge);
        player.setAir(airborne);
        setPrivateInt(ledge, "routine", 6);
        setPrivateBoolean(ledge, "collapseFlag", true);
        setPrivateInt(ledge, "collapseDelay", 1);

        ledge.update(0, player);

        assertFalse(ledge.isSolidFor(player), ".startCollapse clears the collapse flag either way");
        return player.getAnimationManager().captureRewindState().lastAnimationId();
    }

    @Test
    public void testNearTopSideContactDoesNotSetPushingFlag() {
        SolidObjectParams params = new SolidObjectParams(16, 8, 8);
        TestSolidObject object = new TestSolidObject(100, 100, params);
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.setWidth(20);
        player.setHeight(20);
        player.setAir(false);
        player.setXSpeed((short) 0x100);
        // Left edge of object, near top edge: side graze while walking across tops.
        player.setCentreX((short) 85);
        player.setCentreY((short) 71);

        runObjectPass(manager, player);

        assertFalse(player.getPushing());
    }

    @Test
    public void testMidSideContactStillSetsPushingFlag() {
        SolidObjectParams params = new SolidObjectParams(16, 8, 8);
        TestSolidObject object = new TestSolidObject(100, 100, params);
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.setWidth(20);
        player.setHeight(20);
        player.setAir(false);
        player.setXSpeed((short) 0x100);
        // Left edge of object, deeper than top-edge buffer: should count as push.
        player.setCentreX((short) 85);
        player.setCentreY((short) 81);

        runObjectPass(manager, player);

        assertTrue(player.getPushing());
        assertTrue(manager.hasObjectPushingBit(player),
                "SolidObject side contact must retain the native per-player pushing latch");
    }

    @Test
    void movingObj6bReleasesItsPushWhenTheSideMovesAway() {
        var platform = new MTZPlatformObjectInstance(
                new ObjectSpawn(100, 100, 0x6B, 0x11, 0, false, 0), "Moving platform");
        ObjectManager manager = buildManager(platform);
        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.setCentreX((short) 72);
        player.setCentreY((short) 100);
        player.setAir(false);

        try (MockedStatic<OscillationManager> oscillator = mockStatic(OscillationManager.class)) {
            // Prime the previous-pass display bit, then keep the platform's left edge at X=72.
            oscillator.when(() -> OscillationManager.getByte(0x08)).thenReturn(1, 1, 0);
            manager.update(0, player, List.of(), 0, false, true, false);
            manager.update(0, player, List.of(), 1, false, true, false);
            assertEquals(99, platform.getX());
            assertTrue(player.getPushing());
            assertTrue(ObjectManagerInternalAccess.objectPushedBy(manager, player, platform));

            manager.update(0, player, List.of(), 2, false, true, false);
            assertEquals(100, platform.getX());
            assertEquals(72, player.getCentreX());
            assertFalse(player.getPushing(), "SolidObject_TestClearPush consumes the retained Obj6B bit");
            assertFalse(manager.hasObjectPushingBit(player));
        }
    }

    @Test
    void oozPoppingLidSetsPushAtGroundedSquashEdgeWhileMovingAway() {
        AbstractObjectInstance lid = new OOZPoppingPlatformObjectInstance(
                new ObjectSpawn(100, 100, Sonic2ObjectIds.OOZ_POPPING_PLATFORM, 1, 0, false, 0), "OOZPoppingPform");
        ObjectManager manager = buildManager(lid);
        lid.snapshotPreUpdatePosition();
        lid.captureNativeDisplayVisibility(true);
        var player = new TestPlayableSprite((short) 0, (short) 0);
        player.useGameRules(GameRules.SONIC_2);
        player.setCentreX((short) 79);
        player.setCentreY((short) 116);
        player.setAir(false);
        player.setXSpeed((short) -0xD8);
        player.setGSpeed((short) -0xD8);

        runObjectPass(manager, player);

        assertEquals(65, player.getCentreX());
        assertEquals(-0xD8, player.getXSpeed());
        assertEquals(-0xD8, player.getGSpeed());
        assertTrue(player.getPushing());
        assertTrue(manager.hasObjectPushingBit(player));
    }

    @Test
    public void exactHorizontalCentreTieResolvesTowardLeftEdge() {
        SolidObjectParams params = new SolidObjectParams(16, 8, 8);
        TestSolidObject object = new TestSolidObject(100, 100, params);
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.setWidth(20);
        player.setHeight(20);
        player.setAir(false);
        player.setCentreX((short) 100);
        player.setCentreY((short) 100);

        runObjectPass(manager, player);

        assertEquals(84, player.getCentreX(),
                "cmp.w d0,d1 / bhs chooses the left half when player and solid centres are equal");
    }

    @Test
    public void fullSolidSideAirClearsPushWithoutPublishingSonic1NoCollisionWord() {
        GameModuleRegistry.setCurrent(new Sonic1GameModule());
        SolidObjectParams params = new SolidObjectParams(16, 8, 8);
        TestSolidObject object = new TestSolidObject(100, 100, params);
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.useGameRules(GameRules.SONIC_1);
        player.setWidth(20);
        player.setHeight(20);
        player.setAir(false);
        player.setXSpeed((short) 0x100);
        player.setCentreX((short) 85);
        player.setCentreY((short) 81);
        SpriteAnimationSet animations = new SpriteAnimationSet();
        animations.addScript(5, new SpriteAnimationScript(0,
                List.of(0x01), SpriteAnimationEndAction.LOOP, 0));
        player.setAnimationSet(animations);
        player.setAnimationId(5);
        player.getAnimationManager().update(0);

        runObjectPass(manager, player);
        assertTrue(player.getPushing());
        assertTrue(manager.hasObjectPushingBit(player));

        // Same horizontal side, but within four pixels of the top edge:
        // Solid_SideAir calls Solid_NotPushing rather than Solid_NoCollision.
        player.setCentreY((short) 71);
        runObjectPass(manager, player);

        assertFalse(player.getPushing());
        assertFalse(manager.hasObjectPushingBit(player));
        assertEquals(5, player.getAnimationId(),
                "Solid_NotPushing must bypass the retail S1 Solid_NoCollision word write");
        assertEquals(5, player.getAnimationManager().captureRewindState().lastAnimationId());
    }

    @Test
    public void multiPieceSideContactClearsPushingWhenThisObjectNoLongerPushes() {
        SolidObjectParams params = new SolidObjectParams(16, 8, 8);
        TestMultiPieceSolidObject object = new TestMultiPieceSolidObject(100, 100, params);
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.setWidth(20);
        player.setHeight(20);
        player.setAir(false);
        player.setXSpeed((short) 0x100);
        player.setGSpeed((short) 0x100);
        player.setCentreX((short) 85);
        player.setCentreY((short) 81);

        runObjectPass(manager, player);
        assertTrue(player.getPushing());
        assertTrue(object.lastPushingState);

        player.setCentreX((short) 40);
        runObjectPass(manager, player);

        assertFalse(player.getPushing(),
                "SolidObject_TestClearPush clears Status_Push only for the object that owned the push bit");
        assertFalse(manager.hasObjectPushingBit(player),
                "Clearing the owning SolidObject contact must release its pushing latch");
        assertFalse(object.lastPushingState);
        assertEquals(2, object.pushingStateChanges);
    }

    @Test
    public void fullSolidRisingTopMissPreservesThePushLatch() {
        GameModuleRegistry.setCurrent(new Sonic2GameModule());
        TestSolidObject object = new TestSolidObject(100, 100, new SolidObjectParams(16, 8, 8));
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.useGameRules(GameRules.SONIC_2);
        player.setWidth(20);
        player.setHeight(20);
        player.setAir(false);
        player.setXSpeed((short) 0x100);
        player.setCentreX((short) 85);
        player.setCentreY((short) 81);
        SpriteAnimationSet animations = new SpriteAnimationSet();
        animations.addScript(0, new SpriteAnimationScript(0,
                List.of(0x0F, 0x10), SpriteAnimationEndAction.LOOP, 0));
        player.setAnimationSet(animations);
        player.setAnimationId(0);
        player.getAnimationManager().update(0);

        runObjectPass(manager, player);
        assertTrue(manager.hasObjectPushingBit(player));

        player.setPushing(false);
        player.setCentreX((short) 100);
        player.setCentreY((short) 81);
        player.setYSpeed((short) -0x10);
        runObjectPass(manager, player);

        assertFalse(player.isOnObject());
        assertTrue(manager.hasObjectPushingBit(player),
                "SolidObject_Miss leaves the solid's pushing bit intact");
        assertEquals(0, player.getAnimationManager().captureRewindState().lastAnimationId(),
                "A rising top rejection must leave prev_anim unchanged");

        player.setCentreX((short) 80);
        runObjectPass(manager, player);
        assertFalse(manager.hasObjectPushingBit(player),
                "A bounding-box miss still clears the pushing bit");
        assertEquals(1, player.getAnimationManager().captureRewindState().lastAnimationId());
    }

    @Test
    void fullSolidLandingMissPublishesPushPreservationOnlyOnApply() throws Exception {
        GameModuleRegistry.setCurrent(new Sonic2GameModule());
        TestSolidObject object = new TestSolidObject(100, 100, new SolidObjectParams(16, 8, 8), false, 8);
        ObjectSolidContactController contacts = buildManager(object).solidContacts();
        TestPlayableSprite player = createStandingProbePlayer();
        player.useGameRules(GameRules.SONIC_2);
        // Two pixels into the native top window, even outside the narrower top width.
        player.setCentreY((short) (100 - 8 - player.getYRadius() - 4 + 2));

        var resolve = ObjectSolidContactController.class.getDeclaredMethod("resolveContact",
                PlayableEntity.class, int.class, int.class, int.class, int.class,
                SolidRoutineProfile.class, boolean.class, ObjectInstance.class, boolean.class);
        resolve.setAccessible(true);
        var preservePush = ObjectSolidContactController.class.getDeclaredField("lastContactMissPreservesPushLatch");
        preservePush.setAccessible(true);

        for (boolean outsideLandingWidth : new boolean[]{false, true}) {
            player.setCentreX((short) (outsideLandingWidth ? 110 : 100));
            player.setYSpeed((short) (outsideLandingWidth ? 0x10 : -0x10));
            preservePush.setBoolean(contacts, false);

            resolve.invoke(contacts, player, 100, 100, 16, 8, object.getSolidRoutineProfile(), false, object, false);
            assertFalse(preservePush.getBoolean(contacts), "A geometry probe has no SolidObject_Miss effect");

            resolve.invoke(contacts, player, 100, 100, 16, 8, object.getSolidRoutineProfile(), false, object, true);
            assertTrue(preservePush.getBoolean(contacts), "An applied landing miss retains the push latch");
        }
    }

    @Test
    public void foldedSolidTopWidthRejectionRetainsOnlyThePushingPiecesLatch() {
        GameModuleRegistry.setCurrent(new Sonic3kGameModule());
        for (boolean samePiece : new boolean[] {true, false}) {
            var object = new NarrowLandingMultiPieceSolid();
            ObjectManager manager = buildManager(object);
            var player = new TestPlayableSprite((short) 0, (short) 0);
            player.useGameRules(GameRules.SONIC_3K);
            player.setWidth(20);
            player.setHeight(20);
            player.setAir(false);
            player.setXSpeed((short) 0x100);
            player.setCentreX((short) 59);
            player.setCentreY((short) 97);
            player.setAnimationId(5);
            runObjectPass(manager, player);
            assertTrue(player.getPushing(), "the first piece establishes its side-push latch");

            int anchorX = object.getPieceX(samePiece ? 0 : 1);
            player.setCentreX((short) (anchorX + 0x29));
            player.setCentreY((short) (100 - 8 - player.getYRadius()));
            runObjectPass(manager, player);
            assertFalse(player.isOnObject(), "the player is outside the fresh-landing width");
            assertEquals(samePiece, player.getPushing(), "only the first piece can retain its push");
            assertEquals(samePiece, manager.hasObjectPushingBit(player));
            assertEquals(samePiece ? 5 : 0, player.getAnimationId());

            player.setCentreX((short) (anchorX + 0x2C));
            runObjectPass(manager, player);
            assertFalse(player.getPushing(), "the ordinary horizontal miss releases the push");
            assertFalse(manager.hasObjectPushingBit(player));
            assertEquals(0, player.getAnimationId());
        }
    }

    @Test
    public void preservedMultiPieceRidingPushDoesNotPublishReleaseAnimationWord() {
        GameModuleRegistry.setCurrent(new Sonic2GameModule());
        SolidObjectParams params = new SolidObjectParams(16, 8, 8);
        PreservingRidingPushMultiPieceSolidObject object =
                new PreservingRidingPushMultiPieceSolidObject(100, 100, params);
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.useGameRules(GameRules.SONIC_2);
        player.setWidth(20);
        player.setHeight(20);
        player.setAir(false);
        player.setXSpeed((short) 0x100);
        player.setGSpeed((short) 0x100);
        player.setCentreX((short) 85);
        player.setCentreY((short) 81);
        SpriteAnimationSet animations = new SpriteAnimationSet();
        animations.addScript(0, new SpriteAnimationScript(0,
                List.of(0x0F, 0x10, 0x11, 0x12), SpriteAnimationEndAction.LOOP, 0));
        player.setAnimationSet(animations);
        player.setAnimationId(0);
        player.getAnimationManager().update(0);

        runObjectPass(manager, player);
        assertTrue(player.getPushing());
        assertTrue(manager.hasObjectPushingBit(player));
        player.captureOnObjectAtFrameStart();

        player.setCentreX((short) 100);
        player.setCentreY((short) 82);
        player.setYSpeed((short) 0);
        runObjectPass(manager, player);

        assertTrue(player.isOnObject(), "fixture should produce a standing sibling contact");
        assertTrue(player.getPushing(), "the provider-preserved native push latch stays visible");
        assertTrue(manager.hasObjectPushingBit(player));
        assertEquals(0, player.getAnimationManager().captureRewindState().lastAnimationId(),
                "preserving a native push latch must not publish the Run prev_anim sentinel");
    }

    @Test
    public void preservedMultiPieceRidingPushIsNotConsultedWithoutLivePushLatch() {
        SolidObjectParams params = new SolidObjectParams(16, 8, 8);
        PreservingRidingPushMultiPieceSolidObject object =
                new PreservingRidingPushMultiPieceSolidObject(100, 100, params);
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.setWidth(20);
        player.setHeight(20);
        player.setAir(false);
        player.setPushing(false);
        player.captureOnObjectAtFrameStart();
        player.setCentreX((short) 100);
        player.setCentreY((short) 83);
        player.setYSpeed((short) 0);

        runObjectPass(manager, player);

        assertTrue(player.isOnObject(), "fixture should establish a standing multi-piece contact");
        assertEquals(0, object.preserveChecks,
                "same-pass collision geometry cannot invent a live push latch");
    }

    @Test
    public void preservedMultiPieceRidingPushUsesLiveEarlierSlotLatch() {
        SolidObjectParams params = new SolidObjectParams(16, 8, 8);
        PreservingRidingPushMultiPieceSolidObject object =
                new PreservingRidingPushMultiPieceSolidObject(100, 100, params);
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.setWidth(20);
        player.setHeight(20);
        player.setAir(false);
        player.setPushing(false);
        player.captureOnObjectAtFrameStart();
        assertFalse(player.getPushingAtFrameStart());

        // Model an earlier SolidObject SST setting Status_Push before this
        // riding provider's later slot observes the same live player byte.
        player.setPushing(true);
        player.setCentreX((short) 100);
        player.setCentreY((short) 83);
        player.setYSpeed((short) 0);

        runObjectPass(manager, player);

        assertTrue(player.isOnObject(), "fixture should establish a standing multi-piece contact");
        assertTrue(player.getPushing(), "the later riding slot must preserve the live earlier-slot push");
        assertTrue(manager.hasObjectPushingBit(player));
        assertTrue(object.preserveChecks > 0,
                "the provider must observe the live SST bit even when the frame-start snapshot was clear");
    }

    @Test
    public void sonic1SolidPushReleasePublishesWalkWithRunPreviousAnimation() {
        GameModuleRegistry.setCurrent(new Sonic1GameModule());
        SolidObjectParams params = new SolidObjectParams(16, 8, 8);
        TestMultiPieceSolidObject object = new TestMultiPieceSolidObject(100, 100, params);
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.useGameRules(GameRules.SONIC_1);
        player.setWidth(20);
        player.setHeight(20);
        player.setAir(false);
        player.setXSpeed((short) 0x100);
        player.setCentreX((short) 85);
        player.setCentreY((short) 81);
        SpriteAnimationSet animations = new SpriteAnimationSet();
        animations.addScript(0, new SpriteAnimationScript(0,
                List.of(0x08, 0x09), SpriteAnimationEndAction.LOOP, 0));
        animations.addScript(5, new SpriteAnimationScript(0,
                List.of(0x01), SpriteAnimationEndAction.LOOP, 0));
        player.setAnimationSet(animations);
        player.setAnimationId(5);
        player.getAnimationManager().update(0);

        runObjectPass(manager, player);
        assertTrue(player.getPushing(), "Fixture should establish the object's native push latch");

        player.setCentreX((short) 40);
        runObjectPass(manager, player);

        assertFalse(player.getPushing());
        assertEquals(0, player.getAnimationId(),
                "S1 Solid_NoCollision writes Walk to the raw animation byte");
        assertEquals(1, player.getAnimationManager().captureRewindState().lastAnimationId(),
                "The adjacent prev_anim byte must receive canonical Run");
        player.getAnimationManager().update(1);
        assertEquals(0x08, player.getMappingFrame(),
                "Walk must restart at its first mapping on the next player animation pass");
    }

    @Test
    public void sonic2SolidPushReleasePublishesNativeWalkRunAnimationWord() {
        GameModuleRegistry.setCurrent(new Sonic2GameModule());
        SolidObjectParams params = new SolidObjectParams(16, 8, 8);
        TestMultiPieceSolidObject object = new TestMultiPieceSolidObject(100, 100, params);
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.useGameRules(GameRules.SONIC_2);
        player.setWidth(20);
        player.setHeight(20);
        player.setAir(false);
        player.setXSpeed((short) 0x100);
        player.setCentreX((short) 85);
        player.setCentreY((short) 81);
        SpriteAnimationSet animations = new SpriteAnimationSet();
        animations.addScript(5, new SpriteAnimationScript(0,
                List.of(0x01), SpriteAnimationEndAction.LOOP, 0));
        player.setAnimationSet(animations);
        player.setAnimationId(5);
        player.getAnimationManager().update(0);

        runObjectPass(manager, player);
        player.setCentreX((short) 40);
        runObjectPass(manager, player);

        assertEquals(0, player.getAnimationId(),
                "S2 SolidObject_TestClearPush writes Walk to anim");
        assertEquals(1, player.getAnimationManager().captureRewindState().lastAnimationId(),
                "S2 SolidObject_TestClearPush writes Run to the adjacent prev_anim byte");
    }

    @Test
    public void sonic2SolidPushReleasePreservesRollAnimation() {
        GameModuleRegistry.setCurrent(new Sonic2GameModule());
        TestMultiPieceSolidObject object = new TestMultiPieceSolidObject(
                100, 100, new SolidObjectParams(16, 8, 8));
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.useGameRules(GameRules.SONIC_2);
        player.setWidth(20);
        player.setHeight(20);
        player.setAir(false);
        player.setXSpeed((short) 0x100);
        player.setCentreX((short) 85);
        player.setCentreY((short) 81);
        SpriteAnimationSet animations = new SpriteAnimationSet();
        animations.addScript(2, new SpriteAnimationScript(0,
                List.of(0x02), SpriteAnimationEndAction.LOOP, 0));
        player.setAnimationSet(animations);
        player.setAnimationId(2);
        player.getAnimationManager().update(0);

        runObjectPass(manager, player);
        player.setCentreX((short) 40);
        runObjectPass(manager, player);

        assertEquals(2, player.getAnimationId(),
                "SolidObject_TestClearPush branches around the Walk/Run word write for Roll");
        assertEquals(2, player.getAnimationManager().captureRewindState().lastAnimationId());
    }

    @Test
    public void sonic3kSolidPushReleasePublishesNativeWalkRunAnimationWord() {
        GameModuleRegistry.setCurrent(new Sonic3kGameModule());
        TestMultiPieceSolidObject object = new TestMultiPieceSolidObject(
                100, 100, new SolidObjectParams(16, 8, 8));
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.useGameRules(GameRules.SONIC_3K);
        player.setWidth(20);
        player.setHeight(20);
        player.setAir(false);
        player.setXSpeed((short) 0x100);
        player.setCentreX((short) 85);
        player.setCentreY((short) 81);
        player.setAnimationId(5);
        player.getAnimationManager().update(0);

        runObjectPass(manager, player);
        player.setCentreX((short) 40);
        runObjectPass(manager, player);

        assertEquals(0, player.getAnimationId(),
                "S3K SolidObjectFull loc_1E0A2 writes Walk to anim");
        assertEquals(1, player.getAnimationManager().captureRewindState().lastAnimationId(),
                "S3K writes Run to the adjacent prev_anim byte");
    }

    @Test
    void sonic3kOpeningDoorReleasesItsPushAtTheVerticalLimit() {
        GameModuleRegistry.setCurrent(new Sonic3kGameModule());
        var door = new LrzDoorObjectInstance(new ObjectSpawn(100, 100, 0x19, 5, 0, false, 0));
        ObjectManager manager = buildManager(door);
        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.useGameRules(GameRules.SONIC_3K);
        player.setWidth(20);
        player.setHeight(38);
        player.setAir(false);
        player.setXSpeed((short) 0x100);
        player.setCentreX((short) 74);
        player.setCentreY((short) 154);
        player.setAnimationId(5);
        player.getAnimationManager().update(0);

        manager.update(0, player, List.of(), 0, false, true, false);
        assertTrue(player.getPushing(), "the closed door owns the push");
        assertTrue(manager.hasObjectPushingBit(player));

        Sonic3kLevelTriggerManager.setBit(5, 0);
        try {
            manager.update(0, player, List.of(), 1, false, true, false);
        } finally {
            Sonic3kLevelTriggerManager.clearAll(5);
        }

        // loc_1DFD6 (sonic3k.asm:41466-41480) rejects the exact vertical limit,
        // reached when the opening step moves the door up one pixel.
        assertEquals(99, door.getY());
        assertFalse(player.getPushing());
        assertFalse(manager.hasObjectPushingBit(player));
        assertEquals(0, player.getAnimationId());
        assertEquals(1, player.getAnimationManager().captureRewindState().lastAnimationId());
    }

    @Test
    public void sonic3kOffscreenSolidPushReleasePublishesNativeWalkRunAnimationWord() {
        GameModuleRegistry.setCurrent(new Sonic3kGameModule());
        ToggleOnScreenSolidObject object = new ToggleOnScreenSolidObject(
                100, 100, new SolidObjectParams(16, 8, 8));
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.useGameRules(GameRules.SONIC_3K);
        player.setWidth(20);
        player.setHeight(20);
        player.setAir(false);
        player.setXSpeed((short) 0x100);
        player.setCentreX((short) 85);
        player.setCentreY((short) 81);
        player.setAnimationId(5);
        player.getAnimationManager().update(0);

        manager.update(0, player, List.of(), 0, false, true, false);
        assertTrue(player.getPushing(), "the visible solid should own the native push latch");

        object.withinSolidContactBounds = false;
        manager.update(0, player, List.of(), 1, false, true, false);

        assertFalse(player.getPushing());
        assertEquals(0, player.getAnimationId(),
                "S3K offscreen SolidObject_TestClearPush writes Walk to anim");
        assertEquals(1, player.getAnimationManager().captureRewindState().lastAnimationId(),
                "the offscreen release writes Run to the adjacent prev_anim byte");
    }

    @Test
    public void sonic3kDeadPlayerRetainsNativeOffscreenOwnedPushRelease() {
        GameModuleRegistry.setCurrent(new Sonic3kGameModule());
        ToggleOnScreenSolidObject object = new ToggleOnScreenSolidObject(
                100, 100, new SolidObjectParams(16, 8, 8));
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.useGameRules(GameRules.SONIC_3K);
        player.setWidth(20);
        player.setHeight(20);
        player.setAir(false);
        player.setXSpeed((short) 0x100);
        player.setCentreX((short) 85);
        player.setCentreY((short) 81);
        player.setAnimationId(5);
        player.getAnimationManager().update(0);

        manager.update(0, player, List.of(), 0, false, true, false);
        assertTrue(player.getPushing(), "the visible solid should own the native push latch");

        player.setDead(true);
        player.setAir(true);
        player.setPushing(false); // Kill_Character clears the player bit, not the object's.
        player.setAnimationId(0x18);
        manager.update(0, player, List.of(), 1, false, true, false);
        assertEquals(0x18, player.getAnimationId(), "visible dead-player check does not release the push");
        object.withinSolidContactBounds = false;
        manager.update(0, player, List.of(), 2, false, true, false);

        assertTrue(player.getDead());
        assertTrue(player.getAir());
        assertFalse(player.getPushing());
        assertEquals(0, player.getAnimationId(),
                "S3K offscreen SolidObject_TestClearPush writes Walk to anim");
        assertEquals(1, player.getAnimationManager().captureRewindState().lastAnimationId(),
                "the offscreen release writes Run to the adjacent prev_anim byte");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    public void sonic3kDyingSolidPushReleasesWhenTheVerticalBoundsMiss(boolean bypassesOffscreenGate) {
        var module = new Sonic3kGameModule();
        GameModuleRegistry.setCurrent(module);
        int objectY = 100;
        int halfHeight = 8;
        var object = new ProfileBackedSolidObject(100, objectY,
                SolidObjectParams.of(16, halfHeight, halfHeight),
                SolidRoutineProfile.fullSolid(false, true, bypassesOffscreenGate));
        var camera = new Camera(SonicConfigurationService.createStandalone());
        var services = new TestObjectServices().withGameModule(module).withCamera(camera);
        ObjectManager manager = buildManager(object, services);

        var player = new TestPlayableSprite((short) 0, (short) 0);
        player.useGameRules(GameRules.SONIC_3K);
        player.setWidth(20);
        player.setHeight(20);
        player.setAir(false);
        player.setXSpeed((short) 0x100);
        player.setCentreX((short) 85);
        player.setCentreY((short) 81);
        manager.update(0, player, List.of(), 0, false, true, false);
        assertTrue(manager.hasObjectPushingBit(player));

        // Kill_Character leaves the object's push bit set. Dying rejects the
        // overlapping solid, but a bounds miss reaches loc_1E0A2 first.
        player.setDead(true);
        player.setAir(true);
        player.setPushing(false);
        player.setAnimationId(0x18);
        int firstOverlappingY = objectY - halfHeight - player.getYRadius() - 4;
        player.setCentreX((short) 116); // SolidObject_cont includes the exact right edge.
        player.setCentreY((short) firstOverlappingY);
        manager.update(0, player, List.of(), 1, false, true, false);
        assertEquals(0x18, player.getAnimationId());
        assertTrue(manager.hasObjectPushingBit(player));

        player.setCentreY((short) (firstOverlappingY - 1));
        manager.update(0, player, List.of(), 2, false, true, false);
        assertFalse(manager.hasObjectPushingBit(player));
        assertEquals(0, player.getAnimationId());
        assertEquals(1, player.getAnimationManager().captureRewindState().lastAnimationId());
        assertEquals(firstOverlappingY - 1, player.getCentreY());
        assertTrue(player.getDead());
    }

    @Test
    public void sonic3kSolidPushReleasePreservesSpindashAnimation() {
        GameModuleRegistry.setCurrent(new Sonic3kGameModule());
        TestMultiPieceSolidObject object = new TestMultiPieceSolidObject(
                100, 100, new SolidObjectParams(16, 8, 8));
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.useGameRules(GameRules.SONIC_3K);
        player.setWidth(20);
        player.setHeight(20);
        player.setAir(false);
        player.setXSpeed((short) 0x100);
        player.setCentreX((short) 85);
        player.setCentreY((short) 81);
        SpriteAnimationSet animations = new SpriteAnimationSet();
        animations.addScript(9, new SpriteAnimationScript(0,
                List.of(0x09), SpriteAnimationEndAction.LOOP, 0));
        player.setAnimationSet(animations);
        player.setAnimationId(9);
        player.getAnimationManager().update(0);

        runObjectPass(manager, player);
        player.setCentreX((short) 40);
        runObjectPass(manager, player);

        assertEquals(9, player.getAnimationId(),
                "S3K loc_1E0A2 branches around the word write for Spindash");
        assertEquals(9, player.getAnimationManager().captureRewindState().lastAnimationId());
    }

    @Test
    public void sonic1ObjectPushLatchPublishesWhilePlayerPushIsPaired() {
        GameModuleRegistry.setCurrent(new Sonic1GameModule());
        TestMultiPieceSolidObject object = new TestMultiPieceSolidObject(
                100, 100, new SolidObjectParams(16, 8, 8));
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.useGameRules(GameRules.SONIC_1);
        player.setWidth(20);
        player.setHeight(20);
        player.setAir(false);
        player.setXSpeed((short) 0x100);
        player.setCentreX((short) 85);
        player.setCentreY((short) 81);
        SpriteAnimationSet animations = new SpriteAnimationSet();
        animations.addScript(5, new SpriteAnimationScript(0,
                List.of(0x01), SpriteAnimationEndAction.LOOP, 0));
        player.setAnimationSet(animations);
        player.setAnimationId(5);
        player.getAnimationManager().update(0);

        runObjectPass(manager, player);
        assertTrue(player.getPushing());
        player.setCentreX((short) 40);
        runObjectPass(manager, player);

        assertEquals(0, player.getAnimationId(),
                "The paired object/player Status_Push bits own S1 Solid_NoCollision");
        assertEquals(1, player.getAnimationManager().captureRewindState().lastAnimationId());
    }

    @Test
    public void sonic1PreviousObjectCheckpointPublishesAfterMovementClearsLivePush() {
        GameModuleRegistry.setCurrent(new Sonic1GameModule());
        ManualPushCheckpointObject object = new ManualPushCheckpointObject(100, 100, false);
        ObjectManager manager = buildManager(object);
        TestPlayableSprite player = createSonic1WalkPushPlayer();

        manager.update(0, player, List.of(), 0, false, true, false);
        assertTrue(player.getPushing());

        // MoveLeft/MoveRight can clear the live player bit before the later
        // object slot. The paired frame-start bit plus this object's previous
        // checkpoint remains the bounded native owner.
        player.captureOnObjectAtFrameStart();
        assertTrue(player.getPushingAtFrameStart());
        player.setPushing(false);
        player.setAnimationId(5);
        player.setCentreX((short) 40);
        manager.update(0, player, List.of(), 1, false, true, false);

        assertEquals(0, player.getAnimationId());
        assertEquals(1, player.getAnimationManager().captureRewindState().lastAnimationId());
    }

    @Test
    public void sonic1BatchedPreviousObjectPassPublishesAfterMovementClearsLivePush() {
        GameModuleRegistry.setCurrent(new Sonic1GameModule());
        TestMultiPieceSolidObject object = new TestMultiPieceSolidObject(
                100, 100, new SolidObjectParams(16, 8, 8));
        ObjectManager manager = buildManager(object);
        TestPlayableSprite player = createSonic1WalkPushPlayer();

        runObjectPass(manager, player);
        assertTrue(player.getPushing());

        // The legacy S1 UNIFIED post-movement resolver has no inline checkpoint
        // callback, but its per-object latch still represents the immediately
        // previous SolidObject pass. Pair it with frame-start Status_Push just as
        // the inline resolver does for Solid_NoCollision.
        player.captureOnObjectAtFrameStart();
        player.setPushing(false);
        player.setAnimationId(5);
        player.setCentreX((short) 40);
        runObjectPass(manager, player, true);

        assertFalse(player.getPushing());
        assertEquals(0, player.getAnimationId());
        assertEquals(1, player.getAnimationManager().captureRewindState().lastAnimationId());
    }

    @Test
    public void sonic1AirborneMonitorPushReleaseBypassesAnimationWord() {
        GameModuleRegistry.setCurrent(new Sonic1GameModule());
        SolidObjectParams params = new SolidObjectParams(0x1A, 0x0F, 0x10);
        TestMultiPieceSolidObject object = new ProfileBackedMultiPieceSolidObject(
                100, 100, params, SolidRoutineProfile.monitorSolid(0, false));
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.useGameRules(GameRules.SONIC_1);
        player.setWidth(20);
        player.setHeight(20);
        player.setAir(false);
        player.setXSpeed((short) 0x100);
        player.setCentreX((short) 75);
        player.setCentreY((short) 100);
        SpriteAnimationSet animations = new SpriteAnimationSet();
        animations.addScript(0, new SpriteAnimationScript(0,
                List.of(0x08, 0x09), SpriteAnimationEndAction.LOOP, 0));
        animations.addScript(5, new SpriteAnimationScript(0,
                List.of(0x01), SpriteAnimationEndAction.LOOP, 0));
        player.setAnimationSet(animations);
        player.setAnimationId(5);
        player.getAnimationManager().update(0);

        runObjectPass(manager, player);
        assertTrue(player.getPushing(), "Fixture should establish the monitor's native push latch");

        player.setAir(true);
        player.setCentreX((short) 40);
        runObjectPass(manager, player);

        assertFalse(player.getPushing());
        assertFalse(manager.hasObjectPushingBit(player));
        assertEquals(5, player.getAnimationId(),
                "Mon_Solid airborne release branches directly to stoppushing without writing Walk");
        assertEquals(5, player.getAnimationManager().captureRewindState().lastAnimationId());
    }

    @Test
    public void sonic1PersistentNativeLatchPublishesAfterSkippedSolidCheckpoint() {
        GameModuleRegistry.setCurrent(new Sonic1GameModule());
        ManualPushCheckpointObject object = new ManualPushCheckpointObject(100, 100, true);
        ObjectManager manager = buildManager(object);
        TestPlayableSprite player = createSonic1WalkPushPlayer();

        manager.update(0, player, List.of(), 0, false, true, false);
        assertTrue(player.getPushing());

        player.setPushing(false);
        player.setCentreX((short) 40);
        object.skipNextCheckpoint();
        manager.update(0, player, List.of(), 1, false, true, false);
        manager.update(0, player, List.of(), 2, false, true, false);

        assertEquals(0, player.getAnimationId());
        assertEquals(1, player.getAnimationManager().captureRewindState().lastAnimationId());
    }

    private static TestPlayableSprite createSonic1WalkPushPlayer() {
        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.useGameRules(GameRules.SONIC_1);
        player.setWidth(20);
        player.setHeight(20);
        player.setAir(false);
        player.setXSpeed((short) 0x100);
        player.setCentreX((short) 85);
        player.setCentreY((short) 81);
        SpriteAnimationSet animations = new SpriteAnimationSet();
        animations.addScript(0, new SpriteAnimationScript(0,
                List.of(0x08, 0x09), SpriteAnimationEndAction.LOOP, 0));
        animations.addScript(1, new SpriteAnimationScript(0,
                List.of(0x0A), SpriteAnimationEndAction.LOOP, 0));
        player.setAnimationSet(animations);
        player.setAnimationId(0);
        player.getAnimationManager().update(0);
        return player;
    }

    @Test
    public void earlierSlotMultiPiecePushSurvivesRiddenPieceShortcut() {
        SolidObjectParams params = new SolidObjectParams(16, 8, 8);
        SlotOrderedMultiPieceSolidObject object =
                new SlotOrderedMultiPieceSolidObject(80, 120, 100, params);
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.setWidth(20);
        player.setHeight(20);
        player.setAir(true);
        player.setYSpeed((short) 0x100);
        player.setCentreX((short) 120);
        player.setCentreY((short) 83);

        runObjectPass(manager, player);
        assertTrue(player.isOnObject());
        assertEquals(1, object.lastStandingPieceIndex);
        assertFalse(player.getPushing());

        object.setPieceX(0, 135);
        object.setPieceY(0, 96);
        player.setAir(false);
        player.setXSpeed((short) 0x100);
        player.setGSpeed((short) 0x100);

        runObjectPass(manager, player);

        assertTrue(object.piece0Contacted,
                "Earlier piece should contact before the ridden piece shortcut; player="
                        + player.getCentreX() + "," + player.getCentreY());
        assertTrue(object.piece0Pushed,
                "Earlier piece contact should push; standing=" + object.piece0Standing
                        + " side=" + object.piece0Side);
        assertTrue(player.getPushing(),
                "Earlier ROM-slot side push must survive the later ridden-piece shortcut");
        assertTrue(object.lastPushingState);
    }

    @Test
    public void airborneStaleMultiPieceRiderKeepsEarlierSiblingSidePush() {
        SolidObjectParams params = new SolidObjectParams(16, 8, 8);
        SlotOrderedMultiPieceSolidObject object =
                new SlotOrderedMultiPieceSolidObject(80, 120, 100, params);
        ObjectManager manager = buildManager(object);

        TestPlayableSprite sidekick = new TestPlayableSprite((short) 0, (short) 0);
        sidekick.setCpuControlled(true);
        sidekick.setWidth(20);
        sidekick.setHeight(20);
        sidekick.setAir(true);
        sidekick.setYSpeed((short) 0x100);
        sidekick.setCentreX((short) 120);
        sidekick.setCentreY((short) 83);

        runObjectPass(manager, sidekick);
        assertTrue(manager.isRidingObject(sidekick));
        assertEquals(1, object.lastStandingPieceIndex);

        object.setPieceX(0, 135);
        object.setPieceY(0, 96);
        sidekick.setAir(true);
        sidekick.setOnObject(false);
        sidekick.setXSpeed((short) 0x100);
        sidekick.setGSpeed((short) 0x100);

        runObjectPass(manager, sidekick);

        assertTrue(object.piece0Contacted,
                "ROM Obj70 sibling slots still run SolidObject_cont before the stale ridden tooth returns");
        assertTrue(object.piece0Side,
                "Earlier sibling contact should stay on the side-contact path while the ridden tooth clears d6");
        assertFalse(object.piece0Pushed,
                "Airborne SolidObject side correction moves the player but does not set Status_Push");
        assertFalse(sidekick.getCentreX() == 120,
                "The earlier sibling side correction must not be suppressed by a different piece's stale standing bit");
    }

    @Test
    public void multiPieceRiderCarryDoesNotReapplyNewLandingSnapOnSamePiece() {
        SolidObjectParams params = new SolidObjectParams(16, 8, 8);
        MutableMultiPieceSolidObject object = new MutableMultiPieceSolidObject(100, 100, params);
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.setWidth(20);
        player.setHeight(38);
        player.setAir(true);
        player.setYSpeed((short) 0x100);
        player.setCentreX((short) 100);
        player.setCentreY((short) (100 - params.groundHalfHeight() - player.getYRadius()));

        runObjectPass(manager, player);
        assertTrue(player.isOnObject());
        assertEquals(100 - params.groundHalfHeight() - player.getYRadius() - 1,
                player.getCentreY(),
                "Initial SolidObject_Landed contact includes the ROM subq #1 snap");

        object.setY(104);
        runObjectPass(manager, player);

        assertEquals(104 - params.groundHalfHeight() - player.getYRadius(),
                player.getCentreY(),
                "Continued multi-piece riding must use MvSonicOnPtfm and skip the same piece's new-landing snap");
    }

    @Test
    public void multiPieceSlopedSolidUsesSampledSurfaceForNewLanding() {
        SolidObjectParams params = new SolidObjectParams(16, 0, 0);
        TestSlopedMultiPieceSolidObject object = new TestSlopedMultiPieceSolidObject(100, 100, params);
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.setWidth(20);
        player.setHeight(20);
        player.setAir(true);
        player.setYSpeed((short) 0x100);
        player.setCentreX((short) 100);
        player.setCentreY((short) (100 - 8 - player.getYRadius() - 1));

        runObjectPass(manager, player);

        assertFalse(player.getAir(),
                "Multi-piece sloped solids must use SolidObjectTopSloped2 surfaceY = pieceY - sample");
        assertTrue(player.isOnObject());
        assertEquals(100 - 8 - player.getYRadius() - 1, player.getCentreY());
    }

    @Test
    public void cutsceneKnuxCnz2WallSidePushesPlayerBackToItsLeftFace() {
        // ROM: CutsceneKnux_CNZ2A init spawns ChildObjDat_66560 -> loc_62458, an
        // invisible SolidObjectFull2 wall (d1=$13, d2=$100) positioned at
        // parentX-$20 / parentY-$6C that stops Sonic before he reaches Knuckles
        // (docs/skdisasm/sonic3k.asm:129133, 129232, 135025).
        int wallCenterX = 0x1D00 - 0x20;
        int wallCenterY = 0x0280 - 0x6C;
        com.openggf.game.sonic3k.objects.CutsceneKnuxCnz2WallInstance wall =
                new com.openggf.game.sonic3k.objects.CutsceneKnuxCnz2WallInstance(
                        new ObjectSpawn(wallCenterX, wallCenterY, 0, 0, 0, false, 0), null);
        ObjectManager manager = buildManager(wall);
        // ROM: an object skips SolidObject on its first frame (obRender bit 7 not
        // yet set by DisplaySprite). Clear the engine's matching first-frame skip.
        wall.snapshotPreUpdatePosition();
        int halfWidth = wall.getSolidParams().halfWidth();

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.useGameRules(GameRules.SONIC_3K);
        player.setWidth(20);
        player.setHeight(38);
        player.setAir(false);
        player.setXSpeed((short) 0x100);
        player.setGSpeed((short) 0x100);
        // Running rightward into the wall's left face from a few pixels inside it,
        // at ground level (deep in the tall solid so this resolves as a side push).
        player.setCentreX((short) (wallCenterX - halfWidth + 6));
        player.setCentreY((short) 0x0280);

        runObjectPass(manager, player);

        assertTrue(player.getPushing(),
                "SolidObjectFull2 side contact must set the pushing flag");
        assertEquals(0, player.getXSpeed());
        assertEquals(0, player.getGSpeed());
        assertEquals(wallCenterX - halfWidth, player.getCentreX(),
                "SolidObject_cont shoves the player back to objX - d1; he cannot pass the wall");
    }

    @Test
    public void optedInFullSolidRightEdgeIsInclusiveLikeRomBhiCheck() {
        SolidObjectParams params = new SolidObjectParams(19, 14, 15);
        TestSolidObject object = new InclusiveRightEdgeSolidObject(100, 100, params);
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.setWidth(20);
        player.setHeight(38);
        player.setAir(false);
        player.setXSpeed((short) -0x100);
        player.setGSpeed((short) -0x100);
        player.setCentreX((short) (100 + params.halfWidth()));
        player.setCentreY((short) 100);

        runObjectPass(manager, player);

        assertTrue(player.getPushing(),
                "SolidObject_cont uses cmp/bhi, so relX == width*2 is still a side contact");
        assertEquals(100 + params.halfWidth(), player.getCentreX(),
                "Inclusive exact-edge contact has d0 == 0 in SolidObject_cont and must not shove X by 1px");
        assertEquals(0, player.getXSpeed());
        assertEquals(0, player.getGSpeed());
    }

    @Test
    public void cnzCylinderExactRightEdgeRetainsGroundPushWhileMovingAway() {
        CnzCylinderInstance cylinder = new CnzCylinderInstance(
                new ObjectSpawn(0x15C0, 0x04FF, 0x47, 0x45, 0, false, 0));
        ObjectManager manager = buildManager(cylinder);
        // SolidObjectFull_1P tests the object's render_flags bit 7 (loc_1DF88).
        AbstractObjectInstance.updateCameraBounds(0x1500, 0x0480, 0x1500 + 320, 0x0480 + 224, 0);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.useGameRules(GameRules.SONIC_3K);
        player.setWidth(20);
        player.setHeight(38);
        player.setAir(false);
        player.setXSpeed((short) 0x000C);
        player.setGSpeed((short) 0x000C);
        player.setCentreX((short) (0x15C0 + cylinder.getSolidParams().halfWidth()));
        player.setCentreY((short) 0x052C);

        runObjectPass(manager, player);

        assertTrue(player.getPushing(),
                "SolidObject_cont accepts relX == d1*2 and sets Status_Push for a grounded side contact");
        assertEquals(0x000C, player.getXSpeed(),
                "loc_1E042 preserves velocity when the rider is moving away from the cylinder");
        assertEquals(0x000C, player.getGSpeed());
        assertEquals(0x15C0 + cylinder.getSolidParams().halfWidth(), player.getCentreX(),
                "the exact edge has d0=0 and does not manufacture an X correction");
    }

    @Test
    public void zeroDistanceOnlyMotionHookPreservesExactEdgeWithoutChangingNonzeroCorrection() {
        SolidObjectParams params = new SolidObjectParams(19, 14, 15);
        TestSolidObject object = new ZeroDistanceMotionInclusiveRightEdgeSolidObject(100, 100, params);
        ObjectManager manager = buildManager(object);

        TestPlayableSprite exactEdge = new TestPlayableSprite((short) 0, (short) 0);
        exactEdge.setWidth(20);
        exactEdge.setHeight(38);
        exactEdge.setAir(false);
        exactEdge.setXSpeed((short) -0x100);
        exactEdge.setGSpeed((short) -0x100);
        exactEdge.setCentreX((short) (100 + params.halfWidth()));
        exactEdge.setSubpixelRaw(0x8000, 0);
        exactEdge.setCentreY((short) 100);

        runObjectPass(manager, exactEdge);

        assertTrue(exactEdge.getPushing());
        assertEquals(100 + params.halfWidth(), exactEdge.getCentreX());
        assertEquals(0x8000, exactEdge.getXSubpixelRaw(),
                "SolidObject_AtEdge d0=0 preserves the native x_pos low word");
        assertEquals(-0x100, exactEdge.getXSpeed());
        assertEquals(-0x100, exactEdge.getGSpeed());

        TestPlayableSprite nonzeroOverlap = new TestPlayableSprite((short) 0, (short) 0);
        nonzeroOverlap.setWidth(20);
        nonzeroOverlap.setHeight(38);
        nonzeroOverlap.setAir(false);
        nonzeroOverlap.setXSpeed((short) 0x100);
        nonzeroOverlap.setGSpeed((short) 0x100);
        nonzeroOverlap.setCentreX((short) (100 + params.halfWidth() - 1));
        nonzeroOverlap.setSubpixelRaw(0x8000, 0);
        nonzeroOverlap.setCentreY((short) 100);

        runObjectPass(manager, nonzeroOverlap);

        assertEquals(100 + params.halfWidth(), nonzeroOverlap.getCentreX());
        assertEquals(0, nonzeroOverlap.getXSubpixelRaw(),
                "The zero-distance-only hook must leave ordinary nonzero correction on the shared snap path");
        assertEquals(0x100, nonzeroOverlap.getXSpeed());
        assertEquals(0x100, nonzeroOverlap.getGSpeed());
    }

    @Test
    public void eggPrisonBodyExactLeftEdgeSetsGroundPushWithoutStoppingSpeed() {
        EggPrisonObjectInstance eggPrison = new EggPrisonObjectInstance(
                new ObjectSpawn(0x3202, 0x04C2, 0x3E, 0, 0, false, 0),
                "EggPrison");
        ObjectManager manager = buildManager(eggPrison);
        AbstractObjectInstance.updateCameraBounds(0x315C, 0x0427, 0x315C + 320, 0x0427 + 224, 0);
        eggPrison.snapshotPreUpdatePosition();

        TestPlayableSprite tails = new TestPlayableSprite((short) 0, (short) 0);
        tails.useGameRules(GameRules.SONIC_2);
        tails.setCpuControlled(true);
        // SolidObject skips an off-screen Sidekick (s2.asm:35023-35025).
        tails.setRenderFlagOnScreen(true);
        tails.setWidth(20);
        tails.setHeight(38);
        tails.setAir(false);
        tails.setXSpeed((short) 0x0018);
        tails.setGSpeed((short) 0x0018);
        tails.setCentreX((short) 0x31D7);
        tails.setCentreY((short) 0x04D4);

        runObjectPass(manager, tails);

        assertTrue(tails.getPushing(),
                "S2 SolidObject_AtEdge sets Status_Push for grounded exact-edge capsule body contact");
        assertEquals(0x0018, tails.getXSpeed() & 0xFFFF,
                "AtEdge uses d0 == 0, so SolidObject must not stop Tails's x_vel");
        assertEquals(0x0018, tails.getGSpeed() & 0xFFFF,
                "AtEdge uses d0 == 0, so SolidObject must not stop Tails's ground_vel");
    }

    @Test
    public void solidRoutineProfileSnapshotsInclusiveRightEdgeBeforeDelegatedHooks() {
        SolidObjectParams params = new SolidObjectParams(19, 14, 15);
        TestSolidObject object = new MutatingInclusiveRightEdgeSolidObject(100, 100, params);
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.setWidth(20);
        player.setHeight(38);
        player.setAir(false);
        player.setXSpeed((short) -0x100);
        player.setGSpeed((short) -0x100);
        player.setCentreX((short) (100 + params.halfWidth()));
        player.setCentreY((short) 100);

        runObjectPass(manager, player);

        assertTrue(player.getPushing(),
                "Solid routine profile should capture inclusive-right-edge policy before provider hooks mutate");
        assertEquals(0, player.getXSpeed());
        assertEquals(0, player.getGSpeed());
    }

    @Test
    public void solidRoutineProfileControlsMonitorSolidityInContactResolution() {
        SolidObjectParams params = new SolidObjectParams(14, 14, 14);
        TestSolidObject object = new ProfileBackedSolidObject(
                100, 100, params, solidProfile(
                        SolidRoutineKind.MONITOR_SOLID,
                        false,
                        true,
                        0,
                        false,
                        false,
                        true,
                        false,
                        false,
                        false,
                        false,
                        true,
                        false,
                        false));
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.setWidth(28);
        player.setHeight(38);
        player.setAir(true);
        player.setRolling(true);
        player.setYSpeed((short) 0x100);
        player.setCentreX((short) 100);
        int maxTop = params.airHalfHeight() + player.getYRadius();
        player.setCentreY((short) (100 - 4 - maxTop + 8));

        runObjectPass(manager, player);

        assertTrue(player.getAir(),
                "Rolling downward monitor contact is delegated to touch response, not full-solid landing");
        assertFalse(player.isOnObject());
    }

    @Test
    public void solidRoutineProfileControlsTopOnlySideClassification() {
        SolidObjectParams params = new SolidObjectParams(16, 8, 8);
        TestSolidObject object = new ProfileBackedSolidObject(
                100, 100, params, solidProfile(
                        SolidRoutineKind.TOP_SOLID_ONLY,
                        true,
                        false,
                        0,
                        false,
                        true,
                        true,
                        false,
                        false,
                        false,
                        false,
                        true,
                        false,
                        false));
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.setWidth(20);
        player.setHeight(20);
        player.setAir(false);
        player.setXSpeed((short) 0x100);
        player.setCentreX((short) 85);
        player.setCentreY((short) 81);

        runObjectPass(manager, player);

        assertFalse(player.getPushing(),
                "Profile top-only policy must suppress full-solid side pushing even if provider hook disagrees");
    }

    @Test
    public void solidRoutineProfileControlsForceAirOnRideExit() {
        SolidObjectParams params = new SolidObjectParams(16, 8, 8);
        TestSolidObject object = new ProfileBackedSolidObject(
                100, 100, params, solidProfile(
                        SolidRoutineKind.FULL_SOLID,
                        false,
                        false,
                        0,
                        false,
                        true,
                        true,
                        false,
                        false,
                        false,
                        false,
                        false,
                        false,
                        false));
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.setWidth(20);
        player.setHeight(20);
        player.setCentreX((short) 100);
        player.setCentreY((short) (100 - params.groundHalfHeight() - player.getYRadius()));
        player.setYSpeed((short) 0);
        player.setAir(true);

        runObjectPass(manager, player);
        assertTrue(player.isOnObject());
        assertFalse(player.getAir());

        player.setCentreX((short) (100 + params.halfWidth()));

        runObjectPass(manager, player);

        assertFalse(player.isOnObject());
        assertFalse(player.getAir(),
                "Profile forceAirOnRideExit=false should win over the provider hook default");
    }

    @Test
    public void groundedBottomSquashProfileAppliesBeforeVerticalSpeedTest() {
        for (boolean alwaysSquashes : new boolean[] {false, true}) {
            TestSolidObject object = new TestSolidObject(100, 100, new SolidObjectParams(32, 8, 8)) {
                @Override public boolean groundedBottomContactAlwaysSquashes() { return alwaysSquashes; }
            };
            TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
            player.useGameRules(GameRules.SONIC_2);
            player.setWidth(20);
            player.setHeight(20);
            player.setAir(false);
            player.setYSpeed((short) 0x100);
            player.setCentreX((short) 100);
            player.setCentreY((short) 119);
            runObjectPass(buildManager(object), player);
            assertEquals(alwaysSquashes, player.getDead(),
                    "the patched falling pillar enters squash even at positive y_vel");
        }
    }

    @Test
    public void upwardBottomCollisionPreservesGroundSpeed() {
        SolidObjectParams params = new SolidObjectParams(16, 8, 8);
        TestSolidObject object = new TestSolidObject(100, 100, params);
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.useGameRules(GameRules.SONIC_2);
        player.setWidth(20);
        player.setHeight(20);
        player.setAir(true);
        player.setYSpeed((short) -0x400);
        player.setGSpeed((short) 0x0B54);
        player.setCentreX((short) 100);
        player.setCentreY((short) 119);

        runObjectPass(manager, player);

        assertEquals(0x0B54, player.getGSpeed() & 0xFFFF);
        assertEquals(0, player.getYSpeed());
        assertTrue(player.getAir());
        assertFalse(player.isOnObject());
    }

    @Test
    public void upwardBottomCollisionCanClearGroundSpeedPerGameRules() {
        SolidObjectParams params = new SolidObjectParams(16, 8, 8);
        TestSolidObject object = new TestSolidObject(100, 100, params);
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.useGameRules(GameRules.SONIC_3K);
        player.setWidth(20);
        player.setHeight(20);
        player.setAir(true);
        player.setYSpeed((short) -0x400);
        player.setGSpeed((short) 0x0813);
        player.setCentreX((short) 100);
        player.setCentreY((short) 119);

        runObjectPass(manager, player);

        assertEquals(0, player.getGSpeed());
        assertEquals(0, player.getYSpeed());
        assertTrue(player.getAir());
        assertFalse(player.isOnObject());
    }

    @Test
    public void groundedWallModeBottomCollisionPreservesGroundSpeed() {
        SolidObjectParams params = new SolidObjectParams(0x1B, 0x10, 0x11);
        TestSolidObject object = new TestSolidObject(100, 100, params);
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.useGameRules(GameRules.SONIC_3K);
        player.setWidth(28);
        player.setHeight(38);
        player.setAir(false);
        player.setRolling(true);
        player.setGroundMode(com.openggf.game.GroundMode.RIGHTWALL);
        player.setAngle((byte) 0xC0);
        player.setYSpeed((short) -0x0351);
        player.setGSpeed((short) 0x0351);
        player.setCentreX((short) 101);
        player.setCentreY((short) 129);

        runObjectPass(manager, player);

        assertEquals(0, player.getYSpeed());
        assertEquals(0x0351, player.getGSpeed() & 0xFFFF);
        assertFalse(player.getAir());
    }

    @Test
    public void sonic1RollingAirborneFullSolidIgnoresUndersideAtCurrentRadiusBoundary() {
        SolidObjectParams params = new SolidObjectParams(0x2B, 0x48, 0x49);
        TestSolidObject object = new TestSolidObject(100, 100, params);
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.useGameRules(GameRules.SONIC_1);
        player.setWidth(28);
        player.setHeight(38);
        player.setAir(true);
        player.setRolling(true);
        player.setYSpeed((short) -0x00F0);
        player.setCentreX((short) 100);
        // S1 SolidObject uses the player's CURRENT obHeight for the full-rect overlap.
        // At deltaY = airHalfHeight + rollingYRadius, ROM remains just outside the box.
        player.setCentreY((short) (100 + params.airHalfHeight() + player.getYRadius()));

        runObjectPass(manager, player);

        assertEquals(-0x00F0, player.getYSpeed(),
                "Rolling airborne full-solid overlap should not use standing radius for the underside check");
        assertEquals(100 + params.airHalfHeight() + 14, player.getCentreY());
        assertTrue(player.getAir());
        assertFalse(player.isOnObject());
    }

    @Test
    public void sonic3kRollingAirborneFullSolidUsesTallerUndersideOverlapWindow() {
        SolidObjectParams params = new SolidObjectParams(0x1B, 8, 0x10);
        TestSolidObject object = new TestSolidObject(100, 100, params);
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.useGameRules(GameRules.SONIC_3K);
        player.setWidth(28);
        player.setHeight(38);
        player.setAir(true);
        player.setRolling(true);
        player.setYSpeed((short) -0x00F0);
        player.setGSpeed((short) 0x0813);
        player.setCentreX((short) 100);
        // This is the AIZ spring-style boundary: current-radius-only overlap misses it,
        // but the taller S2/S3K underside box should still resolve the bottom hit.
        player.setCentreY((short) (100 + params.airHalfHeight() + player.getYRadius()));

        runObjectPass(manager, player);

        assertEquals(0, player.getYSpeed());
        assertEquals(0, player.getGSpeed());
        assertEquals(100 + params.airHalfHeight() + player.getStandYRadius(), player.getCentreY());
        assertTrue(player.getAir());
        assertFalse(player.isOnObject());
    }

    @Test
    public void sonic3kAirborneFullSolidSeparatesZeroVelocityBottomOverlap() {
        SolidObjectParams params = new SolidObjectParams(0x1B, 0x40, 0x40);
        TestSolidObject object = new TestSolidObject(100, 100, params);
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.useGameRules(GameRules.SONIC_3K);
        player.setWidth(28);
        player.setHeight(38);
        player.setAir(true);
        player.setRolling(true);
        player.setYSpeed((short) 0);
        player.setGSpeed((short) 0x0123);
        player.setCentreX((short) 100);
        player.setCentreY((short) 176);

        runObjectPass(manager, player);

        assertEquals(183, player.getCentreY(),
                "S3K loc_1E0E0 separates an airborne bottom overlap even when y_vel is zero");
        assertEquals(0, player.getYSpeed());
        assertEquals(0, player.getGSpeed());
        assertTrue(player.getAir());
        assertFalse(player.isOnObject());
    }

    @Test
    public void testSonic1TopSolidEdgeLandingZoneRejectionAndAcceptance() {
        GameModule previous = GameModuleRegistry.getCurrent();
        GameModuleRegistry.setCurrent(new Sonic1GameModule());
        try {
            SolidObjectParams params = new SolidObjectParams(32, 8, 8);
            TestSolidObject object = new TestSolidObject(100, 100, params, true);
            ObjectManager manager = buildManager(object);

            // S1 PlatformObject lands on the caller's d1 directly (obActWid is the
            // platform's own half-width, _incObj/sub PlatformObject & SlopeObject.asm);
            // the -$B narrowing exists only in full-solid Solid_Landed. A player just
            // OUTSIDE the collision edge (X = 100 - 32 - 5 = 63) must be rejected.
            TestPlayableSprite playerOutside = new TestPlayableSprite((short) 0, (short) 0);
            playerOutside.setWidth(20);
            playerOutside.setHeight(20);
            playerOutside.setAir(true);
            playerOutside.setYSpeed((short) 0x100);
            int maxTop = params.groundHalfHeight() + playerOutside.getYRadius();
            int targetDistY = 10;
            int centreY = 100 - 4 - maxTop + targetDistY;
            playerOutside.setCentreX((short) (100 - params.halfWidth() - 5)); // X = 63
            playerOutside.setCentreY((short) centreY);

            runObjectPass(manager, playerOutside);

            assertFalse(playerOutside.isOnObject());
            assertTrue(playerOutside.getAir());

            // Player at 5px inside the platform's own half-width (X = 100 - 32 + 5 = 73)
            // is INSIDE the top-solid landing zone. Landing must succeed.
            int landingHalfWidth = params.halfWidth();
            TestPlayableSprite playerInside = new TestPlayableSprite((short) 0, (short) 0);
            playerInside.setWidth(20);
            playerInside.setHeight(20);
            playerInside.setAir(true);
            playerInside.setYSpeed((short) 0x100);
            playerInside.setCentreX((short) (100 - landingHalfWidth + 5)); // X = 84
            playerInside.setCentreY((short) centreY);

            runObjectPass(manager, playerInside);

            assertTrue(playerInside.isOnObject());
            assertFalse(playerInside.getAir());
        } finally {
            GameModuleRegistry.setCurrent(previous);
        }
    }

    @Test
    public void s3kLrzBridgeAndSszPlatformRejectZeroDistanceButLandInside() {
        for (boolean lrz : new boolean[] {true, false}) {
            for (int overlap : new int[] {0, 1, 16, 17}) {
                ObjectSpawn spawn = new ObjectSpawn(100, 100, 0, 0, 0, false, 0);
                AbstractObjectInstance object = lrz
                        ? new LrzCollapsingBridgeInstance(spawn)
                        : new com.openggf.game.sonic3k.objects.SszFloatingPlatformObjectInstance(spawn);
                ObjectManager manager = buildManager(object);
                object.snapshotPreUpdatePosition();
                SolidObjectParams params = ((SolidObjectProvider) object).getSolidParams();
                TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
                player.useGameRules(GameRules.SONIC_3K);
                player.setWidth(20);
                player.setHeight(38);
                player.setAir(true);
                player.setYSpeed((short) 0x100);
                player.setCentreX((short) 100);
                int y = 100 - 4 - params.groundHalfHeight() - player.getYRadius() + overlap;
                player.setCentreY((short) y);
                player.resetPositionHistory();

                runObjectPass(manager, player);

                String context = object.getClass().getSimpleName() + " overlap=" + overlap;
                boolean lands = overlap >= 1 && overlap <= 16;
                assertEquals(lands, player.isOnObject(), context);
                assertEquals(!lands, player.getAir(), context);
                assertEquals(lands ? 0 : 0x100, player.getYSpeed(), context);
                if (!lands) assertEquals(y, player.getCentreY(), context);
            }
        }
    }

    @Test
    void lrzSlabSkipsOnlyTheCollapsePassAndResolvesBeforeFinalRelease() {
        GameModuleRegistry.setCurrent(new Sonic3kGameModule());
        var slab = new LrzCollapsingBridgeInstance(new ObjectSpawn(100, 100, 0, 0, 0, false, 0));
        var manager = buildManager(slab);
        var main = topWindowPlayer();
        var tails = topWindowPlayer();
        List<Integer> sounds = new ArrayList<>();
        slab.setServices(new StubObjectServices() {
            @Override public ObjectManager objectManager() { return manager; }
            @Override public void playSfx(int soundId) { sounds.add(soundId); }
            @Override public SolidExecutionRegistry solidExecutionRegistry() {
                return manager.getObjectServices().solidExecutionRegistry();
            }
        }.withPlayerQuery(new ObjectPlayerQuery(() -> main, () -> List.of(tails))));
        int landingY = 100 - slab.getSolidParams().groundHalfHeight() - main.getYRadius();
        main.setCentreY((short) 0);
        tails.setCentreY((short) landingY);
        for (int frame = 0; frame < 10; frame++) {
            manager.update(0, main, List.of(tails), frame, false, true, true);
        }
        assertTrue(manager.hasObjectStandingBit(tails, slab));
        main.setCentreY((short) landingY);

        manager.update(0, main, List.of(tails), 10, false, true, true);

        assertTrue(slab.usesCustomOutOfRangeCheck(), "collapse routine is active");
        assertTrue(manager.isRidingObject(tails, slab));
        assertTrue(manager.hasObjectStandingBit(tails, slab));
        assertTrue(main.getAir(), "collapse allocation returns before SolidObjectTop");
        assertEquals(0x100, main.getYSpeed());
        assertEquals(List.of(Sonic3kSfx.COLLAPSE.id), sounds);

        manager.update(0, main, List.of(tails), 11, false, true, true);

        assertTrue(manager.isRidingObject(main, slab));
        main.setAir(true);
        main.setCentreY((short) 0);
        for (int frame = 12; frame < 52; frame++) {
            manager.update(0, main, List.of(tails), frame, false, true, true);
        }
        assertFalse(manager.hasObjectStandingBit(main, slab));
        assertTrue(manager.isRidingObject(tails, slab));
        main.setCentreY((short) landingY);
        main.setYSpeed((short) 0x100);

        manager.update(0, main, List.of(tails), 52, false, true, true);

        assertTrue(slab.isDestroyed());
        assertEquals(0, main.getYSpeed(), "the final SolidObjectTop seats P1 before releasing him");
        assertFalse(main.isOnObject());
        assertFalse(tails.isOnObject());
        assertTrue(main.getAir());
        assertTrue(tails.getAir());
        assertEquals(List.of(Sonic3kSfx.COLLAPSE.id), sounds);
    }

    @Test
    public void s3kFlatTopWindowUsesRomD3RatherThanPlayerCollisionModel() {
        for (GameRules rules : List.of(GameRules.SONIC_1, GameRules.SONIC_2, GameRules.SONIC_3K)) {
            for (int overlap : new int[] {0, 1, 16, 17}) {
                ObjectSpawn spawn = new ObjectSpawn(100, 100, 0, 0, 0, false, 0);
                var object = new com.openggf.game.sonic3k.objects.CnzRisingPlatformInstance(spawn);
                ObjectManager manager = buildManager(object);
                object.snapshotPreUpdatePosition();
                TestPlayableSprite player = topWindowPlayer();
                player.useGameRules(rules);
                // loc_31BD2 (sonic3k.asm:67184-67188): d3=$11, not height_pixels=$10.
                int y = 100 - 0x11 - player.getYRadius() - 4 + overlap;
                player.setCentreY((short) y);
                player.resetPositionHistory();

                runObjectPass(manager, player);

                assertTopWindowResult(player, overlap, y);
            }
        }
    }

    @Test
    public void s3kTopLandingKeepsTheLiveRadiusUnlessRolling() {
        for (boolean rolling : new boolean[] {false, true}) {
            var object = new com.openggf.game.sonic3k.objects.CnzRisingPlatformInstance(
                    new ObjectSpawn(100, 100, 0, 0, 0, false, 0));
            ObjectManager manager = buildManager(object);
            object.snapshotPreUpdatePosition();
            TestPlayableSprite player = topWindowPlayer();
            int standRadius = player.getYRadius();
            // Knuckles keeps the $A glide radius while climbing; a roll uses $E.
            int liveRadius = rolling ? 0xE : 0xA;
            if (rolling) player.setRolling(true);
            player.applyCustomRadii(rolling ? 7 : 0xA, liveRadius);
            int y = 100 - 0x11 - liveRadius - 4 + 8;
            player.setCentreY((short) y);
            player.resetPositionHistory();

            runObjectPass(manager, player);

            assertTrue(player.isOnObject(), "rolling=" + rolling);
            assertEquals(standRadius, player.getYRadius(), "Player_TouchFloor restores the default radius");
            // loc_1E45A (sonic3k.asm:42044-42062) snaps with the live radius;
            // Knux_TouchFloor (32869-32894) moves y only under Status_Roll.
            int expected = 100 - 0x11 - (rolling ? standRadius : liveRadius) - 1;
            assertEquals(expected, player.getCentreY(), "rolling=" + rolling);
        }
    }

    @Test
    public void s3kFlatTopWindowMirrorsTheNativeReverseEntry() {
        GameModuleRegistry.setCurrent(new Sonic3kGameModule());
        com.openggf.game.GameServices.gameState().setReverseGravityActive(true);
        for (int overlap : new int[] {0, 1, 16, 17}) {
            var object = new com.openggf.game.sonic3k.objects.CnzRisingPlatformInstance(
                    new ObjectSpawn(100, 100, 0, 0, 0, false, 0));
            ObjectManager manager = buildManager(object);
            object.snapshotPreUpdatePosition();
            TestPlayableSprite player = topWindowPlayer();
            int radius = player.getYRadius();
            // loc_1E4D6 (sonic3k.asm:42093-42112): mirrored feet, same -16..-1 gate.
            int y = 100 + 0x11 + radius + 4 - overlap;
            player.setCentreY((short) y);
            player.resetPositionHistory();

            runObjectPass(manager, player);

            assertTopWindowResult(player, overlap, y);
            if (overlap >= 1 && overlap <= 16) {
                assertEquals(100 + 0x11 + radius, player.getCentreY());
            }
        }
    }

    @Test
    public void s3kReverseGravityRollingObjectLandingMirrorsTheRadiusDelta() {
        GameModuleRegistry.setCurrent(new Sonic3kGameModule());
        com.openggf.game.GameServices.gameState().setReverseGravityActive(true);
        SolidObjectParams params = new SolidObjectParams(16, 8, 8);
        int[] landed = new int[2];
        for (int rolling = 0; rolling < 2; rolling++) {
            TestSolidObject object = new TestSolidObject(100, 100, params);
            ObjectManager manager = buildManager(object);
            TestPlayableSprite player = topWindowPlayer();
            player.setRolling(rolling == 1);
            int radius = player.getYRadius();
            // Mirrored arrival from below, two pixels inside the surface.
            player.setCentreY((short) (100 + params.groundHalfHeight() + radius - 2));
            player.resetPositionHistory();

            runObjectPass(manager, player);

            assertTrue(player.isOnObject(), "rolling=" + rolling);
            assertFalse(player.getRolling(), "rolling=" + rolling);
            landed[rolling] = player.getCentreY();
        }
        // Player_TouchFloor (sonic3k.asm:24388-24392) negates the old-minus-standing
        // y_radius word under Reverse_gravity_flag, as Tails_TouchFloor does
        // (sonic3k.asm:29181-29185), so the unrolled body keeps its feet on the
        // same mirrored surface.
        assertEquals(landed[0], landed[1],
                "a rolling arrival unrolls toward the mirrored surface");
    }

    @Test
    public void s3kSlopedTopWindowUsesRawSurfaceIndependentOfBodyHeight() {
        for (int nativeSample : new int[] {0, -28}) {
            // AIZFlippingBridge_ArcHeights (sonic3k.asm:59061-59065) starts at -$1C.
            byte[] samples = nativeSample == 0 ? new byte[16]
                    : new com.openggf.game.sonic3k.objects.AizFlippingBridgeObjectInstance(
                            new ObjectSpawn(100, 100, 0, 0, 0, false, 0)).getSlopeData();
            for (int overlap : new int[] {0, 1, 16, 17}) {
                var object = new S3kSlopedTopProbe(samples);
                ObjectManager manager = buildManager(object);
                TestPlayableSprite player = topWindowPlayer();
                // SolidObjCheckSloped2 (sonic3k.asm:42133-42142): raw signed surface.
                int y = 100 - nativeSample - player.getYRadius() - 4 + overlap;
                player.setCentreY((short) y);
                player.resetPositionHistory();

                runObjectPass(manager, player);

                assertTopWindowResult(player, overlap, y);
            }
        }
    }

    private TestPlayableSprite topWindowPlayer() {
        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.useGameRules(GameRules.SONIC_3K);
        player.setWidth(20);
        player.setHeight(38);
        player.setCentreX((short) 100);
        player.setAir(true);
        player.setYSpeed((short) 0x100);
        return player;
    }

    private void assertTopWindowResult(TestPlayableSprite player, int overlap, int originalY) {
        boolean lands = overlap >= 1 && overlap <= 16;
        String context = "ROM top overlap=" + overlap;
        assertEquals(lands, player.isOnObject(), context);
        assertEquals(!lands, player.getAir(), context);
        assertEquals(lands ? 0 : 0x100, player.getYSpeed(), context);
        if (!lands) assertEquals(originalY, player.getCentreY(), context);
    }

    private static final class S3kSlopedTopProbe extends TestSolidObject
            implements com.openggf.game.sonic3k.S3kSlopedTopSolidProvider {
        private final byte[] samples;
        private S3kSlopedTopProbe(byte[] samples) {
            super(100, 100, SolidObjectParams.of(16, 30, 31), true);
            this.samples = samples;
        }
        @Override public byte[] getSlopeData() { return samples; }
        @Override public boolean isSlopeFlipped() { return false; }
    }

    @Test
    public void cnzTrapDoorSolidObjectTopRejectsExactSurfaceBoundaryAndLandsOnePixelInside() {
        ObjectSpawn spawn = new ObjectSpawn(100, 100, 0x44, 0, 0, false, 0);
        CnzTrapDoorInstance object = new CnzTrapDoorInstance(spawn);
        ObjectManager manager = buildManager(object);
        object.snapshotPreUpdatePosition();
        SolidObjectParams params = object.getSolidParams();

        TestPlayableSprite exactBoundary = new TestPlayableSprite((short) 0, (short) 0);
        exactBoundary.useGameRules(GameRules.SONIC_3K);
        exactBoundary.setWidth(20);
        exactBoundary.setHeight(38);
        exactBoundary.setAir(true);
        exactBoundary.setYSpeed((short) 0x100);
        exactBoundary.setCentreX((short) 100);
        int maxTop = params.groundHalfHeight() + exactBoundary.getYRadius();
        exactBoundary.setCentreY((short) (100 - 4 - maxTop));
        exactBoundary.resetPositionHistory();

        runObjectPass(manager, exactBoundary);

        assertFalse(exactBoundary.isOnObject(),
                "loc_1E45A (sonic3k.asm:42044-42055) rejects zero via unsigned cmpi/blo");
        assertTrue(exactBoundary.getAir());
        assertEquals(0x100, exactBoundary.getYSpeed());
        assertEquals(100 - 4 - maxTop, exactBoundary.getCentreY());

        TestPlayableSprite insideBoundary = new TestPlayableSprite((short) 0, (short) 0);
        insideBoundary.useGameRules(GameRules.SONIC_3K);
        insideBoundary.setWidth(20);
        insideBoundary.setHeight(38);
        insideBoundary.setAir(true);
        insideBoundary.setYSpeed((short) 0x100);
        insideBoundary.setCentreX((short) 100);
        insideBoundary.setCentreY((short) (100 - 4 - maxTop + 1));
        insideBoundary.resetPositionHistory();

        runObjectPass(manager, insideBoundary);

        assertTrue(insideBoundary.isOnObject());
        assertFalse(insideBoundary.getAir());
        assertEquals(0, insideBoundary.getYSpeed());
        assertEquals(100 - params.groundHalfHeight() - insideBoundary.getYRadius() - 1,
                insideBoundary.getCentreY());
    }

    @Test
    public void cnzTrapDoorRejectsTheExactSurfaceNewLanding() {
        ObjectSpawn spawn = new ObjectSpawn(0x1560, 0x0284, 0x44, 0, 0, false, 0);
        CnzTrapDoorInstance object = new CnzTrapDoorInstance(spawn);
        ObjectManager manager = buildManager(object);
        // Advance past the constructor's no-contact frame, like the object loop.
        object.snapshotPreUpdatePosition();

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.useGameRules(GameRules.SONIC_3K);
        player.setWidth(20);
        player.setHeight(38);
        player.setAir(true);
        player.setYSpeed((short) 0x07A8);
        player.setCentreX((short) 0x1566);
        player.setCentreY((short) 0x0264);

        runObjectPass(manager, player);

        assertTrue(player.getAir(),
                "CNZ f9801: y $264 + y_radius $13 + 4 meets the door's top ($284 - 9) exactly; "
                        + "loc_1E45A's cmpi.w #-$10,d0 / blo returns on d0=0 "
                        + "(sonic3k.asm:42044-42053)");
        assertFalse(player.isOnObject());
        assertEquals(0x07A8, player.getYSpeed() & 0xFFFF);
        assertEquals(0x0264, player.getCentreY() & 0xFFFF);
    }

    @Test
    public void cnzTrapDoorSamplesCurrentPlayerPositionWithNativeUnsignedWindow() {
        CnzTrapDoorInstance object = new CnzTrapDoorInstance(
                new ObjectSpawn(100, 100, 0x44, 0, 0, false, 0));
        ObjectManager manager = buildManager(object);
        // Advance past the constructor's no-contact frame, like the object loop.
        object.snapshotPreUpdatePosition();
        TestPlayableSprite player = topWindowPlayer();
        int zeroY = 100 - object.getSolidParams().groundHalfHeight() - player.getYRadius() - 4;
        player.setCentreY((short) zeroY);
        player.resetPositionHistory();
        player.setCentreY((short) (zeroY + 1));

        runObjectPass(manager, player);

        // loc_31CCA (sonic3k.asm:67262-67270) -> loc_1E45A (sonic3k.asm:42038-42063)
        // reads current y_pos, not the previous zero-distance position.
        assertFalse(player.getAir());
        assertTrue(player.isOnObject());
        assertEquals(0, player.getYSpeed());
    }

    @Test
    public void aizTransitionFloorDelaysSonicExactBoundaryWhileAllowingInsideLanding() {
        AizTransitionFloorObjectInstance floor = new AizTransitionFloorObjectInstance();
        ObjectManager manager = buildManager(floor);
        SolidObjectParams params = floor.getSolidParams();

        TestPlayableSprite sonic = new TestPlayableSprite((short) 0, (short) 0);
        sonic.useGameRules(GameRules.SONIC_3K);
        sonic.setWidth(20);
        sonic.setHeight(38);
        sonic.setAir(false);
        sonic.setYSpeed((short) 0);
        sonic.setCentreX((short) floor.getX());
        int exactBoundaryY = floor.getY() - 4 - params.airHalfHeight() - sonic.getYRadius();
        sonic.setCentreY((short) exactBoundaryY);
        // The trace-backed high fixed-point phase consumes 20 zero-distance passes;
        // the low phase consumes 21 (697588939, sonic3k.asm:104823-104836,41682-42055).
        sonic.setSubpixelRaw(0, 0xF700);

        TestPlayableSprite sidekick = new TestPlayableSprite((short) 0, (short) 0);
        sidekick.useGameRules(GameRules.SONIC_3K);
        sidekick.setWidth(20);
        sidekick.setHeight(38);
        sidekick.setAir(false);
        sidekick.setYSpeed((short) 0);
        sidekick.setCentreX((short) floor.getX());
        sidekick.setCentreY((short) (exactBoundaryY + 3));

        for (int i = 0; i < 20; i++) {
            manager.processImmediateInlineSolidCheckpoint(floor, sonic, List.of(sidekick));
            assertFalse(sonic.isOnObject(),
                    "AIZ transition floor exact-boundary checks reject during the fire-refresh window");
            assertEquals(exactBoundaryY, sonic.getCentreY());
            assertTrue(sidekick.isOnObject(),
                    "Inside-boundary landings still follow SolidObjectTop first landing");
        }

        manager.processImmediateInlineSolidCheckpoint(floor, sonic, List.of(sidekick));

        assertTrue(sonic.isOnObject(),
                "AIZ transition floor accepts Sonic after the refresh window reaches SolidObjectTop landing");
        assertEquals(exactBoundaryY + 3, sonic.getCentreY(),
                "SolidObjectTop first landing applies y_pos += d0 + 3 (sonic3k.asm:42013-42015)");
    }

    @Test
    public void testNarrowTopLandingWidthRejectsOuterEdgeStanding() {
        SolidObjectParams params = new SolidObjectParams(0x2B, 0x60, 0x61);
        TestSolidObject object = new TestSolidObject(100, 100, params, false, 0x20);
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.setWidth(20);
        player.setHeight(20);
        player.setAir(true);
        player.setYSpeed((short) 0x100);

        // Inside collision width ($2B), but outside standable width ($20).
        player.setCentreX((short) (100 + 0x28));
        int maxTop = params.groundHalfHeight() + player.getYRadius();
        player.setCentreY((short) (100 - 4 - maxTop + 8));

        runObjectPass(manager, player);

        assertFalse(player.isOnObject());
        assertTrue(player.getAir());
    }

    @Test
    public void testTopSolidCanOptIntoFullCollisionLandingWidth() {
        GameModule previous = GameModuleRegistry.getCurrent();
        GameModuleRegistry.setCurrent(new Sonic1GameModule());
        try {
            SolidObjectParams params = new SolidObjectParams(0x28, 8, 8);
            TestSolidObject object = new TestSolidObject(100, 100, params, true, null, true);
            ObjectManager manager = buildManager(object);

            TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
            player.setWidth(20);
            player.setHeight(20);
            player.setAir(true);
            player.setYSpeed((short) 0x100);
            player.setCentreX((short) (100 - 35));
            int maxTop = params.groundHalfHeight() + player.getYRadius();
            player.setCentreY((short) (100 - 4 - maxTop + 10));

            runObjectPass(manager, player);

            assertTrue(player.isOnObject());
            assertFalse(player.getAir());
        } finally {
            GameModuleRegistry.setCurrent(previous);
        }
    }

    @Test
    public void testNarrowTopLandingWidthStillAllowsCenterStanding() {
        SolidObjectParams params = new SolidObjectParams(0x2B, 0x60, 0x61);
        TestSolidObject object = new TestSolidObject(100, 100, params, false, 0x20);
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.setWidth(20);
        player.setHeight(20);
        player.setAir(true);
        player.setYSpeed((short) 0x100);

        player.setCentreX((short) (100 + 0x18));
        int maxTop = params.groundHalfHeight() + player.getYRadius();
        player.setCentreY((short) (100 - 4 - maxTop + 8));

        runObjectPass(manager, player);

        assertTrue(player.isOnObject());
        assertFalse(player.getAir());
    }

    @Test
    public void testRidingStatePersistsWhileInsideCollisionWidth() {
        SolidObjectParams params = new SolidObjectParams(0x2B, 0x60, 0x61);
        TestSolidObject object = new TestSolidObject(100, 100, params, false, 0x20);
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.setWidth(20);
        player.setHeight(20);
        player.setAir(true);
        player.setYSpeed((short) 0x100);

        int maxTop = params.groundHalfHeight() + player.getYRadius();

        // Land first to establish riding state.
        player.setCentreX((short) (100 + 0x10));
        player.setCentreY((short) (100 - 4 - maxTop + 8));
        runObjectPass(manager, player);
        assertTrue(manager.isRidingObject(player));

        // Move to X that is still inside the full collision width but outside the
        // narrower top-standing width. ExitPlatform-style continuation should keep
        // the player riding until they actually leave the object's collision box.
        player.setCentreX((short) (100 + 0x28));
        runObjectPass(manager, player);

        assertTrue(manager.isRidingObject(player));
    }

    @Test
    public void inlineCheckpointAirborneStaleStandingBitDoesNotRelandSameObject() {
        SolidObjectParams params = new SolidObjectParams(0x2B, 8, 9);
        TestSolidObject object = new StaleStandingBitFullSolidObject(100, 100, params);
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.useGameRules(GameRules.SONIC_3K);
        player.setWidth(20);
        player.setHeight(20);
        int maxTop = params.airHalfHeight() + player.getYRadius();
        player.setCentreX((short) 100);
        player.setCentreY((short) (100 - 4 - maxTop + 8));

        manager.forceRidingObjectForBootstrap(player, object);
        manager.clearRidingObject(player);
        player.setAir(true);
        player.setOnObject(false);
        player.setYSpeed((short) 0x0038);

        manager.processImmediateInlineSolidCheckpoint(object, player, List.of());

        assertTrue(player.getAir(),
                "SolidObjectFull_1P loc_1DC98 clears stale support and returns d4=0 "
                        + "when the object's standing bit is set and the player is airborne "
                        + "(sonic3k.asm:41017-41035)");
        assertFalse(player.isOnObject());
        assertFalse(manager.isRidingObject(player));
        assertEquals(0x0038, player.getYSpeed() & 0xFFFF);
    }

    @Test
    public void batchedAirborneRideExitDoesNotRelandSameObject() {
        SolidObjectParams params = new SolidObjectParams(0x20, 8, 9);
        TestSolidObject object = new TestSolidObject(100, 100, params, true,
                null, true);
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.useGameRules(GameRules.SONIC_1);
        player.setWidth(20);
        player.setHeight(20);
        player.setCentreX((short) 72);
        player.setCentreY((short) (100 - params.groundHalfHeight()
                - player.getYRadius()));
        player.setYSpeed((short) 0);
        manager.forceRidingObjectForBootstrap(player, object);

        // Sonic's own update can set Status_InAir while the previous frame's
        // Status_OnObj/object standing bit is still latched. ExitPlatform sees
        // the airborne bit, clears the ride, and returns through MvSonicOnPtfm2;
        // it does not run PlatformObject again for the same slot this frame.
        player.setAir(true);
        player.setOnObject(true);

        runObjectPass(manager, player);

        assertTrue(player.getAir());
        assertFalse(player.isOnObject());
        assertFalse(manager.isRidingObject(player));
    }

    @Test
    public void earlierSolidCannotConsumeAnotherObjectsAirborneRidingState() {
        SolidObjectParams supportParams = new SolidObjectParams(0x2B, 0x30, 0x31);
        TestSolidObject earlierSolid = new TestSolidObject(0, 0,
                new SolidObjectParams(16, 8, 8));
        TestSolidObject movingSupport = new OwnCheckpointAirUnseatSolidObject(
                100, 100, supportParams);
        ObjectManager manager = buildManager(earlierSolid);
        manager.addDynamicObject(movingSupport);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.useGameRules(GameRules.SONIC_3K);
        player.setWidth(20);
        player.setHeight(28);
        player.setCentreX((short) 100);
        player.setCentreY((short) (100 - supportParams.groundHalfHeight()
                - player.getYRadius()));
        manager.forceRidingObjectForBootstrap(player, movingSupport);

        player.setAir(true);
        player.setYSpeed((short) 0xF980);
        int jumpCentreY = player.getCentreY();

        manager.processImmediateInlineSolidCheckpoint(earlierSolid, player, List.of());

        assertTrue(manager.isRidingObject(player),
                "An earlier slot cannot consume a different object's native standing bit");
        assertTrue(player.isOnObject());

        manager.processImmediateInlineSolidCheckpoint(movingSupport, player, List.of());

        assertEquals(jumpCentreY, player.getCentreY(),
                "The ridden object's air-unseat must return before a fresh-contact Y snap");
        assertFalse(manager.isRidingObject(player));
        assertFalse(player.isOnObject());
        assertTrue(player.getAir());
    }

    @Test
    public void objectOwnedReleaseClearsItsStandingLatchAndFoldedRideRecord() {
        SolidObjectParams params = new SolidObjectParams(0x1B, 8, 9);
        TestSolidObject object = new TestSolidObject(100, 100, params);
        ObjectManager manager = buildManager(object);
        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.useGameRules(GameRules.SONIC_3K);

        manager.forceRidingObjectForBootstrap(player, object);
        assertTrue(manager.isRidingObject(player, object));
        assertTrue(manager.hasObjectStandingBit(player, object));

        manager.releaseRidingObject(player, object);

        assertFalse(manager.isRidingObject(player));
        assertFalse(manager.hasObjectStandingBit(player, object));
    }

    @Test
    public void laterSolidCheckpointClearsDeadRiderWhenRideRecordOutlivesStandingLatch()
            throws Exception {
        SolidObjectParams params = new SolidObjectParams(0x23, 8, 8, 0, -9);
        TestSolidObject object = new TestSolidObject(100, 100, params);
        ObjectManager manager = buildManager(object);

        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.useGameRules(GameRules.SONIC_3K);
        player.setWidth(20);
        player.setHeight(38);
        player.setCentreX((short) 100);
        player.setCentreY((short) (100 - 9 - 8 - player.getYRadius()));
        manager.forceRidingObjectForBootstrap(player, object);

        assertTrue(manager.isRidingObject(player));
        assertTrue(manager.hasObjectStandingBit(player, object));
        assertTrue(player.isOnObject());

        // Generic folded-runtime edge: an earlier solid checkpoint may consume
        // the emulated object standing latch while the authoritative ride record
        // still identifies the later solid that ROM will execute this frame.
        clearEmulatedStandingLatches(manager, player);
        assertTrue(manager.isRidingObject(player));
        assertFalse(manager.hasObjectStandingBit(player, object));
        assertTrue(player.isOnObject());

        player.applyCrushDeath();
        TestSolidObject earlier = new TestSolidObject(200, 100, params, true);
        manager.addDynamicObject(earlier);
        manager.processImmediateInlineSolidCheckpoint(earlier, player, List.of());
        assertTrue(player.isOnObject(), "the other platform has no standing bit for this rider");
        assertSame(object, manager.getRidingObject(player), "the supporting platform still has a turn");

        manager.processImmediateInlineSolidCheckpoint(object, player, List.of());

        assertFalse(player.isOnObject(),
                "later SolidObjectFull loc_1DC98 equivalent must clear Status_OnObj");
        assertFalse(manager.isRidingObject(player));
        assertFalse(manager.hasObjectStandingBit(player, object));
    }

    private static void clearEmulatedStandingLatches(ObjectManager manager, PlayableEntity player) {
        ObjectSolidContactController contacts = manager.solidContacts();
        var captured = contacts.captureRewindState();
        var remainingStanding = captured.standingBits().stream()
                .filter(entry -> entry.player() != player)
                .toList();
        contacts.restoreRewindState(new com.openggf.game.rewind.snapshot.ObjectManagerSnapshot.SolidContactState(
                captured.frameCounter(), captured.riding(), remainingStanding, captured.pushingBits()));
    }

    @Test
    public void unifiedRideExitClearsOnObjectWithoutForcingAirSameFrame() {
        GameModule previous = GameModuleRegistry.getCurrent();
        GameModuleRegistry.setCurrent(new Sonic1GameModule());
        try {
            SolidObjectParams params = new SolidObjectParams(16, 8, 8);
            TestSolidObject object = new TestSolidObject(100, 100, params, true);
            ObjectManager manager = buildManager(object);

            TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
            player.useGameRules(GameRules.SONIC_1);
            player.setWidth(20);
            player.setHeight(20);
            player.setAir(false);
            player.setOnObject(true);
            player.setYSpeed((short) 0);
            player.setCentreX((short) 100);
            player.setCentreY((short) (100 - params.groundHalfHeight() - player.getYRadius()));

            manager.update(0, player, List.of(), 0, false, true, true);

            assertTrue(manager.isRidingObject(player));
            assertTrue(player.isOnObject());
            assertFalse(player.getAir());

            player.setCentreX((short) (100 + params.halfWidth() + 12));
            manager.update(0, player, List.of(), 1, false, true, true);

            assertFalse(manager.isRidingObject(player));
            assertFalse(player.isOnObject());
            assertFalse(player.getAir());
        } finally {
            GameModuleRegistry.setCurrent(previous);
        }
    }

    @Test
    public void testLandingFromAirRollOnObjectAdjustsYWhenUnrolling() {
        GameModule previous = GameModuleRegistry.getCurrent();
        GameModuleRegistry.setCurrent(new Sonic1GameModule());
        try {
            SolidObjectParams params = new SolidObjectParams(16, 8, 8);
            TestSolidObject object = new TestSolidObject(100, 100, params);
            ObjectManager manager = buildManager(object);

            TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
            player.setWidth(20);
            player.setHeight(38);
            player.setAir(true);
            player.setYSpeed((short) 0x100);
            player.setRolling(true);
            player.setPushing(true);
            player.setAnimationId(2);
            player.setFlipAngle(0x80);
            player.setFlipType(2);
            player.setFlipTurned(true);
            player.setFlipsRemaining(3);

            // Within top landing window while rolling in air.
            player.setCentreX((short) 100);
            int rollingRadius = player.getYRadius(); // 14
            int distY = 8;
            int centerY = 100 - 4 - (params.groundHalfHeight() + rollingRadius) + distY;
            player.setCentreY((short) centerY);

            try (var events = mockStatic(PlayableAudioEvents.class)) {
                runObjectPass(manager, player);
                events.verify(() -> PlayableAudioEvents.landed(player));

                assertTrue(player.isOnObject());
                assertFalse(player.getAir());
                assertFalse(player.getRolling());
                assertFalse(player.getPushing(),
                    "ResetOnFloor_Part3 clears Status_Push on an ordinary object landing");
                assertEquals(0, player.getAnimationId(),
                    "Object landing must publish Sonic_ResetOnFloor's id_Walk write after clearing roll");
                assertEquals(0, player.getFlipAngle());
                assertEquals(0, player.getFlipType());
                assertFalse(player.isFlipTurned());
                assertEquals(0, player.getFlipsRemaining());

                int expectedStandingCenterY = 100 - params.groundHalfHeight() - 19 - 1;
                assertEquals(expectedStandingCenterY, player.getCentreY());
                runObjectPass(manager, player);
                events.verify(() -> PlayableAudioEvents.landed(player));
                events.verifyNoMoreInteractions();
            }
        } finally {
            GameModuleRegistry.setCurrent(previous);
        }
    }

    @Test
    public void optedInS2NonRollingObjectLandingPublishesWalk() {
        GameModule previous = GameModuleRegistry.getCurrent();
        GameModuleRegistry.setCurrent(new Sonic2GameModule());
        try {
            SolidObjectParams params = new SolidObjectParams(16, 8, 8);
            TestSolidObject object = new NonRollingWalkSolidObject(100, 100, params);
            ObjectManager manager = buildManager(object);

            TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
            player.useGameRules(GameRules.SONIC_2);
            player.setWidth(20);
            player.setHeight(38);
            player.setAir(true);
            player.setYSpeed((short) 0x100);
            player.setAnimationId(0x14);
            player.setCentreX((short) 100);
            player.setCentreY((short) (100 - 4 - params.groundHalfHeight()
                    - player.getYRadius() + 8));

            runObjectPass(manager, player);

            assertTrue(player.isOnObject());
            assertFalse(player.getAir());
            assertEquals(0, player.getAnimationId(),
                    "a full S2 ResetOnFloor landing publishes Walk when explicitly opted in");
        } finally {
            GameModuleRegistry.setCurrent(previous);
        }
    }

    @Test
    void s2TurtloidLandingKeepsTheRollClearLiftWithStandingRadii() {
        var platform = new TurtloidBadnikInstance(new ObjectSpawn(100, 100, 0x9A, 0, 0, false, 0));
        ObjectManager manager = buildManager(platform);
        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.useGameRules(GameRules.SONIC_2);
        player.setWidth(20);
        player.setHeight(28);
        player.applyStandingRadii(false);
        player.setCentreX((short) 100);
        player.setCentreY((short) 64);
        player.setAir(true);
        player.setYSpeed((short) 0x100);
        player.setRollingFlagPreserveRadii(true);
        assertEquals(19, player.getYRadius());

        var parallax = mock(ParallaxManager.class);
        platform.setServices(new StubObjectServices() {
            @Override
            public ObjectManager objectManager() {
                return manager;
            }

            @Override
            public ParallaxManager parallaxManager() {
                return parallax;
            }
        });
        platform.update(0, player); // Obj9A_Init installs the children and leaves solidity disabled.
        platform.snapshotPreUpdatePosition();
        platform.update(1, player);
        SolidObjectPassTestSupport.routineCheckpoint(manager, platform, player, List.of());

        assertTrue(player.isOnObject());
        assertFalse(player.getRolling());
        assertEquals(61, player.getCentreY(), "RideObject_SetRide keeps the five-pixel roll-clear lift");
    }

    @Test
    public void testS3kObjectLandingRollClearUsesCurrentYRadiusDelta() {
        GameModule previous = GameModuleRegistry.getCurrent();
        GameModuleRegistry.setCurrent(new Sonic3kGameModule());
        try {
            SolidObjectParams params = new SolidObjectParams(16, 8, 8);
            TestSolidObject object = new TestSolidObject(100, 100, params);
            ObjectManager manager = buildManager(object);

            TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
            player.useGameRules(GameRules.SONIC_3K);
            player.setWidth(20);
            player.setHeight(38);
            player.setAir(true);
            player.setYSpeed((short) 0x100);
            player.setRolling(true);
            player.applyStandingRadii(false);

            player.setCentreX((short) 100);
            int currentRadius = player.getYRadius();
            int distY = 8;
            int centerY = 100 - 4 - (params.groundHalfHeight() + currentRadius) + distY;
            player.setCentreY((short) centerY);

            runObjectPass(manager, player);

            assertTrue(player.isOnObject());
            assertFalse(player.getAir());
            assertFalse(player.getRolling());

            int expectedStandingCenterY = 100 - params.groundHalfHeight() - currentRadius - 1;
            assertEquals(expectedStandingCenterY, player.getCentreY(),
                    "S3K Player_TouchFloor uses the live y_radius delta; if y_radius is "
                            + "already standing-height, clearing Status_Roll must not apply "
                            + "another 5px lift");
        } finally {
            GameModuleRegistry.setCurrent(previous);
        }
    }

    private static void setPrivateInt(Object instance, String fieldName, int value) throws Exception {
        Field field = instance.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.setInt(instance, value);
    }

    private static void setPrivateBoolean(Object instance, String fieldName, boolean value) throws Exception {
        Field field = instance.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.setBoolean(instance, value);
    }

    private TestPlayableSprite createStandingProbePlayer() {
        TestPlayableSprite player = new TestPlayableSprite((short) 0, (short) 0);
        player.setWidth(20);
        player.setHeight(20);
        player.setCentreX((short) 100);
        player.setCentreY((short) 83);
        player.setYSpeed((short) 0x100);
        player.setAir(true);
        return player;
    }

    @Test
    void pixelResolutionSlopesKeepOddPixelLandingAndRidingSamples() {
        GameModuleRegistry.setCurrent(new Sonic3kGameModule());
        for (boolean flip : new boolean[]{false, true}) {
            class PixelSlope extends TestSolidObject implements SlopedSolidProvider {
                PixelSlope() { super(200, 300, new SolidObjectParams(48, 0, 0), true, null, true); }
                @Override public byte[] getSlopeData() {
                    byte[] data = new byte[96];
                    for (int i = 0; i < data.length; i++) data[i] = (byte)i;
                    return data;
                }
                @Override public boolean isSlopeFlipped() { return flip; }
                @Override public int getSlopeSampleShift() { return 0; }
                @Override public int getSlopeBaseline() { return 0; }
                @Override public boolean usesPlatformObjectLandingSnap() { return false; }
            }
            var object = new PixelSlope();
            var manager = buildManager(object);
            var player = new TestPlayableSprite((short)0, (short)0);
            player.useGameRules(GameRules.SONIC_3K);
            player.setAir(true); player.setYSpeed((short)0x100);
            player.setCentreX((short)(200 - 48 + 37));
            int sample = flip ? 58 : 37;
            player.setCentreY((short)(300 - sample - player.getYRadius() - 1));
            runObjectPass(manager, player);
            assertTrue(player.isOnObject(), "falling player must use full pixel index, flip=" + flip);
            assertEquals(300 - sample - player.getYRadius() - 1, player.getCentreY());
            player.setCentreX((short)(200 - 48 + 38));
            runObjectPass(manager, player);
            sample = flip ? 57 : 38;
            assertEquals(300 - sample - player.getYRadius(), player.getCentreY(),
                    "continued ride must use the same full-resolution surface");
        }
    }

    @Test
    void directSlopedTopHelperKeepsItsUprightEntryUnderReverseGravity() {
        GameModuleRegistry.setCurrent(new Sonic3kGameModule());
        for (boolean reverse : new boolean[] {false, true}) {
            com.openggf.game.GameServices.gameState().setReverseGravityActive(reverse);
            for (boolean flip : new boolean[] {false, true}) {
                for (int radius : new int[] {10, 19}) {
                    for (int overlap : new int[] {0, 1, 16, 17}) {
                        class DirectSlope extends TestSolidObject implements SlopedSolidProvider {
                            DirectSlope() { super(200, 300, new SolidObjectParams(48, 0, 0), true, null, true); }
                            @Override public byte[] getSlopeData() {
                                byte[] data = new byte[96];
                                for (int i = 0; i < data.length; i++) data[i] = (byte) i;
                                return data;
                            }
                            @Override public boolean isSlopeFlipped() { return flip; }
                            @Override public int getSlopeSampleShift() { return 0; }
                            @Override public int getSlopeBaseline() { return 0; }
                            @Override public Integer getDirectTopLandingOverlapLimit() { return 17; }
                            @Override public boolean usesPlatformObjectLandingSnap() { return false; }
                        }
                        var object = new DirectSlope();
                        var manager = buildManager(object);
                        var player = new TestPlayableSprite((short) 0, (short) 0);
                        player.useGameRules(GameRules.SONIC_3K);
                        player.applyCustomRadii(7, radius);
                        player.setAir(true);
                        player.setYSpeed((short) 0x100);
                        player.setCentreX((short) (200 - 48 + 37));
                        int surface = 300 - (flip ? 58 : 37);
                        player.setCentreY((short) (surface - radius - 4 + overlap));
                        manager.processImmediateInlineSolidCheckpoint(object, player, List.of());
                        boolean lands = overlap > 0 && overlap <= 16;
                        String context = "reverse=" + reverse + " flip=" + flip + " radius=" + radius + " overlap=" + overlap;
                        assertEquals(lands, player.isOnObject(), context);
                        if (lands) assertEquals(surface - radius - 1, player.getCentreY(), context);
                    }
                }
            }
        }
    }

    @Test
    void sozVineLandingRequiresPositiveOverlapThroughSixteenPixels() {
        GameModuleRegistry.setCurrent(new Sonic3kGameModule());
        for (boolean airborne : new boolean[]{false, true})
        for (int radius : new int[]{19, 15, 14}) for (int overlap : new int[]{-1, 0, 1, 15, 16, 17}) {
            var vine = new com.openggf.game.sonic3k.objects.SozSpringVineObjectInstance(
                    new ObjectSpawn(200, 300, 0x3F, 0, 0, false, 0));
            var manager = buildManager(vine);
            // Production's object pass clears the constructor's first-frame contact skip.
            vine.snapshotPreUpdatePosition();
            var player = new TestPlayableSprite((short)0, (short)0);
            player.useGameRules(GameRules.SONIC_3K);
            player.applyCustomRadii(7, radius);
            player.setAir(airborne); player.setYSpeed((short)0x100);
            player.setCentreX((short)200);
            int surfaceY = 340 - 48;
            player.setCentreY((short)(surfaceY - player.getYRadius() - 4 + overlap));
            manager.processImmediateInlineSolidCheckpoint(vine, player, List.of());
            assertEquals(overlap > 0 && overlap <= 16, player.isOnObject(), "native overlap=" + overlap);
            // Snap reads the incoming radius; ResetOnFloor then restores standing radii.
            if (overlap > 0 && overlap <= 16) assertEquals(surfaceY-radius-1, player.getCentreY(),
                    "snap overlap=" + overlap + " incoming radius=" + radius);
        }
    }

    @Test
    void sozSandBlockLandingUsesIncomingRadiusBeforeStandingRide() {
        GameModuleRegistry.setCurrent(new Sonic3kGameModule());
        var spawner = new SozSpawningSandBlocksObjectInstance(
                new ObjectSpawn(200, 160, 0x39, 0, 0, false, 0));
        var manager = buildManager(spawner);
        spawner.setServices(new StubObjectServices() {
            @Override public ObjectManager objectManager() { return manager; }
        });
        var player = new TestPlayableSprite((short) 0, (short) 0);
        player.useGameRules(GameRules.SONIC_3K);
        player.setCentreX((short) 200);
        spawner.update(0, player);

        var block = manager.getActiveObjects().stream()
                .filter(object -> object != spawner && object instanceof SozSpawningSandBlocksObjectInstance)
                .map(SozSpawningSandBlocksObjectInstance.class::cast).findFirst().orElseThrow();
        block.snapshotPreUpdatePosition();
        int incomingRadius = 14;
        player.applyCustomRadii(7, incomingRadius);
        player.setAir(true);
        player.setYSpeed((short) 0x100);
        player.setCentreY((short) (block.getY() - 13 - incomingRadius));
        manager.processImmediateInlineSolidCheckpoint(block, player, List.of());

        assertTrue(player.isOnObject());
        assertFalse(player.getAir());
        assertEquals(19, player.getYRadius());
        assertEquals(block.getY() - 13 - incomingRadius - 1, player.getCentreY());

        manager.processImmediateInlineSolidCheckpoint(block, player, List.of());

        assertTrue(player.isOnObject());
        assertEquals(block.getY() - 13 - player.getYRadius(), player.getCentreY());
    }

    @Test
    void iczTensionPlatformSeatsIncomingRadiusBeforeStandingRide() {
        GameModuleRegistry.setCurrent(new Sonic3kGameModule());
        var platform = new IczTensionPlatformObjectInstance(
                new ObjectSpawn(100, 160, 0xBA, 0, 0, false, 0));
        var manager = buildManager(platform);
        var lead = topWindowPlayer();
        var rider = topWindowPlayer();
        lead.setCentreX((short) 0);
        int incomingRadius = 14;
        int surfaceY = platform.getY() - 0x0B;
        rider.applyCustomRadii(7, incomingRadius);
        rider.setCentreY((short) (surfaceY - incomingRadius));
        platform.snapshotPreUpdatePosition();

        manager.processImmediateInlineSolidCheckpoint(platform, lead, List.of(rider));

        assertTrue(manager.isRidingObject(rider, platform));
        assertFalse(rider.getAir());
        assertEquals(19, rider.getYRadius());
        assertEquals(surfaceY - incomingRadius - 1, rider.getCentreY());

        manager.processImmediateInlineSolidCheckpoint(platform, lead, List.of(rider));

        assertTrue(manager.isRidingObject(rider, platform));
        assertEquals(surfaceY - rider.getYRadius(), rider.getCentreY());
    }

    @Test
    void sozStaticSolidsResolveSidesAndUndersidesForBothShapes() {
        GameModuleRegistry.setCurrent(new Sonic3kGameModule());
        for(int subtype:new int[]{0,1}) {
            var object=new com.openggf.game.sonic3k.objects.SozSolidSpritesObjectInstance(
                    new ObjectSpawn(100,100,0x49,subtype,0,false,0));
            var manager=buildManager(object);
            AbstractObjectInstance.updateCameraBounds(0,0,320,224,0);
            // Native SolidObject_cont needs the prior display pass's bit 7.
            object.snapshotPreUpdatePosition();
            var player=new TestPlayableSprite((short)0,(short)0);
            player.useGameRules(GameRules.SONIC_3K); player.setWidth(20); player.setHeight(38);
            player.setCentreX((short)(100-(subtype==0 ? 27 : 43)+1)); player.setCentreY((short)100);
            player.setAir(false); player.setXSpeed((short)0x100);
            manager.processImmediateInlineSolidCheckpoint(object,player,List.of());
            assertTrue(player.getPushing(),"subtype="+subtype+" x="+player.getCentreX()+" y="+player.getCentreY()+" vx="+player.getXSpeed()); assertEquals(0,player.getXSpeed());
            assertEquals(100-(subtype==0 ? 27 : 43),player.getCentreX());
            player.setCentreX((short)100);
            player.setCentreY((short)(100+(subtype==0 ? 24 : 8)+player.getYRadius()-6));
            player.setAir(true); player.setYSpeed((short)-0x100);
            manager.processImmediateInlineSolidCheckpoint(object,player,List.of());
            assertEquals(0,player.getYSpeed()); assertTrue(player.getAir()); assertFalse(player.isOnObject());
        }
    }

    @Test
    void sozPushToFallDoesNotCarryThePreviousPushButTrackMotionCarries() throws Exception {
        GameModuleRegistry.setCurrent(new Sonic3kGameModule());
        var rock = new com.openggf.game.sonic3k.objects.SozPushableRockObjectInstance(
                new ObjectSpawn(100,100,0x3E,9,0,false,0));
        var manager = buildManager(rock);
        var rider = new TestPlayableSprite((short)0,(short)0);
        var pusher = new TestPlayableSprite((short)0,(short)0);
        for(var player:List.of(rider,pusher)) {
            player.useGameRules(GameRules.SONIC_3K);
            player.setWidth(20); player.setHeight(38); player.setAir(false);
        }
        rider.setCentreX((short)100); rider.setCentreY((short)67);
        pusher.setCentreX((short)74); pusher.setCentreY((short)92);
        pusher.setPushing(true); pusher.setXSpeed((short)0x100);
        manager.forceRidingObjectForBootstrap(rider,rock);
        var rom=org.mockito.Mockito.mock(com.openggf.data.Rom.class);
        org.mockito.Mockito.when(rom.read32BitAddr(org.mockito.ArgumentMatchers.anyLong())).thenReturn(0x100);
        org.mockito.Mockito.when(rom.read16BitAddr(0x100L)).thenReturn(105);
        org.mockito.Mockito.when(rom.read16BitAddr(0x102L)).thenReturn(103);
        org.mockito.Mockito.when(rom.read16BitAddr(0x104L)).thenReturn(0xFFFF);
        var context=org.mockito.Mockito.mock(com.openggf.game.solid.ObjectSolidExecutionContext.class);
        org.mockito.Mockito.when(context.resolveSolidNowAll()).thenAnswer(i -> {
            SolidObjectPassTestSupport.routineCheckpoint(manager,rock,rider,List.of(pusher));
            return new com.openggf.game.solid.SolidCheckpointBatch(rock,Map.of());
        });
        // A rock that is not carrying loads its current x_pos into d4.
        org.mockito.Mockito.when(context.solidWithD4(org.mockito.ArgumentMatchers.anyInt())).thenAnswer(i -> {
            SolidObjectPassTestSupport.routineCheckpoint(manager,rock,rider,List.of(pusher),i.getArgument(0));
            return new com.openggf.game.solid.SolidCheckpointBatch(rock,Map.of());
        });
        var level=org.mockito.Mockito.mock(com.openggf.level.LevelManager.class);
        org.mockito.Mockito.when(level.getFrameCounter()).thenReturn(1);
        rock.setServices(new StubObjectServices() {
            @Override public com.openggf.data.Rom rom() { return rom; }
            @Override public com.openggf.level.LevelManager levelManager() { return level; }
            @Override public com.openggf.game.solid.ObjectSolidExecutionContext solidExecution() { return context; }
        }.withPlayerQuery(new ObjectPlayerQuery(() -> rider, () -> List.of(pusher))));
        try (var terrain=mockStatic(ObjectTerrainUtils.class)) {
            terrain.when(() -> ObjectTerrainUtils.checkFloorDist(org.mockito.ArgumentMatchers.any(),
                    org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.anyBoolean(),
                    org.mockito.ArgumentMatchers.anyInt(),org.mockito.ArgumentMatchers.anyInt()))
                    .thenReturn(new TerrainCheckResult(15,(byte)0,0));
            rock.snapshotPreUpdatePosition(); rock.update(0,rider);
            assertEquals(101,rock.getX()); assertEquals(100,rider.getCentreX());
            assertTrue(manager.isRidingObject(rider,rock));
            rock.snapshotPreUpdatePosition(); rock.update(1,rider);
            assertEquals(101,rock.getX()); assertEquals(100,rider.getCentreX(),
                    "initial FALL d4 is current X; previous PUSH must not carry the standing rider");
            for(int frame=2;frame<30 && rock.getX()==101;frame++) {
                rock.snapshotPreUpdatePosition(); rock.update(frame,rider);
            }
            assertEquals(102,rock.getX()); assertEquals(101,rider.getCentreX(),
                    "first horizontal track pass carries by exactly its own one-pixel motion");
            assertTrue(manager.isRidingObject(rider,rock));
        }
    }

    /** Resolves every solid object's slot checkpoint (the deleted player-side sweep's replacement). */
    private static void runObjectPass(ObjectManager manager, PlayableEntity player) {
        SolidObjectPassTestSupport.resolveSolidCheckpoints(manager, player);
    }

    private static void runObjectPass(ObjectManager manager, PlayableEntity player, boolean postMovement) {
        SolidObjectPassTestSupport.resolveSolidCheckpoints(manager, player, postMovement);
    }

    private ObjectManager buildManager(ObjectInstance instance) {
        return buildManager(instance, null);
    }

    private ObjectManager buildManager(ObjectInstance instance, ObjectServices services) {
        ObjectRegistry registry = new ObjectRegistry() {
            @Override
            public ObjectInstance create(ObjectSpawn spawn) {
                return instance;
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

        ObjectManager objectManager = services == null
                ? new ObjectManager(List.of(), registry, 0, null, null)
                : new ObjectManager(List.of(), registry, 0, null, null, null, services.camera(), services);
        objectManager.reset(0);
        objectManager.addDynamicObject(instance);
        return objectManager;
    }

    private static class TestSolidObject implements ObjectInstance, SolidObjectProvider {
        private final ObjectSpawn spawn;
        private final SolidObjectParams params;
        private final boolean topSolidOnly;
        private final Integer topLandingHalfWidth;
        private final boolean useCollisionHalfWidthForTopLanding;

        private TestSolidObject(int x, int y, SolidObjectParams params) {
            this(x, y, params, false, null, false);
        }

        private TestSolidObject(int x, int y, SolidObjectParams params, boolean topSolidOnly) {
            this(x, y, params, topSolidOnly, null, false);
        }

        private TestSolidObject(int x, int y, SolidObjectParams params, boolean topSolidOnly,
                Integer topLandingHalfWidth) {
            this(x, y, params, topSolidOnly, topLandingHalfWidth, false);
        }

        private TestSolidObject(int x, int y, SolidObjectParams params, boolean topSolidOnly,
                Integer topLandingHalfWidth, boolean useCollisionHalfWidthForTopLanding) {
            this.spawn = new ObjectSpawn(x, y, 0, 0, 0, false, 0);
            this.params = params;
            this.topSolidOnly = topSolidOnly;
            this.topLandingHalfWidth = topLandingHalfWidth;
            this.useCollisionHalfWidthForTopLanding = useCollisionHalfWidthForTopLanding;
        }

        @Override
        public ObjectSpawn getSpawn() {
            return spawn;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            // No-op for tests.
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            // No-op for tests.
        }

        @Override
        public boolean isHighPriority() {
            return false;
        }

        @Override
        public boolean isDestroyed() {
            return false;
        }

        @Override
        public SolidObjectParams getSolidParams() {
            return params;
        }

        @Override
        public boolean isTopSolidOnly() {
            return topSolidOnly;
        }

        @Override
        public int getTopLandingHalfWidth(PlayableEntity player, int collisionHalfWidth) {
            return topLandingHalfWidth != null ? topLandingHalfWidth
                    : SolidObjectProvider.super.getTopLandingHalfWidth(player, collisionHalfWidth);
        }

        @Override
        public boolean usesCollisionHalfWidthForTopLanding() {
            return useCollisionHalfWidthForTopLanding;
        }
    }

    private static final class InclusiveRightEdgeSolidObject extends TestSolidObject {
        private InclusiveRightEdgeSolidObject(int x, int y, SolidObjectParams params) {
            super(x, y, params);
        }

        @Override
        public boolean usesInclusiveRightEdge() {
            return true;
        }
    }

    private static final class ToggleOnScreenSolidObject extends TestSolidObject {
        private boolean withinSolidContactBounds = true;

        private ToggleOnScreenSolidObject(int x, int y, SolidObjectParams params) {
            super(x, y, params);
        }

        @Override
        public boolean isWithinSolidContactBounds() {
            return withinSolidContactBounds;
        }
    }

    private static final class OwnCheckpointAirUnseatSolidObject extends TestSolidObject {
        private OwnCheckpointAirUnseatSolidObject(int x, int y, SolidObjectParams params) {
            super(x, y, params);
        }
    }

    private static final class ZeroDistanceMotionInclusiveRightEdgeSolidObject extends TestSolidObject {
        private ZeroDistanceMotionInclusiveRightEdgeSolidObject(int x, int y, SolidObjectParams params) {
            super(x, y, params);
        }

        @Override
        public boolean usesInclusiveRightEdge() {
            return true;
        }

        @Override
        public boolean preservesZeroDistanceSideContactMotion() {
            return true;
        }
    }

    private static final class NonRollingWalkSolidObject extends TestSolidObject {
        private NonRollingWalkSolidObject(int x, int y, SolidObjectParams params) {
            super(x, y, params);
        }

        @Override
        public boolean nonRollingLandingPublishesWalk(PlayableEntity player) {
            return true;
        }
    }

    private static final class MutatingInclusiveRightEdgeSolidObject extends TestSolidObject {
        private boolean inclusiveRightEdge = true;

        private MutatingInclusiveRightEdgeSolidObject(int x, int y, SolidObjectParams params) {
            super(x, y, params);
        }

        @Override
        public SolidObjectParams getSolidParams() {
            inclusiveRightEdge = false;
            return super.getSolidParams();
        }

        @Override
        public boolean usesInclusiveRightEdge() {
            return inclusiveRightEdge;
        }
    }

    private static final class ProfileBackedSolidObject extends TestSolidObject {
        private final SolidRoutineProfile profile;

        private ProfileBackedSolidObject(int x, int y, SolidObjectParams params, SolidRoutineProfile profile) {
            super(x, y, params);
            this.profile = profile;
        }

        @Override
        public SolidRoutineProfile getSolidRoutineProfile() {
            return profile;
        }
    }

    private static class TestMultiPieceSolidObject extends TestSolidObject
            implements MultiPieceSolidProvider {
        private boolean lastPushingState;
        private int pushingStateChanges;

        private TestMultiPieceSolidObject(int x, int y, SolidObjectParams params) {
            super(x, y, params);
        }

        @Override
        public int getPieceCount() {
            return 1;
        }

        @Override
        public int getPieceX(int pieceIndex) {
            return getX();
        }

        @Override
        public int getPieceY(int pieceIndex) {
            return getY();
        }

        @Override
        public void setPlayerPushing(PlayableEntity player, boolean pushing) {
            lastPushingState = pushing;
            pushingStateChanges++;
        }
    }

    private static final class NarrowLandingMultiPieceSolid extends TestMultiPieceSolidObject {
        private NarrowLandingMultiPieceSolid() {
            super(100, 100, new SolidObjectParams(0x2B, 8, 8));
        }

        @Override
        public int getPieceCount() {
            return 2;
        }

        @Override
        public int getPieceX(int pieceIndex) {
            return super.getPieceX(pieceIndex) + pieceIndex * 100;
        }

        @Override
        public boolean usesPieceScopedStandingBits() {
            return true;
        }

        @Override
        public boolean usesPieceSpecificLandingHalfWidths() {
            return true;
        }

        @Override
        public int getPieceLandingHalfWidth(int pieceIndex) {
            return 0x20;
        }
    }

    private static final class PreservingRidingPushMultiPieceSolidObject
            extends TestMultiPieceSolidObject {
        private int preserveChecks;

        private PreservingRidingPushMultiPieceSolidObject(
                int x, int y, SolidObjectParams params) {
            super(x, y, params);
        }

        @Override
        public boolean preservesRidingPushStatus(PlayableEntity player) {
            preserveChecks++;
            return true;
        }
    }

    private static final class ProfileBackedMultiPieceSolidObject extends TestMultiPieceSolidObject {
        private final SolidRoutineProfile profile;

        private ProfileBackedMultiPieceSolidObject(
                int x, int y, SolidObjectParams params, SolidRoutineProfile profile) {
            super(x, y, params);
            this.profile = profile;
        }

        @Override
        public SolidRoutineProfile getSolidRoutineProfile() {
            return profile;
        }
    }

    private static final class SlotOrderedMultiPieceSolidObject extends TestSolidObject
            implements MultiPieceSolidProvider {
        private final int[] pieceX;
        private final int[] pieceY;
        private boolean lastPushingState;
        private boolean piece0Contacted;
        private boolean piece0Pushed;
        private boolean piece0Standing;
        private boolean piece0Side;
        private int lastStandingPieceIndex = -1;

        private SlotOrderedMultiPieceSolidObject(int firstPieceX, int secondPieceX, int y,
                SolidObjectParams params) {
            super(secondPieceX, y, params);
            this.pieceX = new int[] { firstPieceX, secondPieceX };
            this.pieceY = new int[] { y, y };
        }

        private void setPieceX(int pieceIndex, int x) {
            pieceX[pieceIndex] = x;
        }

        private void setPieceY(int pieceIndex, int y) {
            pieceY[pieceIndex] = y;
        }

        @Override
        public int getPieceCount() {
            return pieceX.length;
        }

        @Override
        public int getPieceX(int pieceIndex) {
            return pieceX[pieceIndex];
        }

        @Override
        public int getPieceY(int pieceIndex) {
            return pieceY[pieceIndex];
        }

        @Override
        public boolean resolvesEarlierPiecesBeforeRidingPiece() {
            return true;
        }

        @Override
        public boolean usesPieceScopedStandingBits() {
            return true;
        }

        @Override
        public boolean airborneStaleStandingBitReturnsNoContact(PlayableEntity player) {
            return true;
        }

        @Override
        public boolean sideContactReturnsNoContact(PlayableEntity player) {
            return player.isCpuControlled();
        }

        @Override
        public void setPlayerPushing(PlayableEntity player, boolean pushing) {
            lastPushingState = pushing;
        }

        @Override
        public void onPieceContact(int pieceIndex, PlayableEntity player,
                SolidContact contact, int frameCounter) {
            if (contact.standing()) {
                lastStandingPieceIndex = pieceIndex;
            }
            if (pieceIndex == 0) {
                piece0Contacted = true;
                piece0Standing = contact.standing();
                piece0Side = contact.touchSide();
            }
            if (pieceIndex == 0 && contact.pushing()) {
                piece0Pushed = true;
            }
        }
    }

    private static final class MutableMultiPieceSolidObject extends TestSolidObject
            implements MultiPieceSolidProvider {
        private int y;

        private MutableMultiPieceSolidObject(int x, int y, SolidObjectParams params) {
            super(x, y, params);
            this.y = y;
        }

        private void setY(int y) {
            this.y = y;
        }

        @Override
        public int getY() {
            return y;
        }

        @Override
        public int getPieceCount() {
            return 1;
        }

        @Override
        public int getPieceX(int pieceIndex) {
            return getX();
        }

        @Override
        public int getPieceY(int pieceIndex) {
            return getY();
        }
    }

    private static final class TestSlopedMultiPieceSolidObject extends TestSolidObject
            implements MultiPieceSolidProvider, SlopedSolidProvider {
        private static final byte[] SLOPE = {
                8, 8, 8, 8, 8, 8, 8, 8,
                8, 8, 8, 8, 8, 8, 8, 8
        };

        private TestSlopedMultiPieceSolidObject(int x, int y, SolidObjectParams params) {
            super(x, y, params, true);
        }

        @Override
        public int getPieceCount() {
            return 1;
        }

        @Override
        public int getPieceX(int pieceIndex) {
            return getX();
        }

        @Override
        public int getPieceY(int pieceIndex) {
            return getY();
        }

        @Override
        public byte[] getSlopeData() {
            return SLOPE.clone();
        }

        @Override
        public boolean isSlopeFlipped() {
            return false;
        }

        @Override
        public int getSlopeBaseline() {
            return 0;
        }
    }

    private static final class StaleStandingBitFullSolidObject extends TestSolidObject {
        private StaleStandingBitFullSolidObject(int x, int y, SolidObjectParams params) {
            super(x, y, params);
        }

        @Override
        public boolean airborneStaleStandingBitReturnsNoContact(PlayableEntity player) {
            return true;
        }
    }

    private static SolidRoutineProfile solidProfile(
            SolidRoutineKind kind,
            boolean topSolidOnly,
            boolean monitorSolidity,
            int monitorVerticalOffset,
            boolean inclusiveRightEdge,
            boolean stickyContactBuffer,
            boolean usesPlatformLandingSnap,
            boolean usesCollisionHalfWidthForTopLanding,
            boolean usesGroundHalfHeightForTopSolidContact,
            boolean bypassesOffscreenSolidGate,
            boolean allowsObjectControlledSolidContacts,
            boolean forceAirOnRideExit,
            boolean dropOnFloor,
            boolean carriesAirborneRiderAfterExitPlatform) {
        return new SolidRoutineProfile(
                kind,
                topSolidOnly,
                monitorSolidity,
                monitorVerticalOffset,
                inclusiveRightEdge,
                stickyContactBuffer,
                usesPlatformLandingSnap,
                usesCollisionHalfWidthForTopLanding,
                usesGroundHalfHeightForTopSolidContact,
                bypassesOffscreenSolidGate,
                allowsObjectControlledSolidContacts,
                forceAirOnRideExit,
                dropOnFloor,
                carriesAirborneRiderAfterExitPlatform);
    }

    private static final class ManualCheckpointProbeObject extends AbstractObjectInstance
            implements SolidObjectProvider, SolidObjectListener {
        private final SolidObjectParams params = new SolidObjectParams(16, 8, 8);
        private boolean standingSeenInsideUpdate;
        private int manualCheckpointCount;
        private int compatibilityCallbackCount;

        private ManualCheckpointProbeObject(int x, int y) {
            super(new ObjectSpawn(x, y, 0, 0, 0, false, 0), "ManualCheckpointProbe");
        }

        @Override
        public SolidExecutionMode solidExecutionMode() {
            return SolidExecutionMode.MANUAL_CHECKPOINT;
        }

        @Override
        public SolidObjectParams getSolidParams() {
            return params;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            PlayerSolidContactResult result = services().solidExecution().resolveSolidNowAll().perPlayer().get(player);
            standingSeenInsideUpdate = result.standingNow();
            manualCheckpointCount++;
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            // No-op for tests.
        }

        @Override
        public boolean isHighPriority() {
            return false;
        }

        @Override
        public boolean isDestroyed() {
            return false;
        }

        @Override
        public boolean isSkipSolidContactThisFrame() {
            return false;
        }

        @Override
        public void onSolidContact(PlayableEntity player, SolidContact contact, int frameCounter) {
            compatibilityCallbackCount++;
        }
    }

    private static final class ManualPushCheckpointObject extends AbstractObjectInstance
            implements SolidObjectProvider {
        private final SolidObjectParams params = new SolidObjectParams(16, 8, 8);
        private final boolean persistentNativeLatch;
        private boolean skipNextCheckpoint;

        private ManualPushCheckpointObject(int x, int y, boolean persistentNativeLatch) {
            super(new ObjectSpawn(x, y, 0, 0, 0, false, 0), "ManualPushCheckpoint");
            this.persistentNativeLatch = persistentNativeLatch;
        }

        private void skipNextCheckpoint() {
            skipNextCheckpoint = true;
        }

        @Override
        public SolidExecutionMode solidExecutionMode() {
            return SolidExecutionMode.MANUAL_CHECKPOINT;
        }

        @Override
        public SolidObjectParams getSolidParams() {
            return params;
        }

        @Override
        public boolean usesInstanceSolidStateLatchKey() {
            return true;
        }

        @Override
        public boolean preservesNativePushLatchAcrossSkippedSolidCheckpoints() {
            return persistentNativeLatch;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (skipNextCheckpoint) {
                skipNextCheckpoint = false;
                return;
            }
            services().solidExecution().resolveSolidNowAll().perPlayer().get(player);
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            // No-op for tests.
        }

        @Override
        public boolean isHighPriority() {
            return false;
        }

        @Override
        public boolean isDestroyed() {
            return false;
        }

        @Override
        public boolean isSkipSolidContactThisFrame() {
            return false;
        }
    }

    private static final class AutoCheckpointProbeObject extends AbstractObjectInstance
            implements SolidObjectProvider, SolidObjectListener {
        private final SolidObjectParams params = new SolidObjectParams(16, 8, 8);
        private int compatibilityCallbackCount;

        private AutoCheckpointProbeObject(int x, int y) {
            super(new ObjectSpawn(x, y, 0, 0, 0, false, 0), "AutoCheckpointProbe");
        }

        @Override
        public SolidObjectParams getSolidParams() {
            return params;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            // No-op for tests.
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            // No-op for tests.
        }

        @Override
        public boolean isHighPriority() {
            return false;
        }

        @Override
        public boolean isDestroyed() {
            return false;
        }

        @Override
        public boolean isSkipSolidContactThisFrame() {
            return false;
        }

        @Override
        public void onSolidContact(PlayableEntity player, SolidContact contact, int frameCounter) {
            compatibilityCallbackCount++;
        }
    }

    private static final class FirstContactDisablesSolidityProbeObject extends AbstractObjectInstance
            implements SolidObjectProvider, SolidObjectListener {
        private final SolidObjectParams params = new SolidObjectParams(16, 8, 8);
        private boolean solid = true;
        private int compatibilityCallbackCount;
        private PlayableEntity firstCallbackPlayer;
        private boolean mainPlayerSawCallback;
        private boolean sidekickSawCallback;

        private FirstContactDisablesSolidityProbeObject(int x, int y) {
            super(new ObjectSpawn(x, y, 0, 0, 0, false, 0), "FirstContactDisablesSolidityProbe");
        }

        @Override
        public SolidObjectParams getSolidParams() {
            return params;
        }

        @Override
        public boolean isSolidFor(PlayableEntity player) {
            return solid;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            // No-op for tests.
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            // No-op for tests.
        }

        @Override
        public boolean isHighPriority() {
            return false;
        }

        @Override
        public boolean isDestroyed() {
            return false;
        }

        @Override
        public boolean isSkipSolidContactThisFrame() {
            return false;
        }

        @Override
        public void onSolidContact(PlayableEntity player, SolidContact contact, int frameCounter) {
            compatibilityCallbackCount++;
            if (firstCallbackPlayer == null) {
                firstCallbackPlayer = player;
                solid = false;
                mainPlayerSawCallback = true;
            } else {
                sidekickSawCallback = true;
            }
        }
    }

    private static final class TestPlayableSprite extends AbstractPlayableSprite {
        private TestPlayableSprite(short x, short y) {
            super("TEST", x, y);
        }

        private void useGameRules(GameRules fs) {
            super.setGameRulesForTest(fs);
        }

        @Override
        protected void defineSpeeds() {
            runAccel = 0;
            runDecel = 0;
            friction = 0;
            max = 0;
            jump = 0;
            angle = 0;
            slopeRunning = 0;
            slopeRollingDown = 0;
            slopeRollingUp = 0;
            rollDecel = 0;
            minStartRollSpeed = 0;
            minRollSpeed = 0;
            maxRoll = 0;
            rollHeight = 28;
            runHeight = 38;
        }

        @Override
        protected void createSensorLines() {
            groundSensors = new Sensor[0];
            ceilingSensors = new Sensor[0];
            pushSensors = new Sensor[0];
        }

        @Override
        public void draw() {
            // No-op for tests.
        }
    }

    /**
     * Obj_Iwamodoki (sonic3k.asm:196606-196625) calls SolidObjectFull every frame. An
     * off-screen Tails skips the P2 pass (41045-41054) and clears his own Status_Push in
     * Tails_InputAcceleration_Path (27830-27854), but the rock keeps its pushing bit. When
     * Tails is back on screen and the rock is off screen, loc_1DF88 (41435-41436) reaches
     * loc_1E0A2 with that bit set and writes the Walk/Run word.
     */
    @Test
    void iwamodokiOffscreenReleaseWritesWalkRunAfterTheSidekickDroppedItsPush() {
        try {
            var module = new Sonic3kGameModule();
            AbstractObjectInstance.updateCameraBounds(0, 0, 320, 224, 0);
            var rock = new IwamodokiBadnikInstance(new ObjectSpawn(
                    100, 100, Sonic3kObjectIds.HCZ_END_BOSS, 0, 0, false, 0));
            var main = new TestPlayableSprite((short) 0, (short) 0);
            var sidekick = new TestPlayableSprite((short) 0, (short) 0);
            var camera = new Camera(SonicConfigurationService.createStandalone());
            var services = new TestObjectServices().withGameModule(module)
                    .withCamera(camera)
                    .withSolidExecutionRegistry(new DefaultSolidExecutionRegistry())
                    .withSidekicks(List.of(sidekick));
            ObjectManager manager = buildManager(rock, services);
            services.withDirectObjectManager(manager);
            sidekick.useGameRules(GameRules.SONIC_3K);
            sidekick.setCpuControlled(true);
            sidekick.setRenderFlagOnScreen(true);
            sidekick.setWidth(20);
            sidekick.setHeight(38);
            sidekick.setAir(false);
            sidekick.setCentreX((short) 300);
            sidekick.setCentreY((short) 100);
            int frame = 0;
            for (; frame < 3 && !rock.awake(); frame++) {
                manager.update(0, main, List.of(sidekick), frame, false, true, false);
                manager.refreshPostCameraRenderState();
            }
            assertTrue(rock.awake(), "Obj_WaitOffscreen releases the rock once it has been drawn");

            sidekick.setCentreX((short) (100 - rock.getSolidParams().halfWidth() + 1));
            sidekick.setXSpeed((short) 0x100);
            sidekick.setAnimationId(Sonic3kAnimationIds.PUSH.id());
            manager.update(0, main, List.of(sidekick), frame++, false, true, false);
            manager.refreshPostCameraRenderState();
            assertTrue(sidekick.getPushing());
            assertTrue(ObjectManagerInternalAccess.objectPushedBy(manager, sidekick, rock));

            // Tails_InputAcceleration_Path clears only his own Status_Push and sets Wait.
            sidekick.setPushing(false);
            sidekick.setXSpeed((short) 0);
            sidekick.setAnimationId(Sonic3kAnimationIds.WAIT.id());
            sidekick.getAnimationManager().update(0);
            sidekick.setRenderFlagOnScreen(false);
            manager.update(0, main, List.of(sidekick), frame++, false, true, false);
            assertTrue(ObjectManagerInternalAccess.objectPushedBy(manager, sidekick, rock),
                    "the skipped Player_2 pass leaves the rock's pushing bit set");

            // The rock's right edge is $70; a camera at $78 leaves it just off screen.
            camera.setX((short) 0x78);
            manager.refreshPostCameraRenderState();
            assertFalse(rock.isWithinSolidContactBounds(), "Render_Sprites clears the rock's on-screen bit");
            sidekick.setCentreX((short) 300);
            sidekick.setRenderFlagOnScreen(true);
            manager.update(0, main, List.of(sidekick), frame, false, true, false);
            assertFalse(ObjectManagerInternalAccess.objectPushedBy(manager, sidekick, rock));
            assertEquals(Sonic3kAnimationIds.WALK.id(), sidekick.getAnimationId(),
                    "loc_1E0A2 writes Walk to anim");
            assertEquals(Sonic3kAnimationIds.RUN.id(),
                    sidekick.getAnimationManager().captureRewindState().lastAnimationId(),
                    "and Run to the adjacent prev_anim byte");
        } finally {
            AbstractObjectInstance.resetCameraBoundsForTests();
        }
    }
}
