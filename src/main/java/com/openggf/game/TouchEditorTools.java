package com.openggf.game;

import com.openggf.control.TouchControlContext;
import com.openggf.control.TouchControls.Disc;
import com.openggf.control.TouchControls.Layout;
import com.openggf.control.TouchLayout.Screen;
import com.openggf.game.TouchSettingsPanel.Action;
import com.openggf.graphics.PixelFont;
import com.openggf.i18n.UiMessages;
import com.openggf.platform.TouchPreferences;
import com.openggf.platform.TouchProfile.Button;
import com.openggf.platform.TouchProfile.Preset;

import java.util.ArrayList;
import java.util.EnumMap;

import static com.openggf.game.MenuChrome.*;
import static com.openggf.game.TouchSettingsPanel.Action.*;

/** Shared measured targets for taps, directional focus and drawing. */
final class TouchEditorTools {
    enum Visibility { AUTO, OPEN }

    private static final Button[] CONTROLS = Button.values();
    private static final int HEIGHT = 68;
    private static final int FULL_WIDTH = 304;
    private static final int PITCH = 32;
    private static final int EXIT_WIDTH = 72;
    private record Key(Action action, int x, int y, int width, int row) {
        int center() { return x + width / 2; }
    }

    private final ArrayList<Key> keys = new ArrayList<>();
    private final EnumMap<Action, Layout> pictures = new EnumMap<>(Action.class);
    private Layout standard;
    private int left, top, width;
    private boolean trying, hidden;
    private Action preset;

    boolean hidden() { return hidden; }

    void arrange(Screen screen, Layout layout, TouchPreferences draft, Action tab, boolean trying,
                 Visibility visibility, TouchControlContext mode) {
        this.trying = trying;
        keys.clear();
        // Keep the toolbar clear of gesture strips even when the player uses them for the pad.
        int west = Math.max(screen.left(), (int) Math.ceil(screen.safe().left() / screen.scale()) + 2);
        int east = Math.min(screen.right(), (int) Math.floor((screen.width() - screen.safe().right()) / screen.scale()) - 2);
        int north = Math.max(screen.top(), (int) Math.ceil(screen.safe().top() / screen.scale()));
        int south = Math.min(screen.bottom(), (int) Math.floor((screen.height() - screen.safe().bottom()) / screen.scale()) - 2);
        width = Math.min(330, east - west);
        left = (west + east - width) / 2;
        top = north;
        hidden = !trying && !findSpace(layout, west, east, north, south) && visibility == Visibility.AUTO;
        if (trying || hidden) {
            exitKey(layout, west, east, north, south);
            return;
        }

        row(0, MOVE, STYLE, PRESETS, BUTTONS, TRY, UNDO, CANCEL, DONE);
        preset = null;
        if (tab == MOVE) {
            standard = screen.fit(mode, true, TouchPreferences.DEFAULT);
            if (width >= FULL_WIDTH) row(1, NEXT, LEFT, UP, DOWN, RIGHT, SMALLER, null, BIGGER, RESET, RESET_ALL);
            else row(1, NEXT, LEFT, UP, DOWN, RIGHT, SMALLER, BIGGER, RESET, RESET_ALL);
        } else if (tab == STYLE) {
            row(1, PAD, LOOK, OPACITY, VIBRATION);
        } else if (tab == BUTTONS) {
            row(1, SINGLE, SIX, DEBUG);
        } else {
            row(1, ORIGINAL, MIRROR, MOBILE, LARGE);
            for (var option : Preset.values()) {
                Action key = Action.valueOf(option.name());
                var preferences = draft.preset(option);
                pictures.put(key, screen.fit(TouchControlContext.GAMEPLAY, true, preferences));
                if (preferences.equals(draft)) preset = key;
            }
        }
    }

    // Try the top first. A centre Start or a moved control may leave more room below it.
    private boolean findSpace(Layout layout, int west, int east, int north, int south) {
        for (int y = north; y + HEIGHT + 16 <= south; y += 2) {
            int low = west, high = east;
            for (Button button : CONTROLS) {
                var d = layout.button(button);
                if (d == null || d.radius() == 0) continue;
                int dy = d.y() - Math.clamp(d.y(), y, y + HEIGHT);
                int radius = d.radius() + layout.hitPadding() + 2;
                if (Math.abs(dy) >= radius) continue;
                int reach = (int) Math.ceil(Math.sqrt(radius * radius - dy * dy));
                if (d.x() < (west + east) / 2) low = Math.max(low, d.x() + reach);
                else high = Math.min(high, d.x() - reach);
            }
            if (high - low < 274) continue;
            width = Math.min(width, high - low);
            left = Math.clamp((west + east - width) / 2, low, high - width);
            top = y;
            return true;
        }
        return false;
    }

