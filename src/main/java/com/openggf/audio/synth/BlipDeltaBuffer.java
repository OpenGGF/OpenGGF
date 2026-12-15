package com.openggf.audio.synth;

import java.util.Arrays;

/**
 * Delta-based band-limited step buffer matching Genesis Plus GX blip_buf.c
 * for optimal PSG synthesis quality.
 */
public class BlipDeltaBuffer {
    // Constants from blip_buf.c
    private static final int HALF_WIDTH = 8;
    private static final int PHASE_BITS = 5;
    private static final int PHASE_COUNT = 1 << PHASE_BITS;  // 32
    private static final int DELTA_BITS = 15;
    private static final int DELTA_UNIT = 1 << DELTA_BITS;   // 32768
    private static final int FRAC_BITS = 20;
    private static final int TIME_UNIT = 1 << FRAC_BITS;     // 1048576
    private static final int PHASE_SHIFT = FRAC_BITS - PHASE_BITS;  // 15
    private static final int BUF_EXTRA = HALF_WIDTH * 2 + 2;
    // Extra precision for clock->sample ratio to avoid long-run drift when
    // rendering sample-by-sample and mixing against non-blip sources.
    private static final int FACTOR_FP_BITS = 20;
    private static final long FACTOR_FP_UNIT = 1L << FACTOR_FP_BITS;

    // High-pass filter constant (GPGX bass_shift = 9)
    // This DC-blocking filter removes low-frequency drift and improves crispness
    private static final int BASS_SHIFT = 9;

    // Kernel from blip_buf.c: Sinc_Generator(0.9, 0.55, 4.5)
    // Stored as contiguous array for proper C-style pointer arithmetic emulation
    private static final short[] BL_STEP = {
        // Phase 0
           43, -115,  350, -488, 1136, -914, 5861,21022,
        // Phase 1
           44, -118,  348, -473, 1076, -799, 5274,21001,
        // Phase 2
           45, -121,  344, -454, 1011, -677, 4706,20936,
        // Phase 3
           46, -122,  336, -431,  942, -549, 4156,20829,
        // Phase 4
           47, -123,  327, -404,  868, -418, 3629,20679,
        // Phase 5
           47, -122,  316, -375,  792, -285, 3124,20488,
        // Phase 6
           47, -120,  303, -344,  714, -151, 2644,20256,
        // Phase 7
           46, -117,  289, -310,  634,  -17, 2188,19985,
        // Phase 8
           46, -114,  273, -275,  553,  117, 1758,19675,
        // Phase 9
           44, -108,  255, -237,  471,  247, 1356,19327,
        // Phase 10
           43, -103,  237, -199,  390,  373,  981,18944,
        // Phase 11
           42,  -98,  218, -160,  310,  495,  633,18527,
        // Phase 12
           40,  -91,  198, -121,  231,  611,  314,18078,
        // Phase 13
           38,  -84,  178,  -81,  153,  722,   22,17599,
        // Phase 14
           36,  -76,  157,  -43,   80,  824, -241,17092,
        // Phase 15
           34,  -68,  135,   -3,    8,  919, -476,16558,
        // Phase 16
           32,  -61,  115,   34,  -60, 1006, -683,16001,
        // Phase 17
           29,  -52,   94,   70, -123, 1083, -862,15422,
        // Phase 18
           27,  -44,   73,  106, -184, 1152,-1015,14824,
        // Phase 19
           25,  -36,   53,  139, -239, 1211,-1142,14210,
        // Phase 20
           22,  -27,   34,  170, -290, 1261,-1244,13582,
        // Phase 21
           20,  -20,   16,  199, -335, 1301,-1322,12942,
        // Phase 22
           18,  -12,   -3,  226, -375, 1331,-1376,12293,
        // Phase 23
           15,   -4,  -19,  250, -410, 1351,-1408,11638,
        // Phase 24
           13,    3,  -35,  272, -439, 1361,-1419,10979,
        // Phase 25
           11,    9,  -49,  292, -464, 1362,-1410,10319,
        // Phase 26
            9,   16,  -63,  309, -483, 1354,-1383, 9660,
        // Phase 27
            7,   22,  -75,  322, -496, 1337,-1339, 9005,
        // Phase 28
            6,   26,  -85,  333, -504, 1312,-1280, 8355,
        // Phase 29
            4,   31,  -94,  341, -507, 1278,-1205, 7713,
        // Phase 30
            3,   35, -102,  347, -506, 1238,-1119, 7082,
        // Phase 31
            1,   40, -110,  350, -499, 1190,-1021, 6464,
        // Phase 32 (boundary)
            0,   43, -115,  350, -488, 1136, -914, 5861
    };

