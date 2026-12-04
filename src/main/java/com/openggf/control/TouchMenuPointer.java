package com.openggf.control;

import com.openggf.platform.HostWindow;

import static com.openggf.control.WindowInputCodes.MOUSE_BUTTON_LEFT;

/** Admits one touch pointer to the existing menu click and wheel path. */
public final class TouchMenuPointer {
    private Integer owner;
    private double startX, startY, lastY, drag;
    private boolean dragged;

    public void touch(InputHandler input, int pointer, HostWindow.TouchAction action, double x, double y,
                      double windowPixelsPerGamePixel) {
        touch(input, pointer, action, x, y, windowPixelsPerGamePixel, () -> false);
    }

    public void touch(InputHandler input, int pointer, HostWindow.TouchAction action, double x, double y,
                      double windowPixelsPerGamePixel, java.util.function.BooleanSupplier tap) {
        if (action == HostWindow.TouchAction.CANCEL) { cancel(); return; }
        if (action == HostWindow.TouchAction.DOWN && owner == null) {
            owner = pointer;
            startX = x;
            startY = lastY = y;
        }
        if (owner == null || owner != pointer) return;
        input.handleMouseMove(x, y);
        double scale = Math.max(.1, windowPixelsPerGamePixel);
        if (Math.hypot(x - startX, y - startY) > 6 * scale) dragged = true;
        if (dragged) {
            drag += (y - lastY) / (12 * scale);
            int notches = (int) drag;
            MouseWheel.of(input).scroll(notches);
            drag -= notches;
        }
        lastY = y;
        if (action == HostWindow.TouchAction.UP) {
            if (!dragged && !tap.getAsBoolean()) input.latchPointerPress(MOUSE_BUTTON_LEFT);
            cancel();
        }
    }

    public void cancel() { owner = null; dragged = false; drag = 0; }

}
