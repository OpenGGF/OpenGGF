package com.openggf.game;

import com.openggf.control.TouchControlContext;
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
    private record Key(Action action, int x, int y, int width, int height, int row) {
        int center() { return x + width / 2; }
    }

    private final ArrayList<Key> keys = new ArrayList<>();
    private Screen screen;
    private Layout layout;
    private int left, top, width, pitch;
    private int nameCenter, sizeCenter;
    private boolean trying, hidden;

    void arrange(Screen screen, Layout layout, Action tab, boolean trying, boolean hidden) {
        this.screen = screen;
        this.layout = layout;
        this.trying = trying;
        this.hidden = hidden;
        width = Math.min(218, screen.right() - screen.left());
        left = (screen.right() + screen.left() - width) / 2;
        // Shift the tool tray into the open lane between the resting controls when it fits.
        var pad = layout.pad();
        var jump = layout.jump();
        int west = pad.x() < jump.x() ? pad.x() + pad.radius() : jump.x() + jump.radius();
        int east = pad.x() < jump.x() ? jump.x() - jump.radius() : pad.x() - pad.radius();
        if (layout.scene() != null) {
            for (Button button : new Button[]{Button.B, Button.C, Button.X, Button.Y, Button.Z}) {
                var disc = layout.button(button);
                if (disc.radius() == 0) continue;
                if (jump.x() > pad.x()) east = Math.min(east, disc.x() - disc.radius());
                else west = Math.max(west, disc.x() + disc.radius());
            }
        }
        if (east - west >= width + 6) left = Math.clamp(left, west + 3, east - width - 3);
        pitch = Math.min(30, (screen.bottom() - screen.top() - 24) / 5);
        top = screen.top() + Math.max(0, (screen.bottom() - screen.top() - height()) / 4);
        keys.clear();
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
        row(1, MOVE, STYLE, PRESETS);
        if (tab == MOVE) {
            int start = keys.size();
            row(2, PREVIOUS, null, null, NEXT, SMALLER, null, BIGGER);
            nameCenter = (keys.get(start + 1).x + keys.get(start + 3).x) / 2;
            sizeCenter = keys.get(start + 5).center();
            int x = left + 4, y = top + 4 + 3 * pitch;
            int step = (width - 6) / 7;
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
        } else {
            row(2, ORIGINAL, MIRROR);
            row(3, MOBILE, LARGE);
        }
        row(4, MODE, UNDO, CANCEL, DONE);
    }

    private boolean clear(int x, int y) {
        for (Button b : Button.values()) {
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
                    end - x - 2, pitch - 2, row));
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

    void draw(PixelFont font, TouchPreferences draft, TouchControlContext mode, Button selected,
              Action tab, Action focus, boolean dragging, boolean canUndo, boolean overlap, boolean error) {
        font.beginMegaBatch();
        try {
            var target = layout.button(selected);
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
                    centered(font, name(selected), nameCenter, y, WHITE);
                    int diameter = (int) Math.round(2 * target.radius() / screen.mm());
                    centered(font, UiMessages.text("settings.touch.editor.diameter",
                            java.util.Map.of("value", Integer.toString(diameter))), sizeCenter, y, CYAN);
                }
                String hint = error ? UiMessages.text("settings.touch.save_error") : overlap ? text("overlap")
                        : text(tab == MOVE ? "drag" : tab == STYLE ? "cycle" : "choose");
                centered(font, fitCompact(hint, width - 8), left + width / 2, top + height() - 9,
                        error || overlap ? AMBER : TEXT);
            }
            for (Key key : keys) {
                Action action = key.action;
                if (action == null) continue;
                boolean active = action == tab || action == DONE || action == TRY && trying;
                boolean focused = action == focus;
                int y = key.y + key.height / 2;
                if (active) fill(font, key.x, key.y, key.width, key.height, action == tab ? CYAN : GOLD);
                else if (focused) focus(font, key.x, key.y, key.width, key.height, 0);
                else panel(font, key.x, key.y, key.width, key.height);
                if (active && focused) outline(font, key.x + 1, key.y + 1, key.width - 2, key.height - 2, INK, 1, 1);
                var colour = active ? GOLD_INK : action == UNDO && !canUndo ? DIM : WHITE;
                Icon icon = switch (action) {
                    case LEFT, PREVIOUS -> Icon.LEFT;
                    case RIGHT, NEXT -> Icon.RIGHT;
                    case UP -> Icon.UP;
                    case DOWN -> Icon.DOWN;
                    default -> null;
                };
                if (icon != null) icon(font, icon, key.center() - 3, y - 3, colour);
                else centered(font, fitCompact(label(action, draft, mode), key.width - 3), key.center(), y, colour);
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

    private String label(Action action, TouchPreferences draft, TouchControlContext mode) {
        return switch (action) {
            case MODE -> text(switch (mode) {
                case SIX_BUTTON_GAMEPLAY -> "six";
                case DEBUG_GAMEPLAY -> "debug";
                default -> "single";
            });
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
