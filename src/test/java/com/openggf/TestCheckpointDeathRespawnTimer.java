package com.openggf;

import com.openggf.control.InputHandler;
import com.openggf.game.CheckpointState;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.LevelState;
import com.openggf.game.sonic1.constants.Sonic1ObjectIds;
import com.openggf.game.sonic1.objects.Sonic1SpikeObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A death after a star post reloads the act with the act timer the post banked.
 * The reload builds a fresh level state, so the checkpoint-load routine has to put
 * {@code Saved_Timer} back: S2 {@code Obj79_LoadData} (s2.asm:44776-44786), S1
 * {@code Lamp_LoadInfo} and the S3K star-post load run the same
 * {@code move.l (Saved_Timer).w,(Timer).w / move.b #59,(Timer_frame).w /
 * subq.b #1,(Timer_second).w}. The banked 1:01 + 21 frames therefore restarts at
 * one frame before 1:01. S1 then runs {@code Level_Delay} (sonic.asm:2957-2963) for
 * four frames after {@code f_timecount} is set (sonic.asm:2919), and those frames tick.
 */
class TestCheckpointDeathRespawnTimer {
    private static final int FRAME_LIMIT = 900;
    private static final long BANKED_TIMER = 3681;
    private static final long REINSTATED_TIMER = 3600 + 60 - 1;

    @Nested @RequiresRom(SonicGame.SONIC_1)
    class Sonic1 {
        @Test void deathRespawnRestartsAtTheBankedTimer() throws Exception { respawn(false, 4); }

        @Test void fatalSpikesFreezeWhileThePlayerFallsAndCountsDownToRestart() throws Exception {
            var fixture = HeadlessTestFixture.builder().withZoneAndAct(0, 0).build();
            fixture.stepIdleFrames(30);
            var sonic = fixture.sprite();
            var objects = GameServices.level().getObjectManager();
            int startX = sonic.getCentreX();
            int spikeY = sonic.getCentreY() + sonic.getYRadius() + 0x10;
            // Upright spikes moving horizontally. A second dispatch would move
            // them again and release the now-airborne rider.
            var spikes = objects.createDynamicObject(() -> new Sonic1SpikeObjectInstance(
                    new ObjectSpawn(startX, spikeY, Sonic1ObjectIds.SPIKES, 0x02, 0, false, spikeY)));
            assertNotNull(spikes);
            fixture.stepIdleFrames(1);
            assertTrue(sonic.getDead());
            assertEquals(startX + 8, spikes.getX());
            assertEquals(-0x700, sonic.getYSpeed());
            int killY = sonic.getCentreY();

            fixture.stepIdleFrames(1);
            assertEquals(killY - 7, sonic.getCentreY());
            assertEquals(startX + 8, spikes.getX());
            assertTrue(sonic.getAir());
            assertTrue(sonic.isOnObject(), "KillSonic leaves obStatus bit 3 set during the fall");
            assertEquals(spikes.getSlotIndex(), sonic.getInteractSlotIndex());

            for (int i = 0; i < FRAME_LIMIT && !sonic.isInDeathRestartRoutine(); i++) {
                fixture.stepIdleFrames(1);
            }
            assertTrue(sonic.isInDeathRestartRoutine());
            int delay = sonic.getDeathCountdown();
            fixture.stepIdleFrames(1);
            assertEquals(delay - 1, sonic.getDeathCountdown());
            assertTrue(sonic.isOnObject());
            assertEquals(startX + 8, spikes.getX());
        }
    }

    @Nested @RequiresRom(SonicGame.SONIC_2)
    class Sonic2 {
        @Test void deathRespawnRestartsAtTheBankedTimer() throws Exception { respawn(false, 0); }
    }

    @Nested @RequiresRom(SonicGame.SONIC_3K)
    class Sonic3k {
        @Test void deathRespawnRestartsAtTheBankedTimer() throws Exception { respawn(true, 0); }
    }

    private static void respawn(boolean skipIntro, int loadTicks) throws Exception {
        var builder = HeadlessTestFixture.builder().withZoneAndAct(0, 0);
        if (skipIntro) {
            builder.withSkippedZoneIntro();
        }
        builder.build();
        GameLoop loop = new GameLoop(new InputHandler());
        loop.setGameMode(GameMode.LEVEL);
        for (int i = 0; i < 4; i++) loop.step();

        LevelState before = GameServices.level().getLevelGamestate();
        before.setTimerFrames(BANKED_TIMER);
        AbstractPlayableSprite player = player();
        CheckpointState checkpoint = assertInstanceOf(CheckpointState.class,
                GameServices.level().getCheckpointState());
        checkpoint.saveCheckpoint(1, player.getCentreX(), player.getCentreY(), false);
        assertEquals(BANKED_TIMER, checkpoint.getSavedTimerFrames());
        assertTrue(player.applyCrushDeath());

        LevelState reloaded = null;
        for (int i = 0; i < FRAME_LIMIT && reloaded == null; i++) {
            loop.step();
            LevelState current = GameServices.level().getLevelGamestate();
            if (current != null && current != before) reloaded = current;
        }
        assertNotNull(reloaded, "the death reloads the act");
        long timer = reloaded.getTimerFrames();
        long expected = REINSTATED_TIMER + loadTicks;
        assertTrue(timer >= expected && timer <= expected + 1,
                "the reload restarts the act timer from the star post's bank, got " + timer);
    }

    private static AbstractPlayableSprite player() {
        return (AbstractPlayableSprite) GameServices.camera().getFocusedSprite();
    }
}
