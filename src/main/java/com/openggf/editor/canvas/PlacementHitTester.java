package com.openggf.editor.canvas;

import com.openggf.editor.EditorStockObjectPalette;
import com.openggf.editor.selection.EditorPlacements;
import com.openggf.editor.selection.EditorPlacements.Box;
import com.openggf.editor.selection.PlacementFilter;
import com.openggf.level.LevelObjectArt;
import com.openggf.level.MutableLevel;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.rings.RingSpawn;

import java.util.HashMap;
import java.util.Map;

/**
 * Finds the placement under a point from its drawn size, so a creator can grab a platform by its
 * edge and not only by its origin. Sizes come from the sprite mappings on the CPU; anything without
 * art still answers within {@link #ORIGIN_REACH} pixels of its origin.
 */
public final class PlacementHitTester {
    public static final int ORIGIN_REACH = 8;
    private static final int RING_REACH = 9;
    /** No native object picture reaches further from its origin than this. */
    private static final int FAR = 256;
    /** Regions up to this size are grabbed anywhere; larger ones by their edge or label until selected. */
    private static final int SMALL_REGION = 64;
    private static final int LABEL_WIDTH = 48, LABEL_HEIGHT = 12;

    private static final Box NO_ART = new Box(0, 0, 0, 0);

    private record Look(int objectId, String key, int subtype, int flags) { }

    private final Map<Look, Box> sizes = new HashMap<>();
    private Object sizesArt;
    private EditorStockObjectPalette sizesPalette;

    /** Nearest thing at a point that {@code reach} allows. {@code grip} is how close, in world pixels, a handle or line answers. */
    public CanvasHit at(MutableLevel level, EditorStockObjectPalette palette, int x, int y, float grip,
                        boolean objects, boolean rings, PlacementFilter reach, ObjectSpawn selected, LevelMarks marks) {
        if (selected != null && EditorPlacements.isRegion(selected)) {
            CanvasHit.Handle handle = handle(EditorPlacements.authoredBox(selected), x, y, grip);
            if (handle != null) return new CanvasHit(CanvasHit.Kind.REGION_HANDLE, selected.layoutIndex(), handle);
        }
        CanvasHit placement = placement(level, palette, x, y, grip, objects, rings, reach, selected);
        if (placement != null) return placement;
        if (marks == null) return null;
        if (marks.start().contains(x, y)) return new CanvasHit(CanvasHit.Kind.START, -1, null);
        if (marks.water() != null && Math.abs(y - marks.water()) <= grip / 2) return new CanvasHit(CanvasHit.Kind.WATER, -1, null);
        CanvasHit.Handle edge = edge(marks.edges(), x, y, grip / 2);
        return edge == null ? null : new CanvasHit(CanvasHit.Kind.LEVEL_EDGE, -1, edge);
    }

    private CanvasHit placement(MutableLevel level, EditorStockObjectPalette palette, int x, int y, float grip,
                                boolean objects, boolean rings, PlacementFilter reach, ObjectSpawn selected) {
        long best = Long.MAX_VALUE;
        CanvasHit.Kind kind = null;
        int id = -1;
        if (rings) for (RingSpawn ring : level.getRings()) {
            int dx = (short) (ring.x() - x), dy = (short) (ring.y() - y);
            if (Math.abs(dx) > RING_REACH || Math.abs(dy) > RING_REACH) continue;
            long distance = (long) dx * dx + dy * dy;
            if (distance < best && reach.reaches(ring)) { best = distance; kind = CanvasHit.Kind.RING; id = ring.placementId(); }
        }
        if (objects) for (ObjectSpawn object : level.getObjects()) {
            boolean region = EditorPlacements.isRegion(object);
            int dx = (short) (x - object.x()), dy = (short) (y - object.y());
            if (!region && (Math.abs(dx) > FAR || Math.abs(dy) > FAR)) continue;
            long distance = (long) dx * dx + dy * dy, rank;
            if (region) {
                if (!onRegion(object, x, y, grip, selected)) continue;
                rank = 1L << 40;
            } else if (Math.abs(dx) <= ORIGIN_REACH && Math.abs(dy) <= ORIGIN_REACH && distance <= ORIGIN_REACH * ORIGIN_REACH) {
                rank = distance;
            } else {
                Box size = size(level, palette, object);
                if (size == null || !size.contains(dx, dy)) continue;
                // Of two pictures under the pointer the smaller one is the harder to reach any other way.
                rank = 1L << 20 | (long) size.width() * size.height();
            }
            if (rank >= best || !reach.reaches(object) || level.ringObjectPlacementMapping().containsKey(object)) continue;
            best = rank;
            kind = CanvasHit.Kind.OBJECT;
            id = object.layoutIndex();
        }
        return kind == null ? null : new CanvasHit(kind, id, null);
    }

