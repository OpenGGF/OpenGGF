package com.openggf.game;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.sonic3k.audio.Sonic3kMusic;
import com.openggf.game.sonic3k.audio.Sonic3kAudioResourceProfile;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static com.openggf.configuration.SonicConfiguration.*;
import static org.junit.jupiter.api.Assertions.*;

class TestHubMusicController {
    @Test
    void disabledUpdatesOnlyNeedWorkToRetireASelection(@TempDir Path directory) {
        var config = SonicConfigurationService.createStandalone(directory);
        var jobs = new ArrayDeque<Runnable>();
        var calls = new ArrayList<String>();
        try (var controller = new HubMusicController(config, (game, ignored) -> {
            calls.add("open " + game);
            return new HubMusicController.Session() {
                @Override public void volume(int percent, boolean ducked) { calls.add("duck " + ducked); }
                @Override public void frame() { calls.add("frame"); }
                @Override public void close() { calls.add("close " + game); }
            };
        }, jobs::add)) {
            for (int i = 0; i < 600; i++) controller.update("s2", false);
            assertTrue(jobs.isEmpty(), "A disabled menu should not start a worker");

            config.setConfigValue(AUDIO_HUB_MUSIC_ENABLED, true);
            controller.update("s1", false);
            controller.update("standalone.game", true);
            jobs.remove().run();
            assertTrue(calls.isEmpty(), "A queued open must see the later non-stock selection");
            assertTrue(jobs.isEmpty());

            for (int i = 0; i < 600; i++) controller.update("s2", false);
            controller.update("s3k", true);
            assertEquals(1, jobs.size());
            jobs.remove().run();
            controller.update("s3k", true);
            jobs.remove().run();
            assertEquals(List.of("open s3k", "duck true", "frame", "duck true", "frame"), calls);

            config.setConfigValue(AUDIO_ENABLED, false);
            for (int i = 0; i < 600; i++) controller.update("s3k", false);
            assertEquals(1, jobs.size());
            jobs.remove().run();
            assertEquals("close s3k", calls.getLast());
            for (int i = 0; i < 600; i++) controller.update("s1", true);
            assertTrue(jobs.isEmpty(), "The worker has already closed the session");
        }
        assertTrue(jobs.isEmpty(), "Closing an idle menu needs no worker");
    }

    @Test
    void disablingDuringOpenOrSwitchTakesEffectWithoutAnotherUpdate(@TempDir Path directory) throws Exception {
        var config = SonicConfigurationService.createStandalone(directory);
        config.setConfigValue(AUDIO_HUB_MUSIC_ENABLED, true);
        var worker = Executors.newSingleThreadExecutor();
        var resumeOpen = new CompletableFuture<Void>();
        var resumeClose = new CompletableFuture<Void>();
        var calls = new LinkedBlockingQueue<String>();
        try (var controller = new HubMusicController(config, (game, ignored) -> {
            calls.add("open " + game);
            resumeOpen.get(5, TimeUnit.SECONDS);
            return new HubMusicController.Session() {
                @Override public void volume(int percent, boolean ducked) { calls.add("volume " + game); }
                @Override public void frame() { calls.add("frame " + game); }
                @Override public void close() {
                    calls.add("close " + game);
                    if (game.equals("s1")) resumeClose.orTimeout(5, TimeUnit.SECONDS).join();
                }
            };
        }, worker)) {
            controller.update("s2", false);
            assertEquals("open s2", calls.poll(5, TimeUnit.SECONDS));
            config.setConfigValue(AUDIO_HUB_MUSIC_ENABLED, false);
            controller.update("s2", false);
            resumeOpen.complete(null);
            assertEquals("close s2", calls.poll(5, TimeUnit.SECONDS));

            config.setConfigValue(AUDIO_HUB_MUSIC_ENABLED, true);
            controller.update("s1", false);
            assertEquals("open s1", calls.poll(5, TimeUnit.SECONDS));
            assertEquals("volume s1", calls.poll(5, TimeUnit.SECONDS));
            assertEquals("frame s1", calls.poll(5, TimeUnit.SECONDS));

            controller.update("s3k", false);
            assertEquals("close s1", calls.poll(5, TimeUnit.SECONDS));
            config.setConfigValue(AUDIO_HUB_MUSIC_ENABLED, false);
            controller.update("s3k", false);
            resumeClose.complete(null);
            worker.submit(() -> { }).get(5, TimeUnit.SECONDS);
        } finally {
            resumeOpen.complete(null);
            resumeClose.complete(null);
            assertTrue(worker.awaitTermination(5, TimeUnit.SECONDS));
        }
        assertTrue(calls.isEmpty(), "A cancelled switch must not open the next source: " + calls);
    }

