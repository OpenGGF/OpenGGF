package com.openggf.mods.ui;

import com.openggf.game.MenuChrome;
import com.openggf.mods.ModManifest;
import com.openggf.catalog.StockGameCatalog;
import com.openggf.i18n.UiMessages;
import com.openggf.mods.InvalidModEntry;
import com.openggf.mods.ModCatalog;
import com.openggf.mods.ModCatalogEntry;
import com.openggf.mods.ModCompatibilityDiagnostic;
import com.openggf.mods.EffectiveCatalogBuilder;
import com.openggf.mods.ModDependency;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.ModEligibility;
import com.openggf.mods.ModFinding;
import com.openggf.mods.ModFindingSeverity;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.ModState;
import com.openggf.mods.ModStateSaveResult;
import com.openggf.mods.PendingModStateEditor;
import com.openggf.mods.RepositoryScanFailure;
import com.openggf.mods.catalogue.CatalogueClient;
import com.openggf.mods.marketplace.ModShelf;
import com.openggf.platform.PickedModPackage;
import com.openggf.graphics.PixelFont;
import com.openggf.graphics.text.HostTextContext;
import com.openggf.game.preview.TitlePreviewProvider.Image;
import com.openggf.game.session.PatternWindowState;
import com.openggf.mods.code.ModPatternWindowAllocator;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Pending-state editor for the current catalog. The host activates saved changes
 * at the title screen, where no gameplay session owns mod resources.
 */
public final class ModManagerScreen {
    public enum Feedback { NAVIGATE, CONFIRM, CANCEL, ERROR }
    private boolean feedbackError;

    public static final int MAX_VISIBLE_ROWS = 6;
    public static final int MAX_VISIBLE_DETAILS = 12;
    private static final float SCALE = 2f / 3f;
    private static final int LINE_HEIGHT = 11;
    private static final int MAX_RENDER_CHARS = 50;
    private static final int CONFIRM_VISIBLE_LINES = 8;
    private static final int CONFIRM_ACTION_Y = 174;
    /** Geometry shared by render and pointer hit tests. */
    private static final int LIST_Y = 52;
    private static final int ROW_HEIGHT = 14;
    private static final int ACTION_Y = 178;
    private static final int ACTION_HEIGHT = 16;
    private enum Action {
        PLAY, DETAILS, ORDER, NOTICES, DISCOVER, APPLY, BACK;

        String label() {
            return switch (this) {
                case PLAY -> UiMessages.text("menu.isolated.play");
                case DETAILS -> UiMessages.text("menu.mods.ui.details");
                case ORDER -> UiMessages.text("menu.mods.ui.order");
                case NOTICES -> UiMessages.text("menu.mods.ui.notices");
                case DISCOVER -> UiMessages.text("menu.mods.discover.title");
                case APPLY -> UiMessages.text("menu.mods.ui.apply");
                case BACK -> UiMessages.text("menu.mods.ui.back");
            };
        }
    }
    private record ActionButton(Action action, int x, int width) { }
    private static final List<ActionButton> EDITABLE = List.of(
            new ActionButton(Action.DETAILS, 8, 74), new ActionButton(Action.ORDER, 86, 56),
            new ActionButton(Action.NOTICES, 146, 76), new ActionButton(Action.APPLY, 226, 86));
    private static final List<ActionButton> FIXED = List.of(
            new ActionButton(Action.DETAILS, 8, 96), new ActionButton(Action.NOTICES, 112, 96),
            new ActionButton(Action.BACK, 216, 96));
    private static final List<ActionButton> EDITABLE_WITH_DISCOVER = List.of(
            new ActionButton(Action.DETAILS, 8, 58), new ActionButton(Action.ORDER, 70, 48),
            new ActionButton(Action.NOTICES, 122, 58), new ActionButton(Action.DISCOVER, 184, 66),
            new ActionButton(Action.APPLY, 254, 58));
    private static final List<ActionButton> FIXED_WITH_DISCOVER = List.of(
            new ActionButton(Action.DETAILS, 8, 73), new ActionButton(Action.NOTICES, 85, 73),
            new ActionButton(Action.DISCOVER, 162, 73), new ActionButton(Action.BACK, 239, 73));
    /** Levels without code have Play in place of Order: they compete with no other mod. */
    private static final List<ActionButton> LEVELS = List.of(
            new ActionButton(Action.PLAY, 8, 56), new ActionButton(Action.DETAILS, 68, 74),
            new ActionButton(Action.NOTICES, 146, 76), new ActionButton(Action.APPLY, 226, 86));
    private static final List<ActionButton> LEVELS_WITH_DISCOVER = List.of(
            new ActionButton(Action.PLAY, 8, 48), new ActionButton(Action.DETAILS, 60, 58),
            new ActionButton(Action.NOTICES, 122, 58), new ActionButton(Action.DISCOVER, 184, 66),
            new ActionButton(Action.APPLY, 254, 58));
    private static final int PROMPT_Y = 112;
    private static final int PROMPT_HEIGHT = 22;
    private static final int[] PROMPT_X = {33, 87, 168};
    private static final int[] PROMPT_W = {46, 73, 118};
    private static final int[] CONFIRM_X = {8, 164};
    private static final int[] CONFIRM_W = {148, 148};

    private final ModCatalog catalog;
    private final PendingModStateEditor editor;
    private final ModRuntimeFindingStore runtimeFindings;
    private final TextSink text;
    private final Map<String, ModDescriptor> descriptorsById;
    private final Map<String, Integer> descriptorCounts;
    private final List<ModDescriptor> descriptorsInScanOrder;
    private final List<InvalidModEntry> invalidEntries;
    private final List<RepositoryScanFailure> repositoryFailures;
    private final PatternWindowState patternWindows;
    private final Set<ModCatalogEntry> bundledEntries = Collections.newSetFromMap(new IdentityHashMap<>());

    private List<Row> rows = List.of();
    private List<Integer> bundledRows = List.of();
    private ModDiscoverScreen discover;
    private final CatalogueClient catalogue;
    private final ModLocalCoverLoader localCovers = new ModLocalCoverLoader();
    private ModCatalogueScreen browser;
    private ModShelfSession shelf;
    private int sourceChoice = -1;
    private String reloadSelection;
    private String lastDiscoveredId;
    private Map<String, Boolean> cartridgeAvailability = Map.of();
    private String locateRomRequest;
    private String playRequest;
    private String cardRequest;
    private String gameFilter;
    private int selectedIndex;
    private int scrollOffset;
    private int detailScrollOffset;
    private MenuInput previousInput = MenuInput.NEUTRAL;
    private boolean previousEscape;
    private boolean suppressInputUntilNeutral;
    private ArmedCascade armedCascade;
    private ArmedTrust armedTrust;
    private String statusMessage = "";
    /** Severity travels with the diagnostic, independent of translated wording. */
    private final Map<String, Tone> readingTones = new HashMap<>();
    private String saveFailure;
    private String reloadFailure;
    private boolean closeRequested;
    private boolean activationRequested;
    private boolean actionFocus;
    private boolean discardPrompt;
    /** Leave prompt choice, shared with Settings and Game Setup: 0 Save, 1 Discard, 2 Keep editing. */
    private int promptChoice;
    /** Focused confirmation button: 0 confirms (Trust and enable / Confirm changes), 1 cancels. */
    private int confirmChoice;
    /** Save from the leave prompt closes once the reload has had a frame to report failure. */
    private boolean closeAfterApply;
    private int selectedAction;
    private boolean detailsPage;
    private NoticesPage noticesPage;
    private boolean orderPage;
    private boolean orderReading;
    private int ticks;
    private String detailsLabel = "F1";
    private int pageOffset;
    private String confirmLabel = "Enter";
    private String backLabel = "Esc";
    private String directionLabel = "Arrows";
    private boolean controller;

    public ModManagerScreen(ModCatalog catalog, PendingModStateEditor editor,
                            ModRuntimeFindingStore runtimeFindings, TextSink text) {
        this(catalog, editor, runtimeFindings, text, PatternWindowState.EMPTY);
    }

    public ModManagerScreen(ModCatalog catalog, PendingModStateEditor editor,
                            ModRuntimeFindingStore runtimeFindings, TextSink text,
                            PatternWindowState patternWindows) {
        this(catalog, editor, runtimeFindings, text, patternWindows, Set.of());
    }

    /**
     * {@code bundledSourcePaths} names the catalog entries shipped with this engine build. They
     * carry a BUNDLED badge and can be enabled or disabled like any mod, but not uninstalled.
     */
    public ModManagerScreen(ModCatalog catalog, PendingModStateEditor editor,
                            ModRuntimeFindingStore runtimeFindings, TextSink text,
                            PatternWindowState patternWindows,
                            Set<Path> bundledSourcePaths) {
        this(catalog, editor, runtimeFindings, text, patternWindows, entry -> bundledSourcePaths.contains(entry.sourcePath()));
    }

    /** Resolve ownership once against the host's verified snapshots, before the list can be reordered. */
    public ModManagerScreen(ModCatalog catalog, PendingModStateEditor editor,
                            ModRuntimeFindingStore runtimeFindings, TextSink text,
                            PatternWindowState patternWindows, Predicate<ModCatalogEntry> bundled) {
        this(catalog, editor, runtimeFindings, text, patternWindows, bundled, null);
    }

    public ModManagerScreen(ModCatalog catalog, PendingModStateEditor editor,
                            ModRuntimeFindingStore runtimeFindings, TextSink text,
                            PatternWindowState patternWindows, Predicate<ModCatalogEntry> bundled,
                            CatalogueClient catalogue) {
        this.catalogue = catalogue;
        this.catalog = Objects.requireNonNull(catalog, "catalog");
        this.editor = Objects.requireNonNull(editor, "editor");
        this.runtimeFindings = Objects.requireNonNull(runtimeFindings, "runtimeFindings");
        this.text = text;
        this.patternWindows = Objects.requireNonNull(patternWindows, "patternWindows");
        Map<String, ModDescriptor> descriptors = new LinkedHashMap<>();
        Map<String, Integer> counts = new LinkedHashMap<>();
        List<ModDescriptor> scannedDescriptors = new ArrayList<>();
        List<InvalidModEntry> invalid = new ArrayList<>();
        List<RepositoryScanFailure> failures = new ArrayList<>();
        for (ModCatalogEntry entry : catalog.scanned()) {
            if (bundled.test(entry)) bundledEntries.add(entry);
            if (entry instanceof ModDescriptor descriptor) {
                scannedDescriptors.add(descriptor);
                descriptors.putIfAbsent(descriptor.manifest().id(), descriptor);
                counts.merge(descriptor.manifest().id(), 1, Integer::sum);
            } else if (entry instanceof InvalidModEntry invalidEntry) {
                invalid.add(invalidEntry);
            } else if (entry instanceof RepositoryScanFailure failure) {
                failures.add(failure);
            }
        }
        descriptorsById = Map.copyOf(descriptors);
        descriptorCounts = Map.copyOf(counts);
        descriptorsInScanOrder = List.copyOf(scannedDescriptors);
        invalidEntries = List.copyOf(invalid);
        repositoryFailures = List.copyOf(failures);
        // A save can adopt another window's additions and removals. Calculate and apply
        // the order against one draft, under the same monitor as the editor's save().
        synchronized (editor) {
            normalizeDependencyOrder();
        }
        rebuildRows(null);
        actionFocus = rows.isEmpty();
    }

    /** Engine-neutral state transition used by live composition and focused tests. */
    public void update(MenuInput input) { update(input, event -> { }); }

    /** Neutral feedback events are adapted by the host; no engine audio dependency. */
    public void update(MenuInput input, java.util.function.Consumer<Feedback> feedback) {
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(feedback, "feedback");
        var before = feedbackState();
        boolean back = (input.escape() && !previousEscape) || (input.menuBack() && !previousInput.menuBack())
                || input.pointerBack();
        boolean accept = (input.menuAccept() && !previousInput.menuAccept()) || input.pointerClick();
        feedbackError = false;
        updateInput(input);
        if (locateRomRequest != null) return; // The title plays the locator's opening cue.
        if (feedbackError) feedback.accept(Feedback.ERROR);
        else if (!before.equals(feedbackState())) feedback.accept(back ? Feedback.CANCEL : accept ? Feedback.CONFIRM : Feedback.NAVIGATE);
    }

    private List<Object> feedbackState() {
        return List.of(storedIndex, moreChoice, moreInstalled, selectedIndex, detailScrollOffset, actionFocus, selectedAction, detailsPage,
                noticesPage != null, orderPage, orderReading, pageOffset, closeRequested, discardPrompt, promptChoice, confirmChoice, statusMessage, editor.pendingState(),
                java.util.Optional.ofNullable(armedTrust), java.util.Optional.ofNullable(armedCascade),
                sourceChoice, playRequest == null ? false : playRequest, discover == null ? false : discover.feedbackState(),
                browser == null ? false : browser.feedbackState(),
                shelfOpen() ? shelf.feedbackState() : false);
    }

    /** Attach before first input. A null snapshot starts a local read. Only Discover refreshes. */
    public void connectShelf(ModShelf market, ModShelf.Snapshot snapshot, PixelFont font,
                             Supplier<CompletableFuture<PickedModPackage>> chooseFile) {
        if (!editor.editable() || shelf != null) throw new IllegalStateException("Cannot attach a marketplace");
        shelf = new ModShelfSession(market, snapshot, font, chooseFile);
        installed = new InstalledShelf(shelf);
        var manifests = new HashMap<String, ModManifest>();
        descriptorsById.forEach((id, descriptor) -> manifests.put(id, descriptor.manifest()));
        shelf.manifests(manifests);
        actionFocus = false;
        rebuildRows(null);
    }

    /** Tests with temporary storage can wait for the reader after closing the view. */
    public Future<?> pendingInstalledReadForTest() {
        return shelf == null ? null : shelf.pendingRead();
    }

    private InstalledShelf installed;
    private boolean moreInstalled;
    private int moreChoice;
    private int storedIndex = -1;
    private List<ModShelf.Entry> unavailable = List.of();
    private Map<String, ModShelf.Entry> downloads = Map.of();
    private ModShelf.Snapshot displayed;

    private boolean offerMissing;

    /** Mods which an older version of the game included are offered on Discover as soon as the page is quiet. */
    private boolean openOffer() {
        if (offerMissing && !shelfOpen() && !detailsPage && noticesPage == null && !orderPage && !discardPrompt && !moreInstalled
                && discover == null && armedTrust == null && armedCascade == null && !editor.dirty()) {
            offerMissing = false;
            openDiscover();
            return true;
        }
        return false;
    }

