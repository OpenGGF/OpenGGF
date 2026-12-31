package mansion;

import com.openggf.mods.scene.SceneStorage;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.IntConsumer;

import static com.openggf.mods.scene.SceneButtons.*;
import static mansion.House.Page.*;
import static mansion.Tug.Phase.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Controller route for the complete game, from the example's playthrough test.
 * Run with no arguments to emit ExampleModCapture input for an empty save,
 * or choose the opening with "quick" or "hints". "dodge" and "umbrella"
 * take the same route to the Cloakroom and play the two finishes. "dust"
 * turns the torch back and forth in the same room. "seek" and "long"
 * show each game. "tour" plays everything from an empty save.
 * Both the test and the recording play the house exclusively through step().
 */
final class NightWalk {
    public static void main(String[] args) {
        NightWalk walk = new NightWalk();
        System.out.println("frame,held,pressed");
        walk.record = mask -> {
            if (mask != 0) System.out.println(walk.h.tick + "," + mask + "," + (mask & ~walk.previous));
        };
        if (args.length == 0) walk.finishNight();
        else if (args[0].equals("tour")) walk.tour();
        else if (args[0].equals("seek")) {
            walk.extras();
            walk.press(A);
            walk.waitFor(94);
            walk.press(A);
            walk.spot();
        } else if (args[0].equals("long")) {
            walk.finishNight();
            walk.press(START);
            walk.press(UP);
            walk.press(A);
            walk.extras();
            walk.longNight();
            walk.riskAll();
        }
        else if (args[0].equals("dodge") || args[0].equals("umbrella") || args[0].equals("dust")) {
            walk.press(START);
            walk.press(START);
            walk.catchOne();
            walk.next();
            if (args[0].equals("dust")) {
                walk.waitFor(74);
                walk.walkTo(335);
                walk.waitFor(43);
                walk.walkTo(140);
                walk.waitFor(31);
                walk.walkTo(258);
                walk.waitFor(86);
            } else walk.reelIn(66, args[0].equals("umbrella"));
        } else {
            boolean hints = switch (args[0]) {
                case "hints" -> true;
                case "quick" -> false;
                default -> throw new IllegalArgumentException("Expected quick, hints, dodge, umbrella, dust, seek, long, tour or no argument");
            };
            walk.enter(hints);
            if (hints) walk.fumble();
            else walk.catchOne();
            walk.waitFor(70);
        }
        // Gaps are neutral. Keep the final tick even when no button is down.
        if (walk.previous == 0) System.out.println((walk.h.tick - 1) + ",0,0");
    }

    static final class Shelf implements SceneStorage {
        final Map<String, String> files = new HashMap<>();
        boolean full;
        @Override public Optional<String> read(String name) { return Optional.ofNullable(files.get(name)); }
        @Override public boolean write(String name, String text) {
            if (full) return false;
            files.put(name, text);
            return true;
        }
        @Override public boolean delete(String name) { throw new AssertionError(name); }
        @Override public List<String> list() { return List.copyOf(files.keySet()); }
        @Override public Optional<byte[]> readBytes(String name) { throw new AssertionError(name); }
        @Override public boolean writeBytes(String name, byte[] data) { throw new AssertionError(name); }
    }

    final Shelf shelf = new Shelf();
    House h = new House(shelf);
    private int previous;
    IntConsumer record = unused -> { };

    void hold(int mask, int count) {
        for (int i = 0; i < count; i++) {
            record.accept(mask);
            int pressed = mask & ~previous;
            h.step(mask, pressed, pressed & DIRECTIONS);
            previous = mask;
        }
    }

    void waitFor(int count) { hold(0, count); }

    void press(int mask) {
        hold(mask, 1);
        waitFor(3);
    }

    void enter() { enter(false); }