    private long factorFp;
    private long offsetFp;
    private int[] bufferL;
    private int[] bufferR;
    private int size;
    private int integL;
    private int integR;
    // Until the first unequal delta, the left filter represents both channels.
    // Keep right storage ready so panning never allocates in the render loop.
    private boolean stereo;

    public BlipDeltaBuffer(double clockRate, double sampleRate) {
        setRates(clockRate, sampleRate);
        ensureCapacity(1024);
    }

    public void setRates(double clockRate, double sampleRate) {
        double factor = TIME_UNIT * sampleRate / clockRate;
        long rounded = (long) (factor * FACTOR_FP_UNIT + 0.5);
        if (rounded <= 0) {
            rounded = 1;
        }
        this.factorFp = rounded;
    }

    public void reset(double clockRate, double sampleRate) {
        setRates(clockRate, sampleRate);
        clear();
    }

    public void clear() {
        if (bufferL != null) {
            Arrays.fill(bufferL, 0);
            Arrays.fill(bufferR, 0);
        }
        offsetFp = factorFp / 2;
        integL = 0;
        integR = 0;
        stereo = false;
    }

    public void ensureCapacity(int neededSamples) {
        int needed = neededSamples + BUF_EXTRA;
        if (bufferL != null && size >= needed) {
            return;
        }
        int[] newL = new int[needed];
        int[] newR = new int[needed];
        if (bufferL != null) {
            System.arraycopy(bufferL, 0, newL, 0, size);
            if (stereo) {
                System.arraycopy(bufferR, 0, newR, 0, size);
            }
        }
        bufferL = newL;
        bufferR = newR;
        size = needed;
    }

    private void splitIfNeeded(int deltaL, int deltaR) {
        if (!stereo && deltaL != deltaR) {
            // Copy before either deposit, including taps scheduled beyond this frame.
            // Equal deltas later can still have different filter histories.
            System.arraycopy(bufferL, 0, bufferR, 0, size);
            integR = integL;
            stereo = true;
        }
    }

    /**
     * Add delta using simple linear interpolation (GPGX blip_add_delta_fast).
     * No sinc filtering - preserves more high-frequency content including aliasing.
     * Results in "rawer", "brighter" sound characteristic of Genesis PSG.
     */
    public void addDeltaFast(int clockTime, int deltaL, int deltaR) {
        if ((deltaL | deltaR) == 0) {
            return;
        }

        // Convert to fixed-point position
        long fixed = (((long) clockTime * factorFp) + offsetFp) >> FACTOR_FP_BITS;
        if (fixed < 0) {
            fixed = 0;
        }

        // Interpolation factor
        int interp = (int) (fixed >> (FRAC_BITS - DELTA_BITS)) & (DELTA_UNIT - 1);

        // Buffer position
        int pos = (int) (fixed >> FRAC_BITS);
        if (pos < 0) {
            pos = 0;
        }

        if (pos + 9 > size) {
            ensureCapacity(pos + 64);
        }

        // Simple 2-tap linear interpolation (matches GPGX blip_add_delta_fast)
        splitIfNeeded(deltaL, deltaR);
        if (deltaL != 0) {
            int delta2L = deltaL * interp;
            bufferL[pos + 7] += deltaL * DELTA_UNIT - delta2L;
            bufferL[pos + 8] += delta2L;
        }
        if (stereo && deltaR != 0) {
            int delta2R = deltaR * interp;
            bufferR[pos + 7] += deltaR * DELTA_UNIT - delta2R;
            bufferR[pos + 8] += delta2R;
        }
    }

