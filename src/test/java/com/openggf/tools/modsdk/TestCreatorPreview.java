package com.openggf.tools.modsdk;

import com.openggf.tools.modpack.ArtConverter;
import com.openggf.io.ModInputLimits;
import com.openggf.mods.PreparedTrack;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class TestCreatorPreview {
    @TempDir
    Path temp;

    @Test
    void audioPreviewWavValidInvalidChangedRecoversAndMatchesPackaging() throws Exception {
        Path root = temp.resolve("audio-root");
        Files.createDirectories(root.resolve("audio"));
        Path manifest = root.resolve("audio/audio-manifest.yaml");
        Path wavPath = root.resolve("audio/theme.wav");

        short[] samplesV1 = {1200, 2400, -3600, 4800, -1600, 800, 0, -400};
        Files.write(wavPath, wav16(8_000, 1, samplesV1));
        Files.writeString(manifest, audioManifest("audio/theme.wav", true, 0, 8), StandardCharsets.UTF_8);

        RecordingAudioOutput output = new RecordingAudioOutput(16_000);
        try (AudioPreviewSession session = new AudioPreviewSession("example", manifest, root,
                AudioPreviewSession.Selection.track("theme"), ModInputLimits.production(), output)) {
            AudioPreviewSession.ReloadOutcome first = session.reload();
            var updated1 = assertInstanceOf(AudioPreviewSession.ReloadOutcome.Updated.class, first);
            assertTrue(updated1.contentChanged());
            assertEquals(1, updated1.snapshot().generation());
            assertEquals(8_000, updated1.snapshot().sourceSampleRate());
            assertEquals(1, updated1.snapshot().channels());
            assertEquals(8, updated1.snapshot().sourceFrameCount());
            assertArrayEquals(samplesV1, updated1.snapshot().sourcePcm().copySamples());
            assertEquals(16_000, updated1.snapshot().playbackPcm().sampleRate());
            assertEquals(1, output.loadCount);
            assertTrue(output.isPlaying());

            // Compare preview output against the canonical AudioConverter packaging path.
            Path packagedV1 = temp.resolve("packaged-audio-v1");
            new AudioConverter().convert("example", manifest, root, packagedV1);
            assertArrayEquals(Files.readAllBytes(packagedV1.resolve("audio/audio-manifest.yaml")),
                    updated1.snapshot().canonicalManifest());
            assertArrayEquals(Files.readAllBytes(packagedV1.resolve("audio/theme.wav")),
                    updated1.snapshot().encodedBytes());

            // Incomplete/corrupt WAV write fails cleanly and retains last good samples and playback.
            Files.write(wavPath, new byte[]{1, 2, 3, 4});
            AudioPreviewSession.ReloadOutcome brokenWav = session.reload();
            var failed1 = assertInstanceOf(AudioPreviewSession.ReloadOutcome.Failed.class, brokenWav);
            assertTrue(failed1.retained().isPresent());
            assertEquals(1, failed1.retained().get().generation());
            assertArrayEquals(samplesV1, session.current().orElseThrow().sourcePcm().copySamples());
            assertEquals(1, output.loadCount);
            assertTrue(session.lastError().isPresent());

            // Point the manifest at a different recording before the editor has finished writing it.
            Path replacement = root.resolve("audio/replacement.wav");
            Files.writeString(manifest, audioManifest("audio/replacement.wav", true, 0, 8));
            assertInstanceOf(AudioPreviewSession.ReloadOutcome.Failed.class, session.reload());
            assertEquals(List.of(manifest, replacement), session.watchedFiles());
            assertEquals(wavPath, session.current().orElseThrow().sourceFile());

            // Out-of-range loop metadata also fails cleanly while retaining last good state.
            Files.write(wavPath, wav16(8_000, 1, samplesV1));
            Files.writeString(manifest, audioManifest("audio/theme.wav", true, 2, 99), StandardCharsets.UTF_8);
            var failed2 = assertInstanceOf(AudioPreviewSession.ReloadOutcome.Failed.class, session.reload());
            assertTrue(failed2.message().contains("Loop metadata"), failed2.message());
            assertArrayEquals(samplesV1, session.current().orElseThrow().sourcePcm().copySamples());
            assertEquals(1, output.loadCount);

            // Second valid edit with distinct waveform samples recovers and updates playback.
            short[] samplesV2 = {-14000, 16000, -18000, 20000, -12000, 9000, -6000, 3000};
            Files.write(wavPath, wav16(8_000, 1, samplesV2));
            Files.writeString(manifest, audioManifest("audio/theme.wav", true, 1, 8), StandardCharsets.UTF_8);
            var updated2 = assertInstanceOf(AudioPreviewSession.ReloadOutcome.Updated.class, session.reload());
            assertTrue(updated2.contentChanged());
            assertEquals(2, updated2.snapshot().generation());
            assertArrayEquals(samplesV2, updated2.snapshot().sourcePcm().copySamples());
            assertNotEquals(updated1.snapshot().pcmSha256(), updated2.snapshot().pcmSha256());
            assertEquals(2, output.loadCount);
            assertTrue(session.lastError().isEmpty());

            Path packagedV2 = temp.resolve("packaged-audio-v2");
            new AudioConverter().convert("example", manifest, root, packagedV2);
            assertArrayEquals(Files.readAllBytes(packagedV2.resolve("audio/theme.wav")),
                    updated2.snapshot().encodedBytes());
        }

        assertTrue(output.closed);
        assertFalse(output.isPlaying());
    }

    @Test
    void audioPreviewOggValidInvalidChangedSfxAndBounds() throws Exception {
        byte[] silenceOgg = readTestResource("/mods/audio-fixtures/generated-silence-8000-mono.ogg");
        byte[] themeOgg = readTestResource("/mods/sample-platformer-src/project/src/main/resources/audio/zone-theme.ogg");

        Path root = temp.resolve("ogg-root");
        Files.createDirectories(root.resolve("audio"));
        Path manifest = root.resolve("audio/audio-manifest.yaml");
        Path oggPath = root.resolve("audio/theme.ogg");
        Path sfxPath = root.resolve("audio/hit.wav");

        short[] sfxSamples = {5000, -5000, 2500, -2500};
        Files.write(oggPath, silenceOgg);
        Files.write(sfxPath, wav16(8_000, 1, sfxSamples));
        Files.writeString(manifest, """
                formatVersion: 1
                tracks:
                  - id: theme
                    assetPath: audio/theme.ogg
                    loop: true
                    loopStartFrame: 0
                    gain: 0.75
                    tempoEffects: false
                sfx:
                  - id: hit
                    assetPath: audio/hit.wav
                    gain: 1.0
                """, StandardCharsets.UTF_8);

        RecordingAudioOutput output = new RecordingAudioOutput(48_000);
        try (AudioPreviewSession session = new AudioPreviewSession("example", manifest, root,
                AudioPreviewSession.Selection.auto(), ModInputLimits.production(), output)) {
            var updated1 = assertInstanceOf(AudioPreviewSession.ReloadOutcome.Updated.class, session.reload());
            assertEquals(AudioPreviewSession.EntryKind.TRACK, updated1.snapshot().kind());
            assertEquals("theme", updated1.snapshot().entryId());
            short[] silencePcm = updated1.snapshot().sourcePcm().copySamples();
            assertTrue(silencePcm.length > 0);
            for (short sample : silencePcm) {
                assertEquals(0, sample);
            }

            // Corrupted Ogg fails cleanly and retains silence Ogg.
            Files.writeString(oggPath, "corrupted-ogg-bytes", StandardCharsets.UTF_8);
            var failed = assertInstanceOf(AudioPreviewSession.ReloadOutcome.Failed.class, session.reload());
            assertTrue(failed.retained().isPresent());
            assertEquals(updated1.snapshot().pcmSha256(), session.current().orElseThrow().pcmSha256());

            // Replaced with a second valid Ogg changes decoded PCM samples and matches packaging.
            Files.write(oggPath, themeOgg);
            var updated2 = assertInstanceOf(AudioPreviewSession.ReloadOutcome.Updated.class, session.reload());
            assertTrue(updated2.contentChanged());
            short[] themePcm = updated2.snapshot().sourcePcm().copySamples();
            assertTrue(hasNonZeroSample(themePcm), "second Ogg edit must decode non-zero audio samples");
            assertNotEquals(updated1.snapshot().pcmSha256(), updated2.snapshot().pcmSha256());

            Path packaged = temp.resolve("packaged-ogg");
            new AudioConverter().convert("example", manifest, root, packaged);
            assertArrayEquals(Files.readAllBytes(packaged.resolve("audio/theme.ogg")),
                    updated2.snapshot().encodedBytes());

            // Switch to SFX entry, replay, toggle loop, and stop cleanly.
            var sfxOutcome = assertInstanceOf(AudioPreviewSession.ReloadOutcome.Updated.class,
                    session.selectSfx("hit"));
            assertEquals(AudioPreviewSession.EntryKind.SFX, sfxOutcome.snapshot().kind());
            assertArrayEquals(sfxSamples, sfxOutcome.snapshot().sourcePcm().copySamples());
            assertFalse(sfxOutcome.snapshot().effectiveLoop());
            assertTrue(session.toggleLoop());
            assertTrue(session.current().orElseThrow().effectiveLoop());
            session.replay();
            assertEquals(1, output.replayCount);
            session.stopPlayback();
            assertFalse(output.isPlaying());
        }

        // Lowered ModInputLimits byte cap rejects oversized audio asset cleanly without throwing.
        ModInputLimits tight = ModInputLimits.loweringBuilder().maxAssetBytes(64).build();
        try (AudioPreviewSession bounded = new AudioPreviewSession("example", manifest, root,
                AudioPreviewSession.Selection.track("theme"), tight, AudioPreviewOutput.silent(48_000))) {
            var rejected = assertInstanceOf(AudioPreviewSession.ReloadOutcome.Failed.class, bounded.reload());
            assertTrue(rejected.message().contains("byte limit"), rejected.message());
            assertTrue(rejected.retained().isEmpty());
        }
    }

    @Test
    void spritePreviewGgfsValidInvalidChangedRecoversAndMatchesPackaging() throws Exception {
        Path png = temp.resolve("sample.png");
        Path sheet = temp.resolve("sample-sheet.yaml");
        Path previewOut = temp.resolve("preview.png");

        writeSolidBoxPng(png, 8, 8, 0xFF000000, 0xFFFFFFFF);
        Files.writeString(sheet, spriteManifest(), StandardCharsets.UTF_8);

        // Guard against overwriting source files.
        assertThrows(IllegalArgumentException.class, () -> new SpritePreviewSession(
                png, sheet, false, png, false, 4, ModInputLimits.production()));
        assertThrows(IllegalArgumentException.class, () -> new SpritePreviewSession(
                png, sheet, false, sheet, false, 4, ModInputLimits.production()));

        try (SpritePreviewSession session = new SpritePreviewSession(
                png, sheet, false, previewOut, false, 2, ModInputLimits.production())) {
            var updated1 = assertInstanceOf(SpritePreviewSession.ReloadOutcome.Updated.class, session.reload());
            assertTrue(updated1.contentChanged());
            assertEquals(1, updated1.snapshot().generation());
            assertFalse(updated1.snapshot().playable());
            assertEquals(1, updated1.snapshot().frameCount());
            assertEquals(1, updated1.snapshot().patternCount());
            var frame1 = updated1.snapshot().frames().getFirst();
            assertEquals(0x00000000, frame1.pixel(0, 0), "palette index 0 renders transparent");
            assertEquals(0xFFFFFFFF, frame1.pixel(2, 2), "palette index 1 renders white");
            assertTrue(Files.isRegularFile(previewOut));
            byte[] previewPngV1 = Files.readAllBytes(previewOut);
            PixelImage decodedContact1 = PngCodec.decode(previewPngV1);
            assertEquals(updated1.snapshot().contactSheet().getWidth(), decodedContact1.getWidth());

            // Encoded GGFS bytes match ArtConverter.convert exactly.
            Path packagedGgfs1 = temp.resolve("packaged-v1.ggfs");
            new ArtConverter().convert(png, sheet, packagedGgfs1);
            assertArrayEquals(Files.readAllBytes(packagedGgfs1), updated1.snapshot().encodedBytes());

            // Invalid off-palette color edit fails cleanly and retains last good pixels and preview PNG.
            writeSolidBoxPng(png, 8, 8, 0xFF000000, 0xFF123456);
            var failedOffPalette = assertInstanceOf(SpritePreviewSession.ReloadOutcome.Failed.class, session.reload());
            assertTrue(failedOffPalette.message().contains("#123456"), failedOffPalette.message());
            assertTrue(failedOffPalette.retained().isPresent());
            assertEquals(0xFFFFFFFF, session.current().orElseThrow().frames().getFirst().pixel(2, 2));
            assertArrayEquals(previewPngV1, Files.readAllBytes(previewOut));

            // Incomplete/truncated PNG write also retains last good state.
            Files.write(png, new byte[]{(byte) 0x89, 'P', 'N', 'G'});
            var failedTruncated = assertInstanceOf(SpritePreviewSession.ReloadOutcome.Failed.class, session.reload());
            assertTrue(failedTruncated.retained().isPresent());
            assertEquals(0xFFFFFFFF, session.current().orElseThrow().frames().getFirst().pixel(2, 2));
            assertArrayEquals(previewPngV1, Files.readAllBytes(previewOut));

            // Second valid edit changes rendered pixels to Genesis red (#FF0000) and matches packaging.
            writeSolidBoxPng(png, 8, 8, 0xFF000000, 0xFFFF0000);
            var updated2 = assertInstanceOf(SpritePreviewSession.ReloadOutcome.Updated.class, session.reload());
            assertTrue(updated2.contentChanged());
            assertEquals(2, updated2.snapshot().generation());
            assertEquals(0xFFFF0000, updated2.snapshot().frames().getFirst().pixel(2, 2));
            assertNotEquals(updated1.snapshot().pixelsSha256(), updated2.snapshot().pixelsSha256());
            assertFalse(java.util.Arrays.equals(previewPngV1, Files.readAllBytes(previewOut)));

            Path packagedGgfs2 = temp.resolve("packaged-v2.ggfs");
            new ArtConverter().convert(png, sheet, packagedGgfs2);
            assertArrayEquals(Files.readAllBytes(packagedGgfs2), updated2.snapshot().encodedBytes());
        }

        // Explicit --out preview file is preserved after close.
        assertTrue(Files.isRegularFile(previewOut));
    }

    @Test
    void previewBoundsTheRenderedGridAndRetainsTheLastGoodOutput() throws Exception {
        Path png = temp.resolve("sample.png");
        Path yaml = temp.resolve("sample-sheet.yaml");
        Path output = temp.resolve("preview.png");
        writeSolidBoxPng(png, 8, 8, 0xFF000000, 0xFFFFFFFF);
        Files.writeString(yaml, spriteManifest());
        var limits = ModInputLimits.loweringBuilder().maxImageWidth(235).maxImageHeight(65).build();
        try (var session = new SpritePreviewSession(png, yaml, false, output, false, 1, limits)) {
            assertInstanceOf(SpritePreviewSession.ReloadOutcome.Updated.class, session.reload());
            byte[] good = Files.readAllBytes(output);
            assertThrows(IllegalArgumentException.class, () -> session.setScale(8));
            assertEquals(1, session.current().orElseThrow().scale());
            String wide = spriteManifest().replace("xOffset: -4", "xOffset: -120");
            String secondPiece = wide.substring(wide.indexOf("      - sourceX:")).replace("xOffset: -120", "xOffset: 120");
            Files.writeString(yaml, wide + secondPiece);
            var failed = assertInstanceOf(SpritePreviewSession.ReloadOutcome.Failed.class, session.reload());
            assertTrue(failed.message().contains("exceeds image limits"), failed::message);
            assertArrayEquals(good, Files.readAllBytes(output));
            Files.writeString(yaml, spriteManifest());
            assertInstanceOf(SpritePreviewSession.ReloadOutcome.Updated.class, session.reload());
        }
        assertThrows(IllegalArgumentException.class, () -> new SpritePreviewSession(
                png, yaml, false, output, false, 1, limits), "a new session must not replace existing files");

        var diagnostic = new ByteArrayOutputStream();
        assertEquals(1, CreatorPreview.run(new String[] {"sprite", "--image", png.toString(),
                "--sheet", yaml.toString(), "--once", "--frame", "8"}, new PrintStream(diagnostic)));
        assertTrue(diagnostic.toString(StandardCharsets.UTF_8).contains("Frame 8 is out of range"));
    }

    @Test
    void playableSpritePreviewGgfpValidInvalidChangedMatchesPackagingAndDeletesManagedTemp() throws Exception {
        Path png = temp.resolve("runner.png");
        Path sheet = temp.resolve("runner-sheet.yaml");
        Path managedTemp = Files.createTempFile(temp, "managed-preview-", ".png");

        writeTwoFramePlayablePng(png, 0xFFFFFFFF, 0xFFFF0000);
        Files.writeString(sheet, playableManifest(true), StandardCharsets.UTF_8);

        try (SpritePreviewSession session = new SpritePreviewSession(
                png, sheet, true, managedTemp, true, 2, ModInputLimits.production())) {
            var updated1 = assertInstanceOf(SpritePreviewSession.ReloadOutcome.Updated.class, session.reload());
            assertTrue(updated1.snapshot().playable());
            assertEquals(2, updated1.snapshot().frameCount());
            assertEquals(2, updated1.snapshot().bankSize());
            assertTrue(updated1.snapshot().animations().containsKey("WAIT"));
            assertTrue(updated1.snapshot().animations().containsKey("WALK"));
            assertEquals(0xFFFFFFFF, updated1.snapshot().frames().get(0).pixel(2, 2));
            assertEquals(0xFFFF0000, updated1.snapshot().frames().get(1).pixel(2, 2));
            assertTrue(Files.isRegularFile(managedTemp));

            Path packagedV1 = temp.resolve("runner-v1.ggfp");
            new PlayableArtConverter().convert(png, sheet, packagedV1);
            assertArrayEquals(Files.readAllBytes(packagedV1), updated1.snapshot().encodedBytes());

            // Missing required WAIT animation fails cleanly and retains last good playable preview.
            Files.writeString(sheet, playableManifest(false), StandardCharsets.UTF_8);
            var failed = assertInstanceOf(SpritePreviewSession.ReloadOutcome.Failed.class, session.reload());
            assertTrue(failed.message().contains("WAIT"), failed.message());
            assertEquals(0xFFFF0000, session.current().orElseThrow().frames().get(1).pixel(2, 2));

            // Repaired manifest + edited second frame pixel color (#00DB00 Genesis green) recovers.
            writeTwoFramePlayablePng(png, 0xFFFFFFFF, 0xFF00DB00);
            Files.writeString(sheet, playableManifest(true), StandardCharsets.UTF_8);
            var updated2 = assertInstanceOf(SpritePreviewSession.ReloadOutcome.Updated.class, session.reload());
            assertTrue(updated2.contentChanged());
            assertEquals(0xFF00DB00, updated2.snapshot().frames().get(1).pixel(2, 2));
            assertNotEquals(updated1.snapshot().pixelsSha256(), updated2.snapshot().pixelsSha256());

            Path packagedV2 = temp.resolve("runner-v2.ggfp");
            new PlayableArtConverter().convert(png, sheet, packagedV2);
            assertArrayEquals(Files.readAllBytes(packagedV2), updated2.snapshot().encodedBytes());
        }

        assertFalse(Files.exists(managedTemp), "managed temporary preview PNG must be removed on close");
    }

    @Test
    void spritePreviewFollowsANewFolderAndNoticesSubsequentEdits() throws Exception {
        Path image = temp.resolve("new/art/sample.png");
        Path incoming = Files.createDirectories(temp.resolve("incoming/art"));
        writeSolidBoxPng(incoming.resolve("sample.png"), 8, 8, 0xFF000000, 0xFFFFFFFF);
        Path sheet = Files.writeString(temp.resolve("sheet.yaml"), spriteManifest());
        var first = new CompletableFuture<Void>();
        var second = new CompletableFuture<Void>();
        var log = new ByteArrayOutputStream() {
            @Override public synchronized void flush() {
                String text = toString(StandardCharsets.UTF_8);
                if (text.contains("RELOADED gen=1")) first.complete(null);
                if (text.contains("RELOADED gen=2")) second.complete(null);
            }
        };
        // The interactive prompt opens after watcher registration. Edit only after each reload completes.
        try (var input = new BufferedReader(new StringReader("")) {
            @Override public String readLine() throws IOException {
                Files.move(incoming.getParent(), temp.resolve("new"));
                first.orTimeout(5, TimeUnit.SECONDS).join();
                writeSolidBoxPng(image, 8, 8, 0xFF000000, 0xFFFF0000);
                second.orTimeout(5, TimeUnit.SECONDS).join();
                return "q";
            }
        }) {
            assertEquals(0, CreatorPreview.run(new String[]{"sprite", "--image", image.toString(),
                            "--sheet", sheet.toString()}, new PrintStream(log, true, StandardCharsets.UTF_8),
                    input, warnings -> { throw new AssertionError(); }, ModInputLimits.production(), 25L));
        }
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    void watcherSeesBothSpriteInputsWhenDirectoryAliasesShareAWatchKey() throws Exception {
        Path art = Files.createDirectory(temp.resolve("art"));
        Path alias = Files.createSymbolicLink(temp.resolve("linked-art"), art);
        Path image = alias.resolve("sample.png");
        Path sheet = art.resolve("sheet.yaml");
        var changes = new LinkedBlockingQueue<Boolean>();
        try (var watcher = new PreviewFileWatcher(List.of(image, sheet), 25L, ignored -> changes.add(true))) {
            writeSolidBoxPng(image, 8, 8, 0xFF000000, 0xFFFF0000);
            assertEquals(true, changes.poll(5, TimeUnit.SECONDS), "linked image directory");
            Files.writeString(sheet, spriteManifest());
            assertEquals(true, changes.poll(5, TimeUnit.SECONDS), "direct sheet directory");
        }
    }

    @Test
    void fileWatcherTriggersInPlaceReloadAndClosesCleanly() throws Exception {
        Path png = temp.resolve("watched.png");
        Path sheet = temp.resolve("watched-sheet.yaml");
        writeSolidBoxPng(png, 8, 8, 0xFF000000, 0xFFFFFFFF);
        Files.writeString(sheet, spriteManifest(), StandardCharsets.UTF_8);

        CountDownLatch reloaded = new CountDownLatch(1);
        AtomicReference<Integer> observedPixel = new AtomicReference<>();

        try (SpritePreviewSession session = new SpritePreviewSession(
                png, sheet, false, null, false, 1, ModInputLimits.production())) {
            assertInstanceOf(SpritePreviewSession.ReloadOutcome.Updated.class, session.reload());
            assertEquals(0xFFFFFFFF, session.current().orElseThrow().frames().getFirst().pixel(2, 2));

            try (PreviewFileWatcher watcher = new PreviewFileWatcher(session.watchedFiles(), 25L, ignored -> {
                var outcome = session.reload();
                if (outcome instanceof SpritePreviewSession.ReloadOutcome.Updated updated
                        && updated.snapshot().frames().getFirst().pixel(2, 2) == 0xFFFF0000) {
                    observedPixel.set(updated.snapshot().frames().getFirst().pixel(2, 2));
                    reloaded.countDown();
                }
            })) {
                writeSolidBoxPng(png, 8, 8, 0xFF000000, 0xFFFF0000);
                assertTrue(reloaded.await(5, TimeUnit.SECONDS), "file watcher should trigger reload after save");
                assertEquals(0xFFFF0000, observedPixel.get());
                watcher.close();
                assertTrue(watcher.isClosed());
            }
        }
    }

    @Test
    void cliPreviewsScaffoldedStartersInteractivelyAndLeavesDevelopmentSnapshotsUntouched() throws Exception {
        Path musicProject = new ProjectScaffolder().scaffold(
                temp.resolve("my-music"), "my-music", "example.mymusic", "music");
        Path reskinProject = new ProjectScaffolder().scaffold(
                temp.resolve("my-reskin"), "my-reskin", "example.myreskin", "reskin");

        // Create a synthetic development snapshot directory to prove preview never touches it.
        Path devClasses = musicProject.resolve("target/classes");
        Files.createDirectories(devClasses);
        Path devMarker = devClasses.resolve("snapshot-sentinel.txt");
        Files.writeString(devMarker, "unchanged-snapshot", StandardCharsets.UTF_8);

        ByteArrayOutputStream musicOut = new ByteArrayOutputStream();
        int musicExit = CreatorPreview.run(
                new String[]{"audio", "--project", musicProject.toString(), "--once"},
                new PrintStream(musicOut, true, StandardCharsets.UTF_8));
        assertEquals(0, musicExit, musicOut.toString(StandardCharsets.UTF_8));
        assertTrue(musicOut.toString(StandardCharsets.UTF_8).contains("LOADED gen=1 track=my-music:theme"),
                musicOut.toString(StandardCharsets.UTF_8));
        assertEquals("unchanged-snapshot", Files.readString(devMarker));

        // Interactive headless audio session with scripted commands (no audio device opened).
        ByteArrayOutputStream interactiveAudio = new ByteArrayOutputStream();
        int interactiveAudioExit = CreatorPreview.run(
                new String[]{"audio", "--project", musicProject.toString(), "--no-watch", "--no-audio"},
                new PrintStream(interactiveAudio, true, StandardCharsets.UTF_8),
                new BufferedReader(new StringReader("list\nl\np\nr\ns\nq\n")),
                warnings -> { throw new AssertionError("audio device must not open when --no-audio is set"); },
                ModInputLimits.production(), 25L);
        assertEquals(0, interactiveAudioExit);
        String audioLog = interactiveAudio.toString(StandardCharsets.UTF_8);
        assertTrue(audioLog.contains("Tracks: theme"), audioLog);
        assertTrue(audioLog.contains("LOOP off"), audioLog);
        assertTrue(audioLog.contains("REPLAY theme"), audioLog);
        assertTrue(audioLog.contains("STOPPED"), audioLog);

        // Reskin starter interactive sprite preview with ANSI draw and scale change.
        ByteArrayOutputStream interactiveSprite = new ByteArrayOutputStream();
        Path reskinPreview = temp.resolve("reskin-preview.png");
        int spriteExit = CreatorPreview.run(
                new String[]{"sprite", "--project", reskinProject.toString(),
                        "--out", reskinPreview.toString(), "--no-watch"},
                new PrintStream(interactiveSprite, true, StandardCharsets.UTF_8),
                new BufferedReader(new StringReader("d\nf 2\ns 2\nr\nq\n")),
                warnings -> AudioPreviewOutput.silent(48_000),
                ModInputLimits.production(), 25L);
        assertEquals(0, spriteExit);
        String spriteLog = interactiveSprite.toString(StandardCharsets.UTF_8);
        assertTrue(spriteLog.contains("LOADED gen=1 format=GGFS"), spriteLog);
        assertTrue(spriteLog.contains("frames=6"), spriteLog);
        assertTrue(spriteLog.contains("\u2580"), "draw command should emit ANSI half-block preview");
        assertTrue(spriteLog.contains("SCALE 2"), spriteLog);
        assertTrue(Files.isRegularFile(reskinPreview));
        assertFalse(Files.exists(reskinProject.resolve("target")),
                "preview must not build or create target/ outputs inside the creator project");
    }

    private static boolean hasNonZeroSample(short[] samples) {
        for (short sample : samples) {
            if (sample != 0) {
                return true;
            }
        }
        return false;
    }

    private static byte[] readTestResource(String resourcePath) throws IOException {
        try (InputStream stream = TestCreatorPreview.class.getResourceAsStream(resourcePath)) {
            Objects.requireNonNull(stream, "Missing test resource: " + resourcePath);
            return stream.readAllBytes();
        }
    }

    private static String audioManifest(String assetPath, boolean loop, long start, long end) {
        return """
                formatVersion: 1
                tracks:
                  - id: theme
                    assetPath: %s
                    loop: %s
                    loopStartFrame: %d
                    loopEndFrame: %d
                    gain: 0.5
                    tempoEffects: true
                sfx: []
                """.formatted(assetPath, loop, start, end);
    }

    private static byte[] wav16(int sampleRate, int channels, short[] samples) {
        int dataBytes = samples.length * Short.BYTES;
        int blockAlign = channels * Short.BYTES;
        int byteRate = sampleRate * blockAlign;
        ByteBuffer buffer = ByteBuffer.allocate(44 + dataBytes).order(ByteOrder.LITTLE_ENDIAN);
        buffer.put("RIFF".getBytes(StandardCharsets.US_ASCII))
                .putInt(36 + dataBytes)
                .put("WAVEfmt ".getBytes(StandardCharsets.US_ASCII))
                .putInt(16)
                .putShort((short) 1)
                .putShort((short) channels)
                .putInt(sampleRate)
                .putInt(byteRate)
                .putShort((short) blockAlign)
                .putShort((short) 16)
                .put("data".getBytes(StandardCharsets.US_ASCII))
                .putInt(dataBytes);
        for (short sample : samples) {
            buffer.putShort(sample);
        }
        return buffer.array();
    }

    private static void writeSolidBoxPng(Path path, int width, int height, int bgArgb, int fgArgb) throws IOException {
        PixelImage image = PixelImage.blank(width, height);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                boolean inner = x >= 1 && x < width - 1 && y >= 1 && y < height - 1;
                image.setRGB(x, y, inner ? fgArgb : bgArgb);
            }
        }
        PngCodec.write(path, image);
    }

    private static void writeTwoFramePlayablePng(Path path, int frame0Color, int frame1Color) throws IOException {
        PixelImage image = PixelImage.blank(16, 8);
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                boolean inner = x >= 1 && x <= 6 && y >= 1 && y <= 6;
                image.setRGB(x, y, inner ? frame0Color : 0xFF000000);
                image.setRGB(8 + x, y, inner ? frame1Color : 0xFF000000);
            }
        }
        PngCodec.write(path, image);
    }

    private static String spriteManifest() {
        return """
                formatVersion: 1
                paletteLine: 0
                palette: ["#000000", "#FFFFFF", "#FF0000", "#00DB00", "#0000FF", "#FFB600", "#000000", "#000000", "#000000", "#000000", "#000000", "#000000", "#000000", "#000000", "#000000", "#000000"]
                frames:
                  - delay: 5
                    pieces:
                      - sourceX: 0
                        sourceY: 0
                        widthPixels: 8
                        heightPixels: 8
                        xOffset: -4
                        yOffset: -4
                        hFlip: false
                        vFlip: false
                        paletteIndex: 0
                        priority: false
                """;
    }

    private static String playableManifest(boolean includeWait) {
        String waitLine = includeWait
                ? "  WAIT: { frames: [0, 1], durations: [4, 4], end: loop }\n"
                : "";
        return spriteManifest() + """
                  - delay: 6
                    pieces:
                      - sourceX: 8
                        sourceY: 0
                        widthPixels: 8
                        heightPixels: 8
                        xOffset: -4
                        yOffset: -4
                        hFlip: false
                        vFlip: false
                        paletteIndex: 0
                        priority: false
                animations:
                """ + waitLine
                + "  WALK: { frames: [0, 1], speedDriven: true, end: loop, slopes: [[0, 1], [1, 0], [0, 0], [1, 1]] }\n";
    }

    private static final class RecordingAudioOutput implements AudioPreviewOutput {
        private final int sampleRate;
        int loadCount;
        int replayCount;
        boolean playing;
        boolean closed;
        PreparedTrack lastTrack;

        RecordingAudioOutput(int sampleRate) {
            this.sampleRate = sampleRate;
        }

        @Override public int sampleRate() { return sampleRate; }

        @Override
        public void loadAndPlay(PreparedTrack track) {
            assertFalse(closed, "output must be open");
            assertEquals(sampleRate, track.pcm().sampleRate());
            lastTrack = track;
            loadCount++;
            playing = true;
        }

        @Override
        public void replay() {
            assertFalse(closed, "output must be open");
            replayCount++;
            playing = lastTrack != null;
        }

        @Override
        public void stop() {
            playing = false;
        }

        @Override
        public boolean isPlaying() {
            return !closed && playing;
        }

        @Override
        public void close() {
            closed = true;
            playing = false;
        }
    }
}
