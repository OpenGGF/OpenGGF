package mansion;

import com.openggf.mods.ModStorage;
import com.openggf.mods.state.ModSaveLoadResult;
import com.openggf.mods.state.ModSaveSlot;

import static com.openggf.mods.scene.SceneButtons.*;
import static mansion.Tug.Phase.*;

/**
 * The house clock stops while a page is open. The player can put the book
 * down mid-tug, but cannot complete a heave with the press that closed it.
 */
final class House {
    enum Page { TITLE, REPLACE, STORY, ROOM, ENCORE, PAUSE, MAP, LAB, BOOK, RESULTS, HOW, SAVE_ERROR, LEAVE }
    enum Line { INVITATION, SONIC, TAILS, PORTER, SCARF, PART, HOSE, LID, SUPPER, TEA }
    enum Tip { NONE, LOOK, NEARER, HOLD, WAIT, GOLD, LEFT, RIGHT, DIG, KEEP, TAP, TURN, AGAIN,
        SECRET, SEARCH, SPARKLE, NEXT, UP, LID, LOCKED, BACK, TO_LAB, CAUGHT, FOIL, FLEE, ROLL }
    // Driver SFX queue numbers, all from the running S3&K game.
    static final int RING = 0x33, SKID = 0x36, BUBBLE = 0x38, FLASH_SOUND = 0x42, SPIN = 0x3c,
            GRAB = 0x4a, POP_SOUND = 0x63, CLICK = 0x5b, PAGE = 0x56,
            CROSS_SOUND = 0x51, TICK = 0x65, CLUNK = 0x49, DOOR = 0x58, FIT = 0x3a,
            WIND = 0xce, GALE = 0xcf;
    private static final int FOYER_START = 144;
    static final int ACTION = A | C;
    static final int ACCEPT = ACTION | START;

    final Room[] rooms = Room.values();
    private final Tug live = new Tug(), practice = new Tug();
    Tug tug = live;
    private final RoomProps furniture = new RoomProps(), rehearsal = new RoomProps();
    RoomProps props = furniture;
    private Visit suspended;
    private record Visit(int x, int facing, int speed, int clock, int tipTicks, int shine, int glow, int missTime) { }
    final ModSaveSlot<Journal> slot;
    Journal journal;
    ModSaveLoadResult.Status status;
    Page page, parent, interrupted;
    Line line;
    Tip toast = Tip.NONE;
    int cursor, sound, tick, age, clock, book, tipTicks;
    int x, face, speed, foot, missTime, glow, shine, saveTime, rest, found = -1;
    private int position, parentCursor, interruptedCursor;
    boolean hasSave, mustReplace;
    private boolean waitRelease;
    boolean actionHeld;
    int lean;

    House(ModStorage storage) {
        slot = new ModSaveSlot<>(storage, "night.sav", "night.bak", new Journal.Codec());
        var read = slot.load();
        status = read.status();
        mustReplace = !slot.writable();
        journal = read.value().orElse(null);
        hasSave = journal != null;
        if (!hasSave) journal = new Journal();
        open(Page.TITLE, 0);
    }

    private void open(Page target, int choice) {
        page = target;
        cursor = choice;
        age = 0;
    }

    private void show(Line next) {
        line = next;
        open(Page.STORY, 0);
    }

    private void save() {
        // Continue must still offer this in-memory night if the very first write fails.
        hasSave = true;
        if (slot.save(journal).saved()) {
            mustReplace = false;
            status = ModSaveLoadResult.Status.VALID;
            saveTime = 58;
        } else {
            interrupted = page;
            interruptedCursor = cursor;
            open(Page.SAVE_ERROR, 0);
        }
    }

    private void resumeSave(boolean retry) {
        if (retry && !slot.retry().saved()) {
            sound = CLUNK;
            return;
        }
        if (retry) {
            mustReplace = false;
            status = ModSaveLoadResult.Status.VALID;
            saveTime = 58;
        }
        open(interrupted, interruptedCursor);
    }

    private void start() {
        if (mustReplace) slot.allowReplacement();
        journal = new Journal();
        book = 0;
        spawn(Room.HALL, FOYER_START, 1);
        show(Line.INVITATION);
        save();
    }

