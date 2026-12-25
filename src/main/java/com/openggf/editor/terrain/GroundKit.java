package com.openggf.editor.terrain;

import com.openggf.editor.terrain.ExampleAct.Face;
import com.openggf.game.GameModule;
import com.openggf.game.internal.ReadyMadePieces;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.openggf.editor.terrain.ExampleAct.*;

/**
 * How one zone draws its ground, learned from an act of the game: what lies deep inside, the strip
 * along the surface, walls, undersides, corners and slopes. Every part is a piece cut from the act
 * itself, chosen because it continues in the pieces around it and is seen often there. Art repeats
 * with the blocks of the map, so a part is always used at the place in a block it was cut from.
 *
 * <p>Everything is a function of where a cell is and what is around it. The order in which ground
 * was drawn never matters, and asking twice gives the same answer.
 */
public final class GroundKit {
    /** No drawing at all. */
    static final int EMPTY = -1;
    /** Added to a cell's word: it needs a shape that fills it, or the same shape on both tracks. */
    static final int WHOLE = 1 << 16, BOTH = 1 << 17;

    /** How well a zone's ground can be continued. */
    public enum Skill {
        /** Surface, walls and corners, and slopes where the act has them. */
        FULL,
        /** Level ground with straight edges; the act has nothing better that fits together. */
        PLAIN,
        /** Nothing in the act looks like ground. */
        NONE
    }

    private static final double TURNED = .06, PLAINNESS = .12, STRANGE = .06, CUT = .3, GOOD = .3, SLOPE_FIT = .3;
    /** For the worst seam of a corner or wall, for a surface nobody can tell from the inside, for two sides that are not alike, and for an inner corner the act does not have. */
    private static final double WORST = .25, FLUSH = .12, APART = .08, BARE = .07;
    /** For an edge that is seldom seen, one with something drawn behind it, one unlike the zone's best, and one just cut off. */
    private static final double RARE = .2, BACKED = .15, UNLIKE = .1, SAWN = .1;
    /** So many pixels of a cell above the ground may be drawn before it is taken for a wall behind it. */
    private static final int TUFT = 160;
    /** How many ways to fill the ground are tried with everything around them. */
    private static final int FILLS = 6;
    static final int LONGEST_SLOPE = 24, STEEPEST = 0x28;
    /** Pixels a surface may rise and fall where the act has no better one, and what that costs. */
    private static final int WAVES = 2;
    private static final double ROUGH = .04;
    /** For a way to fill the ground that hardly has a colour the zone's ground is made of. */
    private static final double FOREIGN = 3;
    /** For a surface in the colours of the inside; from TELLS on it stands out well enough. */
    private static final double DULL = .1, TELLS = .3;
    /** For parts with a chunk that the game's own list names. */
    private static final double LIKED = .15;
    /** For a corner inside the ground with chunks that are nowhere else in it. */
    private static final double ODD = .1;
    /** How much the walls count beside the surface when a way to fill the ground is chosen. */
    private static final double SIDES = .3;

    /** Cells cut from an act. The part's own corner is at 0,0; grass that grows on it is in row -1. */
    private record Swatch(int left, int top, int width, int height, int[] words) {
        int at(int x, int y) {
            return x < left || y < top || x >= left + width || y >= top + height ? EMPTY : words[(y - top) * width + x - left];
        }
    }

    private record Part(Swatch cells, double cost) { }

    /** The act as it is, or seen in a mirror. */
    private final class View {
        final boolean mirrored;
        final List<int[]> tops = new ArrayList<>(), bottoms = new ArrayList<>(), walls = new ArrayList<>(), hollows = new ArrayList<>(), overhangs = new ArrayList<>();

        View(boolean mirrored) {
            this.mirrored = mirrored;
            for (int y = 0; y < act.height; y++) for (int x = 0; x < act.width; x++) {
                if (kind(x, y) != GROUND) continue;
                boolean above = kind(x, y - 1) == OPEN, below = kind(x, y + 1) == OPEN, beside = kind(x - 1, y) == OPEN;
                if (above) tops.add(new int[] {x, y});
                if (below) bottoms.add(new int[] {x, y});
                if (beside) walls.add(new int[] {x, y});
                if (kind(x - 1, y) != GROUND) continue;
                if (kind(x, y - 1) == GROUND && kind(x - 1, y - 1) == OPEN) hollows.add(new int[] {x, y});
                if (kind(x, y + 1) == GROUND && kind(x - 1, y + 1) == OPEN) overhangs.add(new int[] {x, y});
            }
        }

        private int real(int x) { return mirrored ? act.width - 1 - x : x; }
        byte kind(int x, int y) { return act.kind(real(x), y); }
        int word(int x, int y) { return act.inside(real(x), y) ? turned(act.word(real(x), y), mirrored) : 0; }
        Face face(int x, int y) { return act.face(word(x, y)); }
        boolean ground(int x, int y) { return kind(x, y) == GROUND; }
        boolean open(int x, int y) { return kind(x, y) == OPEN; }

        /** Whether a cell outside the ground holds a tuft of what grows on it, and not a stump of something taller. */
        boolean tuft(int x, int y) {
            if (!open(x, y) || !ground(x, y + 1)) return false;
            Face face = face(x, y);
            return !face.solid && face.drawn > 0 && face.drawn <= TUFT && (!act.inside(real(x), y - 1) || face(x, y - 1).drawn == 0);
        }

        /** Whether something is drawn right behind an edge of the ground, which will not be there when it is used elsewhere. */
        boolean backed(int x, int y) { return open(x, y) && face(x, y).drawn > 0 && !tuft(x, y); }

        /** Level ground at the usual height that carries a player. */
        boolean level(int x, int y) {
            if (!ground(x, y) || !open(x, y - 1)) return false;
            Face face = face(x, y);
            if ((face.mode & 1) == 0 || !usual(face.height(false)) || !usual(face.height(true))) return false;
            if (face.flat) return true;
            if (waves == 0) return false;
            for (int column = 0; column < 16; column++) if (face.end[column] != 16 || !usual(16 - face.top[column])) return false;
            return true;
        }
    }

    private boolean usual(int height) { return Math.abs(height - surfaceHeight) <= waves; }

    private interface Fits { boolean at(View view, int x, int y); }
    /** The sides of a part that face the open. */
    private enum Edge { TOP, BOTTOM, SIDE, TOP_CORNER, BOTTOM_CORNER, NONE }

    /** How often each look is found along one kind of edge, and the looks of the edge that was chosen first. */
    private static final class Habit {
        private final int[] uses = new int[LOOK + 1];
        private int most = 1;
        private BitSet chosen;

