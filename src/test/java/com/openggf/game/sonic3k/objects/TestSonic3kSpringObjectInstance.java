package com.openggf.game.sonic3k.objects;

import com.openggf.tests.TestEnvironment;

import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameStateManager;
import com.openggf.game.PlayableEntity;
import com.openggf.game.session.SessionManager;
import com.openggf.tests.rules.SonicGame;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.game.solid.ContactKind;
import com.openggf.game.solid.DefaultSolidExecutionRegistry;
import com.openggf.game.solid.PlayerSolidContactResult;
import com.openggf.level.ChunkDesc;
import com.openggf.level.LevelManager;
import com.openggf.level.SolidTile;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectRegistry;
import com.openggf.camera.Camera;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RomObjectCodePointerProvider;
import com.openggf.level.objects.SolidContact;
import com.openggf.level.objects.SolidObjectParams;
import com.openggf.level.objects.SolidRoutineKind;
import com.openggf.level.objects.SolidRoutineProfile;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.game.GroundMode;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TestSonic3kSpringObjectInstance {

    @Test
    void verticalLaunchRestartsAnimationOnTheSameNativePass() throws Exception {
        TestableSprite main = new TestableSprite("sonic");
        ScriptedCheckpointSpring spring = new ScriptedCheckpointSpring(
                new ObjectSpawn(0x100, 0x100, Sonic3kObjectIds.SPRING, 0, 0, false, 0));
        spring.setServices(new QueryBackedServices(main, List.of())
                .withGameState(new GameStateManager()));
        spring.update(-1, main); // Obj_Spring initializes; the variant starts next pass.
        spring.setResults(Map.of(main, new PlayerSolidContactResult(
                ContactKind.TOP, true, false, false, false, null, null, 0)));
        spring.update(0, main);
        assertEquals(0xF000, main.getYSpeed() & 0xFFFF);
        Field mapping = Sonic3kSpringObjectInstance.class.getDeclaredField("mappingFrame");
        mapping.setAccessible(true);
        assertEquals(1, mapping.getInt(spring),
                "the triggered script executes after the native solid reaction, on this pass");
    }

    @Test
    void exposesNativeRoutinePointerWordForSidekickDespawnWatchdog() {
        Sonic3kSpringObjectInstance spring = new Sonic3kSpringObjectInstance(
                new ObjectSpawn(0x2D48, 0x0630, 0x07, 0x10, 0, false, 0));

        RomObjectCodePointerProvider pointer = assertInstanceOf(
                RomObjectCodePointerProvider.class, spring);
        assertEquals(0x0002, pointer.romObjectCodePointerHighWord(),
                "S3K Obj_Spring executes at $00023050, whose high word is compared by sub_13EFC");
    }

    private static class TestableSprite extends AbstractPlayableSprite {
        TestableSprite(String code) {
            super(code, (short) 0, (short) 0);
        }

        @Override
        public void draw() {
        }

        @Override
        public void defineSpeeds() {
        }

        @Override
        protected void createSensorLines() {
        }
    }

    private static final class QueryBackedServices extends TestObjectServices {
        private final PlayableEntity main;
        private final List<PlayableEntity> queriedSidekicks;

        QueryBackedServices(PlayableEntity main, List<PlayableEntity> queriedSidekicks) {
            this.main = main;
            this.queriedSidekicks = List.copyOf(queriedSidekicks);
            withIsolatedObjectManager();
        }

        @Override
        public ObjectPlayerQuery playerQuery() {
            return new ObjectPlayerQuery(() -> main, () -> queriedSidekicks);
        }

        @Override
        public List<PlayableEntity> sidekicks() {
            return List.of();
        }
    }

    private static final class SideCorrectingCheckpointSpring extends Sonic3kSpringObjectInstance {
        private final AbstractPlayableSprite player;

        SideCorrectingCheckpointSpring(ObjectSpawn spawn, AbstractPlayableSprite player) {
            super(spawn);
            this.player = player;
        }

        @Override
        protected PlayerSolidContactResult checkpointPlayer(PlayableEntity participant) {
            if (participant != player) {
                return null;
            }
            // Lower spring SolidObjectFull2 side correction at FBZ trace f12917:
            // x_pos $200B -> $2013 before sub_23190 applies its own -8 nudge.
            player.setCentreXPreserveSubpixel((short) (player.getCentreX() + 8));
            PlayerSolidContactResult side = new PlayerSolidContactResult(
                    ContactKind.SIDE, false, false, true, false,
                    null, null, -8);
            return side;
        }
    }

    private static final class ScriptedCheckpointSpring extends Sonic3kSpringObjectInstance {
        private Map<PlayableEntity, PlayerSolidContactResult> results = Map.of();

        ScriptedCheckpointSpring(ObjectSpawn spawn) {
            super(spawn);
        }

        void setResults(Map<PlayableEntity, PlayerSolidContactResult> results) {
            this.results = results;
        }

        @Override
        protected PlayerSolidContactResult checkpointPlayer(PlayableEntity player) {
            return results.get(player);
        }
    }

    private static final class RecordingCheckpointSpring extends Sonic3kSpringObjectInstance {
        private final List<PlayableEntity> checkpointOrder = new java.util.ArrayList<>();

        RecordingCheckpointSpring(ObjectSpawn spawn) {
            super(spawn);
        }

        @Override
        protected PlayerSolidContactResult checkpointPlayer(PlayableEntity player) {
            checkpointOrder.add(player);
            return super.checkpointPlayer(player);
        }
    }

    @BeforeEach
    void setUp() {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_3K);
    }

    @AfterEach
    void tearDown() {
        SessionManager.clear();
        GameModuleRegistry.reset();
    }

    @Test
    void exposesFullSolidRoutineProfileForVerticalAndHorizontalSprings() {
        Sonic3kSpringObjectInstance vertical = new Sonic3kSpringObjectInstance(
                new ObjectSpawn(0x100, 0x100, Sonic3kObjectIds.SPRING, 0x00, 0, false, 0));
        Sonic3kSpringObjectInstance horizontal = new Sonic3kSpringObjectInstance(
                new ObjectSpawn(0x100, 0x100, Sonic3kObjectIds.SPRING, 0x10, 0, false, 0));

        SolidRoutineProfile verticalProfile = vertical.getSolidRoutineProfile();
        SolidRoutineProfile horizontalProfile = horizontal.getSolidRoutineProfile();

        assertEquals(SolidRoutineKind.FULL_SOLID, verticalProfile.kind());
        // ROM SolidObject_cont uses an inclusive right edge for every Obj_Spring
        // variant (cmp.w d3,d0 / bhi.w, sonic3k.asm:41434-41441), not only the
        // horizontal one. AIZ1 CPU-Tails f4234 proved the vertical spring keeps
        // SolidObject side-contact/Status_Push alive when Tails' centre sits on
        // the spring's exact right edge.
        assertTrue(verticalProfile.inclusiveRightEdge());
        assertTrue(verticalProfile.bypassesOffscreenSolidGate());
        assertEquals(SolidRoutineKind.FULL_SOLID, horizontalProfile.kind());
        assertTrue(horizontalProfile.inclusiveRightEdge());
        assertTrue(horizontalProfile.bypassesOffscreenSolidGate());
    }

    @Test
    void nativeInitExecutionDoesNotRunHorizontalSpringRoutineUntilNextFrame() {
        // Obj_Spring rewrites (a0) to Obj_Spring_Horizontal through Spring_Common
        // and returns (sonic3k.asm:47540-47692). The horizontal routine therefore
        // cannot execute SolidObjectFull2_1P/sub_2326C until the next object pass.
        Sonic3kSpringObjectInstance spring = new Sonic3kSpringObjectInstance(
                new ObjectSpawn(0x14B8, 0x0770, Sonic3kObjectIds.SPRING, 0x10, 1, false, 0));
        TestableSprite tails = new TestableSprite("tails");
        tails.setCentreX((short) 0x14B5);
        tails.setCentreY((short) 0x0770);
        tails.setGSpeed((short) 0x24);
        spring.setServices(new QueryBackedServices(tails, List.of())
                .withGameState(new GameStateManager())
                .withIsolatedObjectManager());

        spring.update(1846, tails);
        assertFalse(spring.isSolidFor(tails),
                "Obj_Spring's init-only execution must not collide on its spawn frame");
        assertEquals(0x24, tails.getGSpeed(),
                "init must not run the horizontal proactive trigger");

        spring.update(1847, tails);
        assertTrue(spring.isSolidFor(tails),
                "Obj_Spring_Horizontal becomes executable on the following object pass");
    }

    @Test
    void reverseGravitySwapsVerticalSpringDirectionDuringNativeInit() throws Exception {
        GameStateManager gameState = new GameStateManager();
        gameState.setReverseGravityActive(true);

        Sonic3kSpringObjectInstance up = new Sonic3kSpringObjectInstance(
                new ObjectSpawn(0x100, 0x100, Sonic3kObjectIds.SPRING, 0x00, 0, false, 0));
        up.setServices(new TestObjectServices()
                .withGameState(gameState).withIsolatedObjectManager());
        invoke(up, "ensureInitialized");

        Sonic3kSpringObjectInstance down = new Sonic3kSpringObjectInstance(
                new ObjectSpawn(0x100, 0x100, Sonic3kObjectIds.SPRING, 0x20, 0, false, 0));
        down.setServices(new TestObjectServices()
                .withGameState(gameState).withIsolatedObjectManager());
        invoke(down, "ensureInitialized");

        assertEquals(4, intField(up, "springType"),
                "Reverse_gravity_flag swaps native UP to DOWN during Obj_Spring init");
        assertEquals(0, intField(down, "springType"),
                "Reverse_gravity_flag swaps native DOWN to UP during Obj_Spring init");
    }

    @Test
    void verticalSpringSolidParamsMatchRom() {
        Sonic3kSpringObjectInstance spring = new Sonic3kSpringObjectInstance(
                new ObjectSpawn(0x100, 0x100, Sonic3kObjectIds.SPRING, 0x00, 0, false, 0));

        SolidObjectParams params = spring.getSolidParams();

        assertEquals(27, params.halfWidth());
        assertEquals(8, params.airHalfHeight());
        assertEquals(16, params.groundHalfHeight(),
                "S3K vertical springs use d3=$10 in the ROM standing path");
    }

    @Test
    void upSpringPositionNudgePreservesYSubpixel() throws Exception {
        Sonic3kSpringObjectInstance spring = new Sonic3kSpringObjectInstance(
                new ObjectSpawn(0x100, 0x100, Sonic3kObjectIds.SPRING, 0x00, 0, false, 0));
        spring.setServices(new TestObjectServices().withGameState(new GameStateManager())
                .withIsolatedObjectManager());
        invoke(spring, "ensureInitialized");

        TestableSprite player = new TestableSprite("sonic");
        player.setCentreY((short) 0x0100);
        player.setSubpixelRaw(0, 0x5200);

        invoke(spring, "applyUpSpring", new Class<?>[]{AbstractPlayableSprite.class}, player);

        assertEquals(0x0108, player.getCentreY() & 0xFFFF);
        assertEquals(0x5200, player.getYSubpixelRaw(),
                "ROM addq.w to y_pos preserves the existing subpixel fraction");
    }

    @Test
    void upSpringPreservesGSpeedWhenSubtypeDoesNotOverrideInertia() throws Exception {
        Sonic3kSpringObjectInstance spring = new Sonic3kSpringObjectInstance(
                new ObjectSpawn(0x100, 0x100, Sonic3kObjectIds.SPRING, 0x00, 0, false, 0));
        spring.setServices(new TestObjectServices().withGameState(new GameStateManager())
                .withIsolatedObjectManager());
        invoke(spring, "ensureInitialized");

        TestableSprite player = new TestableSprite("sonic");
        player.setXSpeed((short) 0x0240);
        player.setGSpeed((short) 0x0B54);

        invoke(spring, "applyUpSpring", new Class<?>[]{AbstractPlayableSprite.class}, player);

        assertEquals(0x0240, player.getXSpeed() & 0xFFFF,
                "Up spring without subtype bit 7 should leave xSpeed unchanged");
        assertEquals(0x0B54, player.getGSpeed() & 0xFFFF,
                "ROM up spring leaves inertia untouched unless subtype bit 0 overrides it");
    }

    @Test
    void horizontalSpringPositionNudgePreservesXSubpixelAndUsesMoveLock() throws Exception {
        Sonic3kSpringObjectInstance spring = new Sonic3kSpringObjectInstance(
                new ObjectSpawn(0x0200, 0x0100, Sonic3kObjectIds.SPRING, 0x10, 0, false, 0));
        spring.setServices(new TestObjectServices().withGameState(new GameStateManager())
                .withIsolatedObjectManager());
        invoke(spring, "ensureInitialized");

        TestableSprite player = new TestableSprite("sonic");
        player.setCentreX((short) 0x0200);
        player.setSubpixelRaw(0x3700, 0);

        invoke(spring, "applyHorizontalSpring", new Class<?>[]{AbstractPlayableSprite.class}, player);

        assertEquals(0x01F8, player.getCentreX() & 0xFFFF);
        assertEquals(0x3700, player.getXSubpixelRaw(),
                "ROM addq/subi.w x_pos during horizontal spring launch preserves x_sub");
        assertEquals(0x1000, player.getXSpeed() & 0xFFFF);
        assertEquals(0x1000, player.getGSpeed() & 0xFFFF);
        assertEquals(15, player.getMoveLockTimer());
        assertFalse(player.getAir(), "Horizontal springs keep the player grounded");
    }

    @Test
    void stackedHorizontalSpringsResolveSolidBeforeProactiveTrigger() throws Exception {
        TestableSprite player = new TestableSprite("sonic");
        player.setCentreX((short) 0x2013);
        player.setCentreY((short) 0x08AC);
        player.setSubpixelRaw(0x2D00, 0);
        player.setXSpeed((short) 0xFE54);
        player.setGSpeed((short) 0xFE54);

        Sonic3kSpringObjectInstance upper = new Sonic3kSpringObjectInstance(
                new ObjectSpawn(0x2000, 0x0890, Sonic3kObjectIds.SPRING, 0x10, 0, false, 0));
        upper.setServices(new TestObjectServices().withGameState(new GameStateManager())
                .withIsolatedObjectManager());
        invoke(upper, "ensureInitialized");
        invoke(upper, "applyHorizontalSpring",
                new Class<?>[]{AbstractPlayableSprite.class}, player);
        assertEquals(0x200B, player.getCentreX() & 0xFFFF,
                "Upper spring sub_23190 supplies the first -8 x_pos nudge");

        Sonic3kSpringObjectInstance lower = new SideCorrectingCheckpointSpring(
                new ObjectSpawn(0x2000, 0x08B0, Sonic3kObjectIds.SPRING, 0x10, 0, false, 0), player);
        lower.setServices(new QueryBackedServices(player, List.of())
                .withGameState(new GameStateManager()));

        lower.update(0, player);

        assertEquals(0x200B, player.getCentreX() & 0xFFFF,
                "Obj_Spring_Horizontal must run SolidObjectFull2 before sub_2326C: "
                        + "the lower spring's +8 side correction and -8 launch nudge cancel");
        assertEquals(0x2D00, player.getXSubpixelRaw());
        assertEquals(0x1000, player.getXSpeed() & 0xFFFF);
        assertEquals(0x1000, player.getGSpeed() & 0xFFFF);
    }

    @Test
    void objectManagerStackedHorizontalSpringsPreserveNativePushNudgeCancellation() {
        TestableSprite player = fbzFrontierPlayer("sonic", 0x2013, 0x08AC);
        TestableSprite nativeP2 = fbzFrontierPlayer("tails_p2", 0x2153, 0x0878);
        TestableSprite extraSidekick = fbzFrontierPlayer("knuckles_p3", 0x2300, 0x0800);

        Sonic3kSpringObjectInstance upper = new Sonic3kSpringObjectInstance(
                new ObjectSpawn(0x2000, 0x0890, Sonic3kObjectIds.SPRING, 0x10, 0, false, 0));
        Sonic3kSpringObjectInstance lower = new Sonic3kSpringObjectInstance(
                new ObjectSpawn(0x2000, 0x08B0, Sonic3kObjectIds.SPRING, 0x10, 0, false, 0));
        ObjectManager manager = objectManagerWithPlayers(
                player, List.of(nativeP2, extraSidekick), upper, lower);

        upper.update(-1, player);
        lower.update(-1, player);
        manager.update(0, player, List.of(nativeP2, extraSidekick), 0,
                false, true, true);

        assertEquals(0x200B, player.getCentreX() & 0xFFFF,
                "Real SolidObjectFull2 resolution must cancel the lower spring's launch nudge");
        assertEquals(0x2D00, player.getXSubpixelRaw());
        assertEquals(0x1000, player.getXSpeed() & 0xFFFF);
        assertEquals(0x1000, player.getGSpeed() & 0xFFFF);
        assertEquals(0x2153, nativeP2.getCentreX() & 0xFFFF,
                "Distant native P2 must not participate in the stacked-spring contact");
        assertEquals(0x2300, extraSidekick.getCentreX() & 0xFFFF,
                "Distant extension sidekicks must not perturb native spring ordering");
    }

    @Test
    void extraSidekickSolidReactionCannotSuppressNativeProactiveTrigger() {
        TestableSprite main = fbzFrontierPlayer("sonic", 0x2020, 0x0100);
        main.setGSpeed((short) 0x0400);
        TestableSprite nativeP2 = fbzFrontierPlayer("tails_p2", 0x0300, 0x0100);
        TestableSprite extra = fbzFrontierPlayer("knuckles_p3", 0x2013, 0x0100);

        ScriptedCheckpointSpring spring = new ScriptedCheckpointSpring(
                new ObjectSpawn(0x2000, 0x0100, Sonic3kObjectIds.SPRING, 0x10, 0, false, 0));
        PlayerSolidContactResult extraSide = new PlayerSolidContactResult(
                ContactKind.SIDE, false, false, true, false, null, null, -8);
        spring.setResults(Map.of(extra, extraSide));
        spring.setServices(new QueryBackedServices(main, List.of(nativeP2, extra))
                .withGameState(new GameStateManager()));

        spring.update(-1, main);
        spring.update(0, main);

        assertEquals(0x2018, main.getCentreX() & 0xFFFF,
                "Native P1 sub_2326C must run before extension-only checkpoint reactions");
        assertEquals(0x1000, main.getXSpeed() & 0xFFFF);
        assertEquals(0x200B, extra.getCentreX() & 0xFFFF,
                "Extra sidekicks retain their labelled post-native solid spring reaction");
    }

    @Test
    void objectManagerPairsRealSolidReactionInP1P2ThenExtraOrderExactlyOnce() {
        TestableSprite p1 = fbzFrontierPlayer("sonic", 0x2013, 0x0100);
        TestableSprite p2 = fbzFrontierPlayer("tails_p2", 0x2012, 0x0100);
        TestableSprite extra = fbzFrontierPlayer("knuckles_p3", 0x2011, 0x0100);
        p1.setGSpeed((short) 0x0400);
        p2.setGSpeed((short) 0x0400);
        extra.setGSpeed((short) 0x0400);
        RecordingCheckpointSpring spring = new RecordingCheckpointSpring(
                new ObjectSpawn(0x2000, 0x0100, Sonic3kObjectIds.SPRING, 0x10, 0, false, 0));
        ObjectManager manager = objectManagerWithPlayers(p1, List.of(p2, extra), spring);

        manager.update(0x1EFF, p1, List.of(p2, extra), 0,
                false, true, true);
        manager.update(0x1F00, p1, List.of(p2, extra), 0,
                false, true, true);

        assertEquals(List.of(p1, p2, extra), spring.checkpointOrder,
                "Obj_Spring_Horizontal must pair one real solid pass/reaction per participant in native order");
        assertEquals(0x200B, p1.getCentreX() & 0xFFFF);
        assertEquals(0x200B, p2.getCentreX() & 0xFFFF);
        assertEquals(0x200B, extra.getCentreX() & 0xFFFF);
        assertEquals(0x1000, p1.getXSpeed() & 0xFFFF);
        assertEquals(0x1000, p2.getXSpeed() & 0xFFFF);
        assertEquals(0x1000, extra.getXSpeed() & 0xFFFF);
    }

    @Test
    void airborneHorizontalSpringSideContactLaunchesWithoutGroundPushingFlag() throws Exception {
        Sonic3kSpringObjectInstance spring = new Sonic3kSpringObjectInstance(
                new ObjectSpawn(0x0200, 0x0100, Sonic3kObjectIds.SPRING, 0x10, 0, false, 0));
        spring.setServices(new TestObjectServices().withGameState(new GameStateManager())
                .withIsolatedObjectManager());
        invoke(spring, "ensureInitialized");

        TestableSprite player = new TestableSprite("sonic");
        player.setCentreX((short) 0x0208);
        player.setAir(true);
        player.setRolling(true);
        player.setXSpeed((short) -0x05CF);
        player.setGSpeed((short) -0x05CF);

        spring.onSolidContact(player, new SolidContact(false, true, false, false, false, 0, false), 0);

        assertEquals(0x0200, player.getCentreX() & 0xFFFF,
                "sub_23190 applies the horizontal spring nudge even for airborne side contact");
        assertEquals(0x1000, player.getXSpeed() & 0xFFFF);
        assertEquals(0x1000, player.getGSpeed() & 0xFFFF);
        assertEquals(true, player.getAir(),
                "sub_23190 does not clear Status_InAir for an airborne side-contact launch");
    }

    @Test
    void allSpringVariantsUseInclusiveSolidRightEdge() throws Exception {
        Sonic3kSpringObjectInstance horizontal = new Sonic3kSpringObjectInstance(
                new ObjectSpawn(0x0200, 0x0100, Sonic3kObjectIds.SPRING, 0x10, 0, false, 0));
        horizontal.setServices(new TestObjectServices().withGameState(new GameStateManager())
                .withIsolatedObjectManager());
        invoke(horizontal, "ensureInitialized");

        Sonic3kSpringObjectInstance vertical = new Sonic3kSpringObjectInstance(
                new ObjectSpawn(0x0200, 0x0100, Sonic3kObjectIds.SPRING, 0x00, 0, false, 0));
        vertical.setServices(new TestObjectServices().withGameState(new GameStateManager())
                .withIsolatedObjectManager());
        invoke(vertical, "ensureInitialized");

        // Every Obj_Spring variant resolves solidity through SolidObjectFull2_1P
        // -> SolidObject_cont, whose x-window rejects only with bhi (d0 > d1*2),
        // making the right edge inclusive (sonic3k.asm:41434-41441). AIZ1 f4234.
        assertEquals(true, horizontal.usesInclusiveRightEdge(),
                "Obj_Spring_Horizontal uses SolidObjectFull2_1P, whose x-window rejects with bhi");
        assertEquals(true, vertical.usesInclusiveRightEdge(),
                "Obj_Spring (vertical) also reaches SolidObject_cont's inclusive bhi x-window");
    }

    @Test
    void horizontalSpringLandingHandoffTriggersOnDescendingAirborneFrame() throws Exception {
        Sonic3kSpringObjectInstance spring = new Sonic3kSpringObjectInstance(
                new ObjectSpawn(0x1D37, 0x08B0, Sonic3kObjectIds.SPRING, 0x12, 1, false, 0));
        spring.setServices(new TestObjectServices().withGameState(new GameStateManager())
                .withLevelManager(landingTerrain((byte) 13, false)));
        invoke(spring, "ensureInitialized");

        TestableSprite tooEarly = new TestableSprite("tails_p2");
        tooEarly.setCentreX((short) 0x1D21);
        tooEarly.setCentreY((short) 0x08AF);
        tooEarly.setAir(true);
        tooEarly.setXSpeed((short) -0x0048);
        tooEarly.setYSpeed((short) 0x0150);

        invoke(spring, "checkHorizontalApproach", new Class<?>[]{AbstractPlayableSprite.class}, tooEarly);
        assertEquals(0xFFB8, tooEarly.getXSpeed() & 0xFFFF,
                "The foot probes must penetrate the terrain before the landing handoff");

        TestableSprite player = new TestableSprite("tails_p2");
        player.setCentreX((short) 0x1D21);
        player.setCentreY((short) 0x08B0);
        player.setAir(true);
        player.setXSpeed((short) -0x0048);
        player.setYSpeed((short) 0x0150);
        player.setGSpeed((short) 0);
        player.setAngle((byte) 0xCE);
        player.setGroundMode(GroundMode.RIGHTWALL);

        invoke(spring, "checkHorizontalApproach", new Class<?>[]{AbstractPlayableSprite.class}, player);

        assertEquals(0x1D29, player.getCentreX() & 0xFFFF,
                "CNZ F3649: flipped horizontal spring applies the ROM +8 x_pos nudge");
        assertEquals(0xF600, player.getXSpeed() & 0xFFFF);
        assertEquals(0xF600, player.getGSpeed() & 0xFFFF);
        assertEquals(0, player.getAngle() & 0xFF,
                "The same-frame landing handoff must clear the cage-orbit angle before the spring launch");
        assertEquals(GroundMode.GROUND, player.getGroundMode(),
                "The same-frame landing handoff must mirror ROM's grounded mode before sub_2326C fires");
        assertFalse(player.getAir(),
                "The handoff mirrors ROM's same-frame air->ground transition before the horizontal spring launch");
    }

    // Real ObjectTerrainUtils tile sampling, with only the level lookup supplied.
    // At y=$8B0 the standing foot is $8C3: height 12 yields distance 0,
    // height 13 yields -1. The slope leaves one foot above the surface.
    private static LevelManager landingTerrain(byte height, boolean slope) {
        LevelManager level = mock(LevelManager.class);
        when(level.getObjectManager()).thenReturn(
                new TestObjectServices().withIsolatedObjectManager().objectManager());
        ChunkDesc desc = new ChunkDesc(7 | 0x1000);
        byte[] heights = new byte[SolidTile.TILE_SIZE_IN_ROM];
        Arrays.fill(heights, height);
        if (slope) heights[8] = 10;
        SolidTile tile = new SolidTile(7, heights,
                new byte[SolidTile.TILE_SIZE_IN_ROM], (byte) (slope ? 0x20 : 0));
        when(level.getChunkDescAt(eq((byte) 0), anyInt(), anyInt())).thenReturn(desc);
        when(level.getSolidTileForChunkDesc(eq(desc), eq(0x0C), anyBoolean())).thenReturn(tile);
        return level;
    }

    @Test
    void horizontalLandingRequiresPenetrationAndRejectsMissingOrEmptyTerrain() throws Exception {
        assertLandingHandoff(null, false, false);
        assertLandingHandoff(mock(LevelManager.class), false, false);
        assertLandingHandoff(landingTerrain((byte) 11, false), false, false);
        assertLandingHandoff(landingTerrain((byte) 12, false), false, false);
        assertLandingHandoff(landingTerrain((byte) 13, false), false, true);
        assertLandingHandoff(landingTerrain((byte) 13, true), false, true);
        assertLandingHandoff(landingTerrain((byte) 13, false), true, false);
    }

    private void assertLandingHandoff(LevelManager level, boolean underwater, boolean launches) throws Exception {
        Sonic3kSpringObjectInstance spring = new Sonic3kSpringObjectInstance(
                new ObjectSpawn(0x1D37, 0x08B0, Sonic3kObjectIds.SPRING, 0x12, 1, false, 0));
        spring.setServices(new TestObjectServices().withGameState(new GameStateManager())
                .withLevelManager(level).withIsolatedObjectManager());
        invoke(spring, "ensureInitialized");
        TestableSprite player = new TestableSprite("tails_p2");
        player.setCentreX((short) 0x1D21);
        player.setCentreY((short) 0x08B0);
        player.setAir(true);
        player.setInWater(underwater);
        player.setXSpeed((short) -0x48);
        player.setYSpeed((short) 0x150);
        invoke(spring, "checkHorizontalApproach", new Class<?>[]{AbstractPlayableSprite.class}, player);
        assertEquals(launches ? (short) -0xA00 : (short) -0x48, player.getXSpeed());
        assertEquals(!launches, player.getAir());
    }

    @Test
    void horizontalApproachUsesRomHalfOpenCoordinateWindow() throws Exception {
        Sonic3kSpringObjectInstance spring = new Sonic3kSpringObjectInstance(
                new ObjectSpawn(0x1888, 0x0330, Sonic3kObjectIds.SPRING, 0x10, 0, false, 0));
        spring.setServices(new TestObjectServices().withGameState(new GameStateManager())
                .withIsolatedObjectManager());
        invoke(spring, "ensureInitialized");

        TestableSprite player = new TestableSprite("tails_p2");
        player.setCentreX((short) 0x18B0); // springX + $28: bhs rejects.
        player.setCentreY((short) 0x0347);
        player.setGSpeed((short) 0x0312);

        invoke(spring, "checkHorizontalApproach", new Class<?>[]{AbstractPlayableSprite.class}, player);
        assertEquals(0x18B0, player.getCentreX() & 0xFFFF,
                "sub_2326C rejects the exclusive +$28 X edge");
        assertEquals(0, player.getXSpeed());

        player.setCentreX((short) 0x18AF); // springX + $27: inside.
        invoke(spring, "checkHorizontalApproach", new Class<?>[]{AbstractPlayableSprite.class}, player);
        assertEquals(0x18A7, player.getCentreX() & 0xFFFF);
        assertEquals(0x1000, player.getXSpeed() & 0xFFFF);
    }

    @Test
    void horizontalApproachFiresForStationaryPlayerInsideHalfOpenYWindow() throws Exception {
        // sub_2326C only rejects a negative (flipped: positive) ground_vel, so a player that
        // friction brings to rest in front of the spring fires it (soz_completerun row 40690).
        Sonic3kSpringObjectInstance spring = new Sonic3kSpringObjectInstance(
                new ObjectSpawn(0x1C86, 0x03B0, Sonic3kObjectIds.SPRING, 0x12, 0, false, 0));
        spring.setServices(new TestObjectServices().withGameState(new GameStateManager())
                .withIsolatedObjectManager());
        invoke(spring, "ensureInitialized");

        TestableSprite player = new TestableSprite("sonic");
        player.setCentreX((short) 0x1C9D);
        player.setCentreY((short) 0x03C8); // springY + $18: bhs rejects.
        player.setGSpeed((short) 0);
        invoke(spring, "checkHorizontalApproach", new Class<?>[]{AbstractPlayableSprite.class}, player);
        assertEquals(0, player.getXSpeed(), "sub_2326C rejects the exclusive +$18 Y edge");

        player.setCentreY((short) 0x03AC);
        invoke(spring, "checkHorizontalApproach", new Class<?>[]{AbstractPlayableSprite.class}, player);
        assertEquals(0x1C95, player.getCentreX() & 0xFFFF);
        assertEquals(0x0A00, player.getXSpeed() & 0xFFFF);

        Sonic3kSpringObjectInstance flipped = new Sonic3kSpringObjectInstance(
                new ObjectSpawn(0x1C86, 0x03B0, Sonic3kObjectIds.SPRING, 0x12, 1, false, 0));
        flipped.setServices(new TestObjectServices().withGameState(new GameStateManager())
                .withIsolatedObjectManager());
        invoke(flipped, "ensureInitialized");
        TestableSprite atEdge = new TestableSprite("sonic");
        atEdge.setCentreX((short) 0x1C86); // flipped window is [x-$28, x).
        atEdge.setCentreY((short) 0x03AC);
        invoke(flipped, "checkHorizontalApproach", new Class<?>[]{AbstractPlayableSprite.class}, atEdge);
        assertEquals(0, atEdge.getXSpeed(), "flipped sub_2326C rejects x_pos(a1) == x_pos(a0)");
    }

    @Test
    void underwaterAirborneHorizontalSpringApproachDoesNotUseLandingHandoff() throws Exception {
        Sonic3kSpringObjectInstance spring = new Sonic3kSpringObjectInstance(
                new ObjectSpawn(0x031A, 0x0610, Sonic3kObjectIds.SPRING, 0x10, 1, true, 0));
        spring.setServices(new TestObjectServices().withGameState(new GameStateManager())
                .withIsolatedObjectManager());
        invoke(spring, "ensureInitialized");

        TestableSprite player = new TestableSprite("tails_p2");
        player.setCentreX((short) 0x02F2);
        player.setCentreY((short) 0x0611);
        player.setAir(true);
        player.setInWater(true);
        player.setXSpeed((short) 0x0300);
        player.setYSpeed((short) 0x0390);
        player.setGSpeed((short) 0xFFD0);

        invoke(spring, "checkHorizontalApproach", new Class<?>[]{AbstractPlayableSprite.class}, player);

        assertEquals(0x02F2, player.getCentreX() & 0xFFFF,
                "HCZ F624: underwater airborne Tails must not receive the horizontal-spring x_pos nudge");
        assertEquals(0x0300, player.getXSpeed() & 0xFFFF);
        assertEquals(0x0390, player.getYSpeed() & 0xFFFF,
                "Underwater airborne approach keeps fall velocity instead of clearing y_vel for a grounded handoff");
        assertTrue(player.getAir());
    }

    @Test
    void horizontalApproachProcessesNativeP2ThenAdditionalSidekicks() {
        Sonic3kSpringObjectInstance spring = new Sonic3kSpringObjectInstance(
                new ObjectSpawn(0x0200, 0x0100, Sonic3kObjectIds.SPRING, 0x10, 0, false, 0));

        TestableSprite main = new TestableSprite("sonic");
        main.setCentreX((short) 0x0100);
        main.setCentreY((short) 0x0100);
        main.setGSpeed((short) 0x0400);

        TestableSprite nativeP2 = new TestableSprite("tails");
        nativeP2.setCentreX((short) 0x0220);
        nativeP2.setCentreY((short) 0x0100);
        nativeP2.setGSpeed((short) 0x0400);

        TestableSprite extraSidekick = new TestableSprite("knuckles");
        extraSidekick.setCentreX((short) 0x0218);
        extraSidekick.setCentreY((short) 0x0100);
        extraSidekick.setGSpeed((short) 0x0400);

        spring.setServices(new QueryBackedServices(main, List.of(nativeP2, extraSidekick))
                .withGameState(new GameStateManager())
                .withIsolatedObjectManager());

        spring.update(0, main); // Obj_Spring init-only execution
        spring.update(1, main); // Obj_Spring_Horizontal

        assertEquals(0x0218, nativeP2.getCentreX() & 0xFFFF,
                "ROM Player_2 approach block should resolve native P2 through ObjectPlayerQuery");
        assertEquals(0x1000, nativeP2.getXSpeed() & 0xFFFF);
        assertNotEquals(0x0218, extraSidekick.getCentreX() & 0xFFFF,
                "Extra sidekicks must receive the horizontal spring safety launch after native P2");
        assertNotEquals(0, extraSidekick.getXSpeed());
    }

    @Test
    void upSpringRestoresControlAndClearsStatusOnObjAfterSettingAir() throws Exception {
        // ROM cite: sub_22F98 (sonic3k.asm:47763-47764)
        //   bset #1,status(a1)   ; Status_InAir
        //   bclr #3,status(a1)   ; Status_OnObj
        // SolidObjectFull2_1P just landed the player on the spring (set OnObj=1);
        // the trigger sub immediately clears it as the player launches off.
        // Without this clear, OnObj remains true into subsequent frames where
        // ROM has it cleared (causes mid-frame Tails CPU follow-steering bias
        // at loc_13DA6 / sonic3k.asm:26730).
        Sonic3kSpringObjectInstance spring = new Sonic3kSpringObjectInstance(
                new ObjectSpawn(0x100, 0x100, Sonic3kObjectIds.SPRING, 0x00, 0, false, 0));
        spring.setServices(new TestObjectServices().withGameState(new GameStateManager())
                .withIsolatedObjectManager());
        invoke(spring, "ensureInitialized");

        TestableSprite player = new TestableSprite("sonic");
        player.setOnObject(true); // mirrors SolidObjectFull2_1P landing-bset
        player.setAir(false);
        player.setJumping(true);
        player.setHurt(true);

        invoke(spring, "applyUpSpring", new Class<?>[]{AbstractPlayableSprite.class}, player);

        assertFalse(player.isOnObject(),
                "ROM sub_22F98 (sonic3k.asm:47723-47724) bclr Status_OnObj after setting Status_InAir");
        assertFalse(player.isJumping(),
                "ROM sub_22F98 clears jumping so jump release cannot cap the spring launch");
        assertFalse(player.isHurt(),
                "ROM sub_22F98 writes routine=2, ending hurt routine 4 when the spring launches");
    }

    @Test
    void horizontalAndDownSpringsClearDoubleJumpFlagButUpSpringKeepsIt() throws Exception {
        // loc_2324C (sonic3k.asm:47989-47993) and loc_2346C (48183-48188) write
        // double_jump_flag=0; sub_22F98 (47759-47811) does not. Super Knuckles
        // ICZ f6971: a glide fall into a horizontal spring must end the fall so
        // the next frame applies air control and the Walk anim.
        TestableSprite horizontalPlayer = launch(0x10, "applyHorizontalSpring");
        assertEquals(0, horizontalPlayer.getDoubleJumpFlag(),
                "sub_23190's tail clears double_jump_flag");
        assertEquals(-1, horizontalPlayer.getForcedAnimationId(),
                "loc_231BE's anim=0 write replaces the glide-drop pose");
        TestableSprite downPlayer = launch(0x20, "applyDownSpring");
        assertEquals(0, downPlayer.getDoubleJumpFlag(),
                "sub_233CA's tail clears double_jump_flag");
        TestableSprite upPlayer = launch(0x00, "applyUpSpring");
        assertEquals(2, upPlayer.getDoubleJumpFlag(),
                "sub_22F98 leaves double_jump_flag untouched");
        assertEquals(glideDropId(downPlayer), downPlayer.getForcedAnimationId(),
                "sub_233CA leaves the anim byte alone without subtype bit 0");
    }

    private static int glideDropId(AbstractPlayableSprite player) {
        int resolved = player.resolveAnimationId(com.openggf.game.CanonicalAnimation.GLIDE_DROP);
        return resolved >= 0 ? resolved : Sonic3kAnimationIds.GLIDE_DROP.id();
    }

    private TestableSprite launch(int subtype, String method) throws Exception {
        Sonic3kSpringObjectInstance spring = new Sonic3kSpringObjectInstance(
                new ObjectSpawn(0x100, 0x100, Sonic3kObjectIds.SPRING, subtype, 0, false, 0));
        spring.setServices(new TestObjectServices().withGameState(new GameStateManager())
                .withIsolatedObjectManager());
        invoke(spring, "ensureInitialized");
        TestableSprite player = new TestableSprite("knuckles") {
            @Override
            public com.openggf.sprites.playable.SecondaryAbility getSecondaryAbility() {
                return com.openggf.sprites.playable.SecondaryAbility.GLIDE;
            }
        };
        player.setAir(true);
        player.setDoubleJumpFlag(2);
        // Movement holds the glide drop as the resolved GLIDE_DROP id (enterFallFromGlide).
        player.setForcedAnimationId(glideDropId(player));
        invoke(spring, method, new Class<?>[]{AbstractPlayableSprite.class}, player);
        return player;
    }

    @Test
    void downSpringRestoresControlAndClearsStatusOnObjAfterSettingAir() throws Exception {
        // ROM cite: sub_233CA (sonic3k.asm:48179-48180)
        //   bset #Status_InAir,status(a1)
        //   bclr #Status_OnObj,status(a1)
        Sonic3kSpringObjectInstance spring = new Sonic3kSpringObjectInstance(
                new ObjectSpawn(0x100, 0x100, Sonic3kObjectIds.SPRING, 0x20, 0, false, 0));
        spring.setServices(new TestObjectServices().withGameState(new GameStateManager())
                .withIsolatedObjectManager());
        invoke(spring, "ensureInitialized");

        TestableSprite player = new TestableSprite("sonic");
        player.setOnObject(true);
        player.setAir(false);
        player.setJumping(true);
        player.setHurt(true);

        invoke(spring, "applyDownSpring", new Class<?>[]{AbstractPlayableSprite.class}, player);

        assertFalse(player.isOnObject(),
                "ROM sub_233CA bclr Status_OnObj after setting Status_InAir for the down-spring trigger");
        assertFalse(player.isJumping(), "ROM sub_233CA clears jumping on a down-spring launch");
        assertFalse(player.isHurt(),
                "ROM sub_233CA writes routine=2, ending hurt routine 4 when the spring launches");
    }

    @Test
    void upDiagonalSpringRestoresControlAndClearsStatusOnObjAfterSettingAir() throws Exception {
        // ROM cite: sub_234E6 (sonic3k.asm:48253-48254)
        //   bset #Status_InAir,status(a1)
        //   bclr #Status_OnObj,status(a1)
        Sonic3kSpringObjectInstance spring = new Sonic3kSpringObjectInstance(
                new ObjectSpawn(0x100, 0x100, Sonic3kObjectIds.SPRING, 0x30, 0, false, 0));
        spring.setServices(new TestObjectServices().withGameState(new GameStateManager())
                .withIsolatedObjectManager());
        invoke(spring, "ensureInitialized");

        TestableSprite player = new TestableSprite("sonic");
        player.setOnObject(true);
        player.setAir(false);
        player.setJumping(true);
        player.setHurt(true);

        invoke(spring, "applyDiagonalSpring",
                new Class<?>[]{AbstractPlayableSprite.class, boolean.class}, player, true);

        assertFalse(player.isOnObject(),
                "ROM sub_234E6 bclr Status_OnObj after setting Status_InAir for diagonal-up springs");
        assertFalse(player.isJumping(), "ROM diagonal-spring triggers clear jumping");
        assertFalse(player.isHurt(),
                "ROM sub_234E6 writes routine=2, ending hurt routine 4 when the spring launches");
    }

    @Test
    void downDiagonalSpringRestoresControlWhenLaunchingHurtPlayer() throws Exception {
        // ROM cite: sub_23624 (sonic3k.asm:48346-48350) mirrors the
        // up-diagonal tail's Status_InAir/routine=2 transition.
        Sonic3kSpringObjectInstance spring = new Sonic3kSpringObjectInstance(
                new ObjectSpawn(0x100, 0x100, Sonic3kObjectIds.SPRING, 0x40, 0, false, 0));
        spring.setServices(new TestObjectServices().withGameState(new GameStateManager())
                .withIsolatedObjectManager());
        invoke(spring, "ensureInitialized");

        TestableSprite player = new TestableSprite("sonic");
        player.setHurt(true);

        invoke(spring, "applyDiagonalSpring",
                new Class<?>[]{AbstractPlayableSprite.class, boolean.class}, player, false);

        assertFalse(player.isHurt(),
                "ROM sub_23624 writes routine=2, ending hurt routine 4 on a down-diagonal launch");
    }

    private static Object invoke(Object target, String methodName) throws Exception {
        return invoke(target, methodName, new Class<?>[0]);
    }

    private static int intField(Object target, String fieldName) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        return field.getInt(target);
    }

    private static Object invoke(Object target, String methodName, Class<?>[] argTypes, Object... args)
            throws Exception {
        Method method = target.getClass().getDeclaredMethod(methodName, argTypes);
        method.setAccessible(true);
        return method.invoke(target, args);
    }

    private static TestableSprite fbzFrontierPlayer(String code, int x, int y) {
        TestableSprite player = new TestableSprite(code);
        player.setWidth(18);
        player.setHeight(38);
        player.setCentreX((short) x);
        player.setCentreY((short) y);
        player.setSubpixelRaw(0x2D00, 0);
        player.setXSpeed((short) 0xFE54);
        player.setGSpeed((short) 0xFE54);
        player.setAir(false);
        return player;
    }

    private static ObjectManager objectManagerWithPlayers(
            PlayableEntity main, List<PlayableEntity> sidekicks, ObjectInstance... instances) {
        Camera camera = new Camera() {
            @Override public short getX() { return 0x1F00; }
            @Override public short getY() { return 0; }
            @Override public short getWidth() { return 320; }
            @Override public short getHeight() { return 224; }
            @Override public boolean isVerticalWrapEnabled() { return false; }
        };
        QueryBackedServices services = new QueryBackedServices(main, sidekicks);
        services.withCamera(camera)
                .withGameState(new GameStateManager())
                .withSolidExecutionRegistry(new DefaultSolidExecutionRegistry());
        ObjectRegistry registry = new ObjectRegistry() {
            @Override public ObjectInstance create(ObjectSpawn spawn) { return instances[0]; }
            @Override public void reportCoverage(List<ObjectSpawn> spawns) { }
            @Override public String getPrimaryName(int objectId) { return "Spring"; }
        };
        ObjectManager manager = new ObjectManager(List.of(), registry, 0,
                null, null, null, camera, services);
        services.withDirectObjectManager(manager);
        manager.reset(0);
        for (ObjectInstance instance : instances) {
            manager.addDynamicObject(instance);
        }
        return manager;
    }
}
