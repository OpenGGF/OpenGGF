package com.openggf.mods.scene.host.music;

import com.openggf.audio.AudioManager;
import com.openggf.audio.presentation.ScenePcmSource;
import com.openggf.data.Rom;
import com.openggf.game.GameServices;
import com.openggf.mods.scene.SceneMusicPart;
import com.openggf.mods.scene.SceneMusicPlayer;
import com.openggf.mods.scene.ScenePreparedMusic;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The part echo on the real scene-music player over real ROM music (Casino Night, Sonic 2
 * 0x83, every FM channel as the part): it changes only the part, never the backing or clock,
 * and follows pause, mute, whammy, stop and the finite tail.
 */
@RequiresRom(SonicGame.SONIC_2)
class TestScenePartEchoPlayback {
    private static final int CHUNK = 800;
    private static final List<SceneMusicPart> PART = List.of(new SceneMusicPart(0, 0x3F, 0, false));
    private static ManagedSceneMusic music;
    private static ScenePreparedMusic song;
    private static int rate, delay;

    @BeforeAll static void prepare() throws Exception {
        Rom rom = GameServices.rom().getRom();
        music = new ManagedSceneMusic(AudioManager.createSilent(), game -> game.equals("s2") ? rom : null);
        song = music.prepare("s2", 0x83, 600);
        rate = song.sampleRate();
        delay = rate / 5;
    }

    @AfterAll static void close() { if (music != null) music.close(); }

    /** Renders {@code frames} in chunks, calling {@code before} with each chunk's first frame. */
    private static short[] render(SceneMusicPlayer player, int frames, Consumer<Integer> before) {
        short[] out = new short[frames * 2], chunk = new short[CHUNK * 2];
        for (int at = 0; at < frames; at += CHUNK) {
            before.accept(at);
            int n = Math.min(CHUNK, frames - at);
            ((ScenePcmSource) player).render(chunk, n);
            System.arraycopy(chunk, 0, out, at * 2, n * 2);
        }
        return out;
    }

    private static short[] play(int frames, Consumer<SceneMusicPlayer> setup, java.util.function.BiConsumer<SceneMusicPlayer, Integer> before) {
        SceneMusicPlayer player = music.start(song, PART, 0);
        setup.accept(player);
        short[] out = render(player, frames, at -> before.accept(player, at));
        player.stop();
        return out;
    }

    private static double energy(short[] a, short[] b, int from, int to) {
        double e = 0;
        for (int i = from * 2; i < to * 2; i++) { double d = a[i] - b[i]; e += d * d; }
        return e;
    }

    private static int on() { return 2 * rate / CHUNK * CHUNK; }

    @Test void echoChangesOnlyThePartAfterOneDelayAndLeavesTheClockAlone() {
        int frames = 5 * rate;
        SceneMusicPlayer dryPlayer = music.start(song, PART, 0);
        short[] dry = render(dryPlayer, frames, at -> { });
        long dryClock = dryPlayer.samplePosition();
        dryPlayer.stop();
        SceneMusicPlayer wetPlayer = music.start(song, PART, 0);
        short[] wet = render(wetPlayer, frames, at -> { if (at == on()) wetPlayer.setPartEcho(delay, .5, 1); });
        assertEquals(dryClock, wetPlayer.samplePosition(), "the echo never moves the song clock");
        assertFalse(wetPlayer.finished());
        wetPlayer.stop();
        assertArrayEquals(Arrays.copyOf(dry, (on() + delay) * 2), Arrays.copyOf(wet, (on() + delay) * 2),
                "nothing changes before the first repeat is due");
        assertTrue(energy(dry, wet, on() + delay, frames) > 0, "the part echoes once a delay has passed");

        // With the part muted from the start, only the backing plays: the echo hears nothing.
        short[] backing = play(frames, p -> p.setPartAudible(false), (p, at) -> { });
        short[] backingWithEcho = play(frames, p -> p.setPartAudible(false), (p, at) -> { if (at == on()) p.setPartEcho(delay, .5, 1); });
        assertArrayEquals(backing, backingWithEcho, "the backing is never echoed");
    }

    @Test void aMissStopsFeedingTheEchoButLetsRepeatsDecay() {
        int frames = 6 * rate, mute = on() + rate;
        java.util.function.BiConsumer<SceneMusicPlayer, Integer> script = (p, at) -> {
            if (at == on()) p.setPartEcho(delay, .5, 1);
            if (at >= mute / CHUNK * CHUNK && at < mute / CHUNK * CHUNK + CHUNK) p.setPartAudible(false);
        };
        short[] muted = play(frames, p -> { }, (p, at) -> { if (at >= mute / CHUNK * CHUNK && at < mute / CHUNK * CHUNK + CHUNK) p.setPartAudible(false); });
        short[] mutedWithEcho = play(frames, p -> { }, script);
        int muteAt = mute / CHUNK * CHUNK;
        assertTrue(energy(muted, mutedWithEcho, muteAt + rate / 100, muteAt + delay) > 0,
                "repeats already ringing carry on through the miss");
        assertEquals(0, energy(muted, mutedWithEcho, muteAt + 3 * rate, frames), 4.0 * (frames - muteAt - 3 * rate),
                "with nothing fed, the repeats decay away");
    }

