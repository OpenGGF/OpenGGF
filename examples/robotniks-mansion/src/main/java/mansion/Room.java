package mansion;

/** Positions relative to the left jamb. The outer bays are scenery on wider displays. */
enum Room {
    HALL("hall", 0, 1, 220, 0,  96, 92, 122, 269, 78),
    CLOAK("cloak", 1, 3, 115, 348, 215, 115, 339, 161, 76),
    TEA("parlour", 3, 5, 230, 343, 118, 121, 234, 293, 60),
    DINING("banquet", 5, 7, 240, 240, 301, 100, 357, 201, 81);

    final String id;
    final int first, end, firstX, secondX, secretX, secretY, moon, lamp, lampY;

    Room(String id, int first, int end, int firstX, int secondX, int secretX, int secretY,
         int moon, int lamp, int lampY) {
        this.id = id;
        this.first = first;
        this.end = end;
        this.firstX = firstX;
        this.secondX = secondX;
        this.secretX = secretX;
        this.secretY = secretY;
        this.moon = moon;
        this.lamp = lamp;
        this.lampY = lampY;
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
