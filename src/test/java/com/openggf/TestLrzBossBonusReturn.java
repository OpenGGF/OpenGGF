package com.openggf;

import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;

import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_JUMP;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;

@RequiresRom(SonicGame.SONIC_3K)
class TestLrzBossBonusReturn {
    @Test
    void nativeMarginsLeaveTheBossCheckpointReturnIntact() throws Exception {
        var settings = new GameplayCaptureSession.Settings(352, "sonic", "tails,knuckles", "off",
                null, 0x9C0, 0x368, null, false, false, null, null, false, 50,
                false, false, "NATIVE", "NORMAL");
        try (var session = new GameplayCaptureSession(settings)) {
            int zone = Sonic3kZoneIds.ZONE_LRZ_BOSS_HPZ;
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), zone, 0, settings);
            var jump = new Bk2FrameInput(0, INPUT_JUMP, 1, false, "");
            // Jump into the checkpoint stars, then let Sonic fall out of Gumball.
            boolean entered = false;
            for (int frame = 0; frame < 900; frame++) {
                session.step(frame >= 119 && frame < 145 ? jump : null);
                var mode = session.loop().getCurrentGameMode();
                if (!entered && mode == GameMode.BONUS_STAGE) {
                    assertEquals(Sonic3kZoneIds.ZONE_GUMBALL, GameServices.level().getCurrentZone());
                    entered = true;
                }
                if (entered && mode == GameMode.LEVEL) {
                    // LRZ3_ScreenInit (sonic3k.asm:119356-119388) skips the opening autoscroll.
                    assertEquals(zone, GameServices.level().getCurrentZone());
                    assertEquals(0, GameServices.level().getCurrentAct());
                    assertEquals(1, GameServices.level().getCheckpointState().getStarPostActivationMark());
                    assertEquals(0x920, GameServices.camera().getX());
                    assertEquals(0x2F0, GameServices.camera().getY());
                    assertEquals(2, GameServices.sprites().getRegisteredSidekicks().size());
                    return;
                }
            }
            fail(entered ? "Did not resume the boss act" : "Did not enter Gumball");
        }
    }
}
