package com.openggf.game.coop;

import com.openggf.camera.Camera;
import com.openggf.sprites.playable.AbstractPlayableSprite;

/**
 * One camera target for a story party. The pilot can change without changing the story.
 * Screen locks, scripted scroll and the native scroll caps are still Camera's job.
 */
public final class CoopCamera {
    private static final int PASS_DISTANCE = 16;
    private static final int PASS_TICKS = 12;
    private static final int EDGE_TICKS = 8;
    private final CoopRoster roster;
    private final CoopLaunch.CameraRule rule;
    private State state = State.START;

    record State(int runner, int challenger, int aheadTicks, int direction, int x, int y, boolean ready) {
        static final State START = new State(0, -1, 0, 1, 0, 0, false);
    }

    CoopCamera(CoopRoster roster, CoopLaunch.CameraRule rule) {
        this.roster = roster;
        this.rule = rule;
    }

    void reset() {
        state = roster.pilot() == 0 ? State.START : new State(roster.pilot(), -1, 0, 1, 0, 0, false);
    }
    State capture() { return state; }
    void restore(State state) { this.state = state; }
    public int runner() { return state.runner(); }
    public boolean ready() { return state.ready(); }
    public int x() { return state.x(); }
    public int y() { return state.y(); }
    public AbstractPlayableSprite subject() { return roster.members().get(runner()); }

    /** A survivor already in flight may need the view to come back to their last good floor. */
    void reacquire(int x, int y) {
        state = new State(runner(), -1, 0, state.direction(), x, y, true);
    }

    /** Called once, after the last actor and object slot, before the ordinary camera pass. */
    void advance(Camera camera) {
        if (roster.members().isEmpty() || camera.getFrozen()) return;
        // A script may draw the protagonist through a proxy while moving
        // the real body (e.g. a snowboard). Let the native camera track it.
        var primary = roster.leader();
        if (primary.isHidden() && primary.isObjectControlled() && !primary.getDead() && !roster.returning(primary)) {
            reset();
            return;
        }
        int incumbent = rule == CoopLaunch.CameraRule.P1 && roster.canLead(roster.pilot()) ? roster.pilot()
                : roster.canLead(runner()) ? runner() : nearestLive(subject());
        if (incumbent < 0) return;
        var leader = roster.members().get(incumbent);
        int direction = direction(incumbent, state.direction());
        int candidate = rule == CoopLaunch.CameraRule.P1 || incumbent != runner() ? -1
                : leadingChallenger(incumbent, direction, leader, camera);
        int age = candidate < 0 ? 0 : candidate == state.challenger() && direction == state.direction()
                ? state.aheadTicks() + 1 : 1;
        if (candidate >= 0) {
            var ahead = roster.members().get(candidate);
            int x = ahead.getCentreX() - camera.getX();
            int space = (direction > 0 ? camera.getWidth() - x : x) - ahead.getXRadius();
            if (age >= PASS_TICKS || (space << 8) <= EDGE_TICKS * direction * ahead.getXSpeed()) {
                incumbent = candidate;
                candidate = -1;
                age = 0;
                leader = ahead;
            }
        }
        int x = leader.getCentreX(), y = leader.getCentreY();
        if (rule == CoopLaunch.CameraRule.GROUP) {
            int left = x, right = x, top = y, bottom = y;
            for (int seat = 0; seat < roster.members().size(); seat++) {
                if (!roster.canLead(seat)) continue;
                var player = roster.members().get(seat);
                left = Math.min(left, player.getCentreX());
                right = Math.max(right, player.getCentreX());
                int otherY = y + relativeY(camera, player.getCentreY(), y);
                top = Math.min(top, otherY);
                bottom = Math.max(bottom, otherY);
            }
            // If the two extremes pull apart forever, the runner must still see the next obstacle.
            int travel = Math.max(0, camera.getWidth() / 2 - 96);
            x += Math.clamp((left + right) / 2 - x, -travel, travel);
            y += Math.clamp((top + bottom) / 2 - y, -32, 32);
        }
        state = new State(incumbent, candidate, age, direction, x, y, true);
    }

    private int direction(int seat, int fallback) {
        int buttons = roster.input(seat).heldMask() & 12;
        return buttons == 8 ? 1 : buttons == 4 ? -1 : fallback;
    }

    private int leadingChallenger(int incumbent, int direction, AbstractPlayableSprite leader, Camera camera) {
        if (onTurn(leader)) return -1;
        // A recalled player inherits velocity. Coasting past the runner on a
        // slope with an idle pad must not pull the picture away from them.
        int best = -1, farthest = PASS_DISTANCE - 1;
        for (int seat = 0; seat < roster.members().size(); seat++) {
            if (seat == incumbent || !roster.canLead(seat) || direction(seat, 0) != direction) continue;
            var player = roster.members().get(seat);
            // Different collision paths, loop crests and distinct floors at a fork
            // are ambiguous. Keep the current runner until the paths converge.
            if (onTurn(player) || player.getTopSolidBit() != leader.getTopSolidBit()
                    || player.isLoopLowPlane() != leader.isLoopLowPlane()) continue;
            int height = Math.abs(relativeY(camera, player.getCentreY(), leader.getCentreY()));
            if (height > (player.getAir() || leader.getAir() ? 96 : 48)) continue;
            int gap = (player.getCentreX() - leader.getCentreX()) * direction;
            if (gap > farthest && player.getXSpeed() * direction > 0) {
                best = seat;
                farthest = gap;
            }
        }
        return best;
    }

    private static boolean onTurn(AbstractPlayableSprite player) {
        return player.getGroundMode() != com.openggf.game.GroundMode.GROUND
                || !player.getAir() && Math.abs(player.getAngle()) >= 32
                || player.isObjectControlled() || player.isControlLocked() || player.isHurt();
    }

    private int nearestLive(AbstractPlayableSprite previous) {
        long best = Long.MAX_VALUE;
        int survivor = -1;
        for (int seat = 0; seat < roster.members().size(); seat++) {
            if (!roster.canLead(seat)) continue;
            var player = roster.members().get(seat);
            long dx = previous.getCentreX() - player.getCentreX();
            long dy = previous.getCentreY() - player.getCentreY();
            long distance = dx * dx + dy * dy;
            if (distance < best) {
                best = distance;
                survivor = seat;
            }
        }
        return survivor;
    }

    static int relativeY(Camera camera, int y, int origin) {
        if (!camera.isVerticalWrapEnabled()) return y - origin;
        int period = camera.getVerticalWrapRange();
        return Math.floorMod(y - origin + period / 2, period) - period / 2;
    }
}
