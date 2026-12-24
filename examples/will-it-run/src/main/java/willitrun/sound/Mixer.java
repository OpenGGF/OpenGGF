// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.sound;

import willitrun.Doom;
import willitrun.api.PcmOut;
import willitrun.api.Sound;
import willitrun.core.Tables;
import willitrun.core.Wad;
import willitrun.info.Info;
import willitrun.info.Music;
import willitrun.info.Sfx;
import willitrun.info.SfxInfo;
import willitrun.world.Defs;
import willitrun.world.Mobj;
import willitrun.world.Sector;

import java.util.Arrays;

/**
 * s_sound.c and the mixing under it: eight sound channels and the music, joined into one stream. {@link #frame}
 * sends the stream on in packets, one for each update of the host.
 *
 * <p>The host starts a packet at the next audio block, and every update is followed by exactly one block. So each
 * packet carries one block of new sound and then {@link #OVERLAP} samples of the block after, fading out while the
 * next packet fades in over the same samples. The two always add up to the original signal, even at an output rate
 * whose blocks are not a whole number of samples. Nothing is queued further ahead, so every change is heard at once.
 */
public final class Mixer implements Sound {
    public static final int RATE = 48_000;
    /** Two milliseconds shared by neighbouring packets. */
    static final int OVERLAP = 96;
    /** Peaks bend towards this level instead of clipping. The host turns down whole blocks above 30,000. */
    static final int CEILING = 29_000;
    private static final int KNEE = 20_000;
    /** The game's own mix is quiet beside OpenGGF's: Doom's default volumes are half way up. */
    private static final int GAIN = 2;

    private static final int CLIPPING_DIST = 1200 << 16, CLOSE_DIST = 200 << 16, ATTENUATOR = 1000, NORMAL_PITCH = 128;

    /** One sample being played. */
    private static final class Voice {
        byte[] data;
        int end;
        /** Position and step in 32.32 fixed point. */
        long at, step;
        float gain, wanted, smooth, response;
    }

    /** channel_t. A stopped sound moves to {@code tail}, which fades it out over one packet. */
    private static final class Channel {
        Voice voice = new Voice(), tail = new Voice();
        SfxInfo sound;
        Object origin;
    }

    private final Doom doom;
    private final PcmOut out;
    private final Channel[] channels = new Channel[8];
    private final MusicPlayer music;
    /** The current song, or -1. */
    private int playing = -1;
    private boolean musicPaused;
    /** Vary the pitch of sounds as early releases did. Off, as in 1.9, whose sound library ignored the request. */
    boolean varyPitch;

    private final int[] melody = new int[RATE / 50 + OVERLAP];
    private final float[] effects = new float[melody.length];
    private final int[] ahead = new int[OVERLAP];
    private short[] packet = new short[0];
    private double centreIn, centreOut;

    public Mixer(Doom doom, PcmOut out) {
        this.doom = doom;
        this.out = out;
        for (int i = 0; i < channels.length; i++) channels[i] = new Channel();
        int bank = doom.wad.check("GENMIDI");
        music = new MusicPlayer(bank < 0 ? new byte[0] : doom.wad.lump(bank), RATE);
    }

    // S_StartSound and friends

    @Override public void start(Mobj origin, int sfx) { startSound(origin, sfx); }

    @Override public void start(Sector origin, int sfx) { startSound(origin, sfx); }

    private void startSound(Object origin, int id) {
        if (id < 1 || id >= Sfx.NUMSFX) throw new IllegalArgumentException("Bad sfx #: " + id);
        SfxInfo sound = doom.info.sounds[id];
        int full = doom.options.sfxVolume * 8, volume = full, pitch = NORMAL_PITCH;
        if (sound.link >= 0) {
            pitch = sound.pitch;
            volume = Math.min(full, volume + sound.volume);
            if (volume < 1) return;
        }
        Mobj listener = doom.game.console().mo;
        if (origin != null && origin != listener && listener != null) {
            volume = volumeAt(listener, origin, volume);
            if (volume <= 0) return;
        }
        if (id >= Sfx.sfx_sawup && id <= Sfx.sfx_sawhit) pitch += 8 - (doom.rng.misc() & 15);
        else if (id != Sfx.sfx_itemup && id != Sfx.sfx_tink) pitch += 16 - (doom.rng.misc() & 31);
        stop(origin);
        Channel c = channelFor(origin, sound);
        if (c == null) return;
        c.sound = sound;
        c.origin = origin;
        load(c.voice, sound, volume, Math.clamp(pitch, 0, 255));
    }

