package com.openggf.mods.catalogue;

import com.openggf.mods.ModCatalogEntry;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.ModState;
import com.openggf.mods.ModStateSaveResult;
import com.openggf.mods.ModStateStore;
import com.openggf.mods.catalogue.CatalogueStore.Checked;
import com.openggf.mods.catalogue.ModCatalogue.Official;
import com.openggf.mods.catalogue.ModCatalogue.Release;
import com.openggf.mods.catalogue.ModCatalogue.Screenshot;
import com.openggf.mods.marketplace.ModShelf;
import com.openggf.platform.image.PixelImage;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.SocketTimeoutException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;

/** The official marketplace and the reviewed data catalogue as one shelf. An official mod hides a data pack with its ID. */
public final class CatalogueShelf implements ModShelf {
    private static final Logger LOG = Logger.getLogger(CatalogueShelf.class.getName());
    private final CatalogueClient official;
    private final CatalogueClient data;
    private final Predicate<String> ownsGame;
    private final ModStateStore preferences;
    /** Publish both feeds together, only after the transfer commits. */
    private Map<CatalogueClient, Check> checks = Map.of();

    /**
     * @param official         null when this build has no official feed
     * @param data             null when this build has no reviewed data feed
     * @param ownsGame         whether the player has added the stock game with this code
     */
    public CatalogueShelf(CatalogueClient official, CatalogueClient data, Path mods, Predicate<String> ownsGame) {
        this.official = official;
        this.data = data;
        this.ownsGame = Objects.requireNonNull(ownsGame, "ownsGame");
        preferences = new ModStateStore(mods);
    }

    @Override public synchronized Snapshot current() throws ShelfException {
        return run(() -> {
            var entries = new LinkedHashMap<String, Entry>();
            var feeds = new java.util.EnumMap<Source, Feed>(Source.class);
            boolean listed = false, expired = true;
            for (var client : clients()) {
                var check = checks.getOrDefault(client, Check.UNCHECKED);
                var shelf = client.shelf(check != Check.ONLINE);
                feeds.put(client == official ? Source.OPENGGF : Source.REVIEWED_DATA,
                        new Feed(check, shelf.index() != null && shelf.expired()));
                listed |= shelf.index() != null;
                expired &= shelf.expired();
                for (Entry entry : entries(client, shelf)) entries.putIfAbsent(entry.id(), entry);
            }
            return new Snapshot(List.copyOf(entries.values()), !checks.containsValue(Check.ONLINE), listed && expired, missing(entries), feeds);
        });
    }

    /**
     * The same question at start-up, from what is on this device. It leaves out mods which the saved list cannot
     * give this player, so that nothing points them to an empty offer. A mod which is held back counts until they were told.
     */
    public boolean missesBundled(ModState choices, List<? extends ModCatalogEntry> scanned) {
        if (official == null) return false;
        var present = scanned.stream().filter(ModDescriptor.class::isInstance)
                .map(entry -> ((ModDescriptor) entry).manifest().id()).collect(java.util.stream.Collectors.toSet());
        var missed = choices.entries().stream().filter(choice -> choice.enabled() && !present.contains(choice.id())
                && FormerlyBundled.NAMES.containsKey(choice.id())).map(ModState.Entry::id)
                .collect(java.util.stream.Collectors.partitioningBy(
                        id -> FormerlyBundled.heldBack.contains(id) && !official.lists(id)));
        return !official.told().containsAll(missed.get(true)) || !missed.get(false).isEmpty() && official.mayOffer(missed.get(false));
    }

    private List<Missing> missing(Map<String, Entry> entries) throws IOException {
        if (official == null) return List.of();
        var added = official.claimed();
        var told = official.told();
        return preferences.load().state().entries().stream().filter(choice -> choice.enabled()
                        && FormerlyBundled.NAMES.containsKey(choice.id()) && official.builtIn(choice.id()) == null
                        && !added.contains(choice.id()))
                .filter(choice -> !entries.containsKey(choice.id()) || entries.get(choice.id()).installed() == null)
                .sorted(java.util.Comparator.comparingInt(ModState.Entry::order))
                .map(choice -> new Missing(choice.id(), FormerlyBundled.NAMES.get(choice.id()),
                        FormerlyBundled.heldBack.contains(choice.id()) && !entries.containsKey(choice.id())))
                .filter(mod -> !mod.heldBack() || !told.contains(mod.id())).toList();
    }

    @Override public Batch installAll(List<Entry> shown, Transfer transfer) throws ShelfException {
        var failed = each(shown, Entry::name, entry -> entry.offered().bytes(), this::install, transfer);
        return new Batch(current(), failed);
    }

