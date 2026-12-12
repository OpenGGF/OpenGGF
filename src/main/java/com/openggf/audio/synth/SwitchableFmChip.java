package com.openggf.audio.synth;

import com.openggf.audio.smps.DacData;
import com.openggf.audio.synth.fast.FastFmCores;

import java.util.Arrays;
import java.util.Objects;
import java.util.function.Function;

/**
 * {@link FmChip} wrapper that owns the live FM synthesis core, records the
 * live register image, and supports seamless live switching between
 * {@link FmCoreSelection#FAST} and {@link FmCoreSelection#ACCURATE}.
 *
 * <p>In steady state only one core exists and {@link #renderStereo} delegates
 * directly to it with zero extra buffering. When {@link #requestCore} asks for
 * the other core, a cold standby core is created, primed by replaying the live
 * register image in canonical order, warmed up alongside the active core until
 * their outputs correlate (or a 500 ms timeout elapses), crossfaded over 20 ms,
 * and then promoted while the old core is dropped.
 *
 * <p>Rewind snapshots carry both the active core identity and its inner
 * snapshot plus the register image, so restoring across a switch reinstates
 * whichever core was live at that checkpoint.
 */
public final class SwitchableFmChip implements FmChip {
    private static final int PORTS = 2;
    private static final int REG_COUNT = 256;
    private static final int CHANNELS = 6;
    private static final double WARMUP_WINDOW_SECONDS = 0.005;
    private static final double WARMUP_TIMEOUT_SECONDS = 0.500;
    private static final double CROSSFADE_SECONDS = 0.020;
    private static final double CORRELATION_THRESHOLD = 0.85;
    private static final double ENERGY_RATIO_THRESHOLD = 0.50;
    private static final double SILENCE_RMS_THRESHOLD = 4.0;

    public enum TransitionPhase {
        IDLE,
        WARMUP,
        CROSSFADE
    }

    private final Function<FmCoreSelection, FmChip> chipFactory;
    private FmCoreSelection activeCore;
    private FmChip active;

    private FmCoreSelection targetCore;
    private FmChip standby;
    private TransitionPhase phase = TransitionPhase.IDLE;
    private int warmupFramesElapsed;
    private int warmupTimeoutFrames;
    private int corrWindowFrames;
    private int corrWindowCount;
    private double corrDot;
    private double corrActiveEnergy;
    private double corrStandbyEnergy;
    private int crossfadeFramesElapsed;
    private int crossfadeTotalFrames;
    private int[] activeScratchL;
    private int[] activeScratchR;
    private int[] standbyScratchL;
    private int[] standbyScratchR;

    // Live register image and facade configuration
    private final int[][] registers = new int[PORTS][REG_COUNT];
    private final boolean[][] written = new boolean[PORTS][REG_COUNT];
    private final int[] keyOn = new int[CHANNELS];
    private final int[] latchedAddress = new int[PORTS];
    private final boolean[] mutes = new boolean[CHANNELS];
    private final int[] outputGains = {
            UNITY_GAIN, UNITY_GAIN, UNITY_GAIN, UNITY_GAIN, UNITY_GAIN, UNITY_GAIN
    };
    private int chipType;
    private double outputSampleRate;
    private boolean dacInterpolate;
    private DacData dacData;
    private int activeDacNote = -1;
    private ChipWriteObserver writeObserver = ChipWriteObserver.NONE;
    private boolean nativeCompatibleOutputLocked;

    public SwitchableFmChip(FmCoreSelection initialCore) {
        this(initialCore, SwitchableFmChip::defaultCreateChip);
    }

    public SwitchableFmChip(
            FmCoreSelection initialCore,
            Function<FmCoreSelection, FmChip> chipFactory) {
        this.activeCore = Objects.requireNonNull(initialCore, "initialCore");
        this.chipFactory = Objects.requireNonNull(chipFactory, "chipFactory");
        this.active = Objects.requireNonNull(chipFactory.apply(initialCore), "initial chip");
        this.outputSampleRate = active.getOutputSampleRate();
    }

    private static FmChip defaultCreateChip(FmCoreSelection selection) {
        return selection == FmCoreSelection.FAST
                ? new FastYm2612Chip(FastFmCores.newDsp())
                : new Ym2612Chip();
    }

    /** Returns the wrapped core's inner snapshot when given a {@link SwitchableFmChip.Snapshot}. */
    public static FmChip.Snapshot unwrapSnapshot(FmChip.Snapshot snapshot) {
        return snapshot instanceof Snapshot s ? s.inner() : snapshot;
    }

    /** Returns the currently active core (or the target core once crossfade completes). */
    public FmCoreSelection activeCore() {
        return activeCore;
    }

    /** Returns the target core during an in-flight switch, or {@link #activeCore()} when idle. */
    public FmCoreSelection targetCore() {
        return standby != null ? targetCore : activeCore;
    }

