package com.openggf.game.soniccd.special;

import com.openggf.game.soniccd.CdDiscDataSource;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The provider runs a stage from a program-flow entry to its exit contract. The values are the
 * native stage-select Special Stage 1 run's (README of {@code ss1-demo}): all six UFOs broken,
 * 160 rings, timer stopped at 81, a temporary-mode stage that skips the results screen and
 * names stage 2 next ({@code .GetNextStage}, Sub.asm:341-356).
 */
class TestCdSpecialStageProvider {
    @Test
    void timeUfoCanReturnAfterTheFirstExplosionFinishes() throws Exception {
        try (var disc = CdSpecialNative.disc()) {
            var provider = new CdSpecialStageProvider(() -> disc);
            provider.initializeStage(0);
            var stage = provider.session().stage();
            for (int i = 0; i < 200 && stage.stageInactive(); i++) stage.update(0, 0);
            assertFalse(stage.stageInactive());

            stage.timer = 20;
            stage.timerFrames = 1;
            stage.update(0, 0);
            var ufos = stage.ufos();
            var first = ufos.timeUfo();
            stage.update(0, 0);
            var sonic = stage.sonic();
            sonic.x = first.x() + first.xVel;
            sonic.y = first.y() + first.yVel;
            sonic.z = 0x240 << 16;
            ufos.update();
            assertEquals(49, stage.timer(), "breaking the time UFO gives 30 seconds");

            for (int i = 0; i < 59; i++) stage.update(0, 0);
            stage.timer = 19;
            ufos.spawnTimeUfo();
            assertTrue(first.alive());
            assertSame(first, ufos.timeUfo(), "the explosion still occupies the slot");
            ufos.update();
            assertFalse(first.alive());

            stage.timer = 20;
            ufos.spawnTimeUfo();
            assertFalse(ufos.timeUfo().alive(), "20 seconds is too early");
            stage.timer = 19;
            ufos.spawnTimeUfo();
            assertTrue(ufos.timeUfo().alive(), "the next warning creates a fresh time UFO");
            stage.update(0, 0);
            assertTrue(stage.sounds().contains(CdSpecialSound.TIME_UFO));
        }
    }

    @Test
    void theStageSelectDemoEndsWithTheNativeOutcome() throws Exception {
        try (CdDiscDataSource disc = CdSpecialNative.disc()) {
            CdSpecialStageProvider provider = new CdSpecialStageProvider(() -> disc);
            provider.begin(CdSpecialStageEntry.demo(0));
            int frames = 0;
            while (!provider.isFinished() && frames < 10_000) {
                provider.handleInput(0, 0);
                provider.update();
                frames++;
            }
            assertTrue(provider.isFinished(), "finished after " + frames + " frames");
            CdSpecialStageResult result = provider.result();
            assertEquals(0, result.ufosLeft());
            assertEquals(160, result.rings());
            assertEquals(81, result.timer());
            assertFalse(result.timeStoneWon());
            assertFalse(result.manualExit());
            assertFalse(result.showsResults());
            assertEquals(1, result.nextStageId());
            // Native: update 1 at frame 2245, the last update at 3814, the stage leaves at the end of that pass.
            assertEquals(CdSpecialStageSession.FADE_IN_FRAMES + (3814 - 2245) + CdSpecialStageSession.FRAMES_PER_UPDATE,
                    frames, "frames from the first update to the end of the last pass, plus the fade");
        }
    }
}
