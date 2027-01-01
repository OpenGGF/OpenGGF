package com.openggf.tools;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameServices;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

@Isolated
@RequiresRom(SonicGame.SONIC_1)
class TestBorrowedPeelOut {
    private static final int UP = 1, RIGHT = 8, JUMP = 16;
    private int frame;

    private void step(GameplayCaptureSession session, int mask) {
        session.step(new Bk2FrameInput(frame++, mask, (mask & JUMP) != 0 ? 1 : 0, false, ""));
    }

    @ParameterizedTest
    @CsvSource({
            // Donation, original recording, jump, still above normal speed while holding Right
            "scd,              false, false, true",
            "s1+charge=scd,    false, false, true",
            "scd;speed=s1,     false, false, false",
            "scd,              false, true,  false",
            "scd;speed=s3k,    false, true,  true",
            "scd,              true,  false, false",
            "scd;speed=s3k,    true,  true,  false"
    })
    void holdingForwardAfterRelease(String donation, boolean replay, boolean jump, boolean keep) throws Exception {
        CdTestMedia.usaCue();
        if (donation.contains("s3k")) {
            org.junit.jupiter.api.Assumptions.assumeTrue(RomTestUtils.ensureSonic3kRomAvailable() != null,
                    "Sonic 3&K speed donor");
        }
        boolean preset = donation.equals("scd");
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "none", preset ? donation : "custom",
                null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            if (!preset) GameServices.configuration().setSessionOverride(SonicConfiguration.CROSS_GAME_DONATIONS, donation);
            if (replay) session.useOriginalRecordingForNextBoot();
            session.boot(RomTestUtils.ensureSonic1RomAvailable().toPath(), 0, 0, settings);
            var player = session.player();
            for (int i = 0; i < 60; i++) step(session, 0);
            step(session, UP);
            step(session, UP | JUMP);
            for (int i = 0; i < 32; i++) step(session, UP);
            if (jump) {
                for (int i = 0; i < 3; i++) step(session, 0);
            }
            int input = jump ? RIGHT | JUMP : RIGHT;
            step(session, input);
            assertTrue(player.getXSpeed() > player.getMax());
            step(session, input);
            assertEquals(jump, player.getAir());
            int speed = jump ? player.getXSpeed() : player.getGSpeed();
            if (keep) assertTrue(speed > player.getMax());
            else assertEquals(player.getMax(), speed);
        }
    }
}
