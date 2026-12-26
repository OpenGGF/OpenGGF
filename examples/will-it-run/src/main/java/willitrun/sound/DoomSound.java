// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.sound;

import willitrun.Doom;
import willitrun.api.AudioOut;
import willitrun.api.Sound;
import willitrun.core.Fixed;
import willitrun.core.Tables;
import willitrun.core.Wad;
import willitrun.info.Music;
import willitrun.info.Sfx;
import willitrun.info.SfxInfo;
import willitrun.world.Defs;
import willitrun.world.Mobj;
import willitrun.world.Sector;

import java.util.HashMap;
import java.util.Map;

/**
 * s_sound.c: eight sound channels and the music. What sounds, and how loud and where, is decided here as in Doom. Playing
 * it is left to OpenGGF's audio engine: each effect is one of its voices, and {@link Arranger} rewrites songs for the
 * sound driver that plays Sonic's.
 */
public final class DoomSound implements Sound {
    private static final int CLIPPING_DIST = 1200 << 16, CLOSE_DIST = 200 << 16, ATTENUATOR = 1000, NORMAL_PITCH = 128;
    private static final int STEREO_SWING = 96 << 16, CENTRE = 128;

    /** One of the WAD's sounds, as the engine wants it. */
    private record Sample(int rate, short[] mono) { }

    /** channel_t */
    private static final class Channel {
        AudioOut.Voice voice;
        SfxInfo sound;
        Object origin;
    }

    private final Doom doom;
    private final AudioOut out;
    private final Channel[] channels = new Channel[8];
    /** By lump number. */
    private final Map<Integer, Sample> samples = new HashMap<>();
    private final byte[] instruments;
    /** The current song, or -1. */
    private int playing = -1;
    private boolean musicPaused;
    private int songVolume = -1;
    /** Where the sound {@link #volumeAt} was last asked about lies: 128 is the middle, less is to the left. */
    private int separation;
    /** Vary the pitch of sounds as early releases did. Off, as in 1.9, whose sound library ignored the request. */
    boolean varyPitch;

    public DoomSound(Doom doom, AudioOut out) {
        this.doom = doom;
        this.out = out;
        for (int i = 0; i < channels.length; i++) channels[i] = new Channel();
        int bank = doom.wad.check("GENMIDI");
        instruments = bank < 0 ? new byte[0] : doom.wad.lump(bank);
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
        separation = CENTRE;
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
        Sample sample = sample(sound);
        int rate = sample == null ? 0 : varyPitch ? sample.rate * Math.clamp(pitch, 0, 255) / NORMAL_PITCH : sample.rate;
        if (rate >= 8000 && rate <= 48_000) c.voice = out.play(rate, sample.mono, gain(volume), pan());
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
        if (c.voice != null) c.voice.stop();
        c.voice = null;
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

    /** S_AdjustSoundParams. On map 8 the boss is heard from anywhere. Also finds the {@link #separation}. */
    private int volumeAt(Mobj listener, Object origin, int volume) {
        int x = origin instanceof Mobj m ? m.x : ((Sector) origin).soundX;
        int y = origin instanceof Mobj m ? m.y : ((Sector) origin).soundY;
        int distance = Tables.approxDistance(listener.x - x, listener.y - y);
        boolean bossMap = doom.game.map == 8;
        if (!bossMap && distance > CLIPPING_DIST) return 0;
        if (x != listener.x || y != listener.y) {
            int angle = doom.tables.pointToAngle(listener.x, listener.y, x, y) - listener.angle;
            separation = CENTRE - (Fixed.mul(STEREO_SWING, doom.tables.sin(angle)) >> 16);
        }
        int full = doom.options.sfxVolume * 8;
        if (distance < CLOSE_DIST) return full;
        if (bossMap)
            return full == 0 ? 0 : 15 + (full - 15) * (CLIPPING_DIST - Math.min(distance, CLIPPING_DIST) >> 16) / ATTENUATOR;
        return full * (CLIPPING_DIST - distance >> 16) / ATTENUATOR;
    }

    /** I_UpdateSoundParams gave the left ear 254 - separation parts of a sound and the right ear the rest. */
    private float gain(int volume) {
        return Math.min(1, Math.min(volume, 127) / 127f * Math.max(separation, 254 - separation) / 127);
    }

    /** The balance that keeps those proportions, where the engine leaves the nearer ear alone. */
    private float pan() {
        int left = 254 - separation, right = separation;
        return left > right ? (float) right / left - 1 : 1 - (float) left / right;
    }

    /** Reads a DMX sound: a rate, a length and 8-bit samples, of which the first and last sixteen are skipped. */
    private Sample sample(SfxInfo sound) {
        String name = sound.link >= 0 ? doom.info.sounds[sound.link].name : sound.name;
        // The shareware WAD lacks the sounds of things it does not have.
        int lump = doom.wad.check("DS" + name);
        if (lump < 0 || doom.wad.size(lump) < 8) return null;
        return samples.computeIfAbsent(lump, unused -> {
            byte[] data = doom.wad.lump(lump);
            int rate = Wad.u16(data, 2), length = Wad.i32(data, 4);
            if (Wad.u16(data, 0) != 3 || length <= 48 || length > data.length - 8) return null;
            short[] mono = new short[Math.min(length - 32, 10 * rate)];
            for (int i = 0; i < mono.length; i++) mono[i] = (short) (((data[24 + i] & 255) - 128) * 256);
            return new Sample(rate, mono);
        });
    }

    @Override public void update(Mobj listener) {
        for (Channel c : channels) {
            if (c.sound == null) continue;
            if (c.voice == null || !c.voice.playing()) {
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
            separation = CENTRE;
            if (c.origin != null && c.origin != listener && listener != null) {
                volume = volumeAt(listener, c.origin, volume);
                if (volume <= 0) {
                    stop(c);
                    continue;
                }
            }
            c.voice.set(gain(volume), pan());
        }
        setSongVolume();
    }

    // Music

    @Override public void quiet() {
        for (Channel c : channels) if (c.sound != null) stop(c);
        musicPaused = false;
    }

    @Override public void levelStarted() {
        quiet();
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
        setSongVolume();
        int lump = doom.wad.check("D_" + doom.info.music[song]);
        if (lump < 0) return;
        try {
            Map<String, byte[]> arranged = Arranger.arrange(new Song(doom.wad.lump(lump)), instruments, loop);
            if (arranged != null) out.song(arranged);
        } catch (Song.BadSong unplayable) {
            // A WAD with a song nobody can read is still worth playing.
        }
    }

    @Override public void stopMusic() {
        musicPaused = false;
        out.stopSong();
        playing = -1;
    }

    /** The song is silenced rather than held, since the driver has no other way to leave the effects alone. */
    @Override public void pause() {
        musicPaused = true;
        setSongVolume();
    }

    @Override public void resume() {
        musicPaused = false;
        setSongVolume();
    }

    /** Doom starts with its sliders half way up. The curve puts that close to the level of OpenGGF's own songs. */
    private void setSongVolume() {
        int below = 15 - doom.options.musicVolume, volume = musicPaused ? 0 : 100 - below * below * 100 / 225;
        if (volume == songVolume) return;
        out.songVolume(songVolume = volume);
    }
}