    private void continueNight() {
        if (journal.inLab) lab(null);
        else spawn(journal.room, journal.step == 0 ? FOYER_START : 67, 1);
    }

    private void spawn(Room room, int start, int facing) {
        props.set(room);
        journal.room = room;
        journal.inLab = false;
        position = start * 16;
        x = start;
        face = facing;
        clock = speed = foot = glow = shine = tipTicks = missTime = 0;
        found = -1;
        toast = Tip.NONE;
        waitRelease = true;
        hide();
        open(Page.ROOM, 0);
    }

    private void arrive(Room room, boolean backwards) {
        spawn(room, backwards ? 414 : 67, backwards ? -1 : 1);
        sound = DOOR;
        save();
    }

    private void hide() {
        Room r = journal.room;
        tug.hide(r.guest(journal.step), r.hidingPlace(journal.step), journal.step == 0,
                journal.hose, r == Room.DINING && journal.step == r.first);
    }

    private void lab(Line greeting) {
        journal.inLab = true;
        journal.courage = 3;
        rest = 0;
        open(Page.LAB, canBuy() ? 1 : 0);
        if (greeting != null) show(greeting);
        sound = BUBBLE;
        save();
    }

    boolean canBuy() { return !journal.hose && journal.bolts() >= Journal.HOSE_PRICE; }
    boolean playing() { return page == Page.ROOM || page == Page.ENCORE; }
    Room place() {
        if (page != Page.ENCORE) return journal.room;
        return switch (practice.guest) {
            case PORTER -> Room.HALL;
            case SCARF -> Room.CLOAK;
            case SERVICE -> Room.DINING;
        };
    }
    boolean lit() { return page != Page.ENCORE && journal.clear(journal.room); }
    boolean atLeft() { return x < 54; }
    boolean atRight() { return x > 419; }
    boolean atSecret() {
        return lit() && !journal.found(journal.room) && Math.abs(journal.room.secretX - x) <= 28;
    }
    boolean inReach() {
        return !lit() && Math.abs(tug.home - x) <= tug.reach;
    }

    private void say(Tip tip, int duration) {
        toast = tip;
        tipTicks = duration;
    }

    Tip tip() {
        if (tipTicks > 0 && tug.phase == HIDDEN && !(atSecret() && shine == 0)) return toast;
        return switch (tug.phase) {
            case HIDDEN -> {
                if (atSecret()) yield Tip.SEARCH;
                if (inReach() && missTime == 0) yield Tip.HOLD;
                if (atRight() && lit()) yield journal.room == Room.TEA && canBuy()
                        || journal.room == Room.DINING ? Tip.TO_LAB : Tip.UP;
                if (atLeft()) yield journal.room == Room.HALL ? Tip.TO_LAB : Tip.BACK;
                if (lit() && !journal.found(journal.room)) yield Tip.SPARKLE;
                if (lit()) yield journal.room == Room.DINING ? Tip.TO_LAB : Tip.NEXT;
                yield Tip.LOOK;
            }
            case PEEK -> tug.age < Tug.FIRST_PEEK ? Tip.HOLD : tug.age < Tug.CLOSE ? Tip.WAIT : Tip.GOLD;
            case FLASH, PULL -> {
                if (tug.canHeave()) yield Tip.TAP;
                if (!tug.braced()) yield tug.side > 0 ? Tip.LEFT : Tip.RIGHT;
                yield tug.tow.sliding() || tug.tow.aboutToKick() ? Tip.DIG : Tip.KEEP;
            }
            case CROSS -> Tip.TURN;
            case SLIP -> Tip.AGAIN;
            case HEAVE -> Tip.ROLL;
            case SIP, POP, CAUGHT -> tug.lid ? Tip.LID : tug.gold ? Tip.FOIL : Tip.CAUGHT;
            default -> Tip.NONE;
        };
    }

