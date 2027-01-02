package com.openggf.game.sonic3k.specialstage;

import com.openggf.game.specialstage.look.LookMotion;

import java.util.Arrays;

import static com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageConstants.*;

/**
 * The camera travels between updates. Pictures of people, the contents of a cell and the
 * scores always come from the game as it stands, including on a pickup or the start of a jump.
 */
final class S3kLookMotion extends LookMotion<S3kLookMotion.View> {
    private static final int QUARTER = ANGLE_ALIGN_MASK + 1;
    /** Updates from stepping on a sphere to stepping off, and from there until it's all red, at the first speed. */
    private static final int UNDERFOOT = 10, SPREAD = 9;

    record View(long update, double x, double y, double angle, double skyY,
                double leaderY, double partnerY, double clear, double banner) {
        // Draw_SSSprite_FlyAway (sonic3k.asm:12530-12549). The horizontal scale as the spheres rise.
        double spread() { return 1 + clear / 256; }

        private View towards(View next, double t, View last, double travel) {
            return new View(next.update,
                    wrap(x, next.x, GRID_SIZE, t), wrap(y, next.y, GRID_SIZE, t),
                    heading(next, t, last, travel), wrap(skyY, next.skyY, 256, t),
                    leaderY + (next.leaderY - leaderY) * t, partnerY + (next.partnerY - partnerY) * t,
                    clear + (next.clear - clear) * t,
                    banner < 0 || next.banner < 0 ? next.banner : banner + (next.banner - banner) * t);
        }

        // loc_95BE (sonic3k.asm:11974-11989) ends a turn at the next cardinal
        // point. Never predict past it and have to turn back. The exit spin
        // takes steps of eight and goes straight through.
        private double heading(View next, double t, View last, double travel) {
            double step = Math.IEEEremainder(next.angle - angle, 256);
            if (step == TURN_LEFT || step == TURN_RIGHT) {
                int used = (int) (step > 0 ? angle : -angle) & ANGLE_ALIGN_MASK;
                t = Math.min(t, (QUARTER - used) / Math.abs(step));
                // Spread a late sample over the remaining angle. Each refresh
                // travels its share of the remaining distance to the same corner.
                if (last != null && travel > 0 && next.update - last.update <= 3) {
                    double delta = Math.IEEEremainder(angle + step * t - last.angle, 256);
                    double left = QUARTER - used - Math.abs(step * t);
                    double normal = Math.abs(step) * travel;
                    if (Math.abs(delta) > normal) {
                        return last.angle + Math.copySign(normal * (left + Math.abs(delta)) / (left + normal), delta);
                    }
                }
            }
            return angle + step * t;
        }

        private static double wrap(double a, double b, int period, double t) {
            return a + Math.IEEEremainder(b - a, period) * t;
        }
    }

    private View last;
    private double lastDraw;
    /** The update in which each sphere begins to turn red, or as a negative number the first in which it may. */
    private final long[] red = new long[GRID_CELL_COUNT];

    S3kLookMotion() {
        // Keep contact on its own picture, at any refresh rate.
        // Even if two updates arrive together the screen has a direction to follow.
        super(60, 2.5);
    }

    /**
     * Draw_SSSprites (sonic3k.asm:12302-12343) rounds down to eighths of a cell
     * along the direction of travel. Pass through the middle of each exposure.
     * A turn can start anywhere in the first eighth. Transfer that small offset
     * between axes as the heading changes, without a sideways jump at either end.
     */
    static double position(int word, double along) {
        double fraction = ((word & 255) - 16) / 256.0;
        return (word >> 8) + ((word & CELL_ALIGN_MASK) == 0 ? along * fraction : fraction);
    }

    @Override public void reset() {
        super.reset();
        last = null;
    }

    /** In a new stage no sphere has turned red yet. */
    void forget() {
        reset();
        Arrays.fill(red, 0);
    }

    /** A pause holds the last view, so there has to be one while the original has the screen too. */
    @Override public void follow(double now) {
        super.follow(now);
        if (newest() != null) show(now);
    }

    void accept(View view, double now) {
        if (newest() != null && view.update != newest().update + 1) reset();
        remember(view, now);
        // A manual step shows the accepted pose and ring phase together.
        if (paused) last = view;
    }

    /**
     * Take the time when the runner steps off a blue sphere. Call this after every update that leaves it touched, age
     * updates after the first. The stage turns it red after ten, but at the top speed it's out of view by then. A turn on
     * top of it stays within a sixteenth of a cell from its middle. The times stay right in a rewind.
     */
    void touched(int cell, int age) {
        long now = newest().update();
        if (age > 0 && red[cell] > 0 && red[cell] <= now) return;
        double away = away(newest(), cell);
        boolean leaving = previous() != null && away > 1 / 16.0 && away > away(previous(), cell);
        red[cell] = leaving ? now : -now - 1;
    }

    private static double away(View view, int cell) {
        return Math.hypot(Math.IEEEremainder(view.x - cell % GRID_SIZE, GRID_SIZE), Math.IEEEremainder(view.y - cell / GRID_SIZE, GRID_SIZE));
    }

    /** From 0 to 1 while a ring sparkles away, or a blue sphere turns red. It waits at 0.5 with the runner on top of it. */
    double change(int type, int cell, int age, double speed) {
        long now = newest().update(), began = Math.abs(red[cell]);
        // A red sphere that we didn't see turning has been red for a while.
        double t = fraction(), since = began == 0 || began > now ? SPREAD : now - began + t;
        return switch (type) {
            case CELL_RING_ANIM_1, CELL_RING_ANIM_2, CELL_RING_ANIM_3, CELL_RING_ANIM_4 ->
                    Math.clamp((age + t) / (4 * (RING_ANIM_TIMER + 1)), 0, 1);
            case CELL_TOUCHED, CELL_RED -> type == CELL_TOUCHED && (red[cell] <= 0 || red[cell] > now)
                    ? Math.clamp((age + t) * speed / (2 * UNDERFOOT), 0, 0.5)
                    : Math.clamp(0.5 + since * speed / (2 * SPREAD), 0.5, 1);
            default -> 0;
        };
    }

    /** The displayed instant relative to the latest gameplay update, in ticks. */
    double fraction() {
        return previous() == null ? 0 : shown - newest;
    }

    View show(double now) {
        if (paused) return last == null ? newest() : last;
        // A comparison film can ask for two displays at one clock instant.
        if (last != null && lastDraw == now) return last;
        lastDraw = now;
        double dt = advance(now);
        if (previous() == null) return last = newest();
        long before = Math.min(newest - 1, (long) shown);
        return last = tick(before).towards(tick(before + 1), shown - before, last, dt * rate);
    }
}
