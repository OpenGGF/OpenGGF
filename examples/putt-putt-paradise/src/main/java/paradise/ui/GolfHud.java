package paradise.ui;

import com.openggf.mods.ModMessages;
import paradise.model.ShotMeter;
import paradise.model.GolfRules;
import java.util.List;
import java.util.Map;

/** Pure presentation policy: remote phase and turn ownership never grant local shot controls. */
public final class GolfHud {
    public enum RemotePhase { AIM, CHARGING, WATCH, REWINDING, HANDOFF }
    public record ShotView(String stage, String hint, String compactHint, boolean showShotControls) {
        public ShotView(String stage, String hint, boolean showShotControls) {
            this(stage, hint, hint, showShotControls);
        }
    }
    private GolfHud() { }

    public static ShotView shot(ShotMeter.State meter, boolean ownsTurn, boolean guest,
                                RemotePhase authoritativePhase, boolean replaying,
                                boolean canRewind, String rewindControl) {
        return shot(meter, ownsTurn, guest, authoritativePhase, replaying, canRewind, rewindControl, null, GolfMessages.fallback());
    }

    public static ShotView shot(ShotMeter.State meter, boolean ownsTurn, boolean guest,
                                RemotePhase authoritativePhase, boolean replaying,
                                boolean canRewind, String rewindControl, Integer rewindsLeft, ModMessages text) {
        ModMessages m = text == null ? GolfMessages.fallback() : text;
        if (replaying || authoritativePhase == RemotePhase.REWINDING) {
            String h = m.text("hint.rewinding");
            return new ShotView("REWIND", h, h, false);
        }
        boolean remoteShot = guest && authoritativePhase != null
                && authoritativePhase != RemotePhase.AIM;
        if (!ownsTurn || remoteShot) {
            String stage = authoritativePhase == RemotePhase.CHARGING ? "CHARGING"
                    : authoritativePhase == RemotePhase.WATCH ? "WATCH" : "WAITING";
            if (!ownsTurn) {
                return new ShotView(stage, m.text("hint.other_turn"), m.text("hint.other_turn_short"), false);
            }
            if (canRewind) {
                return new ShotView(stage, rewindHint(m, rewindControl, rewindsLeft, false),
                        rewindHint(m, rewindControl, rewindsLeft, true), false);
            }
            return new ShotView(stage, m.text("hint.watch"), m.text("hint.watch_short"), false);
        }
        String hint = switch (meter.stage()) {
            case AIM -> m.text("hint.aim");
            case SPIN -> m.text("hint.spin");
            case POWER -> m.text("hint.power");
            case FEEDBACK, PRE_RELEASE -> meter.timedOut() ? m.text("hint.missed_power")
                    : meter.power() == GolfRules.MAX_POWER ? m.text("hint.full_power") : m.text("hint.committed");
            case WATCH -> canRewind ? rewindHint(m, rewindControl, rewindsLeft, false) : m.text("hint.watch");
        };
        String compact = meter.stage() == ShotMeter.Stage.WATCH
                ? (canRewind ? rewindHint(m, rewindControl, rewindsLeft, true) : m.text("hint.watch_short"))
                : hint;
        return new ShotView(meter.stage().name(), hint, compact, true);
    }

    /**
     * The incoming golfer's turn is held until they confirm. Only the owner sees a key to press;
     * a spectator is told who the course is waiting for. No shot controls are shown either way.
     */
    public static ShotView handoff(boolean viewerOwns, boolean requested, String button, int owner, String name) {
        return handoff(viewerOwns, requested, button, owner, name, GolfMessages.fallback());
    }

    public static ShotView handoff(boolean viewerOwns, boolean requested, String button, int owner, String name, ModMessages text) {
        ModMessages m = text == null ? GolfMessages.fallback() : text;
        if (!viewerOwns) {
            var args = Map.of("player", owner + 1, "name", name);
            return new ShotView("WAITING", m.text("hint.handoff_waiting", args), m.text("hint.handoff_waiting_short", args), false);
        }
        if (requested) {
            String h = m.text("hint.handoff_requested");
            return new ShotView("HANDOFF", h, h, false);
        }
        var args = Map.of("button", button.isEmpty() ? "A" : button);
        return new ShotView("HANDOFF", m.text("hint.handoff_ready", args), m.text("hint.handoff_ready_short", args), false);
    }