    /**
     * Add delta using GPGX-style integer arithmetic with phase interpolation.
     * Uses integer clock times to eliminate floating-point precision loss.
     */
    public void addDelta(int clockTime, int deltaL, int deltaR) {
        if ((deltaL | deltaR) == 0) {
            return;
        }

        // Convert to fixed-point position using pure integer math (matches GPGX)
        long fixed = (((long) clockTime * factorFp) + offsetFp) >> FACTOR_FP_BITS;

        // Protect against negative fixed values (can happen if offset drifts negative)
        if (fixed < 0) {
            fixed = 0;
        }

        // Extract phase (0-31)
        int phase = (int) ((fixed >> PHASE_SHIFT) & (PHASE_COUNT - 1));

        // Kernel pointers (as array offsets)
        int inPtr = phase * HALF_WIDTH;
        int revPtr = (PHASE_COUNT - phase) * HALF_WIDTH;

        // Interpolation factor between phases
        int interp = (int) (fixed & (DELTA_UNIT - 1));

        // Buffer position
        int pos = (int) (fixed >> FRAC_BITS);

        // Bounds protection: ensure pos is non-negative
        if (pos < 0) {
            pos = 0;
        }

        if (pos + HALF_WIDTH * 2 > size) {
            ensureCapacity(pos + HALF_WIDTH * 2 + 64);
        }

        splitIfNeeded(deltaL, deltaR);
        if (deltaL != 0) {
            addStep(bufferL, pos, inPtr, revPtr, interp, deltaL);
        }
        if (stereo && deltaR != 0) {
            addStep(bufferR, pos, inPtr, revPtr, interp, deltaR);
        }
    }

    private static void addStep(int[] buffer, int pos, int inPtr, int revPtr, int interp, int delta) {
        int next = (delta * interp) >> DELTA_BITS;
        int current = delta - next;
        // Interpolate neighbouring phases, reflecting the second half of the kernel.
        for (int i = 0; i < HALF_WIDTH; i++) {
            int forward = inPtr + i;
            int reverse = revPtr + HALF_WIDTH - 1 - i;
            buffer[pos + i] += BL_STEP[forward] * current + BL_STEP[forward + HALF_WIDTH] * next;
            buffer[pos + HALF_WIDTH + i] += BL_STEP[reverse] * current + BL_STEP[reverse - HALF_WIDTH] * next;
        }
    }

    public void readSamples(int[] left, int[] right, int count) {
        int available = (int) (offsetFp >> (FRAC_BITS + FACTOR_FP_BITS));
        if (count > available) {
            count = available;
        }
        if (count <= 0) {
            return;
        }

        int remain = Math.min(size, available + BUF_EXTRA) - count;
        integL = readChannel(bufferL, integL, left, stereo ? null : right, count, remain);
        if (stereo) {
            integR = readChannel(bufferR, integR, right, null, count, remain);
        }
        offsetFp -= (long) count << (FRAC_BITS + FACTOR_FP_BITS);
    }

    private static int readChannel(int[] buffer, int integrator, int[] output, int[] mirror, int count, int remain) {
        for (int i = 0; i < count; i++) {
            // The high-pass filter feeds back the clipped sample from before this tap.
            int sample = integrator >> DELTA_BITS;
            integrator += buffer[i];
            if (sample > Short.MAX_VALUE) sample = Short.MAX_VALUE;
            else if (sample < Short.MIN_VALUE) sample = Short.MIN_VALUE;
            integrator -= sample << (DELTA_BITS - BASS_SHIFT);
            output[i] += sample;
            if (mirror != null) {
                mirror[i] += sample;
            }
        }
        // Move the live tail and clear only the vacated range, preserving future deltas.
        System.arraycopy(buffer, count, buffer, 0, remain);
        Arrays.fill(buffer, remain, remain + count, 0);
        return integrator;
    }

    /**
     * Number of clocks that must be run (and passed to {@link #endFrame}) so
     * that at least {@code samples} samples are available to
     * {@link #readSamples}; blip_buf's {@code blip_clocks_needed}.
     */
    public int clocksNeeded(int samples) {
        long needed = (long) samples << (FRAC_BITS + FACTOR_FP_BITS);
        if (needed < offsetFp) {
            return 0;
        }
        return (int) ((needed - offsetFp + factorFp - 1) / factorFp);
    }

