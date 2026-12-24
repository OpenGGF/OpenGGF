// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.sound;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import willitrun.core.Wad;
import willitrun.game.Runs;

/** Reads arranged songs back as the sound driver does. */
class ArrangerTest {
    /** A note as the driver would start it. */
    private record Played(int frame, int note, int length) { }

    /** Follows one track to its end or its jump. Every subroutine has to come back and every jump go to the start. */
    private static List<Played> play(byte[] song, int channel, int frames, boolean loop) {
        int pointer = channel < 6 ? 6 + 4 * channel : 30 + 6 * (channel - 6), start = word(song, pointer), at = start, back = -1, now = 0;
        List<Played> played = new ArrayList<>();
        boolean tied = false;
        while (true) {
            int command = song[at++] & 255;
            switch (command) {
                case 0xe1, 0xe4, 0xef, 0xf5 -> at++;
                case 0xe7 -> tied = true;
                case 0xf8 -> {
                    assertEquals(-1, back, "one level of calls");
                    back = at + 2;
                    at = word(song, at);
                }
                case 0xf9 -> {
                    at = back;
                    back = -1;
                }
                case 0xf6 -> {
                    assertTrue(loop);
                    assertEquals(start, word(song, at));
                    assertEquals(frames, now, "channel " + channel);
                    return played;
                }
                case 0xf2 -> {
                    assertTrue(!loop || at - 1 == start, "only an unused channel of a looping song stops");
                    return played;
                }
                default -> {
                    int length = command;
                    if (command >= 0x80) length = song[at++] & 255;
                    assertTrue(length > 0 && length < 128 && command < 0xe0 && (command >= 0x80 || tied), "command " + command);
                    if (command > 0x80) played.add(new Played(now, command - 0x81, length));
                    else if (tied) played.add(new Played(played.getLast().frame, played.removeLast().note, now + length));
                    now += length;
                    tied = false;
                }
            }
        }
    }

    private static int word(byte[] song, int at) { return (song[at] & 255 | (song[at + 1] & 255) << 8) - 0x8000; }

    private static int frames(Map<String, byte[]> files) {
        return Integer.parseInt(new String(files.get("manifest.json")).replaceAll("(?s).*\"previewFrames\":(\\d+).*", "$1"));
    }

    @Test
    void notesKeepTheirPitchAndTime() throws Exception {
        Song song = new Song();
        song.add(0, Song.PROGRAM, 0, 5, 0);
        song.add(500_000, Song.ON, 0, 69, 127);
        song.add(1_000_000, Song.OFF, 0, 69, 0);
        song.add(1_000_000, Song.ON, 0, 72, 127);
        song.add(4_000_000, Song.OFF, 0, 72, 0);
        song.add(4_000_000, Song.ON, Song.PERCUSSION, 38, 127);
        song.length = 5_000_000;
        var files = Arranger.arrange(song, DoomSoundTest.instruments(), true);
        assertEquals(300, frames(files));
        byte[] track = files.get("track.bin");
        List<Played> notes = new ArrayList<>();
        for (int channel = 1; channel < 9; channel++) notes.addAll(play(track, channel, 300, true));
        // A above middle C is 57 semitones above the driver's lowest note. GENMIDI's usual octave down is not in this bank.
        assertEquals(2, notes.size());
        assertEquals(notes.getFirst().note + 3, notes.getLast().note);
        assertEquals(69, notes.getFirst().note, 0, "one octave above concert pitch, as DMX tunes a bank without offsets");
        assertTrue(notes.stream().anyMatch(n -> n.frame == 30) && notes.stream().anyMatch(n -> n.frame == 60));
        assertEquals(List.of(240), play(track, 0, 300, true).stream().map(Played::frame).toList());
        assertNotNull(files.get("dac/asset-000.pcm"));
    }

    @Test
    void repeatsShrinkWithoutChangingTheTrack() {
        List<byte[]> track = new ArrayList<>();
        for (int i = 0; i < 4000; i++) track.add(new byte[] {(byte) (0x81 + i % 50 * 7 % 60), (byte) (1 + i / 1000)});
        Repeats repeats = new Repeats(List.of(track, List.of()));
        List<byte[]> unfolded = new ArrayList<>();
        int size = 0;
        for (byte[] command : repeats.tracks.getFirst()) {
            size += command.length;
            if ((command[0] & 255) == 0xf8) unfolded.addAll(repeats.routines.get(command[1] & 255 | (command[2] & 255) << 8));
            else unfolded.add(command);
        }
        for (List<byte[]> routine : repeats.routines) for (byte[] command : routine) size += command.length;
        assertTrue(size < 2000, "size " + size);
        assertEquals(track.stream().map(java.util.Arrays::toString).toList(), unfolded.stream().map(java.util.Arrays::toString).toList());
        assertTrue(repeats.tracks.getLast().isEmpty());
    }

    /** With a real WAD: all of its songs fit the driver, end together, and lose few notes. */
    @Test
    void everySongOfTheWadFits() throws Exception {
        Wad wad = new Wad(Runs.wad());
        byte[] instruments = wad.lump(wad.num("GENMIDI"));
        int songs = 0;
        for (int lump = 0; lump < wad.count(); lump++) {
            if (!wad.name(lump).startsWith("D_")) continue;
            Song song = new Song(wad.lump(lump));
            Arranger arranger = new Arranger(song, instruments, true);
            var files = arranger.write();
            assertNotNull(files, wad.name(lump));
            byte[] track = files.get("track.bin");
            assertTrue(track.length <= 0x8000 && files.get("voices/global.bin").length <= 256 * 25, wad.name(lump));
            int notes = 0, bytes = 0;
            for (int channel = 0; channel < 9; channel++) notes += play(track, channel, frames(files), true).size();
            for (byte[] file : files.values()) bytes += file.length;
            assertTrue(notes > 0 && bytes < 2 << 20, wad.name(lump));
            songs++;
        }
        assertTrue(songs > 10);
    }
}