    void enter(boolean fumble) {
        assertEquals(TITLE, h.page);
        waitFor(98);
        press(START);
        assertEquals(STORY, h.page);
        waitFor(184);
        press(A);
        assertEquals(Arrival.Beat.WALK, h.arrival.beat);
        for (int i = 0; i < 1400 && h.arrival.staged(); i++) {
            int mask = 0;
            if (h.tug.phase == DODGE) {
                Volley v = h.tug.volley;
                for (int j = 0; j < v.count; j++) {
                    Volley.Shot shot = v.shots[j];
                    if (fumble && j == 0 || !shot.active() || shot.sinceLock() < 12) continue;
                    int dir = shot.target > 199 ? -1 : 1;
                    if ((h.x - shot.target) * dir < 48) mask = dir < 0 ? LEFT : RIGHT;
                }
            }
            hold(mask, 1);
        }
        assertEquals(ROOM, h.page);
        assertEquals(Arrival.Beat.FIRST_CATCH, h.arrival.beat);
        assertEquals(fumble ? 1 : 0, h.arrival.knocks);
        assertTrue(h.inReach());
    }

    void fumble() {
        waitFor(235);
        hold(A, 256);
        waitFor(64);
        hold(RIGHT, 60);
        waitFor(123);
        hold(LEFT, 249);
        assertTrue(h.tug.canHeave());
        hold(LEFT | A, 3);
        for (int i = 0; i < 200 && !(h.tug.canHeave() && h.tug.goldAge >= 12); i++) hold(LEFT, 1);
        hold(LEFT | A, 4);
        waitFor(314);
        assertEquals(1, h.journal.step());
        press(A);
        waitFor(120);
        press(A);
        farewell();
    }

    private void farewell() {
        for (int i = 0; i < 300 && h.arrival.beat == Arrival.Beat.EXIT; i++) waitFor(1);
    }

    void walkTo(int target) {
        int dir = target < h.x ? LEFT : RIGHT;
        for (int i = 0; i < 220 && Math.abs(target - h.x) > 12; i++) hold(dir, 1);
        waitFor(12);
        assertTrue(Math.abs(target - h.x) < 21, () -> "At " + h.x + " heading to " + target);
    }

    void catchOne() { catchOne(66); }

    void catchOne(int shade) {
        reelIn(shade);
        readScene(A);
        farewell();
        waitFor(35);
    }

    void readScene(int confirm) {
        for (int i = 0; i < 24 && (h.page == STORY || h.page == BELL); i++) {
            if (h.page == BELL) waitFor(2 * Chimes.BEAT + 56);
            press(confirm);
            if (h.page == STORY) waitFor(118);
        }
    }

    void reelIn(int shade) { reelIn(shade, false); }

    void reelIn(int shade, boolean bait) {
        boolean rematch = h.page == ENCORE;
        boolean expedition = h.page == RUN;
        boolean snagged = false;
        if (!rematch && !expedition) assertEquals(ROOM, h.page);
        int before = h.journal.step();
        waitFor(h.card);
        if (h.listening()) waitFor(h.whisper);
        if (!h.inReach()) walkTo(h.tug.home - 76);
        waitFor(25);
        hold(A, shade);
        assertEquals(PEEK, h.tug.phase);
        waitFor(14);
        assertEquals(FLASH, h.tug.phase);
        for (int i = 0; h.journal.step() == before && (!rematch || h.page == ENCORE)
                && (!expedition || h.page == RUN) && i < 1580; i++) {
            int lean = h.tug.side > 0 ? LEFT : RIGHT;
            if (bait && h.tug.phase == DODGE && h.tug.volley.targeting()) {
                int dx = h.tug.volley.plate - h.x;
                hold(h.tug.age < 28 || Math.abs(dx) <= 6 ? 0 : dx > 0 ? RIGHT : LEFT, 1);
            } else if (h.tug.phase == SNAG) {
                snagged = true;
                hold(h.tug.goldAge == 13 ? A : 0, 1);
            } else if (h.tug.phase == DODGE) {
                int run = dodge(h.tug);
                hold(run < 0 ? LEFT : run > 0 ? RIGHT : 0, 1);
            } else if (h.tug.phase == SHUSH) waitFor(1);
            else if (h.tug.phase == STEAM) hold(h.tug.age >= 14 ? DOWN : 0, 1);
            else if (h.tug.canHeave() && h.tug.goldAge == 13) hold(lean | A, 1);
            else if (h.tug.phase == SIP || h.tug.phase == POP) waitFor(1);
            else hold(lean, 1);
        }
        if (!expedition && (!bait || !rematch)) assertEquals(bait, snagged);
        assertEquals(rematch || expedition ? before : before + 1, h.journal.step(),
                () -> h.page + " " + h.journal.room + " " + h.tug.phase + " at " + h.tug.hits);
        waitFor(before == 0 && !rematch ? 161 : 95);
    }

