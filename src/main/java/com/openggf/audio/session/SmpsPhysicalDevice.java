package com.openggf.audio.session;

import com.openggf.audio.smps.DacData;
import com.openggf.audio.synth.ChipWriteObserver;
import com.openggf.audio.synth.FmCoreSelection;
import com.openggf.audio.synth.NativeCompatiblePcmOutput;
import com.openggf.audio.synth.VirtualSynthesizer;

import java.util.Arrays;
import java.util.Objects;

public final class SmpsPhysicalDevice {
    private static final java.util.logging.Logger LOGGER =
            java.util.logging.Logger.getLogger(SmpsPhysicalDevice.class.getName());
    /**
     * @param nativePcmOutput opt-in capture/diagnostic native-compatible
     *                        output stage on the production FM chip, or
     *                        {@code null} (the default) for none; it requires
     *                        the accurate core and never changes ordinary output
     * @param exactRate       the synthesis rate as an exact rational when it is
     *                        not a whole number of hertz (the live hardware-frame
     *                        budget), or {@code null}; whole-cycle consumers such
     *                        as the SEGA PCM transport count with it
     */
    public record Settings(
            double outputSampleRate,
            boolean dacInterpolate,
            FmCoreSelection fmCore,
            NativeCompatiblePcmOutput.Config nativePcmOutput,
            SmpsHardwareFrameBudget.Rate exactRate) {
        /** Accurate-core settings; the core is the Nuked-OPN2 port unless configured otherwise. */
        public Settings(double outputSampleRate, boolean dacInterpolate) {
            this(outputSampleRate, dacInterpolate, FmCoreSelection.ACCURATE);
        }

        /** Settings without the native-compatible output stage. */
        public Settings(double outputSampleRate, boolean dacInterpolate, FmCoreSelection fmCore) {
            this(outputSampleRate, dacInterpolate, fmCore, null);
        }

        /** Settings at a rate given only as a double. */
        public Settings(double outputSampleRate, boolean dacInterpolate, FmCoreSelection fmCore,
                NativeCompatiblePcmOutput.Config nativePcmOutput) {
            this(outputSampleRate, dacInterpolate, fmCore, nativePcmOutput, null);
        }

        /** Settings at an exact rational rate. */
        public Settings(SmpsHardwareFrameBudget.Rate exactRate, boolean dacInterpolate, FmCoreSelection fmCore,
                NativeCompatiblePcmOutput.Config nativePcmOutput) {
            this(Objects.requireNonNull(exactRate, "exactRate").hz(), dacInterpolate, fmCore, nativePcmOutput,
                    exactRate);
        }

        public Settings {
            Objects.requireNonNull(fmCore, "fmCore");
            if (!Double.isFinite(outputSampleRate)
                    || outputSampleRate <= 0.0) {
                throw new IllegalArgumentException(
                        "outputSampleRate must be positive and finite");
            }
            if (exactRate != null && Double.compare(exactRate.hz(), outputSampleRate) != 0) {
                throw new IllegalArgumentException("exactRate must equal outputSampleRate");
            }
            if (nativePcmOutput != null && fmCore != FmCoreSelection.ACCURATE) {
                throw new IllegalArgumentException(
                        "native-compatible output requires the accurate FM core");
            }
        }
    }

    public record Snapshot(
            VirtualSynthesizer.Snapshot synth,
            Settings settings,
            boolean outputSilenced) {
        public Snapshot {
            Objects.requireNonNull(synth, "synth");
            Objects.requireNonNull(settings, "settings");
        }
    }

    interface LiveMutationToken {
    }

    record AdmissionState(
            VirtualSynthesizer.SfxAdmissionState synth,
            boolean outputSilenced) {
        AdmissionState {
            Objects.requireNonNull(synth, "synth");
        }
    }

    private final class LiveMutationState implements LiveMutationToken {
        private final Object deviceIdentity;
        private final Snapshot snapshot;
        private final VirtualSynthesizer.MutationBackup backup;
        private final long generation;
        private final boolean outputSilenced;
        private final DacData selectedDac;
        private boolean consumed;

