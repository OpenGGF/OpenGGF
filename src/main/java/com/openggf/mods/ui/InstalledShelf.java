package com.openggf.mods.ui;

import com.openggf.game.MenuStyle;
import com.openggf.mods.marketplace.ModShelf;
import com.openggf.mods.ui.DiscoverShelfView.Row;
import com.openggf.mods.ui.ModManagerScreen.MenuInput;
import com.openggf.mods.ui.ModShelfScreen.Item;

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;

import static com.openggf.game.MenuChrome.*;
import static com.openggf.i18n.UiMessages.text;
import static com.openggf.mods.ui.ModManagerScreen.over;

/** Installed keeps draft order. Stored copies excluded from the launch catalog follow the editable rows. */
final class InstalledShelf {
    private final ModShelfSession session;
    private int first;

    InstalledShelf(ModShelfSession session) { this.session = session; }

    private void scroll(int index, int size, int visible) {
        first = Math.clamp(first, Math.max(0, index - visible + 1), Math.min(index, Math.max(0, size - visible)));
    }

    int hit(MenuInput input, int index, int size) {
        var view = new DiscoverShelfView(input.touch());
        scroll(index, size, view.visible());
        if (!over(input.pointerX(), input.pointerY(), 8, 109, 304,
                Math.min(view.visible(), size - first) * view.stride())) return -1;
        return first + (input.pointerY() - 109) / view.stride();
    }

    static Row row(Item item, boolean enabled, ModShelf.Snapshot snapshot, Map<String, Boolean> games) {
        Row source = item.row(enabled, snapshot, games);
        boolean ordinary = item.local() != null
                ? !Boolean.FALSE.equals(item.local().cartridge(games)) && !item.local().row().badges().contains("BLOCKED")
                    && !item.local().row().badges().contains("PLAY BLOCKED")
                : item.entry().state() == ModShelf.State.INSTALLED || item.entry().state() == ModShelf.State.UPDATE_AVAILABLE;
        String genre = item.local() != null && !item.local().manifest().audioOverrides().isEmpty()
                ? text("menu.mods.catalogue.music") : source.genre();
        return new Row(source.game(), source.name(), genre,
                ordinary ? text(enabled ? "launch.ui.on" : "launch.ui.off") : source.state(),
                ordinary ? enabled ? GREEN : MUTED : source.tone(), source.credit(), source.description(), source.fallback());
    }

    void render(MenuInput input, Map<String, Boolean> games, int ticks, int index, int size,
                IntFunction<Row> row, Item selected, String status, Boolean enabled) {
        var view = new DiscoverShelfView(input.touch());
        scroll(index, size, view.visible());
        var rows = new AbstractList<Row>() {
            @Override public Row get(int i) { return row.apply(i); }
            @Override public int size() { return size; }
        };
        var hints = new ArrayList<Hint>();
        if (size > 1) hints.add(new Hint(input.verticalKey(), text("menu.mods.merge.choose")));
        hints.add(new Hint(input.horizontalKey(), text("hub.ui.tab_caps")));
        hints.add(new Hint(input.confirmLabel(), size == 0 ? text("menu.mods.discover.title")
                : enabled == null ? text("menu.mods.merge.details")
                : text(enabled ? "menu.mods.discover.turn_off" : "menu.mods.discover.turn_on")));
        hints.add(new Hint(input.detailsLabel(), text("hub.ui.more_caps")));
        var header = ModShelfScreen.header(session.local(), games, size, true);
        view.render(session.font(), header, true, rows, index, first, session.installedPicture(selected),
                status, text("menu.mods.catalogue.start"), hints, input.controller(), ticks);
    }

    static int step() { return Math.max(22, compactLineHeight() + 9); }

    void more(MenuInput input, int ticks, int choice, List<String> labels, String budget, String status) {
        var font = session.font();
        page(font, 320, MenuStyle.pageText(text("hub.ui.more_caps"), 290, 1, ticks), null, null);
        var lines = status.isBlank() ? List.<String>of() : MenuStyle.wrap(status, 281, MenuStyle.COMPACT);
        int pitch = DiscoverShelfView.pitch(), room = 35 / pitch, y = 35;
        if (lines.size() < room) {
            compact(font, budget, 14, y, CYAN);
            y += pitch;
        }
        if (!lines.isEmpty()) icon(font, Icon.WARNING, 14, y, AMBER);
        for (int i = 0; i < Math.min(room, lines.size()); i++) {
            String line = i == room - 1 && lines.size() > room ? DiscoverShelfView.withEllipsis(lines.get(i), 281) : lines.get(i);
            compact(font, line, 25, y + i * pitch, AMBER);
        }
        for (int i = 0; i < labels.size(); i++) {
            button(font, 12, 72 + step() * i, 296, step() - 3,
                    MenuStyle.pageText(labels.get(i), 280, MenuStyle.COMPACT, ticks), choice == i, false, ticks);
        }
        footer(font, 320, null, List.of(new Hint(input.verticalKey(), text("menu.mods.merge.choose")),
                new Hint(input.confirmLabel(), text("menu.mods.merge.select")),
                new Hint(input.backLabel(), text("menu.mods.merge.back"))), input.controller(), ticks);
    }
}
