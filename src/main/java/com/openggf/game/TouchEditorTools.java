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

import java.util.ArrayList;

import static com.openggf.game.MenuChrome.*;
import static com.openggf.game.TouchSettingsPanel.Action.*;

/** Shared measured targets for taps, directional focus and drawing. */
final class TouchEditorTools {
    enum Visibility { AUTO, OPEN, CLOSED }

    private static final Button[] CONTROLS = Button.values();
    private static final int MIN_WIDTH = 184;

    private record Key(Action action, int x, int y, int width, int height, int row) {
        int center() { return x + width / 2; }
    }

    private final ArrayList<Key> keys = new ArrayList<>();
    private Screen screen;
    private Layout layout;
    private int left, top, width, pitch;
    private int sizeCenter;
    private Layout standard;
    private boolean trying, hidden, buttons;

    boolean hidden() { return hidden; }

    void arrange(Screen screen, Layout layout, Action tab, boolean trying, Visibility visibility,
                 TouchControlContext mode) {
        this.screen = screen;
        this.layout = layout;
        this.trying = trying;
        buttons = tab == BUTTONS;
        width = Math.min(218, screen.right() - screen.left());
        left = (screen.right() + screen.left() - width) / 2;
        pitch = Math.min(30, (screen.bottom() - screen.top() - 24) / 5);
        top = screen.top() + Math.max(0, (screen.bottom() - screen.top() - height()) / 4);
        keys.clear();
        // An explicit Tools tap can always open the tray, even over a crowded custom layout.
        hidden = !trying && (visibility == Visibility.CLOSED || !findSpace() && visibility == Visibility.AUTO);
        if (trying || hidden) {
            // Keep an exit even with all controls moved into the middle of the screen.
            for (int y = screen.top(); y + pitch <= screen.bottom(); y += pitch) {
                for (int x = screen.left(); x + 72 <= screen.right(); x += 24) {
                    if (!clear(x, y)) continue;
                    keys.add(new Key(trying ? TRY : HIDE, x, y, 72, pitch, 0));
                    return;
                }
            }
            keys.add(new Key(trying ? TRY : HIDE, left, screen.top(), 72, pitch, 0));
            return;
        }
        row(0, null, null, HIDE, TRY);
        row(1, MOVE, STYLE, PRESETS, BUTTONS);
        if (tab == MOVE) {
            standard = screen.fit(mode, true, TouchPreferences.DEFAULT);
            int x = left + 4, y = top + 4 + 2 * pitch;
            int step = (width - 6) / 7;
            keys.add(new Key(NEXT, x, y, step * 4 - 2, pitch - 2, 2));
            keys.add(new Key(SMALLER, x + step * 4, y, step - 2, pitch - 2, 2));
            int plus = left + width - 4 - step;
            sizeCenter = (x + step * 5 + plus) / 2;
            keys.add(new Key(BIGGER, plus, y, step, pitch - 2, 2));
            y += pitch;
            for (Action direction : new Action[]{LEFT, UP, DOWN, RIGHT}) {
                keys.add(new Key(direction, x, y, step - 2, pitch - 2, 3));
                x += step;
            }
            int split = x + step + step / 4;
            keys.add(new Key(RESET, x, y, split - x - 2, pitch - 2, 3));
            keys.add(new Key(RESET_ALL, split, y, left + width - split - 4, pitch - 2, 3));
        } else if (tab == STYLE) {
            row(2, PAD, LOOK);
            row(3, OPACITY, VIBRATION);
        } else if (tab == BUTTONS) {
            row(3, SINGLE, SIX, DEBUG);
        } else {
            row(2, ORIGINAL, MIRROR);
            row(3, MOBILE, LARGE);
        }
        row(4, UNDO, CANCEL, DONE);
    }

    // A scene can have six face buttons as well as Start. Fit between all visible
    // targets, including their tap margins, and move below the top row if needed.
    private boolean findSpace() {
        int fullPitch = pitch;
        for (; pitch >= 24; pitch -= 2) {
            for (int y = screen.top(); y + height() <= screen.bottom(); y += 3) {
                int west = screen.left(), east = screen.right();
                for (Button button : CONTROLS) {
                    var d = layout.button(button);
                    if (d == null || d.radius() == 0) continue;
                    int reach = d.radius() + layout.hitPadding() + 3;
                    if (d.y() + reach <= y || d.y() - reach >= y + height()) continue;
                    if (d.x() < left + width / 2) west = Math.max(west, d.x() + reach);
                    else east = Math.min(east, d.x() - reach);
                }
                if (east - west < MIN_WIDTH) continue;
                width = Math.min(width, east - west);
                left = Math.clamp((screen.left() + screen.right() - width) / 2, west, east - width);
                top = y;
                return true;
            }
        }
        pitch = fullPitch;
        return false;
    }

    private boolean clear(int x, int y) {
        for (Button b : CONTROLS) {
            var d = layout.button(b);
            if (d != null && d.radius() > 0 && Math.hypot(d.x() - Math.clamp(d.x(), x, x + 72),
                    d.y() - Math.clamp(d.y(), y, y + pitch)) <= d.radius() + layout.hitPadding()) return false;
        }
        return true;
    }

    private int height() { return pitch * 5 + 24; }

    private void row(int row, Action... actions) {
        for (int i = 0; i < actions.length; i++) {
            int x = left + 4 + i * (width - 6) / actions.length;
            int end = left + 4 + (i + 1) * (width - 6) / actions.length;
            keys.add(new Key(actions[i], x, top + 4 + row * pitch + (row == 4 ? 3 : 0),
                    end - x - 2, pitch - 2, buttons && row > 2 ? row - 1 : row));
        }
    }