    /** The only input to a tick. The host supplies rising edges and menu repeats. */
    void step(int held, int pressed, int repeated) {
        sound = 0;
        tick++;
        age++;
        if (saveTime > 0) saveTime--;
        int direction = 0;
        if ((repeated & (LEFT | UP)) != 0) direction--;
        if ((repeated & (RIGHT | DOWN)) != 0) direction++;
        boolean back = (pressed & B) != 0;
        boolean yes = !back && (pressed & ACCEPT) != 0;
        if (playing()) {
            lean = horizontal(held);
            actionHeld = (held & ACTION) != 0;
        }
        if ((held & ACTION) == 0) waitRelease = false;
        if (!playing() && (yes || back)) sound = back ? PAGE : GRAB;
        switch (page) {
            case TITLE -> {
                cycle(direction, hasSave ? 4 : 3);
                if (back) open(Page.LEAVE, 0);
                else if (yes) {
                    if (hasSave && cursor == 0) continueNight();
                    else switch (cursor - (hasSave ? 1 : 0)) {
                        case 0 -> {
                            if (hasSave || mustReplace) open(Page.REPLACE, 0);
                            else start();
                        }
                        case 1 -> subpage(Page.HOW, 0);
                        case 2 -> open(Page.LEAVE, 0);
                    }
                }
            }
            case REPLACE -> {
                cycle(direction, 2);
                if (back || yes && cursor == 0) open(Page.TITLE, 0);
                else if (yes) start();
            }
            case SAVE_ERROR -> {
                cycle(direction, 2);
                if (yes) resumeSave(cursor == 0);
            }
            case STORY -> {
                if (age >= 15 || (pressed & START) != 0) {
                    if (yes || back) story((pressed & START) != 0 || back);
                } else sound = 0;
            }
            case ROOM -> play(held, pressed);
            case ENCORE -> {
                clock++;
                if (back || (pressed & START) != 0) endPractice(false);
                else if (tug.phase == HIDDEN) {
                    if (!waitRelease && (held & ACTION) != 0) {
                        tug.begin(x, face);
                        sound = BUBBLE;
                    }
                } else catchGuest(horizontal(held), held, pressed);
            }
            case PAUSE -> {
                cycle(direction, 6);
                if (back || (pressed & START) != 0 || yes && cursor == 0) resume();
                else if (yes) switch (cursor) {
                    case 1 -> map();
                    case 2 -> subpage(Page.BOOK, book);
                    case 3 -> lab(null);
                    case 4 -> subpage(Page.HOW, 0);
                    case 5 -> open(Page.TITLE, 0);
                }
            }
            case MAP -> {
                cycle(direction, rooms.length + 1);
                if (back) returnFromSubpage();
                else if (yes) {
                    if (cursor == rooms.length) {
                        if (journal.inLab) returnFromSubpage();
                        else lab(null);
                    } else if (journal.open(rooms[cursor])) {
                        if (rooms[cursor] == journal.room && !journal.inLab) resume();
                        else arrive(rooms[cursor], false);
                    } else sound = CLUNK;
                }
            }
            case LAB -> {
                rest++;
                cycle(direction, 4);
                if (back) map();
                else if (yes) switch (cursor) {
                    case 0 -> map();
                    case 1 -> {
                        if (journal.fitHose()) {
                            sound = FIT;
                            show(Line.HOSE);
                            save();
                        } else {
                            sound = journal.hose ? RING : CLUNK;
                            rest = 0;
                        }
                    }
                    case 2 -> subpage(Page.BOOK, book);
                    case 3 -> open(Page.TITLE, 0);
                }
            }
            case BOOK -> {
                int move = direction;
                if ((repeated & (UP | DOWN)) != 0)
                    move = cursor >= 4 ? -4 : Math.min(4, Journal.STICKERS - 1 - cursor);
                if (back) returnFromSubpage();
                else if (yes && canPractise()) startPractice();
                else {
                    cycle(yes ? 1 : move, Journal.STICKERS);
                    book = cursor;
                }
            }
            case HOW -> {
                if (back || yes && cursor == 2) returnFromSubpage();
                else cycle(yes ? 1 : direction, 3);
            }
            case RESULTS -> {
                cycle(direction, 3);
                if (back) lab(null);
                else if (yes && cursor == 2) open(Page.TITLE, 0);
                else if (yes && cursor == 1) subpage(Page.BOOK, book);
                else if (yes && journal.collected() < Journal.STICKERS) {
                    for (int i = rooms.length - 1; i >= 0; i--) {
                        if (!journal.found(rooms[i])) {
                            arrive(rooms[i], false);
                            break;
                        }
                    }
                } else if (yes) lab(null);
            }
            case LEAVE -> { }
        }
        if (playing()) {
            RoomProps.Kind hit = props.step(tug, clock, !lit() && missTime == 0);
            props.dust.step(this);
            if (hit != null && sound == 0) sound = switch (hit) {
                case COG, BELL -> CLICK;
                case BOOK -> PAGE;
                case CUP, POT, VASE -> BUBBLE;
                default -> 0;
            };
        }
    }

