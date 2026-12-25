package sonicbros.view;

import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.scene.SceneLevelKit;

/**
 * Cuts a floating island out of a stock act: a strip of the act's real floor, with a little of
 * the art standing on it (grass, flowers, posts) and a tapered, shaded underside of the earth
 * beneath, so every stage is drawn from the zone's own blocks. The floor line is read from the
 * act's collision (the first solid pixel of each column near the chosen height), so the
 * fighters walk exactly where the art's ground is.
 */
public final class StageCarver {
    /** Art kept above the floor line: tufts, rails and props standing on the ground. */
    public static final int KEEP_ABOVE = 28;
    /** Art kept above the floor where a column is opaque all the way up (walls, cave backdrops). */
    public static final int WALL_FOOT = 9;
    /**
     * The lowest row above the floor whose colours are taken as a wall's own: above the tallest
     * grass blade, so a blade drawn over the wall's foot keeps its colours.
     */
    public static final int WALL_SAMPLE = 16;
    /** The narrowest run of opaque-to-the-top columns treated as a wall rather than part of a prop. */
    public static final int MIN_WALL_WIDTH = 64;
    /** The widest gap of see-through columns inside one wall (between a waterfall's streams). */
    public static final int WALL_GAP = 4;
    /** The most rows of grass, snow or crust above the floor line treated as ground, not standing art. */
    public static final int MAX_FRINGE = 10;
    /** The most rows of ground drawn above the floor beside a wall: the larger of {@link #WALL_FOOT} and {@link #MAX_FRINGE}. */
    static final int GROUND_ROWS = 10;
    /** The most a platform's floor may rise or fall across it and still read as level under flat collision. */
    public static final int LEVEL_FLOOR = 4;
    /** The tallest standing prop drawn whole; taller art (pillars, machinery) is left out. */
    public static final int PROP_HEIGHT = 56;
    /** The tallest prop drawn whole when it stands clear inside a piece (IceCap's crystal pillars). */
    public static final int TALL_PROP_HEIGHT = 160;
    /** Rows below the floor line where a left-out prop's foot is replaced by the ground beside it. */
    public static final int FOOT_DEPTH = 6;
    /** A left-out prop whose lowest pixel is within this many rows of the fringe stood on the ground. */
    public static final int FOOT_GAP = 8;
    static final byte CUT = 1;
    static final byte WHOLE = 2;

    /**
     * The standing art a piece shows: {@code mask} ({@link #CUT} or {@link #WHOLE} per
     * {@code rowsAboveFloor * width + column}) and, for each column under a left-out prop, the
     * column (relative to the piece, possibly beyond its ends) whose ground replaces its foot
     * ({@code -1} for none) and that column's floor row.
     */
    record Standing(byte[] mask, int[] ground, int[] groundFloor, int fringe) { }

    /** One piece of standing art: its pixels (column, level row), column span and lowest row above the floor. */
    private static final class Art {
        final java.util.List<int[]> pixels;
        int left;
        int right;
        int low;
        boolean cropped;
        boolean tall;
        boolean leaveOut;

        Art(java.util.List<int[]> pixels) {
            this.pixels = pixels;
        }
    }

    /**
     * One carved piece.
     *
     * @param image   the picture, transparent around the island
     * @param surface for each image column, the floor's image row
     * @param bottom  for each image column, the underside's image row (exclusive)
     */
    public record Piece(SceneImage image, int[] surface, int[] bottom) {
        public int width() { return image.width(); }
        public int height() { return image.height(); }
    }

    private final SceneLevelKit kit;
    private final int blockSize;
    private final java.util.Map<Integer, byte[]> solidity = new java.util.HashMap<>();

    public StageCarver(SceneLevelKit kit) {
        this.kit = kit;
        this.blockSize = kit.blockSize();
    }

    /** Collision at a level pixel: EMPTY, TOP_SOLID or SOLID. */
    public int solid(int x, int y) {
        if (x < 0 || y < 0) return SceneLevelKit.EMPTY;
        int id = kit.block(x / blockSize, y / blockSize);
        if (id == 0) return SceneLevelKit.EMPTY;
        byte[] mask = solidity.computeIfAbsent(id, kit::blockSolidity);
        return mask[(y % blockSize) * blockSize + x % blockSize];
    }

