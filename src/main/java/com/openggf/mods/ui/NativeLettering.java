package com.openggf.mods.ui;

import com.openggf.data.Rom;
import com.openggf.game.CharacterPresentation.Image;
import com.openggf.game.internal.NativeLetteringHost;
import com.openggf.game.internal.NativeLetteringSource;
import com.openggf.level.objects.ObjectServices;
import com.openggf.mods.scene.SceneRomArt;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * The running game's own lettering, decoded from the player's ROM, for text a level mod draws
 * over gameplay or on a mod scene's canvas: the menu font, title-card letters and the HUD's labels and counter digits.
 * Glyphs stay palette-indexed, so a mod draws them in the level's live palette line (exactly as
 * the stock HUD and title card appear, fades included) or recolours them with its own sixteen
 * colours. Drawing queues rectangles on any {@link PixelCanvas}; no art is invented or stored.
 *
 * <p>Sonic 2 and Sonic 3 &amp; Knuckles provide every face (S3K's title-card letters are those
 * its act cards use, so J, Q, W and X are absent). Games without the art return null from
 * {@code load}. Load once per face and keep the result: each load decodes the ROM art again.
 */
@com.openggf.game.ModApi
public final class NativeLettering {
    /** A lettering style the game ships. */
    @com.openggf.game.ModApi
    public enum Face {
        /** The 8x8 menu font (level select, options, results): A-Z, 0-9 and {@code * : .}; {@code @} is the copyright sign. */
        MENU,
        /** The large title-card letters, A-Z only, 16 pixels high. */
        TITLE_CARD,
        /** The HUD's 8x16 counter digits and colon. */
        HUD_DIGITS,
        /** The HUD's 8x16 label letters: those of SCORE, TIME and RINGS. */
        HUD_LABELS
    }

    private final Face face;
    private final int height;
    private final int paletteLine;
    private final Map<Character, int[]> runs;
    private final Map<Character, Integer> widths;
    /** Native pair spacing for ASCII glyphs, {@code previous * 128 + next}. */
    private final byte[] kerning = new byte[128 * 128];
    private final int spaceWidth;

    private NativeLettering(Face face, NativeLetteringSource source, NativeLetteringSource.Face sourceFace,
                            Map<Character, Image> glyphs) {
        this.face = face;
        this.paletteLine = source.paletteLine(sourceFace);
        this.spaceWidth = source.spaceWidth(sourceFace);
        for (char previous : glyphs.keySet()) {
            for (char next : glyphs.keySet()) {
                if (previous < 128 && next < 128) {
                    kerning[previous * 128 + next] = (byte) source.kerning(sourceFace, previous, next);
                }
            }
        }
        int tallest = 1;
        var runs = new HashMap<Character, int[]>();
        var widths = new HashMap<Character, Integer>();
        for (var entry : glyphs.entrySet()) {
            Image image = entry.getValue();
            tallest = Math.max(tallest, image.height());
            runs.put(entry.getKey(), runs(image));
            widths.put(entry.getKey(), image.width());
        }
        this.height = tallest;
        this.runs = Map.copyOf(runs);
        this.widths = Map.copyOf(widths);
    }

    /**
     * Decodes {@code face} from the running game's ROM, or returns null when the game has no
     * such lettering or no ROM is open.
     *
     * @throws UncheckedIOException if the ROM art cannot be read
     */
    public static NativeLettering load(ObjectServices services, Face face) {
        Objects.requireNonNull(services, "services");
        Objects.requireNonNull(face, "face");
        NativeLetteringSource source = services.gameService(NativeLetteringSource.class);
        if (source == null) return null;
        Rom rom;
        try {
            rom = services.rom();
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot decode " + face + " lettering from the ROM", e);
        }
        return decode(source, rom, face);
    }

    /**
     * Decodes {@code face} from the ROM behind a mod scene's ROM art ({@code ctx.art().rom()} or
     * {@code rom(gameId)}), for scenes that draw the game's own lettering on their canvas. Returns
     * null when that game has no such lettering. Outside a level there is no live palette: pass
     * colours read from the ROM ({@link SceneRomArt#palette}) to {@link #draw}.
     *
     * @throws UncheckedIOException if the ROM art cannot be read
     */
    public static NativeLettering load(SceneRomArt art, Face face) {
        Objects.requireNonNull(art, "art");
        Objects.requireNonNull(face, "face");
        if (!(art instanceof NativeLetteringHost host)) return null;
        NativeLetteringSource source = host.letteringSource();
        return source == null ? null : decode(source, host.letteringRom(), face);
    }

    private static NativeLettering decode(NativeLetteringSource source, Rom rom, Face face) {
        if (rom == null) return null;
        NativeLetteringSource.Face sourceFace = NativeLetteringSource.Face.valueOf(face.name());
        Map<Character, Image> glyphs;
        try {
            glyphs = source.glyphs(rom, sourceFace);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot decode " + face + " lettering from the ROM", e);
        }
        return glyphs == null || glyphs.isEmpty() ? null : new NativeLettering(face, source, sourceFace, glyphs);
    }

