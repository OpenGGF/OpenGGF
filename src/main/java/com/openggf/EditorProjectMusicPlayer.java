package com.openggf;

import com.openggf.audio.AudioManager;
import com.openggf.audio.StreamedMusicPort;
import com.openggf.catalog.StockGameCatalog;
import com.openggf.editor.persistence.FullLevelExporter;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectMedia;
import com.openggf.editor.share.ShareUserMessages;
import com.openggf.i18n.UiMessages;
import com.openggf.io.ModInputLimits;
import com.openggf.mods.EffectiveModCatalog;
import com.openggf.mods.ModApiVersion;
import com.openggf.mods.ModAudioPreparer;
import com.openggf.mods.ModAudioTrack;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.ModManifest;
import com.openggf.mods.ModTrackRegistry;
import com.openggf.mods.ModType;
import com.openggf.mods.PcmData;
import com.openggf.mods.PreparedAudioSession;
import com.openggf.mods.PreparedModMusic;
import com.openggf.mods.PreparedTrack;
import com.openggf.mods.SemanticVersion;
import com.openggf.mods.TrackKey;
import com.openggf.mods.VersionRange;
import com.openggf.platform.EngineThreads;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Prepares custom WAV/OGG tracks owned by an open editor project through the production
 * {@link ModAudioPreparer} and {@link PreparedModMusic} pipeline, decoding off the main thread
 * and caching resampled PCM per {@code (path, size, mtime, outputRate)} within a bounded memory
 * budget released when the project closes.
 */
public final class EditorProjectMusicPlayer {
    private static final Logger LOG = Logger.getLogger(EditorProjectMusicPlayer.class.getName());
    public static final String PREVIEW_TRACK_NAME = "preview";
    public static final StreamedMusicPort.TrackRef PREVIEW_TRACK =
            new StreamedMusicPort.TrackRef(EditorProjectMedia.PROJECT_MUSIC_OWNER, PREVIEW_TRACK_NAME);
    /** Default bounded PCM cache per open project (128 MiB). */
    public static final long DEFAULT_MAX_CACHE_BYTES = 128L * 1024L * 1024L;
    /** Seconds of tail played leading into the loop start for "Hear the join". */
    public static final int JOIN_PREVIEW_LEAD_SECONDS = 3;
    private static final String DUMMY_SHA256 = "0".repeat(64);

    /** Cache identity for one decoded audio file at one output rate. */
    public record CacheKey(Path path, long fileSize, long lastModifiedMillis, int outputRate) { }

    /** Source sample rate and frame count of a decoded track for loop-point editing. */
    public record AudioTiming(int sourceRate, int sourceFrames) {
        public double durationSeconds() {
            return sourceRate <= 0 ? 0.0 : (double) sourceFrames / sourceRate;
        }
    }

    /** Result of requesting custom music for an editor playtest without blocking the main thread. */
    public record PlaytestStart(boolean customReadyNow, boolean pendingAsync, boolean hasCustomMusic) { }

    private final long maxCacheBytes;
    private final Executor executor;
    private final ModInputLimits limits;

    private final Object lock = new Object();
    private final LinkedHashMap<CacheKey, ModAudioPreparer.DecodedAudio> cache =
            new LinkedHashMap<>(16, 0.75f, true);
    private long cachedBytes;
    private long cacheGeneration;

    private long playtestGeneration;
    private boolean playtestActive;
    private ReadyPlaytest readyPlaytest;
    private String pendingPlaytestFallbackMessage;
    private boolean playtestPortInstalled;

    private long previewGeneration;
    private ReadyPreview readyPreview;
    private Throwable readyPreviewError;
    private Consumer<String> previewErrorSink;
    private Runnable previewReadyCallback;

    private record ReadyPlaytest(List<TrackSource> sources, List<ModAudioPreparer.DecodedAudio> decoded,
                                 String baseGame, int outputRate, StreamedMusicPort.TrackRef targetRef) { }

    private record ReadyPreview(Path file, ModAudioPreparer.DecodedAudio decoded,
                                boolean loop, long loopStartFrame, OptionalLong loopEndFrame,
                                boolean joinPreview, String baseGame, int outputRate) { }

    public EditorProjectMusicPlayer() {
        this(DEFAULT_MAX_CACHE_BYTES, command -> EngineThreads.start("editor-music-decode", command),
                ModInputLimits.production());
    }

