package com.openggf.game.soniccd.device.pcm;

import java.util.AbstractList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

import static com.openggf.game.soniccd.device.pcm.CdPcmDevice.BANK_BYTES;
import static com.openggf.game.soniccd.device.pcm.CdPcmDevice.WAVE_RAM_BYTES;

/**
 * Immutable snapshot of a {@link CdPcmDevice}: every RF5C164 register value, each channel's sample
 * address, the previous output (so deltas replay exactly) and a private image of the 64 KiB wave
 * RAM. It holds no clock: a service that schedules samples keeps its own remainder.
 *
 * <p>The fields are the chip's programmable registers as the Mega-CD exposes them (ENV, PAN, FD,
 * LS, ST, ON/OFF and the control register's enable, channel and bank fields; MAME
 * {@code rf5c68_device::rf5c68_w}) plus the internal sample address. Construction rejects values
 * the chip cannot hold.
 */
public record CdPcmState(List<Channel> channels, int enabledChannelMask, int selectedChannel,
                         int selectedBank, boolean chipEnabled, int leftOutput, int rightOutput, byte[] waveRam) {

    public CdPcmState {
        if (!(channels instanceof ChipImage)) {
            channels = new ChipImage(channels, waveRam, null);
        }
        // A record has no extra instance fields. Back both public components with the immutable
        // image so callers retain the original record pattern and only waveRam() needs a flat copy.
        waveRam = null;
        requireUnsigned(enabledChannelMask, 0xFF, "channel mask");
        requireUnsigned(selectedChannel, CdPcmDevice.CHANNEL_COUNT - 1, "selected channel");
        requireUnsigned(selectedBank, 15, "selected bank");
        requireOutput(leftOutput);
        requireOutput(rightOutput);
    }

    CdPcmState(List<Channel> channels, int enabledChannelMask, int selectedChannel,
               int selectedBank, boolean chipEnabled, int leftOutput, int rightOutput,
               byte[] waveRam, CdPcmState previous) {
        this(new ChipImage(channels, waveRam, previous), enabledChannelMask, selectedChannel,
                selectedBank, chipEnabled, leftOutput, rightOutput, null);
    }

    private static final class ChipImage extends AbstractList<Channel> {
        private final List<Channel> registers;
        private final byte[][] banks;

        private ChipImage(List<Channel> channels, byte[] wave, CdPcmState previous) {
            registers = List.copyOf(Objects.requireNonNull(channels, "channels"));
            if (registers.size() != CdPcmDevice.CHANNEL_COUNT) {
                throw new IllegalArgumentException("PCM state needs " + CdPcmDevice.CHANNEL_COUNT + " channels");
            }
            if (Objects.requireNonNull(wave, "waveRam").length != WAVE_RAM_BYTES) {
                throw new IllegalArgumentException("PCM wave RAM must be 64 KiB");
            }
            // Compare at capture so even a fill or a write followed by its inverse can share.
            // Each table stands alone and never retains the previous snapshot.
            byte[][] old = previous == null ? null : previous.image().banks;
            byte[][] next = old == null ? new byte[WAVE_RAM_BYTES / BANK_BYTES][] : old;
            for (int i = 0; i < next.length; i++) {
                int offset = i * BANK_BYTES;
                if (old != null && Arrays.equals(wave, offset, offset + BANK_BYTES, old[i], 0, BANK_BYTES)) {
                    continue;
                }
                if (next == old) next = old.clone();
                next[i] = Arrays.copyOfRange(wave, offset, offset + BANK_BYTES);
            }
            banks = next;
        }

        @Override public Channel get(int index) { return registers.get(index); }
        @Override public int size() { return registers.size(); }
    }

    private ChipImage image() {
        return (ChipImage) channels;
    }

    /** Return just the registers. Passing this list to the public constructor must use its new bytes. */
    @Override
    public List<Channel> channels() {
        return image().registers;
    }

    /** A copy of the wave RAM; the snapshot's own bytes cannot be changed through it. */
    @Override
    public byte[] waveRam() {
        byte[] result = new byte[WAVE_RAM_BYTES];
        copyWaveRamTo(result);
        return result;
    }

    void copyWaveRamTo(byte[] destination) {
        byte[][] banks = image().banks;
        for (int i = 0; i < banks.length; i++) {
            System.arraycopy(banks[i], 0, destination, i * BANK_BYTES, BANK_BYTES);
        }
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof CdPcmState that
                && enabledChannelMask == that.enabledChannelMask
                && selectedChannel == that.selectedChannel
                && selectedBank == that.selectedBank
                && chipEnabled == that.chipEnabled
                && leftOutput == that.leftOutput
                && rightOutput == that.rightOutput
                && channels().equals(that.channels())
                && Arrays.deepEquals(image().banks, that.image().banks);
    }

    @Override
    public int hashCode() {
        int hash = Objects.hash(channels(), enabledChannelMask, selectedChannel, selectedBank, chipEnabled,
                leftOutput, rightOutput);
        // Arrays.hashCode(byte[]) across bank boundaries, without materialising the flat array.
        int waveHash = 1;
        for (byte[] bank : image().banks) {
            for (byte value : bank) waveHash = 31 * waveHash + value;
        }
        return 31 * hash + waveHash;
    }

    @Override
    public String toString() {
        return "CdPcmState[channels=" + channels() + ", enabledChannelMask=" + enabledChannelMask
                + ", selectedChannel=" + selectedChannel + ", selectedBank=" + selectedBank
                + ", chipEnabled=" + chipEnabled + ", leftOutput=" + leftOutput + ", rightOutput=" + rightOutput
                + ", waveRam=64 KiB]";
    }

    /**
     * One channel. {@code addressFixed11} is the unsigned 32-bit sample address with 11 fraction
     * bits (the RAM byte read is bits 11-26); {@code startPage} is ST (the high byte of the start
     * address), {@code loopAddress} is LS, {@code frequency} is FD (5.11 fixed point), and
     * {@code envelope}/{@code pan} are ENV and PAN (left level in the low nibble).
     */
    public record Channel(long addressFixed11, int startPage, int loopAddress, int frequency,
                          int envelope, int pan) {
        public Channel {
            if (addressFixed11 < 0 || addressFixed11 > 0xFFFF_FFFFL) {
                throw new IllegalArgumentException("PCM sample address must be unsigned 32-bit");
            }
            requireUnsigned(startPage, 0xFF, "ST");
            requireUnsigned(loopAddress, 0xFFFF, "LS");
            requireUnsigned(frequency, 0xFFFF, "FD");
            requireUnsigned(envelope, 0xFF, "ENV");
            requireUnsigned(pan, 0xFF, "PAN");
        }
    }

    static void requireUnsigned(int value, int maximum, String field) {
        if (value < 0 || value > maximum) {
            throw new IllegalArgumentException(field + " must be 0-" + maximum + ": " + value);
        }
    }

    static void requireOutput(int value) {
        if (value < Short.MIN_VALUE || value > Short.MAX_VALUE) {
            throw new IllegalArgumentException("PCM output must be signed 16-bit: " + value);
        }
    }
}
