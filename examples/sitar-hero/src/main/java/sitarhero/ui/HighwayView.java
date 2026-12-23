package sitarhero.ui;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.SceneCanvas;
import java.util.List;
import java.util.Map;
import sitarhero.controls.ControlSettings;
import sitarhero.model.ChartNote;
import sitarhero.model.RhythmSession;

/** One readable highway; update owns feedback timers, draw only reads them. */
public final class HighwayView {
    /** Ticks a struck lane's burst lasts, and a streak milestone's banner. */
    private static final int BURST_TICKS = 10, MILESTONE_TICKS = 60;
    /** Native callouts sit below the HUD's rows, over the highway's middle distance. */
    private static final int CALLOUT_Y = 130;
    private int hits, misses;
    private long feedbackUntil;
    private boolean good;
    private int judged, burstLanes, missLanes, lastStreak, milestone;
    /** Tick the last note was missed; its lanes' targets go dark for {@link #MISS_TICKS}. */
    private long missAt = Long.MIN_VALUE / 2;
    private static final int MISS_TICKS = 12, TARGET_RADIUS = 7;
    /** A missed lane's target: unlit slate, unlike every lane colour (one of which is red). */
    public static final int MISSED_TARGET = 0xFF4B5466;
    private long burstAt = Long.MIN_VALUE / 2, milestoneAt = Long.MIN_VALUE / 2;
    private boolean starWasActive;
    private long starAt = Long.MIN_VALUE / 2;
    /** Columns a split screen gives this highway's callouts; left past right means the whole screen. */
    private int areaLeft = 0, areaRight = -1;
    /** Per-lane tick of the last struck note, for the ROM ring sparkle. */
    private final long[] struckAt = new long[5];
    private sitarhero.stage.StageEffects effects;
    /** Per-lane tick of the last note struck under Star Power, whose rings echo like its sound. */
    private final long[] echoAt = new long[5];
    { java.util.Arrays.fill(echoAt, Long.MIN_VALUE / 2); }
    /** Ticks between the Star Power echo's repeats, matching the audio's spacing. */
    private int echoTicks = 32;
    private static final int ECHO_REPEATS = 2;

    /** The game's own sparkle for hits, or null to keep the drawn rings. */
    public void effects(sitarhero.stage.StageEffects effects) { this.effects = effects; }

    /** The Star Power echo's repeat spacing in ticks, so the rings fall with the sound. */
    public void echoTicks(int ticks) { echoTicks = Math.max(BURST_TICKS, ticks); }

    /** Tick Star Power last switched on. */
    public long starAt() { return starAt; }

    public void observe(RhythmSession session, long ticks) {
        if (session.hits() != hits || session.misses() != misses) {
            good = session.hits() > hits;
            feedbackUntil = ticks + 12;
            hits = session.hits(); misses = session.misses();
        }
        // Lanes of notes judged as hits this tick burst at the strike line.
        int struck = 0, missed = 0;
        for (int i = judged; i < session.nextNote(); i++) {
            if (session.status(i) == 1) struck |= session.chart().notes().get(i).lanes();
            else if (session.status(i) == 2) missed |= session.chart().notes().get(i).lanes();
        }
        if (missed != 0) { missLanes = missed; missAt = ticks; }
        judged = session.nextNote();
        if (struck != 0) {
            burstLanes = struck; burstAt = ticks;
            for (int lane = 0; lane < struckAt.length; lane++) if ((struck & 1 << lane) != 0) struckAt[lane] = ticks;
        }
        if (session.starActive() && struck != 0)
            for (int lane = 0; lane < echoAt.length; lane++) if ((struck & 1 << lane) != 0) echoAt[lane] = ticks;
        // Switching on rings out from every target, like the first chord into a hall.
        if (session.starActive() && !starWasActive) java.util.Arrays.fill(echoAt, ticks);
        if (session.starActive() && !starWasActive) starAt = ticks;
        starWasActive = session.starActive();
        int streak = session.streak();
        if (streak >= 50 && streak / 50 > lastStreak / 50) { milestone = streak / 50 * 50; milestoneAt = ticks; }
        lastStreak = streak;
    }
    public void reset() {
        hits = 0; misses = 0; feedbackUntil = 0; judged = 0; burstLanes = 0; missLanes = 0; lastStreak = 0; milestone = 0;
        missAt = Long.MIN_VALUE / 2;
        burstAt = Long.MIN_VALUE / 2; milestoneAt = Long.MIN_VALUE / 2;
        starWasActive = false; starAt = Long.MIN_VALUE / 2;
        java.util.Arrays.fill(struckAt, Long.MIN_VALUE / 2);
        java.util.Arrays.fill(echoAt, Long.MIN_VALUE / 2);
    }