    private void syncInstalled() {
        var current = shelf.local();
        if (current == displayed) return;
        displayed = current;
        offerMissing |= ModShelfBrowser.offers(current);
        var known = new HashMap<String, ModShelf.Entry>();
        var extra = new ArrayList<ModShelf.Entry>();
        for (var entry : current.entries()) {
            if (entry.installed() == null) continue;
            if (!descriptorsById.containsKey(entry.id())) {
                if (gameFilter == null || gameFilter.equals(entry.baseGame()) || "any".equals(entry.baseGame()))
                    extra.add(entry);
            } else if (entry.state() != ModShelf.State.ID_CONFLICT) known.put(entry.id(), entry);
        }
        unavailable = List.copyOf(extra);
        downloads = Map.copyOf(known);
        if (storedIndex >= extra.size()) storedIndex = -1;
        if (rows.isEmpty() && !extra.isEmpty()) storedIndex = 0;
    }

    private int installedIndex() { return storedIndex < 0 ? selectedIndex : rows.size() + storedIndex; }

    private ModShelfScreen.Item installedItem(int index) {
        if (index >= rows.size()) return new ModShelfScreen.Item(null, unavailable.get(index - rows.size()));
        Row row = rows.get(index);
        if (row.descriptor() == null) return null;
        var entry = downloads.get(row.identity());
        if (entry != null && (!isBundled(row.descriptor()) || ModShelfScreen.updatesBuiltIn(entry))) return new ModShelfScreen.Item(null, entry);
        return new ModShelfScreen.Item(new ModDiscoverScreen.Listing(index, row.descriptor().manifest(), toView(row)), null);
    }

    private DiscoverShelfView.Row installedRow(int index) {
        var item = installedItem(index);
        if (item == null) return new DiscoverShelfView.Row("", rows.get(index).identity(), "",
                UiMessages.text("menu.mods.ui.blocked_caps"), MenuChrome.RED, "",
                UiMessages.text("menu.mods.ui.invalid_jars_cannot_be_enabled"), MenuChrome.Icon.FOLDER);
        return InstalledShelf.row(item, isEnabled(item.id()), displayed, cartridgeAvailability);
    }

    private Set<String> enabledIds() {
        var enabled = new HashSet<String>();
        for (var entry : editor.pendingState().entries()) if (entry.enabled()) enabled.add(entry.id());
        return enabled;
    }

    private List<Action> installedActions() {
        if (storedIndex >= 0) return List.of(Action.DETAILS, Action.NOTICES, Action.APPLY);
        if (levelsSelected()) return List.of(Action.PLAY, Action.DETAILS, Action.NOTICES, Action.APPLY);
        return rows.isEmpty() ? List.of(Action.NOTICES, Action.APPLY)
                : List.of(Action.DETAILS, Action.ORDER, Action.NOTICES, Action.APPLY);
    }

    private void updateInstalled(MenuInput input, int dx, int dy, boolean accept, boolean options) {
        syncInstalled();
        if (openOffer()) return;
        int size = rows.size() + unavailable.size();
        int x = input.pointerX(), y = input.pointerY();
        boolean click = input.pointerClick();
        if (input.wheel() != 0) dy = -input.wheel();
        if (moreInstalled) {
            var menu = installedActions();
            moreChoice = Math.floorMod(moreChoice + dy + dx, menu.size());
            for (int i = 0; click && i < menu.size(); i++) {
                if (over(x, y, 12, 72 + i * InstalledShelf.step(), 296, InstalledShelf.step() - 3)) {
                    moreChoice = i;
                    accept = true;
                }
            }
            if (options) moreInstalled = false;
            if (!accept) return;
            moreInstalled = false;
            pageOffset = detailScrollOffset = 0;
            switch (menu.get(moreChoice)) {
                case PLAY -> playSelected();
                case DETAILS -> openInstalledDetails(installedItem(installedIndex()));
                case ORDER -> orderPage = true;
                case NOTICES -> noticesPage = new NoticesPage();
                case APPLY -> applyDraft();
                default -> throw new IllegalStateException();
            }
            return;
        }
        var target = DiscoverShelfView.target(input, size);
        if (dx != 0 || input.horizontalSwipe() != 0 || target == DiscoverShelfView.Target.DISCOVER || size == 0 && accept) {
            openDiscover();
            return;
        }
        if (options || target == DiscoverShelfView.Target.MORE) {
            moreInstalled = true;
            moreChoice = 0;
            return;
        }
        if (size == 0) return;
        int current = installedIndex();
        int hit = click || input.pointerMoved() ? installed.hit(input, current, size) : -1;
        int next = hit >= 0 ? hit : Math.clamp(current + dy, 0, size - 1);
        if (next != current) {
            if (next < rows.size()) select(next);
            else storedIndex = next - rows.size();
            statusMessage = "";
        }
        var item = installedItem(next);
        if (click && (hit >= 0 || over(x, y, 8, 35, 304, 70)) || accept && storedIndex >= 0) {
            openInstalledDetails(item);
        } else if (accept) {
            if (item == null) detailsPage = true;
            else toggleSelected();
        }
    }

    private void openInstalledDetails(ModShelfScreen.Item item) {
        if (item == null || editor.dirty()) {
            if (storedIndex < 0) { detailsPage = true; detailScrollOffset = 0; }
            else statusMessage = UiMessages.text("menu.mods.catalogue.dirty");
            return;
        }
        shelf.details(item, enabledIds(), rows.size() + unavailable.size());
    }

    private void renderInstalled() {
        syncInstalled();
        String status = !statusMessage.isBlank() ? statusMessage : editor.dirty()
                ? UiMessages.text("menu.mods.ui.draft_choose_apply_to_save") : "";
        if (moreInstalled) {
            var menu = installedActions();
            moreChoice = Math.min(moreChoice, menu.size() - 1);
            installed.more(previousInput, ticks, moreChoice, menu.stream().map(Action::label).toList(),
                    patternBudgetLine(), status);
            return;
        }
        int size = rows.size() + unavailable.size();
        var item = size == 0 ? null : installedItem(installedIndex());
        installed.render(previousInput, cartridgeAvailability, ticks, installedIndex(), size,
                this::installedRow, item, status,
                storedIndex < 0 && item != null ? isEnabled(item.id()) : null);
    }

    private boolean shelfOpen() { return shelf != null && shelf.open(); }

    private List<ModDiscoverScreen.Listing> builtIns() {
        return bundledRows.stream().map(i -> {
            Row row = rows.get(i);
            return new ModDiscoverScreen.Listing(i, row.descriptor().manifest(), toView(row));
        }).toList();
    }

    private void openBundled() {
        discover = new ModDiscoverScreen(builtIns(), lastDiscoveredId);
    }

    private void openDiscover() {
        if (shelf != null) {
            if (editor.dirty()) {
                statusMessage = UiMessages.text("menu.mods.catalogue.dirty");
                feedbackError = true;
                return;
            }
            if (gameFilter != null) setGameFilter(null);
            syncInstalled();
            shelf.open(builtIns(), enabledIds(), rows.size() + unavailable.size(), lastDiscoveredId);
        } else if (catalogue == null) openBundled();
        else sourceChoice = 0;
    }

    // Constructing the online browser starts a refresh. Browsing the bundle must stay offline.
    private void openOnline() {
        if (editor.dirty()) {
            // A successful install or a newly learned withdrawal can replace this editor.
            statusMessage = UiMessages.text("menu.mods.catalogue.dirty");
            feedbackError = true;
        } else {
            statusMessage = "";
            Set<String> scanned = new HashSet<>();
            for (var descriptor : descriptorsInScanOrder) {
                if (catalogue.owns(descriptor)) scanned.add(descriptor.sha256());
            }
            browser = new ModCatalogueScreen(catalogue, !bundledRows.isEmpty(), cartridgeAvailability, scanned);
        }
    }

