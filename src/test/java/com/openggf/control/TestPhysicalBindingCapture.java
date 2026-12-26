package com.openggf.control;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Capture binds only pads 0..15; the touch overlay and other out-of-range devices bind nothing. */
class TestPhysicalBindingCapture {
    private static PhysicalInputEvent button(int device) {
        return new PhysicalInputEvent(1, 1, PhysicalInputEvent.Kind.BUTTON, device, 0, 1);
    }

    private static PhysicalInputEvent axis(int device) {
        return new PhysicalInputEvent(1, 1, PhysicalInputEvent.Kind.AXIS, device, 0, 1);
    }

    @Test void touchOverlayAndOutOfRangePadsCaptureNothing() {
        for (int device : new int[]{TouchControls.DEVICE_ID, 16, -1}) {
            assertNull(PhysicalBinding.capture(button(device), true, .7f), "button device " + device);
            assertNull(PhysicalBinding.capture(axis(device), true, .7f), "axis device " + device);
        }
    }

    @Test void padsZeroToFifteenStillBind() {
        assertEquals(new PhysicalBinding('B', 0, 0, 1), PhysicalBinding.capture(button(0), true, .7f));
        assertEquals(new PhysicalBinding('B', 15, 0, 1), PhysicalBinding.capture(button(15), true, .7f));
        assertEquals(new PhysicalBinding('A', 15, 0, 1), PhysicalBinding.capture(axis(15), true, .7f));
    }

    @Test void keyboardStillBinds() {
        var key = new PhysicalInputEvent(1, 1, PhysicalInputEvent.Kind.KEY,
                PhysicalInputEvent.KEYBOARD_DEVICE, 65, 1);
        assertEquals(new PhysicalBinding('K', -1, 65, 1), PhysicalBinding.capture(key, false, .7f));
    }
}
