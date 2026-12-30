package com.openggf.game;

import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.graphics.MenuPixelFont;
import com.openggf.graphics.PixelFont;
import com.openggf.graphics.TexturedQuadRenderer;
import com.openggf.graphics.TitleScreenArt;
import com.openggf.graphics.text.HostText;
import com.openggf.graphics.text.HostTextContext;
import com.openggf.graphics.text.ShapedLine;
import com.openggf.graphics.text.TextFace;
import com.openggf.i18n.UiMessages;

import java.util.List;
import java.util.Map;

import static com.openggf.control.TouchControlContext.CREDITS_SHOWCASE_TOP;
import static com.openggf.game.MenuChrome.*;

/** The flight picture uses the same atlas as the saver, then a separate host text batch. */
final class CreditsFlightRenderer {
    private final List<ShapedLine> lines = HubCredits.ROSTER.stream()
            .map(entry -> HostText.shared().shape(entry.name(), TextFace.LABEL, HostTextContext.current()))
            .toList();

    int[] widths() { return lines.stream().mapToInt(ShapedLine::width).toArray(); }

    void draw(CreditsFlight flight, InputHandler input, TitleScreenArt art, TexturedQuadRenderer renderer,
              PixelFont font) {
        var pilot = flight.pilot();
        art.drawCreditsFlight(renderer, flight.width(), flight.tick(), new TitleScreenArt.Pilot(
                pilot.x(), pilot.y(), flight.hyper(), flight.echoX(), flight.echoY(),
                pilot.impulseX(), pilot.impulseY(), flight.sparkle()));
        font.beginMegaBatch();
        try {
            for (var name : flight.names()) drawName(font, name);
            drawCount(font, flight);
            drawShowcase(font, flight);
            footer(font, flight.width(), null, hints(input, flight.width(), TouchMenuFooter.labelsOnly()),
                    controller(input), (int) flight.tick());
        } finally {
            font.endMegaBatch();
        }
    }

    private void drawName(PixelFont font, CreditsFlight.Name name) {
        ShapedLine line = lines.get(name.index);
        int x = name.x(), y = name.y - line.metrics().lineHeight() / 2 + line.above();
        label(font, line.text(), x + 1, y + 1, INK);
        label(font, line.text(), x, y, WHITE);
        if (name.litWidth() > 0 && font instanceof MenuPixelFont menu) {
            // Clip the same shaped line in visual space. Substrings would reshape
            // joining scripts, bidi runs and ligatures at the moving boundary.
            menu.drawTextWindow(line, x + name.litStart(), y, name.litWidth(), name.litStart(),
                    1f, GOLD[0], GOLD[1], GOLD[2], 1f);
        }
    }

    private static void drawCount(PixelFont font, CreditsFlight flight) {
        String count = UiMessages.text("credits.count", Map.of("count", flight.stashed(), "total", flight.total()));
        int width = tagWidth(count);
        int left = (flight.width() - width) / 2;
        tag(font, left, 5, count, flight.hyper() ? GOLD : CYAN);
        int y = 7 + compactLineHeight();
        fill(font, left, y, width, 2, EDGE);
        fill(font, left, y, width * flight.stashed() / flight.total(), 2, GOLD);
    }

    private void drawShowcase(PixelFont font, CreditsFlight flight) {
        int width = flight.width();
        int middle = (CREDITS_SHOWCASE_TOP + FOOTER_Y) / 2;
        fill(font, 0, CREDITS_SHOWCASE_TOP, width, FOOTER_Y - CREDITS_SHOWCASE_TOP, NAVY, .93f);
        fill(font, 0, CREDITS_SHOWCASE_TOP, width, 1, EDGE);
        if (flight.showing() < 0) {
            String text = UiMessages.text(flight.hyper() ? "credits.thanks" : "credits.hint");
            String shown = MenuStyle.pageText(text, width - 16, MenuStyle.COMPACT, (int) flight.tick());
            compact(font, shown, (width - compactWidth(shown)) / 2,
                    middle - compactLineHeight() / 2 + compactMetrics().above(), flight.hyper() ? GOLD : TEXT);
            return;
        }
        ShapedLine line = lines.get(flight.showing());
        String role = HubCredits.ROSTER.get(flight.showing()).role();
        int top = middle - (line.metrics().lineHeight() + 4 + compactLineHeight()) / 2;
        label(font, line.text(), (width - line.width()) / 2 - flight.slide(), top + line.above(), GOLD);
        compact(font, role, (width - compactWidth(role)) / 2 - flight.slide(),
                top + line.metrics().lineHeight() + 4 + compactMetrics().above(), TEXT);
    }

    enum Action { NONE, DASH, READ, BACK }

    static List<Hint> hints(InputHandler input, int width, boolean touch) {
        var read = hint(detailsKey(input), UiMessages.text("credits.read"));
        if (touch) return List.of(read);
        var move = hint(input == null ? "Arrows" : MenuInput.directionLabel(input), UiMessages.text("hub.ui.move"));
        var dash = hint(confirmKey(input), UiMessages.text("credits.dash"));
        var back = hint(backKey(input), UiMessages.text("hub.ui.back_caps"));
        var all = List.of(move, dash, read, back);
        if (hintsWidth(all) <= width - 14) return all;
        var actions = List.of(dash, read, back);
        // MenuChrome pins the final hint when longer translations require paging.
        return hintsWidth(actions) <= width - 14 ? actions : List.of(dash, back, read);
    }

    static Action click(InputHandler input, CreditsFlight flight, MasterTitlePointer pointer) {
        if (pointer == null || !pointer.click()) return Action.NONE;
        List<Hint> hints = hints(input, flight.width(), false);
        for (var target : footerLayout(flight.width(), null, hints, (int) flight.tick()).targets()) {
            if (!target.contains(pointer)) continue;
            String key = target.hint().key();
            if (key.equals(detailsKey(input))) return Action.READ;
            if (key.equals(backKey(input))) return Action.BACK;
            if (key.equals(confirmKey(input))) return Action.DASH;
        }
        return Action.NONE;
    }
}
