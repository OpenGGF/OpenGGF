package com.openggf.audio.presentation;

import com.openggf.audio.LiveCaptureAudioHandle;
import com.openggf.audio.output.AudioPresentationSink;
import com.openggf.audio.output.NoDeviceAudioSink;
import com.openggf.audio.runtime.AudioFrameClock;
import com.openggf.audio.runtime.PcmHistoryRing;
import com.openggf.audio.session.SmpsDriverSession;
import com.openggf.audio.session.SmpsServiceOutcome;
import com.openggf.audio.session.SmpsSessionCommand;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import com.openggf.audio.rewind.AudioCommand;
import com.openggf.audio.rewind.AudioCommandTimeline;

/**
 * Sole outer-frame owner of final PCM cadence, history, rewind, and taps.
 */
public final class AudioPresentationProducer {
    private static final int CHANNELS = 2;
    private static final int MAX_CAPTURE_HANDLES = 32;
    private static final int MAX_CAPTURE_PENDING_SECONDS = 2;
    private static final int MAX_RECORDED_REPLAYS = 4;
    private static final int MAX_REPLAY_SECONDS = 120;

    /**
     * Ceiling on {@link #setForwardRate}. Each whole multiple costs another
     * full mixer pass inside the one outer frame, so this bounds the worst-case
     * cost of a runaway rate rather than expressing a musical limit.
     */
    private static final double MAX_FORWARD_RATE = 32.0;

    private final Thread ownerThread;
    private final int sampleRate;
    private final int frameRate;
    private final int maxStereoFrames;
    private final int crossfadeFrames;
    private AudioPresentationProducer outgoing;
    private int blendSamples, blendedSamples;
    private final AudioVoiceRegistry registry;
    private final AudioPresentationCommandQueue commands;
    private final AudioPresentationMixer mixer;
    private final AudioFrameClock clock;
    private PcmHistoryRing history;
    private final short[] silence;
    private final short[] reversePcm;
    private final short[] forwardPcm;
    private final short[] smpsSourcePcm;
    private final AudioPresentationFrameView frameView;
    private final CaptureHandle[] captures =
            new CaptureHandle[MAX_CAPTURE_HANDLES];
    private final RecordedReplay[] recordedReplays =
            new RecordedReplay[MAX_RECORDED_REPLAYS];
    private final Consumer<AudioPresentationCommand> commandApplier;
    private final IdentityTokenRegistry diagnosticIdentityTokens =
            new IdentityTokenRegistry();
    private final SmpsDriverSession smpsSession;
    /* Presentation-only music/SFX balance last applied, 256 = unity (the mixer's and chips' default). */
    private int musicGain = AudioPresentationMixer.UNITY_GAIN;
    private int sfxGain = AudioPresentationMixer.UNITY_GAIN;
    private final AudioPresentationForwardService forwardService;
    private final Consumer<AudioCommand> forwardCommandSink;
    private final AudioPresentationCommandResolver forwardResolver;
    private final AudioCommandTimeline forwardTimeline;
    private final AudioPresentationParityProbe forwardParity;
    // Used only during the synchronous boundary service inside non-reentrant present().
    private final Consumer<AudioCommand> resolveRequestSink = this::resolveForwardRequest;
    private AudioPresentationForwardService.ForwardBoundary resolvingBoundary;
    private AudioPresentationCommandResolver.ResolutionBatch resolvingBatch;
    private AudioPresentationCommandResolver.ResolutionResult resolvingResult;

    private AudioPresentationSink sink;
    private PcmHistoryRing.ReverseCursor reverseCursor;
    private AudioPresentationSnapshot selectedRestore;
    private AudioPresentationDependencyResolver selectedRestoreResolver;
    private PreparedPresentationRestore preparedSelectedRestore;
    private double forwardRate = 1.0;
    private double sourceFramePhase;
    private int sourceFrameSamples;
    private int sourceSampleRemainder;
    private boolean forwardSfxTrackStopped;
    private boolean forwardMusicRestored;
    private Boolean forwardNativePauseConsumed;
    private int captureCount;
    private int recordedReplayCount;
    private RecordedReplay activeReplay;
    private int releaseCrossfadeRemaining;
    private short lastReverseLeft;
    private short lastReverseRight;
    private boolean historyArmed;
    private boolean presenting;
    private boolean typedRequestRejected;
    /**
     * Stable applier identity handed to the forward resolver. Keeping the
     * reference here means the resolver publishes resolved commands through a
     * function this producer owns rather than through a producer reference,
     * which keeps AudioManager the only entry point into the producer type.
     */
    private final AudioPresentationCommandResolver.ResolvedCommandApplier
            forwardCommandApplier = this::applyResolvedForwardCommand;
    private boolean reverseActive;
    private boolean reverseFrameOutput;
    private boolean hasLastReverseFrame;
    private boolean closed;
    private ScenePcmSource scenePcmSource;
    private final java.util.List<ScenePcmSource> pcmOverlays = new java.util.ArrayList<>();
    private AudioPresentationSink pendingSinkReplacement;

    /** Scene lifetime override; publication still uses this producer's sinks and captures. */
    public void setScenePcmSource(ScenePcmSource source) {
        assertOwnerThread();
        assertOpen();
        if (presenting) throw new IllegalStateException("cannot replace PCM during presentation");
        scenePcmSource = source;
        sink.onReverseBoundary();
    }

    private static final int MAX_PCM_OVERLAYS = 4;

    /**
     * Whether a forward packet depends only on audio-owned state. Scene PCM,
     * overlays, captures and recorded replays belong to code that runs with
     * the game, so they keep the presentation on the host.
     */
    public boolean canPresentAwayFromHost() {
        assertOwnerThread();
        return !closed && !presenting && smpsSession != null && captureCount == 0
                && scenePcmSource == null && pcmOverlays.isEmpty()
                && recordedReplayCount == 0 && activeReplay == null && outgoing == null;
    }

    private boolean canChangePcmOverlays() {
        assertOwnerThread();
        if (closed || presenting) return false;
        // A failed close during presentation or off-thread must not strand a silent slot.
        pcmOverlays.removeIf(ScenePcmSource::isClosed);
        return true;
    }

    public boolean hasPcmOverlayCapacity() {
        return canChangePcmOverlays() && pcmOverlays.size() < MAX_PCM_OVERLAYS;
    }

    public boolean pcmOverlaySlotsFull() {
        return canChangePcmOverlays() && pcmOverlays.size() == MAX_PCM_OVERLAYS;
    }

    /** Host-prepared additive voices; they share final PCM history, speaker and capture publication. */
    public void addPcmOverlay(ScenePcmSource source) {
        if (!hasPcmOverlayCapacity()) throw new IllegalStateException("PCM overlay capacity unavailable");
        pcmOverlays.add(Objects.requireNonNull(source));
    }

    public void removePcmOverlay(ScenePcmSource source) {
        assertOwnerThread();
        if (presenting) throw new IllegalStateException("Cannot close PCM overlay during presentation");
        pcmOverlays.remove(source);
    }

    public void pauseScenePcmSource() {
        if (scenePcmSource != null) {
            assertOwnerThread();
            scenePcmSource.onHostPause();
        }
    }

    public boolean resumeScenePcmSource() {
        if (scenePcmSource == null) return true;
        assertOwnerThread();
        return scenePcmSource.onHostResume();
    }

    private record PreparedPresentationRestore(
            AudioVoiceRegistry.PreparedSnapshotRestore registry,
            SmpsDriverSession.PreparedRestore session,
            AudioPresentationSnapshot.ForwardTiming timing) {
        private PreparedPresentationRestore {
            Objects.requireNonNull(registry, "registry");
        }
    }

    public AudioPresentationProducer(
            int sampleRate,
            int frameRate,
            int historyFrames,
            int crossfadeFrames,
            AudioVoiceRegistry registry,
            AudioPresentationCommandQueue commands,
            AudioPresentationMixer mixer,
            AudioPresentationSink sink) {
        this(sampleRate, frameRate, historyFrames, crossfadeFrames, registry,
                commands, mixer, sink, null, null, null, null,
                null, null, null);
    }

    public AudioPresentationProducer(
            int sampleRate,
            int frameRate,
            int historyFrames,
            int crossfadeFrames,
            AudioVoiceRegistry registry,
            AudioPresentationCommandQueue commands,
            AudioPresentationMixer mixer,
            AudioPresentationSink sink,
            SmpsDriverSession smpsSession) {
        this(sampleRate, frameRate, historyFrames, crossfadeFrames, registry,
                commands, mixer, sink, smpsSession, null, null, null,
                null, null, null);
    }

