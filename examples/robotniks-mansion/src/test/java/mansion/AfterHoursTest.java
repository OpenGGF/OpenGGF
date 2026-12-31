package mansion;

import org.junit.jupiter.api.Test;

import static com.openggf.mods.scene.SceneButtons.*;
import static mansion.House.Page.*;
import static org.junit.jupiter.api.Assertions.*;

class AfterHoursTest {
    private final NightWalk p = new NightWalk();
    private static final String NIGHT = "Mansion/2|tower|18|1023|255|3|3|1";

    private void open() {
        p.shelf.files.put("night.sav", NIGHT);
        p.h = new House(p.shelf);
        p.extras();
    }

    @Test void aThirteenHourNightSurvivesLeavingDuringACatchAndNeverWritesTheStory() {
        open();
        p.longNight();
        p.press(RIGHT);
        p.press(A);
        var guest = p.h.tug.guest;
        var rule = p.h.tug.rule;
        p.hold(A, 65);
        p.waitFor(32);
        p.press(B);
        assertEquals(BREAK, p.h.page);
        p.press(DOWN);
        p.press(A);
        assertEquals(EXTRAS, p.h.page);
        p.h = new House(p.shelf);
        p.extras();
        p.longNight();
        assertEquals(RUN, p.h.page);
        assertEquals(guest, p.h.tug.guest);
        assertEquals(rule, p.h.tug.rule);
        p.reelIn(76);
        assertEquals(2, p.h.after.games.hours());
        assertEquals(3, p.h.after.games.rings);
        p.riskAll();
        var saved = new House(p.shelf).after.games;
        assertFalse(saved.active());
        assertEquals(1, saved.wins);
        assertEquals(13, saved.best);
        assertEquals(NIGHT, p.shelf.files.get("night.sav"));
        assertFalse(p.shelf.files.containsKey("night.bak"));
    }

    @Test void leavingALooseRingCostsOneAndReplayingTheDoorCannotBuyItBack() {
        open();
        p.longNight();
        p.press(A);
        p.reelIn(77);
        p.press(A);
        p.hold(A, 67);
        for (int i = 0; i < 570 && !p.h.after.droppingRing(); i++) {
            Tug t = p.h.tug;
            int lean = t.side > 0 ? LEFT : RIGHT;
            p.hold(t.phase == Tug.Phase.PULL ? lean | (t.canHeave() ? A : 0) : 0, 1);
        }
        assertTrue(p.h.after.droppingRing());
        p.press(START);
        p.waitFor(180);
        assertEquals(3, p.h.after.games.rings);
        p.press(DOWN);
        p.press(A);
        assertEquals(EXTRAS, p.h.page);
        p.h = new House(p.shelf);
        p.extras();
        p.longNight();
        assertEquals(2, p.h.after.games.rings);
        assertFalse(p.h.tug.clean);
        p.reelIn(77);
        assertEquals(2, p.h.after.games.rings);
        p.press(A);
        p.reelIn(77);
        assertEquals(3, p.h.after.games.rings);
        assertEquals(NIGHT, p.shelf.files.get("night.sav"));
    }

    @Test void losingTheLastRingEndsOnlyTheExpeditionAndRetriesNeverDoubleCount() {
        open();
        p.longNight();
        p.press(A);
        for (int ring = 1; ring >= 0; ring--) {
            if (ring == 0) p.shelf.full = true;
            p.hold(A, 117);
            p.waitFor(18);
            assertEquals(ring, p.h.after.games.rings);
        }
        assertEquals(SAVE_ERROR, p.h.page);
        assertTrue(p.h.after.slot.pending());
        p.shelf.full = false;
        p.press(A);
        assertEquals(SCORE, p.h.page);
        var loaded = new House(p.shelf);
        assertFalse(loaded.after.games.active());
        assertEquals(0, loaded.after.games.wins);
        assertEquals(NIGHT, p.shelf.files.get("night.sav"));
    }

    @Test void allThirtyChangesAreVisibleAndCanBeFoundWithoutStartingAStory() {
        p.extras();
        p.press(DOWN);
        p.press(A);
        assertEquals(EXTRAS, p.h.page);
        p.press(UP);
        p.press(A);
        for (Room r : Room.values()) {
            p.press(A);
            assertEquals(r, p.h.after.seek.room);
            p.spot();
            p.press(RIGHT);
        }
        assertFalse(p.shelf.files.containsKey("night.sav"));
        assertEquals(30, Integer.bitCount(new House(p.shelf).after.games.stars));
    }

