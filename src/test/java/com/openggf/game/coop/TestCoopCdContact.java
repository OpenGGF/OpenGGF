package com.openggf.game.coop;

import com.openggf.control.CoopInputFrame;
import com.openggf.game.CharacterKey;
import com.openggf.game.GameServices;
import com.openggf.game.GameplayLaunchTeam;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.game.soniccd.objects.common.CdMonitor;
import com.openggf.game.soniccd.objects.common.CdMonitorItem;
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

    private static final GameplayCaptureSession.Settings SETTINGS =
            new GameplayCaptureSession.Settings(320, "sonic", "sonic", "off", null, null, null);

    private static CoopRoster boot(GameplayCaptureSession game) throws Exception {
        var team = new GameplayLaunchTeam(CharacterKey.SONIC, List.of(CharacterKey.SONIC));
        game.decorateModule(module -> CoopSession.campaign(module.getGameId(), team, CoopSession.CameraRule.PACE).decorate(module));
        game.boot(DISC.borrow(), new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(CdStagePayload.R11A),
                SonicCdZoneRegistry.actIndex(CdStagePayload.R11A), SETTINGS);
        return CoopRoster.from(GameServices.level().getWorldSession());
    }

    @Test
    void titleHoldsBothPlayersAndTheBoosterLaunchesEachOnContact() throws Exception {
        try (var game = new GameplayCaptureSession(SETTINGS)) {
            var players = boot(game).members();
            var first = players.getFirst();
            var second = players.getLast();
            var run = new CoopInputFrame(8, 8, 0, 0);
            TestCoopSharedScreen.step(game, run);
            assertTrue(first.isControlLocked());
            int start = second.getCentreX();
            for (int n = 0; n < 200 && first.isControlLocked(); n++) {
                assertTrue(second.isControlLocked());
                assertEquals(start, second.getCentreX());
                TestCoopSharedScreen.step(game, run);
            }
            assertFalse(second.isControlLocked());
            int p1 = -1, p2 = -1;
            for (int n = 0; n < 450 && (p1 < 0 || p2 < 0); n++) {
                TestCoopSharedScreen.step(game, run);
                if (p1 < 0 && first.getYSpeed() == -0xC00) p1 = n;
                if (p2 < 0 && second.getYSpeed() == -0xC00) p2 = n;
            }
            assertTrue(p1 >= 0 && p2 >= 0, "both players should launch up the ramp");
            assertNotEquals(p1, p2, "a shared trigger would launch both on the same tick");
        }
    }

    @Test
    void delayedMonitorKeepsTheBreakerThroughDestructiveRestore() throws Exception {
        try (var game = new GameplayCaptureSession(SETTINGS)) {
            var roster = boot(game);
            for (int i = 0; i < 160; i++) TestCoopSharedScreen.step(game, CoopInputFrame.NEUTRAL);
            var first = game.player();
            var second = roster.members().get(1);
            var spawn = new ObjectSpawn(first.getCentreX() + 64, first.getCentreY() - 20,
                    0x19, CdMonitor.TEN_RING_SUBTYPE, 0, false, 0);
            var objects = GameServices.level().getObjectManager();
            var box = objects.createDynamicObject(() -> new CdMonitor(spawn));
            second.setAir(true);
            second.setRolling(true);
            second.setJumping(true);
            second.setCentreX((short) spawn.x());
            second.setCentreY((short) (spawn.y() - 64));
            second.setYSpeed((short) 0x200);
            for (int i = 0; i < 22; i++) TestCoopSharedScreen.step(game, CoopInputFrame.NEUTRAL);
            assertTrue(objects.getActiveObjects().stream().anyMatch(CdMonitorItem.class::isInstance));
            box.setDestroyed(true);
            TestCoopSharedScreen.step(game, CoopInputFrame.NEUTRAL);

            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            objects.setRewindInPlaceRestoreEnabledForTest(false);
            var snapshot = rewind.capture();
            for (int pass = 0; pass < 2; pass++) {
                if (pass == 1) rewind.restore(snapshot);
                assertEquals(0, second.getRingCount());
                for (int i = 0; i < 65; i++) TestCoopSharedScreen.step(game, CoopInputFrame.NEUTRAL);
                assertEquals(0, first.getRingCount());
                assertEquals(10, second.getRingCount());
            }
        }
    }

    @Test
    void onlyThePartnerWhoLandsOnSpikesGetsHurtAndSpillsRings() throws Exception {
        try (var game = new GameplayCaptureSession(SETTINGS)) {
            var roster = boot(game);
            for (int i = 0; i < 160; i++) TestCoopSharedScreen.step(game, CoopInputFrame.NEUTRAL);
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
