package com.openggf.editor.selection;

import com.openggf.editor.EditorCommand;
import com.openggf.editor.EditorSpawnFactory;
import com.openggf.editor.properties.EditorGizmoPlacements;
import com.openggf.i18n.UiMessages;
import com.openggf.level.MutableLevel;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.authored.AuthoredGizmos;
import com.openggf.level.objects.authored.AuthoredObjectProperties;
import com.openggf.level.rings.RingSpawn;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * Edits any number of objects and rings as one history step. Every operation validates the complete
 * result before a command exists, so a rejected edit changes nothing. Rings that a native object
 * placement expands into are one unit: selecting, moving or deleting one takes its whole group.
 */
public final class EditorPlacementOperations {
    private static final int MAX_OBJECT_Y = 0x0FFF;

    private final MutableLevel level;
    private final EditorSpawnFactory factory;

    /** A ready command and what is selected once it has run. */
    public record Edit(EditorCommand command, PlacementSelection selection) {
        /** False when the edit would leave every placement exactly as it is. */
        public boolean changesLevel() { return !(command instanceof PlacementCommand edit) || !edit.before().equals(edit.after()); }
    }

    /** Copied placements in their source coordinates. */
    public record Clip(List<ObjectSpawn> objects, List<RingSpawn> rings, Map<ObjectSpawn, List<RingSpawn>> groups) {
        public Clip {
            objects = List.copyOf(objects);
            rings = List.copyOf(rings);
            groups = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(groups));
        }

        public boolean isEmpty() { return objects.isEmpty() && rings.isEmpty(); }

