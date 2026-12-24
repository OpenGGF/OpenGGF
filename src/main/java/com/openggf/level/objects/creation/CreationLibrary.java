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
        var checked = new HashSet<String>();
        for (var sprite : creations) checkLinks(sprite, creations, new HashSet<>(), checked);
        if (tiles > MAX_TILES) throw new IllegalArgumentException("This level's creations use too many tiles");
    }

    public List<CreationDefinition> usersOf(String id) {
        return creations.stream().filter(s -> links(s).contains(id)).toList();
    }

    private static List<String> links(CreationDefinition sprite) {
        var a = sprite.behaviour().actions();
        return List.of(a.target(), a.result());
    }

    private static void checkLinks(CreationDefinition sprite, List<CreationDefinition> all, HashSet<String> path, HashSet<String> checked) {
        if (checked.contains(sprite.id())) return;
        if (!path.add(sprite.id())) throw new IllegalArgumentException("Circular sprite reference: " + sprite.id());
        for (String id : links(sprite)) if (!id.isEmpty()) {
            var child = all.stream().filter(s -> s.id().equals(id)).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Missing sprite: " + id));
            checkLinks(child, all, path, checked);
        }
        path.remove(sprite.id());
        checked.add(sprite.id());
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

    /** Takes a creation out. One that others still throw, make or leave has to be {@link #released} first. */
    public CreationLibrary without(String id) {
        return new CreationLibrary(palettes, creations.stream().filter(creation -> !creation.id().equals(id)).toList());
    }

    /** The same creations with none of them throwing, making or leaving this one any more. */
    public CreationLibrary released(String id) {
        return new CreationLibrary(palettes, creations.stream().map(creation -> links(creation).contains(id) ? unlinked(creation, id) : creation).toList());
    }

    private static CreationDefinition unlinked(CreationDefinition creation, String id) {
        var actions = creation.behaviour().actions();
        return new CreationDefinition(creation.id(), creation.name(), creation.width(), creation.height(), creation.palette(), creation.frames(),
                creation.animations(), creation.hitbox(), creation.behaviour().withActions(new CreationBehaviour.Actions(actions.values(),
                        actions.target().equals(id) ? "" : actions.target(), actions.result().equals(id) ? "" : actions.result())));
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
