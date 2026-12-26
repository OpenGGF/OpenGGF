package com.openggf.mods.ui;

import com.openggf.game.preview.TitlePreviewProvider.Image;
import com.openggf.graphics.PixelFont;
import com.openggf.mods.marketplace.ModShelf;
import com.openggf.mods.ui.ModManagerScreen.MenuInput;
import com.openggf.platform.image.PixelImage;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Supplier;

/** Optional title host for Discover. A visit never performs a blocking store or picker call on the UI thread. */
final class ModShelfSession implements AutoCloseable {
    private final ModShelf store;
    private final PixelFont font;
    private final Supplier<CompletableFuture<Path>> choose;
    private ModShelf.Snapshot snapshot;
    private ModShelfBrowser page;
    private CompletableFuture<Path> selection;
    private PixelImage pixels;
    private Image texture;
    private boolean cover;

    ModShelfSession(ModShelf store, ModShelf.Snapshot snapshot, PixelFont font, Supplier<CompletableFuture<Path>> choose) {
        this.store = Objects.requireNonNull(store);
        this.snapshot = Objects.requireNonNull(snapshot);
        this.font = Objects.requireNonNull(font);
        this.choose = Objects.requireNonNull(choose);
    }

    void open(List<ModDiscoverScreen.Listing> builtIns, Set<String> enabled, int installed, String lastId) {
        page = new ModShelfBrowser(store, snapshot, builtIns, enabled, installed, lastId);
    }

    boolean open() { return page != null; }
    ModShelfScreen.Item selected() { return page.selected(); }
    Object feedbackState() { return page.feedbackState(); }
    Image image() { return texture; }
    boolean cover() { return cover; }

    ModShelfBrowser.Result update(MenuInput input, int dx, int dy, boolean accept, boolean options, boolean back) {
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
        snapshot = page.snapshot();
        if (result == ModShelfBrowser.Result.IMPORT) {
            try {
                selection = Objects.requireNonNull(choose.get());
            } catch (RuntimeException unavailable) {
                page.importFailed();
            }
        }
        return result;
    }

    void render(MenuInput input, Map<String, Boolean> games, int ticks) {
        PixelImage next = page.screenshot();
        cover = next == null;
        if (cover) next = page.cover();
        if (pixels != next) {
            pixels = next;
            texture = next == null ? null : ModCatalogueScreen.image(next);
        }
        page.render(font, input.touch(), input, games, ticks);
    }

    @Override public void close() {
        if (page != null) page.close();
        page = null;
        selection = null;
        pixels = null;
        texture = null;
        cover = false;
    }
}