    /** Returns true while a standby core is warming up or crossfading. */
    public boolean isSwitching() {
        return standby != null;
    }

    /**
     * Returns the underlying {@link Ym2612Chip} when the active core is the accurate
     * Nuked-OPN2 implementation, or {@code null} otherwise.
     */
    Ym2612Chip accurateChipOrNull() {
        return active instanceof Ym2612Chip accurate ? accurate : null;
    }

    /**
     * Locks this wrapper to the accurate core (used when native-compatible PCM capture
     * is enabled, which refuses the fast core).
     */
    void lockToAccurateForNativeOutput() {
        if (activeCore != FmCoreSelection.ACCURATE || !(active instanceof Ym2612Chip)) {
            throw new IllegalStateException(
                    "native-compatible output requires the accurate FM core, not " + activeCore.configValue());
        }
        cancelTransition();
        nativeCompatibleOutputLocked = true;
    }

    /**
     * Requests a live switch to {@code target}. If {@code target} is already active
     * (and no switch is pending), this is a no-op. If native-compatible PCM capture
     * is locked on, switching away from {@link FmCoreSelection#ACCURATE} is rejected.
     */
    public void requestCore(FmCoreSelection target) {
        Objects.requireNonNull(target, "target");
        if (nativeCompatibleOutputLocked && target != FmCoreSelection.ACCURATE) {
            throw new IllegalStateException(
                    "cannot switch FM core to " + target.configValue()
                            + " while native-compatible output is active");
        }
        if (standby == null && target == activeCore) {
            return;
        }
        if (standby != null && target == targetCore) {
            return;
        }
        if (standby != null && target == activeCore) {
            cancelTransition();
            return;
        }

        FmChip next = Objects.requireNonNull(chipFactory.apply(target), "standby chip");
        next.setOutputSampleRate(outputSampleRate);
        next.setChipType(chipType);
        next.setDacInterpolate(dacInterpolate);
        if (dacData != null) {
            next.setDacData(dacData);
        }
        for (int ch = 0; ch < CHANNELS; ch++) {
            next.setMute(ch, mutes[ch]);
            next.setOutputGain(ch, outputGains[ch]);
        }
        replayRegisterImage(next);

        this.standby = next;
        this.targetCore = target;
        this.phase = TransitionPhase.WARMUP;
        this.warmupFramesElapsed = 0;
        this.warmupTimeoutFrames = Math.max(1, (int) Math.round(outputSampleRate * WARMUP_TIMEOUT_SECONDS));
        this.corrWindowFrames = Math.max(1, (int) Math.round(outputSampleRate * WARMUP_WINDOW_SECONDS));
        this.corrWindowCount = 0;
        this.corrDot = 0.0;
        this.corrActiveEnergy = 0.0;
        this.corrStandbyEnergy = 0.0;
        this.crossfadeFramesElapsed = 0;
        this.crossfadeTotalFrames = Math.max(1, (int) Math.round(outputSampleRate * CROSSFADE_SECONDS));
    }

    private void cancelTransition() {
        standby = null;
        targetCore = null;
        phase = TransitionPhase.IDLE;
        activeScratchL = null;
        activeScratchR = null;
        standbyScratchL = null;
        standbyScratchR = null;
    }

    private void promoteStandby() {
        active.setWriteObserver(ChipWriteObserver.NONE);
        active = standby;
        activeCore = targetCore;
        active.setWriteObserver(writeObserver);
        cancelTransition();
    }

    private void replayRegisterImage(FmChip dst) {
        // 1. Global control: LFO, timers / Ch3 mode, DAC enable & data
        replayIfWritten(dst, 0, 0x22);
        replayIfWritten(dst, 0, 0x24);
        replayIfWritten(dst, 0, 0x25);
        replayIfWritten(dst, 0, 0x26);
        replayIfWritten(dst, 0, 0x27);
        replayIfWritten(dst, 0, 0x2B);
        replayIfWritten(dst, 0, 0x2A);

        // 2. Voices & operator registers (0x30..0x9F) on both ports
        for (int port = 0; port < PORTS; port++) {
            for (int reg = 0x30; reg <= 0x9F; reg++) {
                replayIfWritten(dst, port, reg);
            }
        }

        // 3. Feedback/algorithm (0xB0..0xB2) and Pan/AMS/FMS (0xB4..0xB6)
        for (int port = 0; port < PORTS; port++) {
            for (int ch = 0; ch < 3; ch++) {
                replayIfWritten(dst, port, 0xB0 + ch);
                replayIfWritten(dst, port, 0xB4 + ch);
            }
        }

        // 4. Pitches: high byte (0xA4..0xA6, 0xAC..0xAE) before low byte (0xA0..0xA2, 0xA8..0xAA)
        for (int port = 0; port < PORTS; port++) {
            for (int ch = 0; ch < 3; ch++) {
                replayIfWritten(dst, port, 0xA4 + ch);
                replayIfWritten(dst, port, 0xA0 + ch);
            }
            for (int op = 0; op < 3; op++) {
                replayIfWritten(dst, port, 0xAC + op);
                replayIfWritten(dst, port, 0xA8 + op);
            }
        }

        // 5. Key-ons in channel order
        for (int ch = 0; ch < CHANNELS; ch++) {
            if (keyOn[ch] != 0) {
                int hwCh = ch < 3 ? ch : ch + 1;
                dst.write(0, 0x28, (keyOn[ch] << 4) | hwCh);
            }
        }

        // 6. Active DAC sample playback
        if (activeDacNote >= 0) {
            dst.playDac(activeDacNote);
        }
    }

