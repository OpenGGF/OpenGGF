package com.openggf.control;

import com.openggf.platform.HostWindow;
import com.openggf.platform.TouchPreferences;
import com.openggf.platform.TouchProfile;
import com.openggf.platform.TouchProfile.Button;
import com.openggf.platform.TouchPreferences.Control;

import java.util.ArrayList;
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
    // Reserve two contact bits beyond the standard buttons for the virtual trigger axes.
    private static final int BUTTON_X = bit(GAMEPAD_BUTTON_LAST + 1);
    private static final int BUTTON_Y = bit(GamepadInputManager.ACTION_Y_BUTTON);
    private static final int BUTTON_Z = bit(GAMEPAD_BUTTON_LAST + 2);

    private static final int REWIND = bit(GamepadInputManager.REWIND_BUTTON);
    private static final double FALLBACK_PIXELS_PER_MM = 160 / 25.4;

    public record Disc(int x, int y, int radius) {
        boolean contains(double px, double py, double padding) {
            return radius > 0 && Math.hypot(px - x, py - y) <= radius + padding;
        }
    }

    /** The A disc also serves as the layout's primary control. */
    public record SceneButtons(Disc a, Disc b, Disc c, Disc x, Disc y, Disc z, Disc start) {
        private int buttonAt(double px, double py, int padding) {
            if (b.contains(px, py, padding)) return BUTTON_B;
            if (c.contains(px, py, padding)) return BUTTON_C;
            if (x.contains(px, py, padding)) return BUTTON_X;
            if (y.contains(px, py, padding)) return BUTTON_Y;
            if (z.contains(px, py, padding)) return BUTTON_Z;
            return start.contains(px, py, padding) ? START : 0;
        }
    }

    /** Circular controls in height-scaled native units, including the pillarboxes. */
    public record Layout(double scale, float width, float height, Disc pad, Disc jump, Disc pause,
                         Disc rewind, SceneButtons scene, int left, int padRight, int padTop,
                         int bottom, int padBottom, int hitPadding, TouchProfile.Look look,
                         boolean fixed, boolean movedPad, boolean custom) {
        private static final Button[] BUTTONS = Button.values();

        public boolean overlaps() {
            for (Button button : BUTTONS) {
                Disc a = button(button);
                if (a == null || a.radius == 0) continue;
                for (int i = 0; i < button.ordinal(); i++) {
                    Disc b = button(BUTTONS[i]);
                    if (b != null && b.radius > 0 && Math.hypot(a.x - b.x, a.y - b.y) < a.radius + b.radius) {
                        return true;
                    }
                }
            }
            return false;
        }

        public Disc button(Button button) {
            return switch (button) {
                case MOVEMENT -> pad;
                case JUMP -> scene == null ? jump : null;
                case PAUSE -> pause;
                case REWIND -> rewind;
                case A -> scene == null ? null : jump;
                case B -> scene == null ? null : scene.b;
                case C -> scene == null ? null : scene.c;
                case X -> scene == null ? null : scene.x;
                case Y -> scene == null ? null : scene.y;
                case Z -> scene == null ? null : scene.z;
                case START -> scene == null ? null : scene.start;
            };
        }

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
            boolean six = context.primary == SIX_BUTTONS;
            boolean letterButtons = six || context.primary == ABC;
            boolean debug = context == TouchControlContext.DEBUG_GAMEPLAY;
            boolean clearCenter = framebufferWidth * 9L >= framebufferHeight * 20L;
            // Inside the picture, keep A and the pad clear of the standard scene key hints.
            if (context == TouchControlContext.SCENE && !clearCenter) {
                int footer = (int) ((height - 224) / 2) + com.openggf.mods.ui.MenuTheme.FOOTER_Y;
                bottom = Math.min(bottom, footer);
            }
            if (right <= left || bottom <= top) return null;

            TouchProfile profile = preferences.profile();
            boolean play = context.floating() || debug;
            if (!play && !profile.positions().isEmpty()) preferences = preferences.menuLayout();
            double size = preferences.size() / 100.0;
            double center = (viewportX + viewportWidth / 2.0) / scale;
            // On narrow displays the lower-left controls share space with the lives counter.
            int leftBottom = debug || (!clearCenter && context.floating())
                    ? Math.min(bottom, (int) ((height - 224) / 2 + 196)) : bottom;
            boolean compact = context.compactPad();
            int westEdge = clearCenter ? (int) Math.floor(center - 160) : (int) (width * .36);
            int eastEdge = clearCenter ? (int) Math.ceil(center + 160) : (int) (width * .64);
            int rightBottom = bottom;
            if (compact && (!clearCenter || right - center < 184 || center - left < 184)) {
                // Leave the banner wings clear. The copyright extends almost to the
                // right edge of the 320-wide picture, below the outside of the logo.
                int halfSpan = switch (context) {
                    case LEVEL_SELECT_ABC -> 144; // The act numbers end two tiles from the right edge.
                    case TITLE_SELECT -> 130;
                    default -> 118;
                };
                westEdge = Math.max(left + 24, (int) Math.floor(center - halfSpan));
                eastEdge = Math.min(right - 24, (int) Math.ceil(center + halfSpan));
                if (context.titleControls()) {
                    rightBottom = Math.min(bottom, (int) ((height - 224) / 2 + 192));
                }
            }
            var west = new Side(left, westEdge, leftBottom, false);
            var east = new Side(eastEdge, right, rightBottom, true);
            Side movement = preferences.onRight(Control.MOVEMENT) ? east : west;
            Side action = preferences.onRight(Control.JUMP) ? east : west;
            Side secondary = preferences.onRight(Control.PAUSE) ? east : west;
            Side history = preferences.onRight(Control.REWIND) ? east : west;
            int padding = Math.max(2, (int) Math.round(2 * mm));
            if (letterButtons) padding = Math.min(padding, (bottom - top) / 48);
            if (compact || debug) padding = Math.min(padding, 3);
            int gap = 2 * padding + 2;
            int heightLimit = (bottom - top) / 4;

            // Pause stays at the outside edge even as rewind becomes available.
            boolean showPause = context.secondary != NONE;
            boolean showRewind = rewindAllowed && context.rewind;
            boolean paired = showPause && showRewind && secondary == history;
            // If Back, A and the pad share a side, leave room for Start beside Back.
            boolean pairSelect = context == TouchControlContext.DEBUG_SELECT
                    && movement == secondary && action == secondary;
            int smallLimit = paired || pairSelect ? (secondary.width() - gap) / 4 : secondary.width() / 2;
            if (letterButtons) smallLimit = Math.min(smallLimit, 16);
            double iconRadius = debug ? Math.clamp(4.5 * mm * size, 6, 16) : 4.5 * mm * size;
            int smallRadius = radius(iconRadius, smallLimit, heightLimit / 2);
            // The three- and six-button pads put Start opposite Pause. Debug placement
            // finds a free spot after laying out the other controls below the score.
            boolean cornerStart = letterButtons && !debug;
            Side startSide = secondary == west ? east : west;
            boolean pairStart = cornerStart && showRewind && history == startSide;
            int startLimit = pairStart ? (startSide.width() - gap) / 4 : startSide.width() / 2;
            int startRadius = cornerStart ? radius(5.5 * mm * size, startLimit, Math.min(18, heightLimit / 2)) : 0;
            // The custom minimum can exceed the automatic gutter limit. Space the pair
            // at its final size so editing an unrelated button cannot overlap Start and Rewind.
            boolean customPair = play && six && pairStart && !profile.equals(TouchProfile.AUTO);
            if (customPair) {
                startRadius = Math.max(startRadius, TouchLayout.Screen.minimumRadius(mm));
            }
            int rewindRadius = paired ? smallRadius : pairStart ? startRadius
                    : radius(iconRadius, history.width() / 2, heightLimit / 2);
            // Keep the left column below the score and above the lives counter.
            int westTop = debug ? Math.max(top, (int) ((height - 224) / 2 + 56)) : top;
            int pauseTop = secondary == west ? westTop : top;
            int rewindTop = history == west ? westTop : top;
            Disc pause = new Disc(secondary.x(smallRadius, 0), pauseTop + smallRadius, showPause ? smallRadius : 0);
            int offset = paired || pairStart ? 2 * rewindRadius + gap : 0;
            int rewindX = customPair ? history.x(rewindRadius, 0) + (history.rightHand ? -offset : offset)
                    : history.x(rewindRadius, offset);
            Disc rewind = new Disc(rewindX, rewindTop + rewindRadius, showRewind ? rewindRadius : 0);

            int padTop = top;
            if (showPause && secondary == movement) padTop = pause.y() + pause.radius() + 2;
            if (showRewind && history == movement) padTop = rewind.y() + rewind.radius() + 2;
            if (debug) {
                padTop = Math.max(westTop, pause.y() + pause.radius() + gap);
                if (showRewind) padTop = Math.max(padTop, rewind.y() + rewind.radius() + gap);
            }
            int lift = compact ? 0 : Math.max(margin, (int) Math.round(3 * mm));
            int padHeightLimit = Math.max(0, movement.bottom - padTop - (debug ? lift : 0)) / 2;
            int padRadius = context.pad
                    ? radius(13.5 * mm * size, movement.width() / 2, Math.min(heightLimit, padHeightLimit)) : 0;
            int jumpRadius = context.primary != NONE ? radius(9.5 * mm * size, action.width() / 2, heightLimit) : 0;
            if (compact) {
                // Scale the resting sizes too, even when phone density would cap all three settings.
                padRadius = Math.clamp((int) Math.round(movement.width() * .4 * size), Math.min(10, padRadius), padRadius);
                jumpRadius = Math.min(jumpRadius, (int) Math.round(action.width() * .3 * size));
            }
            int jumpBottom = action.bottom - lift;
            SceneButtons buttons = null;
            Disc jump;
            if (letterButtons) {
                Disc start = new Disc(startSide.x(startRadius, 0), top + startRadius, startRadius);
                if (!debug) padTop = top + 2 * Math.max(smallRadius, startRadius) + gap;
                if (movement == action) {
                    // Reserve an independent steering area below the actions.
                    padRadius = Math.min(padRadius, Math.max(0, (jumpBottom - padTop - 3 * gap) / (six ? 6 : 5)));
                    jumpBottom -= 2 * padRadius + gap;
                }
                if (six) {
                    buttons = sixButtons(action, padTop, jumpBottom, gap, 6.5 * mm * size, start);
                } else {
                    buttons = threeButtons(action, padTop, jumpBottom, gap, mm, size, compact, margin, start);
                }
                jump = buttons.a();
                if (movement == action) padTop = jumpBottom + gap;
                padRadius = Math.min(padRadius, Math.max(0, movement.bottom - padTop) / 2);
            } else {
                if (movement == action && padRadius > 0 && jumpRadius > 0) {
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
                jump = new Disc(action.x(jumpRadius, compact ? 0 : margin), jumpBottom - jumpRadius, jumpRadius);
            }
            Disc pad = new Disc(movement.x(padRadius, compact ? 0 : margin),
                    Math.max(padTop + padRadius, movement.bottom - lift - padRadius), padRadius);
            if (debug) {
                // Debug placement keeps Start away from the score and lives counter.
                Disc start = startDisc(new Side((int) center, right, bottom, true), top, smallRadius, gap,
                        List.of(pause, rewind, jump, pad, buttons.b(), buttons.c()));
                buttons = new SceneButtons(jump, buttons.b(), buttons.c(), buttons.x(), buttons.y(), buttons.z(), start);
            } else if (context == TouchControlContext.DEBUG_SELECT) {
                Disc absent = new Disc(0, 0, 0);
                Disc start = startDisc(secondary, top, smallRadius, gap, List.of(pause, rewind, jump, pad));
                buttons = new SceneButtons(jump, absent, absent, absent, absent, absent, start);
            }
            Layout base = new Layout(scale, width, height, pad, jump, pause, rewind, buttons,
                    movement.left, movement.right, padTop, bottom, movement.bottom, padding,
                    profile.look(), false, false, false);
            if (!play || profile.equals(TouchProfile.AUTO)) return base;
            return new TouchLayout.Screen(framebufferWidth, framebufferHeight, viewportX, viewportWidth,
                    viewportHeight, safe, pixelsPerMm).apply(base, profile, context, showRewind);
        }

        private static SceneButtons threeButtons(Side side, int top, int bottom, int gap, double mm,
                                                 double size, boolean compact, int margin, Disc start) {
            // Title, sound test and debug placement use only ABC. Leave the extra contacts inactive.
            int r = radius(6.5 * mm * size, side.width() / 2, (bottom - top - 2 * gap) / 6);
            if (compact) r = Math.min(r, Math.max(7, (int) Math.round(side.width() * .26 * size)));
            int x = side.x(r, compact ? 0 : margin);
            int y = bottom - r;
            int step = 2 * r + gap;
            Disc absent = new Disc(0, 0, 0);
            return new SceneButtons(new Disc(x, y, r), new Disc(x, y - step, r), new Disc(x, y - 2 * step, r),
                    absent, absent, absent, start);
        }

        private static SceneButtons sixButtons(Side side, int top, int bottom, int gap, double desired, Disc start) {
            // Prefer XYZ over ABC. In a narrow margin, turn the rows into two columns
            // with the A/B/C column on the outside, nearest the thumb.
            int height = bottom - top;
            int rowRadius = radius(desired, (side.width() - 2 * gap) / 6, (height - gap) / 4);
            int columnRadius = radius(desired, (side.width() - gap) / 4, (height - 2 * gap) / 6);
            int r = Math.max(rowRadius, columnRadius);
            int step = 2 * r + gap;
            int y = bottom - r;
            if (rowRadius >= columnRadius) {
                int x = side.x(r, side.rightHand ? 2 * step : 0);
                return new SceneButtons(new Disc(x, y, r), new Disc(x + step, y, r), new Disc(x + 2 * step, y, r),
                        new Disc(x, y - step, r), new Disc(x + step, y - step, r),
                        new Disc(x + 2 * step, y - step, r), start);
            }
            int x = side.x(r, 0);
            int inner = side.x(r, step);
            return new SceneButtons(new Disc(x, y, r), new Disc(x, y - step, r), new Disc(x, y - 2 * step, r),
                    new Disc(inner, y, r), new Disc(inner, y - step, r), new Disc(inner, y - 2 * step, r), start);
        }

        /** Beside pause and rewind, else under them: the first spot clear of every other control. */
        private static Disc startDisc(Side side, int top, int radius, int gap, List<Disc> others) {
            int step = 2 * radius + gap;
            for (int row = 0; row < 3; row++) {
                for (int column = 0; column < 3; column++) {
                    Disc candidate = new Disc(side.x(radius, column * step), top + radius + row * step, radius);
                    if (candidate.y() + radius <= side.bottom && others.stream().noneMatch(other -> other.radius() > 0
                            && Math.hypot(candidate.x() - other.x(), candidate.y() - other.y())
                                    < candidate.radius() + other.radius() + gap)) {
                        return candidate;
                    }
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

        private static int radius(double desired, int widthLimit, int heightLimit) {
            return Math.max(0, Math.min((int) Math.round(desired), Math.min(widthLimit, heightLimit)));
        }

        public boolean inPadZone(double x, double y) {
            if (jump.contains(x, y, hitPadding) || rewind.contains(x, y, hitPadding) || secondaryAt(x, y)
                    || scene != null && scene.buttonAt(x, y, hitPadding) != 0) return false;
            if (movedPad) return pad.contains(x, y, hitPadding + pad.radius() * .25);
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

        public boolean floating(boolean automatic) {
            return custom ? !fixed : automatic;
        }

        public boolean contains(double x, double y, boolean floating) {
            return (floating(floating) ? inPadZone(x, y) : pad.contains(x, y, hitPadding))
                    || jump.contains(x, y, hitPadding) || pause.contains(x, y, hitPadding)
                    || rewind.contains(x, y, hitPadding) || scene != null && scene.buttonAt(x, y, hitPadding) != 0;
        }
    }

    private static final class Contact {
        int buttons;
        boolean carriedA;
    }

    private static final long IDLE_NANOS = 3_000_000_000L;
    private static final long FADE_NANOS = 400_000_000L;

    private final GamepadStateSource physical;
    private final LongSupplier clock;
    private long lastTouch;
    private TouchControlContext context = TouchControlContext.GAMEPLAY;
    private TouchStageControls.Directions directions = TouchStageControls.Directions.ALL;

    public void mapControls(TouchStageControls.Directions directions) {
        this.directions = directions;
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
        context(next, false);
    }

    /** A mode change can reuse the same layout, e.g. the title fade and title card. */
    public void context(TouchControlContext next, boolean modeChanged) {
        boolean changed = modeChanged || context != next;
        if (changed && next.carriesAFrom(context)) {
            // Keep only live A fingers. Never replay a tap, Start or a direction in the new menu.
            contacts.values().removeIf(contact -> contact.buttons != JUMP);
            for (Contact contact : contacts.values()) contact.carriedA = true;
            held = contacts.isEmpty() ? 0 : JUMP;
            latched = 0;
            secondaryPressed = false;
        } else if (changed) {
            cancel();
        }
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

    public boolean ownsContact(int pointer) { return contacts.containsKey(pointer); }

    public boolean visible() {
        // The card only acknowledges an existing hold. Level load has already sampled A.
        return !physicalActive && (context != TouchControlContext.DEBUG_ENTRY || (held & JUMP) != 0);
    }

    public void noteTouch() {
        physicalActive = false;
        lastTouch = clock.getAsLong();
    }

    public void tapStart() { latched |= START; }

    public void secondaryPressed(boolean pressed) { secondaryPressed = pressed; }

    public boolean touch(int pointer, HostWindow.TouchAction action, Layout layout, double x, double y,
                      boolean floating) {
        if (!enabled) return false;
        floating = layout.floating(floating);
        noteTouch();
        switch (action) {
            case DOWN -> {
                // A drag belongs to the steering finger until release, even over
                // another control. A second finger can still jump independently.
                if (floating && padPointer == null && layout.inPadZone(x, y)) {
                    padPointer = pointer;
                    anchorX = x;
                    anchorY = y;
                } else if (!floating && (layout.fixed() || context == TouchControlContext.DEBUG_GAMEPLAY)
                        && padPointer == null
                        && layout.pad().contains(x, y, layout.hitPadding())) {
                    // A fixed pad uses its centre for both the initial tap and subsequent drags.
                    padPointer = pointer;
                    anchorX = layout.pad().x();
                    anchorY = layout.pad().y();
                }
                Contact contact = new Contact();
                contacts.put(pointer, contact);
                contact.buttons = buttons(pointer, layout, x, y, floating);
            }
            case MOVE -> {
                Contact contact = contacts.get(pointer);
                // A carried finger can be over a different button after a layout change.
                if (contact == null || contact.carriedA) return false;
                if (context.levelSelectControls() && contact.buttons == JUMP) return false;
                if (context == TouchControlContext.DEBUG_GAMEPLAY
                        && !java.util.Objects.equals(padPointer, pointer)) return false;
                contact.buttons = buttons(pointer, layout, x, y, floating);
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
        return (pressed & (JUMP | START | BUTTON_B | BUTTON_C | BUTTON_X | BUTTON_Y | BUTTON_Z)) != 0;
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
            return context.primary == OK ? START : JUMP;
        }
        if (layout.scene() != null) {
            int button = layout.scene().buttonAt(x, y, layout.hitPadding());
            if (button != 0) return button;
        }
        if (layout.rewind().contains(x, y, layout.hitPadding())) return REWIND;
        return context.pad && !floating && padPointer == null && layout.pad().contains(x, y, layout.hitPadding())
                ? direction(x - layout.pad().x(), y - layout.pad().y(), layout.pad().radius()) : 0;
    }

    private int direction(double dx, double dy, int radius) {
        // Title sequences compare one fresh direction at a time. Leave a neutral
        // wedge between the arrows so rolling a thumb never sends a diagonal.
        if (context.compactPad()) {
            if (Math.hypot(dx, dy) <= radius * .25) return 0;
            if (Math.abs(dx) > Math.abs(dy) * 1.25) return dx < 0 ? LEFT : RIGHT;
            if (Math.abs(dy) > Math.abs(dx) * 1.25) return dy < 0 ? UP : DOWN;
            return 0;
        }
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
        return pollDevices(true, false);
    }

    /**
     * Touch and hardware normally take turns as player one. With {@code touchKeepsPlayerOne}
     * the touch pad stays on screen as the first device and hardware pads follow it.
     */
    List<DeviceState> pollDevices(boolean hardwareEnabled, boolean touchKeepsPlayerOne) {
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
                if (!touchKeepsPlayerOne && (bits & ~previous) != 0) {
                    physicalActive = true;
                    cancel();
                }
                connectedScratch.put(device.joystickId(), bits);
            }
            if (touchKeepsPlayerOne || connectedScratch.isEmpty()) physicalActive = false;
            physicalState.clear();
            physicalState.putAll(connectedScratch);
        }
        if (!enabled || physicalActive) return devices;
        List<DeviceState> touch = touchDevice();
        if (!touchKeepsPlayerOne || devices.isEmpty()) return touch;
        List<DeviceState> both = new ArrayList<>(devices.size() + 1);
        both.addAll(touch);
        both.addAll(devices);
        return both;
    }

    private List<DeviceState> touchDevice() {
        int sample = (held & DIRECTIONS) == 0 ? held | latched : held | (latched & ~DIRECTIONS);
        if (sample == lastTouchSample && cachedTouchDeviceList != null) {
            return cachedTouchDeviceList;
        }
        boolean[] buttons = new boolean[GAMEPAD_BUTTON_LAST + 1];
        for (int i = 0; i < buttons.length; i++) buttons[i] = (sample & bit(i)) != 0;
        lastTouchSample = sample;
        cachedTouchDeviceList = List.of(new DeviceState(DEVICE_ID, "Touch controls", true, buttons,
                0, 0, 0, 0, (sample & BUTTON_X) != 0 ? 1 : -1, (sample & BUTTON_Z) != 0 ? 1 : -1));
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
                             boolean b, boolean c, boolean x, boolean y, boolean z, boolean start) {
        public boolean steering() { return up || down || left || right; }
    }

    public Appearance appearance(Layout layout) {
        return appearance(layout, true);
    }

    /** In the editor a drag moves the control itself. Show steering hints only during Try and play. */
    public Appearance appearance(Layout layout, boolean steeringHint) {
        Disc pad = layout.pad();
        Disc thumb = null;
        if (padPointer != null && layout.floating(context.floating())) {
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
        return new Appearance(pad, thumb, steeringHint && layout.floating(context.floating()) && !hasSteered,
                (held & UP) != 0, (held & DOWN) != 0, (held & LEFT) != 0, (held & RIGHT) != 0,
                (active & primary) != 0, (held & REWIND) != 0, secondaryPressed,
                (active & BUTTON_B) != 0, (active & BUTTON_C) != 0, (active & BUTTON_X) != 0,
                (active & BUTTON_Y) != 0, (active & BUTTON_Z) != 0, (active & START) != 0);
    }
}
