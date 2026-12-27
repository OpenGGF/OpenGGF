package com.openggf.control;

import com.openggf.platform.HostWindow;
import com.openggf.platform.TouchPreferences;
import com.openggf.platform.TouchPreferences.Control;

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
    private static final int JUMP = bit(GamepadInputManager.ACTION_A_BUTTON);
    private static final int BUTTON_B = bit(GamepadInputManager.ACTION_B_BUTTON);
    private static final int START = bit(GAMEPAD_BUTTON_START);
    private static final int BUTTON_C = bit(GamepadInputManager.ACTION_C_BUTTON);

    private static final int REWIND = bit(GamepadInputManager.REWIND_BUTTON);
    private static final double FALLBACK_PIXELS_PER_MM = 160 / 25.4;

    public record Disc(int x, int y, int radius) {
        boolean contains(double px, double py, double padding) {
            return radius > 0 && Math.hypot(px - x, py - y) <= radius + padding;
        }
    }

    /** Scenes distinguish all three actions and Start. The usual jump disc serves as A. */
    public record SceneButtons(Disc b, Disc c, Disc start) {
        private int buttonAt(double x, double y, int padding) {
            if (b.contains(x, y, padding)) return BUTTON_B;
            if (c.contains(x, y, padding)) return BUTTON_C;
            return start.contains(x, y, padding) ? START : 0;
        }
    }

    /** Circular controls in height-scaled native units, including the pillarboxes. */
    public record Layout(double scale, float width, float height, Disc pad, Disc jump, Disc pause,
                         Disc rewind, SceneButtons scene, int left, int padRight, int padTop,
                         int bottom, int padBottom, int hitPadding) {
        public static Layout fit(int framebufferWidth, int framebufferHeight, int viewportX,
                                 int viewportWidth, int viewportHeight, HostWindow.Insets safe,
                                 double pixelsPerMm, boolean rewindAllowed) {
            return fit(framebufferWidth, framebufferHeight, viewportX, viewportWidth, viewportHeight,
                    safe, pixelsPerMm, TouchControlContext.GAMEPLAY, rewindAllowed, TouchPreferences.DEFAULT);
        }

        public static Layout fit(int framebufferWidth, int framebufferHeight, int viewportX,
                                 int viewportWidth, int viewportHeight, HostWindow.Insets safe,
                                 double pixelsPerMm, TouchControlContext context, boolean rewindAllowed,
                                 TouchPreferences preferences) {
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
            boolean scene = context.primary == ABC;
            boolean clearCenter = framebufferWidth * 9L >= framebufferHeight * 20L;
            // Inside the picture, keep A and the pad clear of the standard scene key hints.
            if (scene && !clearCenter) {
                int footer = (int) ((height - 224) / 2) + com.openggf.mods.ui.MenuTheme.FOOTER_Y;
                bottom = Math.min(bottom, footer);
            }
            if (right <= left || bottom <= top) return null;

            double size = preferences.size() / 100.0;
            double center = (viewportX + viewportWidth / 2.0) / scale;
            // On narrow displays the lower-left controls share space with the lives counter.
            int leftBottom = !clearCenter && context.floating()
                    ? Math.min(bottom, (int) ((height - 224) / 2 + 196)) : bottom;
            var west = new Side(left, clearCenter ? (int) Math.floor(center - 160) : (int) (width * .36),
                    leftBottom, false);
            var east = new Side(clearCenter ? (int) Math.ceil(center + 160) : (int) (width * .64), right,
                    bottom, true);
            Side movement = preferences.onRight(Control.MOVEMENT) ? east : west;
            Side action = preferences.onRight(Control.JUMP) ? east : west;
            Side secondary = preferences.onRight(Control.PAUSE) ? east : west;
            Side history = preferences.onRight(Control.REWIND) ? east : west;
            int padding = Math.max(2, (int) Math.round(2 * mm));
            int lift = Math.max(margin, (int) Math.round(3 * mm));
            int minAction = (int) Math.ceil(4 * mm); // 8 mm diameter
            int maxStart = Math.min(18, (int) Math.round(5.5 * mm * 1.25));
            if (scene) {
                // Reduce the gaps before cutting into 8 mm touch targets.
                // Budget one extra unit of radius for the large setting.
                int rows = movement == action ? 4 : 3;
                int spare = bottom - top - 2 * rows * (minAction + 1) - 2 * rows;
                if (movement == action) spare -= lift;
                maxStart = Math.min(maxStart, Math.max(12, spare / 2));
                // Each gap includes both hit areas. The last action also
                // needs clearance from the footer when it ends the column.
                int edges = movement == action ? 8 : 7;
                padding = Math.clamp((spare - 2 * maxStart) / edges, 0,
                        Math.min(padding, (bottom - top) / 48));
            }
            int gap = 2 * padding + 2;
            int heightLimit = (bottom - top) / 4;

            // Pause stays at the outside edge even as rewind becomes available.
            boolean showPause = context.secondary != NONE;
            boolean showRewind = rewindAllowed && context.rewind;
            boolean paired = showPause && showRewind && secondary == history;
            int smallLimit = paired ? (secondary.width() - gap) / 4 : secondary.width() / 2;
            if (scene) smallLimit = Math.min(smallLimit, Math.min(16, maxStart));
            int smallRadius = radius(4.5 * mm * size, smallLimit, heightLimit / 2);
            int rewindRadius = paired ? smallRadius : radius(4.5 * mm * size, history.width() / 2, heightLimit / 2);
            Disc pause = new Disc(secondary.x(smallRadius, 0), top + smallRadius, showPause ? smallRadius : 0);
            Disc rewind = new Disc(history.x(rewindRadius, paired ? 2 * smallRadius + gap : 0),
                    top + rewindRadius, showRewind ? rewindRadius : 0);

            int padTop = top;
            if (showPause && secondary == movement) padTop = pause.y() + pause.radius() + 2;
            if (showRewind && history == movement) padTop = rewind.y() + rewind.radius() + 2;
            int padHeightLimit = Math.max(0, movement.bottom - padTop) / 2;
            int padRadius = context.pad
                    ? radius(13.5 * mm * size, movement.width() / 2, Math.min(heightLimit, padHeightLimit)) : 0;
            int jumpRadius = context.primary != NONE ? radius(9.5 * mm * size, action.width() / 2, heightLimit) : 0;
            int padInset = margin;
            int jumpBottom = action.bottom - lift;
            SceneButtons buttons = null;
            if (scene) {
                // Keep the middle of the picture available for scenes with pointer targets.
                Side startSide = secondary == west ? east : west;
                int r = radius(5.5 * mm * size, startSide.width() / 2, Math.min(maxStart, heightLimit / 2));
                Disc start = new Disc(startSide.x(r, 0), top + r, r);
                padTop = top + 2 * Math.max(r, smallRadius) + gap;
                // Keep the original bottom anchors. On narrow screens use
                // the outer margin first, then limit the stick to its side
                // of the central 40% reserved for picture interaction.
                int stickWidth = movement.width();
                if (framebufferWidth * 9L < framebufferHeight * 16L) {
                    int outside = movement == west ? left : (int) Math.ceil(width - right);
                    stickWidth = Math.min(stickWidth, Math.max(0, (int) (width * .30) - outside - padding - 1));
                }
                // Size all three preferences against the same available space.
                // Allow the large setting to use the spare lift above the footer.
                int maxTop = top + 2 * maxStart + gap;
                int space = Math.max(0, bottom - padding - maxTop - 2 * gap);
                int actionLimit = space / 6;
                int stickLimit = Math.min(heightLimit + 1, (movement.bottom - lift - maxTop) / 2);
                if (movement == action) {
                    // Prefer a stick twice the button diameter, sharing the
                    // column evenly if needed to keep the buttons usable.
                    space = Math.max(0, space - gap - (lift - padding));
                    actionLimit = Math.min(space / 8, Math.max(space / 10, minAction + 1));
                    stickLimit = (space - 6 * actionLimit) / 2;
                }
                padRadius = sceneRadius(13.5 * mm, size, heightLimit,
                        Math.min(stickWidth / 2, stickLimit));
                padInset = Math.clamp(stickWidth - 2 * padRadius, 0, margin);
                if (movement == action) jumpBottom -= 2 * padRadius + gap;
                int normalTop = top + 2 * Math.min(maxStart, (int) Math.round(5.5 * mm)) + gap;
                int normalLimit = movement == action ? actionLimit
                        : Math.max(minAction, (action.bottom - lift - normalTop - 2 * gap) / 6);
                jumpRadius = sceneRadius(6.5 * mm, size, normalLimit,
                        Math.min(action.width() / 2, actionLimit));
                jumpBottom = Math.max(jumpBottom, padTop + 6 * jumpRadius + 2 * gap);
                int x = action.x(jumpRadius, margin);
                int step = 2 * jumpRadius + gap;
                buttons = new SceneButtons(new Disc(x, jumpBottom - jumpRadius - step, jumpRadius),
                        new Disc(x, jumpBottom - jumpRadius - 2 * step, jumpRadius), start);
            } else if (movement == action && padRadius > 0 && jumpRadius > 0) {
                // Jump sits above the pad. Preserve both hit halos and room for the slide hint,
                // shrinking the controls together only when this side runs out of height.
                int separation = Math.max(20, gap);
                int available = Math.max(0, (jumpBottom - padTop - gap - separation) / 2);
                int requested = padRadius + jumpRadius;
                if (requested > available) {
                    padRadius = (int) Math.round((double) available * padRadius / requested);
                    jumpRadius = available - padRadius;
                }
                jumpBottom -= 2 * padRadius + separation;
                padTop = jumpBottom + 2;
            }
            Disc pad = new Disc(movement.x(padRadius, padInset),
                    Math.max(padTop + padRadius, movement.bottom - lift - padRadius), padRadius);
            Disc jump = new Disc(action.x(jumpRadius, margin), jumpBottom - jumpRadius, jumpRadius);
            if (context.startButton()) {
                // Mod levels can distinguish all three actions (e.g. Survey and Cancel
                // in Putt-Putt). Keep jump and the floating stick at gameplay size.
                Disc start = extraDisc(secondary, top, smallRadius, smallRadius, gap, pause, rewind, jump, pad);
                Side other = action == west ? east : west;
                Disc b = actionDisc(action, other, top, smallRadius, gap, pause, rewind, jump, pad, start);
                Disc c = actionDisc(action, other, top, smallRadius, gap, pause, rewind, jump, pad, start, b);
                buttons = new SceneButtons(b, c, start);
            }
            return new Layout(scale, width, height, pad, jump, pause, rewind, buttons,
                    movement.left, movement.right, padTop, bottom, movement.bottom, padding);
        }

        private static Disc actionDisc(Side action, Side other, int top, int radius, int gap, Disc... others) {
            // Allow a pair above jump. With movement and jump on the same side,
            // use the opposite edge if the entire column is already occupied.
            for (Side side : List.of(action, other)) {
                // Shrink only the extra disc on a crowded edge. Keep its second
                // row below the original full-size pause and rewind controls.
                int limit = Math.min(radius, (side.width() - gap) / 4);
                for (int r = limit; r >= Math.max(1, (radius + 1) / 2); r--) {
                    Disc disc = extraDisc(side, top, r, radius, gap, others);
                    if (disc.radius() > 0) return disc;
                }
            }
            return new Disc(0, 0, 0);
        }

        private static Disc extraDisc(Side side, int top, int radius, int rowRadius, int gap, Disc... others) {
            int step = 2 * radius + gap;
            for (int row = 0; row < 3; row++) {
                candidate: for (int column = 0; column < 3; column++) {
                    int x = side.x(radius, column * step), y = top + radius + row * (2 * rowRadius + gap);
                    if (y + radius > side.bottom) break;
                    for (Disc other : others) {
                        if (other.radius() > 0 && Math.hypot(x - other.x(), y - other.y())
                                < radius + other.radius() + gap) continue candidate;
                    }
                    return new Disc(x, y, radius);
                }
            }
            return new Disc(0, 0, 0);
        }

        private record Side(int left, int right, int bottom, boolean rightHand) {
            int width() { return right - left; }

            int x(int radius, int inset) {
                int offset = radius + Math.min(inset, Math.max(0, width() - 2 * radius));
                return rightHand ? right - offset : left + offset;
            }
        }

        public boolean secondaryAt(double x, double y) {
            return pause.contains(x, y, hitPadding);
        }

        private static int sceneRadius(double desired, double size, int normalLimit, int limit) {
            // Reserve one unit for enlargement even if all three requested
            // sizes would otherwise saturate the same physical bound.
            double normal = Math.min(desired, Math.min(normalLimit, Math.max(1, limit - 1)));
            return radius(normal * size, limit, limit);
        }

        private static int radius(double desired, int widthLimit, int heightLimit) {
            return Math.max(0, Math.min((int) Math.round(desired), Math.min(widthLimit, heightLimit)));
        }

        public boolean inPadZone(double x, double y) {
            if (jump.contains(x, y, hitPadding) || rewind.contains(x, y, hitPadding) || secondaryAt(x, y)
                    || scene != null && scene.buttonAt(x, y, hitPadding) != 0) return false;
            return pad.contains(x, y, 0) || (pad.radius() > 0 && x >= left && x < padRight
                    && y >= Math.max(height * .48, padTop) && y < bottom);
        }

        Disc floatingPad(double x, double y) {
            int r = pad.radius();
            return new Disc(clampAnchor(x, left + r, padRight - r),
                    clampAnchor(y, padTop + r, padBottom - r), r);
        }

        private static int clampAnchor(double coordinate, int min, int max) {
            return min <= max ? Math.clamp(Math.round(coordinate), min, max) : (int) (((long) min + max) / 2);
        }

        public boolean contains(double x, double y, boolean floating) {
            return (floating ? inPadZone(x, y) : pad.contains(x, y, hitPadding))
                    || jump.contains(x, y, hitPadding) || pause.contains(x, y, hitPadding)
                    || rewind.contains(x, y, hitPadding) || scene != null && scene.buttonAt(x, y, hitPadding) != 0;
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
    private final Map<Integer, Long> connectedScratch = new HashMap<>();
    private int lastTouchSample = Integer.MIN_VALUE;
    private List<DeviceState> cachedTouchDeviceList;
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
        return (pressed & (JUMP | START | BUTTON_B | BUTTON_C)) != 0;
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
            return confirmUsesFaceButton ? BUTTON_C : START;
        }
        if (layout.scene() != null) {
            int button = layout.scene().buttonAt(x, y, layout.hitPadding());
            if (button != 0) return button;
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
        if (devices.isEmpty()) {
            physicalActive = false;
            if (!physicalState.isEmpty()) physicalState.clear();
        } else {
            connectedScratch.clear();
            for (int i = 0, n = devices.size(); i < n; i++) {
                var device = devices.get(i);
                if (device == null || !device.connected()) continue;
                long bits = activity(device);
                long previous = physicalState.getOrDefault(device.joystickId(), 0L);
                if ((bits & ~previous) != 0) {
                    physicalActive = true;
                    cancel();
                }
                connectedScratch.put(device.joystickId(), bits);
            }
            if (connectedScratch.isEmpty()) physicalActive = false;
            physicalState.clear();
            physicalState.putAll(connectedScratch);
        }
        if (!enabled || !visible()) return devices;
        int sample = (held & DIRECTIONS) == 0 ? held | latched : held | (latched & ~DIRECTIONS);
        if (sample == lastTouchSample && cachedTouchDeviceList != null) {
            return cachedTouchDeviceList;
        }
        boolean[] buttons = new boolean[GAMEPAD_BUTTON_LAST + 1];
        for (int i = 0; i < buttons.length; i++) buttons[i] = (sample & bit(i)) != 0;
        lastTouchSample = sample;
        cachedTouchDeviceList = List.of(DeviceState.connected(DEVICE_ID, "Touch controls", buttons, 0, 0));
        return cachedTouchDeviceList;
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
                             boolean jump, boolean rewind, boolean secondary,
                             boolean b, boolean c, boolean start) {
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
        int primary = context.primary == OK ? START | BUTTON_C : JUMP;
        int active = held | latched;
        return new Appearance(pad, thumb, context.floating() && !hasSteered,
                (held & UP) != 0, (held & DOWN) != 0, (held & LEFT) != 0, (held & RIGHT) != 0,
                (active & primary) != 0, (held & REWIND) != 0, secondaryPressed,
                (active & BUTTON_B) != 0, (active & BUTTON_C) != 0, (active & START) != 0);
    }
}
