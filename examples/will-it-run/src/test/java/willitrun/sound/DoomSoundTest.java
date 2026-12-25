// Copyright (C) 2026 OpenGGF contributors. GPL-2.0-or-later, see LICENSE.
package willitrun.sound;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import willitrun.Doom;
import willitrun.api.AudioOut;
import willitrun.info.Music;
import willitrun.info.Sfx;
import willitrun.world.Mobj;
import willitrun.world.Sector;

/** Which sounds and songs reach the audio engine, how loud, and on which side. */
class DoomSoundTest implements AudioOut {
    private static final class Heard implements Voice {
        final int rate;
        final short[] samples;
        float volume, pan;
        boolean playing = true, stopped;

        Heard(int rate, short[] samples, float volume, float pan) {
            this.rate = rate;
            this.samples = samples;
            set(volume, pan);
        }

        @Override public boolean playing() { return playing; }
        @Override public void set(float volume, float pan) {
            assertTrue(volume >= 0 && volume <= 1 && pan >= -1 && pan <= 1, volume + " " + pan);
            this.volume = volume;
            this.pan = pan;
        }
        @Override public void stop() { stopped = true; }
    }

    private final List<Heard> voices = new ArrayList<>();
    private Map<String, byte[]> song;
    private int songVolume = 100;

    @Override public Voice play(int sampleRate, short[] mono, float volume, float pan) {
        voices.add(new Heard(sampleRate, mono, volume, pan));
        return voices.getLast();
    }
    @Override public void song(Map<String, byte[]> smpsPackage) { song = smpsPackage; }
    @Override public void stopSong() { song = null; }
    @Override public void songVolume(int percent) { songVolume = percent; }

    @Test
    void aSoundKeepsItsRateAndLosesItsPadding() throws IOException {
        new DoomSound(doom(), this).start((Mobj) null, Sfx.sfx_pistol);
        Heard shot = voices.getFirst();
        assertEquals(11025, shot.rate);
        assertEquals(11025 - 32, shot.samples.length);
        assertEquals((int) (100 * Math.sin(24 * 0.25)) * 256, shot.samples[0], 256);
        assertEquals(0.5, shot.volume, 0.01, "the slider starts half way up");
        assertEquals(0, shot.pan, 0.02);
    }

    @Test
    void soundsFollowTheirSource() throws IOException {
        Doom doom = doom();
        DoomSound sound = new DoomSound(doom, this);
        // The player stands at the origin and looks east.
        Mobj player = doom.game.console().mo = new Mobj(null), imp = new Mobj(null);
        imp.y = 400 << 16;
        sound.start(imp, Sfx.sfx_pistol);
        Heard heard = voices.getFirst();
        assertTrue(heard.pan < -0.8 && heard.pan > -0.9, "north is on the left: " + heard.pan);
        float near = heard.volume;
        imp.y = -900 << 16;
        sound.update(player);
        assertTrue(heard.pan > 0.8 && heard.volume < near / 2, "far to the right: " + heard.pan + " " + heard.volume);
        imp.y = 0;
        imp.x = 300 << 16;
        sound.update(player);
        assertEquals(0, heard.pan, 0.02, "straight ahead");
        imp.x = 1300 << 16;
        sound.update(player);
        assertTrue(heard.stopped, "out of earshot");
    }

    @Test
    void eightChannelsAndOneForEachSource() throws IOException {
        DoomSound sound = new DoomSound(doom(), this);
        Sector door = new Sector();
        sound.start(door, Sfx.sfx_pistol);
        sound.start(door, Sfx.sfx_pistol);
        assertTrue(voices.get(0).stopped && !voices.get(1).stopped, "a source is heard once");
        for (int i = 0; i < 8; i++) sound.start(new Sector(), Sfx.sfx_pistol);
        assertEquals(8, voices.stream().filter(v -> !v.stopped).count());
        voices.getLast().playing = false;
        sound.update(null);
        sound.start(new Sector(), Sfx.sfx_pistol);
        assertEquals(2, voices.stream().filter(v -> v.stopped && v.playing).count(), "a finished sound makes room");
        sound.quiet();
        assertTrue(voices.stream().allMatch(v -> v.stopped));
    }