    private interface Step<T> { void run(T item, Transfer transfer) throws ShelfException; }

    /** Gets each one it can. Returns what went wrong with the others by name, and throws only if it got none. */
    private static <T> Map<String, ShelfException> each(List<T> items, java.util.function.Function<T, String> name,
            java.util.function.ToLongFunction<T> size, Step<T> step, Transfer transfer) throws ShelfException {
        long total = items.stream().mapToLong(size).sum(), done = 0;
        var failed = new LinkedHashMap<String, ShelfException>();
        ShelfException stopped = null;
        for (T item : items) {
            if (stopped != null) {
                failed.put(name.apply(item), stopped);
                continue;
            }
            try {
                transfer.advance(done, total);
                step.run(item, transfer.step(done, total));
            } catch (ShelfException failure) {
                failed.put(name.apply(item), failure);
                LOG.log(Level.INFO, "Did not get " + name.apply(item) + ": " + failure.failure(), failure);
                if (Set.of(Failure.CANCELLED, Failure.OFFLINE, Failure.NOT_ENOUGH_SPACE, Failure.LIST_EXPIRED)
                        .contains(failure.failure())) stopped = failure;
            }
            done += size.applyAsLong(item);
        }
        if (!failed.isEmpty() && failed.size() == items.size()) throw failed.values().iterator().next();
        return failed;
    }

    @Override public Snapshot forgetMissing(List<Missing> shown) throws ShelfException {
        var ids = current().missing().stream().filter(shown::contains).map(Missing::id).toList();
        run(() -> {
            var saved = preferences.load();
            if (saved.message().isPresent()) throw new IOException("Cannot read mod preferences");
            var state = saved.state();
            if (preferences.save(new ModState(state.formatVersion(), state.entries().stream()
                    .map(entry -> ids.contains(entry.id()) ? new ModState.Entry(entry.id(), false, entry.order()) : entry)
                    .toList())) instanceof ModStateSaveResult.Failed failure) throw new IOException(failure.message());
            return null;
        });
        return current();
    }

    @Override public Snapshot toldHeldBack(List<Missing> shown) throws ShelfException {
        run(() -> {
            official.tell(shown.stream().filter(Missing::heldBack).map(Missing::id).toList());
            return null;
        });
        return current();
    }

    @Override public Snapshot refresh(Transfer transfer) throws ShelfException {
        return run(() -> {
            var results = new LinkedHashMap<CatalogueClient, Check>();
            var lists = new LinkedHashMap<CatalogueClient, CatalogueClient.Fetched>();
            for (var client : clients()) {
                transfer.advance(0, 0);
                try {
                    lists.put(client, client.fetch());
                } catch (IOException failure) {
                    if (cancelled(failure)) throw failure;
                    results.put(client, failure instanceof SocketTimeoutException ? Check.TIMEOUT
                            : failure instanceof javax.net.ssl.SSLException ? Check.TLS : Check.CONNECTION);
                    LOG.log(Level.FINE, "Catalogue refresh failed, keeping the signed copy", failure);
                }
            }
            // Download outside the lock. A local reader must see the same check and saved list.
            synchronized (this) {
                transfer.commit();
                for (var list : lists.entrySet()) {
                    try {
                        list.getKey().accept(list.getValue());
                        results.put(list.getKey(), Check.ONLINE);
                    } catch (IOException refused) {
                        results.put(list.getKey(), refusal(refused));
                        LOG.log(Level.WARNING, "Refused a downloaded catalogue, keeping the signed copy", refused);
                    }
                }
                checks = Map.copyOf(results);
                return current();
            }
        });
    }

    private static Check refusal(IOException failure) {
        if (failure instanceof ShelfException known) {
            if (known.failure() == Failure.LIST_EXPIRED) return Check.EXPIRED;
            if (known.failure() == Failure.BUSY) return Check.BUSY;
        }
        return failure instanceof java.nio.file.FileSystemException ? Check.STORAGE : Check.REFUSED;
    }

    @Override public Snapshot install(Entry shown, Transfer transfer) throws ShelfException {
        run(() -> {
            var client = client(shown);
            var shelf = client.shelf(false);
            Release offered = shelf.index() == null ? null : shelf.index().release(shown.id());
            if (shown.offered() == null || offered == null || !shown.offered().sha256().equals(offered.sha256()))
                throw new ShelfException(Failure.CHANGED, "Offer changed for " + shown.id());
            client.install(offered, installed(shelf, shown), transfer);
            return null;
        });
        return current();
    }

