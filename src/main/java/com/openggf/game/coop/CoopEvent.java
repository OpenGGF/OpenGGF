package com.openggf.game.coop;

/** Applied at the boundary after the indicated accepted tick. A pause advances no world ticks. */
public record CoopEvent(long tick, Kind kind, int seat) {
    public enum Kind { PAUSE, DISCONNECTED, RESUME, LEAVE, END }
}
