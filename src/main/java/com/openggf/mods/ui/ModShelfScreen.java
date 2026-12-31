package com.openggf.mods.ui;

import com.openggf.game.MenuChrome;
import com.openggf.graphics.PixelFont;
import com.openggf.i18n.UiMessages;
import com.openggf.mods.marketplace.ModShelf;
import com.openggf.mods.ui.DiscoverShelfView.Header;
import com.openggf.mods.ui.DiscoverShelfView.Row;
import com.openggf.mods.ui.DiscoverShelfView.SearchBar;
import com.openggf.mods.ui.DiscoverShelfView.SearchTarget;
import com.openggf.mods.ui.ModDiscoverScreen.Category;
import com.openggf.mods.ui.ModDiscoverScreen.Listing;
import com.openggf.mods.ui.ModManagerScreen.MenuInput;
import com.openggf.platform.image.PixelImage;

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static com.openggf.game.MenuChrome.*;
import static com.openggf.i18n.UiMessages.text;
import static com.openggf.mods.ui.ModManagerScreen.over;

/** Discover tab over one immutable marketplace snapshot. Installed stays with the manager's draft and order. */
final class ModShelfScreen implements AutoCloseable {
    enum Result { NONE, DETAILS, INSTALLED, CLOSE, SEARCH }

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

        String genre() {
            Category category = category();
            return local != null ? category.label() : switch (entry.kind()) {
                case CAMPAIGN -> text("menu.mods.discover.levels");
                case RESKIN -> text("menu.mods.discover.look");
                default -> category.label();
            };
        }

        List<String> authors() { return local != null ? local.manifest().authors() : entry.authors(); }
        String summary() { return local != null ? local.manifest().description() : entry.summary(); }