    @Override public void stop(Object origin) {
        for (Channel c : channels) {
            if (c.sound != null && c.origin == origin) {
                stop(c);
                return;
            }
        }
    }

    private static void stop(Channel c) {
        Voice voice = c.voice;
        c.voice = c.tail;
        c.tail = voice;
        voice.wanted = 0;
        c.voice.data = null;
        c.sound = null;
        c.origin = null;
    }

    /** S_GetChannel: a free channel, else the first one playing something no more important. */
    private Channel channelFor(Object origin, SfxInfo sound) {
        for (Channel c : channels) {
            if (c.sound == null) return c;
            if (origin != null && c.origin == origin) {
                stop(c);
                return c;
            }
        }
        for (Channel c : channels) {
            // A larger number is a lower priority.
            if (c.sound.priority >= sound.priority) {
                stop(c);
                return c;
            }
        }
        return null;
    }

    /**
     * S_AdjustSoundParams without its stereo separation, which a mono output cannot use. On map 8 the boss is heard
     * from anywhere.
     */
    private int volumeAt(Mobj listener, Object origin, int volume) {
        int x = origin instanceof Mobj m ? m.x : ((Sector) origin).soundX;
        int y = origin instanceof Mobj m ? m.y : ((Sector) origin).soundY;
        int distance = Tables.approxDistance(listener.x - x, listener.y - y);
        boolean bossMap = doom.game.map == 8;
        if (!bossMap && distance > CLIPPING_DIST) return 0;
        int full = doom.options.sfxVolume * 8;
        if (distance < CLOSE_DIST) return full;
        if (bossMap)
            return full == 0 ? 0 : 15 + (full - 15) * (CLIPPING_DIST - Math.min(distance, CLIPPING_DIST) >> 16) / ATTENUATOR;
        return full * (CLIPPING_DIST - distance >> 16) / ATTENUATOR;
    }

    /** Reads a DMX sound: a rate, a length and 8-bit samples, of which the first and last sixteen are skipped. */
    private void load(Voice v, SfxInfo sound, int volume, int pitch) {
        v.data = null;
        String name = sound.link >= 0 ? doom.info.sounds[sound.link].name : sound.name;
        // The shareware WAD lacks the sounds of things it does not have.
        int lump = doom.wad.check("DS" + name);
        if (lump < 0 || doom.wad.size(lump) < 8) return;
        byte[] data = doom.wad.lump(lump);
        int rate = Wad.u16(data, 2), length = Wad.i32(data, 4);
        if (Wad.u16(data, 0) != 3 || rate == 0 || length <= 48 || length > data.length - 8) return;
        v.data = data;
        v.at = 24L << 32;
        v.end = 8 + length - 16;
        v.step = ((long) rate << 32) / RATE;
        if (varyPitch) v.step = v.step * pitch / NORMAL_PITCH;
        v.gain = v.wanted = gain(volume);
        v.smooth = 0;
        // A gentle roll-off at half the sound's own rate takes the edge off the steps between its samples.
        v.response = (float) (1 / (1 + RATE / (Math.PI * rate)));
    }

    private static float gain(int volume) { return Math.min(volume, 127) / 255f; }

    @Override public void update(Mobj listener) {
        for (Channel c : channels) {
            if (c.sound == null) continue;
            if (c.voice.data == null) {
                stop(c);
                continue;
            }
            int full = doom.options.sfxVolume * 8, volume = full;
            if (c.sound.link >= 0) {
                volume = Math.min(full, volume + c.sound.volume);
                if (volume < 1) {
                    stop(c);
                    continue;
                }
            }
            if (c.origin != null && c.origin != listener && listener != null) {
                volume = volumeAt(listener, c.origin, volume);
                if (volume <= 0) {
                    stop(c);
                    continue;
                }
            }
            c.voice.wanted = gain(volume);
        }
    }

    // Music

    @Override public void levelStarted() {
        for (Channel c : channels) if (c.sound != null) stop(c);
        musicPaused = false;
        int map = doom.game.map, episode = doom.game.episode, song;
        if (doom.game.mode == Defs.COMMERCIAL) song = Music.mus_runnin + map - 1;
        else if (episode < 4) song = Music.mus_e1m1 + (episode - 1) * 9 + map - 1;
        else {
            // The fourth episode borrows its songs.
            song = switch (map) {
                case 1 -> Music.mus_e3m4;
                case 2 -> Music.mus_e3m2;
                case 3 -> Music.mus_e3m3;
                case 4 -> Music.mus_e1m5;
                case 5 -> Music.mus_e2m7;
                case 6 -> Music.mus_e2m4;
                case 7 -> Music.mus_e2m6;
                case 8 -> Music.mus_e2m5;
                default -> Music.mus_e1m9;
            };
        }
        music(song, true);
    }

