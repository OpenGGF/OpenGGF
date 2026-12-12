package com.openggf.sprites.animation;

/**
 * Immutable velocity-animation threshold edit in native signed 8.8 speed units.
 */
@com.openggf.game.ModApi
public record VelocityAnimationEdit(int runSpeedThreshold) {
    public VelocityAnimationEdit {
        if (runSpeedThreshold < 0) {
            throw new IllegalArgumentException("runSpeedThreshold must be >= 0, got " + runSpeedThreshold);
        }
    }
}
