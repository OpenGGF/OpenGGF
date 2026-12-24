package com.openggf;

import com.openggf.audio.AudioManager;
import com.openggf.audio.StreamedMusicPort;
import com.openggf.catalog.StockGameCatalog;
import com.openggf.editor.persistence.FullLevelExporter;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectMedia;
import com.openggf.i18n.UiMessages;
import com.openggf.io.DirectoryAccess;
import com.openggf.io.ModAssetRoot;
import com.openggf.io.ModInputLimits;
import com.openggf.io.SnapshotModAssetRoot;
import com.openggf.mods.EffectiveModCatalog;
import com.openggf.mods.ModAudioPreparer;
import com.openggf.mods.ModAudioTrack;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.ModFinding;
import com.openggf.mods.ModManifest;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.ModStateSaveResult;
import com.openggf.mods.ModTrackRegistry;
import com.openggf.mods.ModType;
import com.openggf.mods.PreparedAudioSession;
import com.openggf.mods.PreparedModMusic;
import com.openggf.mods.SemanticVersion;
import com.openggf.mods.TrackKey;
import com.openggf.mods.VersionRange;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.OptionalLong;

/**
 * Prepares custom WAV/OGG tracks owned by an open editor project through the production
 * {@link ModAudioPreparer} and {@link PreparedModMusic} pipeline so instant playtests and
 * level-music previews hear the exact same decoded audio as exported mod JARs.
 */
public final class EditorProjectMusicPlayer {
    public static final String PREVIEW_TRACK_NAME = "preview";
    public static final StreamedMusicPort.TrackRef PREVIEW_TRACK =
            new StreamedMusicPort.TrackRef(EditorProjectMedia.PROJECT_MUSIC_OWNER, PREVIEW_TRACK_NAME);

    private EditorProjectMusicPlayer() { }

    /**
     * Decodes and resamples every custom track attached to {@code document} into an immutable
     * {@link SessionExternalContentView} keyed under {@code project:<localName>}.
     */
    public static SessionExternalContentView prepareForProject(EditorProjectDocument document,
                                                               String gameCode,
                                                               int outputRate) throws IOException {
        Objects.requireNonNull(document, "document");
        List<EditorProjectMedia.CustomTrack> tracks = document.media().tracks();
        boolean expectsProjectTrack = document.metadata().music() instanceof FullLevelExporter.ExportMusic.Track track
                && EditorProjectMedia.PROJECT_MUSIC_OWNER.equals(track.owner());
        if (tracks.isEmpty()) {
            if (expectsProjectTrack) {
                var selected = (FullLevelExporter.ExportMusic.Track) document.metadata().music();
                throw new IOException(UiMessages.text("share.music.missing_file",
                        Map.of("path", selected.localName())));
            }
            return SessionExternalContentView.EMPTY;
        }
        if (document.path() == null) {
            throw new IOException(UiMessages.text("share.music.save_first"));
        }
        Path projectDir = document.path().toAbsolutePath().normalize().getParent();
        if (projectDir == null || !Files.isDirectory(projectDir)) {
            throw new IOException(UiMessages.text("share.music.save_first"));
        }

        List<StagedTrack> staged = new ArrayList<>(tracks.size());
        for (EditorProjectMedia.CustomTrack track : tracks) {
            Path source = projectDir.resolve(track.assetPath()).toAbsolutePath().normalize();
            if (!source.startsWith(projectDir) || Files.isSymbolicLink(source)
                    || !Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException(UiMessages.text("share.music.missing_file",
                        Map.of("path", track.assetPath())));
            }
            String ext = audioExtension(track.assetPath());
            String stagedPath = "audio/" + track.localName() + ext;
            staged.add(new StagedTrack(source, new ModAudioTrack(
                    new TrackKey(EditorProjectMedia.PROJECT_MUSIC_OWNER, track.localName()),
                    stagedPath,
                    track.loop(),
                    track.loopStartFrame(),
                    track.loopEndFrame(),
                    track.gain(),
                    track.tempoEffects())));
        }
        return prepareStaged(staged, gameCode, outputRate);
    }