        void add(int word) { most = Math.max(most, ++uses[word & LOOK]); }
        void settle(Iterable<Integer> words) {
            chosen = new BitSet();
            for (int word : words) { chosen.set(word & LOOK); chosen.set((word ^ ACROSS) & LOOK); }
        }
        boolean unlike(int word) { return chosen != null && !chosen.get(word & LOOK); }
        double cost(int word) { return RARE * (1 - Math.log(1 + uses[word & LOOK]) / Math.log(1 + most)) + (unlike(word) ? UNLIKE : 0); }
    }

    /** Cuts the best part for one side of the ground out of one view of the act, or null. */
    private interface Cutter { Part cut(Side side, View view, double extra); }
    private static final double NEVER = 100;

    /** What stands beside a part once it is in place, or {@link #EMPTY} where that is not known. */
    private interface Around { int at(int x, int y); }

    private final ExampleAct act;
    private final int[] uses = new int[LOOK + 1];
    private final double mostUsed;
    private final BitSet beside = new BitSet(), below = new BitSet();
    private final View plain, mirror;
    private final Habit tops = new Habit(), bottoms = new Habit(), sides = new Habit();
    private int surfaceHeight = 16;
    /** How far the surface may rise and fall and still be level ground, as snow does. */
    private int waves;
    private java.util.Set<Integer> liked = java.util.Set.of();
    private int[][] fill;
    /** Whole blocks of the act that fit into the inside without a seam, each as often as the act shows it. */
    private final List<int[]> instead = new ArrayList<>();
    /** The chunks of the inside, the surfaces, the undersides and the walls, once they are chosen. */
    private final java.util.BitSet familiar = new java.util.BitSet();
    private int across = 1, down = 1;
    /** Rows of the surface strip and the underside, columns of a wall. */
    private int depth = 1, soffit = 1, wall = 1;
    private Side left, right;
    private Skill skill = Skill.NONE;
    private final java.util.Set<List<Integer>> inner = new java.util.HashSet<>();
    /** Cells the ground is drawn in, and where they start. */
    private int stepX = 2, stepY = 2, offsetX, offsetY;
    private final Map<Integer, Part> surfaces = new HashMap<>(), undersides = new HashMap<>();

    private GroundKit(ExampleAct act) {
        this.act = act;
        for (int y = 0; y < act.height; y++) for (int x = 0; x < act.width; x++) {
            int word = act.word(x, y) & LOOK;
            uses[word]++;
            if (x + 1 < act.width) beside.set(word << 12 | act.word(x + 1, y) & LOOK);
            if (y + 1 < act.height) below.set(word << 12 | act.word(x, y + 1) & LOOK);
        }
        int most = 1;
        for (int y = 0; y < act.height; y++) for (int x = 0; x < act.width; x++)
            if (act.kind(x, y) == GROUND) most = Math.max(most, uses[act.word(x, y) & LOOK]);
        mostUsed = Math.log(1 + most);
        var chunks = act.inner();
        for (int i = chunks.nextSetBit(0); i >= 0; i = chunks.nextSetBit(i + 1)) inner.add(java.util.Arrays.stream(act.chunk(i)).boxed().toList());
        plain = new View(false);
        mirror = new View(true);
        for (View view : List.of(plain, mirror)) {
            for (int[] at : view.tops) tops.add(view.word(at[0], at[1]));
            for (int[] at : view.bottoms) bottoms.add(view.word(at[0], at[1]));
            for (int[] at : view.walls) sides.add(view.word(at[0], at[1]));
        }
    }

    /** Studies an act. */
    public static GroundKit learn(ExampleAct act) { return learn(act, java.util.Set.of()); }

    /** Studies one of a game's own acts, for which the game may name the chunks that make the best ground. */
    public static GroundKit learn(ExampleAct example, GameModule module, int zone, int act) {
        var shelf = module.getGameService(ReadyMadePieces.class);
        return learn(example, shelf == null ? java.util.Set.of() : shelf.ground(zone, act));
    }

    static GroundKit learn(ExampleAct act, java.util.Set<Integer> liked) {
        var kit = new GroundKit(act);
        kit.liked = liked;
        kit.learn();
        return kit;
    }

    public Skill skill() { return skill; }
    /** What was chosen and how well it fits, for whoever judges it. */
    @Override public String toString() {
        if (skill == Skill.NONE) return skill.toString();
        double least = 1, walls = 0;
        for (int column = 0; column < across; column++) { double cost = left.wallPart(column).cost + right.wallPart(column).cost; least = Math.min(least, cost / 2); walls += cost / 2 / across; }
        return "%s%s, squares %dx%d+%d+%d, fill %dx%d, depth %d wall %d, top at %d, waves %d, surface %.2f, walls %.2f to %.2f".formatted(skill, hasSlopes() ? " with slopes" : "",
                stepX, stepY, offsetX, offsetY, across, down, depth, wall, surfaceHeight, waves, surface(offsetY).cost, least, walls);
    }
    public ExampleAct act() { return act; }
    /** What the chunks are made of that only ever lie inside the ground. */
    java.util.Set<List<Integer>> inner() { return inner; }
    /** Size and start of the squares ground is drawn in, in 16-pixel cells: only there does the zone have surfaces and walls. */
    public int stepX() { return stepX; }
    public int stepY() { return stepY; }
    public int offsetX() { return offsetX; }
    public int offsetY() { return offsetY; }
    int depth() { return depth; }
    int soffit() { return soffit; }
    int wall() { return wall; }
    /** The furthest a change to one cell can be seen. */
    int reach() { return Math.max(depth, Math.max(soffit, wall)) + 1; }
    Side side(boolean rightHand) { return rightHand ? right : left; }
    public boolean hasSlopes() { return left != null && (!left.slopes.isEmpty() || !right.slopes.isEmpty()); }

    private void learn() {
        if (plain.tops.isEmpty()) return;
        Fill chosen = null;
        double least = Double.MAX_VALUE;
        int wavy = 0;
        for (Fill next : fills()) for (int most : new int[] {0, WAVES}) {
            waves = most;
            surfaceHeight = usualHeight();
            use(next);
            double price = chooseDepth();
            if (price == Double.MAX_VALUE) continue;
            price += .1 * -next.worth + (most == 0 ? 0 : ROUGH) + (1 - Math.min(1, distinct() / TELLS)) * DULL;
            if (price >= least - 1e-9) continue;
            price += SIDES * chooseWall();
            if (price >= least - 1e-9) continue;
            least = price;
            chosen = next;
            wavy = most;
        }
        if (chosen == null) return;
        waves = wavy;
        surfaceHeight = usualHeight();
        use(chosen);
        chooseDepth();
        chooseWall();
        chooseSteps();
        left.findSlopes();
        right.findSlopes();
        // Every part is chosen now, so that no stroke has to wait for one.
        findOthers();
        for (int row = 0; row < down; row++) underside(row);
        var parts = new ArrayList<>(surfaces.values());
        parts.addAll(undersides.values());
        for (int column = 0; column < across; column++) { parts.add(left.wallPart(column)); parts.add(right.wallPart(column)); }
        for (Part part : parts) if (part != null && part.cells != null) for (int word : part.cells.words) familiar.set(word & ExampleAct.CHUNK);
        for (int[] row : fill) for (int word : row) familiar.set(word & ExampleAct.CHUNK);
        for (int row = 0; row < down; row++) {
            for (int column = 0; column < across; column++) for (int type = 0; type < 4; type++) { left.corner(type, column, row); right.corner(type, column, row); }
        }
        skill = surface(offsetY).cost > .6 || !act.face(surface(offsetY).cells.at(0, 0)).solid ? Skill.PLAIN : Skill.FULL;
    }

