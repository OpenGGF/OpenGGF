package mansion;

import org.junit.jupiter.api.Test;
import static mansion.Tug.Guest.*;
import static mansion.Tug.Phase.*;
import static org.junit.jupiter.api.Assertions.*;

class TugTest {
    private final Tug tug = new Tug();

    private void start(Tug.Guest guest, boolean lesson, int wait) {
        tug.hide(guest, 205, lesson, false, false);
        assertFalse(tug.begin(10, 1));
        assertFalse(tug.begin(105, -1));
        assertTrue(tug.begin(105, 1));
        for (int i = 0; i < wait; i++) tug.step(0, true, false);
        tug.step(0, false, false);
    }

    private void until(Tug.Phase phase) {
        for (int i = 0; i < 240 && tug.phase != phase; i++) tug.step(0, false, false);
        assertEquals(phase, tug.phase);
    }

    private void heave(int pull) {
        until(PULL);
        for (int i = 0; i < 170 && !tug.canHeave(); i++) tug.step(pull, false, false);
        tug.step(pull, true, true);
        assertEquals(HEAVE, tug.phase);
    }

    @Test void firstGuestWaitsForThePlayerButStillNeedsAReversalOfForceAndAFreshPress() {
        start(PORTER, true, 180);
        until(PULL);
        for (int i = 0; i < 160; i++) tug.step(1, true, i % 6 == 0);
        assertEquals(0, tug.hits);
        for (int i = 0; i < 120; i++) tug.step(-1, true, false);
        assertTrue(tug.canHeave());
        tug.step(-1, true, true);
        assertEquals(1, tug.hits);
        heave(-1);
        until(SIP);
        until(POP);
        assertEquals(tug.nozzle(), tug.x);
        until(CAUGHT);
    }

    @Test void aSurgeDragsEvenABracedPlayerAndTheReelCanUnwind() {
        start(PORTER, true, 65);
        until(PULL);
        int start = tug.sonic;
        int peak = start;
        for (int i = 0; i < 140 && tug.tow.progress(100) < 38; i++) {
            tug.step(-1, false, false);
            peak = Math.max(peak, tug.sonic);
        }
        assertTrue(peak - start > 40, "The guest should tow Sonic before his shoes grip");
        assertTrue(peak - tug.sonic > 18);
        int reclaimed = tug.tow.progress(100);
        int atRelease = tug.sonic;
        for (int i = 0; i < 25; i++) tug.step(0, false, false);
        assertTrue(tug.sonic > atRelease);
        assertTrue(tug.tow.progress(100) < reclaimed);
        assertFalse(tug.canHeave());
        heave(-1);
        assertEquals(1, tug.hits);
    }

    @Test void scarfCrossesTwiceAndRewardsACloseFlash() {
        start(SCARF, false, 60);
        heave(-1);
        until(CROSS);
        heave(1);
        until(CROSS);
        heave(-1);
        until(CAUGHT);
        assertTrue(tug.gold);
    }

    @Test void reachingGoldAtTheWallThenDroppingThePadCannotFreezeARegularFight() {
        tug.hide(PORTER, 96, false, false, false);
        assertTrue(tug.begin(32, 1));
        for (int i = 0; i < 35; i++) tug.step(0, true, false);
        for (int i = 0; i < 200 && !tug.canHeave(); i++) tug.step(-1, false, false);
        assertTrue(tug.canHeave());
        for (int i = 0; i < 850; i++) tug.step(0, false, false);
        assertEquals(ESCAPED, tug.phase);
    }

    @Test void waitingTooLongOrPullingInTheWrongDirectionLetsAGuestGetAway() {
        start(SCARF, false, 8);
        assertEquals(HIDDEN, tug.phase);
        start(SCARF, false, 96);
        assertEquals(ESCAPED, tug.phase);
        start(SCARF, false, 28);
        heave(-1);
        for (int i = 0; i < 800; i++) tug.step(-1, false, i % 5 == 0);
        assertEquals(ESCAPED, tug.phase);
        assertEquals(1, tug.hits);
    }

    @Test void lidNeedsTheExtensionAndTheChefDoesNotAlwaysCross() {
        tug.hide(SERVICE, 258, false, false, true);
        assertFalse(tug.begin(180, 1));
        tug.hide(SERVICE, 258, false, true, true);
        assertTrue(tug.begin(100, 1));
        for (int i = 0; i < 35; i++) tug.step(0, true, false);
        tug.step(0, false, false);
        heave(-1);
        until(CAUGHT);
        start(SERVICE, false, 48);
        heave(-1);
        heave(1);
        heave(1);
        heave(-1);
        until(CAUGHT);
    }
}