    @Override public void music(int song, boolean loop) {
        if (song <= Music.mus_None || song >= Music.NUMMUSIC) throw new IllegalArgumentException("Bad music number " + song);
        // The title music has a second arrangement for FM cards.
        if (song == Music.mus_intro && doom.wad.check("D_INTROA") >= 0) song = Music.mus_introa;
        if (song == playing) return;
        stopMusic();
        playing = song;
        Info info = doom.info;
        int lump = doom.wad.check("D_" + info.music[song]);
        if (lump < 0) return;
        music.volume(doom.options.musicVolume * 8);
        try {
            music.play(new Song(doom.wad.lump(lump)), loop);
        } catch (Song.BadSong unplayable) {
            // A WAD with a song nobody can read is still worth playing.
            music.stop();
        }
    }

    @Override public void stopMusic() {
        if (musicPaused) resume();
        music.stop();
        playing = -1;
    }

    @Override public void pause() {
        if (playing < 0 || musicPaused) return;
        musicPaused = true;
        music.pause();
    }

    @Override public void resume() {
        if (playing < 0 || !musicPaused) return;
        musicPaused = false;
        music.resume();
    }

    // Output

    /**
     * Mixes and sends the next {@code samples} (one audio block) at {@link #RATE}. The host calls this once in every
     * update, whether or not a tic ran.
     */
    public void frame(int samples) {
        int count = samples + OVERLAP;
        if (packet.length != count) packet = new short[count];
        int musicVolume = doom.options.musicVolume * 8;
        music.volume(musicVolume);
        Arrays.fill(melody, 0, samples, 0);
        Arrays.fill(effects, 0, samples, 0);
        music.render(melody, 0, samples);
        for (Channel c : channels) {
            mix(c.voice, samples);
            mix(c.tail, samples);
            if (c.tail.gain == 0) c.tail.data = null;
        }
        boolean audible = false;
        for (int i = 0; i < OVERLAP; i++) {
            audible |= ahead[i] != 0;
            packet[i] = (short) Math.round(ahead[i] * fadeIn(i));
        }
        for (int i = 0; i < samples; i++) {
            // Half-wave voices sit off centre; the card's output stage removed that, and so does this.
            double in = musicVolume == 0 ? 0 : melody[i];
            centreOut = in - centreIn + 0.9985 * centreOut;
            centreIn = in;
            int value = limit((float) (centreOut + effects[i]) * GAIN);
            audible |= value != 0;
            int at = i + OVERLAP;
            if (i >= samples - OVERLAP) {
                int from = i - (samples - OVERLAP);
                ahead[from] = value;
                packet[at] = (short) Math.round(value * (1 - fadeIn(from)));
            } else packet[at] = (short) value;
        }
        if (audible) out.play(RATE, packet);
    }

    /** A packet's first and last samples are silent, so nothing is cut off where its end falls between output samples. */
    private static float fadeIn(int sample) { return sample / (OVERLAP - 1f); }

    private void mix(Voice v, int samples) {
        if (v.data == null) return;
        float change = (v.wanted - v.gain) / samples;
        for (int i = 0; i < samples; i++) {
            int at = (int) (v.at >>> 32);
            if (at >= v.end) {
                v.data = null;
                break;
            }
            int a = v.data[at] & 255, b = at + 1 < v.end ? v.data[at + 1] & 255 : 128;
            float between = (v.at & 0xffffffffL) * 0x1p-32f;
            // 8-bit samples fill the 16-bit range.
            float level = (a + (b - a) * between - 128) * 256;
            v.smooth += (level - v.smooth) * v.response;
            v.gain += change;
            effects[i] += v.smooth * v.gain;
            v.at += v.step;
        }
        v.gain = v.wanted;
    }

    private static int limit(float value) {
        float size = Math.abs(value);
        if (size > KNEE) {
            float over = size - KNEE, room = CEILING - KNEE;
            size = KNEE + over * room / (over + room);
        }
        return Math.round(value < 0 ? -size : size);
    }
}
