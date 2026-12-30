package mansion;

/**
 * One guest on the line. Positions are room pixels, time is in 60 Hz ticks.
 * Releasing the lamp both startles and latches, so one thumb stays on the pad.
 * The guest owns the rhythm. A held button cannot play the next beat.
 */
final class Tug {
    enum Guest { PORTER, SCARF, SERVICE }
    enum Phase { HIDDEN, PEEK, FLASH, PULL, CROSS, HEAVE, SLIP, SIP, POP, CAUGHT, ESCAPED }

    static final int SHORT_REACH = 116;
    static final int LONG_REACH = 172;
    static final int FIRST_PEEK = 16;
    static final int CLOSE = 54;
    static final int LATE = 94;
    static final int READY = 34;
    static final int FREEWHEEL = 6;
    static final int HEAVE = 19;
    static final int CROSS = 31;
    static final int SIP = 25;
    static final int POP = 66;

    Guest guest;
    Phase phase = Phase.HIDDEN;
    int age, home, side, sonic, x, y, startX, startY, reach;
    int hits, needed, misses, strain, grip, stun, beat;
    boolean lesson, close, gold, lid;
    private int lastLean, crossFrom;

    void hide(Guest kind, int hidingPlace, boolean gentle, boolean longHose, boolean covered) {
        guest = kind;
        home = x = hidingPlace;
        y = 123;
        lesson = gentle;
        reach = longHose ? LONG_REACH : SHORT_REACH;
        lid = covered;
        hits = misses = strain = stun = beat = grip = 0;
        close = gold = false;
        needed = lid ? 1 : switch (guest) {
            case PORTER -> 2;
            case SCARF -> 3;
            case SERVICE -> 4;
        };
        enter(Phase.HIDDEN);
    }

    boolean inReach(int player, int facing) {
        int distance = (home - player) * facing;
        // The serving trolley rolls away from a short horn. Its lid needs the extension.
        return distance >= -9 && distance <= reach && (!lid || reach == LONG_REACH);
    }

    boolean begin(int player, int facing) {
        if (phase != Phase.HIDDEN || !inReach(player, facing)) return false;
        sonic = player;
        side = home == player ? facing : Integer.signum(home - player);
        if (sonic + side * 92 < 16 || sonic + side * 92 > 464) side = -side;
        enter(Phase.PEEK);
        return true;
    }

    private void enter(Phase next) {
        phase = next;
        age = 0;
        crossFrom = sonic;
        startX = x;
        startY = y;
    }

    /** A scarf swings over Sonic's head on every heave. The chef fakes a second pull on the same side. */
    private boolean changesSide() {
        return guest == Guest.SCARF || guest == Guest.SERVICE && hits != 2;
    }

    int ready() {
        if (lesson && hits == 0) return READY + 12;
        return guest == Guest.SERVICE && !lid && hits == 2 ? READY - 10 : READY;
    }

    int window() {
        int regular = guest == Guest.SERVICE && !lid ? 36 : guest == Guest.SCARF && hits > 0 ? 44 : 48;
        return regular + (close ? 9 : 0);
    }

    boolean taut() {
        return phase == Phase.PULL && age >= ready();
    }

    boolean canHeave() {
        return taut() && grip >= 5 && lastLean > 0 && stun == 0;
    }

    int length() {
        return (lid ? 137 : 98) - Math.min(44, hits * 16);
    }

    int nozzle() {
        return sonic + side * (reach == LONG_REACH ? 44 : 34);
    }

    private void move(int dx) {
        // Leave enough space for a legible run of rope on either side after a crossover.
        sonic = Math.clamp(sonic + dx, side < 0 ? 113 : 32, side < 0 ? 448 : 367);
    }

    static int ease(int a, int b, int time, int total) {
        int t = Math.clamp(time, 0, total);
        return a + (b - a) * t * t * (3 * total - 2 * t) / (total * total * total);
    }

