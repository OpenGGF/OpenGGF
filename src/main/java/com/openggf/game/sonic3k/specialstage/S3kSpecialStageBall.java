package com.openggf.game.sonic3k.specialstage;

import static com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageConstants.PLAYER_SCREEN_CENTER_X;
import static com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageConstants.PLAYER_SCREEN_CENTER_Y;

/**
 * The camera in sub_953E (sonic3k.asm:11923-11944), pitched down 45 degrees by
 * sub_950C (sonic3k.asm:11903-11917) and sub_A206 (sonic3k.asm:13411-13431).
 * The foot of the runner is on the ball of radius $800, loc_9010 (sonic3k.asm:11471-11477).
 *
 * <p>The pictures give us the remaining dimensions. Read a column as latitude and
 * a row as longitude, five degrees per cell. At radius 8.06 in units of $100 the
 * centres of the spheres reproduce every nonzero depth word in the 23 tables.
 * TestSonic3kSpecialStageWidescreen measures both directions against the ROM.</p>
 */
final class S3kSpecialStageBall {
    static final double RADIUS = 0x800;
    static final double CENTRES = 8.06 * 0x100;
    static final double DOWN = 0x980, AHEAD = 0x100, FOCAL = 0x100;
    static final double CELL = Math.PI / 36, TURN = Math.PI / 16;
    static final double PITCH = Math.sqrt(0.5);
    static final double TANGENT_SQUARED = DOWN * DOWN + AHEAD * AHEAD - RADIUS * RADIUS;

    // Change in the normal's projection half a cell either side of the horizon.
    static final double HALF_CELL = Math.sqrt(TANGENT_SQUARED) * Math.sin(CELL / 2);

    private final double cos, sin, roll;
    private final boolean turning, mirror;

    private S3kSpecialStageBall(double steps, double roll, boolean mirror) {
        double turn = steps * TURN;
        cos = Math.cos(turn);
        sin = Math.sin(turn);
        this.roll = roll;
        this.turning = steps != 0;
        this.mirror = mirror;
    }

    /** Draw_SSSprites (sonic3k.asm:12302-12360). Two cells of travel or a quarter turn. */
    static S3kSpecialStageBall perspective(int frame) {
        return frame < 16 ? new S3kSpecialStageBall(0, (frame & 7) / 8.0, false)
                : new S3kSpecialStageBall(frame - 15, 0, false);
    }

    /** A continuous heading, in the same units as the player's angle byte. */
    static S3kSpecialStageBall at(double angle) {
        return new S3kSpecialStageBall(angle / 8, 0, false);
    }

    /** Facing is the component of the camera position along the cell's outward normal. */
    record Projection(double x, double y, double depth, double facing) {
        int word() { return (int) (depth / 16); }

        boolean behind() { return facing < RADIUS; }

        // A far-side sprite can still show above the limb. The upper, outer
        // corner is the last point of its bounding box to go behind the ball.
        boolean hidden(int halfWidth) {
            if (!behind()) return false;
            double dx = (Math.abs(x - PLAYER_SCREEN_CENTER_X) + halfWidth) / FOCAL;
            double row = (y - halfWidth - PLAYER_SCREEN_CENTER_Y) / FOCAL;
            return discriminant(dx, row) > 0;
        }
    }

    Projection project(double across, double ahead) {
        double u = across * CELL, v = (ahead - roll) * CELL;
        double i = Math.sin(u), j = Math.cos(u) * Math.sin(v), k = Math.cos(u) * Math.cos(v);
        return project(i, j, k);
    }

    /**
     * The ROM measures latitude across the screen, so north and south use a different
     * pole from east and west. Blend the two unit vectors' squared components while
     * turning. Their squares still add to one, and there is no seam at a quarter turn.
     * The shared functions in spheres/surface.glsl solve these equations in reverse.
     */
    Projection cell(double east, double north) {
        double u = east * CELL, v = north * CELL;
        double a = Math.sin(u), b = Math.sin(v);
        return project(a * Math.sqrt(1 - sin * sin * b * b),
                b * Math.sqrt(1 - cos * cos * a * a), Math.cos(u) * Math.cos(v));
    }

    private Projection project(double i, double j, double k) {
        double forward = j * cos - i * sin;
        double x = CENTRES * (i * cos + j * sin);
        double y = DOWN - CENTRES * k, z = AHEAD + CENTRES * forward;
        double depth = PITCH * (y + z);
        return new Projection(PLAYER_SCREEN_CENTER_X + FOCAL * x / depth,
                PLAYER_SCREEN_CENTER_Y + FOCAL * (y - z) / (y + z), depth, DOWN * k - AHEAD * forward);
    }

    /**
     * The nine Enigma maps run in reverse order on turns. The other half of the turn
     * uses the reflection of the first, including the middle picture at 45 degrees.
     * The two rolling maps differ by half a palette step.
     */
    static S3kSpecialStageBall floor(int picture) {
        if (picture < 2) return new S3kSpecialStageBall(0, picture / 8.0, false);
        return new S3kSpecialStageBall(picture <= 5 ? picture - 1 : 9 - picture, 0, picture <= 5);
    }

    private static double discriminant(double dx, double row) {
        double b = PITCH * (DOWN + AHEAD + row * (DOWN - AHEAD));
        return b * b - (1 + row * row + dx * dx) * TANGENT_SQUARED;
    }

    /** How many lines there are above the horizon's highest point. */
    static int skyLines() {
        int line = 0;
        while (discriminant(0, (line + 1.0 - PLAYER_SCREEN_CENTER_Y) / FOCAL) < 0) line++;
        return line;
    }

    /** Intersect the ray with the near surface and undo the turn. Zero lets the stars through. */
    int index(int x, int y) {
        // One sampling convention for all nine maps, measured at 1/16-dot intervals.
        double dx = (x + 0.5 - PLAYER_SCREEN_CENTER_X) / FOCAL;
        if (mirror) dx = -dx;
        double row = (y + 5.0 / 16 - PLAYER_SCREEN_CENTER_Y) / FOCAL;
        double discriminant = discriminant(dx, row);
        if (discriminant < 0) return 0;
        double dy = PITCH * (1 + row), dz = PITCH * (1 - row);
        double t = TANGENT_SQUARED / (DOWN * dy + AHEAD * dz + Math.sqrt(discriminant));
        double right = t * dx, forward = t * dz - AHEAD, up = DOWN - t * dy;
        double u = Math.asin((right * cos - forward * sin) / RADIUS) / CELL;
        double v = Math.atan2(forward * cos + right * sin, up) / CELL;
        // Rotate_SSPal (sonic3k.asm:11053-11079) moves the colours, not these indices.
        int column = (int) Math.floor(u);
        if (!turning) return 8 + ((4 * column + (int) Math.floor(-4 * (v + roll))) & 7);
        return 11 + 4 * ((column + (int) Math.floor(-v)) & 1);
    }
}
