package com.openggf;

import com.openggf.audio.AudioManager;
import com.openggf.audio.AudioManagerInternalAccess;
import com.openggf.audio.HostAudioBackend;
import com.openggf.audio.output.AudioPresentationSink;
import com.openggf.audio.presentation.AudioPresentationFrameView;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.InputHandler;
import com.openggf.data.Rom;
import com.openggf.data.RomManager;
import com.openggf.debug.DebugOverlayManager;
import com.openggf.debug.PerformanceProfiler;
import com.openggf.debug.playback.PlaybackDebugManager;
import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.GameMode;
import com.openggf.game.RomDetectionService;
import com.openggf.game.save.SavePaths;
import com.openggf.game.session.EngineContext;
import com.openggf.graphics.GraphicsManager;
import com.openggf.mods.EffectiveModCatalog;
import com.openggf.mods.ModCatalog;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.tests.ModMusicFixture;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A game launched from the title must really use the second sound thread. The launch installs
 * content no other headless boot installs, so eligibility is only proven here.
 */
@Isolated
@RequiresRom(SonicGame.SONIC_2)
class TestEngineAudioPresentationThread {
    private static final int UPDATES = 600;

    @TempDir Path root;
    private String previousSaveRoot;
    private boolean titleLeft;

    @AfterEach
    void reset() {
        AudioManagerInternalAccess.setPresentationThread(AudioManager.getInstance(), false);
        Engine.clearGlobalInstance();
        ModSubsystem.clearProcess();
        if (previousSaveRoot == null) System.clearProperty(SavePaths.ROOT_PROPERTY);
        else System.setProperty(SavePaths.ROOT_PROPERTY, previousSaveRoot);
        TestEnvironment.resetAll();
    }

    @Test
    void aLaunchedLevelWithModAudioPresentsAwayFromTheHost() throws Exception {
        TestEnvironment.resetAll();
        previousSaveRoot = System.getProperty(SavePaths.ROOT_PROPERTY);
        System.setProperty(SavePaths.ROOT_PROPERTY, root.resolve("saves").toString());
        var config = SonicConfigurationService.createStandalone(root);
        config.setConfigValue(SonicConfiguration.AUDIO_ENABLED, true);
        config.setConfigValue(SonicConfiguration.LIVE_REWIND_ENABLED, true);
        config.setConfigValue(SonicConfiguration.SHOW_LEGAL_DISCLAIMER_ON_STARTUP, false);
        config.setConfigValue(SonicConfiguration.MASTER_TITLE_SCREEN_ON_STARTUP, false);
        config.setConfigValue(SonicConfiguration.TITLE_SCREEN_ON_STARTUP, false);
        config.setConfigValue(SonicConfiguration.LEVEL_SELECT_ON_STARTUP, false);
        config.setConfigValue(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
        config.setConfigValue(SonicConfiguration.ROMS_DIRECTORY, root.toString());
        config.setConfigValue(SonicConfiguration.SONIC_2_ROM,
                RomTestUtils.ensureSonic2RomAvailable().toPath().toRealPath().toString());

        AudioManager audio = AudioManager.getInstance();
        ModSubsystem.installProcess(new ModSubsystem(new ModCatalog(List.of(), EffectiveModCatalog.EMPTY),
                new ModRuntimeFindingStore(), (rate, game) -> ModMusicFixture.open(rate),
                ModSubsystem.SessionAudioBoundary.audioManager(audio)));
        var graphics = new GraphicsManager();
        graphics.initHeadless();
        RomManager roms = RomManager.getInstance();
        Rom previousRom = roms.isRomAvailable() ? roms.getRom() : null;
        roms.setRom(null);
        var speaker = new Speaker();
        var backend = new HostAudioBackend(config, PerformanceProfiler.getInstance(), audio, audio, null) {
            @Override public AudioPresentationSink createPresentationSink(Consumer<Throwable> failure, Consumer<String> warning) {
                return speaker;
            }
        };
        var engine = new Engine(new EngineContext(config, graphics, audio, roms,
                PerformanceProfiler.getInstance(), DebugOverlayManager.getInstance(),
                PlaybackDebugManager.getInstance(), RomDetectionService.getInstance(),
                CrossGameFeatureProvider.getInstance())) {
            // The title draws with GL; the launch below starts where the player leaves it.
            @Override public void initializeGame() { if (titleLeft) super.initializeGame(); }
        };
        try {
            engine.initializeConfiguredHeadlessSession(new InputHandler(InputBindingFactory.supplier(config)), backend);
            titleLeft = true;
            AudioManagerInternalAccess.setPresentationThread(audio, true);

            engine.exitMasterTitleScreen("s2");
            for (int budget = 600; engine.getCurrentGameMode() != GameMode.LEVEL && budget > 0; budget--) engine.advanceFrame();
            assertEquals(GameMode.LEVEL, engine.getCurrentGameMode());
            assertNotSame(SessionExternalContentView.EMPTY, ModSubsystem.current().sessionView(),
                    "the launch installs the enabled mods' sound");
            speaker.packets = speaker.away = 0;
            for (int i = 0; i < UPDATES; i++) engine.advanceFrame();

            AudioManagerInternalAccess.takePresentationBack(audio);
            assertEquals(UPDATES, speaker.packets);
            assertTrue(speaker.audible, "the level makes sound");
            assertTrue(speaker.away > UPDATES * 9 / 10, "packets presented on the second thread: " + speaker.away);
        } finally {
            AudioManagerInternalAccess.setPresentationThread(audio, false);
            engine.closeConfiguredHeadlessSession();
            graphics.cleanup();
            Rom opened = roms.isRomAvailable() ? roms.getRom() : null;
            if (opened != null && opened != previousRom) opened.close();
            roms.setRom(previousRom);
        }
    }

    /** Written by one thread at a time; the hand-over orders the accesses. */
    private static final class Speaker implements AudioPresentationSink {
        private final Thread host = Thread.currentThread();
        private int packets;
        private int away;
        private boolean audible;

        @Override public int sampleRate() { return 48_000; }

        @Override public void accept(AudioPresentationFrameView frame) {
            packets++;
            if (Thread.currentThread() != host) away++;
            short[] pcm = new short[frame.stereoFrames() * 2];
            frame.copyTo(pcm, 0);
            for (short sample : pcm) audible |= Math.abs(sample) > 500;
        }

        @Override public void onReverseBoundary() { }
        @Override public void close() { }
    }
}
