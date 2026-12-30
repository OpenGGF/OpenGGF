package mansion;

/** Positions relative to the left jamb. The outer bays are scenery on wider displays. */
enum Room {
    HALL("hall", 0, 1, 220, 0,  96, 92),
    CLOAK("cloak", 1, 3, 115, 348, 215, 115),
    TEA("parlour", 3, 5, 230, 343, 118, 121),
    DINING("banquet", 5, 7, 240, 240, 301, 100);

    final String id;
    final int first, end, firstX, secondX, secretX, secretY;

    Room(String id, int first, int end, int firstX, int secondX, int secretX, int secretY) {
        this.id = id;
        this.first = first;
        this.end = end;
        this.firstX = firstX;
        this.secondX = secondX;
        this.secretX = secretX;
        this.secretY = secretY;
    }

    int hidingPlace(int step) {
        return step == first ? firstX : secondX;
    }

    Tug.Guest guest(int step) {
        return switch (this) {
            case HALL -> Tug.Guest.PORTER;
            case CLOAK -> step == first ? Tug.Guest.SCARF : Tug.Guest.PORTER;
            case TEA -> step == first ? Tug.Guest.PORTER : Tug.Guest.SCARF;
            case DINING -> Tug.Guest.SERVICE;
        };
    }
}