    public EditorProjectMusicPlayer(long maxCacheBytes, Executor executor) {
        this(maxCacheBytes, executor, ModInputLimits.production());
    }

    public EditorProjectMusicPlayer(long maxCacheBytes, Executor executor, ModInputLimits limits) {
        if (maxCacheBytes < 0) throw new IllegalArgumentException("maxCacheBytes must be nonnegative");
        this.maxCacheBytes = maxCacheBytes;
        this.executor = Objects.requireNonNull(executor, "executor");
        this.limits = Objects.requireNonNull(limits, "limits");
    }

    /** Current decoded PCM bytes retained in memory for the open project. */
    public long cachedBytes() {
        synchronized (lock) { return cachedBytes; }
    }

    /** Current number of cached decoded tracks for the open project. */
    public int cachedEntries() {
        synchronized (lock) { return cache.size(); }
    }

    /** Releases all cached PCM and cancels any in-flight decodes (called when a project closes). */
    public void clearCache() {
        synchronized (lock) {
            cache.clear();
            cachedBytes = 0;
            cacheGeneration++;
            playtestGeneration++;
            playtestActive = false;
            readyPlaytest = null;
            pendingPlaytestFallbackMessage = null;
            previewGeneration++;
            readyPreview = null;
            readyPreviewError = null;
            previewErrorSink = null;
            previewReadyCallback = null;
        }
    }

    /** Returns cached timing for {@code file} if already decoded, without blocking. */
    public Optional<AudioTiming> cachedTiming(Path file, int outputRate) {
        if (file == null) return Optional.empty();
        CacheKey key = tryCacheKey(file, outputRate);
        if (key == null) return Optional.empty();
        synchronized (lock) {
            ModAudioPreparer.DecodedAudio decoded = cache.get(key);
            if (decoded == null) return Optional.empty();
            return Optional.of(new AudioTiming(decoded.sourceRate(), decoded.sourceFrames()));
        }
    }

    /** Starts decoding any uncached custom tracks of an opened project off the main thread. */
    public void prewarmProject(EditorProjectDocument document, int outputRate) {
        if (document == null || document.media().tracks().isEmpty()) {
            return;
        }
        Path projectDir = document.assetDirectory();
        if (projectDir == null) return;
        projectDir = projectDir.toAbsolutePath().normalize();
        if (!Files.isDirectory(projectDir)) return;

        List<Path> toDecode = new ArrayList<>();
        long myCacheGen;
        synchronized (lock) {
            myCacheGen = cacheGeneration;
            for (EditorProjectMedia.CustomTrack track : document.media().tracks()) {
                Path source = projectDir.resolve(track.assetPath()).toAbsolutePath().normalize();
                if (!source.startsWith(projectDir)) continue;
                CacheKey key = tryCacheKey(source, outputRate);
                if (key != null && !cache.containsKey(key)) {
                    toDecode.add(source);
                }
            }
        }
        if (toDecode.isEmpty()) return;

        executor.execute(() -> {
            for (Path file : toDecode) {
                synchronized (lock) {
                    if (cacheGeneration != myCacheGen) return;
                }
                try {
                    decodeAndCache(file, outputRate, myCacheGen);
                } catch (IOException | IllegalArgumentException failed) {
                    LOG.log(Level.FINE, "Background prewarm skipped unreadable audio " + file, failed);
                }
            }
        });
    }

