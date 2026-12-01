package com.openggf;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.openggf.audio.NullAudioBackend;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.InputHandler;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.playback.RecordedInputSnapshots;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.playback.PlaybackEntry;
import com.openggf.game.playback.PlaybackLauncher;
import com.openggf.game.playback.PlaybackLibrary;
import com.openggf.game.playback.PlaybackRequest;
import com.openggf.game.recording.HostedMediaIdentity;
import com.openggf.game.recording.UserRecordingPlaybackOptions;
import com.openggf.game.recording.UserRecordingPlaybackState;
import com.openggf.game.recording.UserRecordingStopReason;
import com.openggf.game.session.EngineContext;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.media.CdHostedMedia;
import com.openggf.graphics.GraphicsManager;
import com.openggf.route.RomIdentity;
import com.openggf.tests.TestEnvironment;
import com.openggf.version.AppVersion;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@Isolated
class TestSonicCdUserRecording {
    private static final CdStagePayload STAGE = CdStagePayload.R12B;
    private static final int FRAMES = 48;
    private static final int MISMATCH_FRAME = 12;
    private static final ObjectMapper JSON = new ObjectMapper();

    @TempDir Path workspace;

    @Test
    void recordsPastActTwoAndVerifiesItsSavedPlayback() throws Exception {
        var configuredDisc = CdHostedMedia.propertyDisc();
        assumeTrue(configuredDisc.isPresent(), "Sonic CD recording round trip requires a USA disc");
        Path disc = configuredDisc.orElseThrow();
        String originalDisc = System.getProperty(CdHostedMedia.DISC_PATH_PROPERTY);
        String originalRoot = System.getProperty(CdHostedMedia.MEDIA_ROOT_PROPERTY);
        EngineContext originalServices = EngineServices.current();
        var input = new InputHandler();
        Engine engine = null;
        try {
            System.clearProperty(CdHostedMedia.MEDIA_ROOT_PROPERTY);
            System.setProperty(CdHostedMedia.DISC_PATH_PROPERTY, disc.toString());
            engine = boot(input);
            int zone = SonicCdZoneRegistry.zoneIndex(STAGE);
            int act = SonicCdZoneRegistry.actIndex(STAGE);
            GameServices.level().loadZoneAndAct(zone, act);
            engine.getGameLoop().setGameMode(GameMode.LEVEL);
            var startingWorld = SessionManager.getCurrentWorldSession();
            var launcher = engine.getGameLoop().userRecordingSessionLauncher;
            launcher.beginRecordingFromCurrentLevel();
            assertNotSame(startingWorld, SessionManager.getCurrentWorldSession());
            assertStage();

            Bk2FrameInput previous = null;
            for (int i = 0; i < FRAMES; i++) {
                // Right, then Right+A, then neutral to exercise input replay and its edges.
                int buttons = i < 30 ? 0x08 : 0;
                if (i >= 16 && i < 21) buttons |= 0x40;
                var row = new Bk2FrameInput(i, buttons, 0, false, "");
                input.setLogicalOverride(RecordedInputSnapshots.fromBk2(row, previous));
                previous = row;
                engine.advanceFrame();
            }
            launcher.stopActiveRecording(UserRecordingStopReason.USER_STOPPED);

            var entry = browserEntry();
            assertEquals("scd", entry.gameId());
            assertEquals(FRAMES, entry.recording().frameCount());
            var manifest = entry.recording().manifest();
            assertEquals(act, manifest.launchContext().act());
            var routeIdentity = RomIdentity.ofFile("scd", disc);
            assertEquals(new HostedMediaIdentity(routeIdentity.game(), routeIdentity.crc32(), routeIdentity.sha1()),
                    manifest.launchContext().hostedMediaIdentity());

            engine.closeConfiguredHeadlessSession();
            engine = boot(input);
            var playbackEngine = engine;
            var playback = new PlaybackLauncher(engine.getGameLoop().userRecordingSessionLauncher::beginPlayback,
                    trace -> fail("recording was routed to native trace playback"), () -> false, () -> false);
            var options = UserRecordingPlaybackOptions.defaults(FRAMES);

            var before = SessionManager.getCurrentWorldSession();
            System.setProperty(CdHostedMedia.DISC_PATH_PROPERTY, workspace.resolve("missing.chd").toString());
            assertThrows(UncheckedIOException.class,
                    () -> playback.launch(new PlaybackRequest.Recording(entry, options)));
            Path wrong = Files.writeString(workspace.resolve("wrong.chd"), "not a disc");
            System.setProperty(CdHostedMedia.DISC_PATH_PROPERTY, wrong.toString());
            assertThrows(UncheckedIOException.class,
                    () -> playback.launch(new PlaybackRequest.Recording(entry, options)));
            System.setProperty(CdHostedMedia.DISC_PATH_PROPERTY, disc.toString());

            rewriteEntry(entry.path(), "OpenGGF/manifest.json", text -> {
                var root = (ObjectNode) JSON.readTree(text);
                var identity = (ObjectNode) root.path("launchContext").path("hostedMediaIdentity");
                identity.put("crc32", identity.path("crc32").longValue() ^ 1L);
                return JSON.writeValueAsString(root);
            });
            try {
                var mismatchEntry = browserEntry();
                var failure = assertThrows(UncheckedIOException.class,
                        () -> playback.launch(new PlaybackRequest.Recording(mismatchEntry, options)));
                assertTrue(failure.getMessage().contains("does not match"));
            } finally {
                rewriteEntry(entry.path(), "OpenGGF/manifest.json", text -> {
                    var root = (ObjectNode) JSON.readTree(text);
                    ((ObjectNode) root.path("launchContext").path("hostedMediaIdentity"))
                            .put("crc32", manifest.launchContext().hostedMediaIdentity().crc32());
                    return JSON.writeValueAsString(root);
                });
            }
            assertSame(before, SessionManager.getCurrentWorldSession());
            assertFalse(GameServices.playbackDebug().isDriving(GameMode.LEVEL));
            var replay = playbackEngine.getGameLoop().userRecordingSessionLauncher;
            assertEquals(UserRecordingPlaybackState.STOPPED, replay.currentPlaybackState());
            assertNull(replay.currentPlaybackVerificationResult());

            assertTrue(playback.launch(new PlaybackRequest.Recording(browserEntry(), options)));
            assertStage();
            advancePlayback(playbackEngine);
            var result = replay.currentPlaybackVerificationResult();
            assertTrue(result.clean(), result::status);
            assertEquals(FRAMES, result.comparedFrames());
            replay.endPlaybackSession();
            playbackEngine.getGameLoop().toggleUserPause();

            rewriteEntry(entry.path(), "OpenGGF/desync-lite.jsonl", text -> {
                String[] rows = text.split("\n");
                ObjectNode row = (ObjectNode) JSON.readTree(rows[MISMATCH_FRAME]);
                row.put("p1CentreX", row.path("p1CentreX").intValue() + 1);
                rows[MISMATCH_FRAME] = JSON.writeValueAsString(row);
                return String.join("\n", rows) + "\n";
            });
            assertTrue(playback.launch(new PlaybackRequest.Recording(browserEntry(), options)));
            advancePlayback(playbackEngine);
            var mismatch = replay.currentPlaybackVerificationResult();
            assertFalse(mismatch.clean());
            assertEquals(MISMATCH_FRAME, mismatch.firstMismatchFrame());
            assertEquals("p1CentreX", mismatch.firstMismatchField());
            assertEquals(UserRecordingPlaybackState.PAUSED_ON_DESYNC, replay.currentPlaybackState());
            var playbackDebug = GameServices.playbackDebug();
            assertTrue(playbackDebug.isDriving(GameMode.LEVEL));

            playbackEngine.closeConfiguredHeadlessSession();
            assertFalse(playbackDebug.isDriving(GameMode.LEVEL),
                    "A closed headless session must release playback input");
            assertEquals(UserRecordingPlaybackState.STOPPED, replay.currentPlaybackState());
        } finally {
            try {
                if (engine != null) {
                    try {
                        // The desync case leaves playback paused with live input ownership.
                        engine.getGameLoop().userRecordingSessionLauncher.endPlaybackSession();
                    } finally {
                        engine.closeConfiguredHeadlessSession();
                    }
                }
            } finally {
                restoreProperty(CdHostedMedia.DISC_PATH_PROPERTY, originalDisc);
                restoreProperty(CdHostedMedia.MEDIA_ROOT_PROPERTY, originalRoot);
                EngineServices.configure(originalServices);
                Engine.clearGlobalInstance();
                ModSubsystem.clearProcess();
                TestEnvironment.resetAll();
            }
        }
    }

