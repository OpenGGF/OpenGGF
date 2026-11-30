package com.openggf.level;

/** Expected admission failure carried through synchronous and resumable level-load cleanup. */
public final class TeamArtCapacityRejection extends IllegalArgumentException {
    TeamArtCapacityRejection(String detail) {
        super("Selected team exceeds character art capacity: " + detail);
    }
}