    @Test void aWrongGuessRemovesOnePossibilityAndTapsStillFinishOnSmallGlass() {
        var menu = new MenuLayout(320, true);
        p.extras();
        p.press(A);
        p.h.tap(menu, menu.cabinetX(9), menu.cabinetY(9) + 20);
        p.h.tap(menu, 160, 182);
        var s = p.h.after.seek;
        assertEquals(Room.TOWER, s.room);
        p.h.tap(menu, 160, 201);
        p.waitFor(55);
        int other = (s.target + 1) % s.places();
        p.h.tap(menu, menu.itemX(s, other), 80);
        p.waitFor(48);
        assertTrue(s.missed(other));
        p.h.tap(menu, menu.itemX(s, s.target), 80);
        assertEquals(HideAndSeek.Beat.FOUND, s.beat);
        assertEquals(0, p.h.after.games.stars);
        p.press(START);
        p.waitFor(50);
        p.press(B);
        assertEquals(SEEK, p.h.page);
        assertEquals(HideAndSeek.Beat.FOUND, s.beat);
    }

    @Test void everyDealOffersSixDifferentDaresAndSevenReachableHoursWithoutOne() {
        Games g = new Games();
        var codec = new Games.Codec();
        for (int n = 0; n < 84; n++) {
            g.deal();
            java.util.Set<Games.Rule> dares = java.util.EnumSet.noneOf(Games.Rule.class);
            while (!g.finale()) {
                assertNotEquals(g.guest(0), g.guest(1));
                assertTrue(dares.add(g.rule(1)));
                if (g.rule(1).opener()) {
                    assertNotEquals(Tug.Guest.STOKER, g.guest(1));
                    assertNotEquals(Tug.Guest.FOLIO, g.guest(1));
                }
                g.choice = 0;
                Games saved = codec.decode(codec.encode(g)).value().orElseThrow();
                assertEquals(g.rule(1), saved.rule(1));
                assertEquals(g.guest(0), saved.guest(0));
                g.cleared(true);
            }
            assertEquals(6, dares.size());
            assertEquals(Tug.Guest.CLOCK, g.guest(0));
            g.choice = 0;
            g.cleared(true);
            assertEquals(7, g.score);
        }
    }

    @Test void exitRetriesTheStarAndANewInvitationKeepsTheDoorsOpen() {
        open();
        p.press(A);
        p.press(A);
        p.press(A);
        p.waitFor(60);
        var menu = new MenuLayout(320, true);
        var shelf = p.h.after.seek;
        p.shelf.full = true;
        p.h.tap(menu, menu.itemX(shelf, shelf.target), 81);
        assertEquals(SAVE_ERROR, p.h.page);
        p.press(DOWN);
        p.press(A);
        assertEquals(SEEK, p.h.page);
        p.shelf.full = false;
        p.h.close();
        p.h = new House(p.shelf);
        assertEquals(1, p.h.after.games.stars(Room.HALL));
        assertEquals(0, p.h.after.games.series);
        p.press(DOWN);
        p.press(A);
        assertEquals(REPLACE, p.h.page);
        p.press(DOWN);
        p.press(A);
        p.h = new House(p.shelf);
        assertEquals(0, p.h.journal.step());
        p.extras();
        p.longNight();
        assertEquals(DOORS, p.h.page);
        assertEquals(1, p.h.after.games.stars(Room.HALL));
    }

    @Test void anUnknownGamesFileStaysIntactUntilExplicitReplacement() {
        String future = "MansionGames/2|???";
        p.shelf.files.put("hours.sav", future);
        p.h = new House(p.shelf);
        p.press(UP);
        p.press(UP);
        p.press(A);
        assertEquals(REPLACE_GAMES, p.h.page);
        p.press(B);
        assertEquals(future, p.shelf.files.get("hours.sav"));
        p.press(A);
        p.press(DOWN);
        p.press(A);
        assertEquals(EXTRAS, p.h.page);
        assertTrue(p.shelf.files.get("hours.sav").startsWith("MansionGames/1|"));
        assertFalse(p.shelf.files.containsKey("night.sav"));
    }
}
