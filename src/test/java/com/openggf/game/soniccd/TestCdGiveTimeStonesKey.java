package com.openggf.game.soniccd;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.internal.HostedSuperForm;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.game.soniccd.program.CdProgramFlow;
import com.openggf.game.soniccd.program.CdProgramRequest;
import com.openggf.game.soniccd.program.CdSceneCoordinator;
import com.openggf.game.soniccd.program.CdStageResult;
import com.openggf.game.soniccd.timetravel.CdTimeTravel;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.lwjgl.glfw.GLFW;

import static org.junit.jupiter.api.Assertions.*;

/** The give-emeralds shortcut completes the Time Stones in Sonic CD, as earning the seventh does. */
class TestCdGiveTimeStonesKey {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();

    private static final GameplayCaptureSession.Settings SETTINGS =
            new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);

    @Test
    void theKeyGivesTheStonesOnlyWithDebugToolsOnAndRewindTakesThemBack() throws Exception {
        try (var game = new GameplayCaptureSession(SETTINGS)) {
            boot(game);
            var scenes = GameServices.module().getGameService(CdSceneCoordinator.class);
            var time = GameServices.module().getGameService(CdTimeTravel.class);
            var form = GameServices.module().getGameService(HostedSuperForm.class);
            var config = GameServices.configuration();

            config.setSessionOverride(SonicConfiguration.DEBUG_VIEW_ENABLED, false);
            press(game);
            assertEquals(0, scenes.timeStones());

            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var before = rewind.capture();
            config.setSessionOverride(SonicConfiguration.DEBUG_VIEW_ENABLED, true);
            press(game);
            assertEquals(CdTimeTravel.ALL_TIME_STONES, scenes.timeStones());
            assertTrue(form.canTransform(game.player()));
            assertTrue(time.goodFuture());
            assertTrue(((CdLevel) GameServices.level().getCurrentLevel()).flags().goodFuture);
            assertEquals(0, GameServices.gameState().getEmeraldCount());

            rewind.restore(before);
            assertEquals(0, scenes.timeStones());
            assertFalse(form.canTransform(game.player()));
            assertFalse(time.goodFuture());
        }
    }

    @Test
    void theStonesLeadToTheGoodEnding() throws Exception {
        assertFalse(ending(false).good());
        assertTrue(ending(true).good());
    }

    private static CdProgramRequest.Ending ending(boolean give) throws Exception {
        try (var game = new GameplayCaptureSession(SETTINGS)) {
            boot(game);
            var scenes = GameServices.module().getGameService(CdSceneCoordinator.class);
            var flow = scenes.flow();
            flow.titleExited(CdProgramFlow.EXIT_NEW_GAME);
            if (give) {
                GameServices.configuration().setSessionOverride(SonicConfiguration.DEBUG_VIEW_ENABLED, true);
                press(game);
            }
            for (int act = 0; act < 21; act++) {
                if (flow.stageEnded(CdStageResult.cleared(3, CdStageResult.TIME_PRESENT, false, scenes.timeStones()))
                        instanceof CdProgramRequest.Ending ending) return ending;
            }
            return fail("The campaign did not reach an ending");
        }
    }

    /** A live key press, not a recorded controller row: recordings never carry debug shortcuts. */
    private static void press(GameplayCaptureSession game) {
        int key = GameServices.configuration().getInt(SonicConfiguration.GIVE_EMERALDS_KEY);
        var input = game.loop().getInputHandler();
        input.handleKeyEvent(key, GLFW.GLFW_PRESS);
        game.loop().step();
        input.handleKeyEvent(key, GLFW.GLFW_RELEASE);
        game.loop().step();
    }

    private static void boot(GameplayCaptureSession game) throws Exception {
        game.boot(DISC.borrow(), new SonicCdGameModule(),
                SonicCdZoneRegistry.zoneIndex(CdStagePayload.R11A), SonicCdZoneRegistry.actIndex(CdStagePayload.R11A), SETTINGS);
        game.step(null);
    }
}
