package com.openggf.graphics;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TestArenaMaskState {
    @Test void equalRowsMayShareStorageButNeverMutableState() {
        float[] row = {0, 0.5f, 1, 0.25f};
        var first = new ArenaMaskState(1, 3, 7, row);
        var second = new ArenaMaskState(1, 3, 8, row.clone());
        row[1] = 0.75f;
        assertEquals(0.5f, first.opacityAt(1), "a state never aliases its caller's row");
        assertEquals(0.5f, second.opacityAt(1));
        float[] read = first.opacity();
        read[0] = 1;
        assertEquals(0, first.opacityAt(0), "reads return copies");
        assertEquals(0, second.opacityAt(0), "a shared row cannot be written through either state");
        assertNotSame(first.opacity(), first.opacity());
        assertEquals(new ArenaMaskState(1, 3, 7, new float[]{0, 0.5f, 1, 0.25f}), first);
        assertNotEquals(new ArenaMaskState(1, 3, 7, new float[]{-0f, 0.5f, 1, 0.25f}), first,
                "rows are only shared when bitwise equal");
        var threads = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        long thread = Thread.currentThread().threadId();
        float[] wide = new float[800];
        java.util.Arrays.fill(wide, 0, 240, 1);
        new ArenaMaskState(0, 800, 0, wide);
        long start = threads.getThreadAllocatedBytes(thread);
        for (int i = 0; i < 100; i++) new ArenaMaskState(240, 560, i, wide);
        long repeated = threads.getThreadAllocatedBytes(thread) - start;
        start = threads.getThreadAllocatedBytes(thread);
        for (int i = 0; i < 100; i++) { wide[400] = i; new ArenaMaskState(240, 560, i, wide); }
        long changing = threads.getThreadAllocatedBytes(thread) - start;
        // Changing rows still copy (800 floats each); repeated rows must not.
        assertTrue(changing >= 100L * 800 * 4, "changing rows allocated " + changing);
        assertTrue(repeated * 10 < changing, "repeated rows allocated " + repeated + " vs " + changing);
    }
    @Test void boundaryHasNoSpatialFeatherOffset() {
        var state = new ArenaMaskState(240,560,1);
        assertEquals(1,state.targetOpacity(239));
        assertEquals(0,state.targetOpacity(240));
        assertEquals(0,state.targetOpacity(559));
        assertEquals(1,state.targetOpacity(560));
    }
    @Test void fixedArenaKeepsNativeViewAtEverySupportedWidth() {
        for (int width : new int[]{320, 352, 400, 528, 800}) {
            int inset = (width - 320) / 2;
            var mask = ArenaMaskState.fromBounds(352, 352, 352 - inset, width, 100, false);
            assertEquals(inset, mask.left());
            assertEquals(inset + 320, mask.right());
            assertEquals(width > 320, mask.visible(width));
        }
    }
    @Test void cameraTravelDefinesWholeArenaRatherThanOneCentredScreen() {
        // FBZ1's 128px camera travel represents 448px of native world.
        var mask = ArenaMaskState.fromBounds(0x2E20, 0x2EA0, 0x2E20 - 100, 800, 1, false);
        assertEquals(100, mask.left());
        assertEquals(548, mask.right());
        var moved = ArenaMaskState.fromBounds(0x2E20, 0x2EA0, 0x2E20, 800, 2, false);
        assertEquals(0, moved.left());
        assertEquals(448, moved.right());
    }
    @Test void onlyColumnsOutsideTheDisplayedRoomAreMaskedDuringAPanOrShake() {
        for (int width : new int[]{352, 400, 426, 528, 800}) {
            int left = 1000;
            int exact = left + width - ArenaMaskState.NATIVE_WIDTH;
            int inset = (width - ArenaMaskState.NATIVE_WIDTH) / 2;
            for (int shift : new int[]{-inset, -1, 0, 1, inset}) {
                var exactRoom = ArenaMaskState.fromBounds(left, exact, left + shift, width, 1, false);
                assertEquals(Math.max(0, -shift), exactRoom.left());
                assertEquals(width - Math.max(0, shift), exactRoom.right());
                assertEquals(shift != 0, exactRoom.visible(width));
                assertFalse(ArenaMaskState.fromBounds(left, exact + 2 * inset, left + inset + shift,
                        width, 2, false).visible(width));
            }
            var oneShort = ArenaMaskState.fromBounds(left, exact - 1, left, width, 3, false);
            assertEquals(width - 1, oneShort.right());
            assertTrue(oneShort.visible(width));
        }
    }
    @Test void nativeWrapAndTransientInvertedBoundsDoNotInventAnArena() {
        assertFalse(ArenaMaskState.fromBounds(100, 100, 50, 320, 1, false).visible(320));
        assertFalse(ArenaMaskState.fromBounds(100, 100, 50, 800, 1, true).visible(800));
        assertFalse(ArenaMaskState.fromBounds(200, 100, 50, 800, 1, false).visible(800));
    }
}
