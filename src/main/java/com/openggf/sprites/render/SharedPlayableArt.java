package com.openggf.sprites.render;

import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PatternAtlas;
import com.openggf.level.Pattern;
import com.openggf.level.render.SpriteDplcFrame;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpriteMappingPiece;
import com.openggf.level.render.TileLoadRequest;
import com.openggf.sprites.art.SpriteArtSet;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.IntUnaryOperator;

/**
 * Engine-internal art pool for the followers after a team's first sidekick. Not part of the
 * Mod API.
 *
 * <p>A private DPLC bank models one VRAM bank: each non-empty DPLC copies source tiles into its
 * slots, and slots it does not write keep what earlier frames loaded (an empty DPLC keeps them
 * all). The main character and the first sidekick keep that bank. Later followers have no ROM
 * VRAM of their own, so instead of copying tiles into a bank per follower, this pool makes each
 * distinct source tile set resident once, and a follower keeps only which source tile each slot
 * of its would-be bank holds. It applies its DPLCs to that slot map exactly as the private bank
 * applies them to tiles, so every frame, including one that reads slots an earlier frame loaded,
 * shows the same pixels.
 *
 * <p>A mapping piece draws consecutive tile IDs, so a follower can draw a piece from the
 * resident tiles only when its slots hold consecutive source tiles, or are all still blank (one
 * blank run per pool). {@link #drawsWithoutComposites} proves that from the art's own DPLC and
 * mapping tables for every reachable slot map. Team admission shares only art it proves, and
 * only when the shared tiles cost fewer pattern IDs than the private banks they replace
 * ({@link #cheaperShared}). Every reservation therefore happens at admission: the pool is
 * sealed afterwards and never reserves while drawing.
 *
 * <p>One pool belongs to one admitted team: team-art initialization replaces it, so its IDs
 * return to the sidekick range with the private banks. Resident tiles are never mutated, and
 * rewind captures only a follower's slot map.
 */
public final class SharedPlayableArt {
    /** The largest mapping piece (4x4 tiles): the blank run a piece reads before any DPLC wrote it. */
    public static final int BLANK_RUN = 16;
    private static final Pattern BLANK = new Pattern();
    private final Map<Pattern[], Resident> byTiles = new IdentityHashMap<>();
    private final Map<Tiles, Resident> byContent = new HashMap<>();
    private IntUnaryOperator allocator;
    private int residentPatterns;
    private int blankBase = -1;
    private PatternAtlas blankAtlas;
    private int headKeys;

    /**
     * @param allocator reserves the given number of consecutive virtual pattern IDs and
     *                  returns the first
     */
    public SharedPlayableArt(IntUnaryOperator allocator) {
        this.allocator = Objects.requireNonNull(allocator, "allocator");
    }

    /**
     * Ends the pool's reservations once its team is admitted. Renderers of placed art reserve
     * nothing; placing new art afterwards is an admission error.
     */
    public void seal() {
        allocator = count -> {
            throw new IllegalStateException("Shared follower art must be placed before team admission");
        };
    }

    /**
     * Makes the art's tiles resident unless equal tiles already are, and returns the number of
     * pattern IDs this call reserved (the pool's first art also reserves the blank run).
     */
    public int place(SpriteArtSet art) {
        int before = residentPatterns;
        resident(art);
        return residentPatterns - before;
    }

    /** A new follower renderer that draws this art from the pool's resident tiles. */
    public PlayerSpriteRenderer renderer(SpriteArtSet art, GraphicsManager graphics) {
        return renderer(resident(art), art, graphics);
    }

    private PlayerSpriteRenderer renderer(Resident resident, SpriteArtSet art, GraphicsManager graphics) {
        return new PlayerSpriteRenderer(new SpriteArtSet(art.artTiles(), art.mappingFrames(), art.dplcFrames(),
                art.paletteIndex(), resident.base, art.frameDelay(), art.bankSize(),
                art.animationProfile(), art.animationSet()), graphics, resident);
    }

    /** Pattern IDs the pool has reserved: its resident tiles and blank run. */
    public int residentPatterns() {
        return residentPatterns;
    }

    /** Pattern IDs the art's source tiles occupy once resident. */
    public static int cost(SpriteArtSet art) {
        return art.artTiles() == null ? 0 : art.artTiles().length;
    }

