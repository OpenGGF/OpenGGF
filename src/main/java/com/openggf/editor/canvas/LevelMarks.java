package com.openggf.editor.canvas;

import com.openggf.editor.persistence.FullLevelExporter;
import com.openggf.editor.selection.EditorPlacements.Box;

/**
 * The marks that belong to the level as a whole: where the player starts, how far the camera may
 * go and the water surface ({@code null} without water). Camera limits are stored as the lowest and
 * highest camera corner, so the visible right and bottom edges lie one screen beyond them.
 */
public record LevelMarks(int startX, int startY, int minX, int maxX, int minY, int maxY, Integer water,
                         int mapWidth, int mapHeight) {
    static final int SCREEN_WIDTH = 320, SCREEN_HEIGHT = 224;
    private static final int START_HALF_WIDTH = 10, START_HALF_HEIGHT = 19;

    /** What the player can see of the map. */
    public Box edges() {
        int right = Math.min(mapWidth, maxX + SCREEN_WIDTH), bottom = Math.min(mapHeight, maxY + SCREEN_HEIGHT);
        return new Box(minX, minY, Math.max(1, right - minX), Math.max(1, bottom - minY));
    }

    public Box start() { return new Box(startX - START_HALF_WIDTH, startY - START_HALF_HEIGHT, START_HALF_WIDTH * 2, START_HALF_HEIGHT * 2); }

    /** The start may be anywhere the player can see, which is up to one screen past the last camera corner. */
    LevelMarks withStart(int x, int y) {
        return new LevelMarks(FullLevelExporter.nearestStartX(minX, maxX, mapWidth, x), FullLevelExporter.nearestStartY(minY, maxY, mapHeight, y),
                minX, maxX, minY, maxY, water, mapWidth, mapHeight);
    }

    LevelMarks withWater(int y) {
        return new LevelMarks(startX, startY, minX, maxX, minY, maxY, Math.clamp(y, 0, mapHeight - 1), mapWidth, mapHeight);
    }

    /** Drags one side of the visible area, keeping at least one screen inside it. A start it would hide moves just into view. */
    LevelMarks withEdge(CanvasHit.Handle side, int position) {
        int x0 = minX, x1 = maxX, y0 = minY, y1 = maxY;
        switch (side) {
            case W -> x0 = Math.clamp(position, 0, maxX);
            case E -> x1 = Math.clamp(position - SCREEN_WIDTH, minX, Math.max(minX, mapWidth - SCREEN_WIDTH));
            case N -> y0 = Math.clamp(position, 0, maxY);
            case S -> y1 = Math.clamp(position - SCREEN_HEIGHT, minY, Math.max(minY, mapHeight - SCREEN_HEIGHT));
            default -> throw new IllegalArgumentException("A level edge is one side");
        }
        return new LevelMarks(startX, startY, x0, x1, y0, y1, water, mapWidth, mapHeight).withStart(startX, startY);
    }
}