    /**
     * Keeps this highway's callouts inside the columns {@code left} to {@code right} (exclusive),
     * one player's half in split play; {@link #wholeScreen()} lifts it.
     */
    public void area(int left, int right) { areaLeft = left; areaRight = right; }

    public void wholeScreen() { areaLeft = 0; areaRight = -1; }

    public void draw(SceneCanvas c, RhythmSession session, long position, int rate,
                     ControlSettings settings, boolean drums, int lanes, int x, int top,
                     int width, int height, long ticks) {
        draw(c, session, position, rate, settings, drums, lanes, x, top, width, height, ticks, SitarMessages.fallback());
    }

    public void draw(SceneCanvas c, RhythmSession session, long position, int rate,
                     ControlSettings settings, boolean drums, int lanes, int x, int top,
                     int width, int height, long ticks, ModMessages messages) {
        ModMessages m = messages == null ? SitarMessages.fallback() : messages;
        int mid = x + width / 2, bottom = top + height;
        long display = position + (long) settings.displayOffsetMs() * rate / 1000;
        long ahead = rate * 200L / settings.scrollSpeed();
        int color = session.starActive() && !settings.reducedFlashes() ? SitarUi.CYAN : 0xFFBCD7DC;
        for (int y = top; y <= bottom; y++) {
            int w = highwayWidth(y, top, height, width);
            c.fill(mid - w / 2 - 1, y, w + 2, 1, color);
            c.fill(mid - w / 2, y, w, 1, 0xED111B32);
            for (int lane = 1; lane < lanes; lane++) c.fill(mid - w / 2 + lane * w / lanes, y, 1, 1, 0x664B719A);
        }
        long beat = session.chart().samplesPerBeat();
        for (long at = Math.max(0, display / beat) * beat; at <= display + ahead; at += beat) {
            int y = noteY(at - display, ahead, top, height);
            if (y < top || y > bottom) continue;
            int w = highwayWidth(y, top, height, width);
            c.fill(mid - w / 2, y, w, 1, 0x5548729A);
        }
        List<ChartNote> notes = session.chart().notes();
        for (int i = Math.max(0, session.nextNote() - 3); i < notes.size(); i++) {
            ChartNote note = notes.get(i);
            if (note.onset() > display + ahead) break;
            if (note.end() < display - rate / 5 || session.status(i) == 2) continue;
            int y = noteY(note.onset() - display, ahead, top, height);
            if (note.end() > note.onset()) {
                int endY = noteY(note.end() - display, ahead, top, height);
                for (int tailY = Math.max(top, endY); tailY < Math.min(bottom, y); tailY += 2)
                    for (int lane = 0; lane < lanes; lane++) if ((note.lanes() & 1 << lane) != 0)
                        c.fill(laneX(mid, tailY, lane, lanes, settings.lefty(), top, height, width) - 1,
                                tailY, 3, 2, laneColor(lane));
            }
            if (session.status(i) == 1 || y < top || y > bottom + 5) continue;
            if (drums && (note.lanes() & 16) != 0) {
                int w = highwayWidth(y, top, height, width);
                c.fill(mid - w / 2 + 2, y - 2, w - 4, 5, SitarUi.GOLD);
            }
            for (int lane = 0; lane < lanes; lane++) if ((note.lanes() & 1 << lane) != 0)
                gem(c, laneX(mid, y, lane, lanes, settings.lefty(), top, height, width), y,
                        3 + (y - top) * (TARGET_RADIUS - 3) / height, laneColor(lane), note.hopo(), note.phrase() >= 0);
        }
        // A missed note's targets go dark for a moment, so the miss shows where the eye already is.
        boolean missFlash = ticks - missAt >= 0 && ticks - missAt < MISS_TICKS;
        for (int lane = 0; lane < lanes; lane++) gem(c,
                laneX(mid, bottom, lane, lanes, settings.lefty(), top, height, width), bottom, TARGET_RADIUS,
                missFlash && (missLanes & 1 << lane) != 0 ? MISSED_TARGET
                        : (session.held() & 1 << lane) != 0 ? SitarUi.CREAM : laneColor(lane), false, false);
        if (drums) c.fill(x + 8, bottom + 10, width - 16, 5,
                (session.held() & 16) != 0 ? SitarUi.CREAM : SitarUi.GOLD);
        long burst = ticks - burstAt;
        if (effects != null && !settings.reducedFlashes()) {
            // A collected ring's sparkle on each struck target.
            for (int lane = 0; lane < lanes; lane++)
                effects.sparkle(c, laneX(mid, bottom, lane, lanes, settings.lefty(), top, height, width), bottom, ticks - struckAt[lane]);
        } else if (burst >= 0 && burst < BURST_TICKS) {
            // A ring opens from each struck target; reduced flashes keeps it dim and small.
            int alpha = (int) ((BURST_TICKS - burst) * (settings.reducedFlashes() ? 90 : 200) / BURST_TICKS);
            int radius = 7 + (int) (settings.reducedFlashes() ? burst / 3 : burst);
            for (int lane = 0; lane < lanes; lane++) if ((burstLanes & 1 << lane) != 0)
                ring(c, laneX(mid, bottom, lane, lanes, settings.lefty(), top, height, width), bottom, radius,
                        alpha << 24 | (laneColor(lane) & 0xFFFFFF));
            if (drums && (burstLanes & 16) != 0) c.fill(x + 8, bottom + 9, width - 16, 7, alpha / 2 << 24 | 0xFFF3CB);
        }
        // Star Power's echo, seen: each struck target's ring returns at the sound's repeats,
        // fainter each time. Reduced flashes keeps the rings dim and still.
        for (int lane = 0; lane < lanes; lane++) for (int repeat = 1; repeat <= ECHO_REPEATS; repeat++) {
            long age = ticks - echoAt[lane] - (long) repeat * echoTicks;
            if (age < 0 || age >= BURST_TICKS) continue;
            int alpha = (int) ((BURST_TICKS - age) * (settings.reducedFlashes() ? 60 : 230) / BURST_TICKS) >> (repeat - 1);
            int radius = TARGET_RADIUS + 2 + (int) (settings.reducedFlashes() ? 0 : age + repeat * 2);
            int ringX = laneX(mid, bottom, lane, lanes, settings.lefty(), top, height, width);
            ring(c, ringX, bottom, radius, alpha << 24 | (SitarUi.CYAN & 0xFFFFFF));
            if (!settings.reducedFlashes()) ring(c, ringX, bottom, radius + 1, alpha / 2 << 24 | (SitarUi.CYAN & 0xFFFFFF));
        }
        long shown = ticks - milestoneAt;
        boolean nativeType = SitarUi.nativeType(c);
        if (nativeType) {
            // Callouts on title-card bands: a streak milestone, or Star Power switching on.
            long star = ticks - starAt;
            if (star >= 0 && star < MILESTONE_TICKS)
                callout(c, "", m.text("hud.star_power"), mid, Math.min(1, (star + 1) / 6.0));
            else if (milestone > 0 && shown >= 0 && shown < MILESTONE_TICKS)
                callout(c, Integer.toString(milestone), m.text("highway.note_streak"), mid, Math.min(1, (shown + 1) / 6.0));
            if (ticks < feedbackUntil && !good) {
                // Just above the targets, rimmed against the highway and the venue.
                String miss = m.text("highway.miss");
                int missWidth = SitarUi.width(c, miss);
                SitarUi.overlay(c, miss, mid - missWidth / 2, bottom - TARGET_RADIUS - 14, SitarUi.RED);
            }
            return;
        }
        if (milestone > 0 && shown >= 0 && shown < MILESTONE_TICKS) {
            double fade = shown < MILESTONE_TICKS - 20 ? 1 : (MILESTONE_TICKS - shown) / 20.0;
            try (var view = new com.openggf.mods.ui.SceneCanvasTransform(c, 0, 0, (float)fade)) {
                String text = m.text("highway.streak_milestone", Map.of("count", milestone));
                int ty = top + 24 - (int) (shown / 10);
                if (areaRight < areaLeft) SitarUi.center(view, text, x, ty, width, SitarUi.GOLD);
                else {
                    // In split play the line fits its player's half and slides off the highway's middle only as far as it must.
                    text = SitarUi.fit(view, text, areaRight - areaLeft - 4);
                    int w = SitarUi.width(view, text);
                    int tx = Math.max(areaLeft + 2, Math.min(areaRight - 2 - w, x + (width - w) / 2));
                    SitarUi.text(view, text, tx, ty, SitarUi.GOLD);
                }
            }
        }
        if (ticks < feedbackUntil) {
            SitarUi.center(c, m.text(good ? "highway.hit" : "highway.miss"), x, top + 8, width, good ? SitarUi.CYAN : 0xFFFF5969);
            if (!settings.reducedFlashes()) c.fill(x + 8, bottom - 3, width - 16, 2, good ? SitarUi.CYAN : 0xFFFF5969);
        }
    }
    private void callout(SceneCanvas c, String number, String words, int mid, double open) {
        if (areaRight < areaLeft) SitarUi.callout(c, number, words, mid, CALLOUT_Y, open, false);
        else SitarUi.callout(c, number, words, mid, CALLOUT_Y, open, false, areaLeft, areaRight);
    }

