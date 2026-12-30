package mansion;

import static mansion.Tug.Guest.*;

/** Positions relative to the left jamb. The outer bays are scenery on wider displays. */
enum Room {
    HALL   ("hall",      0,  1, 0, 220,   0,  96,  92, 122, 269,  78),
    CLOAK  ("cloak",     1,  3, 0, 115, 348, 215, 115, 339, 161,  76),
    TEA    ("parlour",   3,  5, 0, 230, 343, 118, 121, 234, 293,  60),
    DINING ("banquet",   5,  7, 1, 240, 240, 301, 100, 357, 201,  81),
    GALLERY("gallery",   7,  9, 1, 247, 127, 351, 103, 127, 300,  61),
    LIBRARY("library",   9, 11, 1, 118, 352, 178, 115, 240, 187,  94),
    MUSIC  ("music",    11, 12, 2, 240,   0, 106,  88, 114,  87,  80),
    LAUNDRY("laundry",  12, 14, 2, 362, 185, 240, 112, 240, 176,  87),
    BOILER ("boiler",   14, 16, 2, 238, 122, 354,  82, 122, 239, 133),
    TOWER  ("tower",    16, 18, 3, 240, 240, 365, 128, 333, 240,  86);

    final String id;
    final int first, end, gear, firstX, secondX, secretX, secretY, moon, lamp, lampY;

    Room(String id, int first, int end, int gear, int firstX, int secondX,
         int secretX, int secretY, int moon, int lamp, int lampY) {
        this.id = id;
        this.first = first;
        this.end = end;
        this.gear = gear;
        this.firstX = firstX;
        this.secondX = secondX;
        this.secretX = secretX;
        this.secretY = secretY;
        this.moon = moon;
        this.lamp = lamp;
        this.lampY = lampY;
    }

    int hidingPlace(int step) { return step == first + 1 && secondX != 0 ? secondX : firstX; }

    Tug.Guest guest(int step) {
        return switch (this) {
            case HALL -> PORTER;
            case CLOAK -> step == first ? SCARF : PORTER;
            case TEA -> step == first ? PORTER : SCARF;
            case DINING -> SERVICE;
            case GALLERY -> step == first ? FOLIO : SCARF;
            case LIBRARY -> step == first ? FOLIO : PORTER;
            case MUSIC -> DUET;
            case LAUNDRY -> step == first ? MIRROR : FOLIO;
            case BOILER -> step == first ? STOKER : MIRROR;
            case TOWER -> CLOCK;
        };
    }

    boolean boss() { return this == DINING || this == MUSIC || this == TOWER; }
}