    private Engine boot(InputHandler input) {
        TestEnvironment.resetAll();
        ModSubsystem.clearProcess();
        var shared = EngineServices.current();
        var config = SonicConfigurationService.createStandalone(workspace);
        var graphics = new GraphicsManager();
        graphics.initHeadless();
        var backend = new NullAudioBackend();
        shared.audio().setBackend(backend);
        var services = new EngineContext(config, graphics, shared.audio(), shared.roms(), shared.profiler(),
                shared.debugOverlay(), shared.playbackDebug(), shared.romDetection(), shared.crossGameFeatures());
        EngineServices.configure(services);
        config.setConfigValue(SonicConfiguration.DEFAULT_ROM, "scd");
        config.setConfigValue(SonicConfiguration.SHOW_LEGAL_DISCLAIMER_ON_STARTUP, false);
        config.setConfigValue(SonicConfiguration.MASTER_TITLE_SCREEN_ON_STARTUP, false);
        config.setConfigValue(SonicConfiguration.TITLE_SCREEN_ON_STARTUP, true);
        config.setConfigValue(SonicConfiguration.LEVEL_SELECT_ON_STARTUP, false);
        config.setConfigValue(SonicConfiguration.TEST_MODE_ENABLED, false);
        config.setConfigValue(SonicConfiguration.LOAD_TIME_SIMULATION, "FAST");
        input.setLogicalOverride(LogicalInputSnapshot.neutral());
        String originalDirectory = System.getProperty("user.dir");
        Engine engine;
        try {
            System.setProperty("user.dir", workspace.toString());
            engine = new Engine(services);
        } finally {
            restoreProperty("user.dir", originalDirectory);
        }
        try {
            engine.initializeConfiguredHeadlessSession(input, backend);
        } catch (RuntimeException | Error failure) {
            engine.closeConfiguredHeadlessSession();
            throw failure;
        }
        return engine;
    }

