package com.openggf.tools;

import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.graphics.FadeManager;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;

import static com.openggf.game.sonic3k.constants.Sonic3kZoneIds.*;
import static org.junit.jupiter.api.Assertions.*;

/** Play from a declared Death Egg 2 position through both subsequent level loads. */
@Isolated
@RequiresRom(SonicGame.SONIC_3K)
@Tag("exhaustive-audit")
class TestCaptureDoomsdayExit {
    @ParameterizedTest
    @ValueSource(ints = {320, 800})
    void skippedPresentationReleasesTheHoldSoFlightCanEnd(int width) throws Exception {
        var settings = new GameplayCaptureSession.Settings(width, "sonic", "", "off", null,
                0x34B0, 0x300, "3333333", false, false, null, null, false, 200, false);
        var movie = new Bk2MovieLoader().load(Path.of(
                "src/test/resources/routes/s3k/dez2-sonic-flight-exit-" + width + ".bk2"));
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), ZONE_DEZ, 1, settings);
            int lives = GameServices.gameState().getLives();
            boolean held = false, released = false;
            for (var input : movie.getFrames()) {
                session.step(input);
                GameServices.graphics().runPendingRenderThreadTasks();
                assertFalse(session.player().getDead(), () -> "Death at input " + input.frameIndex());
                assertTrue(GameServices.gameState().getLives() >= lives);
                var level = GameServices.level();
                if (level.getCurrentZone() != ZONE_DDZ || released) continue;
                var fade = SessionManager.getCurrentGameplayMode().getFadeManager();
                if (level.hasPendingFreshLevelTransitionBoundary()) {
                    assertTrue(level.getTransitions().isTitleCardRequested());
                    assertEquals(FadeManager.FadeState.HOLD_BLACK, fade.getState());
                    held = true;
                } else if (!level.getTransitions().isTitleCardRequested()) {
                    assertTrue(held, "Doomsday entered without the outgoing hold");
                    assertFalse(fade.isActive(), "A stale hold blocks the ending request");
                    assertSame(session.player(), GameServices.camera().getFocusedSprite());
                    assertEquals(0, session.player().getRingCount());
                    released = true;
                }
            }
            assertTrue(released);
            assertEquals(ZONE_DDZ, GameServices.level().getCurrentZone());
            assertEquals(ZONE_INTRO_ENDING, GameServices.level().getRequestedZone());
            assertEquals(1, GameServices.level().getRequestedAct());
            // An outstanding request alone would also pass on a permanently black field.
            for (int i = 0; i < 64 && GameServices.level().getCurrentZone() == ZONE_DDZ; i++) {
                session.step(new Bk2FrameInput(movie.getFrameCount() + i, 0, 0, false, ""));
                session.renderFrame();
            }
            assertEquals(ZONE_INTRO_ENDING, GameServices.level().getCurrentZone());
            assertEquals(1, GameServices.level().getCurrentAct());
        }
    }
}