    private void use(Fill next) {
        fill = next.cells;
        across = next.across;
        down = next.down;
        tops.chosen = sides.chosen = null;
        surfaces.clear();
        undersides.clear();
        soffit = 1;
        left = new Side(false);
        right = new Side(true);
    }

    /** Finds how many rows belong to the surface, and the look every row of blocks should have; returns what that costs. */
    private double chooseDepth() {
        double best = Double.MAX_VALUE;
        int bestDepth = 1;
        Part finest = null;
        for (int rows = 1; rows <= Math.min(5, act.side); rows++) {
            depth = rows;
            surfaces.clear();
            double sum = 0;
            int found = 0;
            Part nicest = null;
            for (int row = 0; row < down; row++) {
                Part part = surface(row);
                if (part == null) continue;
                sum += part.cost;
                found++;
                if (nicest == null || part.cost < nicest.cost) nicest = part;
            }
            if (found == 0) continue;
            // The best row counts as much as all of them: squares may be as coarse as the zone needs.
            double cost = (sum / found + nicest.cost) / 2 + .015 * rows;
            if (cost < best - 1e-9) { best = cost; bestDepth = rows; finest = nicest; }
        }
        surfaces.clear();
        depth = bestDepth;
        if (finest == null) return best;
        var looks = new ArrayList<Integer>();
        for (int x = 0; x < finest.cells.width; x++) looks.add(finest.cells.at(x, 0));
        tops.settle(looks);
        return best;
    }

    /** Finds how many columns belong to a wall, and the look every column of blocks should have; returns what that costs. */
    private double chooseWall() {
        double best = Double.MAX_VALUE;
        int width = 1;
        for (int columns = 1; columns <= 3; columns++) {
            wall = columns;
            left.forget();
            right.forget();
            double sum = 0;
            for (int column = 0; column < across; column++) sum += left.wallPart(column).cost + right.wallPart(column).cost;
            double cost = sum / (2 * across) + .015 * columns;
            if (cost < best - 1e-9) { best = cost; width = columns; }
        }
        wall = width;
        left.forget();
        right.forget();
        // Both sides, and every column of blocks, take after the best wall there is.
        Part finest = null;
        for (int column = 0; column < across; column++) for (Side side : List.of(left, right)) {
            Part part = side.wallPart(column);
            if (part.cells != null && (finest == null || part.cost < finest.cost)) finest = part;
        }
        left.forget();
        right.forget();
        if (finest == null) return best;
        var looks = new ArrayList<Integer>();
        for (int y = 0; y < finest.cells.height; y++) for (int x = 0; x < finest.cells.width; x++) looks.add(finest.cells.at(x, y));
        sides.settle(looks);
        return best;
    }

    /** The finest squares whose edges all fall where the act has a surface, or a wall, that fits. */
    private void chooseSteps() {
        int[] rows = steps(down, row -> { Part part = surface(row); return part == null ? 1 : part.cost; });
        stepY = rows[0];
        offsetY = rows[1];
        int[] columns = steps(across, column -> (left.wallPart(column).cost + right.wallPart(Math.floorMod(-column, across)).cost) / 2);
        stepX = columns[0];
        offsetX = columns[1];
    }

    private int[] steps(int period, java.util.function.IntToDoubleFunction cost) {
        int[] best = {2, 0};
        double least = Double.MAX_VALUE;
        for (int step = 2; step <= act.side; step *= 2) for (int offset = 0; offset < step; offset++) {
            double worst = 0;
            for (int at = offset; at < Math.max(period, step); at += step) worst = Math.max(worst, cost.applyAsDouble(at % period));
            // Finer squares are worth a slightly rougher seam; below GOOD nobody sees one.
            double price = Math.max(0, worst - GOOD) + .02 * Integer.numberOfTrailingZeros(step) + .001 * worst;
            if (price < least - 1e-9) { least = price; best = new int[] {step, offset}; }
        }
        return best;
    }

    private int usualHeight() {
        int[] count = new int[17];
        for (int[] at : plain.tops) {
            Face face = plain.face(at[0], at[1]);
            if ((face.mode & 1) != 0 && face.solid && (waves == 0 ? face.flat : Math.abs(face.height(true) - face.height(false)) <= waves))
                count[(face.height(false) + face.height(true)) / 2]++;
        }
        int best = 16;
        for (int height = 1; height <= 16; height++) if (count[height] > count[best]) best = height;
        return best;
    }

    // ------------------------------------------------------------------ deep inside

    /** A square of cells that continues in itself, the part of it that repeats, and how well it stands for the inside of the ground. */
    private record Fill(int[][] cells, int across, int down, double worth) { }

