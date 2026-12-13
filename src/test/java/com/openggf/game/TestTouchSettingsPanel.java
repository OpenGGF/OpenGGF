package com.openggf.game;

import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.platform.TouchPreferences;
import com.openggf.platform.PlatformHost;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestTouchSettingsPanel {
    @Test
    void touchEditsAllFourValuesAndOnlySavePublishesThem() {
        var host = mock(PlatformHost.class);
        when(host.touchPreferences()).thenReturn(TouchPreferences.DEFAULT);
        when(host.saveTouchPreferences(any())).thenReturn(true);
        var panel = new TouchSettingsPanel(host);
        var input = new InputHandler();
        for (int y : new int[] {47, 78, 109, 140}) {
            assertFalse(panel.update(input, tap(120, y), 320));
        }
        verify(host, never()).saveTouchPreferences(any());
        assertTrue(panel.update(input, tap(210, 185), 320));
        var saved = ArgumentCaptor.forClass(TouchPreferences.class);
        verify(host).saveTouchPreferences(saved.capture());
        assertEquals(new TouchPreferences(125, 40, true, false), saved.getValue());
    }

    @Test
    void tappingTheLeftArrowStepsBackwardsForSizeAndOpacity() {
        var host = mock(PlatformHost.class);
        when(host.touchPreferences()).thenReturn(TouchPreferences.DEFAULT);
        when(host.saveTouchPreferences(any())).thenReturn(true);
        var panel = new TouchSettingsPanel(host);
        var input = new InputHandler();
        panel.update(input, tap(235, 47), 320);
        panel.update(input, tap(235, 78), 320);
        assertTrue(panel.update(input, tap(210, 185), 320));
        verify(host).saveTouchPreferences(new TouchPreferences(75, 80, false, true));
    }

    @Test
    void cancelDiscardsDraftAndSaveFailureLeavesThePageOpen() {
        var host = mock(PlatformHost.class);
        when(host.touchPreferences()).thenReturn(TouchPreferences.DEFAULT);
        var panel = new TouchSettingsPanel(host);
        var input = new InputHandler();
        panel.update(input, tap(120, 47), 320);
        assertTrue(panel.update(input, tap(100, 185), 320));
        verify(host, never()).saveTouchPreferences(any());
        assertFalse(panel.update(input, tap(210, 185), 320));
    }

    private static MenuInput.Pointer tap(int x, int y) {
        return new MenuInput.Pointer(x, y, true, true, false, 0);
    }
}
