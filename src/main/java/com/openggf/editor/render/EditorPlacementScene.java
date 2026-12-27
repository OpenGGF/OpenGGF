package com.openggf.editor.render;

import com.openggf.i18n.UiMessages;
import com.openggf.editor.EditorHierarchyDepth;
import com.openggf.editor.canvas.CanvasHit;
import com.openggf.editor.canvas.CanvasText;
import com.openggf.editor.canvas.EditorCanvas;
import com.openggf.editor.canvas.EditorReach;
import com.openggf.editor.canvas.LevelMarks;
import com.openggf.editor.canvas.PlacementMotion;
import com.openggf.editor.EditorSpawnEditMode;
import com.openggf.editor.EditorStockObjectPalette;
import com.openggf.editor.LevelEditorController;
import com.openggf.editor.hud.EditorHudLayout.Rect;
import com.openggf.editor.terrain.GroundBrush;
import com.openggf.editor.welcome.EditorWelcomeOverlayPainter.CanvasPort;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.rings.RingSpawn;

/** Screen-space placement composition, shared by desktop and gamepad chrome. */
public final class EditorPlacementScene {
    private EditorPlacementScene() { }
    private record Chip(String label, float x, float y, int color, float alpha) { }
    public interface Painter {
        void image(EditorObjectPreviewCache.Sprite sprite, float x, float y, float width, float height, float alpha);
        void rectangle(float x, float y, float width, float height, int color, float alpha, boolean fill);
        void chip(String label, float x, float y, int color, float alpha);
    }
    private static final int SELECTED = 0xffd36b, HOVERED = 0x70c8f0, RING_LINE = 0xffd36b, WATER = 0x4c9aff,
            LIMIT = 0xff9bdd, START = 0x5bd68a, PUFF = 0xe8eef8,
            LOCKED = 0xa8b3ce, BRUSH = 0xffc845, ERASER = 0xff6b6b, REDRAWN = 0x4c9aff;
    /** Side of a resize grip, in the front end's own units: it stays the same size at every zoom. */
    private static final float GRIP = 6;

    /** One frame's mapping from world pixels to the front end's units. */
    private record View(float left, float top, float width, float height, float unit, int cameraX, int cameraY) {
        float x(int worldX) { return left + (short) (worldX - cameraX) * unit; }
        float y(int worldY) { return top + (short) (worldY - cameraY) * unit; }
        /** Long lines may start far outside the view, beyond the 16-bit distances of placements. */
        float farX(int worldX) { return Math.clamp(left + (worldX - (cameraX & 0xFFFF)) * unit, left - 4, left + width + 4); }
        float farY(int worldY) { return Math.clamp(top + (worldY - cameraY) * unit, top - 4, top + height + 4); }
        boolean misses(float x, float y, float margin) {
            return x < left - margin || y < top - margin || x > left + width + margin || y > top + height + margin;
        }
        float right() { return left + width; }
        float bottom() { return top + height; }
    }

