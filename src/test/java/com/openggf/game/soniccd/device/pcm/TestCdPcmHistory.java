package com.openggf.game.soniccd.device.pcm;

import com.sun.management.ThreadMXBean;
import org.junit.jupiter.api.Test;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Objects;

import static com.openggf.game.soniccd.device.pcm.CdPcmDevice.BANK_BYTES;
import static com.openggf.game.soniccd.device.pcm.CdPcmDevice.WAVE_RAM_BYTES;
import static com.openggf.game.soniccd.device.pcm.CdPcmRegister.*;
import static org.junit.jupiter.api.Assertions.*;

class TestCdPcmHistory {
    @Test
    void rotatingWritesAndMovingChannelsDoNotCopyTheWholeWaveImage() {
        var chip = playingChip();
        var history = new CdPcmState[32];
        var next = new CdPcmState[history.length];
        chip.restoreState(chip.captureState());
        var counter = ManagementFactory.getThreadMXBean() instanceof ThreadMXBean bean
                && bean.isThreadAllocatedMemoryEnabled() ? bean : null;
        long before = counter == null ? -1 : counter.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < history.length; i++) {
            chip.writeRegisterAtBoundary(CONTROL, 0x80 | (i & 15));
            chip.writeAtBoundary(BANK_BYTES, i + 1);
            history[i] = chip.captureState();
            chip.step();
            next[i] = chip.captureState();
            chip.restoreState(next[i]);
        }
        if (before >= 0) {
            long bytes = counter.getCurrentThreadAllocatedBytes() - before;
            // Allow one changed bank, both sets of channel registers and allocation-counter noise.
            assertTrue(bytes < 2L * BANK_BYTES * history.length, "PCM history allocated " + bytes + " bytes");
        }

        for (int i = history.length - 1; i >= 0; i--) {
            chip.restoreState(history[i]);
            assertEquals(i + 1, chip.readAtBoundary(BANK_BYTES));
            assertArrayEquals(history[i].waveRam(), next[i].waveRam());
            assertNotEquals(history[i].channels(), next[i].channels());
            chip.step();
            assertEquals(next[i], chip.captureState());
        }
    }

    @Test
    void restoringAndRebranchingKeepsBothWaveImagesAndOutputDeltas() {
        var chip = playingChip();
        chip.writeRegisterAtBoundary(CONTROL, 0x8f);
        byte[] tail = {3, 4};
        chip.writeBankedRamAtBoundary(BANK_BYTES - 2, tail);
        tail[1] = 0;
        var fork = chip.captureState();
        var samples = chip.advanceSamples(37);
        chip.fillBankAtBoundary(0, 0x85);
        chip.writeAtBoundary(2 * BANK_BYTES - 1, 7);
        var first = chip.captureState();
        var firstSamples = chip.advanceSamples(37);

        chip.restoreState(fork);
        chip.writeBankedRamAtBoundary(BANK_BYTES - 1, new byte[]{9});
        chip.fillBankAtBoundary(0, 0x02);
        var second = chip.captureState();
        var secondSamples = chip.advanceSamples(37);
        assertNotEquals(firstSamples, secondSamples);
        chip.reset();
        assertEquals(new CdPcmDevice().captureState(), chip.captureState());

        chip.restoreState(first);
        assertEquals(7, chip.readAtBoundary(2 * BANK_BYTES - 1));
        assertEquals(firstSamples, chip.advanceSamples(37));
        chip.restoreState(fork);
        assertEquals(4, chip.readAtBoundary(2 * BANK_BYTES - 1));
        assertEquals(samples, chip.advanceSamples(37));
        chip.restoreState(second);
        assertEquals(9, chip.readAtBoundary(2 * BANK_BYTES - 1));
        assertEquals(secondSamples, chip.advanceSamples(37));
    }

    @Test
    void flatRecordCopiesAreDefensiveAndUseTheOriginalContentHash() {
        var chip = playingChip();
        var original = chip.captureState();
        var channels = new ArrayList<>(original.channels());
        byte[] bytes = original.waveRam();
        var copy = new CdPcmState(channels, original.enabledChannelMask(), original.selectedChannel(),
                original.selectedBank(), original.chipEnabled(), original.leftOutput(), original.rightOutput(), bytes);
        int fields = Objects.hash(channels, original.enabledChannelMask(), original.selectedChannel(),
                original.selectedBank(), original.chipEnabled(), original.leftOutput(), original.rightOutput());
        assertEquals(31 * fields + Arrays.hashCode(bytes), copy.hashCode());
        channels.clear();
        bytes[0] = 0;
        copy.waveRam()[0] = 0;
        assertThrows(UnsupportedOperationException.class, () -> copy.channels().clear());
        assertEquals(original, copy);
        assertEquals(original.hashCode(), copy.hashCode());
        assertNotEquals(original, new CdPcmState(original.channels(), original.enabledChannelMask(),
                original.selectedChannel(), original.selectedBank(), original.chipEnabled(),
                original.leftOutput(), original.rightOutput(), bytes));
        assertThrows(IllegalArgumentException.class,
                () -> new CdPcmState(copy.channels(), 0, 0, 0, false, 0, 0, new byte[WAVE_RAM_BYTES - 1]));
        assertThrows(IllegalArgumentException.class, () -> chip.writeBankedRamAtBoundary(BANK_BYTES - 1, new byte[2]));
        assertEquals(copy, chip.captureState());
    }

    private static CdPcmDevice playingChip() {
        var chip = new CdPcmDevice();
        for (int bank = 0; bank < 16; bank++) chip.fillBankAtBoundary(bank, 0x81 + bank);
        for (int ch = 0; ch < CdPcmDevice.CHANNEL_COUNT; ch++) {
            chip.writeRegisterAtBoundary(CONTROL, 0xc0 | ch);
            chip.writeRegisterAtBoundary(START, ch * 32);
            chip.writeRegisterAtBoundary(ENVELOPE, 32 + ch);
            chip.writeRegisterAtBoundary(FREQUENCY_LOW, ch + 1);
            chip.writeRegisterAtBoundary(FREQUENCY_HIGH, 8);
        }
        chip.writeRegisterAtBoundary(CHANNEL_OFF, 0);
        chip.step();
        return chip;
    }
}
