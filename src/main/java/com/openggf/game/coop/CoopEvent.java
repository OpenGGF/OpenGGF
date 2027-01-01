package com.openggf.game.coop;

/** Menu commands precede their session pass. Recovery events are deterministic
 * outcomes of the indicated world tick, after all objects have run (seat -1). */
public record CoopEvent(long pass, Kind kind, int seat, long order) {
    /** Simulation outcomes belong to their tick and have no menu sequence. */
    public CoopEvent(long pass, Kind kind, int seat) { this(pass, kind, seat, 0); }
    public enum Kind { PAUSE, DISCONNECTED, RESUME, LEAVE, END, TEAM_WIPE, FREE_RESTART }
}
