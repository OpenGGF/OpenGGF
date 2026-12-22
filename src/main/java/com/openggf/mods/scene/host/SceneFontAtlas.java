package com.openggf.mods.scene.host;

import com.openggf.mods.scene.SceneImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * The engine's outlined menu font ({@code pixel-font.png}, the same sheet {@code PixelFont}
 * uses) decoded once into a {@link SceneImage} so scene text batches with everything else.
 * Engine-internal.
 */
final class SceneFontAtlas {
    static final int CELL_W = 16;
    static final int CELL_H = 16;
    static final int GLYPH_W = 9;
    static final int GLYPH_H = 10;
    /** Rows below the baseline that descenders draw into; {@link #GLYPH_H} stays the line metric. */
    static final int DESCENDER = 2;
    /** Rows a glyph draws: the line height plus its descender. */
    static final int DRAW_H = GLYPH_H + DESCENDER;
    static final int ADVANCE = 10;
    private static final int OFFSET_X = 7;
    private static final int OFFSET_Y = 5;
    private static final String[] ROWS = {
            "ABCDEFGHIJKLMNOPQRSTUVWXYZ",
            "abcdefghijklmnopqrstuvwxyz",
            "0123456789_-+×÷=*/\\%@©®°#¦",
            "?¿!¡()[]{}<>«»:;‘’~`¬,.|£€",
            "$“”^&☺½¾&Δ"
    };

    private static final Map<Character, int[]> GLYPHS = new HashMap<>();

    static {
        for (int row = 0; row < ROWS.length; row++) {
            String chars = ROWS[row];
            for (int col = 0; col < chars.length(); col++) {
                GLYPHS.putIfAbsent(chars.charAt(col),
                        new int[] {col * CELL_W + OFFSET_X, row * CELL_H + OFFSET_Y});
            }
        }
        GLYPHS.putIfAbsent('\'', GLYPHS.get('’'));
        GLYPHS.putIfAbsent('"', GLYPHS.get('”'));
    }

    private static final class Shared {
        static final SceneFontAtlas ATLAS = load();
    }

    private final SceneImage image;

    private SceneFontAtlas(SceneImage image) {
        this.image = withDescenders(image);
    }

    /** One process-wide decoded atlas for canvases that do not hold their own (null if absent). */
    static SceneFontAtlas shared() {
        return Shared.ATLAS;
    }

    /** True when the atlas has a cell for {@code c}. */
    static boolean covers(char c) {
        return GLYPHS.containsKey(c);
    }

    static SceneFontAtlas load() {
        try (InputStream in = SceneFontAtlas.class.getClassLoader().getResourceAsStream("pixel-font.png")) {
            if (in == null) {
                return null;
            }
            return new SceneFontAtlas(ScenePng.decode(in.readAllBytes()));
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /*
     * The shared sheet's lowercase g, j, p, q and y sit on the baseline because the menu
     * font draws ten rows. Scene text draws two more rows, so it uses these forms, which
     * hang below the baseline into the sheet's spare cell padding. Fill rows only: the
     * outline is the fill grown by one pixel plus the fill two rows lower, the same rule
     * every glyph in the sheet follows. Engine menus keep reading the unchanged sheet.
     */
    private static final Map<Character, String[]> DESCENDER_FILLS = Map.of(
            'g', new String[] {"..######.", ".##...##.", ".##...##.", ".##...##.", "..######.", "......##.", "..#####.."},
            'j', new String[] {"......##.", "......##.", "......##.", "......##.", "......##.", ".##...##.", "..#####.."},
            'p', new String[] {".######..", ".##...##.", ".##...##.", ".##...##.", ".######..", ".##......", ".##......"},
            'q', new String[] {"..######.", ".##...##.", ".##...##.", ".##...##.", "..######.", "......##.", "......##."},
            'y', new String[] {".##...##.", ".##...##.", ".##...##.", ".##...##.", "..######.", "......##.", "..#####.."});
    /** First fill row of a descender form: the lowercase x-height. */
    private static final int X_HEIGHT_ROW = 3;
    private static final int J_DOT_ROW = 1;

    private static SceneImage withDescenders(SceneImage sheet) {
        int[] pixels = sheet.pixels().clone();
        int fill = 0, outline = 0;
        int[] a = GLYPHS.get('a');
        for (int y = 0; y < GLYPH_H; y++) for (int x = 0; x < GLYPH_W; x++) {
            int pixel = pixels[(a[1] + y) * sheet.width() + a[0] + x];
            if ((pixel >>> 24) == 0) continue;
            if ((pixel & 0xffffff) == 0) outline = pixel; else fill = pixel;
        }
        for (var entry : DESCENDER_FILLS.entrySet()) {
            int[] origin = GLYPHS.get(entry.getKey());
            if (origin[1] + DRAW_H > sheet.height()) return sheet;
            boolean[][] body = new boolean[DRAW_H][GLYPH_W];
            String[] rows = entry.getValue();
            for (int row = 0; row < rows.length; row++)
                for (int x = 0; x < GLYPH_W; x++) body[X_HEIGHT_ROW + row][x] = rows[row].charAt(x) == '#';
            if (entry.getKey() == 'j') { body[J_DOT_ROW][6] = true; body[J_DOT_ROW][7] = true; }
            for (int y = 0; y < DRAW_H; y++) for (int x = 0; x < GLYPH_W; x++) {
                int pixel = body[y][x] ? fill : edge(body, x, y) ? outline : 0;
                pixels[(origin[1] + y) * sheet.width() + origin[0] + x] = pixel;
            }
        }
        return new SceneImage(sheet.width(), sheet.height(), pixels);
    }

    private static boolean edge(boolean[][] body, int x, int y) {
        if (y >= 2 && body[y - 2][x]) return true;
        for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
            int ny = y + dy, nx = x + dx;
            if (ny >= 0 && ny < DRAW_H && nx >= 0 && nx < GLYPH_W && body[ny][nx]) return true;
        }
        return false;
    }

    SceneImage image() {
        return image;
    }

    /** Top-left of the glyph in the atlas, or null for characters the font lacks (drawn as gaps). */
    int[] glyph(char c) {
        return GLYPHS.get(c);
    }

    static int width(String text) {
        return text == null || text.isEmpty() ? 0 : text.length() * ADVANCE - 1;
    }
}