    /** Whether the renderer draws a follower's shared art rather than a private bank. */
    public static boolean isShared(PlayerSpriteRenderer renderer) {
        return renderer != null && renderer.sharedResident() != null;
    }

    /** Whether both renderers draw shared art from the same pool. */
    public static boolean samePool(PlayerSpriteRenderer first, PlayerSpriteRenderer second) {
        return isShared(first) && isShared(second) && first.sharedResident().pool == second.sharedResident().pool;
    }

    /**
     * A renderer for another art set of a follower (for example a powered form), drawn from
     * the pool that {@code follower}'s art came from, or null when that art's tiles are not
     * already resident there or it cannot be drawn from resident tiles. The pool is sealed,
     * so such a form takes a private bank, as it did before followers shared art.
     */
    public static PlayerSpriteRenderer derive(PlayerSpriteRenderer follower, SpriteArtSet art) {
        Resident source = follower.sharedResident();
        if (source == null) throw new IllegalArgumentException("Renderer does not draw shared art");
        if (art == null || art.artTiles() == null || !drawsWithoutComposites(art)) return null;
        Resident resident = source.pool.residentIfPresent(art.artTiles());
        return resident == null ? null : source.pool.renderer(resident, art, follower.graphics());
    }

    /**
     * For each candidate art set (null when that member may not share), whether it draws
     * shared art, charging each candidate its own bank size; see {@link #plan}.
     */
    public static boolean[] cheaperShared(List<SpriteArtSet> candidates) {
        int[] privateCost = new int[candidates.size()];
        for (int i = 0; i < privateCost.length; i++) {
            SpriteArtSet art = candidates.get(i);
            privateCost[i] = art == null ? 0 : Math.max(0, art.bankSize());
        }
        return plan(candidates, privateCost).shares();
    }

    /**
     * Which candidates (null when that member may not share) draw shared art, and what each is
     * charged. A candidate shares when its art can be drawn from resident tiles and its tiles,
     * plus a blank run, cost fewer pattern IDs than the private banks ({@code privateCost}, in
     * team order) of every candidate showing the same tiles; otherwise they keep private
     * banks, so sharing never costs more. A candidate whose private bank costs nothing (a fixed
     * native bank) never shares.
     *
     * <p>A shared group's cost is charged to its members in order, each at most its private
     * cost, until the tiles and blank run are paid. Any leading part of the team is then
     * charged exactly what its own plan would cost: its private banks while sharing is not
     * cheaper for it, else the shared tiles. A refused team's offer of the sidekicks that fit
     * therefore never overstates what that shorter team needs.
     */
    public static SharingPlan plan(List<SpriteArtSet> candidates, int[] privateCost) {
        boolean[] shares = new boolean[candidates.size()];
        int[] charges = new int[candidates.size()];
        Map<SpriteArtSet, Boolean> provable = new IdentityHashMap<>();
        Map<Pattern[], Tiles> keys = new IdentityHashMap<>();
        Map<Tiles, List<Integer>> groups = new LinkedHashMap<>();
        for (int i = 0; i < candidates.size(); i++) {
            SpriteArtSet art = candidates.get(i);
            if (art == null || art.artTiles() == null || privateCost[i] <= 0
                    || !provable.computeIfAbsent(art, SharedPlayableArt::drawsWithoutComposites)) continue;
            groups.computeIfAbsent(keys.computeIfAbsent(art.artTiles(), Tiles::of), ignored -> new ArrayList<>()).add(i);
        }
        for (List<Integer> group : groups.values()) {
            long privateTotal = 0;
            for (int i : group) privateTotal += privateCost[i];
            long sharedCost = cost(candidates.get(group.getFirst())) + BLANK_RUN;
            if (sharedCost >= privateTotal) continue;
            long remaining = sharedCost;
            for (int i : group) {
                shares[i] = true;
                charges[i] = (int) Math.min(privateCost[i], remaining);
                remaining -= charges[i];
            }
        }
        return new SharingPlan(shares, charges);
    }

    /** Whether both art sets show equal source tiles (and so share one resident copy). */
    static boolean sameTiles(SpriteArtSet first, SpriteArtSet second) {
        if (first.artTiles() == second.artTiles()) return true;
        if (first.artTiles() == null || second.artTiles() == null) return false;
        return Tiles.of(first.artTiles()).equals(Tiles.of(second.artTiles()));
    }

