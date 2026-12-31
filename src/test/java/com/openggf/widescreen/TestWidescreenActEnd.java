package com.openggf.widescreen;

import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameServices;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.session.SessionManager;
import com.openggf.graphics.RgbaImage;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import static org.junit.jupiter.api.Assertions.*;

@Isolated
@RequiresRom(SonicGame.SONIC_2)
class TestWidescreenActEnd {
    @Test
    void bothRunnersClearThePictureWhileTheNativeSlotsStayAtTheWall() throws Exception {
        var settings = new GameplayCaptureSession.Settings(528, "sonic", "tails", "off", null, 0x2990, 0x2D0);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            for (int frame = 0; frame <= 180; frame++) {
                session.step(new Bk2FrameInput(frame, AbstractPlayableSprite.INPUT_RIGHT, 0, false, "R"));
                if (frame == 110) assertTrue(runnerVisible(session, 344, 384), "lead reaches the wall");
                if (frame == 118) assertFalse(runnerVisible(session, 344, 384), "gap between runners");
                if (frame == 128) assertTrue(runnerVisible(session, 344, 384), "partner follows");
            }
            var sprites = GameServices.sprites();
            assertTrue(GameServices.gameState().isActCompletionSignalActive());
            assertEquals(0x2B08, sprites.getMainPlayable().getCentreX());
            assertEquals(0x2B08, sprites.getSidekicks().getFirst().getCentreX());
            assertFalse(runnerVisible(session, 320, 384), "neither runner should still cover the sky");
        }
    }

    @Test
    void strictStopStaysVisibleInAnIsolatedRunOnly() throws Exception {
        var settings = new GameplayCaptureSession.Settings(400, "sonic", "none", "off", null, 0x2990, 0x2D0);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            var mode = SessionManager.getCurrentGameplayMode();
            mode.beginGameplayRun(GameplayRunPolicy.isolatedAct(), 0, 0);
            GameServices.gameState().setEndOfLevelActive(true);
            for (int frame = 0; frame <= 160; frame++) {
                session.step(new Bk2FrameInput(frame, AbstractPlayableSprite.INPUT_RIGHT, 0, false, "R"));
                if (frame == 130) {
                    assertTrue(runnerVisible(session, 272, 320), "hosted run keeps native picture");
                    mode.endGameplayRun();
                }
            }
            assertEquals(0x2AC8, GameServices.sprites().getMainPlayable().getCentreX());
            assertFalse(runnerVisible(session, 272, 320), "campaign continues beyond strict stop");
        }
    }

    // Emerald Hill's empty sky between the goal and the arena mask, before the tally appears.
    private static boolean runnerVisible(GameplayCaptureSession session, int left, int right) {
        RgbaImage picture = session.render();
        RgbaImage terrain = session.render(false);
        for (int y = 72; y < 112; y++) {
            for (int x = left; x < right; x++) {
                if (picture.argb(x, y) != terrain.argb(x, y)) return true;
            }
        }
        return false;
    }
}