    private static boolean onRegion(ObjectSpawn region, int x, int y, float grip, ObjectSpawn selected) {
        Box box = EditorPlacements.authoredBox(region);
        float slack = Math.max(2, grip / 2);
        if (x < box.x() - slack || y < box.y() - slack || x >= box.right() + slack || y >= box.bottom() + slack) return false;
        if (box.width() <= SMALL_REGION && box.height() <= SMALL_REGION) return true;
        if (selected != null && selected.layoutIndex() == region.layoutIndex()) return true;
        if (x - box.x() <= LABEL_WIDTH && y - box.y() <= LABEL_HEIGHT) return true;
        return x < box.x() + slack || y < box.y() + slack || x >= box.right() - slack || y >= box.bottom() - slack;
    }

    static CanvasHit.Handle handle(Box box, int x, int y, float grip) {
        CanvasHit.Handle best = null;
        double nearest = Double.MAX_VALUE;
        for (CanvasHit.Handle handle : CanvasHit.HANDLES) {
            double hx = box.x() + box.width() * (handle.dx + 1) / 2.0, hy = box.y() + box.height() * (handle.dy + 1) / 2.0;
            double dx = Math.abs(x - hx), dy = Math.abs(y - hy);
            if (dx > grip || dy > grip || dx * dx + dy * dy >= nearest) continue;
            nearest = dx * dx + dy * dy;
            best = handle;
        }
        return best;
    }

    private static CanvasHit.Handle edge(Box box, int x, int y, float grip) {
        if (Math.abs(x - box.x()) <= grip) return CanvasHit.Handle.W;
        if (Math.abs(x - box.right()) <= grip) return CanvasHit.Handle.E;
        if (Math.abs(y - box.y()) <= grip) return CanvasHit.Handle.N;
        if (Math.abs(y - box.bottom()) <= grip) return CanvasHit.Handle.S;
        return null;
    }

    /** The picture's rectangle relative to the placement's origin, or null without art. */
    public Box size(MutableLevel level, EditorStockObjectPalette palette, ObjectSpawn spawn) {
        Box authored = EditorPlacements.authoredBox(spawn);
        if (authored != null) return new Box(authored.x() - spawn.x(), authored.y() - spawn.y(), authored.width(), authored.height());
        if (palette == null) return null;
        Map<String, ObjectSpriteSheet> art = LevelObjectArt.sheets(level);
        if (sizesArt != art || sizesPalette != palette) {
            sizes.clear();
            sizesArt = art;
            sizesPalette = palette;
        }
        Box size = sizes.computeIfAbsent(new Look(spawn.objectId(), spawn.objectKey(), spawn.subtype(), spawn.renderFlags()),
                ignored -> measure(art, palette, spawn));
        return size == NO_ART ? null : size;
    }

    private static Box measure(Map<String, ObjectSpriteSheet> art, EditorStockObjectPalette palette, ObjectSpawn spawn) {
        int left = Integer.MAX_VALUE, top = Integer.MAX_VALUE, right = Integer.MIN_VALUE, bottom = Integer.MIN_VALUE;
        for (var part : palette.preview(spawn).parts()) {
            ObjectSpriteSheet sheet = art.get(part.artKey());
            if (sheet == null || part.frame() < 0 || part.frame() >= sheet.getFrameCount()) return NO_ART;
            for (var piece : sheet.getFrame(part.frame()).pieces()) {
                int w = piece.widthTiles() * 8, h = piece.heightTiles() * 8;
                int x = part.x() + (part.hFlip() ? -piece.xOffset() - w : piece.xOffset());
                int y = part.y() + (part.vFlip() ? -piece.yOffset() - h : piece.yOffset());
                left = Math.min(left, x);
                top = Math.min(top, y);
                right = Math.max(right, x + w);
                bottom = Math.max(bottom, y + h);
            }
        }
        if (left == Integer.MAX_VALUE) return NO_ART;
        if ((spawn.renderFlags() & 1) != 0) { int flipped = -right; right = -left; left = flipped; }
        if ((spawn.renderFlags() & 2) != 0) { int flipped = -bottom; bottom = -top; top = flipped; }
        return new Box(left, top, right - left, bottom - top);
    }
}
