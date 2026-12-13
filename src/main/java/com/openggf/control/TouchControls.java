package com.openggf.control;

import com.openggf.platform.HostWindow;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;

import static com.openggf.control.TouchControlContext.Action.*;
import static com.openggf.control.WindowInputCodes.*;

/** Virtual player-one pad. Its coordinates are shared between hit testing and drawing. */
public final class TouchControls implements GamepadStateSource {
    static final int DEVICE_ID = Integer.MAX_VALUE;
    private static final int UP = bit(GAMEPAD_BUTTON_DPAD_UP);
    private static final int DOWN = bit(GAMEPAD_BUTTON_DPAD_DOWN);
    private static final int LEFT = bit(GAMEPAD_BUTTON_DPAD_LEFT);
    private static final int RIGHT = bit(GAMEPAD_BUTTON_DPAD_RIGHT);
    private static final int DIRECTIONS = UP | DOWN | LEFT | RIGHT;
    private static final int JUMP = bit(GAMEPAD_BUTTON_X);
    private static final int START = bit(GAMEPAD_BUTTON_START);
    private static final int FACE_CONFIRM = bit(GamepadInputManager.ACTION_C_BUTTON);

    private static final int REWIND = bit(GamepadInputManager.REWIND_BUTTON);
    private static final double FALLBACK_PIXELS_PER_MM = 160 / 25.4;

    public record Disc(int x, int y, int radius) {
        boolean contains(double px, double py, double padding) {
            return radius > 0 && Math.hypot(px - x, py - y) <= radius + padding;
        }
    }

    /** Circular controls in height-scaled native units, including the pillarboxes. */
    public record Layout(double scale, float width, float height, Disc pad, Disc jump, Disc pause,
                         Disc rewind, int left, int padRight, int top, int bottom, int padBottom, int hitPadding) {
        public static Layout fit(int framebufferWidth, int framebufferHeight, int viewportX,
                                 int viewportWidth, int viewportHeight, HostWindow.Insets safe,
                                 double pixelsPerMm, boolean rewindAllowed) {
            return fit(framebufferWidth, framebufferHeight, viewportX, viewportWidth, viewportHeight,
                    safe, pixelsPerMm, TouchControlContext.GAMEPLAY, rewindAllowed, 1, false);
        }

        public static Layout fit(int framebufferWidth, int framebufferHeight, int viewportX,
                                 int viewportWidth, int viewportHeight, HostWindow.Insets safe,
                                 double pixelsPerMm, TouchControlContext context, boolean rewindAllowed,
                                 double size, boolean leftHanded) {
            if (viewportWidth <= 0 || viewportHeight <= 0) return null;
            double scale = viewportHeight / 224.0;
            float width = (float) (framebufferWidth / scale);
            float height = (float) (framebufferHeight / scale);
            double mm = (pixelsPerMm > 0 ? pixelsPerMm : FALLBACK_PIXELS_PER_MM) / scale;
            int margin = Math.max(3, (int) Math.round(2 * mm));
            int left = (int) Math.ceil(safe.left() / scale) + margin;
            int right = (int) Math.floor((framebufferWidth - safe.right()) / scale) - margin;
            int top = (int) Math.ceil(safe.top() / scale) + margin;
            int bottom = (int) Math.floor((framebufferHeight - safe.bottom()) / scale) - margin;
            if (right <= left || bottom <= top) return null;

            if (leftHanded) {
                int oldLeft = left;
                left = (int) width - right;
                right = (int) width - oldLeft;
            }
            double center = (viewportX + viewportWidth / 2.0) / scale;
            if (leftHanded) center = width - center;
            boolean clearCenter = framebufferWidth * 9L >= framebufferHeight * 20L;
            int padRight = clearCenter ? (int) Math.floor(center - 160) : (int) (width * .36);
            int jumpLeft = clearCenter ? (int) Math.ceil(center + 160) : (int) (width * .64);
            int heightLimit = (bottom - top) / 4;
            int padRadius = radius(13.5 * mm * size, (padRight - left) / 2, heightLimit);
            int jumpRadius = radius(9.5 * mm * size, (right - jumpLeft) / 2, heightLimit);
            int smallRadius = radius(4.5 * mm * size, Math.min(padRight - left, right - jumpLeft) / 2,
                    heightLimit / 2);
            int lift = Math.max(margin, (int) Math.round(3 * mm));
            int padX = Math.min(padRight - padRadius, left + padRadius + margin);
            int jumpX = Math.max(jumpLeft + jumpRadius, right - jumpRadius - margin);
            // Keep whichever button ends up on the left clear of the lives display.
            int leftBottom = !clearCenter && context.floating()
                    ? Math.min(bottom, (int) ((height - 224) / 2 + 196))
                    : bottom;
            int padBottom = Math.max(top + 2 * padRadius, leftHanded ? bottom : leftBottom);
            int jumpBottom = leftHanded ? leftBottom : bottom;
            Disc pad = new Disc(padX, Math.max(top + padRadius, padBottom - padRadius - lift),
                    context.pad ? padRadius : 0);
            Disc jump = new Disc(jumpX, Math.max(top + jumpRadius, jumpBottom - jumpRadius - lift),
                    context.primary == NONE ? 0 : jumpRadius);
            Disc pause = new Disc(right - smallRadius, top + smallRadius, context.secondary == NONE ? 0 : smallRadius);
            Disc rewind = new Disc(left + smallRadius, top + smallRadius, rewindAllowed && context.rewind ? smallRadius : 0);
            if (leftHanded) {
                int oldLeft = left;
                left = (int) width - padRight;
                padRight = (int) width - oldLeft;
                pad = mirror(pad, width);
                jump = mirror(jump, width);
                pause = mirror(pause, width);
                rewind = mirror(rewind, width);
            }
            return new Layout(scale, width, height, pad, jump, pause, rewind,
                    left, padRight, top, bottom, padBottom, Math.max(2, (int) Math.round(2 * mm)));
        }

        private static Disc mirror(Disc disc, float width) {
            return new Disc((int) width - disc.x(), disc.y(), disc.radius());
        }

        public boolean secondaryAt(double x, double y) {
            return pause.contains(x, y, hitPadding);
        }

        private static int radius(double desired, int widthLimit, int heightLimit) {
            return Math.max(0, Math.min((int) Math.round(desired), Math.min(widthLimit, heightLimit)));
        }

        public boolean inPadZone(double x, double y) {
            return pad.contains(x, y, 0) || (pad.radius() > 0 && x >= left && x < padRight
                    && y >= Math.max(height * .48, top + pad.radius()) && y < bottom);
        }

        Disc floatingPad(double x, double y) {
            int r = pad.radius();
            return new Disc(Math.clamp((int) Math.round(x), left + r, padRight - r),
                    Math.clamp((int) Math.round(y), top + r, padBottom - r), r);
        }

        public boolean contains(double x, double y, boolean floating) {
            return (floating ? inPadZone(x, y) : pad.contains(x, y, hitPadding))
                    || jump.contains(x, y, hitPadding) || pause.contains(x, y, hitPadding)
                    || rewind.contains(x, y, hitPadding);
        }
    }