    public static void draw(LevelEditorController controller, EditorObjectPreviewCache cache, Painter painter,
                            float left, float top, float width, float height, float unit, int cameraX, int cameraY) {
        if (controller.currentLevel() == null || controller.depth() != EditorHierarchyDepth.WORLD) return;
        var view = new View(left, top, width, height, unit, cameraX, cameraY);
        var labels = new java.util.ArrayList<Chip>();
        var reach = controller.reach();
        boolean showsObjects = reach.shows(EditorReach.Kind.OBJECTS), showsRings = reach.shows(EditorReach.Kind.RINGS), showsMarks = reach.shows(EditorReach.Kind.MARKS);
        var doc = controller.projects() == null ? null : controller.projects().document();
        if (showsMarks && doc != null && doc.level() == controller.currentLevel() && !doc.looks().entries().isEmpty()) {
            float x = left + (short)(doc.metadata().startX() - cameraX) * unit;
            float y = top + (short)(doc.metadata().startY() - cameraY) * unit;
            for (String key : doc.looks().entries().keySet()) {
                if (!key.startsWith("playable:")) continue;
                var sprite = cache.player(doc, key);
                if (sprite == null) continue;
                painter.image(sprite, x - sprite.originX()*unit, y - sprite.originY()*unit,
                        sprite.width()*unit, sprite.height()*unit, 1);
                x += sprite.width()*unit;
            }
        }
        EditorCanvas canvas = controller.canvas();
        canvas.motion().frame(controller);
        CanvasHit hover = controller.isPastePreviewActive() ? null : canvas.hover();
        LevelMarks marks = showsMarks && controller.spawnEditMode() == EditorSpawnEditMode.OBJECTS
                ? canvas.draggedMarks() != null ? canvas.draggedMarks() : controller.levelMarks() : null;
        if (marks != null) levelMarks(painter, labels, view, marks, canvas.active() ? canvas.held() : hover);
        boolean resizing = canvas.gesture() == EditorCanvas.Gesture.RESIZE;
        ObjectSpawn gripped = controller.placementSelection().size() == 1 && controller.selectedObjectSpawn() != null
                && com.openggf.editor.selection.EditorPlacements.isRegion(controller.selectedObjectSpawn()) ? controller.selectedObjectSpawn() : null;
        if (showsObjects) for (var spawn : controller.currentLevel().getObjects())
            if (gripped == null || spawn.layoutIndex() != gripped.layoutIndex()) object(controller, cache, painter, labels, spawn, view, hover, false, 0, 0);
        if (showsRings) for (var ring : controller.currentLevel().getRings()) ring(controller, cache, painter, ring, view, hover, 0, 0, false);
        if (controller.isSpawnEditing() && reach.lockedCount() > 0) padlocks(controller, painter, view, showsObjects, showsRings);
        // Last, so nothing in the level hides the grips.
        if (gripped != null) object(controller, cache, painter, labels, resizing ? resized(gripped, canvas.box()) : gripped, view, hover, false, 0, 0);
        for (var gone : canvas.motion().gone()) if (gone.ring() != null ? showsRings : showsObjects) puff(cache, painter, view, gone, canvas.motion().progress(gone));
        var ghosts = canvas.ghosts();
        if (ghosts != null) {
            for (var spawn : ghosts.objects()) if (!ghosts.groups().containsKey(spawn))
                object(controller, cache, painter, labels, spawn, view, null, true, canvas.offsetX(), canvas.offsetY());
            for (var ring : ghosts.rings()) ring(controller, cache, painter, ring, view, null, canvas.offsetX(), canvas.offsetY(), true);
        }
        if (canvas.gesture() == EditorCanvas.Gesture.SELECT) {
            var box = canvas.box();
            float x = view.farX(box.x()), y = view.farY(box.y());
            float w = view.farX(box.right()) - x, h = view.farY(box.bottom()) - y;
            painter.rectangle(x, y, w, h, HOVERED, .16f, true);
            painter.rectangle(x, y, w, h, HOVERED, 1, false);
        }
        if (canvas.gesture() == EditorCanvas.Gesture.RINGS) for (int[] point : canvas.ringPoints())
            ringPicture(cache, painter, view, point[0], point[1], .85f, 1);
        // With a group selected a click lets go of it, so no brush is shown.
        if (!canvas.active() && hover == null && !controller.isPastePreviewActive() && controller.placementSelection().size() < 2) brush(controller, cache, painter, labels, view);
        if (hover != null && !hover.placement() && hover.kind() != CanvasHit.Kind.REGION_HANDLE)
            labels.add(new Chip(CanvasText.mark(hover), view.x(controller.worldCursor().x()) + 8, view.y(controller.worldCursor().y()) + 10, SELECTED, 1));
        // Labels are chrome: rings and object pictures must never obscure their text.
        for (var chip : labels) painter.chip(chip.label(), chip.x(), chip.y(), chip.color(), chip.alpha());
        // Clipboard art is drawn by each front end alongside its terrain ghost, after destination validation.
    }