    /** What is most often seen deep in the ground, best first. */
    private List<Fill> fills() {
        var fills = new ArrayList<Fill>();
        double[] usual = coloursInside();
        for (int margin = 2; margin >= 0 && fills.isEmpty(); margin--) for (int size = act.side; size >= 1; size /= 2) {
            var seen = new HashMap<List<Integer>, int[]>();
            int total = 0;
            for (int y = 0; y + size <= act.height; y += size) for (int x = 0; x + size <= act.width; x += size) {
                if (!deep(x, y, size, margin)) continue;
                total++;
                var words = new ArrayList<Integer>(size * size);
                for (int i = 0; i < size * size; i++) words.add(act.word(x + i % size, y + i / size) & (LOOK | SOLID));
                seen.computeIfAbsent(words, ignored -> new int[] {0})[0]++;
            }
            for (var entry : seen.entrySet()) {
                int[][] cells = new int[size][size];
                double drawn = 0;
                for (int i = 0; i < size * size; i++) { cells[i / size][i % size] = entry.getKey().get(i); drawn += act.face(entry.getKey().get(i)).drawn / 256.0; }
                double seams = 0;
                for (int i = 0; i < size; i++) seams += seam(cells[i][size - 1], cells[i][0], false) + seam(cells[size - 1][i], cells[0][i], true);
                double worth = entry.getValue()[0] / (double) total - 4 * seams / (2 * size) - 3 * (1 - drawn / (size * size))
                        - (entry.getValue()[0] == 1 && size > 1 ? .2 : 0)
                        + (entry.getKey().stream().allMatch(this::liked) ? 30 * LIKED : 0)
                        - FOREIGN * Math.max(0, apart(usual, colours(entry.getKey())) - .75);
                int wide = size, high = size;
                while (wide > 1 && repeats(cells, wide / 2, 0, wide, high)) wide /= 2;
                while (high > 1 && repeats(cells, 0, high / 2, wide, high)) high /= 2;
                fills.add(new Fill(cells, wide, high, worth));
            }
        }
        fills.sort(java.util.Comparator.comparingDouble((Fill fill) -> -fill.worth).thenComparing(fill -> java.util.Arrays.deepToString(fill.cells)));
        // A smaller cut of the same thing adds nothing.
        var different = new ArrayList<Fill>();
        for (Fill next : fills) {
            if (different.size() == FILLS) break;
            if (different.stream().noneMatch(other -> alike(next, other))) different.add(next);
        }
        return different;
    }

    /** How much of each colour some cells show, all together 1. */
    private double[] colours(Iterable<Integer> words) {
        double[] share = new double[64];
        int drawn = 0;
        for (int word : words) for (byte pixel : act.face(word).pixels) if ((pixel & 15) != 0) { share[pixel & 63]++; drawn++; }
        for (int i = 0; i < 64; i++) share[i] /= Math.max(1, drawn);
        return share;
    }

    private double[] coloursInside() {
        var words = new ArrayList<Integer>();
        for (int margin = 2; margin >= 0 && words.isEmpty(); margin--) for (int y = 0; y < act.height; y++) for (int x = 0; x < act.width; x++)
            if (deep(x, y, 1, margin)) words.add(act.word(x, y));
        return colours(words);
    }

    /** How different the best surface is from what lies under it. */
    private double distinct() {
        var inside = new ArrayList<Integer>();
        for (int[] row : fill) for (int word : row) inside.add(word);
        double[] below = colours(inside);
        double best = 0;
        for (int row = 0; row < down; row++) {
            Part part = surface(row);
            if (part == null) continue;
            var strip = new ArrayList<Integer>();
            for (int y = 0; y < depth; y++) for (int x = 0; x < part.cells.width; x++) strip.add(part.cells.at(x, y));
            best = Math.max(best, apart(below, colours(strip)));
        }
        return best;
    }

    /** 0 for the same colours, 1 for entirely different ones. */
    private static double apart(double[] first, double[] second) {
        double same = 0;
        for (int i = 0; i < 64; i++) same += Math.min(first[i], second[i]);
        return 1 - same;
    }

    private static boolean alike(Fill a, Fill b) {
        for (int y = 0; y < Math.max(a.down, b.down); y++) for (int x = 0; x < Math.max(a.across, b.across); x++)
            if (((a.cells[y % a.down][x % a.across] ^ b.cells[y % b.down][x % b.across]) & LOOK) != 0) return false;
        return true;
    }

    private boolean deep(int x, int y, int size, int margin) {
        for (int cy = y - margin; cy < y + size + margin; cy++) for (int cx = x - margin; cx < x + size + margin; cx++)
            if (act.kind(cx, cy) != GROUND) return false;
        return true;
    }

    private static boolean repeats(int[][] cells, int dx, int dy, int wide, int high) {
        for (int y = 0; y + dy < high; y++) for (int x = 0; x + dx < wide; x++) if (((cells[y][x] ^ cells[y + dy][x + dx]) & LOOK) != 0) return false;
        return true;
    }

    /** An inside as large as a block repeats for all to see, so other blocks of the act break it up where it has some. */
    private void findOthers() {
        int side = act.side;
        if (across != side || down != side) return;
        var seen = new java.util.LinkedHashMap<List<Integer>, List<int[]>>();
        for (int top = 0; top + side <= act.height; top += side) for (int left = 0; left + side <= act.width; left += side) {
            if (!deep(left, top, side, 0)) continue;
            int[] words = new int[side * side];
            for (int i = 0; i < words.length; i++) words[i] = act.word(left + i % side, top + i / side) & (LOOK | SOLID);
            seen.computeIfAbsent(java.util.Arrays.stream(words).mapToObj(word -> word & LOOK).toList(), ignored -> new ArrayList<>()).add(words);
        }
        for (var same : seen.values()) {
            int[] words = same.getFirst();
            boolean fits = same.size() > 2, other = false;
            int drawn = 0;
            for (int i = 0; i < words.length; i++) {
                other |= ((words[i] ^ fill(i % side, i / side)) & LOOK) != 0;
                drawn += act.face(words[i]).drawn;
            }
            fits &= drawn > words.length * ExampleAct.PIXELS * .95;
            for (int i = 0; i < side && fits; i++) fits = seam(fill(side - 1, i), words[i * side], false) + seam(words[i * side + side - 1], fill(0, i), false)
                    + seam(fill(i, side - 1), words[i], true) + seam(words[(side - 1) * side + i], fill(i, 0), true) == 0;
            if (fits && other) for (int[] ignored : same) instead.add(words);
        }
    }

    /** What a block of the map shows in place of the usual inside, or null; never two next to each other. */
    int[] instead(int x, int y) {
        if (instead.isEmpty() || (x + y & 1) != 0) return null;
        int chance = (x * 73 + y * 151 ^ x * y * 31) * 0x9E3779B1 >>> 8;
        return chance % 5 < 2 ? instead.get(chance / 5 % instead.size()) : null;
    }

    int fill(int x, int y) { return fill[Math.floorMod(y, down)][Math.floorMod(x, across)]; }

    // ------------------------------------------------------------------ choosing parts

    static int turned(int word, boolean mirrored) { return mirrored && word != EMPTY ? word ^ ACROSS : word; }

    /** 0 where the act itself puts these two cells together, up to 1 where they do not match at all. */
    double seam(int first, int second, boolean oneBelow) {
        if (first == EMPTY || second == EMPTY) return 0;
        int a = first & LOOK, b = second & LOOK;
        boolean known = oneBelow ? below.get(a << 12 | b) || below.get((a ^ ACROSS) << 12 | b ^ ACROSS)
                : beside.get(a << 12 | b) || beside.get((b ^ ACROSS) << 12 | a ^ ACROSS);
        return known ? 0 : Math.min(1, STRANGE + 1.6 * act.mismatch(first & 0xFFFF, second & 0xFFFF, oneBelow));
    }

