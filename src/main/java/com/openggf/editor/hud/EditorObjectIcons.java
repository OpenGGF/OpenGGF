package com.openggf.editor.hud;

import com.openggf.editor.welcome.EditorWelcomeOverlayPainter;

/** Small original pictures for things that have none of their own: the areas a player walks into, and a star. */
final class EditorObjectIcons {
    private EditorObjectIcons() { }

    private static final String[] CAMERA = {
            "...XXX....XXX...",
            "..X...X..X...X..",
            "..X.X.X..X.X.X..",
            "..X...X..X...X..",
            "...XXX....XXX...",
            "..XXXXXXXXXXX...",
            "..X.........X.XX",
            "..X.XX......XXXX",
            "..X.XX......XXXX",
            "..X.........X.XX",
            "..XXXXXXXXXXX...",
            "....X.....X.....",
            "...X.......X...."};
    private static final String[] MUSIC = {
            "......XXXXXXXXX.",
            "......XXXXXXXXX.",
            "......X.......X.",
            "......XXXXXXXXX.",
            "......X.......X.",
            "......X.......X.",
            "......X.......X.",
            "......X.......X.",
            "...XXXX....XXXX.",
            "..XXXXX...XXXXX.",
            "..XXXXX...XXXXX.",
            "...XXX.....XXX.."};
    private static final String[] WARP = {
            ".....XXXXXX.....",
            "...XX......XX...",
            "..X..........X..",
            "..X....X.....X..",
            ".X.....XX.....X.",
            ".X..XXXXXX....X.",
            ".X..XXXXXXX...X.",
            ".X..XXXXXX....X.",
            ".X.....XX.....X.",
            "..X....X.....X..",
            "..X..........X..",
            "...XX......XX...",
            ".....XXXXXX....."};
    private static final String[] CLAPPER = {
            "...........XXX..",
            "......XXX.XXXXX.",
            "..XXX..XXXX..X..",
            ".XXXXXX..X......",
            "..XX............",
            ".XXXXXXXXXXXXXX.",
            ".X.XX..XX..XX.X.",
            ".XXXXXXXXXXXXXX.",
            ".X............X.",
            ".X............X.",
            ".X............X.",
            ".XXXXXXXXXXXXXX."};
    /** A crate, for objects from a mod that brought no picture. */
    private static final String[] CRATE = {
            ".XXXXXXXXXXXX.",
            ".XX........XX.",
            ".X.X......X.X.",
            ".X..X....X..X.",
            ".X...X..X...X.",
            ".X....XX....X.",
            ".X....XX....X.",
            ".X...X..X...X.",
            ".X..X....X..X.",
            ".X.X......X.X.",
            ".XX........XX.",
            ".XXXXXXXXXXXX."};
    /** A dotted outline, for the game's own objects that never show themselves, such as layer switchers. */
    private static final String[] UNSEEN = {
            ".XX..XX..XX..",
            "X...........X",
            "X...........X",
            ".............",
            ".............",
            "X...........X",
            "X...........X",
            ".............",
            ".............",
            "X...........X",
            "X...........X",
            "..XX..XX..XX."};
    private static final String[] STAR = {
            "...X...",
            "...X...",
            "XXXXXXX",
            ".XXXXX.",
            "..XXX..",
            ".XX.XX.",
            ".X...X."};

    private static final String[] PENCIL = {
            "..........XX..",
            ".........X..X.",
            "........X....X",
            ".......XX...X.",
            "......X..X.X..",
            ".....X....X...",
            "....X....X....",
            "...X....X.....",
            "..X....X......",
            "..XX..X.......",
            ".XX.XX........",
            ".XXX..........",
            "XX............"};
    private static final String[] PENCIL_BODY = {
            "..............",
            "..........XX..",
            ".........XXXX.",
            ".........XXX..",
            ".......XX.X...",
            "......XXXX....",
            ".....XXXX.....",
            "....XXXX......",
            "...XXXX.......",
            "....XX........",
            "..............",
            "..............",
            ".............."};

    private static final String[] BIN = {
            "...XXX...",
            "XXXXXXXXX",
            ".........",
            ".XXXXXXX.",
            ".X.X.X.X.",
            ".X.X.X.X.",
            ".X.X.X.X.",
            ".X.X.X.X.",
            ".XXXXXXX."};

    static void bin(EditorHudCanvas c, float x, float y, float size, int color) { draw(c, BIN, x, y, size, size, 1, color); }

    /** Something the creator can draw. */
    static void pencil(EditorHudCanvas c, float x, float y, float w, float h, int color) {
        draw(c, PENCIL_BODY, x + w * .15f, y + h * .15f, w * .7f, h * .7f, 6, 0x8A6420);
        draw(c, PENCIL, x + w * .15f, y + h * .15f, w * .7f, h * .7f, 6, color);
    }

    /** {@code key} is null for an object of the game itself. */
    static void object(EditorHudCanvas c, String key, float x, float y, float w, float h) {
        String[] icon = switch (key) {
            case null -> UNSEEN;
            case "openggf:camera-zone" -> CAMERA;
            case "openggf:music-zone" -> MUSIC;
            case "openggf:warp" -> WARP;
            case "openggf:stageplay-trigger" -> CLAPPER;
            default -> CRATE;
        };
        // A little air, so the sign reads as one and not as the object's own art.
        draw(c, icon, x + w * .1f, y + h * .1f, w * .8f, h * .8f, 6, key == null ? EditorHudTheme.TEXT_FAINT : 0xA9C8FF);
    }

    static void star(EditorHudCanvas c, float x, float y, int color) {
        draw(c, STAR, x + 1, y + 1, 7, 7, 1, EditorHudTheme.SHADOW);
        draw(c, STAR, x, y, 7, 7, 1, color);
    }

    /** A sign of one colour as large as fits. */
    static void icon(EditorHudCanvas c, String[] rows, float x, float y, float w, float h, int color) { draw(c, rows, x, y, w, h, 6, color); }

    static void icon(EditorWelcomeOverlayPainter.CanvasPort c, String[] rows, float x, float y, float w, float h, int color) { draw(c::rect, rows, x, y, w, h, 6, color); }

    private interface Fill { void rect(float x, float y, float w, float h, int color, float alpha); }

    private static void draw(EditorHudCanvas c, String[] rows, float x, float y, float w, float h, int most, int color) { draw(c::rect, rows, x, y, w, h, most, color); }

    private static void draw(Fill c, String[] rows, float x, float y, float w, float h, int most, int color) {
        int scale = Math.clamp((int) Math.min(w / rows[0].length(), h / rows.length), 1, most);
        float left = Math.round(x + (w - rows[0].length() * scale) / 2), top = Math.round(y + (h - rows.length * scale) / 2);
        for (int row = 0; row < rows.length; row++) for (int from = rows[row].indexOf('X'), to; from >= 0; from = rows[row].indexOf('X', to)) {
            for (to = from; to < rows[row].length() && rows[row].charAt(to) == 'X'; to++) { }
            c.rect(left + from * scale, top + row * scale, (to - from) * scale, scale, color, 1);
        }
    }
}
