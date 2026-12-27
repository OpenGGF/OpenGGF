package com.openggf.editor.canvas;

import java.util.ArrayList;
import java.util.List;

/** How a drag in ring mode lays rings out. */
public enum RingTool {
    ONE, LINE, ARC, CIRCLE;

    public static final int MIN_SPACING = 12, MAX_SPACING = 96, SPACING_STEP = 4;
    /** Native ring rows sit 24 pixels apart. */
    public static final int DEFAULT_SPACING = 24;
    /** How far an arc bows out, in eighths of the straight distance; positive bows upwards. */
    public static final int MAX_BEND = 4, DEFAULT_BEND = 3;
    public static final int MAX_RINGS = 128;

    public RingTool next(int direction) { return values()[Math.floorMod(ordinal() + direction, values().length)]; }

    /**
     * Ring centres for a drag from {@code (x0, y0)} to {@code (x1, y1)}. A line keeps the exact
     * spacing; an arc and a circle spread their rings evenly at about that spacing. A circle is
     * centred on the start of the drag.
     */
    public List<int[]> points(int x0, int y0, int x1, int y1, int spacing, int bend) {
        double distance = Math.hypot(x1 - x0, y1 - y0);
        var points = new ArrayList<int[]>();
        if (this == ONE || distance < 1) {
            add(points, x0, y0);
            return points;
        }
        switch (this) {
            case LINE -> {
                int count = Math.min(MAX_RINGS, (int) Math.floor(distance / spacing + 1e-6) + 1);
                for (int i = 0; i < count; i++) add(points, x0 + (x1 - x0) / distance * spacing * i, y0 + (y1 - y0) / distance * spacing * i);
            }
            case ARC -> arc(points, x0, y0, x1, y1, distance, spacing, bend);
            case CIRCLE -> {
                int count = Math.clamp(Math.round(2 * Math.PI * distance / spacing), 3, MAX_RINGS);
                for (int i = 0; i < count; i++) {
                    double angle = 2 * Math.PI * i / count - Math.PI / 2;
                    add(points, x0 + Math.cos(angle) * distance, y0 + Math.sin(angle) * distance);
                }
            }
            default -> { }
        }
        return points;
    }

    private static void arc(List<int[]> points, int x0, int y0, int x1, int y1, double chord, int spacing, int bend) {
        double rise = chord * bend / 8;
        if (bend == 0) {
            int gaps = Math.clamp(Math.round(chord / spacing), 1, MAX_RINGS - 1);
            for (int i = 0; i <= gaps; i++) add(points, x0 + (x1 - x0) * i / (double) gaps, y0 + (y1 - y0) * i / (double) gaps);
            return;
        }
        // A circle through both ends whose middle stands `rise` pixels off the straight line.
        double radius = (chord * chord / 4 + rise * rise) / (2 * Math.abs(rise));
        double half = 2 * Math.atan2(2 * Math.abs(rise), chord);
        double ux = (x1 - x0) / chord, uy = (y1 - y0) / chord;
        // The bow's normal always points up the screen for a positive bend, whichever way the drag ran.
        double nx = uy, ny = -ux;
        if (ny > 0 || ny == 0 && nx < 0) { nx = -nx; ny = -ny; }
        if (rise < 0) { nx = -nx; ny = -ny; }
        double cx = (x0 + x1) / 2.0 + nx * (Math.abs(rise) - radius), cy = (y0 + y1) / 2.0 + ny * (Math.abs(rise) - radius);
        int gaps = Math.clamp(Math.round(2 * half * radius / spacing), 1, MAX_RINGS - 1);
        for (int i = 0; i <= gaps; i++) {
            double angle = -half + 2 * half * i / gaps;
            add(points, cx + (nx * Math.cos(angle) + ux * Math.sin(angle)) * radius, cy + (ny * Math.cos(angle) + uy * Math.sin(angle)) * radius);
        }
    }

    private static void add(List<int[]> points, double x, double y) { points.add(new int[] {(int) Math.round(x), (int) Math.round(y)}); }
}