    @Override public Snapshot rollback(Entry shown) throws ShelfException {
        run(() -> {
            var client = client(shown);
            var shelf = client.shelf(false);
            Release installed = installed(shelf, shown);
            Release previous = installed == null ? null : shelf.installed().get(shown.id()).previous();
            if (shown.previous() == null || previous == null || !shown.previous().sha256().equals(previous.sha256()))
                throw new ShelfException(Failure.CHANGED, "Previous version changed for " + shown.id());
            client.rollback(installed, previous);
            return null;
        });
        return current();
    }

    @Override public Snapshot remove(Entry shown) throws ShelfException {
        run(() -> {
            var client = client(shown);
            Release installed = installed(client.shelf(false), shown);
            if (installed == null || shown.usesBuiltIn())
                throw new ShelfException(Failure.CHANGED, "Not installed: " + shown.id());
            client.remove(installed);
            return null;
        });
        return current();
    }

    @Override public Batch importFile(Path file, Transfer transfer) throws ShelfException {
        var failed = new LinkedHashMap<String, ShelfException>();
        run(() -> {
            if (official == null) throw new ShelfException(Failure.NOT_SUPPORTED, "No official marketplace in this build");
            try (var download = official.open(file)) {
                failed.putAll(each(download.wanted(), Release::name, Release::size,
                        (release, step) -> run(() -> { download.install(release, step); return null; }), transfer));
            }
            return null;
        });
        return new Batch(current(), failed);
    }

    @Override public PixelImage screenshot(Screenshot screenshot, Transfer transfer) throws ShelfException {
        return picture(screenshot, transfer, false);
    }

    @Override public PixelImage cachedCover(Screenshot shot, Transfer transfer) throws ShelfException {
        return picture(shot, transfer, true);
    }

    private PixelImage picture(Screenshot screenshot, Transfer transfer, boolean offline) throws ShelfException {
        return run(() -> {
            transfer.advance(0, screenshot.size());
            IOException failure = null;
            for (var client : clients()) {
                try {
                    PixelImage image = client.preview(screenshot, offline);
                    transfer.advance(screenshot.size(), screenshot.size());
                    return image;
                } catch (IOException missing) {
                    if (cancelled(missing)) throw missing;
                    if (failure == null || missing instanceof ShelfException) failure = missing;
                }
            }
            throw new ShelfException(Failure.OFFLINE, "Picture unavailable", 0, failure);
        });
    }

    @Override public List<ModCatalogEntry> launchable() {
        var entries = new ArrayList<ModCatalogEntry>();
        var ids = new HashSet<String>();
        for (var client : clients()) {
            for (var entry : client.scanInstalled())
                if (!(entry instanceof ModDescriptor mod) || ids.add(mod.manifest().id())) entries.add(entry);
        }
        return List.copyOf(entries);
    }

    private List<CatalogueClient> clients() {
        return Arrays.asList(official, data).stream().filter(Objects::nonNull).toList();
    }

    private CatalogueClient client(Entry shown) throws ShelfException {
        var client = shown.source() == Source.OPENGGF ? official : data;
        if (client == null) throw new ShelfException(Failure.CHANGED, "This build has no such catalogue");
        return client;
    }

    /** The installed copy the player was shown, or null when they were shown none. */
    private static Release installed(CatalogueClient.Shelf shelf, Entry shown) throws ShelfException {
        var installed = shelf.installed().get(shown.id());
        // A stored copy which gave way to the built-in one is replaced by the next version.
        if (shown.usesBuiltIn()) return installed == null ? null : installed.current();
        if (installed == null ? shown.installed() != null : shown.installed() == null
                || !shown.installed().sha256().equals(installed.current().sha256()))
            throw new ShelfException(Failure.CHANGED, "Installed version changed for " + shown.id());
        return installed == null ? null : installed.current();
    }

    private List<Entry> entries(CatalogueClient client, CatalogueClient.Shelf shelf) throws IOException {
        Map<String, Checked> checked = CatalogueClient.byId(client.check());
        Set<String> claimed = client.claimed();
        var ids = new ArrayList<String>();
        if (shelf.index() != null) shelf.index().releases().forEach(item -> ids.add(item.id()));
        if (client == official) ids.removeAll(CatalogueClient.GAME_ONLY);
        for (String id : shelf.installed().keySet()) if (!ids.contains(id)) ids.add(id);
        var entries = new ArrayList<Entry>();
        for (String id : ids) {
            Entry entry = entry(client, shelf, id, checked, claimed.contains(id));
            if (entry != null) entries.add(entry);
        }
        return entries;
    }