    /** What the next click would place. */
    private static void brush(LevelEditorController controller, EditorObjectPreviewCache cache, Painter painter,
                              java.util.List<Chip> labels, View view) {
        var cursor = controller.placementPoint();
        if (controller.spawnEditMode() == EditorSpawnEditMode.OBJECTS && controller.objectPaletteOrNull() != null) {
            var brush = controller.objectPalette().brushPreview(cursor.x(), cursor.y());
            if ("openggf:creation".equals(brush.objectKey())) brush = controller.creationBrushSpawn(brush);
            else if (com.openggf.level.objects.authored.AuthoredGizmos.handlesKey(brush.objectKey())
                    && cursor.x() < controller.currentLevel().getMap().getWidth() * controller.currentLevel().getBlockPixelSize()
                    && cursor.y() < controller.currentLevel().getMap().getHeight() * controller.currentLevel().getBlockPixelSize())
                brush = com.openggf.editor.properties.EditorGizmoPlacements.initialize(brush, controller.currentLevel());
            object(controller, cache, painter, labels, brush, view, null, true, 0, 0);
        } else if (controller.spawnEditMode() == EditorSpawnEditMode.RINGS) {
            ringPicture(cache, painter, view, cursor.x(), cursor.y(), .5f, 1);
        }
    }

    /**
     * The ground brush in hand: the squares it covers, and blocks placed by hand that this stroke draws anew.
     * {@code tick} counts the front end's ticks, sixty a second.
     */
    public static void groundBrush(CanvasPort c, Rect game, float unit, int cameraX, int cameraY, GroundBrush brush, long tick) {
        int[] at = brush.footprint();
        float x = game.x() + (at[0] - cameraX) * unit, y = game.y() + (at[1] - cameraY) * unit, w = at[2] * unit, h = at[3] * unit;
        for (int cell : brush.redrawn()) {
            float cx = game.x() + (cell % brush.cellsAcross() * 16 - cameraX) * unit, cy = game.y() + (cell / brush.cellsAcross() * 16 - cameraY) * unit;
            if (cx < game.right() && cy < game.bottom() && cx + 16 * unit > game.x() && cy + 16 * unit > game.y()) c.rect(cx, cy, 16 * unit, 16 * unit, REDRAWN, .3f);
        }
        int colour = brush.erasing() ? ERASER : BRUSH;
        c.rect(x, y, w, h, colour, .12f);
        c.frame(x - 1, y - 1, w + 2, h + 2, 1, 0, .8f);
        c.frame(x, y, w, h, 2, colour, .7f + .3f * (float) Math.sin(tick * .12));
    }

    private static ObjectSpawn resized(ObjectSpawn region, com.openggf.editor.selection.EditorPlacements.Box box) {
        return new ObjectSpawn(box.x(), box.y(), region.objectId(), region.subtype(), region.renderFlags(), region.respawnTracked(),
                region.rawYWord(), region.layoutIndex(), region.ownerModId(), region.objectKey(),
                com.openggf.editor.selection.EditorPlacements.resized(region.authoredProperties(), box.width(), box.height()));
    }

