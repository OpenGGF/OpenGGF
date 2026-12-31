package com.openggf.mods.ui;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import com.openggf.platform.EngineThreads;
import com.openggf.mods.ModManifest;
import com.openggf.game.preview.TitlePreviewProvider.Image;
import com.openggf.graphics.PixelFont;
import com.openggf.mods.marketplace.ModShelf;
import com.openggf.mods.ui.ModManagerScreen.MenuInput;
import com.openggf.platform.PickedModPackage;
import com.openggf.platform.image.PixelImage;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Function;
import java.util.function.Supplier;

/** Optional title host for Discover. A visit never performs a blocking marketplace or picker call on the UI thread. */
final class ModShelfSession implements AutoCloseable {
    private final ModShelf market;
    private final PixelFont font;
    private final Supplier<CompletableFuture<PickedModPackage>> choose;
    private final Function<String, CompletableFuture<String>> search;
    private ModShelf.Snapshot snapshot;
    private ModShelfBrowser page;
    private final ShelfCover installedCover = new ShelfCover();
    private ModShelf.Snapshot local;
    private FutureTask<ModShelf.Snapshot> reading;
    private Map<String, ModManifest> manifests = Map.of();

    private CompletableFuture<PickedModPackage> selection;
    private CompletableFuture<String> searchInput;
    private PixelImage pixels;
    private Image texture;
    private boolean cover;

    private Set<String> cards = Set.of();

    void manifests(Map<String, ModManifest> values) { manifests = Map.copyOf(values); }
    void cards(Set<String> ids) { cards = Set.copyOf(ids); }
    PixelFont font() { return font; }

    ModShelf.Snapshot local() {
        if (reading != null && reading.isDone()) {
            try {
                local = reading.get();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } catch (ExecutionException unavailable) {
                // Manual mods remain usable. Discover can retry the read.
            }
            reading = null;
        }
        return local;
    }

    void details(ModShelfScreen.Item item, Set<String> enabled, int count) {
        var builtIns = item.local() == null ? List.<ModDiscoverScreen.Listing>of() : List.of(item.local());
        page = new ModShelfBrowser(market, local(), builtIns, enabled, count, item.id());
        page.manifests(manifests);
        page.cards(cards);
        page.installedDetails();
    }

    boolean installedPicture(ModShelfScreen.Item item) {
        cover = true;
        texture(installedCover.read(market, item == null ? null : item.cover(), true));
        return texture != null;
    }

    ModShelfSession(ModShelf market, ModShelf.Snapshot snapshot, PixelFont font, Supplier<CompletableFuture<PickedModPackage>> choose) {
        this(market, snapshot, font, choose, null);
    }

    ModShelfSession(ModShelf market, ModShelf.Snapshot snapshot, PixelFont font,
                    Supplier<CompletableFuture<PickedModPackage>> choose,
                    Function<String, CompletableFuture<String>> search) {
        this.market = Objects.requireNonNull(market);
        this.snapshot = snapshot;
        local = snapshot == null ? new ModShelf.Snapshot(List.of(), false, false) : snapshot;
        if (snapshot == null) {
            reading = new FutureTask<>(market::current);
            EngineThreads.start("installed-mods", reading);
        }
        this.font = Objects.requireNonNull(font);
        this.choose = Objects.requireNonNull(choose);
        this.search = search;
    }

    void open(List<ModDiscoverScreen.Listing> builtIns, Set<String> enabled, int installed, String lastId) {
        page = new ModShelfBrowser(market, snapshot, builtIns, enabled, installed, lastId);
        page.manifests(manifests);
        page.cards(cards);
    }

    boolean open() { return page != null; }
    ModShelfScreen.Item selected() { return page.selected(); }
    Object feedbackState() { return page.feedbackState(); }
    Image image() { return texture; }
    boolean cover() { return cover; }

    boolean pollSearch() {
        if (searchInput == null || !searchInput.isDone()) return false;
        try {
            String value = searchInput.join();
            if (value != null && page != null) page.applySearch(value);
        } catch (CancellationException | CompletionException ignored) {
            // Cancelled or failed search keeps the previous filter.
        } finally {
            searchInput = null;
        }
        return true;
    }

    ModShelfBrowser.Result update(MenuInput input, int dx, int dy, boolean accept, boolean options, boolean back) {
        if (searchInput != null) {
            pollSearch();
            return ModShelfBrowser.Result.NONE;
        }
        if (selection != null) {
            if (selection.isDone()) {
                try {
                    page.importFile(selection.join());
                } catch (CancellationException cancelled) {
                    // Leaving the picker keeps the same selection.
                } catch (CompletionException failed) {
                    page.importFailed();
                } finally {
                    selection = null;
                }
            }
            return ModShelfBrowser.Result.NONE;
        }
        var result = page.update(input, input.touch(), dx, dy, accept, options, back);
        if (result == ModShelfBrowser.Result.CACHED) {
            page.checkOnOpen();
            return ModShelfBrowser.Result.NONE;
        }
        if (snapshot != null) snapshot = page.snapshot(); // Live hosts read current storage on each visit.
        if (result == ModShelfBrowser.Result.IMPORT) {
            selection = Objects.requireNonNull(choose.get());
        } else if (result == ModShelfBrowser.Result.SEARCH && search != null) {
            searchInput = Objects.requireNonNull(search.apply(page.query()));
            return ModShelfBrowser.Result.NONE;
        }
        return result;
    }

    void render(MenuInput input, Map<String, Boolean> games, int ticks) {
        PixelImage next = page.screenshot();
        cover = next == null;
        if (cover) next = page.cover();
        texture(next);
        page.render(font, input.touch(), input, games, ticks);
    }

    private void texture(PixelImage next) {
        if (pixels != next) {
            pixels = next;
            texture = next == null ? null : ModCatalogueScreen.image(next);
        }
    }

    @Override public void close() {
        installedCover.close();
        if (page != null) {
            if (!page.busy()) {
                local = page.snapshot();
                reading = null;
            }
            page.close();
        }
        page = null;
        if (selection != null) {
            selection.thenAccept(file -> {
                if (file != null) file.close();
            });
            selection.cancel(false);
            selection = null;
        }
        if (searchInput != null) {
            searchInput.cancel(false);
            searchInput = null;
        }
        pixels = null;
        texture = null;
        cover = false;
    }
}
