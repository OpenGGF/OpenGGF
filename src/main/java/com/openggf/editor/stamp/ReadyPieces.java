package com.openggf.editor.stamp;

import com.openggf.editor.EditorStockObjectPalette;
import com.openggf.editor.selection.CellRectangle;
import com.openggf.editor.welcome.EditorStarterTemplates;
import com.openggf.game.GameModule;
import com.openggf.game.internal.ReadyMadePieces.Kind;
import com.openggf.game.internal.ReadyMadePieces.Place;
import com.openggf.game.modzone.ModZoneStockObjects;
import com.openggf.i18n.UiMessages;
import com.openggf.level.Chunk;
import com.openggf.level.Level;
import com.openggf.level.PatternDesc;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RingObjectPlacementMapping;
import com.openggf.level.objects.creation.CreationLibrary;
import com.openggf.level.rings.RingSpawn;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.IntPredicate;
import java.util.function.Predicate;

/**
 * Good pieces of the game's own acts, cut out while a project is being opened and placed like any
 * stamp. They are read from the ROM every time and are never saved.
 */
public final class ReadyPieces {
    public static final ReadyPieces NONE = new ReadyPieces(List.of());
    /** The bits of a block's cell that say which chunk it shows. */
    private static final int CHUNK = 0x3FF;

    /** One piece, the act it stands in and the solid shapes it was made with. */
    private record Piece(Kind kind, int number, int act, Stamp stamp, int solids) { }

    private final List<Piece> pieces;
    /** The same pieces under the names of the language in use; pictures are kept by stamp, so these stay the same objects. */
    private List<Stamp> named = List.of();
    private long language = -1;

    private ReadyPieces(List<Piece> pieces) { this.pieces = List.copyOf(pieces); }

    /** Collects pieces act by act, so that no act has to stay loaded. */
    public static final class Collector {
        private final Map<Place, Piece> found = new LinkedHashMap<>();
        private final Map<Kind, Integer> numbers = new EnumMap<>(Kind.class);
        private final GameModule module;
        private final int zone;

        public Collector(GameModule module, int zone, Collection<Place> wanted) {
            this.module = module;
            this.zone = zone;
            for (Place place : wanted) found.put(place, new Piece(place.kind(), numbers.merge(place.kind(), 1, Integer::sum), place.act(), null, 0));
        }

        /** Reads the pieces of one act. Enemies are left out, because where they are is up to the creator, and so is what only works or shows in its own stage. */
        public void read(int act, Level level) {
            var registry = module.createObjectRegistry();
            var family = EditorStarterTemplates.objectFamily(module.getGameId(), level);
            var limits = ModZoneStockObjects.of(module);
            Predicate<ObjectSpawn> leftOut = object -> EditorStockObjectPalette.isEnemy(registry, object.objectId(), zone, act)
                    || !limits.runsOutsideItsStage(family, object.objectId()) || !limits.isDrawnOutsideItsStage(family, object);
            found.replaceAll((place, piece) -> {
                Stamp stamp = place.act() == act ? cut(level, place, leftOut) : null;
                return stamp == null ? piece : new Piece(piece.kind(), piece.number(), act, stamp, solids(level, stamp));
            });
        }

        public ReadyPieces pieces() { return new ReadyPieces(found.values().stream().filter(piece -> piece.stamp() != null).toList()); }
    }

    /** What can be placed in {@code level} just as it is in the game: the same art, the same solid shapes, no unknown objects. */
    public List<Stamp> fitting(Level level, IntPredicate creates) {
        var names = names();
        var fitting = new ArrayList<Stamp>();
        for (int i = 0; i < names.size(); i++) if (fits(pieces.get(i), level, creates)) fitting.add(names.get(i));
        return fitting;
    }

    /** The act a piece comes from, counted from 1; 0 for a stamp of the creator's own. */
    public int act(Stamp stamp) {
        for (int i = 0; i < named.size(); i++) if (named.get(i) == stamp) return pieces.get(i).act() + 1;
        return 0;
    }

    private List<Stamp> names() {
        if (language != UiMessages.revision()) {
            language = UiMessages.revision();
            var names = new ArrayList<Stamp>();
            for (Piece piece : pieces) {
                boolean alone = pieces.stream().filter(other -> other.kind() == piece.kind()).count() == 1;
                String name = name(piece.kind());
                if (!alone) name = UiMessages.text("editor.ground.piece.numbered", Map.of("name", name, "number", piece.number()));
                names.add(piece.stamp().named(shortened(name)));
            }
            named = List.copyOf(names);
        }
        return named;
    }

    private static String shortened(String name) {
        return name.length() <= Stamp.MAX_NAME ? name : name.substring(0, name.offsetByCodePoints(0, name.codePointCount(0, Stamp.MAX_NAME))).strip();
    }

    private static String name(Kind kind) {
        return switch (kind) {
            case LOOP -> UiMessages.text("editor.ground.piece.loop");
            case HILL -> UiMessages.text("editor.ground.piece.hill");
            case SLOPE -> UiMessages.text("editor.ground.piece.slope");
            case DIP -> UiMessages.text("editor.ground.piece.dip");
            case RAMP -> UiMessages.text("editor.ground.piece.ramp");
            case LEDGE -> UiMessages.text("editor.ground.piece.ledge");
            case ISLAND -> UiMessages.text("editor.ground.piece.island");
            case BRIDGE -> UiMessages.text("editor.ground.piece.bridge");
            case PLATFORMS -> UiMessages.text("editor.ground.piece.platforms");
            case WATERFALL -> UiMessages.text("editor.ground.piece.waterfall");
            case TUNNEL -> UiMessages.text("editor.ground.piece.tunnel");
            case CORKSCREW -> UiMessages.text("editor.ground.piece.corkscrew");
            case DRUM -> UiMessages.text("editor.ground.piece.drum");
            case TEMPLE -> UiMessages.text("editor.ground.piece.temple");
            case RINGS -> UiMessages.text("editor.ground.piece.rings");
        };
    }

