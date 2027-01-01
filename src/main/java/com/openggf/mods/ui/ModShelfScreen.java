package com.openggf.mods.ui;

import com.openggf.game.MenuChrome;
import com.openggf.graphics.PixelFont;
import com.openggf.mods.marketplace.ModShelf;
import com.openggf.mods.ui.DiscoverShelfView.Header;
import com.openggf.mods.ui.DiscoverShelfView.Row;
import com.openggf.mods.ui.ModDiscoverScreen.Category;
import com.openggf.mods.ui.ModDiscoverScreen.Listing;
import com.openggf.mods.ui.ModManagerScreen.MenuInput;
import com.openggf.platform.image.PixelImage;

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static com.openggf.game.MenuChrome.*;
import static com.openggf.i18n.UiMessages.text;
import static com.openggf.mods.ui.ModManagerScreen.over;

/** Discover tab over one immutable marketplace snapshot. Installed stays with the manager's draft and order. */
final class ModShelfScreen implements AutoCloseable {
    enum Result { NONE, DETAILS, INSTALLED, CLOSE }

    /** The marketplace cannot supply a manager index or claim a built-in lesson by matching its ID. */
    record Item(Listing local, ModShelf.Entry entry) {
        String id() { return local != null ? local.manifest().id() : entry.id(); }
        String name() { return local != null ? local.manifest().name() : entry.name(); }
        String game() { return local != null ? local.manifest().baseGame() : entry.baseGame(); }
        /** Only the game's own copy of a mod, or one from our signed list, may use the cover we ship for its ID. */
        ShelfCover.Art cover() {
            if (local != null) return local.row().badges().contains("BUNDLED") ? new ShelfCover.Art(id(), null) : null;
            return new ShelfCover.Art(entry.source() == ModShelf.Source.OPENGGF ? id() : null, entry.cover());
        }

        private Category category() {
            if (local != null) return local.category();
            if (entry.source() == ModShelf.Source.OPENGGF) {
                Category known = Listing.genre(id());
                if (known != Category.OTHER) return known;
            }
            return switch (entry.kind()) {
                case GAME -> Category.ARCADE;
                case MUSIC -> Category.MUSIC;
                case CHALLENGE -> Category.CHALLENGES;
                case CHARACTER -> Category.CHARACTERS;
                default -> Category.OTHER;
            };
        }

        Row row(boolean enabled, ModShelf.Snapshot snapshot, Map<String, Boolean> games) {
            Category category = category();
            String genre = local != null ? category.label() : switch (entry.kind()) {
                case CAMPAIGN -> text("menu.mods.discover.levels");
                case RESKIN -> text("menu.mods.discover.look");
                default -> category.label();
            };
            var authors = local != null ? local.manifest().authors() : entry.authors();
            String credit = authors.isEmpty() ? "" : text("menu.mods.catalogue.credit",
                    Map.of("authors", String.join(", ", authors)));
            String summary = local != null ? local.manifest().description() : entry.summary();
            String label;
            float[] tone = AMBER;
            if (local != null) {
                if (local.row().badges().contains("BLOCKED") || local.row().badges().contains("PLAY BLOCKED"))
                    label = text("menu.mods.ui.blocked_caps");
                else if (Boolean.FALSE.equals(local.cartridge(games))) label = needs(game());
                else {
                    label = text("menu.mods.discover.builtin");
                    tone = CYAN;
                }
            } else {
                // An update that can't be fetched now doesn't stop the copy already here.
                var feed = snapshot.feed(entry.source());
                boolean playable = entry.state() == ModShelf.State.UPDATE_AVAILABLE && !feed.usable();
                label = switch (entry.state()) {
                    case INSTALLED -> text(enabled ? "launch.ui.on" : "menu.mods.catalogue.installed");
                    case AVAILABLE, UPDATE_AVAILABLE -> {
                        if (playable) yield text(enabled ? "launch.ui.on" : "menu.mods.catalogue.installed");
                        if (feed.expired()) yield text("menu.mods.catalogue.expired");
                        if (feed.offline()) yield text("menu.mods.catalogue.offline");
                        yield text(entry.installed() == null ? "menu.mods.discover.get" : "menu.mods.catalogue.update");
                    }
                    case WAITING_FOR_UPDATE -> text("menu.mods.discover.waiting");
                    case NEEDS_GAME -> needs(entry.needs());
                    case NEEDS_MOD -> text("menu.mods.catalogue.needs", Map.of("game", entry.needs()));
                    case NOT_ON_THIS_DEVICE -> text("menu.mods.discover.device");
                    case NEEDS_NEWER_ENGINE -> text("menu.mods.discover.newer");
                    case ID_CONFLICT -> text("menu.mods.catalogue.conflict");
                    case WITHDRAWN -> text("menu.mods.catalogue.withdrawn");
                };
                if (entry.state() == ModShelf.State.INSTALLED || playable) tone = GREEN;
                if (entry.state() == ModShelf.State.AVAILABLE && feed.usable()) tone = CYAN;
                if (entry.state() == ModShelf.State.WITHDRAWN) tone = RED;
            }
            return new Row(game(), name(), genre, label, tone, credit, summary, category.icon);
        }

