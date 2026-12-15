package com.openggf.level;

import com.openggf.level.LevelMotionAccess.Paced;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** A module remainder blends at that phase and keeps its pair while the pace changes. */
class TestModulePhasePicture {
    @Test void remainderIsThePictureAndALaterPaceDoesNotDropThePair() {
        LevelManager level = mock(LevelManager.class);
        LevelRenderer renderer = mock(LevelRenderer.class);
        when(level.spritePresentationRenderer()).thenReturn(renderer);
        when(renderer.supportsMotion()).thenReturn(true);
        Paced paced = new Paced();
        paced.beginService(false, true);
        Object boundary = new Object();
        assertTrue(paced.prepareModulePhase(level, boundary));
        paced.complete(55);
        assertEquals(PictureSelection.between(0.55), paced.picture(0));
        assertEquals(PictureSelection.between(0.55), paced.picture(0.5),
                "the in-frame slope stays zero, so a bad rate cannot push the phase negative");
        paced.beginService(false, true);
        assertTrue(paced.prepareModulePhase(level, boundary));
        verify(renderer, times(1)).observeMotionService(null, false);
        paced.complete(0);
        assertEquals(PictureSelection.between(0), paced.picture(0));
        assertTrue(paced.endService());
        assertEquals(PictureSelection.between(0), paced.picture(0), "the finished picture survives the bracket");
        assertFalse(paced.prepareModulePhase(level, boundary), "ending the service closes module capture");
    }

    @Test void aMissingRendererDoesNotAdmitAPhase() {
        Paced paced = new Paced();
        paced.beginService(false, true);
        assertFalse(paced.prepareModulePhase(null, new Object()));
        assertNull(paced.picture(0));
    }

    @Test void aRecordingDoesNotCaptureAModulePhase() {
        LevelManager level = mock(LevelManager.class);
        LevelRenderer renderer = mock(LevelRenderer.class);
        when(level.spritePresentationRenderer()).thenReturn(renderer);
        when(renderer.supportsMotion()).thenReturn(true);
        Paced paced = new Paced();
        paced.beginService(false);
        assertFalse(paced.prepareModulePhase(level, new Object()));
        assertNull(paced.picture(0));
        verify(renderer, never()).observeMotionService(null, false);
    }
}
