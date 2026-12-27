package typinghog.play;

import com.openggf.camera.Camera;
import com.openggf.game.CanonicalAnimation;
import com.openggf.physics.Direction;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import java.util.ArrayDeque;
import java.util.function.IntSupplier;

/**
 * Sonic's homing attack. A completed word sends him curled up at its badnik, monitor or boss: he
 * dashes to it, strikes it (the kill lands on contact), bounces back over an arc and lands on his
 * stand spot before the next queued strike. Only during a stand, while the course holds the native
 * Sonic; the stand's checkpoint restore puts everything back for the rail.
 */
final class Homing {
    /** Rows of the dash per pixel of distance (about seven pixels a row), clamped. */
    static final int DASH_PIXELS_PER_ROW = 7;
    static final int DASH_MIN_ROWS = 6;
    static final int DASH_MAX_ROWS = 16;
    static final int BOUNCE_ROWS = 22;
    static final int BOUNCE_HEIGHT = 40;

    /** One strike: where the target is now, and what its hit does. */
    record Strike(IntSupplier x, IntSupplier y, Runnable onHit, int dodgeRows, Evade evade) {
        Strike(IntSupplier x, IntSupplier y, Runnable onHit, int dodgeRows) { this(x, y, onHit, dodgeRows, null); }
    }

    /**
     * A typed evasion from a live hazard: Sonic ball-hops {@code dx} aside and {@code rise} up,
     * stays there while {@code hold} reports the hazard still over his spot (at most
     * {@code maxRows}), then drops back onto his spot standing.
     */
    record Evade(int dx, int rise, java.util.function.BooleanSupplier hold, int maxRows) { }

    static final int EVADE_RISE_ROWS = 10;
    static final int EVADE_FALL_ROWS = 14;

    private enum Leg { DASH, BOUNCE, DODGE, EVADE }

    private final ArrayDeque<Strike> queue = new ArrayDeque<>();
    private Strike current;
    private Leg leg;
    private int legRow;
    private int legRows;
    private int fromX;
    private int fromY;
    private int homeX;
    private int homeY;
    private boolean anchored;
    private boolean curled;
    private Direction homeFacing = Direction.RIGHT;

    /**
     * Records Sonic's stand spot; strikes return him there. A fight can open with him still curled
     * from the run: he stands up for it, and the spot is his standing centre (a roll's centre sits
     * lower by the difference of the two Y radii).
     */
    void anchor(Camera camera, int x, int y) {
        if (anchored) return;
        anchored = true;
        homeX = x;
        homeY = y;
        if (camera != null && camera.getFocusedSprite() instanceof AbstractPlayableSprite sonic) {
            homeFacing = sonic.getDirection();
            if (sonic.getRolling()) {
                homeY -= sonic.getStandYRadius() - sonic.getRollYRadius();
                land(camera);
            }
        }
    }

    /** Turns Sonic on his spot to face {@code facing} (toward a boss), and keeps that after strikes. */
    void face(Camera camera, Direction facing) {
        homeFacing = facing;
        if (current == null && camera != null && camera.getFocusedSprite() instanceof AbstractPlayableSprite sonic) {
            sonic.setDirection(facing);
        }
    }

    boolean anchored() { return anchored; }
    int homeX() { return homeX; }
    int homeY() { return homeY; }

    void strike(IntSupplier x, IntSupplier y, Runnable onHit) {
        queue.add(new Strike(x, y, onHit, 0));
    }

    /** Mod-designed dodge: ball-hop aside, wait out the sourced hazard, then ball-hop back standing. */
    void dodge(int offsetX, int hazardRows) {
        queue.add(new Strike(() -> homeX + offsetX, () -> homeY, () -> { }, hazardRows));
    }

    /** Queues a typed evasion (see {@link Evade}). */
    void evade(Evade evade) {
        queue.add(new Strike(() -> homeX + evade.dx(), () -> homeY - evade.rise(), () -> { }, 0, evade));
    }

    /** True while Sonic is in a typed evasion's hop. */
    boolean evading() { return current != null && leg == Leg.EVADE; }

    /** True while a strike is in flight or queued. */
    boolean busy() { return current != null || !queue.isEmpty(); }

    /**
     * A hit ends the volley: every pending strike lands at once (its badnik was already doomed, so
     * its kill must still happen) and Sonic is put back on his spot.
     */
    void cancel(Camera camera) {
        // Take the volley first: a landing strike may itself hit Sonic (a decoy) and cancel again,
        // which must find nothing left to land rather than re-run the strike in flight.
        Strike flying = current;
        boolean dashing = flying != null && leg == Leg.DASH;
        current = null;
        curled = false;
        java.util.List<Strike> pending = new java.util.ArrayList<>(queue);
        queue.clear();
        if (dashing) flying.onHit().run();
        for (Strike strike : pending) strike.onHit().run();
        if (flying != null) land(camera);
    }

    /** Forgets the stand spot (after the stand's restore). */
    void release() {
        queue.clear();
        current = null;
        curled = false;
        anchored = false;
    }