        Row row(boolean enabled, ModShelf.Snapshot snapshot, Map<String, Boolean> games) {
            Category category = category();
            String genre = genre();
            var authors = authors();
            String credit = authors.isEmpty() ? "" : text("menu.mods.catalogue.credit",
                    Map.of("authors", String.join(", ", authors)));
            String summary = summary();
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
    private final List<Item> all;
    private List<Item> items;
    private String query = "";
    private boolean searchFocused;
    private final Set<String> enabled;
    private final int installedCount;
    private int index, first;
    private final ShelfCover loader = new ShelfCover();
    private PixelImage picture;

    ModShelfScreen(List<Listing> builtIns, ModShelf.Snapshot snapshot, Set<String> enabled,
                   int installedCount, String lastId) {
        this(builtIns, snapshot, enabled, installedCount, lastId, "", false);
    }

    ModShelfScreen(List<Listing> builtIns, ModShelf.Snapshot snapshot, Set<String> enabled,
                   int installedCount, String lastId, String initialQuery, boolean initialSearchFocused) {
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
        all = List.copyOf(combined);
        query = initialQuery == null ? "" : initialQuery.trim();
        items = query.isEmpty() ? all : filter(all, query);
        searchFocused = (items.isEmpty() && !query.isEmpty()) || (initialSearchFocused && !all.isEmpty());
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
    boolean hasMods() { return !all.isEmpty(); }
    boolean hasVisibleItems() { return !items.isEmpty(); }
    boolean searching() { return !query.isEmpty(); }
    String query() { return query; }
    boolean searchFocused() { return searchFocused; }
    List<Item> visibleItems() { return items; }

    SearchTarget searchBarHit(MenuInput input, boolean touch) {
        if (all.isEmpty()) return SearchTarget.NONE;
        return new DiscoverShelfView(touch).searchTarget(input, items.isEmpty(), !query.isEmpty());
    }

    /** The item currently drawn under the pointer (featured card or visible row), or null. */
    Item hitItem(MenuInput input, boolean touch) {
        if (items.isEmpty()) return null;
        int x = input.pointerX(), y = input.pointerY();
        if (over(x, y, 8, 35, 304, 70)) return selected();
        var view = new DiscoverShelfView(touch);
        int visible = view.visible(true);
        scroll(visible);
        int listTop = view.listTop(true);
        if (over(x, y, 8, listTop, 304, Math.min(visible, items.size() - first) * view.stride())) {
            return items.get(first + (y - listTop) / view.stride());
        }
        return null;
    }

    /** Selects the visible item with {@code id} if present, clearing search-bar focus. */
    boolean selectId(String id) {
        if (id == null) return false;
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).id().equals(id)) {
                int old = index;
                index = i;
                searchFocused = false;
                if (old != index) resetCover();
                return true;
            }
        }
        return false;
    }

    void search(String next) {
        String cleaned = next == null ? "" : next.trim();
        String previousId = selected() == null ? null : selected().id();
        query = cleaned;
        items = cleaned.isEmpty() ? all : filter(all, cleaned);
        index = 0;
        first = 0;
        if (cleaned.isEmpty() && previousId != null) {
            for (int i = 0; i < items.size(); i++) {
                if (items.get(i).id().equals(previousId)) { index = i; break; }
            }
        }
        searchFocused = items.isEmpty() && !cleaned.isEmpty();
        String afterId = selected() == null ? null : selected().id();
        if (!java.util.Objects.equals(previousId, afterId)) resetCover();
    }

    private static List<Item> filter(List<Item> source, String rawQuery) {
        Locale locale = UiMessages.locale();
        String normalized = rawQuery.toLowerCase(locale);
        String rootNormalized = rawQuery.toLowerCase(Locale.ROOT);
        List<String> tokens = Arrays.stream(normalized.split("\\s+")).filter(t -> !t.isEmpty()).toList();
        List<String> rootTokens = Arrays.stream(rootNormalized.split("\\s+")).filter(t -> !t.isEmpty()).toList();
        if (tokens.isEmpty()) return source;
        record Ranked(Item item, int tier) {}
        var matched = new ArrayList<Ranked>();
        for (Item item : source) {
            int tier = matchRank(item, normalized, rootNormalized, tokens, rootTokens, locale);
            if (tier >= 0) matched.add(new Ranked(item, tier));
        }
        matched.sort(Comparator.comparingInt(Ranked::tier)
                .thenComparing(r -> r.item().name(), String.CASE_INSENSITIVE_ORDER)
                .thenComparing(r -> r.item().id()));
        return matched.stream().map(Ranked::item).toList();
    }

    private static int matchRank(Item item, String query, String rootQuery, List<String> tokens,
                                 List<String> rootTokens, Locale locale) {
        String name = item.name().toLowerCase(locale);
        String nameRoot = item.name().toLowerCase(Locale.ROOT);
        String id = item.id().toLowerCase(Locale.ROOT);
        String authors = String.join(" ", item.authors()).toLowerCase(locale);
        String genre = item.genre().toLowerCase(locale);
        String game = searchableGame(item.game(), locale);
        String summary = item.summary().toLowerCase(locale);
        String identity = id + " " + authors + " " + genre;
        String combined = name + " " + nameRoot + " " + identity + " " + summary + " " + game;
        for (int i = 0; i < tokens.size(); i++) {
            if (!combined.contains(tokens.get(i)) && !combined.contains(rootTokens.get(i))) return -1;
        }
        if (name.startsWith(query) || nameRoot.startsWith(rootQuery)) return 0;
        if (name.contains(query) || nameRoot.contains(rootQuery) || containsAll(name, nameRoot, tokens, rootTokens))
            return 1;
        if (containsAll(identity, identity, tokens, rootTokens)) return 2;
        if (containsAll(summary, summary, tokens, rootTokens)) return 3;
        return 4;
    }

    private static boolean containsAll(String primary, String root, List<String> tokens, List<String> rootTokens) {
        for (int i = 0; i < tokens.size(); i++) {
            if (!primary.contains(tokens.get(i)) && !root.contains(rootTokens.get(i))) return false;
        }
        return true;
    }

    private static String searchableGame(String game, Locale locale) {
        if (game == null || game.isEmpty()) return "";
        String badge = "any".equals(game) ? text("menu.mods.discover.any") : gameBadgeText(game);
        String title = switch (game) {
            case "s1" -> text("settings.value.s1");
            case "s2" -> text("settings.value.s2");
            case "s3k" -> text("settings.value.s3k");
            case "scd" -> text("settings.value.scd");
            default -> "";
        };
        return (game + " " + badge + " " + title).toLowerCase(locale)
                + " " + (game + " " + badge).toLowerCase(Locale.ROOT);
    }

    private void scroll(int visible) {
        first = Math.clamp(first, Math.max(0, index - visible + 1), Math.min(index, Math.max(0, items.size() - visible)));
    }

    Result update(MenuInput input, boolean touch, int dx, int dy, boolean accept, boolean back) {
        if (back) {
            if (!query.isEmpty()) {
                search("");
                return Result.NONE;
            }
            return Result.CLOSE;
        }
        if (input.menuSearch() && !all.isEmpty()) return Result.SEARCH;
        int x = input.pointerX(), y = input.pointerY();
        boolean click = input.pointerClick();
        if (dx != 0 || input.horizontalSwipe() != 0 || DiscoverShelfView.target(input, installedCount) == DiscoverShelfView.Target.INSTALLED) return Result.INSTALLED;
        if (all.isEmpty()) return Result.NONE;
        var view = new DiscoverShelfView(touch);
        SearchTarget bar = view.searchTarget(input, items.isEmpty(), !query.isEmpty());
        if (bar == SearchTarget.CLEAR && click) {
            search("");
            return Result.NONE;
        }
        if (bar == SearchTarget.SEARCH) {
            if (click) {
                searchFocused = true;
                return Result.SEARCH;
            }
            if (input.pointerMoved()) {
                searchFocused = true;
                return Result.NONE;
            }
        }
        if (items.isEmpty()) return accept ? Result.SEARCH : Result.NONE;
        int visible = view.visible(true);
        scroll(visible);
        if (input.wheel() != 0) dy = -input.wheel();
        int old = index;
        if (dy != 0) {
            if (searchFocused) {
                if (dy > 0) { searchFocused = false; index = 0; }
            } else if (dy < 0 && index == 0) {
                searchFocused = true;
            } else {
                index = Math.clamp(index + dy, 0, items.size() - 1);
            }
        } else if (click || input.pointerMoved()) {
            int listTop = view.listTop(true);
            if (over(x, y, 8, listTop, 304, Math.min(visible, items.size() - first) * view.stride())) {
                searchFocused = false;
                index = first + (y - listTop) / view.stride();
                accept |= click;
            }
        }
        if (old != index) resetCover();
        scroll(visible);
        if (searchFocused && accept) return Result.SEARCH;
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
        boolean hasSearch = !all.isEmpty();
        scroll(view.visible(hasSearch));
        var header = header(snapshot, games, installedCount, false);
        String confirmAction = !hasSearch ? null
                : (searchFocused || items.isEmpty()) ? text("menu.mods.discover.search_caps")
                : text("menu.mods.merge.details");
        String backAction = query.isEmpty() ? text("menu.mods.merge.back") : text("menu.mods.discover.clear_caps");
        int navSize = items.isEmpty() ? 0 : items.size() + 1;
        var hints = DiscoverShelfView.hints(input, navSize, confirmAction, backAction);
        var rows = new AbstractList<Row>() {
            @Override public Row get(int i) {
                Item item = items.get(i);
                return item.row(enabled.contains(item.id()), snapshot, games);
            }
            @Override public int size() { return items.size(); }
        };
        SearchBar search = hasSearch
                ? new SearchBar(query, items.size(), all.size(), searchFocused, !touch && !input.controller())
                : null;
        String emptyMessage = query.isEmpty() ? text("menu.mods.discover.empty")
                : text("menu.mods.discover.no_matches", Map.of("query", query));
        String notice;
        if (items.isEmpty() && !query.isEmpty()) {
            notice = text("menu.mods.discover.no_matches_hint");
        } else {
            var feed = selected() == null || selected().entry() == null ? null : snapshot.feed(selected().entry().source());
            notice = problem(feed != null ? feed : failedFeed(snapshot));
            if (!notice.isEmpty()) notice += " " + text("hub.ui.more_caps") + " → " + text("menu.mods.catalogue.refresh");
        }
        view.render(font, header, false, rows, index, first, picture != null, notice,
                emptyMessage, hints, input.controller(), ticks, search);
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