    public Face face() { return face; }

    /** Glyph height in pixels at scale 1. */
    public int height() { return height; }

    /** Whether {@code c} draws a glyph; a space always advances instead. */
    public boolean has(char c) { return c == ' ' || runs.containsKey(Character.toUpperCase(c)); }

    /**
     * Pixels advanced by {@code text} at scale 1, with the game's own pair spacing; a space
     * advances the face's word gap and a missing glyph eight.
     */
    public int width(String text) {
        Objects.requireNonNull(text, "text");
        int width = 0;
        char previous = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = Character.toUpperCase(text.charAt(i));
            width += advance(previous, c);
            previous = c;
        }
        return width;
    }

    /** Kerning before {@code c} plus its advance. */
    private int advance(char previous, char c) {
        if (c == ' ') return spaceWidth;
        Integer w = widths.get(c);
        int pair = previous < 128 && c < 128 && w != null ? kerning[previous * 128 + c] : 0;
        return pair + (w == null ? 8 : w);
    }

    private int pairOffset(char previous, char c) {
        return c != ' ' && previous < 128 && c < 128 && widths.containsKey(c) ? kerning[previous * 128 + c] : 0;
    }

    /**
     * The sixteen colours of the palette line the game draws this face with in the current
     * level, as {@code 0xFFRRGGBB}; null outside a level.
     */
    public int[] levelColours(ObjectServices services) {
        return levelColours(services, paletteLine);
    }

    /** One live palette line of the current level ({@code 0xFFRRGGBB}), or null outside a level. */
    public static int[] levelColours(ObjectServices services, int line) {
        var level = Objects.requireNonNull(services, "services").currentLevel();
        if (level == null || line < 0 || line >= level.getPaletteCount()) return null;
        var palette = level.getPalette(line);
        if (palette == null) return null;
        int[] colours = new int[16];
        for (int i = 0; i < 16; i++) {
            var c = palette.getColor(i);
            colours[i] = 0xFF000000 | (c.r & 0xFF) << 16 | (c.g & 0xFF) << 8 | c.b & 0xFF;
        }
        return colours;
    }

    /**
     * Draws {@code text} with its top-left at ({@code x}, {@code y}). Each glyph pixel takes
     * {@code colours[index]} (ARGB; index 0 is always transparent, and a transparent entry
     * skips that index). Lowercase draws as uppercase. Letters keep the game's own pair
     * spacing, and where a pair overlaps the earlier letter lies on top, as the game's sprite
     * pieces do.
     */
    public void draw(PixelCanvas canvas, String text, int x, int y, int scale, int[] colours) {
        Objects.requireNonNull(canvas, "canvas");
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(colours, "colours");
        if (scale < 1 || scale > 8) throw new IllegalArgumentException("Lettering scale must be 1..8");
        if (colours.length < 16) throw new IllegalArgumentException("Lettering needs sixteen colours");
        // Like the game's sprite pieces, an earlier letter lies over a later one where pairs overlap:
        // find the last glyph's position, then draw from the end back to the start.
        int cx = x;
        char previous = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = Character.toUpperCase(text.charAt(i));
            cx += advance(previous, c) * scale;
            previous = c;
        }
        for (int i = text.length() - 1; i >= 0; i--) {
            char c = Character.toUpperCase(text.charAt(i));
            char before = i == 0 ? 0 : Character.toUpperCase(text.charAt(i - 1));
            Integer w = widths.get(c);
            cx -= (c == ' ' ? spaceWidth : w == null ? 8 : w) * scale;
            int[] glyph = runs.get(c);
            if (glyph != null) {
                for (int r = 0; r < glyph.length; r += 5) {
                    int argb = colours[glyph[r + 4]];
                    if (argb >>> 24 == 0) continue;
                    canvas.fill(cx + glyph[r] * scale, y + glyph[r + 1] * scale,
                            glyph[r + 2] * scale, glyph[r + 3] * scale, argb);
                }
            }
            cx -= pairOffset(before, c) * scale;
        }
    }

    /** Same-colour pixels merged into rectangles {x, y, w, h, index}: row runs, then equal runs stacked. */
    private static int[] runs(Image image) {
        int w = image.width(), h = image.height();
        byte[] px = image.pixels();
        boolean[] used = new boolean[w * h];
        int[] out = new int[w * h * 5];
        int n = 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int index = px[y * w + x];
                if (index == 0 || used[y * w + x]) continue;
                int run = 1;
                while (x + run < w && px[y * w + x + run] == index && !used[y * w + x + run]) run++;
                int rows = 1;
                grow:
                while (y + rows < h) {
                    for (int k = 0; k < run; k++) {
                        int p = (y + rows) * w + x + k;
                        if (px[p] != index || used[p]) break grow;
                    }
                    rows++;
                }
                for (int ry = 0; ry < rows; ry++) for (int k = 0; k < run; k++) used[(y + ry) * w + x + k] = true;
                out[n++] = x; out[n++] = y; out[n++] = run; out[n++] = rows; out[n++] = index;
            }
        }
        return java.util.Arrays.copyOf(out, n);
    }
}
