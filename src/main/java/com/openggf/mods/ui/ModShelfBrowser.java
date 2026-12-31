package com.openggf.mods.ui;

import com.openggf.mods.ModManifest;
import com.openggf.i18n.UiMessages;
import com.openggf.game.MenuStyle;
import com.openggf.graphics.PixelFont;
import com.openggf.mods.marketplace.ModShelf;
import com.openggf.mods.marketplace.ModShelf.*;
import com.openggf.mods.ui.ModManagerScreen.MenuInput;
import com.openggf.platform.EngineThreads;
import com.openggf.platform.PickedModPackage;
import com.openggf.platform.image.PixelImage;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;

import static com.openggf.game.MenuChrome.*;
import static com.openggf.game.MenuStyle.COMPACT;
import static com.openggf.i18n.UiMessages.text;
import static com.openggf.mods.ui.ModManagerScreen.over;

/** One visit to Discover. The manager owns Apply, the file chooser and rebuilding its draft after changes. */
final class ModShelfBrowser implements AutoCloseable {
    enum Result { NONE, CACHED, CLOSE, INSTALLED, RELOAD, IMPORT, LOCATE, BUILT_IN, TOGGLE, REPORT, DISCOVER, CARD, SEARCH }
    enum Action {
        CURRENT("menu.mods.catalogue.loading"), GET("menu.mods.discover.get"), UPDATE("menu.mods.catalogue.update"),
        REMOVE("menu.mods.catalogue.remove"), ROLLBACK("menu.mods.catalogue.rollback"),
        SCREENSHOTS("menu.mods.catalogue.preview"), SEARCH("menu.mods.discover.search"), CLEAR_SEARCH("menu.text.clear"),
        REFRESH("menu.mods.catalogue.refresh"),
        IMPORT("hub.ui.import_content"), IMPORT_ALL("menu.mods.missing.import"), TURN_ON("menu.mods.discover.turn_on"), TURN_OFF("menu.mods.discover.turn_off"),
        CARD("menu.mods.discover.show_card"),
        INFO("menu.details.more"), LESSON("menu.mods.ui.details"), REPORT("menu.mods.ui.mod_details_caps"),
        GET_ALL("menu.mods.missing.all"), LATER("menu.mods.missing.later"), FORGET("menu.mods.missing.forget"),
        TOLD("menu.text.ok_caps"),
        LOCATE("hub.ui.locate_rom"), CANCEL("menu.mods.catalogue.cancel"), BACK("menu.mods.ui.back");

        final String key;
        Action(String key) { this.key = key; }
        String caption() { return text(key); }
    }

    /** Later lasts until the game is closed. Nothing asks before the player opens Mods. */
    static boolean later;

    /** Android can't run the older Java download or a mod from anywhere else, so it is not told to use either. */
    static boolean android = "Dalvik".equals(System.getProperty("java.vm.name"));

    static boolean offers(Snapshot snapshot) {
        return !later && !(offered(snapshot).isEmpty() && heldBack(snapshot).isEmpty());
    }

    private static List<Missing> heldBack(Snapshot snapshot) {
        return snapshot.missing().stream().filter(Missing::heldBack).toList();
    }

    private static String names(List<Missing> mods) { return String.join(", ", mods.stream().map(Missing::name).toList()); }

    /** The mods to offer now, in the player's order. Until there is a list to ask, that is each one it might have. */
    private static List<Missing> offered(Snapshot snapshot) {
        return snapshot.missing().stream().filter(mod -> !mod.heldBack() && snapshot.entries().stream()
                .filter(entry -> entry.id().equals(mod.id()) && entry.source() == Source.OPENGGF).findFirst()
                .map(ModShelfBrowser::obtainable).orElse(waiting(snapshot))).toList();
    }

    private static boolean obtainable(Entry entry) {
        return entry.offered() != null && (entry.state() == State.AVAILABLE || entry.state() == State.NEEDS_GAME);
    }

    /** Our own list can't be used now, whether or not the other one answered. */
    private static boolean waiting(Snapshot snapshot) { return !snapshot.feed(Source.OPENGGF).usable(); }

    /** @param failed what a batch left out, for the player to read before the title reloads with the rest */
    private record Completion(Snapshot snapshot, PixelImage image, Map<String, ShelfException> failed, ShelfException problem) {
        Completion(Snapshot snapshot, PixelImage image) { this(snapshot, image, Map.of(), null); }
    }
    private final ModShelf market;
    private final List<ModDiscoverScreen.Listing> builtIns;
    private final Set<String> enabled;
    private final int installedCount;
    private Snapshot snapshot;
    private final String initialId;
    private boolean checking;
    private ModShelfScreen list;
    private Entry detail;
    private boolean fromInstalled, info, localDetail, offering;
    private Map<String, ModManifest> manifests = Map.of();

    private Set<String> cards = Set.of();

    void manifests(Map<String, ModManifest> values) { manifests = values; }
    /** The mods with a card on the title now. */
    void cards(Set<String> ids) { cards = ids; }

    void installedDetails() {
        fromInstalled = true;
        localDetail = selected().local() != null;
        detail = selected().entry();
    }

    private boolean showingDetails() { return detail != null || localDetail; }

    private boolean hasCard() { return enabled.contains(selected().id()) && cards.contains(selected().id()); }