    /** The colour of a level pixel (transparent where the plane shows the background). */
    public int pixel(int x, int y) {
        if (x < 0 || y < 0) return 0;
        int id = kit.block(x / blockSize, y / blockSize);
        if (id == 0) return 0;
        return kit.blockImage(id).pixel(x % blockSize, y % blockSize);
    }

    /** The first floor at or below {@code fromY} in column x within {@code reach} rows, or -1. */
    public int floorBelow(int x, int fromY, int reach) {
        for (int y = Math.max(0, fromY); y < fromY + reach; y++) {
            if (solid(x, y) != SceneLevelKit.EMPTY && (y == 0 || solid(x, y - 1) == SceneLevelKit.EMPTY)) return y;
        }
        return -1;
    }

    /**
     * Carves an island {@code width} pixels wide whose left edge is level column {@code x}, finding
     * the floor near row {@code floorY} (within {@code reach} rows above and below), {@code depth}
     * pixels deep at its middle and tapering to {@code edgeDepth} at its ends. {@code seed} varies
     * the jagged underside.
     */
    public Piece carve(int x, int floorY, int width, int reach, int depth, int edgeDepth, long seed) {
        int[] floor = floorLine(x, floorY, width, reach);
        int top = Integer.MAX_VALUE;
        int lowest = Integer.MIN_VALUE;
        int[] depthAt = new int[width];
        java.util.Random random = new java.util.Random(seed);
        int wobble = 0;
        for (int i = 0; i < width; i++) {
            double u = (i + 0.5) / width;
            double bowl = Math.sqrt(Math.max(0, 1 - Math.pow(2 * u - 1, 2)));
            if (i % 6 == 0) wobble = random.nextInt(9) - 4;
            depthAt[i] = (int) Math.round(edgeDepth + (depth - edgeDepth) * bowl) + wobble;
            lowest = Math.max(lowest, floor[i] + depthAt[i]);
        }
        int[] keepAt = keepAbove(x, floor);
        Standing standing = standingArt(x, floor, keepAt);
        boolean[] ground = groundArt(x, floor, keepAt, standing.fringe());
        boolean walled = ground != null;
        byte[] shown = standing.mask();
        int[] above = new int[width];
        for (int i = 0; i < width; i++) {
            above[i] = keepAt[i];
            for (int d = TALL_PROP_HEIGHT - 1; d >= above[i]; d--) {
                if (shown[d * width + i] == WHOLE) {
                    above[i] = d + 1;
                    break;
                }
            }
            top = Math.min(top, floor[i] - Math.max(KEEP_ABOVE, above[i]));
        }
        int height = lowest - top + 2;
        int[] pixels = new int[width * height];
        int[] surface = new int[width];
        int[] bottom = new int[width];
        for (int i = 0; i < width; i++) {
            int lx = x + i;
            surface[i] = floor[i] - top;
            bottom[i] = floor[i] + depthAt[i] - top;
            int fill = 0;
            int keep = keepAt[i];
            // Only art the keep line cuts through (a tree, a hedge) fades out; art that ends below
            // it (Launch Base's gantry rail) keeps a hard top.
            boolean cutThrough = (pixel(lx, floor[i] - 1 - keep) >>> 24) != 0;
            for (int y = floor[i] - above[i]; y < floor[i] + depthAt[i]; y++) {
                boolean below = y >= floor[i];
                int d = floor[i] - 1 - y;
                byte mark = below ? 0 : shown[d * width + i];
                int donor = standing.ground()[i];
                int argb;
                if (donor >= 0 && d >= -FOOT_DEPTH && d < standing.fringe()) {
                    argb = pixel(x + donor, y - floor[i] + standing.groundFloor()[i]);
                } else if (walled && !below && mark != WHOLE && (keep == WALL_FOOT || d < standing.fringe())) {
                    argb = d < GROUND_ROWS && ground[d * width + i] ? pixel(lx, y) : 0;
                } else {
                    argb = mark == CUT || (d >= keep && mark != WHOLE) ? 0 : pixel(lx, y);
                }
                if (below) {
                    if ((argb >>> 24) == 0) argb = fill == 0 ? 0xFF302018 : darken(fill, 0.8);
                    else fill = argb;
                    double shade = (double) (y - floor[i]) / Math.max(1, depthAt[i]);
                    argb = darken(argb, 1.0 - 0.45 * shade * shade);
                } else if (mark != WHOLE && keep != WALL_FOOT && cutThrough && d >= keep - 6) {
                    // Fade the top of the kept art so a cut through a tree reads as foliage.
                    int a = (argb >>> 24) * (keep - d) / 7;
                    argb = (a << 24) | (argb & 0xFFFFFF);
                }
                pixels[(y - top) * width + i] = argb;
            }
            // A dark rim along the underside makes the island read against any sky.
            int rim = floor[i] + depthAt[i] - 1 - top;
            if (rim >= 0 && rim < height) pixels[rim * width + i] = 0xFF181018;
            if (rim + 1 < height) pixels[(rim + 1) * width + i] = 0x80000000;
        }
        // Rim the two ends too.
        for (int y = 0; y < height; y++) {
            for (int side = 0; side < 2; side++) {
                int i = side == 0 ? 0 : width - 1;
                int p = pixels[y * width + i];
                if ((p >>> 24) != 0 && y >= surface[i]) pixels[y * width + i] = darken(p, 0.45);
            }
        }
        return new Piece(new SceneImage(width, height, pixels), surface, bottom);
    }

