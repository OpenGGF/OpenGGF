package com.openggf.isolation;

import com.openggf.ContentImportService;
import com.openggf.ModManagerScreenHost;
import com.openggf.ModManagerScreenHost.Pointer;
import com.openggf.audio.AudioManager;
import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.control.TouchControlContext;
import com.openggf.data.RomIdentity;
import com.openggf.data.RomManager;
import com.openggf.game.GameServices;
import com.openggf.game.MasterTitleScreen;
import com.openggf.game.MenuChrome;
import com.openggf.game.MenuFeedback;
import com.openggf.game.MenuPathBrowser;
import com.openggf.game.MenuStyle;
import com.openggf.game.preview.TitlePreviewProvider.Image;
import com.openggf.graphics.PixelFont;
import com.openggf.graphics.TexturedQuadRenderer;
import com.openggf.i18n.UiMessages;
import com.openggf.mods.ui.ModManagerScreen;
import com.openggf.mods.ui.PlayerModBrowser;
import com.openggf.platform.PlatformRuntime;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import static com.openggf.isolation.SessionLibrary.*;
import static com.openggf.isolation.SessionText.*;

/** Trusted title-screen owner. Even the pause menu and the stop control are outside the worker. */
public final class SessionScreen implements MasterTitleScreen.ModManagerView {
    private static final int ROW_Y = 47, ROW_H = 22, VISIBLE = 6;
    private record Row(String label, String note, Runnable choose) { }
    private final PixelFont font;
    private final AudioManager audio;
    private final PlayerPlatform player;
    private final SessionLibrary library;
    private final SessionProfiles profiles;
    private final SessionPicture picture = new SessionPicture();
    private final List<Row> rows = new ArrayList<>();
    private final LinkedHashSet<Entry> group = new LinkedHashSet<>();
    private final java.util.concurrent.ExecutorService io = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "isolated-library");
        thread.setDaemon(true);
        return thread;
    });
    private Listing listing = new Listing(List.of(), false, false, List.of(), null, false);
    private final ModManagerScreen.TextSink browserText;
    private PlayerModBrowser discover;
    private Map<String, Boolean> cartridges = Map.of();
    private Map<String, Boolean> gameBadges = Map.of();
    private String locateRom, lastBundle, lastMarket;
    private int onlineFocus;
    private String title = MODS.text(), subtitle = "";
    private String message = "";
    private String accept = "Enter", cancel = "Esc";
    private Runnable back = this::exit;
    private int tick, focus, top, lastSelection;
    private boolean close, closed, neutral, controller, picking, trial, paused;
    private SessionText failure;
    private Future<Runnable> work;
    private Pointer pointer = Pointer.NONE;
    private MenuPathBrowser browser;
    private SessionClient game;
    private SessionPairing pair;
    private String copiedInvitation;
    private String pendingConsent;
    private List<Path> pickedFiles;
    private boolean typing;
    private Runnable onConnected;
    private long pairDeadline;
    private RomIdentity preferred;
    private SessionInput pulse;
    /** The shared level being played. It has one game, no saves and nothing to set up. */
    private SharedLevelCard level;
    /** Set when this screen is there for one level only. */
    private final SharedLevelCard only;
    /** Shows what is in a file of the player's before anything is done with it. */
    private final Consumer<Path> importer;
    private String focusId;
    private Path openFile;

    public SessionScreen(PixelFont font, RomManager roms, AudioManager audio, Consumer<Path> importer) {
        this(font, audio, (PlayerPlatform) PlatformRuntime.host(),
                new SessionLibrary((PlayerPlatform) PlatformRuntime.host(), roms), importer, null);
        reload();
    }

    SessionScreen(PixelFont font, AudioManager audio, PlayerPlatform player, SessionLibrary library) {
        this(font, audio, player, library, (Consumer<Path>) null, null);
        reload();
    }

    /** Plays the level in {@code file} at once. */
    SessionScreen(PixelFont font, AudioManager audio, PlayerPlatform player, SessionLibrary library,
                  Path file, SharedLevelCard card) {
        this(font, audio, player, library, (Consumer<Path>) null, card);
        home();
        play(SessionLibrary.local(file, Source.PICKED), card);
    }

    private SessionScreen(PixelFont font, AudioManager audio, PlayerPlatform player, SessionLibrary library,
                          Consumer<Path> importer, SharedLevelCard only) {
        this.font = font;
        this.browserText = ModManagerScreenHost.textSink(font);
        this.audio = audio;
        this.player = player;
        this.library = library;
        this.importer = importer;
        this.only = only;
        profiles = new SessionProfiles(player.storage().files());
    }

    @Override public void setGameFilter(String game) {
        if (game == null) return;
        for (var id : SessionPlan.GAMES) if (id.name().equalsIgnoreCase(game)) preferred = id;
    }

    @Override public void setCartridgeAvailability(Map<String, Boolean> availability) {
        cartridges = Map.copyOf(availability);
        updateGameBadges();
    }

    private List<RomIdentity> availableGames() {
        return SessionPlan.GAMES.stream().filter(game -> cartridges.getOrDefault(
                game.name().toLowerCase(Locale.ROOT), listing.games().contains(game))).toList();
    }

    private void updateGameBadges() {
        var available = availableGames();
        gameBadges = SessionPlan.GAMES.stream().collect(Collectors.toUnmodifiableMap(
                game -> game.name().toLowerCase(Locale.ROOT), available::contains));
    }

    @Override public String consumeLocateRomRequest() {
        String result = locateRom;
        locateRom = null;
        return result;
    }

    @Override public Image screenshot() { return discover == null ? null : discover.screenshot(); }

    private <T> void read(Callable<T> task, Consumer<T> success, SessionText error) {
        if (work != null || closed) return;
        failure = error;
        work = io.submit(() -> {
            T result = task.call();
            return () -> success.accept(result);
        });
    }

    private void poll() {
        if (!work.isDone()) return;
        var result = work;
        work = null;
        try {
            result.get().run();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            exit();
        } catch (ExecutionException | IllegalStateException | IllegalArgumentException | SecurityException failed) {
            failed(failed.getCause() instanceof DataPackCheck.Incompatible ? BAD_PACKAGE : failure);
        }
    }

    private void reload() {
        group.clear();
        read(library::list, result -> {
            listing = result;
            String id = focusId;
            focusId = null;
            home(listing.items().stream().filter(entry -> entry.id().equals(id)).findFirst().orElse(null));
        }, FILE_FAILED);
    }

    @Override public void focusInstalled(String id) {
        focusId = id;
        if (work == null) reload();
    }

    @Override public void openFile(Path file) { openFile = file; }

    @Override public boolean acceptsDrop() {
        return game == null && work == null && browser == null && discover == null && pair == null && !picking;
    }

    private void page(String name, String detail, Runnable onBack) {
        rows.clear();
        title = name;
        subtitle = detail;
        back = onBack;
        tick = focus = top = 0;
        message = "";
        neutral = true;
    }

    private void action(SessionText label, Runnable choose) { row(label.text(), "", choose); }
    private void row(String name, String tag, Runnable choose) { rows.add(new Row(name, tag, choose)); }

    private void home() { home(null); }

    private void home(Entry installed) {
        if (only != null) {
            page(only.title(), "", this::exit);
            action(BACK, this::exit);
            return;
        }
        updateGameBadges();
        page(MODS.text(), group.isEmpty() ? ENTRY.text() : GROUP_INFO.text(), this::exit);
        if (!group.isEmpty()) {
            row(GROUP.text(), Integer.toString(group.size()), () -> chooseMedia(List.copyOf(group), false));
            action(CLEAR, () -> { group.clear(); home(); });
        }
        if (player.acceptsExternalPackages() || listing.items().stream().anyMatch(item -> item.origin() == Source.INCLUDED)) {
            row(DISCOVER.text(), player.acceptsExternalPackages() ? ONLINE.text() : INCLUDED.text(),
                    () -> { lastSelection = focus; discovery(); });
        }
        if (player.acceptsExternalPackages()) action(IMPORT_FILE, this::pick);
        action(SAVES, this::manageSaves);
        if (listing.rollback()) action(ROLLBACK, () -> confirm(ROLLBACK_CONFIRM, () -> change(library::rollback, STORE_FAILED)));
        for (var entry : listing.items()) {
            if (entry.origin() == Source.CATALOGUE) continue;
            if (entry.equals(installed)) lastSelection = rows.size();
            String badge = switch (entry.origin()) {
                case INCLUDED -> INCLUDED.text();
                case LOCAL, PICKED -> LOCAL.text();
                case INSTALLED, CATALOGUE -> MARKETPLACE.text();
                case WEBZONE -> WEBZONE.text();
            };
            row((group.contains(entry) ? "+ " : "") + entry.label(),
                    entry.unavailable() ? UNAVAILABLE.text() : entry.update() ? UPDATE_READY.text() : badge,
                    () -> { lastSelection = focus; options(entry); });
        }
        if (rows.isEmpty()) action(BACK, this::exit);
        select(Math.min(lastSelection, rows.size() - 1));
        if (installed != null) message = INSTALLED.text();
        else if (listing.packError()) message = PACK_ERROR.text();
        else if (player.sessionLauncher() == null) message = MISSING.text();
        else if (player.acceptsExternalPackages() && !player.acceptsCreatorCode()) message = DATA_ONLY.text();
        else if (listing.items().isEmpty()) message = EMPTY.text();
    }

    private void discovery() {
        page(DISCOVER.text(), BROWSE.text(), this::home);
        if (player.acceptsExternalPackages()) action(ONLINE, this::online);
        var bundles = listing.items().stream().filter(item -> item.origin() == Source.INCLUDED)
                .filter(item -> preferred == null || item.display() == null || item.display().baseGame() == null
                        || "any".equals(item.display().baseGame()) || preferred.name().equalsIgnoreCase(item.display().baseGame()))
                .toList();
        if (!bundles.isEmpty()) row(BUNDLED.text(), Integer.toString(bundles.size()), () -> cards(bundles, false));
        action(BACK, this::home);
    }

    private void online() {
        page(ONLINE.text(), SOURCE.text(), this::discovery);
        row(WEBZONE.text(), listing.webZone() == null ? UNCONFIGURED.text() : PACKS.text(), () -> {
            onlineFocus = focus;
            if (listing.webZone() == null) { message = NO_PACKS.text(); return; }
            var installed = listing.items().stream().filter(entry -> entry.origin() == Source.WEBZONE)
                    .map(entry -> entry.bundle().sha256()).collect(Collectors.toUnmodifiableSet());
            open(new PlayerModBrowser(listing.webZone(), gameBadges, installed,
                    player.sessionLauncher() != null), this::online);
        });
        row(MARKETPLACE.text(), listing.configured() ? TRIALS.text() : UNCONFIGURED.text(), () -> {
            onlineFocus = focus;
            if (!listing.configured()) { message = NO_MARKET.text(); return; }
            refreshMarketplace();
        });
        action(BACK, this::discovery);
        select(onlineFocus);
        if (listing.webZone() == null && !listing.configured()) message = OFFLINE_BUILD.text();
    }

    private record Refresh(Listing listing, boolean offline) { }

    private void refreshMarketplace() {
        read(() -> {
            boolean offline = false;
            try { library.refresh(); }
            catch (IOException unavailable) { offline = true; }
            // Re-read even after a failed refresh. Expired offers must disappear.
            return new Refresh(library.list(), offline);
        }, result -> {
            // Browsing listings alone must not discard a group the player is assembling.
            var next = result.listing();
            var selected = new LinkedHashSet<Entry>();
            for (var member : group) {
                next.items().stream().filter(member::sameInstallation).findFirst().ifPresent(selected::add);
            }
            listing = next;
            int previousCount = group.size();
            group.clear();
            if (selected.size() == previousCount) group.addAll(selected);
            var offers = listing.items().stream().filter(entry -> entry.offer() != null).toList();
            if (result.offline() || offers.isEmpty()) {
                page(MARKETPLACE.text(), result.offline() ? CATALOG_FAILED.text() : NO_OFFERS.text(), this::online);
                if (!offers.isEmpty()) action(CACHED, () -> cards(offers, true));
                action(REFRESH, this::refreshMarketplace);
                action(BACK, this::online);
            } else cards(offers, true);
        }, CATALOG_FAILED);
    }

    private void cards(List<Entry> items, boolean marketplace) {
        var cards = items.stream().map(item -> {
            var offer = item.offer();
            if (offer != null) return new PlayerModBrowser.Card(item.id(), item.label(), offer.version(), "",
                    offer.summary(), null, new PlayerModBrowser.Offer(offer.bytes(), offer.includesCode(),
                            item.origin() == Source.INSTALLED, item.update()));
            var info = item.display();
            return new PlayerModBrowser.Card(item.id(), item.label(), item.version(), info == null ? "" : info.authors(),
                    info == null ? "" : info.description(), info == null ? null : info.baseGame(), null);
        }).toList();
        open(new PlayerModBrowser(cards, marketplace ? lastMarket : lastBundle), marketplace ? this::online : this::discovery);
    }

    private void open(PlayerModBrowser browser, Runnable parent) {
        browser.resetInput();
        discover = browser;
        back = parent;
        neutral = true;
        tick = 0;
    }

    private void updateDiscover(InputHandler input, Pointer pointer) {
        var active = discover;
        var result = active.update(ModManagerScreenHost.menuInput(input, pointer), gameBadges,
                event -> MenuFeedback.emit(MenuFeedback.Cue.valueOf(event.name())));
        if (result == PlayerModBrowser.Result.NONE) return;
        if (result == PlayerModBrowser.Result.LOCATE) { locateRom = active.selectedGame(); return; }
        String id = active.selectedId();
        discover = null;
        neutral = true;
        if (result == PlayerModBrowser.Result.OPTIONS) {
            boolean market = active.marketplace();
            if (market) lastMarket = id;
            else lastBundle = id;
            var entry = listing.items().stream().filter(item -> item.id().equals(id)
                    && (market ? item.offer() != null : item.origin() == Source.INCLUDED)).findFirst().orElseThrow();
            Runnable parent = back;
            options(entry, () -> open(active, parent));
            return;
        }
        active.close();
        if (result == PlayerModBrowser.Result.CLOSE) back.run();
        else if (result == PlayerModBrowser.Result.MANAGE) focusPack(id, false);
        else read(library::list, next -> {
            listing = next;
            group.clear();
            focusPack(id, true);
        }, FILE_FAILED);
    }

    private void focusPack(String id, boolean changed) {
        var pack = listing.items().stream().filter(entry -> entry.origin() == Source.WEBZONE && entry.id().equals(id))
                .findFirst().orElse(null);
        home(pack);
        if (pack != null && !changed) message = "";
    }

    private void manageSaves() {
        read(profiles::list, slots -> {
            page(SAVES.text(), SAVE_INFO.text(), this::home);
            for (var slot : slots) {
                String date = java.time.Instant.ofEpochMilli(slot.modified()).toString().substring(0, 10);
                row(slot.profile().substring(0, 12), date,
                        () -> confirm(RESET_CONFIRM, () -> change(() -> profiles.reset(slot.profile()), STORE_FAILED)));
            }
            action(BACK, this::home);
        }, STORE_FAILED);
    }

    private void copySave(String target) {
        read(profiles::list, slots -> {
            page(COPY_SAVE.text(), target.substring(0, 12), this::home);
            message = COPY_WARNING.text();
            for (var slot : slots) {
                if (slot.profile().equals(target)) continue;
                String date = java.time.Instant.ofEpochMilli(slot.modified()).toString().substring(0, 10);
                row(slot.profile().substring(0, 12), date,
                        () -> confirm(COPY_CONFIRM, () -> change(() ->
                                profiles.carryOver(slot.profile(), target), STORE_FAILED)));
            }
            action(BACK, this::home);
        }, STORE_FAILED);
    }

    private void options(Entry entry) {
        options(entry, this::home);
    }

    private void options(Entry entry, Runnable parent) {
        if (entry.level() != null) { levelOptions(entry, parent); return; }
        page(entry.label(), entry.unavailable() ? REJECTED.text() : entry.version(), parent);
        if (!entry.unavailable() && entry.origin() != Source.INCLUDED && !player.acceptsCreatorCode()) {
            message = DATA_ONLY.text();
        }
        if (entry.unavailable() && entry.update()) {
            action(UPDATE, () -> install(entry));
        }
        if (!entry.unavailable()) {
            boolean available = entry.origin() != Source.CATALOGUE && entry.origin() != Source.PICKED;
            if (available) action(PLAY, () -> chooseMedia(List.of(entry), false));
            action(TRY_ONCE, () -> chooseMedia(List.of(entry), true));
            if (entry.update() || !available && (entry.offer() == null || entry.offer().installable())) {
                action(available ? UPDATE : INSTALL, () -> install(entry));
            }
            if (available) action(group.contains(entry) ? REMOVE : ADD, () -> {
                if (!group.remove(entry)) group.add(entry);
                home();
            });
        }
        if (library.removable(entry)) {
            action(UNINSTALL, () -> confirm(REMOVE_CONFIRM, () -> change(() -> library.uninstall(entry), STORE_FAILED)));
        }
        action(BACK, parent);
    }

    private void levelOptions(Entry entry, Runnable parent) {
        var card = entry.level();
        page(card.title(), UiMessages.text("share.import.shared_by", Map.of("author", card.author())), parent);
        action(PLAY, () -> {
            if (availableGames().contains(card.game().romGame().identity())) play(entry, card);
            else locateRom = card.game().code();
        });
        if (!availableGames().contains(card.game().romGame().identity())) message = ContentImportService.needsRom(card.game());
        if (library.removable(entry)) {
            action(UNINSTALL, () -> confirm(REMOVE_LEVEL, () -> change(() -> library.uninstall(entry), STORE_FAILED)));
        }
        action(BACK, parent);
    }

    /** Everything a shared level needs is known: its own game, and no save. */
    private void play(Entry entry, SharedLevelCard card) {
        if (player.sessionLauncher() == null) { failed(NO_LEVELS); return; }
        trial = true;
        read(() -> {
            library.list(); // Withdrawals apply to files from anywhere.
            var plan = library.prepare(List.of(entry), List.of(card.game().romGame().identity()), false, true);
            if (!plan.artifacts().get(0).sha256().equals(card.sha256())) throw new IOException("Package changed");
            return plan;
        }, plan -> {
            level = card;
            launch(plan, false);
        }, LEVEL_REFUSED);
    }

    private void install(Entry entry) {
        read(() -> library.install(entry), result -> {
            listing = result.listing();
            group.clear();
            home(result.installed());
        }, STORE_FAILED);
    }

    private void confirm(SessionText prompt, Runnable yes) {
        page(MODS.text(), prompt.text(), this::home);
        action(NO, this::home);
        action(CONFIRM, yes);
    }

    @FunctionalInterface private interface Change { void apply() throws IOException; }

    private void change(Change change, SessionText error) {
        read(() -> { change.apply(); return library.list(); },
                result -> { listing = result; group.clear(); home(); }, error);
    }

    private void pick() {
        picking = true;
        if (player.pickModFiles(paths -> pickedFiles = List.copyOf(paths))) return;
        picking = false;
        if (player.capabilities().touch() && !player.capabilities().externalProcesses()) {
            failed(FILE_FAILED);
            return;
        }
        browser = new MenuPathBrowser("", true, IMPORT_FILE.text(), CHOOSE.text());
    }

    private void picked(List<Path> paths) {
        if (closed) return;
        picking = false;
        if (paths.isEmpty()) return;
        if (importer != null && paths.size() == 1) { importer.accept(paths.get(0)); return; }
        choose(paths);
    }

    private void choose(List<Path> paths) {
        try {
            List<Entry> picked = paths.stream().limit(SessionPlan.MAX_PACKAGES)
                    .map(path -> SessionLibrary.local(path, Source.PICKED)).toList();
            if (picked.size() == 1) options(picked.get(0));
            else {
                page(IMPORT_FILE.text(), CHOOSE.text(), this::home);
                for (var entry : picked) row(entry.label(), LOCAL.text(), () -> options(entry));
            }
        } catch (IllegalArgumentException invalid) {
            failed(FILE_FAILED);
        }
    }

    private void chooseMedia(List<Entry> selection, boolean once) {
        if (player.sessionLauncher() == null) { failed(MISSING); return; }
        page(CHOOSE_MEDIA.text(), GRANT.text(), this::home);
        var games = new ArrayList<>(availableGames());
        if (games.isEmpty()) {
            review(selection, List.of(), once);
            return;
        }
        if (games.remove(preferred)) {
            games.add(0, preferred);
        }
        for (var grants : grantChoices(games)) {
            String label = grants.isEmpty() ? NONE.text()
                    : grants.size() == SessionPlan.GAMES.size() ? ALL.text() : gameNames(grants);
            row(label, "", () -> review(selection, grants, once));
        }
        action(BACK, this::home);
    }

    /** Preserve the preferred start game and offer every subset without over-granting. */
    static List<List<RomIdentity>> grantChoices(List<RomIdentity> games) {
        var choices = new ArrayList<List<RomIdentity>>();
        for (var game : games) choices.add(List.of(game));
        if (games.size() == SessionPlan.GAMES.size()) choices.add(List.copyOf(games));
        choices.add(List.of());
        for (int first = 0; first < games.size(); first++) {
            for (int other = first + 1; other < games.size(); other++) {
                choices.add(List.of(games.get(first), games.get(other)));
            }
        }
        return choices;
    }

    private static String gameNames(List<RomIdentity> games) {
        return String.join(" + ", games.stream().map(Enum::name).toList());
    }

    private void review(List<Entry> selection, List<RomIdentity> grants, boolean once) {
        String label = selection.size() == 1 ? selection.get(0).label() : GROUP.text() + " (" + selection.size() + ")";
        String media = grants.isEmpty() ? NONE.text() : gameNames(grants);
        page(label, ACCESS.text() + "   " + media, availableGames().isEmpty()
                ? this::home : () -> chooseMedia(selection, once));
        message = (once ? TRIAL : NORMAL).text();
        if (!grants.isEmpty()) action(START, () -> prepare(selection, grants, once, false, null));
        action(HUB, () -> prepare(selection, grants, once, true, null));
        if (!once && player.capabilities().multiplayer()) {
            action(HOST, () -> {
                page(HOST.text(), INVITE_WARNING.text(), () -> review(selection, grants, false));
                action(NO, back);
                action(COPY_INVITE, () -> prepare(selection, grants, false, true, HOST));
            });
            action(GUEST, () -> prepare(selection, grants, false, true, GUEST));
        }
        if (!once) action(COPY_SAVE, () -> read(() -> library.prepare(selection, grants, true, false).profile(),
                this::copySave, MEDIA_FAILED));
        if (!once) action(RESET_SAVE, () -> read(() -> library.prepare(selection, grants, true, false).profile(),
                id -> confirm(RESET_CONFIRM, () -> change(() -> profiles.reset(id), STORE_FAILED)), MEDIA_FAILED));
        action(BACK, back);
    }

    private void prepare(List<Entry> selection, List<RomIdentity> grants, boolean once, boolean hub, SessionText mode) {
        trial = once;
        read(() -> library.prepare(selection, grants, hub, once), plan -> {
            if (mode == null) launch(plan, false);
            else pair(plan, mode);
        }, MEDIA_FAILED);
    }

    private void launch(SessionPlan plan, boolean guest) {
        var launcher = library.launcher(plan);
        if (launcher == null) { failed(MISSING); return; }
        paused = false;
        pulse = null;
        audio.pause();
        var config = GameServices.configuration();
        boolean sound = config.getBoolean(com.openggf.configuration.SonicConfiguration.AUDIO_ENABLED);
        game = new SessionClient(launcher, plan, trial ? null : profiles,
                sound ? () -> player.openPcmDevice(true) : null, SessionSettings.from(config), guest, 60_000, 12_000);
        neutral = true;
    }

    private void pair(SessionPlan plan, SessionText mode) {
        pair = player.pairing();
        if (pair == null) { failed(PAIR_FAILED); return; }
        var link = pair;
        if (mode == HOST) {
            read(() -> link.invite(plan.profile()), token -> {
                if (!PlatformRuntime.window().writeClipboard(token)) { failed(CLIPBOARD_FAILED); return; }
                copiedInvitation = token;
                page(PAIR_WAIT.text(), HOST_INFO.text(), this::cancelPair);
                action(NO, this::cancelPair);
                message = MULTI_INFO.text();
                pairDeadline = System.nanoTime() + 90_000_000_000L;
                onConnected = () -> launch(plan, false);
            }, PAIR_FAILED);
        } else {
            String token = PlatformRuntime.window().readClipboard();
            read(() -> link.inspect(plan.profile(), token), peer -> {
                page(GUEST_INFO.text(), peer, this::cancelPair);
                message = MULTI_INFO.text();
                action(NO, this::cancelPair);
                action(GUEST_JOIN, () -> read(() -> { link.connect(); return plan; },
                        joined -> launch(joined, true), PAIR_FAILED));
            }, PAIR_FAILED);
        }
    }

    private void pollInvite() {
        if (pair.connected()) {
            clearInvitation();
            var callback = onConnected;
            onConnected = null;
            callback.run();
        } else if (System.nanoTime() - pairDeadline > 0) {
            failed(PAIR_FAILED);
        } else {
            String request = pair.pendingRequestId();
            if (pendingConsent != null && !pendingConsent.equals(request)) {
                failed(PAIR_FAILED);
            } else if (request != null && rows.size() == 1) {
                pendingConsent = request;
                page(PAIR_WAIT.text(), INPUT.text(), this::cancelPair);
                action(DENY, this::cancelPair);
                action(ALLOW, () -> {
                    pendingConsent = null;
                    if (!pair.accept(request)) failed(PAIR_FAILED);
                    else page(PAIR_WAIT.text(), HOST_INFO.text(), this::cancelPair);
                });
            }
        }
    }

    private void cancelPair() { releasePair(); home(); }

    private void releasePair() {
        clearInvitation();
        onConnected = null;
        pendingConsent = null;
        if (pair != null) SessionClient.start("controller-stop", pair::close);
        pair = null;
    }

    private void clearInvitation() {
        var window = PlatformRuntime.window();
        if (copiedInvitation != null && window != null && copiedInvitation.equals(window.readClipboard())) {
            window.writeClipboard("");
        }
        copiedInvitation = null;
    }

    private void failed(SessionText error) {
        releasePair();
        io.submit(library::releaseTrial);
        home();
        message = error.text();
        MenuFeedback.emit(MenuFeedback.Cue.ERROR);
    }

    @Override public void suspend() {
        // The title loop may stop ticking for the entire background interval.
        typing = false;
        pulse = null;
        pointer = Pointer.NONE;
        if (game != null && !paused && (game.state() == SessionClient.State.PLAYING
                || game.state() == SessionClient.State.STARTING)) pause();
    }

    private void pause() {
        paused = true;
        game.pause(true);
        if (level != null) {
            page(level.title(), PAUSED.text(), this::resume);
            action(RESUME, this::resume);
            action(LEAVE_LEVEL, () -> { paused = false; game.finish(); });
            if (game.audioUnavailable()) message = MUTED.text();
            return;
        }
        page(PAUSED.text(), trial ? TRIAL.text() : PROFILE.text() + "  " + game.saveProfile().substring(0, 12), this::resume);
        action(RESUME, this::resume);
        if (pair == null) {
            if (typing) action(STOP_TYPING, () -> { typing = false; resume(); });
            else action(TYPING, () -> {
                page(TYPING.text(), TYPE_WARNING.text(), this::pause);
                action(NO, this::pause);
                action(TYPE_ALLOW, () -> { typing = true; resume(); });
            });
        }
        action(BACK_GAME, () -> { pulse = new SessionInput(0, 0, false, true, -1, -1, false, 0); resume(); });
        action(trial ? STOP : FINISH, () -> { paused = false; game.finish(); });
        if (!trial) action(ABORT, () -> {
            page(DISCARD.text(), NORMAL.text(), this::pause);
            action(NO, this::pause);
            action(CONFIRM, () -> { paused = false; game.close(); });
        });
        if (game.audioUnavailable()) message = MUTED.text();
        if (pair != null) message = (pair.connected() ? PEER : DISCONNECT).text();
    }

    private void resume() { paused = false; neutral = true; game.pause(false); }

    private boolean updateGame(InputHandler input, Pointer p) {
        switch (game.state()) {
            case CANCELLED, FINISHED, FAILED, TIMEOUT -> {
                var terminal = game.state();
                var stage = game.stage();
                boolean shared = level != null;
                cleanupGame();
                if (only != null && terminal == SessionClient.State.CANCELLED) { exit(); return true; }
                home();
                if (shared) {
                    message = switch (terminal) {
                        case FAILED -> (stage == SessionClient.Stage.LAUNCH ? NO_LEVELS
                                : stage == SessionClient.Stage.LOAD_PACKAGE ? LEVEL_REFUSED : LEVEL_STOPPED).text();
                        case TIMEOUT -> TIMEOUT.text();
                        default -> "";
                    };
                    return true;
                }
                message = switch (terminal) {
                    case FAILED -> switch (stage) {
                        case OPEN_SAVE -> SAVE_FULL.text();
                        case LAUNCH -> BAD_RUNTIME.text();
                        case LOAD_PACKAGE -> BAD_PACKAGE.text();
                        case GAME -> FAILED.text();
                        case SAVE -> BAD_SAVE.text();
                    };
                    case TIMEOUT -> TIMEOUT.text();
                    case FINISHED -> SAVED.text();
                    default -> "";
                };
                return true;
            }
            case SAVING -> { return true; }
            case STARTING -> {
                if (MenuInput.back(input) || p.backClick()) game.close();
                return true;
            }
            case PLAYING -> {
                if (paused) return false;
                if (input.isKeyPressed(com.openggf.mods.scene.SceneKeys.ESCAPE) || input.isGamepadBackButtonPressed()
                        || p.backClick() || !player.capabilities().touch() && p.click() && p.x() >= 295 && p.y() < 20) {
                    pause();
                    return true;
                }
                boolean focused = PlatformRuntime.window().focused();
                if (!focused) typing = false;
                SessionInput pad = gameInput(input, p, game.controls(), typing);
                if (pulse != null) { pad = pulse; pulse = null; }
                if (!focused) pad = SessionInput.NONE;
                game.update(pair == null ? pad : pair.sample(pad));
                return true;
            }
            default -> throw new IllegalStateException();
        }
    }

    static SessionInput gameInput(InputHandler input, Pointer p, SessionWire.Controls controls, boolean typing) {
        return new SessionInput(SessionInput.mask(input.logical().player1()),
                SessionInput.mask(input.logical().player2()), input.isRewindHeld(), false,
                controls == SessionWire.Controls.MENU && MenuInput.details(input),
                p.x(), p.y(), p.click() || input.isMouseButtonDown(0), p.wheel(),
                typing ? SessionKeyboard.sample(input) : SessionKeyboard.OFF);
    }

    private void cleanupGame() {
        typing = false;
        level = null;
        if (game != null) {
            game.close();
            game = null;
            audio.resume();
            picture.release();
        }
        releasePair();
        io.submit(library::releaseTrial);
    }

    @Override public void update(InputHandler input) {
        tick++;
        Pointer p = pointer;
        pointer = Pointer.NONE;
        if (work != null) {
            if (MenuInput.back(input) || p.backClick()) exit();
            else poll();
            return;
        }
        if (openFile != null) {
            var file = openFile;
            openFile = null;
            choose(List.of(file));
            return;
        }
        if (picking) {
            // The same platform poll can deliver both Back and the copy result.
            if ((MenuInput.back(input) || p.backClick()) && (pickedFiles != null || player.cancelModImport())) {
                picking = false;
                pickedFiles = null;
                player.releasePickedFiles();
                home();
            } else if (pickedFiles != null) {
                var files = pickedFiles;
                pickedFiles = null;
                picked(files);
            }
            return;
        }
        if (browser != null) {
            browser.update(input);
            if (browser.cancelled()) browser = null;
            else if (browser.selected() != null) {
                var path = Path.of(browser.selected());
                browser = null;
                picked(List.of(path));
            }
            return;
        }
        if (onConnected != null) pollInvite();
        if (neutral) {
            if (!MenuInput.accept(input) && !MenuInput.back(input) && !input.logical().player1().startHeld()) {
                neutral = false;
            }
            return;
        }
        if (game != null && updateGame(input, p)) return;
        if (discover != null) { updateDiscover(input, p); return; }
        controller = MenuChrome.controller(input);
        accept = MenuChrome.confirmKey(input);
        cancel = MenuChrome.backKey(input);
        if (MenuInput.back(input) || p.backClick()) {
            MenuFeedback.emit(MenuFeedback.Cue.CANCEL);
            back.run();
            return;
        }
        if (rows.isEmpty()) return;
        int old = focus;
        if (MenuInput.down(input)) select((focus + 1) % rows.size());
        if (MenuInput.up(input)) select(Math.floorMod(focus - 1, rows.size()));
        // A swipe can deliver several wheel notches at once. Stop at the edge of the list.
        if (p.wheel() != 0) select((int) Math.max(0, Math.min(rows.size() - 1L, (long) focus - p.wheel())));
        if (MenuInput.left(input)) select(Math.max(0, focus - VISIBLE));
        if (MenuInput.right(input)) select(Math.min(rows.size() - 1, focus + VISIBLE));
        int over = top + (p.y() - ROW_Y) / ROW_H;
        boolean inside = p.x() >= 8 && p.x() < 312 && p.y() >= ROW_Y && p.y() < ROW_Y + VISIBLE * ROW_H
                && over >= top && over < rows.size();
        if (inside && (p.moved() && p.wheel() == 0 || p.click())) select(over);
        if (old != focus) MenuFeedback.emit(MenuFeedback.Cue.NAVIGATE);
        if (MenuInput.accept(input) || inside && p.click()) {
            MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
            rows.get(focus).choose().run();
        }
    }

    private void select(int index) {
        focus = index;
        top = Math.max(Math.min(top, focus), focus - VISIBLE + 1);
    }

    @Override public void pointer(int x, int y, boolean moved, boolean click, boolean right, int wheel) {
        pointer = new Pointer(x, y, moved, click, right, wheel);
        if (browser != null) browser.pointer(x, y, moved, click, right, wheel);
    }

    @Override public void renderOn(TexturedQuadRenderer renderer) {
        if (playing() && renderer != null) {
            picture.draw(game, renderer);
            if (typing) {
                String indicator = MenuStyle.pageText(TYPE_ACTIVE.text(), 188, MenuStyle.COMPACT, tick);
                MenuChrome.panel(font, 4, 2, MenuChrome.compactWidth(indicator) + 10, 14);
                MenuChrome.compact(font, indicator, 9, 5, MenuChrome.AMBER);
            }
            if (!player.capabilities().touch()) {
                MenuChrome.panel(font, 299, 2, 18, 14);
                MenuChrome.icon(font, MenuChrome.Icon.PAUSE, 304, 5, MenuChrome.GOLD);
            }
            return;
        }
        render();
    }

    @Override public void render() {
        if (discover != null) { discover.render(browserText, gameBadges, tick); return; }
        if (browser != null) { browser.render(font, 320); return; }
        String busy = work != null || picking ? (only != null ? STARTING_LEVEL : PROGRESS).text()
                : game != null && !paused ? (game.state() == SessionClient.State.SAVING ? SAVING
                        : level != null ? STARTING_LEVEL : LOADING).text() : null;
        String count = rows.size() > VISIBLE ? (focus + 1) + "/" + rows.size() : null;
        int titleWidth = count == null ? 300 : 280 - MenuChrome.compactWidth(count);
        MenuChrome.page(font, 320, MenuStyle.pageText(title, titleWidth, 1f, tick), count,
                MenuStyle.pageText(busy == null ? subtitle : busy, 300, MenuStyle.COMPACT, tick));
        if (busy != null) return;
        for (int n = top; n < Math.min(rows.size(), top + VISIBLE); n++) {
            int y = ROW_Y + (n - top) * ROW_H;
            var row = rows.get(n);
            if (n == focus) MenuChrome.focus(font, 10, y, 300, 18, tick);
            else MenuChrome.panel(font, 10, y, 300, 18);
            String note = MenuStyle.pageText(row.note(), 138, MenuStyle.COMPACT, n == focus ? tick : 0);
            int width = MenuChrome.compactWidth(note);
            MenuChrome.compact(font, MenuStyle.pageText(row.label(), 274 - width, MenuStyle.COMPACT,
                    n == focus ? tick : 0), 16, y + 5, n == focus ? MenuChrome.GOLD : MenuChrome.TEXT);
            if (!note.isEmpty()) MenuChrome.compact(font, note, 304 - width, y + 5, MenuChrome.CYAN);
        }
        if (rows.size() > VISIBLE) MenuChrome.scrollbar(font, 313, ROW_Y, ROW_H * VISIBLE - 4, top, VISIBLE, rows.size());
        if (!message.isEmpty()) {
            MenuChrome.compact(font, MenuStyle.pageText(message, 300, MenuStyle.COMPACT, tick), 10, 183, MenuChrome.AMBER);
        }
        MenuChrome.footer(font, 320, null, List.of(MenuChrome.hint(accept, SELECT.text()),
                MenuChrome.hint(cancel, BACK.text())), controller, tick);
    }

    private void exit() { close = true; }
    @Override public TouchControlContext sessionControls() {
        return game.controls() == SessionWire.Controls.MENU
                ? TouchControlContext.SESSION_MENU : TouchControlContext.SCENE;
    }
    @Override public boolean sessionRewindAvailable() {
        return game.controls() == SessionWire.Controls.BUTTONS_WITH_REWIND;
    }
    @Override public boolean playing() {
        return game != null && !paused && game.state() == SessionClient.State.PLAYING;
    }
    @Override public boolean consumeCloseRequested() { return close; }
    @Override public void suppressInputUntilNeutral() { neutral = true; }
    @Override public void close() {
        if (closed) return;
        closed = true;
        if (browser != null) browser.cancel();
        if (discover != null) discover.close();
        if (work != null) work.cancel(true);
        cleanupGame();
        io.submit(library::close);
        if (picking) player.cancelModImport();
        player.releasePickedFiles();
        io.shutdown();
    }
}