    // ------------------------------------------------------------------ fitting

    private static boolean fits(Piece piece, Level level, IntPredicate creates) {
        Stamp stamp = piece.stamp();
        for (ObjectSpawn object : stamp.objects())
            if (!stamp.groups().containsKey(object) && !creates.test(object.objectId())) return false;
        int side = level.getChunksPerBlockSide();
        for (var block : stamp.blockStates().values()) if (block.size() != side * side) return false;
        if (stamp.blockStates().size() > level.getBlockCount() || stamp.chunkStates().size() > level.getChunkCount()) return false;
        for (var chunk : stamp.chunkStates().values()) {
            for (int i = 0; i < Chunk.PATTERNS_PER_CHUNK; i++) {
                var tile = new PatternDesc(chunk.get(i));
                if (tile.getPatternIndex() >= level.getPatternCount() || tile.getPaletteIndex() >= level.getPaletteCount()) return false;
            }
            for (int i = Chunk.PATTERNS_PER_CHUNK; i < chunk.size(); i++) if (chunk.get(i) != 0 && chunk.get(i) >= level.getSolidTileCount()) return false;
        }
        return piece.solids() == solids(level, stamp) && Stamps.drawable(stamp, level);
    }

    /** The solid shapes a piece stands on, so that one with other shapes under the same numbers is not taken for it. */
    private static int solids(Level level, Stamp stamp) {
        int hash = 1;
        for (var chunk : stamp.chunkStates().values()) for (int i = Chunk.PATTERNS_PER_CHUNK; i < chunk.size(); i++) {
            int index = chunk.get(i);
            if (index <= 0 || index >= level.getSolidTileCount()) continue;
            var shape = level.getSolidTile(index);
            hash = 31 * (31 * hash + Arrays.hashCode(shape.heights)) + shape.getAngle();
        }
        return hash;
    }

    // ------------------------------------------------------------------ cutting

    /** A rectangle of an act as a stamp, or null when the act has no such rectangle. */
    static Stamp cut(Level level, Place place, Predicate<ObjectSpawn> leftOut) {
        var map = level.getMap();
        if (place.x() < 0 || place.y() < 0 || place.x() + place.width() > map.getWidth() || place.y() + place.height() > map.getHeight()) return null;
        var area = new CellRectangle(place.x(), place.y(), place.width(), place.height());
        var blocks = new ArrayList<Integer>();
        Map<Integer, List<Integer>> blockStates = new LinkedHashMap<>(), chunkStates = new LinkedHashMap<>();
        for (int y = area.y(); y < area.y() + area.height(); y++) for (int x = area.x(); x < area.x() + area.width(); x++) {
            int block = Byte.toUnsignedInt(map.getValue(0, x, y));
            // A map may mark a block with its highest bit.
            if (block >= level.getBlockCount()) block &= 0x7F;
            if (block >= level.getBlockCount()) return null;
            blocks.add(block);
            if (blockStates.containsKey(block)) continue;
            int[] state = level.getBlock(block).saveState();
            blockStates.put(block, Arrays.stream(state).boxed().toList());
            for (int word : state) {
                int chunk = word & CHUNK;
                if (chunk >= level.getChunkCount()) return null;
                if (!chunkStates.containsKey(chunk)) chunkStates.put(chunk, Arrays.stream(level.getChunk(chunk).saveState()).boxed().toList());
            }
        }
        int size = level.getBlockPixelSize();
        var objects = new LinkedHashSet<ObjectSpawn>();
        var rings = new LinkedHashSet<RingSpawn>();
        var groups = new LinkedHashMap<ObjectSpawn, List<RingSpawn>>();
        var backing = level instanceof RingObjectPlacementMapping provider ? provider.ringObjectPlacementMapping() : Map.<ObjectSpawn, List<RingSpawn>>of();
        // A row of rings belongs to a piece as a whole, and only where the whole row is in it.
        backing.forEach((object, group) -> {
            if (!area.containsPixel(object.x(), object.y(), size) || !group.stream().allMatch(ring -> area.containsPixel(ring.x(), ring.y(), size))) return;
            groups.put(object, group);
            objects.add(object);
            rings.addAll(group);
        });
        var grouped = new java.util.HashSet<RingSpawn>();
        backing.values().forEach(grouped::addAll);
        for (ObjectSpawn object : level.getObjects())
            if (!backing.containsKey(object) && !leftOut.test(object) && area.containsPixel(object.x(), object.y(), size)) objects.add(object);
        for (RingSpawn ring : level.getRings()) if (!grouped.contains(ring) && area.containsPixel(ring.x(), ring.y(), size)) rings.add(ring);
        if (objects.size() + rings.size() > Stamp.MAX_PLACEMENTS) return null;
        return new Stamp(place.kind().name(), area, blocks, blockStates, chunkStates, Stamps.artwork(level, chunkStates.values()),
                List.copyOf(objects), List.copyOf(rings), groups, CreationLibrary.EMPTY);
    }
}
