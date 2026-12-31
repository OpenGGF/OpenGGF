package mansion;

/**
 * One guest on the line. Positions are room pixels, time is in 60 Hz ticks.
 * Releasing the lamp both startles and latches, so one thumb stays on the pad.
 * A guest can tow Sonic across the room. He has to win that ground back.
 */
final class Tug {
    enum Guest {
        PORTER(1, 2, 10, -11), SCARF(2, 3, 10, -10), SERVICE(7, 4, 12, -9),
        FOLIO(8, 3, 12, -11), DUET(12, 4, 11, -10), MIRROR(13, 3, 12, -10),
        STOKER(15, 3, 12, -9), CLOCK(18, 4, 14, -12);

        // Temple in the unflipped 64px pose, relative to the centre.
        final int debut, pulls, browX, browY;

        Guest(int earned, int pulls, int x, int y) {
            debut = earned;
            this.pulls = pulls;
            browX = x;
            browY = y;
        }
    }
    enum Phase {
        HIDDEN, PEEK, FLASH, SHUSH, STEAM, CHORUS, DODGE, SNAG, PULL, CROSS, HEAVE, SLIP, SIP, POP, CAUGHT, ESCAPED
    }

    static final int SHORT_REACH = 116;
    static final int LONG_REACH = 172;
    static final int FIRST_PEEK = 16;
    static final int CLOSE = 54;
    static final int RELEASE_WINDOW = 40;
    private static final int APPROACH = CLOSE + RELEASE_WINDOW;
    static final int SILENCE = 13, CROUCH = 10, ARRIVAL = 78;
    static final int FREEWHEEL = 9;
    static final int HEAVE = 27;
    static final int CROSS = 54;
    static final int SWING = 20;
    static final int TURN = SWING + (CROSS - SWING) / 2;
    static final int SIP = 25;
    static final int POP = 66;
    static final int FIRST_BOLT = 84;
    static final int STRIDE = 6 * 16;

    Guest guest;
    Phase phase = Phase.HIDDEN;
    int age, home, side, sonic, x, y, startX, startY, reach;
    final Tow tow = new Tow();
    final Volley volley = new Volley();
    int hits, needed, misses, strain, stun, goldAge, focus, temper;
    boolean lesson, close, gold, lid, key, stand;
    Fitting fitting;
    Games.Rule rule;
    Trick device;
    boolean clean, trick, guarded;
    int springX, spark;
    int steady, charge;
    int tread;
    boolean dragged;
    private int equipment;
    private boolean passed;
    private int crossFrom;

    void hide(Room room, Guest kind, int hidingPlace, boolean gentle, int gear, boolean covered) {
        guest = kind;
        device = Trick.in(room, kind);
        stand = device == Trick.UMBRELLA;
        home = x = hidingPlace;
        y = 123;
        lesson = gentle;
        volley.count = 0;
        equipment = gear;
        reach = gear >= Journal.HOSE ? LONG_REACH : SHORT_REACH;
        charge = guest == Guest.CLOCK ? CLOSE + 12 : CLOSE;
        lid = covered && guest == Guest.SERVICE;
        key = covered && guest == Guest.CLOCK;
        hits = misses = strain = stun = goldAge = temper = 0;
        close = gold = false;
        trick = false;
        spark = 0;
        equip(Fitting.BARE);
        rule = Games.Rule.PLAIN;
        steady = tread = 0;
        dragged = false;
        passed = false;
        needed = lid ? 1 : key ? 2 : guest.pulls;
        enter(Phase.HIDDEN);
    }

    void equip(Fitting part) {
        fitting = part;
        guarded = part == Fitting.HAT;
        clean = !guarded;
    }

    int releaseTime() { return RELEASE_WINDOW + (fitting == Fitting.POT ? 32 : 0); }
    int perfectTime() { return fitting == Fitting.FORK ? 36 : fitting == Fitting.POT ? 12 : 20; }

    void dare(Games.Rule next) {
        rule = next;
        if (rule == Games.Rule.EXTRA) needed++;
    }

