// Copyright (C) 2026 OpenGGF contributors. GPL-2.0-or-later, see LICENSE.
package willitrun.host;

import com.openggf.control.ButtonPrompts.Button;
import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import com.openggf.mods.ui.MenuTheme;
import com.openggf.mods.ui.NameFont;
import com.openggf.mods.ui.SceneMenuChrome;
import com.openggf.mods.ui.SceneMenuChrome.Hint;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Draws the pages before the game, in the look of OpenGGF's menus. */
final class Pages {
    private static final int LEFT = MenuTheme.MARGIN + 4, ROW = 26, CAP_GAP = 3;
    /** Rows of the list of games that fit on the page. */
    private static final int ROWS = (MenuTheme.FOOTER_Y - MenuTheme.BODY_TOP) / ROW;

    private final ModMessages messages;
    private final MenuKeys keys;

    Pages(ModMessages messages, MenuKeys keys) {
        this.messages = messages;
        this.keys = keys;
    }

    private void footer(SceneCanvas c, String accept, String back) {
        List<Hint> hints = new ArrayList<>();
        if (accept != null && !keys.acceptName.isEmpty()) hints.add(SceneMenuChrome.hint(keys.acceptName, messages.text(accept)));
        if (!keys.backName.isEmpty()) hints.add(SceneMenuChrome.hint(keys.backName, messages.text(back)));
        SceneMenuChrome.footer(c, hints);
    }

    private static int textWidth(SceneCanvas c) { return Math.min(c.width() - 2 * LEFT, 420); }

    /** Arabic, Hindi, Thai and others need shaping, which only the canvas does, and more height. */
    private static boolean tall(SceneCanvas c, String text) { return c.textHeight(text) > 16; }

    void noWad(SceneCanvas c, WadFinder finder) {
        SceneMenuChrome.page(c, messages.text("nowad.title"));
        int width = textWidth(c), y = MenuTheme.BODY_TOP;
        String what = messages.text("nowad.what");
        // The narrowest screen has no room for it in the tallest scripts.
        if (c.width() >= 400 || !tall(c, what)) y = SceneMenuChrome.paragraph(c, what, LEFT, y, width, MenuTheme.TEXT) + 4;
        y = SceneMenuChrome.paragraph(c, messages.text("nowad.where"), LEFT, y, width, MenuTheme.TEXT);
        y = SceneMenuChrome.paragraph(c, breakable(finder.working().toString()), LEFT, y, width, MenuTheme.CYAN) + 2;
        y = SceneMenuChrome.paragraph(c, String.join("   ", WadFinder.names()), LEFT, y, width, MenuTheme.GOLD) + 4;
        SceneMenuChrome.notice(c, SceneMenuChrome.Tone.INFO, messages.text("nowad.free", Map.of("site", "freedoom.github.io")),
                LEFT, y, width);
        footer(c, "action.again", "action.back");
    }

    /** Lets a long path wrap after its separators. */
    private static String breakable(String path) {
        StringBuilder text = new StringBuilder();
        for (String word : path.split("(?<=[/\\\\])")) {
            int line = text.length() - (text.lastIndexOf("\n") + 1);
            if (line + word.length() > 44 && line > 0) text.append('\n');
            text.append(word);
        }
        return text.toString();
    }

    void choose(SceneCanvas c, List<WadFinder.Found> wads, int cursor) {
        SceneMenuChrome.page(c, messages.text("choose.title"));
        int width = c.width() - 2 * LEFT, first = Math.clamp(cursor - ROWS / 2, 0, Math.max(0, wads.size() - ROWS));
        for (int i = first; i < Math.min(wads.size(), first + ROWS); i++) {
            WadFinder.Found wad = wads.get(i);
            int y = MenuTheme.BODY_TOP + 1 + (i - first) * ROW;
            if (i == cursor) SceneMenuChrome.focus(c, LEFT - 4, y - 1, width + 8, ROW - 3);
            NameFont.draw(c, wad.title(), LEFT, y - 2, i == cursor ? MenuTheme.GOLD : MenuTheme.TEXT);
            NameFont.draw(c, tail(wad.path().toString(), width), LEFT, y + 9, i == cursor ? MenuTheme.TEXT : MenuTheme.DIM);
        }
        footer(c, "action.choose", "action.back");
    }

    /** A path too long for its line keeps its end, which tells two apart. */
    private static String tail(String path, int width) {
        int from = 0;
        while (from < path.length() && NameFont.width((from > 0 ? "..." : "") + path.substring(from)) > width) from++;
        return from == 0 ? path : "..." + path.substring(from);
    }

