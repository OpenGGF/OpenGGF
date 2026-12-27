package com.openggf.mods.ui;

import com.openggf.game.MenuChrome;
import com.openggf.game.MenuStyle;
import com.openggf.game.preview.TitlePreviewProvider.Image;
import com.openggf.graphics.text.HostTextContext;
import com.openggf.i18n.UiMessages;
import com.openggf.mods.catalogue.CatalogueClient;
import com.openggf.mods.catalogue.CatalogueClient.Installed;
import com.openggf.mods.catalogue.CatalogueClient.Shelf;
import com.openggf.mods.catalogue.ModCatalogue.Kind;
import com.openggf.mods.catalogue.ModCatalogue.Listing;
import com.openggf.mods.catalogue.ModCatalogue.Release;
import com.openggf.mods.ui.ModManagerScreen.Hint;
import com.openggf.mods.ui.ModManagerScreen.MenuInput;
import com.openggf.mods.ui.ModManagerScreen.TextSink;
import com.openggf.mods.ui.ModManagerScreen.Tone;
import com.openggf.platform.EngineThreads;
import com.openggf.platform.image.PixelImage;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.logging.Level;
import java.util.logging.Logger;

import static com.openggf.game.MenuStyle.COMPACT;
import static com.openggf.mods.ui.ModManagerScreen.over;

/** Discover on a configured host. All catalogue I/O is off the title/render thread. */
final class ModCatalogueScreen {
    private static final Logger LOG = Logger.getLogger(ModCatalogueScreen.class.getName());
    private static final int TOP = 33, WIDTH = 304, COPY = 290;
    private static final int CARD_X = 68, CARD_W = 304 - CARD_X, ICON_CENTRE = 37;
    private static final List<Integer> LIMITS = List.of(0, 16, 32, 64, 128);

    enum Result { NONE, CLOSE, BUNDLED, MANAGE, RELOAD, ERROR }

    private enum Filter {
        ALL, FEATURED, RECENT, COMPATIBLE, MUSIC, RESKINS, CAMPAIGNS, INSTALLED, UPDATES, STORAGE, BUNDLED;

        String label() {
            return switch (this) {
                case ALL -> UiMessages.text("menu.mods.catalogue.all");
                case FEATURED -> UiMessages.text("menu.mods.catalogue.featured");
                case RECENT -> UiMessages.text("menu.mods.catalogue.recent");
                case COMPATIBLE -> UiMessages.text("menu.mods.catalogue.compatible");
                case MUSIC -> UiMessages.text("menu.mods.catalogue.music");
                case RESKINS -> UiMessages.text("menu.mods.catalogue.reskins");
                case CAMPAIGNS -> UiMessages.text("menu.mods.catalogue.campaigns");
                case INSTALLED -> UiMessages.text("menu.mods.catalogue.installed");
                case UPDATES -> UiMessages.text("menu.mods.catalogue.updates");
                case STORAGE -> UiMessages.text("menu.mods.catalogue.storage");
                case BUNDLED -> UiMessages.text("menu.mods.discover.bundled");
            };
        }
    }

    private enum Action {
        INSTALL, UPDATE, REMOVE, ROLLBACK, PREVIEW, MANAGE, LIMIT, CLEAR, REFRESH, BUNDLED, CANCEL, BACK;

        String label() {
            return switch (this) {
                case INSTALL -> UiMessages.text("menu.mods.catalogue.install");
                case UPDATE -> UiMessages.text("menu.mods.catalogue.update");
                case REMOVE -> UiMessages.text("menu.mods.catalogue.remove");
                case ROLLBACK -> UiMessages.text("menu.mods.catalogue.rollback");
                case PREVIEW -> UiMessages.text("menu.mods.catalogue.preview");
                case MANAGE -> UiMessages.text("menu.mods.discover.manage");
                case LIMIT -> UiMessages.text("menu.mods.catalogue.cap");
                case CLEAR -> UiMessages.text("menu.mods.catalogue.clear");
                case REFRESH -> UiMessages.text("menu.mods.catalogue.refresh");
                case BUNDLED -> UiMessages.text("menu.mods.discover.bundled");
                case CANCEL -> UiMessages.text("menu.mods.catalogue.cancel");
                case BACK -> UiMessages.text("menu.mods.ui.back");
            };
        }
    }