    boolean obstacle() { return lid || key; }
    boolean chorus() { return guest == Guest.CLOCK && !key && hits == needed - 1; }
    boolean paired() { return guest == Guest.DUET || guest == Guest.CLOCK && !key; }

    boolean inReach(int player, int facing) {
        int distance = (home - player) * facing;
        // The serving trolley rolls away from a short horn. Its lid needs the extension.
        if (guest == Guest.CLOCK && equipment < Journal.WHEEL) return false;
        if (guest == Guest.DUET && equipment < Journal.REEL) return false;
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
        return switch (guest) {
            case PORTER -> false;
            case SCARF, DUET, CLOCK -> true;
            case FOLIO, STOKER -> hits == 2;
            case MIRROR -> hits == 1;
            case SERVICE -> hits != 2;
        };
    }

    int window() {
        int regular = switch (guest) {
            case SERVICE, DUET, CLOCK -> obstacle() ? 56 : 44;
            case SCARF, MIRROR -> hits == 0 ? 56 : 50;
            default -> 56;
        };
        return regular + (close ? 9 : 0);
    }

    boolean braced() {
        return phase == Phase.PULL && tow.braced() && stun == 0;
    }

    boolean canHeave() {
        return phase == Phase.SNAG ? age >= Umbrella.TAUT : braced() && tow.wound();
    }

    private int length() {
        return (lid || key ? 137 : 96) - Math.min(28, hits * 12);
    }

    int nozzle() {
        return sonic + side * (reach == LONG_REACH ? 44 : 34);
    }

    static int ease(int a, int b, int time, int total) {
        int t = Math.clamp(time, 0, total);
        return a + (b - a) * t * t * (3 * total - 2 * t) / (total * total * total);
    }

