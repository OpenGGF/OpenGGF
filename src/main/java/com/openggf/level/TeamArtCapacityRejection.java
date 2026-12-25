package com.openggf.level;

/** Expected admission failure carried through synchronous and resumable level-load cleanup. */
public final class TeamArtCapacityRejection extends IllegalArgumentException {
    private final int fittingSidekicks;

    TeamArtCapacityRejection(String detail, int fittingSidekicks) {
        super("Selected team exceeds character art capacity: " + detail);
        this.fittingSidekicks = fittingSidekicks;
    }

    /**
     * The largest number of the team's leading sidekicks that, with its main character,
     * fits every launch limit; -1 when the main character alone does not fit.
     */
    public int fittingSidekicks() {
        return fittingSidekicks;
    }
}
