package com.openggf.sprites.managers;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.rules.GameRules;
import com.openggf.control.InputActionMasks;
import com.openggf.control.InputHandler;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.playback.RecordedInputSnapshots;
import com.openggf.camera.Camera;
import com.openggf.game.GameRng;
import com.openggf.game.GameStateManager;
import com.openggf.game.solid.DefaultSolidExecutionRegistry;
import com.openggf.graphics.FadeManager;
import com.openggf.level.LevelManager;
import com.openggf.level.ParallaxManager;
import com.openggf.level.WaterSystem;
import com.openggf.physics.CollisionSystem;
import com.openggf.physics.TerrainCollisionManager;
import com.openggf.timer.TimerManager;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.sonic2.kis2.Kis2PhysicsProvider;
import com.openggf.game.sonic2.kis2.Kis2Rules;
import com.openggf.game.sonic2.kis2.Kis2Physics;
import com.openggf.game.sonic2.kis2.Kis2SpecialStageProvider;
import com.openggf.physics.Direction;
import com.openggf.sprites.animation.ScriptedVelocityAnimationProfile;
import com.openggf.physics.ObjectTerrainUtils;
import com.openggf.physics.TerrainCheckResult;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.Knuckles;
import com.openggf.sprites.playable.SuperStateController;
import com.openggf.tests.FullReset;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.SingletonResetExtension;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.parallel.Isolated;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.Mockito.*;

/** KiS2 gameRevision=3 branches, alongside the unchanged stock rule defaults. */
@ExtendWith(SingletonResetExtension.class)
@FullReset
@Isolated
class TestKis2MovementRules {
    private Knuckles player;
    private PlayableSpriteMovement movement;

    @BeforeEach
    void setup() throws Exception {
        TestEnvironment.configureGameModuleFixture(new Sonic2GameModule() {
            @Override
            public com.openggf.game.DonorCapabilities getDonorCapabilities() {
                return new com.openggf.game.sonic3k.Sonic3kGameModule().getDonorCapabilities();
            }
        });
        player = new Knuckles("knuckles", (short) 0, (short) 0);
        movement = new PlayableSpriteMovement(player);
        rules(Kis2Rules.RULES);
    }

    @Test
    void airborneRollDispatchIgnoresTheRetainedGlideFlag() throws Exception {
        var module = spy(new Sonic2GameModule());
        doReturn(new Kis2PhysicsProvider()).when(module).getPhysicsProvider();
        TestEnvironment.configureGameModuleFixture(module);
        Camera camera = GameServices.camera();
        camera.setMaxX((short) 0x3000);
        camera.setMaxY((short) 0x1000);
        camera.setMaxYTarget((short) 0x1000);
        for (boolean rolling : new boolean[]{true, false}) {
            var knuckles = new Knuckles("knuckles", (short) 0x100, (short) 0x200);
            var control = knuckles.getMovementManager();
            knuckles.setRolling(rolling);
            knuckles.setAir(true);
            knuckles.setDoubleJumpFlag(1);
            knuckles.setXSpeed((short) 0x500);
            knuckles.setGSpeed((short) 0x500);
            knuckles.setYSpeed((short) 0x60);
            knuckles.setJumpInputPressed(true, false);
            method("storeInputState", boolean.class, boolean.class, boolean.class,
                    boolean.class, boolean.class).invoke(control, false, false, false, false, true);

            method("modeAirborne").invoke(control);

            assertEquals(rolling ? 0x500 : 0x504, knuckles.getXSpeed());
            assertEquals(rolling ? 0x98 : 0x80, knuckles.getYSpeed());
            assertEquals(1, knuckles.getDoubleJumpFlag());
        }
    }

    @Test
    void activeGlideHalvesSpeedStrictlyAboveNativeTopBoundary() throws Exception {
        for (GameRules gameRules : new GameRules[]{Kis2Rules.RULES, GameRules.SONIC_3K}) {
            rules(gameRules);
            for (int minimum : new int[]{0, 0x100, 0x7FF8, -0x110, -0x100}) {
                com.openggf.game.GameServices.camera().setMinY((short) minimum);
                short boundary = (short) (minimum + 0x10);
                for (int delta : new int[]{-1, 0, 1}) {
                    for (boolean left : new boolean[]{false, true}) {
                        player.setDoubleJumpFlag(1);
                        player.setDoubleJumpProperty((byte) (left ? 0x80 : 0));
                        player.setCentreY((short) (boundary + delta));
                        player.setGSpeed((short) 0x401); // Accelerates to odd $405 before the check.
                        player.setYSpeed((short) 0x80);
                        input(false, false, false, false, true, false);
                        invoke("updateKnucklesGlide");
                        boolean halve = minimum != -0x100 && player.getCentreY() < boundary;
                        int nativeX = left ? -0x405 : 0x405;
                        assertEquals(halve ? nativeX >> 1 : nativeX, player.getXSpeed(),
                                "X at minimum " + minimum + " delta " + delta);
                        assertEquals(halve ? 0x202 : 0x405, player.getGSpeed());
                        assertEquals(0x60, player.getYSpeed(), "Parachute update precedes the boundary check");
                        assertEquals((short) (boundary + delta), player.getCentreY(), "Speed control does not move Y");
                    }
                }
            }
        }
    }

