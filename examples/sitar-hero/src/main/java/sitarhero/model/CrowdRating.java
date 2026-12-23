package sitarhero.model;

import java.util.ArrayList;
import java.util.List;

/**
 * The live crowd's star rating of the recent stretch of a song.
 *
 * <p>Checkpoints fall every {@link #BARS} bars on the highway's bar lines (four of the chart's
 * beats each), and only song position drives them, never draw frames. A checkpoint judges the
 * note heads whose onsets fall since the last judged checkpoint, once every one of them is
 * resolved. So a coarse or late update gives the same ratings, only later. A stretch with fewer
 * than {@link #MIN_HEADS} heads carries into the next one. The accuracy bands are
 * {@link PerformanceResult#accuracyStars}; below {@link #SILENT_BELOW_PERCENT} the crowd is
 * silent and shows no stars (rank 0). No checkpoint falls in the closing bars, so a cheer never
 * runs into the results.
 */
public final class CrowdRating {
    public static final int BEATS_PER_BAR = 4, BARS = 8, MIN_HEADS = 8, SILENT_BELOW_PERCENT = 25;
    /** Closing bars with no checkpoint, and the least time left after the last one. */
    static final int CLOSING_BARS = 4, CLOSING_SECONDS = 4;

    /** How the local players' heads make one crowd. */
    public enum Pool {
        /** One player. */
        SOLO,
        /** Local co-op: both players' heads count together. */
        COOP,
        /** Local versus: the better player's stretch. */
        VERSUS
    }

    /** One judged checkpoint; {@code rank} 0 is a silent crowd, 1 to 5 are stars. */
    public record Rating(int checkpoint, long sample, int rank, int hits, int heads) { }

    private final Chart chart;
    private final long interval, last;
    private int checkpoint = 1, cursor, rank = -1;

    public CrowdRating(Chart chart, int sampleRate) {
        this.chart = java.util.Objects.requireNonNull(chart);
        if (sampleRate <= 0) throw new IllegalArgumentException("sampleRate");
        long bar = chart.samplesPerBeat() * BEATS_PER_BAR;
        interval = bar * BARS;
        last = chart.length() - Math.max(bar * CLOSING_BARS, (long) sampleRate * CLOSING_SECONDS);
    }

    /** The rank of a stretch: 0 below {@link #SILENT_BELOW_PERCENT}, else the shared star bands. */
    public static int rank(long hits, long heads) {
        if (heads <= 0) throw new IllegalArgumentException("heads");
        return hits * 100 < heads * SILENT_BELOW_PERCENT ? 0 : PerformanceResult.accuracyStars(hits, heads);
    }

    /**
     * Judges every checkpoint due at {@code songPosition} whose heads the given local players have
     * resolved. Players that have failed drop out; with none left, nothing more is judged.
     */
    public List<Rating> observe(long songPosition, Pool pool, RhythmSession... players) {
        List<Rating> judged = List.of();
        List<RhythmSession> live = new ArrayList<>();
        for (RhythmSession player : players) if (player != null && !player.failed()) live.add(player);
        if (live.isEmpty()) return judged;
        while (true) {
            long at = checkpoint * interval;
            if (at > songPosition || at > last) return judged;
            int end = firstAtOrAfter(at);
            for (RhythmSession player : live) if (player.nextNote() < end) return judged;
            int heads = end - cursor;
            if (heads >= MIN_HEADS) {
                long hits = 0, best = 0;
                for (RhythmSession player : live) {
                    int own = 0;
                    for (int index = cursor; index < end; index++) if (player.status(index) == 1) own++;
                    hits += own; best = Math.max(best, own);
                }
                Rating rating = pool == Pool.VERSUS
                        ? new Rating(checkpoint, at, rank(best, heads), (int) best, heads)
                        : new Rating(checkpoint, at, rank(hits, (long) heads * live.size()), (int) hits, heads * live.size());
                if (judged.isEmpty()) judged = new ArrayList<>();
                judged.add(rating);
                rank = rating.rank();
                cursor = end;
            }
            checkpoint++;
        }
    }

    /** The last judged rank, or -1 before the first rating. */
    public int rank() { return rank; }

    /** Song samples between checkpoints. */
    public long interval() { return interval; }

    /** The latest sample a checkpoint may fall on. */
    public long lastCheckpoint() { return last; }

    private int firstAtOrAfter(long sample) {
        var notes = chart.notes();
        int low = cursor, high = notes.size();
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (notes.get(middle).onset() < sample) low = middle + 1;
            else high = middle;
        }
        return low;
    }
}
