package com.openggf.control;

import com.openggf.game.MenuChrome;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.graphics.PixelFont;
import com.openggf.graphics.PixelFontTextRenderer;
import com.openggf.platform.HostWindow;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.lwjgl.glfw.GLFW.*;

/** Virtual player-one pad. Its coordinates are shared between hit testing and drawing. */
public final class TouchControls implements GamepadStateSource {
    private static final int DEVICE_ID = Integer.MAX_VALUE;
    private static final int UP = bit(GLFW_GAMEPAD_BUTTON_DPAD_UP);
    private static final int DOWN = bit(GLFW_GAMEPAD_BUTTON_DPAD_DOWN);
    private static final int LEFT = bit(GLFW_GAMEPAD_BUTTON_DPAD_LEFT);
    private static final int RIGHT = bit(GLFW_GAMEPAD_BUTTON_DPAD_RIGHT);
    private static final int DIRECTIONS = UP | DOWN | LEFT | RIGHT;
    private static final int JUMP = bit(GLFW_GAMEPAD_BUTTON_X);
    private static final int PAUSE = bit(GLFW_GAMEPAD_BUTTON_START);

    public record Rect(int x, int y, int width, int height) {
        boolean contains(double px, double py) {
            return px >= x && px < x + width && py >= y && py < y + height;
        }
        int centerX() { return x + width / 2; }
        int centerY() { return y + height / 2; }
    }

    /** Units are native pixels at the viewport's scale, including the surrounding bars. */
    public record Layout(double scale, int width, int height, Rect pad, Rect jump, Rect pause) {
        public static Layout fit(int framebufferWidth, int framebufferHeight, int viewportX, int viewportY,
                                 int viewportWidth, int viewportHeight, int playfieldWidth,
                                 HostWindow.Insets safe) {
            if (viewportWidth <= 0 || viewportHeight <= 0) return null;
            double scale = viewportHeight / 224.0;
            int width = (int) Math.ceil(framebufferWidth / scale);
            int height = (int) Math.ceil(framebufferHeight / scale);
            double viewCenter = (viewportX + viewportWidth / 2.0) / scale;
            int leftLimit = (int) Math.floor(viewCenter - playfieldWidth / 2.0);
            int rightLimit = (int) Math.ceil(viewCenter + playfieldWidth / 2.0);
            int left = (int) Math.ceil(safe.left() / scale) + 2;
            int right = (int) Math.floor((framebufferWidth - safe.right()) / scale) - 2;
            int bottom = (int) Math.floor((framebufferHeight - Math.max(viewportY, safe.bottom())) / scale);
            int leftSize = Math.max(0, Math.min(56, leftLimit - left - 2));
            int rightSize = Math.max(0, Math.min(56, right - rightLimit - 2));
            return new Layout(scale, width, height,
                    new Rect(left, bottom - 12 - leftSize, leftSize, leftSize),
                    new Rect(right - rightSize, bottom - 12 - rightSize, rightSize, rightSize),
                    new Rect(right - Math.min(32, rightSize), bottom - 96, Math.min(32, rightSize), 28));
        }

        public boolean contains(double x, double y) {
            return pad.contains(x, y) || jump.contains(x, y) || pause.contains(x, y);
        }
    }

    private final GamepadStateSource physical;
    private final Map<Integer, Integer> contacts = new HashMap<>();
    private final Map<Integer, Long> physicalState = new HashMap<>();
    private int held;
    private int latched;
    private boolean enabled;
    private boolean physicalActive;

    public TouchControls(GamepadStateSource physical) {
        this.physical = physical;
    }

    public void enabled(boolean enabled) {
        if (this.enabled && !enabled) cancel();
        this.enabled = enabled;
    }

    public boolean visible() { return enabled && !physicalActive; }

    public void noteTouch() { physicalActive = false; }

    public void touch(int pointer, HostWindow.TouchAction action, Layout layout, double x, double y) {
        if (!enabled) return;
        switch (action) {
            case DOWN -> {
                noteTouch();
                contacts.put(pointer, buttons(layout, x, y));
            }
            case MOVE -> {
                if (contacts.containsKey(pointer)) contacts.put(pointer, buttons(layout, x, y));
            }
            case UP -> contacts.remove(pointer);
            case CANCEL -> {
                cancel();
                return;
            }
        }
        int previous = held;
        held = 0;
        for (int buttons : contacts.values()) held |= buttons;
        int pressed = held & ~previous;
        if ((pressed & DIRECTIONS) != 0) latched = (latched & ~DIRECTIONS) | (held & DIRECTIONS);
        latched |= pressed & ~DIRECTIONS;
    }