    private void replayIfWritten(FmChip dst, int port, int reg) {
        if (written[port][reg]) {
            dst.write(port, reg, registers[port][reg]);
        }
    }

    private void recordRegisterWrite(int port, int reg, int val) {
        int p = port & 1;
        int r = reg & 0xFF;
        int v = val & 0xFF;
        registers[p][r] = v;
        written[p][r] = true;
        if (p == 0 && r == 0x28) {
            int ch = decodeKeyOnChannel(v & 0x07);
            if (ch >= 0) {
                keyOn[ch] = (v >> 4) & 0x0F;
            }
        }
    }

    private static int decodeKeyOnChannel(int hwCh) {
        return switch (hwCh) {
            case 0, 1, 2 -> hwCh;
            case 4, 5, 6 -> hwCh - 1;
            default -> -1;
        };
    }

    private void clearRegisterImage() {
        for (int p = 0; p < PORTS; p++) {
            Arrays.fill(registers[p], 0);
            Arrays.fill(written[p], false);
        }
        Arrays.fill(keyOn, 0);
        Arrays.fill(latchedAddress, 0);
        activeDacNote = -1;
    }

    @Override
    public double getOutputSampleRate() {
        return outputSampleRate;
    }

    @Override
    public void setOutputSampleRate(double rate) {
        if (rate <= 0.0) {
            return;
        }
        outputSampleRate = rate;
        active.setOutputSampleRate(rate);
        if (standby != null) {
            standby.setOutputSampleRate(rate);
        }
    }

    @Override
    public void setChipType(int type) {
        this.chipType = type;
        active.setChipType(type);
        if (standby != null) {
            standby.setChipType(type);
        }
    }

    @Override
    public void setDacInterpolate(boolean interpolate) {
        this.dacInterpolate = interpolate;
        active.setDacInterpolate(interpolate);
        if (standby != null) {
            standby.setDacInterpolate(interpolate);
        }
    }

    @Override
    public void setDacData(DacData data) {
        this.dacData = data;
        active.setDacData(data);
        if (standby != null) {
            standby.setDacData(data);
        }
    }

    @Override
    public DacData liveDacDataReference() {
        return active.liveDacDataReference();
    }

    @Override
    public void setWriteObserver(ChipWriteObserver observer) {
        this.writeObserver = observer != null ? observer : ChipWriteObserver.NONE;
        active.setWriteObserver(this.writeObserver);
    }

    @Override
    public void reportPhysicalTimelineBoundary(ChipWriteObserver.PhysicalTimelineBoundary boundary) {
        active.reportPhysicalTimelineBoundary(boundary);
    }

    @Override
    public void reset() {
        clearRegisterImage();
        active.reset();
        if (standby != null) {
            standby.reset();
        }
    }

    @Override
    public void write(int port, int reg, int val) {
        recordRegisterWrite(port, reg, val);
        active.write(port, reg, val);
        if (standby != null) {
            standby.write(port, reg, val);
        }
    }

    @Override
    public void writeAddress(int port, int reg) {
        latchedAddress[port & 1] = reg & 0xFF;
        active.writeAddress(port, reg);
        if (standby != null) {
            standby.writeAddress(port, reg);
        }
    }

    @Override
    public void writeData(int port, int val) {
        int p = port & 1;
        recordRegisterWrite(p, latchedAddress[p], val);
        active.writeData(port, val);
        if (standby != null) {
            standby.writeData(port, val);
        }
    }

    @Override
    public int readStatus() {
        return active.readStatus();
    }

    @Override
    public void setInstrument(int ch, byte[] voice) {
        recordInstrumentRegisters(ch, voice);
        active.setInstrument(ch, voice);
        if (standby != null) {
            standby.setInstrument(ch, voice);
        }
    }

