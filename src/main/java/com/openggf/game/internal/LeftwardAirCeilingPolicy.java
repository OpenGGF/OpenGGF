package com.openggf.game.internal;

/** Ceiling depth at which a leftward air check redirects to the right wall. */
public record LeftwardAirCeilingPolicy(int rightWallFallbackDepth) {
}
