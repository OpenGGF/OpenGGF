package com.openggf.game.soniccd.audio;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestCdCddaPlayer {
    private static final int SAMPLES_PER_SECTOR = 588;
    private static final int TRACK_SECTORS = 21;
    private static final int TRACK_SAMPLES = TRACK_SECTORS * SAMPLES_PER_SECTOR;

    @Test
    void boundedRefillsPreserveLoopSamplesAndRewindState() {
        List<Integer> reads = new ArrayList<>();
        CdCddaPlayer player = new CdCddaPlayer(new CdCddaPlayer.TrackSource() {
            @Override
            public long programFrames(int track) {
                return TRACK_SECTORS;
            }

            @Override
            public byte[] readFrames(int track, long firstFrame, int count) {
                reads.add(count);
                int start = Math.toIntExact(firstFrame) * SAMPLES_PER_SECTOR;
                int length = count * SAMPLES_PER_SECTOR;
                ByteBuffer pcm = ByteBuffer.allocate(length * 4).order(ByteOrder.LITTLE_ENDIAN);
                for (int i = start; i < start + length; i++) {
                    short sample = (short) (8 * (i % 4000));
                    pcm.putShort(sample);
                    pcm.putShort((short) -sample);
                }
                return pcm.array();
            }
        });
        player.bindOutputRate(CdCddaPlayer.SOURCE_RATE);
        player.play(3, true);

        int lead = 7 * SAMPLES_PER_SECTOR;
        player.render(new short[lead * 2], lead);
        var snapshot = player.state();
        short[] first = new short[TRACK_SAMPLES * 2];
        player.render(first, TRACK_SAMPLES);
        var after = player.state();

        short[] expected = new short[first.length];
        for (int i = 0; i < TRACK_SAMPLES; i++) {
            int position = (lead + i) % TRACK_SAMPLES;
            short sample = (short) (7 * (position % 4000));
            expected[i * 2] = sample;
            expected[i * 2 + 1] = (short) -sample;
        }
        assertArrayEquals(expected, first, "loop playback keeps every sample across refill boundaries");
        assertEquals(snapshot, after, "a full loop returns to the same transport state");

        player.restore(snapshot);
        short[] replay = new short[first.length];
        player.render(replay, TRACK_SAMPLES);
        assertArrayEquals(first, replay);
        assertEquals(after, player.state());
        assertTrue(reads.stream().allMatch(count -> count <= 8), "CD-DA refills must stay small: " + reads);
    }
}
