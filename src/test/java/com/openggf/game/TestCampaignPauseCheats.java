package com.openggf.game;

import com.openggf.audio.AudioAdmissionObserver;
import com.openggf.audio.AudioManager;
import com.openggf.audio.AudioManagerInternalAccess;
import com.openggf.audio.AudioRequestObserver;
import com.openggf.audio.driver.SfxContentionObserver;
import com.openggf.audio.driver.SmpsDriverServiceObserver;
import com.openggf.audio.presentation.PresentationMode;
import com.openggf.audio.synth.ChipWriteObserver;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.InputHandler;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.internal.TitleAttractDemo.TitleClock;
import com.openggf.game.nativemenu.NativeTitleModeProvider;
import com.openggf.game.session.EngineTiming;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic1.audio.Sonic1Music;
import com.openggf.game.sonic1.titlescreen.Sonic1TitleScreenManager;
import com.openggf.game.sonic2.audio.Sonic2Music;
import com.openggf.game.sonic2.kis2.Kis2TestRoms;
import com.openggf.game.sonic2.kis2.Kis2TitleScreen;
import com.openggf.game.sonic2.kis2.TestRetailMenuCheats;
import com.openggf.game.sonic2.options.Sonic2NativeModeProvider;
import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.game.rewind.snapshot.PatternAnimatorSnapshot;
import com.openggf.game.sonic3k.Sonic3kCheatFlags;
import com.openggf.game.sonic3k.audio.Sonic3kMusic;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;

