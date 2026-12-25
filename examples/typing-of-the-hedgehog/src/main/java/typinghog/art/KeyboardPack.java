package typinghog.art;

import com.openggf.mods.ui.PixelCanvas;
import typinghog.core.KeyLayout;
import typinghog.hub.model.TextArt;

/**
 * Sonic's keyboard (the Dreamcast nod), worn sideways along his back: a board about his height,
 * its rows running down his back (number row outermost, space bar against him). Keys glow as the
 * player types, on the key that types the character in the player's {@link KeyLayout} (so an
 * AZERTY player's A lights the key where QWERTY has Q): gold for a hit, red for a miss, fading
 * over {@link #GLOW_ROWS} rows.
 *
 * <p>Drawn for a Sonic facing right; {@code mirrored} flips it for one facing left.
 */
public final class KeyboardPack {
    static final int ROW_COUNT = 4;
    static final int KEY = 2;
    static final int PITCH = 3;
    public static final int WIDTH = 2 + ROW_COUNT * PITCH + 3 + 2;
    public static final int HEIGHT = 2 + 10 * PITCH + 3 + 2;
    static final int GLOW_ROWS = 14;

    // A Dreamcast-style board: light grey case outlined in black, dark keycaps (so a lit key reads).
    static final int OUTLINE = 0xFF101018;
    static final int CASE = 0xFFB4B8C6;
    static final int CASE_SHADE = 0xFF7E8294;
    static final int KEYCAP = 0xFF3A3E50;
    static final int KEY_TOP = 0xFF62677C;
    static final int HIT = 0xFFFFD84A;
    static final int MISS = 0xFFFF4A4A;

    /**
     * Keys per drawn row, number row first: the digits 1 to 0 of the number row (the key left of
     * 1 is not drawn) and the first ten keys of each letter row.
     */
    static final int COLUMNS = 10;
    private final int[] glow = new int[ROW_COUNT * COLUMNS];
    private final boolean[] missed = new boolean[ROW_COUNT * COLUMNS];
    private int spaceGlow;
    private boolean spaceMissed;
    private KeyLayout layout = KeyLayout.us();

    /** The layout whose keys light up (US QWERTY until set). */
    public void layout(KeyLayout value) { layout = value == null ? KeyLayout.us() : value; }

    /** A key the player pressed: {@code hit} when it was right. Characters no key types stay dark. */
    public void press(int codePoint, boolean hit) {
        if (codePoint == ' ') {
            spaceGlow = GLOW_ROWS;
            spaceMissed = !hit;
            return;
        }
        int at = layout.find(codePoint);
        if (at < 0) at = layout.find(Character.toLowerCase(codePoint));
        if (at < 0) return;
        int row = KeyLayout.row(at), column = KeyLayout.column(at) - (row == 0 ? 1 : 0);
        if (column < 0 || column >= COLUMNS) return;
        int key = row * COLUMNS + column;
        glow[key] = GLOW_ROWS;
        missed[key] = !hit;
    }

    /** Fades the glow one row. */
    public void tick() {
        for (int i = 0; i < glow.length; i++) if (glow[i] > 0) glow[i]--;
        if (spaceGlow > 0) spaceGlow--;
    }

    /** Draws the board with its top-left corner at {@code x, y}. */
    public void draw(PixelCanvas canvas, int x, int y, boolean mirrored) {
        paint((px, py, w, h, argb) -> canvas.fill(mirrored ? x + WIDTH - px - w : x + px, y + py, w, h, argb));
    }

    /** The unlit board as a picture, for the hub's Sonic. */
    public static TextArt.Picture picture() {
        int[] argb = new int[WIDTH * HEIGHT];
        new KeyboardPack().paint((px, py, w, h, colour) -> {
            for (int j = py; j < py + h; j++) for (int i = px; i < px + w; i++) argb[j * WIDTH + i] = colour;
        });
        return new TextArt.Picture(WIDTH, HEIGHT, argb);
    }

    private interface Fill { void fill(int x, int y, int w, int h, int argb); }

    private void paint(Fill fill) {
        fill.fill(0, 0, WIDTH, HEIGHT, OUTLINE);
        fill.fill(1, 1, WIDTH - 2, HEIGHT - 2, CASE);
        fill.fill(WIDTH - 2, 2, 1, HEIGHT - 3, CASE_SHADE);
        fill.fill(2, HEIGHT - 2, WIDTH - 3, 1, CASE_SHADE);
        for (int row = 0; row < ROW_COUNT; row++) {
            int cx = 2 + row * PITCH;
            for (int k = 0; k < COLUMNS; k++) {
                int cy = 2 + row + k * PITCH;
                if (cy + KEY > HEIGHT - 2) break;
                int key = row * COLUMNS + k;
                int colour = keyColour(glow[key], missed[key]);
                fill.fill(cx, cy, KEY, KEY, colour);
                if (glow[key] <= 0) fill.fill(cx, cy, 1, 1, KEY_TOP);
            }
        }
        // The space bar runs most of the board's length against Sonic's back, Enter beside the top.
        int sx = 2 + ROW_COUNT * PITCH;
        fill.fill(sx, 2 + 2 * PITCH, KEY, HEIGHT - 4 - 4 * PITCH, keyColour(spaceGlow, spaceMissed));
        fill.fill(sx, 2, KEY, PITCH + KEY, KEYCAP);
    }

    private static int keyColour(int rows, boolean miss) {
        if (rows <= 0) return KEYCAP;
        return blend(KEYCAP, miss ? MISS : HIT, rows / (double) GLOW_ROWS);
    }

    private static int blend(int from, int to, double t) {
        int r = (int) Math.round(((from >> 16) & 0xFF) * (1 - t) + ((to >> 16) & 0xFF) * t);
        int g = (int) Math.round(((from >> 8) & 0xFF) * (1 - t) + ((to >> 8) & 0xFF) * t);
        int b = (int) Math.round((from & 0xFF) * (1 - t) + (to & 0xFF) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }
}
