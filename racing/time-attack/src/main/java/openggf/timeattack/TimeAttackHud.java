package openggf.timeattack;

import com.openggf.mods.ModMessages;
import com.openggf.mods.ui.LevelOverlayCanvas;
import openggf.timeattack.mp.HudTextLayout;
import openggf.timeattack.ui.LapTimeFormat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The best time and the latest split, directly under the game's own HUD rows (TIME, whose clock is
 * the attempt's, and RINGS; see {@link TimeAttackRuntime#hudProfile}) and lined up with their
 * labels; a single bottom strip while the stock act-clear card is visible.
 */
public final class TimeAttackHud {
    /** Native y just below the RINGS row (y 24, sixteen pixels tall) with a two-pixel gap. */
    static final int UNDER_NATIVE_ROWS = 42;

    private TimeAttackHud() { }

    public static void draw(LevelOverlayCanvas canvas, TimeAttackHudState state) {
        draw(canvas, state, null);
    }

    public static void draw(LevelOverlayCanvas canvas, TimeAttackHudState state, ModMessages messages) {
        HudTextLayout.Panel panel = layout(canvas.width(), canvas.height(), state, canvas.hudOriginX(), messages);
        if (panel != null) HudTextLayout.drawPanel(canvas, panel);
    }

    /** {@link #layout(int, int, TimeAttackHudState, int)} with the native HUD centred. */
    public static HudTextLayout.Panel layout(int width, int height, TimeAttackHudState state) {
        return layout(width, height, state, (width - 320) / 2, null);
    }

    /** @param hudOriginX the native HUD frame's left edge on screen ({@code LevelOverlayCanvas.hudOriginX}) */
    public static HudTextLayout.Panel layout(int width, int height, TimeAttackHudState state, int hudOriginX) {
        return layout(width, height, state, hudOriginX, null);
    }

    /** Localized HUD layout. */
    public static HudTextLayout.Panel layout(int width, int height, TimeAttackHudState state, int hudOriginX,
                                             ModMessages messages) {
        if (state == null || !state.active()) return null;
        CompetitionHudState competition = state.competition();
        boolean arena = competition.isArena();
        if (state.finished()) {
            String time = arena ? LapTimeFormat.finish(competition.trackKind(), state.elapsedDisplayFrames(),
                    competition.completedLapFrames()) : TimeAttackTimeFormat.frames(state.elapsedDisplayFrames());
            String line;
            if (!state.saveNotice().isEmpty()) {
                line = time + "  " + state.saveNotice();
            } else if (state.newBest()) {
                line = messages == null ? "TIME " + time + "  NEW BEST"
                        : messages.text("hud.finish.new_best", Map.of("time", time));
            } else {
                line = messages == null ? "TIME " + time + "  FINISHED"
                        : messages.text("hud.finish.finished", Map.of("time", time));
            }
            HudTextLayout.Line finishLine = new HudTextLayout.Line(line,
                    state.newBest() ? HudTextLayout.GOLD
                            : state.saveNotice().isEmpty() ? HudTextLayout.WHITE : 0xFFFF8E83);
            int panelTop = height - 4 - HudTextLayout.panelHeight(List.of(finishLine));
            return HudTextLayout.panel(width, panelTop, 220, List.of(finishLine),
                    state.newBest() ? HudTextLayout.GOLD : HudTextLayout.ACCENT);
        }
        if (arena) return competition.isCompetition() ? null : soloArena(width, state, competition, messages);
        List<HudTextLayout.Line> lines = new ArrayList<>();
        if (state.bestTimeFrames() >= 0) {
            String bestTime = TimeAttackTimeFormat.frames(state.bestTimeFrames());
            lines.add(new HudTextLayout.Line(messages == null ? "BEST " + bestTime
                    : messages.text("hud.best", Map.of("time", bestTime)), HudTextLayout.MUTED));
        }
        String delta = TimeAttackTimeFormat.delta(state.lastSplitDelta());
        if (!delta.isEmpty()) {
            lines.add(new HudTextLayout.Line(messages == null ? "SPLIT " + delta
                    : messages.text("hud.split", Map.of("delta", delta)),
                    state.lastSplitDelta() < 0 ? 0xFF79E5A8 : 0xFFFF8E83));
        }
        if (lines.isEmpty()) return null;
        return HudTextLayout.panelAt(hudOriginX + HudTextLayout.NATIVE_LABEL_X - HudTextLayout.TEXT_INSET,
                UNDER_NATIVE_ROWS, HudTextLayout.PANEL_WIDTH, lines, HudTextLayout.ACCENT);
    }

    /** A solo arena's right column: lap in progress, best lap and personal record. */
    private static HudTextLayout.Panel soloArena(int width, TimeAttackHudState state, CompetitionHudState competition,
                                                 ModMessages messages) {
        List<HudTextLayout.Line> lines = new ArrayList<>();
        int lap = Math.clamp(competition.currentLap(), 1, Math.max(1, competition.lapCount()));
        String lapTime = LapTimeFormat.lap(competition.currentLapFrames());
        lines.add(new HudTextLayout.Line(messages == null
                ? "LAP " + lap + "/" + competition.lapCount() + " " + lapTime
                : messages.text("hud.lap", Map.of("lap", lap, "total", competition.lapCount(), "time", lapTime)),
                HudTextLayout.WHITE));
        if (competition.bestLapFrames() >= 0) {
            String bestLap = LapTimeFormat.lap(competition.bestLapFrames());
            lines.add(new HudTextLayout.Line(messages == null ? "BEST LAP " + bestLap
                    : messages.text("hud.best_lap", Map.of("time", bestLap)), HudTextLayout.MUTED));
        }
        if (state.bestTimeFrames() >= 0) {
            String rec = LapTimeFormat.finish(competition.trackKind(), state.bestTimeFrames(), state.bestLapFrames());
            lines.add(new HudTextLayout.Line(messages == null ? "RECORD " + rec
                    : messages.text("hud.record", Map.of("time", rec)), HudTextLayout.MUTED));
        }
        return HudTextLayout.panel(width, openggf.timeattack.mp.MultiplayerHudRenderer.ARENA_TOP,
                HudTextLayout.PANEL_WIDTH, lines, HudTextLayout.ACCENT);
    }
}