    /** The player's start, the edges of what the camera shows and the water surface. */
    private static void levelMarks(Painter painter, java.util.List<Chip> labels, View view, LevelMarks marks, CanvasHit active) {
        var edges = marks.edges();
        float x = view.farX(edges.x()), y = view.farY(edges.y()), right = view.farX(edges.right()), bottom = view.farY(edges.bottom());
        CanvasHit.Handle side = active != null && active.kind() == CanvasHit.Kind.LEVEL_EDGE ? active.handle() : null;
        if (side != null) {
            // While a limit is in hand, everything the camera would not show is dimmed.
            shade(painter, view.left(), view.top(), view.width(), y - view.top());
            shade(painter, view.left(), bottom, view.width(), view.bottom() - bottom);
            shade(painter, view.left(), y, x - view.left(), bottom - y);
            shade(painter, right, y, view.right() - right, bottom - y);
        }
        limit(painter, x - 1, y, 2, bottom - y, side == CanvasHit.Handle.W);
        limit(painter, right - 1, y, 2, bottom - y, side == CanvasHit.Handle.E);
        limit(painter, x, y - 1, right - x, 2, side == CanvasHit.Handle.N);
        limit(painter, x, bottom - 1, right - x, 2, side == CanvasHit.Handle.S);
        if (marks.water() != null) {
            float surface = view.farY(marks.water());
            boolean held = active != null && active.kind() == CanvasHit.Kind.WATER;
            if (surface < view.bottom()) painter.rectangle(view.left(), surface, view.width(), view.bottom() - surface, WATER, .1f, true);
            painter.rectangle(view.left(), surface - 1, view.width(), 2, held ? SELECTED : WATER, .9f, true);
        }
        var start = marks.start();
        float sw = start.width() * view.unit(), sh = start.height() * view.unit();
        float sx = view.left() + (start.x() - (view.cameraX() & 0xFFFF)) * view.unit(), sy = view.top() + (start.y() - view.cameraY()) * view.unit();
        if (sx + sw < view.left() || sy + sh < view.top() || sx > view.right() || sy > view.bottom()) return;
        boolean held = active != null && active.kind() == CanvasHit.Kind.START;
        painter.rectangle(sx, sy, sw, sh, START, .22f, true);
        painter.rectangle(sx, sy, sw, sh, held ? SELECTED : START, 1, false);
        if (!held) labels.add(new Chip(UiMessages.text("editor.canvas.mark.start_short"), sx, sy - 16, START, 1));
    }

    private static void shade(Painter painter, float x, float y, float w, float h) {
        if (w > 0 && h > 0) painter.rectangle(x, y, w, h, 0x05070F, .6f, true);
    }

    private static void limit(Painter painter, float x, float y, float w, float h, boolean held) {
        if (w > 0 && h > 0) painter.rectangle(x, y, w, h, held ? SELECTED : LIMIT, held ? 1 : .55f, true);
    }

    private static void ringPicture(EditorObjectPreviewCache cache, Painter painter, View view, int worldX, int worldY, float alpha, float size) {
        float x = view.x(worldX), y = view.y(worldY), unit = view.unit();
        if (size <= 0 || view.misses(x, y, 8 * unit)) return;
        unit *= size;
        var sprite = cache.ring();
        if (sprite != null) painter.image(sprite, x - sprite.originX() * unit, y - sprite.originY() * unit,
                sprite.width() * unit, sprite.height() * unit, alpha);
        else painter.rectangle(x - 4 * unit, y - 4 * unit, 8 * unit, 8 * unit, RING_LINE, alpha, false);
    }

    private static void ring(LevelEditorController controller, EditorObjectPreviewCache cache, Painter painter, RingSpawn ring,
                             View view, CanvasHit hover, int dx, int dy, boolean ghost) {
        float x = view.x(ring.x() + dx), y = view.y(ring.y() + dy), unit = view.unit();
        if (view.misses(x, y, 8 * unit)) return;
        boolean leaving = !ghost && controller.canvas().leaving(ring);
        ringPicture(cache, painter, view, ring.x() + dx, ring.y() + dy, leaving ? .3f : !ghost && controller.reach().locked(ring) ? DIMMED : 1, ghost ? 1 : controller.canvas().motion().scale(ring));
        if (leaving) return;
        boolean selected = ghost || (controller.canvas().gesture() == EditorCanvas.Gesture.SELECT
                ? controller.canvas().boxes(ring) : controller.placementSelection().rings().contains(ring.placementId()));
        boolean hovered = hover != null && hover.kind() == CanvasHit.Kind.RING && hover.id() == ring.placementId();
        if (selected || hovered) painter.rectangle(x - 9 * unit, y - 9 * unit, 18 * unit, 18 * unit, selected ? SELECTED : HOVERED, 1, false);
    }

