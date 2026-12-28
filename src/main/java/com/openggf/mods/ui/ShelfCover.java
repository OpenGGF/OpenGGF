package com.openggf.mods.ui;

import com.openggf.mods.catalogue.CatalogueFiles;
import com.openggf.mods.catalogue.ModCatalogue.Screenshot;
import com.openggf.mods.marketplace.ModShelf;
import com.openggf.platform.EngineThreads;
import com.openggf.platform.image.PixelImage;

import java.io.IOException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;

/** At most one outstanding read per page, even when selection changes rapidly. */
public final class ShelfCover implements AutoCloseable {
    /**
     * @param own    the ID to look for among the covers this game ships, or null for a mod which isn't ours
     * @param signed the cover in the signed list, or null
     */
    record Art(String own, Screenshot signed) { }

    private ModShelf.Transfer transfer;
    private FutureTask<PixelImage> pending;
    private Art requested;
    private PixelImage picture;

    PixelImage read(ModShelf market, Art next, boolean cached) {
        if (next == null || next.own() == null && next.signed() == null) { resetCover(); return null; }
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
            pending = new FutureTask<>(() -> load(market, next, cached, request));
            EngineThreads.start("discover-cover", pending);
        }
        return picture;
    }

    /** The signed cover when there is one, which may be newer than ours. Ours stands in when it can't be had. */
    private static PixelImage load(ModShelf market, Art art, boolean cached, ModShelf.Transfer request) throws IOException {
        byte[] ours = shipped(art.own());
        Screenshot signed = art.signed();
        if (signed != null && (ours == null || !CatalogueFiles.sha256(ours).equals(signed.sha256()))) {
            try {
                PixelImage image = cached ? market.cachedCover(signed, request) : market.screenshot(signed, request);
                if (image != null) return image;
            } catch (ModShelf.ShelfException unavailable) {
                if (ours == null) throw unavailable;
            }
        }
        return ours == null ? null : CatalogueFiles.image(ours, new Screenshot(CatalogueFiles.sha256(ours), ours.length,
                ModShelf.COVER_WIDTH, ModShelf.COVER_HEIGHT));
    }

    /** Read only the packaged, bounded thumbnail. Never open the catalogue or a mod on the render thread. */
    public static com.openggf.game.preview.TitlePreviewProvider.Image card(String id) throws IOException {
        byte[] bytes = shipped(com.openggf.game.ModKeySyntax.requireManifestId(id));
        if (bytes == null) return null;
        var image = CatalogueFiles.image(bytes, new Screenshot(CatalogueFiles.sha256(bytes), bytes.length,
                ModShelf.COVER_WIDTH, ModShelf.COVER_HEIGHT));
        var rgba = java.nio.ByteBuffer.allocate(image.pixels().length * 4);
        for (int pixel : image.pixels()) rgba.putInt(Integer.rotateLeft(pixel, 8));
        return new com.openggf.game.preview.TitlePreviewProvider.Image(image.getWidth(), image.getHeight(), rgba.array());
    }

    /** One of the files in tools/modding/marketplace/covers, which the marketplace publishes too. */
    private static byte[] shipped(String id) throws IOException {
        if (id == null) return null;
        try (var in = ShelfCover.class.getResourceAsStream("/mod-covers/" + id + ".png")) {
            return in == null ? null : in.readNBytes(ModShelf.MAX_COVER_BYTES);
        }
    }

    @Override public void close() { resetCover(); }

    private void resetCover() {
        if (transfer != null) transfer.cancel();
        transfer = null;
        requested = null;
        picture = null;
    }

}
