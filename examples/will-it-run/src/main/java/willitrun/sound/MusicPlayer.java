// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.sound;

import willitrun.core.Wad;

/**
 * i_oplmusic.c: plays a {@link Song} on the {@link Synth} with the WAD's GENMIDI instruments, as Doom 1.9 does.
 * {@link Arranger} takes its pitches and levels from here, and records the drums with it.
 */
final class MusicPlayer {
    static final int INSTRUMENTS = 128, PERCUSSION = 47, INSTRUMENT_SIZE = 36, HEADER = 8;
    static final int FIXED_NOTE = 1, DOUBLE_VOICE = 4;

    private static final class Channel {
        int index, instrument, volume, volumeBase, bend;
    }

    private static final class Voice {
        int index, instrument = -1, part, key, note, frequency, noteVolume, carrierLevel, modulatorLevel;
        Channel channel;
    }

    private final Synth synth;
    private final int sampleRate;
    private final byte[] bank;
    private final Channel[] channels = new Channel[16];
    private final Voice[] voices = new Voice[Synth.VOICES];
    private final Voice[] free = new Voice[Synth.VOICES], sounding = new Voice[Synth.VOICES], moved = new Voice[Synth.VOICES];
    private int freeCount = Synth.VOICES, soundingCount;
    /** Frequency numbers in 32nds of a semitone; the first 284 lie below the octave that repeats. */
    private final int[] frequencies = new int[668];
    /** MIDI volume to the chip's level. */
    private final int[] loudness = {
        0, 1, 3, 5, 6, 8, 10, 11, 13, 14, 16, 17, 19, 20, 22, 23, 25, 26, 27, 29, 30, 32, 33, 34, 36, 37, 39, 41, 43, 45,
        47, 49, 50, 52, 54, 55, 57, 59, 60, 61, 63, 64, 66, 67, 68, 69, 71, 72, 73, 74, 75, 76, 77, 79, 80, 81, 82, 83,
        84, 84, 85, 86, 87, 88, 89, 90, 91, 92, 92, 93, 94, 95, 96, 96, 97, 98, 99, 99, 100, 101, 101, 102, 103, 103,
        104, 105, 105, 106, 107, 107, 108, 109, 109, 110, 110, 111, 112, 112, 113, 113, 114, 114, 115, 115, 116, 117,
        117, 118, 118, 119, 119, 120, 120, 121, 121, 122, 122, 123, 123, 123, 124, 124, 125, 125, 126, 126, 127, 127};
    private Song song;
    private boolean looping, paused;
    private int next, volume;
    /** Samples since the song started. */
    private long clock;

    /** @param genmidi the GENMIDI lump, which a WAD without one replaces with silence */
    MusicPlayer(byte[] genmidi, int sampleRate) {
        bank = genmidi.length >= HEADER + (INSTRUMENTS + PERCUSSION) * INSTRUMENT_SIZE ? genmidi : null;
        this.sampleRate = sampleRate;
        synth = new Synth(sampleRate);
        for (int i = 0; i < frequencies.length; i++)
            frequencies[i] = Math.min(1023, (int) (512 * Math.pow(2, (i - 284 + 1.085) / 384)));
        for (int i = 0; i < channels.length; i++) (channels[i] = new Channel()).index = i;
        for (int i = 0; i < voices.length; i++) (voices[i] = free[i] = new Voice()).index = i;
    }

    void play(Song next, boolean loop) {
        stop();
        if (bank == null) return;
        song = next;
        looping = loop;
        paused = false;
        restart();
    }

    private void restart() {
        clock = 0;
        next = 0;
        for (Channel c : channels) {
            c.instrument = c.bend = 0;
            c.volumeBase = 100;
            c.volume = Math.min(volume, 100);
        }
    }

    void stop() {
        for (Channel c : channels) allNotesOff(c);
        song = null;
    }

    boolean playing() { return song != null; }