    private record Item(Release release, Listing listing, Installed installed, boolean listed) {
        boolean update() { return installed != null && installed.updateAvailable(release); }
        String date() { return listing == null ? "" : listing.added(); }
        boolean withdrawn(Shelf shelf) { return installed != null && shelf.withdrawn(installed.current()); }
    }

    private record Completion(Shelf shelf, Image image, boolean reload) { }

    private final CatalogueClient client;
    private final boolean canValidate;
    private final Map<String, Boolean> games;
    private final Set<String> scanned;
    private final List<Filter> filters = new ArrayList<>(List.of(Filter.values()));
    private FutureTask<Completion> task;
    private Action busy;
    private CatalogueClient.Refresh refresh;
    private Shelf shelf;
    private List<Item> items = List.of();
    private List<String> lines = List.of();
    private List<String> summary = List.of();
    private List<Action> actions = List.of();
    private int filter, index, first, offset, button, shot;
    private Item detail;
    private Action confirmation;
    private boolean failed;
    private Image image;
    private long language;

    ModCatalogueScreen(CatalogueClient client, boolean bundled, Map<String, Boolean> games, Set<String> scanned) {
        this(client, bundled, games, scanned, true);
    }

    ModCatalogueScreen(CatalogueClient client, boolean bundled, Map<String, Boolean> games, Set<String> scanned,
                       boolean canValidate) {
        this.client = client;
        this.canValidate = canValidate;
        this.games = games;
        this.scanned = scanned;
        if (!bundled) filters.remove(Filter.BUNDLED);
        refresh();
    }

    Image screenshot() { return image; }
    String selectedId() { return detail == null ? null : detail.release.id(); }
    Object feedbackState() {
        return List.of(filter, index, detail != null, confirmation != null, offset, button, shot, image != null, busy != null);
    }

    private void start(Action action, Callable<Completion> work) {
        busy = action;
        task = new FutureTask<>(work);
        EngineThreads.start("mod-catalogue", task);
    }

    private void refresh() {
        var request = client.newRefresh();
        refresh = request;
        start(Action.REFRESH, () -> new Completion(request.load(), null, false));
    }

    void close() {
        if (refresh != null) refresh.cancel();
        if (task != null) task.cancel(true);
        image = null;
    }