    /** Leave space for Show card, or both Refresh and Import on an offline update. */
    private boolean rollbackInInfo() {
        return hasCard() || !fromInstalled && detail.source() == Source.OPENGGF
                && detail.state() == State.UPDATE_AVAILABLE && !snapshot.feed(detail.source()).usable();
    }

    private boolean canRollBack() {
        return detail != null && detail.installed() != null && !detail.usesBuiltIn() && detail.state() != State.ID_CONFLICT
                && detail.previous() != null && detail.state() != State.WITHDRAWN && !snapshot.feed(detail.source()).expired();
    }

    /** Where the player finds a mod on this device, or null. Only our own mods are known before they are on. */
    private String directions() {
        var item = selected();
        if (hasCard()) return text("menu.mods.discover.card_ready");
        if (enabled.contains(item.id()) || item.cover() == null
                || item.entry() != null && (item.entry().source() != Source.OPENGGF || !item.entry().playable())) return null;
        return ModDiscoverScreen.Listing.directions(item.id(), item.game());
    }

    private Action toggle() {
        return enabled.contains(selected().id()) ? Action.TURN_OFF : Action.TURN_ON;
    }
    private Action confirmation;
    private ShelfException error;
    /** The names a batch left out, while the ones it got still wait for the title to reload. */
    private String leftOut = "";
    /** The title must load what changed before or despite {@link #error}. */
    private boolean reloadAfter;

    private static final int REREADS = 6, FIRST_REREAD_TICKS = 15;
    /** A change ended without showing what is on the device now. Until a read does, leaving reloads the title. */
    private boolean unread;
    private FutureTask<Snapshot> rereading;
    private int rereads, rereadWait;
    /** Where the player asked to go while that read was running. A reload must not meet it at the shelf's lock. */
    private Result leaving;
    private int choice, offset, shot;
    private PixelImage image;
    private FutureTask<Completion> task;
    private Transfer transfer;
    private Action busy;
    private boolean cancelling, more;
    private static final int CANCEL_GUARD_TICKS = 20;
    private int cancelGuard;

    ModShelfBrowser(ModShelf market, Snapshot snapshot, List<ModDiscoverScreen.Listing> builtIns,
                    Set<String> enabled, int installedCount, String lastId) {
        this.market = market;
        this.builtIns = List.copyOf(builtIns);
        this.enabled = Set.copyOf(enabled);
        this.installedCount = installedCount;
        initialId = lastId;
        if (snapshot == null) {
            show(new Snapshot(List.of(), true, false), lastId);
            start(Action.CURRENT, null);
        } else show(snapshot, lastId);
    }

    private void show(Snapshot next, String lastId) {
        String activeQuery = list == null || busy == Action.IMPORT || busy == Action.GET_ALL ? "" : list.query();
        boolean keepSearchFocus = list != null && list.searchFocused() && busy == Action.REFRESH;
        boolean keepMore = checking && more && busy == Action.REFRESH && !offers(next);
        Action prevMoreAction = keepMore && !actions().isEmpty() ? actions().get(Math.min(choice, actions().size() - 1)) : null;
        if (list != null) list.close();
        snapshot = next;
        list = new ModShelfScreen(builtIns, next, enabled, installedCount, lastId, activeQuery, keepSearchFocus);
        detail = null;
        localDetail = false;
        more = keepMore;
        offering = offers(next);
        reset();
        if (keepMore && prevMoreAction != null) {
            int restored = actions().indexOf(prevMoreAction);
            if (restored >= 0) choice = restored;
        }
    }

    private boolean waiting() { return waiting(snapshot); }

    private List<Entry> wanted() {
        return offered(snapshot).stream().flatMap(mod -> snapshot.entries().stream().filter(entry ->
                entry.id().equals(mod.id()) && obtainable(entry))).toList();
    }

    private void reset() {
        info = false;
        confirmation = null;
        error = null;
        image = null;
        choice = offset = 0;
    }

    ModShelfScreen.Item selected() { return list.selected(); }
    String query() { return list.query(); }
    void applySearch(String next) { list.search(next); }
    Snapshot snapshot() { return snapshot; }
    Object feedbackState() {
        return List.of(selected() == null ? "" : selected().id(), list.query(), list.searchFocused(),
                offering, more, showingDetails(), info, error != null,
                confirmation != null, choice, offset, shot, busy(), image != null);
    }
    void importFailed() {
        reset();
        error = new ShelfException(Failure.STORAGE, "File picker unavailable");
    }
    boolean busy() { return task != null; }
    private boolean interactiveCheck() {
        return checking && !offering && !showingDetails() && error == null
                && (more || selected() != null || list.searching());
    }
    private boolean blocking() { return task != null && !interactiveCheck(); }
    PixelImage screenshot() { return image; }
    private boolean browsing() {
        return !offering && !more && !showingDetails() && error == null
                && (selected() != null || list.searching()) && !blocking();
    }
    PixelImage cover() { return browsing() || showingDetails() && image == null ? list.cover(market, fromInstalled) : null; }

