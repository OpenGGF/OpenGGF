package com.openggf.tools.modsdk;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Covers the visible pixels of a picture with as few 8x8 tiles as it can find. Sprite pieces may sit at any
 * pixel and overlap, so this beats a grid laid from the corner, which a 64-tile pose limit makes worthwhile.
 */
final class AirTilePacker {
    /** Most partial covers kept at each step of the thorough search. */
    private static final int BEAM_WIDTH = 1500;

    /** A row or column of up to four tiles, at a pixel position. */
    record Piece(int x, int y, int widthTiles, int heightTiles) { }

    private record Square(int x, int y) {
        Square flip() { return new Square(y, x); }
    }

    private AirTilePacker() { }

    /** Searches harder only when the quick arrangements need more than {@code budget} tiles and fewer might do. */
    static List<Piece> pack(boolean[][] mask, int budget) {
        List<Square> best = quickest(mask);
        // The search takes hours on a picture hundreds of pixels wide, which can't fit anyway.
        if (best.size() > budget && needsMoreThan(mask, budget)) return merge(best);
        if (best.size() > budget) best = fewer(best, split(mask, 0, 0, 2));
        // Starting from another side of the picture leaves different leftovers.
        for (int side = 0; side < 4 && best.size() > budget; side++) {
            boolean turned = (side & 1) != 0, upsideDown = side > 1;
            boolean[][] view = turned ? transpose(mask) : mask;
            if (upsideDown) view = Arrays.asList(view).reversed().toArray(boolean[][]::new);
            int height = view.length;
            best = fewer(best, beam(view).stream()
                    .map(square -> upsideDown ? new Square(square.x, height - 8 - square.y) : square)
                    .map(square -> turned ? square.flip() : square).toList());
        }
        return merge(best);
    }

    static int tiles(List<Piece> pieces) {
        return pieces.stream().mapToInt(piece -> piece.widthTiles * piece.heightTiles).sum();
    }

    /** Whether more than {@code budget} visible pixels are so far apart that no tile covers two of them. */
    private static boolean needsMoreThan(boolean[][] mask, int budget) {
        var apart = new ArrayList<Square>();
        for (int y = 0; y < mask.length; y++) for (int x = 0; x < mask[0].length; x++) {
            if (!mask[y][x]) continue;
            int px = x, py = y;
            if (apart.stream().anyMatch(other -> Math.abs(other.x - px) < 8 && Math.abs(other.y - py) < 8)) continue;
            apart.add(new Square(x, y));
            if (apart.size() > budget) return true;
        }
        return false;
    }

    private static List<Square> fewer(List<Square> a, List<Square> b) { return b.size() < a.size() ? b : a; }

    private static List<Square> quickest(boolean[][] mask) {
        return fewer(bands(mask), bands(transpose(mask)).stream().map(Square::flip).toList());
    }

    /** Fewest squares when they are arranged in horizontal bands. */
    private static List<Square> bands(boolean[][] mask) {
        int height = mask.length, width = mask[0].length;
        int[] fewest = new int[height + 1], depth = new int[height + 1];
        for (int y = height - 1; y >= 0; y--) {
            fewest[y] = Integer.MAX_VALUE;
            boolean[] columns = new boolean[width];
            for (int rows = 1; rows <= 8 && y + rows <= height; rows++) {
                for (int x = 0; x < width; x++) columns[x] |= mask[y + rows - 1][x];
                int count = fewest[y + rows];
                for (int x = 0; x < width; x++) if (columns[x]) { count++; x += 7; }
                if (count < fewest[y] || count == fewest[y] && rows == 8) { fewest[y] = count; depth[y] = rows; }
            }
        }
        var squares = new ArrayList<Square>();
        for (int y = 0; y < height; y += depth[y]) {
            boolean[] columns = new boolean[width];
            for (int row = 0; row < depth[y]; row++) for (int x = 0; x < width; x++) columns[x] |= mask[y + row][x];
            for (int x = 0; x < width; x++) if (columns[x]) { squares.add(new Square(x, y)); x += 7; }
        }
        return squares;
    }

