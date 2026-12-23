package com.openggf.tools.modsdk;

import com.openggf.io.ModInputLimits;
import com.openggf.mods.ModAudioManifest;
import com.openggf.mods.ModAudioSfx;
import com.openggf.mods.ModAudioTrack;
import com.openggf.mods.ModManifest;
import com.openggf.mods.ModManifestException;
import com.openggf.mods.ModManifestParser;
import com.openggf.mods.PcmData;
import com.openggf.mods.PcmResampler;
import com.openggf.mods.PreparedTrack;
import com.openggf.mods.TrackKey;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Stateful in-place reload session for local WAV/OGG audio manifests.
 * Reuses {@link AudioConverter}, {@link com.openggf.mods.PcmDecoder} and {@link PcmResampler},
 * retains the last valid preview on failed/incomplete edits, and never loads creator code or
 * modifies installed/development snapshots.
 */
final class AudioPreviewSession implements AutoCloseable {
    static final String DEFAULT_OWNER_ID = "preview";

    enum EntryKind { TRACK, SFX }

    record Selection(EntryKind kind, String id) {
        static Selection auto() { return new Selection(null, null); }
        static Selection track(String id) { return new Selection(EntryKind.TRACK, Objects.requireNonNull(id, "track id")); }
        static Selection sfx(String id) { return new Selection(EntryKind.SFX, Objects.requireNonNull(id, "sfx id")); }
        boolean isAuto() { return kind == null; }
    }

    record Snapshot(int generation,
                    String ownerId,
                    EntryKind kind,
                    String entryId,
                    String assetPath,
                    Path sourceFile,
                    String sourceSha256,
                    String pcmSha256,
                    PcmData sourcePcm,
                    PcmData playbackPcm,
                    int sourceSampleRate,
                    int channels,
                    int sourceFrameCount,
                    double durationSeconds,
                    boolean declaredLoop,
                    boolean effectiveLoop,
                    long loopStartFrame,
                    long loopEndFrame,
                    long playbackLoopStartFrame,
                    long playbackLoopEndFrame,
                    float gain,
                    boolean tempoEffects,
                    boolean hasDac,
                    byte[] canonicalManifest,
                    byte[] encodedBytes,
                    List<String> availableTracks,
                    List<String> availableSfx,
                    List<String> smpsTracks) {
        Snapshot {
            canonicalManifest = canonicalManifest.clone();
            encodedBytes = encodedBytes.clone();
            availableTracks = List.copyOf(availableTracks);
            availableSfx = List.copyOf(availableSfx);
            smpsTracks = List.copyOf(smpsTracks);
        }

        @Override public byte[] canonicalManifest() { return canonicalManifest.clone(); }
        @Override public byte[] encodedBytes() { return encodedBytes.clone(); }
    }

    sealed interface ReloadOutcome permits ReloadOutcome.Updated, ReloadOutcome.Failed {
        record Updated(Snapshot snapshot, boolean contentChanged) implements ReloadOutcome {}
        record Failed(String message, Optional<Snapshot> retained) implements ReloadOutcome {}
    }

    private final String ownerId;
    private final Path manifestPath;
    private final Path sourceRoot;
    private final ModInputLimits limits;
    private final AudioPreviewOutput output;
    private Selection selection;
    private Boolean loopOverride;
    private Snapshot current;
    private Path watchedAsset;
    private String lastError;
    private int generation;
    private boolean closed;

    AudioPreviewSession(String ownerId, Path manifestPath, Path sourceRoot,
                        Selection selection, ModInputLimits limits, AudioPreviewOutput output) {
        this.ownerId = Objects.requireNonNull(ownerId, "ownerId");
        this.manifestPath = Objects.requireNonNull(manifestPath, "manifestPath");
        this.sourceRoot = Objects.requireNonNull(sourceRoot, "sourceRoot");
        this.selection = Objects.requireNonNull(selection, "selection");
        this.limits = Objects.requireNonNull(limits, "limits");
        this.output = Objects.requireNonNull(output, "output");
    }

    static String resolveOwnerId(Path sourceRoot, ModInputLimits limits) throws IOException {
        Path root = AudioConverter.requireDirectory(sourceRoot);
        Path modManifest = root.resolve("META-INF/openggf-mod.yaml");
        if (!Files.exists(modManifest, LinkOption.NOFOLLOW_LINKS)) {
            return DEFAULT_OWNER_ID;
        }
        Path contained = AudioConverter.requireContainedFile(root, modManifest);
        byte[] bytes = AudioConverter.readBounded(contained, limits.maxMetadataBytes());
        try {
            ModManifest parsed = new ModManifestParser(limits).parse(bytes);
            return parsed.id();
        } catch (ModManifestException error) {
            throw new IOException("Invalid mod manifest while resolving owner id: " + error.getMessage(), error);
        }
    }

