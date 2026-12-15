package com.openggf.game;

import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.graphics.PixelFont;
import com.openggf.i18n.UiMessages;
import com.openggf.platform.PlatformHost;
import com.openggf.platform.TouchPreferences;
import com.openggf.platform.TouchPreferences.Control;

import java.util.Map;

/** Touch preferences page in the engine Settings screen. Changes are staged until Save. */
final class TouchSettingsPanel {
    private static final Control[] CONTROLS = Control.values();
    private static final int SIZE = CONTROLS.length, OPACITY = SIZE + 1, VIBRATION = SIZE + 2;
    private static final int CANCEL = VIBRATION + 1, SWAP = CANCEL + 1, SAVE = CANCEL + 2;
    private static final int MARGIN = 12, GAP = 6;
    private static final int TOP = 35, PITCH = 27, ROW_HEIGHT = 23;
    private static final int OPTIONS_Y = 144, OPTIONS_H = 36;
    private static final int BUTTON_Y = 186, BUTTON_H = 22;

    private final PlatformHost host;
    private TouchPreferences draft;
    private boolean error;
    private int row;

    TouchSettingsPanel(PlatformHost host) {
        this.host = host;
        draft = host.touchPreferences();
    }

    private static int sideWidth(int width) { return (width - 2 * MARGIN) / 4; }
    private static int columnWidth(int width) { return (width - 2 * MARGIN - 2 * GAP) / 3; }
    private static int columnX(int width, int column) {
        return MARGIN + column * (columnWidth(width) + GAP);
    }

    boolean update(InputHandler input, MenuInput.Pointer pointer, int width) {
        if (MenuInput.back(input) || pointer.rightPressed()) return true;
        if (pointer.leftPressed()) return tap(pointer, width);
        if (MenuInput.up(input)) row = Math.max(0, row - 1);
        if (MenuInput.down(input)) row = Math.min(SAVE, row + 1);
        if (MenuInput.accept(input)) return activate(0);
        int direction = MenuInput.left(input) ? -1 : MenuInput.right(input) ? 1 : 0;
        if (direction != 0) {
            if (row >= CANCEL) row = Math.clamp(row + direction, CANCEL, SAVE);
            else return activate(direction);
        }
        return false;
    }

    private boolean tap(MenuInput.Pointer pointer, int width) {
        for (int i = 0; i < CONTROLS.length; i++) {
            if (!pointer.over(MARGIN, TOP + i * PITCH, width - 2 * MARGIN, ROW_HEIGHT)) continue;
            row = i;
            if (pointer.x() < MARGIN + sideWidth(width)) return activate(-1);
            if (pointer.x() >= width - MARGIN - sideWidth(width)) return activate(1);
            return false;
        }
        for (int i = 0; i < 3; i++) {
            int x = columnX(width, i), w = columnWidth(width);
            if (pointer.over(x, OPTIONS_Y, w, OPTIONS_H)) {
                row = SIZE + i;
                return activate(pointer.x() < x + w / 2 ? -1 : 1);
            }
            if (pointer.over(x, BUTTON_Y, w, BUTTON_H)) {
                row = CANCEL + i;
                return activate(0);
            }
        }
        return false;
    }

