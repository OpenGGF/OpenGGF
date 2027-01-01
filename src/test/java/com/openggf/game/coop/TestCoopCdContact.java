package com.openggf.game.coop;

import com.openggf.game.CharacterKey;
import com.openggf.game.GameServices;
import com.openggf.game.GameplayLaunchTeam;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.game.soniccd.objects.common.CdSpikes;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.parallel.Isolated;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@Isolated
class TestCoopCdContact {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();

    @Test
    void onlyThePartnerWhoLandsOnSpikesGetsHurtAndSpillsRings() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "sonic", "off", null, null, null);
        var team = new GameplayLaunchTeam(CharacterKey.SONIC, List.of(CharacterKey.SONIC));
        try (var game = new GameplayCaptureSession(settings)) {
            game.decorateModule(new CoopLaunch(team, CoopLaunch.CameraRule.PACE)::decorate);
            game.boot(DISC.borrow(), new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(CdStagePayload.R11A),
                    SonicCdZoneRegistry.actIndex(CdStagePayload.R11A), settings);
            var roster = CoopRoster.from(GameServices.level().getWorldSession());
            for (int i = 0; i < 45; i++) TestCoopSharedScreen.step(game, CoopInputFrame.NEUTRAL);
            var first = game.player();
            var second = roster.members().get(1);
            first.setRingCount(5);
            second.setRingCount(7);
            var spawn = new ObjectSpawn(first.getCentreX() + 64, first.getCentreY() - 20, 0x0a, 0, 0, false, 0);
            GameServices.level().getObjectManager().createDynamicObject(() -> new CdSpikes(spawn));
            second.setCentreX((short) spawn.x());
            second.setCentreY((short) (spawn.y() - 80));
            second.setAir(true);
            for (int i = 0; i < 50 && !second.isHurt(); i++) TestCoopSharedScreen.step(game, CoopInputFrame.NEUTRAL);
            assertTrue(second.isHurt());
            for (int i = 0; i < 3; i++) TestCoopSharedScreen.step(game, CoopInputFrame.NEUTRAL);
            assertEquals(0, second.getRingCount());
            assertFalse(first.isHurt());
            assertEquals(5, first.getRingCount());
        }
    }
}