    private void recordInstrumentRegisters(int ch, byte[] voice) {
        if (voice == null || voice.length < 25 || ch < 0 || ch >= CHANNELS) {
            return;
        }
        int port = ch >= 3 ? 1 : 0;
        int c = ch % 3;
        recordRegisterWrite(port, 0xB0 + c, voice[0] & 0xFF);
        int[] dtMul = {1, 3, 2, 4};
        int[] rsAr = {5, 7, 6, 8};
        int[] amD1r = {9, 11, 10, 12};
        int[] d2r = {13, 15, 14, 16};
        int[] d1lRr = {17, 19, 18, 20};
        int[] tl = {21, 23, 22, 24};
        int[] slotOff = {0, 4, 8, 12};
        for (int s = 0; s < 4; s++) {
            int off = slotOff[s] + c;
            recordRegisterWrite(port, 0x30 + off, voice[dtMul[s]] & 0xFF);
            recordRegisterWrite(port, 0x50 + off, voice[rsAr[s]] & 0xFF);
            recordRegisterWrite(port, 0x60 + off, voice[amD1r[s]] & 0xFF);
            recordRegisterWrite(port, 0x70 + off, voice[d2r[s]] & 0xFF);
            recordRegisterWrite(port, 0x80 + off, voice[d1lRr[s]] & 0xFF);
            recordRegisterWrite(port, 0x40 + off, voice[tl[s]] & 0xFF);
        }
    }

    @Override
    public void silenceAll() {
        Arrays.fill(keyOn, 0);
        activeDacNote = -1;
        for (int port = 0; port < PORTS; port++) {
            for (int c = 0; c < 3; c++) {
                for (int op = 0; op < 4; op++) {
                    int off = op * 4 + c;
                    recordRegisterWrite(port, 0x80 + off, 0xFF);
                    recordRegisterWrite(port, 0x40 + off, 0x7F);
                }
            }
        }
        active.silenceAll();
        if (standby != null) {
            standby.silenceAll();
        }
    }

    @Override
    public void forceSilenceChannel(int ch) {
        if (ch >= 0 && ch < CHANNELS) {
            keyOn[ch] = 0;
        }
        active.forceSilenceChannel(ch);
        if (standby != null) {
            standby.forceSilenceChannel(ch);
        }
    }

    @Override
    public void setMute(int ch, boolean mute) {
        if (ch >= 0 && ch < CHANNELS) {
            mutes[ch] = mute;
        }
        active.setMute(ch, mute);
        if (standby != null) {
            standby.setMute(ch, mute);
        }
    }

    @Override
    public void setOutputGain(int ch, int gain) {
        if (ch >= 0 && ch < CHANNELS) {
            outputGains[ch] = gain;
        }
        active.setOutputGain(ch, gain);
        if (standby != null) {
            standby.setOutputGain(ch, gain);
        }
    }

    @Override
    public void playDac(int note) {
        activeDacNote = note;
        active.playDac(note);
        if (standby != null) {
            standby.playDac(note);
        }
    }

    @Override
    public void stopDac() {
        activeDacNote = -1;
        active.stopDac();
        if (standby != null) {
            standby.stopDac();
        }
    }

    @Override
    public boolean consumeDacSampleEnded() {
        boolean ended = active.consumeDacSampleEnded();
        if (standby != null) {
            standby.consumeDacSampleEnded();
        }
        if (ended) {
            activeDacNote = -1;
        }
        return ended;
    }

    @Override
    public void renderStereo(int[] left, int[] right) {
        renderStereo(left, right, Math.min(left.length, right.length));
    }

    @Override
    public void renderStereo(int[] left, int[] right, int frames) {
        if (frames <= 0) {
            return;
        }
        // Steady state: direct delegation, zero extra buffering or overhead.
        if (standby == null) {
            active.renderStereo(left, right, frames);
            return;
        }

        ensureScratch(frames);
        Arrays.fill(activeScratchL, 0, frames, 0);
        Arrays.fill(activeScratchR, 0, frames, 0);
        Arrays.fill(standbyScratchL, 0, frames, 0);
        Arrays.fill(standbyScratchR, 0, frames, 0);

        active.renderStereo(activeScratchL, activeScratchR, frames);
        standby.renderStereo(standbyScratchL, standbyScratchR, frames);

        for (int i = 0; i < frames; i++) {
            int aL = activeScratchL[i];
            int aR = activeScratchR[i];
            int sL = standbyScratchL[i];
            int sR = standbyScratchR[i];

            if (phase == TransitionPhase.WARMUP) {
                left[i] += aL;
                right[i] += aR;
                warmupFramesElapsed++;
                corrWindowCount++;
                corrDot += (double) aL * sL + (double) aR * sR;
                corrActiveEnergy += (double) aL * aL + (double) aR * aR;
                corrStandbyEnergy += (double) sL * sL + (double) sR * sR;

                if (corrWindowCount >= corrWindowFrames) {
                    if (outputsAgree()) {
                        phase = TransitionPhase.CROSSFADE;
                        crossfadeFramesElapsed = 0;
                    }
                    corrWindowCount = 0;
                    corrDot = 0.0;
                    corrActiveEnergy = 0.0;
                    corrStandbyEnergy = 0.0;
                }
                if (phase == TransitionPhase.WARMUP && warmupFramesElapsed >= warmupTimeoutFrames) {
                    phase = TransitionPhase.CROSSFADE;
                    crossfadeFramesElapsed = 0;
                }
            } else if (phase == TransitionPhase.CROSSFADE) {
                int wStandby = crossfadeFramesElapsed + 1;
                int wActive = crossfadeTotalFrames - wStandby;
                left[i] += (int) (((long) aL * wActive + (long) sL * wStandby) / crossfadeTotalFrames);
                right[i] += (int) (((long) aR * wActive + (long) sR * wStandby) / crossfadeTotalFrames);
                crossfadeFramesElapsed++;
                if (crossfadeFramesElapsed >= crossfadeTotalFrames) {
                    // Remaining frames in this block come directly from standby.
                    for (int j = i + 1; j < frames; j++) {
                        left[j] += standbyScratchL[j];
                        right[j] += standbyScratchR[j];
                    }
                    promoteStandby();
                    return;
                }
            }
        }
    }

