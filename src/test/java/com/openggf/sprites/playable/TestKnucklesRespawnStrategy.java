package com.openggf.sprites.playable;

import com.openggf.game.session.SessionManager;
import com.openggf.physics.Direction;
import com.openggf.sprites.animation.SpriteAnimationEndAction;
import com.openggf.sprites.animation.SpriteAnimationScript;
import com.openggf.sprites.animation.SpriteAnimationSet;
import com.openggf.sprites.managers.PlayableSpriteMovement;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for {@link KnucklesRespawnStrategy} pose selection and physics gating.
 */
class TestKnucklesRespawnStrategy {

    @Test
    void requiresPhysics_falseBeforeDrop() {
        // Strategy starts in glide phase — physics should be skipped
        KnucklesRespawnStrategy strategy = new KnucklesRespawnStrategy(null);
        assertFalse(strategy.requiresPhysics(),
                "Glide phase should not require physics (manual positioning)");
    }

    @Test
    void requiresPhysics_trueDuringDrop() {
        // After drop is triggered, physics must run so gravity applies
        KnucklesRespawnStrategy strategy = new KnucklesRespawnStrategy(null);
        strategy.triggerDrop();
        assertTrue(strategy.requiresPhysics(),
                "Drop phase must require physics for gravity to apply");
    }

    @AfterEach
    void tearDown() {
        SessionManager.clear();
    }

    @Test
    void leftwardLeaderBringsCompanionInBeyondTheSimulationEdge(
            @org.junit.jupiter.api.io.TempDir java.nio.file.Path directory) throws Exception {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_3K);
        var config = com.openggf.configuration.SonicConfigurationService.createStandalone(directory);
        config.setSessionOverride(com.openggf.configuration.SonicConfiguration.SCREEN_WIDTH_PIXELS, 400);
        config.setSessionOverride(com.openggf.configuration.SonicConfiguration.WIDESCREEN_DRAW_MODE, "EDGE");
        var leader = new Sonic("sonic", (short) 160, (short) 400);
        leader.setXSpeed((short) -0x400);
        var sidekick = new Knuckles("knuckles_p2", (short) 0, (short) 0);
        var camera = sidekick.currentCamera();
        camera.refreshViewportDimensions(config);
        var strategy = new KnucklesRespawnStrategy(new SidekickCpuController(sidekick, leader));
        assertTrue(strategy.beginApproach(sidekick, leader));
        assertEquals(camera.getX() + 432, sidekick.getX());
    }

    @ParameterizedTest
    @EnumSource(value = Direction.class, names = {"LEFT", "RIGHT"})
    void respawnUsesPlayableGlidePoseUntilDrop(Direction travel) throws Exception {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_3K);
        Knuckles sidekick = new Knuckles("knuckles_p2", (short) 0, (short) 0);
        Sonic leader = new Sonic("sonic", (short) 160, (short) 400);
        leader.setXSpeed((short) (travel == Direction.LEFT ? -0x400 : 0x400));
        sidekick.setCpuControlled(true);
        SidekickCpuController cpu = new SidekickCpuController(sidekick, leader);
        KnucklesRespawnStrategy strategy = new KnucklesRespawnStrategy(cpu);
        cpu.setRespawnStrategy(strategy);

        // Use recognisable script frames to detect when Animate replaces the direct glide mapping.
        SpriteAnimationSet scripts = new SpriteAnimationSet();
        scripts.addScript(0x20, new SpriteAnimationScript(0, List.of(0xAA), SpriteAnimationEndAction.LOOP, 0));
        scripts.addScript(0x21, new SpriteAnimationScript(0, List.of(0xCA), SpriteAnimationEndAction.LOOP, 0));
        sidekick.setAnimationSet(scripts);

        Knuckles playable = new Knuckles("playable-glide", (short) 0, (short) 0);
        playable.setDirection(travel);
        var activateGlide = PlayableSpriteMovement.class.getDeclaredMethod("activateGlide");
        activateGlide.setAccessible(true);
        activateGlide.invoke(playable.getMovementManager());

        cpu.despawn();
        cpu.update(64);
        assertTrue(cpu.isApproaching());
        sidekick.getAnimationManager().update(64);
        assertEquals(playable.getMappingFrame(), sidekick.getMappingFrame(), "first approach frame");
        assertEquals(playable.getAnimationId(), sidekick.getAnimationId());

        cpu.update(65);
        sidekick.getAnimationManager().update(65);
        assertEquals(playable.getMappingFrame(), sidekick.getMappingFrame(), "moving approach frame");
        assertEquals(travel, sidekick.getDirection());
        assertEquals(travel == Direction.LEFT, sidekick.getRenderHFlip());
        assertEquals(0, sidekick.getDoubleJumpFlag(), "pose must not enter glide physics");

        strategy.triggerDrop();
        cpu.update(66);
        sidekick.getAnimationManager().update(66);
        assertEquals(0x21, sidekick.getAnimationId());
        assertEquals(0xCA, sidekick.getMappingFrame());

        sidekick.setAir(false);
        cpu.update(67);
        assertFalse(cpu.isApproaching());
        assertEquals(-1, sidekick.getForcedAnimationId());
        assertFalse(sidekick.isObjectMappingFrameControl());
    }
}
