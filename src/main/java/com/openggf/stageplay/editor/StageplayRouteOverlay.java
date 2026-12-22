package com.openggf.stageplay.editor;

import com.openggf.i18n.UiMessages;
import java.util.Map;
import com.openggf.stageplay.StageplayTimeline;
import com.openggf.stageplay.route.StageplayRoutePoint;
import com.openggf.stageplay.route.StageplayRouteResult;

import java.util.List;
import java.util.Objects;

/**
 * Transient authoring view of observed route samples. This model is deliberately outside the
 * document, runtime renderer and export protocol. Painting reads values only; it never simulates.
 * Both frontends use the same geometry and camera transform, in their own top-left UI units.
 */
public final class StageplayRouteOverlay {
    public static final int GROUND = 0x61E5ED, AIR = 0xFFD077, FAILURE = 0xFF7887;
    public static final int INK = 0x101A2B, WHITE = 0xFFFFFF;

    public interface Painter {
        void line(float x1, float y1, float x2, float y2, int rgb, float width);
    }

    private final StageplayRouteResult result;
    private final boolean applied;
    private final String title;
    private final String reason;

    public StageplayRouteOverlay(StageplayRouteResult result, boolean applied) {
        this.result = Objects.requireNonNull(result);
        if (applied && !result.success()) throw new IllegalArgumentException("Cannot apply a failed route overlay");
        this.applied = applied;
        title = applied ? UiMessages.text("editor.stageplay_route.applied") : result.success()
                ? UiMessages.text("editor.stageplay_route.proposed") : UiMessages.text("editor.stageplay_route.incomplete");
        // The planner's detail is protocol text made readable; it is an argument, never a translated fragment.
        Map<String, Object> detail = Map.of("detail", readable(result.message()));
        reason = switch (result.status()) {
            case VERIFIED -> applied ? UiMessages.text("editor.stageplay_route.reason.verified_applied")
                    : UiMessages.text("editor.stageplay_route.reason.verified");
            case VISUAL_TERRAIN -> UiMessages.text("editor.stageplay_route.reason.visual_terrain");
            case BUDGET_EXCEEDED -> UiMessages.text("editor.stageplay_route.reason.budget_exceeded", detail);
            case SEARCH_EXHAUSTED -> UiMessages.text("editor.stageplay_route.reason.search_exhausted", detail);
            case UNSUPPORTED -> UiMessages.text("editor.stageplay_route.reason.unsupported", detail);
            case CANCELLED -> UiMessages.text("editor.stageplay_route.reason.cancelled");
            case VERIFICATION_FAILED -> UiMessages.text("editor.stageplay_route.reason.verification_failed", detail);
            case STALE_INPUT -> UiMessages.text("editor.stageplay_route.reason.stale_input");
        };
    }

    public StageplayRouteResult result() { return result; }
    public List<StageplayRoutePoint> path() { return result.path(); }
    public boolean applied() { return applied; }
    public boolean successful() { return result.success(); }
    public int goalColor() { return result.success() ? GROUND : FAILURE; }
    public String title() { return title; }
    public String statusText() {
        if (result.success()) return applied ? UiMessages.text("editor.stageplay_route.status.applied")
                : UiMessages.text("editor.stageplay_route.status.proposed");
        return switch (result.status()) {
            case BUDGET_EXCEEDED -> UiMessages.text("editor.stageplay_route.status.budget_exceeded");
            case CANCELLED -> UiMessages.text("editor.stageplay_route.reason.cancelled");
            case STALE_INPUT -> UiMessages.text("editor.stageplay_route.status.stale_input");
            default -> UiMessages.text("editor.stageplay_route.status.failed");
        };
    }

    /** Protocol diagnostics remain intact in the result; chrome presents ordinary words. */
    private static String readable(String message) {
        var matcher = java.util.regex.Pattern.compile("\\b[A-Z][A-Z_]{2,}\\b").matcher(message);
        var result = new StringBuffer();
        while (matcher.find()) {
            matcher.appendReplacement(result, matcher.group().replace('_', ' ').toLowerCase(java.util.Locale.ROOT));
        }
        return matcher.appendTail(result).toString();
    }
    public String motionSummary() {
        if (result.request().footprint()!=null) return UiMessages.text("editor.stageplay_route.visual_walking_object");
        var m=result.request().motion();
        return readable(m.startingAction().name()) + " / " + readable(m.travelSpeed().name())
                + " / " + readable(m.endingAction().name()) + " / " + readable(m.endingFacing().name());
    }
    /** Performance duration follows its authored commands, not the full search work count. */
    public int performanceFrames() {
        // A player route's frozen rows cover its whole window.
        if (result.track() != null) return result.track().frameCount();
        int end=java.util.stream.Stream.concat(result.commands().stream().map(com.openggf.stageplay.StageplayDocument.PuppetCommand::frame),
                result.objectCommands().stream().map(com.openggf.stageplay.StageplayDocument.ObjectCommand::frame))
                .max(Integer::compareTo).orElse(path().isEmpty()?result.request().startFrame():path().getLast().frame());
        return Math.max(0,end-result.request().startFrame()+1);
    }

