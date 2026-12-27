package com.openggf.game.internal;

import java.util.List;
import java.util.Set;

/**
 * Pieces of a game's own levels that also work somewhere else, for the level editor to offer. A
 * game only says where they are; what they are made of is read from the player's ROM.
 */
public interface ReadyMadePieces {
    /** What a piece is; the editor finds the words for it. */
    enum Kind { LOOP, HILL, SLOPE, DIP, RAMP, LEDGE, ISLAND, BRIDGE, PLATFORMS, WATERFALL, TUNNEL, CORKSCREW, DRUM, TEMPLE, RINGS }

    /** A rectangle of blocks in the foreground of one act of the zone that was asked for. */
    record Place(Kind kind, int act, int x, int y, int width, int height) { }

    /** Pieces drawn with the art this act loads, best first; empty when it has none worth offering. */
    List<Place> places(int zone, int act);

    /**
     * Chunks of this act that make the best ground where others would fit just as well; usually none,
     * because the editor finds out by itself what an act builds its ground from.
     */
    default Set<Integer> ground(int zone, int act) { return Set.of(); }
}
