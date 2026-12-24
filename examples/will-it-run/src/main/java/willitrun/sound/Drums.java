// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.sound;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * A song's drums as samples for the Mega Drive's one sample channel. A new sample cuts off the last, so drums struck
 * together are recorded together, and the ring of earlier ones is recorded underneath while there is room. The
 * recordings are made here, by playing GENMIDI's percussion on the mod's own {@link Synth}.
 */
final class Drums {
    /** The sixth channel's sample player runs at two samples in 297 cycles of the Z80, plus 26 for each further step. */
    private static final double Z80 = 3_579_545;
    private static final int FASTEST = 4, SLOWEST = 28, MOST = 95, LARGEST = 65_535, TOTAL = 512 * 1024 - 8192;
    private static final int LONGEST = 150;
    /** Drums are recorded at twice the sample rate and filtered down, or their overtones would fold back. */
    private static final int OVER = 2, TAPS = 24;

    /** One percussion note of the score. Times are in frames. */
    record Strike(int start, int key, int velocity, int volume, int length) { }

    private static final class Hit {
        /** Which drums sound, as a name shared by every identical hit. */
        String name;
        List<Strike> strikes;
        int start, length;
    }

    /** The sample struck in each frame that has one. */
    final TreeMap<Integer, Integer> hits = new TreeMap<>();
    /** Unsigned 8-bit samples. */
    final List<byte[]> samples = new ArrayList<>();
    /** The driver's rate setting, shared by all of them. */
    int rate = FASTEST;

    private final byte[] bank;
    /** How loud each drum still is in every frame after it is struck, at full volume. */
    private final Map<Integer, float[]> rings = new HashMap<>();

    private final double gain;

    /** @param turn how far the arrangement turns every note down, in 0.75 dB steps */
    Drums(byte[] bank, List<Strike> strikes, int frames, int turn) {
        this.bank = bank;
        // One voice of the synthesiser at full level is one FM channel at full level.
        gain = 127 / 4096.0 * Math.pow(10, -0.75 * turn / 20);
        if (strikes.isEmpty()) return;
        TreeMap<Integer, List<Strike>> together = new TreeMap<>();
        for (Strike s : strikes) together.computeIfAbsent(s.start, unused -> new ArrayList<>()).add(s);
        // First with quiet rings and exact levels, then with less of both until it all fits.
        float[] audible = {0.1f, 0.2f, 0.35f, 9, 9, 9, 9}, beside = {0, 0, 0, 0, 0.2f, 0.4f, 0.99f};
        int[] coarse = {8, 8, 16, 16, 32, 64, 256};
        for (int attempt = 0; ; attempt++) {
            Map<String, Hit> distinct = new LinkedHashMap<>();
            Map<Integer, Hit> all = new TreeMap<>();
            for (var entry : together.entrySet()) {
                Integer next = together.higherKey(entry.getKey());
                Hit hit = hit(together, entry.getKey(), (next == null ? frames : next) - entry.getKey(),
                        audible[attempt], beside[attempt], coarse[attempt]);
                Hit same = distinct.putIfAbsent(hit.name, hit);
                if (same != null) same.length = Math.max(same.length, hit.length);
                all.put(entry.getKey(), same == null ? hit : same);
            }
            int total = 0, longest = 0;
            for (Hit hit : distinct.values()) {
                total += hit.length;
                longest = Math.max(longest, hit.length);
            }
            for (rate = FASTEST; rate < SLOWEST && !fits(total, longest); rate++) { }
            // Rather lose the rings than the top of the cymbals.
            boolean last = attempt == 6;
            if ((distinct.size() > MOST || !fits(total, longest) || attempt < 3 && rate > 12) && !last) continue;
            List<Hit> kept = new ArrayList<>(distinct.values());
            if (kept.size() > MOST) kept = kept.subList(0, MOST);
            for (Hit hit : kept) samples.add(record(hit));
            for (var entry : all.entrySet()) {
                int id = kept.indexOf(entry.getValue());
                if (id >= 0) hits.put(entry.getKey(), id);
            }
            return;
        }
    }

    private boolean fits(int total, int longest) {
        double perFrame = hertz(rate) / Arranger.FRAMES;
        return total * perFrame <= TOTAL && longest * perFrame <= LARGEST;
    }

    static double hertz(int rate) { return Z80 * 2 / (297 + 26 * (rate - 1)); }

