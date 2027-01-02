package com.openggf.game;

import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.graphics.PixelFont;
import com.openggf.platform.PerformanceReport;
import com.openggf.i18n.UiMessages;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Touch-host pause panel and its confirmation, with one geometry for drawing and taps. */
public final class TouchPauseMenu {
    public enum Action { NONE, RESUME, DISPLAY, SETTINGS, LEAVE, SHARE }

    private static final int WIDTH = 216;
    private static final int ROW_HEIGHT = 26;
    private static final int PAD = 12;
    private boolean confirmingLoss;
    private final PerformanceReport.ShareOffer offer;
    private final Supplier<String> display;
    private boolean shareAvailable;
    private int selectedRow;

    /** @param display says how the special stage on the screen is drawn, or is null when there is nothing to change */
    public TouchPauseMenu(Supplier<String> display) {
        this(PerformanceReport.host() == null ? null : PerformanceReport.host().pauseOffer(), display);
    }

    TouchPauseMenu(PerformanceReport.ShareOffer offer, Supplier<String> display) {
        this.offer = offer;
        this.display = display;
        refreshReport();
    }

    public Action choose(int row, boolean suspendable) {
        if (row < 0 || row >= rowCount()) return Action.NONE;
        selectedRow = row;
        if (confirmingLoss) {
            return row == 0 ? back() : Action.LEAVE;
        }
        Action action = rows().get(row);
        if (action != Action.LEAVE || suspendable) return action;
        confirmingLoss = true;
        selectedRow = 0;
        return Action.NONE;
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
            List<Action> rows = confirmingLoss ? List.of(Action.NONE, Action.LEAVE) : rows();
            for (int i = 0; i < rows.size(); i++) {
                int rowY = layout.firstRow() + i * ROW_HEIGHT;
                MenuChrome.button(font, x + PAD, rowY, WIDTH - 2 * PAD, ROW_HEIGHT - 4, switch (rows.get(i)) {
                    case NONE -> UiMessages.text("touch.pause.stay");
                    case RESUME -> UiMessages.text("touch.pause.resume");
                    case DISPLAY -> display.get();
                    case SETTINGS -> UiMessages.text("touch.pause.settings");
                    case SHARE -> UiMessages.text("performance.share");
                    case LEAVE -> UiMessages.text("touch.pause.main_menu");
                }, i == selectedRow, i == 0, 0);
                MenuChrome.Icon icon = switch (rows.get(i)) {
                    case NONE -> MenuChrome.Icon.CHECK;
                    case RESUME -> MenuChrome.Icon.PLAY;
                    case DISPLAY -> MenuChrome.Icon.FILM;
                    case SETTINGS -> MenuChrome.Icon.GEAR;
                    case SHARE -> MenuChrome.Icon.INFO;
                    case LEAVE -> confirmingLoss ? MenuChrome.Icon.WARNING : MenuChrome.Icon.CARTRIDGE;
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

    private List<Action> rows() {
        List<Action> rows = new ArrayList<>(List.of(Action.RESUME, Action.SETTINGS, Action.LEAVE));
        if (shareAvailable) rows.add(2, Action.SHARE);
        if (display.get() != null) rows.add(1, Action.DISPLAY);
        return rows;
    }

    private int rowCount() {
        return confirmingLoss ? 2 : rows().size();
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
