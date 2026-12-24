package com.openggf.desktop;

import com.openggf.platform.HostWindow;
import org.junit.jupiter.api.Test;

import static com.openggf.platform.HostWindow.TouchAction.*;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;

class TestGlfwHostWindow {
    @Test
    void focusLossCancelsTheContactBeforeTheWindowReportsBlur() {
        var events = mock(HostWindow.Events.class);
        var mouse = new GlfwHostWindow.MousePointer(events);
        mouse.contact(true, 10, 20);
        mouse.move(11, 21);
        mouse.focusChanged(false);
        mouse.contact(false, 11, 21);
        mouse.focusChanged(true);
        mouse.move(12, 22);
        mouse.contact(true, 12, 22);
        mouse.contact(false, 12, 22);

        var order = inOrder(events);
        order.verify(events).touch(0, DOWN, 10, 20);
        order.verify(events).touch(0, MOVE, 11, 21);
        order.verify(events).touch(0, CANCEL, 0, 0);
        order.verify(events).focused(false);
        order.verify(events).focused(true);
        order.verify(events).pointerMoved(12, 22);
        order.verify(events).touch(0, DOWN, 12, 22);
        order.verify(events).touch(0, UP, 12, 22);
        org.mockito.Mockito.verifyNoMoreInteractions(events);
    }
}