    @Test
    void songsFollowTheSliderAndThePauseKey() throws IOException {
        Doom doom = doom();
        DoomSound sound = new DoomSound(doom, this);
        sound.music(Music.mus_e1m1, true);
        assertNotNull(song);
        assertTrue(songVolume > 70 && songVolume < 85, "half way up: " + songVolume);
        doom.options.musicVolume = 15;
        sound.update(null);
        assertEquals(100, songVolume);
        sound.pause();
        assertEquals(0, songVolume);
        sound.resume();
        assertEquals(100, songVolume);
        doom.options.musicVolume = 0;
        sound.update(null);
        assertEquals(0, songVolume);
        sound.stopMusic();
        assertNull(song);
    }

    @Test
    void anUnreadableSongIsSilent() throws IOException {
        DoomSound sound = new DoomSound(doom(), this);
        sound.music(Music.mus_e1m1, true);
        sound.music(Music.mus_e1m2, true);
        assertNull(song);
    }

    // ---- A WAD with one made-up instrument, a two-note song and a hum

    static Doom doom() throws IOException {
        byte[] hum = new byte[8 + 11025];
        ByteBuffer.wrap(hum).order(ByteOrder.LITTLE_ENDIAN).putShort((short) 3).putShort((short) 11025).putInt(11025);
        for (int i = 8; i < hum.length; i++) hum[i] = (byte) (128 + 100 * Math.sin(i * 0.25));
        return new Doom(wad("GENMIDI", instruments(), "D_E1M1", song(), "D_E1M2", new byte[] {'M', 'U', 'S', 0x1a, 9}, "DSPISTOL", hum),
                resource("tables.bin"), resource("info.bin"), null);
    }

    static byte[] instruments() {
        ByteBuffer bank = ByteBuffer.allocate(8 + 175 * 36).order(ByteOrder.LITTLE_ENDIAN);
        bank.put("#OPL_II#".getBytes(StandardCharsets.US_ASCII));
        for (int i = 0; i < 175; i++) {
            bank.position(8 + i * 36);
            bank.putShort((short) 0).put((byte) 128).put((byte) 60);
            // Modulator, feedback, carrier: sustained sines, both at once.
            bank.put(new byte[] {0x21, (byte) 0xf4, 0x28, 0, 0, 0x18, 0, 0x21, (byte) 0xf4, 0x28, 0, 0, 0, 0});
        }
        return bank.array();
    }

    static byte[] song() {
        byte[] score = {0x40, 0, 0, (byte) 0x90, (byte) (128 + 60), 127, 70, (byte) 0x90, 64, 70, (byte) 0x80, 60, 35, 0x60};
        ByteBuffer mus = ByteBuffer.allocate(16 + score.length).order(ByteOrder.LITTLE_ENDIAN);
        mus.put(new byte[] {'M', 'U', 'S', 0x1a}).putShort((short) score.length).putShort((short) 16).putShort((short) 1).putInt(0)
                .putShort((short) 0).put(score);
        return mus.array();
    }

    private static byte[] wad(Object... lumps) {
        int size = 12;
        for (int i = 1; i < lumps.length; i += 2) size += ((byte[]) lumps[i]).length + 16;
        ByteBuffer wad = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
        wad.put("IWAD".getBytes(StandardCharsets.US_ASCII)).putInt(lumps.length / 2).putInt(size - 8 * lumps.length);
        int at = 12, entry = size - 8 * lumps.length;
        for (int i = 0; i < lumps.length; i += 2, entry += 16) {
            byte[] data = (byte[]) lumps[i + 1];
            wad.put(at, data).putInt(entry, at).putInt(entry + 4, data.length);
            wad.put(entry + 8, ((String) lumps[i]).getBytes(StandardCharsets.US_ASCII));
            at += data.length;
        }
        return wad.array();
    }

    private static byte[] resource(String name) throws IOException {
        try (InputStream in = Doom.class.getResourceAsStream("/willitrun/" + name)) {
            return in.readAllBytes();
        }
    }
}