    void step(int horizontal, boolean held, boolean pressed) {
        age++;
        if (stun > 0) stun--;
        switch (phase) {
            case PEEK -> {
                // First the eyes, then the whole guest. It gets right up to the lens.
                int approach = Math.min(age, LATE);
                x = ease(home, sonic + side * 38, approach, LATE);
                y = 126 - Math.min(22, age) + Math.abs((approach % 36) - 18) / 3;
                if (!held) {
                    if (age < FIRST_PEEK) {
                        x = home;
                        y = 123;
                        enter(Phase.HIDDEN);
                        return;
                    }
                    close = age >= CLOSE;
                    gold = close;
                    enter(Phase.FLASH);
                } else if (!lesson && age > LATE) {
                    enter(Phase.ESCAPED);
                }
            }
            case FLASH -> {
                x = ease(startX, sonic + side * length(), age, 24);
                y = ease(startY, 113, age, 24) - arc(age, 24, 25);
                if (age >= 24) startPull();
            }
            case PULL -> pull(horizontal, pressed);
            case CROSS -> {
                // A turn by a wall carries Sonic a little way back onto the rug.
                // Use fixed end points so flipping the nozzle cannot kink the flight.
                if (age == CROSS / 2) side = -side;
                int landingSide = age < CROSS / 2 ? -side : side;
                int landing = Math.clamp(crossFrom, 121, 359);
                sonic = ease(crossFrom, landing, age, CROSS);
                x = ease(startX, landing + landingSide * length(), age, CROSS);
                y = ease(startY, 111, age, CROSS) - arc(age, CROSS, 52);
                if (age >= CROSS) startPull();
            }
            case HEAVE -> {
                int t = Math.max(0, age - 4); // let the hit land before the recoil
                if (t > 0 && t < 10) move(-side);
                x = ease(startX, sonic + side * length(), t, HEAVE - 4);
                y = ease(startY, 119, t, HEAVE - 4) - arc(t, HEAVE - 4, 11);
                if (age >= HEAVE) {
                    if (hits >= needed) enter(Phase.SIP);
                    else if (changesSide()) enter(Phase.CROSS);
                    else startPull();
                }
            }
            case SLIP -> {
                if (age < 16) move(side * 2);
                x = ease(startX, sonic + side * length(), age, 21);
                y = 112 + arc(age, 21, 13);
                if (age >= 21) {
                    if (!lesson && strain >= 3) enter(Phase.ESCAPED);
                    else startPull();
                }
            }
            case SIP -> {
                x = ease(startX, nozzle(), age, SIP);
                y = ease(startY, 170, age, SIP) - arc(age, SIP, 14);
                if (age >= SIP) enter(Phase.POP);
            }
            case POP -> {
                if (age >= (guest == Guest.SERVICE && !lid ? POP + 42 : POP)) enter(Phase.CAUGHT);
            }
            default -> { }
        }
    }

    private static int arc(int t, int duration, int height) {
        return 4 * height * t * (duration - t) / (duration * duration);
    }

    private void startPull() {
        beat++;
        grip = lastLean = stun = 0;
        enter(Phase.PULL);
    }

    private void pull(int horizontal, boolean pressed) {
        if (horizontal == -side) {
            grip = Math.min(24, grip + 2);
            lastLean = 11; // a thumb can roll through the pad's dead zone
        } else {
            grip = Math.max(0, grip - (horizontal == side ? 3 : 1));
            lastLean = horizontal == side ? 0 : Math.max(0, lastLean - 1);
        }
        int wind = ready();
        if (age < wind && (age & 1) == 0) move(grip >= 5 ? -side : side);
        x = ease(startX, sonic + side * (length() + 11), age, wind);
        y = ease(startY, 101, age, wind) + Math.abs((age % 28) - 14) / 2;
        if (pressed && stun == 0) {
            if (canHeave()) {
                hits++;
                if (age > wind + 16) gold = false;
                if (strain > 0) strain--;
                enter(Phase.HEAVE);
                return;
            }
            // A premature jab makes the wheel freewheel briefly. The first lesson is patient.
            if (!lesson) stun = FREEWHEEL;
        }
        if (age >= wind + window() && !lesson) {
            misses++;
            gold = false;
            // A close startle banks one free miss.
            if (misses > 1 || !close) strain++;
            enter(Phase.SLIP);
        }
    }
}