        /** Smallest rectangle holding every origin, with regions counted at their full size. */
        public EditorPlacements.Box extent() { return EditorPlacementOperations.extent(objects, rings); }
    }

    public EditorPlacementOperations(MutableLevel level, EditorSpawnFactory factory) {
        this.level = Objects.requireNonNull(level, "level");
        this.factory = Objects.requireNonNull(factory, "factory");
    }

    // ------------------------------------------------------------------ selecting

    /** Drops placements that no longer exist and completes partly selected ring groups. */
    public static PlacementSelection normalize(MutableLevel level, PlacementSelection selection) {
        if (selection.isEmpty()) return selection;
        Set<Integer> objects = new HashSet<>(), rings = new HashSet<>();
        var mapping = level.ringObjectPlacementMapping();
        Set<Integer> backing = new HashSet<>();
        for (var entry : mapping.entrySet()) {
            backing.add(entry.getKey().layoutIndex());
            boolean any = false;
            for (RingSpawn ring : entry.getValue()) any |= selection.rings().contains(ring.placementId());
            if (any) for (RingSpawn ring : entry.getValue()) rings.add(ring.placementId());
        }
        for (ObjectSpawn object : level.getObjects())
            if (selection.objects().contains(object.layoutIndex()) && !backing.contains(object.layoutIndex())) objects.add(object.layoutIndex());
        for (RingSpawn ring : level.getRings()) if (selection.rings().contains(ring.placementId())) rings.add(ring.placementId());
        return new PlacementSelection(objects, rings);
    }

    /** How many placements that {@code reach} allows {@link #within} would find, without collecting them. */
    public static int count(MutableLevel level, EditorPlacements.Box box, boolean objects, boolean rings, PlacementFilter reach) {
        int count = 0;
        var mapping = level.ringObjectPlacementMapping();
        if (objects) for (ObjectSpawn object : level.getObjects()) if (inside(object, box) && reach.reaches(object) && !mapping.containsKey(object)) count++;
        if (rings) for (RingSpawn ring : level.getRings()) if (box.contains(ring.x(), ring.y()) && reach.reaches(ring)) count++;
        return count;
    }

    /** An object counts by its origin, a trigger area only when all of it is in the box. */
    public static boolean inside(ObjectSpawn object, EditorPlacements.Box box) {
        if (!box.contains(object.x(), object.y())) return false;
        return !EditorPlacements.isRegion(object) || object.x() + object.authoredProperties().width() <= box.right()
                && object.y() + object.authoredProperties().height() <= box.bottom();
    }

    /** Every object and ring with its origin, or its whole region, in {@code box}. */
    public static PlacementSelection within(MutableLevel level, EditorPlacements.Box box, boolean objects, boolean rings) {
        Set<Integer> objectIds = new HashSet<>(), ringIds = new HashSet<>();
        var mapping = level.ringObjectPlacementMapping();
        if (objects) for (ObjectSpawn object : level.getObjects())
            if (inside(object, box) && !mapping.containsKey(object)) objectIds.add(object.layoutIndex());
        if (rings) for (RingSpawn ring : level.getRings()) if (box.contains(ring.x(), ring.y())) ringIds.add(ring.placementId());
        return normalize(level, new PlacementSelection(objectIds, ringIds));
    }

    public List<ObjectSpawn> objects(PlacementSelection selection) {
        return level.getObjects().stream().filter(o -> selection.objects().contains(o.layoutIndex())).toList();
    }

    public List<RingSpawn> rings(PlacementSelection selection) {
        return level.getRings().stream().filter(r -> selection.rings().contains(r.placementId())).toList();
    }

    public Clip copy(PlacementSelection selection) {
        selection = normalize(level, selection);
        List<ObjectSpawn> objects = new ArrayList<>(objects(selection));
        List<RingSpawn> rings = rings(selection);
        Map<ObjectSpawn, List<RingSpawn>> groups = new LinkedHashMap<>();
        for (var entry : level.ringObjectPlacementMapping().entrySet()) {
            if (entry.getValue().stream().noneMatch(ringIn(selection))) continue;
            groups.put(entry.getKey(), entry.getValue());
            objects.add(entry.getKey());
        }
        return new Clip(objects, rings, groups);
    }

    private static java.util.function.Predicate<RingSpawn> ringIn(PlacementSelection selection) {
        return ring -> selection.rings().contains(ring.placementId());
    }

    // ------------------------------------------------------------------ editing

    /** The part of a move that keeps every selected placement on the map. */
    public int[] clampMove(PlacementSelection selection, int dx, int dy) {
        return clampMove(extent(objects(selection), rings(selection)), dx, dy);
    }

    public int[] clampMove(EditorPlacements.Box extent, int dx, int dy) {
        if (extent == null) return new int[] {0, 0};
        int width = mapWidth(), height = Math.min(mapHeight(), MAX_OBJECT_Y + 1);
        // Native layouts may already hold placements past the map; a move never pushes them further out.
        return new int[] {(int) Math.clamp((long) dx, Math.min(0, -extent.x()), Math.max(0, width - extent.right())),
                (int) Math.clamp((long) dy, Math.min(0, -extent.y()), Math.max(0, height - extent.bottom()))};
    }

    public Edit move(PlacementSelection selection, int dx, int dy) {
        PlacementSelection whole = normalize(level, selection);
        Change change = new Change();
        for (ObjectSpawn object : objects(whole)) change.objects.put(object.layoutIndex(),
                factory.moveObjectSpawn(object, object.x() + dx, object.y() + dy));
        for (RingSpawn ring : rings(whole)) change.rings.put(ring.placementId(), factory.moveRingSpawn(ring, ring.x() + dx, ring.y() + dy));
        for (var entry : level.ringObjectPlacementMapping().entrySet()) if (entry.getValue().stream().anyMatch(ringIn(whole))) {
            ObjectSpawn backing = entry.getKey();
            change.objects.put(backing.layoutIndex(), factory.moveRingBackingObject(backing, backing.x() + dx, backing.y() + dy));
        }
        return new Edit(change.command(), whole);
    }

    /** Mirrors the layout around its own middle and turns every object in it. */
    public Edit flip(PlacementSelection selection, boolean horizontal) {
        PlacementSelection whole = normalize(level, selection);
        List<ObjectSpawn> objects = objects(whole);
        EditorPlacements.Box extent = extent(objects, rings(whole));
        Change change = new Change();
        if (extent == null) return new Edit(change.command(), whole);
        int mask = horizontal ? 1 : 2;
        for (ObjectSpawn object : objects) {
            boolean region = EditorPlacements.isRegion(object);
            int x = horizontal ? mirrored(object.x(), region ? object.authoredProperties().width() : 1, extent.x(), extent.right()) : object.x();
            int y = horizontal ? object.y() : mirrored(object.y(), region ? object.authoredProperties().height() : 1, extent.y(), extent.bottom());
            ObjectSpawn moved = factory.moveObjectSpawn(object, x, y);
            change.objects.put(object.layoutIndex(), region ? moved
                    : factory.withProperties(moved, moved.subtype(), moved.renderFlags() ^ mask, moved.respawnTracked()));
        }
        Set<Integer> grouped = new HashSet<>();
        for (var entry : level.ringObjectPlacementMapping().entrySet()) if (entry.getValue().stream().anyMatch(ringIn(whole))) {
            // The native record fixes a group's internal shape, so the group mirrors as one body.
            EditorPlacements.Box group = extent(List.of(), entry.getValue());
            int dx = horizontal ? mirrored(group.x(), group.width(), extent.x(), extent.right()) - group.x() : 0;
            int dy = horizontal ? 0 : mirrored(group.y(), group.height(), extent.y(), extent.bottom()) - group.y();
            ObjectSpawn backing = entry.getKey();
            change.objects.put(backing.layoutIndex(), factory.moveRingBackingObject(backing, backing.x() + dx, backing.y() + dy));
            for (RingSpawn ring : entry.getValue()) {
                grouped.add(ring.placementId());
                change.rings.put(ring.placementId(), factory.moveRingSpawn(ring, ring.x() + dx, ring.y() + dy));
            }
        }
        for (RingSpawn ring : rings(whole)) if (!grouped.contains(ring.placementId()))
            change.rings.put(ring.placementId(), factory.moveRingSpawn(ring,
                    horizontal ? mirrored(ring.x(), 1, extent.x(), extent.right()) : ring.x(),
                    horizontal ? ring.y() : mirrored(ring.y(), 1, extent.y(), extent.bottom())));
        return new Edit(change.command(), whole);
    }

    private static int mirrored(int position, int size, int low, int high) { return low + high - position - size; }

    public Edit delete(PlacementSelection selection) {
        PlacementSelection whole = normalize(level, selection);
        Change change = new Change();
        for (int id : whole.objects()) change.objects.put(id, null);
        for (int id : whole.rings()) change.rings.put(id, null);
        for (var entry : level.ringObjectPlacementMapping().entrySet())
            if (entry.getValue().stream().anyMatch(ringIn(whole))) change.objects.put(entry.getKey().layoutIndex(), null);
        return new Edit(change.command(), PlacementSelection.EMPTY);
    }

    /** Applies one change to every selected object; rings are left alone. */
    public Edit edit(PlacementSelection selection, UnaryOperator<ObjectSpawn> edit) {
        Change change = new Change();
        for (ObjectSpawn object : objects(selection)) {
            ObjectSpawn changed = edit.apply(object);
            if (!changed.equals(object)) change.objects.put(object.layoutIndex(), changed);
        }
        return new Edit(change.command(), selection);
    }

    /** Moves and resizes one region. */
    public Edit resize(ObjectSpawn region, EditorPlacements.Box box) {
        Change change = new Change();
        change.objects.put(region.layoutIndex(), reshaped(region, box));
        return new Edit(change.command(), PlacementSelection.ofObject(region.layoutIndex()));
    }

    private ObjectSpawn reshaped(ObjectSpawn region, EditorPlacements.Box box) {
        var properties = EditorPlacements.resized(region.authoredProperties(), box.width(), box.height());
        // The old size may not fit at the new corner, so the corner moves without it.
        ObjectSpawn moved = factory.moveObjectSpawn(EditorGizmoPlacements.withProperties(region, null), box.x(), box.y());
        return EditorGizmoPlacements.withProperties(moved, properties);
    }

    public Edit addRings(List<int[]> points) {
        Change change = new Change();
        Set<Integer> ids = new HashSet<>();
        for (int[] point : points) {
            RingSpawn ring = factory.createRingSpawn(point[0], point[1]);
            ObjectSpawn backing = factory.createRingBackingObject(ring);
            change.newRings.add(ring);
            ids.add(ring.placementId());
            if (backing != null) {
                change.newObjects.add(backing);
                change.newGroups.put(backing, List.of(ring));
            }
        }
        return new Edit(change.command(), new PlacementSelection(Set.of(), ids));
    }

    /**
     * Places a moved copy. A copied pair of warps links to itself under a new name; a single copied
     * warp completes an unfinished pair or starts a new one, so existing pairs are never broken.
     */
    public Edit place(Clip clip, int dx, int dy) {
        Change change = new Change();
        Map<Integer, ObjectSpawn> objects = new HashMap<>();
        Map<Integer, RingSpawn> rings = new HashMap<>();
        Set<Integer> objectIds = new HashSet<>(), ringIds = new HashSet<>();
        Map<String, String> links = copiedLinks(clip.objects());
        Set<Integer> backing = new HashSet<>();
        clip.groups().keySet().forEach(object -> backing.add(object.layoutIndex()));
        for (ObjectSpawn source : clip.objects()) {
            boolean ringBody = backing.contains(source.layoutIndex());
            if (source.objectKey() == null && !ringBody && !factory.canCreateObject(source.objectId()))
                throw new IllegalArgumentException(UiMessages.text("editor.canvas.error.cannot_copy_object"));
            int x = source.x() + dx, y = source.y() + dy;
            requireOnMap(x, y);
            ObjectSpawn created = source.objectKey() == null
                    ? factory.createObjectSpawn(x, y, source.objectId(), source.subtype(), source.renderFlags(), source.respawnTracked())
                    : factory.createKeyedObjectSpawn(x, y, source.objectKey(), source.subtype(), source.renderFlags(), source.respawnTracked());
            AuthoredObjectProperties properties = source.authoredProperties();
            if (properties instanceof AuthoredObjectProperties.Warp warp)
                properties = new AuthoredObjectProperties.Warp(warp.width(), warp.height(), links.get(warp.link()), warp.twoWay());
            created = new ObjectSpawn(created.x(), created.y(), created.objectId(), created.subtype(), created.renderFlags(),
                    created.respawnTracked(), source.rawFlags() | created.y(), created.layoutIndex(), created.ownerModId(),
                    created.objectKey(), properties);
            objects.put(source.layoutIndex(), created);
            change.newObjects.add(created);
            if (!ringBody) objectIds.add(created.layoutIndex());
        }
        for (RingSpawn source : clip.rings()) {
            requireOnMap(source.x() + dx, source.y() + dy);
            RingSpawn created = factory.createRingSpawn(source.x() + dx, source.y() + dy);
            rings.put(source.placementId(), created);
            ringIds.add(created.placementId());
            change.newRings.add(created);
        }
        Set<Integer> grouped = new HashSet<>();
        clip.groups().forEach((object, members) -> {
            members.forEach(ring -> grouped.add(ring.placementId()));
            change.newGroups.put(objects.get(object.layoutIndex()), members.stream().map(ring -> rings.get(ring.placementId())).toList());
        });
        // Loose rings from another level's table still need the object record this game stores them in.
        for (RingSpawn source : clip.rings()) if (!grouped.contains(source.placementId())) {
            ObjectSpawn body = factory.createRingBackingObject(rings.get(source.placementId()));
            if (body == null) continue;
            change.newObjects.add(body);
            change.newGroups.put(body, List.of(rings.get(source.placementId())));
        }
        return new Edit(change.command(), new PlacementSelection(objectIds, ringIds));
    }

    private Map<String, String> copiedLinks(List<ObjectSpawn> copied) {
        Map<String, Integer> existing = new HashMap<>(), counts = new LinkedHashMap<>();
        for (ObjectSpawn object : level.getObjects())
            if (object.authoredProperties() instanceof AuthoredObjectProperties.Warp warp) existing.merge(warp.link(), 1, Integer::sum);
        for (ObjectSpawn object : copied)
            if (object.authoredProperties() instanceof AuthoredObjectProperties.Warp warp) counts.merge(warp.link(), 1, Integer::sum);
        Map<String, String> links = new HashMap<>();
        for (var entry : counts.entrySet()) {
            if (existing.getOrDefault(entry.getKey(), 0) + entry.getValue() <= 2) {
                links.put(entry.getKey(), entry.getKey());
                continue;
            }
            int number = 1;
            while (existing.containsKey("warp-" + number) || counts.containsKey("warp-" + number)) number++;
            links.put(entry.getKey(), "warp-" + number);
            existing.put("warp-" + number, entry.getValue());
        }
        return links;
    }

    // ------------------------------------------------------------------ shared

    static EditorPlacements.Box extent(Collection<ObjectSpawn> objects, Collection<RingSpawn> rings) {
        int left = Integer.MAX_VALUE, top = Integer.MAX_VALUE, right = Integer.MIN_VALUE, bottom = Integer.MIN_VALUE;
        for (ObjectSpawn object : objects) {
            boolean region = EditorPlacements.isRegion(object);
            left = Math.min(left, object.x());
            top = Math.min(top, object.y());
            right = Math.max(right, object.x() + (region ? object.authoredProperties().width() : 1));
            bottom = Math.max(bottom, object.y() + (region ? object.authoredProperties().height() : 1));
        }
        for (RingSpawn ring : rings) {
            left = Math.min(left, ring.x());
            top = Math.min(top, ring.y());
            right = Math.max(right, ring.x() + 1);
            bottom = Math.max(bottom, ring.y() + 1);
        }
        return left == Integer.MAX_VALUE ? null : new EditorPlacements.Box(left, top, right - left, bottom - top);
    }

    public EditorPlacements.Box extent(PlacementSelection selection) { return extent(objects(selection), rings(selection)); }

    private int mapWidth() { return level.getMap().getWidth() * level.getBlockPixelSize(); }
    private int mapHeight() { return level.getMap().getHeight() * level.getBlockPixelSize(); }

    private void requireOnMap(int x, int y) {
        if (x < 0 || y < 0 || x >= mapWidth() || y >= mapHeight())
            throw new IllegalArgumentException(UiMessages.text("editor.canvas.error.outside_level"));
    }

    /** Collected replacements (null removes) and additions, turned into complete before and after states. */
    private final class Change {
        private final Map<Integer, ObjectSpawn> objects = new HashMap<>();
        private final Map<Integer, RingSpawn> rings = new HashMap<>();
        private final List<ObjectSpawn> newObjects = new ArrayList<>();
        private final List<RingSpawn> newRings = new ArrayList<>();
        private final Map<ObjectSpawn, List<RingSpawn>> newGroups = new LinkedHashMap<>();

        private EditorCommand command() {
            var before = level.snapshotObjectBackedRingState();
            var changed = new ArrayList<>(newObjects);
            objects.values().stream().filter(Objects::nonNull).forEach(changed::add);
            try { AuthoredGizmos.validateBounds(changed, mapWidth(), mapHeight()); }
            catch (IllegalArgumentException outside) { throw new IllegalArgumentException(UiMessages.text("editor.canvas.error.area_outside_level"), outside); }
            var groups = new LinkedHashMap<ObjectSpawn, List<RingSpawn>>();
            before.mapping().forEach((object, members) -> {
                ObjectSpawn body = objects.getOrDefault(object.layoutIndex(), object);
                if (body != null) groups.put(body, members.stream().map(ring -> rings.getOrDefault(ring.placementId(), ring)).toList());
            });
            groups.putAll(newGroups);
            return new PlacementCommand(level, before, new MutableLevel.ObjectBackedRingState(
                    merged(before.objects(), objects, newObjects, ObjectSpawn::layoutIndex, ObjectSpawn::x),
                    merged(before.rings(), rings, newRings, RingSpawn::placementId, RingSpawn::x),
                    java.util.Collections.unmodifiableMap(groups)));
        }

        /** Keeps native order: placements stay put in their 128-pixel column and join the end of a new one. */
        private static <T> List<T> merged(List<T> before, Map<Integer, T> changes, List<T> added,
                                          java.util.function.ToIntFunction<T> id, java.util.function.ToIntFunction<T> x) {
            List<T> result = new ArrayList<>(before.size() + added.size()), relocated = new ArrayList<>();
            for (T value : before) {
                int key = id.applyAsInt(value);
                if (!changes.containsKey(key)) { result.add(value); continue; }
                T changed = changes.get(key);
                if (changed == null) continue;
                if ((x.applyAsInt(changed) & 0xFF80) == (x.applyAsInt(value) & 0xFF80)) result.add(changed);
                else relocated.add(changed);
            }
            result.addAll(relocated);
            result.addAll(added);
            result.sort(Comparator.comparingInt(value -> x.applyAsInt(value) & 0xFF80));
            return List.copyOf(result);
        }
    }

    /** One history entry; a level changed behind its back is rejected before anything is written. */
    private record PlacementCommand(MutableLevel level, MutableLevel.ObjectBackedRingState before,
                                    MutableLevel.ObjectBackedRingState after) implements EditorCommand {
        @Override public void apply() { write(before, after); }
        @Override public void undo() { write(after, before); }

        private void write(MutableLevel.ObjectBackedRingState expected, MutableLevel.ObjectBackedRingState next) {
            if (!EditorPlacements.sameLayout(level.snapshotObjectBackedRingState(), expected))
                throw new IllegalStateException("Placements changed since this edit was made");
            level.restoreObjectBackedRingState(next);
        }
    }
}