    /** {@link #plan}'s decision per candidate and the pattern IDs charged to each. */
    public record SharingPlan(boolean[] shares, int[] charges) { }

    /**
     * Whether every piece of every frame, after any sequence of the art's own DPLCs, reads
     * either consecutive source tiles or only slots no DPLC has written (the blank run). A
     * piece its own frame's DPLC writes must be written whole and consecutively by it. A
     * piece its frame does not write shows what earlier DPLCs left, so every DPLC must leave
     * that range untouched or write it whole and consecutively. Runtime art updates replay
     * the same DPLCs, so this holds for every slot map a follower can reach.
     */
    public static boolean drawsWithoutComposites(SpriteArtSet art) {
        int capacity = Math.max(0, art.bankSize());
        int sources = cost(art);
        List<int[]> loads = new ArrayList<>();
        int[][] ownLoad = new int[art.mappingFrames().size()][];
        for (int f = 0; f < art.dplcFrames().size(); f++) {
            SpriteDplcFrame dplc = art.dplcFrames().get(f);
            if (dplc == null || dplc.requests().isEmpty()) continue;
            int[] slots = new int[capacity];
            Arrays.fill(slots, -1);
            applyRequests(slots, dplc.requests(), sources);
            loads.add(slots);
            if (f < ownLoad.length) ownLoad[f] = slots;
        }
        Map<Long, Boolean> staleRanges = new HashMap<>();
        for (int f = 0; f < art.mappingFrames().size(); f++) {
            SpriteMappingFrame frame = art.mappingFrames().get(f);
            for (SpriteMappingPiece piece : frame.pieces()) {
                int first = piece.tileIndex();
                int count = Math.max(0, piece.widthTiles() * piece.heightTiles());
                if (count == 0) continue;
                Range own = ownLoad[f] == null ? Range.UNWRITTEN : range(ownLoad[f], first, count);
                if (own == Range.CONSECUTIVE) continue;
                if (own == Range.MIXED || count > BLANK_RUN) return false;
                boolean stale = staleRanges.computeIfAbsent(((long) first << 32) | count, ignored -> {
                    for (int[] load : loads) if (range(load, first, count) == Range.MIXED) return false;
                    return true;
                });
                if (!stale) return false;
            }
        }
        return true;
    }

    private enum Range { CONSECUTIVE, UNWRITTEN, MIXED }

    private static Range range(int[] slots, int first, int count) {
        int written = 0;
        int start = -1;
        for (int i = 0; i < count; i++) {
            int slot = first + i;
            int source = slot >= 0 && slot < slots.length ? slots[slot] : -1;
            if (source < 0) continue;
            if (written == 0) start = source - i;
            else if (source != start + i) return Range.MIXED;
            written++;
        }
        return written == 0 ? Range.UNWRITTEN : written == count ? Range.CONSECUTIVE : Range.MIXED;
    }

    /**
     * {@code DynamicPatternBank.applyRequests} over a slot map: writes source indices in order
     * from slot 0 (a destination offset moves the cursor), stops at capacity and leaves the
     * slot of an out-of-range source unchanged.
     */
    static void applyRequests(int[] slots, List<TileLoadRequest> requests, int sourceTiles) {
        if (requests == null) return;
        int dstIndex = 0;
        for (var request : requests) {
            int count = Math.max(0, request.count());
            int startTile = Math.max(0, request.startTile());
            if (request.destinationOffset() >= 0) dstIndex = request.destinationOffset();
            for (int i = 0; i < count; i++) {
                if (dstIndex >= slots.length) return;
                int srcIndex = startTile + i;
                if (srcIndex < sourceTiles) slots[dstIndex] = srcIndex;
                dstIndex++;
            }
        }
    }

    private Resident residentIfPresent(Pattern[] tiles) {
        Resident resident = byTiles.get(tiles);
        return resident != null ? resident : byContent.get(Tiles.of(tiles));
    }

    private Resident resident(SpriteArtSet art) {
        Pattern[] tiles = Objects.requireNonNull(art, "art").artTiles() == null ? new Pattern[0] : art.artTiles();
        Resident resident = byTiles.get(tiles);
        if (resident != null) return resident;
        Tiles key = Tiles.of(tiles);
        resident = byContent.get(key);
        if (resident == null) {
            boolean firstArt = blankBase < 0;
            int count = tiles.length + (firstArt ? BLANK_RUN : 0);
            int base = allocator.applyAsInt(count);
            if (firstArt) blankBase = base + tiles.length;
            resident = new Resident(this, base, copy(tiles));
            residentPatterns += count;
            byContent.put(key, resident);
        }
        byTiles.put(tiles, resident);
        return resident;
    }