    List<Action> actions() {
        if (blocking()) return transfer == null || cancelling ? List.of() : List.of(Action.CANCEL);
        if (confirmation != null) return List.of(Action.CANCEL, confirmation);
        if (error != null && (showingDetails() || reloadAfter)) return List.of(Action.BACK);
        if (info) {
            var extra = new ArrayList<Action>();
            if (localDetail && !fromInstalled) extra.add(Action.LESSON);
            if (fromInstalled && manifests.containsKey(selected().id())) extra.add(Action.REPORT);
            if (detail != null && !detail.screenshots().isEmpty() && detail.state() != State.WITHDRAWN)
                extra.add(Action.SCREENSHOTS);
            if (canRollBack() && rollbackInInfo()) extra.add(Action.ROLLBACK);
            extra.add(Action.BACK);
            return extra;
        }
        if (localDetail) return hasCard() ? List.of(Action.CARD, toggle(), Action.INFO, Action.BACK)
                : List.of(toggle(), Action.INFO, Action.BACK);
        if (offering && error == null)
            return offered(snapshot).isEmpty() ? List.of(Action.TOLD)
                    : waiting() ? List.of(Action.REFRESH, Action.IMPORT_ALL, Action.LATER, Action.FORGET)
                    : List.of(Action.GET_ALL, Action.LATER, Action.FORGET);
        if (more && error == null && list.hasMods()) {
            return list.searching()
                    ? List.of(Action.REFRESH, Action.IMPORT, Action.SEARCH, Action.CLEAR_SEARCH, Action.BACK)
                    : List.of(Action.REFRESH, Action.IMPORT, Action.SEARCH, Action.BACK);
        }
        if (error != null || detail == null) return List.of(Action.REFRESH, Action.IMPORT, Action.BACK);
        var actions = new ArrayList<Action>();
        if (snapshot.feed(detail.source()).usable()) {
            if (detail.state() == State.AVAILABLE) actions.add(Action.GET);
            if (detail.state() == State.UPDATE_AVAILABLE) actions.add(Action.UPDATE);
        } else if (detail.state() == State.AVAILABLE || detail.state() == State.UPDATE_AVAILABLE) {
            if (!fromInstalled) actions.add(Action.REFRESH);
            if (detail.source() == Source.OPENGGF) actions.add(Action.IMPORT);
        }
        if (detail.state() == State.NEEDS_GAME) actions.add(Action.LOCATE);
        if (actions.isEmpty() && detail.playable() && detail.state() != State.WITHDRAWN) {
            if (hasCard()) actions.add(Action.CARD);
            actions.add(toggle());
        }
        if (detail.installed() != null && !detail.usesBuiltIn() && detail.state() != State.ID_CONFLICT) {
            if (canRollBack() && !rollbackInInfo()) actions.add(Action.ROLLBACK);
            actions.add(Action.REMOVE);
        }
        actions.add(Action.INFO);
        actions.add(Action.BACK);
        return actions;
    }

    /** Called by the file chooser only after an explicit selection. */
    void importFile(PickedModPackage file) {
        if (!busy() && file != null) start(Action.IMPORT, file);
    }

    private void start(Action action, PickedModPackage file) {
        Entry shown = detail;
        int number = shot;
        List<Entry> wanted = wanted();
        List<Missing> declined = action == Action.TOLD ? heldBack(snapshot) : offered(snapshot);
        Transfer request = switch (action) {
            case CURRENT, REMOVE, ROLLBACK, FORGET -> null;
            default -> new Transfer();
        };
        reset();
        rereading = null; // This change ends with a newer read.
        cancelGuard = CANCEL_GUARD_TICKS;
        busy = action;
        transfer = request;
        cancelling = false;
        task = new FutureTask<>(() -> {
            if (action == Action.SCREENSHOTS)
                return new Completion(null, market.screenshot(shown.screenshots().get(number), request));
            try {
                return change(action, shown, wanted, declined, file, request);
            } catch (ShelfException failure) {
                if (action == Action.REFRESH) throw failure;
                // It may have changed something first, and even a cancelled import keeps the withdrawals of its
                // list, so show what is on the device and not what was there before.
                try {
                    return new Completion(market.current(), null, Map.of(), failure);
                } catch (ShelfException unreadable) {
                    throw failure; // finish() then keeps the read pending.
                }
            }
        });
        EngineThreads.start("mod-shelf", task);
    }

    private Completion change(Action action, Entry shown, List<Entry> wanted, List<Missing> declined,
                              PickedModPackage file, Transfer request) throws ShelfException {
        if (action == Action.GET_ALL || action == Action.IMPORT) {
            ModShelf.Batch got;
            try (file) { got = action == Action.IMPORT ? market.importFile(file.file(), request) : market.installAll(wanted, request); }
            return new Completion(got.snapshot(), null, got.failed(), got.failed().values().stream().findFirst().orElse(null));
        }
        Snapshot next = switch (action) {
            case CURRENT -> market.current();
            case REFRESH -> market.refresh(request);
            case GET, UPDATE -> market.install(shown, request);
            case FORGET -> market.forgetMissing(declined);
            case TOLD -> market.toldHeldBack(declined);
            case ROLLBACK -> market.rollback(shown);
            case REMOVE -> market.remove(shown);
            default -> throw new IllegalStateException(action.name());
        };
        return new Completion(next, null);
    }

    void checkOnOpen() {
        checking = true;
        start(Action.REFRESH, null);
    }

    private void clearTask() {
        checking = false;
        task = null;
        transfer = null;
        busy = null;
    }

