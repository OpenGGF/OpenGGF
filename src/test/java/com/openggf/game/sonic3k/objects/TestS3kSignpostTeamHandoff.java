package com.openggf.game.sonic3k.objects;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.physics.Direction;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.SidekickCpuController;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static com.openggf.game.sonic3k.constants.Sonic3kZoneIds.ZONE_LBZ;
import static com.openggf.game.sonic3k.constants.Sonic3kZoneIds.ZONE_MGZ;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@Isolated
@RequiresRom(SonicGame.SONIC_3K)
class TestS3kSignpostTeamHandoff {
    private static final Bk2FrameInput RIGHT = new Bk2FrameInput(0, AbstractPlayableSprite.INPUT_RIGHT, 0, false, "");

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void borrowedSonicLandsWhenJumpingAroundTheClockStop(boolean jumpBeforeStop) throws Exception {
        var donor = RomTestUtils.ensureSonic2RomAvailable();
        assumeTrue(donor != null, "Sonic 2 donor ROM required");
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "s2", donor.toPath(),
                0x2E90, 0xE60, "1111111", false, false, null, null, false, 60);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), ZONE_MGZ, 0, settings);
            var level = GameServices.level();
            var player = session.player();
            int jump = -1;
            boolean airborne = false, transforming = false;
            for (int frame = 0; frame < 2000 && level.getCurrentAct() == 0; frame++) {
                var objects = level.getObjectManager();
                if (jump < 0) {
                    player.setInvulnerableFrames(10);
                    for (var boss : objects.activeObjectsOfType(MgzMinibossInstance.class)) {
                        boss.onPlayerAttack(player, null);
                        // Tunnelbot waits before stopping the clock. Jump during the explosions
                        // to interrupt an in-progress transformation, or under the falling sign.
                        if (jumpBeforeStop && boss.isDefeated()) jump = frame + 20;
                    }
                    if (!jumpBeforeStop && S3kSignpostInstance.activeSignpost(objects) != null) jump = frame + 20;
                }
                boolean held = jump >= 0 && frame >= jump && frame < jump + 22;
                session.step(held ? new Bk2FrameInput(frame, AbstractPlayableSprite.INPUT_JUMP, 1, false, "") : null);
                airborne |= held && player.getAir();
                transforming |= player.isSuperSonic();
            }
            assertTrue(airborne);
            assertEquals(jumpBeforeStop, transforming);
            assertEquals(1, level.getCurrentAct(), "The results need Sonic to land before Act 2 can start");
        }
    }

    @ParameterizedTest
    @CsvSource({"'tails,tails',false", "'tails,knuckles,tails',true"})
    void movingTeamResumesFollowingAfterTheTally(String team, boolean heroes) throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", team, "off", null, 0x3EC1, 0x1EC);
        try (var session = new GameplayCaptureSession(settings)) {
            GameServices.configuration().setSessionOverride(SonicConfiguration.HEROES_MODE, heroes);
            if (heroes) session.enableLiveRewind();
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), ZONE_LBZ, 0, settings);
            assertEquals(heroes, SessionManager.getCurrentGameplayMode().getHeroesMode().enabled());
            var level = GameServices.level();
            var followers = GameServices.sprites().getSidekicks();
            assertEquals(team.split(",").length, followers.size());
            var player = session.player();

            // Start inside the arena and deliver attacks through the boss's normal hit gate.
            // Start moving late enough that the tail of the chain is still idle at the lock.
            int landed = -1;
            for (int frame = 0; frame < 1200 && level.getCurrentAct() == 0; frame++) {
                var objects = level.getObjectManager();
                if (landed < 0) {
                    player.setInvulnerableFrames(10);
                    for (var boss : objects.activeObjectsOfType(LbzMinibossInstance.class)) {
                        boss.onPlayerAttack(player, null);
                    }
                    var sign = S3kSignpostInstance.activeSignpost(objects);
                    if (sign != null && sign.isLanded()) landed = frame;
                }
                session.step(landed >= 0 && frame >= landed + 19 ? RIGHT : null);
            }
            assertTrue(landed >= 0);
            assertEquals(1, level.getCurrentAct());
            assertFalse(level.getObjectManager().activeObjectsOfType(S3kResultsScreenObjectInstance.class).isEmpty());
            assertTrue(player.getCentreX() > 0x3EC1 - 0x3A00, "Sonic moved before the reload");
            for (var follower : followers) {
                assertEquals(Sonic3kAnimationIds.VICTORY.id(), follower.getAnimationId(), follower.getCode());
                assertEquals(0, follower.getXSpeed());
            }

            for (int i = 0; i < 1500 && GameServices.gameState().isEndOfLevelActive(); i++) session.step(RIGHT);
            assertFalse(GameServices.gameState().isEndOfLevelActive());
            var start = followers.stream().mapToInt(AbstractPlayableSprite::getCentreX).toArray();
            for (int i = 0; i < 90; i++) session.step(RIGHT);
            if (heroes) {
                // The world reload starts a new history. Rewind the release
                // into the retained tally and replay the same movement.
                int target = level.getFrameCounter();
                var expected = followers.stream().map(AbstractPlayableSprite::getCentreX).toList();
                session.holdLiveRewind(true);
                for (int i = 0; i < 120 && !GameServices.gameState().isEndOfLevelActive(); i++) session.step(RIGHT);
                session.holdLiveRewind(false);
                assertTrue(GameServices.gameState().isEndOfLevelActive());
                for (int i = 0; i < 130 && level.getFrameCounter() < target; i++) session.step(RIGHT);
                assertEquals(target, level.getFrameCounter());
                assertEquals(expected, followers.stream().map(AbstractPlayableSprite::getCentreX).toList());
            }
            for (int i = 0; i < followers.size(); i++) {
                var follower = followers.get(i);
                var cpu = follower.getCpuController();
                assertSame(i == 0 ? player : followers.get(i - 1), cpu.getLeader());
                assertFalse(cpu.isController2SignedLocked(), follower.getCode());
                assertFalse(follower.isControlLocked());
                assertFalse(follower.isObjectControlled());
                assertEquals(SidekickCpuController.State.NORMAL, cpu.getState());
                assertEquals(Direction.RIGHT, follower.getDirection());
                assertTrue(follower.getCentreX() > start[i], follower.getCode());
            }
        }
    }
}
