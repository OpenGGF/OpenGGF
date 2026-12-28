package com.openggf.mods.ui;

import com.openggf.game.MenuStyle;
import com.openggf.graphics.PixelFont;
import com.openggf.i18n.UiMessages;
import java.util.List;
import static com.openggf.game.MenuChrome.*;

/** Native-grid Discover page. The host draws the verified cover texture after the text batch. */
final class DiscoverShelfView {
    record Row(String game, String name, String genre, String state, float[] tone,
                      String credit, String description, Icon fallback) {}
    record Header(String title, int installedCount, String found, boolean online) {}
    static final int COVER_X = 13, COVER_Y = 40, COVER_W = 104, COVER_H = 60;
    private final boolean touch;
    DiscoverShelfView(boolean touch) { this.touch = touch; }
    int stride() { return Math.max(touch ? 31 : 23, compactLineHeight() + 8); }
    int visible() { return Math.max(1, 94 / stride()); }

    /** Both tabs must offer an exit even when a row has its own primary action. */
    static List<Hint> hints(ModManagerScreen.MenuInput input, int size, String action) {
        var hints = new java.util.ArrayList<Hint>();
        if (size > 1) hints.add(new Hint(input.verticalKey(), UiMessages.text("menu.mods.merge.choose")));
        hints.add(new Hint(input.horizontalKey(), UiMessages.text("hub.ui.tab_caps")));
        if (action != null) hints.add(new Hint(input.confirmLabel(), action));
        hints.add(new Hint(input.detailsLabel(), UiMessages.text("hub.ui.more_caps")));
        hints.add(new Hint(input.backLabel(), UiMessages.text("menu.mods.merge.back")));
        return hints;
    }

    enum Target { NONE, DISCOVER, INSTALLED, MORE }

    /** Use the very same widths for the translated captions and the touch regions. */
    private record Tabs(String discover, String installed, int installedX, int end) {
        static Tabs measure(int count) {
            String discover = UiMessages.text("menu.mods.discover.title");
            String installed = UiMessages.text("menu.mods.catalogue.installed") + " " + count;
            int width = Math.max(69, compactWidth(installed) + 6);
            int x = Math.max(64 + compactWidth(discover) + 6, 202 - width);
            return new Tabs(discover, installed, x, x + width);
        }
    }

    private static int room(Tabs tabs) { return 297 - tabs.end(); }

    /** The first label which fits beside the tabs, so it is never split. The last must always fit. */
    static String fitting(int count, List<String> labels) {
        int room = room(Tabs.measure(count));
        return labels.stream().filter(label -> compactWidth(label) <= room).findFirst().orElse(labels.getLast());
    }

    static Target target(ModManagerScreen.MenuInput input, int count) {
        int x = input.pointerX();
        if (!input.pointerClick() || !ModManagerScreen.over(x, input.pointerY(), 60, 1, 257, 26)) return Target.NONE;
        var tabs = Tabs.measure(count);
        if (x < tabs.installedX() - 2) return Target.DISCOVER;
        return x < tabs.end() + 2 ? Target.INSTALLED : Target.MORE;
    }

    private static void tab(PixelFont f, int x, int width, String label, boolean selected) {
        if (selected) {
            fill(f, x, 4, width, 20, NAVY);
            fill(f, x + 2, 23, width - 4, 1, CYAN);
        }
        compact(f, label, x + (width + 1 - compactWidth(label)) / 2, 10, selected ? WHITE : MUTED);
    }

    void render(PixelFont f, Header header, boolean installed, List<Row> rows, int index,
                       int first, boolean cover, String notice, String empty, List<Hint> hints, boolean controller, int ticks) {
        header(f, header, installed, ticks);
        body(f, installed, rows, index, first, cover, notice, empty, hints, controller, ticks);
    }

    static void header(PixelFont f, Header header, boolean installed, int ticks) {
        page(f, 320, MenuStyle.pageText(header.title(), 48, 1, ticks), null, null);
        var tabs = Tabs.measure(header.installedCount());
        tab(f, 60, tabs.installedX() - 64, tabs.discover(), !installed);
        tab(f, tabs.installedX(), tabs.end() - tabs.installedX(), tabs.installed(), installed);
        String found = MenuStyle.pageText(header.found(), room(tabs), MenuStyle.COMPACT, ticks);
        float[] colour = header.online() ? CYAN : AMBER;
        int left = 312 - compactWidth(found);
        icon(f, header.online() ? Icon.CARTRIDGE : Icon.FOLDER, left - 11, 10, colour);
        compact(f, found, left, 10, colour);

    }

