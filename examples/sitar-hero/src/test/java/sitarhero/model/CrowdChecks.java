package sitarhero.model;

import com.openggf.mods.scene.SceneAudio;
import com.openggf.mods.scene.SceneCanvas;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import sitarhero.audio.CrowdAudio;
import sitarhero.controls.ControlSettings;
import sitarhero.ui.CrowdView;

/** Live crowd checks: bands, carry-over, checkpoint timing, pooling, cheers, the setting and the HUD lane. */
public final class CrowdChecks {
    private static final int RATE = 500, BEAT = 100, INTERVAL = BEAT * 4 * 8;

    public static void main(String[] args) {
        bandsAreTheResultBands(); sparseStretchCarries(); checkpointsFollowTheSongNotTheUpdateRate();
        waitsForTheStretchToResolveAndSkipsTheClosingBars(); coopPoolsAndVersusTakesTheBetter();
        failedPlayerDropsOut(); cheersAreSpacedAndTheCrowdCanBeSilentOrOff(); starPowerCheersForTheCurrentRank();
        everyRankHasADeclaredClip(); oldSettingsKeepTheCrowdOn(); starsStayInTheirLane();
        System.out.println("11 crowd checks passed");
    }

    /** Below 25% is silent; from there the result screen's own bands, boundaries included. */
    public static void bandsAreTheResultBands() {
        eq(0, CrowdRating.rank(24, 100)); eq(1, CrowdRating.rank(25, 100)); eq(1, CrowdRating.rank(49, 100));
        eq(2, CrowdRating.rank(50, 100)); eq(3, CrowdRating.rank(70, 100)); eq(4, CrowdRating.rank(85, 100));
        eq(5, CrowdRating.rank(95, 100)); eq(5, CrowdRating.rank(8, 8));
        for (int hits = 0; hits <= 40; hits++) {
            var result = new PerformanceResult("song", "SITAR", "EASY", 0, hits, 40, Math.min(hits, 1), false, false);
            eq(result.stars(), PerformanceResult.accuracyStars(hits, 40));
            if (hits * 4 >= 40) eq(result.stars(), CrowdRating.rank(hits, 40));
        }
    }

    /** A stretch with fewer than eight heads is not judged; its heads count in the next one. */
    public static void sparseStretchCarries() {
        var notes = new ArrayList<ChartNote>();
        for (int i = 0; i < 5; i++) notes.add(note(200 + i * 400));
        for (int i = 0; i < 10; i++) notes.add(note(INTERVAL + 100 + i * 200));
        var chart = new Chart(notes, INTERVAL * 6, BEAT);
        var session = new RhythmSession(chart, false, RATE, true);
        var crowd = new CrowdRating(chart, RATE);
        play(session, chart, INTERVAL + 50, i -> true);
        eq(0, crowd.observe(INTERVAL + 50, CrowdRating.Pool.SOLO, session).size());
        play(session, chart, INTERVAL * 2 + 150, i -> i < 5);
        var ratings = crowd.observe(INTERVAL * 2 + 150, CrowdRating.Pool.SOLO, session);
        eq(1, ratings.size());
        eq(15, ratings.getFirst().heads()); eq(5, ratings.getFirst().hits()); eq(1, ratings.getFirst().rank());
        eq(2, ratings.getFirst().checkpoint());
    }

    /** The same play gives the same ratings at 60 updates a second, at a slow rate, or in one late update. */
    public static void checkpointsFollowTheSongNotTheUpdateRate() {
        List<String> reference = null;
        for (int step : new int[] {RATE / 60, RATE / 7, 1_337, INTERVAL * 5}) {
            var chart = denseChart();
            var session = new RhythmSession(chart, false, RATE, true);
            var crowd = new CrowdRating(chart, RATE);
            var ratings = new ArrayList<String>();
            for (long now = 0; now <= chart.length() + RATE; now += step) {
                play(session, chart, now, i -> i % 3 != 0 || i > 60);
                for (var r : crowd.observe(now, CrowdRating.Pool.SOLO, session))
                    ratings.add(r.checkpoint() + ":" + r.sample() + ":" + r.rank() + ":" + r.hits() + "/" + r.heads());
            }
            if (reference == null) reference = ratings;
            else eq(reference, ratings);
        }
        check(reference.size() >= 3, "several ratings: " + reference);
        eq("1:" + INTERVAL + ":2:" + 21 + "/" + 32, reference.getFirst());
    }