    private boolean outputsAgree() {
        double samples = Math.max(1.0, corrWindowCount * 2.0);
        double activeRms = Math.sqrt(corrActiveEnergy / samples);
        double standbyRms = Math.sqrt(corrStandbyEnergy / samples);
        if (activeRms < SILENCE_RMS_THRESHOLD && standbyRms < SILENCE_RMS_THRESHOLD) {
            return true;
        }
        double denom = Math.sqrt(corrActiveEnergy * corrStandbyEnergy);
        if (denom <= 0.0) {
            return false;
        }
        double corr = corrDot / denom;
        double maxE = Math.max(corrActiveEnergy, corrStandbyEnergy);
        double minE = Math.min(corrActiveEnergy, corrStandbyEnergy);
        return corr >= CORRELATION_THRESHOLD && (minE / maxE) >= ENERGY_RATIO_THRESHOLD;
    }

    private void ensureScratch(int frames) {
        if (activeScratchL == null || activeScratchL.length < frames) {
            activeScratchL = new int[frames];
            activeScratchR = new int[frames];
            standbyScratchL = new int[frames];
            standbyScratchR = new int[frames];
        }
    }

    private RegisterImageSnapshot captureRegisterImage() {
        return new RegisterImageSnapshot(
                registers,
                written,
                keyOn,
                latchedAddress,
                chipType,
                activeDacNote);
    }

    private void restoreRegisterImage(RegisterImageSnapshot img) {
        int[][] srcRegs = img.registersRef();
        boolean[][] srcWritten = img.writtenRef();
        for (int p = 0; p < PORTS; p++) {
            System.arraycopy(srcRegs[p], 0, registers[p], 0, REG_COUNT);
            System.arraycopy(srcWritten[p], 0, written[p], 0, REG_COUNT);
        }
        System.arraycopy(img.keyOnRef(), 0, keyOn, 0, CHANNELS);
        System.arraycopy(img.latchedAddressRef(), 0, latchedAddress, 0, PORTS);
        chipType = img.chipType();
        activeDacNote = img.activeDacNote();
    }

    private void replaceActiveCoreImmediate(FmCoreSelection core) {
        active.setWriteObserver(ChipWriteObserver.NONE);
        active = Objects.requireNonNull(chipFactory.apply(core), "restored chip");
        activeCore = core;
        active.setOutputSampleRate(outputSampleRate);
        active.setChipType(chipType);
        active.setDacInterpolate(dacInterpolate);
        if (dacData != null) {
            active.setDacData(dacData);
        }
        for (int ch = 0; ch < CHANNELS; ch++) {
            active.setMute(ch, mutes[ch]);
            active.setOutputGain(ch, outputGains[ch]);
        }
        active.setWriteObserver(writeObserver);
    }

    @Override
    public MutationBackup createMutationBackup() {
        return new SwitchableMutationBackup(this);
    }

