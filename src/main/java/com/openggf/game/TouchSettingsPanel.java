package com.openggf.game;

import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.platform.TouchPreferences;
import com.openggf.graphics.PixelFont;
import com.openggf.i18n.UiMessages;
import com.openggf.platform.PlatformHost;
import java.util.List;
import java.util.Map;

/** Touch preferences page in the engine Settings screen. */
final class TouchSettingsPanel {
    private static final int TOP = 37;
    private static final int PITCH = 31;
    private static final int BUTTON_Y = 177;
    private static final int BUTTON_WIDTH = 99;
    private static final int ROW_COUNT = 4;
    private static final List<MenuChrome.Icon> ICONS = List.of(
            MenuChrome.Icon.WIDE, MenuChrome.Icon.BALANCE, MenuChrome.Icon.LEFT, MenuChrome.Icon.VIBRATION);

    private final PlatformHost host;
    private TouchPreferences draft;
    private boolean error;
    private int row;

    TouchSettingsPanel(PlatformHost host) {
        this.host = host;
        draft = host.touchPreferences();
    }

    boolean update(InputHandler input, MenuInput.Pointer pointer, int width) {
        if (MenuInput.back(input) || pointer.rightPressed()) return true;
        if (MenuInput.up(input)) row = Math.max(0, row - 1);
        if (MenuInput.down(input)) row = Math.min(ROW_COUNT + 1, row + 1);
        if (pointer.leftPressed()) {
            for (int i = 0; i < ROW_COUNT; i++) {
                if (pointer.over(12, TOP + i * PITCH, width - 24, PITCH - 3)) {
                    row = i;
                    change(i);
                    return false;
                }
            }
            if (pointer.over(width / 2 - BUTTON_WIDTH - 4, BUTTON_Y, BUTTON_WIDTH, 22)) return true;
            if (pointer.over(width / 2 + 4, BUTTON_Y, BUTTON_WIDTH, 22)) return save();
        }
        if (MenuInput.accept(input)) {
            if (row == ROW_COUNT) return true;
            if (row == ROW_COUNT + 1) return save();
            change(row);
        } else if (row < ROW_COUNT && (MenuInput.left(input) || MenuInput.right(input))) {
            change(row);
        }
        return false;
    }

    private boolean save() {
        if (host.saveTouchPreferences(draft)) {
            MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
            return true;
        }
        error = true;
        MenuFeedback.emit(MenuFeedback.Cue.ERROR);
        return false;
    }

    private void change(int index) {
        draft = switch (index) {
            case 0 -> draft.nextSize();
            case 1 -> draft.nextOpacity();
            case 2 -> draft.toggleLayout();
            case 3 -> draft.toggleVibration();
            default -> throw new IllegalArgumentException("Unknown touch preference row");
        };
        MenuFeedback.emit(MenuFeedback.Cue.NAVIGATE);
    }

    void render(PixelFont font, int width) {
        font.beginMegaBatch();
        try {
            MenuChrome.background(font, width);
            MenuChrome.header(font, width, UiMessages.text("settings.touch.title"), null);
            for (int i = 0; i < ROW_COUNT; i++) renderRow(font, width, i);
            MenuChrome.button(font, width / 2 - BUTTON_WIDTH - 4, BUTTON_Y, BUTTON_WIDTH, 22,
                    UiMessages.text("settings.touch.cancel"), row == ROW_COUNT, false, 0);
            MenuChrome.button(font, width / 2 + 4, BUTTON_Y, BUTTON_WIDTH, 22,
                    UiMessages.text("settings.touch.save"), row == ROW_COUNT + 1, true, 0);
            if (error) MenuChrome.compact(font, UiMessages.text("settings.touch.save_error"), 12,
                    207 + MenuChrome.compactMetrics().above(), MenuChrome.AMBER);
        } finally {
            font.endMegaBatch();
        }
    }

    private void renderRow(PixelFont font, int width, int index) {
        int y = TOP + index * PITCH;
        String label = switch (index) {
            case 0 -> UiMessages.text("settings.touch.size.label");
            case 1 -> UiMessages.text("settings.touch.opacity.label");
            case 2 -> UiMessages.text("settings.touch.left_handed.label");
            default -> UiMessages.text("settings.touch.vibration.label");
        };
        String help = switch (index) {
            case 0 -> UiMessages.text("settings.touch.size.help");
            case 1 -> UiMessages.text("settings.touch.opacity.help");
            case 2 -> UiMessages.text("settings.touch.left_handed.help");
            default -> UiMessages.text("settings.touch.vibration.help");
        };
        if (row == index) MenuChrome.focus(font, 12, y, width - 24, PITCH - 3, 0);
        else MenuChrome.panel(font, 12, y, width - 24, PITCH - 3);
        MenuChrome.icon(font, ICONS.get(index), 20, y + 10, row == index ? MenuChrome.GOLD : MenuChrome.CYAN);
        int textY = y + 4 + MenuChrome.compactMetrics().above();
        MenuChrome.compact(font, label, 34, textY, MenuChrome.TEXT);
        if (index < 2) {
            String value = UiMessages.text("settings.touch.percent", Map.of("value", Integer.toString(index == 0 ? draft.size() : draft.opacity())));
            MenuChrome.compact(font, value, width - 24 - MenuChrome.compactWidth(value), textY, MenuChrome.GOLD);
        } else {
            MenuChrome.toggle(font, width - 24 - MenuChrome.TOGGLE_W, y + 5,
                    index == 2 ? draft.leftHanded() : draft.vibration(), true);
        }
        MenuChrome.compact(font, MenuChrome.fitCompact(help, width - 56),
                34, textY + MenuChrome.DESCRIPTION_PITCH, MenuChrome.MUTED);
    }
}
