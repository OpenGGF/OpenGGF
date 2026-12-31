package mansion;

import static mansion.RoomProps.Kind.*;

/** A memory game with an unlimited look, a single change and no timer.
 * Objects are dealt without replacement. No room can contain two hats
 * of nearly the same colour, or require an answer by colour alone. */
final class HideAndSeek {
    enum Beat { LOOK, DARK, FIND, AGAIN, FOUND }
    private static final RoomProps.Kind[] DECK = {
            BOOK, RED_HAT, POT, CAKE, COG, QUILL, VASE, ROSES, BELL, BRUSH, SOCK, SPANNER };
    private final RoomProps.Kind[] pool = DECK.clone();
    static final int BLINK = 44;
    Room room = Room.HALL;
    Beat beat = Beat.LOOK;
    int round, ticks, target, wrong, selected;
    int foot, facing, stride;
    private int sequence;

    void begin(Room room, int shuffle) {
        this.room = room;
        sequence = (1 + room.ordinal() * 1031 + shuffle * 59) | 1;
        round = 0;
        setUp();
    }

    private int choose(int n) {
        sequence ^= sequence << 13;
        sequence ^= sequence >>> 17;
        sequence ^= sequence << 5;
        return (sequence >>> 1) % n;
    }

    private void setUp() {
        ticks = wrong = stride = 0;
        selected = (places() - 1) / 2;
        foot = position(selected) * 8;
        facing = 1;
        beat = Beat.LOOK;
        System.arraycopy(DECK, 0, pool, 0, DECK.length);
        for (int i = 0; i <= places(); i++) {
            int j = i + choose(pool.length - i);
            var next = pool[j];
            pool[j] = pool[i];
            pool[i] = next;
        }
        target = choose(places());
    }

    int places() { return 4 + round; }
    int position(int i) { return 2 * i + 1 - places(); }
    boolean missed(int i) { return (wrong & 1 << i) != 0; }
    boolean changed() { return beat != Beat.LOOK && (beat != Beat.DARK || ticks >= BLINK / 2); }

    RoomProps.Kind item(int n) { return pool[n == target && changed() ? places() : n]; }
    RoomProps.Kind original() { return pool[target]; }

    void point(int i) {
        if (beat == Beat.FIND && !missed(i)) selected = i;
    }

    /** Return a sound, or -1 to go back to the cabinet. */
    int step(Games games, int direction, boolean action) {
        ticks++;
        int delta = Math.clamp(position(selected) * 8 - foot, -2, 2);
        if (delta != 0) {
            facing = Integer.signum(delta);
            foot += delta;
            stride += Math.abs(delta);
        }
        switch (beat) {
            case LOOK -> {
                if (action) {
                    beat = Beat.DARK;
                    ticks = 0;
                    return House.DOOR;
                }
            }
            case DARK -> {
                if (ticks == BLINK / 2) return House.BUBBLE;
                if (ticks >= BLINK) {
                    beat = Beat.FIND;
                    ticks = 0;
                    return House.CLICK;
                }
            }
            case FIND -> {
                if (direction != 0) {
                    do selected = Math.floorMod(selected + direction, places()); while (missed(selected));
                    return House.CLICK;
                }
                if (action) {
                    ticks = 0;
                    if (selected == target) {
                        beat = Beat.FOUND;
                        games.found(room, round, wrong == 0);
                        return House.RING;
                    }
                    wrong |= 1 << selected;
                    beat = Beat.AGAIN;
                    return House.BUBBLE;
                }
            }
            case AGAIN -> {
                if (ticks >= 38) {
                    do selected = (selected + 1) % places(); while (missed(selected));
                    beat = Beat.FIND;
                    ticks = 0;
                }
            }
            case FOUND -> {
                if (ticks >= 16 && action) {
                    if (round == 2) return -1;
                    round++;
                    setUp();
                    return House.PAGE;
                }
            }
        }
        return 0;
    }
}
