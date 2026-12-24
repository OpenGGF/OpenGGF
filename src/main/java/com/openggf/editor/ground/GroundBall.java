package com.openggf.editor.ground;

/**
 * A small ball that rolls over the ground in the window, so a creator sees whether a shape runs
 * smoothly before playing it. It gains and loses speed on slopes much as the players do.
 */
public final class GroundBall {
    public static final int SIZE = 10;
    /** The players climb and drop this far from one step to the next, and stay on the ground. */
    private static final int STEP = 14;
    private static final double START = 2.2, SLOPE = .125, DRAG = .006, GRAVITY = .21875, FASTEST = 6;
    private static final int LONGEST = 720, STILL = 50;

    private final GroundSession ground;
    /** Where the ball touches the ground, in pixels of the window. */
    private double x, y, speed, fall;
    private double turned;
    private boolean landed;
    private int age, still;

    public GroundBall(GroundSession ground) { this.ground = ground; }

    /** Lets the ball go above the first ground under a point, rolling to the right. */
    public void drop(int fromX, int fromY) {
        x = Math.clamp(fromX, 1, ground.width() - 2);
        int at = Math.clamp(fromY, 0, ground.height() - 1);
        while (at < ground.height() - 1 && !edge((int) x, at)) at++;
        y = Math.max(1, at - 24);
        speed = START;
        fall = 0;
        landed = false;
        age = still = 0;
    }

    /** Keeps the ball on its spot of the level while the window moves. */
    public void shift(int dx, int dy) { x += dx; y += dy; }

    public double x() { return x; }
    public double y() { return y; }
    /** How far the ball has turned, in full turns. */
    public double turned() { return turned; }
    /** Whether it left the window or came to rest. */
    public boolean done() { return age > LONGEST || still > STILL || x < -SIZE || y > ground.height() + SIZE || x > ground.width() + SIZE; }

    public void step() {
        age++;
        double from = x;
        if (landed) roll();
        else fly();
        turned += (x - from) / (Math.PI * SIZE);
        still = landed && Math.abs(speed) < .06 ? still + 1 : 0;
    }

    private void roll() {
        int angle = angle();
        double slope = angle == GroundProfile.STRAIGHT ? 0 : angle * Math.PI / 128;
        speed = Math.clamp(speed + SLOPE * Math.sin(slope), -FASTEST, FASTEST);
        speed -= Math.signum(speed) * Math.min(Math.abs(speed), DRAG);
        double way = speed * Math.max(.2, Math.cos(slope));
        for (int i = 0, parts = (int) Math.ceil(Math.abs(way)); i < parts; i++) {
            double next = x + way / parts;
            int floor = floor((int) Math.floor(next), (int) Math.round(y) - STEP, (int) Math.round(y) + STEP);
            if (floor == BLOCKED) { speed *= -.5; return; }
            x = next;
            if (floor == NOTHING) { landed = false; fall = Math.clamp(speed * Math.sin(slope), -FASTEST, FASTEST); speed = way; return; }
            y = floor;
        }
    }

    private void fly() {
        fall = Math.min(8, fall + GRAVITY);
        double next = x + speed;
        if (wall((int) Math.floor(next + Math.signum(speed) * SIZE / 2), (int) y - SIZE / 2)) speed *= -.5;
        else x = next;
        double down = y + fall;
        if (fall > 0) for (int at = (int) Math.floor(y); at <= Math.ceil(down); at++) if (edge((int) Math.floor(x), at)) {
            y = at;
            landed = true;
            return;
        }
        y = down;
    }

    private static final int NOTHING = Integer.MIN_VALUE, BLOCKED = Integer.MAX_VALUE;

    /** The nearest surface of a column between two heights. */
    private int floor(int column, int top, int bottom) {
        if (wall(column, top)) return BLOCKED;
        int best = NOTHING, middle = (top + bottom) / 2;
        for (int at = top; at <= bottom; at++) if (edge(column, at) && (best == NOTHING || Math.abs(at - middle) < Math.abs(best - middle))) best = at;
        return best;
    }

    private boolean edge(int column, int at) { return solid(column, at) && !solid(column, at - 1); }
    private boolean wall(int column, int at) { return solid(column, at) && !ground.passable(column >> 4, at >> 4); }

    private boolean solid(int column, int at) {
        return column >= 0 && at >= 0 && column < ground.width() && at < ground.height() && ground.profile(column >> 4, at >> 4).solid(column & 15, at & 15);
    }

    private int angle() {
        int column = (int) Math.floor(x), at = (int) y;
        return column < 0 || at < 0 || column >= ground.width() || at >= ground.height() ? 0 : ground.angle(column >> 4, at >> 4);
    }
}
