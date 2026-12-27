package com.openggf.game;

import com.openggf.control.InputHandler;
import com.openggf.game.presentation.TransportHud;
import com.openggf.graphics.PixelFont;
import com.openggf.i18n.UiMessages;
import com.openggf.platform.PerformanceReport;
import java.util.List;

/** Shared touch targets and controller rows on the Advanced page. */
public final class ReportPage {
    public static TransportHud.Message plate(int seconds, boolean failed) {
        String text = seconds > 0 ? UiMessages.text("performance.running", java.util.Map.of("seconds", seconds))
                : UiMessages.text(failed ? "performance.failed" : "performance.ready");
        return new TransportHud.Message(
                seconds == 0 && failed ? TransportHud.Status.ERROR
                        : TransportHud.Status.PLAY, text, "", "", -1);
    }

    static final int ROW = 26;
    static final int BUTTON = ROW - 4;
    private final PerformanceReport.Host host;
    private final boolean saved;
    private int selected;

    ReportPage(PerformanceReport.Host host) {
        this.host = host;
        saved = host.reportSaved();
    }

    int rows() { return saved ? 3 : 2; }
    int top() { return MenuChrome.FOOTER_Y - rows() * ROW - 2; }
    int rowWidth(int width) { return Math.min(256, width - 32); }
    void move(int delta) { selected = Math.floorMod(selected + delta, rows()); }
    void select(int index) { selected = index; }

    boolean choose() {
        if (selected == rows() - 1) return true;
        if (saved && selected == 0) {
            host.shareReport();
            return false;
        }
        if (PerformanceReport.active() == null) PerformanceReport.arm(host);
        else PerformanceReport.cancel();
        return true;
    }

    void draw(PixelFont font, int width, int ticks, InputHandler input) {
        MenuChrome.background(font, width);
        MenuChrome.header(font, width, UiMessages.text("performance.title"), null);
        int w = rowWidth(width);
        int x = (width - w) / 2;
        String explanation = UiMessages.text("performance.explain");
        boolean rtl = com.ibm.icu.util.ULocale.forLocale(UiMessages.locale()).isRightToLeft();
        int body = Math.min(352, width - 32);
        var lines = MenuStyle.wrap(explanation, body, MenuStyle.COMPACT);
        int pitch = Math.max(MenuChrome.DESCRIPTION_PITCH, MenuChrome.compactLineHeight());
        int y = 32 + (top() - 32 - lines.size() * pitch) / 2 + MenuChrome.compactMetrics().above();
        for (String line : lines) {
            int left = (width - body) / 2;
            MenuChrome.compact(font, line, rtl ? left + body - MenuChrome.compactWidth(line) : left, y, MenuChrome.TEXT);
            y += pitch;
        }
        for (int i = 0; i < rows(); i++) {
            String label;
            if (i == rows() - 1) label = UiMessages.text("performance.back");
            else if (saved && i == 0) label = UiMessages.text("performance.share");
            else if (PerformanceReport.active() != null) label = UiMessages.text("performance.cancel");
            else label = UiMessages.text("performance.start");
            MenuChrome.button(font, x, top() + i * ROW, w, BUTTON, label, i == selected, i == 0, ticks);
        }
        MenuChrome.footer(font, width, null, List.of(
                MenuChrome.hint(MenuChrome.confirmKey(input), UiMessages.text("hub.ui.open_caps")),
                MenuChrome.hint(MenuChrome.backKey(input), UiMessages.text("hub.ui.back_caps"))),
                MenuChrome.controller(input), ticks);
    }
}