    /**
     * Begins custom music preparation for an instant playtest without blocking the main thread.
     * On a full cache hit, installs the streamed music port immediately so custom music plays from
     * frame 0. On a cache miss, kicks off off-thread decoding and returns immediately so playtest
     * begins with the level's normal stock music and switches seamlessly once ready (or logs and
     * reports one clear localized fallback message if decoding fails).
     */
    public PlaytestStart beginPlaytest(AudioManager audio, EditorProjectDocument document, String gameCode) {
        Objects.requireNonNull(audio, "audio");
        Objects.requireNonNull(document, "document");
        List<EditorProjectMedia.CustomTrack> tracks = document.media().tracks();
        boolean expectsProjectTrack = document.metadata().music() instanceof FullLevelExporter.ExportMusic.Track t
                && EditorProjectMedia.PROJECT_MUSIC_OWNER.equals(t.owner());
        if (tracks.isEmpty() && !expectsProjectTrack) {
            synchronized (lock) {
                playtestActive = false;
                playtestPortInstalled = false;
            }
            return new PlaytestStart(false, false, false);
        }

        int outputRate = audio.outputSampleRate();
        String baseGame = normalizedBaseGame(gameCode);
        StreamedMusicPort.TrackRef targetRef = expectsProjectTrack
                ? new StreamedMusicPort.TrackRef(EditorProjectMedia.PROJECT_MUSIC_OWNER,
                        ((FullLevelExporter.ExportMusic.Track) document.metadata().music()).localName())
                : null;

        long myGen;
        long myCacheGen;
        synchronized (lock) {
            myGen = ++playtestGeneration;
            myCacheGen = cacheGeneration;
            playtestActive = true;
            playtestPortInstalled = false;
            readyPlaytest = null;
            pendingPlaytestFallbackMessage = null;
        }

        Path assetDir = document.assetDirectory();
        if (tracks.isEmpty() || assetDir == null) {
            queuePlaytestFallback(myGen, new IOException("Custom music requires saved project tracks"));
            return new PlaytestStart(false, false, true);
        }
        Path projectDir = assetDir.toAbsolutePath().normalize();
        if (!Files.isDirectory(projectDir)) {
            queuePlaytestFallback(myGen, new IOException("Project folder does not exist"));
            return new PlaytestStart(false, false, true);
        }

        List<TrackSource> resolved = new ArrayList<>(tracks.size());
        boolean allCached = true;
        List<ModAudioPreparer.DecodedAudio> cachedDecoded = new ArrayList<>(tracks.size());
        for (EditorProjectMedia.CustomTrack track : tracks) {
            Path source = projectDir.resolve(track.assetPath()).toAbsolutePath().normalize();
            if (!source.startsWith(projectDir)) {
                queuePlaytestFallback(myGen, new IOException("Audio path escapes project folder: " + track.assetPath()));
                return new PlaytestStart(false, false, true);
            }
            CacheKey key = tryCacheKey(source, outputRate);
            if (key == null) {
                queuePlaytestFallback(myGen, new IOException("Audio file missing: " + track.assetPath()));
                return new PlaytestStart(false, false, true);
            }
            resolved.add(new TrackSource(track, source, key));
            synchronized (lock) {
                ModAudioPreparer.DecodedAudio hit = cache.get(key);
                if (hit != null) {
                    cachedDecoded.add(hit);
                } else {
                    allCached = false;
                }
            }
        }

        if (allCached) {
            try {
                SessionExternalContentView view = buildProjectView(resolved, cachedDecoded, baseGame, outputRate);
                audio.installStreamedMusicPort(view.streamedMusicPort());
                synchronized (lock) {
                    if (playtestGeneration == myGen) {
                        playtestPortInstalled = true;
                    }
                }
                return new PlaytestStart(true, false, true);
            } catch (IOException | IllegalArgumentException | IllegalStateException failed) {
                queuePlaytestFallback(myGen, failed);
                return new PlaytestStart(false, false, true);
            }
        }

        executor.execute(() -> {
            List<ModAudioPreparer.DecodedAudio> decodedList = new ArrayList<>(resolved.size());
            try {
                for (TrackSource item : resolved) {
                    synchronized (lock) {
                        if (playtestGeneration != myGen) return;
                    }
                    decodedList.add(decodeAndCache(item.file(), outputRate, myCacheGen));
                }
                synchronized (lock) {
                    if (playtestGeneration == myGen && playtestActive) {
                        readyPlaytest = new ReadyPlaytest(resolved, decodedList, baseGame, outputRate, targetRef);
                    }
                }
            } catch (IOException | IllegalArgumentException | IllegalStateException failed) {
                queuePlaytestFallback(myGen, failed);
            }
        });
        return new PlaytestStart(false, true, true);
    }

    /** Ends an active editor playtest's music session without dropping the decoded PCM cache. */
    public void stopPlaytest(AudioManager audio) {
        boolean hadPort;
        synchronized (lock) {
            playtestGeneration++;
            playtestActive = false;
            hadPort = playtestPortInstalled;
            playtestPortInstalled = false;
            readyPlaytest = null;
            pendingPlaytestFallbackMessage = null;
        }
        if (hadPort) {
            clearAudio(audio);
        }
    }