    /** Tries every straight cut, to the given depth, packing each side its own way. */
    private static List<Square> split(boolean[][] mask, int left, int top, int depth) {
        List<Square> best = quickest(mask).stream().map(s -> new Square(s.x + left, s.y + top)).toList();
        if (depth == 0) return best;
        int height = mask.length, width = mask[0].length, step = depth == 2 ? 1 : 4;
        for (int cut = 8; cut < height - 7; cut += step) {
            var both = new ArrayList<>(split(Arrays.copyOfRange(mask, 0, cut), left, top, depth - 1));
            if (both.size() >= best.size()) break;
            both.addAll(split(Arrays.copyOfRange(mask, cut, height), left, top + cut, depth - 1));
            best = fewer(best, both);
        }
        boolean[][] columns = transpose(mask);
        for (int cut = 8; cut < width - 7; cut += step) {
            var both = new ArrayList<>(split(transpose(Arrays.copyOfRange(columns, 0, cut)), left, top, depth - 1));
            if (both.size() >= best.size()) break;
            both.addAll(split(transpose(Arrays.copyOfRange(columns, cut, width)), left + cut, top, depth - 1));
            best = fewer(best, both);
        }
        return best;
    }

    /**
     * Beam search. A square over the topmost, leftmost uncovered pixel can always start on that pixel's row,
     * so eight columns are the only choices at each step.
     */
    private static List<Square> beam(boolean[][] mask) {
        record State(long[] left, int count, State from, int x, int y) { }
        int height = mask.length, width = mask[0].length + 14, words = (width + 63) / 64, total = 0;
        long[] start = new long[height * words];
        for (int y = 0; y < height; y++) for (int x = 0; x < mask[0].length; x++) if (mask[y][x]) {
            start[y * words + (x + 7) / 64] |= 1L << (x + 7) % 64;
            total++;
        }
        List<State> states = List.of(new State(start, total, null, 0, 0));
        while (true) {
            Map<Integer, State> next = new HashMap<>();
            for (State state : states) {
                int word = 0;
                while (word < state.left.length && state.left[word] == 0) word++;
                if (word == state.left.length) {
                    var squares = new ArrayList<Square>();
                    for (State s = state; s.from != null; s = s.from) squares.add(new Square(s.x - 7, s.y));
                    return squares;
                }
                int y = word / words, x = word % words * 64 + Long.numberOfTrailingZeros(state.left[word]);
                for (int column = Math.max(0, x - 7); column <= x; column++) {
                    long[] left = state.left.clone();
                    int covered = 0;
                    for (int j = y; j < Math.min(height, y + 8); j++) for (int i = column; i < column + 8 && i < width; i++) {
                        long bit = 1L << i % 64;
                        int at = j * words + i / 64;
                        if ((left[at] & bit) != 0) { left[at] &= ~bit; covered++; }
                    }
                    next.putIfAbsent(Arrays.hashCode(left), new State(left, state.count - covered, state, column, y));
                }
            }
            states = next.values().stream().sorted(Comparator.comparingInt(State::count)).limit(BEAM_WIDTH).toList();
        }
    }

    /** Joins neighbouring squares into the row and column pieces a sprite mapping uses. */
    private static List<Piece> merge(List<Square> squares) {
        var pieces = new ArrayList<Piece>();
        Set<Square> left = new HashSet<>(squares);
        for (Square square : squares) {
            if (!left.contains(square)) continue;
            int width = 1, height = 1;
            while (width < 4 && left.contains(new Square(square.x + width * 8, square.y))) width++;
            if (width == 1) while (height < 4 && left.contains(new Square(square.x, square.y + height * 8))) height++;
            for (int i = 0; i < width; i++) for (int j = 0; j < height; j++)
                left.remove(new Square(square.x + i * 8, square.y + j * 8));
            pieces.add(new Piece(square.x, square.y, width, height));
        }
        return pieces;
    }

    private static boolean[][] transpose(boolean[][] mask) {
        boolean[][] turned = new boolean[mask[0].length][mask.length];
        for (int y = 0; y < mask.length; y++) for (int x = 0; x < turned.length; x++) turned[x][y] = mask[y][x];
        return turned;
    }
}