    /** The best of the places in {@code at} to cut a part from. {@code area} is what to copy: left, top, width, height. */
    private Part choose(View view, List<int[]> at, int phaseX, int phaseY, int[] area, int wide, int high, int firstRow,
                        Fits fits, Around around, Edge edge, boolean repeatX, boolean repeatY, double extra) {
        Part best = null;
        for (int[] place : at) {
            int x = place[0], y = place[1];
            if (phaseX >= 0 && Math.floorMod(x - phaseX, across) != 0 || phaseY >= 0 && Math.floorMod(y - phaseY, down) != 0) continue;
            if (!fits.at(view, x, y)) continue;
            double cost = extra + cost((cx, cy) -> view.word(x + cx, y + cy), wide, high, firstRow, around, edge, repeatX, repeatY)
                    + backed(view, x, y, wide, high, firstRow, edge);
            if (best == null || cost < best.cost - 1e-9) best = new Part(cut(view, x, y, area), cost);
        }
        return best;
    }

    /** What stands behind the edges of a place in the act: ground in the open can be put anywhere. */
    private static double backed(View view, int x, int y, int wide, int high, int firstRow, Edge edge) {
        int count = 0, backed = 0;
        if (edge == Edge.TOP || edge == Edge.TOP_CORNER) for (int cx = 0; cx < wide; cx++, count++) if (view.backed(x + cx, y + firstRow - 1)) backed++;
        if (edge == Edge.BOTTOM || edge == Edge.BOTTOM_CORNER) for (int cx = 0; cx < wide; cx++, count++) if (view.backed(x + cx, y + firstRow + high)) backed++;
        if (edge != Edge.TOP && edge != Edge.BOTTOM && edge != Edge.NONE) for (int cy = firstRow; cy < firstRow + high; cy++, count++) if (view.backed(x - 1, y + cy)) backed++;
        return count == 0 ? 0 : BACKED * backed / count;
    }

    /** How much a part of {@code wide} by {@code high} cells stands out where it is put, less for common art. */
    private double cost(Around cells, int wide, int high, int firstRow, Around around, Edge edge, boolean repeatX, boolean repeatY) {
        double seams = 0, worst = 0, common = 0, habit = 0, bonus = 0;
        int count = 0, edges = 0, unlike = 0, odd = 0, lastRow = firstRow + high - 1;
        boolean side = edge != Edge.TOP && edge != Edge.BOTTOM && edge != Edge.NONE;
        for (int y = firstRow; y <= lastRow; y++) {
            double seam = seam(cells.at(wide - 1, y), repeatX ? cells.at(0, y) : around.at(wide, y), false);
            seams += seam;
            worst = Math.max(worst, seam);
            count++;
            if (!repeatX) { seams += seam = seam(around.at(-1, y), cells.at(0, y), false); worst = Math.max(worst, seam); count++; }
            if (side) { habit += sides.cost(cells.at(0, y)); edges++; }
        }
        for (int x = 0; x < wide; x++) {
            double seam = seam(cells.at(x, lastRow), repeatY ? cells.at(x, firstRow) : around.at(x, lastRow + 1), true);
            seams += seam;
            worst = Math.max(worst, seam);
            count++;
            if (!repeatY) { seams += seam = seam(around.at(x, firstRow - 1), cells.at(x, firstRow), true); worst = Math.max(worst, seam); count++; }
            for (int y = firstRow; y <= lastRow; y++) {
                common += Math.log(1 + uses[cells.at(x, y) & LOOK]);
                if (!liked.isEmpty() && liked(cells.at(x, y)) && !inside(cells.at(x, y), ExampleAct.CHUNK)) bonus = LIKED;
                if (edge == Edge.NONE && cells.at(x, y) != EMPTY && !familiar.get(cells.at(x, y) & ExampleAct.CHUNK)) odd++;
                if (edge == Edge.SIDE && sides.unlike(cells.at(x, y))) unlike++;
            }
            if (edge == Edge.TOP || edge == Edge.TOP_CORNER) { habit += tops.cost(cells.at(x, firstRow)); edges++; }
            if (edge == Edge.BOTTOM || edge == Edge.BOTTOM_CORNER) { habit += bottoms.cost(cells.at(x, lastRow)); edges++; }
        }
        double cost = seams / count + PLAINNESS * (1 - common / (wide * high * mostUsed)) + (edges == 0 ? 0 : habit / edges) + (UNLIKE * unlike + ODD * odd) / (wide * high) - bonus;
        if (edge == Edge.TOP) return cost + (flush(cells, wide, firstRow) ? FLUSH : 0);
        return edge == Edge.BOTTOM ? cost : cost + WORST * Math.max(0, worst - .25);
    }

    /** Whether a surface looks just like the inside of the ground, so that nobody sees where it begins. */
    private boolean flush(Around cells, int wide, int row) {
        for (int x = 0; x < wide; x++) if (!inside(cells.at(x, row), LOOK)) return false;
        return true;
    }

    /** Whether the inside of the ground has a cell that is the same in some of its bits. */
    private boolean inside(int word, int bits) {
        for (int i = 0; i < across * down; i++) if (((fill[i / across][i % across] ^ word) & bits) == 0) return true;
        return false;
    }

    private boolean liked(int word) { return word != EMPTY && liked.contains(word & ExampleAct.CHUNK); }

    private Swatch cut(View view, int x, int y, int[] area) {
        int[] words = new int[area[2] * area[3]];
        for (int i = 0; i < words.length; i++) {
            int cx = x + area[0] + i % area[2], cy = y + area[1] + i / area[2];
            words[i] = view.ground(cx, cy) ? view.word(cx, cy) : view.tuft(cx, cy) ? view.word(cx, cy) & LOOK : EMPTY;
        }
        return new Swatch(area[0], area[1], area[2], area[3], words);
    }

    // ------------------------------------------------------------------ surface and underside

    private Part surface(int row) {
        return surfaces.computeIfAbsent(Math.floorMod(row, down), phase -> {
            Part part = surface(phase, true);
            Part any = part != null && part.cost < GOOD ? null : surface(phase, false);
            return any != null && (part == null || any.cost + .1 < part.cost) ? new Part(any.cells, any.cost + .1) : part;
        });
    }