import static com.openggf.control.InputActionMasks.*;
import static com.openggf.game.sonic2.kis2.TestRetailMenuCheats.press;
import static com.openggf.sprites.playable.AbstractPlayableSprite.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class TestCampaignPauseCheats {
    @Test @RequiresRom(SonicGame.SONIC_1)
    void sonic1() throws Exception {
        exercise(SonicGame.SONIC_1, "sonic", () -> {
            var title = unlockAtTitle(new int[] {INPUT_UP, INPUT_DOWN, INPUT_LEFT, INPUT_RIGHT, 0}, 2);
            assertTrue(assertInstanceOf(Sonic1TitleScreenManager.class, title).isSlowMotionUnlocked());
        });
    }

    @Test @RequiresRom(SonicGame.SONIC_2)
    void sonic2() throws Exception {
        exercise(SonicGame.SONIC_2, "sonic", () -> {
            var provider = assertInstanceOf(Sonic2NativeModeProvider.class,
                    GameServices.module().getGameService(NativeTitleModeProvider.class));
            var options = provider.optionsScreen();
            var input = new InputHandler();
            options.initialize();
            for (int row = 0; row < 22; row++) options.update(input);
            press(input, options::update, INPUT_UP, 0, false);
            new TestRetailMenuCheats.SoundTest(input, options::update).play(0x19, 0x65, 9, 0x17);
            assertTrue(provider.optionsState().isSlowMotionUnlocked());
        });
    }

    @Test @RequiresRom(SonicGame.SONIC_2)
    void knucklesInSonic2() throws Exception {
        exercise(SonicGame.SONIC_2, "knuckles", () -> {
            var title = unlockAtTitle(new int[] {INPUT_UP, INPUT_UP, INPUT_UP, INPUT_DOWN, INPUT_DOWN,
                    INPUT_DOWN, INPUT_LEFT, INPUT_RIGHT, INPUT_LEFT, INPUT_RIGHT}, 0);
            assertTrue(assertInstanceOf(Kis2TitleScreen.class, title).isSlowMotionUnlocked());
        });
    }

    @Test @RequiresRom(SonicGame.SONIC_3K)
    void sonic3k() throws Exception {
        exercise(SonicGame.SONIC_3K, "sonic", () -> GameServices.module()
                .getGameService(Sonic3kCheatFlags.class).enableLevelSelectAndSlowMotion());
    }

    @Test @RequiresRom(SonicGame.SONIC_1)
    void rewindRestoresTheWaitAndItsPendingOrdinaryFrame() throws Exception {
        TestEnvironment.resetAll();
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.startAtTitle();
            session.boot(RomTestUtils.ensureSonic1RomAvailable().toPath(), 0, 0, settings);
            startSonic1WithSlowMotion(session);
            session.enableLiveRewind();
            GameServices.configuration().setSessionOverride(SonicConfiguration.REWIND_BUDGET_SCOPE, "act");
            settleLevel(session);

            var rewind = SessionManager.getCurrentGameplayMode().getRewindController();
            assertNotNull(rewind, "live rewind must own the level before pause");
            int before = rewind.currentFrame();
            int levelFrame = GameServices.level().getFrameCounter() + 1;
            var input = session.loop().getInputHandler();
            int pauseKey = GameServices.configuration().getInt(SonicConfiguration.PAUSE_KEY);
            input.clearLogicalOverride();
            input.handleKeyEvent(pauseKey, org.lwjgl.glfw.GLFW.GLFW_PRESS);
            session.loop().step();
            assertEquals(levelFrame, GameServices.level().getFrameCounter(), "Start was polled in the ordinary wait");
            input.handleKeyEvent(pauseKey, org.lwjgl.glfw.GLFW.GLFW_RELEASE);
            session.step(null);
            var c = new Bk2FrameInput(0, 0, ACTION_C, false, "C");
            session.step(c);
            int waiting = rewind.currentFrame();
            long heldTimer = GameServices.level().getLevelGamestate().getTimerFrames();
            long waitClock = EngineTiming.vIntRunCounter().value();
            assertEquals(before + 3, waiting, "retain the Start frame and the two pause waits");
            session.step(c);
            session.step(c);
            assertEquals(levelFrame + 1, GameServices.level().getFrameCounter());

            rewind.seekTo(waiting + 1);
            assertEquals(heldTimer, GameServices.level().getLevelGamestate().getTimerFrames(),
                    "rewind replays the admitted body with the native pause flag set");
            rewind.seekTo(waiting);
            assertEquals(waiting, rewind.currentFrame());
            assertEquals(waitClock, EngineTiming.vIntRunCounter().value());
            assertEquals(levelFrame, GameServices.level().getFrameCounter());
            assertTrue(GameServices.gameState().isGamePaused());
            session.step(c);
            session.step(c);
            assertEquals(levelFrame + 1, GameServices.level().getFrameCounter(),
                    "the pending ordinary frame executes once after rewind");

            step(session, 0, true);
            assertFalse(GameServices.gameState().isGamePaused(), "Start clears the armed pause");
            assertEquals(levelFrame + 1, GameServices.level().getFrameCounter(), "resume has a pause wait");
            session.step(null);
            session.step(null);
            assertEquals(levelFrame + 3, GameServices.level().getFrameCounter(), "normal cadence returns");
            assertEquals(heldTimer + 2, GameServices.level().getLevelGamestate().getTimerFrames());
        } finally {
            TestEnvironment.resetAll();
        }
    }

    private static void startSonic1WithSlowMotion(GameplayCaptureSession session) {
        var title = assertInstanceOf(Sonic1TitleScreenManager.class, session.loop().getTitleScreenProvider());
        for (int row = 0; row < 1200 && title.getState() != TitleScreenProvider.State.ACTIVE; row++) {
            session.step(null);
        }
        assertEquals(TitleScreenProvider.State.ACTIVE, title.getState());
        for (int press = 0; press < 2; press++) {
            step(session, ACTION_C, false);
            session.step(null);
        }
        for (int direction : new int[] {INPUT_UP, INPUT_DOWN, INPUT_LEFT, INPUT_RIGHT, 0}) {
            session.step(new Bk2FrameInput(0, direction, 0, false, ""));
        }
        assertTrue(title.isSlowMotionUnlocked());
        step(session, 0, true);
    }

    private static TitleScreenProvider unlockAtTitle(int[] directions, int cCount) {
        var title = GameServices.module().getTitleScreenProvider();
        var input = new InputHandler();
        assertInstanceOf(TitleClock.class, title).initializeDirectTitle();
        for (int row = 0; row < 1200 && title.getState() != TitleScreenProvider.State.ACTIVE; row++) {
            title.update(input);
        }
        assertEquals(TitleScreenProvider.State.ACTIVE, title.getState());
        for (int press = 0; press < cCount; press++) {
            press(input, title::update, 0, ACTION_C, false);
            title.update(input);
        }
        for (int direction : directions) {
            press(input, title::update, direction, 0, false);
            if (cCount == 0) title.update(input);
        }
        return title;
    }

    private static void exercise(SonicGame game, String main, Runnable unlock) throws Exception {
        TestEnvironment.resetAll();
        if (main.equals("knuckles")) {
            Kis2TestRoms.configureExplicitCatalogue(SonicConfigurationService.getInstance());
            assumeTrue(Kis2TestRoms.lockOnDumpOrNull() != null, "KiS2 lock-on dump required");
        }
        var settings = new GameplayCaptureSession.Settings(320, main, "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.enableAudio();
            var rom = switch (game) {
                case SONIC_1 -> RomTestUtils.ensureSonic1RomAvailable();
                case SONIC_2 -> RomTestUtils.ensureSonic2RomAvailable();
                case SONIC_3K -> RomTestUtils.ensureSonic3kRomAvailable();
            };
            session.boot(rom.toPath(), 0, 0, settings);
            settleLevel(session);
            var level = GameServices.level();
            int initial = level.getFrameCounter();
            step(session, 0, true);
            step(session, ACTION_A, false);
            step(session, ACTION_B, false);
            step(session, ACTION_C, false);
            assertEquals(GameMode.LEVEL, session.loop().getCurrentGameMode(), "locked A");
            assertEquals(initial, level.getFrameCounter(), "locked B and C");
            step(session, 0, true);
            session.step(null);
            assertFalse(GameServices.gameState().isGamePaused(), "Start resumes ordinary pause");

            unlock.run();
            startAudioWitness(game);
            step(session, 0, true);
            session.loop().presentOuterFrame(false, false);
            session.step(null);
            session.loop().presentOuterFrame(false, false);
            assertTrue(audioPaused(), "the first pause wait reaches the native driver");
            int paused = level.getFrameCounter();
            long pausedTimer = level.getLevelGamestate().getTimerFrames();
            var waterFrame = com.openggf.level.LevelFrameRuntimeAccess.waterSurfaceAnimationFrame(level, paused);
            var art = patternCounters(level);
            var tracksBefore = audioTracks();
            assertFalse(tracksBefore.isEmpty(), "pause must retain the level song");
            assertAll(
                    () -> {
                        int[] advances = new int[6];
                        int before = paused;
                        var keyWrites = new java.util.ArrayList<Integer>();
                        var observer = new ChipWriteObserver() {
                            @Override public void onYm2612Write(int port, int register, int value) {
                                if (port == 0 && register == 0x28) keyWrites.add(value);
                            }
                            @Override public void onPsgWrite(int value) { }
                        };
                        try (var lease = GameServices.audio().acquireDiagnosticObservers(new AudioManager.DiagnosticObserverSet(
                                AudioRequestObserver.NONE, AudioAdmissionObserver.NONE, SmpsDriverServiceObserver.NONE,
                                observer, SfxContentionObserver.NONE))) {
                            for (int row = 0; row < advances.length; row++) {
                                keyWrites.clear();
                                step(session, ACTION_B, false);
                                session.loop().presentOuterFrame(false, false);
                                assertEquals((row & 1) == 0, audioPaused(), "driver latch on B row " + row);
                                if (row > 0 && (row & 1) == 0) {
                                    assertTrue(keyWrites.containsAll(java.util.List.of(0, 1, 2, 4, 5)),
                                            "re-entering pause keys off FM1–FM5");
                                    assertEquals(game != SonicGame.SONIC_3K, keyWrites.contains(6),
                                            "S3K alone leaves FM6/DAC alone on pause");
                                } else if (game != SonicGame.SONIC_3K) {
                                    assertTrue(keyWrites.isEmpty(), "S1/S2 resume does not restart keyed-off notes");
                                }
                                advances[row] = level.getFrameCounter() - before;
                                before = level.getFrameCounter();
                            }
                        }
                        assertArrayEquals(new int[] {0, 1, 0, 1, 0, 1}, advances, "held B");
                        assertEquals(pausedTimer, level.getLevelGamestate().getTimerFrames(), "B holds the HUD timer");
                        assertEquals(waterFrame, com.openggf.level.LevelFrameRuntimeAccess
                                .waterSurfaceAnimationFrame(level, level.getFrameCounter()), "B holds the water animation clock");
                        if (game == SonicGame.SONIC_1) {
                            assertArrayEquals(art, patternCounters(level), "B holds AnimateLevelGfx timers");
                        }
                        if (game == SonicGame.SONIC_3K) {
                            assertNotEquals(tracksBefore, audioTracks(), "S3K sequences on its resume invocation");
                        } else {
                            assertEquals(tracksBefore, audioTracks(), "S1/S2 resume skips its driver track walk");
                        }
                        assertEquals(PresentationMode.FORWARD, session.loop()
                                .presentationModeForOuterFrame(false, false), "native resume continues chip presentation");
                    },
                    () -> {
                        session.step(null);
                        int before = level.getFrameCounter();
                        for (int row = 0; row < 6; row++) step(session, ACTION_C, false);
                        assertEquals(before + 1, level.getFrameCounter(), "held C is one press");
                        assertTrue(GameServices.gameState().isGamePaused(), "C retains pause");
                        assertEquals(PresentationMode.FORWARD, session.loop()
                                .presentationModeForOuterFrame(false, false), "native pause continues chip presentation");
                        session.step(null);
                        step(session, ACTION_C, false);
                        session.step(null);
                        assertEquals(before + 2, level.getFrameCounter(), "release and press C again");
                        assertEquals(pausedTimer, level.getLevelGamestate().getTimerFrames(), "C holds the HUD timer");
                    },
                    () -> {
                        session.step(null);
                        step(session, ACTION_A, false);
                        assertTrue(com.openggf.level.LevelFrameRuntimeAccess.waterSurfaceFrozen(level),
                                "the A wait still displays the paused water mapping");
                        session.step(null);
                        assertEquals(GameMode.TITLE_SCREEN, session.loop().getCurrentGameMode(), "A returns to title");
                        assertFalse(GameServices.gameState().isGamePaused(), "A clears native pause");
                    });
        } finally {
            TestEnvironment.resetAll();
        }
    }

    private static void startAudioWitness(SonicGame game) {
        var audio = GameServices.audio();
        // The title and Options cheat routines also publish audio requests.
        // Measure a fresh level song with no leftover title sound work.
        audio.setRom(null);
        AudioManagerInternalAccess.installMatchedSource(audio,
                SessionManager.getCurrentWorldSession().getDataSource().rom().orElseThrow(),
                GameServices.module().getAudioProfile(),
                GameServices.module().getPolicies().audio());
        audio.playMusic(switch (game) {
            case SONIC_1 -> Sonic1Music.GHZ.id;
            case SONIC_2 -> Sonic2Music.EMERALD_HILL.id;
            case SONIC_3K -> Sonic3kMusic.AIZ1.id;
        });
        for (int row = 0; row < 240 && audioTracks().isEmpty(); row++) {
            audio.presentFrame(PresentationMode.FORWARD);
        }
        assertFalse(audioTracks().isEmpty(), "the ROM-backed level song must start before pause");
        for (int row = 0; row < 8; row++) audio.presentFrame(PresentationMode.FORWARD);
    }

    private static PatternAnimatorSnapshot.HandlerCounter[] patternCounters(com.openggf.level.LevelManager level) {
        return level.getAnimatedPatternManager() instanceof RewindSnapshottable<?> owner
                && owner.capture() instanceof PatternAnimatorSnapshot patterns ? patterns.handlerCounters() : null;
    }

    private static boolean audioPaused() {
        return GameServices.audio().captureLogicalSnapshot().presentation().smpsSession().nativePause().paused();
    }

    private static java.util.List<String> audioTracks() {
        return GameServices.audio().captureLogicalSnapshot().presentation().smpsLogical().sequencers().stream()
                .flatMap(entry -> entry.snapshot().tracks().stream())
                .map(track -> track.type() + ":" + track.channelId() + ":" + track.pos() + ":" + track.duration())
                .toList();
    }

    private static void settleLevel(GameplayCaptureSession session) {
        for (int row = 0; ; row++) {
            assertTrue(row < 600, "the native title/load boundary must finish");
            session.step(null);
            if (session.loop().getCurrentGameMode() == GameMode.LEVEL
                    && !GameServices.level().hasPendingFreshLevelTransitionBoundary()) break;
        }
        for (int row = 0; row < 60; row++) session.step(null);
    }

    private static void step(GameplayCaptureSession session, int actions, boolean start) {
        session.step(new Bk2FrameInput(0, 0, actions, start, ""));
    }
}
