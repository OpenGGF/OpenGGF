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
    enum Page { TITLE, REPLACE, STORY, ROOM, ENCORE, PAUSE, MAP, LAB, FITTINGS, BOOK, CHALLENGE,
        RESULTS, PHOTO, POSTCARD, BELL, HOW, SAVE_ERROR, LEAVE, EXTRAS, REPLACE_GAMES,
        LONG_INTRO, DOORS, RUN, BREAK, SCORE, CABINET, SEEK }
    enum Line {
        INVITATION, PORTER, WATCH, SCARF, PART, HOSE, LID, SUPPER, CAKE, TEA,
        FOLIO, GOGGLES, SECOND, REEL, DUET, MIRROR, STOKER, WHEEL, KEY,
        // The supper pages are read in order, with the bell between QUIET and BED.
        LAST, DOCTOR, BOAST, WARNING, MISSING, EMPTY, QUIET, BED, MINUTES, CRAYON, SPOONS,
        REBUKE, RETURN, DISHES, KIND
    }
    enum Tip { NONE, LOOK, NEARER, HOLD, WAIT, GOLD, LEFT, RIGHT, DIG, KEEP, TAP, TURN, AGAIN,
        SECRET, SEARCH, SPARKLE, NEXT, UP, LID, LOCKED, BACK, TO_LAB, CAUGHT, FOIL, FLEE, ROLL, STILL, DUCK,
        CHARGE, BOTH, HELP, GLASS, KEY, DODGE, RING, BAIT, SNAP, FITTING, LISTEN, MOVED,
        STUDY, FIND, OOPS, SPOTTED, DONE }
    // Driver SFX queue numbers, all from the running S3&K game.
    static final int RING = 0x33, SKID = 0x36, BUBBLE = 0x38, FLASH_SOUND = 0x42, SPIN = 0x3c,
            GRAB = 0x4a, POP_SOUND = 0x63, CLICK = 0x5b, PAGE = 0x56,
            CROSS_SOUND = 0x51, TICK = 0x65, CLUNK = 0x49, DOOR = 0x58, FIT = 0x3a,
            WIND = 0xce, GALE = 0xcf, RING_LOSS = 0xb9, READY = 0xa7, SPRING = 0xb1, LATCH = 0x9a;
    private static final int FOYER_START = 144;
    static final int ACTION = A | C;
    static final int ACCEPT = ACTION | START;

    final Room[] rooms = Room.values();
    private final Line[] lines = Line.values();
    final Chimes chimes = new Chimes();
    final Fitting[] fittings = Fitting.values();
    final Arrival arrival = new Arrival();
    final FirstCatch lesson = new FirstCatch();
    private final Tug live = new Tug(), practice = new Tug();
    Tug tug = live;
    private final RoomProps furniture = new RoomProps(), rehearsal = new RoomProps();
    RoomProps props = furniture;
    private Visit suspended;
    private record Visit(int x, int facing, int speed, int clock, Tip toast, int tipTicks, int shine, int glow, int missTime, int card) { }
    final ModSaveSlot<Journal> slot;
    private ModSaveSlot<?> retrySlot;
    final AfterHours after;
    Journal journal;
    ModSaveLoadResult.Status status;
    Page page, parent, interrupted;
    Line line;
    Tip toast = Tip.NONE;
    int cursor, sound, tick, age, clock, book, tipTicks;
    int x, face, speed, foot, missTime, glow, shine, saveTime, rest, found = -1;
    private int position, parentCursor, interruptedCursor;
    private Page photoReturn;
    private int photoCursor;
    int lastRoom, glint, reward, whisper;
    // Six beats of the march. Only the first arrival gets an introduction.
    static final int ENTRANCE = 150;
    int card;
    private int introduced;
    // Six stickers to a spread. Save data uses species and room IDs so
    // changing the arrangement cannot move the contents of an old book.
    final int[] spreads = {0, 1, 8, 9, 2, 10, 3, 4, 11, 12, 13, 14, 5, 6, 15, 16, 7, 17};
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
        after = new AfterHours(this, storage);
        open(Page.TITLE, 0);
    }

    void open(Page target, int choice) {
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
            mustReplace = !slot.writable();
            failed(slot);
        }
    }

    void failed(ModSaveSlot<?> owner) {
        retrySlot = owner;
        interrupted = page;
        interruptedCursor = cursor;
        open(Page.SAVE_ERROR, 0);
    }

    boolean gameWrite() { return retrySlot == after.slot; }

    void close() {
        if (slot.pending()) slot.retry();
        after.close();
    }

    private void resumeSave(boolean retry) {
        if (retry && !retrySlot.retry().saved()) {
            if (!gameWrite()) mustReplace = !slot.writable();
            sound = CLUNK;
            return;
        }
        if (retry) {
            if (gameWrite()) after.saved();
            else {
                mustReplace = false;
                status = ModSaveLoadResult.Status.VALID;
                saveTime = 58;
            }
        }
        retrySlot = null;
        open(interrupted, interruptedCursor);
    }

    private void start() {
        if (mustReplace) slot.allowReplacement();
        boolean returning = after.unlocked();
        journal = new Journal();
        journal.returning = returning;
        book = introduced = 0;
        spawn(Room.HALL, FOYER_START, 1);
        show(Line.INVITATION);
        save();
    }

    private void continueNight() {
        switch (journal.stop) {
            case SUPPER -> show(Line.DOCTOR);
            case LAB -> lab(null);
            case ROOM -> spawn(journal.room, journal.step() == 0 ? FOYER_START : 67, 1);
        }
    }

    private void spawn(Room room, int start, int facing) {
        props.set(room);
        journal.room = room;
        journal.stop = Journal.Stop.ROOM;
        position = start * 16;
        x = start;
        face = facing;
        clock = speed = foot = glow = shine = tipTicks = missTime = glint = 0;
        found = -1;
        toast = Tip.NONE;
        waitRelease = true;
        hide();
        whisper = (room == Room.GALLERY || room == Room.BOILER)
                && journal.progress(room) == room.first ? Chimes.WHISPER : 0;
        arrival.set(journal.step() == 0 ? Arrival.Beat.FIRST_CATCH : Arrival.Beat.OFF);
        open(Page.ROOM, 0);
        int bit = 1 << room.ordinal();
        card = room.boss() && journal.progress(room) == room.first && (introduced & bit) == 0 ? ENTRANCE : 0;
        introduced |= bit;
    }

    private void arrive(Room room, boolean backwards) {
        spawn(room, backwards ? 414 : 67, backwards ? -1 : 1);
        sound = DOOR;
        save();
    }

    private void hide() {
        Room r = journal.room;
        lesson.reset();
        int current = journal.progress(r);
        tug.hide(r, r.guest(current), r.hidingPlace(current), journal.step() == 0,
                journal.gear, (r == Room.DINING || r == Room.TOWER) && current == r.first);
        tug.equip(journal.fitting);
    }

    private void lab(Line greeting) {
        arrival.set(Arrival.Beat.OFF);
        journal.stop = Journal.Stop.LAB;
        journal.courage = 3;
        rest = 0;
        open(Page.LAB, canBuy() ? 1 : 0);
        if (greeting != null) show(greeting);
        sound = BUBBLE;
        save();
    }

    boolean canBuy() { return journal.canBuy(); }
    boolean playing() { return page == Page.ROOM || page == Page.ENCORE || page == Page.RUN; }
    boolean active() { return playing() || page == Page.SEEK; }
    int gear() { return page == Page.RUN ? Journal.WHEEL : journal.gear; }
    boolean hose() { return gear() >= Journal.HOSE; }
    Room place() {
        return tug == practice ? encore(practice.guest) : journal.room;
    }

    static Room encore(Tug.Guest guest) {
        return switch (guest) {
            case PORTER -> Room.HALL;
            case SCARF -> Room.CLOAK;
            case SERVICE -> Room.DINING;
            case FOLIO -> Room.LIBRARY;
            case DUET -> Room.MUSIC;
            case MIRROR -> Room.LAUNDRY;
            case STOKER -> Room.BOILER;
            case CLOCK -> Room.TOWER;
        };
    }
    boolean lit() { return tug == live && journal.clear(journal.room); }
    boolean atLeft() { return x < 54; }
    boolean atRight() { return x > 419; }
    boolean atSecret() {
        return lit() && !journal.found(journal.room) && Math.abs(journal.room.secretX - x) <= 28;
    }
    boolean inReach() {
        return !lit() && Math.abs(tug.home - x) <= tug.reach;
    }

    boolean reflected() {
        return page == Page.ROOM && !lit() && tug.guest == Tug.Guest.MIRROR && glint == 0;
    }

    boolean nearGlass() {
        return reflected() && !inReach() && Math.abs(480 - tug.home - x) <= tug.reach;
    }

    private Room forward() {
        // Both doors lead to the remaining half of a wing, even if the
        // player came in through its far end from the map.
        if (journal.room == Room.LIBRARY && !journal.clear(Room.GALLERY)) return Room.GALLERY;
        if (journal.room == Room.BOILER && !journal.clear(Room.LAUNDRY)) return Room.LAUNDRY;
        int index = journal.room.ordinal() + 1;
        if ((journal.room == Room.GALLERY || journal.room == Room.LAUNDRY) && journal.clear(rooms[index]))
            index++;
        return index < rooms.length && journal.open(rooms[index]) ? rooms[index] : null;
    }

    boolean rightToLab() { return forward() == null; }

    private void say(Tip tip, int duration) {
        toast = tip;
        tipTicks = duration;
    }

    Tip tip() {
        if (arrival.staged()) return Tip.NONE;
        if (listening()) return Tip.LISTEN;
        if (tug.lesson && tug.phase != SIP && tug.phase != POP) return lesson.tip(this);
        if (tipTicks > 0 && tug.phase == HIDDEN && !(atSecret() && shine == 0)) return toast;
        return switch (tug.phase) {
            case HIDDEN -> {
                if (atSecret()) yield Tip.SEARCH;
                if (inReach() && missTime == 0) yield Tip.HOLD;
                if (nearGlass()) yield Tip.GLASS;
                if (atRight() && lit()) yield rightToLab() ? Tip.TO_LAB : Tip.UP;
                if (atLeft()) yield journal.room == Room.HALL ? Tip.TO_LAB : Tip.BACK;
                if (lit() && !journal.found(journal.room)) yield Tip.SPARKLE;
                if (lit()) yield rightToLab() ? Tip.TO_LAB : Tip.NEXT;
                yield Tip.LOOK;
            }
            case PEEK -> tug.age >= tug.charge ? Tip.GOLD : tug.guest == Tug.Guest.CLOCK ? Tip.CHARGE
                    : tug.paired() ? Tip.BOTH : tug.age < Tug.FIRST_PEEK ? Tip.HOLD : Tip.WAIT;
            case SHUSH -> Tip.STILL;
            case STEAM -> Tip.DUCK;
            case CHORUS -> Tip.HELP;
            case DODGE -> tug.volley.loose() ? Tip.RING
                    : tug.spark > 0 ? Tip.SNAP
                    : tug.volley.targeting() ? Tip.BAIT
                    : tug.volley.hurt == 0 && tug.volley.aiming(tug.age) ? Tip.DODGE : Tip.NONE;
            case FLASH, PULL -> tipTicks > 0 && !tug.canHeave() ? toast : Tip.NONE;
            case CROSS -> Tip.TURN;
            case SLIP -> toast;
            case SIP, POP, CAUGHT -> page == Page.RUN ? Tip.CAUGHT
                    : tug.lid ? Tip.LID : tug.key ? Tip.KEY : tug.gold ? Tip.FOIL : Tip.CAUGHT;
            default -> Tip.NONE;
        };
    }

    /** One press is one tick, even if choosing a row opens another menu
     * directly under the same finger. Use the ordinary confirm path for
     * saves, locked doors, purchases and rematches. */
    void tap(MenuLayout menu, int x, int y) {
        int previous = cursor;
        int row = switch (page) {
            case TITLE -> menu.title.hit(x, y, hasSave ? 5 : 4);
            case PAUSE -> menu.pause.hit(x, y, arrival.staged() ? 4 : 6);
            case LAB -> menu.lab.hit(x, y, 5);
            case FITTINGS -> {
                int item = menu.shelfHit(x, y, fittings.length);
                if (item >= 0 && item != cursor) {
                    cursor = item;
                    yield -1;
                }
                yield item >= 0 || menu.confirmHit(x, y) ? cursor : -1;
            }
            case CHALLENGE -> {
                if (menu.arrowHit(x, y)) turnGuest(x < menu.middle ? -1 : 1);
                yield menu.confirmHit(x, y) ? cursor : -1;
            }
            case RESULTS -> menu.results.hit(x, y, 3);
            case REPLACE, SAVE_ERROR -> menu.confirm.hit(x, y, 2);
            case MAP -> {
                int floor = MenuLayout.floor(this);
                int tile = menu.tile(this, x, y);
                if (tile == rooms.length && cursor < rooms.length) lastRoom = cursor;
                if (Math.abs(y - 18) < 17 && Math.abs(Math.abs(x - menu.middle) - menu.arrow) < 18) {
                    int next = (floor + (x < menu.middle ? 2 : 1)) % 3;
                    cursor = lastRoom = MenuLayout.first(next);
                }
                yield tile;
            }
            case BOOK -> {
                // First tap reads the sticker. A second tap plays it.
                int choice = -1;
                for (int i = 0; i < 6; i++) {
                    if (Math.abs(x - menu.stickerX(i)) > menu.bookSize(29)
                            || Math.abs(y - menu.stickerY(i)) > menu.bookSize(25)) continue;
                    int next = cursor / 6 * 6 + i;
                    if (cursor == next && (canPractise() || fullBook())) choice = cursor;
                    cursor = book = next;
                    break;
                }
                if (Math.abs(y - menu.pageY()) < 15 && Math.abs(x - menu.pageX()) < menu.bookSize(28)) {
                    int jump = x < menu.pageX() ? -6 : 6;
                    cursor = book = Math.floorMod(cursor + jump, Journal.STICKERS);
                }
                yield choice;
            }
            case STORY, HOW, PHOTO, POSTCARD, BELL -> cursor;
            default -> after.tap(menu, x, y);
        };
        if (row >= 0) cursor = row;
        step(0, row >= 0 ? A : 0, 0);
        if (row < 0 && cursor != previous && sound == 0) sound = CLICK;
    }

    /** The host supplies rising edges and menu repeats. */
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
        if (playing() && card > 0 && (pressed & (B | START)) == 0) {
            // Let the music continue. Don't spend any play time, consume
            // a flash, or let the press that opened the door skip the card.
            if ((pressed & ACTION) != 0) card = 0;
            else card--;
            waitRelease = (held & ACTION) != 0;
            return;
        }
        if (!playing() && (yes || back)) sound = back ? PAGE : GRAB;
        switch (page) {
            case TITLE -> {
                cycle(direction, hasSave ? 5 : 4);
                // A second Back after closing the guide must not eject the player.
                if (back) cursor = hasSave ? 4 : 3;
                else if (yes) {
                    if (hasSave && cursor == 0) continueNight();
                    else switch (cursor - (hasSave ? 1 : 0)) {
                        case 0 -> {
                            if (hasSave || mustReplace) open(Page.REPLACE, 0);
                            else start();
                        }
                        case 1 -> subpage(Page.HOW, 0);
                        case 2 -> after.enter();
                        case 3 -> open(Page.LEAVE, 0);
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
                if (back) sound = 0;
                if (yes) resumeSave(cursor == 0);
            }
            case STORY -> {
                // Start can skip the opening walk from the invitation. Once
                // inside it has exactly the same guard and pace as Confirm.
                if (line == Line.INVITATION && (pressed & START) != 0) resume();
                else if (age < 15) sound = 0;
                else if (back && line == Line.INVITATION) resume();
                else if (back && canReread()) previousLine();
                else if (back && line == Line.DOCTOR) sound = CLUNK;
                else if (yes || back) story();
            }
            case BELL -> {
                if (back) show(Line.QUIET);
                else if (chimes.step(this, held, yes)) show(Line.BED);
            }
            case ROOM -> play(held, pressed);
            case ENCORE, RUN -> {
                clock++;
                if (tipTicks > 0) tipTicks--;
                if (back || (pressed & START) != 0) {
                    if (page == Page.RUN) after.pause();
                    else endPractice(false);
                }
                else if (tug.phase == HIDDEN) {
                    if (!waitRelease && (held & ACTION) != 0) {
                        tug.begin(x, face);
                        tipTicks = 0;
                        sound = BUBBLE;
                    }
                } else catchGuest(horizontal(held), held, pressed);
            }
            case PAUSE -> {
                cycle(direction, arrival.staged() ? 4 : 6);
                if (back || (pressed & START) != 0 || yes && cursor == 0) resume();
                else if (yes && arrival.staged()) {
                    if (cursor == 1) {
                        if (arrival.bare()) spawn(Room.HALL, FOYER_START, 1);
                        else {
                            arrival.set(Arrival.Beat.OFF);
                            resume();
                        }
                    } else if (cursor == 2) subpage(Page.HOW, 0);
                    else open(Page.TITLE, 0);
                }
                else if (yes) switch (cursor) {
                    case 1 -> map();
                    case 2 -> subpage(Page.BOOK, book);
                    case 3 -> lab(null);
                    case 4 -> subpage(Page.HOW, 0);
                    case 5 -> open(Page.TITLE, 0);
                }
            }
            case MAP -> {
                if (direction != 0) {
                    if (cursor < rooms.length) lastRoom = cursor;
                    if ((repeated & (UP | DOWN)) != 0) {
                        cursor = cursor == rooms.length ? lastRoom : rooms.length;
                        sound = CLICK;
                    } else if (cursor == rooms.length) {
                        cursor = lastRoom;
                        sound = CLICK;
                    } else cycle(direction, rooms.length);
                }
                if (back) returnFromSubpage();
                else if (yes) {
                    if (cursor == rooms.length) {
                        if (journal.inLab()) returnFromSubpage();
                        else lab(null);
                    } else if (journal.open(rooms[cursor])) {
                        if (rooms[cursor] == journal.room && !journal.inLab()) resume();
                        else arrive(rooms[cursor], false);
                    } else sound = CLUNK;
                }
            }
            case LAB -> {
                rest++;
                cycle(direction, 5);
                if (back) map();
                else if (yes) switch (cursor) {
                    case 0 -> map();
                    case 1 -> {
                        if (journal.finished()) {
                            show(Line.DOCTOR);
                        } else if (journal.fit()) {
                            sound = FIT;
                            show(switch (journal.gear) {
                                case Journal.HOSE -> Line.HOSE;
                                case Journal.REEL -> Line.REEL;
                                default -> Line.WHEEL;
                            });
                            save();
                        } else {
                            sound = journal.gear == Journal.WHEEL ? RING : CLUNK;
                            rest = 0;
                        }
                    }
                    case 2 -> subpage(Page.BOOK, book);
                    case 3 -> open(Page.FITTINGS, journal.fitting.ordinal());
                    case 4 -> open(Page.TITLE, 0);
                }
            }
            case FITTINGS -> {
                cycle(direction, fittings.length);
                if (back) open(Page.LAB, 3);
                else if (yes) {
                    Fitting part = fittings[cursor];
                    if (!part.available(journal)) sound = CLUNK;
                    else {
                        journal.fitting = part;
                        sound = FIT;
                        open(Page.LAB, 3);
                        save();
                    }
                }
            }
            case BOOK -> {
                int move = direction;
                if ((repeated & (UP | DOWN)) != 0) {
                    int cell = cursor % 6;
                    move = (cell < 4 ? 4 + cell / 2 : (cell - 4) * 3) - cell;
                }
                if (back) returnFromSubpage();
                else if (yes && canPractise()) {
                    reward = 0;
                    open(Page.CHALLENGE, cursor);
                }
                else if (yes && fullBook()) photo();
                else {
                    cycle(yes ? 1 : move, Journal.STICKERS);
                    book = cursor;
                }
            }
            case CHALLENGE -> {
                if (back) open(Page.BOOK, book);
                else if (yes) startPractice();
                else if (direction != 0) turnGuest(direction);
            }
            case HOW -> {
                if (back || yes && cursor == 3) returnFromSubpage();
                else cycle(yes ? 1 : direction, 4);
            }
            case PHOTO -> {
                if (back) open(photoReturn, photoCursor);
                else if (yes) open(Page.POSTCARD, 0);
                else if (age == 18) sound = FLASH_SOUND;
            }
            case POSTCARD -> {
                if (back) open(Page.PHOTO, 0);
                else if (yes) open(photoReturn, photoCursor);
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
                } else if (yes) photo();
            }
            case EXTRAS, REPLACE_GAMES, LONG_INTRO, DOORS, BREAK, SCORE, CABINET, SEEK ->
                    after.step(direction, (repeated & (UP | DOWN)) != 0, back, (pressed & START) != 0, yes);
            case LEAVE -> { }
        }
        if (playing()) {
            if (tug.lesson && !arrival.staged()) lesson.observe(this, (pressed & ACTION) != 0);
            if (tug.stand) {
                int spring = props.umbrella.step(tug, clock);
                if (sound == 0) sound = spring;
            }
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

    private void bookmark(int id) {
        for (int i = 0; i < spreads.length; i++) if (spreads[i] == id) book = i;
    }

    boolean fullBook() { return journal.collected() == Journal.STICKERS; }

    private void photo() {
        photoReturn = page;
        photoCursor = cursor;
        open(Page.PHOTO, 0);
    }

    boolean canPractise() {
        int id = spreads[cursor];
        return id < Journal.GUESTS && journal.sticker(id);
    }

    private void turnGuest(int direction) {
        do cycle(direction, Journal.STICKERS); while (!canPractise());
        book = cursor;
        reward = 0;
    }

    // A sticker can be played again for foil, even from a paused pull. No
    // checkpoints, currency, room visits or rings change during the rematch.
    private void startPractice() {
        suspended = new Visit(x, face, speed, clock, toast, tipTicks, shine, glow, missTime, card);
        stage(Tug.Guest.values()[spreads[cursor]], Page.ENCORE, journal.gear, journal.fitting);
    }

    void startRun(Tug.Guest guest, Games.Rule rule) {
        stage(guest, Page.RUN, Journal.WHEEL, Fitting.BARE);
        tug.dare(rule);
        sound = DOOR;
    }

    void endRun() {
        tug = live;
        props = furniture;
        card = 0;
        waitRelease = true;
    }

    private void stage(Tug.Guest guest, Page target, int gear, Fitting fitting) {
        tug = practice;
        props = rehearsal;
        tug.hide(encore(guest), guest, 240, false, gear, false);
        tug.equip(fitting);
        x = 142;
        face = 1;
        speed = clock = tipTicks = shine = glow = missTime = 0;
        waitRelease = true;
        open(target, cursor);
        card = place().boss() ? ENTRANCE : 0;
        props.set(place());
    }

    private void endPractice(boolean won) {
        int flag = 1 << practice.guest.ordinal();
        reward = !won ? 0 : (practice.gold && (journal.foil & flag) == 0 ? 1 : 0)
                | (practice.clean && (journal.clean & flag) == 0 ? 2 : 0)
                | (practice.trick && (journal.tricks & flag) == 0 ? 4 : 0);
        boolean earned = won && journal.stamp(practice);
        tug = live;
        props = furniture;
        x = suspended.x;
        face = suspended.facing;
        speed = suspended.speed;
        clock = suspended.clock;
        toast = suspended.toast;
        tipTicks = suspended.tipTicks;
        shine = suspended.shine;
        glow = suspended.glow;
        missTime = suspended.missTime;
        card = suspended.card;
        suspended = null;
        position = x * 16;
        waitRelease = true;
        open(Page.CHALLENGE, book);
        sound = won ? POP_SOUND : PAGE;
        if (earned) save();
    }

    boolean canReread() {
        return line == Line.WATCH || line == Line.CAKE || line == Line.GOGGLES
                || journal.finished() && (line != Line.DOCTOR || journal.inLab());
    }

    boolean showingClue() {
        return line == Line.CAKE || line == Line.FOLIO || line == Line.GOGGLES || line == Line.MIRROR;
    }

    int clueSide() { return x < 240 ? 1 : -1; }

    private void previousLine() {
        if (line == Line.DOCTOR) open(Page.LAB, 1);
        else show(lines[line.ordinal() - 1]);
    }

    private void story() {
        if (line == Line.KIND) {
            open(Page.RESULTS, 0);
            if (journal.stop == Journal.Stop.SUPPER) {
                journal.stop = Journal.Stop.LAB;
                save();
            }
            return;
        }
        switch (line) {
            case INVITATION -> {
                resume();
                arrival.set(Arrival.Beat.WALK);
                x = 51;
                sound = DOOR;
            }
            case PORTER -> show(Line.WATCH);
            case WATCH -> {
                arrival.set(Arrival.Beat.EXIT);
                resume();
                face = x < Arrival.BENCH_X ? 1 : -1;
            }
            case HOSE, REEL, WHEEL, TEA -> open(Page.LAB, 0);
            case SUPPER -> show(Line.CAKE);
            case FOLIO -> show(Line.GOGGLES);
            case QUIET -> {
                chimes.reset();
                open(Page.BELL, 0);
            }
            default -> {
                if (journal.finished()) show(lines[line.ordinal() + 1]);
                else resume();
            }
        }
    }

    private void resume() {
        open(Page.ROOM, 0);
        // If we paused while holding the shutter, give it back without a phantom press.
        waitRelease = tug.phase == HIDDEN;
    }

    void subpage(Page target, int initial) {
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
        lastRoom = next.ordinal();
        subpage(Page.MAP, journal.open(next) ? lastRoom : rooms.length);
    }

    void cycle(int direction, int count) {
        if (direction != 0) {
            cursor = Math.floorMod(cursor + direction, count);
            sound = CLICK;
        }
    }

    private int horizontal(int held) {
        return ((held & RIGHT) != 0 ? 1 : 0) - ((held & LEFT) != 0 ? 1 : 0);
    }

    boolean listening() { return whisper > 0 && page == Page.ROOM; }

    private void play(int held, int pressed) {
        if ((pressed & (START | B)) != 0) {
            sound = PAGE;
            open(Page.PAUSE, 0);
            return;
        }
        clock++;
        if (glow > 0) glow--;
        if (shine > 0 && --shine == 0 && fullBook()) {
            photo();
            return;
        }
        if (glint > 0) glint--;
        if (missTime > 0) missTime--;
        if (tipTicks > 0) tipTicks--;
        int horizontal = horizontal(held);
        if (arrival.staged()) {
            arrival.step(this, horizontal);
            position = x * 16;
            waitRelease = arrival.staged() && actionHeld;
            return;
        }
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
        if (listening()) {
            // A fake call has no answering horn. An early press sends
            // the guest to the other end of the wall, never costs a ring
            // and never traps a player who needs to visit the map.
            if (whisper == Chimes.WHISPER) sound = Arrival.BREATH;
            if (action) {
                tug.home = tug.x = x < 240 ? 360 : 120;
                whisper = 0;
                waitRelease = true;
                say(Tip.MOVED, 94);
                sound = CROSS_SOUND;
            } else if (--whisper == 0) {
                sound = LATCH;
                glint = 80;
            }
            walk(horizontal);
            return;
        }
        if ((up || action) && atSecret()) {
            int n = journal.room.ordinal();
            journal.secrets |= 1 << n;
            found = n;
            bookmark(Journal.GUESTS + n);
            shine = 88;
            say(Tip.SECRET, 88);
            for (Fitting part : fittings)
                if (part.source() == journal.room) say(Tip.FITTING, 120);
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
        if (action && nearGlass()) {
            glint = 170;
            say(Tip.GLASS, 50);
            sound = BUBBLE;
        } else if (action && !lit()) say(Tip.NEARER, 70);
        walk(horizontal);
    }

    private void walk(int horizontal) {
        int max = lit() ? 68 : tug.fitting == Fitting.SOCK ? 30 : 40;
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
        } else if (rightToLab()) lab(null);
        else arrive(forward(), false);
    }

    private void catchGuest(int direction, int held, int pressed) {
        Tug.Phase before = tug.phase;
        boolean taut = tug.canHeave();
        tug.step(direction, (held & ACTION) != 0, (pressed & ACTION) != 0, (held & DOWN) != 0);
        x = tug.sonic;
        position = x * 16;
        face = tug.side;
        if (before == DODGE && tug.phase != DODGE && tug.volley.loose() && page == Page.RUN) {
            after.hit(false);
            if (page != Page.RUN) return;
        }
        if (before == DODGE && tug.phase != DODGE && tug.volley.loose() && page == Page.ROOM) {
            // Keep the checkpoint valid even during a chance to retrieve
            // the last ring. Rematches cannot spend the real night's rings.
            if (--journal.courage == 0) {
                lab(Line.TEA);
                return;
            }
            save();
        }
        if (tug.phase != before) {
            switch (tug.phase) {
                case FLASH -> sound = FLASH_SOUND;
                case CROSS -> sound = CROSS_SOUND;
                case SHUSH -> sound = PAGE;
                case STEAM -> sound = GALE;
                case CHORUS -> sound = FIT;
                case SNAG -> sound = SPRING;
                case DODGE -> {
                    tipTicks = 0;
                    sound = WIND;
                }
                case PULL -> {
                    if (before != SLIP) tipTicks = 0;
                    sound = SKID;
                }
                case HEAVE -> {
                    tipTicks = 0;
                    sound = SPIN;
                }
                case SLIP -> {
                    // Keep the reason on screen through the recoil and into the retry.
                    say(switch (before) {
                        case SHUSH -> Tip.STILL;
                        case STEAM -> Tip.DUCK;
                        default -> tug.goldAge >= tug.window() ? Tip.AGAIN : tug.side > 0 ? Tip.LEFT : Tip.RIGHT;
                    }, 78);
                    sound = CLUNK;
                }
                case SIP -> sound = GRAB;
                case POP -> sound = POP_SOUND;
                case CAUGHT -> {
                    if (page == Page.ENCORE) endPractice(true);
                    else if (page == Page.RUN) after.caught();
                    else caught();
                }
                case ESCAPED -> {
                    if (page == Page.ENCORE) endPractice(false);
                    else if (page == Page.RUN) after.hit(true);
                    else escaped();
                }
                case HIDDEN -> say(tug.guest == Tug.Guest.CLOCK ? Tip.CHARGE
                        : tug.paired() ? Tip.BOTH : Tip.HOLD, 75);
                default -> { }
            }
        } else if (tug.phase == DODGE) {
            Volley v = tug.volley;
            if (v.hurt == 1) sound = v.deflected ? SPRING : RING_LOSS;
            else if (tug.spark == 42) sound = LATCH;
            else if (v.reclaimed == 1) sound = RING;
            else if (v.lock) sound = READY;
            else if (v.launch) sound = CROSS_SOUND;
            else if (v.crash) sound = CLUNK;
        } else if (tug.canHeave() && !taut) sound = TICK;
        else if (tug.stun > 0 && (pressed & ACTION) != 0) sound = CLUNK;
        else if (tug.phase == PULL && tug.tow.kickStarted()) sound = SKID;
        else if (tug.phase == PEEK && tug.age == tug.charge) sound = RING;
        else if (tug.phase == POP && tug.age == 18) sound = BUBBLE;
        else if (tug.lesson && tug.phase == POP && tug.age == Tug.FIRST_BOLT) sound = CLICK;
        else if (tug.phase == HEAVE && tug.age == 6) sound = RING;
        else if (tug.phase == PEEK && tug.age == 25) sound = WIND;
        else if (tug.phase == PULL && tug.age % 18 == 8 && !tug.canHeave())
            sound = tug.tow.kicking() ? GALE : WIND;
        else if (tug.phase == SIP && tug.age == 4) sound = GALE;
        else if (tug.phase == CHORUS && tug.age % 9 == 5 && tug.age < 64) sound = BUBBLE;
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
        boolean debut = !journal.sticker(n);
        int punch = journal.catchNext();
        if (!tug.obstacle()) {
            journal.stamp(tug);
            bookmark(n);
        }
        say(tug.lid ? Tip.LID : tug.key ? Tip.KEY : tug.gold ? Tip.FOIL : Tip.CAUGHT, 36);
        waitRelease = true;
        if (lit()) glow = 54;
        glint = 0;
        sound = RING;
        hide();
        Line scene = switch (punch) {
            case 1 -> Line.PORTER;
            case 2 -> Line.SCARF;
            case 5 -> Line.PART;
            case 6 -> Line.LID;
            case 7 -> Line.SUPPER;
            case 8, 10 -> debut ? Line.FOLIO : null;
            case 9, 11 -> journal.canBuy() ? Line.SECOND : null;
            case 12 -> Line.DUET;
            case 13 -> debut ? Line.MIRROR : null;
            case 14, 16 -> journal.canBuy() ? Line.LAST : punch == 16 && debut ? Line.MIRROR : null;
            case 15 -> Line.STOKER;
            case 17 -> Line.KEY;
            case 18 -> Line.DOCTOR;
            default -> null;
        };
        if (scene == Line.DOCTOR) journal.stop = Journal.Stop.SUPPER;
        if (scene != null) show(scene);
        save();
    }
}
