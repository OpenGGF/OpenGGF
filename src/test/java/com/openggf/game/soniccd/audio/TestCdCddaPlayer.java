package com.openggf.game.soniccd.audio;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;

import static org.junit.jupiter.api.Assertions.*;

class TestCdCddaPlayer {
    @Test
    void losingTheMusicDiscRechecksTheShorterGameTrackAndInvalidatesTheCachedSamples() {
        for (boolean loop : new boolean[] {true, false}) {
            var player = new CdCddaPlayer(new CdCddaPlayer.TrackSource() {
                boolean game;
                @Override public long programFrames(int track) { return game ? 1 : 10; }
                @Override public byte[] readFrames(int track, long start, int count) throws IOException {
                    if (!game && start > 0) throw new IOException("Disc removed");
                    assertTrue(start + count <= programFrames(track));
                    var frames = new byte[2352 * count];
                    java.util.Arrays.fill(frames, (byte) (game ? 2 : 1));
                    return frames;
                }
                @Override public boolean fallBackToGame() { game = true; return true; }
            });
            player.bindOutputRate(44_100);
            player.play(3, loop);
            var samples = new short[9 * 588 * 2];
            player.render(samples, samples.length / 2);
            // Games and music discs return 0x0202 and 0x0101 respectively at the reset gain.
            double gain = (double) CdCddaPlayer.RESET_VOLUME / CdCddaPlayer.FADER_FULL;
            assertEquals(Math.round(0x0101 * gain), samples[0]);
            assertEquals(loop ? Math.round(0x0202 * gain) : 0, samples[samples.length - 1]);
            assertEquals(loop ? 3 : 0, player.state().track());
        }
    }

    @Test
    void losingTheGameDiscStillReportsAnError() {
        var player = new CdCddaPlayer(new CdCddaPlayer.TrackSource() {
            @Override public long programFrames(int track) { return 10; }
            @Override public byte[] readFrames(int track, long start, int count) throws IOException {
                throw new IOException("Game disc unavailable");
            }
        });
        player.bindOutputRate(44_100);
        player.play(3, false);
        assertThrows(UncheckedIOException.class, () -> player.render(new short[2], 1));
    }
}
