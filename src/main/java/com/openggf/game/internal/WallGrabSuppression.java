package com.openggf.game.internal;

/** A live level event can temporarily prevent wall grabs and release existing climbs. */
@FunctionalInterface
public interface WallGrabSuppression {
    boolean isSuppressed();
}
