package sitarhero;

import org.junit.jupiter.api.Test;
import sitarhero.controls.MappedControls.Frame;

import static org.junit.jupiter.api.Assertions.*;

class TouchTargetsTest {
    private static final Frame BASE = new Frame(123, 0, 0, false, false, false, 0);

    @Test void oneTapStrikesOnceAndSustainsUntilRelease() {
        var targets = new TouchTargets();
        assertEquals(BASE, targets.apply(BASE, false, true, true, 40, 190, 3, false, false));
        var strike = targets.apply(BASE, true, true, true, 40, 190, 3, false, false);
        assertEquals(1, strike.frets());
        assertTrue(strike.strum());
        var hold = targets.apply(BASE, true, true, false, 100, 190, 3, false, false);
        assertEquals(1, hold.frets());
        assertFalse(hold.strum());
        assertEquals(BASE, targets.apply(BASE, true, false, false, 40, 190, 3, false, false));
    }

    @Test void leftHandedDrumTapIncludesQuickReleaseAndKeepsKick() {
        var kick = new Frame(123, 16, 16, false, false, false, 0);
        var hit = new TouchTargets().apply(kick, true, false, true, 0, 190, 4, true, true);
        assertEquals(24, hit.directPressed());
        assertFalse(hit.strum());
    }

    @Test void upperHalfActivatesPowerOrHoldsWhammyWithoutStrumming() {
        var targets = new TouchTargets();
        var power = targets.apply(BASE, true, true, true, 0, 80, 3, false, false);
        assertTrue(power.power());
        assertFalse(power.strum());
        assertEquals(1f, targets.apply(BASE, true, true, true, 200, 80, 3, false, false).whammy());
        targets.clear();
        assertEquals(BASE, targets.apply(BASE, true, true, false, 200, 80, 3, false, false));
    }
}