    /** A checkpoint waits for its last heads' late window; nothing is judged in the closing bars. */
    public static void waitsForTheStretchToResolveAndSkipsTheClosingBars() {
        var chart = denseChart();
        var session = new RhythmSession(chart, false, RATE, true);
        var crowd = new CrowdRating(chart, RATE);
        // Nothing struck: the last heads before the checkpoint are still inside their window.
        session.advance(INTERVAL);
        eq(0, crowd.observe(INTERVAL, CrowdRating.Pool.SOLO, session).size());
        session.advance(INTERVAL + RATE / 10 + 1);
        var first = crowd.observe(INTERVAL + RATE / 10 + 1, CrowdRating.Pool.SOLO, session);
        eq(1, first.size()); eq(0, first.getFirst().rank());
        session.advance(chart.length() + RATE);
        var rest = crowd.observe(chart.length() + RATE, CrowdRating.Pool.SOLO, session);
        for (var r : rest) check(r.sample() <= crowd.lastCheckpoint(), "no checkpoint in the closing bars");
        check(crowd.lastCheckpoint() <= chart.length() - BEAT * 16, "four closing bars at least");
    }

    /** Co-op counts both players' heads together; versus judges the better player's stretch. */
    public static void coopPoolsAndVersusTakesTheBetter() {
        var chart = denseChart();
        RhythmSession good = new RhythmSession(chart, false, RATE, true), poor = new RhythmSession(chart, false, RATE, true);
        play(good, chart, INTERVAL + RATE, i -> true);
        play(poor, chart, INTERVAL + RATE, i -> i % 2 == 0);
        var coop = new CrowdRating(chart, RATE).observe(INTERVAL + RATE, CrowdRating.Pool.COOP, good, poor).getFirst();
        eq(64, coop.heads()); eq(48, coop.hits()); eq(3, coop.rank());
        var versus = new CrowdRating(chart, RATE).observe(INTERVAL + RATE, CrowdRating.Pool.VERSUS, poor, good).getFirst();
        eq(32, versus.heads()); eq(32, versus.hits()); eq(5, versus.rank());
    }

    /** A versus player who has failed no longer holds the crowd back, and a lone failure stops it. */
    public static void failedPlayerDropsOut() {
        var chart = denseChart();
        RhythmSession alive = new RhythmSession(chart, false, RATE, true), failing = new RhythmSession(chart, false, RATE);
        failing.advance(chart.length());
        check(failing.failed(), "missing every head fails");
        play(alive, chart, INTERVAL + RATE, i -> true);
        eq(5, new CrowdRating(chart, RATE).observe(INTERVAL + RATE, CrowdRating.Pool.VERSUS, failing, alive).getFirst().rank());
        eq(0, new CrowdRating(chart, RATE).observe(chart.length(), CrowdRating.Pool.SOLO, failing).size());
    }

    /** Three seconds between cheers; a silent crowd and the Crowd setting off play nothing. */
    public static void cheersAreSpacedAndTheCrowdCanBeSilentOrOff() {
        var played = new ArrayList<String>();
        var crowd = new CrowdAudio(audio(played), RATE, true);
        check(crowd.cheer(4, 10_000), "first cheer");
        check(!crowd.cheer(5, 11_499), "a second cheer inside three seconds waits");
        check(crowd.cheer(5, 11_500), "three seconds later it plays");
        check(!crowd.cheer(0, 20_000), "below 25% the crowd is silent");
        eq(List.of(CrowdAudio.clip(4), CrowdAudio.clip(5)), played);
        var off = new ArrayList<String>();
        var muted = new CrowdAudio(audio(off), RATE, false);
        check(!muted.cheer(5, 0) && !muted.starPower(5, 10_000), "Crowd off plays nothing");
        eq(0, off.size());
    }

    /** Switching on Star Power cheers at the current rank, at three stars before any rating. */
    public static void starPowerCheersForTheCurrentRank() {
        var played = new ArrayList<String>();
        var crowd = new CrowdAudio(audio(played), RATE, true);
        check(crowd.starPower(-1, 0), "before the first rating");
        check(crowd.starPower(2, 1_500), "after a rating");
        check(!crowd.starPower(0, 9_000), "a silent crowd stays silent");
        eq(List.of(CrowdAudio.clip(3), CrowdAudio.clip(2)), played);
    }