    void advance(Camera camera) {
        if (!anchored) return;
        if (current == null) {
            current = queue.poll();
            if (current == null) return;
            leg = current.evade() != null ? Leg.EVADE : current.dodgeRows() > 0 ? Leg.DODGE : Leg.DASH;
            legRow = 0;
            fromX = homeX;
            fromY = homeY;
            int distance = (int) Math.hypot(current.x().getAsInt() - fromX, current.y().getAsInt() - fromY);
            legRows = leg == Leg.EVADE ? EVADE_RISE_ROWS
                    : leg == Leg.DODGE ? current.dodgeRows() + BOUNCE_ROWS
                    : Math.max(DASH_MIN_ROWS, Math.min(DASH_MAX_ROWS, distance / DASH_PIXELS_PER_ROW));
            evadeHeld = 0;
            evadeFalling = false;
        }
        legRow++;
        if (leg == Leg.EVADE) {
            advanceEvade(camera);
            return;
        }
        double t = Math.min(1, legRow / (double) legRows);
        if (leg == Leg.DODGE) {
            if (legRow >= legRows) {
                current = null;
                curled = false;
                land(camera);
            } else {
                int offset = current.x().getAsInt() - homeX;
                double hop = Math.min(1, legRow / (double) BOUNCE_ROWS);
                if (legRow > current.dodgeRows()) hop = Math.max(0, (legRows - legRow) / (double) BOUNCE_ROWS);
                boolean airborne = hop > 0 && hop < 1;
                boolean wasCurled = curled;
                curled = airborne;
                place(camera, homeX + (int) Math.round(offset * hop),
                        homeY - (int) Math.round(Math.sin(Math.PI * hop) * BOUNCE_HEIGHT), homeFacing, airborne);
                if (!airborne && wasCurled) standPose(camera);
            }
        } else if (leg == Leg.DASH) {
            curled = true;
            // The target may still be moving; home on where it is now, accelerating in.
            int tx = current.x().getAsInt(), ty = current.y().getAsInt();
            double e = t * t;
            place(camera, fromX + (int) Math.round((tx - fromX) * e), fromY + (int) Math.round((ty - fromY) * e),
                    tx < fromX ? Direction.LEFT : Direction.RIGHT, true);
            if (legRow >= legRows) {
                leg = Leg.BOUNCE;
                Strike landed = current;
                landed.onHit().run();
                if (current != landed) return;
                legRow = 0;
                legRows = BOUNCE_ROWS;
                fromX = tx;
                fromY = ty;
            }
        } else {
            curled = true;
            double e = t * t * (3 - 2 * t);
            int x = fromX + (int) Math.round((homeX - fromX) * e);
            int y = fromY + (int) Math.round((homeY - fromY) * e) - (int) Math.round(Math.sin(Math.PI * t) * BOUNCE_HEIGHT);
            place(camera, x, y, homeX < fromX ? Direction.LEFT : Direction.RIGHT, true);
            if (legRow >= legRows) {
                current = null;
                if (queue.isEmpty()) {
                    curled = false;
                    land(camera);
                }
            }
        }
    }

    private int evadeHeld;
    private boolean evadeFalling;

    /** Rise (eased), hold while the hazard is over his spot, fall back (eased) and stand. */
    private void advanceEvade(Camera camera) {
        Evade evade = current.evade();
        int topX = homeX + evade.dx(), topY = homeY - evade.rise();
        curled = true;
        if (!evadeFalling) {
            double t = Math.min(1, legRow / (double) EVADE_RISE_ROWS);
            double e = Math.sin(t * Math.PI / 2);
            place(camera, homeX + (int) Math.round(evade.dx() * e), homeY - (int) Math.round(evade.rise() * e),
                    homeFacing, true);
            if (t >= 1 && (++evadeHeld > evade.maxRows() || !evade.hold().getAsBoolean())) {
                evadeFalling = true;
                legRow = 0;
            }
            return;
        }
        double t = Math.min(1, legRow / (double) EVADE_FALL_ROWS);
        double e = t * t;
        place(camera, topX + (int) Math.round((homeX - topX) * e), topY + (int) Math.round((homeY - topY) * e),
                homeFacing, true);
        if (t >= 1) {
            current = null;
            curled = false;
            land(camera);
        }
    }

    /** True while Sonic should stay a rolling ball (the frame controller's retainRolling). */
    boolean rolling() { return current != null && curled; }

    /** Puts Sonic back on his spot, standing: object control keeps the engine from choosing his pose. */
    private void land(Camera camera) {
        curled = false;
        place(camera, homeX, homeY, homeFacing, false);
        standPose(camera);
    }

    private void standPose(Camera camera) {
        if (camera == null || !(camera.getFocusedSprite() instanceof AbstractPlayableSprite sonic)) return;
        sonic.setAnimationId(sonic.resolveAnimationId(CanonicalAnimation.WAIT));
        sonic.setAnimationFrameIndex(0);
        sonic.setAnimationTick(0);
    }

    private void place(Camera camera, int x, int y, Direction facing, boolean ball) {
        if (camera == null || !(camera.getFocusedSprite() instanceof AbstractPlayableSprite sonic)) return;
        // The roll changes his box from the top-left, which moves the centre; set the pose first so
        // the written centre is the one that stays.
        sonic.setRolling(ball);
        sonic.setAir(ball);
        NativePositionOps.writeXPosPreserveSubpixel(sonic, x);
        NativePositionOps.writeYPosPreserveSubpixel(sonic, y);
        sonic.setDirection(facing);
    }
}
