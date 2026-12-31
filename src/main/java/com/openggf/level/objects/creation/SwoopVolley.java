package com.openggf.level.objects.creation;

import com.openggf.level.objects.creation.CreationBehaviour.Actions;
import com.openggf.level.objects.creation.CreationBehaviour.Enemy;
import com.openggf.level.objects.creation.CreationBehaviour.Movement;
import com.openggf.level.objects.creation.CreationDefinition.Animation;
import com.openggf.level.objects.creation.CreationDefinition.Role;

import static com.openggf.level.objects.creation.CreationBehaviour.Option.*;

/**
 * One repeatable attack for a flying boss. The two ends of the idle strip are its
 * resting forms. The intervening drawings play on the way across in either direction.
 * Movement, the preview and the shots all use the same clock, in executed ticks.
 */
public final class SwoopVolley {
    public static final int ATTACK_ID = 5;
    public static final int LEAP = 1, FLY = 2, REST = 3;
    private static final int WIND_UP = 12;
    private SwoopVolley() { }

    public static boolean enabled(CreationBehaviour behaviour) {
        return behaviour instanceof Enemy enemy && enemy.movement() == Movement.FLY
                && enemy.actions().has(BOSS) && enemy.actions().get(ATTACK) == ATTACK_ID;
    }

    public record Phase(boolean left, double progress, int waitTicks, int interval, int cycle) {
        public double descent(Actions actions, boolean opening) {
            int from = opening ? 0 : actions.get(left ? RIGHT_DROP : LEFT_DROP) * 8;
            int to = actions.get(left ? LEFT_DROP : RIGHT_DROP) * 8;
            return from + (to - from) * progress + 16 * 4 * progress * (1 - progress);
        }
        public int pattern(Actions actions) { return actions.get(left ? LEFT_VOLLEY : RIGHT_VOLLEY); }
        public int facing() {
            int inward = left ? 1 : -1;
            return waitTicks < 0 ? -inward : inward;
        }
        public int shotAge(int index) { return waitTicks - WIND_UP - index * interval; }
        public int launch(Actions actions) {
            int elapsed = shotAge(0);
            if (elapsed < 0 || elapsed % interval != 0 || elapsed / interval >= actions.get(LIMIT)) return -1;
            return elapsed / interval;
        }

        public int step(Animation animation) {
            int last = animation.steps().size() - 1;
            if (last == 0) return 0;
            // Hold the end poses at the two perches. A short single drawing in the
            // middle stays visible even when the crossing is fast.
            double fraction = left ? progress : 1 - progress;
            return Math.clamp((int) StrictMath.floor((fraction - .25) * 2 * last + .5), 0, last);
        }
    }

    public static Phase at(Enemy enemy, long tick) {
        int crossing = Math.clamp(Math.ceilDiv(enemy.range() * 2 * 256, Math.max(256, enemy.speed() * 3)), 36, 132);
        int pause = enemy.actions().get(SECONDS) * 60;
        int half = crossing + pause;
        int t = Math.floorMod(tick, 2 * half);
        int local = t % half;
        int spacing = Math.min(18, (pause - WIND_UP) / enemy.actions().get(LIMIT));
        double progress = local >= crossing ? 1 : .5 - .5 * StrictMath.cos(Math.PI * local / crossing);
        return new Phase(t < half, progress, local - crossing, spacing, 2 * half);
    }

    /** Horizontal movement in 1/256 px per tick. */
    public static int shotSpeed(int pattern) {
        return pattern == LEAP ? 0x240 : 0x300;
    }

    public static boolean finished(int pattern, int age, int drop, int surface) {
        return age >= 180 || pattern == LEAP && drop > surface + 40;
    }

    /** Distance below the launch centre. A diving shot crosses the surface twice.
     * Its pop-up point and height vary with its place in the volley, never with RNG. */
    public static int drop(int pattern, int index, int age, int surface) {
        int lane = index % 3;
        if (pattern == FLY) {
            int slope = Math.min(52, Math.max(0, surface - 26 - lane * 16));
            return (int) StrictMath.round(slope * Math.min(1, age / 42.0)
                    + 8 * StrictMath.sin(age * Math.PI / 33));
        }
        int dip = surface + 22;
        int launch = 36 + lane * 10;
        if (age < launch) {
            double t = Math.min(1, age / 26.0);
            return (int) StrictMath.round(dip * t * (2 - t));
        }
        double t = (age - launch) / 64.0;
        return dip - (int) StrictMath.round((102 + 8 * lane) * 4 * t * (1 - t));
    }

    /** The artist can draw the two ends in opposite directions instead of mirroring the strip. */
    public static boolean reverse(CreationDefinition sprite, int step) {
        return sprite.behaviour().actions().has(REVERSED_POSE)
                && 2 * step >= sprite.animation(Role.IDLE).steps().size();
    }

    /** The source can be any allowed sprite size, including a narrow non-square drawing. */
    public static float scale(CreationDefinition sprite) {
        int largest = Math.max(sprite.width(), sprite.height());
        return largest <= 16 ? 1f : largest <= 48 ? .5f : largest <= 64 ? .375f : .25f;
    }

    public static int pose(CreationDefinition sprite, boolean left) {
        var steps = sprite.animation(Role.IDLE).steps();
        return (left ? steps.getLast() : steps.getFirst()).frame();
    }
}