    /** An unbound rewind control still leaves the Start menu's Rewind Shot. */
    private static String rewindHint(ModMessages m, String control, Integer rewindsLeft, boolean compact) {
        if (control.isEmpty()) {
            if (rewindsLeft == null) return m.text("hint.rewind_menu");
            if (rewindsLeft < 0) return m.text("hint.rewind_menu_unlimited");
            return m.text("hint.rewind_menu_left", Map.of("count", rewindsLeft));
        }
        if (rewindsLeft == null) {
            return m.text(compact ? "hint.rewind_control_short" : "hint.rewind_control", Map.of("control", control));
        }
        if (rewindsLeft < 0) {
            return m.text(compact ? "hint.rewind_control_unlimited_short" : "hint.rewind_control_unlimited", Map.of("control", control));
        }
        return m.text(compact ? "hint.rewind_control_left_short" : "hint.rewind_control_left",
                Map.of("control", control, "count", rewindsLeft));
    }

    /** Default and remapped printable keys are shown accurately; Start's menu works with every binding/movie. */
    public static String rewindControl(int key) {
        if (key == 32) return "SPACE/LB";
        return key >= '0' && key <= '9' || key >= 'A' && key <= 'Z' ? (char) key + "/LB" : "LB";
    }

    public static String scoreLabel(int player, GolfOverlay.PlayerScore score) {
        return scoreLabel(player, score, GolfMessages.fallback());
    }

    public static String scoreLabel(int player, GolfOverlay.PlayerScore score, ModMessages text) {
        ModMessages m = text == null ? GolfMessages.fallback() : text;
        if (score.penalties() > 0) {
            var args = Map.of("player", player + 1, "total", score.total(), "penalties", score.penalties());
            if (score.dnf()) return m.text("hud.score_label.pen_dnf", args);
            if (score.finished()) return m.text("hud.score_label.pen_done", args);
            return m.text("hud.score_label.pen", args);
        }
        var args = Map.of("player", player + 1, "total", score.total());
        if (score.dnf()) return m.text("hud.score_label.dnf", args);
        if (score.finished()) return m.text("hud.score_label.done", args);
        return m.text("hud.score_label", args);
    }

    public static GolfOverlay.View overlay(String mode, ShotView shot, ShotMeter.State meter, int meterValue,
                                           int owner, List<GolfOverlay.PlayerScore> scores, int act,
                                           String message, boolean paused, boolean results) {
        return overlay(mode, shot, meter, meterValue, owner, scores, act, message, shot.compactHint(), paused, results);
    }

    public static GolfOverlay.View overlay(String mode, ShotView shot, ShotMeter.State meter, int meterValue,
                                           int owner, List<GolfOverlay.PlayerScore> scores, int act,
                                           String message, String compactMessage, boolean paused, boolean results) {
        boolean controls = shot.showShotControls() && !paused && !results;
        return new GolfOverlay.View(mode, shot.stage(), controls ? meter.elevationDegrees() : 0,
                controls ? meter.direction() : 1, controls ? meter.power() : 0,
                controls ? meter.spin() : 0, controls ? meter.targetSpin() : 0, controls ? meterValue : 0,
                owner, scores, act, message, compactMessage, paused, results, controls);
    }

    public static String stageLabel(String stage) {
        return stageLabel(stage, GolfMessages.fallback());
    }

    public static String stageLabel(String stage, ModMessages text) {
        ModMessages m = text == null ? GolfMessages.fallback() : text;
        return switch (stage) {
            case "AIM" -> m.text("stage.aim");
            case "SPIN" -> m.text("stage.spin");
            case "POWER" -> m.text("stage.power");
            case "FEEDBACK", "CHARGING" -> m.text("stage.charging");
            case "PRE_RELEASE" -> m.text("stage.ready");
            case "WATCH" -> m.text("stage.watch");
            case "REWIND" -> m.text("stage.rewind");
            case "WAITING" -> m.text("stage.waiting");
            case "HANDOFF" -> m.text("stage.handoff");
            default -> stage;
        };
    }
}