    @Test
    void topBoundaryAppliesAfterSlowFallGravityAndDoesNotAffectOtherGlideStates() throws Exception {
        com.openggf.game.GameServices.camera().setMinY((short) 0);
        for (GameRules gameRules : new GameRules[]{Kis2Rules.RULES, GameRules.SONIC_3K}) {
            rules(gameRules);
            player.setDoubleJumpFlag(1);
            player.setDoubleJumpProperty((byte) 0);
            player.setCentreY((short) 15);
            player.setGSpeed((short) 0x3FF);
            player.setYSpeed((short) -1);
            input(false, false, false, false, true, false);
            invoke("updateKnucklesGlide");
            assertEquals(0x203, player.getGSpeed(), "Low-speed +8 precedes ASR");
            assertEquals(0x203, player.getXSpeed());
            assertEquals(0x1F, player.getYSpeed());
            for (int state : new int[]{0, 2}) {
                player.setDoubleJumpFlag(state);
                player.setXSpeed((short) -0x405);
                player.setGSpeed((short) 0x405);
                player.setYSpeed((short) 0x80);
                invoke("updateKnucklesGlide");
                assertEquals(-0x405, player.getXSpeed());
                assertEquals(0x405, player.getGSpeed());
                assertEquals(0x80, player.getYSpeed());
            }
        }
    }

    @Test
    void nonFlatGlideLandingResetsNativeAbilityAnimationsButPreservesLowerOnes() throws Exception {
        for (GameRules gameRules : new GameRules[]{Kis2Rules.RULES, GameRules.SONIC_3K}) {
            rules(gameRules);
            for (int angle : new int[]{0x20, 0x40, 0xD8, 0xDF}) {
                for (int animation : new int[]{0, 0x1F, 0x20, 0x21, 0x24, 0xFF}) {
                    player.setAir(true);
                    player.setAngle((byte) angle);
                    player.setDoubleJumpFlag(1);
                    player.setAbilityMappingFrameControl(true);
                    player.setForcedAnimationId(0x20);
                    player.setAnimationId(animation);
                    player.setGSpeed((short) 0x600);
                    player.setXSpeed((short) 0x580);
                    player.setYSpeed((short) 0x80);
                    invoke("glideHitFloor");
                    assertEquals(animation >= 0x20 ? 0 : animation, player.getAnimationId(),
                            "Native non-flat landing animation " + animation + " at angle " + angle);
                    assertFalse(player.getAir());
                    assertEquals(0, player.getDoubleJumpFlag());
                    assertEquals(-1, player.getForcedAnimationId());
                    assertEquals(0x600, player.getXSpeed());
                    assertEquals(0, player.getYSpeed());
                }
            }
        }
    }

    @Test
    void flatGlideLandingRetainsAnimationAndEntersAirborneSlide() throws Exception {
        for (GameRules gameRules : new GameRules[]{Kis2Rules.RULES, GameRules.SONIC_3K}) {
            rules(gameRules);
            for (int angle : new int[]{0, 0x1F, 0xE0, 0xFF}) {
                player.setAir(true);
                player.setAngle((byte) angle);
                player.setDoubleJumpFlag(1);
                player.setAnimationId(0x20);
                player.setForcedAnimationId(0x20);
                invoke("glideHitFloor");
                assertEquals(0x20, player.getAnimationId());
                assertEquals(0x20, player.getForcedAnimationId());
                assertEquals(3, player.getDoubleJumpFlag());
                assertTrue(player.getAir());
                assertEquals(0xCC, player.getMappingFrame());
            }
        }
    }

    @Test
    void airSteeringRetainsExistingSuperspeedBothDirectionsButStockS2Caps() throws Exception {
        for (GameRules rules : new GameRules[]{Kis2Rules.RULES, GameRules.SONIC_2}) {
            rules(rules);
            for (int direction : new int[]{-1, 1}) {
                player.setXSpeed((short) (direction * 0x900));
                player.setYSpeed((short) 0x100); // Outside upward drag window.
                player.setRollingJump(false);
                input(false, false, direction < 0, direction > 0, false, false);
                invoke("doChgJumpDir");
                assertEquals(direction * (rules == Kis2Rules.RULES ? 0x900 : player.getMax()),
                        player.getXSpeed());
            }
        }
    }

    @Test
    void skidPreservesSignedThresholdWordAndStillRejectsSteepAngles() throws Exception {
        Method skid = method("shouldTriggerGroundSkid", short.class, boolean.class);
        player.setAngle((byte) 0);
        assertFalse((boolean) skid.invoke(movement, (short) -0x3FF, true));
        assertTrue((boolean) skid.invoke(movement, (short) -0x400, true));
        assertFalse((boolean) skid.invoke(movement, (short) 0x3FF, false));
        assertTrue((boolean) skid.invoke(movement, (short) 0x400, false));
        player.setAngle((byte) 0x20);
        assertFalse((boolean) skid.invoke(movement, (short) 0x800, false));
        rules(GameRules.SONIC_2);
        player.setAngle((byte) 0);
        assertTrue((boolean) skid.invoke(movement, (short) -0x3FF, true),
                "Stock S2 retains the d0 low-byte clobber");
    }

