package com.openggf.game.coop;

import com.openggf.control.CoopLocalInput;
import com.openggf.game.CharacterKey;
import com.openggf.game.GameServices;
import com.openggf.game.GameplayLaunchTeam;
import com.openggf.level.objects.ObjectPlayerParticipationPolicy;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

@Isolated
@RequiresRom(SonicGame.SONIC_2)
class TestCoopSharedScreen {
    @Test
    void fourPeopleMoveIndependentlyAndOnlyTheCollectorGetsTheRing() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "tails,sonic,tails", "off", null, null, null);
        var launch = new CoopLaunch(new GameplayLaunchTeam(CharacterKey.SONIC,
                List.of(CharacterKey.TAILS, CharacterKey.SONIC, CharacterKey.TAILS)), CoopLaunch.CameraRule.PACE);
        try (var session = new GameplayCaptureSession(settings)) {
            session.decorateModule(launch::decorate);
            session.enableLiveRewind();
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            var roster = CoopRoster.from(GameServices.level().getWorldSession());
            assertNotNull(roster);
            assertEquals(4, roster.members().size());
            for (var player : roster.members()) {
                assertNull(player.getCpuController());
                assertFalse(player.isCpuControlled());
                assertNotNull(player.getSpriteRenderer());
            }
            for (int i = 0; i < 30; i++) step(session, CoopInputFrame.NEUTRAL);
            var primary = session.player();
            var p2 = roster.members().get(1);
            var p3 = roster.members().get(2);
            var p4 = roster.members().get(3);
            int x = primary.getCentreX(), left = p3.getCentreX(), y = p4.getCentreY();
            for (int i = 0; i < 24; i++) step(session, new CoopInputFrame(0, 8, 4, 0x10));
            assertEquals(x, primary.getCentreX());
            assertTrue(p3.getCentreX() < left);
            assertTrue(p4.getCentreY() < y);
            // Jump through the elevated first arc. The other three seats are idle.
            for (int i = 0; i < 40; i++) step(session, new CoopInputFrame(0, 8, 0, 0));
            for (int i = 0; i < 40; i++) step(session, new CoopInputFrame(0, 0x18, 0, 0));
            assertTrue(p2.getCentreX() > primary.getCentreX());
            assertTrue(p2.getRingCount() > 0, "P2 must collect an actual stage ring");
            assertEquals(0, primary.getRingCount());
            assertEquals(0, p3.getRingCount());
            assertEquals(0, p4.getRingCount());
            assertSame(primary, GameServices.camera().getFocusedSprite());
            assertEquals(1, roster.camera().runner(), "the view has passed to P2");
            assertTrue(roster.returning(primary), "even P1 can fall behind");
            var contacts = ObjectPlayerQuery.from(GameServices.sprites(), primary);
            assertEquals(List.of(p2), contacts.playersFor(ObjectPlayerParticipationPolicy.NATIVE_P1_P2));
            assertEquals(List.of(primary, p2, p3, p4), roster.members());

            // Cross the release and play back from a non-keyframe. The rewind key
            // overrides these opposed seats, whose latest device values must not leak in.
            var resume = roster.controls();
            for (int i = 0; i < 59; i++) step(session, new CoopInputFrame(0, 8, 0, 0));
            var expected = positions(roster);
            assertFalse(roster.returning(primary));
            assertTrue(contacts.playersFor(ObjectPlayerParticipationPolicy.MAIN_ONLY_NATIVE).contains(primary));
            session.holdLiveRewind(true);
            for (int i = 0; i < 59; i++) step(session, new CoopInputFrame(4, 4, 8, 8));
            session.holdLiveRewind(false);
            assertEquals(resume, roster.controls());
            assertTrue(roster.returning(primary));
            step(session, new CoopInputFrame(0, 8, 0, 0));
            assertEquals(resume.held(), roster.controls().previous(), "Discard the buttons used during rewind");
            for (int i = 1; i < 59; i++) step(session, new CoopInputFrame(0, 8, 0, 0));
            assertEquals(expected, positions(roster));

            for (int i = 0; i < 205 && !p2.isHurt(); i++) step(session, new CoopInputFrame(0, 8, 0, 0));
            assertTrue(p2.isHurt(), "P2 ran into the fish above the bridge");
            assertEquals(0, p2.getRingCount(), "a full human must spill rings");
        }
    }

    private record Positions(short cameraX, short cameraY, CoopCamera.State focus, CoopReturns.State rescue,
                             List<List<Integer>> seats) { }

    private static Positions positions(CoopRoster roster) {
        var camera = GameServices.camera();
        return new Positions(camera.getX(), camera.getY(), roster.camera().capture(), roster.returns().capture(),
                roster.members().stream().map(p -> List.of((int) p.getCentreX(), (int) p.getCentreY(),
                        (int) p.getXSpeed(), (int) p.getYSpeed(), p.getRingCount())).toList());
    }

    @Test
    void primaryDeathLeavesTheSurvivorPlayingAndOnlyAWipeChargesALife() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "sonic", "off", null, null, null);
        var team = new GameplayLaunchTeam(CharacterKey.SONIC, List.of(CharacterKey.SONIC));
        try (var session = new GameplayCaptureSession(settings)) {
            session.decorateModule(new CoopLaunch(team, CoopLaunch.CameraRule.GROUP)::decorate);
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            var roster = CoopRoster.from(GameServices.level().getWorldSession());
            var one = session.player();
            var two = roster.members().get(1);
            for (int i = 0; i < 25; i++) step(session, CoopInputFrame.NEUTRAL);
            int lives = GameServices.gameState().getLives();
            one.setRingCount(3);
            two.setRingCount(4);
            assertTrue(one.applyCrushDeath());
            assertFalse(GameServices.camera().getFrozen());
            int x = two.getCentreX();
            for (int i = 0; i < 36; i++) step(session, new CoopInputFrame(0, 8, 0, 0));
            assertTrue(two.getCentreX() > x);
            assertTrue(roster.returning(one));
            assertEquals(1, roster.camera().runner());
            assertFalse(roster.wipe());
            for (int i = 0; i < 160 && roster.returning(one); i++) step(session, CoopInputFrame.NEUTRAL);
            assertFalse(one.getDead());
            assertFalse(one.isHidden());
            assertEquals(0, one.getRingCount());
            assertEquals(4, two.getRingCount());
            assertEquals(lives, GameServices.gameState().getLives());
            assertTrue(one.applyPitDeath());
            assertTrue(two.applyCrushDeath());
            step(session, CoopInputFrame.NEUTRAL);
            assertTrue(roster.wipe());
            for (int i = 0; i < 220; i++) step(session, CoopInputFrame.NEUTRAL);
            assertEquals(lives - 1, GameServices.gameState().getLives());
            assertFalse(roster.wipe());
            assertTrue(roster.members().stream().noneMatch(p -> p.getDead() || p.isHidden()));
        }
    }

    @Test
    void optInSpareRedirectsOneFieldRingPerFriendUntilAnotherCheckpoint() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "sonic,sonic,sonic", "off", null, null, null);
        var sonic = CharacterKey.SONIC;
        var team = new GameplayLaunchTeam(sonic, List.of(sonic, sonic, sonic));
        try (var session = new GameplayCaptureSession(settings)) {
            session.decorateModule(new CoopLaunch(team, CoopLaunch.CameraRule.P1, true)::decorate);
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            for (int i = 0; i < 10; i++) step(session, CoopInputFrame.NEUTRAL);
            var level = GameServices.level();
            var roster = CoopRoster.from(level.getWorldSession());
            var rings = level.getCurrentLevel().getRings();
            for (int i = 0; i < 4; i++) {
                assertTrue(level.getRingManager().collectPlacedRing(rings.get(i), session.player(), i));
            }
            assertEquals(List.of(1, 1, 1, 1), roster.members().stream().map(p -> p.getRingCount()).toList());
            assertEquals(4, level.getLevelGamestate().getRings());
            roster.members().get(1).setRingCount(0);
            assertTrue(level.getRingManager().collectPlacedRing(rings.get(4), session.player(), 4));
            assertEquals(0, roster.members().get(1).getRingCount());
            assertEquals(2, session.player().getRingCount());
            level.getCheckpointState().restoreStarPostActivationMark(1);
            assertTrue(level.getRingManager().collectPlacedRing(rings.get(5), session.player(), 5));
            assertEquals(1, roster.members().get(1).getRingCount());
            assertEquals(2, session.player().getRingCount());

            int lives = GameServices.gameState().getLives();
            session.player().setRingCount(96);
            assertEquals(99, level.getLevelGamestate().getRings());
            var friend = roster.members().get(2);
            friend.addRings(1);
            assertEquals(2, friend.getRingCount());
            assertEquals(100, level.getLevelGamestate().getRings());
            assertEquals(lives + 1, GameServices.gameState().getLives());
            friend.currentLevelState().resetRingsForLoss();
            assertEquals(96, session.player().getRingCount());
            assertEquals(98, level.getLevelGamestate().getRings());
            session.player().addRings(2);
            assertEquals(lives + 1, GameServices.gameState().getLives());

            // An in-level title card installs a fresh clock without respawning anyone.
            level.resetLevelGamestate(GameServices.module().createLevelState());
            session.player().addRings(1);
            assertEquals(List.of(1, 0, 0, 0), roster.members().stream().map(p -> p.getRingCount()).toList());
        }
    }

    @Test void bossWipeAfterDepartureRestartsAtThePostWithTheSameCharacter() throws Exception {
        for (boolean rewind : List.of(false, true)) {
            var settings = new GameplayCaptureSession.Settings(320, "sonic", "tails", "off", null, null, null);
            var team = new GameplayLaunchTeam(CharacterKey.SONIC, List.of(CharacterKey.TAILS));
            try (var session = new GameplayCaptureSession(settings)) {
                session.decorateModule(new CoopLaunch(team, CoopLaunch.CameraRule.P1)::decorate);
                session.enableLiveRewind();
                session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
                var level = GameServices.level();
                var roster = CoopRoster.from(level.getWorldSession());
                var sonic = roster.members().getFirst();
                var tails = roster.members().getLast();
                for (int i = 0; i < 60; i++) step(session, new CoopInputFrame(8, 8, 0, 0));
                int x = tails.getCentreX();
                var post = assertInstanceOf(com.openggf.game.CheckpointState.class, level.getCheckpointState());
                post.saveCheckpoint(1, x, tails.getCentreY(), false);
                sonic.setRingCount(9);
                tails.setRingCount(4);
                int lives = GameServices.gameState().getLives();
                GameServices.gameState().setCurrentBossId(1);
                var registry = com.openggf.game.session.SessionManager.getCurrentGameplayMode().getRewindRegistry();
                var before = registry.capture();
                if (rewind) {
                    roster.leave(new CoopEvent(roster.controls().tick(), CoopEvent.Kind.LEAVE, 0));
                    step(session, CoopInputFrame.NEUTRAL);
                    tails.applyCrushDeath();
                    for (int i = 0; i < 4; i++) step(session, CoopInputFrame.NEUTRAL);
                    assertSame(tails, roster.leader());
                    registry.restore(before);
                    assertSame(sonic, roster.leader());
                    assertFalse(roster.vacant(0));
                    assertEquals(9, sonic.getRingCount());
                }
                roster.leave(new CoopEvent(roster.controls().tick(), CoopEvent.Kind.LEAVE, 0));
                step(session, new CoopInputFrame(4, 8, 0, 0));
                assertSame(sonic, roster.leader(), "A boss lock delays the role change");
                assertTrue(sonic.isHidden());
                assertFalse(tails.isHidden());
                assertEquals(4, tails.getRingCount());
                assertTrue(tails.applyCrushDeath());
                var earlier = level.getLevelGamestate();
                for (int i = 0; i < 300 && level.getLevelGamestate() == earlier; i++) {
                    step(session, CoopInputFrame.NEUTRAL);
                }
                assertNotSame(earlier, level.getLevelGamestate());
                assertEquals(lives - 1, GameServices.gameState().getLives());
                var survivor = roster.members().get(1);
                assertSame(survivor, GameServices.sprites().getMainPlayable());
                assertEquals(CharacterKey.TAILS, survivor.characterKey());
                assertEquals(x, survivor.getCentreX());
                assertTrue(roster.members().getFirst().isHidden());
                assertFalse(survivor.getDead() || survivor.isHidden() || survivor.isCpuControlled());
                assertEquals(0, survivor.getRingCount());
                survivor.addRings(7);
                assertEquals(7, survivor.getRingCount());
                assertEquals(7, level.getLevelGamestate().getRings());
                for (int i = 0; i < 300 && survivor.getCentreX() == x; i++) step(session, new CoopInputFrame(4, 8, 0, 0));
                assertTrue(survivor.getCentreX() > x);
            }
        }
    }

    @Test void replayAcrossTwoDeparturesKeepsEachControllerWithItsOwnBody() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "tails,sonic", "off", null, null, null);
        var team = new GameplayLaunchTeam(CharacterKey.SONIC, List.of(CharacterKey.TAILS, CharacterKey.SONIC));
        try (var session = new GameplayCaptureSession(settings)) {
            session.decorateModule(new CoopLaunch(team, CoopLaunch.CameraRule.P1)::decorate);
            session.enableLiveRewind();
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            var roster = CoopRoster.from(GameServices.level().getWorldSession());
            for (int i = 0; i < 47; i++) step(session, CoopInputFrame.NEUTRAL);
            var third = roster.members().get(2);
            var right = new CoopInputFrame(4, 4, 8, 0);
            for (int i = 0; i < 2; i++) {
                roster.leave(new CoopEvent(roster.controls().tick(), CoopEvent.Kind.LEAVE, i));
                step(session, right);
                assertSame(roster.members().get(i + 1), roster.leader());
            }
            int x = third.getCentreX();
            var target = roster.controls();
            for (int i = 0; i < 25; i++) step(session, right);
            assertTrue(third.getCentreX() > x);
            session.holdLiveRewind(true);
            for (int i = 0; i < 25; i++) step(session, CoopInputFrame.NEUTRAL);
            session.holdLiveRewind(false);
            assertEquals(target, roster.controls());
            assertSame(third, GameServices.sprites().getMainPlayable());
            assertEquals(2, roster.camera().runner());
            assertEquals(x, third.getCentreX());
            assertTrue(roster.members().get(0).isHidden() && roster.members().get(1).isHidden());
            assertEquals(8, CoopInputFrame.encode(roster.input(2)));
            for (int i = 0; i < 25; i++) step(session, right);
            assertTrue(third.getCentreX() > x);
        }
    }

    @Test void rewindAcrossTheLeaveBoundaryKeepsTheRetiredBodyOutOfPlay() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "tails", "off", null, null, null);
        var team = new GameplayLaunchTeam(CharacterKey.SONIC, List.of(CharacterKey.TAILS));
        try (var session = new GameplayCaptureSession(settings)) {
            session.decorateModule(new CoopLaunch(team, CoopLaunch.CameraRule.PACE)::decorate);
            session.enableLiveRewind();
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            var roster = CoopRoster.from(GameServices.level().getWorldSession());
            var input = session.loop().getInputHandler();
            for (int i = 0; i < 47; i++) step(session, new CoopInputFrame(0, 8, 0, 0));
            var partner = roster.members().get(1);
            assertFalse(partner.isHidden());
            var menu = new CoopPause(roster, () -> CoopLocalInput.pass(input));
            menu.apply(new CoopEvent(CoopLocalInput.pass(input), CoopEvent.Kind.LEAVE, 1, 1));
            step(session, CoopInputFrame.NEUTRAL);
            var target = roster.controls();
            int x = partner.getCentreX(), y = partner.getCentreY();
            for (int i = 0; i < 25; i++) step(session, CoopInputFrame.NEUTRAL);
            session.holdLiveRewind(true);
            for (int i = 0; i < 25; i++) step(session, CoopInputFrame.NEUTRAL);
            session.holdLiveRewind(false);
            assertEquals(target, roster.controls());
            assertTrue(roster.vacant(1));
            assertTrue(partner.isHidden());
            for (int i = 0; i < 10; i++) step(session, new CoopInputFrame(0, 8, 0, 0));
            assertEquals(x, partner.getCentreX());
            assertEquals(y, partner.getCentreY());
            assertTrue(partner.isHidden());
        }
    }

    @Test void startAcceptsTheContinueAfterTheLastLifeAndResumesWithBothSeats() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "tails", "off", null, null, null);
        var team = new GameplayLaunchTeam(CharacterKey.SONIC, List.of(CharacterKey.TAILS));
        try (var session = new GameplayCaptureSession(settings)) {
            session.decorateModule(new CoopLaunch(team, CoopLaunch.CameraRule.PACE)::decorate);
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            var loop = session.loop();
            var devices = new java.util.ArrayList<com.openggf.control.GamepadStateSource.DeviceState>();
            var input = new com.openggf.control.InputHandler(com.openggf.InputBindingFactory.standaloneSupplier(),
                    () -> List.copyOf(devices));
            loop.setInputHandler(input);
            CoopLocalInput.assign(input, List.of(2, 4));
            var roster = CoopRoster.from(GameServices.level().getWorldSession());
            java.util.function.BiConsumer<Integer, Integer> frame = (first, second) -> {
                devices.clear();
                devices.add(pad(2, first));
                if (second != null) devices.add(pad(4, second));
                loop.step();
            };
            for (int i = 0; i < 40; i++) frame.accept(-1, -1);
            var state = GameServices.gameState();
            for (int i = state.getLives(); i > 1; i--) state.loseLife();
            assertEquals(1, state.getLives());
            if (state.getContinues() == 0) state.addContinue();
            int credits = state.getContinues();
            assertTrue(session.player().applyPitDeath());
            assertTrue(roster.members().get(1).applyCrushDeath());
            var countdown = com.openggf.game.GameMode.CONTINUE_SCREEN;
            for (int i = 0; i < 1300 && loop.getCurrentGameMode() != countdown; i++) frame.accept(-1, -1);
            assertEquals(countdown, loop.getCurrentGameMode());
            for (int i = 0; i < 100; i++) frame.accept(-1, -1);
            frame.accept(-1, null);
            assertTrue(loop.isUserPaused());
            assertEquals(1, CoopLocalInput.pause(input).missing());
            frame.accept(-1, -1);
            for (int i = 0; i < 4; i++) frame.accept(GLFW_GAMEPAD_BUTTON_START, -1);
            assertFalse(loop.isUserPaused());
            for (int i = 0; i < 300; i++) frame.accept(-1, -1);
            assertEquals(credits, state.getContinues(), "Resuming cannot spend a Continue");
            assertEquals(countdown, loop.getCurrentGameMode());
            frame.accept(GLFW_GAMEPAD_BUTTON_START, -1);
            assertFalse(loop.isUserPaused());
            for (int i = 0; i < 650 && loop.getCurrentGameMode() == countdown; i++) frame.accept(-1, -1);
            assertEquals(credits - 1, state.getContinues());
            assertEquals(3, state.getLives());
            for (int i = 0; i < 300; i++) frame.accept(-1, -1);
            assertEquals(com.openggf.game.GameMode.LEVEL, loop.getCurrentGameMode());
            assertSame(roster, CoopRoster.from(GameServices.level().getWorldSession()));
            assertEquals(2, roster.activeCount());
            int x = roster.members().get(1).getCentreX();
            for (int i = 0; i < 24; i++) frame.accept(-1, GLFW_GAMEPAD_BUTTON_DPAD_RIGHT);
            assertTrue(roster.members().get(1).getCentreX() > x);
        }
    }

    static void step(GameplayCaptureSession session, CoopInputFrame frame) {
        CoopLocalInput.withFrame(session.loop().getInputHandler(), frame, session.loop()::step);
    }
    @Test void missingFourthSeatHoldsEvenTheLastFadePassAndLeavesDrawingAvailable() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "tails,sonic,tails", "off", null, null, null);
        var launch = new CoopLaunch(new GameplayLaunchTeam(CharacterKey.SONIC,
                List.of(CharacterKey.TAILS, CharacterKey.SONIC, CharacterKey.TAILS)), CoopLaunch.CameraRule.PACE);
        try (var session = new GameplayCaptureSession(settings)) {
            session.decorateModule(launch::decorate);
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            var loop = session.loop();
            var input = loop.getInputHandler();
            GameServices.level().skipPendingInitialTitleCardPresentation();
            step(session, new CoopInputFrame(8, 4, 16, 32));
            assertEquals(new CoopInputFrame(8, 4, 16, 32), CoopLocalInput.read(input));
            var fade = GameServices.fade();
            boolean[] finished = {false};
            fade.startFadeToBlack(() -> finished[0] = true, 0, 3);
            fade.update();
            fade.update();
            var clock = com.openggf.game.session.EngineTiming.vIntRunCounter();
            for (var mode : List.of(com.openggf.game.GameMode.LEVEL, com.openggf.game.GameMode.TITLE_CARD,
                    com.openggf.game.GameMode.CONTINUE_SCREEN, com.openggf.game.GameMode.CREDITS_TEXT)) {
                loop.setGameMode(mode);
                long pass = CoopLocalInput.pass(input), count = clock.value(), seed = GameServices.rng().getSeed();
                int frame = GameServices.level().getFrameCounter(), step = fade.getFrameCount();
                for (int i = 0; i < 4; i++) {
                    CoopLocalInput.withSeats(input, seat -> seat == 3 ? java.util.OptionalInt.empty()
                            : java.util.OptionalInt.of(8), loop::step);
                }
                assertEquals(mode, loop.getCurrentGameMode());
                assertEquals(pass, CoopLocalInput.pass(input));
                assertEquals(count, clock.value());
                assertEquals(seed, GameServices.rng().getSeed());
                assertEquals(frame, GameServices.level().getFrameCounter());
                assertEquals(step, fade.getFrameCount());
                assertFalse(finished[0]);
                if (mode == com.openggf.game.GameMode.LEVEL) assertEquals(320, session.render().width());
            }
            loop.setGameMode(com.openggf.game.GameMode.LEVEL);
            CoopLocalInput.withSeats(input, seat -> java.util.OptionalInt.of(1 << seat), loop::step);
            assertEquals(new CoopInputFrame(1, 2, 4, 8), CoopLocalInput.read(input));
            assertEquals(2, CoopLocalInput.pass(input));
            assertTrue(finished[0]);
        }
    }

    @Test
    void controllerPauseUnplugAndLeaveFreezeTheWorldUntilResume() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "tails", "off", null, null, null);
        var launch = new CoopLaunch(new GameplayLaunchTeam(CharacterKey.SONIC,
                List.of(CharacterKey.TAILS)), CoopLaunch.CameraRule.PACE);
        try (var session = new GameplayCaptureSession(settings)) {
            session.decorateModule(launch::decorate);
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            var loop = session.loop();
            var devices = new java.util.ArrayList<com.openggf.control.GamepadStateSource.DeviceState>();
            var input = new com.openggf.control.InputHandler(com.openggf.InputBindingFactory.standaloneSupplier(),
                    () -> List.copyOf(devices));
            loop.setInputHandler(input);
            CoopLocalInput.assign(input, List.of(2, 4));
            var roster = CoopRoster.from(GameServices.level().getWorldSession());
            java.util.function.BiConsumer<Integer, Integer> frame = (first, second) -> {
                devices.clear();
                devices.add(pad(2, first));
                if (second != null) devices.add(pad(4, second));
                GameServices.level().skipPendingInitialTitleCardPresentation();
                loop.step();
            };
            frame.accept(-1, -1);
            loop.setGameMode(com.openggf.game.GameMode.TITLE_CARD);
            frame.accept(-1, null);
            assertEquals(1, CoopLocalInput.pause(input).missing());
            assertTrue(loop.isUserPaused());
            frame.accept(-1, -1);
            frame.accept(-1, GLFW_GAMEPAD_BUTTON_START);
            assertFalse(loop.isUserPaused());
            loop.setGameMode(com.openggf.game.GameMode.LEVEL);
            for (int i = 0; i < 40; i++) frame.accept(-1, -1);
            assertEquals(41, CoopLocalInput.pass(input), "Pause, reconnect and resume consume no pass");
            frame.accept(-1, GLFW_GAMEPAD_BUTTON_START);
            frame.accept(GLFW_GAMEPAD_BUTTON_A, -1);
            assertFalse(loop.isUserPaused());
            frame.accept(GLFW_GAMEPAD_BUTTON_A, GLFW_GAMEPAD_BUTTON_A);
            assertEquals(0, CoopLocalInput.read(input).p1(), "Held Resume cannot jump");
            assertEquals(0x10, CoopLocalInput.read(input).p2(), "Another pad can jump");
            frame.accept(-1, -1);
            frame.accept(GLFW_GAMEPAD_BUTTON_A, -1);
            assertEquals(0x10, CoopLocalInput.read(input).p1(), "Release re-arms the button");
            long tick = roster.controls().tick();
            assertTrue(tick > 0);
            frame.accept(-1, GLFW_GAMEPAD_BUTTON_START);
            assertTrue(loop.isUserPaused());
            frame.accept(GLFW_GAMEPAD_BUTTON_START, -1);
            assertFalse(loop.isUserPaused());
            frame.accept(-1, null);
            assertEquals(1, CoopLocalInput.pause(input).missing());
            assertTrue(loop.isUserPaused());
            frame.accept(-1, -1);
            frame.accept(-1, GLFW_GAMEPAD_BUTTON_START);
            assertFalse(loop.isUserPaused());
            assertEquals(tick, roster.controls().tick());
            frame.accept(-1, -1);
            frame.accept(-1, GLFW_GAMEPAD_BUTTON_START);
            frame.accept(-1, GLFW_GAMEPAD_BUTTON_DPAD_DOWN);
            frame.accept(-1, GLFW_GAMEPAD_BUTTON_A);
            frame.accept(-1, -1);
            frame.accept(-1, GLFW_GAMEPAD_BUTTON_A);
            for (int i = 0; i < 60; i++) frame.accept(GLFW_GAMEPAD_BUTTON_DPAD_RIGHT, GLFW_GAMEPAD_BUTTON_DPAD_LEFT);
            assertTrue(roster.controls().tick() > tick + 50);
            assertEquals(1, roster.activeCount());
            assertTrue(roster.members().get(1).isHidden());
            assertEquals(List.of(roster.members().getFirst()),
                    ObjectPlayerQuery.from(GameServices.sprites(), session.player())
                            .playersFor(ObjectPlayerParticipationPolicy.NATIVE_P1_P2));
        }
    }

    @Test
    void rewindingADropCannotGiveOnePadTwoPlayers() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "tails", "off", null, null, null);
        var team = new GameplayLaunchTeam(CharacterKey.SONIC, List.of(CharacterKey.TAILS));
        try (var session = new GameplayCaptureSession(settings)) {
            session.decorateModule(new CoopLaunch(team, CoopLaunch.CameraRule.PACE)::decorate);
            session.enableLiveRewind();
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            var loop = session.loop();
            var devices = new java.util.ArrayList<com.openggf.control.GamepadStateSource.DeviceState>();
            var input = new com.openggf.control.InputHandler(com.openggf.InputBindingFactory.standaloneSupplier(),
                    () -> List.copyOf(devices));
            loop.setInputHandler(input);
            CoopLocalInput.assign(input, List.of(2, 4));
            var roster = CoopRoster.from(GameServices.level().getWorldSession());
            java.util.function.BiConsumer<Integer, Integer> frame = (first, second) -> {
                devices.clear();
                if (first != null) devices.add(pad(2, first));
                devices.add(pad(4, second));
                loop.step();
            };
            for (int i = 0; i < 40; i++) frame.accept(-1, -1);
            frame.accept(-1, GLFW_GAMEPAD_BUTTON_START);
            frame.accept(-1, GLFW_GAMEPAD_BUTTON_DPAD_DOWN);
            frame.accept(-1, GLFW_GAMEPAD_BUTTON_A);
            frame.accept(-1, -1);
            frame.accept(-1, GLFW_GAMEPAD_BUTTON_A);
            assertEquals(1, roster.activeCount());
            for (int i = 0; i < 12; i++) frame.accept(-1, -1);
            frame.accept(null, -1);
            assertEquals(0, CoopLocalInput.pause(input).missing());
            frame.accept(null, GLFW_GAMEPAD_BUTTON_A);
            frame.accept(null, -1);
            frame.accept(null, GLFW_GAMEPAD_BUTTON_START);
            assertFalse(loop.isUserPaused());
            for (int i = 0; i < 5; i++) frame.accept(null, -1);
            session.holdLiveRewind(true);
            for (int i = 0; i < 23; i++) frame.accept(null, -1);
            session.holdLiveRewind(false);
            frame.accept(null, GLFW_GAMEPAD_BUTTON_DPAD_RIGHT);
            assertEquals(2, roster.activeCount());
            assertEquals(1, CoopLocalInput.pause(input).missing(), () -> CoopLocalInput.read(input).toString());
            assertTrue(loop.isUserPaused());
            frame.accept(-1, -1);
            frame.accept(GLFW_GAMEPAD_BUTTON_A, -1);
            frame.accept(-1, -1);
            frame.accept(GLFW_GAMEPAD_BUTTON_START, -1);
            frame.accept(-1, GLFW_GAMEPAD_BUTTON_DPAD_RIGHT);
            assertFalse(loop.isUserPaused());
            assertEquals(new CoopInputFrame(8, 0, 0, 0), CoopLocalInput.read(input));
        }
    }

    private static com.openggf.control.GamepadStateSource.DeviceState pad(int id, int button) {
        var keys = new boolean[15];
        if (button >= 0) keys[button] = true;
        return com.openggf.control.GamepadStateSource.DeviceState.connected(id, "Xbox", keys, 0, 0);
    }
}