    @Override
    public void captureMutation(MutationBackup backup) {
        if (!(backup instanceof SwitchableMutationBackup b) || b.owner != this) {
            throw new IllegalArgumentException("foreign SwitchableFmChip mutation backup");
        }
        b.activeCore = activeCore;
        b.activeChipRef = active;
        if (b.inner == null || b.innerChipRef != active) {
            b.inner = active.createMutationBackup();
            b.innerChipRef = active;
        }
        active.captureMutation(b.inner);
        b.phase = phase;
        b.targetCore = targetCore;
        b.standbyChipRef = standby;
        if (standby != null && phase != TransitionPhase.IDLE) {
            if (b.standbyInner == null || b.standbyInnerChipRef != standby) {
                b.standbyInner = standby.createMutationBackup();
                b.standbyInnerChipRef = standby;
            }
            standby.captureMutation(b.standbyInner);
        }
        b.warmupFramesElapsed = warmupFramesElapsed;
        b.warmupTimeoutFrames = warmupTimeoutFrames;
        b.corrWindowFrames = corrWindowFrames;
        b.corrWindowCount = corrWindowCount;
        b.corrDot = corrDot;
        b.corrActiveEnergy = corrActiveEnergy;
        b.corrStandbyEnergy = corrStandbyEnergy;
        b.crossfadeFramesElapsed = crossfadeFramesElapsed;
        b.crossfadeTotalFrames = crossfadeTotalFrames;
        for (int p = 0; p < PORTS; p++) {
            System.arraycopy(registers[p], 0, b.registers[p], 0, REG_COUNT);
            System.arraycopy(written[p], 0, b.written[p], 0, REG_COUNT);
        }
        System.arraycopy(keyOn, 0, b.keyOn, 0, CHANNELS);
        System.arraycopy(latchedAddress, 0, b.latchedAddress, 0, PORTS);
        System.arraycopy(mutes, 0, b.mutes, 0, CHANNELS);
        b.chipType = chipType;
        b.activeDacNote = activeDacNote;
        b.dacInterpolate = dacInterpolate;
        b.outputSampleRate = outputSampleRate;
    }

    @Override
    public void restoreMutation(MutationBackup backup) {
        if (!(backup instanceof SwitchableMutationBackup b) || b.owner != this) {
            throw new IllegalArgumentException("foreign SwitchableFmChip mutation backup");
        }
        outputSampleRate = b.outputSampleRate;
        dacInterpolate = b.dacInterpolate;
        chipType = b.chipType;
        activeDacNote = b.activeDacNote;
        for (int p = 0; p < PORTS; p++) {
            System.arraycopy(b.registers[p], 0, registers[p], 0, REG_COUNT);
            System.arraycopy(b.written[p], 0, written[p], 0, REG_COUNT);
        }
        System.arraycopy(b.keyOn, 0, keyOn, 0, CHANNELS);
        System.arraycopy(b.latchedAddress, 0, latchedAddress, 0, PORTS);
        System.arraycopy(b.mutes, 0, mutes, 0, CHANNELS);
        if (active != b.activeChipRef) {
            active.setWriteObserver(ChipWriteObserver.NONE);
            active = b.activeChipRef;
            activeCore = b.activeCore;
            active.setWriteObserver(writeObserver);
        }
        active.restoreMutation(b.inner);
        for (int ch = 0; ch < CHANNELS; ch++) {
            active.setOutputGain(ch, outputGains[ch]);
        }
        if (b.phase == TransitionPhase.IDLE || b.standbyChipRef == null) {
            cancelTransition();
        } else {
            standby = b.standbyChipRef;
            targetCore = b.targetCore;
            phase = b.phase;
            standby.setWriteObserver(ChipWriteObserver.NONE);
            standby.restoreMutation(b.standbyInner);
            for (int ch = 0; ch < CHANNELS; ch++) {
                standby.setOutputGain(ch, outputGains[ch]);
            }
            warmupFramesElapsed = b.warmupFramesElapsed;
            warmupTimeoutFrames = b.warmupTimeoutFrames;
            corrWindowFrames = b.corrWindowFrames;
            corrWindowCount = b.corrWindowCount;
            corrDot = b.corrDot;
            corrActiveEnergy = b.corrActiveEnergy;
            corrStandbyEnergy = b.corrStandbyEnergy;
            crossfadeFramesElapsed = b.crossfadeFramesElapsed;
            crossfadeTotalFrames = b.crossfadeTotalFrames;
        }
    }

    @Override
    public Snapshot captureSnapshot() {
        TransitionSnapshot transition = (phase != TransitionPhase.IDLE && standby != null)
                ? new TransitionSnapshot(
                        targetCore,
                        standby.captureSnapshot(),
                        phase,
                        warmupFramesElapsed,
                        warmupTimeoutFrames,
                        corrWindowFrames,
                        corrWindowCount,
                        corrDot,
                        corrActiveEnergy,
                        corrStandbyEnergy,
                        crossfadeFramesElapsed,
                        crossfadeTotalFrames)
                : null;
        return new Snapshot(
                activeCore,
                active.captureSnapshot(),
                captureRegisterImage(),
                mutes,
                dacInterpolate,
                outputSampleRate,
                transition);
    }