    /** A strip of level ground that repeats sideways and stands on the fill. */
    private Part surface(int phase, boolean samePlace) {
        Part best = null;
        for (int wide = act.side; wide >= across; wide /= 2) {
            int columns = wide;
            Fits fits = (view, x, y) -> {
                if (Math.floorMod(x, columns) != 0) return false;
                for (int cx = 0; cx < columns; cx++) {
                    if (!view.level(x + cx, y)) return false;
                    for (int cy = 1; cy < depth; cy++) if (!view.ground(x + cx, y + cy)) return false;
                }
                return true;
            };
            Part part = choose(plain, plain.tops, 0, samePlace ? phase : -1, new int[] {0, -1, wide, depth + 1}, wide, depth, 0, fits,
                    (x, y) -> y == depth ? fill(x, phase + y) : EMPTY, Edge.TOP, true, false,
                    .01 * Integer.numberOfTrailingZeros(act.side / wide));
            if (part != null && (best == null || part.cost < best.cost)) best = part;
            if (wide == 1) break;
        }
        return best;
    }

    /** The cell {@code under} rows below a surface at {@code row}; -1 is what grows on it. */
    int surface(int row, int x, int under) {
        Part part = surface(row);
        return part == null ? under < 0 ? EMPTY : fill(x, row + under) : part.cells.at(Math.floorMod(x, part.cells.width), under);
    }

    private Part underside(int row) {
        return undersides.computeIfAbsent(Math.floorMod(row, down), phase -> {
            Part best = null;
            for (int wide = act.side; wide >= across; wide /= 2) {
                int columns = wide;
                Fits fits = (view, x, y) -> {
                    if (Math.floorMod(x, columns) != 0) return false;
                    for (int cx = 0; cx < columns; cx++) {
                        if (!view.ground(x + cx, y) || !view.open(x + cx, y + 1) || (view.face(x + cx, y).mode & 2) == 0) return false;
                        for (int cy = 0; cy <= soffit; cy++) if (!view.ground(x + cx, y - cy)) return false;
                    }
                    return true;
                };
                Part part = choose(plain, plain.bottoms, 0, phase, new int[] {0, 1 - soffit, wide, soffit}, wide, soffit, 1 - soffit, fits,
                        (x, y) -> y == -soffit ? fill(x, phase + y) : EMPTY, Edge.BOTTOM, true, false, .01 * Integer.numberOfTrailingZeros(act.side / wide));
                if (part != null && (best == null || part.cost < best.cost)) best = part;
                if (wide == 1) break;
            }
            return best != null && best.cost < CUT + GOOD ? best : new Part(null, CUT);
        });
    }

    /** Whether the lower edge at this row looks any different from the inside. */
    boolean hasUnderside(int row) {
        Part part = underside(row);
        if (part.cells != null) for (int over = 0; over < soffit; over++) for (int x = 0; x < part.cells.width; x++)
            if (((underside(row, x, over) ^ fill(x, row - over)) & LOOK) != 0) return true;
        return false;
    }

    /** The cell {@code over} rows above an underside at {@code row}. */
    int underside(int row, int x, int over) {
        Part part = underside(row);
        return part.cells == null ? fill(x, row - over) : part.cells.at(Math.floorMod(x, part.cells.width), -over);
    }

    // ------------------------------------------------------------------ walls, corners and slopes

    /** One slope of the act: it starts one cell after level ground at {@code x, y} and ends {@code rise} rows higher. */
    private record Rise(View view, int x, int y, int width, int rise) { }

    /** A slope in place: which cells it covers and what they are. */
    record Slope(int x, int top, int width, int height, int[] words, boolean[] solid) {
        int at(int cx, int cy) { return words[(cy - top) * width + cx - x]; }
        boolean ground(int cx, int cy) { return solid[(cy - top) * width + cx - x]; }
        boolean covers(int cx, int cy) { return cx >= x && cx < x + width && cy >= top && cy < top + height; }
    }

    /**
     * Everything on the left side of a piece of ground. The right side is the same thing in a mirror:
     * its columns count from the other end, so column x of the level is column -1-x here.
     */
    final class Side {
        private final boolean mirrored;
        private final Map<Integer, Part> walls = new HashMap<>();
        private final Map<Long, Part> corners = new HashMap<>();
        private final Map<Long, Slope> placed = new HashMap<>();
        private final List<Rise> slopes = new ArrayList<>();

        private Side(boolean mirrored) { this.mirrored = mirrored; }

        private void forget() { walls.clear(); corners.clear(); placed.clear(); }
        private int real(int x) { return mirrored ? -1 - x : x; }
        private int inside(int x, int y) { return turned(fill(real(x), y), mirrored); }
        private int strip(int row, int x, int under) { return turned(surface(row, real(x), under), mirrored); }
        private int ceiling(int row, int x, int over) { return turned(underside(row, real(x), over), mirrored); }

        private View own() { return mirrored ? mirror : plain; }
        private Side opposite() { return mirrored ? left : right; }

        /**
         * The best part for this side, found together with the one for the other side: ground looks better when
         * both ends are the same thing, unless the act has a good one for each. {@code plain} is what is there anyway.
         */
        private Part either(Cutter found, java.util.function.Function<Side, Part> plain) {
            Side other = opposite();
            Part mine = found.cut(this, own(), 0), theirs = found.cut(this, other.own(), TURNED), simple = plain.apply(this);
            double each = price(mine) + price(found.cut(other, other.own(), 0)) + APART;
            double asHere = price(mine) + price(found.cut(other, own(), TURNED)), asThere = price(theirs) + price(found.cut(other, other.own(), 0));
            double least = Math.min(each, Math.min(asHere, asThere));
            if (simple != null && price(simple) + price(plain.apply(other)) <= least) return simple;
            if (least >= NEVER) return mine == null || theirs != null && theirs.cost < mine.cost ? theirs : mine;
            return asThere < Math.min(each, asHere) ? theirs : mine;
        }
        private static double price(Part part) { return part == null ? NEVER : part.cost; }

        private Part wallPart(int column) {
            return walls.computeIfAbsent(Math.floorMod(column, across), phase -> {
                Part best = either((side, view, extra) -> side.wallPart(view, phase, extra), side -> null);
                return best != null && best.cost < CUT + GOOD ? best : new Part(null, CUT);
            });
        }

        private Part wallPart(View from, int phase, double extra) {
            Part best = null;
            for (int high = act.side; high >= down; high /= 2) {
                int rows = high;
                Fits fits = (view, x, y) -> {
                    if (Math.floorMod(y, rows) != 0 || !view.ground(x, y - 1) || !view.ground(x, y + rows)) return false;
                    for (int cy = 0; cy < rows; cy++) {
                        if (!view.open(x - 1, y + cy) || (view.face(x, y + cy).mode & 2) == 0) return false;
                        for (int cx = 0; cx < wall; cx++) if (!view.ground(x + cx, y + cy)) return false;
                    }
                    return true;
                };
                Part part = choose(from, from.walls, phase, 0, new int[] {0, 0, wall, high}, wall, high, 0, fits,
                        (x, y) -> x == wall ? inside(phase + x, y) : EMPTY, Edge.SIDE, false, true, extra);
                if (part != null && (best == null || part.cost < best.cost)) best = part;
                if (high == 1) break;
            }
            return best;
        }

