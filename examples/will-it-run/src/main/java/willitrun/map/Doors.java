// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.map;

import willitrun.Doom;
import willitrun.info.Sfx;
import willitrun.world.Defs;
import willitrun.world.Line;
import willitrun.world.Mobj;
import willitrun.world.Player;
import willitrun.world.Sector;

/** p_doors.c. */
final class Doors {
    /** vldoor_e. */
    static final int NORMAL = 0, CLOSE_30_THEN_OPEN = 1, CLOSE = 2, OPEN = 3, RAISE_IN_5_MINUTES = 4, BLAZE_RAISE = 5,
            BLAZE_OPEN = 6, BLAZE_CLOSE = 7;
    private static final int SPEED = 2 << 16, WAIT = 150, LIP = 4 << 16;
    private static final int OPENING = 1, WAITING = 0, CLOSING = -1, INITIAL_WAIT = 2;

    private final Doom doom;
    private final Planes planes;

    Doors(Doom doom, Planes planes) {
        this.doom = doom;
        this.planes = planes;
    }

    /** T_VerticalDoor. */
    final class Door extends SectorThinker {
        int type, topheight, speed, direction, topwait, countdown;

        Door(Sector sector) { super(sector); }

        @Override public int kind() { return DOOR; }
        @Override public int[] state() { return new int[] {type, topheight, speed, direction, topwait, countdown}; }
        @Override public void restore(int[] s) {
            type = s[0]; topheight = s[1]; speed = s[2]; direction = s[3]; topwait = s[4]; countdown = s[5];
        }

        @Override public void think() {
            switch (direction) {
                case WAITING -> {
                    if (--countdown != 0) return;
                    if (type == BLAZE_RAISE) turn(CLOSING, Sfx.sfx_bdcls);
                    else if (type == NORMAL) turn(CLOSING, Sfx.sfx_dorcls);
                    else if (type == CLOSE_30_THEN_OPEN) turn(OPENING, Sfx.sfx_doropn);
                }
                case INITIAL_WAIT -> {
                    if (--countdown != 0 || type != RAISE_IN_5_MINUTES) return;
                    type = NORMAL;
                    turn(OPENING, Sfx.sfx_doropn);
                }
                case CLOSING -> {
                    int result = planes.move(sector, speed, sector.floorheight, Planes.NO_CRUSH, true, CLOSING);
                    if (result == Planes.ARRIVED) closed();
                    else if (result == Planes.CRUSHED && type != BLAZE_CLOSE && type != CLOSE)
                        turn(OPENING, Sfx.sfx_doropn);
                }
                case OPENING -> {
                    if (planes.move(sector, speed, topheight, Planes.NO_CRUSH, true, OPENING) == Planes.ARRIVED) opened();
                }
                default -> { }
            }
        }

        private void turn(int way, int sound) {
            direction = way;
            doom.sound.start(sector, sound);
        }

        private void closed() {
            switch (type) {
                case BLAZE_RAISE, BLAZE_CLOSE -> {
                    finish();
                    doom.sound.start(sector, Sfx.sfx_bdcls);
                }
                case NORMAL, CLOSE -> finish();
                case CLOSE_30_THEN_OPEN -> {
                    direction = WAITING;
                    countdown = 30 * Defs.TICRATE;
                }
                default -> { }
            }
        }

        private void opened() {
            switch (type) {
                case BLAZE_RAISE, NORMAL -> {
                    direction = WAITING;
                    countdown = topwait;
                }
                case CLOSE_30_THEN_OPEN, BLAZE_OPEN, OPEN -> finish();
                default -> { }
            }
        }

        private void finish() {
            sector.specialdata = null;
            doom.game.level.thinkers.remove(this);
        }
    }

    private Door add(Sector s) {
        Door door = new Door(s);
        doom.game.level.thinkers.add(door);
        s.specialdata = door;
        door.speed = SPEED;
        door.topwait = WAIT;
        return door;
    }

    /** EV_DoDoor: moves every idle sector with the tag; false when there was none. */
    boolean start(int tag, int type) {
        boolean moved = false;
        for (int i = -1; (i = planes.nextTagged(tag, i)) >= 0; ) {
            Sector s = doom.game.level.sectors[i];
            if (s.specialdata != null) continue;
            moved = true;
            Door door = add(s);
            door.type = type;
            door.topheight = type == CLOSE_30_THEN_OPEN ? s.ceilingheight : Planes.lowestCeiling(s) - LIP;
            if (type >= BLAZE_RAISE) door.speed = SPEED * 4;
            switch (type) {
                case BLAZE_CLOSE -> door.turn(CLOSING, Sfx.sfx_bdcls);
                case CLOSE, CLOSE_30_THEN_OPEN -> door.turn(CLOSING, Sfx.sfx_dorcls);
                case BLAZE_RAISE, BLAZE_OPEN, NORMAL, OPEN -> {
                    door.direction = OPENING;
                    if (door.topheight != s.ceilingheight)
                        doom.sound.start(s, type >= BLAZE_RAISE ? Sfx.sfx_bdopn : Sfx.sfx_doropn);
                }
                default -> { }
            }
        }
        return moved;
    }