    private void exitKey(Layout layout, int west, int east, int north, int south) {
        Action action = trying ? TRY : TOOLS;
        for (int y = north; y + PITCH <= south; y += PITCH) {
            for (int x = west; x + EXIT_WIDTH <= east; x += 12) {
                if (!clear(layout, x, y)) continue;
                keys.add(new Key(action, x, y, EXIT_WIDTH, 0));
                return;
            }
        }
        keys.add(new Key(action, left, top, EXIT_WIDTH, 0));
    }

    private boolean clear(Layout layout, int x, int y) {
        for (Button b : CONTROLS) {
            var d = layout.button(b);
            if (d != null && d.radius() > 0 && Math.hypot(d.x() - Math.clamp(d.x(), x, x + EXIT_WIDTH),
                    d.y() - Math.clamp(d.y(), y, y + PITCH)) <= d.radius() + layout.hitPadding()) return false;
        }
        return true;
    }

    private void row(int row, Action... actions) {
        for (int i = 0; i < actions.length; i++) {
            int x = left + 2 + i * (width - 4) / actions.length;
            int end = left + 2 + (i + 1) * (width - 4) / actions.length;
            keys.add(new Key(actions[i], x, top + 2 + row * PITCH, end - x, row));
        }
    }

    boolean inside(double x, double y) {
        return x >= left && x < left + width && y >= top && y < top + HEIGHT;
    }

    Action hit(double x, double y) {
        for (Key key : keys) {
            if (x >= key.x && x < key.x + key.width && y >= key.y && y < key.y + PITCH) return key.action;
        }
        return null;
    }

    Action navigate(Action focus, int dx, int dy) {
        for (Key origin : keys) {
            if (origin.action != focus) continue;
            int best = Integer.MAX_VALUE;
            for (Key key : keys) {
                if (key.row != origin.row + dy || key.action == null) continue;
                int diff = key.center() - origin.center();
                if (dx != 0 && diff * dx <= 0) continue;
                if (Math.abs(diff) < best) {
                    best = Math.abs(diff);
                    focus = key.action;
                }
            }
            break;
        }
        return focus;
    }

    void draw(PixelFont font, Disc target, TouchPreferences draft, TouchControlContext mode, Button selected,
              Action tab, Action focus, Action pressed, boolean dragging, boolean canUndo, boolean overlap, boolean error) {
        font.beginMegaBatch();
        try {
            if (!trying) {
                disc(font, target.x(), target.y(), target.radius(), GOLD, 1, GOLD, .12f);
                disc(font, target.x(), target.y(), target.radius() + 2, GOLD, 1, INK, 0);
            }
            if (!dragging && !hidden && !trying) {
                fill(font, left, top + 2, width, HEIGHT, INK, .6f);
                fill(font, left, top, width, HEIGHT, NAVY);
                outline(font, left, top, width, HEIGHT, EDGE, 1, 1);
            }
            String size = null;
            if (!dragging && !hidden && !trying && tab == MOVE) {
                int radius = standard.button(selected).radius();
                size = percent(Math.round(100f * target.radius() / Math.max(1, radius)));
            }
            if (!dragging) {
                for (Key key : keys) {
                    Action action = key.action;
                    if (action == null) {
                        compact(font, size, key.center() - compactWidth(size) / 2,
                                key.y + (PITCH - compactLineHeight()) / 2 + compactMetrics().above(), CYAN);
                        continue;
                    }
                    boolean active = action == tab || action == preset
                            || action == SINGLE && mode == TouchControlContext.GAMEPLAY
                            || action == SIX && mode == TouchControlContext.SIX_BUTTON_GAMEPLAY
                            || action == DEBUG && mode == TouchControlContext.DEBUG_GAMEPLAY;
                    boolean disabled = action == UNDO && !canUndo;
                    drawKey(font, key, draft, active, disabled, focus == action, pressed == action);
                }
            }
            Action current = pressed != null ? pressed : focus;
            String caption = current != null && !dragging && (pressed != null || !trying && !hidden)
                    ? label(current, draft) : null;
            if (overlap) {
                String warning = UiMessages.text("settings.touch.editor.overlap");
                caption = caption == null ? warning : warning + "  •  " + caption;
            }
            if (error) caption = UiMessages.text("settings.touch.save_error");
            if (caption == null && width < FULL_WIDTH) caption = size;
            if (caption != null) {
                String value = fitCompact(caption, width - 8);
                tag(font, left + (width - tagWidth(value)) / 2, top + HEIGHT + 3, value, error || overlap ? AMBER : WHITE);
            }
        } finally {
            font.endMegaBatch();
        }
    }