    private static int buttons(Layout layout, double x, double y) {
        if (layout.jump().contains(x, y)) return JUMP;
        if (layout.pause().contains(x, y)) return PAUSE;
        var pad = layout.pad();
        if (!pad.contains(x, y)) return 0;
        double dx = (x - pad.centerX()) / (pad.width() / 2.0);
        double dy = (y - pad.centerY()) / (pad.height() / 2.0);
        if (Math.hypot(dx, dy) < .19) return 0;
        // Eight sectors, with the lower vertical sector widened for spin dashes.
        if (dy > 0 && Math.abs(dx) <= dy * .54) return DOWN;
        int sector = Math.floorMod((int) Math.round(Math.atan2(dy, dx) / (Math.PI / 4)), 8);
        return switch (sector) {
            case 0 -> RIGHT;
            case 1 -> DOWN | RIGHT;
            case 2 -> DOWN;
            case 3 -> DOWN | LEFT;
            case 4 -> LEFT;
            case 5 -> UP | LEFT;
            case 6 -> UP;
            default -> UP | RIGHT;
        };
    }

    /** Clear the pulse after an engine input consumer acknowledges its sample. */
    public void acknowledge() { latched = 0; }

    public void cancel() { contacts.clear(); held = 0; latched = 0; }

    @Override public List<DeviceState> pollDevices() {
        List<DeviceState> devices = physical.pollDevices();
        var connected = new HashMap<Integer, Long>();
        for (var device : devices) {
            if (device == null || !device.connected()) continue;
            long bits = activity(device);
            long previous = physicalState.getOrDefault(device.joystickId(), 0L);
            if ((bits & ~previous) != 0) {
                physicalActive = true;
                cancel();
            }
            connected.put(device.joystickId(), bits);
        }
        if (connected.isEmpty()) physicalActive = false;
        physicalState.clear();
        physicalState.putAll(connected);
        if (!visible()) return devices;
        int sample = (held & DIRECTIONS) == 0 ? held | latched : held | (latched & ~DIRECTIONS);
        boolean[] buttons = new boolean[GLFW_GAMEPAD_BUTTON_LAST + 1];
        for (int i = 0; i < buttons.length; i++) buttons[i] = (sample & bit(i)) != 0;
        return List.of(DeviceState.connected(DEVICE_ID, "Touch controls", buttons, 0, 0));
    }

    private static long activity(DeviceState device) {
        long bits = 0;
        for (int i = 0; i <= GLFW_GAMEPAD_BUTTON_LAST; i++) if (device.buttonDown(i)) bits |= bit(i);
        float[] axes = device.axes();
        for (int i = 0; i < 4; i++) {
            if (axes[i] > .5) bits |= 1L << (32 + 2 * i);
            if (axes[i] < -.5) bits |= 1L << (33 + 2 * i);
        }
        for (int i = 4; i < axes.length; i++) if (axes[i] > .5) bits |= 1L << (36 + i);
        return bits;
    }

    private static int bit(int index) { return 1 << index; }

    public void draw(Layout layout, PixelFontTextRenderer renderer) {
        renderer.setProjectionMatrix(OrthoMatrix.ortho2D(0, layout.width(), 224 - layout.height(), 224));
        PixelFont font = renderer.font();
        font.beginMegaBatch();
        try {
            drawButton(font, layout.pad(), "", DIRECTIONS);
            var pad = layout.pad();
            if (pad.width() >= 24) {
                arrow(font, "↑", pad.centerX(), pad.y() + 2, UP);
                arrow(font, "↓", pad.centerX(), pad.y() + pad.height() - 10, DOWN);
                arrow(font, "←", pad.x() + 6, pad.centerY() - 4, LEFT);
                arrow(font, "→", pad.x() + pad.width() - 6, pad.centerY() - 4, RIGHT);
            }
            drawButton(font, layout.jump(), "A", JUMP);
            drawButton(font, layout.pause(), "", PAUSE);
            if (layout.pause().width() >= MenuChrome.ICON_SIZE + 4) {
                MenuChrome.icon(font, MenuChrome.Icon.PAUSE, layout.pause().centerX() - 3,
                        layout.pause().centerY() - 3, (held & PAUSE) != 0 ? MenuChrome.GOLD : MenuChrome.CYAN);
            }
        } finally {
            font.endMegaBatch();
        }
    }

    private void drawButton(PixelFont font, Rect rect, String label, int mask) {
        if (rect.width() < 12 || rect.height() < 12) return;
        boolean selected = (held & mask) != 0;
        MenuChrome.fill(font, rect.x(), rect.y(), rect.width(), rect.height(), MenuChrome.NAVY, .74f);
        MenuChrome.outline(font, rect.x(), rect.y(), rect.width(), rect.height(),
                selected ? MenuChrome.GOLD : MenuChrome.EDGE, .9f, 1);
        if (!label.isEmpty()) arrow(font, label, rect.centerX(), rect.centerY() - 4, mask);
    }

    private void arrow(PixelFont font, String label, int center, int top, int mask) {
        MenuChrome.compact(font, label, center - MenuChrome.compactWidth(label) / 2, top,
                (held & mask) != 0 ? MenuChrome.GOLD : MenuChrome.CYAN);
    }
}
