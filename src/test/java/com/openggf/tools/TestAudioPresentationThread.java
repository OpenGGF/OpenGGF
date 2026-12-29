package com.openggf.tools;

import com.openggf.Engine;
import com.openggf.GameLoop;
import com.openggf.audio.AudioManager;
import com.openggf.audio.AudioManagerInternalAccess;
import com.openggf.audio.AudioMutatorAccess;
import com.openggf.audio.GameSound;
import com.openggf.audio.HostAudioBackend;
import com.openggf.audio.presentation.AudioPresentationFrameView;
import com.openggf.audio.presentation.AudioPresentationHandover;
import com.openggf.audio.output.AudioPresentationSink;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.session.EngineContext;
import com.openggf.game.session.EngineServices;
import com.openggf.game.sonic1.audio.Sonic1Music;
import com.openggf.game.sonic2.audio.Sonic2Music;
import com.openggf.game.sonic3k.audio.Sonic3kMusic;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.audio.CdCddaPlayer;
import com.openggf.game.soniccd.audio.CdFmDriverState;
import com.openggf.game.soniccd.audio.CdFmSoundRequestService;
import com.openggf.game.soniccd.audio.CdSubCpuAudio;
import com.openggf.game.soniccd.audio.SonicCdAudioProfile;
import com.openggf.tests.ModMusicFixture;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.zip.CRC32;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

/** Presenting sound on a second thread must not change one sample or one step of the game. */
class TestAudioPresentationThread {
    private static final int UPDATES = 1500;

    @AfterEach
    void reset() {
        AudioManagerInternalAccess.setPresentationThread(AudioManager.getInstance(), false);
        GameServices.configuration().resetToDefaults();
        TestEnvironment.resetAll();
    }

    @Test @RequiresRom(SonicGame.SONIC_1)
    void sonic1KeepsItsSoundAndGameplay() throws Exception {
        assertStockGame(new Game(RomTestUtils.ensureSonic1RomAvailable(), 0,
                Sonic1Music.GHZ.id, Sonic1Music.EXTRA_LIFE.id, Sonic1Music.INVINCIBILITY.id));
    }

    @Test @RequiresRom(SonicGame.SONIC_2)
    void sonic2KeepsItsSoundAndGameplay() throws Exception {
        assertStockGame(sonic2());
    }

    @Test @RequiresRom(SonicGame.SONIC_3K)
    void sonic3kKeepsItsSoundAndGameplay() throws Exception {
        assertStockGame(new Game(RomTestUtils.ensureSonic3kRomAvailable(), 1,
                Sonic3kMusic.HCZ1.id, Sonic3kMusic.EXTRA_LIFE.id, Sonic3kMusic.INVINCIBILITY.id));
    }

    @Test @RequiresRom(SonicGame.SONIC_2)
    void aModsMusicAndSoundEffectsStayTheSame() throws Exception {
        Session one = play(sonic2(), false, true);
        assertNotEquals(play(sonic2(), false, false).packets, one.packets, "the mod is heard");
        assertSame(one, play(sonic2(), true, true));
    }