    private static void object(LevelEditorController controller, EditorObjectPreviewCache cache, Painter painter,
                               java.util.List<Chip> labels, ObjectSpawn spawn, View view, CanvasHit hover, boolean ghost, int dx, int dy) {
        float x = view.x(spawn.x() + dx), y = view.y(spawn.y() + dy), unit = view.unit();
        float left = view.left(), top = view.top(), width = view.width(), height = view.height();
        var properties = com.openggf.editor.selection.EditorPlacements.isRegion(spawn) ? spawn.authoredProperties() : null;
        if (properties == null && view.misses(x, y, 256 * unit)) return;
        // Membership is only asked about things on screen: a level holds hundreds of placements.
        if (properties != null && (x + properties.width() * unit < left || y + properties.height() * unit < top
                || x > left + width || y > top + height)) return;
        boolean leaving = !ghost && controller.canvas().leaving(spawn);
        boolean selected = !ghost && !leaving && (controller.canvas().gesture() == EditorCanvas.Gesture.SELECT
                ? controller.canvas().boxes(spawn) : controller.placementSelection().objects().contains(spawn.layoutIndex()));
        boolean hovered = hover != null && hover.kind() != CanvasHit.Kind.RING && hover.id() == spawn.layoutIndex();
        boolean carried = ghost && controller.canvas().active();
        boolean locked = !ghost && controller.reach().locked(spawn);
        int accent = selected || carried ? SELECTED : locked ? LOCKED : HOVERED;
        float alpha = leaving ? .3f : ghost && !carried ? .5f : locked ? DIMMED : 1;
        if (properties != null) {
            float w = properties.width() * unit, h = properties.height() * unit;
            painter.rectangle(x, y, w, h, accent, ghost ? .08f : hovered ? .22f : .13f, true);
            painter.rectangle(x, y, w, h, accent, leaving ? .3f : ghost && !carried ? .6f : .9f, false);
            if (!leaving) labels.add(new Chip(gizmoLabel(spawn.objectKey()), Math.max(left + 3, x + 4), Math.max(top + 3, y + 4), accent, 1));
            if (selected && controller.selectedObjectSpawn() != null && controller.placementSelection().size() == 1
                    && controller.canvas().gesture() != EditorCanvas.Gesture.SELECT) grips(painter, x, y, w, h);
            return;
        }
        var sprite = cache.sprite(spawn);
        if (sprite != null) {
            float sx = x - sprite.originX() * unit, sy = y - sprite.originY() * unit;
            float w = sprite.width() * unit, h = sprite.height() * unit;
            if (sx + w < left || sy + h < top || sx > left + width || sy > top + height) return;
            float size = ghost ? 1 : controller.canvas().motion().scale(spawn);
            painter.image(sprite, sx + w * (1 - size) / 2, sy + h * (1 - size) / 2, w * size, h * size, alpha);
            if (selected || hovered || ghost) painter.rectangle(sx - 2, sy - 2, w + 4, h + 4, accent, ghost && !carried ? .65f : 1, false);
            if (hovered) labels.add(new Chip(controller.objectName(spawn), sx, sy - 18, accent, 1));
        } else if (controller.isSpawnEditing() && x >= left && y >= top && x < left + width && y < top + height
                // The rings such an object stands for are drawn themselves.
                && !controller.currentLevel().ringObjectPlacementMapping().containsKey(spawn)) {
            labels.add(new Chip(controller.objectName(spawn), x, y, selected || carried ? SELECTED : hovered ? HOVERED : 0xa8b3ce, leaving ? .3f : ghost && !carried ? .5f : .9f));
        }
    }

    /** How strongly a locked thing is drawn: it steps back a little behind what can be edited. */
    private static final float DIMMED = .6f;

    /** A small padlock on the upper right corner of everything locked, above all pictures: locks matter most where things crowd. */
    private static void padlocks(LevelEditorController controller, Painter painter, View view, boolean objects, boolean rings) {
        var reach = controller.reach();
        float unit = view.unit();
        if (objects) for (var spawn : controller.currentLevel().getObjects()) {
            if (!reach.locked(spawn)) continue;
            var size = controller.canvas().sizeOf(spawn);
            float x = view.x(spawn.x()), y = view.y(spawn.y());
            float left = size == null ? x - 8 * unit : x + size.x() * unit, top = size == null ? y - 8 * unit : y + size.y() * unit;
            float right = size == null ? x + 8 * unit : x + size.right() * unit, bottom = size == null ? y + 8 * unit : y + size.bottom() * unit;
            if (right >= view.left() && left <= view.right() && bottom >= view.top() && top <= view.bottom()) padlock(painter, view, right, top);
        }
        if (rings) for (var ring : controller.currentLevel().getRings()) {
            float x = view.x(ring.x()), y = view.y(ring.y());
            if (reach.locked(ring) && !view.misses(x, y, 8 * unit)) padlock(painter, view, x + 8 * unit, y - 8 * unit);
        }
    }

