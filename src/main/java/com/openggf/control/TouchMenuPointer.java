package com.openggf.control;

import com.openggf.platform.HostWindow;

import static com.openggf.control.WindowInputCodes.MOUSE_BUTTON_LEFT;

/** One finger owns a tap, a vertical scroll, or a horizontal page swipe until release. */
public final class TouchMenuPointer {
    private enum Gesture { TAP, SCROLL, SWIPE }
    private Integer owner;
    private double startX, startY, lastY, drag;
    private Gesture gesture = Gesture.TAP;

    /** Signed travel of a completed swipe, available to the current menu for one input pass. */
    public static int horizontalSwipe(InputHandler input) {
        return input.hasLogicalOverride() ? 0 : input.touchSwipe;
    }

    public void touch(InputHandler input, int pointer, HostWindow.TouchAction action, double x, double y,
                      double windowPixelsPerGamePixel) {
        touch(input, pointer, action, x, y, windowPixelsPerGamePixel, () -> false);
    }

    public void touch(InputHandler input, int pointer, HostWindow.TouchAction action, double x, double y,
                      double windowPixelsPerGamePixel, java.util.function.BooleanSupplier tap) {
        if (input.exclusiveHeldInput != null || action == HostWindow.TouchAction.CANCEL) {
            cancel();
            return;
        }
        if (action == HostWindow.TouchAction.DOWN && owner == null) {
            owner = pointer;
            startX = x;
            startY = lastY = y;
            input.handleMouseMove(x, y);
        }
        if (owner == null || owner != pointer) return;
        double scale = Math.max(.1, windowPixelsPerGamePixel);
        double dx = x - startX, dy = y - startY;
        if (gesture == Gesture.TAP && Math.hypot(dx, dy) > 6 * scale) {
            gesture = Math.abs(dx) > Math.abs(dy) ? Gesture.SWIPE : Gesture.SCROLL;
        }
        // Keep scroll ownership at the point of contact. Moving a synthetic mouse
        // over each passing row would undo wheel selection and steal focus.
        if (gesture == Gesture.SCROLL) {
            drag += (y - lastY) / (12 * scale);
            int notches = (int) drag;
            if (notches != 0) MouseWheel.of(input).scroll(notches);
            drag -= notches;
            lastY = y;
        }
        if (action == HostWindow.TouchAction.UP) {
            if (gesture == Gesture.TAP) {
                input.handleMouseMove(x, y);
                if (!tap.getAsBoolean()) input.latchPointerPress(MOUSE_BUTTON_LEFT);
            } else if (gesture == Gesture.SWIPE && Math.abs(dx) >= 18 * scale) {
                input.touchSwipe = dx < 0 ? -1 : 1;
            }
            cancel();
        }
    }

    public void cancel() { owner = null; gesture = Gesture.TAP; drag = 0; }

}