    private static final class Contact {
        int buttons;
    }

    private static final long IDLE_NANOS = 3_000_000_000L;
    private static final long FADE_NANOS = 400_000_000L;

    private final GamepadStateSource physical;
    private final LongSupplier clock;
    private long lastTouch;
    private TouchControlContext context = TouchControlContext.GAMEPLAY;
    private TouchStageControls.Directions directions = TouchStageControls.Directions.ALL;
    private boolean confirmUsesFaceButton;

    public void mapControls(TouchStageControls.Directions directions, boolean confirmUsesFaceButton) {
        this.directions = directions;
        this.confirmUsesFaceButton = confirmUsesFaceButton;
    }
    private final Map<Integer, Contact> contacts = new HashMap<>();
    private Integer padPointer;
    private double anchorX, anchorY, dragX, dragY;
    private boolean hasSteered;
    private boolean secondaryPressed;
    private final Map<Integer, Long> physicalState = new HashMap<>();
    private int held;
    private int latched;
    private boolean enabled;
    private boolean physicalActive;

    public TouchControls(GamepadStateSource physical) {
        this(physical, System::nanoTime);
    }

    TouchControls(GamepadStateSource physical, LongSupplier clock) {
        this.physical = physical;
        this.clock = clock;
        lastTouch = clock.getAsLong();
    }

    public void context(TouchControlContext next) {
        if (context != next) cancel();
        if (!context.floating() && next.floating()) lastTouch = clock.getAsLong();
        context = next;
        enabled(next == TouchControlContext.TITLE || next == TouchControlContext.SKIP || next.primary != NONE || next.pad);
    }

    public float opacity(float configured) {
        if (context.primary == OK || !contacts.isEmpty() || secondaryPressed) return configured;
        float fade = Math.clamp((clock.getAsLong() - lastTouch - IDLE_NANOS) / (float) FADE_NANOS, 0, 1);
        return configured * (1 - .55f * fade);
    }

    public void enabled(boolean enabled) {
        if (this.enabled && !enabled) cancel();
        this.enabled = enabled;
    }

    public boolean visible() { return !physicalActive; }

    public void noteTouch() {
        physicalActive = false;
        lastTouch = clock.getAsLong();
    }

    public void tapStart() { latched |= START; }

    public void secondaryPressed(boolean pressed) { secondaryPressed = pressed; }