        /** The cell {@code in} columns inside a wall whose outermost column is {@code column}. */
        private int wallCell(int column, int in, int y) {
            Part part = wallPart(column);
            return part.cells == null ? inside(column + in, y) : part.cells.at(in, Math.floorMod(y, part.cells.height));
        }

        private static final int TOP = 0, BOTTOM = 1, HOLLOW = 2, OVERHANG = 3;

        private Part corner(int type, int column, int row) {
            int px = Math.floorMod(column, across), py = Math.floorMod(row, down);
            return corners.computeIfAbsent((long) type << 40 | (long) px << 20 | py, ignored -> switch (type) {
                case TOP -> top(px, py);
                case BOTTOM -> bottom(px, py);
                case HOLLOW -> hollow(px, py);
                default -> overhang(px, py);
            });
        }

        private Part top(int px, int py) {
            Fits fits = (view, x, y) -> {
                if (!view.open(x, y - 1) || !view.open(x - 1, y - 1)) return false;
                for (int cy = 0; cy < depth; cy++) {
                    if (!view.open(x - 1, y + cy) || cy > 0 && (view.face(x, y + cy).mode & 2) == 0) return false;
                    for (int cx = 0; cx < wall; cx++) if (!view.ground(x + cx, y + cy)) return false;
                }
                for (int cx = 0; cx < wall; cx++) if (!view.open(x + cx, y - 1)) return false;
                Face last = view.face(x + wall - 1, y);
                return last.solid && last.end[15] == 16 && usual(last.height(true)) && (last.mode & 1) != 0;
            };
            return either((side, view, extra) -> choose(view, view.walls, px, py, new int[] {0, -1, wall, depth + 1}, wall, depth, 0, fits, side.aroundTop(px, py), Edge.TOP_CORNER, false, false, extra),
                    side -> side.plainPart((x, y) -> side.strip(py, px + x, y), wall, depth, 0, side.aroundTop(px, py), Edge.TOP_CORNER, SAWN));
        }
        private Around aroundTop(int px, int py) { return (x, y) -> x == wall ? strip(py, px + x, y) : y == depth ? wallCell(px, x, py + y) : EMPTY; }

        private Part bottom(int px, int py) {
            Fits fits = (view, x, y) -> {
                if (!view.open(x, y + 1) || !view.open(x - 1, y + 1)) return false;
                for (int cx = 0; cx < wall; cx++) for (int cy = 0; cy < soffit; cy++)
                    if (!view.ground(x + cx, y - cy) || !view.open(x + cx, y + 1) || !view.open(x - 1, y - cy)) return false;
                return (view.face(x, y).mode & 2) != 0;
            };
            return either((side, view, extra) -> choose(view, view.walls, px, py, new int[] {0, 1 - soffit, wall, soffit}, wall, soffit, 1 - soffit, fits, side.aroundBottom(px, py), Edge.BOTTOM_CORNER, false, false, extra),
                    side -> {
                        Part along = side.plainPart((x, y) -> side.ceiling(py, px + x, -y), wall, soffit, 1 - soffit, side.aroundBottom(px, py), Edge.BOTTOM_CORNER, SAWN);
                        Part down = side.plainPart((x, y) -> side.wallCell(px, x, py + y), wall, soffit, 1 - soffit, side.aroundBottom(px, py), Edge.BOTTOM_CORNER, SAWN);
                        return down.cost < along.cost ? down : along;
                    });
        }
        private Around aroundBottom(int px, int py) { return (x, y) -> x == wall ? ceiling(py, px + x, -y) : y == -soffit ? wallCell(px, x, py + y) : EMPTY; }

        /** Where a surface runs into the foot of a wall. */
        private Part hollow(int px, int py) {
            return either((side, view, extra) -> choose(view, view.hollows, px, py, new int[] {0, 0, wall, depth}, wall, depth, 0, (from, x, y) -> solidArea(from, x, y, 0), side.aroundHollow(px, py), Edge.NONE, false, false, extra),
                    side -> {
                        Around around = side.aroundHollow(px, py);
                        Part best = side.plainPart((x, y) -> side.inside(px + x, py + y), wall, depth, 0, around, Edge.NONE, BARE);
                        Part down = side.plainPart((x, y) -> side.wallCell(px, x, py + y), wall, depth, 0, around, Edge.NONE, BARE + .02);
                        if (down.cost < best.cost) best = down;
                        Part along = side.plainPart((x, y) -> side.strip(py, px + x, y), wall, depth, 0, around, Edge.NONE, BARE + .1);
                        return along.cost < best.cost ? along : best;
                    });
        }
        private Around aroundHollow(int px, int py) { return (x, y) -> y == -1 ? wallCell(px, x, py - 1) : x == -1 ? strip(py, px - 1, y) : inside(px + x, py + y); }

        /** Where a wall ends at an underside. */
        private Part overhang(int px, int py) {
            return either((side, view, extra) -> choose(view, view.overhangs, px, py, new int[] {0, 1 - soffit, wall, soffit}, wall, soffit, 1 - soffit, (from, x, y) -> solidArea(from, x, y, 1 - soffit), side.aroundOverhang(px, py), Edge.NONE, false, false, extra),
                    side -> side.plainPart((x, y) -> side.inside(px + x, py + y), wall, soffit, 1 - soffit, side.aroundOverhang(px, py), Edge.NONE, BARE));
        }
        private Around aroundOverhang(int px, int py) { return (x, y) -> y == 1 ? wallCell(px, x, py + 1) : x == -1 ? ceiling(py, px - 1, -y) : inside(px + x, py + y); }

        private boolean solidArea(View view, int x, int y, int firstRow) {
            for (int cy = firstRow; cy < firstRow + (firstRow == 0 ? depth : soffit); cy++) for (int cx = 0; cx < wall; cx++)
                if (!view.ground(x + cx, y + cy)) return false;
            return true;
        }

        /** A part made of what lies next to it, for corners the act does not have. */
        private Part plainPart(Around cells, int wide, int high, int firstRow, Around around, Edge edge, double extra) {
            int[] words = new int[wide * (high + 2)];
            for (int i = 0; i < words.length; i++) {
                int y = firstRow - 1 + i / wide;
                words[i] = y < firstRow || y >= firstRow + high ? EMPTY : cells.at(i % wide, y);
            }
            if (firstRow == 0) for (int x = 0; x < wide; x++) words[x] = cells.at(x, -1);
            return new Part(new Swatch(0, firstRow - 1, wide, high + 2, words), extra + cost(cells, wide, high, firstRow, around, edge, false, false));
        }

        // The level's own columns from here on.