        private LiveMutationState(
                Snapshot snapshot,
                DacData selectedDac) {
            deviceIdentity = identity;
            this.snapshot = snapshot;
            backup = null;
            generation = 0;
            outputSilenced = snapshot.outputSilenced();
            this.selectedDac = selectedDac;
        }

        private LiveMutationState(VirtualSynthesizer.MutationBackup backup, long generation) {
            deviceIdentity = identity;
            snapshot = null;
            this.backup = backup;
            this.generation = generation;
            selectedDac = synth.selectedDacDataForSnapshot();
            outputSilenced = SmpsPhysicalDevice.this.outputSilenced;
        }
    }

    private final Thread ownerThread;
    private final Object identity = new Object();
    private final Settings settings;
    private final VirtualSynthesizer synth;
    private VirtualSynthesizer.MutationBackup mutationBackup;
    private long mutationGeneration;
    private int renderInvocationCount;
    private long renderedStereoFrames;
    private boolean outputSilenced = true;
    private boolean closed;

    SmpsPhysicalDevice(Settings settings, ChipWriteObserver observer) {
        this(settings, observer, com.openggf.audio.presentation.AudioPresentationHandover.currentOwner());
    }

    SmpsPhysicalDevice(Settings settings, ChipWriteObserver observer, Thread ownerThread) {
        this.ownerThread = Objects.requireNonNull(ownerThread);
        this.settings = Objects.requireNonNull(settings, "settings");
        synth = new VirtualSynthesizer(
                settings.outputSampleRate(),
                Objects.requireNonNull(observer, "observer"),
                VirtualSynthesizer.Initialization.DEFERRED,
                settings.fmCore());
        synth.setDacInterpolate(settings.dacInterpolate());
        if (settings.nativePcmOutput() != null) {
            synth.enableNativeCompatibleOutput(settings.nativePcmOutput());
        }
        LOGGER.info("FM core: " + settings.fmCore().configValue()
                + " (" + settings.outputSampleRate() + " Hz)");
    }

    double outputSampleRate() {
        return settings.outputSampleRate();
    }

    /** The exact rational synthesis rate, or {@code null} when only the double is known. */
    SmpsHardwareFrameBudget.Rate exactRate() {
        return settings.exactRate();
    }

    void apply(SmpsWriteProgram program) {
        requireActive();
        var writes = Objects.requireNonNull(program, "program").writes();
        if (!writes.isEmpty()) {
            setOutputSilenced(false);
        }
        for (SmpsChipWrite write : writes) {
            if (write instanceof SmpsChipWrite.Ym2612 ym) {
                synth.writeFm(this, ym.port(), ym.register(), ym.value());
            } else if (write instanceof SmpsChipWrite.Psg psg) {
                synth.writePsg(this, psg.value());
            }
        }
    }

    int renderFrames(
            short[] target,
            int offsetSamples,
            int stereoFrames) {
        requireActive();
        Objects.requireNonNull(target, "target");
        if (offsetSamples < 0 || (offsetSamples & 1) != 0) {
            throw new IllegalArgumentException(
                    "offsetSamples must be non-negative and stereo-aligned");
        }
        if (stereoFrames < 0) {
            throw new IllegalArgumentException(
                    "stereoFrames must be non-negative");
        }
        long requiredSamples = (long) offsetSamples
                + (long) stereoFrames * 2;
        if (requiredSamples > target.length) {
            throw new IllegalArgumentException(
                    "target does not contain the requested frame range");
        }
        synth.renderFrames(target, offsetSamples / 2, stereoFrames);
        if (outputSilenced) {
            Arrays.fill(target, offsetSamples,
                    offsetSamples + stereoFrames * 2, (short) 0);
        }
        renderInvocationCount++;
        renderedStereoFrames += stereoFrames;
        return stereoFrames;
    }

    /**
     * Moves up to {@code maxFrames} completed native-compatible stereo frames
     * into {@code target}; zero when the stage is not enabled. Draining is a
     * consumer action outside rollback: drain only published frames.
     */
    int drainNativeCompatiblePcm(short[] target, int offsetSamples, int maxFrames) {
        requireActive();
        NativeCompatiblePcmOutput output = synth.nativeCompatibleOutput();
        return output == null ? 0 : output.drain(target, offsetSamples, maxFrames);
    }