    /** Holds the score. Melody notes are released; drums ring out. */
    void pause() {
        paused = true;
        for (Voice v : voices) if (v.channel != null && v.instrument < INSTRUMENTS) synth.frequency(v.index, v.frequency, false);
    }

    void resume() { paused = false; }

    /** @param volume 0-127 */
    void volume(int volume) {
        if (this.volume == volume) return;
        this.volume = volume;
        for (Channel c : channels) channelVolume(c, c.index == Song.PERCUSSION ? volume : c.volumeBase);
    }

    /** Adds {@code count} samples of the song to {@code out}. */
    void render(int[] out, int at, int count) {
        while (count > 0) {
            int run = count;
            if (song != null && !paused) {
                while (next < song.count && sample(song.times[next]) <= clock) play(song.events[next++]);
                if (next == song.count && sample(song.length) <= clock) {
                    if (looping) {
                        restart();
                        continue;
                    }
                    stop();
                } else {
                    long due = sample(next < song.count ? song.times[next] : song.length);
                    run = (int) Math.min(count, due - clock);
                    clock += run;
                }
            }
            synth.render(out, at, run);
            at += run;
            count -= run;
        }
    }

    private long sample(long micros) { return micros * sampleRate / 1_000_000; }

    private void play(int event) {
        Channel c = channels[event >> 16 & 15];
        int first = event >> 8 & 255, second = event & 255;
        switch (event >> 24) {
            case Song.OFF -> {
                for (int i = 0; i < soundingCount; i++)
                    if (sounding[i].channel == c && sounding[i].key == first) release(i--);
            }
            case Song.ON -> noteOn(c, first, second);
            case Song.CONTROL -> {
                if (first == Song.VOLUME) channelVolume(c, second);
                else if (first == Song.ALL_NOTES_OFF) allNotesOff(c);
            }
            case Song.PROGRAM -> c.instrument = first;
            case Song.BEND -> bend(c, second - 64);
            default -> { }
        }
    }

    private void allNotesOff(Channel c) {
        for (int i = 0; i < soundingCount; i++) if (sounding[i].channel == c) release(i--);
    }

    private void release(int index) {
        Voice v = sounding[index];
        synth.frequency(v.index, v.frequency, false);
        v.channel = null;
        System.arraycopy(sounding, index + 1, sounding, index, --soundingCount - index);
        free[freeCount++] = v;
    }

    private void noteOn(Channel c, int key, int velocity) {
        // Some songs end a note with a silent one.
        if (velocity == 0) {
            play(Song.OFF << 24 | c.index << 16 | key << 8);
            return;
        }
        int instrument = c.instrument, note = key;
        if (c.index == Song.PERCUSSION) {
            if (key < 35 || key > 81) return;
            instrument = INSTRUMENTS + key - 35;
            note = 60;
        }
        if (freeCount == 0) replaceVoice();
        voiceOn(c, instrument, 0, note, key, velocity);
        if ((flags(instrument) & DOUBLE_VOICE) != 0) voiceOn(c, instrument, 1, note, key, velocity);
    }

    /** Gives up the second half of a double instrument, else a note on the highest channel. */
    private void replaceVoice() {
        int result = 0;
        for (int i = 0; i < soundingCount; i++)
            if (sounding[i].part != 0 || sounding[i].channel.index >= sounding[result].channel.index) result = i;
        release(result);
    }

    private void voiceOn(Channel c, int instrument, int part, int note, int key, int velocity) {
        if (freeCount == 0) return;
        Voice v = free[0];
        System.arraycopy(free, 1, free, 0, --freeCount);
        sounding[soundingCount++] = v;
        v.channel = c;
        v.key = key;
        v.note = note(instrument, note);
        if (v.instrument != instrument || v.part != part) load(v, instrument, part);
        voiceVolume(v, velocity);
        v.frequency = 0;
        tune(v);
    }

    /** Some instruments always play the same note. */
    int note(int instrument, int note) {
        return (flags(instrument) & FIXED_NOTE) != 0 ? bank[HEADER + instrument * INSTRUMENT_SIZE + 3] & 255 : note;
    }

