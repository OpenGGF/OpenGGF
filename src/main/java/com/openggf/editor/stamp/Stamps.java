package com.openggf.editor.stamp;

import com.openggf.editor.selection.EditorPlacementOperations.Clip;
import com.openggf.editor.selection.EditorRegionOperations;
import com.openggf.editor.share.SpriteFile;
import com.openggf.i18n.UiMessages;
import com.openggf.level.Chunk;
import com.openggf.level.Level;
import com.openggf.level.MutableLevel;
import com.openggf.level.Pattern;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.authored.AuthoredObjectProperties;
import com.openggf.level.objects.creation.CreationLibrary;
import com.openggf.platform.HexBytes;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Turns copied pieces of a level into stamps and back; paste then treats both alike. */
public final class Stamps {
    private Stamps() { }

    public static Stamp of(String name, Clip clip, CreationLibrary sprites) {
        requireRoom(clip.objects().size() + clip.rings().size());
        return new Stamp(name, null, List.of(), Map.of(), Map.of(), Map.of(), clip.objects(), clip.rings(), clip.groups(), drawings(clip.objects(), sprites));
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

    /**
     * A terrain stamp as a clipboard of {@code level}. A piece the level still has under its number,
     * made of the same tiles, comes as it looks now, so a change made everywhere reaches stamps too.
     * Any other piece comes as it was saved, which needs its tiles to look as they did.
     */
    public static EditorRegionOperations.Clipboard clipboard(Stamp stamp, MutableLevel level, EditorRegionOperations operations) {
        var chunks = new LinkedHashMap<Integer, int[]>();
        stamp.chunkStates().forEach((index, saved) -> {
            int[] now = index < level.getChunkCount() ? level.getChunk(index).saveState() : null;
            boolean same = sameParts(saved, now, Chunk.PATTERNS_PER_CHUNK, TILE);
            if (!same && !hasTiles(level, stamp, saved)) throw lostTiles(stamp);
            chunks.put(index, same ? now : array(saved));
        });
        var blocks = new LinkedHashMap<Integer, int[]>();
        stamp.blockStates().forEach((index, saved) -> {
            int[] now = index < level.getBlockCount() ? level.getBlock(index).saveState() : null;
            blocks.put(index, sameParts(saved, now, saved.size(), TURNED_CHUNK) ? now : array(saved));
        });
        try {
            return operations.clipboard(stamp.area(), stamp.blocks(), blocks, chunks, stamp.objects(), stamp.rings(), stamp.groups());
        } catch (IndexOutOfBoundsException | IllegalArgumentException different) {
            throw lostTiles(stamp);
        }
    }

    /** Whether {@link #clipboard} has all it needs from a level. */
    static boolean drawable(Stamp stamp, Level level) {
        for (var chunk : stamp.chunkStates().entrySet()) {
            int[] now = chunk.getKey() < level.getChunkCount() ? level.getChunk(chunk.getKey()).saveState() : null;
            if (!sameParts(chunk.getValue(), now, Chunk.PATTERNS_PER_CHUNK, TILE) && !hasTiles(level, stamp, chunk.getValue())) return false;
        }
        return true;
    }

    private static boolean hasTiles(Level level, Stamp stamp, List<Integer> chunk) {
        for (int tile : Stamp.tiles(List.of(chunk)))
            if (tile >= level.getPatternCount() || !fingerprint(level, tile).equals(stamp.artwork().get(tile))) return false;
        return true;
    }

    /** The bits of a chunk's word that name a tile, and of a block's word that name a chunk and how it is turned. */
    private static final int TILE = 0x7FF, TURNED_CHUNK = 0xFFF;

    private static boolean sameParts(List<Integer> saved, int[] now, int parts, int mask) {
        if (now == null || now.length != saved.size()) return false;
        for (int i = 0; i < parts; i++) if (((saved.get(i) ^ now[i]) & mask) != 0) return false;
        return true;
    }

    private static IllegalStateException lostTiles(Stamp stamp) {
        return new IllegalStateException(UiMessages.text("editor.canvas.error.stamp_tiles_gone", Map.of("name", stamp.name())));
    }

    /** What each tile of a set of chunks looks like, without keeping the pictures themselves. */
    static Map<Integer, String> artwork(Level level, Collection<List<Integer>> chunks) {
        var pictures = new LinkedHashMap<Integer, String>();
        for (int tile : Stamp.tiles(chunks)) pictures.put(tile, tile < level.getPatternCount() ? fingerprint(level, tile) : "");
        return pictures;
    }

    private static String fingerprint(Level level, int tile) {
        byte[] pixels = new byte[Pattern.PATTERN_SIZE_IN_MEM];
        level.getPattern(tile).copyInto(pixels, 0);
        try {
            return HexBytes.format(Arrays.copyOf(MessageDigest.getInstance("SHA-256").digest(pixels), 8));
        } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }

    private static Map<Integer, List<Integer>> lists(Map<Integer, int[]> states) {
        var copy = new LinkedHashMap<Integer, List<Integer>>();
        states.forEach((index, state) -> copy.put(index, Arrays.stream(state).boxed().toList()));
        return copy;
    }

    private static int[] array(List<Integer> state) { return state.stream().mapToInt(Integer::intValue).toArray(); }
}