    private Result finish() {
        try {
            Completion done = task.get();
            if (busy == Action.SCREENSHOTS) {
                if (!cancelling) image = done.image();
                return Result.NONE;
            }
            if (busy == Action.CURRENT) {
                show(done.snapshot(), initialId);
                return Result.CACHED;
            }
            unread = false;
            // Refresh can withdraw an installed copy even though the player did not install anything.
            boolean reload = !installedState(snapshot).equals(installedState(done.snapshot()));
            if (done.problem() != null && done.failed().isEmpty() && !reload) {
                if (done.problem().failure() != Failure.CANCELLED) error = done.problem();
                return Result.NONE; // Nothing happened, so the player stays on the same page.
            }
            reload |= busy != Action.REFRESH;
            String focus = selected() == null ? null : selected().id();
            if (busy == Action.IMPORT) {
                var before = installed(snapshot);
                focus = installed(done.snapshot()).stream().filter(item -> !before.contains(item))
                        .map(Entry::id).findFirst().orElse(focus);
            }
            show(done.snapshot(), focus);
            if (done.problem() != null && done.problem().failure() != Failure.CANCELLED) {
                leftOut = String.join(", ", done.failed().keySet());
                error = done.problem();
                reloadAfter = reload; // Once the player has read why.
                return Result.NONE;
            }
            return reload ? Result.RELOAD : Result.NONE;
        } catch (ExecutionException failed) {
            var reason = failed.getCause() instanceof ShelfException cause ? cause
                    : new ShelfException(Failure.UNKNOWN, "Unexpected marketplace failure");
            if (reason.failure() != Failure.CANCELLED) {
                error = reason;
                choice = offset = 0;
            }
            // A refresh can only be cancelled before it changes anything.
            if (busy != Action.SCREENSHOTS && busy != Action.CURRENT
                    && !(busy == Action.REFRESH && reason.failure() == Failure.CANCELLED)) {
                unread = true;
                rereads = 0;
                rereadWait = FIRST_REREAD_TICKS;
            }
            return Result.NONE;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return Result.CLOSE;
        } finally {
            clearTask();
        }
    }

    /** Reads the shelf again on the worker, up to {@link #REREADS} times, each after twice the wait. */
    private Result reread() {
        if (rereading == null) {
            if (rereads < REREADS && --rereadWait <= 0) {
                rereading = new FutureTask<>(market::current);
                EngineThreads.start("mod-shelf", rereading);
            }
            return Result.NONE;
        }
        if (!rereading.isDone()) return Result.NONE;
        Result going = leaving;
        leaving = null; // A built-in mod's lesson comes back to this page.
        try {
            Snapshot now = rereading.get();
            unread = false;
            if (installedState(snapshot).equals(installedState(now))) return going == null ? Result.NONE : going;
            var reason = error;
            show(now, selected() == null ? null : selected().id());
            if (reason == null) return Result.RELOAD;
            error = reason;
            reloadAfter = true; // Once the player has read why.
            return Result.NONE;
        } catch (ExecutionException stillUnread) {
            rereadWait = FIRST_REREAD_TICKS << ++rereads;
            return going == null ? Result.NONE : Result.RELOAD;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return Result.RELOAD;
        } finally {
            rereading = null;
        }
    }

    // A new offer or a reordered list does not change the code loaded at title.
    private record InstalledState(Version version, boolean playable, boolean withdrawn) { }

    private static Map<String, InstalledState> installedState(Snapshot snapshot) {
        var result = new java.util.HashMap<String, InstalledState>();
        for (var entry : installed(snapshot)) {
            result.put(entry.id(), new InstalledState(entry.installed(), entry.playable(), entry.state() == State.WITHDRAWN));
        }
        return result;
    }

    /** Downloads on this device. The list names the game's own copies only once it has been fetched. */
    private static List<Entry> installed(Snapshot snapshot) {
        return snapshot.entries().stream().filter(e -> e.installed() != null && !e.usesBuiltIn()).toList();
    }

    private Result back() {
        if (reloadAfter) return Result.RELOAD;
        if (info || image != null || confirmation != null || error != null) reset();
        else if (offering) { later = true; offering = false; reset(); }
        else if (fromInstalled) return Result.CLOSE;
        else if (showingDetails()) { detail = null; localDetail = false; reset(); }
        else if (more) { more = false; reset(); }
        else if (list.searching()) list.search("");
        else return Result.CLOSE;
        return Result.NONE;
    }

    Result update(MenuInput input, boolean touch, int dx, int dy, boolean accept, boolean options, boolean back) {
        if (unread && !busy()) {
            Result result = reread();
            if (result != Result.NONE || leaving != null) return result;
        }
        Result result = respond(input, touch, dx, dy, accept, options, back);
        if (!unread || Set.of(Result.NONE, Result.CACHED, Result.IMPORT, Result.LOCATE, Result.SEARCH).contains(result)) return result;
        if (rereading == null) return Result.RELOAD; // It checks every mod again before one can start.
        leaving = result;
        return Result.NONE;
    }

