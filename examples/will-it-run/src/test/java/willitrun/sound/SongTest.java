// Copyright (C) 2026 OpenGGF contributors. GPL-2.0-or-later, see LICENSE.
package willitrun.sound;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.ByteBuffer;
import java.util.Random;
import org.junit.jupiter.api.Test;

class SongTest {
    @Test
    void readsBothFormats() {
        assertDoesNotThrow(() -> new Song(DoomSoundTest.song()));
        byte[] track = {0, (byte) 0xc0, 5, 0, (byte) 0x90, 60, 100, 96, 60, 0, 0, (byte) 0xff, 0x2f, 0};
        byte[] midi = ByteBuffer.allocate(22 + track.length).putInt(0x4d546864).putInt(6).putShort((short) 0).putShort((short) 1)
                .putShort((short) 96).putInt(0x4d54726b).putInt(track.length).put(track).array();
        assertDoesNotThrow(() -> new Song(midi));
        // Damaged files are refused as such, whatever the damage.
        Random random = new Random(1993);
        for (byte[] whole : new byte[][] {DoomSoundTest.song(), midi}) {
            for (int cut = 0; cut < whole.length - 1; cut++) {
                byte[] part = java.util.Arrays.copyOf(whole, cut);
                assertThrows(Song.BadSong.class, () -> new Song(part));
            }
            for (int i = 0; i < 20_000; i++) {
                byte[] wrong = whole.clone();
                wrong[random.nextInt(wrong.length)] = (byte) random.nextInt();
                try {
                    new Song(wrong);
                } catch (Song.BadSong expected) {
                    // the only acceptable failure
                }
            }
        }
    }
}
