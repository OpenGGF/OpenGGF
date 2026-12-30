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

/** A reusable controller recording. All changes to the house go through step(). */
final class NightWalk {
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

    void enter() {
        assertEquals(TITLE, h.page);
        waitFor(75);
        press(START);
        assertEquals(STORY, h.page);
        waitFor(90);
        press(A);
        waitFor(86);
        press(A);
        waitFor(98);
        press(C);
        assertEquals(ROOM, h.page);
    }

    void walkTo(int target) {
        int dir = target < h.x ? LEFT : RIGHT;
        for (int i = 0; i < 220 && Math.abs(target - h.x) > 12; i++) hold(dir, 1);
        waitFor(12);
        assertTrue(Math.abs(target - h.x) < 21, () -> "At " + h.x + " heading to " + target);
    }

    void catchOne() { catchOne(66); }

    void catchOne(int shade) {
        boolean rematch = h.page == ENCORE;
        if (!rematch) assertEquals(ROOM, h.page);
        int before = h.journal.step;
        if (!h.inReach()) walkTo(h.tug.home - 76);
        waitFor(25);
        hold(A, shade);
        assertEquals(PEEK, h.tug.phase);
        waitFor(14);
        assertEquals(FLASH, h.tug.phase);
        for (int i = 0; h.journal.step == before && (!rematch || h.page == ENCORE) && i < 600; i++) {
            int lean = h.tug.side > 0 ? LEFT : RIGHT;
            if (h.tug.phase == PULL && h.tug.age == h.tug.ready() + 9) hold(lean | A, 1);
            else if (h.tug.phase == SIP || h.tug.phase == POP) waitFor(1);
            else hold(lean, 1);
        }
        assertEquals(rematch ? before : before + 1, h.journal.step);
        waitFor(95);
        if (h.page == STORY) press(A);
        waitFor(35);
    }

    void search() {
        assertTrue(h.lit());
        walkTo(h.journal.room.secretX);
        assertTrue(h.atSecret());
        press(A);
        assertTrue(h.journal.found(h.journal.room));
        waitFor(84);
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
        assertEquals(Journal.HOSE_PRICE, h.journal.bolts());
        waitFor(64);
        press(A);
        assertTrue(h.journal.hose);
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
}
