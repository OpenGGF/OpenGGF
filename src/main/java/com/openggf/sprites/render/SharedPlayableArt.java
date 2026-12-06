package com.openggf.sprites.render;

import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PatternAtlas;
import com.openggf.level.Pattern;
import com.openggf.sprites.art.SpriteArtSet;

import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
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
 * <p>A mapping piece draws consecutive tile IDs. When its slots hold consecutive source tiles,
 * which is the case for every piece of the shipped ROM art in its own frame, the piece draws
 * straight from the resident source tiles. Otherwise the pool materializes that exact run once,
 * shared by every follower that shows it, as a small composite bank.
 *
 * <p>Cost therefore scales with the distinct art a team uses, not with its size. One pool
 * belongs to one admitted team: team-art initialization replaces it, so its IDs return to the
 * sidekick range with the private banks. Resident tiles and composites are never mutated, and
 * rewind captures only a follower's slot map.
 */
public final class SharedPlayableArt {
    private final Map<Pattern[], Resident> byTiles = new IdentityHashMap<>();
    private final Map<Tiles, Resident> byContent = new HashMap<>();
    private IntUnaryOperator allocator;
    private int residentPatterns;

    /**
     * @param allocator reserves the given number of consecutive virtual pattern IDs and
     *                  returns the first
     */
    public SharedPlayableArt(IntUnaryOperator allocator) {
        this.allocator = Objects.requireNonNull(allocator, "allocator");
    }

    /** Replaces the allocator later reservations use, e.g. after team admission. */
    public void allocateWith(IntUnaryOperator allocator) {
        this.allocator = Objects.requireNonNull(allocator, "allocator");
    }

    /**
     * Makes the art's tiles resident unless equal tiles already are, and returns the number of
     * pattern IDs this call reserved.
     */
    public int place(SpriteArtSet art) {
        int before = residentPatterns;
        resident(art);
        return residentPatterns - before;
    }

    /** A new follower renderer that draws this art from the pool's resident tiles. */
    public PlayerSpriteRenderer renderer(SpriteArtSet art, GraphicsManager graphics) {
        Resident resident = resident(art);
        return new PlayerSpriteRenderer(new SpriteArtSet(art.artTiles(), art.mappingFrames(), art.dplcFrames(),
                art.paletteIndex(), resident.base, art.frameDelay(), art.bankSize(),
                art.animationProfile(), art.animationSet()), graphics, resident);
    }

    /** Pattern IDs the resident tiles occupy, excluding composites. */
    public int residentPatterns() {
        return residentPatterns;
    }

    /** Pattern IDs the art occupies once resident: its source tiles. */
    public static int cost(SpriteArtSet art) {
        return art.artTiles() == null ? 0 : art.artTiles().length;
    }

    /** Whether the renderer draws a follower's shared art rather than a private bank. */
    public static boolean isShared(PlayerSpriteRenderer renderer) {
        return renderer != null && renderer.sharedResident() != null;
    }

    /**
     * A renderer for another art set of a follower (for example a powered form), drawn from
     * the pool that {@code follower}'s art came from.
     */
    public static PlayerSpriteRenderer derive(PlayerSpriteRenderer follower, SpriteArtSet art) {
        Resident source = follower.sharedResident();
        if (source == null) throw new IllegalArgumentException("Renderer does not draw shared art");
        return source.pool.renderer(art, follower.graphics());
    }

    private Resident resident(SpriteArtSet art) {
        Pattern[] tiles = Objects.requireNonNull(art, "art").artTiles() == null ? new Pattern[0] : art.artTiles();
        Resident resident = byTiles.get(tiles);
        if (resident != null) return resident;
        Tiles key = Tiles.of(tiles);
        resident = byContent.get(key);
        if (resident == null) {
            resident = new Resident(this, allocator.applyAsInt(tiles.length), copy(tiles));
            residentPatterns += tiles.length;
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

    /** One resident source tile set, from {@link #base}, and the composite runs drawn from it. */
    static final class Resident {
        private static final Pattern BLANK = new Pattern();
        private final SharedPlayableArt pool;
        final int base;
        private final Pattern[] tiles;
        private final Map<Run, Composite> composites = new HashMap<>();
        private final Map<Integer, Pattern> compositeTiles = new HashMap<>();
        private GraphicsManager graphics;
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
         * First tile ID of a run of slots holding source tiles {@code sources} (-1 for a slot
         * no DPLC has written, which shows the bank's initial blank tile).
         */
        int runBase(int[] sources, int from, int count) {
            int first = sources[from];
            boolean consecutive = first >= 0 && first + count <= tiles.length;
            for (int i = 1; consecutive && i < count; i++) consecutive = sources[from + i] == first + i;
            if (consecutive) return base + first;
            Run run = new Run(Arrays.copyOfRange(sources, from, from + count));
            Composite composite = composites.get(run);
            if (composite == null) {
                Pattern[] patterns = new Pattern[count];
                for (int i = 0; i < count; i++) {
                    int source = run.sources[i];
                    patterns[i] = source >= 0 && source < tiles.length ? tiles[source] : BLANK;
                }
                composite = new Composite(pool.allocator.applyAsInt(count), patterns);
                composites.put(run, composite);
                for (int i = 0; i < count; i++) compositeTiles.put(composite.base + i, patterns[i]);
                if (cachedAtlas != null) upload(composite);
            }
            return composite.base;
        }

        /** The tile a resident or composite ID shows, or null outside this art. */
        Pattern pattern(int id) {
            if (id >= base && id < base + tiles.length) return tiles[id - base];
            return compositeTiles.get(id);
        }

        /** Uploads the tiles once, and again if the atlas they went to has been replaced. */
        void ensureCached(GraphicsManager graphicsManager) {
            if (graphicsManager == null) return;
            graphics = graphicsManager;
            if (!graphicsManager.isGlInitialized()) return;
            PatternAtlas atlas = graphicsManager.getPatternAtlas();
            if (atlas != null && atlas == cachedAtlas) return;
            graphicsManager.beginPatternAtlasBatch();
            try {
                for (int i = 0; i < tiles.length; i++) graphicsManager.cachePatternTexture(tiles[i], base + i);
                for (Composite composite : composites.values()) {
                    for (int i = 0; i < composite.patterns.length; i++) {
                        graphicsManager.cachePatternTexture(composite.patterns[i], composite.base + i);
                    }
                }
            } finally {
                graphicsManager.endPatternAtlasBatch();
            }
            cachedAtlas = graphicsManager.getPatternAtlas();
        }

        private void upload(Composite composite) {
            graphics.beginPatternAtlasBatch();
            try {
                for (int i = 0; i < composite.patterns.length; i++) {
                    graphics.cachePatternTexture(composite.patterns[i], composite.base + i);
                }
            } finally {
                graphics.endPatternAtlasBatch();
            }
        }
    }

    private record Composite(int base, Pattern[] patterns) { }

    private record Run(int[] sources) {
        @Override public boolean equals(Object other) {
            return other instanceof Run that && Arrays.equals(sources, that.sources);
        }

        @Override public int hashCode() {
            return Arrays.hashCode(sources);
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
