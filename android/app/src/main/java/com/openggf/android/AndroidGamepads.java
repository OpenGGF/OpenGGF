package com.openggf.android;

import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;

import com.openggf.control.GamepadStateSource;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static android.view.KeyEvent.*;
import static android.view.MotionEvent.*;

/** Android input events become standard GLFW-order controller snapshots on the engine thread. */
final class AndroidGamepads implements GamepadStateSource {
    private static final class Pad {
        final boolean[] buttons = new boolean[15];
        final float[] axes = {0, 0, 0, 0, -1, -1};
        float hatX, hatY;
    }

    private final Map<Integer, Pad> pads = new HashMap<>();

    static boolean isController(InputDevice device) {
        return device != null && (device.supportsSource(InputDevice.SOURCE_GAMEPAD)
                || device.supportsSource(InputDevice.SOURCE_JOYSTICK));
    }

    static int button(int key) {
        return switch (key) {
            case KEYCODE_BUTTON_A, KEYCODE_DPAD_CENTER -> 0;
            case KEYCODE_BUTTON_B -> 1;
            case KEYCODE_BUTTON_X -> 2;
            case KEYCODE_BUTTON_Y -> 3;
            case KEYCODE_BUTTON_L1 -> 4;
            case KEYCODE_BUTTON_R1 -> 5;
            case KEYCODE_BUTTON_SELECT -> 6;
            case KEYCODE_BUTTON_START -> 7;
            case KEYCODE_BUTTON_MODE -> 8;
            case KEYCODE_BUTTON_THUMBL -> 9;
            case KEYCODE_BUTTON_THUMBR -> 10;
            case KEYCODE_DPAD_UP -> 11;
            case KEYCODE_DPAD_RIGHT -> 12;
            case KEYCODE_DPAD_DOWN -> 13;
            case KEYCODE_DPAD_LEFT -> 14;
            default -> -1;
        };
    }

    void key(int id, int key, boolean down) {
        Pad pad = pads.computeIfAbsent(id, ignored -> new Pad());
        int button = button(key);
        if (button >= 0) pad.buttons[button] = down;
        if (key == KEYCODE_BUTTON_L2) pad.axes[4] = down ? 1 : -1;
        if (key == KEYCODE_BUTTON_R2) pad.axes[5] = down ? 1 : -1;
    }

    Runnable sample(MotionEvent event) {
        InputDevice device = event.getDevice();
        int id = event.getDeviceId();
        float[] axes = {
            event.getAxisValue(AXIS_X), event.getAxisValue(AXIS_Y),
            event.getAxisValue(device.getMotionRange(AXIS_Z) == null ? AXIS_RX : AXIS_Z),
            event.getAxisValue(device.getMotionRange(AXIS_RZ) == null ? AXIS_RY : AXIS_RZ),
            trigger(event, AXIS_LTRIGGER, AXIS_BRAKE),
            trigger(event, AXIS_RTRIGGER, AXIS_GAS)
        };
        float hatX = event.getAxisValue(AXIS_HAT_X);
        float hatY = event.getAxisValue(AXIS_HAT_Y);
        return () -> {
            Pad pad = pads.computeIfAbsent(id, ignored -> new Pad());
            System.arraycopy(axes, 0, pad.axes, 0, 4);
            if (!Float.isNaN(axes[4])) pad.axes[4] = axes[4];
            if (!Float.isNaN(axes[5])) pad.axes[5] = axes[5];
            pad.hatX = hatX;
            pad.hatY = hatY;
        };
    }

    private static float trigger(MotionEvent event, int preferred, int alternative) {
        InputDevice device = event.getDevice();
        int axis = device.getMotionRange(preferred) == null ? alternative : preferred;
        InputDevice.MotionRange range = device.getMotionRange(axis);
        if (range == null || range.getRange() <= 0) return Float.NaN;
        return 2 * (event.getAxisValue(axis) - range.getMin()) / range.getRange() - 1;
    }

    void clear() { pads.clear(); }

    @Override public List<DeviceState> pollDevices() {
        pads.keySet().removeIf(id -> !isController(InputDevice.getDevice(id)));
        List<DeviceState> states = new ArrayList<>(pads.size());
        for (var entry : pads.entrySet()) {
            InputDevice device = InputDevice.getDevice(entry.getKey());
            if (device == null) continue;
            Pad pad = entry.getValue();
            boolean[] buttons = pad.buttons.clone();
            buttons[11] |= pad.hatY < -0.5f;
            buttons[12] |= pad.hatX > 0.5f;
            buttons[13] |= pad.hatY > 0.5f;
            buttons[14] |= pad.hatX < -0.5f;
            states.add(DeviceState.connected(entry.getKey(), device.getName(), buttons, pad.axes));
        }
        return states;
    }
}