    private Result finish() {
        var done = task;
        task = null;
        Action action = busy;
        busy = null;
        var request = refresh;
        refresh = null;
        try {
            Completion next = done.get();
            if (next.reload) return Result.RELOAD;
            shelf = next.shelf;
            if (action == Action.REFRESH) {
                // Retire a previously scanned descriptor as soon as a withdrawal becomes known.
                if (shelf.index() != null && shelf.index().revokedSha256().stream().anyMatch(scanned::contains))
                    return Result.RELOAD;
                group();
            } else {
                confirmation = null;
                image = next.image;
                layout();
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return Result.CLOSE;
        } catch (ExecutionException failure) {
            LOG.log(Level.WARNING, "Catalogue operation failed: " + action, failure.getCause());
            if (request != null && request.withdrawsAny(scanned)) return Result.RELOAD;
            failed = true;
            confirmation = null;
            detail = null;
            image = null;
            layout();
            return Result.ERROR;
        }
        return Result.NONE;
    }

    private boolean compatible(Release release) {
        return Boolean.TRUE.equals(games.get(release.baseGame())) && CatalogueClient.compatible(release);
    }

    private boolean matches(Item item) {
        return switch (filters.get(filter)) {
            case ALL, RECENT -> true;
            case FEATURED -> item.listing != null && item.listing.featured();
            case COMPATIBLE -> compatible(item.release);
            case MUSIC -> item.release.kind() == Kind.MUSIC;
            case RESKINS -> item.release.kind() == Kind.RESKIN;
            case CAMPAIGNS -> item.release.kind() == Kind.CAMPAIGN;
            case INSTALLED -> item.installed != null;
            case UPDATES -> item.update();
            case STORAGE, BUNDLED -> false;
        };
    }

    private void group() {
        detail = null;
        confirmation = null;
        failed = false;
        var entries = new HashMap<String, Item>();
        if (shelf.index() != null) {
            var listings = new HashMap<String, Listing>();
            for (var listing : shelf.index().listings()) listings.put(listing.id(), listing);
            for (var release : shelf.index().releases()) {
                entries.put(release.id(), new Item(release, listings.get(release.id()),
                        shelf.installed().get(release.id()), true));
            }
        }
        // A delisted or withdrawn release still needs an independent way out.
        if (filters.get(filter) == Filter.INSTALLED) {
            shelf.installed().forEach((id, local) -> entries.putIfAbsent(id, new Item(local.current(), null, local, false)));
        }
        Comparator<Item> order = Comparator.comparing(item -> item.release.name(), String.CASE_INSENSITIVE_ORDER);
        if (filters.get(filter) == Filter.RECENT) order = Comparator.comparing(Item::date).reversed().thenComparing(order);
        items = entries.values().stream().filter(this::matches).sorted(order.thenComparing(i -> i.release.id())).toList();
        first = index = 0;
        if (!items.isEmpty()) select(0);
        layout();
    }

    private List<Action> choices() {
        if (failed) return filters.contains(Filter.BUNDLED)
                ? List.of(Action.REFRESH, Action.BUNDLED, Action.BACK)
                : List.of(Action.REFRESH, Action.BACK);
        if (confirmation != null) return List.of(Action.CANCEL, confirmation);
        if (image != null) return List.of(Action.BACK);
        if (detail == null) return switch (filters.get(filter)) {
            case BUNDLED -> List.of(Action.BUNDLED);
            case STORAGE -> List.of(Action.LIMIT, Action.CLEAR, Action.REFRESH);
            default -> items.isEmpty() ? List.of(Action.REFRESH) : List.of();
        };
        var options = new ArrayList<Action>();
        var local = detail.installed;
        boolean conflict = shelf.reserved().contains(detail.release.id());
        if (canValidate && detail.listed && !conflict && !shelf.expired() && !shelf.offline() && compatible(detail.release)) {
            if (local == null) options.add(Action.INSTALL);
            else if (detail.update()) options.add(Action.UPDATE);
        }
        if (local != null && scanned.contains(local.current().sha256()) && !options.contains(Action.UPDATE))
            options.add(Action.MANAGE);
        if (detail.listing != null && !detail.listing.screenshots().isEmpty()) options.add(Action.PREVIEW);
        if (local != null) {
            var previous = local.previous();
            if (canValidate && !conflict && previous != null && !shelf.expired() && !shelf.withdrawn(previous) && compatible(previous))
                options.add(Action.ROLLBACK);
            options.add(Action.REMOVE);
        }
        options.add(Action.BACK);
        return List.copyOf(options);
    }

    private void layout() {
        language = HostTextContext.revision();
        offset = button = 0;
        actions = choices();
        lines = new ArrayList<>();
        if (failed) paragraph(UiMessages.text("menu.mods.catalogue.retry"));
        else if (confirmation != null) confirmText();
        else if (detail != null && image == null) describe();
        else if (filters.get(filter) == Filter.STORAGE) {
            paragraph(UiMessages.text("menu.mods.catalogue.total", Map.of("size", size(shelf.packageBytes()))));
            String limit = shelf.limitMiB() == 0 ? UiMessages.text("menu.mods.catalogue.noCache")
                    : size((long) shelf.limitMiB() << 20);
            paragraph(UiMessages.text("menu.mods.catalogue.used", Map.of("size", size(shelf.previewBytes()), "limit", limit)));
            paragraph(UiMessages.text("menu.mods.catalogue.cacheNote"));
        } else if (filters.get(filter) == Filter.BUNDLED) paragraph(UiMessages.text("menu.mods.catalogue.local"));
        else if (items.isEmpty()) paragraph(shelf.index() == null ? UiMessages.text("menu.mods.catalogue.noFeed")
                : shelf.index().releases().isEmpty() ? UiMessages.text("menu.mods.catalogue.empty") : UiMessages.text("menu.mods.catalogue.noResults"));
    }

    private void paragraph(String value) { lines.addAll(MenuStyle.wrap(value, COPY, COMPACT)); }

    static String size(long bytes) {
        if (bytes >= (1 << 20) && bytes % (1 << 20) == 0)
            return UiMessages.text("menu.mods.catalogue.megabytes", Map.of("amount", bytes >> 20));
        return UiMessages.text("menu.mods.catalogue.size", Map.of("amount", (bytes + 1023) / 1024));
    }

    private static String version(Release release) {
        return UiMessages.text("menu.mods.catalogue.release", Map.of("version", release.version(), "size", size(release.size())));
    }

    private void describe() {
        Release pack = detail.release;
        paragraph(pack.name());
        paragraph(UiMessages.text("menu.mods.catalogue.credit", Map.of("authors", String.join(", ", pack.authors()))));
        paragraph(version(pack));
        if (!canValidate) paragraph(UiMessages.text("menu.isolated.missing"));
        paragraph(UiMessages.text("menu.mods.catalogue.required", Map.of("game", MenuChrome.gameBadgeText(pack.baseGame()), "range", pack.engineApiRange())));
        if (detail.installed != null) paragraph(UiMessages.text("menu.mods.catalogue.current", Map.of("version", detail.installed.current().version())));
        if (detail.withdrawn(shelf)) paragraph(UiMessages.text("menu.mods.catalogue.withdrawnNote"));
        if (shelf.reserved().contains(pack.id())) paragraph(UiMessages.text("menu.mods.catalogue.blocked"));
        if (!CatalogueClient.compatible(pack)) paragraph(UiMessages.text("menu.mods.catalogue.restricted"));
        if (client.usesWorker() && !games.containsKey(pack.baseGame()))
            paragraph(UiMessages.text("menu.mods.catalogue.noGrant"));
        else if (!Boolean.TRUE.equals(games.get(pack.baseGame())))
            paragraph(UiMessages.text("menu.mods.catalogue.needs", Map.of("game", MenuChrome.gameBadgeText(pack.baseGame()))));
        if (shelf.expired()) paragraph(UiMessages.text("menu.mods.catalogue.old"));
        else if (shelf.offline()) paragraph(UiMessages.text("menu.mods.catalogue.offlineNote"));
        paragraph(pack.description());
        if (detail.listing != null) {
            paragraph(detail.listing.notes());
            paragraph(UiMessages.text("menu.mods.catalogue.date", Map.of("date", detail.date(), "licence", detail.listing.licence())));
        }
        paragraph(UiMessages.text("menu.mods.catalogue.packageId", Map.of("id", pack.id())));
    }

    private void confirmText() {
        if (confirmation == Action.CLEAR) {
            paragraph(UiMessages.text("menu.mods.catalogue.clean"));
            return;
        }
        var pack = confirmation == Action.REMOVE || confirmation == Action.ROLLBACK
                ? detail.installed.current() : detail.release;
        paragraph(pack.name());
        paragraph(UiMessages.text("menu.mods.catalogue.packageId", Map.of("id", pack.id())));
        paragraph(version(pack));
        paragraph(switch (confirmation) {
            case INSTALL -> client.usesWorker() ? UiMessages.text("menu.mods.catalogue.packInstall")
                    : UiMessages.text("menu.mods.catalogue.disabled");
            case UPDATE -> client.usesWorker() ? UiMessages.text("menu.mods.catalogue.packUpdate")
                    : UiMessages.text("menu.mods.catalogue.replace");
            case ROLLBACK -> client.usesWorker() ? UiMessages.text("menu.mods.catalogue.packUndo",
                    Map.of("version", detail.installed.previous().version()))
                    : UiMessages.text("menu.mods.catalogue.undo", Map.of("version", detail.installed.previous().version()));
            case REMOVE -> UiMessages.text("menu.mods.catalogue.delete");
            default -> throw new IllegalStateException("Unexpected confirmation");
        });
    }

    private void preview(int number) {
        var shots = detail.listing.screenshots();
        shot = Math.floorMod(number, shots.size());
        var requested = shots.get(shot);
        boolean cached = shelf.offline();
        image = null;
        start(Action.PREVIEW, () -> {
            PixelImage decoded = client.preview(requested, cached);
            return new Completion(client.shelf(cached), image(decoded), false);
        });
    }

    static Image image(PixelImage decoded) {
        byte[] rgba = new byte[decoded.pixels().length * 4];
        int dest = 0;
        for (int argb : decoded.pixels()) {
            rgba[dest++] = (byte) (argb >> 16);
            rgba[dest++] = (byte) (argb >> 8);
            rgba[dest++] = (byte) argb;
            rgba[dest++] = (byte) (argb >> 24);
        }
        return new Image(decoded.getWidth(), decoded.getHeight(), rgba);
    }

    private void execute(Action action) {
        Item item = detail;
        var before = shelf;
        start(action, () -> {
            switch (action) {
                case INSTALL -> client.install(item.release, null);
                case UPDATE -> client.install(item.release, item.installed.current());
                case ROLLBACK -> client.rollback(item.installed.current(), item.installed.previous());
                case REMOVE -> client.remove(item.installed.current());
                case CLEAR -> client.clearPreviews();
                case LIMIT -> client.resizePreviews(LIMITS.get((LIMITS.indexOf(before.limitMiB()) + 1) % LIMITS.size()));
                default -> throw new IllegalStateException("Unexpected catalogue change");
            }
            if (action == Action.CLEAR || action == Action.LIMIT)
                return new Completion(client.shelf(before.offline()), null, false);
            return new Completion(null, null, true);
        });
    }

    private Result back() {
        if (failed) {
            if (shelf == null) return Result.CLOSE;
            failed = false;
        } else if (confirmation != null) confirmation = null;
        else if (image != null) image = null;
        else if (detail != null) detail = null;
        else return Result.CLOSE;
        layout();
        return Result.NONE;
    }

    private Result activate(Action action) {
        switch (action) {
            case BACK, CANCEL -> { return back(); }
            case REFRESH -> refresh();
            case BUNDLED -> { return Result.BUNDLED; }
            case MANAGE -> { return Result.MANAGE; }
            case PREVIEW -> preview(0);
            case LIMIT -> execute(action);
            default -> {
                if (confirmation == action) execute(action);
                else {
                    confirmation = action;
                    layout();
                }
            }
        }
        return Result.NONE;
    }

    private void select(int next) {
        index = Math.clamp(next, 0, items.size() - 1);
        summary = MenuStyle.wrap(items.get(index).release.description(), CARD_W, COMPACT);
        first = Math.clamp(first, Math.max(0, index - rows() + 1), index);
    }

    Result update(MenuInput input, int dx, int dy, boolean accept, boolean more, boolean back) {
        if (task != null) {
            if (task.isDone()) return finish();
            if (back && busy == Action.PREVIEW) {
                task.cancel(true);
                task = null;
                busy = null;
                layout();
                return Result.NONE;
            }
            if (back && busy == Action.REFRESH && refresh.cancel()) {
                close();
                return Result.CLOSE;
            }
            return Result.NONE;
        }
        if (back) return back();
        if (language != HostTextContext.revision()) {
            layout();
            if (!items.isEmpty()) select(index);
        }
        int x = input.pointerX(), y = input.pointerY();
        boolean click = input.pointerClick(), hover = click || input.pointerMoved();
        if (input.horizontalSwipe() != 0) dx = -input.horizontalSwipe();
        if (input.wheel() != 0) dy = -input.wheel();
        if (image != null) {
            if (accept || click && y >= actionY()) return back();
            if (click) dx = x < 160 ? -1 : 1;
            if (dx != 0 && detail.listing.screenshots().size() > 1) preview(shot + dx);
            return Result.NONE;
        }
        boolean browsing = detail == null && confirmation == null && !failed;
        if (browsing) {
            if (click && over(x, y, 126, TOP, 186, buttonHeight())) dx = x < 219 ? -1 : 1;
            if (dx != 0) {
                filter = Math.floorMod(filter + dx, filters.size());
                group();
                return Result.NONE;
            }
            if (actions.isEmpty()) {
                if (dy != 0) select(index + dy);
                if (hover && over(x, y, 8, listY(), WIDTH, Math.min(items.size() - first, rows()) * rowHeight())) {
                    select(first + (y - listY()) / rowHeight());
                    accept |= click;
                }
                if (accept || more || click && over(x, y, 6, bodyY() - 2, 308, cardHeight())) {
                    detail = items.get(index);
                    layout();
                }
                return Result.NONE;
            }
        }
        int count = actions.size();
        int nextOffset = Math.clamp(offset + dy, 0, Math.max(0, lines.size() - visibleLines()));
        if (browsing) {
            // On the storage page left/right changes filter, up/down moves through text and actions.
            if (nextOffset == offset) button = Math.floorMod(button + dy, count);
        } else button = Math.floorMod(button + dx, count);
        offset = nextOffset;
        for (int i = 0; hover && i < count; i++) {
            if (over(x, y, actionX(i), actionY(i), actionWidth(), buttonHeight())) {
                button = i;
                accept |= click;
            }
        }
        return accept ? activate(actions.get(button)) : Result.NONE;
    }

    private static int pitch() { return Math.max(MenuChrome.DESCRIPTION_PITCH, MenuChrome.compactLineHeight()); }
    private static int buttonHeight() { return Math.max(20, pitch() + 7); }
    private static int actionY() { return MenuStyle.footerTop() - buttonHeight() - 4; }
    private boolean storage() {
        return !failed && confirmation == null && filters.get(filter) == Filter.STORAGE;
    }
    private int actionY(int i) {
        return storage() ? actionY() - (actions.size() - i - 1) * (buttonHeight() + 3) : actionY();
    }
    private int actionWidth() { return storage() ? WIDTH : 308 / actions.size() - 4; }
    private int actionX(int i) { return storage() ? 8 : 8 + i * (308 / actions.size()); }
    private static int bodyY() { return TOP + buttonHeight() + 6; }
    private static int cardHeight() {
        return Math.min(18 + 5 * pitch(), MenuStyle.footerTop() - bodyY() - rowHeight() * 2 - 9);
    }
    private static int listY() { return bodyY() + cardHeight() + 6; }
    private static int rowHeight() { return Math.max(19, pitch() + 6); }
    private static int rows() { return Math.max(1, (MenuStyle.footerTop() - listY() - 4) / rowHeight()); }
    private int visibleLines() { return Math.max(1, (actionY(0) - bodyY() - 13) / (pitch() + 1)); }

    void render(TextSink text, MenuInput input, int ticks) {
        String title = client.usesWorker() ? UiMessages.text("menu.mods.discover.webzone")
                : UiMessages.text("menu.mods.discover.title");
        text.page(MenuStyle.pageText(title, 200, 1, ticks), "");
        var hints = new ArrayList<Hint>();
        if (task != null) {
            String message = switch (busy) {
                case REFRESH -> UiMessages.text("menu.mods.catalogue.loading");
                case PREVIEW -> UiMessages.text("menu.mods.catalogue.imageBusy");
                case INSTALL, UPDATE -> UiMessages.text("menu.mods.catalogue.busy");
                default -> UiMessages.text("menu.mods.catalogue.applying");
            };
            text.panel(6, 86, 308, 36);
            line(text, message, 14, 104 - pitch() / 2, COPY, MenuChrome.CYAN, ticks);
            if (busy != Action.REFRESH && busy != Action.PREVIEW) return;
        } else if (image != null) {
            String label = UiMessages.text("menu.mods.catalogue.images", Map.of("number", shot + 1, "count", detail.listing.screenshots().size()));
            tag(text, label, Tone.INFO, ticks);
            if (detail.listing.screenshots().size() > 1) {
                text.icon(MenuChrome.Icon.LEFT, 9, 99, 1, Tone.INFO);
                text.icon(MenuChrome.Icon.RIGHT, 303, 99, 1, Tone.INFO);
                hints.add(new Hint(input.horizontalKey(), UiMessages.text("menu.mods.merge.page")));
            }
            buttons(text, ticks);
        } else {
            boolean browsing = detail == null && confirmation == null && !failed;
            if (browsing) {
                filterBar(text, ticks);
                hints.add(new Hint(input.horizontalKey(), UiMessages.text("menu.mods.discover.category_caps")));
            } else {
                String heading = failed ? UiMessages.text("menu.mods.catalogue.unavailable")
                        : confirmation != null ? confirmation.label() : kind(detail.release);
                line(text, heading, 9, TOP + 5, 152, MenuChrome.CYAN, ticks);
                if (detail != null) {
                    String fallback = confirmation == null ? UiMessages.text("menu.mods.catalogue.compatible")
                            : kind(detail.release);
                    line(text, status(detail, fallback), 166, TOP + 5, 144, MenuChrome.MUTED, ticks);
                }
            }
            if (browsing && !items.isEmpty() && !shelf.offline() && !shelf.expired())
                tag(text, size(items.get(index).release.size()), Tone.INFO, ticks);
            if (shelf != null && shelf.index() != null && (shelf.offline() || shelf.expired()))
                tag(text, shelf.expired() ? UiMessages.text("menu.mods.catalogue.expired") : UiMessages.text("menu.mods.catalogue.offline"), Tone.WARNING, ticks);
            if (actions.isEmpty()) {
                list(text, ticks);
                hints.add(new Hint(input.verticalKey(), UiMessages.text("menu.mods.merge.select")));
                hints.add(new Hint(input.confirmLabel(), UiMessages.text("menu.mods.merge.details")));
            } else {
                reader(text);
                buttons(text, ticks);
                if (lines.size() > visibleLines()) hints.add(new Hint(input.verticalKey(), UiMessages.text("menu.mods.merge.read")));
                if (actions.size() > 1) hints.add(new Hint(browsing ? input.verticalKey() : input.horizontalKey(),
                        UiMessages.text("menu.mods.merge.choose")));
                hints.add(new Hint(input.confirmLabel(), UiMessages.text("menu.mods.merge.select")));
            }
        }
        hints.add(new Hint(input.backLabel(), UiMessages.text("menu.mods.merge.back")));
        text.footer(hints, input.controller(), ticks);
    }

    private static String kind(Release release) {
        return switch (release.kind()) {
            case MUSIC -> UiMessages.text("menu.mods.catalogue.music");
            case RESKIN -> UiMessages.text("menu.mods.catalogue.reskins");
            case CAMPAIGN -> UiMessages.text("menu.mods.catalogue.campaigns");
            case GAME, CHALLENGE, CHARACTER -> throw new IllegalArgumentException("Not a data pack");
        };
    }

    private void filterBar(TextSink text, int ticks) {
        if (!items.isEmpty()) {
            line(text, (index + 1) + " / " + items.size(), 10, TOP + (buttonHeight() - pitch()) / 2, 110,
                    MenuChrome.MUTED, ticks);
        }
        text.button(126, TOP, 186, buttonHeight(),
                MenuStyle.pageText(filters.get(filter).label(), 150, COMPACT, ticks), false, false);
        int arrowY = TOP + (buttonHeight() - MenuChrome.ICON_SIZE) / 2;
        text.icon(MenuChrome.Icon.LEFT, 132, arrowY, 1, Tone.INFO);
        text.icon(MenuChrome.Icon.RIGHT, 299, arrowY, 1, Tone.INFO);
    }

    private void card(TextSink text, int ticks) {
        var item = items.get(index);
        var release = item.release;
        int y = bodyY();
        text.panel(6, y - 2, 308, cardHeight());
        MenuChrome.Icon icon = switch (release.kind()) {
            case MUSIC -> MenuChrome.Icon.PLAY;
            case RESKIN -> MenuChrome.Icon.PUZZLE;
            case CAMPAIGN -> MenuChrome.Icon.GLOBE;
            case GAME, CHALLENGE, CHARACTER -> throw new IllegalArgumentException("Not a data pack");
        };
        int iconScale = Math.min(4, Math.max(1, (cardHeight() - 10) / MenuChrome.ICON_SIZE));
        text.icon(icon, ICON_CENTRE - MenuChrome.ICON_SIZE * iconScale / 2, y + 6, iconScale, Tone.INFO);
        if (cardHeight() >= 46 + pitch()) {
            String tag = MenuStyle.pageText(kind(release), 50, COMPACT, ticks);
            text.tag(ICON_CENTRE - text.tagWidth(tag) / 2, y + cardHeight() - pitch() - 10, tag, Tone.INFO);
        }
        line(text, release.name(), CARD_X, y + 4, CARD_W, MenuChrome.GOLD, ticks);
        line(text, UiMessages.text("menu.mods.catalogue.credit", Map.of("authors", String.join(", ", release.authors()))),
                CARD_X, y + pitch() + 7, CARD_W, MenuChrome.CYAN, ticks);
        int top = y + 2 * pitch() + 11;
        int count = Math.max(0, (y + cardHeight() - top - 6) / pitch());
        for (int i = 0; i < Math.min(count, summary.size()); i++) {
            String row = summary.get(i);
            if (i == count - 1 && i + 1 < summary.size()) row = ModDiscoverScreen.previewEnd(row, CARD_W);
            line(text, row, CARD_X, top + i * pitch(), CARD_W, MenuChrome.TEXT, ticks);
        }
    }

    private String status(Item item, String fallback) {
        if (shelf.reserved().contains(item.release.id())) return UiMessages.text("menu.mods.catalogue.conflict");
        if (item.withdrawn(shelf)) return UiMessages.text("menu.mods.catalogue.withdrawn");
        if (!canValidate || client.usesWorker() && !games.containsKey(item.release.baseGame()))
            return UiMessages.text("menu.isolated.unavailable");
        if (!CatalogueClient.compatible(item.release)) return UiMessages.text("menu.mods.catalogue.api");
        if (!compatible(item.release)) return UiMessages.text("menu.mods.catalogue.missing");
        if (item.update()) return UiMessages.text("menu.mods.catalogue.available");
        if (item.installed != null) return UiMessages.text("menu.mods.catalogue.installed");
        if (item.listing != null && item.listing.featured()) return UiMessages.text("menu.mods.catalogue.featured");
        return fallback;
    }

    private void list(TextSink text, int ticks) {
        card(text, ticks);
        int visible = Math.min(rows(), items.size() - first);
        text.panel(6, listY() - 2, 308, visible * rowHeight() + 4);
        for (int i = first; i < first + visible; i++) {
            var item = items.get(i);
            int y = listY() + (i - first) * rowHeight();
            if (i == index) text.focus(8, y, 300, rowHeight());
            int top = y + (rowHeight() - pitch()) / 2;
            var release = item.release;
            text.gameBadge(13, top - 1, release.baseGame(), 26);
            String status = MenuStyle.pageText(status(item, kind(release)), 100, COMPACT, ticks);
            int right = 302 - text.tagWidth(status);
            boolean blocked = shelf.reserved().contains(release.id()) || item.withdrawn(shelf) || !compatible(release);
            text.tag(right, top - 1, status, blocked ? Tone.WARNING : item.installed != null ? Tone.GOOD : Tone.INFO);
            line(text, release.name(), 45, top, right - 49, i == index ? MenuChrome.WHITE : MenuChrome.TEXT, ticks);
        }
        text.scrollbar(309, listY(), visible * rowHeight(), first, visible, items.size());
    }

    private void reader(TextSink text) {
        int height = actionY(0) - bodyY() - 5;
        text.panel(6, bodyY() - 2, 308, height + 2);
        for (int i = 0; i < visibleLines() && offset + i < lines.size(); i++) {
            float[] c = i + offset == 0 ? MenuChrome.GOLD : MenuChrome.TEXT;
            text.draw(lines.get(i + offset), 13, bodyY() + 5 + i * (pitch() + 1) + MenuChrome.compactMetrics().above(),
                    COMPACT, c[0], c[1], c[2], 1);
        }
        text.scrollbar(308, bodyY() + 2, height - 4, offset, visibleLines(), lines.size());
    }

    private void buttons(TextSink text, int ticks) {
        int count = actions.size();
        for (int i = 0; i < count; i++) {
            text.button(actionX(i), actionY(i), actionWidth(), buttonHeight(),
                    MenuStyle.pageText(actions.get(i).label(), actionWidth() - 10, COMPACT, ticks),
                    button == i, actions.get(i) == confirmation);
        }
    }

    private static void tag(TextSink text, String value, Tone tone, int ticks) {
        String label = MenuStyle.pageText(value, 114, COMPACT, ticks);
        text.tag(311 - text.tagWidth(label), 9, label, tone);
    }

    private static void line(TextSink text, String value, int x, int y, int width, float[] c, int ticks) {
        text.draw(MenuStyle.pageText(value, width, COMPACT, ticks), x, y + MenuChrome.compactMetrics().above(),
                COMPACT, c[0], c[1], c[2], 1);
    }
}
