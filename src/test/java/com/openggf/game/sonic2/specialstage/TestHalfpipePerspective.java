package com.openggf.game.sonic2.specialstage;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TestHalfpipePerspective {
    @Test void negativeBaseIsSignedExactlyOnce() {
        for (int base : new int[] {(byte) 0xF8, 0xF8}) {
            var entry = new Sonic2PerspectiveData.PerspectiveEntry(128, base, 145, 182, 0, 255);
            assertEquals(174, entry.calculateScreenPosition(0x40, false)[1]);
        }
    }

    @Test void sameTriggerReadsTheNextSegmentsFlip() throws Exception {
        var loader = org.mockito.Mockito.mock(Sonic2SpecialStageDataLoader.class);
        byte[] layouts = new byte[16];
        layouts[1] = 14;
        layouts[3] = 16;
        layouts[14] = 3;
        layouts[15] = (byte) 0x84;
        org.mockito.Mockito.when(loader.getLevelLayouts()).thenReturn(layouts);
        var track = new Sonic2TrackAnimator(loader);
        track.initialize(0);
        for (int i = 0; i < 17; i++) {
            assertFalse(track.getEffectiveFlipState());
            track.drawTrackFrame(0);
        }
        assertEquals(1, track.getCurrentSegmentIndex());
        assertEquals(0x12, track.getCurrentTrackFrameIndex());
        assertFalse(track.getEffectiveFlipState(), "Straight2 is still the next frame");
        track.drawTrackFrame(0);
        assertTrue(track.getEffectiveFlipState());
    }

    @Test void riseTurnsOnTheFourteenthDisplayedMapping() throws Exception {
        var loader = org.mockito.Mockito.mock(Sonic2SpecialStageDataLoader.class);
        byte[] layouts = new byte[16];
        layouts[1] = 14;
        layouts[3] = 16;
        layouts[14] = (byte) 0x80;
        org.mockito.Mockito.when(loader.getLevelLayouts()).thenReturn(layouts);
        var track = new Sonic2TrackAnimator(loader);
        track.initialize(0);
        for (int i = 0; i < 20; i++) track.drawTrackFrame(0);
        assertEquals(0x0C, track.getNativeMappingFrame());
        assertFalse(track.getEffectiveFlipState());
        track.drawTrackFrame(0);
        assertEquals(0x0D, track.getNativeMappingFrame());
        assertTrue(track.isNativeOrientationFlipped());
    }

    @Test void mirroredHiddenIntervalIncludesLowAndExcludesHigh() {
        var entry = new Sonic2PerspectiveData.PerspectiveEntry(128, 0, 1, 1, 16, 48);
        assertTrue(entry.isAngleVisible(79, true));
        assertFalse(entry.isAngleVisible(80, true));
        assertFalse(entry.isAngleVisible(111, true));
        assertTrue(entry.isAngleVisible(112, true));
        assertFalse(entry.isAngleVisible(16, false));
    }
}