    boolean inside(double x, double y) {
        return x >= left && x < left + width && y >= top && y < top + height();
    }

    Action hit(double x, double y) {
        for (Key key : keys) {
            if (x >= key.x && x < key.x + key.width && y >= key.y && y < key.y + key.height) return key.action;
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
              Action tab, Action focus, boolean dragging, boolean canUndo, boolean overlap, boolean error) {
        font.beginMegaBatch();
        try {
            if (!trying) {
                disc(font, target.x(), target.y(), target.radius(), GOLD, 1, GOLD, .12f);
            }
            if (dragging || hidden) {
                if (overlap) tag(font, left, screen.bottom() - 15, text("overlap"), AMBER);
                if (dragging) return;
            }
            if (!hidden && !trying) {
                fill(font, left + 2, top + 3, width, height(), INK, .65f);
                fill(font, left, top, width, height(), NAVY);
                outline(font, left, top, width, height(), EDGE, 1, 1);
                fill(font, left + 1, top + 1, width - 2, pitch + 4, HEAD);
                String title = UiMessages.text("settings.touch.title");
                if (labelWidth(title) <= width / 2 - 8) {
                    MenuChrome.label(font, title, left + width / 4 - labelWidth(title) / 2,
                            top + 3 + (pitch - labelLineHeight()) / 2, WHITE);
                } else centered(font, title, left + width / 4, top + 3 + pitch / 2, WHITE);
                if (tab == MOVE) {
                    int y = top + 3 + pitch * 2 + pitch / 2;
                    int radius = standard.button(selected).radius();
                    centered(font, percent(Math.round(100f * target.radius() / Math.max(1, radius))), sizeCenter, y, CYAN);
                } else if (tab == BUTTONS) {
                    centered(font, fitCompact(text("shown"), width - 8), left + width / 2, top + 3 + pitch * 2 + pitch / 2, WHITE);
                }
                String hint = error ? UiMessages.text("settings.touch.save_error") : overlap ? text("overlap")
                        : text(tab == MOVE ? "drag" : tab == STYLE ? "cycle" : tab == BUTTONS ? "preview" : "choose");
                centered(font, fitCompact(hint, width - 8), left + width / 2, top + height() - 9,
                        error || overlap ? AMBER : TEXT);
            }
            for (Key key : keys) {
                Action action = key.action;
                if (action == null) continue;
                boolean active = action == tab || action == DONE || action == TRY && trying
                        || action == SINGLE && mode == TouchControlContext.GAMEPLAY
                        || action == SIX && mode == TouchControlContext.SIX_BUTTON_GAMEPLAY
                        || action == DEBUG && mode == TouchControlContext.DEBUG_GAMEPLAY;
                boolean focused = action == focus;
                int y = key.y + key.height / 2;
                if (active) fill(font, key.x, key.y, key.width, key.height, action == tab ? CYAN : GOLD);
                else if (focused) focus(font, key.x, key.y, key.width, key.height, 0);
                else panel(font, key.x, key.y, key.width, key.height);
                if (active && focused) outline(font, key.x + 1, key.y + 1, key.width - 2, key.height - 2, INK, 1, 1);
                var colour = active ? GOLD_INK : action == UNDO && !canUndo ? DIM : WHITE;
                Icon icon = switch (action) {
                    case LEFT -> Icon.LEFT;
                    case RIGHT -> Icon.RIGHT;
                    case UP -> Icon.UP;
                    case DOWN -> Icon.DOWN;
                    default -> null;
                };
                if (icon != null) icon(font, icon, key.center() - 3, y - 3, colour);
                else if (action == NEXT) {
                    centered(font, text("control"), key.center(), y - 5, CYAN);
                    centered(font, fitCompact(name(selected), key.width - 4), key.center(), y + 5, colour);
                } else centered(font, fitCompact(label(action, draft), key.width - 3), key.center(), y, colour);
            }
        } finally {
            font.endMegaBatch();
        }
    }

    private static void centered(PixelFont font, String value, int center, int y, float[] colour) {
        compact(font, value, center - compactWidth(value) / 2, y - compactLineHeight() / 2 + compactMetrics().above(), colour);
    }

    private static String name(Button control) {
        return switch (control) {
            case MOVEMENT -> text("move_pad");
            case JUMP -> text("jump");
            case PAUSE -> text("pause");
            case REWIND -> UiMessages.text("settings.touch.rewind");
            case START -> UiMessages.text("menu.text.start_caps");
            default -> control.name();
        };
    }

    private static String text(String key) { return UiMessages.text("settings.touch.editor." + key); }
    private static String percent(int value) {
        return UiMessages.text("settings.touch.percent", java.util.Map.of("value", Integer.toString(value)));
    }

    private String label(Action action, TouchPreferences draft) {
        return switch (action) {
            case SINGLE -> text("jump");
            case HIDE -> text(hidden ? "show" : "hide");
            case TRY -> text(trying ? "edit" : "try");
            case PAD -> text(draft.profile().fixed() ? "fixed" : "stick");
            case LOOK -> text(switch (draft.profile().look()) {
                case CLASSIC -> "classic";
                case OUTLINE -> "outline";
                case CONTRAST -> "contrast";
            });
            case OPACITY -> UiMessages.text("settings.touch.editor.opacity", java.util.Map.of("value", percent(draft.opacity())));
            case VIBRATION -> text(draft.vibration() ? "vibrate" : "silent");
            case CANCEL -> UiMessages.text("settings.touch.cancel");
            case SMALLER -> "-";
            case BIGGER -> "+";
            default -> text(action.name().toLowerCase(java.util.Locale.ROOT));
        };
    }
}
