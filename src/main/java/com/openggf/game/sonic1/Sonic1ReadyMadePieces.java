package com.openggf.game.sonic1;

import com.openggf.game.internal.ReadyMadePieces;

import java.util.List;
import java.util.Set;

import static com.openggf.game.internal.ReadyMadePieces.Kind.*;

/** Where the good pieces of this game's levels are. */
final class Sonic1ReadyMadePieces implements ReadyMadePieces {
    static final Sonic1ReadyMadePieces INSTANCE = new Sonic1ReadyMadePieces();

    private Sonic1ReadyMadePieces() { }

    /** All acts of a zone share their art, so the pieces of its first act fit each of them. Loops need more than their blocks here. */
    @Override public List<Place> places(int zone, int act) {
        return switch (zone) {
            // Green Hill
            case 0 -> List.of(first(BRIDGE, 3, 3, 3, 1), first(HILL, 17, 1, 3, 2), first(DIP, 6, 3, 2, 1), first(WATERFALL, 9, 3, 3, 1),
                    first(LEDGE, 2, 3, 1, 1), first(RINGS, 31, 2, 1, 1));
            // Marble
            case 1 -> List.of(first(SLOPE, 14, 2, 1, 2), first(TEMPLE, 23, 2, 1, 1));
            // Spring Yard
            case 2 -> List.of(first(SLOPE, 14, 1, 3, 2), first(PLATFORMS, 17, 1, 2, 2));
            // Star Light
            case 4 -> List.of(first(DIP, 9, 2, 2, 1));
            default -> List.of();
        };
    }

    private static Place first(Kind kind, int x, int y, int width, int height) { return new Place(kind, 0, x, y, width, height); }

    @Override public Set<Integer> ground(int zone, int act) {
        // Labyrinth: light blocks around dark ones, instead of the same light ones everywhere.
        return zone == 3 ? Set.of(9, 10) : Set.of();
    }
}
