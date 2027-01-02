package com.openggf.level.objects;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.level.render.SpriteFrameCaptureInternalAccess;
import com.openggf.tests.RomTestUtils;
import com.openggf.tools.GameplayCaptureSession;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class TestTeamStarRewind {
    @Test
    void overlappingStarTrailsAdvanceIndependentlyAcrossRewind() throws Exception {
        var rom = RomTestUtils.ensureSonic1RomAvailable();
        var donor = RomTestUtils.ensureSonic2RomAvailable();
        assumeTrue(PresentationOffscreenTestContext.requested() && rom != null && donor != null);
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "tails", "s2", donor.toPath(), null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            GameServices.configuration().setSessionOverride(SonicConfiguration.HEROES_MODE, true);
            session.boot(rom.toPath(), 0, 0, settings);
            session.player().giveInvincibility();
            for (int i = 0; i < 6; i++) session.step(new Bk2FrameInput(i, 0, 0, false, ""));
            GameServices.sprites().getSidekicks().getFirst().giveInvincibility();
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            for (int i = 6; i < 10; i++) session.step(new Bk2FrameInput(i, 0, 0, false, ""));
            var snapshot = rewind.capture();
            var host = session.captureHostState();
            for (int pass = 0; pass < 2; pass++) {
                for (int i = 10; i < 34; i++) {
                    session.step(new Bk2FrameInput(i, 0, 0, false, ""));
                    var pictures = new ArrayList<Integer>();
                    for (var player : List.of(session.player(), GameServices.sprites().getSidekicks().getFirst())) {
                        var stars = (InvincibilityStarsObjectInstance) player.getInvincibilityObject();
                        assertEquals(player == session.player() ? 8 : -1, stars.getSlotIndex());
                        var calls = SpriteFrameCaptureInternalAccess.capture(() -> stars.appendRenderCommands(List.of())).calls();
                        pictures.add(((SpriteFrameCaptureInternalAccess.FrameCall) calls.getFirst()).frameIndex());
                    }
                    assertEquals(List.of(4 + (i - 1) / 6 % 4, 4 + (i - 7) / 6 % 4), pictures, "tick " + i);
                }
                rewind.restore(snapshot);
                session.restoreHostState(host);
            }
        }
    }
}
