package com.openggf.game.coop;

import com.openggf.camera.Camera;
import com.openggf.game.coop.CoopLanding.Spot;
import com.openggf.game.coop.CoopLanding.Support;
import com.openggf.level.LevelManager;
import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.level.objects.SolidObjectProvider;
import com.openggf.level.objects.TouchCategory;
import com.openggf.physics.ObjectTerrainUtils;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.List;

/** One release attempt, with the same live object contacts for every candidate on this tick. */
final class CoopLandingProbe {
    private final LevelManager level;
    private final Camera camera;
    private final AbstractPlayableSprite runner;
    private final AbstractPlayableSprite returning;
    private List<ObjectManagerInternalAccess.TouchBoxView> touches;

    CoopLandingProbe(LevelManager level, Camera camera, AbstractPlayableSprite runner, AbstractPlayableSprite returning) {
        this.level = level;
        this.camera = camera;
        this.runner = runner;
        this.returning = returning;
    }

    // A living player proves there is support here, even on a moving ride.
    // Release in air so the next ordinary pass has to acquire its own contact.
    Spot shareFooting() {
        if (runner.getAir() || runner.isHidden() || runner.getDead() || runner.isHurt()
                || runner.isObjectControlled() || runner.isControlLocked() || runner.isDrowningPreDeath()
                || runner.getTailsCarryController().isCarryingMainCharacter()
                || camera.getFrozen() || level.isLevelInactiveForTransition()) return null;
        if (!runner.getRolling()) {
            var standing = fitAtSupport(false);
            if (standing != null) return standing;
        }
        return fitAtSupport(true);
    }

    private Spot fitAtSupport(boolean rolling) {
        int w = rolling ? returning.getPhysicsProfile().rollXRadius() : returning.getStandXRadius();
        int h = rolling ? returning.getRollYRadius() : returning.getStandYRadius();
        int sign = runner.currentGameState().isReverseGravityActive() ? -1 : 1;
        int x = runner.getCentreX(), supportY = runner.getCentreY() + sign * runner.getYRadius();
        int y = supportY - sign * h;
        int sx = x - camera.getX(), sy = CoopCamera.relativeY(camera, y, camera.getY());
        if (sx < w || sx >= camera.getWidth() - w || sy < h || sy >= camera.getHeight() - h) return null;
        byte side = runner.getLrbSolidBit(), top = runner.getTopSolidBit();
        // Use the arriving body's dimensions, in both directions under either gravity.
        for (int at = x - w; ; at = Math.min(at + 4, x + w)) {
            for (int row = y - h + 1; ; row = Math.min(row + 8, y + h - 1)) {
                var inside = ObjectTerrainUtils.checkPlayerFloorDistWithFlipAwareAngle(at, row, side, top != 0x0c);
                if (inside.distance() < 0) return null;
                if (row == y + h - 1) break;
            }
            if (at == x + w) break;
        }
        var objects = level.getObjectManager();
        if (objects == null) return null;
        var ride = objects.getRidingObject(runner);
        for (var box : ObjectManagerInternalAccess.liveTouchBoxes(objects, runner)) {
            if (box.object() == ride && box.category() != TouchCategory.HURT) continue;
            if (Math.abs(box.x() - x) <= w + box.widthRadius() + 6
                    && Math.abs(box.y() - y) <= h + box.heightRadius() + 6) return null;
        }
        // Keep the same exclusion around nearby solids (doors and crushers).
        if (blocked(x - w, x + w, y, h, ride)) return null;
        var support = new Support(x, supportY, top, side, runner.isLoopLowPlane(), runner.isHighPriority());
        return new Spot(support, y, runner.getAngle(), (short) 0, rolling);
    }

    Spot visible(Support point) { return check(point, true); }

    Spot check(Support point, boolean requireVisible) {
        return check(point, requireVisible, false);
    }

    // When the runner is pushing against a wall, a stationary arrival on
    // their exact footprint needs the full body clear but no launch runway.
    // Retain the enlarged clearance for all live contacts and solid objects.
    Spot standing(Support point) { return standing(point, true); }
    Spot standing(Support point, boolean visible) { return check(point, visible, true); }

    private Spot check(Support point, boolean requireVisible, boolean stationary) {
        int x = point.x(), feet = point.feet();
        int w = returning.getStandXRadius(), h = returning.getStandYRadius();
        int sx = x - camera.getX();
        int sy = CoopCamera.relativeY(camera, feet - h, camera.getY());
        if (requireVisible && (sx < w + 16 || sx > camera.getWidth() - w - 16
                || sy < h + 8 || sy > camera.getHeight() - h - 8)) return null;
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
        int far = stationary ? x + w : right;
        for (int at = stationary ? x - w : left; ; at = Math.min(at + 4, far)) {
            for (int row = y - h; row <= y + h - 4; row += 8) {
                var inside = ObjectTerrainUtils.checkPlayerFloorDistWithFlipAwareAngle(at, row, side, secondary);
                if (inside.distance() <= 0) return null;
            }
            if (at == far) break;
        }
        var objects = level.getObjectManager();
        if (objects == null) return null;
        short speed = (short) Math.clamp((int) runner.getXSpeed(), -0xc00, 0xc00);
        if (touches == null) touches = ObjectManagerInternalAccess.liveTouchBoxes(objects, runner);
        for (var box : touches) {
            if (Math.abs(box.y() - y) > h + box.heightRadius() + 6) continue;
            if (box.x() + box.widthRadius() >= left - 6 && box.x() - box.widthRadius() <= right + 6) return null;
            // A safe landing can still launch a returning player straight into
            // the enemy their friend ran through while invincible. Let them
            // accelerate from rest if less than a quarter second separates them.
            if (box.category() != TouchCategory.SPECIAL && speed != 0) {
                int clearance = (box.x() - x) * Integer.signum(speed) - w - box.widthRadius();
                // The held direction applies again on the very next tick.
                // Sum v + a, v + 2a ... in 8.8 before rounding to pixels.
                int ticks = 15;
                int travel = Math.abs(speed) * ticks + Math.max(0, returning.getEffectiveRunAccel())
                        * ticks * (ticks + 1) / 2;
                if (clearance >= 0 && clearance <= 8 + Math.ceilDiv(travel, 256)) speed = 0;
            }
        }
        if (blocked(left, right, y, h, null)) return null;
        // In an arena the nearest proven floor can be across the entire room.
        if (stationary || runner.currentGameState().isBossFightActive()) speed = 0;
        return new Spot(point, y, angle, speed);
    }

    private boolean blocked(int left, int right, int y, int h, com.openggf.level.objects.ObjectInstance ride) {
        for (var object : level.getObjectManager().getActiveObjects()) {
            if (object == ride || !(object instanceof SolidObjectProvider solid) || object.isDestroyed()) continue;
            var bounds = solid.getSolidParams();
            if (bounds == null) continue;
            int ox = object.getX() + bounds.offsetX(), oy = object.getY() + bounds.offsetY();
            if (ox + bounds.halfWidth() >= left - 6 && ox - bounds.halfWidth() <= right + 6
                    && Math.abs(oy - y) <= h + Math.max(bounds.airHalfHeight(), bounds.groundHalfHeight()) + 6) {
                return true;
            }
        }
        return false;
    }
}
