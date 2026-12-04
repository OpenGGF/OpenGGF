package com.openggf.game;

import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.graphics.PixelFont;
import com.openggf.i18n.UiMessages;
import java.util.List;

/** Touch-host pause panel and its confirmation, with one geometry for drawing and taps. */
public final class TouchPauseMenu {
    public enum Action { NONE, RESUME, SETTINGS, LEAVE }

    private static final int WIDTH = 216;
    private static final int ROW_HEIGHT = 26;
    private static final int PAD = 12;
    private boolean confirmingLoss;

    public Action choose(int row, boolean suspendable) {
        if (confirmingLoss) {
            if (row == 0) confirmingLoss = false;
            return row == 1 ? Action.LEAVE : Action.NONE;
        }
        return switch (row) {
            case 0 -> Action.RESUME;
            case 1 -> Action.SETTINGS;
            case 2 -> {
                if (!suspendable) confirmingLoss = true;
                yield suspendable ? Action.LEAVE : Action.NONE;
            }
            default -> Action.NONE;
        };
    }

    public Action back() {
        if (!confirmingLoss) return Action.RESUME;
        confirmingLoss = false;
        return Action.NONE;
    }

    public Action update(InputHandler input, int width, boolean suspendable) {
        var point = MenuInput.pointer(input, width, 224);
        if (MenuInput.back(input) || point != null && point.rightPressed()) return back();
        if (point == null || !point.leftPressed()) return Action.NONE;
        int row = Math.floorDiv(point.y() - rowTop(), ROW_HEIGHT);
        return row >= 0 && row < (confirmingLoss ? 2 : 3)
                && point.over((width - WIDTH) / 2 + 12, rowTop() + row * ROW_HEIGHT, WIDTH - 24, ROW_HEIGHT - 4)
                ? choose(row, suspendable) : Action.NONE;
    }

    public void render(PixelFont font, int width) {
        int x = (width - WIDTH) / 2;
        int y = (224 - panelHeight()) / 2;
        int height = panelHeight();
        font.beginMegaBatch();
        try {
            MenuChrome.fill(font, 0, 0, width, 224, MenuChrome.INK, .48f);
            MenuChrome.panel(font, x, y, WIDTH, height);
            String title = UiMessages.text(confirmingLoss ? "touch.pause.leave_title" : "touch.pause.title");
            String heading = MenuChrome.fitLabel(title, WIDTH - 24);
            MenuChrome.Icon headingIcon = confirmingLoss ? MenuChrome.Icon.WARNING : MenuChrome.Icon.PAUSE;
            int titleX = (width - MenuChrome.labelWidth(heading) - MenuChrome.ICON_SIZE - 5) / 2;
            MenuChrome.icon(font, headingIcon, titleX, y + 14, MenuChrome.GOLD);
            MenuChrome.label(font, heading, titleX + MenuChrome.ICON_SIZE + 5,
                    y + 12 + Math.max(0, MenuChrome.labelLineHeight() - 10), MenuChrome.GOLD);
            if (confirmingLoss) {
                int textY = y + 29;
                for (String line : MenuStyle.wrap(UiMessages.text("touch.pause.loss"), WIDTH - 24, MenuStyle.COMPACT)) {
                    MenuChrome.compact(font, line, x + 12, textY + MenuChrome.compactMetrics().above(), MenuChrome.AMBER);
                    textY += MenuChrome.DESCRIPTION_PITCH;
                }
            }
            List<String> labels = confirmingLoss
                    ? List.of(UiMessages.text("touch.pause.stay"), UiMessages.text("touch.pause.main_menu"))
                    : List.of(UiMessages.text("touch.pause.resume"), UiMessages.text("touch.pause.settings"),
                            UiMessages.text("touch.pause.main_menu"));
            for (int i = 0; i < labels.size(); i++) {
                int rowY = rowTop() + i * ROW_HEIGHT;
                MenuChrome.button(font, x + PAD, rowY, WIDTH - 2 * PAD, ROW_HEIGHT - 4,
                        labels.get(i), false, i == 0, 0);
                MenuChrome.Icon icon = confirmingLoss
                        ? (i == 0 ? MenuChrome.Icon.CHECK : MenuChrome.Icon.WARNING)
                        : switch (i) {
                            case 0 -> MenuChrome.Icon.PLAY;
                            case 1 -> MenuChrome.Icon.GEAR;
                            default -> MenuChrome.Icon.CARTRIDGE;
                        };
                MenuChrome.icon(font, icon, x + PAD + 9, rowY + 8,
                        i == 0 ? MenuChrome.GOLD : MenuChrome.CYAN);
            }
        } finally {
            font.endMegaBatch();
        }
    }

    private int rowTop() {
        return (224 - panelHeight()) / 2 + panelHeight() - PAD
                - (confirmingLoss ? 2 : 3) * ROW_HEIGHT + 4;
    }

    private int panelHeight() {
        return confirmingLoss ? 126 : 118;
    }
}