    public AudioPresentationProducer(
            int sampleRate,
            int frameRate,
            int historyFrames,
            int crossfadeFrames,
            AudioVoiceRegistry registry,
            AudioPresentationCommandQueue commands,
            AudioPresentationMixer mixer,
            AudioPresentationSink sink,
            SmpsDriverSession smpsSession,
            AudioPresentationForwardService forwardService,
            Consumer<AudioCommand> forwardCommandSink) {
        this(sampleRate, frameRate, historyFrames, crossfadeFrames, registry,
                commands, mixer, sink, smpsSession, null, forwardService,
                forwardCommandSink, null, null, null);
    }

    public AudioPresentationProducer(
            int sampleRate, int frameRate, int historyFrames,
            int crossfadeFrames, AudioVoiceRegistry registry,
            AudioPresentationCommandQueue commands,
            AudioPresentationMixer mixer, AudioPresentationSink sink,
            SmpsDriverSession smpsSession,
            AudioPresentationForwardService forwardService,
            AudioPresentationCommandResolver forwardResolver,
            AudioCommandTimeline forwardTimeline,
            AudioPresentationParityProbe forwardParity) {
        this(sampleRate, frameRate, historyFrames, crossfadeFrames, registry,
                commands, mixer, sink, smpsSession, null, forwardService,
                null, forwardResolver, forwardTimeline, forwardParity);
    }

    AudioPresentationProducer(
            int sampleRate,
            int frameRate,
            int historyFrames,
            int crossfadeFrames,
            AudioVoiceRegistry registry,
            AudioPresentationCommandQueue commands,
            AudioPresentationMixer mixer,
            AudioPresentationSink sink,
            Consumer<AudioPresentationCommand> commandApplier) {
        this(sampleRate, frameRate, historyFrames, crossfadeFrames, registry,
                commands, mixer, sink, null, commandApplier, null, null,
                null, null, null);
    }

    private AudioPresentationProducer(
            int sampleRate,
            int frameRate,
            int historyFrames,
            int crossfadeFrames,
            AudioVoiceRegistry registry,
            AudioPresentationCommandQueue commands,
            AudioPresentationMixer mixer,
            AudioPresentationSink sink,
            SmpsDriverSession smpsSession,
            Consumer<AudioPresentationCommand> commandApplier,
            AudioPresentationForwardService forwardService,
            Consumer<AudioCommand> forwardCommandSink,
            AudioPresentationCommandResolver forwardResolver,
            AudioCommandTimeline forwardTimeline,
            AudioPresentationParityProbe forwardParity) {
        if (sampleRate <= 0) {
            throw new IllegalArgumentException("sampleRate must be positive");
        }
        if (frameRate <= 0) {
            throw new IllegalArgumentException("frameRate must be positive");
        }
        if (historyFrames <= 0) {
            throw new IllegalArgumentException("historyFrames must be positive");
        }
        if (crossfadeFrames < 0) {
            throw new IllegalArgumentException(
                    "crossfadeFrames must be non-negative");
        }
        ownerThread = AudioPresentationHandover.currentOwner();
        this.sampleRate = sampleRate;
        this.frameRate = frameRate;
        maxStereoFrames = (sampleRate + frameRate - 1) / frameRate;
        this.crossfadeFrames = crossfadeFrames;
        this.registry = Objects.requireNonNull(registry, "registry");
        this.commands = Objects.requireNonNull(commands, "commands");
        this.mixer = Objects.requireNonNull(mixer, "mixer");
        if (mixer.maxStereoFrames() < maxStereoFrames) {
            throw new IllegalArgumentException(
                    "mixer capacity is smaller than the producer packet");
        }
        this.sink = requireCompatibleSink(sink);
        clock = new AudioFrameClock(sampleRate, frameRate);
        history = new PcmHistoryRing(historyFrames, false);
        silence = new short[maxStereoFrames * CHANNELS];
        reversePcm = new short[maxStereoFrames * CHANNELS];
        forwardPcm = new short[maxStereoFrames * CHANNELS];
        smpsSourcePcm = new short[Math.multiplyExact(
                Math.multiplyExact(maxStereoFrames, (int) MAX_FORWARD_RATE),
                CHANNELS)];
        frameView = new AudioPresentationFrameView(silence);
        this.smpsSession = smpsSession;
        this.forwardService = forwardService;
        this.forwardCommandSink = forwardService == null ? null
                : forwardResolver == null
                ? Objects.requireNonNull(forwardCommandSink,
                "forwardCommandSink") : null;
        this.forwardResolver = forwardResolver;
        this.forwardTimeline = forwardTimeline;
        this.forwardParity = forwardParity;
        if (forwardResolver != null) {
            Objects.requireNonNull(forwardService, "forwardService");
            Objects.requireNonNull(forwardTimeline, "forwardTimeline");
            Objects.requireNonNull(forwardParity, "forwardParity");
            forwardResolver.bindForwardExecutor(forwardCommandApplier);
        }
        if (smpsSession != null && !smpsSession.installed()) {
            smpsSession.install();
        }
        this.commandApplier =
                commandApplier != null ? commandApplier : registry::apply;
    }

    public enum PresentationResult {
        COMMITTED,
        COMMITTED_MUSIC_RESTORE,
        REQUEST_REJECTED
    }

    public PresentationResult present(long commandFrame, PresentationMode mode) {
        assertOwnerThread();
        assertOpen();
        Objects.requireNonNull(mode, "mode");
        if (presenting) {
            throw new IllegalStateException(
                    "audio presentation cannot be re-entered");
        }
        presenting = true;
        try {
            AudioFrameClock.Snapshot clockBefore =
                    mode == PresentationMode.FORWARD
                            && forwardResolver != null
                    ? clock.captureSnapshot() : null;
            typedRequestRejected = false;
            forwardMusicRestored = false;
            int stereoFrames = clock.samplesForNextFrame();
            short[] pcm;
            if (mode == PresentationMode.FORWARD) {
                pcm = smpsSession != null
                        ? presentSessionForward(stereoFrames)
                        : presentLegacyForward(stereoFrames);
                if (typedRequestRejected) {
                    clock.restoreSnapshot(clockBefore);
                    return PresentationResult.REQUEST_REJECTED;
                }
                applyReleaseCrossfade(pcm, stereoFrames);
                if (outgoing != null) mixOutgoing(pcm, stereoFrames);
                if (scenePcmSource != null) {
                    scenePcmSource.render(pcm, stereoFrames);
                }
                // The producer owns this list; presentation forbids registration changes.
                // Indexed traversal keeps the warmed frame path allocation-free.
                for (int index = 0; index < pcmOverlays.size(); index++) {
                    pcmOverlays.get(index).render(pcm, stereoFrames);
                }
                if (historyArmed) {
                    history.write(pcm, stereoFrames);
                }
                for (int index = 0; index < recordedReplayCount; index++) {
                    RecordedReplay replay = recordedReplays[index];
                    if (replay.recording) {
                        replay.recordedHistory.write(pcm, stereoFrames);
                    }
                }
            } else if (mode == PresentationMode.SILENT) {
                if (smpsSession != null) {
                    applyPendingSessionCommandsTransactionally();
                } else {
                    commands.applyPending(commandApplier);
                }
                if (smpsSession != null
                        && smpsSession.segaPcmTransportActive()) {
                    // The Z80's PCM loop is not silence-aware: it runs to its
                    // end or its stop request either way (Sound/Z80 Sound
                    // Driver.asm:4372-4424). Advancing it here keeps a muted
                    // frame from parking the driver inside the loop; the
                    // rendered bytes are discarded with the frame.
                    smpsSession.renderFrames(
                            smpsSourcePcm, 0, stereoFrames);
                }
                Arrays.fill(silence, 0, stereoFrames * CHANNELS, (short) 0);
                pcm = silence;
            } else {
                Arrays.fill(reversePcm, 0, stereoFrames * CHANNELS, (short) 0);
                if (activeReplay != null) {
                    activeReplay.cursor.readPrevious(reversePcm, stereoFrames);
                } else if (reverseCursor != null) {
                    reverseCursor.readPrevious(reversePcm, stereoFrames);
                }
                if ((reverseActive || activeReplay != null) && stereoFrames > 0) {
                    rememberLastReverseFrame(reversePcm, stereoFrames);
                }
                pcm = reversePcm;
            }

            frameView.update(pcm, stereoFrames, commandFrame, mode);
            sink.accept(frameView);
            for (int index = 0; index < captureCount; index++) {
                CaptureHandle capture = captures[index];
                if (capture != null) {
                    capture.onPresentationFrame(frameView);
                }
            }
            return forwardMusicRestored
                    ? PresentationResult.COMMITTED_MUSIC_RESTORE : PresentationResult.COMMITTED;
        } finally {
            presenting = false;
            if (pendingSinkReplacement != null) {
                AudioPresentationSink replacement = pendingSinkReplacement;
                pendingSinkReplacement = null;
                replaceSink(replacement);
            }
        }
    }

    public LiveCaptureAudioHandle attachCapture(int frameRate) {
        return attachCapture(frameRate, null);
    }

