package mansion;

import org.junit.jupiter.api.Test;
import static com.openggf.mods.scene.SceneButtons.*;
import static com.openggf.mods.state.ModSaveLoadResult.Status.*;
import static mansion.House.Page.*;
import static org.junit.jupiter.api.Assertions.*;

class HouseTest {
    private final NightWalk p = new NightWalk();

    @Test void aNightFromTheTitleToTheLastStickerWithOneThumbButton() {
        p.firstWing();
        assertEquals(RESULTS, p.h.page);
        p.press(A);
        p.press(A);
        p.press(A);
        p.search();
        p.press(START);
        p.press(DOWN);
        p.press(DOWN);
        p.press(A);
        assertEquals(BOOK, p.h.page);
        assertEquals(Journal.STICKERS, p.h.journal.collected());
        assertEquals(7, p.h.journal.foil);
        var saved = new House(p.shelf);
        assertTrue(saved.journal.finished());
        assertEquals(Journal.STICKERS, saved.journal.collected());
        assertEquals(0, saved.journal.bolts());
    }

    @Test void crashDuringPullPreservesTheLastGuestAndRecoverySkipsTheBrokenGeneration() {
        p.enter();
        p.catchOne();
        p.search();
        p.next();
        p.catchOne();
        p.walkTo(265);
        p.hold(A, 60);
        p.waitFor(29);
        assertEquals(Tug.Phase.PULL, p.h.tug.phase);
        p.press(B);
        int age = p.h.tug.age;
        p.waitFor(120);
        assertEquals(age, p.h.tug.age);
        p.h = new House(p.shelf);
        p.press(START);
        assertEquals(ROOM, p.h.page);
        assertEquals(Tug.Phase.HIDDEN, p.h.tug.phase);
        assertEquals(2, p.h.journal.step);
        assertEquals(348, p.h.tug.home);
        assertTrue(p.h.journal.found(Room.HALL));
        p.shelf.files.put("night.sav", "Mansion/1|torn");
        p.h = new House(p.shelf);
        assertEquals(RECOVERED, p.h.status);
        assertEquals(1, p.h.journal.step);
        assertTrue(p.h.journal.found(Room.HALL));
        p.press(A);
        p.catchOne();
        assertEquals(VALID, new House(p.shelf).status);
    }

    @Test void olderReadersNeverEraseNewerProgressAndFailedWritesCanBeRetried() {
        String future = "Mansion/2|some day";
        p.shelf.files.put("night.sav", future);
        p.h = new House(p.shelf);
        assertEquals(INCOMPATIBLE, p.h.status);
        p.press(A);
        assertEquals(REPLACE, p.h.page);
        p.press(A);
        assertEquals(future, p.shelf.files.get("night.sav"));
        p.press(A);
        p.press(DOWN);
        p.shelf.full = true;
        p.press(A);
        assertEquals(SAVE_ERROR, p.h.page);
        assertEquals(future, p.shelf.files.get("night.sav"));
        p.shelf.full = false;
        p.press(A);
        assertEquals(STORY, p.h.page);
        assertEquals(VALID, new House(p.shelf).status);
        p.press(START);
        p.shelf.full = true;
        p.catchOne();
        assertEquals(SAVE_ERROR, p.h.page);
        p.shelf.full = false;
        p.press(A);
        assertEquals(1, new House(p.shelf).journal.bolts());
    }

    @Test void aRestKeepsGuestsAndInsufficientFundsNeverOpenTheBossDoor() {
        p.enter();
        p.catchOne();
        p.next();
        for (int i = 0; i < 3; i++) {
            p.hold(A, 104);
            p.waitFor(45);
        }
        assertEquals(House.Line.TEA, p.h.line);
        p.press(A);
        assertEquals(LAB, p.h.page);
        assertEquals(3, p.h.journal.courage);
        assertEquals(1, p.h.journal.bolts());
        p.press(DOWN);
        p.press(A);
        assertFalse(p.h.journal.hose);
    }
}
