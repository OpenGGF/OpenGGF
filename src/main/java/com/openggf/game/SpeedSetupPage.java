package com.openggf.game;

import com.openggf.control.InputHandler;
import com.openggf.graphics.PixelFont;
import com.openggf.i18n.UiMessages;
import com.openggf.platform.SpeedSetup;

import java.util.List;
import java.util.Map;

/** Offers the one-time speed step: a question, then either the work or where to find it later. */
final class SpeedSetupPage {
    static final int ROW = 26;
    static final int BUTTON = ROW - 4;
    private final SpeedSetup setup;
    private boolean started;
    private boolean declined;
    private int selected;
    private int textTop;

    SpeedSetupPage(SpeedSetup setup) { this.setup = setup; }

    private boolean asking() { return !started && !declined; }
    private boolean working() { return started && setup.step() == SpeedSetup.Step.WORKING; }

    private List<String> buttons() {
        if (working()) return List.of(UiMessages.text("speed.cancel"));
        if (asking()) return List.of(UiMessages.text("speed.yes"), UiMessages.text("speed.no"));
        return List.of(UiMessages.text("speed.ok"));
    }

    int rows() { return buttons().size(); }
    int top() { return MenuChrome.FOOTER_Y - rows() * ROW - 2; }
    int rowWidth(int width) { return Math.min(256, width - 32); }
    void move(int delta) { selected = Math.floorMod(selected + delta, rows()); }
    void select(int index) { selected = index; }

    /** Runs the selected button. True when the page is finished. */
    boolean choose() {
        if (asking() && selected == 0) {
            started = true;
            setup.start();
            return false;
        }
        return back();
    }

    /** Back answers the question with "Not now", which first says where to find this again. */
    boolean back() {
        selected = 0;
        if (asking()) {
            setup.decline();
            declined = true;
            return false;
        }
        if (working()) {
            setup.cancel();
            return working();
        }
        return true;
    }

    String message() {
        if (asking()) return UiMessages.text("speed.explain");
        var later = UiMessages.text("speed.later", Map.of("menu", UiMessages.text("hub.ui.advanced_caps"),
                "entry", UiMessages.text("speed.title")));
        if (declined) return later;
        String reason = switch (setup.step()) {
            case IDLE, WORKING -> null;
            case NOT_ALLOWED -> UiMessages.text("speed.not_allowed");
            case CANCELLED -> UiMessages.text("speed.cancelled");
            case BLOCKED -> UiMessages.text("speed.blocked");
            case NO_SPACE -> UiMessages.text("speed.no_space");
            case FAILED -> UiMessages.text("speed.failed");
        };
        return reason == null ? UiMessages.text("speed.working") : reason + "\n" + later;
    }

    /** Where the last drawn message began, for the layout test. */
    int textTop() { return textTop; }

    void draw(PixelFont font, int width, int ticks, InputHandler input) {
        MenuChrome.background(font, width);
        MenuChrome.header(font, width, UiMessages.text("speed.title"), null);
        selected = Math.min(selected, rows() - 1);
        int body = Math.min(352, width - 32);
        int left = (width - body) / 2;
        boolean rtl = com.ibm.icu.util.ULocale.forLocale(UiMessages.locale()).isRightToLeft();
        int pitch = Math.max(MenuChrome.DESCRIPTION_PITCH, MenuChrome.compactLineHeight());
        var paragraphs = message().split("\n");
        int lines = 0;
        for (String paragraph : paragraphs) lines += MenuStyle.wrap(paragraph, body, MenuStyle.COMPACT).size();
        // Tall scripts give up the space between paragraphs before they run out of room.
        int gap = Math.clamp((top() - 32 - lines * pitch) / Math.max(1, paragraphs.length - 1), 0, pitch / 2);
        int height = lines * pitch + (paragraphs.length - 1) * gap;
        textTop = 32 + (top() - 32 - height) / 2;
        int y = textTop + MenuChrome.compactMetrics().above();
        for (String paragraph : paragraphs) {
            for (String line : MenuStyle.wrap(paragraph, body, MenuStyle.COMPACT)) {
                MenuChrome.compact(font, line, rtl ? left + body - MenuChrome.compactWidth(line) : left, y, MenuChrome.TEXT);
                y += pitch;
            }
            y += gap;
        }
        int w = rowWidth(width);
        var buttons = buttons();
        for (int i = 0; i < buttons.size(); i++) {
            MenuChrome.button(font, (width - w) / 2, top() + i * ROW, w, BUTTON, buttons.get(i),
                    i == selected, i == 0, ticks);
        }
        MenuChrome.footer(font, width, null, List.of(
                MenuChrome.hint(MenuChrome.confirmKey(input), UiMessages.text("hub.ui.open_caps")),
                MenuChrome.hint(MenuChrome.backKey(input), UiMessages.text("hub.ui.back_caps"))),
                MenuChrome.controller(input), ticks);
    }
}