    /**
     * @param phase clock phase to resume from, or null to start from this
     *        producer's current phase. Used when a recording outlives the
     *        producer it was attached to: a rebuilt producer starts its clock
     *        at zero, and reseeding the lease from zero would jump the recorded
     *        audio relative to the video.
     */
    public LiveCaptureAudioHandle attachCapture(
            int frameRate, AudioFrameClock.Snapshot phase) {
        assertOwnerBoundary();
        if (frameRate <= 0) {
            throw new IllegalArgumentException("frameRate must be positive");
        }
        if (captureCount == captures.length) {
            throw new IllegalStateException(
                    "audio presentation capture capacity exhausted");
        }
        CaptureHandle capture = new CaptureHandle(frameRate,
                phase != null ? phase : clock.captureSnapshot());
        captures[captureCount++] = capture;
        return capture;
    }

    public void beginReverse(double rate) {
        assertOwnerBoundary();
        if (activeReplay != null) {
            throw new IllegalStateException("a recorded replay owns reverse audio presentation");
        }
        discardPreparedRestore(preparedSelectedRestore);
        preparedSelectedRestore = null;
        selectedRestore = null;
        selectedRestoreResolver = null;
        cancelReleaseCrossfade();
        reverseCursor = history.createReverseCursor();
        reverseCursor.setRate(rate);
        reverseActive = true;
        sink.onReverseBoundary();
    }

    public void setReverseRate(double rate) {
        assertOwnerBoundary();
        if (reverseCursor != null) {
            reverseCursor.setRate(rate);
        }
    }

    /**
     * Records final forward presentation packets into a separate bounded PCM
     * history. The recording never arms or changes developer rewind history;
     * pauses and reverse output do not append samples. Reaching the duration
     * bound drops the oldest samples, and reverse exhaustion yields silence.
     */
    public RecordedReplay recordReplay(int maxSeconds) {
        assertOwnerBoundary();
        if (maxSeconds < 1 || maxSeconds > MAX_REPLAY_SECONDS) {
            throw new IllegalArgumentException("replay duration must be between 1 and 120 seconds");
        }
        if (recordedReplayCount == recordedReplays.length) {
            throw new IllegalStateException("recorded audio replay capacity exhausted");
        }
        int capacityFrames = Math.multiplyExact(sampleRate, maxSeconds);
        Math.multiplyExact(capacityFrames, CHANNELS);
        RecordedReplay replay = new RecordedReplay(capacityFrames);
        recordedReplays[recordedReplayCount++] = replay;
        return replay;
    }

    /** Presentation-only reverse ownership, independent of logical rewind. */
    public boolean isReplayReverseActive() {
        return activeReplay != null;
    }

    /**
     * Internal owner-thread handle for a captured presentation. Beginning
     * reverse seals the recording; stopping keeps the sealed clip available
     * for another playback. Closing releases its history and recording slot.
     * None of these operations restore or stop sound-driver or voice state.
     */
    public final class RecordedReplay implements AutoCloseable {
        private PcmHistoryRing recordedHistory;
        private PcmHistoryRing.ReverseCursor cursor;
        private boolean recording = true;
        private boolean replayClosed;

        private RecordedReplay(int capacityFrames) {
            recordedHistory = new PcmHistoryRing(capacityFrames);
        }

        public void beginReverse(double rate) {
            assertUsable();
            if (reverseActive || activeReplay != null) {
                throw new IllegalStateException("another owner already presents reverse audio");
            }
            PcmHistoryRing.ReverseCursor preparedCursor = recordedHistory.createReverseCursor();
            preparedCursor.setRate(rate);
            // A sink failure must leave this recording and the existing
            // presentation state usable for a retry.
            sink.onReverseBoundary();
            cancelReleaseCrossfade();
            cursor = preparedCursor;
            recording = false;
            activeReplay = this;
        }

        public void setRate(double rate) {
            assertUsable();
            if (cursor != null) {
                cursor.setRate(rate);
            }
        }

        /** Stops only this clip's reverse presentation; live audio resumes in place. */
        public void stop() {
            assertUsable();
            if (activeReplay != this) {
                return;
            }
            // Flush queued reverse packets before releasing ownership. A
            // failure leaves the same cursor selected for a retry.
            sink.onReverseBoundary();
            cursor = null;
            activeReplay = null;
            armReleaseCrossfade();
        }

        public boolean isClosed() {
            return replayClosed;
        }

        @Override
        public void close() {
            if (replayClosed) {
                return;
            }
            stop();
            release();
            removeRecording();
        }

        /**
         * Releases a creator resource even if its sink cannot flush. The boundary
         * failure is still reported, but cannot strand audible reverse ownership
         * after a session has discarded its resources. Explicit stop remains retryable.
         */
        public void dispose() {
            if (replayClosed) return;
            assertOwnerBoundary();
            try { close(); }
            finally {
                if (!replayClosed) {
                    if (activeReplay == this) {
                        activeReplay = null;
                        armReleaseCrossfade();
                    }
                    release();
                    removeRecording();
                }
            }
        }

        private void removeRecording() {
            for (int index = 0; index < recordedReplayCount; index++) {
                if (recordedReplays[index] == this) {
                    int remaining = recordedReplayCount - index - 1;
                    if (remaining > 0) {
                        System.arraycopy(recordedReplays, index + 1,
                                recordedReplays, index, remaining);
                    }
                    recordedReplays[--recordedReplayCount] = null;
                    break;
                }
            }
        }

        private void assertUsable() {
            assertOwnerBoundary();
            if (replayClosed) {
                throw new IllegalStateException("recorded audio replay is closed");
            }
        }

        private void release() {
            replayClosed = true;
            recording = false;
            cursor = null;
            recordedHistory = null;
        }
    }

    /**
     * Forward playback rate in the bounded 0.25–32 range, 1.0 being real time.
     * Fractional source-frame phase survives presentation, rollback and rewind.
     * The rate renders that many frames of source audio into one outer-frame packet, the mirror
     * of {@code PcmHistoryRing.ReverseCursor}'s rate in reverse, so a caller
     * running the simulation faster than real time hears it speed up and pitch
     * up together instead of drifting out of sync with the picture. NaN and
     * non-positive rates fall back to real time.
     */
    public void setForwardRate(double rate) {
        assertOwnerBoundary();
        forwardRate = Double.isNaN(rate) || rate <= 0.0
                ? 1.0
                : Math.clamp(rate, 0.25, MAX_FORWARD_RATE);
    }

    public void endReverse() {
        endReverse(true);
    }

    /**
     * Commits the selected reverse target. Fresh level-boundary targets may
     * retain their newly initialized SFX because they were created after the
     * rewindable segment ended, rather than being transient voices restored
     * from the selected pre-boundary frame.
     */
    public void endReverse(boolean stopTransientVoices) {
        assertOwnerBoundary();
        if (!reverseActive) {
            return;
        }
        if (selectedRestore != null) {
            if (preparedSelectedRestore == null) {
                preparedSelectedRestore = preparePresentationRestore(
                        selectedRestore, selectedRestoreResolver);
            }
            commitPreparedRestore(preparedSelectedRestore);
        }
        if (stopTransientVoices) {
            stopTransientVoicesAtomically();
        }
        history.commitReverseCursor(reverseCursor);
        reverseCursor = null;
        reverseActive = false;
        selectedRestore = null;
        selectedRestoreResolver = null;
        preparedSelectedRestore = null;
        armReleaseCrossfade();
        sink.onReverseBoundary();
    }

    public void clearHistory() {
        assertOwnerBoundary();
        resetHistoryStorage();
        selectedRestore = null;
        selectedRestoreResolver = null;
        discardPreparedRestore(preparedSelectedRestore);
        preparedSelectedRestore = null;
        if (activeReplay == null) {
            cancelReleaseCrossfade();
        }
    }

    private void resetHistoryStorage() {
        if (historyArmed) history.clear();
        else history.releaseStorage();
    }

    public void setHistoryArmed(boolean armed) {
        assertOwnerBoundary();
        // A parked consumer disarms temporarily. Keep its samples and any
        // held cursor until a hard boundary, then reclaim unused storage.
        if (armed && !historyArmed) history.prepareStorage();
        historyArmed = armed;
    }

    public AudioPresentationSnapshot snapshot() {
        assertOwnerBoundary();
        return registry.snapshot(forwardTiming());
    }

    public boolean areSfxRequestsBlocked() {
        assertOwnerBoundary();
        return registry.areSfxRequestsBlocked();
    }

