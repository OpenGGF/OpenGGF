package com.openggf.mods.ui;

import com.openggf.mods.catalogue.ModCatalogue.Screenshot;
import com.openggf.mods.marketplace.ModShelf;
import com.openggf.platform.EngineThreads;
import com.openggf.platform.image.PixelImage;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;

/** At most one outstanding read per page, even when selection changes rapidly. */
final class ShelfCover implements AutoCloseable {
    private ModShelf.Transfer transfer;
    private FutureTask<PixelImage> pending;
    private Screenshot requested;
    private PixelImage picture;

    PixelImage read(ModShelf store, Screenshot next, boolean cached) {
        if (next == null) { resetCover(); return null; }
        if (!next.equals(requested)) resetCover();
        // A cancelled read can still be unwinding. Never start a second one while it runs.
        if (pending != null) {
            if (!pending.isDone()) return null;
            try {
                if (next.equals(requested)) picture = pending.get();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } catch (ExecutionException unavailable) {
                // The icon remains until the player moves off this item and returns.
            }
            pending = null;
            transfer = null;
        }
        if (!next.equals(requested)) {
            requested = next;
            var request = new ModShelf.Transfer();
            transfer = request;
            pending = new FutureTask<>(() -> cached ? store.cachedCover(next, request) : store.screenshot(next, request));
            EngineThreads.start("discover-cover", pending);
        }
        return picture;
    }

    @Override public void close() { resetCover(); }

    private void resetCover() {
        if (transfer != null) transfer.cancel();
        transfer = null;
        requested = null;
        picture = null;
    }

}
