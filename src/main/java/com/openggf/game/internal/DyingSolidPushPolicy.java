package com.openggf.game.internal;

/** Internal selection of the native full-solid rejection tail for a dying player. */
@FunctionalInterface
public interface DyingSolidPushPolicy {
    boolean clearsPushOnDyingSolidPass();

    default boolean checksFullSolidBoundsBeforeDyingRejection() {
        return false;
    }

    DyingSolidPushPolicy CHECK_FULL_SOLID_BOUNDS = new DyingSolidPushPolicy() {
        @Override public boolean clearsPushOnDyingSolidPass() { return false; }
        @Override public boolean checksFullSolidBoundsBeforeDyingRejection() { return true; }
    };
}
