package com.openggf.sprites.playable;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tests.TestEnvironment;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.CanonicalAnimation;
import com.openggf.game.rules.GameRules;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.SessionManager;
import com.openggf.level.ChunkDesc;
import com.openggf.level.Level;
import com.openggf.level.LevelManager;
import com.openggf.level.SolidTile;
import com.openggf.level.WaterSystem;
import com.openggf.physics.Direction;
import com.openggf.sprites.animation.ScriptedVelocityAnimationProfile;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.trace.TraceCharacterState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.Arrays;
import java.util.function.IntUnaryOperator;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TestRespawnStrategies {

    @BeforeEach
    void setUp() {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_2);
    }

    @AfterEach
    void tearDown() {
        SessionManager.clear();
        GameModuleRegistry.reset();
    }

    static class TestableSprite extends SidekickTestSprite {
        TestableSprite(String code) { super(code); }
        public void setGameRulesForTest(GameRules featureSet) {
            super.setGameRulesForTest(featureSet);
        }
        void enterDrowningPreDeathForTest() {
            drowningDeath = true;
            drownPreDeathTimer = 60;
        }
    }

    static class GameplayWaterLineSystem extends WaterSystem {
        @Override
        public int getWaterLevelY(int zoneId, int actId) {
            return 0x0500;
        }

        @Override
        public int getGameplayWaterLevelY(int zoneId, int actId) {
            return 0x0520;
        }
    }

    static class CountingRespawnStrategy implements SidekickRespawnStrategy {
        int beginCount;
        AbstractPlayableSprite lastLeader;

        @Override
        public boolean updateApproaching(AbstractPlayableSprite sidekick, AbstractPlayableSprite leader,
                                         int frameCounter) {
            return false;
        }

        @Override
        public boolean beginApproach(AbstractPlayableSprite sidekick, AbstractPlayableSprite leader) {
            beginCount++;
            lastLeader = leader;
            return true;
        }
    }

    static class CrossingRespawnStrategy implements SidekickRespawnStrategy {
        @Override
        public boolean updateApproaching(AbstractPlayableSprite sidekick, AbstractPlayableSprite leader,
                                         int frameCounter) {
            sidekick.setCentreX((short) (sidekick.getCentreX() + 20));
            return false;
        }

        @Override
        public boolean beginApproach(AbstractPlayableSprite sidekick, AbstractPlayableSprite leader) {
            return true;
        }

        @Override
        public boolean requiresPhysics() {
            return true;
        }
    }

    @Test
    void tailsIsDefaultStrategy() {
        TestableSprite sk = new TestableSprite("tails_p2");
        TestableSprite main = new TestableSprite("sonic");
        SidekickCpuController ctrl = new SidekickCpuController(sk, main);
        assertInstanceOf(TailsRespawnStrategy.class, ctrl.getRespawnStrategy());
    }

    @Test
    void sonicSidekickUsesSonicRespawnStrategyByDefault() {
        TestableSprite sk = new TestableSprite("sonic_p2");
        TestableSprite main = new TestableSprite("tails");
        SidekickCpuController ctrl = new SidekickCpuController(sk, main);
        assertInstanceOf(SonicRespawnStrategy.class, ctrl.getRespawnStrategy());
    }

    @Test
    void knucklesStrategyAlwaysBegins() {
        TestableSprite sk = new TestableSprite("knux_p2");
        TestableSprite main = new TestableSprite("sonic");
        SidekickCpuController ctrl = new SidekickCpuController(sk, main);
        KnucklesRespawnStrategy strategy = new KnucklesRespawnStrategy(ctrl);
        // beginApproach always returns true for Knuckles
        assertTrue(strategy.beginApproach(sk, main));
    }

    @Test
    void tailsS2FlyingTimeoutClearsFacingBit() {
        TestableSprite sk = new TestableSprite("tails_p2");
        TestableSprite main = new TestableSprite("sonic");
        SidekickCpuController ctrl = new SidekickCpuController(sk, main);
        TailsRespawnStrategy strategy = new TailsRespawnStrategy(ctrl);
        main.prefillPositionHistoryWithCentre((short) 0, (short) 1000);
        sk.setDirection(Direction.LEFT);
        sk.setAir(true);
        sk.setRenderFlagOnScreen(false);

        for (int i = 0; i < 300; i++) {
            assertFalse(strategy.updateApproaching(sk, main, i),
                    "S2 off-screen flying timeout should stay in the approach/spawning loop");
        }

        assertEquals(0, sk.getCentreX());
        assertEquals(0, sk.getCentreY());
        assertEquals(0x02, TraceCharacterState.statusByteFromSprite(sk),
                "S2 TailsCPU_Flying timeout writes status=Status_InAir, clearing the facing bit");
    }

    @Test
    void reverseGravityRespawnsTheCpuSidekickFromTheOtherSideOfTheLeader() {
        // ROM Tails_Catch_Up_Flying loc_13B50 (sonic3k.asm:26533-26539):
        //   move.w y_pos(a1),d0 / move.w d0,(Tails_CPU_target_Y).w
        //   subi.w #$C0,d0
        //   tst.b (Reverse_gravity_flag).w / beq.s loc_13B78
        //   addi.w #2*$C0,d0            ; net +$C0 instead of -$C0
        //   move.w d0,y_pos(a0)
        // The sidekick flies in from the side the level's "sky" is on, which under the flag
        // is below the leader. The target itself (Tails_CPU_target_Y) is NOT mirrored: it is
        // written from the leader's raw y_pos before the branch.
        installFlatFloorLevelManager();

        TestableSprite sk = new TestableSprite("tails_p2");
        TestableSprite main = new TestableSprite("sonic");
        main.setCentreX((short) 0x0100);
        main.setCentreY((short) 0x0400);
        main.prefillPositionHistoryWithCentre((short) 0x0100, (short) 0x0400);
        SidekickCpuController ctrl = new SidekickCpuController(sk, main);
        TailsRespawnStrategy strategy = new TailsRespawnStrategy(ctrl);

        com.openggf.game.GameServices.gameState().setReverseGravityActive(false);
        assertTrue(strategy.beginApproach(sk, main));
        assertEquals((short) (0x0400 - 0xC0), sk.getCentreY(),
                "control: upright, loc_13B50 spawns the sidekick $C0 above the leader");

        TestableSprite invertedSk = new TestableSprite("tails_p2");
        SidekickCpuController invertedCtrl = new SidekickCpuController(invertedSk, main);
        TailsRespawnStrategy invertedStrategy = new TailsRespawnStrategy(invertedCtrl);

        com.openggf.game.GameServices.gameState().setReverseGravityActive(true);
        try {
            assertTrue(invertedStrategy.beginApproach(invertedSk, main));
            assertEquals((short) (0x0400 + 0xC0), invertedSk.getCentreY(),
                    "addi.w #2*$C0,d0 puts the inverted sidekick $C0 BELOW the leader");
        } finally {
            com.openggf.game.GameServices.gameState().setReverseGravityActive(false);
        }
    }

    @Test
    void sonicStrategyReturnsFalseWithoutLevel() {
        TestableSprite sk = new TestableSprite("sonic_p2");
        TestableSprite main = new TestableSprite("sonic");
        SidekickCpuController ctrl = new SidekickCpuController(sk, main);
        SonicRespawnStrategy strategy = new SonicRespawnStrategy(ctrl);
        // No level loaded = no terrain = beginApproach returns false
        assertFalse(strategy.beginApproach(sk, main));
    }

    @Test
    void sonicWalkInOnTerrainFloorNeverJumpsIn() {
        installFlatFloorLevelManager();

        TestableSprite sk = new TestableSprite("sonic_p2");
        TestableSprite main = new TestableSprite("sonic");
        SidekickCpuController ctrl = new SidekickCpuController(sk, main);
        SonicRespawnStrategy strategy = new SonicRespawnStrategy(ctrl);

        for (int attempt = 0; attempt < SonicRespawnStrategy.JUMP_IN_AFTER_FAILED_FLOOR_PROBES + 2; attempt++) {
            assertTrue(strategy.beginApproach(sk, main));
            assertFalse(strategy.isJumpingIn(), "A terrain floor keeps the ordinary walk-in");
            assertFalse(sk.getAir());
            assertTrue(strategy.requiresPhysics());
            assertTrue(strategy.approachMovementUsesPhysics());
        }
    }

    @Test
    void sonicJumpsInAfterRepeatedFloorlessWalkInAttempts() {
        installNoTerrainLevelManager();

        TestableSprite sk = new TestableSprite("sonic_p2");
        sk.setCpuControlled(true);
        TestableSprite main = new TestableSprite("sonic");
        main.setCentreX((short) 0x00A0);
        main.setCentreY((short) 0x0070);
        SidekickCpuController ctrl = new SidekickCpuController(sk, main);
        SonicRespawnStrategy strategy = new SonicRespawnStrategy(ctrl);
        ctrl.setRespawnStrategy(strategy);
        sk.setCpuController(ctrl);

        for (int attempt = 1; attempt < SonicRespawnStrategy.JUMP_IN_AFTER_FAILED_FLOOR_PROBES; attempt++) {
            assertFalse(strategy.beginApproach(sk, main),
                    "The walk-in keeps its chances before the jump-in fallback");
            assertFalse(strategy.isJumpingIn());
        }
        assertTrue(strategy.beginApproach(sk, main),
                "With no terrain floor to walk in on, the sidekick jumps in");
        ctrl.forceStateForTest(SidekickCpuController.State.APPROACHING, 0);

        assertTrue(strategy.isJumpingIn());
        assertFalse(strategy.requiresPhysics(), "The rise is scripted");
        assertTrue(sk.getCentreY() > sk.currentCamera().getY() + sk.currentCamera().getHeight(),
                "The jump-in starts below the screen");
        assertTrue(sk.getRolling());
        assertTrue(sk.getAir());
        assertTrue(sk.isControlLocked());
        assertTrue(sk.getYSpeed() < 0);

        int frames = 0;
        while (!strategy.requiresPhysics()) {
            assertFalse(strategy.updateApproaching(sk, main, frames));
            assertTrue(++frames < 200, "The rise must reach its peak");
        }
        assertTrue(sk.getCentreY() < main.getCentreY(), "The arc peaks above the leader");
        assertTrue(Math.abs(sk.getCentreX() - main.getCentreX()) <= 8,
                "The arc carries the sidekick over the leader");
        assertFalse(sk.isControlLocked());
        assertFalse(sk.isObjectControlled());
        assertTrue(sk.getAir());

        sk.setRingCount(5);
        assertFalse(sk.applyHurtOrDeath(main.getCentreX(), false, true),
                "A sidekick jumping in takes no damage before it lands");
        assertTrue(sk.getInvulnerable());
        assertFalse(sk.isHurt());

        assertFalse(strategy.updateApproaching(sk, main, frames), "Still falling");
        sk.setAir(false);
        assertTrue(strategy.updateApproaching(sk, main, frames + 1),
                "Landing completes the approach so normal following resumes");
        assertFalse(strategy.isJumpingIn());
        assertFalse(sk.getInvulnerable(), "Protection ends on landing");
    }

    @Test
    void sonicJumpInThatFallsOutWaitsAndRetriesLater() {
        installNoTerrainLevelManager();

        TestableSprite sk = new TestableSprite("sonic_p2");
        sk.setCpuControlled(true);
        TestableSprite main = new TestableSprite("sonic");
        main.setCentreX((short) 0x00A0);
        main.setCentreY((short) 0x0070);
        SidekickCpuController ctrl = new SidekickCpuController(sk, main);
        SonicRespawnStrategy strategy = new SonicRespawnStrategy(ctrl);
        ctrl.setRespawnStrategy(strategy);
        sk.setCpuController(ctrl);

        for (int attempt = 1; attempt < SonicRespawnStrategy.JUMP_IN_AFTER_FAILED_FLOOR_PROBES; attempt++) {
            assertFalse(strategy.beginApproach(sk, main));
        }
        assertTrue(strategy.beginApproach(sk, main));
        ctrl.forceStateForTest(SidekickCpuController.State.APPROACHING, 0);
        int frames = 0;
        while (!strategy.requiresPhysics()) {
            strategy.updateApproaching(sk, main, frames++);
        }

        // Nothing caught the fall: the sidekick is now well below the screen.
        sk.setCentreY((short) (sk.currentCamera().getY() + sk.currentCamera().getHeight() + 64));
        assertFalse(strategy.updateApproaching(sk, main, frames));

        assertFalse(strategy.isJumpingIn());
        assertEquals(SidekickCpuController.State.SPAWNING, ctrl.getState(),
                "A jump-in with nothing to land on returns to the spawn wait");
        for (int attempt = 1; attempt < SonicRespawnStrategy.JUMP_IN_AFTER_FAILED_FLOOR_PROBES; attempt++) {
            assertFalse(strategy.beginApproach(sk, main),
                    "The next jump-in waits for the full run of failed walk-in attempts again");
        }
        assertTrue(strategy.beginApproach(sk, main));
        assertTrue(strategy.isJumpingIn());
    }

    @Test
    void sonicRunInSpeedOutpacesFastMovingLeader() {
        installFlatFloorLevelManager();

        TestableSprite sk = new TestableSprite("sonic_p2");
        TestableSprite main = new TestableSprite("sonic");
        main.setCentreX((short) 160);
        main.setXSpeed((short) 0x0900);
        main.setGSpeed((short) 0x0900);
        SidekickCpuController ctrl = new SidekickCpuController(sk, main);
        SonicRespawnStrategy strategy = new SonicRespawnStrategy(ctrl);

        assertTrue(strategy.beginApproach(sk, main));

        assertTrue(sk.getRolling(), "Fast Sonic sidekick entries should still use the rolling run-in state");
        assertEquals((short) 0x0B00, sk.getGSpeed(),
                "The sidekick needs a meaningful ground-speed reserve over the running leader to close the gap");
    }

    @Test
    void sonicRunInSpeedKeepsApproachDirectionWhenLeaderRunsLeft() {
        installFlatFloorLevelManager();

        TestableSprite sk = new TestableSprite("sonic_p2");
        TestableSprite main = new TestableSprite("sonic");
        main.setXSpeed((short) -0x0900);
        main.setGSpeed((short) -0x0900);
        SidekickCpuController ctrl = new SidekickCpuController(sk, main);
        SonicRespawnStrategy strategy = new SonicRespawnStrategy(ctrl);

        assertTrue(strategy.beginApproach(sk, main));

        assertTrue(sk.getRolling(), "Fast Sonic sidekick entries should still use the rolling run-in state");
        assertEquals((short) -0x0B00, sk.getGSpeed(),
                "The sidekick should outpace the leader in the direction it is running in from");
    }

    @Test
    void staggeredSonicRunInUsesMainPlayerSpeedWhenDirectParentIsSlow() {
        installFlatFloorLevelManager();

        TestableSprite main = new TestableSprite("sonic");
        main.setCentreX((short) 0x0180);
        main.setXSpeed((short) 0x0600);
        main.setGSpeed((short) 0x0600);
        TestableSprite parent = new TestableSprite("tails_p2");
        parent.setCpuControlled(true);
        parent.setCentreX((short) 0x0120);
        parent.setXSpeed((short) 0x0100);
        parent.setGSpeed((short) 0x0100);
        TestableSprite subSidekick = new TestableSprite("sonic_p3");
        subSidekick.setCpuControlled(true);

        SidekickCpuController parentCtrl = new SidekickCpuController(parent, main);
        SidekickCpuController subCtrl = new SidekickCpuController(subSidekick, parent);
        parentCtrl.setSidekickCount(2);
        subCtrl.setSidekickCount(2);
        parentCtrl.forceStateForTest(SidekickCpuController.State.NORMAL, 20);
        subCtrl.forceStateForTest(SidekickCpuController.State.SPAWNING, 0);

        subCtrl.update(64);

        assertEquals(SidekickCpuController.State.APPROACHING, subCtrl.getState());
        assertEquals((short) 0x0800, subSidekick.getGSpeed(),
                "A staggered Sonic should reserve enough entry speed to catch the main player, not just its slow parent");
    }

    @ParameterizedTest
    @ValueSource(ints = {320, 400, 800})
    void sonicProbesThePlayableEdgeAtBothStepHeights(int width) {
        // Each tile below the step also has a top surface. None has headroom.
        installFloorLevelManager(x -> x >= 256 && x < 512 ? 96 : 160);
        var sk = new TestableSprite("sonic_p2");
        var main = new TestableSprite("sonic");
        var strategy = new SonicRespawnStrategy(new SidekickCpuController(sk, main));
        var camera = sk.currentCamera();
        var config = mock(SonicConfigurationService.class);
        when(config.getShort(SonicConfiguration.SCREEN_WIDTH_PIXELS)).thenReturn((short) width);
        when(config.getShort(SonicConfiguration.SCREEN_HEIGHT_PIXELS)).thenReturn((short) 224);
        when(config.getString(SonicConfiguration.WIDESCREEN_DRAW_MODE)).thenReturn("EDGE");
        camera.refreshViewportDimensions(config);
        camera.setX((short) 256);
        camera.setMaxX((short) 2048);
        main.setCentreX((short) 416);
        main.setCentreY((short) 128);

        main.setXSpeed((short) -256);
        assertTrue(strategy.beginApproach(sk, main));
        assertEquals(256 + width + 32, sk.getCentreX());
        assertEquals(167, sk.getCentreY() + sk.getYRadius());

        camera.setMinX((short) 256);
        camera.setMaxX((short) 256);
        main.setXSpeed((short) 256);
        assertTrue(strategy.beginApproach(sk, main));
        assertEquals(272, sk.getCentreX());
        assertEquals(103, sk.getCentreY() + sk.getYRadius());
    }

    @Test
    void sonicWalksInOnASlopeWithTheHigherFootSupported() {
        // A continuous 45-degree slope spanning two tiles. The centre
        // surface is at y=46, the feet at y=55 and y=37.
        installFloorLevelManager(x -> x < 16 ? 48 : 32, column -> column + 1);
        var sk = new TestableSprite("sonic_p2");
        var main = new TestableSprite("sonic");
        main.setCentreX((short) 160);
        var strategy = new SonicRespawnStrategy(new SidekickCpuController(sk, main));

        assertTrue(strategy.beginApproach(sk, main));
        assertEquals(16, sk.getCentreX());
        assertEquals(37, sk.getCentreY() + sk.getYRadius());
        assertFalse(sk.getAir());
    }

    @Test
    void sonicJumpsAtADropOrSolidObstacleAndHoldsThroughTheRise() {
        installFloorLevelManager(x -> x < 128 ? 32 : 64);
        var sk = new TestableSprite("sonic_p2");
        var main = new TestableSprite("sonic");
        main.setCentreX((short) 240);
        var ctrl = new SidekickCpuController(sk, main);
        var strategy = new SonicRespawnStrategy(ctrl);
        assertTrue(strategy.beginApproach(sk, main));
        strategy.updateApproaching(sk, main, 1);
        assertFalse(ctrl.getInputJumpPress());

        sk.setPushing(true);
        strategy.updateApproaching(sk, main, 2);
        assertTrue(ctrl.getInputJumpPress());
        sk.setPushing(false);
        sk.setCentreX((short) 116);
        strategy.updateApproaching(sk, main, 3);
        assertTrue(ctrl.getInputJumpPress());
        sk.setAir(true);
        sk.setJumping(true);
        strategy.updateApproaching(sk, main, 4);
        assertTrue(ctrl.getInputJump());
        assertFalse(ctrl.getInputJumpPress());
    }

    @Test
    void sonicRunInSkipsScreenEdgeFloorWhenBodyWouldOverlapWallTerrain() {
        installScreenEdgeWallThenClearFloorLevelManager();

        TestableSprite sk = new TestableSprite("sonic_p2");
        TestableSprite main = new TestableSprite("sonic");
        main.setXSpeed((short) 0x0100);
        main.setGSpeed((short) 0x0100);
        SidekickCpuController ctrl = new SidekickCpuController(sk, main);
        SonicRespawnStrategy strategy = new SonicRespawnStrategy(ctrl);

        assertTrue(strategy.beginApproach(sk, main));

        assertEquals((short) 48, sk.getCentreX(),
                "The run-in spawn should move inward to the first floor position whose wall probes are clear");
    }

    @Test
    void sonicRespawnClearsStaleObjectAnimationAndDrowningState() {
        installFlatFloorLevelManager();

        TestableSprite sk = new TestableSprite("sonic_p2");
        sk.setCpuControlled(true);
        sk.setObjectMappingFrameControl(true);
        sk.enterDrowningPreDeathForTest();
        TestableSprite main = new TestableSprite("sonic");
        main.setAir(false);
        main.setRollingJump(false);
        main.setInWater(false);
        main.setPreventTailsRespawn(false);
        SidekickCpuController ctrl = new SidekickCpuController(sk, main);
        ctrl.forceStateForTest(SidekickCpuController.State.SPAWNING, 0);

        ctrl.update(0);

        assertEquals(SidekickCpuController.State.APPROACHING, ctrl.getState());
        assertFalse(sk.isObjectMappingFrameControl(),
                "Respawn must drop stale object-controlled mapping frames from cylinders and similar objects");
        assertFalse(sk.isDrowningPreDeath(),
                "Respawn must cancel the pre-death drowning animation state");
    }

    @Test
    void multiSidekickRespawnStartsOnlyFirstSidekickOnSharedFrame() {
        TestableSprite main = new TestableSprite("sonic");
        TestableSprite first = new TestableSprite("tails_p2");
        TestableSprite second = new TestableSprite("sonic_p3");
        TestableSprite third = new TestableSprite("knux_p4");
        first.setCpuControlled(true);
        second.setCpuControlled(true);
        third.setCpuControlled(true);

        SidekickCpuController firstCtrl = new SidekickCpuController(first, main);
        SidekickCpuController secondCtrl = new SidekickCpuController(second, first);
        SidekickCpuController thirdCtrl = new SidekickCpuController(third, second);
        CountingRespawnStrategy firstStrategy = new CountingRespawnStrategy();
        CountingRespawnStrategy secondStrategy = new CountingRespawnStrategy();
        CountingRespawnStrategy thirdStrategy = new CountingRespawnStrategy();
        firstCtrl.setRespawnStrategy(firstStrategy);
        secondCtrl.setRespawnStrategy(secondStrategy);
        thirdCtrl.setRespawnStrategy(thirdStrategy);
        firstCtrl.setSidekickCount(3);
        secondCtrl.setSidekickCount(3);
        thirdCtrl.setSidekickCount(3);
        firstCtrl.forceStateForTest(SidekickCpuController.State.SPAWNING, 0);
        secondCtrl.forceStateForTest(SidekickCpuController.State.SPAWNING, 0);
        thirdCtrl.forceStateForTest(SidekickCpuController.State.SPAWNING, 0);

        firstCtrl.update(64);
        secondCtrl.update(64);
        thirdCtrl.update(64);

        assertEquals(SidekickCpuController.State.APPROACHING, firstCtrl.getState());
        assertEquals(SidekickCpuController.State.SPAWNING, secondCtrl.getState(),
                "The second sidekick should wait until its direct leader has become a usable respawn anchor");
        assertEquals(SidekickCpuController.State.SPAWNING, thirdCtrl.getState(),
                "The third sidekick should not skip over an unsettled direct leader and spawn on the same frame");
        assertEquals(1, firstStrategy.beginCount);
        assertEquals(0, secondStrategy.beginCount);
        assertEquals(0, thirdStrategy.beginCount);
    }

    @Test
    void multiSidekickRespawnUsesDirectLeaderAfterApproachAnchorDelay() {
        TestableSprite main = new TestableSprite("sonic");
        TestableSprite first = new TestableSprite("tails_p2");
        TestableSprite second = new TestableSprite("sonic_p3");
        first.setCpuControlled(true);
        second.setCpuControlled(true);

        SidekickCpuController firstCtrl = new SidekickCpuController(first, main);
        SidekickCpuController secondCtrl = new SidekickCpuController(second, first);
        CountingRespawnStrategy firstStrategy = new CountingRespawnStrategy();
        CountingRespawnStrategy secondStrategy = new CountingRespawnStrategy();
        firstCtrl.setRespawnStrategy(firstStrategy);
        secondCtrl.setRespawnStrategy(secondStrategy);
        firstCtrl.setSidekickCount(2);
        secondCtrl.setSidekickCount(2);
        firstCtrl.forceStateForTest(SidekickCpuController.State.SPAWNING, 0);
        secondCtrl.forceStateForTest(SidekickCpuController.State.SPAWNING, 0);

        firstCtrl.update(64);
        for (int frame = 65; frame < 77; frame++) {
            firstCtrl.update(frame);
        }
        secondCtrl.update(128);

        assertEquals(SidekickCpuController.State.APPROACHING, secondCtrl.getState());
        assertSame(first, secondStrategy.lastLeader,
                "A staggered sidekick should approach its direct sidekick leader once that leader is usable");
    }

    @Test
    void multiSidekickRespawnFallsBackWhenDirectLeaderNeverBecomesUsable() {
        TestableSprite main = new TestableSprite("sonic");
        TestableSprite stuckLeader = new TestableSprite("tails_p2");
        TestableSprite second = new TestableSprite("sonic_p3");
        stuckLeader.setCpuControlled(true);
        second.setCpuControlled(true);

        SidekickCpuController stuckCtrl = new SidekickCpuController(stuckLeader, main);
        SidekickCpuController secondCtrl = new SidekickCpuController(second, stuckLeader);
        CountingRespawnStrategy secondStrategy = new CountingRespawnStrategy();
        stuckCtrl.setSidekickCount(2);
        secondCtrl.setSidekickCount(2);
        stuckCtrl.forceStateForTest(SidekickCpuController.State.SPAWNING, 0);
        secondCtrl.forceStateForTest(SidekickCpuController.State.SPAWNING, 0);
        secondCtrl.setRespawnStrategy(secondStrategy);

        for (int frame = 64; frame < 192; frame++) {
            secondCtrl.update(frame);
        }

        assertEquals(SidekickCpuController.State.APPROACHING, secondCtrl.getState(),
                "The stagger gate must not deadlock if an earlier sidekick cannot begin respawn");
        assertSame(main, secondStrategy.lastLeader,
                "After the fallback timeout, the sidekick should recover through the nearest effective leader");
    }

    @Test
    void multiSidekickFallbackStartsOnlyNextBlockedSidekick() {
        TestableSprite main = new TestableSprite("sonic");
        TestableSprite stuckLeader = new TestableSprite("tails_p2");
        TestableSprite second = new TestableSprite("sonic_p3");
        TestableSprite third = new TestableSprite("knux_p4");
        stuckLeader.setCpuControlled(true);
        second.setCpuControlled(true);
        third.setCpuControlled(true);

        SidekickCpuController stuckCtrl = new SidekickCpuController(stuckLeader, main);
        SidekickCpuController secondCtrl = new SidekickCpuController(second, stuckLeader);
        SidekickCpuController thirdCtrl = new SidekickCpuController(third, second);
        CountingRespawnStrategy secondStrategy = new CountingRespawnStrategy();
        CountingRespawnStrategy thirdStrategy = new CountingRespawnStrategy();
        stuckCtrl.setSidekickCount(3);
        secondCtrl.setSidekickCount(3);
        thirdCtrl.setSidekickCount(3);
        stuckCtrl.forceStateForTest(SidekickCpuController.State.SPAWNING, 0);
        secondCtrl.forceStateForTest(SidekickCpuController.State.SPAWNING, 0);
        thirdCtrl.forceStateForTest(SidekickCpuController.State.SPAWNING, 0);
        secondCtrl.setRespawnStrategy(secondStrategy);
        thirdCtrl.setRespawnStrategy(thirdStrategy);

        for (int frame = 64; frame <= 128; frame++) {
            secondCtrl.update(frame);
            thirdCtrl.update(frame);
        }

        assertEquals(SidekickCpuController.State.APPROACHING, secondCtrl.getState(),
                "The next blocked sidekick should recover through the fallback timeout");
        assertEquals(SidekickCpuController.State.SPAWNING, thirdCtrl.getState(),
                "Lower sidekicks should not all consume their expired fallback timers on the same frame");
        assertEquals(1, secondStrategy.beginCount);
        assertEquals(0, thirdStrategy.beginCount);
    }

    @Test
    void subSidekickApproachCompletesWhenCrossingMainPlayerBeforeParent() {
        TestableSprite main = new TestableSprite("sonic");
        main.setCentreX((short) 100);
        main.setCentreY((short) 200);
        TestableSprite parent = new TestableSprite("tails_p2");
        parent.setCpuControlled(true);
        parent.setCentreX((short) 200);
        parent.setCentreY((short) 200);
        TestableSprite subSidekick = new TestableSprite("sonic_p3");
        subSidekick.setCpuControlled(true);
        subSidekick.setCentreX((short) 90);
        subSidekick.setCentreY((short) 200);

        SidekickCpuController parentCtrl = new SidekickCpuController(parent, main);
        SidekickCpuController subCtrl = new SidekickCpuController(subSidekick, parent);
        parentCtrl.setSidekickCount(2);
        subCtrl.setSidekickCount(2);
        parentCtrl.forceStateForTest(SidekickCpuController.State.NORMAL, 20);
        subCtrl.forceStateForTest(SidekickCpuController.State.APPROACHING, 0);
        subCtrl.setRespawnStrategy(new CrossingRespawnStrategy());

        subCtrl.update(1);

        assertEquals(SidekickCpuController.State.NORMAL, subCtrl.getState(),
                "A lower sidekick should finish approach when it crosses the main player, even if its parent is farther ahead");
    }

    @Test
    void knucklesDropsAfterTimeout() {
        TestableSprite sk = new TestableSprite("knux_p2");
        sk.setCpuControlled(true);
        TestableSprite main = new TestableSprite("sonic");
        main.setX((short) 160);
        main.setY((short) 400);
        SidekickCpuController ctrl = new SidekickCpuController(sk, main);
        KnucklesRespawnStrategy strategy = new KnucklesRespawnStrategy(ctrl);
        strategy.beginApproach(sk, main);

        // Run 180 frames (timeout)
        for (int i = 0; i < 180; i++) {
            strategy.updateApproaching(sk, main, i);
        }
        // After timeout, Knuckles should be in dropping phase
        // The next updateApproaching should not move horizontally
        // (We can't fully verify drop without physics, but we can verify
        // the approach doesn't complete before landing)
        boolean complete = strategy.updateApproaching(sk, main, 180);
        // Not complete yet — sidekick is still in air (no physics engine in unit test)
        assertFalse(complete, "Should not complete until landed");
    }
    @Test
    void tailsDoesNotCompleteFlyInWhenOnlyVerticalStepReachesTarget() {
        TestableSprite sk = new TestableSprite("tails_p2");
        TestableSprite main = new TestableSprite("sonic");
        SidekickCpuController ctrl = new SidekickCpuController(sk, main);
        TailsRespawnStrategy strategy = new TailsRespawnStrategy(ctrl);

        short[] xHistory = new short[64];
        short[] yHistory = new short[64];
        short[] inputHistory = new short[64];
        byte[] statusHistory = new byte[64];
        Arrays.fill(xHistory, (short) 0x0100);
        Arrays.fill(yHistory, (short) 0x0200);
        main.hydrateRecordedHistory(xHistory, yHistory, inputHistory, statusHistory, 16);

        sk.setCentreX((short) 0x0100);
        sk.setCentreY((short) 0x01FF);

        assertFalse(strategy.updateApproaching(sk, main, 0),
                "ROM keeps Tails in fly-in mode when the vertical +/-1 step reaches the target this frame");
        assertEquals(0x0200, sk.getCentreY() & 0xFFFF);

        assertTrue(strategy.updateApproaching(sk, main, 1),
                "ROM exits fly-in once the pre-move vertical delta is already zero");
    }

    @Test
    void sonic2TailsRespawnPreservesExistingVelocity() {
        TestableSprite sk = new TestableSprite("tails_p2");
        sk.setGameRulesForTest(GameRules.SONIC_2);
        sk.setXSpeed((short) 0x041C);
        sk.setYSpeed((short) 0x0012);
        sk.setGSpeed((short) 0x041C);
        TestableSprite main = new TestableSprite("sonic");
        SidekickCpuController ctrl = new SidekickCpuController(sk, main);
        TailsRespawnStrategy strategy = new TailsRespawnStrategy(ctrl);

        assertTrue(strategy.beginApproach(sk, main));

        assertEquals((short) 0x041C, sk.getXSpeed(),
                "S2 TailsCPU_Respawn writes position/target fields but does not clear x_vel");
        assertEquals((short) 0x0012, sk.getYSpeed(),
                "S2 TailsCPU_Respawn writes position/target fields but does not clear y_vel");
        assertEquals((short) 0x041C, sk.getGSpeed(),
                "S2 TailsCPU_Respawn writes position/target fields but does not clear inertia");
    }

    @Test
    void tailsRespawnTargetYClampsToGameplayWaterLine() {
        GameplayModeContext mode = TestEnvironment.activeGameplayMode();
        mode.attachLevelManagers(new GameplayWaterLineSystem(), mode.getParallaxManager(),
                mode.getTerrainCollisionManager(), mode.getCollisionSystem(),
                mode.getSpriteManager(), mode.getLevelManager());

        TestableSprite sk = new TestableSprite("tails_p2");
        sk.setCpuControlled(true);
        sk.setGameRulesForTest(GameRules.SONIC_2);
        TestableSprite main = new TestableSprite("sonic");
        main.setCentreY((short) 0x0600);
        short[] xHistory = new short[64];
        short[] yHistory = new short[64];
        short[] inputHistory = new short[64];
        byte[] statusHistory = new byte[64];
        Arrays.fill(xHistory, (short) 0x0200);
        Arrays.fill(yHistory, (short) 0x0600);
        main.hydrateRecordedHistory(xHistory, yHistory, inputHistory, statusHistory, 16);

        SidekickCpuController ctrl = new SidekickCpuController(sk, main);
        TailsRespawnStrategy strategy = new TailsRespawnStrategy(ctrl);

        assertTrue(strategy.beginApproach(sk, main));
        assertFalse(strategy.updateApproaching(sk, main, 1));

        assertEquals(0x0510, strategy.diagnosticTargetY(0),
                "TailsCPU_Respawn clamps target_y to Water_Level_1-$10, not the non-oscillated base level");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void walkingPartnerWaitsOnPausedSupportWithoutTouchingItemsUntilTheLeaderReturns(boolean rolling) {
        var leader = new Sonic("sonic", (short) 120, (short) 80);
        var partner = new Sonic("sonic_p2", (short) 80, (short) 80);
        partner.setCpuControlled(true);
        var cpu = new SidekickCpuController(partner, leader);
        var flyIn = SidekickRespawnStrategy.tails(cpu);
        cpu.setRespawnStrategy(flyIn);
        cpu.update(1);
        partner.setAir(false);
        partner.setOnObject(true);
        var profile = new ScriptedVelocityAnimationProfile().setIdleAnimId(17).setWalkAnimId(3).setRollAnimId(6);
        partner.setAnimationProfile(profile);
        partner.setAnimationId(profile.getWalkAnimId());
        if (rolling) {
            partner.setRolling(true);
            partner.setY((short) (partner.getY() + partner.getRollHeightAdjustment()));
        } else {
            partner.setSpindash(true);
            partner.setSpindashCounter((short) 0x400);
        }
        partner.setGSpeed((short) 0x300);
        partner.getAnimationManager().captureGroundMovementAnimSpeed((short) 1);
        int feet = partner.getCentreY() + partner.getYRadius();
        int x = partner.getCentreX();
        var level = mock(LevelManager.class);
        leader.applyCrushDeath();

        for (int frame = 2; frame <= 3; frame++) {
            cpu.update(frame);
            SpriteManager.tickPlayablePhysics(partner, false, false, false, false, false, false,
                    false, false, level, frame);
        }

        assertAll(
                () -> assertEquals(SidekickCpuController.State.NORMAL, cpu.getState()),
                () -> assertEquals(x, partner.getCentreX(), "the paused solid cannot release a rider at its edge"),
                () -> assertTrue(partner.isOnObject()),
                () -> assertFalse(partner.getAir()),
                () -> assertEquals(0, partner.getGSpeed()),
                () -> assertFalse(partner.getRolling()),
                () -> assertEquals(partner.getStandXRadius(), partner.getXRadius()),
                () -> assertEquals(partner.getStandYRadius(), partner.getYRadius()),
                () -> assertEquals(feet, partner.getCentreY() + partner.getYRadius()),
                () -> assertEquals(0, partner.getAnimationManager().getGroundMovementAnimSpeed()),
                () -> assertEquals(profile.getIdleAnimId(), partner.getAnimationId()),
                () -> assertFalse(partner.getSpindash()),
                () -> assertEquals(0, partner.getSpindashCounter()),
                () -> verify(level, never()).applyTouchResponses(partner),
                () -> assertSame(flyIn, cpu.getRespawnStrategy()));

        leader.setDead(false);
        cpu.update(4);
        SpriteManager.tickPlayablePhysics(partner, false, false, false, false, false, false,
                false, false, level, 4);
        verify(level).applyTouchResponses(partner);
    }

    @Test
    void sonic3kDeadLeaderFlightReplacesStatusWithoutUnrollingTheCollisionBox() {
        TestableSprite tails = new TestableSprite("tails_p2");
        tails.setGameRulesForTest(GameRules.SONIC_3K);
        tails.setCpuControlled(true);
        TestableSprite leader = new TestableSprite("sonic");
        leader.setDead(true);
        SidekickCpuController cpu = new SidekickCpuController(tails, leader);
        cpu.forceStateForTest(SidekickCpuController.State.NORMAL, 0);

        tails.setRolling(true);
        tails.setRollingJump(true);
        tails.setOnObject(true);
        tails.setPushing(true);
        tails.setDirection(Direction.LEFT);
        tails.setInWater(true);
        tails.setPreventTailsRespawn(true);
        tails.setSpindash(true);
        tails.setSpindashCounter((short) 0x20);
        tails.setYSpeed((short) -0x450);
        short y = tails.getCentreY();
        short radius = tails.getYRadius();

        cpu.update(0);

        assertEquals(SidekickCpuController.State.FLIGHT_AUTO_RECOVERY, cpu.getState());
        assertEquals(0x02, TraceCharacterState.statusByteFromSprite(tails));
        assertFalse(tails.isPreventTailsRespawn());
        assertFalse(tails.getSpindash());
        assertEquals(0, tails.getSpindashCounter());
        assertEquals(y, tails.getCentreY());
        assertEquals(radius, tails.getYRadius());
        assertEquals(-0x450, tails.getYSpeed());
    }

    @Test
    void sonic2DeadLeaderEntryUsesFlyingRoutineWithoutRespawnTeleport() {
        TestableSprite sk = new TestableSprite("tails_p2");
        sk.setGameRulesForTest(GameRules.SONIC_2);
        sk.setCpuControlled(true);
        sk.setCentreX((short) 0x1234);
        sk.setCentreY((short) 0x0456);
        sk.setRolling(true);
        sk.setOnObject(true);
        sk.setPushing(true);
        sk.setInWater(true);
        sk.setSpindash(true);
        sk.setSpindashCounter((short) 0x20);
        sk.setDirection(com.openggf.physics.Direction.LEFT);

        TestableSprite main = new TestableSprite("sonic");
        main.setDead(true);

        SidekickCpuController ctrl = new SidekickCpuController(sk, main);
        ctrl.hydrateFromRomCpuState(0x06, 0, 299, 0, true, 0x123, 0x234);
        ctrl.forceStateForTest(SidekickCpuController.State.NORMAL, 0);
        short preEntryX = sk.getCentreX();
        short preEntryY = sk.getCentreY();

        ctrl.update(0);

        assertEquals(SidekickCpuController.State.APPROACHING, ctrl.getState(),
                "S2 dead-Sonic branch enters TailsCPU_Flying routine 4, not the S3K auto-recovery routine");
        assertEquals(preEntryX, sk.getCentreX(),
                "TailsCPU_Normal dead-Sonic entry does not run TailsCPU_Respawn's teleport");
        assertEquals(preEntryY, sk.getCentreY());
        assertFalse(sk.getSpindash(), "ROM clears spindash_flag on dead-Sonic flight entry");
        assertEquals((short) 0, sk.getSpindashCounter());
        assertTrue(sk.getAir(), "ROM writes status=$02, leaving only Status_InAir set");
        assertFalse(sk.getRolling());
        assertFalse(sk.isOnObject());
        assertFalse(sk.getPushing());
        assertFalse(sk.isInWater());
        assertEquals(com.openggf.physics.Direction.RIGHT, sk.getDirection());
        assertTrue(sk.isObjectControlSuppressesMovement());
        assertEquals(1, ctrl.getDiagnosticJumpingFlag(),
                "S2 TailsCPU_Normal's dead-Sonic branch writes routine 4 and flight state "
                        + "without clearing Tails_CPU_jumping (s2.asm:39261-39270)");
        assertEquals(299, ctrl.getDiagnosticRespawnCounter());
        assertEquals(0x123, ctrl.targetX());
        assertEquals(0x234, ctrl.targetY());

        // The first off-screen flying update is also the 300th off-screen update.
        sk.setRenderFlagOnScreen(false);
        ctrl.update(1);
        assertEquals(SidekickCpuController.State.SPAWNING, ctrl.getState());
        assertEquals(0, sk.getCentreX());
        assertEquals(0, sk.getCentreY());
    }

    @Test
    void sonic2RespawnRoutinePreservesCpuJumpingFlagOnFlyingEntry() {
        TestableSprite sk = new TestableSprite("tails_p2");
        sk.setGameRulesForTest(GameRules.SONIC_2);
        sk.setCpuControlled(true);

        TestableSprite main = new TestableSprite("sonic");
        main.setGameRulesForTest(GameRules.SONIC_2);
        main.setCentreX((short) 0x032C);
        main.setCentreY((short) 0x032C);
        main.setAir(false);
        main.setRollingJump(false);
        main.setInWater(false);
        main.setPreventTailsRespawn(false);

        SidekickCpuController ctrl = new SidekickCpuController(sk, main);
        ctrl.hydrateFromRomCpuState(0x06, 0, 0, 0, true, 0, 0);
        ctrl.forceStateForTest(SidekickCpuController.State.SPAWNING, 0);
        sk.setAnimationId(0x20);
        sk.setAnimationFrameIndex(1);
        sk.setAnimationTick(0);
        sk.getAnimationManager().restoreRewindState(
                new com.openggf.sprites.managers.PlayableSpriteAnimation.RewindState(0x20, 0x20));

        ctrl.update(0);

        assertEquals(SidekickCpuController.State.APPROACHING, ctrl.getState(),
                "S2 TailsCPU_Respawn writes Tails_CPU_routine=4 when the respawn gate fires");
        assertEquals(1, ctrl.getDiagnosticJumpingFlag(),
                "S2 TailsCPU_Respawn does not clear Tails_CPU_jumping "
                        + "(s2.asm:39116-39130); the normal filter clears it later only when grounded");
        assertEquals(0x20, sk.getAnimationManager().captureRewindState().lastAnimationId(),
                "TailsCPU_Respawn does not write prev_anim or restart the existing Fly script");
        assertEquals(1, sk.getAnimationFrameIndex());
        assertEquals(0, sk.getAnimationTick());
    }

    @Test
    void sonic2RespawnAndFlyingPreserveExistingAnimation() {
        TestableSprite sk = new TestableSprite("tails_p2");
        sk.setGameRulesForTest(GameRules.SONIC_2);
        sk.setAnimationId(sk.resolveAnimationId(CanonicalAnimation.WAIT));
        sk.setForcedAnimationId(-1);
        TestableSprite main = new TestableSprite("sonic");
        main.setGameRulesForTest(GameRules.SONIC_2);
        main.prefillPositionHistoryWithCentre((short) 0x0200, (short) 0x0600);
        SidekickCpuController ctrl = new SidekickCpuController(sk, main);
        TailsRespawnStrategy strategy = new TailsRespawnStrategy(ctrl);

        assertTrue(strategy.beginApproach(sk, main));
        assertEquals(sk.resolveAnimationId(CanonicalAnimation.WAIT), sk.getAnimationId());
        assertEquals(-1, sk.getForcedAnimationId(),
                "S2 TailsCPU_Respawn does not write anim or prev_anim");
        assertFalse(sk.getAir(),
                "S2 TailsCPU_Respawn preserves status; the following Obj02 movement path owns floor loss");

        assertFalse(strategy.updateApproaching(sk, main, 1));
        assertEquals(sk.resolveAnimationId(CanonicalAnimation.WAIT), sk.getAnimationId());
        assertEquals(-1, sk.getForcedAnimationId(),
                "ordinary S2 TailsCPU_Flying homing does not own the animation byte");
    }

    @Test
    void sonic2RespawnReleasesOneShotTimeoutFlyOwnerWithoutChangingAnimByte() {
        TestableSprite sk = new TestableSprite("tails_p2");
        sk.setGameRulesForTest(GameRules.SONIC_2);
        int fly = sk.resolveAnimationId(CanonicalAnimation.FLY);
        sk.setAnimationId(fly);
        sk.setAnimationFrameIndex(1);
        sk.setAnimationTick(0);
        sk.setForcedAnimationId(fly);
        TestableSprite main = new TestableSprite("sonic");
        main.setGameRulesForTest(GameRules.SONIC_2);
        SidekickCpuController ctrl = new SidekickCpuController(sk, main);
        TailsRespawnStrategy strategy = new TailsRespawnStrategy(ctrl);

        assertTrue(strategy.beginApproach(sk, main));

        assertEquals(fly, sk.getAnimationId(),
                "TailsCPU_Respawn does not rewrite the timeout's Fly animation byte");
        assertEquals(1, sk.getAnimationFrameIndex(),
                "releasing the synthetic owner must not restart the native Fly script");
        assertEquals(0, sk.getAnimationTick());
        assertEquals(-1, sk.getForcedAnimationId(),
                "the timeout's anim=Fly write must not continuously suppress later native movement animation writes");
    }

    @Test
    void sonic2TailsFlyInKeepsNormalAirPhysicsActive() {
        TestableSprite sk = new TestableSprite("tails_p2");
        sk.setGameRulesForTest(GameRules.SONIC_2);
        sk.setObjectControlled(true);
        sk.setObjectControlSuppressesMovement(false);
        TestableSprite main = new TestableSprite("sonic");
        SidekickCpuController ctrl = new SidekickCpuController(sk, main);
        TailsRespawnStrategy strategy = new TailsRespawnStrategy(ctrl);

        assertTrue(strategy.beginApproach(sk, main));

        assertTrue(strategy.requiresPhysics(),
                "Obj02 continues through its movement dispatcher after TailsCPU_Respawn returns "
                        + "when inherited obj_control bit 0 is clear");

        short[] xHistory = new short[64];
        short[] yHistory = new short[64];
        short[] inputHistory = new short[64];
        byte[] statusHistory = new byte[64];
        Arrays.fill(xHistory, (short) main.getCentreX());
        Arrays.fill(yHistory, (short) main.getCentreY());
        main.hydrateRecordedHistory(xHistory, yHistory, inputHistory, statusHistory, 16);

        assertFalse(strategy.updateApproaching(sk, main, 1));

        assertTrue(strategy.requiresPhysics(),
                "S2 TailsCPU_Flying manually nudges x/y, then Obj02_MdAir still runs ObjectMoveAndFall");
        assertFalse(sk.isObjectControlSuppressesMovement(),
                "S2 TailsCPU_Respawn/Flying does not write obj_control=$81 except on the off-screen timeout path");
        assertFalse(sk.isControlLocked(),
                "S2 TailsCPU_Respawn leaves normal Obj02 movement dispatch active (s2.asm:39122-39140)");
    }

    @Test
    void sonic3kTailsCatchUpRespawnClearsVelocity() {
        TestableSprite sk = new TestableSprite("tails_p2");
        sk.setGameRulesForTest(GameRules.SONIC_3K);
        sk.setXSpeed((short) 0x041C);
        sk.setYSpeed((short) 0x0012);
        sk.setGSpeed((short) 0x041C);
        TestableSprite main = new TestableSprite("sonic");
        SidekickCpuController ctrl = new SidekickCpuController(sk, main);
        TailsRespawnStrategy strategy = new TailsRespawnStrategy(ctrl);

        assertTrue(strategy.beginApproach(sk, main));

        assertEquals((short) 0, sk.getXSpeed(),
                "S3K Tails_Catch_Up_Flying clears x_vel on the catch-up teleport");
        assertEquals((short) 0, sk.getYSpeed(),
                "S3K Tails_Catch_Up_Flying clears y_vel on the catch-up teleport");
        assertEquals((short) 0, sk.getGSpeed(),
                "S3K Tails_Catch_Up_Flying clears ground velocity on the catch-up teleport");
        assertEquals(sk.resolveAnimationId(CanonicalAnimation.FLY), sk.getForcedAnimationId(),
                "S3K Tails_Catch_Up_Flying explicitly calls Tails_Set_Flying_Animation");
        assertTrue(sk.getAir(), "S3K catch-up entry explicitly writes status=Status_InAir");
    }

    @Test
    void tailsCompletesFlyInWhenHorizontalCatchUpClosesRemainingGap() {
        TestableSprite sk = new TestableSprite("tails_p2");
        TestableSprite main = new TestableSprite("sonic");
        SidekickCpuController ctrl = new SidekickCpuController(sk, main);
        TailsRespawnStrategy strategy = new TailsRespawnStrategy(ctrl);

        short[] xHistory = new short[64];
        short[] yHistory = new short[64];
        short[] inputHistory = new short[64];
        byte[] statusHistory = new byte[64];
        Arrays.fill(xHistory, (short) 0x0105);
        Arrays.fill(yHistory, (short) 0x0200);
        main.hydrateRecordedHistory(xHistory, yHistory, inputHistory, statusHistory, 16);
        main.setXSpeed((short) 0x0500);

        sk.setCentreX((short) 0x0100);
        sk.setCentreY((short) 0x0200);

        assertTrue(strategy.updateApproaching(sk, main, 0),
                "ROM fly-in completion uses the post-horizontal residual, so closing the X gap this frame exits approach");
        assertEquals(0x0105, sk.getCentreX() & 0xFFFF);
        assertEquals(0x0200, sk.getCentreY() & 0xFFFF);
    }

    @Test
    void tailsFlyInCompletionCopiesLeaderCollisionBitsAndPriority() {
        TestableSprite sk = new TestableSprite("tails_p2");
        TestableSprite main = new TestableSprite("sonic");
        SidekickCpuController ctrl = new SidekickCpuController(sk, main);

        short[] xHistory = new short[64];
        short[] yHistory = new short[64];
        short[] inputHistory = new short[64];
        byte[] statusHistory = new byte[64];
        Arrays.fill(xHistory, (short) 0x0100);
        Arrays.fill(yHistory, (short) 0x0200);
        main.hydrateRecordedHistory(xHistory, yHistory, inputHistory, statusHistory, 16);

        main.setTopSolidBit((byte) 0x0E);
        main.setLrbSolidBit((byte) 0x0F);
        main.setHighPriority(true);

        sk.setTopSolidBit((byte) 0x0C);
        sk.setLrbSolidBit((byte) 0x0D);
        sk.setHighPriority(false);
        sk.setMoveLockTimer(13);
        sk.setObjectControlAllowsCpu(true);
        sk.setObjectControlSuppressesMovement(true);
        sk.setRolling(true);
        sk.setOnObject(true);
        sk.setPushing(true);
        sk.setInWater(true);
        sk.setDirection(com.openggf.physics.Direction.LEFT);
        sk.setCentreX((short) 0x0100);
        sk.setCentreY((short) 0x0200);

        ctrl.setInitialState(SidekickCpuController.State.APPROACHING);
        ctrl.update(0);

        assertEquals(SidekickCpuController.State.NORMAL, ctrl.getState());
        assertEquals(0x0E, sk.getTopSolidBit() & 0xFF);
        assertEquals(0x0F, sk.getLrbSolidBit() & 0xFF);
        assertTrue(sk.isHighPriority());
        assertEquals(0, sk.getMoveLockTimer(),
                "Tails_Catch_Up_Flying exit clears move_lock before normal CPU control resumes");
        assertEquals(sk.resolveAnimationId(CanonicalAnimation.WALK), sk.getAnimationId(),
                "S2 TailsCPU_Flying completion writes AniIDSonAni_Walk");
        assertTrue(sk.getAir(), "S2 TailsCPU_Flying completion writes status=$02");
        assertFalse(sk.getRolling());
        assertFalse(sk.isOnObject());
        assertFalse(sk.getPushing());
        assertFalse(sk.isInWater());
        assertEquals(com.openggf.physics.Direction.RIGHT, sk.getDirection());
        assertFalse(sk.isObjectControlled(),
                "Tails_Catch_Up_Flying exit clears object_control before normal CPU control resumes");
        assertFalse(sk.isObjectControlAllowsCpu(),
                "Tails_Catch_Up_Flying exit clears the object-control CPU allowance mirror");
        assertFalse(sk.isObjectControlSuppressesMovement(),
                "Tails_Catch_Up_Flying exit clears the object-control movement suppression mirror");
    }

    @Test
    void tailsFlyInUsesSignedHighByteOfLeaderVelocityForHorizontalBonus() {
        TestableSprite sk = new TestableSprite("tails_p2");
        TestableSprite main = new TestableSprite("sonic");
        SidekickCpuController ctrl = new SidekickCpuController(sk, main);
        TailsRespawnStrategy strategy = new TailsRespawnStrategy(ctrl);

        short[] xHistory = new short[64];
        short[] yHistory = new short[64];
        short[] inputHistory = new short[64];
        byte[] statusHistory = new byte[64];
        Arrays.fill(xHistory, (short) 0x010B);
        Arrays.fill(yHistory, (short) 0x0200);
        main.hydrateRecordedHistory(xHistory, yHistory, inputHistory, statusHistory, 16);

        sk.setCentreX((short) 0x0100);
        sk.setCentreY((short) 0x0200);
        main.setXSpeed((short) 0xFF82);

        assertFalse(strategy.updateApproaching(sk, main, 0));
        assertEquals(0x0102, sk.getCentreX() & 0xFFFF,
                "ROM uses the signed high byte of Sonic's x_vel during Tails fly-in, so 0xFF82 adds a +1 speed bonus");
    }

    private static void installFlatFloorLevelManager() {
        installFloorLevelManager(x -> 32);
    }

    private static void installFloorLevelManager(IntUnaryOperator firstSolidRow) {
        installFloorLevelManager(firstSolidRow, column -> 8);
    }

    private static void installFloorLevelManager(IntUnaryOperator firstSolidRow, IntUnaryOperator height) {
        GameplayModeContext mode = TestEnvironment.activeGameplayMode();
        LevelManager levelManager = mock(LevelManager.class);
        ChunkDesc solidFloor = new ChunkDesc(7 | 0x1000);
        byte[] heights = new byte[SolidTile.TILE_SIZE_IN_ROM];
        for (int i = 0; i < heights.length; i++) {
            heights[i] = (byte) height.applyAsInt(i);
        }
        SolidTile floorTile = new SolidTile(7, heights, new byte[SolidTile.TILE_SIZE_IN_ROM], (byte) 0);

        when(levelManager.getCurrentLevel()).thenReturn(mock(Level.class));
        when(levelManager.getChunkDescAt(eq((byte) 0), anyInt(), anyInt())).thenAnswer(
                call -> (int) call.getArgument(2) >= firstSolidRow.applyAsInt(call.getArgument(1)) ? solidFloor : null);
        when(levelManager.getSolidTileForChunkDesc(eq(solidFloor), eq(0x0C), anyBoolean())).thenReturn(floorTile);

        mode.attachLevelManagers(mode.getWaterSystem(), mode.getParallaxManager(),
                mode.getTerrainCollisionManager(), mode.getCollisionSystem(),
                mode.getSpriteManager(), levelManager);
    }

    private static void installNoTerrainLevelManager() {
        GameplayModeContext mode = TestEnvironment.activeGameplayMode();
        LevelManager levelManager = mock(LevelManager.class);
        when(levelManager.getCurrentLevel()).thenReturn(mock(Level.class));

        mode.attachLevelManagers(mode.getWaterSystem(), mode.getParallaxManager(),
                mode.getTerrainCollisionManager(), mode.getCollisionSystem(),
                mode.getSpriteManager(), levelManager);
    }

    private static void installScreenEdgeWallThenClearFloorLevelManager() {
        GameplayModeContext mode = TestEnvironment.activeGameplayMode();
        LevelManager levelManager = mock(LevelManager.class);
        ChunkDesc edgeWallFloor = new ChunkDesc(8 | 0x3000);
        ChunkDesc clearFloor = new ChunkDesc(7 | 0x1000);
        byte[] floorHeights = new byte[SolidTile.TILE_SIZE_IN_ROM];
        byte[] wallWidths = new byte[SolidTile.TILE_SIZE_IN_ROM];
        Arrays.fill(floorHeights, (byte) 8);
        Arrays.fill(wallWidths, (byte) 16);
        SolidTile wallFloorTile = new SolidTile(8, floorHeights, wallWidths, (byte) 0);
        SolidTile clearFloorTile = new SolidTile(7, floorHeights, new byte[SolidTile.TILE_SIZE_IN_ROM], (byte) 0);

        when(levelManager.getCurrentLevel()).thenReturn(mock(Level.class));
        when(levelManager.getChunkDescAt(eq((byte) 0), anyInt(), anyInt()))
                .thenAnswer(invocation -> {
                    int x = invocation.getArgument(1);
                    if (x < 32) return edgeWallFloor;
                    return (int) invocation.getArgument(2) >= 32 ? clearFloor : null;
                });
        when(levelManager.getSolidTileForChunkDesc(eq(edgeWallFloor), eq(0x0C), anyBoolean())).thenReturn(wallFloorTile);
        when(levelManager.getSolidTileForChunkDesc(eq(edgeWallFloor), eq(0x0D), anyBoolean())).thenReturn(wallFloorTile);
        when(levelManager.getSolidTileForChunkDesc(eq(clearFloor), eq(0x0C), anyBoolean())).thenReturn(clearFloorTile);

        mode.attachLevelManagers(mode.getWaterSystem(), mode.getParallaxManager(),
                mode.getTerrainCollisionManager(), mode.getCollisionSystem(),
                mode.getSpriteManager(), levelManager);
    }
}