    int flags(int instrument) { return Wad.u16(bank, HEADER + instrument * INSTRUMENT_SIZE); }

    /** Where one part's 16 bytes start: modulator (6), feedback, carrier (6), unused, note offset (2). */
    static int part(int instrument, int part) { return HEADER + instrument * INSTRUMENT_SIZE + 4 + 16 * part; }

    private static int part(Voice v) { return part(v.instrument, v.part); }

    private void load(Voice v, int instrument, int part) {
        v.instrument = instrument;
        v.part = part;
        int at = part(v);
        boolean additive = (bank[at + 6] & 1) != 0;
        // Whatever the note's volume will set starts silent.
        v.carrierLevel = bank[at + 11] & 0xc0 | 63;
        v.modulatorLevel = bank[at + 4] & 0xc0 | (additive ? 63 : bank[at + 5] & 63);
        load(v.index, true, at + 7, v.carrierLevel);
        load(v.index, false, at, v.modulatorLevel);
        synth.connection(v.index, bank[at + 6] & 255);
    }

    private void load(int voice, boolean carrier, int at, int level) {
        synth.level(voice, carrier, level);
        synth.operator(voice, carrier, bank[at] & 255, bank[at + 1] & 255, bank[at + 2] & 255, bank[at + 3] & 255);
    }

    /** How far a note is turned down, in steps of 0.75 dB from 0 to 63. */
    int level(int velocity, int volume) { return 63 - (loudness[velocity] * 2 * (loudness[volume] + 1) >> 9); }

    private void voiceVolume(Voice v, int velocity) {
        v.noteVolume = velocity;
        int level = level(velocity, v.channel.volume);
        if (level == (v.carrierLevel & 63)) return;
        v.carrierLevel = level | v.carrierLevel & 0xc0;
        synth.level(v.index, true, v.carrierLevel);
        int at = part(v), own = bank[at + 5] & 255;
        if ((bank[at + 6] & 1) == 0 || own == 63) return;
        int modulator = Math.max(own, level) | v.modulatorLevel & 0xc0;
        if (modulator == v.modulatorLevel) return;
        v.modulatorLevel = modulator;
        synth.level(v.index, false, modulator);
    }

    /** DMX also held a song below the volume it started at. That would undo the player's change, so it is left out. */
    private void channelVolume(Channel c, int wanted) {
        c.volumeBase = wanted;
        c.volume = Math.min(wanted, volume);
        for (Voice v : voices) if (v.channel == c) voiceVolume(v, v.noteVolume);
    }

    private void bend(Channel c, int bend) {
        c.bend = bend;
        // Bent voices move to the back of the queue, which changes who is replaced first.
        int kept = 0, bent = 0;
        for (int i = 0; i < soundingCount; i++) {
            Voice v = sounding[i];
            if (v.channel == c) {
                tune(v);
                moved[bent++] = v;
            } else sounding[kept++] = v;
        }
        System.arraycopy(moved, 0, sounding, kept, bent);
    }

    /** The chip's ten-bit frequency number for a note, with its octave above it. */
    int frequency(int instrument, int part, int note, int bend) {
        if ((flags(instrument) & FIXED_NOTE) == 0) note += Wad.i16(bank, part(instrument, part) + 14);
        while (note < 0) note += 12;
        while (note > 95) note -= 12;
        int index = 64 + 32 * note + bend;
        // The second part of a double instrument is slightly out of tune with the first.
        if (part != 0) index += (bank[HEADER + instrument * INSTRUMENT_SIZE + 2] & 255) / 2 - 64;
        index = Math.max(0, index);
        return index < 284 ? frequencies[index]
                : frequencies[(index - 284) % 384 + 284] | Math.min(7, (index - 284) / 384) << 10;
    }

    private void tune(Voice v) {
        int frequency = frequency(v.instrument, v.part, v.note, v.channel.bend);
        if (frequency == v.frequency) return;
        v.frequency = frequency;
        synth.frequency(v.index, frequency, true);
    }
}