    @Test
    void disabledUpdatesRetryAStopUntilTheSessionCloses(@TempDir Path directory) {
        var config = SonicConfigurationService.createStandalone(directory);
        config.setConfigValue(AUDIO_HUB_MUSIC_ENABLED, true);
        var jobs = new ArrayDeque<Runnable>();
        int[] closes = {0};
        try (var controller = new HubMusicController(config, (game, ignored) -> new HubMusicController.Session() {
            @Override public void volume(int percent, boolean ducked) { }
            @Override public void frame() { }
            @Override public void close() {
                if (++closes[0] == 1) throw new IllegalStateException("device still busy");
            }
        }, jobs::add)) {
            controller.update("s2", false);
            jobs.remove().run();
            config.setConfigValue(AUDIO_HUB_MUSIC_ENABLED, false);
            controller.update("s2", false);
            assertThrows(IllegalStateException.class, jobs.remove()::run);
            controller.update("s2", false);
            jobs.remove().run();
            controller.update("s2", false);
            assertTrue(jobs.isEmpty());
        }
        assertEquals(2, closes[0]);
    }

    @Test
    void optionalSessionOwnsVolumeDuckingSwitchAndCleanupWithoutGameplayAudio() {
        SonicConfigurationService config = SonicConfigurationService.createStandalone();
        List<String> calls = new ArrayList<>();
        HubMusicController controller = new HubMusicController(config, (game, ignored) -> {
            calls.add("open " + game);
            return new HubMusicController.Session() {
                @Override public void volume(int percent, boolean ducked) { calls.add("volume " + percent + " " + ducked); }
                @Override public void frame() { calls.add("frame"); }
                @Override public void close() { calls.add("close " + game); }
            };
        }, Runnable::run);
        controller.update("s2", false);
        assertTrue(calls.isEmpty(), "Off by default");
        config.setConfigValue(AUDIO_HUB_MUSIC_ENABLED, true);
        controller.update("s2", false);
        config.setConfigValue(AUDIO_HUB_MUSIC_VOLUME, 35);
        controller.update("s2", true);
        controller.update("s1", false);
        controller.update("standalone.game", false);
        controller.close();
        controller.update("s2", false);
        assertEquals(List.of("open s2", "volume 20 false", "frame", "volume 35 true", "frame",
                "close s2", "open s1", "volume 35 false", "frame", "close s1"), calls);
    }

    @Test
    void stockHubCardsChooseLoopingMusic() {
        var config = SonicConfigurationService.createStandalone();
        assertAll(
                () -> assertEquals(com.openggf.game.sonic1.audio.Sonic1Music.SPECIAL_STAGE.id,
                        GameModuleRegistry.createStockMenuAudio(GameId.S1, config).musicId()),
                () -> assertEquals(com.openggf.game.sonic2.audio.Sonic2Music.OPTIONS.id,
                        GameModuleRegistry.createStockMenuAudio(GameId.S2, config).musicId()),
                () -> assertEquals(Sonic3kMusic.DATA_SELECT.id,
                        GameModuleRegistry.createStockMenuAudio(GameId.S3K, config).musicId()));
    }