    private PlaybackEntry.Recording browserEntry() {
        var library = PlaybackLibrary.scan(workspace, null, null, AppVersion.identity());
        assertEquals(1, library.entries().size(), library::toString);
        var entry = assertInstanceOf(PlaybackEntry.Recording.class, library.entries().getFirst());
        assertTrue(entry.availability().ready(), () -> entry.availability().reason());
        return entry;
    }

    private static void assertStage() {
        var level = assertInstanceOf(CdLevel.class, GameServices.level().getCurrentLevel());
        assertEquals(STAGE, level.payload());
    }

    private static void advancePlayback(Engine engine) {
        for (int i = 0; i <= FRAMES && engine.getGameLoop().userRecordingSessionLauncher.currentPlaybackState()
                == UserRecordingPlaybackState.PLAYING; i++) {
            engine.advanceFrame();
        }
    }

    private void rewriteEntry(Path path, String name, ArchiveEdit change) throws IOException {
        Path replacement = Files.createTempFile(workspace, "edited-", ".bk2");
        try (var source = new ZipFile(path.toFile());
                var destination = new ZipOutputStream(Files.newOutputStream(replacement))) {
            for (var entry : source.stream().toList()) {
                destination.putNextEntry(new ZipEntry(entry.getName()));
                try (var bytes = source.getInputStream(entry)) {
                    if (name.equals(entry.getName())) {
                        String text = new String(bytes.readAllBytes(), StandardCharsets.UTF_8);
                        destination.write(change.apply(text).getBytes(StandardCharsets.UTF_8));
                    } else {
                        bytes.transferTo(destination);
                    }
                }
                destination.closeEntry();
            }
        }
        Files.move(replacement, path, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    @FunctionalInterface
    private interface ArchiveEdit {
        String apply(String text) throws IOException;
    }

    private static void restoreProperty(String key, String value) {
        if (value == null) System.clearProperty(key);
        else System.setProperty(key, value);
    }
}