    private boolean activate(int direction) {
        if (row == CANCEL) return true;
        if (row == SAVE) return save();
        int step = direction == 0 ? 1 : direction;
        if (row < CONTROLS.length) {
            Control control = CONTROLS[row];
            draft = draft.withSide(control, direction == 0 ? !draft.onRight(control) : direction > 0);
        } else if (row == SIZE) draft = draft.stepSize(step);
        else if (row == OPACITY) draft = draft.stepOpacity(step);
        else if (row == VIBRATION) draft = draft.toggleVibration();
        else if (row == SWAP) draft = draft.swapSides();
        MenuFeedback.emit(MenuFeedback.Cue.NAVIGATE);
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

    void render(PixelFont font, int width) {
        font.beginMegaBatch();
        try {
            MenuChrome.background(font, width);
            MenuChrome.header(font, width, UiMessages.text("settings.touch.title"), null);
            for (int i = 0; i < CONTROLS.length; i++) renderControl(font, width, i);
            renderOption(font, width, SIZE, UiMessages.text("settings.touch.size.label"));
            renderOption(font, width, OPACITY, UiMessages.text("settings.touch.opacity.label"));
            renderOption(font, width, VIBRATION, UiMessages.text("settings.touch.vibration.label"));
            renderButton(font, width, CANCEL, UiMessages.text("settings.touch.cancel"));
            renderButton(font, width, SWAP, UiMessages.text("settings.touch.swap"));
            renderButton(font, width, SAVE, UiMessages.text("settings.touch.save"));
            if (error) centered(font, UiMessages.text("settings.touch.save_error"), width / 2, 210,
                    14, width - 2 * MARGIN, MenuChrome.AMBER);
        } finally {
            font.endMegaBatch();
        }
    }

    private void renderControl(PixelFont font, int width, int index) {
        Control control = CONTROLS[index];
        String label = switch (control) {
            case MOVEMENT -> UiMessages.text("settings.touch.movement");
            case JUMP -> UiMessages.text("settings.touch.jump");
            case PAUSE -> UiMessages.text("settings.touch.pause");
            case REWIND -> UiMessages.text("settings.touch.rewind");
        };
        int y = TOP + index * PITCH;
        int w = sideWidth(width);
        panel(font, index, MARGIN, y, width - 2 * MARGIN, ROW_HEIGHT);
        centered(font, label, width / 2, y, ROW_HEIGHT, width - 2 * (MARGIN + w + 4), MenuChrome.WHITE);
        boolean right = draft.onRight(control);
        renderSide(font, MARGIN, y, w, UiMessages.text("settings.button.left"), !right);
        renderSide(font, width - MARGIN - w, y, w, UiMessages.text("settings.button.right"), right);
    }

    private static void renderSide(PixelFont font, int x, int y, int w, String name, boolean selected) {
        if (selected) {
            MenuChrome.fill(font, x + 2, y + 2, w - 4, ROW_HEIGHT - 4, MenuChrome.GOLD);
            MenuChrome.icon(font, MenuChrome.Icon.CHECK, x + 6, y + (ROW_HEIGHT - MenuChrome.ICON_SIZE) / 2,
                    MenuChrome.GOLD_INK);
        } else {
            MenuChrome.outline(font, x + 2, y + 2, w - 4, ROW_HEIGHT - 4, MenuChrome.EDGE, 1f, 1);
        }
        centered(font, name, x + w / 2 + 4, y, ROW_HEIGHT, w - 24, selected ? MenuChrome.GOLD_INK : MenuChrome.CYAN);
    }

    private void renderOption(PixelFont font, int width, int index, String label) {
        int x = columnX(width, index - SIZE), w = columnWidth(width), center = x + w / 2;
        panel(font, index, x, OPTIONS_Y, w, OPTIONS_H);
        centered(font, label, center, OPTIONS_Y + 2, 16, w - 6, MenuChrome.TEXT);
        int y = OPTIONS_Y + 18;
        if (index == VIBRATION) {
            MenuChrome.toggle(font, center - MenuChrome.TOGGLE_W / 2, y + 4, draft.vibration(), true);
        } else {
            MenuChrome.icon(font, MenuChrome.Icon.LEFT, x + 8, y + 4, MenuChrome.CYAN);
            MenuChrome.icon(font, MenuChrome.Icon.RIGHT, x + w - 15, y + 4, MenuChrome.CYAN);
            String value = Integer.toString(index == SIZE ? draft.size() : draft.opacity());
            centered(font, UiMessages.text("settings.touch.percent", Map.of("value", value)), center,
                    y, 16, w - 34, MenuChrome.GOLD);
        }
    }

    private void panel(PixelFont font, int index, int x, int y, int w, int h) {
        if (row == index) MenuChrome.focus(font, x, y, w, h, 0);
        else MenuChrome.panel(font, x, y, w, h);
    }

    private void renderButton(PixelFont font, int width, int index, String label) {
        MenuChrome.button(font, columnX(width, index - CANCEL), BUTTON_Y, columnWidth(width), BUTTON_H,
                label, row == index, index == SAVE, 0);
    }

    private static void centered(PixelFont font, String label, int center, int y, int height, int room, float[] colour) {
        String text = MenuChrome.fitCompact(label, room);
        MenuChrome.compact(font, text, center - MenuChrome.compactWidth(text) / 2,
                MenuStyle.contentY(y, height, MenuChrome.compactLineHeight()) + MenuChrome.compactMetrics().above(), colour);
    }
}
