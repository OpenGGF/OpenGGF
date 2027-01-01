package com.openggf.game.coop;

import com.openggf.camera.Camera;
import com.openggf.game.GroundMode;
import com.openggf.level.LevelManager;
import com.openggf.physics.ObjectTerrainUtils;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.ArrayList;
import java.util.List;

/**
 * A recent point on the runner's path is only a candidate. Probe both feet, the head and
 * flanks on the live collision plane and test the current objects before accepting it.
 */
final class CoopLanding {
    // A landing is a role-neutral terrain sample, never an ObjectInstance or a moving ride.
    record Support(int x, int feet, byte top, byte side, boolean low, boolean high) {
        boolean samePlane(AbstractPlayableSprite runner) {
            return top == runner.getTopSolidBit() && side == runner.getLrbSolidBit()
                    && low == runner.isLoopLowPlane();
        }
    }

    record Spot(Support support, int y, byte angle, short speed, boolean rolling) {
        Spot(Support support, int y, byte angle, short speed) {
            this(support, y, angle, speed, false);
        }
    }
    private static final int HISTORY = 48;
    private List<Support> trail = List.of();

    List<Support> capture() { return trail; }
    void restore(List<Support> previous) { trail = previous; }

    Support recoveryTarget(LevelManager level, Camera camera, AbstractPlayableSprite runner,
                           AbstractPlayableSprite returning) {
        var probe = new CoopLandingProbe(level, camera, runner, returning);
        for (var point : trail) {
            if (point.feet() >= camera.getMinY() && point.feet() < camera.getMaxY() + camera.getHeight()
                    && probe.standing(point, false) != null) return point;
        }
        return null;
    }

    /** Compress the row on a narrow starting ledge. No support at the authored
     * origin means a drop start, where everybody uses the ordinary offsets. */
    static int entrySpacing(AbstractPlayableSprite main, List<AbstractPlayableSprite> partners) {
        int x = main.getCentreX(), feet = main.getCentreY() + main.getYRadius();
        if (main.getAir() || !entryFloor(main, x, feet)) return 24;
        for (int spacing = 24; spacing >= 12; spacing -= 4) {
            boolean fits = true;
            for (int i = 0; i < partners.size(); i++) {
                var partner = partners.get(i);
                int centre = x - (i + 1) * spacing;
                int w = partner.getStandXRadius();
                if (centre < 16 || !entryFloor(main, centre - w, feet) || !entryFloor(main, centre + w, feet)) {
                    fits = false;
                    break;
                }
            }
            if (fits) return spacing;
        }
        return 0;
    }

    private static boolean entryFloor(AbstractPlayableSprite main, int x, int feet) {
        int top = main.getTopSolidBit();
        var floor = ObjectTerrainUtils.checkPlayerEntryFloor(main.currentLevelManagerIfAvailable(), x, feet, top);
        return floor.foundSurface() && Math.abs(floor.distance()) <= 12 && Math.abs(floor.angle()) < 32;
    }

    void observe(AbstractPlayableSprite runner) {
        if (!stable(runner) || runner.currentGameState().isReverseGravityActive()) return;
        var sample = new Support(runner.getCentreX(), runner.getCentreY() + runner.getYRadius(),
                runner.getTopSolidBit(), runner.getLrbSolidBit(), runner.isLoopLowPlane(), runner.isHighPriority());
        if (!trail.isEmpty()) {
            var last = trail.getFirst();
            int dx = Math.abs(sample.x() - last.x()), dy = Math.abs(sample.feet() - last.feet());
            // Keep earlier supports across jumps. If a collapsing ledge vanishes,
            // the last living player can still recover on the bank they left.
            if (dx > 1024 || dy > 512) trail = List.of();
            else if (last.samePlane(runner) && dx < 6 && dy < 6) return;
        }
        var next = new ArrayList<Support>(HISTORY);
        next.add(sample);
        next.addAll(trail.subList(0, Math.min(HISTORY - 1, trail.size())));
        trail = List.copyOf(next);
    }

