package com.openggf.game.sonic2;

import com.openggf.game.internal.ReadyMadePieces;

import java.util.List;
import java.util.Set;

import static com.openggf.game.internal.ReadyMadePieces.Kind.*;

/** Where the good pieces of this game's levels are. */
final class Sonic2ReadyMadePieces implements ReadyMadePieces {
    static final Sonic2ReadyMadePieces INSTANCE = new Sonic2ReadyMadePieces();

    private Sonic2ReadyMadePieces() { }

    /** All acts of a zone share their art, so the pieces of its first act fit each of them. */
    @Override public List<Place> places(int zone, int act) {
        return switch (zone) {
            // Emerald Hill
            case 0 -> List.of(first(LOOP, 30, 3, 5, 3), first(CORKSCREW, 35, 4, 5, 2), first(BRIDGE, 10, 4, 3, 2), first(HILL, 29, 6, 5, 2),
                    first(RAMP, 26, 3, 5, 3), first(ISLAND, 45, 2, 2, 3), first(RINGS, 41, 3, 1, 1));
            // Chemical Plant
            case 1 -> List.of(first(CORKSCREW, 6, 3, 11, 3), first(SLOPE, 18, 3, 3, 2));
            // Aquatic Ruin
            case 2 -> List.of(first(LOOP, 64, 4, 4, 3), first(HILL, 58, 4, 5, 3));
            // Casino Night
            case 3 -> List.of(first(SLOPE, 26, 4, 4, 2));
            // Hill Top
            case 4 -> List.of(first(TUNNEL, 19, 6, 5, 4), first(HILL, 7, 8, 3, 2), first(ISLAND, 12, 5, 2, 2));
            // Mystic Cave
            case 5 -> List.of(first(DIP, 5, 12, 6, 2));
            // Oil Ocean
            case 6 -> List.of(first(SLOPE, 28, 9, 6, 2), first(DIP, 38, 8, 5, 2));
            // Metropolis
            case 7 -> List.of(first(DRUM, 7, 4, 5, 2));
            default -> List.of();
        };
    }

    private static Place first(Kind kind, int x, int y, int width, int height) { return new Place(kind, 0, x, y, width, height); }

    @Override public Set<Integer> ground(int zone, int act) {
        return switch (zone) {
            // Emerald Hill: the pattern of the first act in the second one too
            case 0 -> Set.of(194);
            // Chemical Plant: plates below the warning stripes
            case 1 -> Set.of(60);
            default -> Set.of();
        };
    }
}
