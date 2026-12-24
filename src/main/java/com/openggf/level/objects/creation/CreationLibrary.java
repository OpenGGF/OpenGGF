package com.openggf.level.objects.creation;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/** Every custom sprite and private palette one level owns. Immutable; edits return a new library. */
public record CreationLibrary(List<CreationPalette> palettes, List<CreationDefinition> creations) {
    /** Two private banks of four rows beside the level's own palette lines. */
    public static final int MAX_PALETTES = 8;
    public static final int MAX_CREATIONS = 64;
    /** Total 8x8 tiles across all frames, before duplicate tiles are shared. */
    public static final int MAX_TILES = 8192;
    public static final CreationLibrary EMPTY = new CreationLibrary(List.of(), List.of());

    public CreationLibrary {
        palettes = List.copyOf(palettes);
        creations = List.copyOf(creations);
        if (palettes.size() > MAX_PALETTES) throw new IllegalArgumentException("A level has at most 8 creation palettes");
        if (creations.size() > MAX_CREATIONS) throw new IllegalArgumentException("A level has at most 64 creations");
        var ids = new HashSet<String>();
        int tiles = 0;
        for (CreationDefinition creation : creations) {
            if (!ids.add(creation.id())) throw new IllegalArgumentException("Duplicate creation id: " + creation.id());
            if (creation.usesCustomPalette() && creation.palette() - CreationDefinition.CUSTOM_PALETTE >= palettes.size())
                throw new IllegalArgumentException("Creation uses a missing palette: " + creation.id());
            tiles += creation.frames().size() * (creation.width() / 8) * (creation.height() / 8);
        }
        if (tiles > MAX_TILES) throw new IllegalArgumentException("This level's creations use too many tiles");
    }

    public boolean isEmpty() { return palettes.isEmpty() && creations.isEmpty(); }

    /** The creation with this id, or null. */
    public CreationDefinition find(String id) {
        for (int i = 0; i < creations.size(); i++) {
            var sprite = creations.get(i);
            if (sprite.id().equals(id)) return sprite;
        }
        return null;
    }

    /** Adds a creation, or replaces the one with its id in place. */
    public CreationLibrary with(CreationDefinition creation) {
        var next = new ArrayList<>(creations);
        for (int i = 0; i < next.size(); i++) if (next.get(i).id().equals(creation.id())) {
            next.set(i, creation);
            return new CreationLibrary(palettes, next);
        }
        next.add(creation);
        return new CreationLibrary(palettes, next);
    }

    public CreationLibrary without(String id) {
        return new CreationLibrary(palettes, creations.stream().filter(creation -> !creation.id().equals(id)).toList());
    }

    public CreationLibrary withPalettes(List<CreationPalette> next) { return new CreationLibrary(next, creations); }

    /** An unused id based on {@code stem}, which must itself be a valid id. */
    public String freshId(String stem) {
        CreationDefinition.requireId(stem);
        if (find(stem) == null) return stem;
        String base = stem.length() > 58 ? stem.substring(0, 58) : stem;
        for (int n = 2; ; n++) if (find(base + "-" + n) == null) return base + "-" + n;
    }
}