    @Override
    public void restoreSnapshot(FmChip.Snapshot snapshot) {
        if (!(snapshot instanceof Snapshot s)) {
            throw new IllegalArgumentException("foreign SwitchableFmChip snapshot");
        }
        outputSampleRate = s.outputSampleRate();
        dacInterpolate = s.dacInterpolate();
        System.arraycopy(s.mutesRef(), 0, mutes, 0, CHANNELS);
        restoreRegisterImage(s.image());
        if (activeCore != s.activeCore()) {
            if (nativeCompatibleOutputLocked && s.activeCore() != FmCoreSelection.ACCURATE) {
                throw new IllegalStateException(
                        "cannot restore fast FM core snapshot while native-compatible output is active");
            }
            replaceActiveCoreImmediate(s.activeCore());
        }
        active.restoreSnapshot(s.inner());
        for (int ch = 0; ch < CHANNELS; ch++) {
            active.setOutputGain(ch, outputGains[ch]);
        }
        if (s.transition() == null) {
            cancelTransition();
        } else {
            TransitionSnapshot t = s.transition();
            if (nativeCompatibleOutputLocked && t.targetCore() != FmCoreSelection.ACCURATE) {
                throw new IllegalStateException(
                        "cannot restore fast FM core transition while native-compatible output is active");
            }
            if (standby == null || targetCore != t.targetCore()) {
                standby = Objects.requireNonNull(chipFactory.apply(t.targetCore()), "standby chip");
            }
            targetCore = t.targetCore();
            phase = t.phase();
            standby.setWriteObserver(ChipWriteObserver.NONE);
            standby.setOutputSampleRate(outputSampleRate);
            standby.setDacInterpolate(dacInterpolate);
            if (dacData != null) {
                standby.setDacData(dacData);
            }
            standby.restoreSnapshot(t.standbySnapshot());
            for (int ch = 0; ch < CHANNELS; ch++) {
                standby.setOutputGain(ch, outputGains[ch]);
            }
            warmupFramesElapsed = t.warmupFramesElapsed();
            warmupTimeoutFrames = t.warmupTimeoutFrames();
            corrWindowFrames = t.corrWindowFrames();
            corrWindowCount = t.corrWindowCount();
            corrDot = t.corrDot();
            corrActiveEnergy = t.corrActiveEnergy();
            corrStandbyEnergy = t.corrStandbyEnergy();
            crossfadeFramesElapsed = t.crossfadeFramesElapsed();
            crossfadeTotalFrames = t.crossfadeTotalFrames();
        }
    }

    @Override
    public SfxAdmissionState captureSfxAdmissionState(int affectedChannelMask) {
        return new SwitchableSfxAdmissionState(
                active,
                active.captureSfxAdmissionState(affectedChannelMask),
                standby,
                standby != null ? standby.captureSfxAdmissionState(affectedChannelMask) : null,
                captureRegisterImage());
    }

    @Override
    public void restoreSfxAdmissionState(SfxAdmissionState admission) {
        if (!(admission instanceof SwitchableSfxAdmissionState s)) {
            throw new IllegalArgumentException("foreign SwitchableFmChip SfxAdmissionState");
        }
        restoreRegisterImage(s.image);
        if (active == s.activeChip) {
            active.restoreSfxAdmissionState(s.activeAdmission);
        }
        if (standby != null && standby == s.standbyChip && s.standbyAdmission != null) {
            standby.restoreSfxAdmissionState(s.standbyAdmission);
        }
    }

    private static int[][] copy2d(int[][] src) {
        int[][] copy = new int[src.length][];
        for (int i = 0; i < src.length; i++) {
            copy[i] = src[i].clone();
        }
        return copy;
    }

    private static boolean[][] copy2d(boolean[][] src) {
        boolean[][] copy = new boolean[src.length][];
        for (int i = 0; i < src.length; i++) {
            copy[i] = src[i].clone();
        }
        return copy;
    }

