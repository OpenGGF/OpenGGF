package com.openggf;

import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.Sonic3kLevelEventManager;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.objects.Mhz1CutsceneKnucklesInstance;
import com.openggf.game.sonic3k.objects.Sonic3kStarPostBonusStarChild;
import com.openggf.level.objects.ObjectConstructionContext;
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
import static com.openggf.game.sonic3k.constants.Sonic3kZoneIds.ZONE_MHZ;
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

    @Test
    void mushroomHillReturnSkipsKnucklesIntroWhenTheObjectLoadsAgain() throws Exception {
        var settings = settings(0x1D60, 0x1A8, 320);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), ZONE_MHZ, 0, settings);
            returnFromGumball(session, ZONE_MHZ, 0, 2);
            // The first post is beyond the intro's placement window. Dispatch
            // its native object against the restored checkpoint as on a revisit.
            var level = GameServices.level();
            var spawn = level.getCurrentLevel().getObjects().stream()
                    .filter(o -> o.objectId() == Sonic3kObjectIds.MHZ1_CUTSCENE_KNUCKLES).findFirst().orElseThrow();
            var services = level.getObjectManager().getObjectServices();
            var intro = ObjectConstructionContext.construct(services,
                    () -> new Mhz1CutsceneKnucklesInstance(spawn));
            intro.setServices(services);
            intro.update(0, session.player());
            assertTrue(intro.isDestroyed());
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
        var postState = GameServices.level().getCheckpointState();
        int savedX = postState.getSavedX(), savedY = postState.getSavedY();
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
                var restored = GameServices.level().getCheckpointState();
                assertEquals(post, restored.getStarPostActivationMark());
                assertEquals(post, restored.getLastCheckpointIndex());
                assertEquals(savedX, restored.getSavedX());
                assertEquals(savedY, restored.getSavedY());
                assertEquals(savedX, session.player().getCentreX());
                assertTrue(GameServices.level().getObjectManager()
                        .activeObjectsOfType(Sonic3kStarPostBonusStarChild.class).isEmpty());
                return;
            }
        }
        fail(entered ? "Did not return from Gumball" : "Missed the checkpoint stars");
    }
}