    private Result respond(MenuInput input, boolean touch, int dx, int dy, boolean accept, boolean options, boolean back) {
        int x = input.pointerX(), y = input.pointerY();
        boolean click = input.pointerClick();
        if (busy() && task.isDone()) {
            boolean wasInteractive = interactiveCheck();
            boolean wasBrowsing = browsing();
            boolean wasMore = wasInteractive && more;
            boolean wasSearchFocused = wasBrowsing && list.searchFocused();
            String preSelectedId = wasBrowsing && selected() != null ? selected().id() : null;
            DiscoverShelfView.Target preTabTarget = wasInteractive
                    ? DiscoverShelfView.target(input, installedCount) : DiscoverShelfView.Target.NONE;
            DiscoverShelfView.SearchTarget preSearchTarget = wasBrowsing && click
                    ? list.searchBarHit(input, touch) : DiscoverShelfView.SearchTarget.NONE;
            ModShelfScreen.Item preHitItem = wasBrowsing && click ? list.hitItem(input, touch) : null;
            String preClickedItemId = preHitItem == null ? null : preHitItem.id();
            Action preMoreAction = null;
            if (wasMore && click) {
                List<Action> preActions = actions();
                int[] preStarts = buttons(preActions);
                for (int i = 0; i < preActions.size(); i++) {
                    if (hit(x, y, i, preStarts)) { preMoreAction = preActions.get(i); break; }
                }
            } else if (wasMore && accept && !actions().isEmpty()) {
                preMoreAction = actions().get(Math.min(choice, actions().size() - 1));
            }
            Result done = finish();
            if (!wasInteractive || done != Result.NONE || error != null || !(browsing() || more)) return done;
            if (wasBrowsing) {
                if (click) {
                    if (preTabTarget == DiscoverShelfView.Target.MORE) {
                        more = true;
                        list.close();
                        reset();
                        return Result.NONE;
                    }
                    if (preTabTarget == DiscoverShelfView.Target.INSTALLED) return Result.INSTALLED;
                    if (preTabTarget == DiscoverShelfView.Target.DISCOVER) return Result.NONE;
                    if (preSearchTarget == DiscoverShelfView.SearchTarget.SEARCH) return Result.SEARCH;
                    if (preSearchTarget == DiscoverShelfView.SearchTarget.CLEAR) {
                        list.search("");
                        return Result.NONE;
                    }
                    if (preClickedItemId != null && list.selectId(preClickedItemId)) {
                        localDetail = selected().local() != null;
                        detail = selected().entry();
                        reset();
                        return Result.NONE;
                    }
                    return Result.NONE;
                }
                if (accept && !wasSearchFocused
                        && (preSelectedId == null || selected() == null || !preSelectedId.equals(selected().id()))) {
                    return Result.NONE;
                }
            } else if (wasMore) {
                if (click) {
                    if (preTabTarget == DiscoverShelfView.Target.DISCOVER) {
                        more = false;
                        reset();
                        return Result.NONE;
                    }
                    if (preTabTarget == DiscoverShelfView.Target.INSTALLED) return Result.INSTALLED;
                    if (preMoreAction == null) return Result.NONE;
                    int restored = actions().indexOf(preMoreAction);
                    if (restored < 0) return Result.NONE;
                    choice = restored;
                    click = false;
                    accept = true;
                } else if (accept && (preMoreAction == null || actions().indexOf(preMoreAction) < 0)) {
                    return Result.NONE;
                }
            }
        }
        if (busy()) {
            if (busy == Action.CURRENT && back) return Result.CLOSE;
            if (checking && back) {
                if (more) {
                    more = false;
                    reset();
                    return Result.NONE;
                }
                if (list.searching()) {
                    list.search("");
                    return Result.NONE;
                }
                if (transfer.cancel()) return Result.CLOSE;
                return Result.NONE;
            }
            if (checking && browsing()) {
                // Keep the cached cards usable. Once the marketplace commits we must consume its result.
                var target = DiscoverShelfView.target(input, installedCount);
                if (options || target == DiscoverShelfView.Target.MORE) {
                    more = true;
                    list.close();
                    reset();
                    return Result.NONE;
                }
                boolean searchAction = input.menuSearch()
                        || (accept && (list.searchFocused() || !list.hasVisibleItems()))
                        || (click && list.searchBarHit(input, touch) != DiscoverShelfView.SearchTarget.NONE);
                if (searchAction) {
                    return switch (list.update(input, touch, 0, 0, accept, false)) {
                        case SEARCH -> Result.SEARCH;
                        default -> Result.NONE;
                    };
                }
                boolean openDetails = (accept && list.hasVisibleItems() && !list.searchFocused())
                        || (click && list.hitItem(input, touch) != null);
                boolean switchTab = dx != 0 || input.horizontalSwipe() != 0
                        || target == DiscoverShelfView.Target.INSTALLED;
                if (openDetails || switchTab) {
                    if (!transfer.cancel()) return Result.NONE;
                    clearTask();
                } else {
                    list.update(input, touch, 0, dy, false, false);
                    return Result.NONE;
                }
            }
        }
        if (blocking()) {
            // Get and Cancel share a hit target. Back stays available from the first frame.
            List<Action> cancel = actions();
            boolean cancelPressed = cancelGuard == 0 && (accept || click && !cancel.isEmpty() && hit(x, y, 0, buttons(cancel)));
            if (cancelGuard > 0) cancelGuard--;
            if (transfer != null && !cancelling && (back || cancelPressed)) {
                // Even a late Cancel must consume the committed snapshot and reload.
                transfer.cancel();
                cancelling = true;
            }
            return Result.NONE;
        }
        if (back) return back();
        var target = DiscoverShelfView.target(input, installedCount);
        if (browsing()) {
            if (options || target == DiscoverShelfView.Target.MORE) {
                more = true;
                list.close();
                return Result.NONE;
            }
            return switch (list.update(input, touch, dx, dy, accept, false)) {
                case CLOSE -> Result.CLOSE;
                case INSTALLED -> Result.INSTALLED;
                case SEARCH -> Result.SEARCH;
                case NONE -> Result.NONE;
                case DETAILS -> {
                    localDetail = selected().local() != null;
                    detail = selected().entry();
                    reset();
                    yield Result.NONE;
                }
            };
        }
        if (image == null && error == null && confirmation == null
                && (target == DiscoverShelfView.Target.DISCOVER || target == DiscoverShelfView.Target.INSTALLED)) {
            if (fromInstalled) return target == DiscoverShelfView.Target.INSTALLED ? Result.CLOSE : Result.DISCOVER;
            if (target == DiscoverShelfView.Target.INSTALLED) {
                if (checking) {
                    if (!transfer.cancel()) return Result.NONE;
                    clearTask();
                }
                later |= offering;
                return Result.INSTALLED;
            }
            localDetail = false;
            more = false;
            detail = null;
            reset();
            return Result.NONE;
        }
        if (showingDetails() && error == null && confirmation == null && image == null &&
                (options || target == DiscoverShelfView.Target.MORE)) {
            info = !info;
            choice = offset = 0;
            return Result.NONE;
        }
        if (input.horizontalSwipe() != 0) dx = -input.horizontalSwipe();
        if (image != null) {
            if (accept || click && y >= actionY()) return back();
            if (click) dx = x < 160 ? -1 : 1;
            if (dx != 0 && detail.screenshots().size() > 1) {
                shot = Math.floorMod(shot + dx, detail.screenshots().size());
                start(Action.SCREENSHOTS, null);
            }
            return Result.NONE;
        }
        if (input.wheel() != 0) dy = -input.wheel();
        offset = Math.clamp(offset + dy, 0, Math.max(0, lines().size() - visible()));
        List<Action> actions = actions();
        choice = Math.floorMod(choice + dx, actions.size());
        int[] starts = buttons(actions);
        for (int i = 0; click && i < actions.size(); i++) {
            if (hit(x, y, i, starts)) { choice = i; accept = true; }
        }
        if (!accept) return Result.NONE;
        Action action = actions.get(choice);
        switch (action) {
            case BACK, CANCEL -> { return back(); }
            case LOCATE -> { return Result.LOCATE; }
            case IMPORT, IMPORT_ALL -> {
                if (checking) {
                    if (!transfer.cancel()) return Result.NONE;
                    clearTask();
                }
                return Result.IMPORT;
            }
            case TURN_ON, TURN_OFF -> { return Result.TOGGLE; }
            case CARD -> { return Result.CARD; }
            case LESSON -> { info = false; choice = offset = 0; return Result.BUILT_IN; }
            case REPORT -> { return Result.REPORT; }
            case SEARCH -> { more = false; reset(); return Result.SEARCH; }
            case CLEAR_SEARCH -> { more = false; reset(); list.search(""); return Result.NONE; }
            case INFO -> { info = true; choice = offset = 0; }
            case SCREENSHOTS -> { shot = 0; start(action, null); }
            case LATER -> { return back(); }
            case REFRESH -> {
                if (checking) {
                    if (!transfer.cancel()) return Result.NONE;
                    clearTask();
                }
                start(action, null);
            }
            case GET, GET_ALL, TOLD -> start(action, null);
            case UPDATE, ROLLBACK, REMOVE, FORGET -> {
                if (confirmation == action) start(action, null);
                else { confirmation = action; choice = offset = 0; }
            }
        }
        return Result.NONE;
    }