    /**
     * Read-only identity/state fingerprint used by transactional-release
     * diagnostics. Mutable runtime objects are represented by opaque,
     * collision-free reference-identity tokens so taking the fingerprint
     * cannot perturb presentation state or expose those objects to callers.
     */
    public TransactionFingerprint transactionFingerprint() {
        assertOwnerBoundary();
        IdentityFingerprint[] voiceIdentities =
                new IdentityFingerprint[registry.orderedVoiceCount()];
        for (int index = 0; index < registry.orderedVoiceCount(); index++) {
            voiceIdentities[index] = identityFingerprint(
                    registry.orderedVoiceAt(index));
        }
        return new TransactionFingerprint(
                clock.captureSnapshot(),
                history.diagnosticSnapshot(),
                identityFingerprint(smpsSession),
                List.of(voiceIdentities),
                reverseCursor != null ? reverseCursor.state() : null,
                identityFingerprint(selectedRestore),
                identityFingerprint(selectedRestoreResolver),
                identityFingerprint(preparedSelectedRestore),
                releaseCrossfadeRemaining,
                lastReverseLeft,
                lastReverseRight,
                historyArmed,
                reverseActive,
                reverseFrameOutput,
                hasLastReverseFrame,
                captureCount, forwardTiming());
    }

    private AudioPresentationSnapshot.ForwardTiming forwardTiming() {
        return new AudioPresentationSnapshot.ForwardTiming(
                sourceFramePhase, sourceFrameSamples, sourceSampleRemainder);
    }

    private void restoreForwardTiming(AudioPresentationSnapshot.ForwardTiming timing) {
        sourceFramePhase = timing.phase();
        sourceFrameSamples = timing.frameSamples();
        sourceSampleRemainder = timing.sampleRemainder();
    }

    /**
     * Immutable diagnostic fingerprint for atomic rewind-release verification.
     * Runtime voices, resolvers, and prepared tokens are represented by
     * opaque reference-identity fingerprints; no live mutable object is
     * directly accessible through this snapshot.
     */
    public record TransactionFingerprint(
            AudioFrameClock.Snapshot clock,
            PcmHistoryRing.DiagnosticSnapshot history,
            IdentityFingerprint smpsSessionIdentity,
            List<IdentityFingerprint> voiceIdentities,
            PcmHistoryRing.CursorState reverseCursor,
            IdentityFingerprint selectedRestoreIdentity,
            IdentityFingerprint selectedRestoreResolverIdentity,
            IdentityFingerprint preparedSelectedRestoreIdentity,
            int releaseCrossfadeRemaining,
            short lastReverseLeft,
            short lastReverseRight,
            boolean historyArmed,
            boolean reverseActive,
            boolean reverseFrameOutput,
            boolean hasLastReverseFrame,
            int captureCount,
            AudioPresentationSnapshot.ForwardTiming forwardTiming) {
        public TransactionFingerprint {
            voiceIdentities = List.copyOf(voiceIdentities);
        }
    }

    /**
     * Opaque, collision-free reference identity used only in diagnostics.
     */
    public record IdentityFingerprint(long token) {
    }

    private IdentityFingerprint identityFingerprint(Object reference) {
        return new IdentityFingerprint(
                diagnosticIdentityTokens.tokenFor(reference));
    }

    /**
     * Assigns stable, collision-free diagnostic ids without keeping runtime
     * voices, snapshots, or resolvers alive.
     */
    private static final class IdentityTokenRegistry {
        private final List<TokenEntry> entries = new ArrayList<>();
        private long nextToken = 1;

        private long tokenFor(Object reference) {
            if (reference == null) {
                return 0;
            }
            for (int index = entries.size() - 1; index >= 0; index--) {
                TokenEntry entry = entries.get(index);
                Object existing = entry.reference().get();
                if (existing == null) {
                    entries.remove(index);
                } else if (existing == reference) {
                    return entry.token();
                }
            }
            long token = nextToken++;
            if (token == 0) {
                throw new IllegalStateException(
                        "diagnostic identity token space exhausted");
            }
            entries.add(new TokenEntry(new WeakReference<>(reference), token));
            return token;
        }

        private record TokenEntry(
                WeakReference<Object> reference, long token) {
        }
    }

    public void restore(
            AudioPresentationSnapshot snapshot,
            AudioPresentationDependencyResolver resolver,
            boolean preservePresentation) {
        assertOwnerBoundary();
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(resolver, "resolver");
        if (preservePresentation && reverseActive) {
            discardPreparedRestore(preparedSelectedRestore);
            preparedSelectedRestore = null;
            selectedRestore = snapshot;
            selectedRestoreResolver = resolver;
            return;
        }
        commitPreparedRestore(preparePresentationRestore(snapshot, resolver));
        if (!preservePresentation) {
            resetHistoryStorage();
            reverseCursor = null;
            reverseActive = false;
            selectedRestore = null;
            selectedRestoreResolver = null;
            discardPreparedRestore(preparedSelectedRestore);
            preparedSelectedRestore = null;
            cancelReleaseCrossfade();
        }
    }

    public void prepareSelectedRestore() {
        assertOwnerBoundary();
        if (selectedRestore == null || preparedSelectedRestore != null) {
            return;
        }
        preparedSelectedRestore = preparePresentationRestore(
                selectedRestore, selectedRestoreResolver);
    }

    /**
     * Prepares and publishes a reverse-release selection atomically. Failed
     * dependency resolution leaves the prior selection, prepared token,
     * registry, history, and reverse cursor untouched.
     */
    public void prepareRestoreSelection(
            AudioPresentationSnapshot snapshot,
            AudioPresentationDependencyResolver resolver) {
        assertOwnerBoundary();
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(resolver, "resolver");
        PreparedPresentationRestore prepared =
                preparePresentationRestore(snapshot, resolver);
        discardPreparedRestore(preparedSelectedRestore);
        selectedRestore = snapshot;
        selectedRestoreResolver = resolver;
        preparedSelectedRestore = prepared;
    }

    /**
     * Discards only the reverse-release selection. This is used when a
     * manager-owned backend commit fails after this attempt prepared the
     * producer, restoring the exact pre-attempt transaction fingerprint.
     */
    public void discardPreparedRestoreSelection() {
        assertOwnerBoundary();
        discardPreparedRestore(preparedSelectedRestore);
        selectedRestore = null;
        selectedRestoreResolver = null;
        preparedSelectedRestore = null;
    }

    private PreparedPresentationRestore preparePresentationRestore(
            AudioPresentationSnapshot snapshot,
            AudioPresentationDependencyResolver resolver) {
        if (snapshot.forwardTiming().frameSamples() > maxStereoFrames
                || snapshot.forwardTiming().sampleRemainder() >= frameRate) {
            throw new IllegalArgumentException("forward audio timing does not match producer clock");
        }
        SmpsDriverSession.PreparedRestore preparedSession = null;
        if (smpsSession != null) {
            if (snapshot.smpsSession() == null
                    || snapshot.smpsLogical() == null) {
                throw new IllegalArgumentException(
                        "session presentation restore requires one SMPS "
                                + "session/logical snapshot pair");
            }
            preparedSession = smpsSession.prepareRestore(
                    snapshot.smpsSession(), snapshot.smpsLogical(),
                    new SmpsDriverSession.DacDependencyResolver() {
                        @Override
                        public com.openggf.audio.smps.DacData resolve(
                                com.openggf.audio.rewind.SmpsSourceDescriptor source) {
                            return resolver.resolveDac(source);
                        }

                        @Override
                        public com.openggf.audio.smps.SmpsLoadReadiness
                                resolveReadiness(
                                com.openggf.audio.rewind.SmpsSourceDescriptor source) {
                            return resolver.resolveSmpsLoadReadiness(source);
                        }
                    });
        }
        AudioVoiceRegistry.PreparedSnapshotRestore preparedRegistry =
                registry.prepareSnapshotRestore(snapshot, resolver);
        return new PreparedPresentationRestore(
                preparedRegistry, preparedSession, snapshot.forwardTiming());
    }

