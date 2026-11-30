package com.openggf.tests;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

/** Native checkpoints from the paired MHZ1 carry drop and subsequent CPU flap. */
@RequiresRom(SonicGame.SONIC_3K)
class TestS3kMhzIntroFlight {
    @AfterEach void reset() {
        SonicConfigurationService.getInstance().clearSessionOverrides();
        SessionManager.clear();
    }

    @Test void pairedTailsFlapsFromDelayedCpuInput() throws Exception {
        var config = SonicConfigurationService.getInstance(); config.clearSessionOverrides();
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "tails");
        config.setSessionOverride(SonicConfiguration.DISPLAY_ASPECT, "NATIVE_4_3");
        config.setSessionOverride(SonicConfiguration.SCREEN_WIDTH_PIXELS, 320);
        SessionManager.clear(); TestEnvironment.activeGameplayMode();
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(7, 0).withFreshLevelStartLifecycle().build();
        assertEquals(320, fixture.camera().getWidth());
        assertEquals("sonic", fixture.sprite().getCode());
        var introCarriers = GameServices.sprites().getSidekicks();
        assertEquals(1, introCarriers.size(), "native MHZ1 carry-in Tails is the only Player_2");
        assertTrue(GameServices.level().consumePendingInitialProcessSpritesPass());
        var movie = new Bk2MovieLoader().loadMovieOrInputLog(Path.of(
                "src/test/resources/routes/s3k/mhz1-team-cold-complete-320.bk2"));
        fixture.runner().primeInputState(movie.getFrame(0));
        var tails = introCarriers.getFirst();
        for (int frame = 1; frame <= 97; frame++) {
            step(fixture, movie.getFrame(frame));
            if (frame == 96) {
                assertTrue(tails.getCpuController().getInputJumpPress(), "delayed CPU press");
                assertEquals(2, tails.getDoubleJumpFlag(), "press arms native ascent");
                assertEquals(0xC1, tails.getDoubleJumpProperty() & 0xFF);
                assertEquals(248, tails.getYSpeed());
            }
        }
        assertFalse(tails.getCpuController().getInputJumpPress(), "held jump has no second edge");
        assertTrue(tails.getCpuController().getInputJump());
        assertEquals(3, tails.getDoubleJumpFlag());
        assertEquals(0xC0, tails.getDoubleJumpProperty() & 0xFF);
        assertEquals(216, tails.getYSpeed(), "native flight ascent at input 97");
    }

    private static void step(HeadlessTestFixture fixture, Bk2FrameInput input) {
        int mask = input.p1InputMask();
        fixture.stepFrame((mask & 1) != 0, (mask & 2) != 0, (mask & 4) != 0, (mask & 8) != 0, (mask & 16) != 0);
    }

}