    NativeCompatiblePcmOutput nativeCompatibleOutputForInspection() {
        requireActive();
        return synth.nativeCompatibleOutput();
    }

    Snapshot captureSnapshot() {
        requireActive();
        return new Snapshot(synth.captureSynthSnapshot(), settings,
                outputSilenced);
    }

    void restoreSnapshot(Snapshot snapshot, DacData resolvedDac) {
        requireActive();
        Snapshot resolved = Objects.requireNonNull(snapshot, "snapshot");
        if (!settings.equals(resolved.settings())) {
            throw new IllegalArgumentException(
                    "physical snapshot settings do not match the device");
        }
        synth.restoreSelectedDacData(resolvedDac);
        synth.restoreSynthSnapshot(resolved.synth());
        outputSilenced = resolved.outputSilenced();
    }

    /** Session transactions are exclusive; only their private storage is reusable. */
    LiveMutationToken captureSessionMutation() {
        requireActive();
        if (mutationBackup == null) mutationBackup = synth.createMutationBackup();
        synth.captureMutation(mutationBackup);
        return new LiveMutationState(mutationBackup, ++mutationGeneration);
    }

    LiveMutationToken captureLiveMutation() {
        requireActive();
        return new LiveMutationState(
                captureSnapshot(), synth.selectedDacDataForSnapshot());
    }

    void rollbackLiveMutation(LiveMutationToken token) {
        requireActive();
        LiveMutationState state = requireLiveMutation(token);
        if (state.consumed) {
            throw new IllegalStateException(
                    "physical mutation token has already been consumed");
        }
        if (state.backup != null && state.generation != mutationGeneration) {
            throw new IllegalStateException("physical mutation token is stale");
        }
        synth.restoreSelectedDacData(state.selectedDac);
        if (state.backup == null) synth.restoreSynthSnapshot(state.snapshot.synth());
        else synth.restoreMutation(state.backup);
        outputSilenced = state.outputSilenced;
        state.consumed = true;
    }

    void reportPhysicalTimelineBoundary(
            ChipWriteObserver.PhysicalTimelineBoundary boundary) {
        requireActive();
        synth.reportPhysicalTimelineBoundary(boundary);
    }

    void setMixGains(int musicGain, int sfxGain) {
        requireActive();
        synth.setMixGains(musicGain, sfxGain);
    }

    /**
     * Requests a live FM core switch on the underlying synthesizer. Ignored when
     * native-compatible PCM capture is active (which requires the accurate core).
     */
    void setFmCore(FmCoreSelection target) {
        requireActive();
        Objects.requireNonNull(target, "target");
        if (settings.nativePcmOutput() != null) {
            return;
        }
        if (synth.targetFmCore() != target) {
            synth.setFmCore(target);
        }
    }

    void markFmChannelRole(int channel, boolean sfx) {
        requireActive();
        synth.markFmChannelRole(channel, sfx);
    }

    void markPsgChannelRole(int channel, boolean sfx) {
        requireActive();
        synth.markPsgChannelRole(channel, sfx);
    }

    void setFmMute(int channel, boolean mute) {
        requireActive();
        synth.setFmMute(channel, mute);
    }

    void setPsgMute(int channel, boolean mute) {
        requireActive();
        synth.setPsgMute(channel, mute);
    }

    void writeFm(int port, int register, int value) {
        requireActive();
        setOutputSilenced(false);
        synth.writeFm(this, port, register, value);
    }

    void writePsg(int value) {
        requireActive();
        setOutputSilenced(false);
        synth.writePsg(this, value);
    }

    void applyTransientPsgSilence(SmpsWriteProgram program) {
        requireActive();
        var writes = Objects.requireNonNull(program, "program").writes();
        for (SmpsChipWrite write : writes) {
            if (!(write instanceof SmpsChipWrite.Psg)) {
                throw new IllegalArgumentException(
                        "transient PSG silence accepts only PSG writes");
            }
        }
        boolean priorOutputSilenced = outputSilenced;
        try {
            for (SmpsChipWrite write : writes) {
                synth.writePsg(this, ((SmpsChipWrite.Psg) write).value());
            }
        } finally {
            outputSilenced = priorOutputSilenced;
        }
    }