    /**
     * End the current frame and advance the buffer position.
     * Uses integer clocks to eliminate floating-point precision loss.
     */
    public void endFrame(int clocks) {
        offsetFp += (long) clocks * factorFp;
    }

    /** Mutable owner-private transaction storage; never used by durable snapshots. */
    static final class MutationBackup {
        private long factorFp;
        private long offsetFp;
        private int size;
        private int integL;
        private int integR;
        private boolean stereo;
        private int[] left = new int[0], right = new int[0];
    }

    void captureMutation(MutationBackup backup) {
        backup.factorFp = factorFp;
        backup.offsetFp = offsetFp;
        backup.size = size;
        backup.integL = integL;
        backup.integR = integR;
        backup.stereo = stereo;
        if (backup.left.length < size) {
            backup.left = new int[size];
            backup.right = new int[size];
        }
        System.arraycopy(bufferL, 0, backup.left, 0, size);
        if (stereo) {
            System.arraycopy(bufferR, 0, backup.right, 0, size);
        }
    }

    void restoreMutation(MutationBackup backup) {
        factorFp = backup.factorFp;
        offsetFp = backup.offsetFp;
        size = backup.size;
        integL = backup.integL;
        integR = backup.integR;
        stereo = backup.stereo;
        if (bufferL.length != size) {
            bufferL = new int[size];
            bufferR = new int[size];
        }
        System.arraycopy(backup.left, 0, bufferL, 0, size);
        if (stereo) {
            System.arraycopy(backup.right, 0, bufferR, 0, size);
        }
    }

    Snapshot captureSnapshot() {
        // The compact constructor performs the single defensive copy (truncated
        // to size); passing the live buffers avoids a second full copy here.
        return new Snapshot(
                factorFp,
                offsetFp,
                bufferL,
                stereo ? bufferR : bufferL,
                size,
                integL,
                stereo ? integR : integL);
    }

    void restoreSnapshot(Snapshot snapshot) {
        this.factorFp = snapshot.factorFp();
        this.offsetFp = snapshot.offsetFp();
        this.size = snapshot.size();
        int[] srcL = snapshot.bufferLRef();
        int[] srcR = snapshot.bufferRRef();
        if (bufferL == null || bufferL.length != size) {
            bufferL = new int[size];
            bufferR = new int[size];
        }
        System.arraycopy(srcL, 0, bufferL, 0, size);
        this.integL = snapshot.integL();
        this.integR = snapshot.integR();
        stereo = integL != integR || !Arrays.equals(srcL, srcR);
        if (stereo) {
            System.arraycopy(srcR, 0, bufferR, 0, size);
        }
    }

    public record Snapshot(
            long factorFp,
            long offsetFp,
            int[] bufferL,
            int[] bufferR,
            int size,
            int integL,
            int integR) {
        public Snapshot {
            bufferL = Arrays.copyOf(bufferL, size);
            bufferR = Arrays.copyOf(bufferR, size);
        }

        @Override
        public int[] bufferL() {
            return Arrays.copyOf(bufferL, bufferL.length);
        }

        @Override
        public int[] bufferR() {
            return Arrays.copyOf(bufferR, bufferR.length);
        }

        /** Non-copying view for in-memory restore paths only. Do not mutate. */
        int[] bufferLRef() { return bufferL; }

        /** Non-copying view for in-memory restore paths only. Do not mutate. */
        int[] bufferRRef() { return bufferR; }

        @Override
        public boolean equals(Object candidate) {
            return candidate instanceof Snapshot other
                    && factorFp == other.factorFp
                    && offsetFp == other.offsetFp
                    && Arrays.equals(bufferL, other.bufferL)
                    && Arrays.equals(bufferR, other.bufferR)
                    && size == other.size
                    && integL == other.integL
                    && integR == other.integR;
        }

        @Override
        public int hashCode() {
            int result = Long.hashCode(factorFp);
            result = 31 * result + Long.hashCode(offsetFp);
            result = 31 * result + Arrays.hashCode(bufferL);
            result = 31 * result + Arrays.hashCode(bufferR);
            result = 31 * result + Integer.hashCode(size);
            result = 31 * result + Integer.hashCode(integL);
            return 31 * result + Integer.hashCode(integR);
        }
    }
}