    private void drawKey(PixelFont font, Key key, TouchPreferences draft, boolean active, boolean disabled,
                         boolean focused, boolean pressed) {
        Action action = key.action;
        int x = key.x + 1, y = key.y + 1, w = key.width - 2, h = PITCH - 2;
        float[] ink = disabled ? DIM : active || action == DONE || pressed ? GOLD_INK : WHITE;
        if (disabled) {
            fill(font, x, y, w, h, INK);
            icon(font, Icon.LOCK, x + w - 9, y + h - 9, DIM);
        } else if (pressed || action == DONE || active) fill(font, x, y, w, h, active && !pressed ? CYAN : GOLD);
        else panel(font, x, y, w, h);
        if (active) fill(font, x + 3, y + h - 2, w - 6, 2, ink);
        if (focused || pressed) outline(font, x + 1, y + 1, w - 2, h - 2,
                ink == GOLD_INK ? INK : GOLD, 1, pressed ? 2 : 1);
        TouchEditorIcons.draw(font, action, key.center(), y + h / 2 + (pressed ? 2 : 0), ink,
                draft, pictures.get(action), trying);
    }

    private static String percent(int value) {
        return UiMessages.text("settings.touch.percent", java.util.Map.of("value", Integer.toString(value)));
    }

    private String label(Action action, TouchPreferences draft) {
        return switch (action) {
            case TOOLS -> UiMessages.text("settings.touch.editor.show");
            case TRY -> UiMessages.text(trying ? "settings.touch.editor.edit" : "settings.touch.editor.try");
            case MOVE -> UiMessages.text("settings.touch.editor.move");
            case STYLE -> UiMessages.text("settings.touch.editor.style");
            case PRESETS -> UiMessages.text("settings.touch.editor.presets");
            case BUTTONS -> UiMessages.text("settings.touch.editor.buttons");
            case SINGLE -> UiMessages.text("settings.touch.editor.jump");
            case SIX -> UiMessages.text("settings.touch.editor.six");
            case DEBUG -> UiMessages.text("settings.touch.editor.debug");
            case NEXT -> UiMessages.text("settings.touch.editor.next");
            case SMALLER -> UiMessages.text("settings.touch.editor.smaller");
            case BIGGER -> UiMessages.text("settings.touch.editor.bigger");
            case LEFT -> UiMessages.text("settings.touch.editor.left");
            case UP -> UiMessages.text("settings.touch.editor.up");
            case DOWN -> UiMessages.text("settings.touch.editor.down");
            case RIGHT -> UiMessages.text("settings.touch.editor.right");
            case RESET -> UiMessages.text("settings.touch.editor.reset");
            case RESET_ALL -> UiMessages.text("settings.touch.editor.reset_all");
            case PAD -> UiMessages.text(draft.profile().fixed()
                    ? "settings.touch.editor.fixed" : "settings.touch.editor.stick");
            case LOOK -> switch (draft.profile().look()) {
                case CLASSIC -> UiMessages.text("settings.touch.editor.classic");
                case OUTLINE -> UiMessages.text("settings.touch.editor.outline");
                case CONTRAST -> UiMessages.text("settings.touch.editor.contrast");
            };
            case OPACITY -> UiMessages.text("settings.touch.editor.opacity", java.util.Map.of("value", percent(draft.opacity())));
            case VIBRATION -> UiMessages.text(draft.vibration()
                    ? "settings.touch.editor.vibrate" : "settings.touch.editor.silent");
            case ORIGINAL -> UiMessages.text("settings.touch.editor.original");
            case MIRROR -> UiMessages.text("settings.touch.editor.mirror");
            case MOBILE -> UiMessages.text("settings.touch.editor.mobile");
            case LARGE -> UiMessages.text("settings.touch.editor.large");
            case CANCEL -> UiMessages.text("settings.touch.cancel");
            case UNDO -> UiMessages.text("settings.touch.editor.undo");
            case DONE -> UiMessages.text("settings.touch.editor.done");
        };
    }
}