    private static int pitch() { return Math.max(11, compactLineHeight() + 1); }
    private static int actionY() { return FOOTER_Y - Math.max(26, pitch() + 11); }
    private int panelY() { return !showingDetails() ? 35 : 109; }
    private int panelHeight() { return actionY() - panelY() - 8; }
    /** Space above the text. The tallest scripts give up a pixel or two of it for a third line. */
    private int inset() { return Math.clamp(panelHeight() - 3 * pitch(), 3, 6); }
    private int visible() { return Math.max(1, (panelHeight() - inset()) / pitch()); }
    /** Where each button starts, and where the next one would. Equal widths, unless a caption needs more than its share. */
    private static int[] buttons(List<Action> actions) {
        int count = actions.size();
        int[] needs = actions.stream().mapToInt(action -> compactWidth(action.caption()) + 14).toArray();
        int sum = java.util.Arrays.stream(needs).sum();
        boolean equal = java.util.Arrays.stream(needs).allMatch(need -> need <= 308 / count);
        int[] starts = new int[count + 1];
        starts[0] = 8;
        for (int i = 0, used = 0; i < count; i++) {
            used += needs[i];
            starts[i + 1] = 8 + (equal ? 308 * (i + 1) / count : sum > 308 ? 308 * used / sum : used + (308 - sum) * (i + 1) / count);
        }
        return starts;
    }

    private static boolean hit(int x, int y, int i, int[] starts) {
        return over(x, y, starts[i], actionY(), starts[i + 1] - starts[i] - 4, FOOTER_Y - actionY() - 7);
    }

    private static String release(Version version) { return release(null, version); }

    private static String release(Version previous, Version version) {
        String number = previous == null ? version.number() : previous.number() + " → v" + version.number();
        return text("menu.mods.catalogue.release", Map.of("version", number, "size", megabytes(version.bytes())));
    }

    private static String megabytes(long bytes) {
        var format = java.text.NumberFormat.getNumberInstance(UiMessages.locale());
        format.setMaximumFractionDigits(1);
        return (bytes < 100_000 ? "<" + format.format(0.1) : format.format(bytes / 1_000_000.0)) + " MB";
    }

