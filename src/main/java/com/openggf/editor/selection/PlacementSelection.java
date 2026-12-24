package com.openggf.editor.selection;

import java.util.HashSet;
import java.util.Set;

/** Selected placements by stable identity: object placement IDs and ring placement IDs. */
public record PlacementSelection(Set<Integer> objects, Set<Integer> rings) {
    public static final PlacementSelection EMPTY = new PlacementSelection(Set.of(), Set.of());

    public PlacementSelection {
        objects = Set.copyOf(objects);
        rings = Set.copyOf(rings);
    }

    public static PlacementSelection ofObject(int id) { return new PlacementSelection(Set.of(id), Set.of()); }
    public static PlacementSelection ofRing(int id) { return new PlacementSelection(Set.of(), Set.of(id)); }

    public boolean isEmpty() { return objects.isEmpty() && rings.isEmpty(); }
    public int size() { return objects.size() + rings.size(); }

    public boolean containsAll(PlacementSelection other) {
        return objects.containsAll(other.objects) && rings.containsAll(other.rings);
    }

    public PlacementSelection plus(PlacementSelection other) {
        Set<Integer> o = new HashSet<>(objects), r = new HashSet<>(rings);
        o.addAll(other.objects);
        r.addAll(other.rings);
        return new PlacementSelection(o, r);
    }

    public PlacementSelection minus(PlacementSelection other) {
        Set<Integer> o = new HashSet<>(objects), r = new HashSet<>(rings);
        o.removeAll(other.objects);
        r.removeAll(other.rings);
        return new PlacementSelection(o, r);
    }

    /** Adds {@code other}, or takes it away when all of it is already selected. */
    public PlacementSelection toggled(PlacementSelection other) { return containsAll(other) ? minus(other) : plus(other); }
}