    @Test void whammyStillBendsThePartAndTheEchoRepeatsTheBend() {
        int frames = 4 * rate;
        short[] plain = play(frames, p -> { }, (p, at) -> { if (at == on()) p.setPartEcho(delay, .5, 1); });
        short[] bent = play(frames, p -> p.setWhammy(1), (p, at) -> { if (at == on()) p.setPartEcho(delay, .5, 1); });
        short[] bentDry = play(frames, p -> p.setWhammy(1), (p, at) -> { });
        assertTrue(energy(plain, bent, 0, on()) > 0, "whammy works with the echo armed");
        assertArrayEquals(Arrays.copyOf(bentDry, (on() + delay) * 2), Arrays.copyOf(bent, (on() + delay) * 2));
        // The echo of a bent part differs from the echo of a plain one.
        short[] plainDry = play(frames, p -> { }, (p, at) -> { });
        double bentEcho = 0, difference = 0;
        for (int i = (on() + delay) * 2; i < frames * 2; i++) {
            double b = bent[i] - bentDry[i], s = plain[i] - plainDry[i];
            bentEcho += b * b; difference += (b - s) * (b - s);
        }
        assertTrue(bentEcho > 0 && difference > 0, "the echo hears the audible, bent part");
    }

    @Test void pauseFreezesTheRepeatsAndResumeContinuesThem() {
        int frames = 5 * rate, pauseAt = on() + delay + 2 * CHUNK;
        short[] straight = play(frames, p -> { }, (p, at) -> { if (at == on()) p.setPartEcho(delay, .5, 1); });
        SceneMusicPlayer player = music.start(song, PART, 0);
        short[] chunk = new short[CHUNK * 2], resumed = new short[frames * 2];
        int at = 0;
        while (at < frames) {
            if (at == on()) player.setPartEcho(delay, .5, 1);
            if (at == pauseAt) {
                player.pause();
                long frozen = player.samplePosition();
                for (int i = 0; i < 5; i++) {
                    ((ScenePcmSource) player).render(chunk, CHUNK);
                    for (short value : chunk) assertEquals(0, value, "a paused player is silent, repeats included");
                }
                assertEquals(frozen, player.samplePosition(), "pause freezes the clock");
                player.resume();
                pauseAt = -1;
            }
            int n = Math.min(CHUNK, frames - at);
            ((ScenePcmSource) player).render(chunk, n);
            System.arraycopy(chunk, 0, resumed, at * 2, n * 2);
            at += n;
        }
        player.stop();
        assertArrayEquals(straight, resumed, "after resume the echo continues exactly where it froze");
    }

    @Test void stopDiscardsTheEchoAndARestartIsClean() {
        int frames = 3 * rate;
        SceneMusicPlayer first = music.start(song, PART, 0);
        render(first, frames, at -> { if (at == on()) first.setPartEcho(delay, .7, 1); });
        first.stop();
        first.setPartEcho(delay, .5, 1); // ignored once stopped
        short[] restarted = play(frames, p -> { }, (p, at) -> { });
        SceneMusicPlayer fresh = music.start(song, PART, 0);
        short[] reference = render(fresh, frames, at -> { });
        fresh.stop();
        assertArrayEquals(reference, restarted, "a restarted song carries no repeats from the last one");
    }

    @Test void theFiniteTailFadesRingingRepeatsAndFinishedIsNotDelayed() {
        int frames = (int) song.lengthSamples() + rate;
        SceneMusicPlayer player = music.start(song, PART, 0);
        short[] out = render(player, frames, at -> {
            if (at == (int) (song.lengthSamples() - 2 * rate) / CHUNK * CHUNK) player.setPartEcho(rate * 4 / 5, .75, 1);
        });
        assertTrue(player.finished(), "repeats still in the lines do not hold the song open");
        for (int i = (int) song.lengthSamples() * 2; i < out.length; i++) assertEquals(0, out[i], "silence after the tail");
        player.stop();
    }

    @Test void malformedEchoArgumentsAreRejected() {
        SceneMusicPlayer player = music.start(song, PART, 0);
        assertThrows(IllegalArgumentException.class, () -> player.setPartEcho(0, .5, 1));
        assertThrows(IllegalArgumentException.class, () -> player.setPartEcho(rate + 1, .5, 1));
        assertThrows(IllegalArgumentException.class, () -> player.setPartEcho(delay, .8, 1));
        assertThrows(IllegalArgumentException.class, () -> player.setPartEcho(delay, .5, Double.NaN));
        player.stop();
    }
}
