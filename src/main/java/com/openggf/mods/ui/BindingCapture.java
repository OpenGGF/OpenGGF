package com.openggf.mods.ui;

import com.openggf.control.PhysicalBinding;
import com.openggf.control.PhysicalGamepad;
import com.openggf.control.PhysicalInput;
import com.openggf.control.PhysicalInputEvent;
import java.util.HashSet;
import java.util.Set;

import static org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;

/** Listen only after the opening press. A tap binds the east button, a hold cancels. */
final class BindingCapture {
    private static final int AXES = PhysicalGamepad.AXIS_RIGHT_TRIGGER + 1;
    private static final long CANCEL_NANOS = 600_000_000L;
    private final Set<Integer> heldAxes = new HashSet<>();
    private PhysicalInputEvent back;
    private PhysicalBinding result;

    BindingCapture(PhysicalInput input) {
        for (PhysicalGamepad pad : input.gamepads()) {
            for (int axis = 0; axis < AXES; axis++) {
                if (!neutral(axis, pad.axis(axis))) heldAxes.add(AXES * pad.deviceId() + axis);
            }
        }
    }

    private static boolean neutral(int axis, float value) {
        return axis >= PhysicalGamepad.AXIS_LEFT_TRIGGER ? value <= 0 : Math.abs(value) < .4f;
    }

    /** Returns true once the modal capture ends. A null result then means cancellation. */
    boolean finished(PhysicalInput input) {
        if (input.droppedEvents() != 0) return true;
        for (var event : input.events()) {
            if (event.kind() == PhysicalInputEvent.Kind.KEY && event.pressed() && event.code() == GLFW_KEY_ESCAPE)
                return true;
            if (back != null) {
                if (event.kind() == back.kind() && event.deviceId() == back.deviceId()
                        && event.code() == back.code() && event.released()) {
                    if (input.gamepad(back.deviceId()) != null && event.timestampNanos() - back.timestampNanos() < CANCEL_NANOS)
                        result = PhysicalBinding.capture(back, true, .7f);
                    return true;
                }
                continue;
            }
            if (event.kind() == PhysicalInputEvent.Kind.AXIS) {
                int id = AXES * event.deviceId() + event.code();
                if (neutral(event.code(), event.value())) heldAxes.remove(id);
                if (heldAxes.contains(id)) continue;
            }
            if (event.kind() == PhysicalInputEvent.Kind.BUTTON && event.code() == PhysicalGamepad.BUTTON_B
                    && event.pressed()) {
                back = event;
                continue;
            }
            result = PhysicalBinding.capture(event, event.kind() != PhysicalInputEvent.Kind.KEY, .7f);
            if (result != null) return true;
        }
        return back != null && (input.gamepad(back.deviceId()) == null
                || input.timestampNanos() - back.timestampNanos() >= CANCEL_NANOS);
    }

    PhysicalBinding result() { return result; }
}
