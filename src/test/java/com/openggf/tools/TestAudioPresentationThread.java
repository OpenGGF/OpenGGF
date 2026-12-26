package com.openggf.tools;

import com.openggf.Engine;
import com.openggf.GameLoop;
import com.openggf.audio.AudioManager;
import com.openggf.audio.AudioManagerInternalAccess;
import com.openggf.audio.AudioMutatorAccess;
import com.openggf.audio.HostAudioBackend;
import com.openggf.audio.presentation.AudioPresentationFrameView;
import com.openggf.audio.output.AudioPresentationSink;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.session.EngineContext;
import com.openggf.game.session.EngineServices;
import com.openggf.game.sonic2.audio.Sonic2Music;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.zip.CRC32;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

/** Presenting sound on a second thread must not change one sample or one step of the game. */
@RequiresRom(SonicGame.SONIC_2)
class TestAudioPresentationThread {
    private static final int UPDATES = 1500;

    @AfterEach
    void reset() {
        AudioManagerInternalAccess.setPresentationThread(AudioManager.getInstance(), false);
        GameServices.configuration().resetToDefaults();
        TestEnvironment.resetAll();
    }

    @Test
    void aSecondThreadChangesNeitherSoundNorGameplay() throws Exception {
        Session one = play(false);
        Session two = play(true);
        assertEquals(0, one.awayFromHost, "the ordinary path stays on the host thread");
        // Held rewind reads history on the host; all other packets may move.
        assertTrue(two.awayFromHost > UPDATES * 3 / 4, "packets presented on the second thread: " + two.awayFromHost);
        assertTrue(two.awayFromHost < two.packets.size(), "held rewind stays on the host");
        assertTrue(two.audible, "the session makes sound");
        assertTrue(one.game.contains("NATURAL_RESTORE 0"), "the interrupted song resumes during the session");
        assertEquals(one.game, two.game, "gameplay, audio clock and music events");
        assertEquals(one.packets, two.packets, "sound packets");
    }

    private static Session play(boolean secondThread) throws Exception {
        TestEnvironment.resetAll();
        EngineContext services = EngineContext.fromLegacySingletonsForBootstrap();
        var config = services.configuration();
        config.setSessionOverride(SonicConfiguration.AUDIO_ENABLED, true);
        config.setSessionOverride(SonicConfiguration.LIVE_REWIND_ENABLED, true);
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "tails");
        try (var boot = new HeadlessGameBoot(320, 224, services, new NoWindow(services))) {
            GameLoop loop = boot.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, 0L);
            var session = new Session();
            AudioManager audio = services.audio();
            audio.setBackend(new HostAudioBackend(config, services.profiler(), audio, audio, null) {
                @Override public AudioPresentationSink createPresentationSink(Consumer<Throwable> failure, Consumer<String> warning) {
                    return session;
                }
            });
            audio.playMusic(Sonic2Music.EMERALD_HILL.id);
            AudioManagerInternalAccess.setPresentationThread(audio, secondThread);
            var musicEvents = AudioMutatorAccess.bind(audio, session);
            var input = loop.getInputHandler();
            for (int i = 0; i < UPDATES; i++) {
                if (i == 30) input.handleKeyEvent(config.getInt(SonicConfiguration.RIGHT), GLFW_PRESS);
                if (i % 40 == 0) input.handleKeyEvent(config.getInt(SonicConfiguration.JUMP), GLFW_PRESS);
                if (i % 40 == 12) input.handleKeyEvent(config.getInt(SonicConfiguration.JUMP), GLFW_RELEASE);
                if (i == 700) input.handleKeyEvent(config.getInt(SonicConfiguration.LIVE_REWIND_KEY), GLFW_PRESS);
                if (i == 820) input.handleKeyEvent(config.getInt(SonicConfiguration.LIVE_REWIND_KEY), GLFW_RELEASE);
                if (i == 100) audio.playMusic(Sonic2Music.EXTRA_LIFE.id);
                if (i == 1200) audio.playMusic(Sonic2Music.INVINCIBILITY.id);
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
