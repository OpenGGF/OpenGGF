package mansion;

/**
 * The line pays out between heaves. A guest lifts one or more objects,
 * sights along the rug, then commits. Once the marks close, the targets
 * are world positions. There is no homing, even if Sonic changes direction.
 */
final class Volley {
    static final int LIFT = 22, WARN = 36, THROW = LIFT + WARN, FLIGHT = 15;
    static final int RADIUS = 20, HURT = 25, BOUNCE = 104;
    static final int FIRST = 44, INTERVAL = 124;

    static final class Shot {
        int age, target, x, y, angle, windup;
        private int offset, lean, delay, track;

        private void set(int lean, int offset, int delay, int track) {
            this.lean = lean;
            this.offset = offset;
            this.delay = delay;
            this.track = track;
        }

        int sinceLock() { return age - track; }
        int sinceLanding() { return sinceLock() - WARN - FLIGHT; }
        boolean active() { return age >= 0 && sinceLanding() < 0; }
        boolean locked() { return sinceLock() >= 0; }
        boolean flying() { return sinceLock() >= WARN; }

        private void aim(int time, int player) {
            age = time - delay;
            if (!active()) return;
            if (age <= track) target = Math.clamp(player + offset, 32, 448);
            int side = Integer.signum(lean);
            int launch = Math.clamp(target + lean, 48, 432);
            // Frame the furthest point of the backswing. Following each
            // shake with the camera would make the whole room vibrate.
            windup = launch + side * 16;
            if (!flying()) {
                // Wind up, rock about the handle, then recoil and rattle
                // much faster in the final fifth of a second.
                int rattle = Math.max(0, sinceLock() - WARN + 13);
                int shake = rattle == 0 ? 0 : (age / 2 % 2 == 0 ? 1 : -1) * (2 + rattle / 5);
                x = launch + shake + side * rattle;
                y = 72 + RoomView.wave(age, 22, 4) - rattle + shake / 2;
                angle = (age < LIFT ? age * 16 / LIFT : RoomView.wave(age - LIFT, rattle == 0 ? 15 : 6, 2)) & 15;
            } else {
                int n = sinceLock() - WARN;
                x = launch + side * 12 + (target - launch - side * 12) * n / (FLIGHT - 2);
                y = 60 + 118 * n / (FLIGHT - 1);
                angle = (side * n) & 15;
            }
        }

        private boolean strikes(int player) {
            // The marked strip is a promise: shoes outside it are safe.
            return active() && flying() && y >= 147 && Math.abs(x - player) <= 17
                    && Math.abs(target - player) <= RADIUS;
        }
    }

    final Shot[] shots = {new Shot(), new Shot(), new Shot()};
    int count, speed, feet, hurt, ringX, ringY, reclaimed, plate;
    boolean lock, launch, crash, deflected;
    private int origin, low, high, last, velocity, position, knock, ringSide;
    private boolean unarmed;

    /** Three singles while the horn is being assembled. The whole strip
     * fits between the two touch pads. Even at a wall, the player can
     * clear the mark in either the first or the last half of the warning. */
    void hall(int player) {
        reset(player, 142, 256, true);
        count = 3;
        for (int i = 0; i < count; i++) {
            shots[i].set(i == 1 ? -46 : 47, 0, FIRST + INTERVAL * i, LIFT);
            shots[i].aim(0, player);
        }
        last = FIRST + INTERVAL * (count - 1) + THROW + FLIGHT;
    }

    private void reset(int player, int left, int right, boolean bare) {
        unarmed = bare;
        origin = player;
        low = left;
        high = right;
        position = player * 16;
        speed = velocity = feet = hurt = reclaimed = 0;
        lock = launch = crash = deflected = false;
        plate = 0;
    }

    boolean start(Tug t, int length) {
        int hit = t.hits;
        count = switch (t.guest) {
            case PORTER -> 0;
            case SCARF, FOLIO, MIRROR, STOKER -> hit == 1 ? 1 : 0;
            case SERVICE -> hit == 1 ? 1 : hit == 3 ? 2 : 0;
            case DUET -> hit == 1 || hit == 3 ? 2 : 0;
            case CLOCK -> hit == (t.key ? 1 : 0) ? (t.key ? 2 : 3) : 0;
        };
        if (hit == 0 && t.rule == Games.Rule.AMBUSH) count = 1;
        if (count == 0) return false;
        // Leave enough room for the guest to make its next run. The
        // player can always run at least one safe lane from either wall.
        reset(t.sonic, Math.max(t.sonic - 108, t.side > 0 ? 32 : 34 + length + 15),
                Math.min(t.sonic + 108, t.side > 0 ? 446 - length - 15 : 448), false);
        // The chef covers two adjacent places at once. The dancers trade
        // solos, taking fresh aim on each entry. The tower sweeps the rug.
        int open = high - origin >= origin - low ? 1 : -1;
        boolean marked = t.device.ready(t);
        // The dancers leave a note where the first sheet landed. Allow
        // enough time to double back before their second shot locks on.
        int interval = t.guest == Tug.Guest.DUET ? (marked ? 92 : 54) : 0;
        int track = marked ? Umbrella.TRACK : LIFT;
        if (marked && t.device != Trick.NOTES) {
            plate = t.stand ? Umbrella.X : Math.clamp(origin + 42 * open, 102, 378);
        }
        for (int i = 0; i < count; i++) {
            int offset = i == 0 || interval != 0 ? 0 : i == 1 ? open * 42 : -open * 42;
            // Keep the launch points in order, clear of the guest's face.
            int lean = interval != 0 ? (i == 0 ? -t.side * 52 : t.side * 36)
                    : t.stand ? -t.side * 42 : count == 1 ? -t.side * 53 : -t.side * 31;
            Shot shot = shots[i];
            shot.set(lean, offset, interval * i, track);
            shot.aim(0, origin);
        }
        last = track + WARN + FLIGHT + interval * (count - 1);
        return true;
    }

