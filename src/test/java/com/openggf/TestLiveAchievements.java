package com.openggf;

import com.openggf.control.InputHandler;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.playback.Bk2Movie;
import com.openggf.game.GameId;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.achievements.Achievement;
import com.openggf.game.achievements.LocalAchievements;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic1.Sonic1GameModule;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.level.Level;
import com.openggf.sprites.playable.Sonic;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static com.openggf.game.achievements.Achievement.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

@Isolated
class TestLiveAchievements {
    @TempDir Path root;

    @AfterEach void reset() { SessionManager.clear(); }

    @ParameterizedTest
    @EnumSource(value = GameId.class, mode = EnumSource.Mode.EXCLUDE, names = "STANDALONE")
    void earnsFromTheLeadPlayerAndRestoresOnlyThisGamesAwards(GameId id) throws Exception {
        TestEnvironment.configureGameModuleFixture(switch (id) {
            case S1 -> new Sonic1GameModule();
            case S2 -> new Sonic2GameModule();
            case S3K -> new Sonic3kGameModule();
            case SCD -> new SonicCdGameModule();
            default -> throw new AssertionError(id);
        });
        var session = SessionManager.getCurrentGameplayMode();
        session.getWorldSession().setCurrentLevel(mock(Level.class));
        session.getLevelManager().resetLevelGamestate(session.getWorldSession().getGameModule().createLevelState());
        var player = new Sonic("sonic", (short) 128, (short) 48);
        session.getSpriteManager().addSprite(player);
        var state = session.getGameStateManager();
        try (var book = new LocalAchievements(root)) {
            player.setRingCount(99);
            assertEquals(99, player.getRingCount());
            book.playedFrame(session, false);
            assertEquals(0, book.count(id));
            player.setRingCount(100);
            book.playedFrame(session, false);
            assertEquals(HUNDRED, book.noticeFor(session.getWorldSession().getCurrentLevel()));
            assertNull(book.noticeFor(mock(Level.class)), "a banner belongs to the level where it was earned");
            player.setRingCount(50);
            player.giveShield();
            player.giveSpeedShoes();
            if (id == GameId.S3K) state.setEndOfLevelActive(true);
            else state.setActCompletionSignalActive(true);
            book.playedFrame(session, false);
            assertEquals(5, book.count(id));
        }
        try (var second = new LocalAchievements(root)) {
            assertFalse(second.unsaved());
            for (var goal : Achievement.values()) assertTrue(second.earned(id, goal));
            for (var game : GameId.values()) if (game != id) assertEquals(0, second.count(game));
            second.playedFrame(session, false);
            assertNull(second.noticeFor(session.getWorldSession().getCurrentLevel()), "previously earned rewards do not play again");
        }
        assertEquals(1, root.toFile().list().length);
    }

    @Test void debugAndHostedVisitsAreExcludedAndTheFinishChecksRingsOnce() {
        TestEnvironment.configureGameModuleFixture(new Sonic2GameModule());
        var session = SessionManager.getCurrentGameplayMode();
        session.getLevelManager().resetLevelGamestate(session.getWorldSession().getGameModule().createLevelState());
        var player = new Sonic("sonic", (short) 128, (short) 48);
        session.getSpriteManager().addSprite(player);
        var world = session.getWorldSession();
        world.setCurrentLevel(mock(Level.class));
        try (var book = new LocalAchievements(root)) {
            player.setRingCount(120);
            session.beginGameplayRun(GameplayRunPolicy.isolatedAct(), 0, 0);
            book.playedFrame(session, false);
            session.endGameplayRun();
            assertEquals(0, book.count(GameId.S2));
            player.setDebugMode(true);
            book.playedFrame(session, false);
            player.setDebugMode(false);
            book.playedFrame(session, false);
            assertEquals(0, book.count(GameId.S2));
            world.setCurrentLevel(mock(Level.class));
            book.playedFrame(session, true);
            book.playedFrame(session, false);
            assertEquals(0, book.count(GameId.S2));
            world.setCurrentLevel(mock(Level.class));
            player.setRingCount(49);
            book.playedFrame(session, false);
            session.getGameStateManager().setActCompletionSignalActive(true);
            book.playedFrame(session, false);
            player.setRingCount(50);
            book.playedFrame(session, false);
            assertTrue(book.earned(GameId.S2, FINISH));
            assertFalse(book.earned(GameId.S2, BANK));
        }
    }

    @Test @RequiresRom(SonicGame.SONIC_2)
    void playbackCannotUnlockAndRewindDoesNotUndoOrRepeatAnAward() throws Exception {
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(0, 0).build();
        var loop = new GameLoop(new InputHandler());
        loop.setGameMode(GameMode.LEVEL);
        var playback = GameServices.playbackDebug();
        try (var book = new LocalAchievements(root)) {
            loop.liveCampaignFrame = mode -> book.playedFrame(mode, false);
            for (int i = 0; i < 6; i++) loop.step();
            var registry = fixture.gameplayMode().getRewindRegistry();
            var before = registry.capture();
            var movie = new Bk2Movie(Path.of("achievements.bk2"), "logkey", Map.of(),
                    List.of(new Bk2FrameInput(0, 0, 0, false, "neutral")), 1);
            playback.scheduleSessionAtNextLevelLoad(movie, 0);
            fixture.sprite().setRingCount(100);
            loop.step();
            assertEquals(0, book.count(GameId.S2));
            playback.cancelScheduledLevelLoadSession();
            loop.step();
            Level level = fixture.gameplayMode().getWorldSession().getCurrentLevel();
            assertEquals(HUNDRED, book.noticeFor(level));
            playback.scheduleSessionAtNextLevelLoad(movie, 0);
            loop.step();
            assertNull(book.noticeFor(level), "playback cannot inherit a live award");
            playback.cancelScheduledLevelLoadSession();
            registry.restore(before);
            assertTrue(fixture.sprite().getRingCount() < 100);
            assertTrue(book.earned(GameId.S2, HUNDRED));
            for (int i = 0; i < 155; i++) loop.step();
            fixture.sprite().setRingCount(100);
            loop.step();
            assertNull(book.noticeFor(level));
        } finally {
            playback.cancelScheduledLevelLoadSession();
            loop.closePresence();
        }
    }

    @Test void unreadableProgressSurvivesEarningInThisSession() throws Exception {
        var file = root.resolve("achievements.txt");
        Files.writeString(file, "OpenGGF achievements 2\nnew.format\n");
        TestEnvironment.configureGameModuleFixture(new Sonic2GameModule());
        var session = SessionManager.getCurrentGameplayMode();
        session.getWorldSession().setCurrentLevel(mock(Level.class));
        session.getLevelManager().resetLevelGamestate(session.getWorldSession().getGameModule().createLevelState());
        var player = new Sonic("sonic", (short) 128, (short) 48);
        session.getSpriteManager().addSprite(player);
        try (var book = new LocalAchievements(root)) {
            assertTrue(book.unsaved());
            player.setRingCount(101);
            book.playedFrame(session, false);
            assertTrue(book.earned(GameId.S2, HUNDRED));
        }
        assertEquals("OpenGGF achievements 2\nnew.format\n", Files.readString(file));
    }
}
