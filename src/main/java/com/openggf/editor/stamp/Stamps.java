package com.openggf.editor.stamp;

import com.openggf.editor.selection.EditorPlacementOperations.Clip;
import com.openggf.editor.selection.EditorRegionOperations;
import com.openggf.editor.share.SpriteFile;
import com.openggf.i18n.UiMessages;
import com.openggf.level.Chunk;
import com.openggf.level.Level;
import com.openggf.level.MutableLevel;
import com.openggf.level.PatternDesc;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.authored.AuthoredObjectProperties;
import com.openggf.level.objects.creation.CreationLibrary;
import com.openggf.platform.HexBytes;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/** Turns copied pieces of a level into stamps and back; paste then treats both alike. */
public final class Stamps {
    private Stamps() { }

    public static Stamp of(String name, Clip clip, CreationLibrary sprites) {
        requireRoom(clip.objects().size() + clip.rings().size());
        return new Stamp(name, null, List.of(), Map.of(), Map.of(), null, clip.objects(), clip.rings(), clip.groups(), drawings(clip.objects(), sprites));
    }

    public static Stamp of(String name, EditorRegionOperations.Clipboard copied, CreationLibrary sprites) {
        var area = copied.rectangle();
        if (area.width() > Stamp.MAX_SIDE || area.height() > Stamp.MAX_SIDE)
            throw new IllegalStateException(UiMessages.text("editor.canvas.error.stamp_too_large", Map.of("limit", Stamp.MAX_SIDE)));
        requireRoom(copied.objects().size() + copied.rings().size());
        var chunks = lists(copied.chunkStates());
        return new Stamp(name, area, copied.blocks(), lists(copied.blockStates()), chunks, artwork(copied.library(), chunks.values()),
                copied.objects(), copied.rings(), copied.groups(), drawings(copied.objects(), sprites));
    }

    private static CreationLibrary drawings(List<ObjectSpawn> objects, CreationLibrary sprites) {
        var ids = objects.stream().map(ObjectSpawn::authoredProperties).filter(AuthoredObjectProperties.Creation.class::isInstance)
                .map(placed -> ((AuthoredObjectProperties.Creation) placed).creationId()).distinct().toList();
        return ids.isEmpty() ? CreationLibrary.EMPTY : SpriteFile.extract(sprites, ids, "", "").library();
    }

    /** {@code project} with the drawings a stamp needs and it lacks; refuses when there is no room for them. */
    public static CreationLibrary withDrawings(Stamp stamp, CreationLibrary project) {
        var missing = stamp.missingFrom(project);
        if (missing.isEmpty()) return project;
        try { return SpriteFile.mergeInto(project, missing).library(); }
        catch (IOException full) {
            throw new IllegalStateException(UiMessages.text("editor.canvas.error.stamp_sprites_full", Map.of("name", stamp.name())), full);
        }
    }

    private static void requireRoom(int placements) {
        if (placements > Stamp.MAX_PLACEMENTS)
            throw new IllegalStateException(UiMessages.text("editor.canvas.error.stamp_too_many", Map.of("limit", Stamp.MAX_PLACEMENTS)));
    }

    /** The placements of a stamp without terrain, ready to hang from the cursor. */
    public static Clip clip(Stamp stamp) { return new Clip(stamp.objects(), stamp.rings(), stamp.groups()); }

    /** A terrain stamp as a clipboard of {@code level}; refuses when the tiles it draws are no longer the same. */
    public static EditorRegionOperations.Clipboard clipboard(Stamp stamp, MutableLevel level, EditorRegionOperations operations) {
        for (var state : stamp.chunkStates().values()) for (int i = 0; i < Chunk.PATTERNS_PER_CHUNK; i++)
            if (new PatternDesc(state.get(i)).getPatternIndex() >= level.getPatternCount()) throw changedArt(stamp);
        if (!artwork(level, stamp.chunkStates().values()).equals(stamp.artwork())) throw changedArt(stamp);
        try {
            return operations.clipboard(stamp.area(), stamp.blocks(), arrays(stamp.blockStates()), arrays(stamp.chunkStates()),
                    stamp.objects(), stamp.rings(), stamp.groups());
        } catch (IndexOutOfBoundsException | IllegalArgumentException different) {
            throw changedArt(stamp);
        }
    }

    private static IllegalStateException changedArt(Stamp stamp) {
        return new IllegalStateException(UiMessages.text("editor.canvas.error.stamp_art_changed", Map.of("name", stamp.name())));
    }

    /** Fingerprint of the tiles a set of chunks draws, by tile number and pixels. */
    static String artwork(Level level, Collection<List<Integer>> chunks) {
        var used = new TreeSet<Integer>();
        for (var state : chunks) for (int i = 0; i < Chunk.PATTERNS_PER_CHUNK; i++) used.add(new PatternDesc(state.get(i)).getPatternIndex());
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            for (int index : used) {
                digest.update((byte) (index >> 8));
                digest.update((byte) index);
                if (index >= level.getPatternCount()) continue;
                var pattern = level.getPattern(index);
                for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) digest.update(pattern.getPixel(x, y));
            }
            return HexBytes.format(digest.digest());
        } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }

    private static Map<Integer, List<Integer>> lists(Map<Integer, int[]> states) {
        var copy = new LinkedHashMap<Integer, List<Integer>>();
        states.forEach((index, state) -> copy.put(index, java.util.Arrays.stream(state).boxed().toList()));
        return copy;
    }

    private static Map<Integer, int[]> arrays(Map<Integer, List<Integer>> states) {
        var copy = new LinkedHashMap<Integer, int[]>();
        states.forEach((index, state) -> copy.put(index, state.stream().mapToInt(Integer::intValue).toArray()));
        return copy;
    }
}
