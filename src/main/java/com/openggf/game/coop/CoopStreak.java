package com.openggf.game.coop;

import com.openggf.camera.Camera;
import com.openggf.game.CanonicalAnimation;
import com.openggf.physics.Direction;
import com.openggf.sprites.animation.ScriptedVelocityAnimationProfile;
import com.openggf.sprites.managers.PlayableAnimationInternalAccess;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.render.PlayerResidentBanks.Pose;

/** One visual path for the real rolling body, its number and its short trailing glints. */
public final class CoopStreak {
    record Point(int x, int y) { }

    private CoopStreak() { }

    static Point at(Camera camera, AbstractPlayableSprite runner, int slot, CoopReturns.Return state) {
        int duration = CoopReturns.FLIGHT_TICKS;
        int elapsed = Math.clamp(state.flightTick(), 0, duration);
        int remain = duration - elapsed;
        int sign = runner.getDirection() == Direction.LEFT ? -1 : 1;
        int targetX = runner.getCentreX() - camera.getXWithShake() - sign * (24 + 20 * slot);
        int targetY = CoopCamera.relativeY(camera, runner.getCentreY(), camera.getYWithShake()) - 16;
        int x = targetX + (state.originX() - targetX) * remain * remain / (duration * duration);
        int y = targetY + (state.originY() - targetY) * remain / duration
                - 160 * elapsed * remain / (duration * duration);
        if (remain == 0) y += Math.abs((state.flightTick() + slot * 4) % 20 - 10) / 2;
        return new Point(Math.clamp(x, 17, camera.getWidth() - 18),
                Math.clamp(y, 34, camera.getHeight() - 17));
    }

    // Request the same tiles we will draw, through the normal queued art owner.
    // Drawing an arbitrary mapping against the parked body's resident tiles would
    // show its last walking pose for the whole flight.
    static void prepare(AbstractPlayableSprite actor, AbstractPlayableSprite runner, CoopReturns.Return state) {
        var animation = actor.getAnimationManager();
        if (state.flightTick() >= 0 && animation != null) {
            PlayableAnimationInternalAccess.observePresentationPose(animation, pose(actor, runner, state));
        }
    }

    private static Pose pose(AbstractPlayableSprite actor, AbstractPlayableSprite runner, CoopReturns.Return state) {
        var animations = actor.getAnimationSet();
        int frame = actor.getMappingFrame();
        if (animations != null) {
            var roll = animations.getScript(actor.resolveAnimationId(CanonicalAnimation.ROLL));
            if (actor.getAnimationProfile() instanceof ScriptedVelocityAnimationProfile profile) {
                var fast = animations.getScript(profile.getRoll2AnimId());
                if (fast != null && !fast.frames().isEmpty()) roll = fast;
            }
            if (roll != null && !roll.frames().isEmpty()) {
                frame = roll.frames().get((state.flightTick() / 3) % roll.frames().size());
            }
        }
        return new Pose(frame, runner.getDirection() == Direction.LEFT, false);
    }

    /** Render inside the player's ordinary sprite bucket, without changing the parked body or its animation. */
    public static boolean drawBody(CoopRoster roster, AbstractPlayableSprite actor) {
        int slot = roster.slotOf(actor);
        if (slot < 0 || roster.wipe()) return false;
        var state = roster.returns().at(slot);
        if (!state.away()) return false;
        var camera = actor.currentCamera();
        var renderer = actor.getSpriteRenderer();
        if (state.flightTick() < 0 || renderer == null || camera == null) return true;
        var runner = roster.camera().subject();
        var point = at(camera, runner, slot, state);
        var pose = pose(actor, runner, state);
        renderer.drawFrame(pose.frame(), camera.getXWithShake() + point.x(), camera.getYWithShake() + point.y(),
                pose.hFlip(), pose.vFlip());
        return true;
    }
}
