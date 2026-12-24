package com.openggf.editor.ground;

/** Ready pieces of ground, measured in 16x16 cells. */
public enum GroundShape {
    /** Level ground, one cell at a time. */
    FLAT(1, 1),
    /** Climbs one cell over four. */
    GENTLE(4, 1),
    /** Climbs as far as it goes. */
    STEEP(2, 2),
    /** A bump with rounded ends, gentle enough to walk over from a standstill in every game. */
    HILL(8, 2),
    /** Two quarter circles with the ground between them. */
    HALF_PIPE(8, 4),
    /** Hangs from the top of its cell. */
    CEILING(1, 1);

    private final int columns, rows;

    GroundShape(int columns, int rows) { this.columns = columns; this.rows = rows; }

    public int columns() { return columns; }
    public int rows() { return rows; }
    /** Shapes of one cell can be drawn along like a brush. */
    public boolean brush() { return columns == 1; }

    /** Whether a pixel of the piece is solid; {@code across} and {@code down} turn it over. */
    public boolean solid(int x, int y, boolean across, boolean down) {
        int width = columns * GroundProfile.SIZE, height = rows * GroundProfile.SIZE;
        double at = (across ? width - 1 - x : x) + .5, row = (down ? height - 1 - y : y) + .5;
        return switch (this) {
            case FLAT -> true;
            case CEILING -> row < height / 2.0;
            case GENTLE, STEEP -> height - row < Math.ceil((at + .5) * height / width);
            case HILL -> row > height - climb(Math.min(at, width - at), width / 2.0, HILL_ROUND, height - 8);
            case HALF_PIPE -> {
                double reach = at - width / 2.0;
                yield row > Math.sqrt(Math.max(0, height * (double) height - reach * reach)) - 1;
            }
        };
    }

    private static final double HILL_ROUND = 16;

    /** How high a slope is after {@code at} pixels when it bends in, runs straight and bends out again. */
    private static double climb(double at, double length, double round, double height) {
        double steep = height / (length - round), left = length - at;
        if (at < round) return steep * at * at / (2 * round);
        return left < round ? height - steep * left * left / (2 * round) : steep * (at - round / 2);
    }

    GroundProfile cell(int column, int row, boolean across, boolean down) {
        return cell((x, y) -> solid(column * GroundProfile.SIZE + x, row * GroundProfile.SIZE + y, across, down));
    }

    interface Mask { boolean solid(int x, int y); }

    /** Reads a cell column by column. Ground that fills a column's lower end wins over what hangs above it. */
    static GroundProfile cell(Mask mask) {
        int[] heights = new int[GroundProfile.SIZE];
        for (int x = 0; x < heights.length; x++) {
            int up = 0, down = 0;
            while (up < GroundProfile.SIZE && mask.solid(x, GroundProfile.SIZE - 1 - up)) up++;
            while (down < GroundProfile.SIZE && mask.solid(x, down)) down++;
            heights[x] = up > 0 ? up : -down;
        }
        return GroundProfile.of(heights);
    }
}