    // Read the closed marks on the floor. Run to the nearer clear side
    // with a little braking room, and wait for the second dancer to aim.
    static int dodge(Tug t) {
        Volley v = t.volley;
        if (v.loose()) return t.sonic < v.ringX ? 1 : -1;
        int low = 480, high = 0;
        for (int i = 0; i < v.count; i++) {
            Volley.Shot s = v.shots[i];
            if (!s.active() || s.sinceLock() < 12) continue;
            low = Math.min(low, s.target - Volley.RADIUS);
            high = Math.max(high, s.target + Volley.RADIUS);
        }
        // Get the entire horn out of the way of a single falling prop.
        // Leave space to double back when a second throw is coming.
        int clearance = v.count == 1 ? 28 : 6;
        if (t.sonic < low - clearance || t.sonic > high + clearance) return 0;
        return high > 345 || low >= 130 && t.sonic - low < high - t.sonic ? -1 : 1;
    }

    void search() {
        assertTrue(h.lit());
        walkTo(h.journal.room.secretX);
        assertTrue(h.atSecret());
        press(A);
        assertTrue(h.journal.found(h.journal.room));
        waitFor(84);
    }

    void extras() {
        assertEquals(TITLE, h.page);
        waitFor(80);
        press(UP);
        press(UP);
        press(A);
        assertEquals(EXTRAS, h.page);
        waitFor(90);
    }

    void longNight() {
        press(DOWN);
        press(A);
        if (h.page == LONG_INTRO) {
            waitFor(164);
            press(A);
        }
    }

    void riskAll() {
        int doors = 0;
        while (h.page == DOORS && ++doors <= 7) {
            waitFor(55);
            if (!h.after.games.finale()) press(RIGHT);
            waitFor(87);
            press(A);
            assertEquals(RUN, h.page);
            reelIn(75);
        }
        assertEquals(SCORE, h.page);
        waitFor(130);
    }

    void spot() {
        assertEquals(SEEK, h.page);
        HideAndSeek s = h.after.seek;
        for (int round = 0; round < 3; round++) {
            var before = new RoomProps.Kind[s.places()];
            for (int i = 0; i < before.length; i++) before[i] = s.item(i);
            waitFor(129);
            press(A);
            waitFor(106);
            assertEquals(HideAndSeek.Beat.FIND, s.beat);
            int id = -1;
            for (int i = 0; i < before.length; i++) {
                if (s.item(i) != before[i]) {
                    assertEquals(-1, id);
                    id = i;
                }
            }
            assertTrue(id >= 0);
            for (int i = 0; i < 6 && s.selected != id; i++) {
                press(s.selected < id ? RIGHT : LEFT);
                waitFor(15);
            }
            press(A);
            assertEquals(HideAndSeek.Beat.FOUND, s.beat);
            waitFor(91);
            press(A);
        }
        assertEquals(CABINET, h.page);
    }

    void next() {
        walkTo(444);
        press(UP);
        waitFor(28);
    }

    void firstWing() {
        enter();
        catchOne();
        search();
        next();
        assertEquals(Room.CLOAK, h.journal.room);
        catchOne();
        catchOne();
        search();
        next();
        assertEquals(Room.TEA, h.journal.room);
        catchOne();
        catchOne();
        search();
        assertFalse(h.journal.open(Room.DINING));
        next();
        assertEquals(LAB, h.page);
        assertEquals(Journal.PRICE, h.journal.bolts());
        waitFor(64);
        press(A);
        assertTrue(h.journal.hose());
        assertEquals(0, h.journal.bolts());
        waitFor(96);
        press(A);
        waitFor(36);
        press(A);
        assertEquals(MAP, h.page);
        waitFor(75);
        press(A);
        assertEquals(Room.DINING, h.journal.room);
        assertTrue(h.tug.lid);
        catchOne();
        assertFalse(h.tug.lid);
        assertFalse(h.lit());
        catchOne();
    }

