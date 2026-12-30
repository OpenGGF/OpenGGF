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
        for (int i = 0; i < tug.ready(); i++) tug.step(pull, false, false);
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

    @Test void waitingTooLongOrPullingInTheWrongDirectionLetsAGuestGetAway() {
        start(SCARF, false, 8);
        assertEquals(HIDDEN, tug.phase);
        start(SCARF, false, 96);
        assertEquals(ESCAPED, tug.phase);
        start(SCARF, false, 28);
        heave(-1);
        for (int i = 0; i < 400; i++) tug.step(-1, false, i % 5 == 0);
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