    private String failure() {
        return switch (error.failure()) {
            case OFFLINE -> text("menu.mods.catalogue.noFeed");
            case LIST_EXPIRED -> text("menu.mods.catalogue.old");
            case NOT_ENOUGH_SPACE -> text("menu.mods.discover.space") + " " + ModCatalogueScreen.size(error.bytesNeeded());
            case NOT_OFFICIAL -> text("menu.mods.discover.not_marketplace");
            case BAD_DOWNLOAD -> text("menu.mods.discover.invalid");
            case WITHDRAWN -> text("menu.mods.catalogue.withdrawnNote");
            case NOT_SUPPORTED -> text("mutator.menu.not_supported_here");
            case NEEDS_MOD -> text("menu.mods.missing_dependency", Map.of("id", error.needs()));
            case BUSY -> text("menu.mods.catalogue.inUse");
            case STORAGE -> text("menu.mods.catalogue.inaccessible");
            case CHANGED, CANCELLED, UNKNOWN -> text("menu.mods.catalogue.retry");
        };
    }

    private static void requirements(List<String> lines, String game, ModManifest manifest) {
        if (game != null && !"any".equals(game)) {
            String name = switch (game) {
                case "s1", "s2", "s3k", "scd" -> text("settings.value." + game);
                default -> game;
            };
            lines.add(text("menu.mods.catalogue.needs", Map.of("game", name)));
        }
        if (manifest != null) for (var dependency : manifest.dependencies())
            lines.add(text("menu.mods.catalogue.needs", Map.of("game", dependency.id() + " " + dependency.versionRange())));
    }

    List<String> lines() {
        List<String> paragraphs = new ArrayList<>();
        if (error != null) {
            paragraphs.add(failure());
            if (error.failure() == Failure.NOT_OFFICIAL) paragraphs.add(android ? text("menu.mods.discover.marketplace_only")
                    : text("menu.mods.discover.own_mod", Map.of("entry", text("hub.ui.import_content"))));
            if (!leftOut.isEmpty()) paragraphs.add(leftOut);
        }
        else if (blocking()) {
            long total = transfer == null ? 0 : transfer.total();
            long done = transfer == null ? 0 : transfer.done();
            paragraphs.add(text(switch (busy) {
                case CURRENT, REFRESH -> "menu.mods.catalogue.loading";
                case SCREENSHOTS -> "menu.mods.catalogue.imageBusy";
                case REMOVE, ROLLBACK, FORGET -> "menu.mods.catalogue.applying";
                case GET, UPDATE, GET_ALL -> total == 0 || done < total
                        ? "menu.mods.discover.downloading" : "menu.mods.catalogue.busy";
                default -> "menu.mods.catalogue.busy";
            }));
            if (total > 0) {
                paragraphs.add(ModCatalogueScreen.size(done) + " / " + ModCatalogueScreen.size(total));
            } else if (done > 0) {
                paragraphs.add(ModCatalogueScreen.size(done));
            }
        } else if (confirmation != null) {
            paragraphs.add(confirmation.caption());
            if (confirmation == Action.FORGET) paragraphs.add(text("menu.mods.missing.forget_note"));
            else if (confirmation == Action.REMOVE) {
                if (detail.builtIn() != null)
                    paragraphs.add(text("menu.mods.discover.builtin") + " · v" + detail.builtIn().number());
                paragraphs.add(text("menu.mods.discover.keep"));
            } else paragraphs.add(release(detail.installed(),
                    confirmation == Action.UPDATE ? detail.offered() : detail.previous()));
        } else if (info) {
            paragraphs.add(text("menu.mods.catalogue.packageId", Map.of("id", selected().id())));
        } else if (localDetail) {
            var manifest = selected().local().manifest();
            paragraphs.add("v" + manifest.version());
            if (directions() != null) paragraphs.add(directions());
            requirements(paragraphs, manifest.baseGame(), manifest);
            paragraphs.add(manifest.description());
        } else if (offering && offered(snapshot).isEmpty()) {
            paragraphs.add(text("menu.mods.missing.held", Map.of("names", names(heldBack(snapshot)))));
            paragraphs.add(text("menu.mods.missing.held_note"));
            if (!android) paragraphs.add(text("menu.mods.missing.held_keep"));
        } else if (offering) {
            paragraphs.add(text("menu.mods.missing.title"));
            paragraphs.add(text("menu.mods.missing.note"));
            if (waiting()) paragraphs.add(text(snapshot.feed(Source.OPENGGF).offline() ? "menu.mods.missing.offline" : "menu.mods.catalogue.old"));
            else paragraphs.add(text("menu.mods.missing.size", Map.of("size",
                    megabytes(wanted().stream().mapToLong(entry -> entry.offered().bytes()).sum()))));
            var offered = offered(snapshot);
            paragraphs.add(waiting() ? names(offered) : String.join(", ", wanted().stream().map(Entry::name).toList()));
            var others = snapshot.missing().stream().filter(mod -> !mod.heldBack() && !offered.contains(mod)).toList();
            if (!others.isEmpty()) paragraphs.add(text("menu.mods.missing.unavailable", Map.of("names", names(others))));
            var held = heldBack(snapshot); // Explained on a page of its own, after this offer.
            if (!held.isEmpty()) paragraphs.add(text("menu.mods.missing.held", Map.of("names", names(held))));
        } else if (detail == null) {
            String problem = ModShelfScreen.problem(ModShelfScreen.failedFeed(snapshot));
            if (!problem.isEmpty()) paragraphs.add(problem);
            else paragraphs.add(text(snapshot.offline() ? "menu.mods.catalogue.noFeed" :
                    snapshot.expired() ? "menu.mods.catalogue.old" : more ? "menu.mods.merge.actions" : "menu.mods.discover.empty"));
        } else {
            if (detail.state() == State.UPDATE_AVAILABLE && !fromInstalled)
                paragraphs.add(release(detail.installed(), detail.offered()));
            else if (detail.installed() != null) paragraphs.add(release(detail.installed()));
            else if (detail.offered() != null) paragraphs.add(release(detail.offered()));
            if (directions() != null) paragraphs.add(directions());
            String game = detail.state() == State.NEEDS_GAME ? detail.needs() : detail.baseGame();
            requirements(paragraphs, game, manifests.get(detail.id()));
            if (detail.state() == State.WITHDRAWN) paragraphs.add(text("menu.mods.catalogue.withdrawnNote"));
            else if (detail.state() == State.ID_CONFLICT) paragraphs.add(text("menu.mods.catalogue.blocked"));
            else if (detail.state() == State.NEEDS_MOD) paragraphs.add(text("menu.mods.missing_dependency", Map.of("id", detail.needs())));
            else if (detail.state() != State.NEEDS_GAME && !detail.needs().isBlank()) paragraphs.add(list.selected().row(false, snapshot, Map.of()).state() + " · " + detail.needs());
            else if (detail.state() == State.WAITING_FOR_UPDATE) paragraphs.add(text("menu.mods.discover.waiting"));
            // Installed shows the saved list, which says nothing about being online.
            if (!fromInstalled && !snapshot.feed(detail.source()).usable()) {
                String problem = ModShelfScreen.problem(snapshot.feed(detail.source()));
                paragraphs.add(problem.isEmpty() ? text("menu.mods.catalogue.offline") : problem);
            }
            paragraphs.add(detail.summary());
        }
        return paragraphs.stream().flatMap(p -> MenuStyle.wrap(p, 284, COMPACT).stream()).toList();
    }