    /**
     * The island's floor row for each of {@code width} columns from level column {@code x}: the
     * first floor within {@code reach} rows of {@code floorY}, with single-column spikes smoothed.
     */
    int[] floorLine(int x, int floorY, int width, int reach) {
        int[] floor = new int[width];
        int last = floorY;
        for (int i = 0; i < width; i++) {
            int f = floorBelow(x + i, floorY - reach, reach * 2);
            floor[i] = f < 0 ? last : f;
            last = floor[i];
        }
        // Smooth single-column spikes in the collision line (posts, spring stubs).
        for (int i = 1; i < width - 1; i++) {
            if (Math.abs(floor[i] - floor[i - 1]) > 6 && Math.abs(floor[i] - floor[i + 1]) > 6) {
                floor[i] = (floor[i - 1] + floor[i + 1]) / 2;
            }
        }
        return floor;
    }

    /**
     * How many rows of art to keep above each column's floor. A column opaque all the way up is a
     * wall or cave backdrop, not a prop, and keeps only its foot. Such columns are judged as a
     * group (runs joined across gaps of up to {@link #WALL_GAP} columns, like a waterfall's
     * streams): a group at least {@link #MIN_WALL_WIDTH} wide, or running off either end of the
     * piece, is a wall. A narrower group inside the piece is the solid middle of a prop (IceCap's
     * crystal pillars, Mushroom Hill's posts) and keeps the prop's full height: trimmed alone, its
     * see-through edges kept their height around a cut middle and left holes in the prop.
     */
    int[] keepAbove(int x, int[] floor) {
        int width = floor.length;
        boolean[] wall = new boolean[width];
        for (int i = 0; i < width; i++) {
            int run = 0;
            while (run < KEEP_ABOVE && (pixel(x + i, floor[i] - 1 - run) >>> 24) != 0) run++;
            wall[i] = run >= KEEP_ABOVE;
        }
        int[] keep = new int[width];
        java.util.Arrays.fill(keep, KEEP_ABOVE);
        for (int i = 0; i < width; ) {
            if (!wall[i]) {
                i++;
                continue;
            }
            int end = i + 1;
            for (int next = end; next < width && next - end <= WALL_GAP; next++) {
                if (wall[next]) end = next + 1;
            }
            if (end - i >= MIN_WALL_WIDTH || i == 0 || end == width) java.util.Arrays.fill(keep, i, end, WALL_FOOT);
            i = end;
        }
        return keep;
    }