        int wall(int column, int in, int y) { return turned(wallCell(real(column), in, y), mirrored); }
        int outerTop(int column, int row, int in, int under) { return turned(corner(TOP, real(column), row).cells.at(in, under), mirrored); }
        int outerBottom(int column, int row, int in, int over) { return turned(corner(BOTTOM, real(column), row).cells.at(in, -over), mirrored); }
        int innerTop(int column, int row, int in, int under) { return turned(corner(HOLLOW, real(column), row).cells.at(in, under), mirrored); }
        int innerBottom(int column, int row, int in, int over) { return turned(corner(OVERHANG, real(column), row).cells.at(in, -over), mirrored); }

        // ------------------------------------------------------------------ slopes

        private void findSlopes() {
            var seen = new java.util.HashSet<List<Integer>>();
            for (View view : List.of(mirrored ? mirror : plain, mirrored ? plain : mirror)) for (int[] at : view.tops) {
                if (!view.level(at[0], at[1]) || view.level(at[0] + 1, at[1])) continue;
                Rise rise = trace(view, at[0], at[1]);
                if (rise == null) continue;
                var words = new ArrayList<Integer>();
                for (int y = rise.y - rise.rise; y < rise.y + depth; y++) for (int x = 0; x < rise.width; x++) words.add(view.word(rise.x + 1 + x, y));
                if (seen.add(words)) slopes.add(rise);
            }
        }

        /** Follows the surface uphill from the last level cell until it is level again. */
        private Rise trace(View view, int x, int y) {
            int row = y, height = surfaceHeight;
            for (int wide = 1; wide <= LONGEST_SLOPE + 1; wide++) {
                int cx = x + wide, next = Integer.MIN_VALUE;
                for (int cy = row - 1; cy <= row + 1 && next == Integer.MIN_VALUE; cy++) {
                    if (!view.ground(cx, cy) || !view.open(cx, cy - 1)) continue;
                    Face face = view.face(cx, cy);
                    if ((face.mode & 1) == 0 || !carries(face) || Math.abs((row - cy) * 16 + face.height(false) - height) > 3) continue;
                    next = cy;
                }
                if (next == Integer.MIN_VALUE) return null;
                if (view.level(cx, next)) return next < y && wide > 1 ? new Rise(view, x, y, wide - 1, y - next) : null;
                Face face = view.face(cx, next);
                if (face.height(true) < face.height(false) - 1 || Math.abs((byte) face.angle) > STEEPEST) return null;
                for (int cy = next + 1; cy < y + depth; cy++) if (!view.ground(cx, cy)) return null;
                row = next;
                height = face.height(true);
            }
            return null;
        }

        private boolean carries(Face face) {
            for (int x = 0; x < 16; x++) if (face.top[x] == 16 || face.end[x] != 16) return false;
            return true;
        }

        /**
         * A slope from ground at row {@code low} up to ground {@code rise} rows higher that ends near
         * {@code column}, no wider than {@code room} cells; null when the act has none that fits.
         */
        Slope slope(int column, int low, int rise, int room) {
            int end = mirrored ? -column : column;
            long key = (long) Math.floorMod(end, across) << 32 | (long) Math.floorMod(low, down) << 24 | (long) rise << 12 | Math.min(room, LONGEST_SLOPE + across);
            Slope found = placed.computeIfAbsent(key, ignored -> bestSlope(Math.floorMod(end, across), Math.floorMod(low, down), rise, Math.min(room, LONGEST_SLOPE + across)));
            if (found.width == 0) return null;
            // Found for the first block of the map; moved to where it was asked for.
            int moveX = end - Math.floorMod(end, across), moveY = low - Math.floorMod(low, down);
            int first = found.x + moveX;
            if (!mirrored) return new Slope(first, found.top + moveY, found.width, found.height, found.words, found.solid);
            int[] words = new int[found.words.length];
            boolean[] solid = new boolean[words.length];
            for (int i = 0; i < words.length; i++) {
                int from = i / found.width * found.width + found.width - 1 - i % found.width;
                words[i] = turned(found.words[from], true);
                solid[i] = found.solid[from];
            }
            return new Slope(-first - found.width, found.top + moveY, found.width, found.height, words, solid);
        }

        private Slope bestSlope(int end, int low, int rise, int room) {
            Slope best = new Slope(0, 0, 0, 0, new int[0], new boolean[0]);
            double least = SLOPE_FIT;
            for (Rise slope : slopes) {
                if (slope.rise != rise || slope.width > room || Math.floorMod(slope.y - low, down) != 0) continue;
                View view = slope.view;
                int phase = Math.floorMod(slope.x + 1, across), start = end - slope.width;
                // The nearest place in a block where the act has it.
                int shift = Math.floorMod(phase - start, across);
                if (shift > across / 2) shift -= across;
                start += shift;
                if (end - start > room) continue;
                int first = start, high = rise + depth;
                Around cells = (x, y) -> view.word(slope.x + 1 + x, slope.y - rise + y);
                Around around = (x, y) -> {
                    if (x < 0) return y < rise ? EMPTY : strip(low, first - 1, y - rise);
                    if (x >= slope.width) return y < depth ? strip(low - rise, first + slope.width, y) : inside(first + slope.width, low - rise + y);
                    return y >= high ? inside(first + x, low - rise + y) : EMPTY;
                };
                double seams = 0;
                for (int y = 0; y < high; y++) {
                    if (y >= rise) seams += seam(around.at(-1, y), cells.at(0, y), false);
                    seams += seam(cells.at(slope.width - 1, y), around.at(slope.width, y), false);
                }
                for (int x = 0; x < slope.width; x++) seams += seam(cells.at(x, high - 1), around.at(x, high), true);
                double cost = seams / (high + depth + slope.width) + .01 * Math.abs(shift) + (view.mirrored == mirrored ? 0 : TURNED / 2);
                if (cost >= least) continue;
                least = cost;
                Swatch cut = cut(view, slope.x + 1, slope.y, new int[] {0, -rise - 1, slope.width, high + 1});
                boolean[] solid = new boolean[cut.words.length];
                for (int i = 0; i < solid.length; i++) solid[i] = view.ground(slope.x + 1 + i % slope.width, slope.y - rise - 1 + i / slope.width);
                best = new Slope(start, low - rise - 1, slope.width, high + 1, cut.words, solid);
            }
            return best;
        }
    }

    // ------------------------------------------------------------------ what a cell ends up as

    /** Gives a cell on the outside of the ground something to stand on or bump into. */
    int solid(int word) {
        if (word == EMPTY) return word;
        Face face = act.face(word);
        if (!face.solid) return word & LOOK | SOLID | WHOLE;
        return word & LOOK | SOLID | (face.bothTracks ? 0 : BOTH);
    }
}