    void controls(SceneContext ctx, SceneCanvas c, String game) {
        SceneMenuChrome.page(c, game);
        String[] rows = {"controls.move", "controls.turn", "controls.fire", "controls.use", "controls.run", "controls.weapon",
                "controls.map", "controls.menu"};
        int labels = 0;
        boolean tall = false;
        for (String row : rows) tall |= tall(c, messages.text(row));
        for (String row : rows) labels = Math.max(labels, tall ? c.textWidth(messages.text(row)) : NameFont.width(messages.text(row)));
        int x = LEFT + Math.min(labels, c.width() / 3) + 10, y = MenuTheme.BODY_TOP + 3;
        for (String row : rows) {
            String label = messages.text(row);
            if (tall) c.text(label, LEFT, y + (11 - c.textHeight(label)) / 2, MenuTheme.MUTED);
            else NameFont.draw(c, NameFont.fit(label, x - LEFT - 6), LEFT, y - 2, MenuTheme.MUTED);
            caps(c, keys.pad ? padCaps(ctx, row) : keyCaps(row), x, y);
            y += tall ? 15 : 17;
        }
        String tip = keys.pad ? messages.text("controls.sidestep", Map.of("button", MenuKeys.name(ctx, Button.C)))
                : messages.text("controls.hold");
        SceneMenuChrome.notice(c, SceneMenuChrome.Tone.INFO, tip, LEFT, y + 1, c.width() - 2 * LEFT);
        footer(c, "action.play", "action.back");
    }

    /** Key caps left to right; "/" stands between two ways to do the same. */
    private static void caps(SceneCanvas c, String[] caps, int x, int y) {
        for (String cap : caps) {
            if (cap.equals("/") || cap.equals("+")) {
                NameFont.draw(c, cap, x + 1, y - 2, MenuTheme.DIM);
                x += 1 + NameFont.width(cap) + CAP_GAP;
            } else {
                x += SceneMenuChrome.cap(c, x, y, cap) + CAP_GAP;
            }
        }
    }

    private String[] keyCaps(String row) {
        return switch (row) {
            case "controls.move" -> new String[] {"W", "A", "S", "D", "/", "Up", "Down"};
            case "controls.turn" -> new String[] {"Left", "Right"};
            case "controls.fire" -> new String[] {"Ctrl", "/", messages.text("controls.mouse")};
            case "controls.use" -> new String[] {"E", "/", "Space"};
            case "controls.run" -> new String[] {"Shift"};
            case "controls.weapon" -> new String[] {"1", "2", "3", "4", "5", "6", "7"};
            case "controls.map" -> new String[] {"Tab"};
            default -> new String[] {"Escape"};
        };
    }

    private String[] padCaps(SceneContext ctx, String row) {
        String start = MenuKeys.name(ctx, Button.START), dpad = messages.text("controls.dpad"), stick = messages.text("controls.stick");
        return switch (row) {
            case "controls.move" -> new String[] {dpad, "/", "L " + stick};
            case "controls.turn" -> new String[] {dpad, "/", "R " + stick};
            case "controls.fire" -> new String[] {MenuKeys.name(ctx, Button.B), "/", "RT"};
            case "controls.use" -> new String[] {MenuKeys.name(ctx, Button.C)};
            case "controls.run" -> new String[] {MenuKeys.name(ctx, Button.A), "/", "LT"};
            case "controls.weapon" -> new String[] {start, "+", "Left", "Right", "/", "LB", "RB"};
            case "controls.map" -> new String[] {start, "+", "Up", "/", "Back"};
            default -> new String[] {start};
        };
    }

    void loading(SceneCanvas c, String game) {
        SceneMenuChrome.page(c, game);
        SceneMenuChrome.paragraph(c, messages.text("loading"), LEFT, MenuTheme.BODY_TOP, textWidth(c), MenuTheme.TEXT);
        SceneMenuChrome.footer(c, List.of());
    }

    /** {@code detail} is the exact reason, in English, for a bug report. */
    void failed(SceneCanvas c, String text, String detail) {
        SceneMenuChrome.page(c, messages.text("failed.title"));
        int y = SceneMenuChrome.notice(c, SceneMenuChrome.Tone.ERROR, text, LEFT, MenuTheme.BODY_TOP, textWidth(c)) + 6;
        SceneMenuChrome.paragraph(c, detail, LEFT, y, textWidth(c), MenuTheme.DIM);
        footer(c, null, "action.back");
    }
}
