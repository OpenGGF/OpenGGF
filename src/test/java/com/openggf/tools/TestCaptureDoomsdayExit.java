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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;

import static com.openggf.game.sonic3k.constants.Sonic3kZoneIds.*;
import static org.junit.jupiter.api.Assertions.*;

/** Exercise the final arena, Doomsday and the subsequent ending load. */
@Isolated
@RequiresRom(SonicGame.SONIC_3K)
@Tag("exhaustive-audit")
class TestCaptureDoomsdayExit {
    @ParameterizedTest
    @ValueSource(ints = {320, 800})
    void skippedPresentationReleasesTheHoldSoFlightCanEnd(int width) throws Exception {
        var settings = new GameplayCaptureSession.Settings(width, "sonic", "", "off", null,
                0x34B0, 0x300, "3333333", false, false, null, null, false, 200, false);
        verifyEnding(settings, 1, "dez2-sonic-flight-exit-" + width);
    }

    @Test
    void theTeamCanCarryTheEmeraldsFromTheStartOfDeathEggThroughTheEnding() throws Exception {
        // Seed only the inventory needed to enter Doomsday. Play both acts
        // with the normal spawn, live ring bank and a CPU-controlled partner.
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "tails", "off", null,
                null, null, "3333333", false, false, null, null, false, null, false);
        verifyEnding(settings, 0, "dez1-team-chainspike-ending-320");
    }

    private void verifyEnding(GameplayCaptureSession.Settings settings, int startAct, String name) throws Exception {
        var movie = new Bk2MovieLoader().load(Path.of("src/test/resources/routes/s3k/" + name + ".bk2"));
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), ZONE_DEZ, startAct, settings);
            if (startAct == 0) {
                assertEquals(0, session.player().getRingCount());
                assertEquals(1, GameServices.sprites().getSidekicks().size());
            }
            boolean actTwo = false, arena = false;
            int lives = GameServices.gameState().getLives();
            boolean held = false, released = false;
            for (var input : movie.getFrames()) {
                assertEquals(0, input.p2InputMask());
                session.step(input);
                GameServices.graphics().runPendingRenderThreadTasks();
                assertFalse(session.player().getDead(), () -> "Death at input " + input.frameIndex());
                assertTrue(GameServices.gameState().getLives() >= lives);
                var level = GameServices.level();
                actTwo |= level.getCurrentZone() == ZONE_DEZ && level.getCurrentAct() == 1;
                arena |= level.getCurrentZone() == ZONE_DEZ_BOSS_SS_ARENA;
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
            assertTrue(actTwo);
            assertTrue(arena);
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
