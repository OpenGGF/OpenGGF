package com.openggf.game.sonic3k.objects;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.sprites.playable.ObjectControlState;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

@Isolated
@RequiresRom(SonicGame.SONIC_3K)
class TestCutsceneControl {
    @Test
    void originalRecordingKeepsTheFormAndTheNextWorldUsesPlayerRules() throws Exception {
        var rom = RomTestUtils.ensureSonic3kRomAvailable().toPath();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            boot.useOriginalRecordingForNextBoot();
            boot.boot(rom, 2, 0);
            assertVictoryForm(true);

            boot.reboot(rom, 2, 0);
            assertVictoryForm(false);
        }
    }

    private static void assertVictoryForm(boolean expectedSuper) {
        var player = GameServices.sprites().getMainPlayable();
        var form = player.getSuperStateController();
        form.debugActivate();
        assertTrue(form.isSuper());
        S3kSignpostInstance.applyMainPlayerEndingPose(player);
        assertEquals(expectedSuper, form.isSuper());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void victoryPoseRevertsTeamExceptInPublishedRaces(boolean racing) throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "tails", "off", null, null, null,
                "3333333", false, false, null, null, false, null, false, false, "NATIVE", "NORMAL");
        try (var session = new GameplayCaptureSession(settings)) {
            GameServices.configuration().setSessionOverride(SonicConfiguration.HEROES_MODE, true);
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 2, 0, settings);
            for (int i = 0; i < 90; i++) session.step(null);
            var mode = SessionManager.getCurrentGameplayMode();
            var leader = session.player();
            var partner = mode.getHeroesMode().team().get(1);
            var form = leader.getSuperStateController();
            var partnerForm = partner.getSuperStateController();
            leader.addRings(120);
            form.debugActivate();
            for (int i = 0; i < 90; i++) session.step(null);
            assertTrue(form.isHyperFormActive());
            assertTrue(partnerForm.isSuper());

            mode.setExclusiveLiveInput(racing);
            S3kSignpostInstance.applyMainPlayerEndingPose(leader);
            assertTrue(leader.isObjectControlled());
            assertEquals(racing, form.isSuper());
            assertEquals(racing, partnerForm.isSuper());
            partnerForm.debugActivate();
            assertEquals(racing, partnerForm.isSuper());
            ObjectControlState.none().applyTo(leader);
            form.debugActivate();
            assertTrue(form.isSuper());
        }
    }
}