    /**
     * Requests an off-thread custom track preview (either from frame 0 or a 3-second join preview
     * across {@code [loopStartFrame, loopEndFrame)}). Moving quickly over several tracks supersedes
     * earlier requests so only the last focused track starts playing.
     *
     * @return true if the preview started immediately from cache, false if decoding in the background
     */
    public boolean requestPreview(AudioManager audio,
                                  Path file,
                                  boolean loop,
                                  long loopStartFrame,
                                  OptionalLong loopEndFrame,
                                  boolean joinPreview,
                                  String gameCode,
                                  Consumer<String> errorSink,
                                  Runnable onReady) {
        Objects.requireNonNull(audio, "audio");
        Objects.requireNonNull(file, "file");
        Path normalized = file.toAbsolutePath().normalize();
        int outputRate = audio.outputSampleRate();
        String baseGame = normalizedBaseGame(gameCode);

        long myGen;
        long myCacheGen;
        synchronized (lock) {
            myGen = ++previewGeneration;
            myCacheGen = cacheGeneration;
            readyPreview = null;
            readyPreviewError = null;
            previewErrorSink = errorSink;
            previewReadyCallback = onReady;
        }

        CacheKey key = tryCacheKey(normalized, outputRate);
        if (key != null) {
            ModAudioPreparer.DecodedAudio hit;
            synchronized (lock) {
                hit = cache.get(key);
            }
            if (hit != null) {
                try {
                    SessionExternalContentView view = buildPreviewView(
                            normalized, hit, loop, loopStartFrame, loopEndFrame, joinPreview, baseGame, outputRate);
                    audio.installStreamedMusicPort(view.streamedMusicPort());
                    audio.playNamespacedMusic(PREVIEW_TRACK);
                    if (onReady != null) onReady.run();
                    return true;
                } catch (IOException | IllegalArgumentException | IllegalStateException failed) {
                    if (errorSink != null) errorSink.accept(ShareUserMessages.toUserMessage(failed));
                    return true;
                }
            }
        }

        // Stop any previous track cleanly while the new track decodes off-thread.
        audio.stopMusic();
        executor.execute(() -> {
            synchronized (lock) {
                if (previewGeneration != myGen) return;
            }
            try {
                ModAudioPreparer.DecodedAudio decoded = decodeAndCache(normalized, outputRate, myCacheGen);
                synchronized (lock) {
                    if (previewGeneration == myGen) {
                        readyPreview = new ReadyPreview(normalized, decoded, loop, loopStartFrame,
                                loopEndFrame, joinPreview, baseGame, outputRate);
                    }
                }
            } catch (IOException | IllegalArgumentException | IllegalStateException failed) {
                synchronized (lock) {
                    if (previewGeneration == myGen) {
                        readyPreviewError = failed;
                    }
                }
            }
        });
        return false;
    }

    /** Cancels any pending custom track preview and stops active preview audio. */
    public void stopPreview(AudioManager audio) {
        synchronized (lock) {
            previewGeneration++;
            readyPreview = null;
            readyPreviewError = null;
            previewErrorSink = null;
            previewReadyCallback = null;
        }
        clearAudio(audio);
    }

