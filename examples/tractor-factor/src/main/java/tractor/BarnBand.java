package tractor;

import com.openggf.mods.scene.SceneAudio;

/** Original eight-bar barn dance, toolbox percussion and the inspector's thoroughly flat horn.
 * One self-contained beat per cue. The level's own music never changes speed or ownership. */
final class BarnBand {
    private static final int RATE = 24_000, BEAT = 24;
    private final SceneAudio audio;
    private final short[][] music = new short[32][];
    private final short[] cursor, ratchet, level, star, rotor, thud, ricochet, honk;
    private final short[] ignition, circle, quack, cluck, moo, oink;
    private final short[] turbo, chug, clang;
    private int clock;

    BarnBand(SceneAudio audio) {
        this.audio = audio;
        cursor = tone(4, 620, 1230, .14);
        // A turbo whistle over two diesel strokes, then a loose handful of cutlery.
        turbo = tone(18, 145, 1280, .17);
        mix(turbo, tone(14, 84, 330, .17));
        drum(turbo, 0, true, .19);
        drum(turbo, 1, false, .18);
        chug = tone(9, 112, 74, .09);
        drum(chug, 0, true, .10);
        drum(chug, 4, false, .07);
        clang = tone(11, 164, 52, .22);
        drum(clang, 0, false, .24);
        pluck(clang, 0, 10, 91, .17);
        pluck(clang, 2, 9, 97, .15);
        pluck(clang, 4, 7, 86, .12);
        level = new short[RATE / 2];
        for (int i = 0; i < 4; i++) pluck(level, i * 5, 10, 72 + new int[]{0, 4, 7, 12}[i], .25);
        star = tone(9, 1450, 2040, .10);
        ratchet = new short[RATE / 6];
        drum(ratchet, 0, false, .20);
        pluck(ratchet, 1, 7, 96, .20);
        rotor = new short[RATE / 3];
        for (int i = 0; i < 5; i++) drum(rotor, i * 4, false, .033);
        thud = tone(17, 163, 28, .32);
        drum(thud, 0, false, .34);
        ricochet = tone(13, 390, 1540, .16);
        honk = tone(24, 245, 171, .24);
        mix(honk, tone(24, 310, 226, .22));
        ignition = new short[RATE / 2];
        for (int t : new int[]{0, 9, 16, 21}) {
            drum(ignition, t, true, .14);
            drum(ignition, t, false, .04);
        }
        circle = new short[RATE / 3];
        pluck(circle, 0, 12, 79, .19);
        pluck(circle, 4, 12, 83, .17);
        pluck(circle, 8, 12, 88, .15);
        quack = tone(15, 668, 252, .18);
        mix(quack, tone(12, 730, 311, .11));
        cluck = tone(7, 878, 328, .17);
        drum(cluck, 0, false, .07);
        moo = tone(30, 179, 95, .20);
        mix(moo, tone(27, 266, 164, .09));
        oink = tone(11, 263, 477, .19);
        drum(oink, 0, false, .11);
        int[] roots = {43, 43, 48, 43, 50, 48, 43, 50};
        int[] tune = {
                71, 74, 76, 79, 81, 79, 74, 0,     83, 79, 76, 74, 71, 74, 67, 0,
                72, 76, 79, 84, 81, 79, 76, 72,    71, 74, 79, 81, 79, 74, 71, 0,
                74, 78, 81, 86, 84, 81, 78, 74,    84, 81, 79, 76, 72, 76, 79, 0,
                71, 74, 76, 79, 83, 79, 74, 71,    69, 72, 74, 78, 81, 0, 78, 74
        };
        for (int n = 0; n < music.length; n++) {
            var beat = music[n] = new short[RATE * BEAT / 60];
            int root = roots[n / 4], phase = n % 4;
            // Alternating bass, off-beat chords and a loping lead with a short echo.
            pluck(beat, 0, 21, root + new int[]{0, 7, 0, 9}[phase] - 12, .18);
            pluck(beat, 14, 9, root + 4, .058);
            pluck(beat, 14, 9, root + 7, .056);
            pluck(beat, 14, 9, root + 12, .05);
            pluck(beat, 0, 13, tune[2 * n], .15);
            pluck(beat, 6, 11, tune[2 * n], .034);
            if (tune[2 * n + 1] != 0) pluck(beat, 14, 10, tune[2 * n + 1], .13);
            drum(beat, 0, phase % 2 == 0, phase % 2 == 0 ? .2 : .09);
            drum(beat, 14, false, .04);
        }
    }

