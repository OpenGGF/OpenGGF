package com.openggf.android;

import android.content.Context;
import android.hardware.input.InputManager;
import android.os.Handler;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;

import com.openggf.platform.HostGamepads;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static android.view.KeyEvent.*;
import static android.view.MotionEvent.*;

/** Android input events become standard GLFW-order controller snapshots on the engine thread. */
final class AndroidGamepads implements HostGamepads, InputManager.InputDeviceListener {
    private static final class Pad {
        final String name;
        final int rightX;
        final int rightY;
        final InputDevice.MotionRange leftTrigger;
        final InputDevice.MotionRange rightTrigger;
        final boolean[] buttons = new boolean[15];
        final float[] axes = {0, 0, 0, 0, -1, -1};
        float hatX, hatY;

        Pad(InputDevice device) {
            name = device.getName();
            rightX = range(device, AXIS_Z) == null ? AXIS_RX : AXIS_Z;
            rightY = range(device, AXIS_RZ) == null ? AXIS_RY : AXIS_RZ;
            leftTrigger = triggerRange(device, AXIS_LTRIGGER, AXIS_BRAKE);
            rightTrigger = triggerRange(device, AXIS_RTRIGGER, AXIS_GAS);
        }

        void clear() {
            Arrays.fill(buttons, false);
            Arrays.fill(axes, 0, 4, 0f);
            axes[4] = axes[5] = -1f;
            hatX = hatY = 0f;
        }
    }

    private final InputManager input;
    private final Handler ui;
    /** Keyed by raw Android device ID; the engine sees {@link #slots} instead. */
    private final Map<Integer, Pad> pads = new HashMap<>();
    private final ControllerSlots slots = new ControllerSlots();
    private boolean listening;

    AndroidGamepads(Context context, Handler ui) {
        input = context.getSystemService(InputManager.class);
        this.ui = ui;
    }

    synchronized void open() {
        if (listening || input == null) return;
        listening = true;
        input.registerInputDeviceListener(this, ui);
        refresh();
    }

    synchronized void refresh() {
        if (!listening) return;
        int[] ids = InputDevice.getDeviceIds();
        var connected = new HashSet<Integer>();
        for (int id : ids) connected.add(id);
        // Drop missing pads first, so a controller that reconnected under a new raw ID
        // (its remove event missed) can take back the slot its old entry held.
        pads.keySet().retainAll(connected);
        slots.retainAll(connected);
        for (int id : ids) {
            if (!pads.containsKey(id)) updateDevice(id);
        }
    }

    synchronized void close() {
        if (!listening) return;
        listening = false;
        input.unregisterInputDeviceListener(this);
        pads.clear();
        slots.clear();
    }

    @Override public synchronized void onInputDeviceAdded(int id) {
        if (listening) updateDevice(id);
    }

    @Override public void onInputDeviceChanged(int id) { onInputDeviceAdded(id); }

    @Override public synchronized void onInputDeviceRemoved(int id) {
        pads.remove(id);
        slots.release(id);
    }

    private void updateDevice(int id) {
        InputDevice device = InputDevice.getDevice(id);
        // A changed controller keeps its slot; a seventeenth controller is ignored.
        if (isController(device) && slots.assign(id) >= 0) {
            pads.put(id, new Pad(device));
        } else {
            pads.remove(id);
            slots.release(id);
        }
    }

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

    synchronized Runnable key(int id, int key, boolean down) {
        Pad pad = pads.get(id);
        return () -> {
            synchronized (this) {
                if (pad == null || pads.get(id) != pad) return;
                int button = button(key);
                if (button >= 0) pad.buttons[button] = down;
                if (key == KEYCODE_BUTTON_L2 && pad.leftTrigger == null) pad.axes[4] = down ? 1 : -1;
                if (key == KEYCODE_BUTTON_R2 && pad.rightTrigger == null) pad.axes[5] = down ? 1 : -1;
            }
        };
    }

    synchronized Runnable sample(MotionEvent event) {
        int id = event.getDeviceId();
        Pad pad = pads.get(id);
        if (pad == null) return null;
        float[] axes = {
            event.getAxisValue(AXIS_X), event.getAxisValue(AXIS_Y),
            event.getAxisValue(pad.rightX), event.getAxisValue(pad.rightY),
            trigger(event, pad.leftTrigger), trigger(event, pad.rightTrigger)
        };
        float hatX = event.getAxisValue(AXIS_HAT_X);
        float hatY = event.getAxisValue(AXIS_HAT_Y);
        return () -> {
            synchronized (this) {
                if (pads.get(id) != pad) return;
                System.arraycopy(axes, 0, pad.axes, 0, 4);
                if (pad.leftTrigger != null) pad.axes[4] = axes[4];
                if (pad.rightTrigger != null) pad.axes[5] = axes[5];
                pad.hatX = hatX;
                pad.hatY = hatY;
            }
        };
    }

    private static InputDevice.MotionRange range(InputDevice device, int axis) {
        return device.getMotionRange(axis, InputDevice.SOURCE_JOYSTICK);
    }

    private static InputDevice.MotionRange triggerRange(InputDevice device, int preferred, int alternative) {
        var primary = range(device, preferred);
        if (primary != null && primary.getRange() > 0) return primary;
        var fallback = range(device, alternative);
        return fallback != null && fallback.getRange() > 0 ? fallback : null;
    }

    private static float trigger(MotionEvent event, InputDevice.MotionRange range) {
        if (range == null) return -1f;
        return Math.max(-1f, Math.min(1f, 2 * (event.getAxisValue(range.getAxis()) - range.getMin())
                / range.getRange() - 1));
    }

    synchronized void clear() { pads.values().forEach(Pad::clear); }

    @Override public synchronized List<Sample> pollDevices() {
        if (pads.isEmpty()) return List.of();
        List<Sample> states = new ArrayList<>(pads.size());
        // Publish slots 0..15 in slot order: raw Android IDs are arbitrary and can be above 15,
        // while engine bindings (and creator defaults on device 0) use small device numbers.
        for (int slot = 0; slot < ControllerSlots.COUNT; slot++) {
            if (!slots.used(slot)) continue;
            Pad pad = pads.get(slots.rawIdAt(slot));
            if (pad == null) continue;
            boolean[] buttons = pad.buttons.clone();
            buttons[11] |= pad.hatY < -0.5f;
            buttons[12] |= pad.hatX > 0.5f;
            buttons[13] |= pad.hatY > 0.5f;
            buttons[14] |= pad.hatX < -0.5f;
            states.add(new Sample(slot, pad.name, buttons, pad.axes.clone()));
        }
        return states;
    }
}