    /** EV_DoLockedDoor, for switches. */
    boolean startLocked(Line line, int type, Mobj thing) {
        Player p = thing.player;
        if (p == null) return false;
        boolean open = switch (line.special) {
            case 99, 133 -> unlock(p, Defs.IT_BLUECARD, Defs.IT_BLUESKULL, "You need a blue key to activate this object");
            case 134, 135 -> unlock(p, Defs.IT_REDCARD, Defs.IT_REDSKULL, "You need a red key to activate this object");
            case 136, 137 -> unlock(p, Defs.IT_YELLOWCARD, Defs.IT_YELLOWSKULL, "You need a yellow key to activate this object");
            default -> true;
        };
        return open && start(line.tag, type);
    }

    private boolean unlock(Player p, int card, int skull, String refusal) {
        if (p.cards[card] || p.cards[skull]) return true;
        p.message = refusal;
        doom.sound.start((Mobj) null, Sfx.sfx_oof);
        return false;
    }

    /** EV_VerticalDoor: opens or closes the door behind a line by hand. */
    void use(Line line, Mobj thing) {
        Player p = thing.player;
        boolean open = switch (line.special) {
            case 26, 32 -> p != null && unlock(p, Defs.IT_BLUECARD, Defs.IT_BLUESKULL, "You need a blue key to open this door");
            case 27, 34 -> p != null && unlock(p, Defs.IT_YELLOWCARD, Defs.IT_YELLOWSKULL, "You need a yellow key to open this door");
            case 28, 33 -> p != null && unlock(p, Defs.IT_REDCARD, Defs.IT_REDSKULL, "You need a red key to open this door");
            default -> true;
        };
        // A door line without a second side is an error in the original; here it does nothing.
        if (!open || line.sidenum[1] < 0) return;
        Sector s = doom.game.level.sides[line.sidenum[1]].sector;
        if (s.specialdata != null && isRaiseDoor(line.special)) {
            reverse(s, p != null);
            return;
        }
        boolean blazing = line.special == 117 || line.special == 118;
        doom.sound.start(s, blazing ? Sfx.sfx_bdopn : Sfx.sfx_doropn);
        Door door = add(s);
        door.direction = OPENING;
        if (blazing) door.speed = SPEED * 4;
        if (isRaiseDoor(line.special)) {
            door.type = blazing ? BLAZE_RAISE : NORMAL;
        } else {
            door.type = blazing ? BLAZE_OPEN : OPEN;
            line.special = 0;
        }
        door.topheight = Planes.lowestCeiling(s) - LIP;
    }

    private static boolean isRaiseDoor(int special) {
        return special == 1 || special >= 26 && special <= 28 || special == 117;
    }

    /** A door that is already moving turns round. Only players close one. */
    private void reverse(Sector s, boolean player) {
        if (s.specialdata instanceof Door door) {
            if (door.direction == CLOSING) door.direction = OPENING;
            else if (player) door.direction = CLOSING;
        } else if (s.specialdata instanceof Plats.Plat plat) {
            // The original writes to a door field without checking what moves the sector. On a lift that field is its
            // wait time, on a ceiling its speed. A floor's new special is hit the same way, which is not emulated.
            if (plat.wait == -1) plat.wait = 1;
            else if (player) plat.wait = -1;
        } else if (s.specialdata instanceof Ceilings.Ceiling ceiling) {
            if (ceiling.speed == -1) ceiling.speed = 1;
            else if (player) ceiling.speed = -1;
        }
    }

    /** P_SpawnDoorCloseIn30. */
    void closeIn30Seconds(Sector s) {
        Door door = add(s);
        s.special = 0;
        door.type = NORMAL;
        door.direction = WAITING;
        door.countdown = 30 * Defs.TICRATE;
    }

    /** P_SpawnDoorRaiseIn5Mins. */
    void raiseIn5Minutes(Sector s) {
        Door door = add(s);
        s.special = 0;
        door.type = RAISE_IN_5_MINUTES;
        door.direction = INITIAL_WAIT;
        door.topheight = Planes.lowestCeiling(s) - LIP;
        door.countdown = 5 * 60 * Defs.TICRATE;
    }
}
