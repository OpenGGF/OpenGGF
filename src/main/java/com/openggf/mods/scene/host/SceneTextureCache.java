package com.openggf.mods.scene.host;

import com.openggf.mods.scene.SceneImage;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Keeps small immutable pictures and the fill texel on one lazily allocated RGBA8 page.
 * A scene without packable pictures can use a single white pixel instead.
 * Each picture expires independently. Streaming, large and overflow images own textures.
 * Engine-internal. GL calls go through {@link Gpu} so tests can count them without a context.
 */
final class SceneTextureCache {
    static final int IDLE_FRAMES = 120;
    static final int ATLAS_SIZE = 1024;
    // Allow wide, short sheets such as the 424 x 86 scene font without admitting whole screens.
    private static final int MAX_IMAGE_AREA = 256 * 256;

    interface Gpu {
        /** Allocates the page with opaque white at (0, 0). */
        int createAtlas(int side);

        /** Writes the picture with a repeated one-texel border, starting at (x, y). */
        void uploadAtlas(int texture, int x, int y, SceneImage image);

        int upload(SceneImage image);
        void reupload(int texture, SceneImage image);
        void delete(int texture);
    }

    /** Origin of the unpadded pixels and dimensions of the backing texture. */
    record Region(int texture, int x, int y, int textureWidth, int textureHeight) { }

    private record Shelf(int y, int height, BitSet occupied) { }

    private static final class Entry {
        final Region region;
        final Shelf shelf;
        final int slotWidth;
        long lastFrame;
        long revision;

        Entry(Region region, Shelf shelf, int slotWidth) {
            this.region = region;
            this.shelf = shelf;
            this.slotWidth = slotWidth;
        }
    }

    private final Gpu gpu;
    private final Map<SceneImage, Entry> textures = new IdentityHashMap<>();
    private final List<Shelf> shelves = new ArrayList<>();
    private final BitSet rows = new BitSet(ATLAS_SIZE);
    private Region white;
    private long lastFillFrame;
    private long frame;

    SceneTextureCache(Gpu gpu) {
        this.gpu = gpu;
        rows.set(0); // White stays at the centre of texel (0, 0) for the lifetime of the page.
    }

    /** Resolve promotions for the whole frame before emitting any vertices for an image. */
    void prepare(List<SceneDrawOp> ops, boolean pixelAlignedCanvas) {
        boolean fills = false;
        for (SceneDrawOp op : ops) {
            if (op.image() == null) fills = true;
            else prepareImage(op, pixelAlignedCanvas);
        }
        // A leading clear can share the first packed image's page. At a fractional
        // viewport no image can use that page, so a fill needs just one texel.
        if (fills) {
            ensureWhite(1);
            lastFillFrame = frame;
        }
    }

    private void prepareImage(SceneDrawOp op, boolean pixelAlignedCanvas) {
        SceneImage image = op.image();
        Entry entry = textures.get(image);
        boolean packable = (entry == null || entry.shelf != null) && pixelAlignedCanvas && !image.isStreaming()
                && image.width() * image.height() <= MAX_IMAGE_AREA && op.atlasCompatible();
        if (entry != null && entry.shelf != null && !packable) {
            freeSlot(entry);
            textures.remove(image);
            entry = null;
        }
        if (entry == null) {
            if (packable) entry = pack(image);
            if (entry == null) {
                entry = new Entry(new Region(gpu.upload(image), 0, 0, image.width(), image.height()), null, 0);
            }
            entry.revision = image.revision();
            textures.put(image, entry);
        } else if (entry.revision != image.revision()) {
            gpu.reupload(entry.region.texture(), image);
            entry.revision = image.revision();
        }
        entry.lastFrame = frame;
    }

    Region region(SceneImage image) {
        return image == null ? white : textures.get(image).region;
    }

    private void ensureWhite(int side) {
        if (white != null && white.textureWidth() >= side) return;
        Region previous = white;
        white = new Region(gpu.createAtlas(side), 0, 0, side, side);
        if (previous != null) gpu.delete(previous.texture());
    }

    private Entry pack(SceneImage image) {
        int width = image.width() + 2, height = image.height() + 2;
        if (width > ATLAS_SIZE || height >= ATLAS_SIZE) return null;
        for (Shelf shelf : shelves) {
            // Keep small tiles from consuming the full height of a much taller sheet's shelf.
            if (height > shelf.height || height * 2 < shelf.height) continue;
            int x = reserve(shelf.occupied, width);
            if (x >= 0) return uploadSlot(image, shelf, x, width);
        }
        int y = reserve(rows, height);
        if (y < 0) return null;
        Shelf shelf = new Shelf(y, height, new BitSet(ATLAS_SIZE));
        shelves.add(shelf);
        shelf.occupied.set(0, width);
        return uploadSlot(image, shelf, 0, width);
    }

    /** First contiguous free span on one axis. Empty slots and whole shelves are reusable. */
    private static int reserve(BitSet used, int length) {
        int start = 0;
        while (start + length <= ATLAS_SIZE) {
            while (start + length <= ATLAS_SIZE && used.get(start)) {
                start++;
            }
            if (start + length > ATLAS_SIZE) {
                return -1;
            }
            int next = used.nextSetBit(start);
            if (next < 0 || next >= start + length) {
                used.set(start, start + length);
                return start;
            }
            start = next + 1;
        }
        return -1;
    }

    private Entry uploadSlot(SceneImage image, Shelf shelf, int x, int width) {
        ensureWhite(ATLAS_SIZE);
        gpu.uploadAtlas(white.texture(), x, shelf.y, image);
        return new Entry(new Region(white.texture(), x + 1, shelf.y + 1, ATLAS_SIZE, ATLAS_SIZE), shelf, width);
    }

    private void freeSlot(Entry entry) {
        Shelf shelf = entry.shelf;
        int x = entry.region.x() - 1;
        shelf.occupied.clear(x, x + entry.slotWidth);
        if (shelf.occupied.isEmpty()) {
            rows.clear(shelf.y, shelf.y + shelf.height);
            shelves.remove(shelf);
        }
    }

    void endFrame() {
        frame++;
        for (Iterator<Entry> it = textures.values().iterator(); it.hasNext(); ) {
            Entry entry = it.next();
            if (frame - entry.lastFrame > IDLE_FRAMES) {
                if (entry.shelf == null) gpu.delete(entry.region.texture());
                else freeSlot(entry);
                it.remove();
            }
        }
        if (shelves.isEmpty() && frame - lastFillFrame > IDLE_FRAMES) releaseAtlas();
    }

    private void releaseAtlas() {
        if (white != null) {
            gpu.delete(white.texture());
            white = null;
        }
        shelves.clear();
        rows.clear(1, ATLAS_SIZE);
    }

    void releaseAll() {
        for (Entry entry : textures.values()) {
            if (entry.shelf == null) gpu.delete(entry.region.texture());
        }
        textures.clear();
        releaseAtlas();
    }

    int size() {
        return textures.size();
    }
}
