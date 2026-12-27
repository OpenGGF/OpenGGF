package com.openggf.editor.stamp;

import com.openggf.editor.selection.PlacementSelection;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * What a creator keeps beside the level: named stamps, favourites and what was used last in the library, and which
 * placed things are locked. Library objects are named by {@link com.openggf.editor.EditorStockObjectPalette.Entry#id()},
 * blocks by number and locked things by their placement in the level.
 */
public record ProjectShelf(List<Stamp> stamps, List<String> favouriteObjects, List<String> recentObjects,
                           List<Integer> favouriteBlocks, List<Integer> recentBlocks, PlacementSelection locked) {
    public static final int MAX_STAMPS = 128, MAX_FAVOURITES = 256, MAX_RECENT = 24;
    public static final ProjectShelf EMPTY = new ProjectShelf(List.of(), List.of(), List.of(), List.of(), List.of(), PlacementSelection.EMPTY);

    public ProjectShelf {
        stamps = List.copyOf(stamps);
        favouriteObjects = distinct(favouriteObjects, MAX_FAVOURITES);
        recentObjects = distinct(recentObjects, MAX_RECENT);
        favouriteBlocks = distinct(favouriteBlocks, MAX_FAVOURITES);
        recentBlocks = distinct(recentBlocks, MAX_RECENT);
        Objects.requireNonNull(locked, "locked");
        if (stamps.size() > MAX_STAMPS) throw new IllegalArgumentException("Too many stamps");
        if (stamps.stream().map(stamp -> stamp.name().toLowerCase(java.util.Locale.ROOT)).distinct().count() != stamps.size())
            throw new IllegalArgumentException("Two stamps share a name");
    }

    private static <T> List<T> distinct(List<T> source, int limit) {
        var copy = List.copyOf(source);
        if (copy.size() > limit || copy.stream().distinct().count() != copy.size()) throw new IllegalArgumentException("Library list repeats or is too long");
        return copy;
    }

    public Stamp stamp(String name) {
        for (Stamp stamp : stamps) if (stamp.name().equalsIgnoreCase(name.strip())) return stamp;
        return null;
    }

    public ProjectShelf withStamps(List<Stamp> next) {
        return new ProjectShelf(next, favouriteObjects, recentObjects, favouriteBlocks, recentBlocks, locked);
    }

    public ProjectShelf withLocked(PlacementSelection next) {
        return next.equals(locked) ? this : new ProjectShelf(stamps, favouriteObjects, recentObjects, favouriteBlocks, recentBlocks, next);
    }

    public ProjectShelf withStamp(Stamp stamp) {
        var next = new ArrayList<>(stamps);
        next.add(Objects.requireNonNull(stamp));
        return withStamps(next);
    }

    /** {@code replacement} null removes the stamp. */
    public ProjectShelf replacing(Stamp stamp, Stamp replacement) {
        var next = new ArrayList<>(stamps);
        int index = next.indexOf(stamp);
        if (index < 0) throw new IllegalArgumentException("Stamp is not on this shelf");
        if (replacement == null) next.remove(index);
        else next.set(index, replacement);
        return withStamps(next);
    }

    public ProjectShelf togglingObject(String id) {
        return new ProjectShelf(stamps, toggled(favouriteObjects, id), recentObjects, favouriteBlocks, recentBlocks, locked);
    }

    public ProjectShelf togglingBlock(int block) {
        return new ProjectShelf(stamps, favouriteObjects, recentObjects, toggled(favouriteBlocks, block), recentBlocks, locked);
    }

    public ProjectShelf usedObject(String id) {
        return !recentObjects.isEmpty() && recentObjects.getFirst().equals(id) ? this
                : new ProjectShelf(stamps, favouriteObjects, first(recentObjects, id), favouriteBlocks, recentBlocks, locked);
    }

    public ProjectShelf usedBlock(int block) {
        return !recentBlocks.isEmpty() && recentBlocks.getFirst() == block ? this
                : new ProjectShelf(stamps, favouriteObjects, recentObjects, favouriteBlocks, first(recentBlocks, block), locked);
    }

    /** Whether saving would keep the same choices; what was used last is not worth a warning on closing. */
    public boolean sameChoices(ProjectShelf other) {
        return other != null && stamps.equals(other.stamps) && favouriteObjects.equals(other.favouriteObjects)
                && favouriteBlocks.equals(other.favouriteBlocks) && locked.equals(other.locked);
    }

    private static <T> List<T> toggled(List<T> source, T value) {
        var next = new ArrayList<>(source);
        if (!next.remove(value)) {
            if (next.size() == MAX_FAVOURITES) next.removeFirst();
            next.add(value);
        }
        return next;
    }

    private static <T> List<T> first(List<T> source, T value) {
        var next = new ArrayList<T>(source.size() + 1);
        next.add(value);
        for (T old : source) if (!old.equals(value) && next.size() < MAX_RECENT) next.add(old);
        return next;
    }
}