    private void commitPreparedRestore(
            PreparedPresentationRestore restore) {
        Objects.requireNonNull(restore, "restore");
        if (smpsSession == null) {
            registry.commitPreparedRestore(restore.registry());
            restoreForwardTiming(restore.timing());
            return;
        }
        if (restore.session() == null) {
            throw new IllegalArgumentException(
                    "prepared restore has no session memento");
        }
        SmpsDriverSession.LiveMutationToken sessionMutation =
                smpsSession.captureLiveMutation();
        AudioVoiceRegistry.LiveMutationToken registryMutation = null;
        boolean registryCommitted = false;
        boolean sessionCommitted = false;
        try {
            registryMutation = registry.captureLiveMutation();
            smpsSession.commitRestore(restore.session());
            registry.commitPreparedRestoreState(restore.registry());
            registry.reapplySessionControls();
            registry.prepareLiveMutationCommit(registryMutation);
            smpsSession.prepareLiveMutationCommit(sessionMutation);
            registry.commitLiveMutation(registryMutation);
            registryCommitted = true;
            smpsSession.commitLiveMutation(sessionMutation);
            sessionCommitted = true;
        } catch (RuntimeException failure) {
            if (registryMutation != null && !registryCommitted) {
                try {
                    registry.rollbackLiveMutation(registryMutation);
                } catch (RuntimeException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
            }
            if (!sessionCommitted) {
                try {
                    smpsSession.rollbackLiveMutation(sessionMutation);
                } catch (RuntimeException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
            }
            throw failure;
        }
        restoreForwardTiming(restore.timing());
        try {
            registry.publishPreparedRestoreDiagnostics(restore.registry());
        } catch (RuntimeException ignored) {
            // Observer failures cannot roll back or reject committed audio.
        }
        publishSessionDiagnosticsQuarantined(registryMutation);
    }

    private void discardPreparedRestore(
            PreparedPresentationRestore restore) {
        if (restore != null) {
            registry.discardPreparedRestore(restore.registry());
        }
    }

    private void stopTransientVoicesAtomically() {
        if (smpsSession == null) {
            registry.stopTransientVoices();
            return;
        }
        SmpsDriverSession.LiveMutationToken sessionMutation =
                smpsSession.captureLiveMutation();
        AudioVoiceRegistry.LiveMutationToken registryMutation = null;
        boolean registryCommitted = false;
        boolean sessionCommitted = false;
        try {
            registryMutation = registry.captureLiveMutation();
            smpsSession.applyCommand(new SmpsSessionCommand.StopAllSfx());
            registry.stopTransientVoices();
            registry.prepareLiveMutationCommit(registryMutation);
            smpsSession.prepareLiveMutationCommit(sessionMutation);
            registry.commitLiveMutation(registryMutation);
            registryCommitted = true;
            smpsSession.commitLiveMutation(sessionMutation);
            sessionCommitted = true;
            publishSessionDiagnosticsQuarantined(registryMutation);
        } catch (RuntimeException failure) {
            if (registryMutation != null && !registryCommitted) {
                try {
                    registry.rollbackLiveMutation(registryMutation);
                } catch (RuntimeException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
            }
            if (!sessionCommitted) {
                try {
                    smpsSession.rollbackLiveMutation(sessionMutation);
                } catch (RuntimeException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
            }
            throw failure;
        }
    }

    /** Applies rewind resynchronization as one session/registry mutation. */
    public void stopTransientVoicesThenApplyPendingCommandsAtOwnerBoundary() {
        assertOwnerBoundary();
        if (smpsSession == null) {
            registry.stopTransientVoices();
            commands.applyPending(commandApplier);
            return;
        }
        SmpsDriverSession.LiveMutationToken sessionMutation =
                smpsSession.captureLiveMutation();
        AudioVoiceRegistry.LiveMutationToken registryMutation = null;
        AudioPresentationCommandQueue.PendingBatch commandBatch = null;
        boolean registryCommitted = false;
        boolean sessionCommitted = false;
        boolean commandsCommitted = false;
        try {
            registryMutation = registry.captureLiveMutation();
            commandBatch = commands.capturePendingBatch();
            smpsSession.applyCommand(new SmpsSessionCommand.StopAllSfx());
            registry.stopTransientVoices();
            applySessionBatch(commandBatch, false);
            prepareSessionCommandCommit(
                    commandBatch, registryMutation, sessionMutation);
            registry.commitLiveMutation(registryMutation);
            registryCommitted = true;
            boolean restoredOverride = smpsSession.restoredMusicOverrideInLiveMutation();
            smpsSession.commitLiveMutation(sessionMutation);
            sessionCommitted = true;
            commands.commitPendingBatch(commandBatch);
            commandsCommitted = true;
            if (restoredOverride && forwardService != null) {
                forwardService.onMusicOverrideRestored();
            }
            publishSessionDiagnosticsQuarantined(registryMutation);
        } catch (RuntimeException failure) {
            if (registryMutation != null && !registryCommitted) {
                try {
                    registry.rollbackLiveMutation(registryMutation);
                } catch (RuntimeException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
            }
            if (!sessionCommitted) {
                try {
                    smpsSession.rollbackLiveMutation(sessionMutation);
                } catch (RuntimeException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
            }
            if (commandBatch != null && !commandsCommitted) {
                try {
                    commands.rollbackPendingBatch(commandBatch);
                } catch (RuntimeException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
            }
            throw failure;
        }
    }

    public void stopTransientVoicesAtOwnerBoundary() {
        assertOwnerBoundary();
        stopTransientVoicesAtomically();
    }

    /**
     * Fully drains commands queued while reverse output owned the frame
     * boundary. Session-backed presentation retains the complete captured
     * prefix until the registry/session composite commit, so any failure
     * leaves the original order exactly retryable. The standalone Task-6
     * compatibility path retains its legacy per-command consumption. Callers
     * must capture boundary state only after this method returns normally.
     */
    public void applyPendingCommandsAtOwnerBoundary() {
        assertOwnerBoundary();
        if (smpsSession != null) {
            applyPendingSessionCommandsTransactionally();
        } else {
            commands.applyPending(commandApplier);
        }
    }

    /** Check the proposed sink before moving any live capture or source ownership. */
    public boolean canCrossfadeFrom(AudioPresentationProducer previous, int ticks, AudioPresentationSink replacement) {
        if (closed || previous == null || previous.closed || previous == this || outgoing != null
                || ticks <= 0 || ticks > Integer.MAX_VALUE / sampleRate
                || smpsSession == null || previous.smpsSession == null
                || previous.frameRate != frameRate || previous.sampleRate != sampleRate) return false;
        assertOwnerBoundary();
        previous.assertOwnerBoundary();
        var target = replacement == null ? sink : replacement;
        // Independent no-device presentations have no queued device buffers to transfer.
        return previous.sink == target || previous.sink instanceof NoDeviceAudioSink && target instanceof NoDeviceAudioSink;
    }

    /**
     * Keep a shared device sink or independent no-device sinks running while the
     * retiring driver plays out, without admitting further requests to it.
     * The mixed samples go through the ordinary history and capture taps.
     */
    public void crossfadeFrom(AudioPresentationProducer previous, int ticks) {
        if (!canCrossfadeFrom(previous, ticks, null)) {
            throw new IllegalArgumentException("Incompatible audio handoff");
        }
        blendSamples = Math.max(1, Math.multiplyExact(ticks, sampleRate) / frameRate);
        blendedSamples = 0;
        previous.sink = new NoDeviceAudioSink(sampleRate);
        previous.retireOutgoing();
        clock.restoreSnapshot(previous.clock.captureSnapshot());
        // The retiring session supplies only a mixed tail. Move the single
        // output timeline's backing store *after* compatibility checks. Its
        // old samples must never become readable in the next world. Give the
        // retired graph our unused timeline so close cannot wipe the new PCM.
        var scratch = history;
        history = previous.history;
        previous.history = scratch;
        history.startNewTimeline();
        historyArmed = previous.historyArmed;
        previous.historyArmed = false;
        outgoing = previous;
    }

    private void mixOutgoing(short[] pcm, int frames) {
        outgoing.smpsSession.setMixGains(musicGain, sfxGain);
        // Keep the old voice/driver timing, including fractional playback, but
        // never poll the request mailbox now owned by the new producer.
        short[] tail;
        outgoing.registry.beginRendering();
        try {
            tail = outgoing.mixSessionForwardAtRate(frames);
        } finally {
            outgoing.registry.endRendering();
        }
        for (int frame = 0; frame < frames && blendedSamples < blendSamples; frame++) {
            int elapsed = ++blendedSamples;
            int i = frame * CHANNELS;
            pcm[i] = crossfade(tail[i], pcm[i], elapsed, blendSamples);
            pcm[i + 1] = crossfade(tail[i + 1], pcm[i + 1], elapsed, blendSamples);
        }
        if (blendedSamples == blendSamples) retireOutgoing();
    }

    private void retireOutgoing() {
        if (outgoing != null) {
            var previous = outgoing;
            outgoing = null;
            previous.close();
        }
    }

    public void replaceSink(AudioPresentationSink sink) {
        assertOwnerThread();
        assertOpen();
        AudioPresentationSink replacement = requireCompatibleSink(sink);
        if (replacement == this.sink) {
            return;
        }
        // accept() may report a speaker failure while the final frame is being
        // published. Finish its capture/history boundary before closing the sink.
        if (presenting) {
            if (pendingSinkReplacement != null && pendingSinkReplacement != replacement) {
                pendingSinkReplacement.close();
            }
            pendingSinkReplacement = replacement;
            return;
        }
        AudioPresentationSink previous = this.sink;
        this.sink = replacement;
        try {
            previous.close();
        } finally {
            if (scenePcmSource != null) scenePcmSource.onSpeakerFailure();
        }
    }

    /**
     * Whether this producer has released its capture leases. {@link #close()}
     * marks every lease closed and detaches it before any teardown step that
     * can throw, so an owner may use this to decide whether a failed
     * {@code close()} still detached the leases it held.
     */
    public boolean isClosed() {
        return closed;
    }

    /**
     * Scales music and sound-effect output: PCM voices in the mixer, chip
     * channels by the track kind that last drove them. Presentation only; the
     * driver, snapshots and history inputs are unaffected.
     */
    public void setMixGains(int musicGain, int sfxGain) {
        if (musicGain == this.musicGain && sfxGain == this.sfxGain) {
            return;
        }
        this.musicGain = musicGain;
        this.sfxGain = sfxGain;
        mixer.setGains(musicGain, sfxGain);
        if (smpsSession != null) {
            smpsSession.setMixGains(musicGain, sfxGain);
        }
    }

    /** Requests a live FM core switch on the active SMPS session, if present. */
    public void setFmCore(com.openggf.audio.synth.FmCoreSelection target) {
        Objects.requireNonNull(target, "target");
        if (smpsSession != null) {
            smpsSession.setFmCore(target);
        }
    }

    public void close() {
        assertOwnerThread();
        if (closed) {
            return;
        }
        closed = true;
        retireOutgoing();
        pcmOverlays.clear();
        for (int index = 0; index < captureCount; index++) {
            CaptureHandle capture = captures[index];
            if (capture != null) {
                capture.closed = true;
                captures[index] = null;
            }
        }
        captureCount = 0;
        for (int index = 0; index < recordedReplayCount; index++) {
            recordedReplays[index].release();
            recordedReplays[index] = null;
        }
        recordedReplayCount = 0;
        activeReplay = null;
        PreparedPresentationRestore prepared =
                preparedSelectedRestore;
        preparedSelectedRestore = null;
        selectedRestore = null;
        selectedRestoreResolver = null;
        try {
            discardPreparedRestore(prepared);
        } finally {
            try {
                registry.clear();
            } finally {
                try {
                    history.releaseStorage();
                } finally {
                    try {
                        sink.close();
                    } finally {
                        if (smpsSession != null) {
                            smpsSession.close();
                        }
                    }
                }
            }
        }
    }

    private short[] presentLegacyForward(int stereoFrames) {
        commands.applyPending(commandApplier);
        registry.beginRendering();
        try {
            registry.serviceOuterFrame();
            if (forwardRate < 1.0) return mixSessionForwardAtRate(stereoFrames);
            return forwardRate > 1.0
                    ? mixForwardResampled(stereoFrames)
                    : mixer.mix(registry, stereoFrames);
        } finally {
            registry.endRendering();
        }
    }

    private void resolveForwardRequest(AudioCommand command) {
        if (resolvingBoundary == null || resolvingBatch != null) {
            throw new IllegalStateException("one request boundary produced multiple consequences");
        }
        AudioPresentationCommandResolver.ResolutionBatch candidate =
                forwardResolver.beginResolutionBatch(resolvingBoundary.sfxHeaderTranspose());
        resolvingBatch = candidate;
        try {
            resolvingResult = candidate.resolve(command, resolvingBoundary.packageTrack());
            if (resolvingResult instanceof AudioPresentationCommandResolver.CompleteSuccess) {
                resolvingBoundary.reserveOutcome(candidate.reservation());
            }
        } catch (RuntimeException failure) {
            try {
                candidate.rollback();
            } catch (RuntimeException rollbackFailure) {
                failure.addSuppressed(rollbackFailure);
            }
            resolvingBatch = null;
            resolvingResult = null;
            throw failure;
        }
    }

    private short[] presentSessionForward(int stereoFrames) {
        double phaseBefore = sourceFramePhase;
        int samplesBefore = sourceFrameSamples;
        int remainderBefore = sourceSampleRemainder;
        SmpsDriverSession.LiveMutationToken sessionMutation = null;
        AudioVoiceRegistry.LiveMutationToken registryMutation = null;
        AudioPresentationCommandQueue.PendingBatch commandBatch = null;
        boolean registryCommitted = false;
        boolean sessionCommitted = false;
        boolean commandsCommitted = false;
        AudioPresentationForwardService.ForwardBoundary forwardBoundary = null;
        boolean forwardCommitted = false;
        AudioPresentationCommandResolver.ResolutionBatch requestBatch = null;
        AudioPresentationCommandResolver.AppliedOutcome requestOutcome = null;
        AudioCommandTimeline.PreparedAppend timelineAppend = null;
        com.openggf.audio.rewind.AudioTimelineInternalAccess.PreparedNativePause nativeAppend = null;
        Runnable parityCommit = null;
        AudioPresentationForwardService.CommittedReceipt requestReceipt = null;
        boolean loadBlocked = smpsSession.blocksForwardRequestConsumption();
        try {
            if (!loadBlocked && forwardService != null) {
                forwardBoundary = forwardService.beginForwardBoundary();
                forwardBoundary.setSfxBlockedBeforeDispatch(registry.blocksSfxBeforeDispatch());
                if (forwardResolver == null) {
                    forwardBoundary.service(forwardCommandSink);
                } else {
                    AudioPresentationCommandResolver.ResolutionResult result;
                    resolvingBoundary = forwardBoundary;
                    try {
                        forwardBoundary.service(resolveRequestSink);
                    } finally {
                        requestBatch = resolvingBatch;
                        result = resolvingResult;
                        resolvingBoundary = null;
                        resolvingBatch = null;
                        resolvingResult = null;
                    }
                    if (result instanceof AudioPresentationCommandResolver.Failure) {
                        requestBatch.rollback();
                        forwardBoundary.rollback();
                        Arrays.fill(silence, 0,
                                stereoFrames * CHANNELS, (short) 0);
                        typedRequestRejected = true;
                        return silence;
                    }
                }
            }
            sessionMutation = smpsSession.captureLiveMutation();
            registryMutation = registry.captureLiveMutation();
            if (forwardBoundary != null && forwardBoundary.nativePauseRequest() != null) {
                applyResolvedSessionCommand(forwardBoundary.nativePauseRequest());
            }
            if (!loadBlocked && !(forwardService instanceof com.openggf.audio.AudioNativePauseAccess.Mailbox
                    && !(forwardService instanceof AudioRequestService)
                    && smpsSession.nativePauseBlocksDirectRequests())) {
                commandBatch = commands.capturePendingBatch();
                applySessionBatch(commandBatch, true);
            }
            if (requestBatch != null) {
                requestOutcome = requestBatch.apply();
                forwardBoundary.applyOutcome(requestOutcome);
            }
            boolean restoredOverride = smpsSession.restoredMusicOverrideInLiveMutation();
            if (restoredOverride && forwardBoundary != null) {
                forwardService.onMusicOverrideRestored();
            }
            boolean restoreWasPending = registry.musicOverrideRestorePending();
            registry.beginRendering();
            forwardSfxTrackStopped = false;
            forwardNativePauseConsumed = null;
            short[] pcm = mixSessionForwardAtRate(stereoFrames);
            registry.endRendering();
            if (forwardBoundary != null && (forwardMusicRestored
                    || (!restoreWasPending && registry.musicOverrideRestorePending()))) {
                // Request state follows the coordination flag even when the
                // voice itself requires a queued presentation restore.
                forwardService.onMusicOverrideRestored();
            }
            if (forwardBoundary != null && forwardNativePauseConsumed != null) {
                forwardBoundary.onNativePauseConsumed();
            }
            if (forwardBoundary != null && forwardSfxTrackStopped) {
                forwardBoundary.onSfxTrackStop();
            }
            if (commandBatch != null) {
                prepareSessionCommandCommit(
                        commandBatch, registryMutation, sessionMutation);
            } else {
                registry.prepareLiveMutationCommit(registryMutation);
                smpsSession.prepareLiveMutationCommit(sessionMutation);
            }
            if (requestBatch != null) {
                requestBatch.prepareCommit();
                forwardBoundary.prepareCommit();
                List<AudioCommand> durableRequests =
                        List.of(requestOutcome.request());
                timelineAppend = forwardTimeline.prepareAppend(durableRequests, forwardBoundary.packageTrack());
                parityCommit = forwardParity.prepareCommandSubmissions(
                        durableRequests.size());
            } else if (forwardBoundary != null && forwardResolver != null) {
                forwardBoundary.prepareCommit();
            }
            if (forwardBoundary != null && forwardNativePauseConsumed != null && forwardTimeline != null) {
                nativeAppend = com.openggf.audio.rewind.AudioTimelineInternalAccess.prepareNativePause(
                        forwardTimeline, forwardNativePauseConsumed, forwardService.snapshot(),
                        requestBatch == null ? 0 : 1);
            }
            registry.commitLiveMutation(registryMutation);
            registryCommitted = true;
            smpsSession.commitLiveMutation(sessionMutation);
            sessionCommitted = true;
            if (commandBatch != null) {
                commands.commitPendingBatch(commandBatch);
                commandsCommitted = true;
            }
            if (requestBatch != null) {
                requestBatch.commit();
                timelineAppend.commit();
                parityCommit.run();
            }
            // The native edge records actual service consumption, after the
            // resolved commands above have reached the session. Setting its
            // pending latch earlier is not itself a serviced history event.
            if (nativeAppend != null) nativeAppend.commit();
            if (forwardTimeline != null) smpsSession.setNativeHistoryCursor(
                    com.openggf.audio.rewind.AudioTimelineInternalAccess.cursor(forwardTimeline));
            if (forwardBoundary != null) {
                requestReceipt = forwardBoundary.commit();
                forwardCommitted = true;
            }
            if ((restoredOverride || forwardMusicRestored) && forwardBoundary == null && forwardService != null) {
                forwardService.onMusicOverrideRestored();
            }
            if (requestBatch != null) {
                requestBatch.publishDiagnostics(requestReceipt);
            }
            publishSessionDiagnosticsQuarantined(registryMutation);
            if (requestReceipt != null) {
                forwardBoundary.publishDiagnostics(requestReceipt);
            }
            return pcm;
        } catch (RuntimeException failure) {
            if (!sessionCommitted) {
                sourceFramePhase = phaseBefore;
                sourceFrameSamples = samplesBefore;
                sourceSampleRemainder = remainderBefore;
            }
            if (registryMutation != null && !registryCommitted) {
                try {
                    registry.rollbackLiveMutation(registryMutation);
                } catch (RuntimeException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
            }
            if (sessionMutation != null && !sessionCommitted) {
                try {
                    smpsSession.rollbackLiveMutation(sessionMutation);
                } catch (RuntimeException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
            }
            if (commandBatch != null && !commandsCommitted) {
                try {
                    commands.rollbackPendingBatch(commandBatch);
                } catch (RuntimeException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
            }
            if (forwardBoundary != null && !forwardCommitted) {
                try {
                    forwardBoundary.rollback();
                } catch (RuntimeException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
            }
            if (requestBatch != null) {
                try {
                    requestBatch.rollback();
                } catch (RuntimeException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
            }
            throw failure;
        }
    }

    void applyResolvedForwardCommand(
            AudioCommand request,
            AudioPresentationCommand resolved) {
        if (smpsSession == null) {
            commandApplier.accept(resolved);
        } else {
            applyResolvedSessionCommand(resolved);
        }
    }

    private void applyPendingSessionCommandsTransactionally() {
        SmpsDriverSession.LiveMutationToken sessionMutation =
                smpsSession.captureLiveMutation();
        AudioVoiceRegistry.LiveMutationToken registryMutation = null;
        AudioPresentationCommandQueue.PendingBatch commandBatch = null;
        boolean registryCommitted = false;
        boolean sessionCommitted = false;
        boolean commandsCommitted = false;
        try {
            registryMutation = registry.captureLiveMutation();
            commandBatch = commands.capturePendingBatch();
            applySessionBatch(commandBatch, false);
            prepareSessionCommandCommit(
                    commandBatch, registryMutation, sessionMutation);
            registry.commitLiveMutation(registryMutation);
            registryCommitted = true;
            boolean restoredOverride = smpsSession.restoredMusicOverrideInLiveMutation();
            smpsSession.commitLiveMutation(sessionMutation);
            sessionCommitted = true;
            commands.commitPendingBatch(commandBatch);
            commandsCommitted = true;
            if (restoredOverride && forwardService != null) {
                forwardService.onMusicOverrideRestored();
            }
            publishSessionDiagnosticsQuarantined(registryMutation);
        } catch (RuntimeException failure) {
            if (registryMutation != null && !registryCommitted) {
                try {
                    registry.rollbackLiveMutation(registryMutation);
                } catch (RuntimeException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
            }
            if (!sessionCommitted) {
                try {
                    smpsSession.rollbackLiveMutation(sessionMutation);
                } catch (RuntimeException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
            }
            if (commandBatch != null && !commandsCommitted) {
                try {
                    commands.rollbackPendingBatch(commandBatch);
                } catch (RuntimeException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
            }
            throw failure;
        }
    }

    private void prepareSessionCommandCommit(
            AudioPresentationCommandQueue.PendingBatch commandBatch,
            AudioVoiceRegistry.LiveMutationToken registryMutation,
            SmpsDriverSession.LiveMutationToken sessionMutation) {
        commands.preparePendingBatchCommit(commandBatch);
        registry.prepareLiveMutationCommit(registryMutation);
        smpsSession.prepareLiveMutationCommit(sessionMutation);
    }

    private void publishSessionDiagnosticsQuarantined(
            AudioVoiceRegistry.LiveMutationToken registryMutation) {
        try {
            registry.publishCommittedDiagnostics(registryMutation);
        } catch (RuntimeException ignored) {
            // Observer failures cannot reject or replay committed audio.
        }
        smpsSession.publishCommittedDiagnostics();
    }

    private void applySessionBatch(AudioPresentationCommandQueue.PendingBatch batch,
                                   boolean forward) {
        // The jingle requests a restore inside the preceding track walk.
        // Consume that saved flag directly so rewinding to its last note
        // neither loses the restore nor replays a stale queue entry.
        if (registry.musicOverrideRestorePending()) {
            applyResolvedSessionCommand(new AudioPresentationCommand.RestoreMusicOverride());
        } else if (forward) {
            // A waiting song is dispatched on the pass after the restore.
            var deferred = registry.readyDeferredMusic();
            if (deferred != null) {
                applyResolvedSessionCommand(deferred);
            }
        }
        commands.applyPendingBatch(batch, this::applyResolvedSessionCommand);
    }

    private void applyResolvedSessionCommand(
            AudioPresentationCommand command) {
        AudioPresentationSessionCommandApplier.apply(
                smpsSession, registry, command);
    }

    /**
     * Service the driver at each source V-blank, rendering the intervening PCM
     * before the next service. Rendering extra chip samples alone raises pitch
     * but leaves note durations at wall-clock speed. Fractional source frames
     * carry across output packets (and snapshot/rollback), keeping both clocks
     * at the same rate without bursting all note updates before synthesis.
     */
    private short[] mixSessionForwardAtRate(int stereoFrames) {
        double remaining = forwardRate;
        int sourceFrames = 0;
        while (remaining > 1e-10) {
            if (sourceFramePhase == 0) {
                int numerator = sampleRate + sourceSampleRemainder;
                sourceFrameSamples = numerator / frameRate;
                sourceSampleRemainder = numerator % frameRate;
                if (smpsSession != null) {
                    SmpsServiceOutcome outcome = smpsSession.serviceForward();
                    Boolean nativePause = smpsSession.consumeNativePauseReceipt();
                    if (nativePause != null) forwardNativePauseConsumed = nativePause;
                    forwardSfxTrackStopped |= smpsSession.sfxTrackStoppedDuringService();
                    if (outcome == SmpsServiceOutcome.GLOBAL_STOP_CONSUMED) {
                        registry.clearForGlobalStopWithoutWrites();
                    } else if (outcome == SmpsServiceOutcome.MUSIC_OVERRIDE_RESTORED) {
                        registry.completeInServiceRestore();
                        forwardMusicRestored = true;
                    }
                }
            }
            double span = Math.min(remaining, 1.0 - sourceFramePhase);
            double end = sourceFramePhase + span;
            boolean boundary = end >= 1.0 - 1e-10;
            int endSample = boundary ? sourceFrameSamples : (int) (end * sourceFrameSamples);
            int frames = endSample - (int) (sourceFramePhase * sourceFrameSamples);
            if (frames > 0) {
                if (smpsSession != null) {
                    smpsSession.renderFrames(smpsSourcePcm, sourceFrames * CHANNELS, frames);
                } else {
                    // Sample-only fractional presentation starts with silence;
                    // driverless SMPS handles never become synthesis carriers.
                    Arrays.fill(smpsSourcePcm, sourceFrames * CHANNELS,
                            (sourceFrames + frames) * CHANNELS, (short) 0);
                }
                mixer.mixPcmVoicesInPlace(registry, frames, smpsSourcePcm, sourceFrames * CHANNELS);
                sourceFrames += frames;
            }
            sourceFramePhase = boundary ? 0 : end;
            remaining -= span;
        }
        // The final packet is always one wall-clock frame long. Consume the
        // entire source interval, including the tail after the last picked
        // sample, so accelerated playback cannot lose time at every packet.
        if (sourceFrames == stereoFrames) {
            System.arraycopy(smpsSourcePcm, 0, forwardPcm, 0, stereoFrames * CHANNELS);
            return forwardPcm;
        }
        for (int output = 0; output < stereoFrames; output++) {
            int source = sourceFrames == 0 ? 0
                    : (int) ((long) output * sourceFrames / stereoFrames) * CHANNELS;
            forwardPcm[output * CHANNELS] = sourceFrames == 0 ? 0 : smpsSourcePcm[source];
            forwardPcm[output * CHANNELS + 1] = sourceFrames == 0 ? 0 : smpsSourcePcm[source + 1];
        }
        return forwardPcm;
    }

    private AudioPresentationSink requireCompatibleSink(
            AudioPresentationSink sink) {
        Objects.requireNonNull(sink, "sink");
        if (sink.sampleRate() != sampleRate) {
            throw new IllegalArgumentException(
                    "sink sample rate does not match producer sample rate");
        }
        return sink;
    }

    /**
     * Renders {@code forwardRate x} an outer frame of source audio and
     * decimates it down to the one packet the frame is allowed to emit. The
     * source is pulled in chunks no larger than the mixer's declared capacity,
     * so no buffer has to be sized for the fastest rate — the mixer hands back
     * its own internal array, hence the copy out of each chunk before the next
     * pass overwrites it.
     */
    private short[] mixForwardResampled(int stereoFrames) {
        if (stereoFrames <= 0) {
            return forwardPcm;
        }
        long sourceFramesNeeded =
                (long) Math.floor((stereoFrames - 1) * forwardRate + 0.5) + 1;
        long consumedSourceFrames = 0;
        int outputFrame = 0;
        while (consumedSourceFrames < sourceFramesNeeded) {
            int chunkFrames = (int) Math.min(
                    maxStereoFrames, sourceFramesNeeded - consumedSourceFrames);
            short[] chunk = mixer.mix(registry, chunkFrames);
            while (outputFrame < stereoFrames) {
                long picked = (long) Math.floor(outputFrame * forwardRate + 0.5);
                if (picked >= consumedSourceFrames + chunkFrames) {
                    break;
                }
                int sourceIndex = (int) (picked - consumedSourceFrames) * CHANNELS;
                int targetIndex = outputFrame * CHANNELS;
                forwardPcm[targetIndex] = chunk[sourceIndex];
                forwardPcm[targetIndex + 1] = chunk[sourceIndex + 1];
                outputFrame++;
            }
            consumedSourceFrames += chunkFrames;
        }
        return forwardPcm;
    }

    private void rememberLastReverseFrame(short[] pcm, int readFrames) {
        if (readFrames <= 0) {
            return;
        }
        int sample = (readFrames - 1) * CHANNELS;
        lastReverseLeft = pcm[sample];
        lastReverseRight = pcm[sample + 1];
        hasLastReverseFrame = true;
        reverseFrameOutput = true;
    }

    private void applyReleaseCrossfade(short[] pcm, int stereoFrames) {
        if (releaseCrossfadeRemaining <= 0) {
            return;
        }
        for (int frame = 0;
                frame < stereoFrames && releaseCrossfadeRemaining > 0;
                frame++) {
            int elapsed =
                    crossfadeFrames - releaseCrossfadeRemaining + 1;
            int sample = frame * CHANNELS;
            pcm[sample] = crossfade(
                    lastReverseLeft, pcm[sample], elapsed, crossfadeFrames);
            pcm[sample + 1] = crossfade(
                    lastReverseRight, pcm[sample + 1],
                    elapsed, crossfadeFrames);
            releaseCrossfadeRemaining--;
        }
        if (releaseCrossfadeRemaining == 0) {
            hasLastReverseFrame = false;
        }
    }

    private void cancelReleaseCrossfade() {
        hasLastReverseFrame = false;
        reverseFrameOutput = false;
        releaseCrossfadeRemaining = 0;
    }

    private void armReleaseCrossfade() {
        if (hasLastReverseFrame && reverseFrameOutput && crossfadeFrames > 0) {
            releaseCrossfadeRemaining = crossfadeFrames;
        }
        reverseFrameOutput = false;
    }

    private static short crossfade(
            short from, short to, int elapsed, int total) {
        long mixed = (long) from * (total - elapsed)
                + (long) to * elapsed;
        return (short) (mixed / total);
    }

    private void detach(CaptureHandle capture) {
        assertOwnerThread();
        for (int index = 0; index < captureCount; index++) {
            if (captures[index] != capture) {
                continue;
            }
            int remaining = captureCount - index - 1;
            if (remaining > 0) {
                System.arraycopy(
                        captures, index + 1, captures, index, remaining);
            }
            captures[--captureCount] = null;
            return;
        }
    }

    private void assertOwnerBoundary() {
        assertOwnerThread();
        assertOpen();
        if (presenting) {
            throw new IllegalStateException(
                    "audio presentation boundary is active");
        }
    }

    private void assertOwnerThread() {
        if (AudioPresentationHandover.currentOwner() != ownerThread) {
            throw new IllegalStateException(
                    "audio presentation producer accessed off owner thread");
        }
    }

    private void assertOpen() {
        if (closed) {
            throw new IllegalStateException(
                    "audio presentation producer is closed");
        }
    }

    private final class CaptureHandle
            implements LiveCaptureAudioHandle, AudioPresentationListener {
        private final int captureFrameRate;
        private final int captureMaxStereoFrames;
        private final AudioFrameClock captureClock;
        private final short[] pending;
        private final int pendingCapacityFrames;
        private int pendingReadFrame;
        private int pendingStereoFrames;
        private boolean overflowed;
        private boolean closed;

        private CaptureHandle(
                int captureFrameRate,
                AudioFrameClock.Snapshot producerClockSnapshot) {
            this.captureFrameRate = captureFrameRate;
            captureMaxStereoFrames =
                    (sampleRate + captureFrameRate - 1) / captureFrameRate;
            captureClock = new AudioFrameClock(
                    sampleRate, captureFrameRate);
            captureClock.restoreSnapshot(new AudioFrameClock.Snapshot(
                    producerClockSnapshot.sampleRate(),
                    captureFrameRate,
                    0,
                    producerClockSnapshot.frameRate() == captureFrameRate
                            ? producerClockSnapshot.remainder() : 0));
            pendingCapacityFrames = Math.multiplyExact(sampleRate, MAX_CAPTURE_PENDING_SECONDS);
            pending = new short[Math.multiplyExact(pendingCapacityFrames, CHANNELS)];
        }

        @Override
        public void onPresentationFrame(AudioPresentationFrameView frame) {
            if (closed || overflowed) {
                return;
            }
            int frames = frame.stereoFrames();
            if (frames > pendingCapacityFrames - pendingStereoFrames) {
                // A tap must not backpressure production or silently lose recorded
                // samples. Fail only this tap; the recorder's next drain uses its
                // existing phase-preserving silence fallback. No allocation or
                // exception occurs inside the producer's publication boundary.
                overflowed = true;
                return;
            }
            int writeFrame = (pendingReadFrame + pendingStereoFrames) % pendingCapacityFrames;
            if (frames <= pendingCapacityFrames - writeFrame) {
                frame.copyTo(pending, writeFrame);
            } else {
                for (int index = 0; index < frames; index++) {
                    pending[writeFrame * CHANNELS] = frame.sampleAt(index, 0);
                    pending[writeFrame * CHANNELS + 1] = frame.sampleAt(index, 1);
                    if (++writeFrame == pendingCapacityFrames) writeFrame = 0;
                }
            }
            pendingStereoFrames += frames;
        }

        @Override
        public int sampleRate() {
            return sampleRate;
        }

        @Override
        public int frameRate() {
            return captureFrameRate;
        }

        @Override
        public int maxStereoFramesPerPacket() {
            return captureMaxStereoFrames;
        }

        @Override
        public int drainPresentationFrame(short[] target) {
            assertOwnerThread();
            Objects.requireNonNull(target, "target");
            if (closed) {
                throw new IllegalStateException(
                        "audio presentation capture is closed");
            }
            if (overflowed) {
                throw new IllegalStateException("audio capture exceeded its bounded PCM backlog");
            }
            int requiredCapacity =
                    Math.multiplyExact(captureMaxStereoFrames, CHANNELS);
            if (target.length < requiredCapacity) {
                throw new IllegalArgumentException(
                        "target is too small for the maximum presentation packet");
            }
            int requestedFrames = captureClock.samplesForNextFrame();
            int copiedFrames = Math.min(requestedFrames, pendingStereoFrames);
            if (copiedFrames > 0) {
                int first = Math.min(copiedFrames, pendingCapacityFrames - pendingReadFrame);
                System.arraycopy(pending, pendingReadFrame * CHANNELS, target, 0, first * CHANNELS);
                System.arraycopy(pending, 0, target, first * CHANNELS, (copiedFrames - first) * CHANNELS);
                pendingReadFrame = (pendingReadFrame + copiedFrames) % pendingCapacityFrames;
                pendingStereoFrames -= copiedFrames;
            }
            Arrays.fill(
                    target,
                    copiedFrames * CHANNELS,
                    requestedFrames * CHANNELS,
                    (short) 0);
            return requestedFrames;
        }

        @Override
        public long totalStereoFrames() {
            return captureClock.totalSamplesProduced();
        }

        @Override
        public AudioFrameClock.Snapshot clockSnapshot() {
            return captureClock.captureSnapshot();
        }

        @Override
        public void close() {
            if (closed) {
                return;
            }
            assertOwnerThread();
            closed = true;
            pendingStereoFrames = 0;
            detach(this);
        }
    }
}