    synchronized ReloadOutcome reload() {
        ensureOpen();
        try {
            AudioConverter converter = new AudioConverter(limits);
            AudioConverter.ParsedManifest parsedManifest = converter.parseManifest(ownerId, manifestPath, sourceRoot);
            ModAudioManifest manifest = parsedManifest.manifest();

            List<String> availableTracks = new ArrayList<>();
            List<String> smpsTracks = new ArrayList<>();
            for (ModAudioTrack track : manifest.tracks()) {
                if (track.isSmpsPackage()) {
                    smpsTracks.add(track.key().localName());
                } else {
                    availableTracks.add(track.key().localName());
                }
            }
            List<String> availableSfx = manifest.sfx().stream()
                    .map(sfx -> sfx.key().localName()).toList();

            Snapshot next = decodeSelected(converter, parsedManifest, availableTracks, availableSfx, smpsTracks);
            boolean changed = isContentChanged(current, next);
            current = next;
            lastError = null;
            return new ReloadOutcome.Updated(next, changed);
        } catch (IOException | IllegalArgumentException | ArithmeticException
                 | SecurityException failure) {
            lastError = safeMessage(failure);
            return new ReloadOutcome.Failed(lastError, Optional.ofNullable(current));
        }
    }

    synchronized ReloadOutcome selectTrack(String trackId) {
        return select(Selection.track(trackId));
    }

    synchronized ReloadOutcome selectSfx(String sfxId) {
        return select(Selection.sfx(sfxId));
    }

    private ReloadOutcome select(Selection next) {
        ensureOpen();
        Selection previous = selection;
        Path previousAsset = watchedAsset;
        selection = next;
        ReloadOutcome outcome = reload();
        if (outcome instanceof ReloadOutcome.Failed) {
            selection = previous;
            watchedAsset = previousAsset;
        }
        return outcome;
    }

    synchronized boolean toggleLoop() {
        ensureOpen();
        boolean currentlyLooping = current != null
                ? current.effectiveLoop()
                : Boolean.TRUE.equals(loopOverride);
        loopOverride = !currentlyLooping;
        if (current != null) {
            PreparedTrack updated = buildPreparedTrack(current, loopOverride);
            output.loadAndPlay(updated);
            current = new Snapshot(current.generation(), current.ownerId(), current.kind(), current.entryId(),
                    current.assetPath(), current.sourceFile(), current.sourceSha256(), current.pcmSha256(),
                    current.sourcePcm(), current.playbackPcm(), current.sourceSampleRate(), current.channels(),
                    current.sourceFrameCount(), current.durationSeconds(), current.declaredLoop(), loopOverride,
                    current.loopStartFrame(), current.loopEndFrame(),
                    updated.loopStartFrame(), updated.loopEndFrame(),
                    current.gain(), current.tempoEffects(), current.hasDac(),
                    current.canonicalManifest(), current.encodedBytes(),
                    current.availableTracks(), current.availableSfx(), current.smpsTracks());
        }
        return loopOverride;
    }

    synchronized void replay() {
        ensureOpen();
        output.replay();
    }

    synchronized void stopPlayback() {
        ensureOpen();
        output.stop();
    }

    synchronized Optional<Snapshot> current() {
        return Optional.ofNullable(current);
    }

    synchronized Optional<String> lastError() {
        return Optional.ofNullable(lastError);
    }

    synchronized List<Path> watchedFiles() {
        Path resolvedManifest = manifestPath.isAbsolute()
                ? manifestPath.toAbsolutePath().normalize()
                : sourceRoot.toAbsolutePath().normalize().resolve(manifestPath).normalize();
        return watchedAsset == null ? List.of(resolvedManifest) : List.of(resolvedManifest, watchedAsset);
    }

