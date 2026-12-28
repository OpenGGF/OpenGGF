package com.openggf;

import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.Sonic3kLevelEventManager;
import com.openggf.sprites.NativePositionOps;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;

import static com.openggf.game.sonic3k.constants.Sonic3kZoneIds.ZONE_FBZ;
import static com.openggf.game.sonic3k.constants.Sonic3kZoneIds.ZONE_GUMBALL;
import static com.openggf.game.sonic3k.constants.Sonic3kZoneIds.ZONE_HCZ;
import static com.openggf.game.sonic3k.constants.Sonic3kZoneIds.ZONE_MGZ;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_JUMP;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

@RequiresRom(SonicGame.SONIC_3K)
class TestS3kBonusPostReturn {
    @Test
    void flyingBatteryBossApproachLoadsAfterTheReturnCard() throws Exception {
        // Approach art normally drains before Sonic reaches post 6.
        var settings = settings(0x2D20 - 24, 0x66C, 320);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), ZONE_FBZ, 1, settings);
            for (int i = 0; i < 85; i++) session.step(null);
            NativePositionOps.writeXPosPreserveSubpixel(session.player(), 0x2D20);
            returnFromGumball(session, ZONE_FBZ, 1, 6);
            var boss = events().getFbzEvents();
            assertTrue(boss.isBossEventSetupAttempted());
            assertEquals(10, boss.getCloudRewindIds().stream().filter(java.util.Objects::nonNull).count());
        }
    }

    @Test
    void marbleGardenDistantTopPreviewLeavesRaisedTerrainActive() throws Exception {
        var settings = settings(0x3E00, 0x8F8, 352);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), ZONE_MGZ, 1, settings);
            returnFromGumball(session, ZONE_MGZ, 1, 7);
        }
    }

    @Test
    void hydrocityGeyserPreviewCanDeclineArtThroughItsLoadHandler() throws Exception {
        var settings = settings(0x1580, 0x66C, 352);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), ZONE_HCZ, 0, settings);
            returnFromGumball(session, ZONE_HCZ, 0, 1);
        }
    }

    private static Sonic3kLevelEventManager events() {
        return (Sonic3kLevelEventManager) GameServices.module().getLevelEventProvider();
    }

    private static GameplayCaptureSession.Settings settings(int x, int y, int width) {
        return new GameplayCaptureSession.Settings(width, "sonic", "tails,knuckles", "off",
                null, x, y, null, false, false, null, null, false, 50, false, false, "NATIVE", "NORMAL");
    }

    private static void returnFromGumball(GameplayCaptureSession session, int zone, int act, int post) {
        for (int i = 0; i < 119; i++) session.step(null);
        if (zone == ZONE_MGZ) assertTrue(events().getMgzEvents().backgroundCollisionState().active());
        var jump = new Bk2FrameInput(0, INPUT_JUMP, 1, false, "");
        boolean entered = false;
        for (int frame = 0; frame < 800; frame++) {
            session.step(frame < 26 ? jump : null);
            var mode = session.loop().getCurrentGameMode();
            if (!entered && mode == GameMode.BONUS_STAGE) {
                assertEquals(ZONE_GUMBALL, GameServices.level().getCurrentZone());
                entered = true;
            }
            // LevelIterationAdmissionController finishes the initial object pass after title release.
            if (entered && mode == GameMode.LEVEL && !GameServices.level().hasPendingFreshLevelTransitionBoundary()) {
                assertEquals(zone, GameServices.level().getCurrentZone());
                assertEquals(act, GameServices.level().getCurrentAct());
                assertEquals(post, GameServices.level().getCheckpointState().getStarPostActivationMark());
                return;
            }
        }
        fail(entered ? "Did not return from Gumball" : "Missed the checkpoint stars");
    }
}