    @Test
    void sonicCdLendsDiscAndDriverAudioButKeepsProgramPcmOnTheHost() throws Exception {
        Session one;
        Session two;
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue())) {
            one = playCd(disc, false);
            two = playCd(disc, true);
        }
        assertEquals(0, one.awayFromHost);
        assertTrue(two.awayFromHost > 150, "CD packets presented on the second thread: " + two.awayFromHost);
        assertTrue(one.audible);
        assertEquals(one.packets, two.packets);
        assertEquals(one.game, two.game, "direct rewind reads see the completed disc transport");
    }

    @Test
    void directRewindReadReportsALentDiscFailureOnce() {
        var failure = new IOException("disc read");
        var subCpu = new CdSubCpuAudio(() -> new CdCddaPlayer.TrackSource() {
            @Override public long programFrames(int track) { return 10; }
            @Override public byte[] readFrames(int track, long firstFrame, int count) throws IOException {
                throw failure;
            }
        });
        var service = new CdFmSoundRequestService(id -> 0, subCpu, new CdFmDriverState());
        var handover = new AudioPresentationHandover(new Object());
        service.bindOutputRate(48_000);
        service.bindPresentationBarrier(handover::takeBack);
        subCpu.submit(CdSubCpuAudio.commandId("SCMD_R1AMUS"));
        try {
            handover.lend(() -> service.render(new short[1600], 800), () -> {
                throw new AssertionError("failed packet published");
            });
            var rewind = subCpu.rewindAdapter();
            var error = assertThrows(UncheckedIOException.class, rewind::capture);
            assertEquals(failure, error.getCause());
            assertEquals(0, rewind.capture().cdda().position());
        } finally {
            handover.stop();
        }
    }

    private static Session playCd(CdDiscDataSource disc, boolean secondThread) throws Exception {
        TestEnvironment.resetAll();
        var services = EngineContext.fromLegacySingletonsForBootstrap();
        var config = services.configuration();
        config.setSessionOverride(SonicConfiguration.AUDIO_ENABLED, true);
        try (var boot = new HeadlessGameBoot(320, 224, services, new NoWindow(services))) {
            var loop = boot.boot(disc, new SonicCdGameModule(), 0, 0);
            var session = new Session();
            var audio = services.audio();
            installSink(services, session);
            var subCpu = ((SonicCdAudioProfile) audio.getAudioProfile()).subCpuAudio();
            audio.playMusic(CdSubCpuAudio.commandId("SCMD_R1AMUS"));
            AudioManagerInternalAccess.setPresentationThread(audio, secondThread);
            try {
                var rewind = subCpu.rewindAdapter();
                var checkpoint = rewind.capture();
                for (int i = 0; i < 180; i++) {
                    if (i == 20) audio.playSfx(GameSound.SPRING);
                    if (i == 50) audio.playMusic(CdSubCpuAudio.commandId("SCMD_FUTURESFX"));
                    if (i == 120) subCpu.beginProgramPcm();
                    if (i == 135) subCpu.endProgramPcm();
                    GameServices.level().skipPendingInitialTitleCardPresentation();
                    loop.step();
                    int previous = session.awayFromHost;
                    Engine.presentOuterAudioFrame(loop, false, false);
                    // No intervening AudioManager call. The direct snapshot must recover ownership.
                    if (i == 90) rewind.restore(checkpoint);
                    var state = rewind.capture();
                    if (i == 60) checkpoint = state;
                    var player = GameServices.sprites().getMainPlayable();
                    session.game.add(player.getCentreX() + "," + player.getCentreY() + "," + state.cdda()
                            + "," + (state.pcm() == null ? "-" : state.pcm().chip().hashCode()));
                    if (i >= 120 && i < 135) assertEquals(previous, session.awayFromHost, "program PCM");
                }
                try (var movement = audio.openMovementAudio(GameServices.sprites().getMainPlayable())) {
                    org.junit.jupiter.api.Assertions.assertNotNull(movement);
                    int before = session.awayFromHost;
                    Engine.presentOuterAudioFrame(loop, false, false);
                    AudioManagerInternalAccess.takePresentationBack(audio);
                    assertEquals(before, session.awayFromHost, "a second overlay needs the host");
                }
            } finally {
                AudioManagerInternalAccess.setPresentationThread(audio, false);
            }
            return session;
        }
    }

    private static void installSink(EngineContext services, Session session) {
        var audio = services.audio();
        audio.setBackend(new HostAudioBackend(services.configuration(), services.profiler(), audio, audio, null) {
            @Override public AudioPresentationSink createPresentationSink(Consumer<Throwable> failure, Consumer<String> warning) {
                return session;
            }
        });
    }

    private static Game sonic2() {
        return new Game(RomTestUtils.ensureSonic2RomAvailable(), 0,
                Sonic2Music.EMERALD_HILL.id, Sonic2Music.EXTRA_LIFE.id, Sonic2Music.INVINCIBILITY.id);
    }

    private static void assertStockGame(Game game) throws Exception {
        assertSame(play(game, false, false), play(game, true, false));
    }

    private record Game(File rom, int zone, int song, int jingle, int laterSong) { }

    private static void assertSame(Session one, Session two) {
        assertEquals(0, one.awayFromHost, "the ordinary path stays on the host thread");
        // Held rewind reads history on the host; all other packets may move.
        assertTrue(two.awayFromHost > UPDATES * 3 / 4, "packets presented on the second thread: " + two.awayFromHost);
        assertTrue(two.awayFromHost < two.packets.size(), "held rewind stays on the host");
        assertTrue(two.audible, "the session makes sound");
        assertTrue(one.game.contains("NATURAL_RESTORE 0"), "the interrupted song resumes during the session");
        assertEquals(one.game, two.game, "gameplay, audio clock and music events");
        assertEquals(one.packets, two.packets, "sound packets");
    }

    private static Session play(Game game, boolean secondThread, boolean modded) throws Exception {
        TestEnvironment.resetAll();
        EngineContext services = EngineContext.fromLegacySingletonsForBootstrap();
        var config = services.configuration();
        config.setSessionOverride(SonicConfiguration.AUDIO_ENABLED, true);
        config.setSessionOverride(SonicConfiguration.LIVE_REWIND_ENABLED, true);
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "tails");
        try (var boot = new HeadlessGameBoot(320, 224, services, new NoWindow(services))) {
            GameLoop loop = boot.boot(game.rom().toPath(), game.zone(), 0, 0L);
            var session = new Session();
            AudioManager audio = services.audio();
            installSink(services, session);
            if (modded) {
                audio.installStreamedMusicPort(ModMusicFixture.open(audio.outputSampleRate(), game.song()).streamedMusicPort());
            }
            audio.playMusic(game.song());
            AudioManagerInternalAccess.setPresentationThread(audio, secondThread);
            var musicEvents = AudioMutatorAccess.bind(audio, session);
            var input = loop.getInputHandler();
            for (int i = 0; i < UPDATES; i++) {
                if (i == 30) input.handleKeyEvent(config.getInt(SonicConfiguration.RIGHT), GLFW_PRESS);
                if (i % 40 == 0) input.handleKeyEvent(config.getInt(SonicConfiguration.JUMP), GLFW_PRESS);
                if (i % 40 == 12) input.handleKeyEvent(config.getInt(SonicConfiguration.JUMP), GLFW_RELEASE);
                if (i == 700) input.handleKeyEvent(config.getInt(SonicConfiguration.LIVE_REWIND_KEY), GLFW_PRESS);
                if (i == 820) input.handleKeyEvent(config.getInt(SonicConfiguration.LIVE_REWIND_KEY), GLFW_RELEASE);
                if (i == 100) audio.playMusic(game.jingle());
                if (i == 1200) audio.playMusic(game.laterSong());
                if (modded) {
                    // The song starts, fades and is replaced during play;.
                    if (i % 90 == 60) audio.playNamespacedSfx(ModMusicFixture.EFFECT);
                    if (i == 400 || i == 900) audio.fadeOutMusic();
                    if (i == 500 || i == 690) audio.playNamespacedMusic(ModMusicFixture.SONG);
                    if (i == 1000) audio.playMusic(game.song());
                }
                AudioManagerInternalAccess.takePresentationBack(audio);
                GameServices.level().skipPendingInitialTitleCardPresentation();
                loop.step();
                Engine.presentOuterAudioFrame(loop, false, false);
                var player = GameServices.sprites().getMainPlayable();
                session.game.add(i + ": " + player.getCentreX() + "," + player.getCentreY() + "," + player.getGSpeed()
                        + "," + GameServices.rng().getSeed() + "," + loop.getCurrentGameMode()
                        + ",audio frame " + audio.commandTimeline().currentFrame());
            }
            // Screens without a gameplay clock rely on the outer frame to advance the audio clock.
            for (int i = 0; i < 5; i++) {
                Engine.presentOuterAudioFrame(loop, false, false);
                session.game.add("menu: audio frame " + audio.commandTimeline().currentFrame());
            }
            AudioManagerInternalAccess.setPresentationThread(audio, false);
            musicEvents.close();
            return session;
        }
    }

    /** Written by one thread at a time; the hand-over orders the accesses. */
    private static final class Session implements AudioPresentationSink, AudioMutatorAccess.Listener {
        private final Thread host = Thread.currentThread();
        private final List<String> packets = new ArrayList<>();
        private final List<String> game = new ArrayList<>();
        private int awayFromHost;
        private boolean audible;

        @Override public int sampleRate() { return 48_000; }

        @Override public void accept(AudioPresentationFrameView frame) {
            if (Thread.currentThread() != host) awayFromHost++;
            short[] pcm = new short[frame.stereoFrames() * 2];
            frame.copyTo(pcm, 0);
            var crc = new CRC32();
            for (short sample : pcm) {
                crc.update(sample);
                crc.update(sample >> 8);
                audible |= Math.abs(sample) > 500;
            }
            packets.add(frame.stereoFrames() + ":" + crc.getValue());
        }

        @Override public void onMusicIntent(AudioMutatorAccess.MusicIntent intent) {
            game.add(intent.kind() + " " + intent.value() + (Thread.currentThread() == host ? "" : " off the host thread"));
        }

        @Override public void onReverseBoundary() { packets.add("boundary"); }
        @Override public void close() { }
    }

    private record NoWindow(EngineContext services) implements HeadlessGameBoot.NativeGlLifecycle {
        @Override public void initialize(HeadlessGameBoot boot) {
            EngineServices.configure(services);
            services.graphics().initHeadless();
        }
        @Override public void close(HeadlessGameBoot boot) { services.graphics().cleanup(); }
    }
}