    /** Each rank's clip is declared, at a level that rises with the rank and stays under the music. */
    public static void everyRankHasADeclaredClip() {
        String manifest;
        try (var in = CrowdChecks.class.getResourceAsStream("/audio/audio-manifest.yaml")) {
            check(in != null, "manifest on the classpath");
            manifest = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException failure) { throw new AssertionError(failure); }
        double previous = 0;
        for (int rank = 1; rank <= 5; rank++) {
            String id = "  - id: " + CrowdAudio.clip(rank) + "\n";
            int at = manifest.indexOf(id);
            check(at >= 0, "declared: " + id);
            int gainAt = manifest.indexOf("gain: ", at) + 6;
            double gain = Double.parseDouble(manifest.substring(gainAt, manifest.indexOf('\n', gainAt)));
            check(gain > previous && gain < .2, "rank " + rank + " level " + gain + " rises and stays under the music");
            previous = gain;
        }
    }

    /** Settings saved before the crowd load with it on; off round-trips; a bad value is rejected whole. */
    public static void oldSettingsKeepTheCrowdOn() {
        var fresh = new ControlSettings();
        String saved = fresh.encode();
        String old = saved.replace("crowd=true\n", "");
        check(!old.contains("crowd"), "an older file has no crowd line");
        var loaded = new ControlSettings();
        loaded.crowd(false);
        check(loaded.read(old) && loaded.crowd(), "an older file loads with the crowd on");
        loaded.crowd(false);
        var again = new ControlSettings();
        check(again.read(loaded.encode()) && !again.crowd(), "off round-trips");
        check(!new ControlSettings().read(saved.replace("crowd=true", "crowd=loud")), "a malformed value is rejected");
    }

    /** The stars pop and settle inside their corner lane, and a silent crowd draws nothing. */
    public static void starsStayInTheirLane() {
        var view = new CrowdView();
        var fills = new ArrayList<int[]>();
        SceneCanvas canvas = canvas(fills);
        view.draw(canvas, 312, 8, 0, false);
        eq(0, fills.size());
        view.show(4, 100);
        for (long tick = 100; tick < 400; tick += 3) view.draw(canvas, 312, 8, tick, tick % 2 == 0);
        check(!fills.isEmpty(), "the stars draw");
        for (int[] f : fills)
            check(f[0] >= 312 - CrowdView.popWidth() && f[0] + f[2] <= 312 && f[1] >= 8 && f[1] + f[3] <= 8 + CrowdView.popHeight(),
                    "star pixel inside the lane: " + java.util.Arrays.toString(f));
        fills.clear();
        view.show(0, 500);
        view.draw(canvas, 312, 8, 510, false);
        eq(0, fills.size());
    }

    private static Chart denseChart() {
        var notes = new ArrayList<ChartNote>();
        for (long at = 50; at < INTERVAL * 6; at += 100) notes.add(note(at));
        return new Chart(notes, INTERVAL * 6 + 500, BEAT);
    }
    private static ChartNote note(long onset) { return new ChartNote(onset, onset, 1, false, -1, 0); }
    private static void play(RhythmSession session, Chart chart, long until, java.util.function.IntPredicate strike) {
        // Unstruck heads are left to the session's own late window, as a player who never strums.
        for (int index = session.nextNote(); index < chart.notes().size() && chart.notes().get(index).onset() <= until; index++) {
            ChartNote note = chart.notes().get(index);
            if (strike.test(index)) session.input(note.onset(), note.lanes(), 0, true, false, false);
        }
        session.advance(until);
    }
    private static SceneAudio audio(List<String> played) {
        return (SceneAudio) Proxy.newProxyInstance(CrowdChecks.class.getClassLoader(), new Class<?>[] {SceneAudio.class},
                (proxy, method, values) -> {
                    if (method.getName().equals("playSfx") && values.length == 1 && values[0] instanceof String id) { played.add(id); return true; }
                    return defaultValue(method.getReturnType());
                });
    }
    private static SceneCanvas canvas(List<int[]> fills) {
        return (SceneCanvas) Proxy.newProxyInstance(CrowdChecks.class.getClassLoader(), new Class<?>[] {SceneCanvas.class},
                (proxy, method, values) -> {
                    if (method.getName().equals("fill") && values.length == 5)
                        fills.add(new int[] {(int) values[0], (int) values[1], (int) values[2], (int) values[3]});
                    if (method.getName().equals("width")) return 320;
                    if (method.getName().equals("height")) return 224;
                    if (method.getName().equals("clipBounds")) return java.util.Optional.empty();
                    return defaultValue(method.getReturnType());
                });
    }
    private static Object defaultValue(Class<?> type) {
        if (type == boolean.class) return false;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == float.class) return 0f;
        if (type == double.class) return 0d;
        return null;
    }
    private static void eq(Object expected, Object actual) {
        if (!java.util.Objects.equals(expected, actual)) throw new AssertionError("expected " + expected + " but was " + actual);
    }
    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
