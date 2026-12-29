package com.openggf.sprites.playable;

import com.openggf.game.GameModuleRegistry;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.SessionManager;
import com.openggf.level.Level;
import com.openggf.level.LevelManager;
import com.openggf.level.objects.PerObjectRewindSnapshot;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * A rewind into a Sonic or Knuckles CPU sidekick's respawn entry replays the
 * same entry as the uninterrupted run. The entry strategies hold mutable
 * approach state (Sonic's failed floor probes and jump-in arc, Knuckles' glide
 * and drop) beside the controller's captured scalars.
 */
class TestSidekickRespawnStrategyRewind {

    @AfterEach
    void tearDown() {
        SessionManager.clear();
        GameModuleRegistry.reset();
    }

    @Test
    void rewindRestoresThePublishedControllerWord() {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_3K);
        var leader = new Sonic("sonic", (short) 0, (short) 0);
        var sidekick = new Knuckles("knuckles_p2", (short) 0, (short) 0);
        var cpu = cpuSidekick(sidekick, leader);
        cpu.lockController2WithScriptedLogicalInput(8, 16);
        var snapshot = sidekick.captureRewindState();
        cpu.mirrorRawController2LogicalForEndingPose();
        assertEquals(8, cpu.getDiagnosticNormalStepHeldInput());

        sidekick.restoreRewindState(snapshot);
        assertEquals(8, cpu.getDiagnosticGeneratedHeldInput());
        assertEquals(16, cpu.getDiagnosticGeneratedPressedInput());
        assertEquals(-1, cpu.getDiagnosticNormalStepHeldInput());
    }

    @Test
    void knucklesGlideReplaysAfterRewindFromInsideTheGlide() {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_3K);
        Sonic leader = new Sonic("sonic", (short) 0, (short) 0);
        leader.setCentreX((short) 0x00C0);
        leader.setCentreY((short) 0x0190);
        Knuckles sidekick = new Knuckles("knuckles_p2", (short) 0, (short) 0);
        SidekickCpuController cpu = cpuSidekick(sidekick, leader);
        assertTrue(cpu.getRespawnStrategy() instanceof KnucklesRespawnStrategy);

        cpu.despawn();
        cpu.update(64);
        assertTrue(cpu.isApproaching());
        cpu.update(65);
        cpu.update(66);
        PerObjectRewindSnapshot insideGlide = sidekick.captureRewindState();
        leader.setTopSolidBit((byte) 0xE);
        leader.setLrbSolidBit((byte) 0xF);
        leader.setHighPriority(true);

        // Past the drop, well beyond the frame the glide reaches the leader.
        List<Frame> live = run(cpu, sidekick, 67, 120);
        assertTrue(live.stream().anyMatch(Frame::physics), "the uninterrupted glide must reach its drop");
        assertEquals(0xE, sidekick.getTopSolidBit());
        assertEquals(0xF, sidekick.getLrbSolidBit());
        assertTrue(sidekick.isHighPriority());

        sidekick.restoreRewindState(insideGlide);
        assertEquals(live, run(cpu, sidekick, 67, 120));
    }

    @Test
    void sonicWalkInAttemptsAndJumpInReplayAfterRewind() {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_2);
        installNoTerrainLevelManager();
        Sonic leader = new Sonic("sonic", (short) 0, (short) 0);
        leader.setCentreX((short) 0x00A0);
        leader.setCentreY((short) 0x0070);
        Sonic sidekick = new Sonic("sonic_p2", (short) 0, (short) 0);
        SidekickCpuController cpu = cpuSidekick(sidekick, leader);
        assertTrue(cpu.getRespawnStrategy() instanceof SonicRespawnStrategy);

        cpu.despawn();
        PerObjectRewindSnapshot beforeFirstProbe = sidekick.captureRewindState();
        cpu.update(64);
        PerObjectRewindSnapshot afterFirstFailedProbe = sidekick.captureRewindState();

        // The third floorless attempt (frame 192) starts the jump-in.
        List<Frame> live = run(cpu, sidekick, 65, 200);
        assertTrue(live.get(live.size() - 1).damageImmune(), "the uninterrupted run must be jumping in");
        PerObjectRewindSnapshot midRise = sidekick.captureRewindState();
        leader.setTopSolidBit((byte) 0xE);
        leader.setLrbSolidBit((byte) 0xF);
        leader.setHighPriority(true);
        List<Frame> liveRise = run(cpu, sidekick, 201, 260);
        assertTrue(liveRise.stream().anyMatch(Frame::physics), "the rise must reach its peak");
        assertEquals(0xE, sidekick.getTopSolidBit());
        assertEquals(0xF, sidekick.getLrbSolidBit());
        assertTrue(sidekick.isHighPriority());

        sidekick.restoreRewindState(midRise);
        assertEquals(liveRise, run(cpu, sidekick, 201, 260), "rewind into the rise");

        sidekick.restoreRewindState(afterFirstFailedProbe);
        assertEquals(live, run(cpu, sidekick, 65, 200), "rewind between floorless walk-in attempts");

        // This capture had no entry state. Discard the later arc and start the retries afresh.
        sidekick.restoreRewindState(beforeFirstProbe);
        cpu.update(64);
        assertEquals(live, run(cpu, sidekick, 65, 200), "rewind before any attempt");
    }

    private static SidekickCpuController cpuSidekick(AbstractPlayableSprite sidekick, AbstractPlayableSprite leader) {
        sidekick.setCpuControlled(true);
        SidekickCpuController cpu = new SidekickCpuController(sidekick, leader);
        sidekick.setCpuController(cpu);
        return cpu;
    }

    private record Frame(int frame, SidekickCpuController.State state, int x, int y, int xSpeed, int ySpeed,
                         boolean locked, boolean physics, boolean damageImmune, int forcedAnimation,
                         byte topBit, byte lrbBit, boolean highPriority) {}

    private static List<Frame> run(SidekickCpuController cpu, AbstractPlayableSprite sidekick, int first, int last) {
        List<Frame> frames = new ArrayList<>();
        for (int frame = first; frame <= last; frame++) {
            cpu.update(frame);
            frames.add(new Frame(frame, cpu.getState(), sidekick.getCentreX(), sidekick.getCentreY(),
                    sidekick.getXSpeed(), sidekick.getYSpeed(), sidekick.isControlLocked(),
                    cpu.getRespawnStrategy().requiresPhysics(), cpu.isRespawnEntryDamageImmune(),
                    sidekick.getForcedAnimationId(), sidekick.getTopSolidBit(), sidekick.getLrbSolidBit(),
                    sidekick.isHighPriority()));
        }
        return frames;
    }

    private static void installNoTerrainLevelManager() {
        GameplayModeContext mode = TestEnvironment.activeGameplayMode();
        LevelManager levelManager = mock(LevelManager.class);
        when(levelManager.getCurrentLevel()).thenReturn(mock(Level.class));
        mode.attachLevelManagers(mode.getWaterSystem(), mode.getParallaxManager(),
                mode.getTerrainCollisionManager(), mode.getCollisionSystem(),
                mode.getSpriteManager(), levelManager);
    }
}