    @Override
    public synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
        output.close();
    }

    private Snapshot decodeSelected(AudioConverter converter,
                                    AudioConverter.ParsedManifest parsedManifest,
                                    List<String> availableTracks,
                                    List<String> availableSfx,
                                    List<String> smpsTracks) throws IOException {
        ModAudioManifest manifest = parsedManifest.manifest();
        ModAudioTrack selectedTrack = null;
        ModAudioSfx selectedSfx = null;

        if (selection.isAuto()) {
            for (ModAudioTrack track : manifest.tracks()) {
                if (!track.isSmpsPackage()) {
                    selectedTrack = track;
                    break;
                }
            }
            if (selectedTrack == null && !manifest.sfx().isEmpty()) {
                selectedSfx = manifest.sfx().getFirst();
            }
            if (selectedTrack == null && selectedSfx == null) {
                if (!smpsTracks.isEmpty()) {
                    throw new IOException("Audio manifest declares only native SMPS packages ("
                            + String.join(", ", smpsTracks) + "); preview supports WAV/Ogg entries");
                }
                throw new IOException("Audio manifest declares no previewable WAV/Ogg tracks or SFX");
            }
        } else if (selection.kind() == EntryKind.TRACK) {
            selectedTrack = manifest.tracks().stream()
                    .filter(track -> track.key().localName().equals(selection.id()))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Unknown track id '" + selection.id()
                            + "'. Available tracks: "
                            + (availableTracks.isEmpty() ? "(none)" : String.join(", ", availableTracks))));
            if (selectedTrack.isSmpsPackage()) {
                throw new IOException("Track '" + selection.id()
                        + "' is a native SMPS package; preview supports WAV/Ogg entries and SMPS requires an in-game check");
            }
        } else {
            selectedSfx = manifest.sfx().stream()
                    .filter(sfx -> sfx.key().localName().equals(selection.id()))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Unknown SFX id '" + selection.id()
                            + "'. Available SFX: "
                            + (availableSfx.isEmpty() ? "(none)" : String.join(", ", availableSfx))));
        }

        // Follow the new selection even if its file has not been saved yet. Playback keeps the last good PCM.
        Path root = parsedManifest.sourceRoot();
        String path = selectedTrack != null ? selectedTrack.assetPath() : selectedSfx.assetPath();
        watchedAsset = AudioConverter.containedSourcePath(root, root.resolve(path));
        PcmResampler resampler = new PcmResampler();
        int targetRate = output.sampleRate();

        if (selectedTrack != null) {
            AudioConverter.DecodedTrack decoded = converter.decodeTrack(parsedManifest.sourceRoot(), selectedTrack);
            PcmData sourcePcm = decoded.pcm();
            int sourceFrames = sourcePcm.sampleCount() / sourcePcm.channels();
            long srcLoopStart = selectedTrack.loop() ? selectedTrack.loopStartFrame() : 0L;
            long srcLoopEnd = selectedTrack.loop() ? selectedTrack.loopEndFrame().orElse(sourceFrames) : 0L;
            PcmData playbackPcm = resampler.resample(sourcePcm, targetRate, limits);
            int playbackFrames = playbackPcm.sampleCount() / playbackPcm.channels();
            long playLoopStart = 0L;
            long playLoopEnd = 0L;
            if (selectedTrack.loop()) {
                PcmResampler.LoopBounds bounds = resampler.convertLoop(srcLoopStart, srcLoopEnd, sourcePcm, targetRate);
                playLoopStart = bounds.startFrame();
                playLoopEnd = Math.min(bounds.endFrame(), playbackFrames);
            }
            boolean effectiveLoop = loopOverride != null ? loopOverride : selectedTrack.loop();
            long activeStart = effectiveLoop ? (playLoopEnd > playLoopStart ? playLoopStart : 0L) : 0L;
            long activeEnd = effectiveLoop ? (playLoopEnd > playLoopStart ? playLoopEnd : playbackFrames) : 0L;

            PreparedTrack prepared = new PreparedTrack(selectedTrack.key(), playbackPcm, activeStart, activeEnd,
                    selectedTrack.gain(), selectedTrack.tempoEffects(), decoded.sourceSha256());
            output.loadAndPlay(prepared);
            int nextGeneration = ++generation;
            return new Snapshot(nextGeneration, ownerId, EntryKind.TRACK, selectedTrack.key().localName(),
                    selectedTrack.assetPath(), decoded.sourceFile(), decoded.sourceSha256(), pcmSha256(sourcePcm),
                    sourcePcm, playbackPcm, sourcePcm.sampleRate(), sourcePcm.channels(), sourceFrames,
                    sourceFrames / (double) sourcePcm.sampleRate(), selectedTrack.loop(), effectiveLoop,
                    srcLoopStart, srcLoopEnd, activeStart, activeEnd,
                    selectedTrack.gain(), selectedTrack.tempoEffects(), false,
                    parsedManifest.canonicalManifest(), decoded.encodedBytes(),
                    availableTracks, availableSfx, smpsTracks);
        }

        AudioConverter.DecodedSfx decoded = converter.decodeSfx(parsedManifest.sourceRoot(), selectedSfx);
        PcmData sourcePcm = decoded.pcm();
        int sourceFrames = sourcePcm.sampleCount() / sourcePcm.channels();
        PcmData playbackPcm = resampler.resample(sourcePcm, targetRate, limits);
        int playbackFrames = playbackPcm.sampleCount() / playbackPcm.channels();
        boolean effectiveLoop = Boolean.TRUE.equals(loopOverride);
        long activeStart = 0L;
        long activeEnd = effectiveLoop ? playbackFrames : 0L;

        PreparedTrack prepared = new PreparedTrack(
                new TrackKey(selectedSfx.key().modId(), selectedSfx.key().localName()),
                playbackPcm, activeStart, activeEnd, selectedSfx.gain(), false, decoded.sourceSha256());
        output.loadAndPlay(prepared);
        int nextGeneration = ++generation;
        return new Snapshot(nextGeneration, ownerId, EntryKind.SFX, selectedSfx.key().localName(),
                selectedSfx.assetPath(), decoded.sourceFile(), decoded.sourceSha256(), pcmSha256(sourcePcm),
                sourcePcm, playbackPcm, sourcePcm.sampleRate(), sourcePcm.channels(), sourceFrames,
                sourceFrames / (double) sourcePcm.sampleRate(), false, effectiveLoop,
                0L, 0L, activeStart, activeEnd,
                selectedSfx.gain(), false, selectedSfx.dac() != null,
                parsedManifest.canonicalManifest(), decoded.encodedBytes(),
                availableTracks, availableSfx, smpsTracks);
    }

    private static PreparedTrack buildPreparedTrack(Snapshot snapshot, boolean effectiveLoop) {
        int playbackFrames = snapshot.playbackPcm().sampleCount() / snapshot.playbackPcm().channels();
        long activeStart = 0L;
        long activeEnd = 0L;
        if (effectiveLoop) {
            if (snapshot.declaredLoop() && snapshot.loopEndFrame() > snapshot.loopStartFrame()) {
                PcmResampler.LoopBounds bounds = new PcmResampler().convertLoop(
                        snapshot.loopStartFrame(), snapshot.loopEndFrame(),
                        snapshot.sourcePcm(), snapshot.playbackPcm().sampleRate());
                activeStart = bounds.startFrame();
                activeEnd = Math.min(bounds.endFrame(), playbackFrames);
            } else {
                activeEnd = playbackFrames;
            }
        }
        return new PreparedTrack(new TrackKey(snapshot.ownerId(), snapshot.entryId()),
                snapshot.playbackPcm(), activeStart, activeEnd,
                snapshot.gain(), snapshot.tempoEffects(), snapshot.sourceSha256());
    }

    private static boolean isContentChanged(Snapshot previous, Snapshot next) {
        if (previous == null) {
            return true;
        }
        return previous.kind() != next.kind()
                || !previous.entryId().equals(next.entryId())
                || !previous.sourceSha256().equals(next.sourceSha256())
                || !previous.pcmSha256().equals(next.pcmSha256())
                || previous.declaredLoop() != next.declaredLoop()
                || previous.loopStartFrame() != next.loopStartFrame()
                || previous.loopEndFrame() != next.loopEndFrame()
                || Float.compare(previous.gain(), next.gain()) != 0
                || previous.tempoEffects() != next.tempoEffects()
                || previous.hasDac() != next.hasDac();
    }

    private static String pcmSha256(PcmData pcm) {
        short[] samples = pcm.copySamples();
        java.security.MessageDigest digest;
        try {
            digest = java.security.MessageDigest.getInstance("SHA-256");
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is unavailable", impossible);
        }
        byte[] chunk = new byte[8192];
        int offset = 0;
        while (offset < samples.length) {
            int count = Math.min(samples.length - offset, chunk.length / 2);
            ByteBuffer buffer = ByteBuffer.wrap(chunk, 0, count * 2).order(ByteOrder.LITTLE_ENDIAN);
            buffer.asShortBuffer().put(samples, offset, count);
            digest.update(chunk, 0, count * 2);
            offset += count;
        }
        return com.openggf.platform.HexBytes.format(digest.digest());
    }

    private void ensureOpen() {
        if (closed) {
            throw new IllegalStateException("Audio preview session is closed");
        }
    }

    private static String safeMessage(Throwable failure) {
        String message = failure.getMessage();
        return message == null || message.isBlank() ? failure.getClass().getSimpleName() : message;
    }
}
