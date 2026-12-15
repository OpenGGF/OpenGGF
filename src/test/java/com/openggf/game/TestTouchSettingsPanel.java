package com.openggf.game;

import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.platform.TouchPreferences;
import com.openggf.platform.TouchPreferences.Control;
import com.openggf.platform.PlatformHost;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestTouchSettingsPanel {
    @Test
    void swapSidesAndOtherEditsOnlyTakeEffectOnSave() {
        var host = mock(PlatformHost.class);
        when(host.touchPreferences()).thenReturn(TouchPreferences.DEFAULT);
        when(host.saveTouchPreferences(any())).thenReturn(true);
        var panel = new TouchSettingsPanel(host);
        var input = new InputHandler();
        assertFalse(panel.update(input, tap(160, 196), 320)); // swap sides
        assertFalse(panel.update(input, tap(90, 166), 320));  // size up
        assertFalse(panel.update(input, tap(190, 166), 320)); // opacity up
        assertFalse(panel.update(input, tap(260, 166), 320)); // vibration
        verify(host, never()).saveTouchPreferences(any());
        assertTrue(panel.update(input, tap(260, 196), 320));
        var saved = ArgumentCaptor.forClass(TouchPreferences.class);
        verify(host).saveTouchPreferences(saved.capture());
        assertEquals(new TouchPreferences(125, 40, true, false), saved.getValue());
    }

    @Test
    void eachSideButtonSetsOnlyItsOwnControlAndRepeatedTapsAreStable() {
        var host = mock(PlatformHost.class);
        when(host.touchPreferences()).thenReturn(TouchPreferences.DEFAULT);
        when(host.saveTouchPreferences(any())).thenReturn(true);
        var panel = new TouchSettingsPanel(host);
        var input = new InputHandler();
        panel.update(input, tap(330, 46), 400); // movement right
        panel.update(input, tap(330, 46), 400);
        panel.update(input, tap(55, 100), 400); // pause left
        panel.update(input, tap(330, 127), 400); // rewind right
        assertTrue(panel.update(input, tap(320, 196), 400));
        verify(host).saveTouchPreferences(new TouchPreferences(100, 100,
                Set.of(Control.MOVEMENT, Control.JUMP, Control.REWIND), true));
    }

    @Test
    void allLeftIsAValidLayoutAndCanBeSwappedToAllRight() {
        var host = mock(PlatformHost.class);
        when(host.touchPreferences()).thenReturn(TouchPreferences.DEFAULT);
        when(host.saveTouchPreferences(any())).thenReturn(true);
        var panel = new TouchSettingsPanel(host);
        var input = new InputHandler();
        panel.update(input, tap(44, 74), 320); // jump left
        panel.update(input, tap(44, 100), 320); // pause left
        assertTrue(panel.update(input, tap(260, 196), 320));
        var saved = ArgumentCaptor.forClass(TouchPreferences.class);
        verify(host).saveTouchPreferences(saved.capture());
        assertTrue(saved.getValue().rightControls().isEmpty());
        assertEquals(Set.of(Control.values()), saved.getValue().swapSides().rightControls());
    }

    @Test
    void tappingTheLeftArrowStepsBackwardsForSizeAndOpacity() {
        var host = mock(PlatformHost.class);
        when(host.touchPreferences()).thenReturn(TouchPreferences.DEFAULT);
        when(host.saveTouchPreferences(any())).thenReturn(true);
        var panel = new TouchSettingsPanel(host);
        var input = new InputHandler();
        panel.update(input, tap(23, 166), 320);
        panel.update(input, tap(123, 166), 320);
        assertTrue(panel.update(input, tap(260, 196), 320));
        verify(host).saveTouchPreferences(new TouchPreferences(75, 80, false, true));
    }

    @Test
    void cancelDiscardsDraftAndSaveFailureLeavesThePageOpen() {
        var host = mock(PlatformHost.class);
        when(host.touchPreferences()).thenReturn(TouchPreferences.DEFAULT);
        var panel = new TouchSettingsPanel(host);
        var input = new InputHandler();
        panel.update(input, tap(275, 47), 320);
        assertTrue(panel.update(input, tap(50, 196), 320));
        verify(host, never()).saveTouchPreferences(any());
        assertFalse(panel.update(input, tap(260, 196), 320));
    }

    private static MenuInput.Pointer tap(int x, int y) {
        return new MenuInput.Pointer(x, y, true, true, false, 0);
    }
}