    public String reason() { return reason; }
    public String summary(){return switch(result.status()){
        case VERIFIED->applied?UiMessages.text("editor.stageplay_route.summary.applied")
                :UiMessages.text("editor.stageplay_route.summary.verified");
        case VISUAL_TERRAIN->UiMessages.text("editor.stageplay_route.summary.visual_terrain");
        case BUDGET_EXCEEDED->UiMessages.text("editor.stageplay_route.summary.budget_exceeded");
        case SEARCH_EXHAUSTED->UiMessages.text("editor.stageplay_route.summary.search_exhausted");
        case UNSUPPORTED->UiMessages.text("editor.stageplay_route.summary.unsupported");
        case CANCELLED->UiMessages.text("editor.stageplay_route.summary.cancelled");
        case VERIFICATION_FAILED->UiMessages.text("editor.stageplay_route.summary.verification_failed");
        case STALE_INPUT->UiMessages.text("editor.stageplay_route.summary.stale_input");
    };}

    public static float screenX(double world, StageplayTimeline.CameraPose camera,
                                int filmWidth, float left, float width) {
        return left + (float) ((world - camera.x()) * camera.zoom() * width / filmWidth);
    }

    public static float screenY(double world, StageplayTimeline.CameraPose camera,
                                int filmHeight, float top, float height) {
        return top + (float) ((world - camera.y()) * camera.zoom() * height / filmHeight);
    }

    /** The frontend clips to this film rectangle. Widths/markers stay legible at any scene zoom. */
    public void paint(Painter painter, StageplayTimeline.CameraPose camera, int filmWidth, int filmHeight,
                      float left, float top, float width, float height, double actualX, double actualY) {
        var path = path();
        for (int i = 1; i < path.size(); i++) {
            var a = path.get(i - 1); var b = path.get(i);
            // A missing observation is a break, never permission to invent the intervening route.
            if (b.frame() - a.frame() > 1 || b.frame() < a.frame()) continue;
            float ax = screenX(a.x(), camera, filmWidth, left, width);
            float ay = screenY(a.y(), camera, filmHeight, top, height);
            float bx = screenX(b.x(), camera, filmWidth, left, width);
            float by = screenY(b.y(), camera, filmHeight, top, height);
            stroke(painter, ax, ay, bx, by, a.grounded() && b.grounded() ? GROUND : AIR, 2);
            if (a.grounded() && !b.grounded()) {
                stroke(painter, ax - 4, ay + 4, ax, ay - 2, AIR, 2);
                stroke(painter, ax, ay - 2, ax + 4, ay + 4, AIR, 2);
            }
        }
        if (!path.isEmpty()) {
            var start = path.getFirst(); var stop = path.getLast();
            float sx = screenX(start.x(), camera, filmWidth, left, width);
            float sy = screenY(start.y(), camera, filmHeight, top, height);
            stroke(painter, sx - 4, sy - 4, sx + 4, sy - 4, GROUND, 2);
            stroke(painter, sx + 4, sy - 4, sx + 4, sy + 4, GROUND, 2);
            stroke(painter, sx + 4, sy + 4, sx - 4, sy + 4, GROUND, 2);
            stroke(painter, sx - 4, sy + 4, sx - 4, sy - 4, GROUND, 2);
            if (!result.success()) {
                float x = screenX(stop.x(), camera, filmWidth, left, width);
                float y = screenY(stop.y(), camera, filmHeight, top, height);
                stroke(painter, x - 5, y - 5, x + 5, y + 5, FAILURE, 2);
                stroke(painter, x - 5, y + 5, x + 5, y - 5, FAILURE, 2);
            }
        }
        // The goal is a separate marker. Never connect it to an unsuccessful/unfinished path.
        float x = screenX(result.request().targetX(), camera, filmWidth, left, width);
        float y = screenY(result.request().targetY(), camera, filmHeight, top, height);
        int goal = goalColor();
        stroke(painter, x, y - 6, x + 6, y, goal, 2);
        stroke(painter, x + 6, y, x, y + 6, goal, 2);
        stroke(painter, x, y + 6, x - 6, y, goal, 2);
        stroke(painter, x - 6, y, x, y - 6, goal, 2);
        if (applied && Double.isFinite(actualX) && Double.isFinite(actualY)) {
            float ax = screenX(actualX, camera, filmWidth, left, width);
            float ay = screenY(actualY, camera, filmHeight, top, height);
            stroke(painter, ax - 3, ay, ax + 3, ay, WHITE, 2);
            stroke(painter, ax, ay - 3, ax, ay + 3, WHITE, 2);
        }
    }

    private static void stroke(Painter painter, float x1, float y1, float x2, float y2, int rgb, float width) {
        painter.line(x1, y1, x2, y2, INK, width + 2);
        painter.line(x1, y1, x2, y2, rgb, width);
    }
}
