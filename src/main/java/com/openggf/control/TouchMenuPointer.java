package com.openggf.control;

import com.openggf.platform.HostWindow;

import static com.openggf.control.WindowInputCodes.MOUSE_BUTTON_LEFT;

/** One finger owns a tap, a vertical scroll, or a horizontal page swipe until release. */
public final class TouchMenuPointer {
    private enum Gesture { TAP, SCROLL, SWIPE }
    private Integer owner;
    private InputHandler scenePointer;
    private double startX, startY, lastY, drag;
    private Gesture gesture = Gesture.TAP;

    /** Signed travel of a completed swipe, available to the current menu for one input pass. */
    public static int horizontalSwipe(InputHandler input) {
        return input.hasLogicalOverride() ? 0 : input.touchSwipe;
    }

    public boolean sceneTap(int pointer, double x, double y, double windowPixelsPerGamePixel) {
        return scenePointer != null && owner == pointer
                && Math.hypot(x - startX, y - startY) <= 6 * windowPixelsPerGamePixel;
    }

    /** A scene can use the picture for continuous aiming or dragging as well as clicks. */
    public void touchScene(InputHandler input, int pointer, HostWindow.TouchAction action, double x, double y) {
        if (input.exclusiveHeldInput != null || action == HostWindow.TouchAction.CANCEL) {
            cancel();
            return;
        }
        // Scenes expose one pointer. A new thumb takes it immediately, so
        // alternating taps need no empty tick. Ignore the older thumb's lift.
        if (action == HostWindow.TouchAction.DOWN) {
            owner = pointer;
            scenePointer = input;
            startX = x;
            startY = y;
            input.handleMouseButton(MOUSE_BUTTON_LEFT, WindowInputCodes.PRESS);
            input.latchPointerPress(MOUSE_BUTTON_LEFT);
        }
        if (owner == null || owner != pointer) return;
        input.handleMouseMove(x, y);
        if (action == HostWindow.TouchAction.UP) cancel();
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

    public void cancel() {
        if (scenePointer != null) {
            scenePointer.handleMouseButton(MOUSE_BUTTON_LEFT, WindowInputCodes.RELEASE);
            scenePointer = null;
        }
        owner = null;
        gesture = Gesture.TAP;
        drag = 0;
    }

}