    void setInstrument(int channelId, byte[] voice) {
        requireActive();
        setOutputSilenced(false);
        synth.setInstrument(this, channelId,
                Objects.requireNonNull(voice, "voice"));
    }

    void playDac(int note) {
        requireActive();
        setOutputSilenced(false);
        synth.playDac(this, note);
    }

    void stopDac() {
        requireActive();
        synth.stopDac(this);
    }

    /**
     * Emits {@code disable} once for every sample the chip has finished
     * playing since the last call, and reports how many it emitted.
     *
     * <p>The ROM's playback loop falls out of
     * {@code .dac_playback_loop} when the sample's length reaches zero,
     * clears {@code zDACIndex} and jumps back to {@code zPlayDigitalAudio},
     * whose entry writes {@code 2Bh = 0}
     * (Sound/Z80 Sound Driver.asm:4348-4355, :4256-4260). A re-trigger or a
     * stop clears the index without reaching that fall-through and so raises
     * no edge.
     *
     * <p>The DAC's own silence is not audible output, so this write must not
     * lift {@link #silenceOutput()} the way {@link #apply} does.</p>
     */
    int emitDacSampleEnds(SmpsWriteProgram disable) {
        requireActive();
        Objects.requireNonNull(disable, "disable");
        int emitted = 0;
        while (synth.consumeDacSampleEnded()) {
            emitted++;
            boolean priorOutputSilenced = outputSilenced;
            try {
                for (SmpsChipWrite write : disable.writes()) {
                    if (write instanceof SmpsChipWrite.Ym2612 ym) {
                        synth.writeFm(this, ym.port(), ym.register(),
                                ym.value());
                    } else if (write instanceof SmpsChipWrite.Psg psg) {
                        synth.writePsg(this, psg.value());
                    }
                }
            } finally {
                outputSilenced = priorOutputSilenced;
            }
        }
        return emitted;
    }

    void selectDac(DacData data) {
        requireActive();
        synth.setDacData(Objects.requireNonNull(data, "data"));
    }

    void forceSilenceFmChannel(int channelId) {
        requireActive();
        synth.forceSilenceChannel(channelId);
    }

    void silenceOutput() {
        requireActive();
        setOutputSilenced(true);
    }

    private void setOutputSilenced(boolean silenced) {
        if (outputSilenced == silenced) {
            return;
        }
        outputSilenced = silenced;
        // This device-level PCM gate is not a chip bus write. A raw-chip
        // recorder must reject a cross-boundary PCM comparison instead of
        // treating the chip stream as a complete presentation transcript.
        synth.reportPhysicalTimelineBoundary(
                ChipWriteObserver.PhysicalTimelineBoundary.OUTPUT_GATE_CHANGE);
    }

    AdmissionState captureAdmissionState(
            int fmMask, int psgMask) {
        requireActive();
        return new AdmissionState(
                synth.captureSfxAdmissionState(fmMask, psgMask),
                outputSilenced);
    }

    void restoreAdmissionState(AdmissionState state) {
        requireActive();
        AdmissionState resolved = Objects.requireNonNull(state, "state");
        synth.restoreSfxAdmissionState(resolved.synth());
        setOutputSilenced(resolved.outputSilenced());
    }

    void close() {
        requireOwnerThread();
        if (closed) {
            return;
        }
        closed = true;
    }

    Object identityForTesting() {
        requireActive();
        return identity;
    }

    int renderInvocationCountForTesting() {
        requireActive();
        return renderInvocationCount;
    }

    long renderedStereoFramesForTesting() {
        requireActive();
        return renderedStereoFrames;
    }

    private LiveMutationState requireLiveMutation(
            LiveMutationToken token) {
        if (!(token instanceof SmpsPhysicalDevice.LiveMutationState state)
                || state.deviceIdentity != identity) {
            throw new IllegalArgumentException(
                    "physical mutation token belongs to another device");
        }
        return state;
    }

    private void requireActive() {
        requireOwnerThread();
        if (closed) {
            throw new IllegalStateException(
                    "SMPS physical device is closed");
        }
    }

    private void requireOwnerThread() {
        if (com.openggf.audio.presentation.AudioPresentationHandover.currentOwner() != ownerThread) {
            throw new IllegalStateException(
                    "SMPS physical device accessed off its owner thread");
        }
    }
}