    /**
     * In a piece with a wall behind its floor, which ground pixels it draws above the floor
     * ({@code rowsAboveFloor * width + column}, below {@link #GROUND_ROWS}): the foot of each wall
     * column and the {@code fringe} rows of the others. Null when the piece has no wall.
     *
     * <p>A wall or cave backdrop behind the floor is not ground: its own texture (the colours its
     * columns show from {@link #WALL_SAMPLE} rows up) is left out, so the floor is the island's
     * top, not a strip of wall cut across with a faded edge (Sandopolis's striped dunes, the dark
     * jungle behind Angel Island's grass, Hydrocity's waterfall). The columns beside the wall get
     * the same trim, so the backdrop's ragged edge is not left standing at a piece's end. What
     * the ground draws in other colours (grass blades, a ledge lip in front of the wall) is kept
     * where it stands on the floor: 8-connected to the row just above it through other kept
     * pixels, so no loose speck is left floating.
     */
    boolean[] groundArt(int x, int[] floor, int[] keep, int fringe) {
        int width = floor.length;
        java.util.Set<Integer> texture = new java.util.HashSet<>();
        for (int i = 0; i < width; i++) {
            if (keep[i] != WALL_FOOT) continue;
            for (int d = WALL_SAMPLE; d < KEEP_ABOVE; d++) texture.add(pixel(x + i, floor[i] - 1 - d));
        }
        texture.remove(0);
        if (texture.isEmpty()) return null;
        boolean[] shown = new boolean[width * GROUND_ROWS];
        java.util.ArrayDeque<int[]> queue = new java.util.ArrayDeque<>();
        for (int i = 0; i < width; i++) {
            if (footArt(x, floor, keep, fringe, texture, i, 0)) {
                shown[i] = true;
                queue.add(new int[] {i, 0});
            }
        }
        while (!queue.isEmpty()) {
            int[] at = queue.poll();
            for (int di = -1; di <= 1; di++) {
                for (int dd = -1; dd <= 1; dd++) {
                    int ni = at[0] + di;
                    int nd = at[1] + dd;
                    if (ni < 0 || ni >= width || nd < 0 || !footArt(x, floor, keep, fringe, texture, ni, nd)) continue;
                    if (shown[nd * width + ni]) continue;
                    shown[nd * width + ni] = true;
                    queue.add(new int[] {ni, nd});
                }
            }
        }
        return shown;
    }

    /** Whether column {@code i}'s pixel {@code d} rows above its floor is opaque ground, not the wall's texture. */
    private boolean footArt(int x, int[] floor, int[] keep, int fringe, java.util.Set<Integer> texture, int i, int d) {
        if (d >= (keep[i] == WALL_FOOT ? WALL_FOOT : fringe)) return false;
        int p = pixel(x + i, floor[i] - 1 - d);
        return (p >>> 24) != 0 && !texture.contains(p);
    }

    /**
     * Which standing art the piece shows. A piece of standing art is 8-connected opaque pixels above
     * the {@link #fringe} rows of grass or snow. A prop (narrower than two thirds of the piece) is
     * drawn whole or not at all. It is drawn whole, above the plain band if need be, when it ends
     * within {@link #PROP_HEIGHT} rows (Mushroom Hill's mushrooms), or within
     * {@link #TALL_PROP_HEIGHT} rows (IceCap's crystal pillar stacks). It is left out when it carries
     * on above that (Mushroom Hill's pulley ratchet), past either end of the piece or into a wall
     * trimmed to its foot. Loose bits standing under a left-out prop go with it, and the prop's foot
     * is replaced by clear ground a whole number of blocks along the act, so no hole or stub is
     * left. Wider art the piece crops (rails, hedges, tree lines) keeps the plain band; wider art
     * that only runs too tall (a crystal pillar filling a platform) is left out.
     */
    Standing standingArt(int x, int[] floor, int[] keep) {
        int width = floor.length;
        int fringe = fringe(x, floor);
        int[] ground = new int[width];
        java.util.Arrays.fill(ground, -1);
        boolean[] foot = new boolean[width];
        byte[] mask = new byte[width * TALL_PROP_HEIGHT];
        boolean[] seen = new boolean[width * TALL_PROP_HEIGHT];
        java.util.List<Art> arts = new java.util.ArrayList<>();
        for (int i = 0; i < width; i++) {
            for (int d = fringe; d < KEEP_ABOVE; d++) {
                if (seen[d * width + i] || !standing(x, floor, keep, fringe, i, floor[i] - 1 - d)) continue;
                Art art = trace(x, floor, keep, fringe, i, d, seen, PROP_HEIGHT);
                boolean wide = (art.right - art.left + 1) * 3 >= width * 2;
                if (art.tall && !art.cropped && !wide) {
                    // A tall prop standing clear inside the piece (IceCap's crystal pillars) is
                    // drawn whole when it ends within the tall height.
                    Art whole = trace(x, floor, keep, fringe, i, d, new boolean[seen.length], TALL_PROP_HEIGHT);
                    if (!whole.tall && !whole.cropped && (whole.right - whole.left + 1) * 3 < width * 2) art = whole;
                }
                // Wide art the piece crops (rails, hedges, tree lines) keeps the plain band.
                art.leaveOut = art.tall || art.cropped;
                if (!wide || !art.cropped) arts.add(art);
            }
        }
        // Loose bits under a left-out prop (the icicles at a crystal's foot) go with it.
        for (Art art : arts) {
            for (Art big : arts) {
                if (big.leaveOut && !art.leaveOut && art.left >= big.left && art.right <= big.right) art.leaveOut = true;
            }
        }
        for (Art art : arts) {
            for (int[] at : art.pixels) mask[(floor[at[0]] - 1 - at[1]) * width + at[0]] = art.leaveOut ? CUT : WHOLE;
            if (art.leaveOut && art.low < fringe + FOOT_GAP) java.util.Arrays.fill(foot, art.left, art.right + 1, true);
        }
        // The ground under a left-out prop is the nearest clear ground a whole number of blocks away
        // in the act, inside the piece or beyond its ends.
        int[] groundFloor = new int[width];
        for (int c = 0; c < width; c++) {
            for (int k = 16; foot[c] && ground[c] < 0 && k <= 512; k += 16) {
                for (int j : new int[] {c - k, c + k}) {
                    if (ground[c] >= 0 || (j >= 0 && j < width && foot[j])) continue;
                    int f = floorBelow(x + j, floor[c] - FOOT_DEPTH, FOOT_DEPTH * 2);
                    if (f >= 0 && clearGround(x + j, f, fringe)) {
                        ground[c] = j;
                        groundFloor[c] = f;
                    }
                }
            }
        }
        return new Standing(mask, ground, groundFloor, fringe);
    }

