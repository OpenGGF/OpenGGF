package com.openggf.game.coop;

import com.openggf.control.CoopDevices;
import com.openggf.game.GameId;
import com.openggf.game.MenuStyle;
import com.openggf.graphics.PixelFont;
import com.openggf.i18n.UiMessages;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;

import static com.openggf.control.CoopDevices.*;
import static com.openggf.game.MenuChrome.*;

/** P1 browses one row per zone. The lobby keeps its committed choice until confirmation. */
public final class CoopStartPicker {
    /** Owned by the running application. No paths, names or preferences are written. */
    public static final class Memory {
        private final EnumMap<GameId, CoopSession.Start> last = new EnumMap<>(GameId.class);

        int index(GameId game, List<CoopStartChoice> choices) {
            var previous = last.get(game);
            for (int i = 0; i < choices.size(); i++) if (choices.get(i).start().equals(previous)) return i;
            return 0;
        }

        void remember(CoopStartChoice choice) { last.put(choice.game(), choice.start()); }
    }

    private final List<List<CoopStartChoice>> groups;
    private final int[] positions;
    private int row;
    private int moved = -1;

    CoopStartPicker(List<CoopStartChoice> choices, CoopStartChoice selected) {
        var zones = new LinkedHashMap<Integer, List<CoopStartChoice>>();
        var own = new ArrayList<CoopStartChoice>();
        for (var choice : choices) {
            if (choice.contentDigest() != null) own.add(choice);
            else zones.computeIfAbsent(choice.zone(), ignored -> new ArrayList<>()).add(choice);
        }
        groups = new ArrayList<>();
        if (!own.isEmpty()) groups.add(own);
        groups.addAll(zones.values());
        positions = new int[groups.size()];
        for (int i = 0; i < groups.size(); i++) {
            int index = groups.get(i).indexOf(selected);
            if (index >= 0) {
                row = i;
                positions[i] = index;
            }
        }
    }

    CoopStartChoice current() { return groups.get(row).get(positions[row]); }

    void move(int edge) {
        if ((edge & (UP | DOWN)) != 0)
            row = Math.floorMod(row + ((edge & UP) == 0 ? 1 : -1), groups.size());
        else if ((edge & (LEFT | RIGHT)) != 0)
            positions[row] = Math.floorMod(positions[row] + ((edge & LEFT) == 0 ? 1 : -1), groups.get(row).size());
        if ((edge & (LEFT | RIGHT | UP | DOWN)) != 0) moved = -1;
    }

    void draw(PixelFont font, int width, int frame, String title, CoopDevices input) {
        if (moved < 0) moved = frame;
        background(font, width);
        header(font, width, UiMessages.text("coop.pick.title"), title);
        int w = Math.min(width - 20, 440), x = (width - w) / 2;
        int pitch = Math.max(19, compactLineHeight() + 9);
        int visible = Math.min(148 / pitch, groups.size());
        int top = Math.clamp(row - visible / 2, 0, groups.size() - visible);
        int body = w - 8;
        for (int i = top; i < top + visible; i++) {
            var group = groups.get(i);
            var choice = group.get(positions[i]);
            boolean local = choice.contentDigest() != null;
            int y = 33 + (i - top) * pitch;
            if (i == row) focus(font, x, y, body, pitch - 2, frame);
            else panel(font, x, y, body, pitch - 2);
            int sy = MenuStyle.textY(y, pitch - 2, MenuStyle.COMPACT);
            int left = x + 6;
            if (local) left += tag(font, left, sy - 1, UiMessages.text("coop.pick.mine"), GREEN) + 5;
            int right = x + body - 6;
            if (group.size() > 1) {
                String count = (positions[i] + 1) + " / " + group.size();
                int begin = right - compactWidth(count) - 13;
                var colour = i == row ? GOLD : CYAN;
                icon(font, Icon.LEFT, begin - 13, sy, colour);
                compact(font, count, begin, sy, colour);
                icon(font, Icon.RIGHT, right - 8, sy, colour);
                right = begin - 20;
            }
            String text = MenuStyle.marquee(choice.label(), right - left, MenuStyle.COMPACT,
                    i == row ? (frame - moved) / 6 : 0);
            compact(font, text, left, sy, i == row ? WHITE : TEXT);
        }
        scrollbar(font, x + w - 3, 33, visible * pitch - 2, top, visible, groups.size());
        String help = current().contentDigest() == null ? UiMessages.text("coop.pick.help")
                : UiMessages.text("coop.pick.local");
        compact(font, MenuStyle.marquee(help, w, MenuStyle.COMPACT, (frame - moved) / 6), x, 187, MUTED);
        var hints = new ArrayList<com.openggf.game.MenuChrome.Hint>();
        hints.add(hint(ARROWS_UD, UiMessages.text("coop.pick.zone")));
        if (groups.get(row).size() > 1) hints.add(leftRight(current().contentDigest() == null
                ? UiMessages.text("coop.pick.act") : UiMessages.text("coop.pick.level")));
        hints.add(hint(input.confirm(), UiMessages.text("coop.pick.choose")));
        hints.add(hint(input.back(), UiMessages.text("coop.back")));
        footer(font, width, "", hints, input.style() != null, frame);
    }
}
