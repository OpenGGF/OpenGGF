// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard; (C) 2006 Ben Ryves.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.sound;

import java.util.Arrays;

/**
 * A score as a list of timed events, read from id's MUS format (mus2mid.c) or the standard MIDI files Freedoom uses
 * (midifile.c). Channel 15 is percussion whichever format it came from.
 */
final class Song {
    static final int OFF = 0, ON = 1, CONTROL = 2, PROGRAM = 3, BEND = 4;
    static final int VOLUME = 7, ALL_NOTES_OFF = 123, PERCUSSION = 15;
    private static final int TEMPO = 5;
    /** Read past the end of the lump, or something that is not a song. */
    static final class BadSong extends Exception {
        private static final long serialVersionUID = 1;

        BadSong(String message) { super(message); }
    }

    /** Microseconds from the start, then the events themselves: kind, channel and two values, eight bits each. */
    long[] times = new long[1024];
    int[] events = new int[1024];
    int count;
    /** When a looping song starts again. */
    long length;

    private final byte[] data;
    private int at;

    Song(byte[] data) throws BadSong {
        this.data = data;
        if (data.length > 4 && data[0] == 'M' && data[1] == 'T' && data[2] == 'h' && data[3] == 'd') midi();
        else if (data.length > 16 && data[0] == 'M' && data[1] == 'U' && data[2] == 'S' && data[3] == 0x1a) mus();
        else throw new BadSong("Neither MUS nor MIDI");
        length += 5000;
    }

    /** An empty score, to fill with {@link #add}. */
    Song() { data = new byte[0]; }

    void add(long time, int kind, int channel, int first, int second) {
        if (count == events.length) {
            times = Arrays.copyOf(times, 2 * count);
            events = Arrays.copyOf(events, 2 * count);
        }
        times[count] = time;
        events[count++] = kind << 24 | channel << 16 | first << 8 | second;
    }

    private int next() throws BadSong {
        if (at < 0 || at >= data.length) throw new BadSong("The song ends too soon");
        return data[at++] & 255;
    }

    /** Seven bits a byte, most significant first. */
    private int variable() throws BadSong {
        int value = 0, b;
        do {
            b = next();
            value = value << 7 | b & 127;
        } while ((b & 128) != 0);
        return value;
    }

    private int big(int bytes) throws BadSong {
        int value = 0;
        while (bytes-- > 0) value = value << 8 | next();
        return value;
    }

    private void mus() throws BadSong {
        at = (data[6] & 255) | (data[7] & 255) << 8;
        int[] channels = new int[16], velocities = new int[16];
        Arrays.fill(channels, -1);
        channels[PERCUSSION] = PERCUSSION;
        Arrays.fill(velocities, 127);
        int used = 0;
        long tick = 0;
        while (true) {
            int descriptor = next(), kind = descriptor >> 4 & 7;
            if (kind == 6) break;
            int channel = channels[descriptor & 15];
            long time = tick * 1_000_000 / 140;
            if (channel < 0) {
                // Channels are numbered as they appear: a new note may push out one on an equal or later channel.
                channel = channels[descriptor & 15] = used++;
                add(time, CONTROL, channel, ALL_NOTES_OFF, 0);
            }
            int value = next();
            switch (kind) {
                case 0 -> add(time, OFF, channel, value & 127, 0);
                case 1 -> {
                    if ((value & 128) != 0) velocities[channel] = next() & 127;
                    add(time, ON, channel, value & 127, velocities[channel]);
                }
                case 2 -> add(time, BEND, channel, 0, value >> 1);
                case 3 -> { if (value == 11) add(time, CONTROL, channel, ALL_NOTES_OFF, 0); }
                case 4 -> {
                    int setting = next();
                    if (value == 0) add(time, PROGRAM, channel, setting & 127, 0);
                    else if (value == 3) add(time, CONTROL, channel, VOLUME, Math.min(setting, 127));
                }
                default -> throw new BadSong("Unknown MUS event " + kind);
            }
            if ((descriptor & 128) != 0) tick += variable();
        }
        length = tick * 1_000_000 / 140;
    }

    private void midi() throws BadSong {
        at = 8;
        big(2);
        int tracks = big(2), division = big(2);
        if (division == 0 || division >= 0x8000) throw new BadSong("Unsupported MIDI timing");
        long last = 0;
        for (int t = 0; t < tracks; t++) {
            if (big(4) != 0x4d54726b) throw new BadSong("Missing MIDI track");
            int size = big(4), end = at + size;
            if (size < 0 || end < 0 || end > data.length) throw new BadSong("The song ends too soon");
            last = Math.max(last, track(end));
            at = end;
        }
        // Merge the tracks: by tick, and in track order within one.
        long[] order = new long[count];
        for (int i = 0; i < count; i++) order[i] = times[i] << 24 | i;
        Arrays.sort(order);
        int[] unsorted = events;
        events = new int[count];
        times = new long[count];
        int kept = 0;
        long tick = 0, tempo = 500_000;
        // Whole microseconds would drift over a long song.
        double time = 0;
        for (long entry : order) {
            time += ((entry >> 24) - tick) * (double) tempo / division;
            tick = entry >> 24;
            int event = unsorted[(int) entry & 0xffffff];
            if (event >>> 24 == TEMPO) tempo = Math.max(1, event & 0xffffff);
            else {
                times[kept] = (long) time;
                events[kept++] = event;
            }
        }
        count = kept;
        length = (long) (time + (last - tick) * (double) tempo / division);
    }

    /** Adds one track's events, timed in ticks for now, and returns its last tick. */
    private long track(int end) throws BadSong {
        long tick = 0;
        int status = 0;
        while (at < end) {
            tick += variable();
            int b = next();
            if (b >= 128) status = b;
            else at--;
            if (status == 0xff) {
                int type = next(), size = variable();
                if (type == 0x2f) return tick;
                if (type == 0x51 && size == 3) {
                    int tempo = big(3);
                    add(tick, TEMPO, tempo >> 16, tempo >> 8 & 255, tempo & 255);
                } else at += size;
                continue;
            }
            if (status == 0xf0 || status == 0xf7) {
                at += variable();
                continue;
            }
            if (status < 128) throw new BadSong("Unknown MIDI event");
            int channel = (status & 15) == 9 ? PERCUSSION : (status & 15) == 15 ? 9 : status & 15;
            int first = next() & 127;
            switch (status >> 4) {
                case 8 -> { next(); add(tick, OFF, channel, first, 0); }
                case 9 -> {
                    int velocity = next() & 127;
                    add(tick, velocity == 0 ? OFF : ON, channel, first, velocity);
                }
                case 10 -> next();
                case 11 -> add(tick, CONTROL, channel, first, next() & 127);
                case 12 -> add(tick, PROGRAM, channel, first, 0);
                case 14 -> add(tick, BEND, channel, 0, next() & 127);
                default -> { }
            }
            if (count >= 1 << 24) throw new BadSong("The song is too long");
        }
        return tick;
    }
}
