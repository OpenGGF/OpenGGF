package com.openggf.game.coop;

import com.openggf.camera.Camera;
import com.openggf.camera.CameraPresentationAccess;
import com.openggf.game.CanonicalAnimation;
import com.openggf.level.objects.HudProfileAccess;
import com.openggf.physics.Direction;
import com.openggf.sprites.animation.ScriptedVelocityAnimationProfile;
import com.openggf.sprites.managers.PlayableAnimationInternalAccess;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.render.PlayerResidentBanks.Pose;

/** One visual path for the real rolling body, its number and its short trailing glints. */
public final class CoopStreak {
    record Point(int x, int y) { }

    private CoopStreak() { }

    static boolean visible(CoopReturns.Return state) {
        // Death first sends the body out of view. Once the flight is due,
        // hold the final pose and explain any wait in the player counter.
        if (state.phase() == CoopReturns.Phase.LEFT) return false;
        return state.age() < 42 || state.flightTick() >= 0;
    }

    static Point at(Camera camera, CoopRoster roster, int slot, CoopReturns.Return state) {
        if (state.flightTick() < 0) {
            int age = state.age();
            return new Point(state.originX(), state.originY() - age * (24 - age) / 3);
        }
        var runner = roster.camera().subject();
        int duration = CoopReturns.FLIGHT_TICKS;
        int elapsed = Math.clamp(state.flightTick(), 0, duration);
        int remain = duration - elapsed;
        int sign = runner.getDirection() == Direction.LEFT ? -1 : 1;
        int targetX = runner.getCentreX() - camera.getXWithShake() - sign * (24 + 20 * slot);
        int targetY = CoopCamera.relativeY(camera, runner.getCentreY(), camera.getYWithShake()) - 16;
        int x = targetX + (state.originX() - targetX) * remain * remain / (duration * duration);
        int y = targetY + (state.originY() - targetY) * remain / duration
                - 160 * elapsed * remain / (duration * duration);
        x = Math.clamp(x, 17, camera.getWidth() - 18);
        // The counter and the actor use different render passes. Bend the
        // flight below the actual HUD anchor so neither obscures the number.
        int origin = HudProfileAccess.nativeOriginX(com.openggf.game.GameServices.graphics(),
                CameraPresentationAccess.width(camera)) - CameraPresentationAccess.inset(camera, camera.getXCopy());
        int clearance = Math.max(0, Math.max(origin - x, x - origin - 130));
        int top = Math.max(34, CoopHud.counterBottom(roster) + 34 - clearance);
        return new Point(x, Math.clamp(y, top, camera.getHeight() - 17));
    }

    // Request the same tiles we will draw, through the normal queued art owner.
    // Drawing an arbitrary mapping against the parked body's resident tiles would
    // show its last walking pose for the whole flight.
    static void prepare(AbstractPlayableSprite actor, AbstractPlayableSprite runner, CoopReturns.Return state) {
        var animation = actor.getAnimationManager();
        if (visible(state) && animation != null) {
            PlayableAnimationInternalAccess.observePresentationPose(animation, pose(actor, runner, state));
        }
    }

    private static Pose pose(AbstractPlayableSprite actor, AbstractPlayableSprite runner, CoopReturns.Return state) {
        var animations = actor.getAnimationSet();
        int frame = actor.getMappingFrame();
        if (animations != null) {
            boolean lost = state.flightTick() < 0;
            var script = animations.getScript(actor.resolveAnimationId(lost ? CanonicalAnimation.DEATH : CanonicalAnimation.ROLL));
            if (!lost && actor.getAnimationProfile() instanceof ScriptedVelocityAnimationProfile profile) {
                var fast = animations.getScript(profile.getRoll2AnimId());
                if (fast != null && !fast.frames().isEmpty()) script = fast;
            }
            if (script != null && !script.frames().isEmpty()) {
                int elapsed = Math.min(state.flightTick(), CoopReturns.FLIGHT_TICKS);
                int index = lost ? 0 : (elapsed / 3) % script.frames().size();
                frame = script.frames().get(index);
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
        if (!visible(state) || renderer == null || camera == null) return true;
        var runner = roster.camera().subject();
        var point = at(camera, roster, slot, state);
        var pose = pose(actor, runner, state);
        renderer.drawFrame(pose.frame(), camera.getXWithShake() + point.x(), camera.getYWithShake() + point.y(),
                pose.hFlip(), pose.vFlip());
        return true;
    }
}
