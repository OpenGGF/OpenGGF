package com.openggf.tests;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.runtime.MhzZoneRuntimeState;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

/** Native pollen counter and RNG checkpoints from the paired MHZ1 route. */
@RequiresRom(SonicGame.SONIC_3K)
class TestS3kMhzPollenLifetime {
    @AfterEach void reset() {
        SonicConfigurationService.getInstance().clearSessionOverrides();
        SessionManager.clear();
    }

    @Test void offscreenRisingPollenReleasesItsCounterWhenItFinishesFloating() throws Exception {
        var config = SonicConfigurationService.getInstance(); config.clearSessionOverrides();
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "tails");
        config.setSessionOverride(SonicConfiguration.DISPLAY_ASPECT, "NATIVE_4_3");
        config.setSessionOverride(SonicConfiguration.SCREEN_WIDTH_PIXELS, 320);
        SessionManager.clear(); TestEnvironment.activeGameplayMode();
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(7, 0).withFreshLevelStartLifecycle().build();
        assertEquals(320, fixture.camera().getWidth());
        assertEquals("sonic", fixture.sprite().getCode());
        assertTrue(GameServices.level().consumePendingInitialProcessSpritesPass());
        var movie = new Bk2MovieLoader().loadMovieOrInputLog(Path.of(
                "src/test/resources/routes/s3k/mhz1-team-cold-complete-320.bk2"));
        fixture.runner().primeInputState(movie.getFrame(0));
        var state = (MhzZoneRuntimeState) GameServices.zoneRuntimeState();
        for (int frame = 1; frame <= 2694; frame++) {
            step(fixture, movie.getFrame(frame));
            if (frame == 2593) {
                assertEquals(8, state.pollenParticleCount(), "offscreen rising pollen is still counted");
            }
            if (frame == 2594) {
                assertEquals(7, state.pollenParticleCount(), "floating dispatch releases one particle");
            }
            if (frame == 2693) {
                assertEquals(15, state.pollenParticleCount(), "counter drops below the next spawn gate");
                assertEquals(0x2C28C1DB, GameServices.rng().getSeed());
            }
        }
        assertEquals(0x1E9A0C13, GameServices.rng().getSeed(), "native P2 pollen draw at input 2694");
    }

    private static void step(HeadlessTestFixture fixture, Bk2FrameInput input) {
        int mask = input.p1InputMask();
        fixture.stepFrame((mask & 1) != 0, (mask & 2) != 0, (mask & 4) != 0, (mask & 8) != 0, (mask & 16) != 0);
    }

}
