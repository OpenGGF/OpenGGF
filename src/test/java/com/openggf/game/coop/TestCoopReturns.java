package com.openggf.game.coop;

import com.openggf.control.CoopInputFrame;
import com.openggf.game.CharacterKey;
import com.openggf.game.GameServices;
import com.openggf.game.GameplayLaunchTeam;
import com.openggf.game.sonic3k.objects.LbzMinibossInstance;
import com.openggf.game.sonic3k.objects.S3kResultsScreenObjectInstance;
import com.openggf.game.sonic3k.objects.S3kSignpostInstance;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@Isolated
class TestCoopReturns {
    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void remainingHumansLeaveTheLaunchBaseTallyOnTheirOwnBodies() throws Exception {
        // Same room and boss hit gate as TestS3kSignpostTeamHandoff.
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "tails,sonic", "off", null, 0x3EC1, 0x1EC);
        var team = new GameplayLaunchTeam(CharacterKey.SONIC, List.of(CharacterKey.TAILS, CharacterKey.SONIC));
        try (var session = new GameplayCaptureSession(settings)) {
            session.decorateModule(module -> CoopSession.campaign(module.getGameId(), team, CoopSession.CameraRule.PACE).decorate(module));
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(),
                    com.openggf.game.sonic3k.constants.Sonic3kZoneIds.ZONE_LBZ, 0, settings);
            var level = GameServices.level();
            var roster = CoopRoster.from(level.getWorldSession());
            var tails = roster.members().get(1);
            var sonic = roster.members().get(2);
            // The capture start override moves only P1, so assemble the rest in the room too.
            roster.placePartners(roster.leader(), level.getWorldSession());
            tails.setRingCount(11);
            sonic.setRingCount(5);
            roster.leave(new CoopEvent(roster.controls().tick(), CoopEvent.Kind.LEAVE, 0));
            int landed = -1;
            for (int frame = 0; frame < 1200 && level.getCurrentAct() == 0; frame++) {
                var objects = level.getObjectManager();
                if (landed < 0) {
                    tails.setInvulnerableFrames(10);
                    sonic.setInvulnerableFrames(10);
                    for (var boss : objects.activeObjectsOfType(LbzMinibossInstance.class)) {
                        boss.onPlayerAttack(tails, null);
                    }
                    var sign = S3kSignpostInstance.activeSignpost(objects);
                    if (sign != null && sign.isLanded()) landed = frame;
                }
                TestCoopSharedScreen.step(session, CoopInputFrame.NEUTRAL);
                if (frame == 1) {
                    assertSame(tails, roster.leader());
                    assertEquals(11, tails.getRingCount());
                    assertEquals(5, sonic.getRingCount());
                }
            }
            assertTrue(landed >= 0);
            assertEquals(1, level.getCurrentAct());
            assertFalse(level.getObjectManager().activeObjectsOfType(S3kResultsScreenObjectInstance.class).isEmpty());
            for (int i = 0; i < 1500 && GameServices.gameState().isEndOfLevelActive(); i++) {
                TestCoopSharedScreen.step(session, CoopInputFrame.NEUTRAL);
            }
            assertFalse(GameServices.gameState().isEndOfLevelActive());
            assertSame(tails, roster.leader());
            assertTrue(roster.members().getFirst().isHidden());
            int x = tails.getCentreX(), otherX = sonic.getCentreX();
            for (int i = 0; i < 60; i++) TestCoopSharedScreen.step(session, new CoopInputFrame(0, 8, 8, 0));
            assertTrue(tails.getCentreX() > x && sonic.getCentreX() > otherX);
            assertFalse(tails.isCpuControlled() || sonic.isCpuControlled());
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void cageStillReadsPartnerJumpAfterTheFirstRiderLeaves() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "tails", "off", null, null, null);
        var team = new GameplayLaunchTeam(CharacterKey.SONIC, List.of(CharacterKey.TAILS));
        try (var session = new GameplayCaptureSession(settings)) {
            session.decorateModule(module -> CoopSession.campaign(module.getGameId(), team, CoopSession.CameraRule.PACE).decorate(module));
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 3, 0, settings);
            var level = GameServices.level();
            var leader = session.player();
            var partner = CoopRoster.from(level.getWorldSession()).members().getLast();
            var spawn = new com.openggf.level.objects.ObjectSpawn(512, 512, 0x4e, 16, 0, false, 0);
            var cage = level.getObjectManager().createDynamicObject(
                    () -> new com.openggf.game.sonic3k.objects.CnzWireCageObjectInstance(spawn));
            leader.setCentreX((short) 512);
            leader.setCentreY((short) 512);
            leader.setAir(true);
            cage.update(1, leader);
            assertTrue(leader.isObjectControlled());
            leader.setMappingFrame(0);
            partner.setCentreX((short) 512);
            partner.setCentreY((short) 512);
            partner.setAir(true);
            cage.update(2, leader);
            assertNotEquals(0, leader.getMappingFrame());
            assertTrue(partner.isObjectControlled());
            leader.setJumpInputPressed(true, true);
            cage.update(3, leader);
            assertFalse(leader.isObjectControlled());
            partner.setJumpInputPressed(true, true);
            cage.update(4, leader);
            assertFalse(partner.isObjectControlled());
            assertTrue(partner.getAir());
            assertTrue(partner.getYSpeed() < 0);
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void besideRetractingSpikesUseTheStationaryLeadersFooting() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "tails", "off", null, null, null);
        var team = new GameplayLaunchTeam(CharacterKey.SONIC, List.of(CharacterKey.TAILS));
        try (var session = new GameplayCaptureSession(settings)) {
            session.decorateModule(module -> CoopSession.campaign(module.getGameId(), team, CoopSession.CameraRule.P1).decorate(module));
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 3, 0, settings);
            var roster = CoopRoster.from(GameServices.level().getWorldSession());
            var friend = roster.members().getLast();
            // Hold right into the Carnival Night step. The second player jumps on a
            // regular cadence and takes the slide while the first stays against the wall.
            int recalled = 0;
            int returned = 0;
            for (int tick = 1; tick <= 950; tick++) {
                int jump = tick > 92 && (tick - 93) % 93 < 34 ? 16 : 0;
                GameServices.level().skipPendingInitialTitleCardPresentation();
                TestCoopSharedScreen.step(session, new CoopInputFrame(tick > 2 ? 8 : 0, tick > 16 ? 8 | jump : 0, 0, 0));
                if (tick < 800) continue;
                if (roster.returning(friend) && recalled == 0) recalled = tick;
                if (recalled > 0 && !roster.returning(friend) && returned == 0) {
                    returned = tick;
                    assertEquals(session.player().getCentreX(), friend.getCentreX());
                    assertEquals(0, friend.getXSpeed());
                    assertFalse(friend.getAir());
                }
                assertFalse(friend.getDead() || friend.isHurt());
            }
            assertTrue(recalled > 0);
            assertEquals(CoopReturns.FLIGHT_TICKS, returned - recalled);
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void lateArrivalAlignsWithTheSurvivorsCeilingOnlyAfterTheNormalSearch() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "tails", "off", null, null, null);
        var team = new GameplayLaunchTeam(CharacterKey.SONIC, List.of(CharacterKey.TAILS));
        try (var session = new GameplayCaptureSession(settings)) {
            session.decorateModule(module -> CoopSession.campaign(module.getGameId(), team, CoopSession.CameraRule.PACE).decorate(module));
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            var level = GameServices.level();
            var roster = CoopRoster.from(level.getWorldSession());
            for (int i = 0; i < 30; i++) TestCoopSharedScreen.step(session, CoopInputFrame.NEUTRAL);
            var runner = roster.members().getFirst();
            var friend = roster.members().getLast();
            friend.setHidden(true);
            var away = new CoopReturns.Return(CoopReturns.Phase.CATCH_UP, 0, CoopReturns.SHARE_SPOT_TICK - 2,
                    10, 10, CoopBossProgress.OPEN, false);
            roster.returns().restore(new CoopReturns.State(List.of(CoopReturns.Return.PLAYING, away),
                    false, 0, null, List.of()));
            runner.currentGameState().setReverseGravityActive(true);
            runner.setGroundMode(com.openggf.game.GroundMode.CEILING);
            roster.afterObjects(level, GameServices.camera());
            assertTrue(friend.isHidden());
            runner.setObjectControlled(true);
            roster.afterObjects(level, GameServices.camera());
            assertTrue(friend.isHidden());
            runner.setObjectControlled(false);
            roster.afterObjects(level, GameServices.camera());
            assertFalse(friend.isHidden());
            assertEquals(runner.getCentreX(), friend.getCentreX());
            assertEquals(runner.getCentreY() - runner.getYRadius(), friend.getCentreY() - friend.getYRadius());
            assertEquals(runner.getGroundMode(), friend.getGroundMode());
            assertTrue(friend.getAir());
            assertEquals(0, friend.getXSpeed());
            assertEquals(0, friend.getYSpeed());
            assertTrue(friend.getInvulnerableFrames() > 0);
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {-1, 0, 1})
    @RequiresRom(SonicGame.SONIC_2)
    void strandedTeamRestartsOnceWithOnlyAnActualDeathCharged(int victim) throws Exception {
        boolean death = victim >= 0;
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "tails", "off", null, null, null);
        var team = new GameplayLaunchTeam(CharacterKey.SONIC, List.of(CharacterKey.TAILS));
        try (var session = new GameplayCaptureSession(settings)) {
            session.decorateModule(module -> CoopSession.campaign(module.getGameId(), team, CoopSession.CameraRule.PACE).decorate(module));
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            var roster = CoopRoster.from(GameServices.level().getWorldSession());
            for (int i = 0; i < 30; i++) TestCoopSharedScreen.step(session, CoopInputFrame.NEUTRAL);
            int lives = GameServices.gameState().getLives();
            // Model a lost trail after a warp. No supported point exists in this snapshot.
            var away = new CoopReturns.Return(CoopReturns.Phase.CATCH_UP, 0, 0, 10, 10, CoopBossProgress.OPEN, false);
            if (death) assertTrue(roster.members().get(victim).applyPitDeath());
            for (var actor : roster.members()) actor.setHidden(true);
            roster.returns().restore(new CoopReturns.State(List.of(
                    victim == 0 ? CoopReturns.Return.PLAYING : away, victim == 1 ? CoopReturns.Return.PLAYING : away),
                    false, 0, null, List.of()));
            for (int i = 1; i < CoopReturns.RECOVERY_TICKS; i++) {
                TestCoopSharedScreen.step(session, CoopInputFrame.NEUTRAL);
                assertNull(roster.recoveryEvent());
            }
            var registry = com.openggf.game.session.SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var before = registry.capture();
            TestCoopSharedScreen.step(session, CoopInputFrame.NEUTRAL);
            var event = roster.recoveryEvent();
            assertNotNull(event);
            assertEquals(death ? CoopEvent.Kind.TEAM_WIPE : CoopEvent.Kind.FREE_RESTART, event.kind());
            registry.restore(before);
            assertNull(roster.recoveryEvent());
            TestCoopSharedScreen.step(session, CoopInputFrame.NEUTRAL);
            assertEquals(event, roster.recoveryEvent());
            for (int i = 0; i < 260; i++) TestCoopSharedScreen.step(session, CoopInputFrame.NEUTRAL);
            assertNull(roster.recoveryEvent());
            assertEquals(lives - (death ? 1 : 0), GameServices.gameState().getLives());
            assertTrue(roster.members().stream().noneMatch(p -> p.isHidden() || p.getDead() || roster.returning(p)));
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void scriptedWingsStayInFormationWhenPilotLeaves() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "tails,knuckles", "off", null, null, null,
                "1111111", false, false, null, null, false, null, false, false, "NATIVE", "NORMAL");
        var team = new GameplayLaunchTeam(CharacterKey.SONIC, List.of(CharacterKey.TAILS, CharacterKey.KNUCKLES));
        try (var session = new GameplayCaptureSession(settings)) {
            session.decorateModule(module -> CoopSession.campaign(module.getGameId(), team, CoopSession.CameraRule.PACE).decorate(module));
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 12, 0, settings);
            var roster = CoopRoster.from(GameServices.level().getWorldSession());
            for (int i = 0; i < 180; i++) TestCoopSharedScreen.step(session, CoopInputFrame.NEUTRAL);
            assertTrue(roster.members().stream().allMatch(p -> p.isSuperSonic() && !p.isHidden()));
            var wing = roster.members().get(2);
            assertEquals(24, wing.getCentreY() - session.player().getCentreY());
            roster.leave(new CoopEvent(roster.controls().tick(), CoopEvent.Kind.LEAVE, 0));
            int y = session.player().getCentreY();
            for (int i = 0; i < 20; i++) TestCoopSharedScreen.step(session, new CoopInputFrame(1, 2, 1, 0));
            var next = roster.members().get(1);
            assertSame(next, roster.leader());
            assertTrue(next.getCentreY() > y);
            assertTrue(roster.members().getFirst().isHidden());
            assertEquals(-24, wing.getCentreY() - next.getCentreY());
            assertEquals(-32, wing.getCentreX() - next.getCentreX());
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void snowboardProxyStillMovesTheCameraWhileThePartnerIsReturning() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "tails", "off", null, null, null);
        var team = new GameplayLaunchTeam(CharacterKey.SONIC, List.of(CharacterKey.TAILS));
        try (var session = new GameplayCaptureSession(settings)) {
            session.decorateModule(module -> CoopSession.campaign(module.getGameId(), team, CoopSession.CameraRule.PACE).decorate(module));
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 5, 0, settings);
            var roster = CoopRoster.from(GameServices.level().getWorldSession());
            int tracked = 0;
            for (int pass = 0; pass < 260; pass++) {
                TestCoopSharedScreen.step(session, CoopInputFrame.NEUTRAL);
                var main = session.player();
                if (main.isHidden() && main.isObjectControlled() && roster.returning(roster.members().getLast())) {
                    assertFalse(roster.returning(main));
                    int screenX = main.getCentreX() - GameServices.camera().getX();
                    assertTrue(screenX >= 0 && screenX < GameServices.camera().getWidth());
                    tracked++;
                }
            }
            assertTrue(tracked > 40);
        }
    }
}
