package com.openggf.sprites.playable;

import com.openggf.sprites.animation.ScriptedVelocityAnimationProfile;
import com.openggf.sprites.render.PlayerResidentBanks;

/**
 * Draws a charging Spin Dash as a ball for art that has no Spin Dash frames of its own, such as
 * Sonic 1's Sonic given another game's charge move. This is presentation only: the animation byte
 * and mapping frame, which touch boxes and solid objects read, keep their gameplay values.
 */
final class ChargePose {
    private ChargePose() { }

    /** The roll frame to draw this tick, or -1 to draw the published mapping frame. */
    static int frame(AbstractPlayableSprite sprite) {
        // Only Sonic's own drawing asks for this pose; other bodies must queue the tiles they draw.
        if (sprite.getClass() != Sonic.class || !sprite.getSpindash() || sprite.getRolling()
                || sprite.getAir() || sprite.isHurt()
                || sprite.getDead() || sprite.isObjectMappingFrameControl()
                || !(sprite.getAnimationProfile() instanceof ScriptedVelocityAnimationProfile profile)) {
            return -1;
        }
        // A sheet without the pose names none, or borrows Duck when it is donated to another game.
        int charge = profile.getSpindashAnimId();
        if (charge >= 0 && charge != profile.getDuckAnimId()) return -1;
        var scripts = sprite.getAnimationSet();
        var level = sprite.currentLevelManagerIfAvailable();
        if (scripts == null || level == null) return -1;
        // The full-speed roll advances one frame per tick (SonAni_Roll2, s1disasm/_anim/Sonic.asm:163-166).
        var roll = scripts.getScript(profile.getRoll2AnimId());
        if (roll == null) roll = scripts.getScript(profile.getRollAnimId());
        if (roll == null || roll.frames().isEmpty()) return -1;
        return roll.frames().get(Math.floorMod(level.getFrameCounter(), roll.frames().size()));
    }

    /** Roll frames are drawn about the shorter ball's centre; a charging player keeps the standing one. */
    static int yOffset(AbstractPlayableSprite sprite, int frame) {
        // Queued tiles can leave the previous standing pose on screen for the first tick.
        if (frame < 0 || PlayerResidentBanks.displayedFrame(sprite.getSpriteRenderer(), frame)
                == sprite.getMappingFrame()) return 0;
        int drop = Math.max(0, sprite.getYRadius() - sprite.getRollYRadius());
        var state = sprite.currentGameState();
        return state != null && state.isReverseGravityActive() ? -drop : drop;
    }
}