    void step(int horizontal, boolean held, boolean pressed, boolean down) {
        int previous = sonic;
        age++;
        if (stun > 0) stun--;
        if (spark > 0) spark--;
        switch (phase) {
            case PEEK -> {
                // First the eyes, then the whole guest. It gets right up to the lens.
                int approach = Math.min(age, APPROACH);
                x = ease(home, sonic + side * 38, approach, APPROACH);
                y = 126 - Math.min(22, age) + Math.abs((approach % 36) - 18) / 3;
                if (!held) {
                    // The second dancer has to reach the other funnel. The
                    // tower spring needs a full turn of the flywheel as well.
                    if (age < FIRST_PEEK || (paired() || key) && age < charge) {
                        x = home;
                        y = 123;
                        enter(Phase.HIDDEN);
                        return;
                    }
                    close = age >= charge;
                    gold = close;
                    trick = guest == Guest.PORTER && !close;
                    enter(Phase.FLASH);
                } else if (!lesson && age > charge + releaseTime()) {
                    enter(Phase.ESCAPED);
                }
            }
            case FLASH -> {
                x = ease(startX, sonic + side * length(), age, 24);
                y = ease(startY, 113, age, 24) - arc(age, 24, 25);
                if (age >= 24) prepare();
            }
            case SHUSH, STEAM -> {
                // Give the player time to read the illustration and let go
                // before the book opens or the steam passes overhead.
                boolean quiet = phase == Phase.SHUSH;
                boolean right = quiet ? horizontal == 0 && !held && !down : down;
                int need = quiet ? SILENCE : CROUCH;
                steady = right ? Math.min(need, steady + 1) : 0;
                y = 103 + Math.abs(age % 36 - 18) / 2;
                if (age >= 42 && steady == need) {
                    passed = true;
                    startPull();
                } else if (age >= 145) slip();
            }
            case CHORUS -> {
                // A final dash draws the whole company into the struggle.
                int safe = Math.clamp(crossFrom + side * 74, 166, 314);
                sonic = ease(crossFrom, safe, age, ARRIVAL);
                x = ease(startX, safe + side * 109, age, ARRIVAL);
                y = 86 + Math.abs(age % 26 - 13) / 2;
                if (age >= ARRIVAL) {
                    passed = true;
                    startPull();
                }
            }
            case DODGE -> {
                boolean done = volley.step(this, horizontal);
                x += Math.clamp(volley.perch(this, length()) - x, -6, 6);
                y = ease(startY, 94 + Math.abs(age % 42 - 21) / 2, age, 17);
                if (volley.hurt != 0) clean = false;
                if (volley.tripped(this)) {
                    spark = 42;
                    springX = volley.plate;
                    if (stand || device == Trick.SUDS || device == Trick.BELL) {
                        // These three give the player a free opening, even
                        // at a wall. Keep the boss's other trials intact.
                        passed = true;
                        goldAge = 0;
                        side = sonic < springX ? 1 : -1;
                        enter(Phase.SNAG);
                    } else trick = true;
                }
                if (done && phase == Phase.DODGE) {
                    passed = true;
                    startPull();
                }
            }
            case SNAG -> {
                // The hooked scarf buys one free opening. Waiting it out
                // costs no ring, no heave and no second throw on a slip.
                sonic = ease(crossFrom, springX - side * 64, age, Umbrella.TAUT);
                x = ease(startX, springX + side * 42, age, 16)
                        + side * ease(0, 15, age - 16, 8);
                y = ease(startY, 92, age, 24) - arc(Math.min(age, 24), 24, 26);
                if (canHeave()) {
                    x += side * RoomView.wave(age, 18, 3);
                    y += RoomView.wave(age, 27, 3);
                    goldAge++;
                    if (pressed && goldAge > 1) {
                        trick = true;
                        heave(device == Trick.BELL ? hits + 1 : needed);
                    }
                    else if (goldAge >= Umbrella.WINDOW) startPull();
                }
            }
            case PULL -> pull(horizontal, pressed);
            case CROSS -> {
                // A run-up in the old direction gives the guest enough
                // runway for its next dive even if the fight began by a door.
                int old = age <= TURN ? side : -side;
                if (age == TURN) side = -side;
                // Start off the switch on either approach. Simply waiting
                // for the cross and sidestepping is still an ordinary dodge.
                int landing = stand && hits == 1 ? Umbrella.X - old * 36
                        : Math.clamp(crossFrom + old * 35, 204, 276);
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
                if (age >= CROSS) prepare();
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
                    else prepare();
                }
            }
            case SLIP -> {
                int end = Math.clamp(crossFrom + side * 36,
                        side < 0 ? 34 + length() + 15 : 32, side > 0 ? 446 - length() - 15 : 448);
                sonic = ease(crossFrom, end, age, 21);
                x = ease(startX, end + side * length(), age, 21);
                y = ease(startY, 112, age, 21) + arc(age, 21, 13);
                if (age >= 21) {
                    if (strain >= 3 || rule == Games.Rule.FRAY) enter(Phase.ESCAPED);
                    else prepare();
                }
            }
            case SIP -> {
                x = ease(startX, nozzle(), age, SIP);
                y = ease(startY, 170, age, SIP) - arc(age, SIP, 14);
                if (age >= SIP) enter(Phase.POP);
            }
            case POP -> {
                if (age >= (lesson || guest.pulls == 4 && !obstacle() ? POP + 42 : POP)) enter(Phase.CAUGHT);
            }
            default -> { }
        }
        // Read motion along the line, even on the first tick of a reversal.
        // Grip can still be building as Sonic starts to win ground, and a
        // second lunge can drag him despite a firm grip.
        int loss = (sonic - previous) * side;
        dragged = switch (phase) {
            case PULL -> tow.speed() > 0 || loss > 0;
            case SLIP, CROSS, CHORUS, SNAG -> loss > 0;
            default -> false;
        };
        if (!dragged) {
            // Six pixels per footfall. Keep straining in place on a taut line.
            int speed = phase == Phase.PULL ? -tow.speed() : -loss * 16;
            tread = (tread + Math.clamp(speed, 12, 36)) % (4 * STRIDE);
        }
        // A comic flare anticipates the launch and the second dash.
        boolean angry = phase == Phase.FLASH && age >= 15
                || phase == Phase.CHORUS || phase == Phase.STEAM && age > 23
                || phase == Phase.DODGE && volley.hurt == 0
                || phase == Phase.PULL && (age < 8 || tow.aboutToKick() || tow.kicking() || tow.sliding());
        temper = angry ? Math.min(30, temper + 1) : 0;
        // Stay with the rug during the struggle. Pan only when an actor
        // approaches the edge of the narrowest supported view.
        if (phase == Phase.POP) focus += Math.clamp(sonic - focus, -4, 4);
        else focus = Math.clamp(focus, Math.max(sonic, x) - 121, Math.min(sonic, x) + 121);
        if (phase == Phase.DODGE) {
            for (int i = 0; i < volley.count; i++) {
                Volley.Shot shot = volley.shots[i];
                if (shot.active()) focus = Math.clamp(focus, shot.windup - 128, shot.windup + 128);
            }
        }
    }

    private static int arc(int t, int duration, int height) {
        return 4 * height * t * (duration - t) / (duration * duration);
    }

    private void prepare() {
        steady = 0;
        if (passed) startPull();
        else if (hits == 0 && rule == Games.Rule.STEAM) enter(Phase.STEAM);
        else if (hits == 0 && rule == Games.Rule.HUSH) enter(Phase.SHUSH);
        else if (trick && (hits == 2 && (device == Trick.BOOK || device == Trick.VALVE)
                || hits == 3 && (device == Trick.LID || device == Trick.NOTES))) startPull();
        else if (volley.start(this, length())) enter(Phase.DODGE);
        else if (chorus()) enter(Phase.CHORUS);
        else if (guest == Guest.FOLIO && hits != 1 || guest == Guest.CLOCK && !key && hits == 1)
            enter(Phase.SHUSH);
        else if (guest == Guest.STOKER && hits != 1 || guest == Guest.CLOCK && !key && hits == 2)
            enter(Phase.STEAM);
        else startPull();
    }

    private void startPull() {
        goldAge = stun = 0;
        boolean boss = guest.pulls == 4 && !obstacle();
        boolean feint = guest == Guest.SERVICE && hits == 2;
        tow.latch(sonic, x, side, length(), feint ? 18 : hits == 0 ? 22 : 25,
                (boss ? 30 : 26) + (rule == Games.Rule.GALE ? 10 : 0),
                !obstacle() && (rule == Games.Rule.GALE || boss || guest == Guest.PORTER && hits == 0
                        || guest == Guest.SCARF && hits == 1 || guest == Guest.MIRROR && hits == 2
                        || guest == Guest.STOKER && hits == 1));
        enter(Phase.PULL);
    }

    private void pull(int horizontal, boolean pressed) {
        tow.step(age, -side * horizontal, stun > 0, fitting == Fitting.SOCK);
        sonic = tow.player(side);
        x = tow.guest(side);
        int floatY = 100 + Math.abs((age % 32) - 16) / 2;
        int rise = Math.clamp(tow.speed() / 3, -14, 20);
        y = ease(startY, floatY - rise + tow.progress(14), age, 14);
        if (canHeave()) goldAge++;
        else if (!tow.wound()) goldAge = 0;
        if (pressed && stun == 0) {
            if (canHeave()) {
                heave(hits + 1);
                return;
            }
            // A premature jab coasts on the freewheel and gives up ground.
            if (!lesson) {
                clean = false;
                stun = fitting == Fitting.FORK ? 2 * FREEWHEEL : FREEWHEEL;
            }
        }
        if (!lesson && (goldAge >= window() || age >= 180 && !canHeave())) slip();
    }

    private void heave(int count) {
        hits = count;
        passed = false;
        if (goldAge > perfectTime()) gold = false;
        if (strain > 0) strain--;
        enter(Phase.HEAVE);
    }

    private void slip() {
        misses++;
        clean = false;
        gold = false;
        if (misses > 1 || !close) strain++;
        enter(Phase.SLIP);
    }
}