    /** Prepares one local WAV/OGG file for instant preview under {@link #PREVIEW_TRACK}. */
    public static SessionExternalContentView prepareSinglePreview(Path audioFile,
                                                                  boolean loop,
                                                                  String gameCode,
                                                                  int outputRate) throws IOException {
        Path normalized = Objects.requireNonNull(audioFile, "audioFile").toAbsolutePath().normalize();
        if (Files.isSymbolicLink(normalized) || !Files.isRegularFile(normalized, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException(UiMessages.text("share.music.missing_file",
                    Map.of("path", normalized.toString())));
        }
        String fileName = normalized.getFileName() == null ? "" : normalized.getFileName().toString();
        String ext = audioExtension(fileName);
        var track = new ModAudioTrack(
                new TrackKey(EditorProjectMedia.PROJECT_MUSIC_OWNER, PREVIEW_TRACK_NAME),
                "audio/" + PREVIEW_TRACK_NAME + ext,
                loop, 0L, OptionalLong.empty(), 1.0f, false);
        return prepareStaged(List.of(new StagedTrack(normalized, track)), gameCode, outputRate);
    }

    /** Installs custom tracks for an editor playtest if the project declares any. Returns true if installed. */
    public static boolean installForPlaytest(AudioManager audio,
                                             EditorProjectDocument document,
                                             String gameCode) throws IOException {
        Objects.requireNonNull(audio, "audio");
        Objects.requireNonNull(document, "document");
        if (document.media().tracks().isEmpty()
                && !(document.metadata().music() instanceof FullLevelExporter.ExportMusic.Track track
                && EditorProjectMedia.PROJECT_MUSIC_OWNER.equals(track.owner()))) {
            return false;
        }
        SessionExternalContentView view = prepareForProject(document, gameCode, audio.outputSampleRate());
        if (view == SessionExternalContentView.EMPTY) {
            return false;
        }
        audio.installStreamedMusicPort(view.streamedMusicPort());
        return true;
    }

    /** Stops and releases any editor playtest or preview streamed-music port. */
    public static void clearAudio(AudioManager audio) {
        if (audio == null) return;
        audio.stopMusic();
        audio.resetStreamedMusicPort();
    }

    /** Previews one stock music track on the active audio manager. */
    public static void previewStock(AudioManager audio, int engineId) {
        if (audio == null) return;
        audio.resetStreamedMusicPort();
        audio.playMusic(engineId);
    }

    /** Previews one custom WAV/OGG track file on the active audio manager. */
    public static void previewFile(AudioManager audio, Path file, boolean loop, String gameCode) throws IOException {
        if (audio == null) return;
        SessionExternalContentView view = prepareSinglePreview(file, loop, gameCode, audio.outputSampleRate());
        audio.installStreamedMusicPort(view.streamedMusicPort());
        audio.playNamespacedMusic(PREVIEW_TRACK);
    }

    private static SessionExternalContentView prepareStaged(List<StagedTrack> tracks,
                                                            String gameCode,
                                                            int outputRate) throws IOException {
        ModInputLimits limits = ModInputLimits.production();
        String baseGame = normalizedBaseGame(gameCode);
        Path staging = Files.createTempDirectory("openggf-project-music-").toAbsolutePath().normalize();
        try {
            Path audioDir = staging.resolve("audio");
            Files.createDirectories(audioDir);
            List<ModAudioTrack> declared = new ArrayList<>(tracks.size());
            for (StagedTrack item : tracks) {
                Path target = staging.resolve(item.track().assetPath());
                Files.createDirectories(target.getParent());
                Files.copy(item.source(), target, StandardCopyOption.REPLACE_EXISTING);
                declared.add(item.track());
            }

            try (SnapshotModAssetRoot snapshot = ModAssetRoot.snapshotDirectory(
                    staging.getParent(), staging, limits, DirectoryAccess.DEVELOPMENT)) {
                var manifest = new ModManifest(
                        1,
                        EditorProjectMedia.PROJECT_MUSIC_OWNER,
                        "Editor Project Music",
                        SemanticVersion.parse("1.0.0"),
                        List.of("Creator"),
                        "Editor project custom music",
                        VersionRange.parse(com.openggf.mods.ModApiVersion.CURRENT.toString()),
                        ModType.PATCH,
                        baseGame,
                        null,
                        List.of(),
                        Map.of(),
                        Map.of(),
                        null,
                        OptionalInt.empty());
                var descriptor = new ModDescriptor(
                        staging, manifest, snapshot.immutableSha256(), false, List.of(), snapshot);
                var effective = new EffectiveModCatalog(List.of(descriptor));
                var registry = new ModTrackRegistry(declared);
                var findingStore = new ModRuntimeFindingStore();
                var preparer = new ModAudioPreparer(
                        staging.getParent(), limits, findingStore,
                        ignored -> new ModStateSaveResult.Saved());
                PreparedAudioSession session = preparer.prepare(effective, registry, outputRate);
                if (!session.failedOwners().isEmpty()) {
                    String reason = session.findings().stream()
                            .map(ModFinding::message)
                            .findFirst()
                            .orElse("Audio preparation failed");
                    session.close();
                    throw new IOException(reason);
                }
                PreparedModMusic music;
                try {
                    music = PreparedModMusic.build(effective, registry, session, outputRate);
                } catch (RuntimeException failure) {
                    session.close();
                    throw failure;
                }
                return SessionExternalContentView.fromPreparedMusic(music, baseGame);
            }
        } finally {
            deleteRecursively(staging);
        }
    }

    private static String audioExtension(String path) throws IOException {
        String lower = path.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".wav")) return ".wav";
        if (lower.endsWith(".ogg")) return ".ogg";
        throw new IOException(UiMessages.text("share.music.unsupported_format"));
    }

    private static String normalizedBaseGame(String gameCode) {
        if (gameCode != null && StockGameCatalog.isStockCode(gameCode)) {
            return gameCode;
        }
        return "s2";
    }

    private static void deleteRecursively(Path root) {
        if (root == null || !Files.exists(root)) return;
        try (var walk = Files.walk(root)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try { Files.deleteIfExists(path); } catch (IOException ignored) { }
            });
        } catch (IOException ignored) { }
    }

    private record StagedTrack(Path source, ModAudioTrack track) { }
}