    /**
     * The standing art 8-connected to column {@code i}'s pixel {@code d} rows above its floor,
     * followed up to {@code limit} rows above the floor and marked in {@code seen}.
     */
    private Art trace(int x, int[] floor, int[] keep, int fringe, int i, int d, boolean[] seen, int limit) {
        int width = floor.length;
        Art art = new Art(new java.util.ArrayList<>());
        art.left = art.right = i;
        art.low = d;
        seen[d * width + i] = true;
        java.util.ArrayDeque<int[]> queue = new java.util.ArrayDeque<>();
        queue.add(new int[] {i, floor[i] - 1 - d});
        while (!queue.isEmpty()) {
            int[] at = queue.poll();
            art.pixels.add(at);
            art.left = Math.min(art.left, at[0]);
            art.right = Math.max(art.right, at[0]);
            art.low = Math.min(art.low, floor[at[0]] - 1 - at[1]);
            for (int di = -1; di <= 1; di++) {
                for (int dy = -1; dy <= 1; dy++) {
                    int ni = at[0] + di;
                    int ny = at[1] + dy;
                    if ((pixel(x + ni, ny) >>> 24) == 0) continue;
                    int nd = ni < 0 || ni >= width ? 0 : floor[ni] - 1 - ny;
                    if (ni < 0 || ni >= width || (nd >= fringe && keep[ni] != KEEP_ABOVE)) {
                        art.cropped = true; // by an end of the piece or a trimmed wall
                    } else if (nd >= limit) {
                        art.tall = true;
                    } else if (nd >= fringe && !seen[nd * width + ni]) {
                        seen[nd * width + ni] = true;
                        queue.add(new int[] {ni, ny});
                    }
                }
            }
        }
        return art;
    }

    /**
     * Where to start a {@code width}-column piece near level column {@code x} so neither end cuts
     * through standing art: the nearest start within {@code slack} columns whose two ends have no
     * art carrying on across them above the ground fringe and whose floor is level (within
     * {@link #LEVEL_FLOOR} rows, since a platform's collision is a flat line), else the nearest
     * that only cuts no art, or {@code x} if there is none. Angel Island's platforms were cut from
     * a hillside sloping 16 rows across the platform, so fighters sank into one end.
     */
    public int cropStart(int x, int floorY, int width, int reach, int slack) {
        for (boolean level : new boolean[] {true, false}) {
            for (int k = 0; k <= slack; k++) {
                for (int c : new int[] {x - k, x + k}) {
                    int[] floor = floorLine(c - 1, floorY, width + 2, reach);
                    int[] inside = java.util.Arrays.copyOfRange(floor, 1, width + 1);
                    if (level && rise(inside) > LEVEL_FLOOR) continue;
                    int fringe = fringe(c, inside);
                    // Judge walls on a line reaching a wall's width past each end, so a narrow prop
                    // (IceCap's crystal pillar) at an end is not taken for a wall running off it.
                    int[] keep = java.util.Arrays.copyOfRange(keepAbove(c - 1 - MIN_WALL_WIDTH,
                            floorLine(c - 1 - MIN_WALL_WIDTH, floorY, width + 2 + 2 * MIN_WALL_WIDTH, reach)),
                            MIN_WALL_WIDTH, MIN_WALL_WIDTH + width + 2);
                    if (!cutsArt(c - 1, floor, keep, 0, fringe) && !cutsArt(c - 1, floor, keep, width, fringe)) return c;
                }
            }
        }
        return x;
    }