    @Test
    void wallPushRequiresFacingIntoEitherWall() throws Exception {
        Method push = method("shouldSetGroundWallPush", int.class);
        for (Direction facing : new Direction[]{Direction.LEFT, Direction.RIGHT}) {
            player.setDirection(facing);
            assertEquals(facing == Direction.LEFT, push.invoke(movement, 0x40));
            assertEquals(facing == Direction.RIGHT, push.invoke(movement, 0xC0));
        }
        rules(GameRules.SONIC_2);
        assertTrue((boolean) push.invoke(movement, 0x40));
    }

    @Test
    void glideUsesSmallTerrainRadiiThenStandingTouchRadiiWithoutMovingCentre() throws Exception {
        player.setCentreX((short) 0x100);
        player.setCentreY((short) 0x200);
        player.setDoubleJumpFlag(1);
        player.setXSpeed((short) 0x400);
        player.setYSpeed((short) -1);
        player.restoreDefaultRadii();
        try (var terrain = mockStatic(com.openggf.physics.GlideWallGrabTerrain.class)) {
            terrain.when(() -> com.openggf.physics.GlideWallGrabTerrain.glideWallDistance(player, true, player.getLrbSolidBit() & 0xFF, (player.getTopSolidBit() & 0xFF) != 0x0C))
                    .thenAnswer(call -> {
                        assertEquals(10, player.getXRadius());
                        assertEquals(10, player.getYRadius());
                        return null;
                    });
            invoke("doGlideCollision");
            terrain.verify(() -> com.openggf.physics.GlideWallGrabTerrain.glideWallDistance(player, true, player.getLrbSolidBit() & 0xFF, (player.getTopSolidBit() & 0xFF) != 0x0C));
        }
        assertEquals(9, player.getXRadius());
        assertEquals(19, player.getYRadius());
        assertEquals(0x100, player.getCentreX());
        assertEquals(0x200, player.getCentreY());
        rules(GameRules.SONIC_3K);
        player.applyCustomRadii(10, 10);
        try (var terrain = mockStatic(com.openggf.physics.GlideWallGrabTerrain.class)) { invoke("doGlideCollision"); }
        assertEquals(10, player.getYRadius(), "S3K retains glide radii during touch response");
    }

    @Test
    void idleClimbKeepsFrameAndDoesNotDetachFromFloorButStockDoes() throws Exception {
        for (GameRules rules : new GameRules[]{Kis2Rules.RULES, GameRules.SONIC_3K}) {
            rules(rules);
            player.setCentreX((short) 0x100);
            player.setCentreY((short) 0x200);
            player.setSubpixelRaw(player.getCentreX() & 0xFFFF, player.getYSubpixelRaw());
            player.applyCustomRadii(10, 10);
            player.setDoubleJumpFlag(4);
            player.setDoubleJumpProperty((byte) 0);
            player.setMappingFrame(0xB9);
            player.setAir(true);
            input(false, false, false, false, false, false);
            try (var terrain = mockStatic(com.openggf.physics.GlideWallGrabTerrain.class)) {
                terrain.when(() -> com.openggf.physics.GlideWallGrabTerrain.climbVerticalDistance(player, false, false))
                        .thenReturn(new TerrainCheckResult(-3, (byte) 0, 1));
                invoke("updateWallClimb");
                if (rules == Kis2Rules.RULES) {
                    terrain.verifyNoInteractions();
                    assertEquals(4, player.getDoubleJumpFlag());
                    assertEquals(0xB9, player.getMappingFrame());
                    assertEquals(19, player.getYRadius());
                } else {
                    assertEquals(0, player.getDoubleJumpFlag());
                    assertFalse(player.getAir());
                }
            }
        }
    }

    @Test
    void freshSecondButtonReachesSuperWithoutReleaseAndReplaysAfterRestore() throws Exception {
        SuperStateController superState = mock(SuperStateController.class);
        when(superState.activateFromAirAbility()).thenReturn(true);
        player.setSuperStateController(superState);
        player.setAir(true);
        player.setJumping(true);
        player.setYSpeed((short) -0x300);
        input(false, false, false, false, true, false); // A held, no fresh edge.
        invoke("doJumpHeight");
        verifyNoInteractions(superState);
        var snapshot = movement.captureRewindState();
        input(false, false, false, false, true, true); // B edge while A remains held.
        invoke("doJumpHeight");
        verify(superState).activateFromAirAbility();
        movement.restoreRewindState(snapshot);
        input(false, false, false, false, true, true);
        invoke("doJumpHeight");
        verify(superState, times(2)).activateFromAirAbility();
    }

    @Test
    void turningTowardBalanceEdgeRestartsAtFrameFourAndPreservesRewindState() throws Exception {
        player.applyExternalPhysicsProfile(Kis2Physics.KNUCKLES);
        player.setAnimationProfile(new ScriptedVelocityAnimationProfile().setBalanceAnimId(6));
        player.setAnimationId(5);
        player.setAnimationFrameIndex(1);
        player.setAnimationTick(9);
        Method balance = method("setBalanceForEdge", boolean.class, boolean.class, int.class);
        balance.invoke(movement, true, true, 0); // Left edge, initially facing right.
        assertEquals(Direction.LEFT, player.getDirection());
        assertEquals(6, player.getAnimationId());
        assertEquals(4, player.getAnimationFrameIndex());
        assertEquals(0, player.getAnimationTick());
        assertEquals(6, player.getAnimationManager().captureRewindState().lastAnimationId());
        var state = player.captureRewindState();
        player.setAnimationFrameIndex(2);
        player.setAnimationTick(7);
        balance.invoke(movement, true, false, 0); // Already facing the edge.
        assertEquals(2, player.getAnimationFrameIndex());
        assertEquals(7, player.getAnimationTick());
        player.restoreRewindState(state);
        assertEquals(4, player.getAnimationFrameIndex());
        assertEquals(0, player.getAnimationTick());
        assertEquals(6, player.getAnimationManager().captureRewindState().lastAnimationId());
    }

