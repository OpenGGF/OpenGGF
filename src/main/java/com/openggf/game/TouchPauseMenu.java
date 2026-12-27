package com.openggf.game;

import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.graphics.PixelFont;
import com.openggf.platform.PerformanceReport;
import com.openggf.i18n.UiMessages;
import java.util.List;

/** Touch-host pause panel and its confirmation, with one geometry for drawing and taps. */
public final class TouchPauseMenu {
    public enum Action { NONE, RESUME, SETTINGS, LEAVE, SHARE }

    private static final int WIDTH = 216;
    private static final int ROW_HEIGHT = 26;
    private static final int PAD = 12;
    private boolean confirmingLoss;
    private final PerformanceReport.ShareOffer offer;
    private boolean shareAvailable;
    private int selectedRow;

    public TouchPauseMenu() {
        var host = PerformanceReport.host();
        offer = host == null ? null : host.pauseOffer();
        refreshReport();
    }

    TouchPauseMenu(PerformanceReport.ShareOffer offer) {
        this.offer = offer;
        refreshReport();
    }

    public Action choose(int row, boolean suspendable) {
        if (row < 0 || row >= rowCount()) return Action.NONE;
        selectedRow = row;
        if (confirmingLoss) {
            return row == 0 ? back() : Action.LEAVE;
        }
        return switch (row) {
            case 0 -> Action.RESUME;
            case 1 -> Action.SETTINGS;
            case 2, 3 -> {
                if (row == 2 && shareAvailable) yield Action.SHARE;
                if (!suspendable) {
                    confirmingLoss = true;
                    selectedRow = 0;
                }
                yield suspendable ? Action.LEAVE : Action.NONE;
            }
            default -> Action.NONE;
        };
    }

    public Action back() {
        if (!confirmingLoss) return Action.RESUME;
        confirmingLoss = false;
        selectedRow = 0;
        return Action.NONE;
    }

    public Action update(InputHandler input, int width, boolean suspendable) {
        refreshReport();
        var point = MenuInput.pointer(input, width, 224);
        if (MenuInput.back(input) || point != null && point.rightPressed()) return back();
        if (point != null && point.leftPressed()) {
            int firstRow = layout().firstRow();
            int row = Math.floorDiv(point.y() - firstRow, ROW_HEIGHT);
            if (row >= 0 && row < rowCount()
                    && point.over((width - WIDTH) / 2 + PAD, firstRow + row * ROW_HEIGHT,
                            WIDTH - 2 * PAD, ROW_HEIGHT - 4)) {
                return choose(row, suspendable);
            }
        }
        if (MenuInput.up(input)) selectedRow = Math.floorMod(selectedRow - 1, rowCount());
        else if (MenuInput.down(input)) selectedRow = (selectedRow + 1) % rowCount();
        return MenuInput.accept(input) ? choose(selectedRow, suspendable) : Action.NONE;
    }

    public void render(PixelFont font, int width) {
        refreshReport();
        int x = (width - WIDTH) / 2;
        Layout layout = layout();
        int y = layout.top();
        font.beginMegaBatch();
        try {
            MenuChrome.fill(font, 0, 0, width, 224, MenuChrome.INK, .48f);
            MenuChrome.panel(font, x, y, WIDTH, layout.height());
            String title = UiMessages.text(confirmingLoss ? "touch.pause.leave_title" : "touch.pause.title");
            String heading = MenuChrome.fitLabel(title, WIDTH - 24);
            MenuChrome.Icon headingIcon = confirmingLoss ? MenuChrome.Icon.WARNING : MenuChrome.Icon.PAUSE;
            int titleX = (width - MenuChrome.labelWidth(heading) - MenuChrome.ICON_SIZE - 5) / 2;
            MenuChrome.icon(font, headingIcon, titleX, y + 14, MenuChrome.GOLD);
            MenuChrome.label(font, heading, titleX + MenuChrome.ICON_SIZE + 5,
                    y + 12 + Math.max(0, MenuChrome.labelLineHeight() - 10), MenuChrome.GOLD);
            int textY = layout.descriptionTop() + MenuChrome.compactMetrics().above();
            for (String line : layout.description()) {
                MenuChrome.compact(font, line, (width - MenuChrome.compactWidth(line)) / 2, textY, MenuChrome.AMBER);
                textY += layout.descriptionPitch();
            }
            List<String> labels = confirmingLoss
                    ? List.of(UiMessages.text("touch.pause.stay"), UiMessages.text("touch.pause.main_menu"))
                    : shareAvailable ? List.of(UiMessages.text("touch.pause.resume"), UiMessages.text("touch.pause.settings"),
                            UiMessages.text("performance.share"), UiMessages.text("touch.pause.main_menu"))
                    : List.of(UiMessages.text("touch.pause.resume"), UiMessages.text("touch.pause.settings"),
                            UiMessages.text("touch.pause.main_menu"));
            for (int i = 0; i < labels.size(); i++) {
                int rowY = layout.firstRow() + i * ROW_HEIGHT;
                MenuChrome.button(font, x + PAD, rowY, WIDTH - 2 * PAD, ROW_HEIGHT - 4,
                        labels.get(i), i == selectedRow, i == 0, 0);
                MenuChrome.Icon icon = confirmingLoss
                        ? (i == 0 ? MenuChrome.Icon.CHECK : MenuChrome.Icon.WARNING)
                        : switch (i) {
                            case 0 -> MenuChrome.Icon.PLAY;
                            case 1 -> MenuChrome.Icon.GEAR;
                            case 2 -> shareAvailable ? MenuChrome.Icon.INFO : MenuChrome.Icon.CARTRIDGE;
                            default -> MenuChrome.Icon.CARTRIDGE;
                        };
                MenuChrome.icon(font, icon, x + PAD + 9, rowY + 8,
                        i == 0 ? MenuChrome.GOLD : confirmingLoss ? MenuChrome.AMBER : MenuChrome.CYAN);
            }
        } finally {
            font.endMegaBatch();
        }
    }

    private void refreshReport() {
        boolean available = offer != null && offer.available();
        if (shareAvailable && !available && !confirmingLoss) selectedRow = 0;
        shareAvailable = available;
    }

    private int rowCount() {
        return confirmingLoss ? 2 : shareAvailable ? 4 : 3;
    }

    private Layout layout() {
        int headingBottom = PAD + MenuChrome.labelLineHeight();
        List<String> description = confirmingLoss
                ? MenuStyle.wrap(UiMessages.text("touch.pause.loss"), WIDTH - 2 * PAD, MenuStyle.COMPACT)
                : List.of();
        int pitch = Math.max(MenuChrome.DESCRIPTION_PITCH, MenuChrome.compactLineHeight());
        int descriptionTop = headingBottom + 6;
        int firstRow = description.isEmpty() ? headingBottom + 9 : descriptionTop + description.size() * pitch + 8;
        int height = firstRow + rowCount() * ROW_HEIGHT - 4 + PAD;
        int top = (224 - height) / 2;
        return new Layout(top, height, top + firstRow, top + descriptionTop, pitch, description);
    }

    private record Layout(int top, int height, int firstRow, int descriptionTop,
                          int descriptionPitch, List<String> description) { }
}
