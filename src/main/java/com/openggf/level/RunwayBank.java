package com.openggf.level;

import com.openggf.sprites.playable.AbstractPlayableSprite;

/**
 * One period of decoded floor shapes. The outgoing scene retains these
 * references alongside its picture, never a level, runtime or ROM reader.
 */
final class RunwayBank {
    private static final int CELL = Chunk.CHUNK_WIDTH;
    private final int row;
    private final SolidTile[] shapes;
    private final boolean[] flipped;
    private final int straightStart, straightLength;

    static RunwayBank of(LevelManager level, LevelRunway.Strip strip, int topBit) {
        var recipe = strip.recipe();
        if (recipe.floorY() == 0) return null;
        int count = recipe.sourceWidth() / CELL;
        var tiles = new SolidTile[count];
        var flips = new boolean[count];
        for (int i = 0; i < count; i++) {
            var desc = strip.chunkAt(recipe.left() + i * CELL, recipe.floorY());
            var shape = level.getSolidTileForChunkDesc(desc, topBit);
            if (shape == null || desc.getVFlip()) return null;
            for (int j = 0; j < CELL; j++) if (shape.getHeightAt((byte) j) <= 0) return null;
            tiles[i] = shape;
            flips[i] = desc.getHFlip();
        }
        return new RunwayBank(recipe.floorY(), tiles, flips);
    }

    private RunwayBank(int row, SolidTile[] shapes, boolean[] flipped) {
        this.row = row;
        this.shapes = shapes;
        this.flipped = flipped;
        // Look across the wrap too. A level patch can straddle the ends.
        int run = 0, best = 0, start = 0, previous = -1;
        for (int i = 0; i < 2 * shapes.length; i++) {
            var shape = shapes[i % shapes.length];
            int height = shape.getHeightAt((byte) 0);
            int angle = shape.getAngle();
            boolean flat = height > 0 && (angle == 0 || (angle & 1) != 0);
            for (int j = 1; flat && j < CELL; j++) flat = shape.getHeightAt((byte) j) == height;
            if (!flat || previous != height) run = 0;
            previous = height;
            if (flat) run += CELL;
            if (run > best) {
                best = run;
                start = (i + 1) * CELL - run;
            }
        }
        straightStart = start;
        straightLength = best;
    }

    boolean isFlat() { return straightLength >= shapes.length * CELL; }

    boolean canDepart(int x, AbstractPlayableSprite runner) {
        int stride = Math.ceilDiv(runner.getMax(), 256);
        int span = 2 * (runner.getXRadius() + stride);
        // If the bank has a long straight, leave both feet on it for the
        // admission step and the last input. A continuous grade has no
        // such window. It still leaves at the same recurring running pose.
        return straightLength < span + stride
                || Math.floorMod(x - runner.getXRadius() - straightStart, shapes.length * CELL) + span < straightLength;
    }

    /** Sonic_CheckFloor (s2.asm:44036-44078) checks X plus and minus
     * x_radius and takes the smaller distance, i.e. the higher contact. */
    int surface(int x, int radius) {
        return Math.min(floor(x - radius), floor(x + radius));
    }

    private int floor(int x) {
        int index = Math.floorMod(Math.floorDiv(x, CELL), shapes.length);
        int column = Math.floorMod(x, CELL);
        return row + CELL - shapes[index].getHeightAt((byte) (flipped[index] ? CELL - 1 - column : column));
    }
}