    boolean onPlate(int x) { return plate != 0 && Math.abs(x - plate) <= 16; }
    boolean targeting() {
        return plate != 0 && hurt == 0 && shots[count - 1].active() && !shots[count - 1].locked();
    }

    boolean tripped(Tug t) {
        if (!crash || hurt != 0 || !t.device.ready(t)) return false;
        if (t.device == Trick.NOTES && shots[0].sinceLanding() == 0) {
            plate = shots[0].target;
            return false;
        }
        return onPlate(shots[t.device == Trick.NOTES ? 1 : 0].target);
    }

    boolean loose() { return !unarmed && !deflected && hurt != 0 && reclaimed == 0; }
    boolean stunned() { return !deflected && hurt > 0 && hurt <= HURT; }
    boolean aiming(int time) { return time < last; }

    int perch(Tug t, int length) {
        // The guest hangs back as the player runs. Take up the slack only
        // after the last object lands, without letting the line cross Sonic.
        // Swoosh hovers just beyond the stand. Leave room on either side
        // of the action for the touch controls, even with the pad swapped.
        int wanted = t.stand ? Umbrella.X + t.side * 92 : origin + t.side * Math.min(108, length + 24);
        int landing = t.sonic + t.side * length;
        int follow = Tug.ease(wanted, landing, t.age - last, 21);
        int distance = Math.clamp((follow - t.sonic) * t.side, 57, t.stand ? 112 : 150);
        return Math.clamp(t.sonic + t.side * distance, 34, 446);
    }

    boolean step(Tug t, int direction) {
        lock = launch = crash = false;
        int before = t.sonic;
        if (stunned()) {
            velocity = -ringSide * (HURT - hurt) * 2;
        } else if (direction != 0) {
            velocity = Math.clamp(velocity + direction * 9, -56, 56);
        } else velocity -= Math.clamp(velocity, -12, 12);
        position = Math.clamp(position + velocity, low * 16, high * 16);
        t.sonic = position >> 4;
        speed = t.sonic - before;
        feet += Math.abs(speed);
        if (hurt > 0) {
            if (deflected) return ++hurt > 30;
            if (!unarmed) return recover(t.sonic);
            if (++hurt > HURT) hurt = 0;
        }

        for (int i = 0; i < count; i++) {
            Shot shot = shots[i];
            shot.aim(t.age, t.sonic);
            lock |= shot.sinceLock() == 0;
            launch |= shot.sinceLock() == WARN;
            crash |= shot.sinceLanding() == 0;
            if (hurt == 0 && shot.strikes(t.sonic)) {
                if (unarmed) {
                    // The next piece still gets its entire wind-up. No ring
                    // loss and no change to the time left on Tails' build.
                    hurt = 1;
                    ringX = t.sonic;
                    ringSide = t.sonic < (low + high) / 2 ? -1 : 1;
                    continue;
                }
                // Only one ring is ever in play. The shock breaks the spell
                // on the remaining objects, including a dancer's second shot.
                hurt = 1;
                t.gold = false;
                deflected = t.guarded;
                t.guarded = false;
                ringX = knock = t.sonic;
                ringY = 158;
                ringSide = high - knock >= knock - low ? 1 : -1;
                for (int n = 0; n < count; n++) shots[n].age = shots[n].track + WARN + FLIGHT;
                return false;
            }
        }
        return t.age >= last + (unarmed ? HURT + 1 : 21);
    }

    private boolean recover(int player) {
        hurt++;
        if (reclaimed != 0) return ++reclaimed > 22;
        int distance = Math.min(87, hurt * (202 - hurt) / 106);
        ringX = Math.clamp(knock + ringSide * distance, low, high);
        int n = hurt <= 42 ? hurt : hurt <= 72 ? hurt - 42 : (hurt - 72) % 16;
        int arc = hurt <= 42 ? n * (42 - n) / 6 + (42 - n) / 2
                : hurt <= 72 ? n * (30 - n) / 8 : n * (16 - n) / 9;
        ringY = 176 - arc;
        if (!stunned() && Math.abs(player - ringX) <= 17 && ringY >= 142) reclaimed = 1;
        return hurt > BOUNCE && loose();
    }
}