        private static String needs(String game) {
            return text("menu.mods.catalogue.needs", Map.of("game", gameBadgeText(game)));
        }
    }

    private final ModShelf.Snapshot snapshot;
    private final List<Item> items;
    private final Set<String> enabled;
    private final int installedCount;
    private int index, first;
    private final ShelfCover loader = new ShelfCover();
    private PixelImage picture;

    ModShelfScreen(List<Listing> builtIns, ModShelf.Snapshot snapshot, Set<String> enabled,
                   int installedCount, String lastId) {
        this.snapshot = snapshot;
        this.enabled = Set.copyOf(enabled);
        this.installedCount = installedCount;
        var local = builtIns.stream().map(row -> row.manifest().id()).collect(Collectors.toSet());
        var updates = snapshot.entries().stream().filter(ModShelfScreen::updatesBuiltIn).map(ModShelf.Entry::id).collect(Collectors.toSet());
        var combined = new ArrayList<Item>();
        for (var item : builtIns) if (!updates.contains(item.manifest().id())) combined.add(new Item(item, null));
        for (var entry : snapshot.entries()) {
            if (!local.contains(entry.id()) || updates.contains(entry.id())) combined.add(new Item(null, entry));
        }
        combined.sort(Comparator.comparing(Item::name, String.CASE_INSENSITIVE_ORDER).thenComparing(Item::id));
        items = List.copyOf(combined);
        boolean found = false;
        for (int i = 0; i < items.size(); i++) {
            Item item = items.get(i);
            if (item.id().equals(lastId)) { index = i; break; }
            if (!found && item.entry() != null && item.entry().state() == ModShelf.State.AVAILABLE) {
                index = i;
                found = true;
            }
        }
    }

    /** A built-in mod describes itself until the marketplace has a newer version of it. */
    static boolean updatesBuiltIn(ModShelf.Entry entry) {
        return entry.usesBuiltIn() && entry.state() == ModShelf.State.UPDATE_AVAILABLE;
    }

    Item selected() { return items.isEmpty() ? null : items.get(index); }

    private void scroll(int visible) {
        first = Math.clamp(first, Math.max(0, index - visible + 1), Math.min(index, Math.max(0, items.size() - visible)));
    }

    Result update(MenuInput input, boolean touch, int dx, int dy, boolean accept, boolean back) {
        if (back) return Result.CLOSE;
        int x = input.pointerX(), y = input.pointerY();
        boolean click = input.pointerClick();
        if (dx != 0 || input.horizontalSwipe() != 0 || DiscoverShelfView.target(input, installedCount) == DiscoverShelfView.Target.INSTALLED) return Result.INSTALLED;
        if (items.isEmpty()) return Result.NONE;
        var view = new DiscoverShelfView(touch);
        scroll(view.visible());
        if (input.wheel() != 0) dy = -input.wheel();
        int old = index;
        if (dy != 0) index = Math.clamp(index + dy, 0, items.size() - 1);
        else if ((click || input.pointerMoved()) && over(x, y, 8, 109, 304,
                Math.min(view.visible(), items.size() - first) * view.stride())) {
            index = first + (y - 109) / view.stride();
            accept |= click;
        }
        if (old != index) resetCover();
        scroll(view.visible());
        return accept || click && over(x, y, 8, 35, 304, 70) ? Result.DETAILS : Result.NONE;
    }

