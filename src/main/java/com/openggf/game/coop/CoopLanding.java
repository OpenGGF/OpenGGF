package com.openggf.game.coop;

import com.openggf.camera.Camera;
import com.openggf.game.GroundMode;
import com.openggf.level.LevelManager;
import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.level.objects.SolidObjectProvider;
import com.openggf.physics.ObjectTerrainUtils;
import com.openggf.sprites.playable.AbstractPlayableSprite;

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
    record Spot(Support support, int y, byte angle) { }
    private java.util.List<Support> trail = java.util.List.of();

    java.util.List<Support> capture() { return trail; }
    void restore(java.util.List<Support> previous) { trail = previous; }

    Support recoveryTarget(Camera camera) {
        for (var point : trail) {
            if (point.x() >= camera.getMinX() + 16 && point.x() <= camera.getMaxX() + 296
                    && point.feet() >= camera.getMinY() && point.feet() < camera.getMaxY() + camera.getHeight()) {
                return point;
            }
        }
        return null;
    }

    void observe(AbstractPlayableSprite runner) {
        if (!stable(runner) || runner.currentGameState().isReverseGravityActive()) return;
        var sample = new Support(runner.getCentreX(), runner.getCentreY() + runner.getYRadius(),
                runner.getTopSolidBit(), runner.getLrbSolidBit(), runner.isLoopLowPlane(), runner.isHighPriority());
        if (!trail.isEmpty()) {
            var last = trail.getFirst();
            int dx = Math.abs(sample.x() - last.x()), dy = Math.abs(sample.feet() - last.feet());
            if (!last.samePlane(runner) || dx > 128 || dy > 80) trail = java.util.List.of();
            else if (dx < 6 && dy < 6) return;
        }
        var next = new java.util.ArrayList<Support>(16);
        next.add(sample);
        next.addAll(trail.subList(0, Math.min(15, trail.size())));
        trail = java.util.List.copyOf(next);
    }

    Spot find(LevelManager level, Camera camera, AbstractPlayableSprite runner,
              AbstractPlayableSprite returning, boolean stranded) {
        if (camera.getFrozen() || level.isLevelInactiveForTransition()
                || runner.currentGameState().isReverseGravityActive()) return null;
        if (!stranded && (runner.isObjectControlled() || runner.isControlLocked() || runner.isHurt()
                || runner.isInWater() || runner.isDrowningPreDeath())) return null;
        int sign = runner.getDirection() == com.openggf.physics.Direction.LEFT ? -1 : 1;
        for (var point : trail) {
            int gap = (runner.getCentreX() - point.x()) * sign;
            if (!point.samePlane(runner) || !stranded && (gap < 16 || gap > 80
                    || Math.abs(runner.getCentreY() - point.feet()) > 104)) continue;
            var spot = probe(level, camera, runner, returning, point);
            if (spot != null) return spot;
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
            var spot = probe(level, camera, runner, returning, point);
            if (spot != null) return spot;
        }
        return probe(level, camera, runner, returning, last);
    }

    private static boolean stable(AbstractPlayableSprite actor) {
        return !actor.getAir() && !actor.getDead() && !actor.isHidden() && !actor.isHurt()
                && !actor.isOnObject() && !actor.isControlLocked() && !actor.isObjectControlled()
                && !actor.isInWater() && !actor.isDrowningPreDeath() && !actor.getPinballMode()
                && !actor.getTailsCarryController().isCarryingMainCharacter()
                && actor.getGroundMode() == GroundMode.GROUND && Math.abs(actor.getAngle()) < 32;
    }

    private static Spot probe(LevelManager level, Camera camera, AbstractPlayableSprite runner,
                              AbstractPlayableSprite returning, Support point) {
        int x = point.x(), feet = point.feet();
        int w = returning.getStandXRadius(), h = returning.getStandYRadius();
        int sx = x - camera.getX();
        int sy = CoopCamera.relativeY(camera, feet - h, camera.getY());
        if (sx < w + 16 || sx > camera.getWidth() - w - 16
                || sy < h + 8 || sy > camera.getHeight() - h - 8) return null;
        // A wide picture of a locked room includes space beyond its playable walls.
        if (x < camera.getMinX() + 16 || x > camera.getMaxX() + 296) return null;
        int top = point.top(), side = point.side();
        boolean secondary = top != 0x0c;
        int shift = Integer.MAX_VALUE;
        byte angle = 0;
        for (int at : new int[]{x - w, x, x + w}) {
            var floor = ObjectTerrainUtils.checkPlayerFloorDistWithFlipAwareAngle(at, feet, top, secondary);
            if (!floor.foundSurface() || Math.abs(floor.distance()) > 8 || Math.abs(floor.angle()) > 18) return null;
            if (floor.distance() < shift) {
                shift = floor.distance();
                angle = floor.angle();
            }
        }
        int y = feet + shift - h;
        for (int at : new int[]{x - w, x, x + w}) {
            if (ObjectTerrainUtils.checkPlayerCeilingDistWithFlipAwareAngle(at, y, h, side, secondary)
                    .distance() < 3) return null;
        }
        // Reject any solid above the accepted floor, including a step in the next few pixels
        // of travel. Use the player's collision path, not an object's default foreground bit.
        int margin = Math.clamp(Math.abs(runner.getXSpeed()) >> 7, 4, 20);
        int left = x - w - (runner.getXSpeed() <= 0 ? margin : 2);
        int right = x + w + (runner.getXSpeed() >= 0 ? margin : 2);
        for (int at = left; at <= right; at += 4) {
            for (int row = y - h; row <= y + h - 4; row += 8) {
                var inside = ObjectTerrainUtils.checkPlayerFloorDistWithFlipAwareAngle(at, row, side, secondary);
                if (inside.distance() <= 0) return null;
            }
        }
        var objects = level.getObjectManager();
        if (objects == null) return null;
        for (var box : ObjectManagerInternalAccess.liveTouchBoxes(objects, runner)) {
            if (box.x() + box.widthRadius() >= left - 6 && box.x() - box.widthRadius() <= right + 6
                    && Math.abs(box.y() - y) <= h + box.heightRadius() + 6) return null;
        }
        for (var object : objects.getActiveObjects()) {
            if (!(object instanceof SolidObjectProvider solid) || object.isDestroyed()) continue;
            var bounds = solid.getSolidParams();
            if (bounds == null) continue;
            int ox = object.getX() + bounds.offsetX(), oy = object.getY() + bounds.offsetY();
            if (ox + bounds.halfWidth() >= left - 6 && ox - bounds.halfWidth() <= right + 6
                    && Math.abs(oy - y) <= h + Math.max(bounds.airHalfHeight(), bounds.groundHalfHeight()) + 6) {
                return null;
            }
        }
        return new Spot(point, y, angle);
    }
}
