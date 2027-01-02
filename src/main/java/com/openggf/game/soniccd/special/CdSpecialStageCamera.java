package com.openggf.game.soniccd.special;

/**
 * The floor projection in both directions, in the original 256 by 224 dots.
 * ObjSonic_Init (scddisasm/src/Special Stage/Objects/Sonic/Main.asm:137-155) sets pitch
 * to a quarter turn and it stays there. In GenGfxTraceTbl (scddisasm/src/Special Stage/Sub.asm:2399-2557)
 * the cosine terms vanish and FOV times the sine reads back as the signed word -32768.
 * The eye is 64 map dots behind Sonic, at one eighth of his Z. The two endpoints are
 * 255 dots apart but the operation steps through them in 256 columns.
 */
record CdSpecialStageCamera(double x, double y, double height, double sin, double cos) {
    static final int FOCAL = CdSpecialStageView.FOV;
    static final int BEHIND = FOCAL + CdSpecialStageView.CENTER;
    static final int HORIZON = CdSpecialStageScreen.HEIGHT - CdStampFloor.IMAGE_HEIGHT;
    static final double STEP = (CdStampFloor.IMAGE_WIDTH - 1.0) / CdStampFloor.IMAGE_WIDTH;

    /** The angle is in the program's 512ths of a turn, including any fractional part. */
    static CdSpecialStageCamera at(double x, double y, double z, double yaw) {
        double angle = yaw * (2 * Math.PI / 512);
        return new CdSpecialStageCamera(x, y, z / 8, Math.sin(angle), Math.cos(angle));
    }

    record Point(double x, double y) {}
    record Projection(double x, double y, double depth) {}

    /** Map point sampled by a column below the horizon. The first three rows are blanked by the program. */
    Point floor(double column, double row) {
        double scale = height / (row - HORIZON);
        double across = (FOCAL - column * STEP) * scale;
        double ahead = FOCAL * scale - BEHIND;
        return new Point(x + cos * across + sin * ahead, y + sin * across - cos * ahead);
    }

    /** Rise above the map in map dots. Non-positive depth is behind the eye. */
    Projection project(double mapX, double mapY, double rise) {
        double dx = x - mapX, dy = y - mapY;
        // The disc's tabulated sine and cosine need not form a unit vector.
        double length2 = sin * sin + cos * cos;
        double depth = BEHIND + (cos * dy - sin * dx) / length2;
        double across = (cos * dx + sin * dy) / length2;
        return new Projection((FOCAL + FOCAL * across / depth) / STEP,
                HORIZON + FOCAL * (height - rise) / depth, depth);
    }
}