    void upgradeAndVisit(Room destination) {
        assertEquals(LAB, h.page);
        assertEquals(Journal.PRICE, h.journal.bolts());
        assertFalse(h.journal.open(destination));
        waitFor(80);
        press(A);
        assertEquals(STORY, h.page);
        assertTrue(h.journal.open(destination));
        assertEquals(0, h.journal.bolts());
        waitFor(110);
        press(C);
        waitFor(48);
        press(A);
        assertEquals(MAP, h.page);
        waitFor(95);
        press(A);
        assertEquals(ROOM, h.page);
        assertEquals(destination, h.journal.room);
    }

    /** One uninterrupted input movie for the scene host, including a
     * fitting, the eight tricks, all thirty finds and a thirteen-hour run. */
    void tour() {
        finishNight();
        waitFor(60);
        press(START);
        for (int i = 0; i < 3; i++) press(DOWN);
        press(A);
        assertEquals(LAB, h.page);
        waitFor(91);
        press(UP);
        press(UP);
        press(A);
        assertEquals(FITTINGS, h.page);
        waitFor(49);
        for (int i = 0; i < Fitting.FORK.ordinal(); i++) {
            press(RIGHT);
            waitFor(80);
        }
        press(A);
        assertEquals(Fitting.FORK, h.journal.fitting);
        waitFor(76);
        press(UP);
        press(A);
        assertEquals(BOOK, h.page);
        waitFor(90);
        for (int i = 0; i < Journal.STICKERS && h.cursor != 0; i++) press(RIGHT);
        press(A);
        for (Tug.Guest g : Tug.Guest.values()) {
            assertEquals(CHALLENGE, h.page);
            assertEquals(g.ordinal(), h.spreads[h.cursor]);
            waitFor(127);
            press(A);
            reelIn(g == Tug.Guest.PORTER ? 27 : g == Tug.Guest.CLOCK ? 76 : 64, g != Tug.Guest.PORTER);
            waitFor(26);
            press(RIGHT);
        }
        assertEquals(24, h.journal.ribbons());
        press(B);
        press(B);
        assertEquals(LAB, h.page);
        press(DOWN);
        press(DOWN);
        press(A);
        extras();
        press(A);
        for (int i = 0; i < h.rooms.length; i++) {
            waitFor(84);
            press(A);
            spot();
            press(RIGHT);
        }
        assertEquals(30, Integer.bitCount(h.after.games.stars));
        waitFor(60);
        press(B);
        longNight();
        riskAll();
        assertEquals(13, h.after.games.best);
    }

    void finishNight() {
        firstWing();
        search();
        next();
        assertEquals(Room.GALLERY, h.journal.room);
        catchOne();
        catchOne();
        search();
        next();
        assertEquals(Room.LIBRARY, h.journal.room);
        catchOne();
        catchOne();
        search();
        next();
        upgradeAndVisit(Room.MUSIC);
        catchOne();
        search();
        next();
        assertEquals(Room.LAUNDRY, h.journal.room);
        assertTrue(h.nearGlass());
        assertEquals(House.Tip.GLASS, h.tip());
        assertNotEquals(Prompt.Cue.HOLD, Prompt.cue(h, 0));
        press(A);
        assertEquals(HIDDEN, h.tug.phase);
        waitFor(35);
        catchOne();
        catchOne();
        search();
        next();
        assertEquals(Room.BOILER, h.journal.room);
        catchOne();
        catchOne();
        search();
        next();
        upgradeAndVisit(Room.TOWER);
        catchOne(76);
        assertFalse(h.tug.key);
        assertFalse(h.journal.finished());
        catchOne(75);
        assertEquals(RESULTS, h.page);
        waitFor(135);
        press(A);
        search();
        waitFor(145);
        assertEquals(PHOTO, h.page);
        press(A);
        assertEquals(POSTCARD, h.page);
        waitFor(188);
        press(A);
    }
}
