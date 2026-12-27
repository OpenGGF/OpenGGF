package com.openggf.game.sonic3k;

import com.openggf.game.internal.ReadyMadePieces;

import java.util.List;
import java.util.Set;

import static com.openggf.game.internal.ReadyMadePieces.Kind.*;

/** Where the good pieces of this game's levels are. */
final class Sonic3kReadyMadePieces implements ReadyMadePieces {
    static final Sonic3kReadyMadePieces INSTANCE = new Sonic3kReadyMadePieces();

    private Sonic3kReadyMadePieces() { }

    /** The two acts of a zone are drawn with different art, so each has its own pieces. */
    @Override public List<Place> places(int zone, int act) {
        return switch (zone * 2 + act) {
            // Angel Island
            case 0 -> List.of(new Place(LOOP, 0, 81, 4, 4, 3), new Place(SLOPE, 0, 78, 6, 2, 2), new Place(DIP, 0, 77, 8, 3, 3));
            case 1 -> List.of(new Place(LOOP, 1, 64, 13, 6, 3), new Place(SLOPE, 1, 31, 6, 3, 2), new Place(ISLAND, 1, 59, 8, 2, 1));
            // Hydrocity
            case 2 -> List.of(new Place(DIP, 0, 8, 7, 8, 3), new Place(SLOPE, 0, 24, 4, 5, 3), new Place(WATERFALL, 0, 27, 8, 6, 5), new Place(RINGS, 0, 34, 0, 1, 1));
            // Marble Garden
            case 4 -> List.of(new Place(ISLAND, 0, 18, 18, 5, 2), new Place(ISLAND, 0, 10, 13, 3, 2));
            // Carnival Night
            case 6 -> List.of(new Place(SLOPE, 0, 12, 13, 6, 3), new Place(BRIDGE, 0, 17, 14, 6, 2));
            // Launch Base
            case 12 -> List.of(new Place(RAMP, 0, 15, 11, 6, 3), new Place(HILL, 0, 22, 7, 3, 2));
            // Mushroom Hill
            case 14 -> List.of(new Place(HILL, 0, 14, 11, 4, 4), new Place(ISLAND, 0, 15, 9, 2, 2));
            default -> List.of();
        };
    }

    @Override public Set<Integer> ground(int zone, int act) {
        return switch (zone * 2 + act) {
            // Angel Island 2: grass with the dark edge of the bark below it
            case 1 -> Set.of(209);
            // Sandopolis 1: sand like in the second act
            case 16 -> Set.of(11);
            // Sky Sanctuary 2: the light stone
            case 21 -> Set.of(85);
            // Desert Palace: dark inside, below the golden roofs
            case 32, 33 -> Set.of(23);
            default -> Set.of();
        };
    }
}
