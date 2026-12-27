package sitarhero;

import com.openggf.control.TouchControlContext;
import com.openggf.control.TouchControls;
import com.openggf.platform.HostWindow;
import com.openggf.platform.TouchPreferences;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import sitarhero.controls.MappedControls.Frame;

import static org.junit.jupiter.api.Assertions.*;

class TouchTargetsTest {
    private static final Frame BASE = new Frame(123, 0, 0, false, false, false, 0);

    @ParameterizedTest
    @CsvSource({"1280,720,75", "1280,720,100", "1280,720,125", "960,720,75", "960,720,100",
            "960,720,125", "720,720,75", "720,720,100", "720,720,125"})
    void theTouchHighwayFitsBetweenTheSceneControls(int width, int height, int size) {
        // Sitar Hero requires a 400 x 224 scene. Fit it to phones and tablets.
        int viewportHeight = Math.round(width * 224f / 400);
        for (boolean swapped : new boolean[]{false, true}) {
            var layout = TouchControls.Layout.fit(width, height, 0, width, viewportHeight,
                    HostWindow.Insets.NONE, 280 / 25.4, TouchControlContext.SCENE, false,
                    new TouchPreferences(size, 100, swapped, true));
            int left = (400 - TouchTargets.WIDTH) / 2;
            for (int x = left; x < left + TouchTargets.WIDTH; x++) {
                for (int y = 150; y <= 190; y++) {
                    assertFalse(layout.contains(x, (layout.height() - 224) / 2 + y, false), layout::toString);
                }
            }
        }
    }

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
