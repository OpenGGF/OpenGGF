package com.openggf.game.sonic3k.objects;

import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameServices;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import static com.openggf.game.sonic3k.constants.Sonic3kZoneIds.ZONE_LRZ;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_JUMP;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT;
import static org.junit.jupiter.api.Assertions.*;

@Isolated
@RequiresRom(SonicGame.SONIC_3K)
class TestLrzBoulderPartners {
    @Test
    void eachPassengerUsesTheirOwnHurtFrame() throws Exception {
        var settings = new GameplayCaptureSession.Settings(400, "sonic", "tails,knuckles", "off", null, 0x38A4, 0x1A0);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), ZONE_LRZ, 1, settings);
            var partners = GameServices.sprites().getSidekicks();
            var tails = partners.get(0);
            var knuckles = partners.get(1);
            for (int i = 0; i < 500; i++) {
                boolean jump = i % 32 < 18;
                session.step(new Bk2FrameInput(i, INPUT_RIGHT | (jump ? INPUT_JUMP : 0), jump ? 1 : 0, false, ""));
                if (session.player().isObjectControlled() && tails.isObjectControlled() && knuckles.isObjectControlled()) {
                    assertEquals(0x8D, session.player().getMappingFrame());
                    assertEquals(0x8A, tails.getMappingFrame());
                    assertEquals(0x8D, knuckles.getMappingFrame());
                    return;
                }
            }
            fail("The boulder did not catch all three players");
        }
    }
}
