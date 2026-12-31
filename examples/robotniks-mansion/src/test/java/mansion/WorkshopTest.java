package mansion;

import org.junit.jupiter.api.Test;

import static com.openggf.mods.scene.SceneButtons.*;
import static mansion.House.Page.*;
import static mansion.Tug.Phase.*;
import static org.junit.jupiter.api.Assertions.*;

class WorkshopTest {
    private final NightWalk p = new NightWalk();

    private void start(String entry) {
        p.shelf.files.put("night.sav", entry);
        p.h = new House(p.shelf);
        assertTrue(p.h.hasSave);
        p.press(A);
    }

    @Test void everyOldLandingKeepsItsPurseAndTheRightNextGuest() {
        var codec = new Journal.Codec();
        for (int step = 0; step <= 18; step++) {
            Room at = Room.HALL;
            for (Room r : Room.values()) if (step > r.first) at = r;
            int earned = Math.min(16, step) - (step > 5 ? 1 : 0);
            for (int version = step <= 7 ? 1 : 2; version <= 2; version++) {
                String old = "Mansion/" + version + "|" + at.id + "|" + step + "|0|0|2|" + at.gear + "|0";
                Journal j = codec.decode(old).value().orElseThrow();
                Journal copy = codec.decode(codec.encode(j)).value().orElseThrow();
                assertEquals(earned - 5 * at.gear, copy.bolts());
                assertEquals(step, copy.step());
                for (Room r : Room.values())
                    assertEquals(Math.clamp(step, r.first, r.end), copy.progress(r));
            }
        }
        // A stolen second punch, an unearned ribbon and an unfound fitting.
        for (String fields : new String[]{"5|0|0|3|0|0|0|0|bare", "1|0|0|3|0|0|2|0|bare", "1|0|0|3|0|0|0|0|cloak"})
            assertTrue(codec.decode("Mansion/3|hall|" + fields).value().isEmpty());
    }

    @Test void bothWingsCanBePlayedBackwardsAndInterruptedBetweenGuests() {
        start("Mansion/2|banquet|7|15|7|3|1|0");
        for (Room far : new Room[]{Room.LIBRARY, Room.BOILER}) {
            p.press(DOWN);
            p.press(RIGHT);
            p.press(A);
            assertEquals(far, p.h.place());
            int id = p.h.tug.guest.ordinal();
            p.catchOne();
            p.h = new House(p.shelf);
            p.press(A);
            assertEquals(far, p.h.place());
            assertTrue(p.h.journal.sticker(id));
            assertEquals(far.guest(far.first + 1), p.h.tug.guest);
            p.catchOne();
            p.next();
            assertEquals(far == Room.LIBRARY ? Room.GALLERY : Room.LAUNDRY, p.h.place());
            p.catchOne();
            p.catchOne();
            p.next();
            p.upgradeAndVisit(far == Room.LIBRARY ? Room.MUSIC : Room.TOWER);
            if (far == Room.LIBRARY) p.catchOne();
        }
        p.catchOne(76);
        p.catchOne(75);
        assertEquals(RESULTS, p.h.page);
        assertEquals(255, p.h.journal.foil);
    }

    @Test void earnAllPinsWithOneButtonAndReturnToTheSameLanding() {
        start("Mansion/2|tower|18|1023|0|3|3|1");
        p.press(DOWN);
        p.press(DOWN);
        p.press(A);
        p.press(A);
        assertEquals(CHALLENGE, p.h.page);
        for (Tug.Guest g : Tug.Guest.values()) {
            assertEquals(g.ordinal(), p.h.spreads[p.h.cursor]);
            if (g == Tug.Guest.PORTER) {
                p.press(A);
                p.reelIn(27);
            }
            p.press(A);
            p.reelIn(g == Tug.Guest.CLOCK ? 76 : 64, g != Tug.Guest.PORTER);
            assertEquals(CHALLENGE, p.h.page);
            assertEquals(3 * (g.ordinal() + 1), p.h.journal.ribbons(), g.name());
            p.press(RIGHT);
        }
        Journal saved = new House(p.shelf).journal;
        assertEquals(24, saved.ribbons());
        assertTrue(saved.inLab());
        assertEquals(Room.TOWER, saved.room);
        assertEquals(3, saved.courage);
        assertEquals(0, saved.bolts());
    }

    @Test void swappingSouvenirsIsFreeAndTheHatReallyTakesTheBlow() {
        start("Mansion/2|parlour|5|7|3|3|0|1");
        var screen = new MenuLayout(320, true);
        for (Fitting part : new Fitting[]{Fitting.POT, Fitting.HAT}) {
            p.h.tap(screen, 160, screen.lab.y(3));
            p.h.tap(screen, screen.shelfX(part.ordinal()), 57);
            p.h.tap(screen, 160, 184);
            assertEquals(part, new House(p.shelf).journal.fitting);
            assertEquals(5, p.h.journal.bolts());
        }
        p.press(UP);
        p.press(A);
        p.press(RIGHT);
        p.press(A);
        p.press(A);
        assertEquals(ENCORE, p.h.page);
        p.hold(A, 62);
        for (int i = 0; i < 400 && p.h.tug.phase != DODGE; i++) {
            Tug t = p.h.tug;
            p.hold(t.phase == PULL ? LEFT | (t.canHeave() ? A : 0) : 0, 1);
        }
        p.waitFor(135);
        assertTrue(p.h.tug.volley.deflected);
        assertFalse(p.h.tug.volley.loose());
        assertFalse(p.h.tug.guarded);
        assertFalse(p.h.tug.clean);
    }

    @Test void aFalseCallOnlyMovesTheHidingPlaceAndTheRealBellAlwaysWaits() {
        start("Mansion/2|gallery|7|0|0|3|1|0");
        assertTrue(p.h.listening());
        int original = p.h.tug.home;
        p.press(A);
        assertFalse(p.h.listening());
        assertNotEquals(original, p.h.tug.home);
        assertEquals(3, p.h.journal.courage);
        p.catchOne();
        start("Mansion/2|tower|18|511|127|2|3|supper");
        for (int i = 0; i < 10 && p.h.page == STORY; i++) {
            p.waitFor(20);
            p.press(A);
        }
        assertEquals(BELL, p.h.page);
        p.waitFor(Chimes.BEAT + 23);
        p.hold(A, 145);
        assertEquals(1, p.h.chimes.calls);
        p.waitFor(600);
        assertTrue(p.h.chimes.supper());
        assertEquals(Journal.Stop.SUPPER, new House(p.shelf).journal.stop);
        p.press(START);
        assertEquals(House.Line.BED, p.h.line);
        p.press(START);
        assertEquals(House.Line.BED, p.h.line);
        p.readScene(A);
        assertEquals(RESULTS, p.h.page);
    }
}