    void render(PixelFont font, boolean touch, MenuInput input, Map<String, Boolean> games, int ticks) {
        if (browsing()) { list.render(font, touch, input, games, ticks); return; }
        String title = image == null ? text("menu.mods.discover.title") : detail.name();
        if (image == null) DiscoverShelfView.header(font, ModShelfScreen.header(snapshot, games, installedCount, fromInstalled), fromInstalled, ticks);
        else page(font, 320, MenuStyle.pageText(title, 296, 1, ticks), null, null);
        boolean scrollable = false;
        if (image != null) {
            String caption = text("menu.mods.catalogue.images", Map.of("number", shot + 1,
                    "count", detail.screenshots().size()));
            compact(font, MenuStyle.pageText(caption, 296, COMPACT, ticks), 12, actionY(), CYAN);
        } else {
            List<String> lines = lines();
            scrollable = lines.size() > visible();
            offset = Math.min(offset, Math.max(0, lines.size() - visible()));
            if (showingDetails()) list.feature(font, games, ticks);
            int top = panelY(), height = panelHeight();
            fill(font, 8, top, 304, height, NAVY);
            outline(font, 8, top, 304, height, EDGE, 1, 1);
            for (int i = 0; i < visible() && i + offset < lines.size(); i++)
                compact(font, lines.get(i + offset), 15, top + inset() + i * pitch(), error != null ? AMBER : i == 0 ? CYAN : TEXT);
            scrollbar(font, 305, top + 5, height - 10, offset, visible(), lines.size());
            if (blocking() && transfer != null && transfer.total() > 0) {
                int width = (int) Math.clamp(284.0 * transfer.done() / transfer.total(), 0, 284);
                fill(font, 16, actionY() - 22, 284, 6, HEAD);
                if (width > 0) fill(font, 16, actionY() - 22, width, 6, CYAN);
            }
            List<Action> actions = actions();
            int[] starts = buttons(actions);
            for (int i = 0; i < actions.size(); i++) {
                int width = starts[i + 1] - starts[i] - 4;
                String caption = MenuStyle.pageText(actions.get(i).caption(), width - 10, COMPACT, ticks);
                button(font, starts[i], actionY(), width, FOOTER_Y - actionY() - 7,
                        caption, i == choice, false, ticks);
            }
        }
        var hints = new ArrayList<Hint>();
        if (!blocking()) {
            if (scrollable) hints.add(new Hint(input.verticalKey(), text("menu.mods.merge.read")));
            hints.add(new Hint(input.horizontalKey(), text("menu.mods.merge.choose")));
            if (image == null) hints.add(new Hint(input.confirmLabel(), text("menu.mods.merge.select")));
        }
        if (!blocking() || busy == Action.CURRENT || transfer != null && !cancelling)
            hints.add(new Hint(input.backLabel(), text(blocking() && busy != Action.CURRENT ? "menu.mods.catalogue.cancel" : "menu.mods.merge.back")));
        footer(font, 320, null, hints, input.controller(), ticks);
    }

    @Override public void close() {
        list.close();
        if (busy == Action.CURRENT) task.cancel(true);
        if (transfer != null) transfer.cancel();
        image = null;
    }
}
