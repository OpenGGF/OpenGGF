// Copyright (C) 2026 OpenGGF contributors. GPL-2.0-or-later, see LICENSE.
package willitrun.sound;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import willitrun.Doom;
import willitrun.info.Music;
import willitrun.info.Sfx;
import willitrun.world.Mobj;
import willitrun.world.Sector;

/** Plays the packets as OpenGGF does, each starting one block after the last, and looks at what comes out. */
class MixerTest {
    private static final int NTSC = Mixer.RATE / 60, PAL = Mixer.RATE / 50;

    private final List<short[]> packets = new ArrayList<>();
    private int[] heard = new int[Mixer.RATE * 3];
    private int now;

    private Mixer mixer(Doom doom) {
        return new Mixer(doom, (rate, mono) -> {
            assertEquals(Mixer.RATE, rate);
            packets.add(mono.clone());
            for (int i = 0; i < mono.length; i++) heard[now + i] += mono[i];
            return true;
        });
    }

    private int[] play(Mixer mixer, int updates, int block) {
        heard = new int[updates * block + Mixer.OVERLAP];
        now = 0;
        for (int i = 0; i < updates; i++, now += block) mixer.frame(block);
        return heard;
    }

    @Test
    void joinsLeaveNoTrace() throws IOException {
        // The same second of music and a sound, cut into sixty packets and into fifty.
        int[][] streams = new int[2][];
        for (int i = 0; i < 2; i++) {
            Doom doom = doom();
            Mixer mixer = mixer(doom);
            mixer.music(Music.mus_e1m1, true);
            mixer.start((Mobj) null, Sfx.sfx_pistol);
            streams[i] = play(mixer, i == 0 ? 60 : 50, i == 0 ? NTSC : PAL);
        }
        double energy = 0;
        for (int i = Mixer.OVERLAP; i < Mixer.RATE; i++) {
            energy += (double) streams[0][i] * streams[0][i];
            // Each packet is rounded by itself, so a sample that two of them share can be out by one.
            assertEquals(streams[0][i], streams[1][i], 1, "sample " + i);
        }
        assertTrue(Math.sqrt(energy / Mixer.RATE) > 100, "there was something to hear");
    }

    @Test
    void packetsFitTheHost() throws IOException {
        Mixer mixer = mixer(doom());
        play(mixer, 5, PAL);
        assertEquals(0, packets.size(), "silence takes no voice");
        mixer.start((Mobj) null, Sfx.sfx_pistol);
        play(mixer, 5, PAL);
        assertEquals(5, packets.size());
        for (short[] packet : packets) {
            // Two voices of the host's 32 at once, and far under its half second.
            assertTrue(packet.length < 2 * PAL);
            for (short sample : packet) assertTrue(Math.abs(sample) <= Mixer.CEILING);
        }
    }

    @Test
    void loudMixesBendInsteadOfClipping() throws IOException {
        Doom doom = doom();
        doom.options.sfxVolume = doom.options.musicVolume = 15;
        Mixer mixer = mixer(doom);
        for (int i = 0; i < 8; i++) mixer.start(new Sector(), Sfx.sfx_pistol);
        int loudest = 0;
        for (int sample : play(mixer, 10, NTSC)) loudest = Math.max(loudest, Math.abs(sample));
        assertTrue(loudest > 25_000 && loudest <= Mixer.CEILING, "loudest " + loudest);
    }

    @Test
    void aStoppedSoundFadesWithinOneBlock() throws IOException {
        Mixer mixer = mixer(doom());
        Sector door = new Sector();
        mixer.start(door, Sfx.sfx_pistol);
        play(mixer, 3, NTSC);
        mixer.stop(door);
        int[] after = play(mixer, 3, NTSC);
        int early = peak(after, 100, 300), late = peak(after, 700, 890);
        assertTrue(early > 2000 && late < early / 2, early + " then " + late);
        assertEquals(0, peak(after, NTSC + Mixer.OVERLAP, after.length));
    }

    @Test
    void volumeAndPauseTakeEffectAtOnce() throws IOException {
        Doom doom = doom();
        Mixer mixer = mixer(doom);
        mixer.music(Music.mus_e1m1, true);
        assertTrue(peak(play(mixer, 10, NTSC), 0, 10 * NTSC) > 100);
        doom.options.musicVolume = 0;
        assertEquals(0, peak(play(mixer, 4, NTSC), NTSC, 4 * NTSC));
        doom.options.musicVolume = 8;
        assertTrue(peak(play(mixer, 10, NTSC), 0, 10 * NTSC) > 100, "the song went on meanwhile");
        mixer.pause();
        int[] paused = play(mixer, 60, NTSC);
        assertTrue(peak(paused, 40 * NTSC, 60 * NTSC) < 20, "notes die away");
        mixer.resume();
        assertTrue(peak(play(mixer, 30, NTSC), 0, 30 * NTSC) > 100);
    }

    @Test
    void anUnreadableSongIsSilent() throws IOException {
        Mixer mixer = mixer(doom());
        mixer.music(Music.mus_e1m2, true);
        assertArrayEquals(new int[2 * NTSC + Mixer.OVERLAP], play(mixer, 2, NTSC));
    }

    private static int peak(int[] stream, int from, int to) {
        int peak = 0;
        for (int i = from; i < to; i++) peak = Math.max(peak, Math.abs(stream[i]));
        return peak;
    }

    // ---- A WAD with one made-up instrument, a two-note song and a hum

    static Doom doom() throws IOException {
        byte[] hum = new byte[8 + 11025];
        ByteBuffer.wrap(hum).order(ByteOrder.LITTLE_ENDIAN).putShort((short) 3).putShort((short) 11025).putInt(11025);
        for (int i = 8; i < hum.length; i++) hum[i] = (byte) (128 + 100 * Math.sin(i * 0.25));
        return new Doom(wad("GENMIDI", instruments(), "D_E1M1", song(), "D_E1M2", new byte[] {'M', 'U', 'S', 0x1a, 9}, "DSPISTOL", hum),
                resource("tables.bin"), resource("info.bin"), null);
    }

    private static byte[] instruments() {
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