    void menu(boolean moved) {
        if (clock % BEAT == 0) play(music[clock / BEAT]);
        clock = (clock + 1) % (BEAT * music.length);
        if (moved) play(cursor);
    }

    void ignition() { play(ignition); }
    void circle() { play(circle); }
    void shatter() { play(clang); }

    void nitro(int firing) {
        if (firing == 1) play(turbo);
        else if (firing > 0 && firing % 9 == 0) play(chug);
    }

    void visit(Garage job) {
        switch (job.time()) {
            case 8, Garage.LEAVE -> play(rotor);
            case Garage.ARRIVE + 4, Garage.ARRIVE + 10 -> play(ratchet);
            case Garage.FIT -> play(level);
            case Garage.THUMBS + 5 -> play(star);
            // The machinery gets a word in, too.
            case Garage.THUMBS + 13 -> {
                if (job.slot() == 2 && job.cover()) play(quack);
                if (job.slot() == 4 && job.cover()) play(cluck);
                if (job.slot() == 5) play(job.cover() ? oink : moo);
            }
            case Garage.THUMBS + 22 -> {
                if (job.slot() == 4 && job.cover()) play(cluck);
                if (job.slot() == 5 && job.cover()) play(oink);
            }
        }
    }

    void inspection(int t) {
        switch (t) {
            case -16 -> play(ratchet);
            case 0 -> play(thud);
            case 5 -> play(ricochet);
            case 24, 49 -> play(honk);
        }
    }

    private void play(short[] samples) { audio.playGeneratedSfx(RATE, samples); }

    private static void pluck(short[] pcm, int offset, int duration, int note, double gain) {
        double frequency = 440 * Math.pow(2, (note - 69) / 12.0);
        int at = offset * RATE / 60, frames = duration * RATE / 60;
        for (int i = 0; i < frames && at + i < pcm.length; i++) {
            double a = i * frequency * (2 * Math.PI / RATE);
            double left = 1 - i / (double) frames;
            double body = Math.sin(a + left * left * 1.6 * Math.sin(a * 2.0));
            add(pcm, at + i, gain * body * left * Math.min(1, i * .04));
        }
    }

    private static short[] tone(int ticks, int from, int to, double gain) {
        var out = new short[ticks * RATE / 60];
        double a = 0;
        for (int i = 0; i < out.length; i++) {
            double t = i / (double) out.length;
            a += (from + (to - from) * t) * (2 * Math.PI / RATE);
            double wave = Math.sin(a + 1.8 * Math.sin(a * 2));
            add(out, i, wave * gain * Math.min(1, i / 40.0) * (1 - t));
        }
        return out;
    }

    private static void drum(short[] pcm, int offset, boolean kick, double gain) {
        int at = offset * RATE / 60;
        int length = kick ? 3100 : 1900;
        int seed = 67;
        for (int i = 0; i < length && at + i < pcm.length; i++) {
            seed = seed * 1664525 + 1013904223;
            double t = i / (double) length;
            double noise = (seed >> 16) / 32768.0;
            add(pcm, at + i, (kick ? Math.sin(104 * t - 48 * t * t) : noise)
                    * gain * (1 - t) * (1 - t));
        }
    }

    private static void mix(short[] out, short[] other) {
        int frames = Math.min(out.length, other.length);
        for (int i = 0; i < frames; i++) add(out, i, other[i] / 32768.0);
    }

    private static void add(short[] out, int i, double value) {
        out[i] = (short) Math.clamp(out[i] + (int) (value * 32767), Short.MIN_VALUE, Short.MAX_VALUE);
    }
}
