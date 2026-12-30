package com.openggf.editor.stamp;

import com.openggf.editor.selection.CellRectangle;
import com.openggf.level.Chunk;
import com.openggf.level.PatternDesc;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.authored.AuthoredObjectProperties;
import com.openggf.level.objects.creation.CreationLibrary;
import com.openggf.level.rings.RingSpawn;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * A piece of a level kept to be placed again: terrain blocks with the definitions they were made
 * of, objects and rings. Everything stays at the coordinates it was copied from. {@code area} is
 * null when the stamp holds placements only, and so are the terrain lists empty.
 *
 * @param blocks block numbers of {@code area}, row by row
 * @param blockStates what each of those numbers meant when the stamp was saved
 * @param chunkStates the same for the chunks inside the blocks
 * @param artwork a fingerprint of each tile the chunks draw, by tile number
 * @param groups rings that belong to one native object, by that object
 * @param sprites the drawings of the creator's own sprites among the objects, as they were when the
 *                stamp was saved; used once the project no longer has them
 */
public record Stamp(String name, CellRectangle area, List<Integer> blocks, Map<Integer, List<Integer>> blockStates,
                    Map<Integer, List<Integer>> chunkStates, Map<Integer, String> artwork, List<ObjectSpawn> objects, List<RingSpawn> rings,
                    Map<ObjectSpawn, List<RingSpawn>> groups, CreationLibrary sprites) {
    public static final int MAX_NAME = 32, MAX_SIDE = 16, MAX_PLACEMENTS = 512;

    public Stamp {
        name = Objects.requireNonNull(name, "name").strip();
        if (name.isEmpty() || name.length() > MAX_NAME) throw new IllegalArgumentException("Stamp name length");
        blocks = List.copyOf(blocks);
        blockStates = frozen(blockStates);
        chunkStates = frozen(chunkStates);
        artwork = Collections.unmodifiableMap(new LinkedHashMap<>(artwork));
        objects = List.copyOf(objects);
        rings = List.copyOf(rings);
        groups = frozen(groups);
        for (ObjectSpawn object : objects) if (object.authoredProperties() instanceof AuthoredObjectProperties.Creation placed
                && sprites.find(placed.creationId()) == null) throw new IllegalArgumentException("Stamp sprite has no drawing: " + placed.creationId());
        if (objects.size() + rings.size() > MAX_PLACEMENTS) throw new IllegalArgumentException("Stamp has too many placements");
        if (area == null) {
            if (!blocks.isEmpty() || !blockStates.isEmpty() || !chunkStates.isEmpty() || !artwork.isEmpty() || objects.isEmpty() && rings.isEmpty())
                throw new IllegalArgumentException("Stamp without an area holds placements only");
        } else {
            if (area.width() > MAX_SIDE || area.height() > MAX_SIDE) throw new IllegalArgumentException("Stamp area is too large");
            if (blocks.size() != area.width() * area.height() || !blockStates.keySet().equals(Set.copyOf(blocks)))
                throw new IllegalArgumentException("Stamp terrain does not match its area");
            // Tiles of a chunk, then its shape on each of the two tracks; a block is a square of chunks.
            for (var state : chunkStates.values()) if (state.size() != Chunk.PATTERNS_PER_CHUNK + 2)
                throw new IllegalArgumentException("Stamp chunk is incomplete");
            for (var state : blockStates.values()) {
                int side = (int) Math.sqrt(state.size());
                if (side == 0 || side * side != state.size()) throw new IllegalArgumentException("Stamp block is incomplete");
            }
            if (!artwork.keySet().equals(tiles(chunkStates.values()))) throw new IllegalArgumentException("Stamp tiles do not match its terrain");
        }
        var grouped = new HashSet<RingSpawn>();
        for (var group : groups.entrySet()) {
            if (!objects.contains(group.getKey()) || !rings.containsAll(group.getValue()))
                throw new IllegalArgumentException("Stamp ring group is incomplete");
            for (RingSpawn ring : group.getValue()) if (!grouped.add(ring)) throw new IllegalArgumentException("Stamp ring belongs to two groups");
        }
    }

    /** The numbers of the tiles that chunks draw. */
    static Set<Integer> tiles(Collection<List<Integer>> chunks) {
        var used = new TreeSet<Integer>();
        for (var state : chunks) for (int i = 0; i < Chunk.PATTERNS_PER_CHUNK; i++) used.add(new PatternDesc(state.get(i)).getPatternIndex());
        return used;
    }

    private static <K, V> Map<K, List<V>> frozen(Map<K, List<V>> source) {
        var copy = new LinkedHashMap<K, List<V>>();
        source.forEach((key, value) -> copy.put(Objects.requireNonNull(key), List.copyOf(value)));
        return Collections.unmodifiableMap(copy);
    }

    public Stamp bindGamePoses(com.openggf.game.GamePoses source) throws com.openggf.game.GamePoses.Unavailable {
        var bound = source.bind(sprites);
        return bound == sprites ? this : new Stamp(name, area, blocks, blockStates, chunkStates, artwork,
                objects, rings, groups, bound);
    }

    public Stamp named(String newName) {
        return new Stamp(newName, area, blocks, blockStates, chunkStates, artwork, objects, rings, groups, sprites);
    }

    /** Pictures are looked up by stamp every frame; its name tells stamps apart without reading all the terrain. */
    @Override public int hashCode() { return name.hashCode(); }

    /** The drawings it needs that {@code library} lacks; empty when there are none. */
    public CreationLibrary missingFrom(CreationLibrary library) {
        var missing = sprites.creations().stream().filter(sprite -> library.find(sprite.id()) == null).toList();
        return missing.isEmpty() ? CreationLibrary.EMPTY : new CreationLibrary(sprites.palettes(), missing);
    }

    /** Things placed besides terrain; a native ring row counts as its rings. */
    public int placements() { return objects.size() + rings.size() - groups.size(); }

    /** Objects a player would see, without the hidden records behind ring rows. */
    public List<ObjectSpawn> visibleObjects() {
        if (groups.isEmpty()) return objects;
        var visible = new ArrayList<>(objects);
        visible.removeAll(groups.keySet());
        return visible;
    }
}
