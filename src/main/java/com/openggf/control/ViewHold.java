package com.openggf.control;

import java.util.Map;

import static com.openggf.control.PhysicalGamepad.BUTTON_BACK;
import static com.openggf.control.PhysicalGamepad.BUTTON_DPAD_LEFT;

/**
 * One uninterrupted physical View press on one pad. Observe every host poll so even a
 * chord that begins and ends between simulation ticks cancels the hold. Scene events
 * and the primary pad's ordinary View edge remain available to mods.
 */
public final class ViewHold {
    private static final float STICK_THRESHOLD = 0.5f;
    private final long pressedNanos;
    private final String label;
    private boolean cancelled;
    private boolean returned;

    private ViewHold(GamepadStateSource.DeviceState pad, long timestamp) {
        pressedNanos = timestamp;
        label = ControllerPromptStyle.forName(pad.name()).button(BUTTON_BACK);
    }

    static void observe(Map<Integer, ViewHold> holds, GamepadStateSource.DeviceState pad, long timestamp) {
        if (!pad.buttonDown(BUTTON_BACK)) {
            holds.remove(pad.joystickId());
            return;
        }
        var press = holds.get(pad.joystickId());
        if (press == null) {
            press = new ViewHold(pad, timestamp);
            holds.put(pad.joystickId(), press);
        }
        if (press.cancelled()) return;
        for (int button = 0; button <= BUTTON_DPAD_LEFT; button++) {
            if (button != BUTTON_BACK && pad.buttonDown(button)) press.cancelled = true;
        }
        if (Math.abs(pad.leftX()) > STICK_THRESHOLD || Math.abs(pad.leftY()) > STICK_THRESHOLD
                || Math.abs(pad.rightX()) > STICK_THRESHOLD || Math.abs(pad.rightY()) > STICK_THRESHOLD
                || pad.leftTrigger() > GamepadInputManager.TRIGGER_PULLED
                || pad.rightTrigger() > GamepadInputManager.TRIGGER_PULLED) press.cancelled = true;
    }

    public static ViewHold current(InputHandler input) {
        return input.viewHold();
    }

    public double heldSeconds(InputHandler input) {
        return (input.monotonicNanos() - pressedNanos) / 1_000_000_000.0;
    }

    public String label() { return label; }
    public boolean cancelled() { return cancelled || returned; }
    public void returnedToShelf() { returned = true; }

    /** The returning pad can become primary on the shelf, producing a fresh logical edge while held. */
    public static boolean setupPressed(InputHandler input) {
        if (!input.isGamepadBackButtonPressed()) return false;
        ViewHold primary = input.primaryViewHold();
        return primary == null || !primary.returned;
    }
}