    private Entry entry(CatalogueClient client, CatalogueClient.Shelf shelf, String id, Map<String, Checked> installed,
                        boolean claimed) throws IOException {
        Checked checked = installed.get(id);
        boolean code = client == official;
        Release listed = shelf.index() == null ? null : shelf.index().release(id);
        var have = shelf.installed().get(id);
        Release shown = listed != null ? listed : have.current();
        Official details = listed != null ? shelf.index().official(listed) : checked == null ? null : checked.official();
        if (code && details == null) {
            LOG.warning("Cannot describe the damaged copy of " + id + " until a new list arrives");
            return null;
        }
        boolean playable = !claimed && checked != null && checked.entry() instanceof ModDescriptor;
        Version own = client.builtIn(id);
        boolean ownInUse = own != null && !claimed && !playable;
        if (ownInUse && listed == null) return null; // The game describes its own copy.
        Version offered = null;
        State blocked = null;
        String needs = "";
        if (listed != null) {
            if (code && details.unavailable().containsKey(client.device().platform())) {
                blocked = State.NOT_ON_THIS_DEVICE;
                needs = details.unavailable().get(client.device().platform());
            } else if (client.device().runs(shelf.index(), listed)) {
                String missing = client.missing(details, shelf.index(), installed);
                if (missing == null) offered = version(listed);
                else {
                    blocked = State.NEEDS_MOD;
                    needs = missing;
                }
            }
            else if (!code || !client.device().newEnough(details)) {
                blocked = State.NEEDS_NEWER_ENGINE;
                needs = code ? details.minimumEngine() : listed.engineApiRange();
            } else if (have == null) return null; // Made for an older engine line, so there is nothing to offer.
        }
        boolean game = shown.baseGame().equals("any") || ownsGame.test(shown.baseGame());
        State state;
        if (claimed) state = State.ID_CONFLICT;
        else if (ownInUse) state = offered != null && client.beatsBuiltIn(listed) ? State.UPDATE_AVAILABLE
                : game ? State.INSTALLED : State.NEEDS_GAME;
        else if (have == null) state = blocked != null ? blocked : game ? State.AVAILABLE : State.NEEDS_GAME;
        else if (offered != null && (client.updates(listed, have.current())
                || code && !playable && listed.equals(have.current()))) state = State.UPDATE_AVAILABLE;
        else if (!playable) state = shelf.withdrawn(have.current()) ? State.WITHDRAWN : State.WAITING_FOR_UPDATE;
        else state = game ? State.INSTALLED : State.NEEDS_GAME;
        if (state == State.NEEDS_GAME) needs = shown.baseGame();
        else if (state != blocked) needs = "";
        if ((have != null || ownInUse) && state != State.UPDATE_AVAILABLE) offered = null;
        Release previous = have == null || ownInUse || have.previous() == null || shelf.withdrawn(have.previous())
                || !client.beatsBuiltIn(have.previous()) ? null : have.previous();
        List<Screenshot> pictures = shelf.index() == null ? List.of() : shelf.index().listings().stream()
                .filter(item -> item.id().equals(id)).findFirst().map(ModCatalogue.Listing::screenshots).orElse(List.of());
        var requires = new ArrayList<Requirement>();
        if (code) details.requires().forEach((mod, version) -> requires.add(new Requirement(mod, version)));
        return new Entry(id, code ? Source.OPENGGF : Source.REVIEWED_DATA, Kind.valueOf(shown.kind().name()),
                shown.name(), shown.description(), shown.authors(), shown.baseGame(), code ? details.cover() : null, pictures,
                offered, ownInUse ? own : have == null ? null : version(have.current()),
                previous == null ? null : version(previous), state, (playable || ownInUse) && game, needs, requires,
                code ? details.whatsNew() : "", own);
    }

    private static Version version(Release release) {
        return new Version(release.version(), release.size(), release.sha256());
    }

    private static boolean cancelled(IOException failure) {
        return failure instanceof ShelfException known ? known.failure() == Failure.CANCELLED
                : failure instanceof InterruptedIOException && !(failure instanceof SocketTimeoutException);
    }

    private static <T> T run(CatalogueVerifier.Operation<T> action) throws ShelfException {
        try {
            return action.run();
        } catch (ShelfException known) {
            throw known;
        } catch (IOException | IllegalArgumentException | SecurityException failure) {
            if (failure instanceof IOException io && cancelled(io)) throw new ShelfException(Failure.CANCELLED, "Cancelled");
            throw new ShelfException(Failure.STORAGE, "Mod storage failed", 0, failure);
        }
    }
}