    Spot find(LevelManager level, Camera camera, AbstractPlayableSprite runner,
              AbstractPlayableSprite returning, boolean stranded, int flightTick) {
        if (camera.getFrozen() || level.isLevelInactiveForTransition()
                || runner.currentGameState().isReverseGravityActive()) return null;
        if (!stranded && (runner.isObjectControlled() || runner.isControlLocked() || runner.isHurt()
                || runner.isDrowningPreDeath())) return null;
        var probe = new CoopLandingProbe(level, camera, runner, returning);
        int sign = runner.getDirection() == com.openggf.physics.Direction.LEFT ? -1 : 1;
        // A locked-room fight can leave only the entrance side clear. Admit
        // previously traversed floor there, even after the runner turns around.
        boolean arena = runner.currentGameState().isBossFightActive();
        for (var point : trail) {
            int gap = (runner.getCentreX() - point.x()) * sign;
            if (arena) gap = Math.abs(gap);
            if (!stranded && (!point.samePlane(runner) || gap < 16 || gap > (arena ? camera.getWidth() : 80)
                    || Math.abs(runner.getCentreY() - point.feet()) > 104)) continue;
            var spot = stranded ? probe.standing(point) : probe.visible(point);
            if (spot != null) return spot;
        }
        if (!stranded && Math.abs(runner.getXSpeed()) < 0x100 && stable(runner)) {
            var exact = new Support(runner.getCentreX(), runner.getCentreY() + runner.getYRadius(),
                    runner.getTopSolidBit(), runner.getLrbSolidBit(), runner.isLoopLowPlane(), runner.isHighPriority());
            var spot = probe.standing(exact);
            if (spot != null) return spot;
        }
        if (!stranded && flightTick >= 90 && flightTick % 6 == 0 && runner.getGroundMode() == GroundMode.GROUND
                && !runner.getPinballMode() && !runner.getSpringing()) {
            var nearby = besideRunner(probe, runner, sign, camera.getWidth() / 2);
            if (nearby != null) return nearby;
        }
        if (trail.isEmpty() || !stranded && !stable(runner)) return null;
        var last = trail.getFirst();
        if (!last.samePlane(runner)) return null;
        // A stationary friend may be right beside a wall or at the foot of a
        // loop. Walk backwards along the same support, stopping at the first
        // gap, abrupt step or change of plane. Never search across a pit.
        int feet = last.feet();
        for (int distance = 8; distance <= 72; distance += 8) {
            int x = last.x() - sign * distance;
            var floor = ObjectTerrainUtils.checkPlayerFloorDistWithFlipAwareAngle(
                    x, feet, last.top(), last.top() != 0x0c);
            if (!floor.foundSurface() || Math.abs(floor.distance()) > 12 || Math.abs(floor.angle()) >= 32) break;
            feet += floor.distance();
            if (distance < 16) continue;
            var point = new Support(x, feet, last.top(), last.side(), last.low(), last.high());
            var spot = probe.visible(point);
            if (spot != null) return spot;
        }
        return probe.visible(last);
    }

    private static boolean stable(AbstractPlayableSprite actor) {
        return !actor.getAir() && !actor.getDead() && !actor.isHidden() && !actor.isHurt()
                && !actor.isOnObject() && !actor.isControlLocked() && !actor.isObjectControlled()
                && !actor.isDrowningPreDeath() && !actor.getPinballMode()
                && !actor.getTailsCarryController().isCarryingMainCharacter()
                && actor.getGroundMode() == GroundMode.GROUND && Math.abs(actor.getAngle()) < 32;
    }

    /** A runner on a sprung platform may never supply a terrain pose. Look down on
     * the near side only, with a clear path at shoulder height and no intervening wall. */
    private static Spot besideRunner(CoopLandingProbe probe, AbstractPlayableSprite runner, int sign, int reach) {
        byte top = runner.getTopSolidBit(), side = runner.getLrbSolidBit();
        int shoulder = runner.getCentreY() - runner.getYRadius() / 2;
        for (int distance = 4; distance <= reach; distance += 4) {
            int x = runner.getCentreX() - distance * sign;
            var wall = ObjectTerrainUtils.checkPlayerFloorDistWithFlipAwareAngle(x, shoulder, side, top != 0x0c);
            if (wall.distance() <= 0) break;
            if (distance < 24 || distance % 8 != 0) continue;
            for (int y = shoulder; y <= shoulder + 88; y += 8) {
                var floor = ObjectTerrainUtils.checkPlayerFloorDistWithFlipAwareAngle(x, y, top, top != 0x0c);
                if (!floor.foundSurface()) continue;
                var point = new Support(x, y + floor.distance(), top, side,
                        runner.isLoopLowPlane(), runner.isHighPriority());
                var result = probe.visible(point);
                // At a distance accept only the runner's floor height, with no
                // inherited momentum. A different tier may bypass the route.
                if (result != null) {
                    if (distance <= 88) return result;
                    if (Math.abs(point.feet() - runner.getCentreY() - runner.getYRadius()) <= 16) {
                        return new Spot(point, result.y(), result.angle(), (short) 0);
                    }
                }
                break;
            }
        }
        return null;
    }
}
