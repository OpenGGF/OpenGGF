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
            var partner = GameServices.sprites().getSidekicks().getFirst();
            session.player().giveShield();
            partner.giveShield();
            session.step(new Bk2FrameInput(0, 0, 0, false, ""));
            var first = (ShieldObjectInstance) session.player().getShieldObject();
            var second = (ShieldObjectInstance) partner.getShieldObject();
            assertEquals(6, first.getSlotIndex());
            assertEquals(-1, second.getSlotIndex());
            assertEquals(1, first.scriptTick());
            assertEquals(1, second.scriptTick());

            session.player().giveInvincibility();
            for (int i = 1; i < 7; i++) session.step(new Bk2FrameInput(i, 0, 0, false, ""));
            partner.giveInvincibility();
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            for (int i = 7; i < 11; i++) session.step(new Bk2FrameInput(i, 0, 0, false, ""));
            // The second snapshot must include the teammate's recreated stars.
            for (int pass = 0; pass < 2; pass++) {
                var snapshot = rewind.capture();
                var host = session.captureHostState();
                checkTrailCycle(session);
                rewind.restore(snapshot);
                session.restoreHostState(host);
            }
            checkTrailCycle(session);
        }
    }

    private static void checkTrailCycle(GameplayCaptureSession session) throws Exception {
        var partner = GameServices.sprites().getSidekicks().getFirst();
        for (int i = 11; i < 35; i++) {
            session.step(new Bk2FrameInput(i, 0, 0, false, ""));
            var leader = (AbstractObjectInstance) session.player().getInvincibilityObject();
            var follower = (AbstractObjectInstance) partner.getInvincibilityObject();
            assertEquals(8, leader.getSlotIndex());
            assertEquals(-1, follower.getSlotIndex());
            // First pictures load one tick after the grants at 1 and 7.
            assertEquals(4 + (i - 2) / 6 % 4, firstPicture(leader), "leader tick " + i);
            assertEquals(4 + (i - 8) / 6 % 4, firstPicture(follower), "partner tick " + i);
        }
    }

    @Test
    void sonic3kTeammatesBothAdvanceWithoutSharingTheInvincibilitySlot() throws Exception {
        var rom = RomTestUtils.ensureSonic3kRomAvailable();
        assumeTrue(PresentationOffscreenTestContext.requested() && rom != null);
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "tails", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            GameServices.configuration().setSessionOverride(SonicConfiguration.HEROES_MODE, true);
            session.boot(rom.toPath(), 0, 0, settings);
            var partner = GameServices.sprites().getSidekicks().getFirst();
            session.player().giveInvincibility();
            partner.giveInvincibility();
            var leader = (AbstractObjectInstance) session.player().getInvincibilityObject();
            var follower = (AbstractObjectInstance) partner.getInvincibilityObject();
            assertEquals(102, leader.getSlotIndex());
            assertEquals(-1, follower.getSlotIndex());
            for (int i = 0; i < 2; i++) {
                session.step(new Bk2FrameInput(i, 0, 0, false, ""));
                int picture = i == 0 ? 5 : 7;
                assertEquals(picture, firstPicture(leader));
                assertEquals(picture, firstPicture(follower));
            }
        }
    }

    private static int firstPicture(AbstractObjectInstance stars) {
        var calls = SpriteFrameCaptureInternalAccess.capture(() -> stars.appendRenderCommands(List.of())).calls();
        return ((SpriteFrameCaptureInternalAccess.FrameCall) calls.getFirst()).frameIndex();
    }
}