    boolean canPractise() { return cursor < Journal.GUESTS && journal.sticker(cursor); }

    // A sticker can be played again for foil, even from a paused pull. No
    // checkpoints, currency, room visits or rings change during the rematch.
    private void startPractice() {
        suspended = new Visit(x, face, speed, clock, tipTicks, shine, glow, missTime);
        tug = practice;
        props = rehearsal;
        tug.hide(Tug.Guest.values()[cursor], 240, false, journal.hose, false);
        x = 142;
        face = 1;
        speed = clock = tipTicks = shine = glow = missTime = 0;
        waitRelease = true;
        open(Page.ENCORE, cursor);
        props.set(place());
    }

    private void endPractice(boolean won) {
        int flag = 1 << practice.guest.ordinal();
        boolean foil = won && practice.gold && (journal.foil & flag) == 0;
        tug = live;
        props = furniture;
        x = suspended.x;
        face = suspended.facing;
        speed = suspended.speed;
        clock = suspended.clock;
        tipTicks = suspended.tipTicks;
        shine = suspended.shine;
        glow = suspended.glow;
        missTime = suspended.missTime;
        suspended = null;
        position = x * 16;
        waitRelease = true;
        open(Page.BOOK, book);
        sound = won ? POP_SOUND : PAGE;
        if (foil) {
            journal.foil |= flag;
            save();
        }
    }

    private void story(boolean skip) {
        switch (line) {
            case INVITATION -> { if (skip) resume(); else show(Line.SONIC); }
            case SONIC -> { if (skip) resume(); else show(Line.TAILS); }
            case HOSE, TEA -> open(Page.LAB, 0);
            case SUPPER -> open(Page.RESULTS, 0);
            default -> resume();
        }
    }

    private void resume() {
        open(Page.ROOM, 0);
        // If we paused while holding the shutter, give it back without a phantom press.
        waitRelease = tug.phase == HIDDEN;
    }

    private void subpage(Page target, int initial) {
        parent = page;
        parentCursor = cursor;
        open(target, initial);
    }

    private void returnFromSubpage() {
        open(parent, parentCursor);
        if (page == Page.ROOM) waitRelease = true;
    }

    private void map() {
        Room next = journal.nextRoom();
        subpage(Page.MAP, journal.open(next) ? next.ordinal() : rooms.length);
    }

    private void cycle(int direction, int count) {
        if (direction != 0) {
            cursor = Math.floorMod(cursor + direction, count);
            sound = CLICK;
        }
    }

    private int horizontal(int held) {
        return ((held & RIGHT) != 0 ? 1 : 0) - ((held & LEFT) != 0 ? 1 : 0);
    }

    private void play(int held, int pressed) {
        if ((pressed & (START | B)) != 0) {
            sound = PAGE;
            open(Page.PAUSE, 0);
            return;
        }
        clock++;
        if (glow > 0) glow--;
        if (shine > 0) shine--;
        if (missTime > 0) missTime--;
        if (tipTicks > 0) tipTicks--;
        int horizontal = horizontal(held);
        if (tug.phase != HIDDEN) {
            catchGuest(horizontal, held, pressed);
            return;
        }
        if (missTime > 0) return;
        if ((pressed & DOWN) != 0 && (held & (LEFT | RIGHT | UP | ACTION)) == 0 && speed == 0) {
            map();
            sound = PAGE;
            return;
        }
        boolean action = !waitRelease && (pressed & ACTION) != 0;
        boolean up = (pressed & UP) != 0 && horizontal == 0;
        if ((up || action) && atSecret()) {
            int n = journal.room.ordinal();
            journal.secrets |= 1 << n;
            found = n;
            book = Journal.GUESTS + n;
            shine = 88;
            say(Tip.SECRET, 88);
            sound = POP_SOUND;
            save();
            return;
        }
        if ((up || action && !inReach()) && (atLeft() || atRight())) {
            door();
            return;
        }
        if (!lit() && !waitRelease && (held & ACTION) != 0 && inReach()) {
            if (tug.home != x) face = Integer.signum(tug.home - x);
            if (tug.begin(x, face)) {
                face = tug.side;
                speed = tipTicks = 0;
                sound = BUBBLE;
                return;
            }
        }
        if (action && !lit()) say(Tip.NEARER, 70);
        walk(horizontal);
    }

