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
    private CoopLanding() { }

    record Spot(int x, int y, byte angle) { }

    static Spot find(LevelManager level, Camera camera, AbstractPlayableSprite runner,
                     AbstractPlayableSprite returning) {
        if (!stable(runner) || camera.getFrozen() || level.isLevelInactiveForTransition()) return null;
        // Stay close enough to see the same obstacle. Discard old samples on a teleport or layer change.
        for (int age = 3; age >= 0; age--) {
            int x = age == 0 ? runner.getCentreX() : runner.getCentreX(age);
            int y = age == 0 ? runner.getCentreY() : runner.getCentreY(age);
            if (Math.abs(x - runner.getCentreX()) > 36 || Math.abs(y - runner.getCentreY()) > 8) continue;
            var spot = probe(level, camera, runner, returning, x, y + runner.getYRadius());
            if (spot != null) return spot;
        }
        return null;
    }

    private static boolean stable(AbstractPlayableSprite actor) {
        return !actor.getAir() && !actor.getDead() && !actor.isHidden() && !actor.isHurt()
                && !actor.isOnObject() && !actor.isControlLocked() && !actor.isObjectControlled()
                && !actor.isInWater() && !actor.isDrowningPreDeath() && !actor.getPinballMode()
                && !actor.getTailsCarryController().isCarryingMainCharacter()
                && actor.getGroundMode() == GroundMode.GROUND && Math.abs(actor.getAngle()) <= 12;
    }

    private static Spot probe(LevelManager level, Camera camera, AbstractPlayableSprite runner,
                              AbstractPlayableSprite returning, int x, int feet) {
        int w = returning.getStandXRadius(), h = returning.getStandYRadius();
        int sx = x - camera.getX();
        int sy = CoopCamera.relativeY(camera, feet - h, camera.getY());
        if (sx < w + 16 || sx > camera.getWidth() - w - 16
                || sy < h + 8 || sy > camera.getHeight() - h - 8) return null;
        // A wide picture of a locked room includes space beyond its playable walls.
        if (x < camera.getMinX() + 16 || x > camera.getMaxX() + 296) return null;
        int top = runner.getTopSolidBit(), side = runner.getLrbSolidBit();
        boolean secondary = top != 0x0c;
        int shift = Integer.MAX_VALUE;
        byte angle = 0;
        for (int at : new int[]{x - w, x, x + w}) {
            var floor = ObjectTerrainUtils.checkPlayerFloorDistWithFlipAwareAngle(at, feet, top, secondary);
            if (!floor.foundSurface() || Math.abs(floor.distance()) > 4 || Math.abs(floor.angle()) > 12) return null;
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
        return new Spot(x, y, angle);
    }
}