    /**
     * Publishes completed off-thread playtest or preview audio on the main thread so
     * {@code StreamedMusicPlayer} is always constructed and owned by the main thread.
     * Call once per frame from the engine update loop.
     */
    public void poll(AudioManager audio, Consumer<String> statusSink) {
        if (audio == null) return;
        ReadyPlaytest pendingPlaytest = null;
        String fallbackMsg = null;

        ReadyPreview pendingPreview = null;
        Throwable previewFailure = null;
        Consumer<String> errSink = null;
        Runnable readyCb = null;

        synchronized (lock) {
            if (readyPlaytest != null) {
                pendingPlaytest = readyPlaytest;
                readyPlaytest = null;
            }
            if (pendingPlaytestFallbackMessage != null) {
                fallbackMsg = pendingPlaytestFallbackMessage;
                pendingPlaytestFallbackMessage = null;
            }
            if (readyPreview != null) {
                pendingPreview = readyPreview;
                readyPreview = null;
                readyCb = previewReadyCallback;
                previewReadyCallback = null;
            }
            if (readyPreviewError != null) {
                previewFailure = readyPreviewError;
                readyPreviewError = null;
                errSink = previewErrorSink;
            }
        }

        if (pendingPlaytest != null) {
            try {
                SessionExternalContentView view = buildProjectView(
                        pendingPlaytest.sources(), pendingPlaytest.decoded(),
                        pendingPlaytest.baseGame(), pendingPlaytest.outputRate());
                audio.installStreamedMusicPort(view.streamedMusicPort());
                synchronized (lock) {
                    if (playtestActive) playtestPortInstalled = true;
                }
                if (pendingPlaytest.targetRef() != null) {
                    audio.playNamespacedMusic(pendingPlaytest.targetRef());
                }
            } catch (IOException | IllegalArgumentException | IllegalStateException failed) {
                LOG.log(Level.WARNING, "Editor playtest custom music installation failed; keeping stock music", failed);
                fallbackMsg = UiMessages.text("share.music.playtest_fallback");
            }
        }
        if (fallbackMsg != null && statusSink != null) {
            statusSink.accept(fallbackMsg);
        }
        if (pendingPreview != null) {
            try {
                SessionExternalContentView view = buildPreviewView(
                        pendingPreview.file(), pendingPreview.decoded(),
                        pendingPreview.loop(), pendingPreview.loopStartFrame(),
                        pendingPreview.loopEndFrame(), pendingPreview.joinPreview(),
                        pendingPreview.baseGame(), pendingPreview.outputRate());
                audio.installStreamedMusicPort(view.streamedMusicPort());
                audio.playNamespacedMusic(PREVIEW_TRACK);
                if (readyCb != null) readyCb.run();
            } catch (IOException | IllegalArgumentException | IllegalStateException failed) {
                previewFailure = failed;
                synchronized (lock) { errSink = previewErrorSink; }
            }
        }
        if (previewFailure != null) {
            String message = ShareUserMessages.toUserMessage(previewFailure);
            if (errSink != null) errSink.accept(message);
            else if (statusSink != null) statusSink.accept(message);
        }
    }

