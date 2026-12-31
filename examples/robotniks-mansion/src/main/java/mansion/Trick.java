package mansion;

import static mansion.Tug.Guest.*;

/** A contraption under the rug. A volley can spring one only after
 * the player has stepped clear. Pip's early flash needs no scenery. */
enum Trick {
    NONE, UMBRELLA, LID, BOOK, NOTES, SUDS, VALVE, BELL;

    static Trick in(Room r, Tug.Guest g) {
        return switch (r) {
            case CLOAK -> g == SCARF ? UMBRELLA : NONE;
            case DINING -> LID;
            case LIBRARY -> g == FOLIO ? BOOK : NONE;
            case MUSIC -> NOTES;
            case LAUNDRY -> g == MIRROR ? SUDS : NONE;
            case BOILER -> g == STOKER ? VALVE : NONE;
            case TOWER -> BELL;
            default -> NONE;
        };
    }

    boolean ready(Tug t) {
        return this != NONE && !t.obstacle() && !t.trick && (this == BELL ? t.hits == 0 : t.hits == 1);
    }
}