    public void focusInstalled(String id) {
        if (gameFilter != null) setGameFilter(null);
        if (shelf != null) {
            syncInstalled();
            for (int i = 0; i < unavailable.size(); i++) {
                if (unavailable.get(i).id().equals(id)) { storedIndex = i; return; }
            }
        }
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).identity().equals(id)) {
                select(i);
                return;
            }
        }
    }

    public String reloadSelection() { return reloadSelection; }
    public Image screenshot() {
        if (showingShelfImage()) return shelf.image();
        return browser == null || discover != null ? null : browser.screenshot();
    }
    private boolean showingShelfImage() {
        return shelf != null && discover == null && !detailsPage && noticesPage == null && !orderPage && !discardPrompt
                && armedTrust == null && armedCascade == null && !moreInstalled;
    }
    public boolean showingCover() { return showingShelfImage() && shelf.cover(); }
    public Image detailCover() {
        if (!detailsPage || browser != null || discover != null || rows.isEmpty()) return null;
        ModDescriptor descriptor = rows.get(selectedIndex).descriptor();
        return descriptor == null ? null : localCovers.coverFor(descriptor);
    }

    public void close() {
        localCovers.close();
        noticesPage = null;
        if (shelf != null) shelf.close();
        sourceChoice = -1;
        if (browser != null) browser.close();
        browser = null;
    }

    private void updateInput(MenuInput input) {
        Objects.requireNonNull(input, "input");
        ticks++;
        detailsLabel = input.detailsLabel();
        confirmLabel = input.confirmLabel();
        backLabel = input.backLabel();
        directionLabel = input.directionLabel();
        controller = input.controller();
        boolean escapeEdge = input.escape() && !previousEscape;
        previousEscape = input.escape();
        if (suppressInputUntilNeutral) {
            previousInput = input;
            if (isMenuNeutral(input)) suppressInputUntilNeutral = false;
            return;
        }
        boolean up = input.menuUp() && !previousInput.menuUp();
        boolean down = input.menuDown() && !previousInput.menuDown();
        boolean left = input.menuLeft() && !previousInput.menuLeft();
        boolean right = input.menuRight() && !previousInput.menuRight();
        boolean details = input.menuDetails() && !previousInput.menuDetails();
        boolean accept = input.menuAccept() && !previousInput.menuAccept();
        boolean back = (input.menuBack() && !previousInput.menuBack()) || input.pointerBack();
        previousInput = input;
        // Mouse: hovering a row, action or prompt button focuses it and clicking runs it;
        // the wheel scrolls and the right button goes back.
        boolean click = input.pointerClick();
        boolean hover = click || input.pointerMoved();
        int px = input.pointerX();
        int py = input.pointerY();
        int wheel = input.wheel();

        if (closeAfterApply && !activationRequested) {
            closeAfterApply = false;
            if (reloadFailure == null && saveFailure == null) { closeRequested = true; return; }
        }
        if (sourceChoice >= 0) {
            if (escapeEdge || back) {
                sourceChoice = -1;
                return;
            }
            if (up || down || left || right) sourceChoice = 1 - sourceChoice;
            for (int i = 0; hover && i < 2; i++) {
                if (!over(px, py, 16, sourceY(i), 288, sourceHeight())) continue;
                sourceChoice = i;
                accept |= click;
            }
            if (accept) {
                int chosen = sourceChoice;
                sourceChoice = -1;
                if (chosen == onlineRow()) openOnline();
                else if (!bundledRows.isEmpty()) openBundled();
            }
            return;
        }
        if (discardPrompt) {
            ButtonRow buttons = promptButtons();
            for (int i = 0; hover && i < buttons.labels().length; i++) {
                if (!over(px, py, buttons.x()[i], PROMPT_Y, buttons.width()[i], promptHeight())) continue;
                promptChoice = i;
                accept |= click;
            }
            if (left) promptChoice = Math.floorMod(promptChoice - 1, 3);
            if (right) promptChoice = (promptChoice + 1) % 3;
            if (escapeEdge || back) discardPrompt = false;
            else if (accept) {
                discardPrompt = false;
                switch (promptChoice) {
                    case 0 -> {
                        applyDraft();
                        closeAfterApply = activationRequested;
                    }
                    case 1 -> { editor.discardDraft(); closeRequested = true; }
                    default -> { }
                }
            }
            return;
        }
        if (shelfOpen() && discover == null) {
            var result = shelf.update(input, right ? 1 : left ? -1 : 0, down ? 1 : up ? -1 : 0,
                    accept, details, escapeEdge || back);
            var item = shelf.selected();
            if (item != null) lastDiscoveredId = item.id();
            switch (result) {
                case CLOSE -> close();
                case INSTALLED -> {
                    close();
                    if (item != null) focusInstalled(item.id());
                }
                case RELOAD -> {
                    reloadSelection = Objects.requireNonNullElse(lastDiscoveredId, "");
                    close();
                    activationRequested = true;
                }
                case DISCOVER -> { close(); openDiscover(); }
                case REPORT -> {
                    close();
                    detailsPage = true;
                    detailScrollOffset = 0;
                }
                case TOGGLE -> {
                    close();
                    if (item.local() != null) {
                        select(item.local().managerRow());
                        toggleSelected();
                    } else {
                        focusInstalled(item.id());
                        if (storedIndex < 0 && !rows.isEmpty() && rows.get(selectedIndex).identity().equals(item.id()))
                            toggleSelected();
                    }
                }
                case CARD -> cardRequest = item.id();
                case LOCATE -> locateRomRequest = item.entry().needs();
                case BUILT_IN -> {
                    discover = new ModDiscoverScreen(List.of(item.local()), item.id());
                    discover.openDetails();
                }
                case IMPORT, NONE -> { }
            }
            return;
        }
        if (discover != null) {
            var result = discover.update(input, right ? 1 : left ? -1 : 0, down ? 1 : up ? -1 : 0,
                    accept, details, escapeEdge || back, cartridgeAvailability);
            switch (result) {
                case CLOSE, MANAGE -> {
                    var item = discover.selected();
                    lastDiscoveredId = item.card().id();
                    discover = null;
                    if (result == ModDiscoverScreen.Result.MANAGE) {
                        close();
                        select(item.managerRow());
                        statusMessage = "";
                    }
                }
                case LOCATE -> locateRomRequest = discover.selected().card().baseGame();
                case NONE -> {
                    if (shelfOpen() && !discover.reading()) discover = null;
                }
            }
            return;
        }
        if (browser != null) {
            var result = browser.update(input, right ? 1 : left ? -1 : 0, down ? 1 : up ? -1 : 0,
                    accept, details, escapeEdge || back);
            switch (result) {
                case CLOSE -> close();
                case BUNDLED -> openBundled();
                case MANAGE -> {
                    var id = browser.selectedId();
                    close();
                    focusInstalled(id);
                }
                case RELOAD -> {
                    reloadSelection = Objects.requireNonNullElse(browser.selectedId(), "");
                    close();
                    activationRequested = true;
                }
                case ERROR -> feedbackError = true;
                case NONE -> { }
            }
            return;
        }
        if (escapeEdge || back) {
            if (moreInstalled) { moreInstalled = false; return; }
            if (orderReading) { orderReading = false; return; }
            if (detailsPage || noticesPage != null || orderPage) { detailsPage = false; noticesPage = null; orderPage = false; return; }
            // Keyboard Back steps from the buttons to the list; right-click goes straight back.
            if (shelf == null && actionFocus && !rows.isEmpty() && !input.pointerBack()) { actionFocus = false; return; }
            handleBack();
            return;
        }
        if (orderPage) {
            if (details) { orderReading = !orderReading; pageOffset = 0; return; }
            if (orderReading) {
                if (wheel != 0) { up = wheel > 0; down = wheel < 0; }
                if (up || down || left || right) pageOffset = Math.clamp(pageOffset
                        + (down ? 1 : up ? -1 : right ? visibleDetailCapacity() : -visibleDetailCapacity()),
                        0, Math.max(0, orderLines().size() - visibleDetailCapacity()));
                return;
            }
            if (wheel != 0) { reorderSelected(wheel > 0 ? -1 : 1); return; }
            accept |= click;
            if (up || down || left || right) reorderSelected(down || right ? 1 : -1);
            if (accept) orderPage = false;
            return;
        }
        if (detailsPage || noticesPage != null) {
            // A click leaves a reading page; its keyboard-only actions stay on Enter.
            if (click) { detailsPage = false; noticesPage = null; return; }
            if (wheel != 0) { up = wheel > 0; down = wheel < 0; }
            if (detailsPage) {
                if (accept && editor.editable() && selectedEnabledCodeNeedsTrust()) {
                    detailsPage = false;
                    toggleSelected(false);
                    return;
                }
                if (up || down || left || right) scrollDetails(down ? 1 : up ? -1
                        : right ? visibleDetailCapacity() : -visibleDetailCapacity());
            } else {
                if (up || down || left || right) pageOffset = Math.clamp(pageOffset
                        + (down ? 1 : up ? -1 : right ? visibleDetailCapacity() : -visibleDetailCapacity()),
                        0, Math.max(0, noticesPage.lines().size() - visibleDetailCapacity()));
                if (accept && (saveFailure != null || reloadFailure != null)) applyDraft();
            }
            return;
        }
        if (shelf != null && armedTrust == null && armedCascade == null) {
            updateInstalled(input, right ? 1 : left ? -1 : 0, down ? 1 : up ? -1 : 0, accept, details);
            return;
        }
        if (armedTrust != null || armedCascade != null) {
            // Hovering a button focuses it; clicking runs it, as Enter runs the focused one.
            ButtonRow buttons = confirmButtons();
            for (int i = 0; hover && i < buttons.labels().length; i++) {
                if (!over(px, py, buttons.x()[i], CONFIRM_ACTION_Y, buttons.width()[i], 18)) continue;
                confirmChoice = i;
                accept |= click;
            }
            if (left || right) { confirmChoice = 1 - confirmChoice; return; }
            // Details pages a description that does not fit (wrapping to the top); the wheel scrolls it.
            // Up/down still cancel and return to the list below.
            if (details || wheel != 0) {
                int maxOffset = Math.max(0, confirmationLines().size() - confirmationCapacity());
                pageOffset = details ? (pageOffset >= maxOffset ? 0 : Math.min(maxOffset, pageOffset + confirmationCapacity()))
                        : Math.clamp(pageOffset - wheel, 0, maxOffset);
                return;
            }
            if (shelf != null && (up || down)) { cancelArmedConfirmation(); return; }
            if (accept) {
                if (confirmChoice == 1) cancelArmedConfirmation();
                else if (editor.editable()) toggleSelected();
                return;
            }
        } else {
            ButtonRow buttons = actionButtons();
            for (int i = 0; hover && i < buttons.labels().length; i++) {
                if (!over(px, py, buttons.x()[i], actionY(), buttons.width()[i], actionHeight())) continue;
                actionFocus = true;
                selectedAction = i;
                accept |= click;
            }
            int end = Math.min(rows.size(), scrollOffset + visibleRowCapacity());
            for (int index = scrollOffset; hover && index < end; index++) {
                if (!over(px, py, 8, LIST_Y - 2 + (index - scrollOffset) * rowHeight(), 304, rowHeight())) continue;
                if (actionFocus || index != selectedIndex) {
                    actionFocus = false;
                    selectedIndex = index;
                    detailScrollOffset = 0;
                    statusMessage = "";
                }
                accept |= click;
            }
            if (wheel != 0 && !rows.isEmpty()) {
                actionFocus = false;
                moveSelection(-wheel);
                return;
            }
        }
        if (actionFocus || rows.isEmpty()) {
            actionFocus = true;
            if (left || right) selectedAction = Math.floorMod(selectedAction + (right ? 1 : -1), actions().size());
            if ((up || down) && !rows.isEmpty()) { actionFocus = false; return; }
            if (accept) {
                pageOffset = 0;
                switch (actions().get(selectedAction).action()) {
                    case PLAY -> playSelected();
                    case DETAILS -> { detailsPage = true; detailScrollOffset = 0; }
                    case ORDER -> { orderPage = true; orderReading = false; }
                    case NOTICES -> noticesPage = new NoticesPage();
                    case DISCOVER -> openDiscover();
                    case APPLY -> applyDraft();
                    case BACK -> closeRequested = true;
                }
            }
            return;
        }
        if (input.startHeld() && (up || down)) {
            cancelArmedConfirmation();
            detailsPage = true;
            scrollDetails(down ? 1 : -1);
            return;
        }
        if (up || down || left || right) {
            cancelArmedConfirmation();
            if ((up && selectedIndex == 0) || (down && selectedIndex == rows.size() - 1)) {
                actionFocus = true;
                selectedAction = 0;
            } else if (up) moveSelection(-1);
            else if (down) moveSelection(1);
            else if (left) reorderSelected(-1);
            else { actionFocus = true; selectedAction = 0; }
            return;
        }
        if (accept) {
            pageOffset = 0;
            if (editor.editable()) toggleSelected();
            else { detailsPage = true; detailScrollOffset = 0; }
        }
    }

    private int onlineRow() { return bundledRows.isEmpty() ? 0 : 1; }
    private static int sourceHeight() { return Math.max(24, lineHeight() + 8); }
    private static int sourceY(int row) { return 54 + 66 * row; }

    private void renderSources() {
        text.page(UiMessages.text("menu.mods.discover.title"), "");
        for (int i = 0; i < 2; i++) {
            int y = sourceY(i);
            boolean online = i == onlineRow();
            String label = online ? UiMessages.text("menu.mods.discover.online")
                    : bundledRows.isEmpty() ? UiMessages.text("menu.mods.ui.back")
                    : UiMessages.text("menu.mods.discover.bundled");
            button(16, y, 288, sourceHeight(), label, sourceChoice == i, false);
            if (!online && bundledRows.isEmpty()) continue;
            String note = online ? UiMessages.text("menu.mods.discover.signed_packs")
                    : UiMessages.text("menu.mods.catalogue.local");
            String page = com.openggf.game.MenuStyle.pageText(note, 280, SCALE, ticks);
            draw(page, 20, y + sourceHeight() + 6, .72f, .77f, .9f);
        }
        text.footer(List.of(new Hint(verticalKey(), UiMessages.text("menu.mods.merge.choose")),
                new Hint(confirmLabel, UiMessages.text("menu.mods.merge.select")),
                new Hint(backLabel, UiMessages.text("menu.mods.merge.back"))), controller, ticks);
    }

    public void render() {
        if (text == null) return;
        text.begin();
        try {
            if (sourceChoice >= 0) {
                renderSources();
                return;
            }
            if (shelfOpen() && discover == null) {
                shelf.render(previousInput, cartridgeAvailability, ticks);
                return;
            }
            if (discover != null) {
                discover.render(text, cartridgeAvailability, previousInput, ticks);
                return;
            }
            if (browser != null) {
                browser.render(text, previousInput, ticks);
                return;
            }
            if (discardPrompt) {
                text.page(UiMessages.text("menu.mods.ui.mod_manager_caps"), UiMessages.text("menu.mods.merge.unsaved_changes"));
                text.panel(20, 70, 280, 74);
                drawPrimary(UiMessages.text("menu.mods.ui.save_mod_changes"), 32, 80, 1, .84f, .3f);
                draw(UiMessages.text("menu.mods.merge.your_mod_choices_have_not_been_saved_yet"), 32, 95, .72f, .77f, .9f);
                ButtonRow buttons = promptButtons();
                for (int i = 0; i < buttons.labels().length; i++)
                    button(buttons.x()[i], PROMPT_Y, buttons.width()[i], promptHeight(), buttons.labels()[i], promptChoice == i, i == 0);
                text.footer(List.of(new Hint(horizontalKey(), UiMessages.text("menu.mods.merge.choose")), new Hint(confirmLabel, UiMessages.text("menu.mods.merge.select")),
                        new Hint(backLabel, UiMessages.text("menu.mods.merge.keep_editing"))), controller, ticks);
                return;
            }
            if (armedTrust != null || armedCascade != null) {
                renderConfirmationPage();
                return;
            }
            if (orderPage) {
                if (orderReading) renderReadingPage(UiMessages.text("menu.mods.ui.mod_order_caps"), orderLines(), pageOffset,
                        List.of(new Hint(verticalKey(), UiMessages.text("menu.mods.merge.read")),
                                new Hint(horizontalKey(), UiMessages.text("menu.mods.merge.page")),
                                new Hint(backLabel, UiMessages.text("menu.mods.merge.back"))));
                else renderOrderPage();
                return;
            }
            if (detailsPage) {
                List<Hint> hints = new ArrayList<>();
                hints.add(new Hint(verticalKey(), UiMessages.text("menu.mods.merge.read")));
                hints.add(new Hint(horizontalKey(), UiMessages.text("menu.mods.merge.page")));
                if (editor.editable() && selectedEnabledCodeNeedsTrust())
                    hints.add(new Hint(confirmLabel, UiMessages.text("menu.mods.merge.disable_without_trust")));
                hints.add(new Hint(backLabel, UiMessages.text("menu.mods.merge.back")));
                renderReadingPage(UiMessages.text("menu.mods.ui.mod_details_caps"), detailReadingLines(), detailScrollOffset, hints);
                return;
            }
            if (noticesPage != null) {
                List<ReadingLine> lines = noticesPage.lines();
                List<Hint> hints = new ArrayList<>();
                hints.add(new Hint(verticalKey(), UiMessages.text("menu.mods.merge.read")));
                if (saveFailure != null || reloadFailure != null) hints.add(new Hint(confirmLabel, UiMessages.text("menu.mods.merge.retry_apply")));
                hints.add(new Hint(backLabel, UiMessages.text("menu.mods.merge.back")));
                renderReadingPage(UiMessages.text("menu.mods.ui.mod_notices_caps"), lines, pageOffset, hints);
                return;
            }
            if (shelf != null) { renderInstalled(); return; }
            int enabledCount = (int) rows().stream().filter(RowView::enabled).count();
            text.page(UiMessages.text("menu.mods.ui.mod_manager_caps"), editor.editable()
                    ? UiMessages.text("menu.mods.merge.installed_count", Map.of("count", rows.size(), "enabled", enabledCount))
                    : UiMessages.text("menu.mods.merge.mods_are_fixed_for_this_launch"));
            text.panel(6, 48, 308, listPanelHeight());
            int y = LIST_Y;
            if (rows.isEmpty()) draw(shelf != null || catalogue != null ? UiMessages.text("menu.mods.catalogue.start")
                    : gameFilter == null ? UiMessages.text("menu.mods.ui.no_mods_apply_to_rescan_jars")
                    : UiMessages.text("menu.mods.ui.no_mods_apply_to_this_game"), 12, y + 1, 1f, 1f, 1f);
            for (RowView row : visibleRows()) {
                boolean selected = rows.get(selectedIndex).identity().equals(row.identity());
                if (selected && !actionFocus) text.focus(8, y - 2, 304, rowHeight());
                drawRow(row, y, selected && !actionFocus);
                y += rowHeight();
            }
            text.scrollbar(310, 50, visibleRowCapacity() * rowHeight() - 4, scrollOffset, visibleRowCapacity(), rows.size());
            String position = (rows.isEmpty() ? "0" : Integer.toString(selectedIndex + 1)) + " / " + rows.size();
            draw(patternBudgetLine(), 9, budgetY(), .53f, .58f, .74f);
            draw(position, 311 - measuredWidth(position, SCALE), budgetY(), .53f, .58f, .74f);
            List<String> banners = bannerLines();
            boolean failure = reloadFailure != null || saveFailure != null;
            String banner = reloadFailure != null ? UiMessages.text("menu.mods.reload_failed", Map.of("error", reloadFailure))
                    : saveFailure != null ? UiMessages.text("menu.mods.save_failed", Map.of("error", saveFailure))
                    : editor.dirty() ? UiMessages.text("menu.mods.ui.draft_choose_apply_to_save")
                    : banners.isEmpty() ? UiMessages.text("menu.mods.merge.no_unsaved_changes") : banners.getFirst();
            text.status(banner, 9, budgetY() + lineHeight() + 1, failure ? Tone.ERROR : editor.dirty() || !banners.isEmpty() ? Tone.WARNING : Tone.GOOD);
            if (!statusMessage.isBlank()) text.status(statusMessage, 9, budgetY() + 2 * (lineHeight() + 1), Tone.WARNING);
            ButtonRow buttons = actionButtons();
            for (int i = 0; i < buttons.labels().length; i++) {
                boolean primary = actions().get(i).action() == Action.APPLY && editor.dirty();
                button(buttons.x()[i], actionY(), buttons.width()[i], actionHeight(), buttons.labels()[i],
                        actionFocus && selectedAction == i, primary);
            }
            List<Hint> hints = new ArrayList<>();
            if (actionFocus) {
                hints.add(new Hint(horizontalKey(), UiMessages.text("menu.mods.merge.choose")));
                hints.add(new Hint(verticalKey(), UiMessages.text("menu.mods.merge.list")));
                hints.add(new Hint(confirmLabel, UiMessages.text("menu.mods.merge.open")));
            } else {
                hints.add(new Hint(verticalKey(), UiMessages.text("menu.mods.merge.select")));
                hints.add(new Hint(horizontalKey(), UiMessages.text("menu.mods.merge.actions")));
                hints.add(new Hint(confirmLabel, editor.editable() ? UiMessages.text("menu.mods.merge.toggle") : UiMessages.text("menu.mods.merge.details")));
            }
            hints.add(new Hint(backLabel, UiMessages.text("menu.mods.merge.back")));
            text.footer(hints, controller, ticks);
        } finally {
            text.end();
        }
    }

    private List<ReadingLine> orderLines() {
        List<String> lines = new ArrayList<>();
        if (rows.isEmpty()) lines.add(UiMessages.text("menu.mods.ui.no_mods_to_reorder"));
        for (int i = 0; i < rows.size(); i++) {
            RowView row = toView(rows.get(i));
            lines.add((i + 1) + "  " + row.label());
            lines.add(row.identity());
        }
        lines.add(UiMessages.text("menu.mods.ui.up_moves_earlier_down_moves_later"));
        lines.add(UiMessages.text("menu.mods.ui.dependencies_must_stay_before_their_dependents"));
        lines.add(UiMessages.text("menu.mods.merge.choose_apply_to_save_the_new_order"));
        if (!statusMessage.isBlank()) lines.add(statusMessage);
        return readingLines(lines, false);
    }

    private static final int ORDER_VISIBLE = 8, ORDER_TOP = 51, ORDER_ROW = 12;

    /**
     * The load order as a numbered list with the moving mod focused, so a move is seen in place;
     * the rules sit below it and the position is in the header.
     */
    private void renderOrderPage() {
        text.page(UiMessages.text("menu.mods.ui.mod_order_caps"), rows.isEmpty() ? "" : UiMessages.text("menu.mods.merge.order_position", Map.of("position", selectedIndex + 1, "count", rows.size())));
        List<ReadingLine> rules = readingLines(List.of(UiMessages.text("menu.mods.ui.up_moves_earlier_down_moves_later"),
                UiMessages.text("menu.mods.ui.dependencies_must_stay_before_their_dependents"), UiMessages.text("menu.mods.merge.choose_apply_to_save_the_new_order")), false);
        int pitch = Math.max(ORDER_ROW, lineHeight());
        List<String> notice = statusMessage.isBlank() ? List.of()
                : com.openggf.game.MenuStyle.wrap(normalizeText(statusMessage), STATUS_WIDTH, SCALE);
        int ruleRoom = rules.size() * lineHeight() + (notice.isEmpty() ? 0 : notice.size() * lineHeight() + 4);
        int visible = Math.min(ORDER_VISIBLE, Math.max(1, Math.min(ORDER_VISIBLE * ORDER_ROW,
                190 - ORDER_TOP - 14 - ruleRoom) / pitch));
        text.panel(6, 47, 308, visible * pitch + 8);
        if (rows.isEmpty()) draw(UiMessages.text("menu.mods.ui.no_mods_to_reorder"), 12, ORDER_TOP + 1, .72f, .77f, .9f);
        int first = Math.clamp(selectedIndex - visible / 2, 0, Math.max(0, rows.size() - visible));
        for (int i = first; i < Math.min(rows.size(), first + visible); i++) {
            int y = ORDER_TOP + (i - first) * pitch;
            boolean moving = i == selectedIndex;
            if (moving) text.focus(9, y - 2, 296, pitch);
            String number = Integer.toString(i + 1);
            draw(number, 26 - text.width(number, SCALE), y + 1, .53f, .58f, .74f);
            RowView row = toView(rows.get(i));
            String gameId = row.gameLabel().replaceAll("[\\[\\]\\s]", "").toLowerCase(java.util.Locale.ROOT);
            if (gameId.contains("/")) gameId = "all";
            int x = 32 + text.gameBadge(32, y - 1, gameId) + 5;
            int right = moving ? 300 - text.tagWidth(UiMessages.text("menu.mods.merge.moving")) : 300;
            draw(fit(safeText(row.label()), right - x - 4, SCALE), x, y + 1, moving ? 1f : .91f, moving ? 1f : .93f, 1f);
            if (moving) text.tag(right, y - 1, UiMessages.text("menu.mods.merge.moving"), Tone.WARNING);
        }
        text.scrollbar(308, 50, visible * pitch + 2, first, visible, rows.size());
        int y = 47 + visible * pitch + 14;
        for (ReadingLine line : rules) { drawReadingLine(line, y); y += lineHeight(); }
        for (int i = 0; i < notice.size(); i++) {
            if (i == 0) text.status(notice.getFirst(), 9, y + 2, Tone.WARNING);
            else draw(notice.get(i), 20, y + 2 + i * lineHeight(), 1f, .75f, .3f);
        }
        text.footer(List.of(new Hint(verticalKey(), UiMessages.text("menu.mods.merge.move")),
                new Hint(detailsLabel, UiMessages.text("menu.mods.ui.details")),
                new Hint(backLabel, UiMessages.text("menu.mods.merge.actions"))), controller, ticks);
    }

    /** One mod: on/off switch, game badge, name, and its most actionable status tags at the right. */
    private void drawRow(RowView row, int y, boolean selected) {
        boolean live = row.valid() && !row.notLoaded();
        text.toggle(12, y + 2, row.enabled() && live, live);
        String gameId = row.gameLabel().replaceAll("[\\[\\]\\s]", "").toLowerCase(java.util.Locale.ROOT);
        if (gameId.contains("/")) gameId = "all";
        int x = 32 + text.gameBadge(32, y, gameId) + 5;
        int right = 306;
        List<String> badges = new ArrayList<>(row.badges());
        badges.sort(java.util.Comparator.comparingInt(ModManagerScreen::badgePriority));
        List<String> shown = new ArrayList<>();
        int used = 0;
        for (String badge : badges) {
            String label = badgeLabel(badge);
            int w = text.tagWidth(label) + 3;
            if (right - used - w < x + 60) break;
            shown.add(badge);
            used += w;
        }
        int hidden = badges.size() - shown.size();
        if (hidden > 0 && !shown.isEmpty()) used += text.tagWidth("+" + hidden) + 3;
        int nameRoom = right - used - x - 4;
        String name = safeText(row.label());
        name = fit(name, nameRoom, SCALE);
        float bright = !live ? .53f : row.enabled() || selected ? 1f : .91f;
        draw(name, x, y + 1, bright, !live ? .58f : bright, !live ? .74f : 1f);
        int tagX = right - used;
        for (String badge : shown) {
            tagX += text.tag(tagX, y, badgeLabel(badge), badgeTone(badge)) + 3;
        }
        if (hidden > 0 && !shown.isEmpty()) text.tag(tagX, y, "+" + hidden, Tone.MUTED);
    }

    private static int actionHeight() { return Math.max(ACTION_HEIGHT, MenuChrome.compactLineHeight() + 6); }
    private static int actionY() { return Math.min(ACTION_Y, com.openggf.game.MenuStyle.footerTop() - actionHeight() - 4); }
    private static int promptHeight() { return Math.max(PROMPT_HEIGHT, MenuChrome.compactLineHeight() + 6); }
    private static int rowHeight() { return Math.max(ROW_HEIGHT, MenuChrome.compactLineHeight() + 3); }
    private static int lineHeight() { return Math.max(LINE_HEIGHT, MenuChrome.compactLineHeight() + 2); }
    private static int budgetY() { return actionY() - 3 * lineHeight() - 4; }
    private static int listPanelHeight() { return Math.max(rowHeight() + 4, budgetY() - 5 - 48); }
    private static int visibleRowCapacity() { return Math.min(MAX_VISIBLE_ROWS, Math.max(1, (listPanelHeight() - 4) / rowHeight())); }
    private static int visibleDetailCapacity() { return Math.min(MAX_VISIBLE_DETAILS, Math.max(1, (Math.min(190, com.openggf.game.MenuStyle.footerTop() - 6) - 52) / lineHeight())); }
    private static int confirmationCapacity() { return Math.min(CONFIRM_VISIBLE_LINES, Math.max(1, 87 / lineHeight())); }

    private static int badgePriority(String badge) {
        return switch (badge) {
            case "TRUST REQUIRED" -> 0;
            case "UNSUPPORTED", "INVALID" -> 1;
            case "PLAY BLOCKED" -> 2;
            case "BLOCKED" -> 3;
            default -> 4;
        };
    }

    private static String badgeLabel(String badge) {
        return switch (badge) {
            case "TRUST REQUIRED" -> UiMessages.text("menu.mods.merge.needs_trust_caps");
            case "UNSUPPORTED" -> UiMessages.text("menu.mods.merge.unsupported_caps");
            case "INVALID" -> UiMessages.text("menu.mods.merge.invalid_caps");
            case "BUNDLED" -> UiMessages.text("menu.mods.ui.bundled_caps");
            case "BLOCKED" -> UiMessages.text("menu.mods.ui.blocked_caps");
            case "PLAY BLOCKED" -> UiMessages.text("menu.mods.ui.play_blocked_caps");
            case "ERROR" -> UiMessages.text("menu.mods.ui.error_caps");
            case "WARN" -> UiMessages.text("menu.mods.ui.warn_caps");
            case "RUNTIME ERROR" -> UiMessages.text("menu.mods.ui.runtime_error_caps");
            case "RUNTIME WARN" -> UiMessages.text("menu.mods.ui.runtime_warn_caps");
            case "OVERLAP" -> UiMessages.text("menu.mods.ui.overlap_caps");
            case "POSSIBLE CONFLICT" -> UiMessages.text("menu.mods.ui.possible_conflict_caps");
            case "RELATED BLOCKER" -> UiMessages.text("menu.mods.ui.related_blocker_caps");
            default -> badge;
        };
    }

    private static Tone badgeTone(String badge) {
        return switch (badge) {
            case "TRUST REQUIRED", "OVERLAP", "POSSIBLE CONFLICT", "WARN", "RUNTIME WARN" -> Tone.WARNING;
            case "BLOCKED", "PLAY BLOCKED", "RELATED BLOCKER", "INVALID", "UNSUPPORTED", "ERROR", "RUNTIME ERROR" -> Tone.ERROR;
            default -> Tone.INFO;
        };
    }

    private String verticalKey() { return controller ? directionLabel : KEYS_UP_DOWN; }
    private String horizontalKey() { return controller ? directionLabel : KEYS_LEFT_RIGHT; }

    private void renderReadingPage(String title, List<ReadingLine> lines, int requestedOffset, List<Hint> hints) {
        int offset = Math.clamp(requestedOffset, 0, Math.max(0, lines.size() - visibleDetailCapacity()));
        text.page(title, lines.size() <= visibleDetailCapacity() ? "" : UiMessages.text("menu.mods.merge.line_position", Map.of("first", offset + 1, "last", Math.min(lines.size(), offset + visibleDetailCapacity()), "count", lines.size())));
        text.panel(6, 47, 308, Math.min(143, com.openggf.game.MenuStyle.footerTop() - 53));
        if (detailsPage && detailCover() != null) text.panel(204, 52, 100, 70);
        for (int i = 0; i < visibleDetailCapacity() && offset + i < lines.size(); i++)
            drawReadingLine(lines.get(offset + i), 52 + i * lineHeight());
        text.scrollbar(308, 50, Math.min(137, com.openggf.game.MenuStyle.footerTop() - 59), offset, visibleDetailCapacity(), lines.size());
        text.footer(hints, controller, ticks);
    }

    /** Keep one layout for this visit. Scroll bounds and drawing both check the live reports. */
    private final class NoticesPage {
        private record Inputs(BannerData banners, String status, long language, long metrics, long sinkMetrics) { }
        private Inputs inputs;
        private long reportsRevision;
        private List<ReadingLine> lines;

        List<ReadingLine> lines() {
            // Read the revision first. A concurrent publication can force another snapshot
            // next frame, but can never mark an old snapshot as current.
            long revision = runtimeFindings.revision();
            var reports = inputs != null && reportsRevision == revision
                    ? inputs.banners().reports() : bannerReports(true);
            var current = new Inputs(bannerData(reports), statusMessage, UiMessages.revision(),
                    HostTextContext.revision(), text == null ? 0 : text.widthRevision());
            if (current.equals(inputs)) {
                reportsRevision = revision;
                return lines;
            }

            List<String> source = new ArrayList<>();
            if (!current.status().isBlank()) source.add(current.status());
            source.addAll(bannerLines(current.banners()));
            if (source.isEmpty()) source.add(editor.editable() ? UiMessages.text("menu.mods.ui.no_notices_apply_reloads_mods_at_title")
                    : UiMessages.text("menu.mods.ui.no_notices_mods_are_fixed_for_this_launch"));
            lines = readingLines(source, false);
            readingTones.clear(); // The wrapped lines now own the tones.
            inputs = current;
            reportsRevision = revision;
            return lines;
        }
    }

    private void renderConfirmationPage() {
        boolean trust = armedTrust != null;
        List<ReadingLine> lines = confirmationLines();
        int offset = Math.clamp(pageOffset, 0, Math.max(0, lines.size() - confirmationCapacity()));
        text.page(trust ? UiMessages.text("menu.mods.merge.trust_and_enable_caps") : UiMessages.text("menu.mods.ui.confirm_mod_changes_caps"), UiMessages.text("menu.mods.merge.review_before_changing_your_draft"));
        text.panel(6, 48, 308, 114);
        text.lead(trust ? UiMessages.text("menu.mods.merge.full_permissions_required") : armedCascade.enable()
                ? UiMessages.text("menu.mods.merge.enable_required_mods") : UiMessages.text("menu.mods.merge.disable_dependent_mods"), 13, 55, trust, Tone.WARNING);
        for (int i = 0; i < confirmationCapacity() && offset + i < lines.size(); i++)
            drawReadingLine(lines.get(offset + i), 72 + i * lineHeight());
        text.scrollbar(308, 70, 87, offset, confirmationCapacity(), lines.size());
        // Left/right (or the pointer) focuses a button and Enter/accept runs it; Back/Esc cancels.
        ButtonRow buttons = confirmButtons();
        for (int i = 0; i < buttons.labels().length; i++)
            button(buttons.x()[i], CONFIRM_ACTION_Y, buttons.width()[i], 18, buttons.labels()[i], confirmChoice == i, i == 0);
        List<Hint> hints = new ArrayList<>();
        hints.add(new Hint(horizontalKey(), UiMessages.text("menu.mods.merge.choose")));
        if (lines.size() > confirmationCapacity()) hints.add(new Hint(detailsLabel, UiMessages.text("menu.mods.merge.read_all")));
        hints.add(new Hint(confirmLabel, UiMessages.text("menu.mods.merge.select")));
        hints.add(new Hint(backLabel, UiMessages.text("menu.mods.merge.cancel")));
        text.footer(hints, controller, ticks);
    }

    private List<ReadingLine> confirmationLines() {
        List<ReadingLine> lines = new ArrayList<>();
        Set<String> affected = armedTrust != null ? armedTrust.enableIds() : armedCascade.ids();
        addReadingLines(lines, affected.size() == 1 ? UiMessages.text("menu.mods.merge.affected_mod") : UiMessages.text("menu.mods.merge.affected_mods", Map.of("count", affected.size())),
                ReadingStyle.SECTION, Tone.INFO);
        // Pending order is stable even though the armed sets do not preserve order.
        for (ModState.Entry entry : editor.pendingState().entries()) {
            if (!affected.contains(entry.id())) continue;
            ModDescriptor descriptor = descriptorsById.get(entry.id());
            addReadingLines(lines, descriptor == null ? entry.id() : descriptor.displayName(),
                    ReadingStyle.TITLE, Tone.INFO);
            addReadingLines(lines, UiMessages.text("menu.mods.merge.id", Map.of("id", entry.id())), ReadingStyle.FIELD, Tone.MUTED);
        }
        addReadingLines(lines, UiMessages.text("menu.mods.merge.what_changes"), ReadingStyle.SECTION, Tone.INFO);
        if (armedTrust != null) {
            addReadingLines(lines, UiMessages.text("menu.mods.merge.this_mod_contains_code_and_runs_with_full_permissions"), ReadingStyle.BODY, Tone.WARNING);
            addReadingLines(lines, UiMessages.text("menu.mods.merge.confirm_trusts_this_jar_and_enables_these_mods"), ReadingStyle.BODY, Tone.MUTED);
        } else {
            addReadingLines(lines, armedCascade.enable() ? UiMessages.text("menu.mods.merge.the_listed_mods_will_be_enabled_together")
                    : UiMessages.text("menu.mods.merge.the_listed_mods_will_be_disabled_together"), ReadingStyle.BODY, Tone.MUTED);
        }
        addReadingLines(lines, UiMessages.text("menu.mods.merge.apply_saves_and_reloads_cancel_keeps_your_draft"), ReadingStyle.BODY, Tone.MUTED);
        return List.copyOf(lines);
    }

    /** {@code column} is the value column of an aligned field, or 0 for an inline line. */
    private record ReadingLine(String value, ReadingStyle style, Tone tone, int column) {
        ReadingLine(String value, ReadingStyle style, Tone tone) { this(value, style, tone, 0); }
    }

    private void drawReadingLine(ReadingLine line, int y) {
        if (line.column() > 0 && line.style() == ReadingStyle.FIELD) text.readingField(line.value(), 12, y, line.column(), line.tone());
        else if (line.style() == ReadingStyle.FIELD_VALUE) text.readingLine(line.value(), 12 + line.column(), y, line.style(), line.tone());
        else text.readingLine(line.value(), 12, y, line.style(), line.tone());
    }

    /** Where the value of a "label: value" line starts, or 0. Chinese labels end in a full-width colon. */
    public static int fieldValue(String line) {
        int plain = line.indexOf(": "), wide = line.indexOf('\uff1a');
        if (wide > 0 && (plain < 0 || wide < plain)) return wide + 1;
        return plain <= 0 ? 0 : plain + 2;
    }

    private static final int MAX_FIELD_COLUMN = 94;

    /**
     * Details read as a label column: every field value starts at one column after the widest
     * short label and wraps within it. Labels too long for the column stay inline.
     */
    private List<ReadingLine> detailReadingLines() {
        List<ReadingLine> inline = readingLines(detailLines(), true);
        int column = 0;
        for (String value : detailLines()) {
            int start = fieldValue(value);
            if (start == 0 || findingTone(value) != null) continue;
            int width = measuredWidth(value.substring(0, start).stripTrailing(), SCALE) + 6;
            if (width <= MAX_FIELD_COLUMN) column = Math.max(column, width);
        }
        if (column == 0) return inline;
        List<ReadingLine> result = new ArrayList<>();
        List<String> source = detailLines();
        int coverRows = detailsPage && detailCover() != null ? Math.max(1, (74 + lineHeight() - 1) / lineHeight()) : 0;
        for (int i = 0; i < source.size(); i++) {
            String value = source.get(i);
            int maxWidth = result.size() < coverRows ? 184 : 294;
            int start = fieldValue(value);
            boolean field = i > 0 && start > 0 && findingTone(value) == null
                    && measuredWidth(value.substring(0, start).stripTrailing(), SCALE) + 6 <= column;
            if (!field) {
                Tone tone = findingTone(value);
                ReadingStyle style = i == 0 ? ReadingStyle.TITLE : tone != null ? ReadingStyle.FINDING : ReadingStyle.BODY;
                for (String part : wrapped(List.of(value), style == ReadingStyle.FINDING ? Math.min(282, maxWidth - 11) : maxWidth))
                    result.add(new ReadingLine(part, style, tone == null ? Tone.MUTED : tone));
                continue;
            }
            String label = value.substring(0, start);
            int useCol = Math.min(column, Math.max(48, maxWidth - 52));
            List<String> parts = wrapped(List.of(value.substring(start)), Math.max(36, maxWidth - useCol));
            result.add(new ReadingLine(label + parts.getFirst(), ReadingStyle.FIELD, Tone.MUTED, useCol));
            for (int j = 1; j < parts.size(); j++)
                result.add(new ReadingLine(parts.get(j), ReadingStyle.FIELD_VALUE, Tone.MUTED, useCol));
        }
        return List.copyOf(result);
    }

    private List<ReadingLine> readingLines(List<String> source, boolean titleFirst) {
        List<ReadingLine> result = new ArrayList<>();
        for (int i = 0; i < source.size(); i++) {
            String value = source.get(i);
            Tone tone = findingTone(value);
            ReadingStyle style = i == 0 && titleFirst ? ReadingStyle.TITLE
                    : tone != null ? ReadingStyle.FINDING
                    : fieldValue(value) > 0 ? ReadingStyle.FIELD : ReadingStyle.BODY;
            addReadingLines(result, value, style, tone == null ? Tone.MUTED : tone);
        }
        return List.copyOf(result);
    }

    private Tone findingTone(String value) {
        Tone semantic = readingTones.get(value);
        if (semantic != null) return semantic;
        if (value.startsWith("ERROR ") || value.startsWith("Runtime error")
                || value.startsWith("Repository error:") || value.startsWith("Save failed:")
                || value.startsWith("Reload failed:") || value.startsWith(UiMessages.text("menu.mods.ui.verified_blocker") + " ")) return Tone.ERROR;
        if (value.startsWith("WARNING ") || value.startsWith("Runtime warning")
                || value.startsWith(UiMessages.text("menu.mods.ui.suspected_incompatibility") + " ")) return Tone.WARNING;
        if (value.startsWith("INFO ") || value.startsWith(UiMessages.text("menu.mods.ui.observed_overlap") + " ")) return Tone.INFO;
        return null;
    }

    private void addTonedLine(List<String> lines, String value, Tone tone) {
        lines.add(value);
        readingTones.put(normalizeText(value), tone);
    }

    private static Tone findingSeverity(ModFindingSeverity severity) {
        return switch (severity) {
            case ERROR -> Tone.ERROR;
            case WARNING -> Tone.WARNING;
            case INFO -> Tone.INFO;
        };
    }

    private void addReadingLines(List<ReadingLine> target, String value, ReadingStyle style, Tone tone) {
        // Reserve the scrollbar gutter even on pages that currently fit. Findings
        // also reserve eleven pixels for their icon; continuations keep that indent.
        List<String> lines = wrapped(List.of(value), style == ReadingStyle.FINDING ? 282 : 294);
        for (int i = 0; i < lines.size(); i++) target.add(new ReadingLine(lines.get(i),
                i > 0 && style == ReadingStyle.FINDING ? ReadingStyle.CONTINUATION : style, tone));
    }

    /** Wrap compact text to a pixel width measured by the host sink. */
    private List<String> wrapped(List<String> source, int maxWidth) {
        List<String> result = new ArrayList<>();
        for (String line : source) {
            String remaining = normalizeText(line);
            while (measuredWidth(remaining, SCALE) > maxWidth) {
                int fit = fittingPrefix(remaining, maxWidth, SCALE);
                int split = remaining.lastIndexOf(' ', fit);
                if (split <= 0) split = Math.max(fit, com.openggf.platform.text.Graphemes.next(remaining, 0));
                result.add(remaining.substring(0, split));
                remaining = remaining.substring(split).stripLeading();
            }
            result.add(remaining);
        }
        return List.copyOf(result);
    }

    public List<RowView> rows() {
        List<RowView> views = new ArrayList<>(rows.size());
        for (Row row : rows) views.add(toView(row));
        return List.copyOf(views);
    }

    public List<RowView> visibleRows() {
        int end = Math.min(rows.size(), scrollOffset + visibleRowCapacity());
        List<RowView> views = new ArrayList<>(Math.max(0, end - scrollOffset));
        for (int index = scrollOffset; index < end; index++) views.add(toView(rows.get(index)));
        return List.copyOf(views);
    }

    public List<String> detailLines() {
        readingTones.clear();
        if (rows.isEmpty()) return List.of(UiMessages.text("menu.mods.ui.no_mods_discovered"));
        Row selected = rows.get(selectedIndex);
        if (selected.invalid() != null) return invalidDetailLines(selected.invalid(),
                isBundled(selected.invalid()));
        return descriptorDetailLines(selected.descriptor());
    }

    public List<String> visibleDetailLines() {
        List<String> details = detailReadingLines().stream().map(ReadingLine::value).toList();
        int maximum = Math.max(0, details.size() - visibleDetailCapacity());
        detailScrollOffset = Math.max(0, Math.min(detailScrollOffset, maximum));
        int end = Math.min(details.size(), detailScrollOffset + visibleDetailCapacity());
        return List.copyOf(details.subList(detailScrollOffset, end));
    }

    public List<String> bannerLines() {
        return bannerLines(bannerData(bannerReports(false)));
    }

    // Map equality ignores insertion order, but the reader presents owners in publication order.
    private record BannerReports(List<Map.Entry<String, List<ModFinding>>> findings,
                                 List<ModCompatibilityDiagnostic> compatibility, String context) { }

    private record BannerData(BannerReports reports, boolean restartRequired,
                              String saveFailure, String reloadFailure) { }

    private BannerData bannerData(BannerReports reports) {
        return new BannerData(reports, editor.restartRequired(), saveFailure, reloadFailure);
    }

    private BannerReports bannerReports(boolean includeCatalogCompatibility) {
        Map<String, List<ModFinding>> findings;
        List<ModCompatibilityDiagnostic> compatibility;
        String context;
        synchronized (runtimeFindings) {
            findings = runtimeFindings.snapshot();
            compatibility = runtimeFindings.compatibilitySnapshot();
            context = runtimeFindings.compatibilityContext();
        }
        Set<String> catalogOwners = descriptorsById.keySet();
        var orphans = findings.entrySet().stream()
                .filter(entry -> !catalogOwners.contains(entry.getKey()))
                .map(entry -> Map.entry(entry.getKey(), entry.getValue())).toList();
        if (!includeCatalogCompatibility) {
            compatibility = compatibility.stream().filter(diagnostic -> diagnostic.participants().stream()
                    .anyMatch(owner -> !catalogOwners.contains(owner))).toList();
        }
        return new BannerReports(orphans, compatibility, context);
    }

    private List<String> bannerLines(BannerData data) {
        readingTones.clear();
        List<String> banners = new ArrayList<>();
        if (!editor.editable()) banners.add(UiMessages.text("menu.mods.ui.mods_are_fixed_for_this_launch"));
        for (RepositoryScanFailure failure : repositoryFailures) {
            for (ModFinding finding : failure.findings()) {
                addTonedLine(banners, UiMessages.text("menu.mods.repository_error", java.util.Map.of("error", finding.message())), Tone.ERROR);
            }
        }
        for (var entry : data.reports().findings()) {
            for (ModFinding finding : entry.getValue()) {
                addTonedLine(banners, UiMessages.text("menu.mods.runtime_finding", Map.of(
                        "severity", finding.severity().name(), "owner", entry.getKey(),
                        "code", finding.code(), "message", finding.message())), findingSeverity(finding.severity()));
            }
        }
        appendCompatibility(banners, data.reports().compatibility(), data.reports().context(), data.restartRequired());
        if (data.restartRequired()) banners.add(UiMessages.text("menu.mods.ui.changes_await_apply"));
        if (data.saveFailure() != null) addTonedLine(banners, UiMessages.text("menu.mods.save_failed",
                Map.of("error", data.saveFailure())), Tone.ERROR);
        if (data.reloadFailure() != null) addTonedLine(banners, UiMessages.text("menu.mods.reload_failed",
                Map.of("error", data.reloadFailure())), Tone.ERROR);
        return immutableSafeLines(banners);
    }

    public int selectedIndex() { return selectedIndex; }

    public int scrollOffset() { return scrollOffset; }

    public int detailScrollOffset() { return detailScrollOffset; }

    public boolean cascadeArmed() { return armedCascade != null; }

    public boolean trustArmed() { return armedTrust != null; }

    public boolean restartRequired() { return editor.restartRequired(); }

    public ModState pendingState() { return editor.pendingState(); }

    public String statusMessage() { return statusMessage; }

    public boolean consumeActivationRequested() {
        boolean requested = activationRequested;
        activationRequested = false;
        return requested;
    }

    public void activationFailed(String message) {
        reloadFailure = message;
        statusMessage = UiMessages.text("menu.mods.saved_reload_failed", java.util.Map.of("error", message));
    }

    public String patternBudgetLine() {
        return UiMessages.text("menu.mods.merge.art_slots", Map.of("used", patternWindows.totalWindows(), "total", ModPatternWindowAllocator.MAX_WINDOWS));
    }

    public boolean closeRequested() { return closeRequested; }

    public boolean consumeCloseRequested() {
        boolean requested = closeRequested;
        closeRequested = false;
        return requested;
    }

    /** Prevents the action that opened this screen from toggling its first row. */
    public void suppressInputUntilNeutral() {
        suppressInputUntilNeutral = true;
        previousInput = MenuInput.NEUTRAL;
    }

    /** Only cartridge codes the title can locate are present. No paths or ROM bytes enter the browser. */
    public void setCartridgeAvailability(Map<String, Boolean> availability) {
        cartridgeAvailability = Map.copyOf(availability);
    }

    /** The mods with a card on the title now. Details can open one. */
    public void setModCards(Set<String> ids) {
        if (shelf != null) shelf.cards(ids);
    }

    public String consumeCardRequest() {
        String id = cardRequest;
        cardRequest = null;
        return id;
    }

    public String consumeLocateRomRequest() {
        String game = locateRomRequest;
        locateRomRequest = null;
        return game;
    }

    /** The mod whose levels the player wants to play now; it is switched on and saved. */
    public String consumePlayRequest() {
        String id = playRequest;
        playRequest = null;
        return id;
    }

    /** Filters presentation only; pending state and dependency operations retain the full catalog. */
    public void setGameFilter(String gameId) {
        displayed = null;
        storedIndex = -1;
        gameFilter = gameId;
        selectedAction = 0;
        selectedIndex = 0;
        scrollOffset = 0;
        rebuildRows(null);
        actionFocus = rows.isEmpty();
    }

    /** Selects a visible catalog row without changing pending state. */
    public void select(int index) {
        if (index < 0 || index >= rows.size()) {
            throw new IllegalArgumentException("Selection outside catalog rows: " + index);
        }
        discover = null;
        storedIndex = -1;
        selectedIndex = index;
        actionFocus = false;
        detailsPage = false;
        noticesPage = null;
        orderPage = false;
        keepSelectionVisible();
        detailScrollOffset = 0;
        armedCascade = null;
        armedTrust = null;
    }

    private void toggleSelected() {
        toggleSelected(true);
    }

    private boolean levelsSelected() {
        if (rows.isEmpty() || rows.get(selectedIndex).descriptor() == null) return false;
        var manifest = rows.get(selectedIndex).descriptor().manifest();
        return manifest.campaign() != null && descriptorCounts.getOrDefault(manifest.id(), 0) == 1;
    }

    /** Switches the levels on when they are off, saves the draft, and asks the host to start them. */
    private void playSelected() {
        ModDescriptor levels = rows.get(selectedIndex).descriptor();
        String id = levels.manifest().id();
        if (Boolean.FALSE.equals(cartridgeAvailability.get(levels.manifest().baseGame()))) {
            locateRomRequest = levels.manifest().baseGame();
            return;
        }
        LinkedHashSet<String> needed = disabledDependencyClosure(id);
        if (needed.size() > (isEnabled(id) ? 0 : 1)) {
            // Other mods come along: that is the player's decision, as when switching it on.
            toggleSelected();
            return;
        }
        needed.add(id);
        String refusal = enableRefusal(needed, id);
        if (refusal != null) {
            statusMessage = UiMessages.text("menu.mods.enable_refused", Map.of("id", id, "reason", refusal));
            feedbackError = true;
            return;
        }
        if (!isEnabled(id)) editor.setEnabled(id, true);
        if (editor.dirty() && !saveDraft()) return;
        playRequest = id;
    }

    private boolean selectedEnabledCodeNeedsTrust() {
        if (rows.isEmpty()) return false;
        ModDescriptor descriptor = rows.get(selectedIndex).descriptor();
        return descriptor != null && descriptor.containsCode()
                && isEnabled(descriptor.manifest().id()) && !isTrusted(descriptor);
    }

    private void toggleSelected(boolean preferTrustRenewal) {
        if (rows.isEmpty()) return;
        Row row = rows.get(selectedIndex);
        if (row.descriptor() == null) {
            statusMessage = UiMessages.text("menu.mods.ui.invalid_jars_cannot_be_enabled");
            feedbackError = true;
            return;
        }
        String id = row.descriptor().manifest().id();
        boolean enabled = isEnabled(id);
        boolean requiresTrust = preferTrustRenewal
                && row.descriptor().containsCode() && !isTrusted(row.descriptor());
        LinkedHashSet<String> cascade = enabled && !requiresTrust
                ? enabledDependentClosure(id) : disabledDependencyClosure(id);
        cascade.add(id);
        if (!enabled || requiresTrust) {
            String refusal = enableRefusal(cascade, id);
            if (refusal != null) {
                statusMessage = UiMessages.text("menu.mods.enable_refused", java.util.Map.of("id", id, "reason", refusal));
            feedbackError = true;
                armedCascade = null;
                armedTrust = null;
                return;
            }
            if (row.descriptor().containsCode() && !isTrusted(row.descriptor())) {
                if (armedTrust != null && armedTrust.id().equals(id)
                        && armedTrust.sha256().equals(row.descriptor().sha256())
                        && armedTrust.enableIds().equals(Set.copyOf(cascade))) {
                    editor.trust(id);
                    editor.setEnabledCascade(cascade, true);
                    armedTrust = null;
                    statusMessage = cascadeStatus(id, cascade, true, true);
                    saveFailure = null;
                    rebuildRows(id);
                    return;
                } else {
                    armedCascade = null;
                    confirmChoice = 0;
                    pageOffset = 0;
                    armedTrust = new ArmedTrust(id, row.descriptor().sha256(), Set.copyOf(cascade));
                    statusMessage = UiMessages.text("menu.mods.trust_question", java.util.Map.of("mods", String.join(", ", cascade)));
                    return;
                }
            }
        }
        if (cascade.size() > 1) {
            if (armedCascade != null && armedCascade.id().equals(id)
                    && armedCascade.enable() == !enabled) {
                editor.setEnabledCascade(armedCascade.ids(), armedCascade.enable());
                statusMessage = armedCascade.enable()
                        ? cascadeStatus(id, armedCascade.ids(), true, false)
                        : cascadeStatus(id, armedCascade.ids(), false, false);
                armedCascade = null;
                armedTrust = null;
                saveFailure = null;
                rebuildRows(id);
            } else {
                confirmChoice = 0;
                pageOffset = 0;
                armedCascade = new ArmedCascade(id, Set.copyOf(cascade), !enabled);
                armedTrust = null;
                statusMessage = UiMessages.text("menu.mods.cascade_question", java.util.Map.of("enabled", enabled ? "yes" : "no", "mods", String.join(", ", cascade)));
            }
            return;
        }
        editor.setEnabled(id, !enabled);
        armedTrust = null;
        statusMessage = UiMessages.text("menu.mods.toggled", java.util.Map.of("enabled", !enabled ? "yes" : "no", "id", modName(id)));
        saveFailure = null;
        rebuildRows(id);
    }

    private String enableRefusal(Collection<String> ids, String trustPromptId) {
        Map<String, ModEligibility> pendingEligibility = new EffectiveCatalogBuilder()
                .build(catalog.scanned(), proposedEnabledState(ids, trustPromptId)).eligibility();
        for (String id : ids) {
            ModDescriptor descriptor = descriptorsById.get(id);
            if (descriptor == null) return UiMessages.text("menu.mods.missing_dependency", java.util.Map.of("id", id));
            ModFinding error = descriptor.findings().stream()
                    .filter(finding -> finding.severity() == ModFindingSeverity.ERROR)
                    .findFirst().orElse(null);
            if (error != null) return error.message();
            ModEligibility frozen = catalog.eligibility().get(id);
            if (frozen != null && frozen.status() == ModEligibility.Status.BLOCKED) {
                String fixedReason = frozen.reasons().stream()
                        .filter(reason -> !Set.of("CODE_TRUST_REQUIRED", "DEPENDENCY_BLOCKED",
                                "DEPENDENCY_DISABLED", "PATTERN_WINDOW_BUDGET_EXCEEDED",
                                "ORDERING_CYCLE").contains(reason.code()))
                        .map(ModManagerScreen::reasonText).findFirst().orElse(null);
                if (fixedReason != null) return fixedReason;
            }
            ModEligibility eligibility = pendingEligibility.get(id);
            if (eligibility != null && eligibility.status() == ModEligibility.Status.BLOCKED) {
                String blockingReason = eligibility.reasons().stream()
                        .filter(reason -> !reason.code().equals("CODE_TRUST_REQUIRED")
                                || (!id.equals(trustPromptId)
                                && !isTrusted(descriptorsById.get(id))))
                        .map(ModManagerScreen::reasonText)
                        .findFirst().orElse(null);
                if (blockingReason != null) return blockingReason;
            }
        }
        return null;
    }

    private ModState proposedEnabledState(Collection<String> ids, String trustPromptId) {
        Set<String> enabledIds = Set.copyOf(ids);
        List<ModState.Entry> entries = editor.pendingState().entries().stream()
                .map(entry -> {
                    if (!enabledIds.contains(entry.id())) return entry;
                    ModDescriptor descriptor = descriptorsById.get(entry.id());
                    boolean proposedTrust = entry.id().equals(trustPromptId)
                            && descriptor != null && descriptor.containsCode();
                    return new ModState.Entry(entry.id(), true, entry.order(),
                            proposedTrust || entry.trusted(), proposedTrust
                            ? descriptor.sha256() : entry.trustedJarSha256());
                })
                .toList();
        return new ModState(ModState.CURRENT_FORMAT_VERSION, entries);
    }

    private LinkedHashSet<String> disabledDependencyClosure(String root) {
        LinkedHashSet<String> result = new LinkedHashSet<>();
        collectDisabledDependencies(root, result, new HashSet<>());
        return result;
    }

    private void collectDisabledDependencies(String id, LinkedHashSet<String> result, Set<String> visited) {
        if (!visited.add(id)) return;
        ModDescriptor descriptor = descriptorsById.get(id);
        if (descriptor == null) return;
        for (ModDependency dependency : descriptor.manifest().dependencies()) {
            collectDisabledDependencies(dependency.id(), result, visited);
            if (!isEnabled(dependency.id())) result.add(dependency.id());
        }
    }

    private LinkedHashSet<String> enabledDependentClosure(String root) {
        LinkedHashSet<String> result = new LinkedHashSet<>();
        List<ModDescriptor> orderedDescriptors = new ArrayList<>(descriptorsInScanOrder);
        Map<String, Integer> pendingOrder = pendingOrder();
        orderedDescriptors.sort(Comparator
                .comparingInt((ModDescriptor descriptor) -> pendingOrder.getOrDefault(
                        descriptor.manifest().id(), Integer.MAX_VALUE))
                .thenComparing(descriptor -> descriptor.manifest().id()));
        boolean changed;
        do {
            changed = false;
            for (ModDescriptor descriptor : orderedDescriptors) {
                String candidate = descriptor.manifest().id();
                if (!isEnabled(candidate) || candidate.equals(root) || result.contains(candidate)) continue;
                boolean depends = descriptor.manifest().dependencies().stream()
                        .anyMatch(dependency -> dependency.id().equals(root)
                                || result.contains(dependency.id()));
                if (depends) {
                    result.add(candidate);
                    changed = true;
                }
            }
        } while (changed);
        return result;
    }

    private void cancelCascade() {
        armedCascade = null;
        statusMessage = UiMessages.text("menu.mods.ui.cascade_cancelled");
    }

    private void cancelArmedConfirmation() {
        if (armedTrust != null) {
            armedTrust = null;
            statusMessage = UiMessages.text("menu.mods.ui.trust_confirmation_cancelled");
        } else if (armedCascade != null) {
            cancelCascade();
        }
    }

    private void reorderSelected(int delta) {
        if (!editor.editable()) return;
        if (rows.isEmpty()) return;
        Row row = rows.get(selectedIndex);
        if (row.descriptor() == null) {
            statusMessage = UiMessages.text("menu.mods.ui.invalid_jars_cannot_be_reordered");
            feedbackError = true;
            return;
        }
        String id = row.descriptor().manifest().id();
        if (descriptorCounts.getOrDefault(id, 0) != 1) {
            statusMessage = UiMessages.text("menu.mods.ui.duplicate_id_jars_cannot_be_reordered");
            feedbackError = true;
            return;
        }
        List<ModState.Entry> current = editor.pendingState().entries();
        int from = indexOf(current, id);
        int target = from + delta;
        if (target < 0 || target >= current.size()) return;
        List<ModState.Entry> candidate = new ArrayList<>(current);
        ModState.Entry moved = candidate.remove(from);
        candidate.add(target, moved);
        if (!dependencyOrderValid(candidate)) {
            statusMessage = UiMessages.text("menu.mods.ui.move_refused_dependency_order_must_be_preserved");
            feedbackError = true;
            return;
        }
        editor.move(id, target);
        saveFailure = null;
        statusMessage = UiMessages.text("menu.mods.moved", java.util.Map.of("id", id));
        rebuildRows(id);
    }

    private boolean dependencyOrderValid(List<ModState.Entry> entries) {
        Map<String, Integer> positions = new HashMap<>();
        for (int index = 0; index < entries.size(); index++) positions.put(entries.get(index).id(), index);
        for (ModDescriptor descriptor : descriptorsInScanOrder) {
            if (descriptorCounts.getOrDefault(descriptor.manifest().id(), 0) != 1) continue;
            Integer dependent = positions.get(descriptor.manifest().id());
            if (dependent == null) continue;
            for (ModDependency dependency : descriptor.manifest().dependencies()) {
                Integer required = positions.get(dependency.id());
                if (required != null && required >= dependent) return false;
            }
        }
        return true;
    }

    private void moveSelection(int delta) {
        if (rows.isEmpty()) return;
        selectedIndex = Math.max(0, Math.min(rows.size() - 1, selectedIndex + delta));
        keepSelectionVisible();
        detailScrollOffset = 0;
        statusMessage = "";
    }

    private void scrollDetails(int delta) {
        int maximum = Math.max(0, detailReadingLines().size() - visibleDetailCapacity());
        int next = Math.max(0, Math.min(maximum, detailScrollOffset + delta));
        if (next == detailScrollOffset) return;
        detailScrollOffset = next;
    }

    private void handleBack() {
        if (armedTrust != null || armedCascade != null) cancelArmedConfirmation();
        else if (editor.dirty()) { discardPrompt = true; promptChoice = 0; }
        else closeRequested = true;
    }

    private void applyDraft() {
        if (saveDraft()) activationRequested = true;
    }

    private boolean saveDraft() {
        ModStateSaveResult result = editor.save();
        if (result instanceof ModStateSaveResult.Saved) {
            saveFailure = null;
            reloadFailure = null;
            statusMessage = UiMessages.text("menu.mods.ui.saved_reloading_mods");
            closeRequested = false;
            return true;
        }
        if (result instanceof ModStateSaveResult.Failed failed) {
            saveFailure = failed.message();
            feedbackError = true;
            statusMessage = UiMessages.text("menu.mods.ui.pending_changes_were_not_saved");
            closeRequested = false;
        }
        return false;
    }

    private void rebuildRows(String preserveIdentity) {
        Map<String, Integer> pendingOrder = pendingOrder();
        List<ModDescriptor> ordered = new ArrayList<>(descriptorsInScanOrder);
        ordered.sort(Comparator.comparingInt(descriptor -> pendingOrder.getOrDefault(
                descriptor.manifest().id(), Integer.MAX_VALUE)));
        List<Row> rebuilt = new ArrayList<>(ordered.size() + invalidEntries.size());
        List<Integer> bundled = new ArrayList<>();
        for (ModDescriptor descriptor : ordered) {
            if (gameFilter != null && !gameFilter.equals(descriptor.manifest().baseGame())
                    && !"any".equals(descriptor.manifest().baseGame())) continue;
            String id = descriptor.manifest().id();
            String identity = descriptorCounts.getOrDefault(id, 0) > 1
                    ? id + " (" + filename(descriptor.jarPath()) + ")" : id;
            // Keep exact manager indices even when a local mod shares a bundled mod's name.
            if (isBundled(descriptor) && !descriptor.hasErrors()) bundled.add(rebuilt.size());
            rebuilt.add(new Row(descriptor, null, identity));
        }
        for (InvalidModEntry invalid : invalidEntries) {
            if (gameFilter != null) continue;
            rebuilt.add(new Row(null, invalid, filename(invalid.jarPath())));
        }
        rows = List.copyOf(rebuilt);
        sourceChoice = -1;
        discover = null;
        bundledRows = List.copyOf(bundled);
        if (rows.isEmpty()) {
            if (shelf != null || catalogue != null) {
                for (int i = 0; i < actions().size(); i++)
                    if (actions().get(i).action() == Action.DISCOVER) selectedAction = i;
            }
            selectedIndex = 0;
            scrollOffset = 0;
            return;
        }
        if (preserveIdentity != null) {
            for (int index = 0; index < rows.size(); index++) {
                if (rows.get(index).identity().equals(preserveIdentity)) {
                    selectedIndex = index;
                    break;
                }
            }
        }
        selectedIndex = Math.min(selectedIndex, rows.size() - 1);
        keepSelectionVisible();
    }

    private Map<String, Integer> pendingOrder() {
        Map<String, Integer> pendingOrder = new HashMap<>();
        List<ModState.Entry> pendingEntries = editor.pendingState().entries();
        for (int index = 0; index < pendingEntries.size(); index++) {
            pendingOrder.put(pendingEntries.get(index).id(), index);
        }
        return pendingOrder;
    }

    private void keepSelectionVisible() {
        if (selectedIndex < scrollOffset) scrollOffset = selectedIndex;
        if (selectedIndex >= scrollOffset + visibleRowCapacity()) {
            scrollOffset = selectedIndex - visibleRowCapacity() + 1;
        }
        int maximum = Math.max(0, rows.size() - visibleRowCapacity());
        scrollOffset = Math.max(0, Math.min(scrollOffset, maximum));
    }

    private RowView toView(Row row) {
        if (row.invalid() != null) {
            return new RowView(row.identity(), row.identity(), "", false, false, false,
                    isBundled(row.invalid()) ? List.of("BUNDLED", "ERROR") : List.of("ERROR"));
        }
        ModDescriptor descriptor = row.descriptor();
        String id = descriptor.manifest().id();
        LinkedHashSet<String> badges = new LinkedHashSet<>();
        if (isBundled(descriptor)) badges.add("BUNDLED");
        ModEligibility eligibility = catalog.eligibility().get(id);
        // Waiting only for trust is not blocked, before or after the draft trusts it (the catalog's
        // eligibility is from the last scan, so a just-trusted mod still lists CODE_TRUST_REQUIRED).
        boolean trustOnly = eligibility != null && !eligibility.reasons().isEmpty()
                && eligibility.reasons().stream().allMatch(reason -> reason.code().equals("CODE_TRUST_REQUIRED"))
                && descriptor.containsCode()
                && !descriptor.hasErrors();
        if (eligibility != null && eligibility.status() == ModEligibility.Status.BLOCKED && !trustOnly)
            badges.add("BLOCKED");
        if (descriptor.containsCode() && !isTrusted(descriptor)) badges.add("TRUST REQUIRED");
        // Current JVM and native Community builds both load code mods; no capability badge applies.
        addFindingBadges(badges, descriptor.findings(), false);
        addFindingBadges(badges, runtimeFindings.findingsFor(id), true);
        for (ModCompatibilityDiagnostic diagnostic : runtimeFindings.compatibilityFor(id)) {
            badges.add(switch (diagnostic.level()) {
                case OBSERVED_OVERLAP -> "OVERLAP";
                case SUSPECTED_INCOMPATIBILITY -> "POSSIBLE CONFLICT";
                case VERIFIED_BLOCKER -> diagnostic.blocksPlayFor(id) ? "PLAY BLOCKED" : "RELATED BLOCKER";
            });
        }
        String label = descriptorCounts.getOrDefault(id, 0) > 1
                ? descriptor.displayName() + " (" + filename(descriptor.jarPath()) + ")"
                : descriptor.displayName();
        return new RowView(row.identity(), label, "[" + gameLabel(descriptor.manifest()) + "] ",
                isEnabled(id), true, false,
                List.copyOf(badges));
    }

    private static String gameLabel(ModManifest manifest) {
        if (manifest.type() == com.openggf.mods.ModType.STANDALONE) return UiMessages.text("menu.mods.ui.standalone");
        return "any".equals(manifest.baseGame())
                ? StockGameCatalog.stockCodes().stream().map(ModManagerScreen::gameBadge)
                        .collect(java.util.stream.Collectors.joining("/"))
                : gameBadge(manifest.baseGame());
    }

    private static String gameBadge(String game) {
        return game.equals("scd") ? "CD" : game.toUpperCase(java.util.Locale.ROOT);
    }

    private static void addFindingBadges(Set<String> badges, List<ModFinding> findings, boolean runtime) {
        boolean error = findings.stream().anyMatch(f -> f.severity() == ModFindingSeverity.ERROR);
        boolean warning = findings.stream().anyMatch(f -> f.severity() == ModFindingSeverity.WARNING);
        if (error) badges.add(runtime ? "RUNTIME ERROR" : "ERROR");
        if (warning) badges.add(runtime ? "RUNTIME WARN" : "WARN");
    }

    /**
     * A cascade result in words: the chosen mod by name, then the others it switched with by name
     * when they fit the status line ("Switched on: Night music, Shared art library"), otherwise
     * their count ("+ 3 it needs"). The draft banner above already says Apply saves it.
     */
    private String cascadeStatus(String id, Collection<String> cascade, boolean enable, boolean trusted) {
        List<String> others = cascade.stream().filter(other -> !other.equals(id)).map(this::modName).toList();
        String chosen = UiMessages.text(trusted ? "menu.mods.merge.trusted_single"
                : enable ? "menu.mods.merge.enabled_single" : "menu.mods.merge.disabled_single", Map.of("mod", modName(id)));
        if (others.isEmpty()) return chosen;
        String names = modName(id) + ", " + String.join(", ", others);
        String named = UiMessages.text(trusted ? "menu.mods.merge.trusted_named"
                : enable ? "menu.mods.merge.enabled_named" : "menu.mods.merge.disabled_named", Map.of("mods", names));
        if (MenuChrome.compactWidth(named) <= STATUS_WIDTH) return named;
        return UiMessages.text(trusted ? "menu.mods.merge.trusted_count"
                : enable ? "menu.mods.merge.enabled_count" : "menu.mods.merge.disabled_count", Map.of("mod", modName(id), "count", others.size()));
    }

    /** The status line's room on the 320-wide page (ModManagerScreenHost fits it to W - x - 20). */
    private static final int STATUS_WIDTH = 320 - 9 - 20;

    private String modName(String id) {
        ModDescriptor descriptor = descriptorsById.get(id);
        return descriptor == null ? id : descriptor.displayName();
    }

    private List<String> descriptorDetailLines(ModDescriptor descriptor) {
        List<String> lines = new ArrayList<>();
        var manifest = descriptor.manifest();
        boolean hasCover = localCovers.coverFor(descriptor) != null;
        lines.add(descriptor.displayName());
        if (hasCover) {
            lines.add(UiMessages.text("menu.mods.authors", Map.of("authors", String.join(", ", manifest.authors()))));
            lines.add(UiMessages.text("menu.mods.description", Map.of("description", descriptor.displayDescription())));
        }
        lines.add(UiMessages.text("menu.mods.merge.version", Map.of("version", String.valueOf(manifest.version()))));
        lines.add(UiMessages.text("menu.mods.jar", Map.of("file", filename(descriptor.jarPath()))));
        if (isBundled(descriptor)) {
            lines.add(UiMessages.text("menu.mods.ui.bundled_caps"));
        }
        lines.add(UiMessages.text("menu.mods.merge.id", Map.of("id", manifest.id())));
        lines.add(UiMessages.text("menu.mods.merge.applies_to", Map.of("game", gameLabel(manifest))));
        int requestedWindows = manifest.patternWindows().orElse(1);
        String allocation = patternWindows.assignment(manifest.id())
                .map(value -> UiMessages.text("menu.mods.merge.allocated_at", Map.of("start", Integer.toHexString(value.base()), "end", Integer.toHexString(value.endExclusive()))))
                // The effective catalog assigns windows only to mods it loaded.
                .orElse(UiMessages.text("menu.mods.merge.none_assigned_until_it_loads"));
        lines.add(UiMessages.text("menu.mods.pattern_windows", Map.of("count",requestedWindows,"allocation",allocation)));
        if (!hasCover) {
            lines.add(UiMessages.text("menu.mods.authors", Map.of("authors",String.join(", ",manifest.authors()))));
            lines.add(UiMessages.text("menu.mods.description", Map.of("description",descriptor.displayDescription())));
        }
        if (manifest.dependencies().isEmpty()) {
            lines.add(UiMessages.text("menu.mods.ui.dependencies_none"));
        } else {
            for (ModDependency dependency : manifest.dependencies()) {
                lines.add(UiMessages.text("menu.mods.dependency", java.util.Map.of("id", dependency.id(), "version", dependency.versionRange().toString())));
            }
        }
        ModEligibility eligibility = catalog.eligibility().get(manifest.id());
        if (eligibility != null) {
            for (ModEligibility.Reason reason : eligibility.reasons()) {
                // The reason's message already names the problem; its code stays in the catalog and logs.
                boolean trustedDraft = reason.code().equals("CODE_TRUST_REQUIRED") && isTrusted(descriptor);
                lines.add(UiMessages.text("menu.mods.merge.status", Map.of("status", trustedDraft
                        ? isEnabled(manifest.id()) ? UiMessages.text("menu.mods.merge.trusted_and_on_in_this_draft_choose_apply_to_save")
                                : UiMessages.text("menu.mods.merge.trusted_in_this_draft_switch_it_on_to_use_it")
                        : reasonText(reason))));
            }
        }
        appendFindings(lines, descriptor.findings());
        appendFindings(lines, runtimeFindings.findingsFor(manifest.id()));
        appendCompatibility(lines, runtimeFindings.compatibilityFor(manifest.id()));
        return immutableSafeLines(lines);
    }

    /** The everyday reasons in the player's language; the rarer ones are for mod authors and keep their diagnostic. */
    private static String reasonText(ModEligibility.Reason reason) {
        if (reason.code().equals("DISABLED")) return UiMessages.text("menu.mods.reason.off");
        if (reason.code().equals("CODE_TRUST_REQUIRED")) return UiMessages.text("menu.mods.reason.needs_trust",
                Map.of("action", UiMessages.text("menu.mods.merge.trust_and_enable")));
        if (reason.relatedModIds().isEmpty()) return reason.message();
        Map<String, Object> needed = Map.of("id", reason.relatedModIds().getFirst());
        return switch (reason.code()) {
            case "DEPENDENCY_MISSING" -> UiMessages.text("menu.mods.reason.dependency_missing", needed);
            case "DEPENDENCY_DISABLED" -> UiMessages.text("menu.mods.reason.dependency_off", needed);
            case "DEPENDENCY_BLOCKED" -> UiMessages.text("menu.mods.reason.dependency_blocked", needed);
            default -> reason.message();
        };
    }

    private List<String> invalidDetailLines(InvalidModEntry invalid, boolean bundled) {
        List<String> lines = new ArrayList<>();
        lines.add(UiMessages.text("menu.mods.invalid_jar", java.util.Map.of("file", filename(invalid.jarPath()))));
        if (bundled) {
            lines.add(UiMessages.text("menu.mods.ui.bundled_with_openggf_but_not_loaded_reinstall_openggf_to_repair_it"));
        }
        appendFindings(lines, invalid.findings());
        return immutableSafeLines(lines);
    }

    private void appendFindings(List<String> lines, List<ModFinding> findings) {
        for (ModFinding finding : findings) {
            addTonedLine(lines, finding.severity() + " " + finding.code() + ": " + finding.message(), findingSeverity(finding.severity()));
        }
    }

    private void appendCompatibility(List<String> lines, List<ModCompatibilityDiagnostic> diagnostics) {
        if (!diagnostics.isEmpty()) {
            appendCompatibility(lines, diagnostics, runtimeFindings.compatibilityContext(), editor.restartRequired());
        }
    }

    private void appendCompatibility(List<String> lines, List<ModCompatibilityDiagnostic> diagnostics,
                                     String context, boolean restartRequired) {
        if (diagnostics.isEmpty()) return;
        for (ModCompatibilityDiagnostic diagnostic : new LinkedHashSet<>(diagnostics)) {
            String level = switch (diagnostic.level()) {
                case OBSERVED_OVERLAP -> UiMessages.text("menu.mods.ui.observed_overlap");
                case SUSPECTED_INCOMPATIBILITY -> UiMessages.text("menu.mods.ui.suspected_incompatibility");
                case VERIFIED_BLOCKER -> UiMessages.text("menu.mods.ui.verified_blocker");
            };
            addTonedLine(lines, level + " " + diagnostic.code() + ": " + diagnostic.summary(), switch (diagnostic.level()) {
                case OBSERVED_OVERLAP -> Tone.INFO;
                case SUSPECTED_INCOMPATIBILITY -> Tone.WARNING;
                case VERIFIED_BLOCKER -> Tone.ERROR;
            });
            lines.add(UiMessages.text("menu.mods.target", java.util.Map.of("target", diagnostic.target().toString())));
            lines.add(UiMessages.text("menu.mods.participants", java.util.Map.of("participants", String.join(", ", diagnostic.participants()))));
            if (diagnostic.blocksPlay()) {
                lines.add(UiMessages.text("menu.mods.content_owners", java.util.Map.of("owners", String.join(", ", diagnostic.blockedOwners()))));
            }
            for (String evidence : diagnostic.evidence()) lines.add(UiMessages.text("menu.mods.evidence", java.util.Map.of("evidence", evidence)));
        }
        lines.add(context.isBlank() ? UiMessages.text("menu.mods.ui.active_mod_configuration") : UiMessages.text("menu.mods.active_configuration", java.util.Map.of("context", context)));
        if (restartRequired) {
            lines.add(UiMessages.text("menu.mods.ui.compatibility_evidence_covers_active_mods_pending_changes_await_apply"));
        }
    }

    private boolean isBundled(ModCatalogEntry entry) {
        return bundledEntries.contains(entry);
    }

    private boolean isEnabled(String id) {
        return editor.pendingState().entries().stream()
                .anyMatch(entry -> entry.id().equals(id) && entry.enabled());
    }

    private boolean isTrusted(ModDescriptor descriptor) {
        return editor.pendingState().entries().stream()
                .filter(entry -> entry.id().equals(descriptor.manifest().id()))
                .findFirst().map(entry -> entry.trustsSha256(descriptor.sha256())).orElse(false);
    }

    private static int indexOf(List<ModState.Entry> entries, String id) {
        for (int index = 0; index < entries.size(); index++) {
            if (entries.get(index).id().equals(id)) return index;
        }
        throw new IllegalStateException("Scanned mod missing from normalized pending state: " + id);
    }

    /** Labels and places of one row of buttons, shared by drawing and the mouse. */
    private record ButtonRow(String[] labels, int[] x, int[] width) { }

    private List<ActionButton> actions() {
        boolean hasDiscover = shelf != null || catalogue != null || !bundledRows.isEmpty();
        if (!editor.editable()) return hasDiscover ? FIXED_WITH_DISCOVER : FIXED;
        if (levelsSelected()) return hasDiscover ? LEVELS_WITH_DISCOVER : LEVELS;
        return hasDiscover ? EDITABLE_WITH_DISCOVER : EDITABLE;
    }

    private ButtonRow actionButtons() {
        List<ActionButton> actions = actions();
        return buttonRow(actions.stream().mapToInt(ActionButton::x).toArray(),
                actions.stream().mapToInt(ActionButton::width).toArray(), 8, 312,
                actions.stream().map(button -> button.action().label()).toArray(String[]::new));
    }

    /** Same three choices, order and default as Settings and Game Setup. */
    private ButtonRow promptButtons() {
        return buttonRow(PROMPT_X, PROMPT_W, 24, 296, UiMessages.text("menu.mods.ui.save"),
                UiMessages.text("menu.mods.ui.discard"), UiMessages.text("menu.mods.ui.keep_editing"));
    }

    private ButtonRow confirmButtons() {
        return buttonRow(CONFIRM_X, CONFIRM_W, 8, 312, armedTrust != null ? UiMessages.text("menu.mods.merge.trust_and_enable")
                : UiMessages.text("menu.mods.merge.confirm_changes"), UiMessages.text("menu.mods.merge.cancel_button"));
    }

    /**
     * The row's usual places while every label fits its button. A longer translation shares out the
     * room from {@code left} to {@code right} by what the labels need; only a row whose labels
     * cannot all fit takes room from the widest, whose button then shows its label in parts.
     */
    private ButtonRow buttonRow(int[] x, int[] width, int left, int right, String... labels) {
        int[] need = new int[labels.length];
        boolean fits = true;
        int spare = right - left;
        for (int i = 0; i < labels.length; i++) {
            need[i] = measuredWidth(normalizeText(labels[i]), SCALE) + BUTTON_PADDING;
            fits &= need[i] <= width[i];
            spare -= need[i];
        }
        if (fits) return new ButtonRow(labels, x, width);
        int gap = Math.clamp(spare / (labels.length - 1), 3, x[1] - x[0] - width[0]);
        spare -= gap * (labels.length - 1);
        for (; spare < 0; spare++) {
            int widest = 0;
            for (int i = 1; i < need.length; i++) if (need[i] > need[widest]) widest = i;
            need[widest]--;
        }
        int[] places = new int[labels.length];
        for (int i = 0, at = left; i < labels.length; i++) {
            // An even share of what is left over, with the odd pixels going to the first buttons.
            need[i] += spare / labels.length + (i < spare % labels.length ? 1 : 0);
            places[i] = at;
            at += need[i] + gap;
        }
        return new ButtonRow(labels, places, need);
    }

    /** Room a button keeps beside its label, as {@code MenuChrome.button} does. */
    private static final int BUTTON_PADDING = 8;

    private void button(int x, int y, int width, int height, String label, boolean selected, boolean primary) {
        float scale = SCALE;
        String value = normalizeText(label);
        List<String> pages = new ArrayList<>();
        while (!value.isEmpty()) {
            int end = fittingPrefix(value, Math.max(1, width - BUTTON_PADDING), scale);
            if (end == 0) end = com.openggf.platform.text.Graphemes.next(value, 0);
            pages.add(value.substring(0, end));
            value = value.substring(end);
        }
        text.button(x, y, width, height, pages.isEmpty() ? "" : pages.get(Math.floorMod(ticks / 90, pages.size())), selected, primary);
    }

    private void drawPrimary(String text, int x, int y, float r, float g, float b) {
        this.text.draw(fit(normalizeText(text), 320 - x - 6, 1), x, y, 1, r, g, b, 1);
    }

    /** Keyboard-only hosts have no drawing sink; retain the plain sink's cell metrics. */
    private int measuredWidth(String value, float scale) {
        return text == null ? value.length() * (scale < 1 ? 6 : 9) : text.width(value, scale);
    }

    /** Longest code-point prefix whose sink-measured width fits, possibly empty. */
    private int fittingPrefix(String value, int maxWidth, float scale) {
        int end = 0;
        while (end < value.length()) {
            int next = com.openggf.platform.text.Graphemes.next(value, end);
            if (measuredWidth(value.substring(0, next), scale) > maxWidth) break;
            end = next;
        }
        return end;
    }

    /** Clip text to a pixel width with a trailing ellipsis, measured by the host sink. */
    private String fit(String value, int maxWidth, float scale) {
        if (measuredWidth(value, scale) <= maxWidth) return value;
        int room = maxWidth - measuredWidth("...", scale);
        if (room < 0) return "";
        return value.substring(0, fittingPrefix(value, room, scale)) + "...";
    }

    private void draw(String text, int x, int y, float r, float g, float b) {
        this.text.draw(safeText(text), x, y, SCALE, r, g, b, 1f);
    }

    private static List<String> immutableSafeLines(List<String> lines) {
        return lines.stream().map(ModManagerScreen::normalizeText).toList();
    }

    private static String safeText(String text) {
        String normalized = normalizeText(text);
        return MenuChrome.fitCompact(normalized, 302);
    }

    private static String primaryHint(String text) {
        String normalized = normalizeText(text);
        return MenuChrome.fitLabel(normalized, 302);
    }

    private static String normalizeText(String text) {
        return Objects.requireNonNull(text, "text").replaceAll("\\s+", " ").trim();
    }

    private static String filename(Path path) {
        Path filename = path.getFileName();
        return filename == null ? path.toString() : filename.toString();
    }

    public record RowView(String identity, String label, String gameLabel, boolean enabled, boolean valid,
                          boolean notLoaded, List<String> badges) {
        public RowView {
            badges = List.copyOf(badges);
        }
    }

    private record Row(ModDescriptor descriptor, InvalidModEntry invalid, String identity) { }

    private record ArmedCascade(String id, Set<String> ids, boolean enable) { }

    private record ArmedTrust(String id, String sha256, Set<String> enableIds) { }

    static boolean over(int px, int py, int x, int y, int width, int height) {
        return px >= x && py >= y && px < x + width && py < y + height;
    }

    private static boolean isMenuNeutral(MenuInput input) {
        return !input.menuUp() && !input.menuDown() && !input.menuLeft() && !input.menuRight()
                && !input.menuAccept() && !input.menuBack() && !input.menuDetails() && !input.startHeld() && !input.escape();
    }

    /** Semantic tone for tags and icons; hosts choose the palette. */
    /** {@code FIELD_VALUE} continues a wrapped field value in its value column. */
    public enum ReadingStyle { TITLE, SECTION, FIELD, BODY, FINDING, CONTINUATION, FIELD_VALUE }

    public enum Tone { INFO, GOOD, WARNING, ERROR, MUTED }

    /** One control hint: a key name and what it does here. */
    public record Hint(String key, String label) { }

    /** Key names for direction pairs; hosts draw them as arrow caps. */
    public static final String KEYS_UP_DOWN = "\u2191\u2193";
    public static final String KEYS_LEFT_RIGHT = "\u2190\u2192";

    public interface TextSink {
        void begin();
        void draw(String text, int x, int y, float scale, float r, float g, float b, float a);
        void end();
        /** Width of one line of text at {@code scale}; plain sinks use fixed 6- and 9-pixel cells. */
        default int width(String text, float scale) { return text.length() * (scale < 1 ? 6 : 9); }
        /** Change this revision if the sink's widths change independently of HostTextContext. */
        default long widthRevision() { return 0; }
        default void page(String title, String subtitle) {
            draw(title, 9, 7, 1, 1, 1, 1, 1);
            draw(safeText(subtitle), 9, 34, SCALE, .7f, .8f, .95f, 1);
        }
        default void panel(int x, int y, int width, int height) { }
        default void icon(MenuChrome.Icon icon, int x, int y, int scale, Tone tone) { }
        default void focus(int x, int y, int width, int height) { }
        /** Host-independent ten-pixel primary text cell, centered inside a row. */
        default int primaryTextY(int rowTop, int rowHeight) { return rowTop + (rowHeight - 10) / 2; }
        default void footer(String first, String second, int ticks) { footer(first, second); }
        default void footer(String first, String second) {
            draw(primaryHint(first), 9, 200, 1, .5f, .9f, 1, 1);
            draw(primaryHint(second), 9, 212, 1, .8f, .86f, 1, 1);
        }
        /** Key-cap footer; plain sinks print the hints as one line. */
        default void footer(List<Hint> hints, boolean controller, int ticks) { footer(hints, controller); }
        default void footer(List<Hint> hints, boolean controller) {
            int x = 9;
            for (Hint hint : hints) {
                String text = hint.key() + " " + hint.label();
                draw(text, x, 210, SCALE, .8f, .86f, 1, 1);
                x += width(text, SCALE) + 12;
            }
        }
        /** A 15x7 on/off switch; plain sinks print its state. */
        default void toggle(int x, int y, boolean on, boolean enabled) {
            draw(on ? "ON" : "OFF", x, y - 1, SCALE, 1, 1, 1, 1);
        }
        /** A game badge for {@code gameId} (empty for every game); returns its width. */
        default int gameBadge(int x, int y, String gameId) {
            String text = gameId.isEmpty() ? "ALL" : gameId.toUpperCase(java.util.Locale.ROOT);
            draw(text, x + 3, y + 1, SCALE, 1, 1, 1, 1);
            return width(text, SCALE) + 6;
        }
        default int gameBadge(int x, int y, String gameId, int minWidth) {
            return Math.max(minWidth, gameBadge(x, y, gameId));
        }
        /** A status tag; returns its width. */
        default int tag(int x, int y, String text, Tone tone) {
            draw(text, x + 3, y + 1, SCALE, 1, 1, 1, 1);
            return tagWidth(text);
        }
        default int tagWidth(String text) { return width(text, SCALE) + 6; }
        /** Small status line with a leading icon for its tone. */
        default void status(String text, int x, int y, Tone tone) {
            draw(safeText(text), x + 11, y, SCALE, 1, .75f, .3f, 1);
        }
        /** A framed button with a centred label. */
        default void button(int x, int y, int width, int height, String label, boolean focused, boolean primary) {
            panel(x, y, width, height);
            if (focused) focus(x, y, width, height);
            draw(label, x + Math.max(4, (width - width(label, SCALE)) / 2), y + (height - 8) / 2 + 1, SCALE, 1, 1, 1, 1);
        }
        /** Icon-led warning; plain sinks retain the complete lead text. */
        default void lead(String value, int x, int y, boolean lock, Tone tone) {
            draw(value, x + 11, y, SCALE, 1, .72f, .25f, 1);
        }
        /**
         * A field whose value starts {@code column} pixels after {@code x}; {@code value} keeps its
         * "Label: " prefix, so a plain sink prints the complete line.
         */
        default void readingField(String value, int x, int y, int column, Tone tone) {
            readingLine(value, x, y, ReadingStyle.FIELD, tone);
        }
        /** A wrapped reading line. Styling never removes its text in a plain sink. */
        default void readingLine(String value, int x, int y, ReadingStyle style, Tone tone) {
            int indent = style == ReadingStyle.FINDING || style == ReadingStyle.CONTINUATION ? 11 : 0;
            draw(value, x + indent, y, SCALE, .91f, .93f, 1, 1);
        }
        /** A slim scrollbar; plain sinks draw nothing. */
        default void scrollbar(int x, int top, int height, int first, int visible, int total) { }
    }

    public interface MenuInput {
        MenuInput NEUTRAL = new MenuInput() { };

        default boolean menuUp() { return false; }
        default boolean menuDown() { return false; }
        default boolean menuLeft() { return false; }
        default boolean menuRight() { return false; }
        default boolean menuDetails() { return false; }
        default String detailsLabel() { return "F1"; }
        default boolean menuAccept() { return false; }
        default boolean menuBack() { return false; }
        default boolean startHeld() { return false; }
        default boolean escape() { return false; }
        default String confirmLabel() { return "Enter"; }
        default String backLabel() { return "Esc"; }
        default String directionLabel() { return "Arrows"; }
        default String horizontalKey() { return controller() ? directionLabel() : KEYS_LEFT_RIGHT; }
        default String verticalKey() { return controller() ? directionLabel() : KEYS_UP_DOWN; }
        default boolean touch() { return false; }
        default int horizontalSwipe() { return 0; }
        /** True when the latest menu input came from a controller. */
        default boolean controller() { return false; }
        /** Pointer in the 320x224 page; negative without a mouse. */
        default int pointerX() { return -1; }
        default int pointerY() { return -1; }
        default boolean pointerMoved() { return false; }
        /** Left and right button presses of this frame only. */
        default boolean pointerClick() { return false; }
        default boolean pointerBack() { return false; }
        /** Wheel notches this frame, positive away from the user. */
        default int wheel() { return 0; }
    }

    private void normalizeDependencyOrder() {
        if (!editor.editable()) return;
        List<ModState.Entry> current = editor.pendingState().entries();
        List<String> currentIds = current.stream().map(ModState.Entry::id).toList();
        Map<String, Integer> originalIndex = new HashMap<>();
        Map<String, Integer> indegree = new HashMap<>();
        Map<String, List<String>> dependents = new HashMap<>();
        for (int index = 0; index < currentIds.size(); index++) {
            originalIndex.put(currentIds.get(index), index);
            indegree.put(currentIds.get(index), 0);
        }
        for (String id : currentIds) {
            ModDescriptor descriptor = descriptorCounts.getOrDefault(id, 0) == 1
                    ? descriptorsById.get(id) : null;
            if (descriptor == null) continue;
            for (ModDependency dependency : descriptor.manifest().dependencies()) {
                if (!originalIndex.containsKey(dependency.id())) continue;
                indegree.put(id, indegree.get(id) + 1);
                dependents.computeIfAbsent(dependency.id(), ignored -> new ArrayList<>()).add(id);
            }
        }
        PriorityQueue<Integer> ready = new PriorityQueue<>();
        for (String id : currentIds) if (indegree.get(id) == 0) ready.add(originalIndex.get(id));
        List<String> ordered = new ArrayList<>(currentIds.size());
        Set<String> emitted = new HashSet<>();
        while (!ready.isEmpty()) {
            String id = currentIds.get(ready.remove());
            if (!emitted.add(id)) continue;
            ordered.add(id);
            for (String dependent : dependents.getOrDefault(id, List.of())) {
                int remaining = indegree.merge(dependent, -1, Integer::sum);
                if (remaining == 0) ready.add(originalIndex.get(dependent));
            }
        }
        for (String id : currentIds) if (emitted.add(id)) ordered.add(id); // blocked cycles stay stable
        editor.applyDependencyOrder(ordered, descriptorsById.keySet());
    }
}