    private void walk(int horizontal) {
        int max = lit() ? 68 : 40;
        if (horizontal == 0) speed -= Math.clamp(speed, -8, 8);
        else {
            face = horizontal;
            speed = Math.clamp(speed + horizontal * 5, -max, max);
        }
        position = Math.clamp(position + speed, 32 * 16, 448 * 16);
        if (position == 32 * 16 || position == 448 * 16) speed = 0;
        x = position >> 4;
        foot += Math.abs(speed);
    }

    private void door() {
        int n = journal.room.ordinal();
        if (atLeft()) {
            if (n == 0) lab(null);
            else arrive(rooms[n - 1], true);
        } else if (!lit()) {
            say(Tip.LOCKED, 72);
            sound = CLUNK;
        } else if (n + 1 == rooms.length || !journal.open(rooms[n + 1])) lab(null);
        else arrive(rooms[n + 1], false);
    }

    private void catchGuest(int direction, int held, int pressed) {
        Tug.Phase before = tug.phase;
        boolean taut = tug.canHeave();
        tug.step(direction, (held & ACTION) != 0, (pressed & ACTION) != 0);
        x = tug.sonic;
        position = x * 16;
        face = tug.side;
        if (tug.phase != before) {
            switch (tug.phase) {
                case FLASH -> sound = FLASH_SOUND;
                case CROSS -> sound = CROSS_SOUND;
                case PULL -> sound = SKID;
                case HEAVE -> sound = SPIN;
                case SLIP -> sound = CLUNK;
                case SIP -> sound = GRAB;
                case POP -> sound = POP_SOUND;
                case CAUGHT -> {
                    if (page == Page.ENCORE) endPractice(true);
                    else caught();
                }
                case ESCAPED -> {
                    if (page == Page.ENCORE) endPractice(false);
                    else escaped();
                }
                case HIDDEN -> say(Tip.HOLD, 50);
                default -> { }
            }
        } else if (tug.canHeave() && !taut) sound = TICK;
        else if (tug.stun == Tug.FREEWHEEL) sound = CLUNK;
        else if (tug.phase == PULL && tug.tow.kickStarted()) sound = SKID;
        else if (tug.phase == PEEK && tug.age == Tug.CLOSE) sound = RING;
        else if (tug.phase == POP && tug.age == 18) sound = BUBBLE;
        else if (tug.phase == HEAVE && tug.age == 6) sound = RING;
        else if (tug.phase == PEEK && tug.age == 25) sound = WIND;
        else if (tug.phase == PULL && tug.age % 18 == 8 && !tug.canHeave())
            sound = tug.tow.kicking() ? GALE : WIND;
        else if (tug.phase == SIP && tug.age == 4) sound = GALE;
    }

    private void escaped() {
        journal.courage--;
        sound = CLUNK;
        missTime = 36;
        waitRelease = true;
        say(Tip.FLEE, 90);
        hide();
        if (journal.courage <= 0) lab(Line.TEA);
        else save();
    }

    private void caught() {
        int n = tug.guest.ordinal();
        journal.step++;
        if (!tug.lid) {
            if (tug.gold) journal.foil |= 1 << n;
            book = n;
        }
        boolean lid = tug.lid;
        say(lid ? Tip.LID : tug.gold ? Tip.FOIL : Tip.CAUGHT, 36);
        waitRelease = true;
        if (lit()) glow = 54;
        sound = RING;
        hide();
        if (journal.finished()) show(Line.SUPPER);
        else if (journal.step == 1) show(Line.PORTER);
        else if (journal.step == 2) show(Line.SCARF);
        else if (canBuy()) show(Line.PART);
        else if (lid) show(Line.LID);
        save();
    }
}
