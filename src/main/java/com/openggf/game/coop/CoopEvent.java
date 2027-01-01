package com.openggf.game.coop;

/** Applied at the boundary before simulation on the indicated session pass. A pause advances no world ticks. */
public record CoopEvent(long pass, Kind kind, int seat) {
    public enum Kind { PAUSE, DISCONNECTED, RESUME, LEAVE, END }
}