    @Test
    void recordedOverlappingButtonsReachSuperThroughProductionInputPublication() throws Exception {
        var gameplay = TestEnvironment.activeGameplayMode();
        SpriteManager sprites = new SpriteManager();
        Camera camera = new Camera();
        camera.setMaxX((short) 0x3000);
        camera.setMaxY((short) 0x1000);
        camera.setMaxYTarget((short) 0x1000);
        gameplay.attachGameplayManagers(camera, new TimerManager(), new GameStateManager(),
                new FadeManager(), new GameRng(GameRng.Flavour.S1_S2),
                new DefaultSolidExecutionRegistry());
        gameplay.attachLevelManagers(new WaterSystem(), new ParallaxManager(),
                mock(TerrainCollisionManager.class), mock(CollisionSystem.class), sprites,
                mock(LevelManager.class));
        player.setCentreX((short) 0x100);
        player.setCentreY((short) 0x200);
        player.setAir(true);
        player.setJumping(true);
        player.setYSpeed((short) -0x300);
        SuperStateController superState = mock(SuperStateController.class);
        when(superState.activateFromAirAbility()).thenReturn(true);
        player.setSuperStateController(superState);
        sprites.addSprite(player);
        Bk2FrameInput heldA = new Bk2FrameInput(10, AbstractPlayableSprite.INPUT_JUMP,
                InputActionMasks.ACTION_A, false, "A held");
        Bk2FrameInput heldAAndB = new Bk2FrameInput(11, AbstractPlayableSprite.INPUT_JUMP,
                InputActionMasks.ACTION_A | InputActionMasks.ACTION_B, false, "A held; B pressed");
        InputHandler input = new InputHandler();
        input.setLogicalOverride(RecordedInputSnapshots.fromBk2(heldA, heldA));
        sprites.update(input);
        verify(superState, never()).activateFromAirAbility();
        input.setLogicalOverride(RecordedInputSnapshots.fromBk2(heldAAndB, heldA));
        assertEquals(InputActionMasks.ACTION_B,
                RecordedInputSnapshots.fromBk2(heldAAndB, heldA).player1().actionPressedMask());
        sprites.update(input);
        assertTrue(player.isJumpPressed());
        assertTrue(player.isJumpJustPressed());
        verify(superState).activateFromAirAbility();
    }

    @Test
    void temporaryClimbRadiiPreservePinnedTopLeftAndCentre() throws Exception {
        player.setCentreX((short) 0x100);
        player.setCentreY((short) 0x200);
        player.setSubpixelRaw(player.getCentreX() & 0xFFFF, player.getYSubpixelRaw());
        player.setDoubleJumpFlag(4);
        player.setMappingFrame(0xB9);
        int originalX = player.getX();
        int originalY = player.getY();
        input(false, false, false, false, false, false);
        for (int tick = 0; tick < 3; tick++) {
            try (var terrain = mockStatic(ObjectTerrainUtils.class)) { invoke("updateWallClimb"); }
            assertEquals(originalX, player.getX());
            assertEquals(originalY, player.getY());
            assertEquals(0x100, player.getCentreX());
            assertEquals(0x200, player.getCentreY());
            assertEquals(9, player.getXRadius());
            assertEquals(19, player.getYRadius());
        }
    }

