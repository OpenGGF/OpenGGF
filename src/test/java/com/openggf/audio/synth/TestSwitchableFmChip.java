package com.openggf.audio.synth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.audio.output.OpenAlPcmSink;
import com.openggf.audio.smps.DacData;
import com.openggf.audio.synth.fast.FastFmCores;
import com.openggf.configuration.SettingTiming;
import com.openggf.configuration.SonicConfiguration;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TestSwitchableFmChip {

    /** Scripted fake FmChip that records every call and emits a constant stereo level. */
    private static final class RecordingFmChip implements FmChip {
        final String label;
        final int constantLevel;
        final List<String> events = new ArrayList<>();
        double sampleRate = 44100.0;
        boolean dacInterpolate;
        final boolean[] mutes = new boolean[6];
        DacData dacData;
        int renderCalls;

        RecordingFmChip(String label, int constantLevel) {
            this.label = label;
            this.constantLevel = constantLevel;
        }

        @Override public double getOutputSampleRate() { return sampleRate; }
        @Override public void setOutputSampleRate(double rate) { sampleRate = rate; events.add("rate:" + rate); }
        @Override public void setChipType(int type) { events.add("chipType:" + type); }
        @Override public void setDacInterpolate(boolean interpolate) { dacInterpolate = interpolate; events.add("dacInterp:" + interpolate); }
        @Override public void setDacData(DacData data) { dacData = data; events.add("dacData:" + (data != null)); }
        @Override public DacData liveDacDataReference() { return dacData; }
        @Override public void setWriteObserver(ChipWriteObserver observer) { }
        @Override public void reportPhysicalTimelineBoundary(ChipWriteObserver.PhysicalTimelineBoundary boundary) { }
        @Override public void reset() { events.add("reset"); }
        @Override public void write(int port, int reg, int val) { events.add(String.format("w:%d:%02X=%02X", port, reg, val)); }
        @Override public void writeAddress(int port, int reg) { events.add(String.format("a:%d:%02X", port, reg)); }
        @Override public void writeData(int port, int val) { events.add(String.format("d:%d:%02X", port, val)); }
        @Override public int readStatus() { return 0; }
        @Override public void setInstrument(int ch, byte[] voice) { events.add("inst:" + ch); }
        @Override public void silenceAll() { events.add("silenceAll"); }
        @Override public void forceSilenceChannel(int ch) { events.add("forceSilence:" + ch); }
        @Override public void setMute(int ch, boolean mute) { mutes[ch] = mute; events.add("mute:" + ch + "=" + mute); }
        @Override public void setOutputGain(int ch, int gain) { events.add("gain:" + ch + "=" + gain); }
        @Override public void playDac(int note) { events.add("playDac:" + note); }
        @Override public void stopDac() { events.add("stopDac"); }
        @Override public boolean consumeDacSampleEnded() { return false; }

        @Override
        public void renderStereo(int[] left, int[] right) {
            renderStereo(left, right, Math.min(left.length, right.length));
        }

        @Override
        public void renderStereo(int[] left, int[] right, int frames) {
            renderCalls++;
            for (int i = 0; i < frames; i++) {
                left[i] += constantLevel;
                right[i] += constantLevel;
            }
        }

        @Override public MutationBackup createMutationBackup() { return new FakeBackup(); }
        @Override public void captureMutation(MutationBackup backup) { }
        @Override public void restoreMutation(MutationBackup backup) { }

        @Override
        public Snapshot captureSnapshot() {
            boolean[] m = mutes.clone();
            boolean di = dacInterpolate;
            return new FakeSnapshot(label, m, di);
        }

        @Override
        public void restoreSnapshot(Snapshot snapshot) {
            FakeSnapshot s = (FakeSnapshot) snapshot;
            System.arraycopy(s.mutes, 0, mutes, 0, 6);
            dacInterpolate = s.dacInterpolate;
        }

        @Override public SfxAdmissionState captureSfxAdmissionState(int affectedChannelMask) { return new FakeAdmission(); }
        @Override public void restoreSfxAdmissionState(SfxAdmissionState admission) { }

        private static final class FakeBackup implements MutationBackup { }
        private static final class FakeAdmission implements SfxAdmissionState { }
        private record FakeSnapshot(String label, boolean[] mutes, boolean dacInterpolate) implements Snapshot { }
    }

    @Test
    void scriptedDspDelegationAndCanonicalReplayOrder() {
        List<RecordingFmChip> created = new ArrayList<>();
        SwitchableFmChip chip = new SwitchableFmChip(FmCoreSelection.FAST, core -> {
            RecordingFmChip c = new RecordingFmChip(core.configValue(), core == FmCoreSelection.FAST ? 1000 : 2000);
            created.add(c);
            return c;
        });

        assertEquals(1, created.size());
        RecordingFmChip fast = created.get(0);

        chip.write(0, 0x22, 0x09); // LFO
        chip.write(0, 0xB0, 0x07); // algorithm
        chip.write(0, 0xB4, 0xC0); // pan both
        chip.write(0, 0xA4, 0x22); // freq high
        chip.write(0, 0xA0, 0x69); // freq low
        chip.write(0, 0x28, 0xF0); // key on ch0
        chip.setMute(2, true);
        chip.playDac(0x81);
        chip.stopDac();
        chip.playDac(0x82);

        assertTrue(fast.events.contains("w:0:22=09"));
        assertTrue(fast.events.contains("w:0:28=F0"));
        assertTrue(fast.events.contains("mute:2=true"));
        assertTrue(fast.events.contains("playDac:130"));

        // Steady state: output comes solely from fast core
        int[] l = new int[64];
        int[] r = new int[64];
        chip.renderStereo(l, r, 64);
        assertEquals(1000, l[0]);
        assertEquals(1, fast.renderCalls);

        // Request switch to ACCURATE: standby is created and replayed in canonical order
        chip.requestCore(FmCoreSelection.ACCURATE);
        assertTrue(chip.isSwitching());
        assertEquals(2, created.size());
        RecordingFmChip accurate = created.get(1);

        int idxLfo = accurate.events.indexOf("w:0:22=09");
        int idxAlg = accurate.events.indexOf("w:0:B0=07");
        int idxPan = accurate.events.indexOf("w:0:B4=C0");
        int idxFreqHi = accurate.events.indexOf("w:0:A4=22");
        int idxFreqLo = accurate.events.indexOf("w:0:A0=69");
        int idxKeyOn = accurate.events.indexOf("w:0:28=F0");
        int idxDac = accurate.events.indexOf("playDac:130");
        assertTrue(idxLfo >= 0 && idxAlg > idxLfo && idxPan > idxAlg);
        assertTrue(idxFreqHi > idxPan && idxFreqLo > idxFreqHi);
        assertTrue(idxKeyOn > idxFreqLo && idxDac > idxKeyOn);
        assertTrue(accurate.events.contains("mute:2=true"));

        // Render enough frames to complete warmup + 20ms crossfade
        int[] bigL = new int[44100];
        int[] bigR = new int[44100];
        chip.renderStereo(bigL, bigR, 44100);
        assertFalse(chip.isSwitching());
        assertEquals(FmCoreSelection.ACCURATE, chip.activeCore());
        assertEquals(2000, bigL[44099]);

        // After promotion, only the new active core renders in steady state
        int fastRendersAfterPromotion = fast.renderCalls;
        int accRendersAfterPromotion = accurate.renderCalls;
        Arrays.fill(l, 0);
        Arrays.fill(r, 0);
        chip.renderStereo(l, r, 64);
        assertEquals(fastRendersAfterPromotion, fast.renderCalls);
        assertEquals(accRendersAfterPromotion + 1, accurate.renderCalls);
        assertEquals(2000, l[0]);
    }

    @Test
    void switchDuringSustainedLfoChordConvergesSmoothlyToDestinationCore() {
        SwitchableFmChip switching = new SwitchableFmChip(FmCoreSelection.FAST);
        SwitchableFmChip oracleAccurate = new SwitchableFmChip(FmCoreSelection.ACCURATE);

        configureSustainedLfoChord(switching);
        configureSustainedLfoChord(oracleAccurate);

        // Warm up both chips for 150 ms of sustained chord
        int warmupFrames = 6615;
        int[] swL = new int[warmupFrames];
        int[] swR = new int[warmupFrames];
        int[] orL = new int[warmupFrames];
        int[] orR = new int[warmupFrames];
        switching.renderStereo(swL, swR, warmupFrames);
        oracleAccurate.renderStereo(orL, orR, warmupFrames);

        // Request live switch from FAST -> ACCURATE mid-sustain
        switching.requestCore(FmCoreSelection.ACCURATE);
        assertTrue(switching.isSwitching());

        // Render 600 ms across warmup + 20 ms crossfade + post-switch sustain
        int switchFrames = 26460;
        int[] outL = new int[switchFrames];
        int[] outR = new int[switchFrames];
        int[] refL = new int[switchFrames];
        int[] refR = new int[switchFrames];
        switching.renderStereo(outL, outR, switchFrames);
        oracleAccurate.renderStereo(refL, refR, switchFrames);

        assertFalse(switching.isSwitching(), "switch should complete within 520 ms");
        assertEquals(FmCoreSelection.ACCURATE, switching.activeCore());

        // Post-switch tail (last 50 ms) should carry non-zero energy comparable to the oracle
        int tailStart = switchFrames - 2205;
        double swEnergy = 0.0;
        double orEnergy = 0.0;
        for (int i = tailStart; i < switchFrames; i++) {
            swEnergy += (double) outL[i] * outL[i] + (double) outR[i] * outR[i];
            orEnergy += (double) refL[i] * refL[i] + (double) refR[i] * refR[i];
        }
        double swRms = Math.sqrt(swEnergy / (2205.0 * 2.0));
        double orRms = Math.sqrt(orEnergy / (2205.0 * 2.0));
        assertTrue(swRms > 100.0, "post-switch sustained chord must remain audible, rms=" + swRms);
        assertTrue(orRms > 100.0, "oracle sustained chord must be audible, rms=" + orRms);
        double ratio = swRms / orRms;
        assertTrue(ratio > 0.5 && ratio < 2.0,
                "post-switch RMS should match destination core level within 6 dB, ratio=" + ratio);
        // Include the request boundary, warmup, the entire fade and promotion on both channels.
        int maxStepDelta = 0;
        for (int i = 0; i < switchFrames; i++) {
            int prevL = i == 0 ? swL[warmupFrames - 1] : outL[i - 1];
            int prevR = i == 0 ? swR[warmupFrames - 1] : outR[i - 1];
            maxStepDelta = Math.max(maxStepDelta, Math.abs(outL[i] - prevL));
            maxStepDelta = Math.max(maxStepDelta, Math.abs(outR[i] - prevR));
        }
        assertTrue(maxStepDelta < 16000, "large sample discontinuity, maxDelta=" + maxStepDelta);
    }

    @Test
    void liveSwitchMixesBothCoresThroughPromotionRegardlessOfRenderBlockSize() {
        int rate = 44_100;
        for (var source : FmCoreSelection.values()) {
            int centered = checkLiveMix(source, rate, rate * 150 / 1000, false);
            int stereo = checkLiveMix(source, rate, rate, true);
            assertTrue(centered < rate / 2, source + " should exercise the correlation gate");
            assertEquals(rate / 2, stereo, source + " should exercise the warmup timeout");
        }
    }

    private static int checkLiveMix(FmCoreSelection source, int rate, int sustain, boolean splitPan) {
        var target = source == FmCoreSelection.FAST ? FmCoreSelection.ACCURATE : FmCoreSelection.FAST;
        String trial = source + " -> " + target + " after " + sustain + " frames";
        var chip = new SwitchableFmChip(source);
        chip.setOutputSampleRate(rate);
        configureSustainedLfoChord(chip);
        if (splitPan) {
            // Pan the outer voices apart so channel swaps are observable.
            chip.write(0, 0xB4, 0x83);
            chip.write(0, 0xB6, 0x43);
        }
        chip.renderStereo(new int[sustain], new int[sustain]);
        var beforeRequest = chip.captureSnapshot().inner();
        chip.requestCore(target);
        var request = chip.captureSnapshot();
        var transition = request.transition();
        assertEquals(SwitchableFmChip.TransitionPhase.WARMUP, transition.phase(), trial);
        int timeout = rate / 2;
        int fade = rate / 50;
        assertEquals(timeout, transition.warmupTimeoutFrames(), trial);
        assertEquals(fade, transition.crossfadeTotalFrames(), trial);

        // Observe the exact promotion frame without assuming when the two waveforms correlate.
        int frames = timeout + fade + 1;
        int[][] single = new int[2][frames];
        int promoted = renderInBlocks(chip, single, 1);
        int start = promoted - fade;
        assertTrue(start >= transition.corrWindowFrames() && start <= timeout, trial);
        assertTrue(start == timeout || start % transition.corrWindowFrames() == 0, trial);
        assertEquals(target, chip.activeCore(), trial);

        // A cold standby has different oscillator history from a never-switched destination.
        // Render the two real chips independently from their state at the request.
        int[][] outgoing = renderCore(source, beforeRequest, frames);
        int[][] incoming = renderCore(target, transition.standbySnapshot(), frames);
        if (splitPan) {
            assertFalse(Arrays.equals(outgoing[0], outgoing[1]), trial + " source must be stereo");
            assertFalse(Arrays.equals(incoming[0], incoming[1]), trial + " standby must be stereo");
        }
        for (int channel = 0; channel < 2; channel++) {
            int[] expected = outgoing[channel];
            for (int i = start; i < promoted; i++) {
                int weight = i - start + 1;
                expected[i] = (int) (((long) expected[i] * (fade - weight)
                        + (long) incoming[channel][i] * weight) / fade);
            }
            System.arraycopy(incoming[channel], promoted, expected, promoted, frames - promoted);
            assertArrayEquals(expected, single[channel], trial + " channel " + channel);
        }
        for (int block : new int[]{512, OpenAlPcmSink.DEVICE_BUFFER_FRAMES, frames}) {
            chip.restoreSnapshot(request);
            int[][] actual = new int[2][frames];
            int finishedBlock = renderInBlocks(chip, actual, block);
            assertEquals(Math.min(frames, Math.ceilDiv(promoted, block) * block), finishedBlock, trial);
            assertEquals(target, chip.activeCore(), trial);
            assertArrayEquals(single[0], actual[0], trial + " left, block " + block);
            assertArrayEquals(single[1], actual[1], trial + " right, block " + block);
        }
        return start;
    }

    private static int[][] renderCore(FmCoreSelection core, FmChip.Snapshot state, int frames) {
        FmChip chip = core == FmCoreSelection.FAST ? new FastYm2612Chip(FastFmCores.newDsp()) : new Ym2612Chip();
        chip.restoreSnapshot(state);
        int[][] pcm = new int[2][frames];
        chip.renderStereo(pcm[0], pcm[1]);
        return pcm;
    }

    /** Return the end of the first block containing the promotion, in stereo frames. */
    private static int renderInBlocks(SwitchableFmChip chip, int[][] pcm, int block) {
        int[] left = new int[block];
        int[] right = new int[block];
        int promoted = -1;
        for (int offset = 0; offset < pcm[0].length; offset += block) {
            int length = Math.min(block, pcm[0].length - offset);
            Arrays.fill(left, 0);
            Arrays.fill(right, 0);
            chip.renderStereo(left, right, length);
            System.arraycopy(left, 0, pcm[0], offset, length);
            System.arraycopy(right, 0, pcm[1], offset, length);
            if (promoted < 0 && !chip.isSwitching()) promoted = offset + length;
        }
        return promoted;
    }

    @Test
    void rewindSnapshotRoundTripsAcrossCoreSwitch() {
        VirtualSynthesizer synth = new VirtualSynthesizer(
                44100.0,
                ChipWriteObserver.NONE,
                VirtualSynthesizer.Initialization.LEGACY_SILENCE,
                FmCoreSelection.FAST);
        configureSustainedLfoChord(synth);

        short[] buf = new short[4096];
        synth.render(buf);
        VirtualSynthesizer.Snapshot fastCheckpoint = synth.captureSynthSnapshot();
        assertEquals(FmCoreSelection.FAST, synth.fmCore());

        // Switch live to ACCURATE and advance through crossfade
        synth.setFmCore(FmCoreSelection.ACCURATE);
        short[] switchBuf = new short[44100 * 2];
        synth.render(switchBuf);
        assertEquals(FmCoreSelection.ACCURATE, synth.fmCore());
        assertFalse(synth.isSwitchingFmCore());

        // Restore pre-switch checkpoint: must reinstate FAST core cleanly
        synth.restoreSynthSnapshot(fastCheckpoint);
        assertEquals(FmCoreSelection.FAST, synth.fmCore());
        assertFalse(synth.isSwitchingFmCore());

        // Subsequent render after restore must match a fresh restore bit-identically
        short[] afterFirst = new short[2048];
        synth.render(afterFirst);
        synth.restoreSynthSnapshot(fastCheckpoint);
        short[] afterSecond = new short[2048];
        synth.render(afterSecond);
        assertArrayEquals(afterFirst, afterSecond);
    }

    @Test
    void nativeCompatibleOutputRefusesSwitchingToFastCore() {
        VirtualSynthesizer synth = new VirtualSynthesizer(
                44100.0,
                ChipWriteObserver.NONE,
                VirtualSynthesizer.Initialization.DEFERRED,
                FmCoreSelection.ACCURATE);
        synth.enableNativeCompatibleOutput(
                NativeCompatiblePcmOutput.Config.withFilter(NativeCompatiblePcmOutput.Filter.NONE));
        assertThrows(IllegalStateException.class, () -> synth.setFmCore(FmCoreSelection.FAST));
        assertEquals(FmCoreSelection.ACCURATE, synth.fmCore());
    }

    @Test
    void settingTimingClassifiesAudioFmCoreAsNow() {
        assertEquals(SettingTiming.NOW, SettingTiming.of(SonicConfiguration.AUDIO_FM_CORE));
    }

    @Test
    void snapshotSerializesRealStateAndDetectsPerturbation() {
        ObjectMapper json = new ObjectMapper();
        SwitchableFmChip a = new SwitchableFmChip(FmCoreSelection.ACCURATE);
        SwitchableFmChip b = new SwitchableFmChip(FmCoreSelection.ACCURATE);
        a.write(0, 0x22, 0x0B);
        b.write(0, 0x22, 0x0B);

        SwitchableFmChip.Snapshot snapA = a.captureSnapshot();
        SwitchableFmChip.Snapshot snapB = b.captureSnapshot();
        assertInstanceOf(Ym2612Chip.Snapshot.class, SwitchableFmChip.unwrapSnapshot(snapA));

        JsonNode treeA = json.valueToTree(snapA);
        assertEquals("ACCURATE", treeA.get("activeCore").asText());
        assertTrue(treeA.has("inner") && treeA.get("inner").has("core"));
        assertTrue(treeA.has("image") && treeA.get("image").has("registers"));
        assertTrue(treeA.has("transition") && treeA.get("transition").isNull());
        assertEquals(treeA, json.valueToTree(snapB));

        b.write(0, 0x22, 0x0C);
        assertNotEquals(treeA, json.valueToTree(b.captureSnapshot()),
                "perturbing one FM register must change the serialized snapshot");

        // Mid-transition snapshots also serialize their standby transition state cleanly
        // (using an accurate standby core since FastYm2612Dsp is not Jackson-serializable).
        SwitchableFmChip transitioning = new SwitchableFmChip(FmCoreSelection.ACCURATE, core -> new Ym2612Chip());
        transitioning.write(0, 0x22, 0x0B);
        transitioning.requestCore(FmCoreSelection.FAST);
        SwitchableFmChip.Snapshot midSnap = transitioning.captureSnapshot();
        assertNotNull(midSnap.transition());
        assertEquals(FmCoreSelection.FAST, midSnap.transition().targetCore());
        assertEquals(SwitchableFmChip.TransitionPhase.WARMUP, midSnap.transition().phase());
        JsonNode midTree = json.valueToTree(midSnap);
        assertTrue(midTree.has("transition") && !midTree.get("transition").isNull());
        assertEquals("FAST", midTree.get("transition").get("targetCore").asText());
        assertEquals("WARMUP", midTree.get("transition").get("phase").asText());
        assertTrue(midTree.get("transition").has("standbySnapshot"));
        assertNotEquals(treeA, midTree);
    }

    @Test
    void snapshotRestoreMidTransitionMatchesUninterruptedPlayback() {
        SwitchableFmChip chip = new SwitchableFmChip(FmCoreSelection.FAST);
        chip.setOutputSampleRate(44100.0);
        configureSustainedLfoChord(chip);

        int[] l = new int[256];
        int[] r = new int[256];
        chip.renderStereo(l, r);

        // Request switch and advance partway into warm-up/crossfade.
        chip.requestCore(FmCoreSelection.ACCURATE);
        chip.renderStereo(l, r);
        assertTrue(chip.isSwitching(), "expected chip to be mid-transition");

        FmChip.Snapshot midTransition = chip.captureSnapshot();

        // Render through completion of the transition to record reference PCM and promotion timing.
        int blocks = 40;
        int[][] expectedL = new int[blocks][256];
        int[][] expectedR = new int[blocks][256];
        boolean[] expectedTransitioning = new boolean[blocks];
        FmCoreSelection[] expectedCores = new FmCoreSelection[blocks];
        for (int b = 0; b < blocks; b++) {
            chip.renderStereo(expectedL[b], expectedR[b]);
            expectedTransitioning[b] = chip.isSwitching();
            expectedCores[b] = chip.activeCore();
        }
        assertFalse(chip.isSwitching());
        assertEquals(FmCoreSelection.ACCURATE, chip.activeCore());

        // Restore mid-transition snapshot and verify bit-identical PCM and promotion timing.
        chip.restoreSnapshot(midTransition);
        assertTrue(chip.isSwitching());
        assertEquals(FmCoreSelection.FAST, chip.activeCore());
        for (int b = 0; b < blocks; b++) {
            int[] actualL = new int[256];
            int[] actualR = new int[256];
            chip.renderStereo(actualL, actualR);
            assertArrayEquals(expectedL[b], actualL, "left PCM mismatch at block " + b);
            assertArrayEquals(expectedR[b], actualR, "right PCM mismatch at block " + b);
            assertEquals(expectedTransitioning[b], chip.isSwitching(), "transition state mismatch at block " + b);
            assertEquals(expectedCores[b], chip.activeCore(), "active core mismatch at block " + b);
        }
    }

    @Test
    void mutationRollbackMidTransitionPreservesStandbyAndFadeProgress() {
        SwitchableFmChip chip = new SwitchableFmChip(FmCoreSelection.FAST);
        chip.setOutputSampleRate(44100.0);
        configureSustainedLfoChord(chip);

        int[] l = new int[256];
        int[] r = new int[256];
        chip.renderStereo(l, r);

        chip.requestCore(FmCoreSelection.ACCURATE);
        chip.renderStereo(l, r);
        assertTrue(chip.isSwitching());

        FmChip.MutationBackup backup = chip.createMutationBackup();
        chip.captureMutation(backup);

        int[] expectedL = new int[256];
        int[] expectedR = new int[256];
        chip.renderStereo(expectedL, expectedR);
        boolean expectedTrans = chip.isSwitching();

        chip.restoreMutation(backup);
        assertTrue(chip.isSwitching());

        int[] actualL = new int[256];
        int[] actualR = new int[256];
        chip.renderStereo(actualL, actualR);
        assertArrayEquals(expectedL, actualL);
        assertArrayEquals(expectedR, actualR);
        assertEquals(expectedTrans, chip.isSwitching());
    }

    private static void configureSustainedLfoChord(FmChip chip) {
        chip.write(0, 0x22, 0x0B); // LFO enabled
        // Configure 3 channels (C-E-G chord) with sustained carrier envelopes
        int[] fnums = {0x269, 0x30A, 0x39B};
        for (int ch = 0; ch < 3; ch++) {
            chip.write(0, 0xB0 + ch, 0x07); // algorithm 7 (all carriers)
            chip.write(0, 0xB4 + ch, 0xC0 | 0x03); // L/R pan + LFO FMS
            for (int op = 0; op < 4; op++) {
                int off = op * 4 + ch;
                chip.write(0, 0x30 + off, 0x01); // MUL=1
                chip.write(0, 0x40 + off, 0x18); // TL
                chip.write(0, 0x50 + off, 0x1F); // instant attack
                chip.write(0, 0x60 + off, 0x00); // D1R=0 (sustain)
                chip.write(0, 0x70 + off, 0x00); // D2R=0
                chip.write(0, 0x80 + off, 0x0F); // SL=0, RR=15
            }
            chip.write(0, 0xA4 + ch, (4 << 3) | ((fnums[ch] >> 8) & 0x07));
            chip.write(0, 0xA0 + ch, fnums[ch] & 0xFF);
            chip.write(0, 0x28, 0xF0 | ch);
        }
    }

    private static void configureSustainedLfoChord(VirtualSynthesizer synth) {
        synth.writeFm(null, 0, 0x22, 0x0B);
        int[] fnums = {0x269, 0x30A, 0x39B};
        for (int ch = 0; ch < 3; ch++) {
            synth.writeFm(null, 0, 0xB0 + ch, 0x07);
            synth.writeFm(null, 0, 0xB4 + ch, 0xC0 | 0x03);
            for (int op = 0; op < 4; op++) {
                int off = op * 4 + ch;
                synth.writeFm(null, 0, 0x30 + off, 0x01);
                synth.writeFm(null, 0, 0x40 + off, 0x18);
                synth.writeFm(null, 0, 0x50 + off, 0x1F);
                synth.writeFm(null, 0, 0x60 + off, 0x00);
                synth.writeFm(null, 0, 0x70 + off, 0x00);
                synth.writeFm(null, 0, 0x80 + off, 0x0F);
            }
            synth.writeFm(null, 0, 0xA4 + ch, (4 << 3) | ((fnums[ch] >> 8) & 0x07));
            synth.writeFm(null, 0, 0xA0 + ch, fnums[ch] & 0xFF);
            synth.writeFm(null, 0, 0x28, 0xF0 | ch);
        }
    }
}