    /** Synchronous preparation using this instance's bounded PCM cache (useful for tests & verification). */
    public SessionExternalContentView prepareForProjectCached(EditorProjectDocument document,
                                                              String gameCode,
                                                              int outputRate) throws IOException {
        Objects.requireNonNull(document, "document");
        List<EditorProjectMedia.CustomTrack> tracks = document.media().tracks();
        boolean expectsProjectTrack = document.metadata().music() instanceof FullLevelExporter.ExportMusic.Track track
                && EditorProjectMedia.PROJECT_MUSIC_OWNER.equals(track.owner());
        if (tracks.isEmpty()) {
            if (expectsProjectTrack) {
                var selected = (FullLevelExporter.ExportMusic.Track) document.metadata().music();
                throw new ShareUserMessages.UserFacingIOException(
                        UiMessages.text("share.music.missing_file", Map.of("path", selected.localName())));
            }
            return SessionExternalContentView.EMPTY;
        }
        Path assetDir = document.assetDirectory();
        if (assetDir == null) {
            throw new ShareUserMessages.UserFacingIOException(UiMessages.text("share.music.save_first"));
        }
        Path projectDir = assetDir.toAbsolutePath().normalize();
        if (!Files.isDirectory(projectDir)) {
            throw new ShareUserMessages.UserFacingIOException(UiMessages.text("share.music.save_first"));
        }
        long myCacheGen;
        synchronized (lock) { myCacheGen = cacheGeneration; }
        List<TrackSource> sources = new ArrayList<>(tracks.size());
        List<ModAudioPreparer.DecodedAudio> decoded = new ArrayList<>(tracks.size());
        for (EditorProjectMedia.CustomTrack track : tracks) {
            Path source = projectDir.resolve(track.assetPath()).toAbsolutePath().normalize();
            if (!source.startsWith(projectDir) || Files.isSymbolicLink(source)
                    || !Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS)) {
                throw new ShareUserMessages.UserFacingIOException(
                        UiMessages.text("share.music.missing_file", Map.of("path", track.assetPath())));
            }
            CacheKey key = requireCacheKey(source, outputRate);
            sources.add(new TrackSource(track, source, key));
            decoded.add(decodeAndCache(source, outputRate, myCacheGen));
        }
        return buildProjectView(sources, decoded, normalizedBaseGame(gameCode), outputRate);
    }

    /** Static convenience overload preserving existing call sites and uncached reference behaviour. */
    public static SessionExternalContentView prepareForProject(EditorProjectDocument document,
                                                               String gameCode,
                                                               int outputRate) throws IOException {
        return new EditorProjectMusicPlayer(0L, Runnable::run).prepareForProjectCached(document, gameCode, outputRate);
    }

    /** Prepares one local WAV/OGG file for instant preview under {@link #PREVIEW_TRACK}. */
    public static SessionExternalContentView prepareSinglePreview(Path audioFile,
                                                                  boolean loop,
                                                                  String gameCode,
                                                                  int outputRate) throws IOException {
        return prepareSinglePreview(audioFile, loop, 0L, OptionalLong.empty(), false, gameCode, outputRate);
    }

    /** Prepares one local WAV/OGG file with optional loop points and 3-second join splice. */
    public static SessionExternalContentView prepareSinglePreview(Path audioFile,
                                                                  boolean loop,
                                                                  long loopStartFrame,
                                                                  OptionalLong loopEndFrame,
                                                                  boolean joinPreview,
                                                                  String gameCode,
                                                                  int outputRate) throws IOException {
        Path normalized = Objects.requireNonNull(audioFile, "audioFile").toAbsolutePath().normalize();
        var player = new EditorProjectMusicPlayer(0L, Runnable::run);
        ModAudioPreparer.DecodedAudio decoded = player.decodeUncached(normalized, outputRate);
        return buildPreviewView(normalized, decoded, loop, loopStartFrame, loopEndFrame,
                joinPreview, normalizedBaseGame(gameCode), outputRate);
    }

    /** Installs custom tracks synchronously for tests that drive AudioManager without an Engine loop. */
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

    /** Synchronous preview helper for tests. */
    public static void previewFile(AudioManager audio, Path file, boolean loop, String gameCode) throws IOException {
        if (audio == null) return;
        SessionExternalContentView view = prepareSinglePreview(file, loop, gameCode, audio.outputSampleRate());
        audio.installStreamedMusicPort(view.streamedMusicPort());
        audio.playNamespacedMusic(PREVIEW_TRACK);
    }

    private void queuePlaytestFallback(long generation, Throwable cause) {
        LOG.log(Level.WARNING, "Editor playtest custom music failed; falling back to stock level music", cause);
        synchronized (lock) {
            if (playtestGeneration == generation && playtestActive) {
                pendingPlaytestFallbackMessage = UiMessages.text("share.music.playtest_fallback");
            }
        }
    }

    private ModAudioPreparer.DecodedAudio decodeAndCache(Path file, int outputRate, long expectedCacheGen)
            throws IOException {
        CacheKey key = requireCacheKey(file, outputRate);
        synchronized (lock) {
            ModAudioPreparer.DecodedAudio existing = cache.get(key);
            if (existing != null) return existing;
        }
        ModAudioPreparer.DecodedAudio decoded = decodeUncached(file, outputRate);
        long bytes = decoded.pcm().byteSize();
        synchronized (lock) {
            if (cacheGeneration == expectedCacheGen && bytes <= maxCacheBytes && maxCacheBytes > 0) {
                ModAudioPreparer.DecodedAudio prev = cache.put(key, decoded);
                if (prev != null) {
                    cachedBytes -= prev.pcm().byteSize();
                }
                cachedBytes += bytes;
                evictToBudget();
            }
        }
        return decoded;
    }

    private void evictToBudget() {
        Iterator<Map.Entry<CacheKey, ModAudioPreparer.DecodedAudio>> it = cache.entrySet().iterator();
        while (cachedBytes > maxCacheBytes && it.hasNext()) {
            Map.Entry<CacheKey, ModAudioPreparer.DecodedAudio> eldest = it.next();
            cachedBytes -= eldest.getValue().pcm().byteSize();
            it.remove();
        }
    }

    private ModAudioPreparer.DecodedAudio decodeUncached(Path normalized, int outputRate) throws IOException {
        if (Files.notExists(normalized, LinkOption.NOFOLLOW_LINKS)) {
            throw new java.nio.file.NoSuchFileException(normalized.toString());
        }
        if (Files.isSymbolicLink(normalized) || !Files.isRegularFile(normalized, LinkOption.NOFOLLOW_LINKS)) {
            throw new ContentImportService.ImportException(ContentImportService.ImportException.Kind.AUDIO_DAMAGED,
                    "Audio file must be a regular file: " + normalized);
        }
        long size = Files.size(normalized);
        if (size > limits.maxAssetBytes()) {
            throw new ContentImportService.ImportException(ContentImportService.ImportException.Kind.AUDIO_TOO_BIG,
                    "Audio file exceeds max asset bytes: " + size);
        }
        String fileName = normalized.getFileName() == null ? "track.wav" : normalized.getFileName().toString();
        audioExtension(fileName);
        byte[] encoded = Files.readAllBytes(normalized);
        try {
            return ModAudioPreparer.decodeAndResample(fileName, encoded, outputRate, limits);
        } catch (IOException | IllegalArgumentException badAudio) {
            String msg = badAudio.getMessage() == null ? "" : badAudio.getMessage().toLowerCase(Locale.ROOT);
            var kind = msg.contains("limit") || msg.contains("exceed") || msg.contains("too long")
                    ? ContentImportService.ImportException.Kind.AUDIO_TOO_BIG
                    : ContentImportService.ImportException.Kind.AUDIO_DAMAGED;
            throw new ContentImportService.ImportException(kind, badAudio.getMessage(), badAudio);
        }
    }

    private static SessionExternalContentView buildProjectView(List<TrackSource> sources,
                                                               List<ModAudioPreparer.DecodedAudio> decodedList,
                                                               String baseGame,
                                                               int outputRate) throws IOException {
        List<ModAudioTrack> declared = new ArrayList<>(sources.size());
        List<PreparedTrack> prepared = new ArrayList<>(sources.size());
        for (int i = 0; i < sources.size(); i++) {
            EditorProjectMedia.CustomTrack track = sources.get(i).track();
            ModAudioPreparer.DecodedAudio decoded = decodedList.get(i);
            String ext = audioExtension(track.assetPath());
            TrackKey key = new TrackKey(EditorProjectMedia.PROJECT_MUSIC_OWNER, track.localName());
            declared.add(new ModAudioTrack(key, "audio/" + track.localName() + ext,
                    track.loop(), track.loopStartFrame(), track.loopEndFrame(),
                    track.gain(), track.tempoEffects()));
            long[] loopRange = resolveOutputLoop(decoded, track.loop(), track.loopStartFrame(),
                    track.loopEndFrame(), outputRate);
            prepared.add(new PreparedTrack(key, decoded.pcm(), loopRange[0], loopRange[1],
                    track.gain(), track.tempoEffects(), decoded.sourceSha256()));
        }
        return wrapPreparedTracks(sources.getFirst().file(), declared, prepared, baseGame, outputRate);
    }

    private static SessionExternalContentView buildPreviewView(Path sourceFile,
                                                               ModAudioPreparer.DecodedAudio decoded,
                                                               boolean loop,
                                                               long loopStartFrame,
                                                               OptionalLong loopEndFrame,
                                                               boolean joinPreview,
                                                               String baseGame,
                                                               int outputRate) throws IOException {
        String fileName = sourceFile.getFileName() == null ? "preview.wav" : sourceFile.getFileName().toString();
        String ext = audioExtension(fileName);
        TrackKey key = new TrackKey(EditorProjectMedia.PROJECT_MUSIC_OWNER, PREVIEW_TRACK_NAME);
        ModAudioTrack declared = new ModAudioTrack(key, "audio/" + PREVIEW_TRACK_NAME + ext,
                loop || joinPreview, loopStartFrame, loopEndFrame, 1.0f, false);

        PcmData pcm = decoded.pcm();
        long outStart;
        long outEnd;
        if (joinPreview) {
            long[] loopRange = resolveOutputLoop(decoded, true, loopStartFrame, loopEndFrame, outputRate);
            int maxLead = Math.multiplyExact(JOIN_PREVIEW_LEAD_SECONDS, outputRate);
            pcm = decoded.pcm().spliceLoopJoin(loopRange[0], loopRange[1], maxLead);
            int loopLen = Math.toIntExact(loopRange[1] - loopRange[0]);
            int lead = Math.min(maxLead, loopLen);
            outStart = lead;
            outEnd = pcm.frameCount();
        } else {
            long[] loopRange = resolveOutputLoop(decoded, loop, loopStartFrame, loopEndFrame, outputRate);
            outStart = loopRange[0];
            outEnd = loopRange[1];
        }
        PreparedTrack prepared = new PreparedTrack(key, pcm, outStart, outEnd, 1.0f, false, decoded.sourceSha256());
        return wrapPreparedTracks(sourceFile, List.of(declared), List.of(prepared), baseGame, outputRate);
    }

    private static SessionExternalContentView wrapPreparedTracks(Path anchorPath,
                                                                 List<ModAudioTrack> declared,
                                                                 List<PreparedTrack> prepared,
                                                                 String baseGame,
                                                                 int outputRate) {
        var manifest = new ModManifest(
                1,
                EditorProjectMedia.PROJECT_MUSIC_OWNER,
                "Editor Project Music",
                SemanticVersion.parse("1.0.0"),
                List.of("Creator"),
                "Editor project custom music",
                VersionRange.parse(ModApiVersion.CURRENT.toString()),
                ModType.PATCH,
                baseGame,
                null,
                List.of(),
                Map.of(),
                Map.of(),
                null,
                OptionalInt.empty());
        var descriptor = new ModDescriptor(anchorPath, manifest, DUMMY_SHA256, false, List.of());
        var effective = new EffectiveModCatalog(List.of(descriptor));
        var registry = new ModTrackRegistry(declared);
        var session = new PreparedAudioSession(prepared, List.of(), Set.of());
        PreparedModMusic music;
        try {
            music = PreparedModMusic.build(effective, registry, session, outputRate);
        } catch (RuntimeException failure) {
            session.close();
            throw failure;
        }
        return SessionExternalContentView.fromPreparedMusic(music, baseGame);
    }

    private static long[] resolveOutputLoop(ModAudioPreparer.DecodedAudio decoded,
                                            boolean loop,
                                            long loopStartFrame,
                                            OptionalLong loopEndFrame,
                                            int outputRate) {
        if (!loop) return new long[]{0L, 0L};
        int outFrames = decoded.pcm().frameCount();
        long clampedStartSrc = Math.clamp(loopStartFrame, 0L, Math.max(0L, (long) decoded.sourceFrames() - 1L));
        long rawEndSrc = loopEndFrame.isPresent() ? loopEndFrame.getAsLong() : decoded.sourceFrames();
        long clampedEndSrc = Math.clamp(rawEndSrc, clampedStartSrc + 1L, decoded.sourceFrames());
        long outStart = ModAudioPreparer.convertFrame(clampedStartSrc, decoded.sourceRate(), outputRate);
        long outEnd = loopEndFrame.isPresent()
                ? ModAudioPreparer.convertFrame(clampedEndSrc, decoded.sourceRate(), outputRate)
                : outFrames;
        outStart = Math.clamp(outStart, 0L, Math.max(0L, outFrames - 1L));
        outEnd = Math.clamp(outEnd, outStart + 1L, outFrames);
        return new long[]{outStart, outEnd};
    }

    private static CacheKey tryCacheKey(Path file, int outputRate) {
        try {
            return requireCacheKey(file, outputRate);
        } catch (IOException unreadable) {
            return null;
        }
    }

    private static CacheKey requireCacheKey(Path file, int outputRate) throws IOException {
        Path normalized = file.toAbsolutePath().normalize();
        BasicFileAttributes attrs = Files.readAttributes(normalized, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!attrs.isRegularFile() || attrs.isSymbolicLink()) {
            throw new ContentImportService.ImportException(ContentImportService.ImportException.Kind.AUDIO_DAMAGED,
                    "Audio path is not a regular file: " + normalized);
        }
        return new CacheKey(normalized, attrs.size(), attrs.lastModifiedTime().toMillis(), outputRate);
    }

    private static String audioExtension(String path) throws IOException {
        String lower = path.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".wav")) return ".wav";
        if (lower.endsWith(".ogg")) return ".ogg";
        throw new ShareUserMessages.UserFacingIOException(UiMessages.text("share.music.unsupported_format"));
    }

    private static String normalizedBaseGame(String gameCode) {
        if (gameCode != null && StockGameCatalog.isStockCode(gameCode)) {
            return gameCode;
        }
        return "s2";
    }

    private static void closeQuietly(SessionExternalContentView view) {
        if (view != null) {
            view.close();
        }
    }

    private record TrackSource(EditorProjectMedia.CustomTrack track, Path file, CacheKey key) { }
}