    private static void padlock(Painter painter, View view, float right, float top) {
        float x = Math.clamp(right - 5, view.left() + 1, Math.max(view.left() + 1, view.right() - 10));
        float y = Math.clamp(top - 4, view.top() + 1, Math.max(view.top() + 1, view.bottom() - 11));
        painter.rectangle(x, y, 9, 10, 0x05070F, .8f, true);
        painter.rectangle(x + 1, y + 4, 7, 5, PUFF, 1, true);
        painter.rectangle(x + 2, y + 1, 5, 1, PUFF, 1, true);
        painter.rectangle(x + 2, y + 2, 1, 2, PUFF, 1, true);
        painter.rectangle(x + 6, y + 2, 1, 2, PUFF, 1, true);
        painter.rectangle(x + 4, y + 6, 1, 2, 0x05070F, 1, true);
    }

    /** The last look of something just deleted: it swells and fades while six specks fly off. */
    private static void puff(EditorObjectPreviewCache cache, Painter painter, View view, PlacementMotion.Gone gone, float progress) {
        boolean ring = gone.ring() != null;
        if (!ring && com.openggf.editor.selection.EditorPlacements.isRegion(gone.object())) return;
        float x = view.x(ring ? gone.ring().x() : gone.object().x()), y = view.y(ring ? gone.ring().y() : gone.object().y()), unit = view.unit();
        if (view.misses(x, y, 128 * unit)) return;
        var sprite = ring ? cache.ring() : cache.sprite(gone.object());
        float away = 1 - progress, reach = 8 * unit;
        if (sprite != null) {
            float w = sprite.width() * unit, h = sprite.height() * unit, size = 1 + .25f * progress;
            x += w / 2 - sprite.originX() * unit;
            y += h / 2 - sprite.originY() * unit;
            reach = Math.min(w, h) / 2;
            painter.image(sprite, x - w * size / 2, y - h * size / 2, w * size, h * size, .8f * away * away);
        }
        float speck = Math.max(1, 3 * unit * away), from = reach * (.6f + .7f * progress) + 4 * unit * progress;
        for (int i = 0; i < 6; i++) {
            double angle = Math.PI * (i + .5) / 3;
            painter.rectangle(x + (float) Math.cos(angle) * from - speck / 2, y + (float) Math.sin(angle) * from - speck / 2, speck, speck,
                    ring ? RING_LINE : PUFF, away, true);
        }
    }

    /** Eight grips on the corners and sides of a region. */
    private static void grips(Painter painter, float x, float y, float w, float h) {
        for (CanvasHit.Handle handle : CanvasHit.HANDLES) {
            float gx = x + w * (handle.dx + 1) / 2 - GRIP / 2, gy = y + h * (handle.dy + 1) / 2 - GRIP / 2;
            painter.rectangle(gx - 1, gy - 1, GRIP + 2, GRIP + 2, 0, .8f, true);
            painter.rectangle(gx, gy, GRIP, GRIP, SELECTED, 1, true);
        }
    }

    public static String gizmoLabel(String key) {
        if (key == null) return UiMessages.text("editor.placement_gizmo.object");
        return switch (key) {
            case "openggf:camera-zone" -> UiMessages.text("editor.placement_gizmo.camera");
            case "openggf:music-zone" -> UiMessages.text("editor.placement_gizmo.music");
            case "openggf:warp" -> UiMessages.text("editor.placement_gizmo.warp");
            // Product name.
            case "openggf:stageplay-trigger" -> "Stageplay";
            default -> EditorStockObjectPalette.displayName(key);
        };
    }
}