    public boolean touch(int pointer, HostWindow.TouchAction action, Layout layout, double x, double y,
                      boolean floating) {
        if (!enabled) return false;
        noteTouch();
        switch (action) {
            case DOWN -> {
                // A drag belongs to the steering finger until release, even over
                // another control. A second finger can still jump independently.
                if (floating && padPointer == null && layout.inPadZone(x, y)) {
                    padPointer = pointer;
                    anchorX = x;
                    anchorY = y;
                }
                Contact contact = new Contact();
                contacts.put(pointer, contact);
                contact.buttons = buttons(pointer, layout, x, y, floating);
            }
            case MOVE -> {
                Contact contact = contacts.get(pointer);
                if (contact != null) contact.buttons = buttons(pointer, layout, x, y, floating);
            }
            case UP -> {
                contacts.remove(pointer);
                if (java.util.Objects.equals(padPointer, pointer)) padPointer = null;
            }
            case CANCEL -> {
                cancel();
                return false;
            }
        }
        int previous = held;
        held = 0;
        for (Contact contact : contacts.values()) held |= contact.buttons;
        int pressed = held & ~previous;
        if ((pressed & DIRECTIONS) != 0) latched = (latched & ~DIRECTIONS) | (held & DIRECTIONS);
        latched |= pressed & ~(DIRECTIONS | REWIND);
        return (pressed & (JUMP | START | FACE_CONFIRM)) != 0;
    }

    private int buttons(int pointer, Layout layout, double x, double y, boolean floating) {
        if (java.util.Objects.equals(padPointer, pointer)) {
            dragX = x - anchorX;
            dragY = y - anchorY;
            int steering = direction(dragX, dragY, layout.pad().radius());
            if (steering != 0) hasSteered = true;
            return steering;
        }
        if (layout.jump().contains(x, y, layout.hitPadding())) {
            if (context.primary != OK) return JUMP;
            return confirmUsesFaceButton ? FACE_CONFIRM : START;
        }
        if (layout.rewind().contains(x, y, layout.hitPadding())) return REWIND;
        return context.pad && !floating && layout.pad().contains(x, y, layout.hitPadding())
                ? direction(x - layout.pad().x(), y - layout.pad().y(), layout.pad().radius()) : 0;
    }

    private int direction(double dx, double dy, int radius) {
        return directionBits(dx, dy, radius)
                & ((directions.up ? UP : 0) | (directions.down ? DOWN : 0) | LEFT | RIGHT);
    }

    private static int directionBits(double dx, double dy, int radius) {
        if (Math.hypot(dx, dy) <= radius * .20) return 0;
        // Eight sectors, with a wider lower vertical sector for spin dashes.
        if (dy > 0 && Math.abs(dx) <= dy * .60) return DOWN;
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

    public void cancel() {
        contacts.clear();
        padPointer = null;
        secondaryPressed = false;
        held = 0;
        latched = 0;
    }

    public void rewindAllowed(boolean allowed) {
        if (!allowed) {
            held &= ~REWIND;
            for (Contact contact : contacts.values()) contact.buttons &= ~REWIND;
        }
    }

    @Override public List<DeviceState> pollDevices() {
        return pollDevices(true);
    }

    List<DeviceState> pollDevices(boolean hardwareEnabled) {
        List<DeviceState> devices = hardwareEnabled ? physical.pollDevices() : List.of();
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
        if (!enabled || !visible()) return devices;
        int sample = (held & DIRECTIONS) == 0 ? held | latched : held | (latched & ~DIRECTIONS);
        boolean[] buttons = new boolean[GAMEPAD_BUTTON_LAST + 1];
        for (int i = 0; i < buttons.length; i++) buttons[i] = (sample & bit(i)) != 0;
        return List.of(DeviceState.connected(DEVICE_ID, "Touch controls", buttons, 0, 0));
    }

    private static long activity(DeviceState device) {
        long bits = 0;
        for (int i = 0; i <= GAMEPAD_BUTTON_LAST; i++) if (device.buttonDown(i)) bits |= bit(i);
        float[] axes = device.axes();
        for (int i = 0; i < 4; i++) {
            if (axes[i] > .5) bits |= 1L << (32 + 2 * i);
            if (axes[i] < -.5) bits |= 1L << (33 + 2 * i);
        }
        for (int i = 4; i < axes.length; i++) if (axes[i] > .5) bits |= 1L << (36 + i);
        return bits;
    }

    private static int bit(int index) { return 1 << index; }

    /** The thumb exists only while a finger owns the floating pad. */
    public record Appearance(Disc pad, Disc thumb, boolean showSlideHint,
                             boolean up, boolean down, boolean left, boolean right,
                             boolean jump, boolean rewind, boolean secondary) {
        public boolean steering() { return up || down || left || right; }
    }

    public Appearance appearance(Layout layout) {
        Disc pad = layout.pad();
        Disc thumb = null;
        if (padPointer != null) {
            pad = layout.floatingPad(anchorX, anchorY);
            // The drawn plate can be clamped against the safe edge. Travel still
            // starts at the actual touch, just as it does for direction().
            double travel = Math.hypot(dragX, dragY);
            double scale = travel > 0 ? Math.min(1, pad.radius() * .27 / travel) : 1;
            thumb = new Disc(pad.x() + (int) Math.round(dragX * scale),
                    pad.y() + (int) Math.round(dragY * scale), Math.max(2, pad.radius() / 8));
        }
        int primary = context.primary == OK ? START | FACE_CONFIRM : JUMP;
        return new Appearance(pad, thumb, context.floating() && !hasSteered,
                (held & UP) != 0, (held & DOWN) != 0, (held & LEFT) != 0, (held & RIGHT) != 0,
                ((held | latched) & primary) != 0, (held & REWIND) != 0, secondaryPressed);
    }
}