    /** Immutable, value-comparable copy of the live FM register image used to prime a standby core. */
    public record RegisterImageSnapshot(
            int[][] registers,
            boolean[][] written,
            int[] keyOn,
            int[] latchedAddress,
            int chipType,
            int activeDacNote) {
        public RegisterImageSnapshot {
            registers = copy2d(registers);
            written = copy2d(written);
            keyOn = keyOn.clone();
            latchedAddress = latchedAddress.clone();
        }

        @Override
        public int[][] registers() {
            return copy2d(registers);
        }

        @Override
        public boolean[][] written() {
            return copy2d(written);
        }

        @Override
        public int[] keyOn() {
            return keyOn.clone();
        }

        @Override
        public int[] latchedAddress() {
            return latchedAddress.clone();
        }

        /** Non-copying view for in-memory restore paths only. Do not mutate. */
        int[][] registersRef() {
            return registers;
        }

        /** Non-copying view for in-memory restore paths only. Do not mutate. */
        boolean[][] writtenRef() {
            return written;
        }

        /** Non-copying view for in-memory restore paths only. Do not mutate. */
        int[] keyOnRef() {
            return keyOn;
        }

        /** Non-copying view for in-memory restore paths only. Do not mutate. */
        int[] latchedAddressRef() {
            return latchedAddress;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof RegisterImageSnapshot other)) return false;
            return chipType == other.chipType
                    && activeDacNote == other.activeDacNote
                    && Arrays.deepEquals(registers, other.registers)
                    && Arrays.deepEquals(written, other.written)
                    && Arrays.equals(keyOn, other.keyOn)
                    && Arrays.equals(latchedAddress, other.latchedAddress);
        }

        @Override
        public int hashCode() {
            int result = Objects.hash(chipType, activeDacNote);
            result = 31 * result + Arrays.deepHashCode(registers);
            result = 31 * result + Arrays.deepHashCode(written);
            result = 31 * result + Arrays.hashCode(keyOn);
            result = 31 * result + Arrays.hashCode(latchedAddress);
            return result;
        }
    }

    private static final class SwitchableMutationBackup implements MutationBackup {
        final SwitchableFmChip owner;
        final int[][] registers = new int[PORTS][REG_COUNT];
        final boolean[][] written = new boolean[PORTS][REG_COUNT];
        final int[] keyOn = new int[CHANNELS];
        final int[] latchedAddress = new int[PORTS];
        final boolean[] mutes = new boolean[CHANNELS];
        FmCoreSelection activeCore;
        FmChip activeChipRef;
        FmChip innerChipRef;
        MutationBackup inner;
        TransitionPhase phase = TransitionPhase.IDLE;
        FmCoreSelection targetCore;
        FmChip standbyChipRef;
        FmChip standbyInnerChipRef;
        MutationBackup standbyInner;
        int warmupFramesElapsed;
        int warmupTimeoutFrames;
        int corrWindowFrames;
        int corrWindowCount;
        double corrDot;
        double corrActiveEnergy;
        double corrStandbyEnergy;
        int crossfadeFramesElapsed;
        int crossfadeTotalFrames;
        int chipType;
        int activeDacNote;
        boolean dacInterpolate;
        double outputSampleRate;

        SwitchableMutationBackup(SwitchableFmChip owner) {
            this.owner = owner;
        }
    }

    /** Immutable, value-comparable snapshot of an in-flight core transition. */
    public record TransitionSnapshot(
            FmCoreSelection targetCore,
            FmChip.Snapshot standbySnapshot,
            TransitionPhase phase,
            int warmupFramesElapsed,
            int warmupTimeoutFrames,
            int corrWindowFrames,
            int corrWindowCount,
            double corrDot,
            double corrActiveEnergy,
            double corrStandbyEnergy,
            int crossfadeFramesElapsed,
            int crossfadeTotalFrames) {
        public TransitionSnapshot {
            Objects.requireNonNull(targetCore, "targetCore");
            Objects.requireNonNull(standbySnapshot, "standbySnapshot");
            Objects.requireNonNull(phase, "phase");
        }
    }

    /**
     * Immutable, value-comparable wrapper snapshot carrying the active core,
     * its inner state, register image, and any in-flight transition state.
     */
    public record Snapshot(
            FmCoreSelection activeCore,
            FmChip.Snapshot inner,
            RegisterImageSnapshot image,
            boolean[] mutes,
            boolean dacInterpolate,
            double outputSampleRate,
            TransitionSnapshot transition) implements FmChip.Snapshot {
        public Snapshot {
            Objects.requireNonNull(activeCore, "activeCore");
            Objects.requireNonNull(inner, "inner");
            Objects.requireNonNull(image, "image");
            mutes = mutes.clone();
        }

        @Override
        public boolean[] mutes() {
            return mutes.clone();
        }

        /** Non-copying view for in-memory restore paths only. Do not mutate. */
        boolean[] mutesRef() {
            return mutes;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Snapshot other)) return false;
            return activeCore == other.activeCore
                    && dacInterpolate == other.dacInterpolate
                    && Double.compare(outputSampleRate, other.outputSampleRate) == 0
                    && Objects.equals(inner, other.inner)
                    && Objects.equals(image, other.image)
                    && Arrays.equals(mutes, other.mutes)
                    && Objects.equals(transition, other.transition);
        }

        @Override
        public int hashCode() {
            int result = Objects.hash(activeCore, inner, image, dacInterpolate, outputSampleRate, transition);
            result = 31 * result + Arrays.hashCode(mutes);
            return result;
        }
    }

    private static final class SwitchableSfxAdmissionState implements SfxAdmissionState {
        final FmChip activeChip;
        final SfxAdmissionState activeAdmission;
        final FmChip standbyChip;
        final SfxAdmissionState standbyAdmission;
        final RegisterImageSnapshot image;

        SwitchableSfxAdmissionState(
                FmChip activeChip,
                SfxAdmissionState activeAdmission,
                FmChip standbyChip,
                SfxAdmissionState standbyAdmission,
                RegisterImageSnapshot image) {
            this.activeChip = activeChip;
            this.activeAdmission = activeAdmission;
            this.standbyChip = standbyChip;
            this.standbyAdmission = standbyAdmission;
            this.image = image;
        }
    }
}
