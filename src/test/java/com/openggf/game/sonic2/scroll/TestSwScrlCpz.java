package com.openggf.game.sonic2.scroll;

import com.openggf.level.scroll.BgTilemapUpdateMode;
import com.openggf.level.scroll.ScrollProjection;
import com.openggf.level.scroll.ScrollProjectionContext;
import com.openggf.level.scroll.ScrollView;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TestSwScrlCpz {
    @Test
    void emeraldHillAndChemicalPlantShareTheServicedRippleAcrossReentryAndRewind() {
        var tables = mock(ParallaxTables.class);
        when(tables.getRippleSigned(31)).thenReturn(3);
        when(tables.getRippleSigned(30)).thenReturn(2);
        var ripple = new Sonic2Ripple();
        var hills = new SwScrlEhz(tables, false, ripple);
        var plant = new SwScrlCpz(tables, ripple);
        int[] lines = new int[224];
        hills.update(lines, 0, 0, 8, 0);
        hills.update(lines, 0, 0, 17, 0); // No scroll ran on wait 16.
        assertEquals(3, (short) lines[80]);
        var saved = hills.captureRewindState();
        var output = new ScrollProjection(lines, null, null, null, (short) 0, (short) 0,
                0, 512, 0, 0, BgTilemapUpdateMode.STATIC_WINDOW);
        var projection = hills.captureProjection(new ScrollProjectionContext(0, 0, 17, 0, 320, 224, output));

        int y = 18 * 16 * 4;
        plant.init(0, y);
        plant.update(lines, 0, y, 23, 0);
        assertEquals(3, (short) lines[0], "InitCam_CPZ preserves Emerald Hill's phase");
        plant.update(lines, 0, y, 24, 0);
        plant.init(0, y);
        plant.update(lines, 0, y, 24, 1);
        assertEquals(2, (short) lines[0], "Act 2 neither clears nor repeats the previous service");
        assertEquals(3, (short) projection.sample(new ScrollView(0, 0, 320, 224)).horizontal()[80]);

        hills.restoreRewindState(saved);
        hills.rebuildOutput(lines, 0, 0, 24, 0);
        assertEquals(3, (short) lines[80]);
        assertEquals(-1, plant.getRipplePhase());
        hills.update(lines, 0, 0, 24, 0);
        assertEquals(2, (short) lines[80], "Rebuilding must leave the next service pending");
        assertEquals(0, new SwScrlCpz(tables).getRipplePhase(), "A different cartridge starts cold");
    }

    @Test
    void clippedRippleStartsAtThePhaseByteAndOnlyAdvancesOnServicedDeformations() {
        var tables = mock(ParallaxTables.class);
        when(tables.getRippleSigned(0)).thenReturn(-1);
        when(tables.getRippleSigned(31)).thenReturn(3);
        var scroll = new SwScrlCpz(tables);
        var lines = new int[224];
        int x = 640, y = (18 * 16 + 5) * 4;
        // Enter five lines into the seam. The remaining eleven lines still
        // read from the start of the ripple, then BG2 runs at half speed.
        scroll.update(lines, x, y, 7, 0);
        assertEquals(-81, (short) lines[0]);
        assertEquals(-80, (short) lines[10]);
        assertEquals(-320, (short) lines[11]);
        scroll.update(lines, x, y, 9, 0);
        assertEquals(-81, (short) lines[0], "A paused eighth wait did not run deformation");
        scroll.update(lines, x, y, 16, 0);
        assertEquals(-77, (short) lines[0]);
        var saved = scroll.captureRewindState();
        var expected = lines.clone();
        scroll.update(lines, x + 17, y - 9, 24, 0);
        assertNotEquals(expected[0], lines[0]);
        scroll.restoreRewindState(saved);
        scroll.rebuildOutput(lines, x, y, 16, 0);
        assertArrayEquals(expected, lines);
        scroll.update(lines, x, y, 16, 0);
        assertArrayEquals(expected, lines, "Refreshing the same service must not spend another phase");
    }
}