    @Test
    void discCardRequestsTheRepeatingGardenTrack(@TempDir Path directory) throws Exception {
        com.openggf.game.soniccd.CdTestMedia.usaCue();
        var config = SonicConfigurationService.createStandalone(directory);
        try (var music = GameModuleRegistry.hostedMedia(GameId.SCD).menuMusic(config).orElseThrow()) {
            var audio = ((com.openggf.game.soniccd.audio.SonicCdAudioProfile) music.profile()).subCpuAudio();
            assertTrue(audio.submit(music.musicId()));
            var playing = audio.state().cdda();
            assertEquals(33, playing.track());
            assertTrue(playing.repeat());
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void previewUsesSavedMusicIndependentlyOfTheRunningGame(@TempDir Path directory) throws Exception {
        var config = SonicConfigurationService.createStandalone(directory);
        var rom = GameServices.rom().getRom();
        var stock = GameModuleRegistry.createStockMenuAudio(GameId.S3K, config);
        var reference = stock.profile().createSmpsLoader(rom);
        config.setConfigValue(LAUNCH_S3K_SOUNDTRACK, "s3");
        var preview = GameModuleRegistry.createStockMenuAudio(GameId.S3K, config);
        int offset = preview.profile().createSmpsLoader(rom).findMusicOffset(preview.musicId());
        int sonic3Menu = Sonic3kAudioResourceProfile.SONIC_3.musicId(Sonic3kMusic.DATA_SELECT.id);
        assertEquals(reference.findMusicOffset(sonic3Menu), offset);
        assertNotEquals(reference.findMusicOffset(stock.musicId()), offset);
        assertFalse(config.getBoolean(S3K_USE_SONIC_3_MUSIC));
    }

    @Test
    void changingTheSoundtrackReopensOnlyTheSonic3kPreview(@TempDir Path directory) {
        var config = SonicConfigurationService.createStandalone(directory);
        config.setConfigValue(AUDIO_HUB_MUSIC_ENABLED, true);
        List<String> opens = new ArrayList<>();
        try (var controller = new HubMusicController(config, (game, ignored) -> {
            opens.add(game);
            throw new java.io.IOException("No device");
        }, Runnable::run)) {
            controller.update("s2", false);
            config.setConfigValue(LAUNCH_S3K_SOUNDTRACK, "s3");
            controller.update("s2", false);
            controller.update("s3k", false);
            config.setConfigValue(LAUNCH_S3K_SOUNDTRACK, "s3k");
            controller.update("s3k", false);
            controller.update("s3k", false);
        }
        assertEquals(List.of("s2", "s3k", "s3k"), opens);
    }

    @Test
    void unavailableRomIsNotRetriedEveryFrameAndDisableClosesTheOwner() {
        SonicConfigurationService config = SonicConfigurationService.createStandalone();
        config.setConfigValue(AUDIO_HUB_MUSIC_ENABLED, true);
        int[] opens = {0};
        HubMusicController controller = new HubMusicController(config, (game, ignored) -> {
            opens[0]++; throw new java.io.IOException("missing ROM");
        }, Runnable::run);
        controller.update("s2", false);
        controller.update("s2", true);
        assertEquals(1, opens[0]);
        config.setConfigValue(SONIC_2_ROM, "new image.gen");
        controller.update("s2", false);
        assertEquals(2, opens[0], "A changed source retries");
        config.setConfigValue(AUDIO_ENABLED, false);
        controller.update("s2", false);
        assertEquals(2, opens[0]);
        config.setConfigValue(AUDIO_ENABLED, true);
        controller.update("s2", false);
        assertEquals(3, opens[0], "Disabling clears the failed source even without a session");
        controller.close();
    }

    @Test
    void framesKeepTheSessionUntilFinalCleanupRetriesAHostFailure() {
        SonicConfigurationService config = SonicConfigurationService.createStandalone();
        config.setConfigValue(AUDIO_HUB_MUSIC_ENABLED, true);
        int[] frames = {0}, closes = {0};
        HubMusicController controller = new HubMusicController(config, (game, ignored) -> new HubMusicController.Session() {
            @Override public void volume(int percent, boolean ducked) { }
            @Override public void frame() { frames[0]++; }
            @Override public void close() { if (++closes[0] == 1) throw new IllegalStateException("retryable device close"); }
        }, Runnable::run);
        controller.update("s2", false);
        controller.update("s2", false);
        assertEquals(2, frames[0]);
        controller.close();
        assertEquals(2, closes[0], "Final cleanup retries the retained owner");
    }

    @Test
    void hubClosedDuringRomOpenDisposesLateSessionWithoutPresenting() {
        SonicConfigurationService config = SonicConfigurationService.createStandalone();
        config.setConfigValue(AUDIO_HUB_MUSIC_ENABLED, true);
        HubMusicController[] holder = new HubMusicController[1];
        int[] closes = {0};
        holder[0] = new HubMusicController(config, (game, ignored) -> {
            holder[0].close();
            return new HubMusicController.Session() {
                @Override public void volume(int percent, boolean ducked) { fail("Closed session must not present"); }
                @Override public void frame() { fail("Closed session must not present"); }
                @Override public void close() { closes[0]++; }
            };
        }, Runnable::run);
        holder[0].update("s2", false);
        assertEquals(1, closes[0]);
    }

    @Test
    void queuedOpenCannotStartAfterHubCleanup() {
        var jobs = new ArrayDeque<Runnable>();
        SonicConfigurationService config = SonicConfigurationService.createStandalone();
        config.setConfigValue(AUDIO_HUB_MUSIC_ENABLED, true);
        HubMusicController controller = new HubMusicController(config, (game, ignored) -> {
            fail("Closed hub must not open a late session"); return null;
        }, jobs::add);
        controller.update("s2", false);
        controller.update("s1", false);
        assertEquals(1, jobs.size(), "Frames coalesce while loading instead of building a queue");
        controller.close();
        while (!jobs.isEmpty()) jobs.remove().run();
    }
}