    private static Pattern[] copy(Pattern[] tiles) {
        Pattern[] copy = new Pattern[tiles.length];
        for (int i = 0; i < tiles.length; i++) {
            copy[i] = new Pattern();
            copy[i].copyFrom(tiles[i]);
        }
        return copy;
    }

    /** One resident source tile set, from {@link #base}. */
    static final class Resident {
        private final SharedPlayableArt pool;
        final int base;
        private final Pattern[] tiles;
        private PatternAtlas cachedAtlas;

        private Resident(SharedPlayableArt pool, int base, Pattern[] tiles) {
            this.pool = pool;
            this.base = base;
            this.tiles = tiles;
        }

        int tileCount() {
            return tiles.length;
        }

        /**
         * A head companion-bank key for a new renderer: -1, -2, ... within this pool. Each
         * admitted team has a new pool, so keys, and the companion banks they name, are reused
         * across level loads rather than accumulating.
         */
        int nextHeadKey() {
            return -1 - pool.headKeys++;
        }

        /**
         * First tile ID of a piece whose slots hold source tiles {@code sources} (-1 for a slot
         * no DPLC has written, which shows the bank's initial blank tile). Admission shares only
         * art whose pieces always read consecutive source tiles or only blank slots.
         */
        int runBase(int[] sources, int count) {
            int first = sources[0];
            if (first < 0) {
                for (int i = 1; i < count; i++) {
                    if (sources[i] >= 0) throw notAdmitted();
                }
                return pool.blankBase;
            }
            if (first + count > tiles.length) throw notAdmitted();
            for (int i = 1; i < count; i++) {
                if (sources[i] != first + i) throw notAdmitted();
            }
            return base + first;
        }

        private static IllegalStateException notAdmitted() {
            return new IllegalStateException("Shared follower art reads non-consecutive tiles; "
                    + "admission shares only art that SharedPlayableArt.drawsWithoutComposites proves");
        }

        /** The tile a resident or blank-run ID shows, or null outside this art. */
        Pattern pattern(int id) {
            if (id >= base && id < base + tiles.length) return tiles[id - base];
            if (pool.blankBase >= 0 && id >= pool.blankBase && id < pool.blankBase + BLANK_RUN) return BLANK;
            return null;
        }

        /** Uploads the tiles once, and again if the atlas they went to has been replaced. */
        void ensureCached(GraphicsManager graphicsManager) {
            if (graphicsManager == null || !graphicsManager.isGlInitialized()) return;
            PatternAtlas atlas = graphicsManager.getPatternAtlas();
            if (atlas != null && atlas == cachedAtlas && atlas == pool.blankAtlas) return;
            graphicsManager.beginPatternAtlasBatch();
            try {
                if (atlas == null || atlas != cachedAtlas) {
                    for (int i = 0; i < tiles.length; i++) graphicsManager.cachePatternTexture(tiles[i], base + i);
                }
                if (atlas == null || atlas != pool.blankAtlas) {
                    for (int i = 0; i < BLANK_RUN; i++) graphicsManager.cachePatternTexture(BLANK, pool.blankBase + i);
                }
            } finally {
                graphicsManager.endPatternAtlasBatch();
            }
            cachedAtlas = graphicsManager.getPatternAtlas();
            pool.blankAtlas = cachedAtlas;
        }
    }

    /** Content identity: equal tiles are one resident set, whatever their mappings and DPLCs. */
    private record Tiles(byte[] pixels) {
        static Tiles of(Pattern[] tiles) {
            byte[] pixels = new byte[tiles.length * Pattern.PATTERN_SIZE_IN_MEM];
            for (int i = 0; i < tiles.length; i++) tiles[i].copyInto(pixels, i * Pattern.PATTERN_SIZE_IN_MEM);
            return new Tiles(pixels);
        }

        @Override public boolean equals(Object other) {
            return other instanceof Tiles that && Arrays.equals(pixels, that.pixels);
        }

        @Override public int hashCode() {
            return Arrays.hashCode(pixels);
        }
    }
}