    @Test
    void wallGrabStoresNativeCentreWordAndRetainsGlideAnimation() throws Exception {
        for (GameRules rules : new GameRules[]{Kis2Rules.RULES, GameRules.SONIC_3K}) {
            rules(rules);
            for (boolean right : new boolean[]{false, true}) {
                player.setCentreX((short) 0x9100);
                player.setCentreY((short) 0x200);
                player.setSubpixelRaw(0xABCD, 0x1234);
                player.setForcedAnimationId(0x20);
                try (var terrain = mockStatic(com.openggf.physics.GlideWallGrabTerrain.class)) {
                    terrain.when(() -> com.openggf.physics.GlideWallGrabTerrain.align(player, right, false))
                            .thenReturn(true);
                    method("glideHitWall", boolean.class).invoke(movement, right);
                }
                assertEquals(4, player.getDoubleJumpFlag());
                assertEquals(0x9100, player.getXSubpixelRaw(), "x_sub aliases the native wall anchor");
                assertEquals(0x1234, player.getYSubpixelRaw());
                assertEquals(0x20, player.getForcedAnimationId(), "the grab changes mappings, not anim(a0)");
                assertEquals(0xB7, player.getMappingFrame());
            }
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void nativeWallGrabPublishesAnimationStateBeforeWallRelease() throws Exception {
        String lockOn = System.getProperty("kis2.rom.path");
        assumeTrue(lockOn != null && Files.isRegularFile(Path.of(lockOn)), "KiS2 lock-on ROM required");
        var sk = RomTestUtils.ensureSonic3kRomAvailable();
        assumeTrue(sk != null, "S3&K character ROM required");
        var config = GameServices.configuration();
        config.setConfigValue(SonicConfiguration.ROMS_DIRECTORY,
                Path.of(lockOn).toAbsolutePath().getParent().toString());
        config.setConfigValue(SonicConfiguration.SONIC_3K_ROM, sk.getAbsolutePath());

        var settings = new GameplayCaptureSession.Settings(320, "knuckles", "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            var knuckles = assertInstanceOf(Knuckles.class, session.player());
            assertInstanceOf(Kis2SpecialStageProvider.class, knuckles.currentGameModule().getSpecialStageProvider());
            var nativeMovement = knuckles.getMovementManager();

            // EHZ1 right-wall ledge fit near the end of the act, before .checkFloorCommon
            // corrects Y by two pixels and publishes Knuckles_BeginClimb.success.
            knuckles.applyCustomRadii(10, 10);
            knuckles.setAir(true);
            knuckles.setDoubleJumpFlag(1);
            knuckles.setCentreX((short) 0x21F5);
            knuckles.setCentreY((short) 0x198);
            knuckles.setAnimationId(0x20);
            knuckles.setForcedAnimationId(0x20);
            knuckles.setMappingFrame(0xC0);
            knuckles.setAnimationTick(0x20);
            knuckles.setAnimationFrameIndex(3);

            method("glideHitWall", boolean.class).invoke(nativeMovement, true);
            assertEquals(4, knuckles.getDoubleJumpFlag(), "real EHZ terrain admits the grab");
            assertEquals(0x19A, knuckles.getCentreY());
            assertEquals(0x21F5, knuckles.getXSubpixelRaw());
            assertEquals(0xB7, knuckles.getMappingFrame());
            assertEquals(0x20, knuckles.getAnimationId());
            assertAll(
                    () -> assertEquals(0x7F, knuckles.getAnimationTick(), "grab duration"),
                    () -> assertEquals(0, knuckles.getAnimationFrameIndex(), "grab script cursor"));

            knuckles.setOnObject(true);
            method("updateWallClimb").invoke(nativeMovement);
            assertEquals(2, knuckles.getDoubleJumpFlag());
            assertEquals(0x21, knuckles.getAnimationId());
            assertEquals(0xCB, knuckles.getMappingFrame());
            assertEquals(7, knuckles.getAnimationTick(), "release duration");
            assertEquals(1, knuckles.getAnimationFrameIndex(), "release script cursor");
        }
    }

    @Test
    void displacedOrCarriedClimberDetachesWithoutSnappingBack() throws Exception {
        for (GameRules rules : new GameRules[]{Kis2Rules.RULES, GameRules.SONIC_3K}) {
            rules(rules);
            for (boolean carried : new boolean[]{false, true}) {
                player.setCentreX((short) (carried ? 0x100 : 0x101));
                player.setCentreY((short) 0x200);
                player.setSubpixelRaw(0x100, 0x5678);
                player.setDoubleJumpFlag(4);
                player.setOnObject(carried);
                player.setXSpeed((short) 0x80);
                player.setYSpeed((short) 0x40);
                invoke("updateWallClimb");
                assertEquals(2, player.getDoubleJumpFlag());
                assertEquals(carried ? 0x100 : 0x101, player.getCentreX());
                assertEquals(0x100, player.getXSubpixelRaw());
                assertEquals(0x5678, player.getYSubpixelRaw());
                assertEquals(0x80, player.getXSpeed(), "detach precedes the climb velocity clears");
                assertEquals(0x40, player.getYSpeed());
            }
        }
    }

    @Test
    void rewindRestoresNativeWallAnchorAndForwardDisplacementDetection() throws Exception {
        for (GameRules rules : new GameRules[]{Kis2Rules.RULES, GameRules.SONIC_3K}) {
            rules(rules);
            player.setCentreX((short) 0x9100);
            player.setCentreY((short) 0x200);
            player.setSubpixelRaw(0x9100, 0x5678);
            player.setDoubleJumpFlag(4);
            player.setDoubleJumpProperty((byte) 3);
            player.setOnObject(false);
            input(false, false, false, false, false, false);
            var snapshot = player.captureRewindState();
            com.openggf.sprites.NativePositionOps.addXPosPreserveSubpixel(player, 1);
            invoke("updateWallClimb");
            assertEquals(2, player.getDoubleJumpFlag());
            player.restoreRewindState(snapshot);
            try (var terrain = mockStatic(ObjectTerrainUtils.class)) { invoke("updateWallClimb"); }
            assertEquals(4, player.getDoubleJumpFlag());
            assertEquals(0x9100, player.getXSubpixelRaw());
            assertEquals((short) 0x9100, player.getCentreX());
            com.openggf.sprites.NativePositionOps.addXPosPreserveSubpixel(player, -1);
            invoke("updateWallClimb");
            assertEquals(2, player.getDoubleJumpFlag());
        }
    }

    @Test
    void ledgeTableHoldsSixSlotsAndGroundsWithNativeWordAdds() throws Exception {
        for (GameRules rules : new GameRules[]{Kis2Rules.RULES, GameRules.SONIC_3K}) {
            rules(rules);
            for (Direction facing : new Direction[]{Direction.LEFT, Direction.RIGHT}) {
                prepareLedge(facing);
                var animation = new PlayableSpriteAnimation(player);
                invoke("enterLedgeClimb");
                int sign = facing == Direction.RIGHT ? 1 : -1;
                assertEquals(0x100 + sign * 3, player.getCentreX());
                assertEquals(6, player.getAnimationTick());
                invoke("enterLedgeClimb");
                assertEquals(0x100 + sign * 3, player.getCentreX(), "mapping BD must not restart the entry");
                animation.update(0);
                for (int tick = 1; tick <= 18; tick++) {
                    invoke("updateLedgeClimb");
                    int step = tick / 6;
                    int dx = new int[]{3, 11, 3, 11}[step];
                    int dy = new int[]{-3, -13, -25, -30}[step];
                    assertEquals(0x100 + sign * dx - (tick == 18 && sign == -1 ? 1 : 0),
                            player.getCentreX(), "X at slot " + tick);
                    assertEquals(0x200 + dy, player.getCentreY(), "Y at slot " + tick);
                    assertEquals(0x100, player.getXSubpixelRaw());
                    assertEquals(0x5678, player.getYSubpixelRaw());
                    assertEquals(tick < 18, player.getAir());
                    animation.update(tick);
                }
                assertEquals(0, player.getDoubleJumpFlag());
                assertEquals(5, player.getAnimationId());
            }
        }
    }

    @Test
    void rewindMidLedgeHoldRestoresCountdownAndForwardFinish() throws Exception {
        prepareLedge(Direction.RIGHT);
        var animation = new PlayableSpriteAnimation(player);
        invoke("enterLedgeClimb");
        animation.update(0);
        for (int tick = 1; tick <= 3; tick++) {
            invoke("updateLedgeClimb");
            animation.update(tick);
        }
        var held = player.captureRewindState();
        for (int pass = 0; pass < 2; pass++) {
            if (pass != 0) player.restoreRewindState(held);
            assertEquals(2, player.getAnimationTick());
            for (int tick = 4; tick <= 18; tick++) {
                invoke("updateLedgeClimb");
                animation.update(tick);
            }
            assertEquals(0x10B, player.getCentreX());
            assertEquals(0x1E2, player.getCentreY());
            assertFalse(player.getAir());
            assertEquals(0x100, player.getXSubpixelRaw());
            assertEquals(0x5678, player.getYSubpixelRaw());
        }
    }

    @Test
    void reverseGravityLedgeMirrorsOnlyTheNativeYWordDelta() throws Exception {
        rules(GameRules.SONIC_3K);
        player.currentGameState().setReverseGravityActive(true);
        try {
            prepareLedge(Direction.RIGHT);
            invoke("enterLedgeClimb");
            assertEquals(0x103, player.getCentreX());
            assertEquals(0x203, player.getCentreY());
            assertEquals(0x100, player.getXSubpixelRaw());
            assertEquals(0x5678, player.getYSubpixelRaw());
        } finally {
            player.currentGameState().setReverseGravityActive(false);
        }
    }

    @Test
    void climbingWordStepsPreserveBothLowWords() throws Exception {
        for (GameRules rules : new GameRules[]{Kis2Rules.RULES, GameRules.SONIC_3K}) {
            rules(rules);
            for (boolean up : new boolean[]{false, true}) {
                prepareLedge(Direction.RIGHT);
                player.applyCustomRadii(10, 10);
                input(up, !up, false, false, false, false);
                try (var terrain = mockStatic(ObjectTerrainUtils.class);
                     var wall = mockStatic(com.openggf.physics.GlideWallGrabTerrain.class)) {
                    wall.when(() -> com.openggf.physics.GlideWallGrabTerrain.distanceFromWall(
                            eq(player), anyInt(), anyBoolean()))
                            .thenReturn(new TerrainCheckResult(0, (byte) 0, 1));
                    invoke("updateWallClimb");
                }
                assertEquals(0x200 + (up ? -1 : 1), player.getCentreY());
                assertEquals(0x100, player.getCentreX());
                assertEquals(0x100, player.getXSubpixelRaw());
                assertEquals(0x5678, player.getYSubpixelRaw());
            }
        }
    }

    @Test
    void descendingClimbKeepsContactWithSignedWidthInTheExtensionTile() throws Exception {
        for (boolean right : new boolean[]{true, false}) {
            prepareLedge(right ? Direction.RIGHT : Direction.LEFT);
            int centreX = right ? 0x105 : 0x11B;
            int extensionTileX = right ? 0x110 : 0x100;
            player.setCentreX((short) centreX);
            player.setSubpixelRaw(centreX, 0x5678);
            input(false, true, false, false, false, false);
            var level = mock(LevelManager.class);
            var desc = new com.openggf.level.ChunkDesc(0x3001);
            byte[] widths = new byte[16];
            java.util.Arrays.fill(widths, (byte) (right ? -16 : 16));
            var tile = new com.openggf.level.SolidTile(1, new byte[16], widths, (byte) 0);
            when(level.getChunkDescAt(anyByte(), anyInt(), anyInt())).thenAnswer(call ->
                    ((int) call.getArgument(1) & ~15) == extensionTileX ? desc : null);
            when(level.getChunkDescAt(anyByte(), anyInt(), anyInt(), anyBoolean())).thenAnswer(call ->
                    ((int) call.getArgument(1) & ~15) == extensionTileX ? desc : null);
            when(level.getSolidTileForChunkDesc(eq(desc), anyInt())).thenReturn(tile);
            when(level.getSolidTileForChunkDesc(eq(desc), anyInt(), anyBoolean())).thenReturn(tile);
            com.openggf.physics.GroundSensor.setLevelManager(level);
            try (var terrain = mockStatic(ObjectTerrainUtils.class, CALLS_REAL_METHODS)) {
                terrain.when(() -> ObjectTerrainUtils.checkRightWallDist(anyInt(), anyInt()))
                        .thenAnswer(call -> ObjectTerrainUtils.checkRightWallDist(level,
                                call.getArgument(0), call.getArgument(1)));
                terrain.when(() -> ObjectTerrainUtils.checkLeftWallDist(anyInt(), anyInt()))
                        .thenAnswer(call -> ObjectTerrainUtils.checkLeftWallDist(level,
                                call.getArgument(0), call.getArgument(1)));
                terrain.when(() -> ObjectTerrainUtils.checkFloorDist(anyInt(), anyInt()))
                        .thenReturn(TerrainCheckResult.noCollision());
                invoke("updateWallClimb");
                // FindWall2's signed-width path returns -16; the extension adds 16.
                // Exact contact retains climbing, including the left pre-mirror -1.
                assertEquals(4, player.getDoubleJumpFlag());
                assertEquals(0x201, player.getCentreY());
                assertEquals(centreX, player.getCentreX());
                assertEquals(centreX, player.getXSubpixelRaw());
                assertEquals(0x5678, player.getYSubpixelRaw());
            } finally {
                com.openggf.physics.GroundSensor.setLevelManager(null);
            }
        }
    }

    @Test
    void glideGrabsSignedWidthWallAndPreservesNativePositionWords() throws Exception {
        for (int solidBit : new int[]{13, 15}) {
            for (boolean right : new boolean[]{true, false}) {
                prepareLedge(right ? Direction.RIGHT : Direction.LEFT);
                player.setLrbSolidBit((byte) solidBit);
                player.setTopSolidBit((byte) (solidBit - 1));
                int centreX = right ? 0x10A : 0x115;
                int wallTileX = right ? 0x110 : 0x100;
                int alignedX = right ? 0x105 : 0x11B;
                player.setCentreX((short) centreX);
                player.setSubpixelRaw(0x1234, 0x5678);
                player.setDoubleJumpFlag(1);
                // Native Glide activation owns facing in this byte; velocity can be zeroed by contact.
                player.setDoubleJumpProperty((byte) (right ? 0 : 0x80));
                player.setXSpeed((short) (right ? 0x400 : -0x400));
                player.setYSpeed((short) 0x100);
                player.setGSpeed((short) 0x400);
                var level = mock(LevelManager.class);
                var desc = new com.openggf.level.ChunkDesc((3 << (solidBit - 1)) | 1);
                byte[] widths = new byte[16];
                java.util.Arrays.fill(widths, (byte) (right ? -16 : 16));
                var tile = new com.openggf.level.SolidTile(1, new byte[16], widths, (byte) 0);
                when(level.getChunkDescAt(anyByte(), anyInt(), anyInt())).thenAnswer(call ->
                        ((int) call.getArgument(1) & ~15) == wallTileX ? desc : null);
                when(level.getChunkDescAt(anyByte(), anyInt(), anyInt(), anyBoolean())).thenAnswer(call ->
                        ((int) call.getArgument(1) & ~15) == wallTileX ? desc : null);
                when(level.getSolidTileForChunkDesc(eq(desc), anyInt())).thenReturn(tile);
                when(level.getSolidTileForChunkDesc(eq(desc), anyInt(), anyBoolean())).thenReturn(tile);
                com.openggf.physics.GroundSensor.setLevelManager(level);
                try (var terrain = mockStatic(ObjectTerrainUtils.class, CALLS_REAL_METHODS)) {
                    terrain.when(() -> ObjectTerrainUtils.checkRightWallDist(anyInt(), anyInt()))
                            .thenAnswer(call -> ObjectTerrainUtils.checkRightWallDist(level,
                                    call.getArgument(0), call.getArgument(1)));
                    terrain.when(() -> ObjectTerrainUtils.checkLeftWallDist(anyInt(), anyInt()))
                            .thenAnswer(call -> ObjectTerrainUtils.checkLeftWallDist(level,
                                    call.getArgument(0), call.getArgument(1)));
                    terrain.when(() -> ObjectTerrainUtils.checkFloorDistWithFlipAwareAngle(anyInt(), anyInt()))
                            .thenReturn(TerrainCheckResult.noCollision());
                    invoke("doGlideCollision");
                    assertEquals(4, player.getDoubleJumpFlag());
                    assertEquals(alignedX, player.getCentreX());
                    assertEquals(alignedX, player.getXSubpixelRaw(), "BeginClimb stores the wall anchor in x_sub");
                    assertEquals(0x200, player.getCentreY());
                    assertEquals(0x5678, player.getYSubpixelRaw());
                    assertEquals(0, player.getXSpeed());
                    assertEquals(0, player.getYSpeed());
                    assertEquals(0xB7, player.getMappingFrame());
                } finally {
                    com.openggf.physics.GroundSensor.setLevelManager(null);
                }
            }
        }
    }

    @Test
    void wallReleasePublishesTheNativeFallCursorWithoutRestarting() throws Exception {
        prepareLedge(Direction.RIGHT);
        var animation = player.getAnimationManager();
        animation.publishPreviousAnimationId(0x20);
        invoke("letGoOfWall");
        assertEquals(2, player.getDoubleJumpFlag());
        assertEquals(0x21, player.getAnimationId());
        assertEquals(0x21, player.getForcedAnimationId());
        assertEquals(0x21, animation.captureRewindState().lastAnimationId());
        assertEquals(0xCB, player.getMappingFrame());
        assertEquals(7, player.getAnimationTick());
        assertEquals(1, player.getAnimationFrameIndex());
        assertFalse(player.isObjectMappingFrameControl());
    }

    @Test
    void wallJumpChangesShapeWithoutMovingEitherNativePositionWord() throws Exception {
        player.setAnimationProfile(new ScriptedVelocityAnimationProfile().setRollAnimId(2));
        for (GameRules gameRules : new GameRules[]{Kis2Rules.RULES, GameRules.SONIC_3K}) {
            rules(gameRules);
            for (Direction facing : new Direction[]{Direction.RIGHT, Direction.LEFT}) {
                player.setRolling(false);
                prepareLedge(facing);
                input(false, false, false, false, true, true);
                try (var terrain = mockStatic(ObjectTerrainUtils.class)) { invoke("updateWallClimb"); }
                assertEquals(0x100, player.getCentreX());
                assertEquals(0x200, player.getCentreY());
                assertEquals(0x100, player.getXSubpixelRaw());
                assertEquals(0x5678, player.getYSubpixelRaw());
                assertEquals(facing == Direction.RIGHT ? -0x400 : 0x400, player.getXSpeed());
                assertEquals(-0x380, player.getYSpeed());
                assertEquals(7, player.getXRadius());
                assertEquals(14, player.getYRadius());
                assertEquals(0, player.getDoubleJumpFlag());
                assertTrue(player.getRolling());
                assertEquals(2, player.getAnimationId());
            }
        }
    }

    @Test
    void glidePublishesPreviousAnimationSoWallJumpRestartsRollScript() throws Exception {
        player.setAnimationProfile(new ScriptedVelocityAnimationProfile().setRollAnimId(2));
        var scripts = new com.openggf.sprites.animation.SpriteAnimationSet();
        scripts.addScript(2, new com.openggf.sprites.animation.SpriteAnimationScript(7,
                java.util.List.of(0x9A, 0x96), com.openggf.sprites.animation.SpriteAnimationEndAction.LOOP, 0));
        player.setAnimationSet(scripts);
        var animation = player.getAnimationManager();
        animation.publishPreviousAnimationId(2);
        player.setAnimationId(2);
        player.setAnimationTick(6);
        player.setAnimationFrameIndex(1);
        invoke("setGlideAnimation");
        assertEquals(0x20, player.getAnimationId());
        assertEquals(0x20, animation.captureRewindState().lastAnimationId());
        assertEquals(0x20, player.getAnimationTick());
        assertEquals(0, player.getAnimationFrameIndex());
        prepareLedge(Direction.RIGHT);
        input(false, false, false, false, true, true);
        try (var terrain = mockStatic(ObjectTerrainUtils.class)) { invoke("updateWallClimb"); }
        animation.update(0);
        assertEquals(0x9A, player.getMappingFrame(), "Native anim/prev_anim change restarts the roll on the jump pass");
        assertEquals(2, animation.captureRewindState().lastAnimationId());
    }

    private void prepareLedge(Direction facing) {
        player.setCentreX((short) 0x100);
        player.setCentreY((short) 0x200);
        player.setSubpixelRaw(0x100, 0x5678);
        player.setDirection(facing);
        player.setMappingFrame(0xB7);
        player.setDoubleJumpFlag(4);
        player.setAbilityMappingFrameControl(true);
        player.setForcedAnimationId(0x20);
        player.setAir(true);
    }

    private void rules(GameRules rules) throws Exception {
        Field field = AbstractPlayableSprite.class.getDeclaredField("gameRules");
        field.setAccessible(true);
        field.set(player, rules);
    }

    private void input(boolean up, boolean down, boolean left, boolean right,
            boolean held, boolean edge) throws Exception {
        player.setJumpInputPressed(held, edge);
        method("storeInputState", boolean.class, boolean.class, boolean.class, boolean.class,
                boolean.class).invoke(movement, up, down, left, right, held);
    }

    private Method method(String name, Class<?>... parameters) throws Exception {
        Method method = PlayableSpriteMovement.class.getDeclaredMethod(name, parameters);
        method.setAccessible(true);
        return method;
    }

    private void invoke(String name) throws Exception { method(name).invoke(movement); }
}