    private Hit hit(TreeMap<Integer, List<Strike>> together, int start, int room, float audible, float beside, int coarse) {
        Hit hit = new Hit();
        hit.start = start;
        hit.strikes = new ArrayList<>();
        StringBuilder name = new StringBuilder();
        float loudest = 0;
        for (Strike s : together.get(start)) loudest = Math.max(loudest, loudness(s, 0));
        for (var earlier : together.subMap(Math.max(0, start - LONGEST), true, start, true).descendingMap().entrySet()) {
            int age = start - earlier.getKey();
            for (Strike s : earlier.getValue()) {
                if (loudness(s, age) < loudest * (age > 0 ? audible : beside)) continue;
                hit.strikes.add(s);
                name.append(age).append(' ').append(s.key).append(' ').append(s.velocity * s.volume / (127 * coarse)).append(' ');
                for (int f = 1; f <= Math.min(room, LONGEST); f++)
                    if (loudness(s, age + f - 1) > 0.02f) hit.length = Math.max(hit.length, f);
            }
        }
        hit.length = Math.max(1, hit.length);
        hit.name = name.toString();
        return hit;
    }

    private float loudness(Strike s, int age) {
        float[] ring = rings.computeIfAbsent(s.key, key -> ring(new Strike(0, key, 127, 127, s.length)));
        return age >= ring.length ? 0 : ring[age] * s.velocity * s.volume / (127 * 127f);
    }

    /** The peak of a drum in every frame, where one voice of the synthesiser reaches about 1. */
    private float[] ring(Strike s) {
        int step = 8000 / Arranger.FRAMES;
        MusicPlayer player = new MusicPlayer(bank, 8000);
        player.volume(127);
        player.play(score(List.of(s), 0), false);
        float[] ring = new float[LONGEST];
        int[] pcm = new int[step];
        for (int f = 0; f < LONGEST; f++) {
            java.util.Arrays.fill(pcm, 0);
            player.render(pcm, 0, step);
            for (int v : pcm) ring[f] = Math.max(ring[f], Math.abs(v) / 4096f);
        }
        return ring;
    }

    /** The strikes as a little song of their own that starts with the earliest. */
    private static Song score(List<Strike> strikes, int from) {
        Song song = new Song();
        List<int[]> events = new ArrayList<>();
        for (Strike s : strikes) {
            events.add(new int[] {s.start - from, Song.CONTROL, Song.VOLUME, s.volume});
            events.add(new int[] {s.start - from, Song.ON, s.key, s.velocity});
            events.add(new int[] {s.start - from + s.length, Song.OFF, s.key, 0});
        }
        events.sort(java.util.Comparator.comparingInt(e -> e[0]));
        for (int[] e : events) song.add(e[0] * 1_000_000L / Arranger.FRAMES, e[1], Song.PERCUSSION, e[2], e[3]);
        song.length = Long.MAX_VALUE / 1_000_000;
        return song;
    }

    private byte[] record(Hit hit) {
        int from = hit.start;
        for (Strike s : hit.strikes) from = Math.min(from, s.start);
        double hertz = hertz(rate);
        int over = (int) Math.round(hertz * OVER), before = (int) ((long) (hit.start - from) * over / Arranger.FRAMES);
        int count = Math.min(LARGEST, (int) (hit.length * hertz / Arranger.FRAMES));
        MusicPlayer player = new MusicPlayer(bank, over);
        player.volume(127);
        player.play(score(hit.strikes, from), false);
        int[] pcm = new int[before + (count + TAPS) * OVER];
        player.render(pcm, 0, pcm.length);
        double[] filter = new double[TAPS * OVER + 1];
        double sum = 0;
        for (int i = 0; i < filter.length; i++) {
            double x = (i - TAPS * OVER / 2) * 0.9 / OVER;
            filter[i] = (x == 0 ? 1 : Math.sin(Math.PI * x) / (Math.PI * x)) * (0.5 - 0.5 * Math.cos(2 * Math.PI * i / (filter.length - 1)));
            sum += filter[i];
        }
        byte[] sample = new byte[count];
        int fade = (int) (hertz / 250);
        for (int i = 0; i < count; i++) {
            double value = 0;
            int centre = before + i * OVER;
            for (int j = 0; j < filter.length; j++) {
                int at = centre + j - TAPS * OVER / 2;
                if (at >= 0 && at < pcm.length) value += pcm[at] * filter[j];
            }
            value = value / sum * gain * Math.min(1, (count - i) / (double) fade);
            sample[i] = (byte) (128 + Math.clamp(Math.round(110 * Math.tanh(value / 110)), -127, 127));
        }
        return sample;
    }
}
