package com.openggf.tests;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameServices;
import com.openggf.game.sonic1.objects.bosses.Sonic1GHZBossInstance;
import com.openggf.game.sonic2.objects.bosses.Sonic2EHZBossInstance;
import com.openggf.level.objects.boss.AbstractBossInstance;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Ordinary acts, without a scene host or a runway. */
class TestClassicBossCameraRelease {
    @TempDir Path temp;

    @ParameterizedTest
    @ValueSource(ints = {424, 426})
    @RequiresRom(SonicGame.SONIC_2)
    void emeraldHillDoesNotPushTheRunnerRightOnReversal(int width) throws Exception {
        // LevEvents_EHZ2_Routine4 (s2.asm:20470-20477), loc_2F460 (s2.asm:63712-63716).
        holdLeftThroughEscape(width, 1, 0x28A0, 0x42D, Sonic2EHZBossInstance.class, 0x2AB0);
    }

    @ParameterizedTest
    @ValueSource(ints = {424, 426})
    @RequiresRom(SonicGame.SONIC_1)
    void greenHillDoesNotPushTheRunnerRightOnReversal(int width) throws Exception {
        // DLE_GHZ3_End (_inc/DynamicLevelEvents.asm:195-197).
        holdLeftThroughEscape(width, 2, 0x29F0, 0x3AC, Sonic1GHZBossInstance.class, 0x2AC0);
    }

    private void holdLeftThroughEscape(int width, int act, int x, int y,
                                       Class<? extends AbstractBossInstance> type, int end) throws Exception {
        var play = HeadlessTestFixture.builder().withZoneAndAct(0, act)
                .startPosition((short) x, (short) y).startPositionIsCentre().build();
        var config = SonicConfigurationService.createStandalone(temp);
        var camera = play.camera();
        try {
            config.setSessionOverride(SonicConfiguration.SCREEN_WIDTH_PIXELS, width);
            config.setSessionOverride(SonicConfiguration.SCREEN_HEIGHT_PIXELS, 240);
            config.setSessionOverride(SonicConfiguration.WIDESCREEN_DRAW_MODE, "EDGE");
            camera.refreshViewportDimensions(config);
            camera.updatePosition(true);
            assertEquals(width, camera.getWidth());
            play.sprite().setInvulnerableFrames(1800);
            AbstractBossInstance boss = null;
            for (int i = 0; i < 700; i++) {
                play.stepFrame(false, false, false, boss == null, false);
                boss = GameServices.level().getObjectManager().getActiveObjects().stream()
                        .filter(type::isInstance).map(type::cast).findFirst().orElse(null);
                if (boss != null && boss.getState().routineSecondary == 4) break;
            }
            assertNotNull(boss);
            assertEquals(4, boss.getState().routineSecondary, "reached the native attack");
            boss.collapseToFinalHit();
            boss.onPlayerAttack(play.sprite(), null);
            int settled = 0;
            for (int i = 0; i < 650 && settled < 48; i++) {
                int before = camera.getX();
                play.stepFrame(false, false, true, false, false);
                assertFalse(play.sprite().getDead());
                int dx = camera.getX() - before;
                assertTrue(dx <= 2, "holding Left at " + Integer.toHexString(before)
                        + " advanced the camera by " + dx + " px at escape tick " + i);
                if (camera.getMaxX() == end) {
                    assertEquals(0, dx, "the opened boundary cannot feed its inset back into the camera");
                    settled++;
                }
            }
            assertEquals(48, settled, "ran through the entire two-pixel escape");
            assertTrue(boss.isDestroyed());
            // Walk right and then turn back
            // against the ratcheting wall before the capsule.
            for (int i = 0; i < 80; i++) {
                play.stepFrame(false, false, false, true, false);
            }
            for (int i = 0; i < 64; i++) {
                int before = camera.getX();
                play.stepFrame(false, false, true, false, false);
                int dx = camera.getX() - before;
                assertTrue(dx <= camera.getFastScrollCap(), "reversal moved the camera by " + dx);
            }
            // A display change drops the arena projection. The event
            // continues advancing the left wall until the act ends.
            int exitWidth = width == 424 ? 426 : 424;
            config.setSessionOverride(SonicConfiguration.SCREEN_WIDTH_PIXELS, exitWidth);
            camera.refreshViewportDimensions(config);
            int left = camera.getX();
            int runner = play.sprite().getCentreX();
            for (int i = 0; i < 12; i++) {
                play.stepFrame(false, false, true, false, false);
                assertTrue(camera.getX() <= left, "unprojected ratchet pushed the camera by "
                        + (camera.getX() - left) + "px at " + exitWidth);
                assertTrue(play.sprite().getCentreX() <= runner, "the wall pushed the player right");
            }
        } finally {
            camera.refreshViewportDimensions(GameServices.configuration());
        }
    }
}