    /** The first column of a highway centred on {@code mid}, at row {@code y}: what a HUD beside it must stay clear of. */
    public static int left(int mid, int y, int top, int height, int width) {
        return mid - highwayWidth(y, top, height, width) / 2 - 1;
    }
    private static int highwayWidth(int y, int top, int height, int width) {
        return width / 3 + (y - top) * (width - width / 3) / height;
    }
    private static int laneX(int mid, int y, int lane, int count, boolean lefty, int top, int height, int width) {
        if (lefty) lane = count - 1 - lane;
        int w = highwayWidth(y, top, height, width);
        return mid - w / 2 + (lane * 2 + 1) * w / (count * 2);
    }
    private static int noteY(long distance, long ahead, int top, int height) {
        double t = 1 - distance / (double) ahead;
        return (int) Math.round(top + height * t * Math.abs(t));
    }
    private static int laneColor(int lane) {
        return switch (lane) { case 0 -> 0xFF51DC61; case 1 -> 0xFFF85765; case 2 -> SitarUi.GOLD;
            case 3 -> 0xFF609CFF; default -> 0xFFFF934B; };
    }
    /** A one-pixel octagon outline of radius {@code r} centred on (x, y). */
    private static void ring(SceneCanvas c, int x, int y, int r, int argb) {
        int a = r / 2;
        c.fill(x - a, y - r, a * 2 + 1, 1, argb); c.fill(x - a, y + r, a * 2 + 1, 1, argb);
        c.fill(x - r, y - a, 1, a * 2 + 1, argb); c.fill(x + r, y - a, 1, a * 2 + 1, argb);
        for (int k = 1; k < r - a; k++) {
            c.fill(x - a - k, y - r + k, 1, 1, argb); c.fill(x + a + k, y - r + k, 1, 1, argb);
            c.fill(x - a - k, y + r - k, 1, 1, argb); c.fill(x + a + k, y + r - k, 1, 1, argb);
        }
    }
    private static void gem(SceneCanvas c, int x, int y, int r, int color, boolean hopo, boolean star) {
        c.fill(x - r, y - r + 2, r * 2 + 1, r * 2 - 2, SitarUi.INK);
        c.fill(x - r + 1, y - r + 1, r * 2 - 1, r * 2 - 1, color);
        c.fill(x - r + 2, y - r, r * 2 - 3, 2, SitarUi.CREAM);
        if (hopo) c.fill(x - 1, y - 2, 3, 3, 0xFFFFFFFF);
        if (star) { c.fill(x - 3, y - 1, 7, 1, 0xFFFFFFFF); c.fill(x, y - 4, 1, 7, 0xFFFFFFFF); }
    }
}
