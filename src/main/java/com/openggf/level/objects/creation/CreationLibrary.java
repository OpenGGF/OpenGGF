package com.openggf.level.objects.creation;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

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
            tiles += creation.tiles();
        }
        var checked = new HashSet<String>();
        for (var sprite : creations) checkLinks(sprite, creations, new HashSet<>(), checked);
        if (tiles > MAX_TILES) throw new IllegalArgumentException("This level's creations use too many tiles");
    }

    public List<CreationDefinition> usersOf(String id) {
        return creations.stream().filter(s -> links(s).contains(id)).toList();
    }

    /** These sprites, each followed by whatever it throws, makes or leaves that is not in the list yet. */
    public List<CreationDefinition> withLinked(List<String> ids) {
        var found = new LinkedHashMap<String, CreationDefinition>();
        for (String id : ids) gather(id, found);
        return List.copyOf(found.values());
    }

    private void gather(String id, Map<String, CreationDefinition> found) {
        var sprite = find(id);
        if (sprite == null || found.putIfAbsent(id, sprite) != null) return;
        for (String link : links(sprite)) gather(link, found);
    }

    /** What a sprite throws or makes, and what it leaves behind; empty text for neither. */
    public static List<String> links(CreationDefinition sprite) {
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
    public CreationLibrary with(CreationDefinition creation) { return with(List.of(creation)); }

    /** The same for several at once, which may throw, make or leave one another in any order. */
    public CreationLibrary with(List<CreationDefinition> added) {
        var next = new LinkedHashMap<String, CreationDefinition>();
        for (var creation : creations) next.put(creation.id(), creation);
        for (var creation : added) next.put(creation.id(), creation);
        return new CreationLibrary(palettes, List.copyOf(next.values()));
    }

    public int tiles() { return creations.stream().mapToInt(CreationDefinition::tiles).sum(); }

    /** Takes a creation out. One that others still throw, make or leave has to be {@link #released} first. */
    public CreationLibrary without(String id) {
        return new CreationLibrary(palettes, creations.stream().filter(creation -> !creation.id().equals(id)).toList());
    }

    /** The same creations with none of them throwing, making or leaving this one any more. */
    public CreationLibrary released(String id) {
        return new CreationLibrary(palettes, creations.stream().map(creation -> relinked(creation, link -> link.equals(id) ? "" : link)).toList());
    }

    /** The same creation with other ids for what it throws, makes and leaves; empty text ends a link. */
    public static CreationDefinition relinked(CreationDefinition creation, UnaryOperator<String> ids) {
        var actions = creation.behaviour().actions();
        String target = actions.target().isEmpty() ? "" : ids.apply(actions.target());
        String result = actions.result().isEmpty() ? "" : ids.apply(actions.result());
        if (target.equals(actions.target()) && result.equals(actions.result())) return creation;
        return new CreationDefinition(creation.id(), creation.name(), creation.width(), creation.height(), creation.palette(), creation.frames(),
                creation.animations(), creation.hitbox(), creation.behaviour().withActions(new CreationBehaviour.Actions(actions.values(), target, result)));
    }

    public CreationLibrary withPalettes(List<CreationPalette> next) { return new CreationLibrary(next, creations); }

    /** The palette numbers that sprites are drawn in. */
    public BitSet usedPalettes() {
        var used = new BitSet();
        for (var creation : creations) used.set(creation.palette());
        return used;
    }

    /**
     * The palette number for these colours in {@code palettes}: where they already are, else in a new row, else in one
     * that is not {@code used}, which this updates. -1 when all are.
     */
    public static int takePalette(List<CreationPalette> palettes, BitSet used, CreationPalette colors) {
        int row = palettes.indexOf(colors);
        if (row < 0 && palettes.size() < MAX_PALETTES) {
            row = palettes.size();
            palettes.add(colors);
        } else if (row < 0) {
            row = 0;
            while (row < MAX_PALETTES && used.get(CreationDefinition.CUSTOM_PALETTE + row)) row++;
            if (row == MAX_PALETTES) return -1;
            palettes.set(row, colors);
        }
        used.set(CreationDefinition.CUSTOM_PALETTE + row);
        return CreationDefinition.CUSTOM_PALETTE + row;
    }

    /** An unused id based on {@code stem}, which must itself be a valid id. */
    public String freshId(String stem) { return freshId(stem, List.of()); }

    /** The same beside ids that are about to be used. */
    public String freshId(String stem, Collection<String> taken) {
        CreationDefinition.requireId(stem);
        if (find(stem) == null && !taken.contains(stem)) return stem;
        String base = stem.length() > 58 ? stem.substring(0, 58) : stem;
        for (int n = 2; ; n++) {
            String id = base + "-" + n;
            if (find(id) == null && !taken.contains(id)) return id;
        }
    }
}