    /** The difference between the highest and lowest row of a floor line. */
    static int rise(int[] floor) {
        int min = Integer.MAX_VALUE;
        int max = Integer.MIN_VALUE;
        for (int f : floor) {
            min = Math.min(min, f);
            max = Math.max(max, f);
        }
        return max - min;
    }

    /**
     * Whether art above the fringe carries on from column {@code i} to {@code i + 1} (of a line from
     * {@code x}). A wall trimmed to its foot on either side draws none of it, so cuts nothing.
     */
    private boolean cutsArt(int x, int[] floor, int[] keep, int i, int fringe) {
        if (keep[i] != KEEP_ABOVE || keep[i + 1] != KEEP_ABOVE) return false;
        for (int d = fringe; d < KEEP_ABOVE; d++) {
            if ((pixel(x + i, floor[i] - 1 - d) >>> 24) != 0 && (pixel(x + i + 1, floor[i + 1] - 1 - d) >>> 24) != 0) {
                return true;
            }
        }
        return false;
    }

    /**
     * How many rows above the floor are ground (grass blades, snow crust) rather than standing art:
     * two more than the opaque run above the floor in the lower 40% of columns, at most
     * {@link #MAX_FRINGE}.
     */
    int fringe(int x, int[] floor) {
        int[] runs = new int[floor.length];
        for (int i = 0; i < floor.length; i++) {
            while (runs[i] < KEEP_ABOVE && (pixel(x + i, floor[i] - 1 - runs[i]) >>> 24) != 0) runs[i]++;
        }
        java.util.Arrays.sort(runs);
        return Math.min(MAX_FRINGE, runs[runs.length * 2 / 5] + 2);
    }

    /** Whether level column {@code lx} has nothing standing above the fringe over its floor row {@code f}. */
    private boolean clearGround(int lx, int f, int fringe) {
        for (int d = fringe; d < KEEP_ABOVE; d++) if ((pixel(lx, f - 1 - d) >>> 24) != 0) return false;
        return true;
    }

    /** Whether column {@code i}'s pixel at level row {@code y} is opaque standing art above its fringe. */
    private boolean standing(int x, int[] floor, int[] keep, int fringe, int i, int y) {
        int d = floor[i] - 1 - y;
        return keep[i] == KEEP_ABOVE && d >= fringe && d < KEEP_ABOVE && (pixel(x + i, y) >>> 24) != 0;
    }

    /**
     * Scores a candidate island for the probe that chose the stages: lower is better.
     * Penalises an uneven floor, solid terrain in the headroom and holes in the earth.
     */
    public double score(int x, int floorY, int width, int reach, int headroom) {
        int min = Integer.MAX_VALUE;
        int max = Integer.MIN_VALUE;
        int blocked = 0;
        int holes = 0;
        int missing = 0;
        for (int i = 0; i < width; i += 2) {
            int f = floorBelow(x + i, floorY - reach, reach * 2);
            if (f < 0) { missing++; continue; }
            min = Math.min(min, f);
            max = Math.max(max, f);
            for (int y = f - headroom; y < f - 2; y += 3) if (solid(x + i, y) != SceneLevelKit.EMPTY) { blocked++; break; }
            for (int y = f; y < f + 40; y += 4) if ((pixel(x + i, y) >>> 24) == 0) holes++;
        }
        if (min == Integer.MAX_VALUE) return Double.MAX_VALUE;
        return (max - min) * 2.0 + blocked * 30.0 + holes * 2.0 + missing * 200.0;
    }

    static int darken(int argb, double f) {
        int r = (int) (((argb >> 16) & 255) * f);
        int g = (int) (((argb >> 8) & 255) * f);
        int b = (int) ((argb & 255) * f);
        return (argb & 0xFF000000) | (r << 16) | (g << 8) | b;
    }
}