    private void body(PixelFont f, boolean installed, List<Row> rows, int index, int first,
                      boolean cover, String notice, String empty, List<Hint> hints, boolean controller, int ticks) {
        if (rows.isEmpty()) {
            icon(f, Icon.FOLDER, 146, 66, CYAN, 1, 4);
            int y = centred(f, empty, 114, TEXT);
            centred(f, notice, y + 4, AMBER);
            footer(f, 320, null, hints, controller, ticks);
            return;
        }
        feature(f, rows.get(index), cover, notice, ticks);
        for (int i = first; i < Math.min(first + visible(), rows.size()); i++) {
            Row row = rows.get(i);
            int top = 111 + (i - first) * stride();
            int height = stride() - 4;
            boolean selected = index == i;
            if (selected) focus(f, 10, top, 300, height, ticks);
            else {
                fill(f, 9, top, 302, height + 1, NAVY);
                fill(f, 9, top + height, 302, 1, EDGE, .6f);
            }
            int textY = top + (height - compactLineHeight() + 1) / 2;
            int baseline = textY + compactMetrics().above();
            String game = "any".equals(row.game()) ? UiMessages.text("menu.mods.discover.any") : row.game();
            int nameX = 21 + gameBadge(f, 15, textY - 1, game, 27);
            compact(f, shortened(row.name(), 148 - nameX), nameX, baseline, selected ? WHITE : TEXT);
            String state = MenuStyle.pageText(row.state(), 85, MenuStyle.COMPACT, ticks);
            int stateX = 304 - tagWidth(state);
            compact(f, MenuStyle.pageText(row.genre(), stateX - 158, MenuStyle.COMPACT, ticks),
                    153, baseline, selected ? TEXT : MUTED);
            tag(f, stateX, textY - 1, state, row.tone());
        }
        int noteY = 116 + (rows.size() - first) * stride();
        if (installed && noteY + compactLineHeight() < FOOTER_Y - 2) {
            String note = UiMessages.text("menu.mods.discover.alongside");
            if (compactWidth(note) <= 298) compact(f, note, 11, noteY, MUTED);
        }
        scrollbar(f, 314, 110, 91, first, visible(), rows.size());
        footer(f, 320, null, hints, controller, ticks);
    }

    private static int centred(PixelFont f, String message, int y, float[] colour) {
        for (String line : MenuStyle.wrap(message, 294, MenuStyle.COMPACT)) {
            compact(f, line, (320 - compactWidth(line)) / 2, y, colour);
            y += pitch();
        }
        return y;
    }

    static int pitch() { return Math.max(10, compactLineHeight()); }

    private static int creditY() { return 41 + Math.max(14, labelLineHeight() + 1); }

    /** Where a notice stands on the card, whole: under the mod's name, or in its place when a tall script needs the line. */
    record Notice(int y, List<String> lines, boolean whole) {
        static Notice of(String message) {
            var lines = MenuStyle.wrap(message, 170, MenuStyle.COMPACT);
            int y = lines.size() > room(creditY()) ? 41 : creditY();
            int room = room(y);
            if (lines.size() <= room) return new Notice(y, lines, true);
            // Only a refusal or failure with its own long reason. More > Notices has all of it.
            var shown = new java.util.ArrayList<>(lines.subList(0, room));
            shown.add(withEllipsis(shown.removeLast(), 170));
            return new Notice(y, shown, false);
        }

        private static int room(int y) { return (103 - y) / pitch(); }
    }

    static void feature(PixelFont f, Row current, boolean cover, String message, int ticks) {
        fill(f, 8, 35, 304, 70, NAVY);
        outline(f, 8, 35, 304, 70, EDGE, 1, 1);
        outline(f, 12, 39, 106, 62, EDGE, 1, 1);
        if (!cover) {
            fill(f, COVER_X, COVER_Y, COVER_W, COVER_H, HEAD);
            icon(f, current.fallback(), 51, 56, CYAN, 1, 4);
        }
        var notice = message.isBlank() ? null : Notice.of(message);
        int creditY = creditY();
        if (notice != null && notice.y() < creditY) creditY = notice.y();
        else if (labelWidth(current.name()) <= 181) label(f, current.name(), 124, 41, WHITE);
        else compact(f, shortened(current.name(), 181), 124, 41, WHITE);
        int pitch = pitch();
        int y = creditY + Math.max(13, compactLineHeight() + 1);
        if (notice == null) compact(f, MenuStyle.pageText(current.credit(), 181, MenuStyle.COMPACT, ticks), 124, creditY, CYAN);
        else {
            icon(f, Icon.WARNING, 124, creditY, AMBER);
            for (String line : notice.lines()) {
                compact(f, line, 135, creditY, AMBER);
                creditY += pitch;
            }
            y = creditY + 3;
        }
        var lines = MenuStyle.wrap(current.description(), 181, MenuStyle.COMPACT);
        int count = Math.min(3, (102 - y) / pitch);
        if (count <= 0 || lines.isEmpty()) return;
        for (int i = 0; i < Math.min(count, lines.size()); i++) {
            String line = lines.get(i);
            if (i == count - 1 && lines.size() > count) line = withEllipsis(line, 181);
            compact(f, line, 124, y + i * pitch, TEXT);
        }
    }

    static String shortened(String name, int width) {
        return compactWidth(name) <= width ? name : withEllipsis(name, width);
    }

    static String withEllipsis(String value, int width) {
        int room = width - compactWidth("…");
        int end = MenuStyle.fittingPrefix(value, room, MenuStyle.COMPACT);
        if (end < value.length() && !Character.isWhitespace(value.charAt(end))) {
            int space = value.lastIndexOf(' ', end);
            if (space > 0) end = space;
        }
        while (end > 0) {
            int last = value.codePointBefore(end);
            if (!Character.isWhitespace(last) && Character.getType(last) != Character.OTHER_PUNCTUATION) break;
            end -= Character.charCount(last);
        }
        return value.substring(0, end) + "…";
    }
}