    /** Called on a frame tick. Only the worker touches the marketplace. A missing or failed cover keeps the icon. */
    PixelImage cover(ModShelf market) { return cover(market, false); }

    PixelImage cover(ModShelf market, boolean installed) {
        var next = selected() == null ? null : selected().cover();
        return picture = loader.read(market, next, installed);
    }

    @Override public void close() { resetCover(); }

    private void resetCover() {
        loader.close();
        picture = null;
    }

    void feature(PixelFont font, Map<String, Boolean> games, int ticks) {
        Item item = selected();
        DiscoverShelfView.feature(font, item.row(enabled.contains(item.id()), snapshot, games), picture != null, "", ticks);
    }

    void render(PixelFont font, boolean touch, MenuInput input, Map<String, Boolean> games, int ticks) {
        var view = new DiscoverShelfView(touch);
        scroll(view.visible());
        var header = header(snapshot, games, installedCount, false);
        var hints = DiscoverShelfView.hints(input, items.size(), items.isEmpty() ? null : text("menu.mods.merge.details"));
        var rows = new AbstractList<Row>() {
            @Override public Row get(int i) {
                Item item = items.get(i);
                return item.row(enabled.contains(item.id()), snapshot, games);
            }
            @Override public int size() { return items.size(); }
        };
        var feed = selected() == null || selected().entry() == null ? null : snapshot.feed(selected().entry().source());
        String notice = problem(feed != null ? feed : failedFeed(snapshot));
        if (!notice.isEmpty()) notice += " " + text("hub.ui.more_caps") + " → " + text("menu.mods.catalogue.refresh");
        view.render(font, header, false, rows, index, first, picture != null, notice, text("menu.mods.discover.empty"),
                hints, input.controller(), ticks);
    }

    static ModShelf.Feed failedFeed(ModShelf.Snapshot snapshot) {
        for (var source : ModShelf.Source.values()) {
            var feed = snapshot.feed(source);
            if (!feed.usable() && feed.check() != ModShelf.Check.UNCHECKED) return feed;
        }
        return null;
    }

    static String problem(ModShelf.Feed feed) {
        if (feed == null) return "";
        return switch (feed.check()) {
            case CONNECTION -> text("menu.mods.catalogue.noFeed");
            case TIMEOUT -> text("menu.mods.catalogue.timeout");
            case TLS -> text("menu.mods.catalogue.secure");
            case REFUSED -> text("menu.mods.catalogue.refused");
            case STORAGE -> text("menu.mods.catalogue.inaccessible");
            case BUSY -> text("menu.mods.catalogue.inUse");
            case EXPIRED -> text("menu.mods.catalogue.checkClock");
            case UNCHECKED, ONLINE -> feed.expired() ? text("menu.mods.catalogue.checkClock") : "";
        };
    }

    /** Installed reads the saved list without going online, so it can't say whether the player is offline. */
    static Header header(ModShelf.Snapshot snapshot, Map<String, Boolean> games, int installedCount, boolean installed) {
        boolean current = installed || !snapshot.offline() && !snapshot.expired();
        var found = games.entrySet().stream().filter(Map.Entry::getValue).map(Map.Entry::getKey)
                .sorted().map(MenuChrome::gameBadgeText).toList();
        var labels = new ArrayList<String>();
        if (found.size() == 1) labels.add(text("menu.mods.discover.rom_found", Map.of("game", found.getFirst())));
        labels.add(String.join(" · ", found));
        labels.add(String.join(" ", found));
        String banner = !current ? text(snapshot.expired() ? "menu.mods.catalogue.expired" : "menu.mods.catalogue.offline")
                : found.isEmpty() ? text("menu.mods.catalogue.missing")
                : DiscoverShelfView.fitting(installedCount, labels);
        return new Header(text("launch.item.mods"), installedCount, banner, current);
    }
}
