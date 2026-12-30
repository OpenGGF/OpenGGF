package mansion;

/**
 * One guest on the line. Positions are room pixels, time is in 60 Hz ticks.
 * Releasing the lamp both startles and latches, so one thumb stays on the pad.
 * A guest can tow Sonic across the room. He has to win that ground back.
 */
final class Tug {
    enum Guest {
        PORTER(10, -11), SCARF(10, -10), SERVICE(12, -9);

        // Temple in the unflipped 64px pose, relative to the centre.
        final int browX, browY;

        Guest(int x, int y) {
            browX = x;
            browY = y;
        }
    }
    enum Phase { HIDDEN, PEEK, FLASH, PULL, CROSS, HEAVE, SLIP, SIP, POP, CAUGHT, ESCAPED }

    static final int SHORT_REACH = 116;
    static final int LONG_REACH = 172;
    static final int FIRST_PEEK = 16;
    static final int CLOSE = 54;
    static final int LATE = 94;
    static final int FREEWHEEL = 9;
    static final int HEAVE = 27;
    static final int CROSS = 54;
    static final int SWING = 20;
    static final int TURN = SWING + (CROSS - SWING) / 2;
    static final int SIP = 25;
    static final int POP = 66;

    Guest guest;
    Phase phase = Phase.HIDDEN;
    int age, home, side, sonic, x, y, startX, startY, reach;
    final Tow tow = new Tow();
    int hits, needed, misses, strain, stun, goldAge, focus, temper;
    boolean lesson, close, gold, lid;
    private int crossFrom;

    void hide(Guest kind, int hidingPlace, boolean gentle, boolean longHose, boolean covered) {
        guest = kind;
        home = x = hidingPlace;
        y = 123;
        lesson = gentle;
        reach = longHose ? LONG_REACH : SHORT_REACH;
        lid = covered;
        hits = misses = strain = stun = goldAge = temper = 0;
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
        focus = sonic = player;
        side = home == player ? facing : Integer.signum(home - player);
        // An ambush by a door needs room to run. The guest peeks around
        // the other side of the horn before it bolts into the open room.
        int end = sonic + side * (length() + 62);
        if (end < 34 || end > 446) side = -side;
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

    int window() {
        int regular = guest == Guest.SERVICE && !lid ? 44 : guest == Guest.SCARF && hits > 0 ? 50 : 56;
        return regular + (close ? 9 : 0);
    }

    boolean braced() {
        return phase == Phase.PULL && tow.braced() && stun == 0;
    }

    boolean canHeave() {
        return braced() && tow.wound();
    }

    private int length() {
        return (lid ? 137 : 96) - Math.min(28, hits * 12);
    }

    int nozzle() {
        return sonic + side * (reach == LONG_REACH ? 44 : 34);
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
                // A run-up in the old direction gives the guest enough
                // runway for its next dive even if the fight began by a door.
                int old = age <= TURN ? side : -side;
                if (age == TURN) side = -side;
                int landing = Math.clamp(crossFrom + old * 35, 204, 276);
                int pivot = landing + old * 92;
                sonic = ease(crossFrom, landing, age, SWING + 8);
                if (age < SWING) {
                    x = ease(startX, pivot, age, SWING);
                    y = ease(startY, 103, age, SWING);
                } else {
                    int t = age - SWING;
                    x = ease(pivot, landing - old * length(), t, CROSS - SWING);
                    y = 103 - arc(t, CROSS - SWING, 48);
                }
                if (age >= CROSS) startPull();
            }
            case HEAVE -> {
                int t = Math.max(0, age - 4); // an instant of stillness before the spin
                int finish = Math.clamp(crossFrom - side * 28, 32, 448);
                sonic = ease(crossFrom, finish, t, HEAVE - 4);
                int near = (reach == LONG_REACH ? 68 : 58) + (hits >= needed ? 0 : 4);
                x = ease(startX, finish + side * near, t, HEAVE - 4);
                y = ease(startY, 137, t, HEAVE - 4) - arc(t, HEAVE - 4, 17);
                if (age >= HEAVE) {
                    if (hits >= needed) enter(Phase.SIP);
                    else if (changesSide()) enter(Phase.CROSS);
                    else startPull();
                }
            }
            case SLIP -> {
                int end = Math.clamp(crossFrom + side * 36,
                        side < 0 ? 34 + length() + 15 : 32, side > 0 ? 446 - length() - 15 : 448);
                sonic = ease(crossFrom, end, age, 21);
                x = ease(startX, end + side * length(), age, 21);
                y = ease(startY, 112, age, 21) + arc(age, 21, 13);
                if (age >= 21) {
                    if (strain >= 3) enter(Phase.ESCAPED);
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
        // A comic flare anticipates the launch and the second dash.
        boolean angry = phase == Phase.FLASH && age >= 15
                || phase == Phase.PULL && (age < 8 || tow.aboutToKick() || tow.kicking() || tow.sliding());
        temper = angry ? Math.min(30, temper + 1) : 0;
        // Stay with the rug during the struggle. Pan only when an actor
        // approaches the edge of the narrowest supported view.
        if (phase == Phase.POP) focus += Math.clamp(sonic - focus, -4, 4);
        else focus = Math.clamp(focus, Math.max(sonic, x) - 121, Math.min(sonic, x) + 121);
    }

    private static int arc(int t, int duration, int height) {
        return 4 * height * t * (duration - t) / (duration * duration);
    }

    private void startPull() {
        goldAge = stun = 0;
        boolean chef = guest == Guest.SERVICE && !lid;
        boolean feint = chef && hits == 2;
        tow.latch(sonic, x, side, length(), feint ? 18 : hits == 0 ? 22 : 25,
                chef ? 30 : 26, !lid && (chef || guest == Guest.PORTER && hits == 0 || guest == Guest.SCARF && hits == 1));
        enter(Phase.PULL);
    }

    private void pull(int horizontal, boolean pressed) {
        tow.step(age, -side * horizontal, stun > 0);
        sonic = tow.player(side);
        x = tow.guest(side);
        int floatY = 100 + Math.abs((age % 32) - 16) / 2;
        int rise = Math.clamp(tow.speed() / 3, -14, 20);
        y = ease(startY, floatY - rise + tow.progress(14), age, 14);
        if (canHeave()) goldAge++;
        else if (!tow.wound()) goldAge = 0;
        if (pressed && stun == 0) {
            if (canHeave()) {
                hits++;
                if (goldAge > 20) gold = false;
                if (strain > 0) strain--;
                enter(Phase.HEAVE);
                return;
            }
            // A premature jab coasts on the freewheel and gives up ground.
            if (!lesson) stun = FREEWHEEL;
        }
        if (!lesson && (goldAge >= window() || age >= 180 && !canHeave())) {
            misses++;
            gold = false;
            if (misses > 1 || !close) strain++;
            enter(Phase.SLIP);
        }
    }
}
