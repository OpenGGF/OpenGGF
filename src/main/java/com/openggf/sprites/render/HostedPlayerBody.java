package com.openggf.sprites.render;

import com.openggf.graphics.AppearancePalettes;
import com.openggf.graphics.ObjectVisualGraphicsAccess;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpriteMappingPiece;
import com.openggf.level.render.SpritePresentationRenderer;
import com.openggf.level.render.SpriteSheet;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * One act host's private, replaceable body picture. The normal player draw supplies the
 * anchor, priority, wrap and visibility. Nothing writes into the character's mapping bank.
 * Submitted pictures are copied on the engine thread. GPU work waits for a real draw.
 */
public final class HostedPlayerBody implements SpriteSheet<SpriteMappingFrame> {
    public static final int LIMIT = 96;
    private final Pattern[] tiles = new Pattern[LIMIT * LIMIT / 64];
    private final List<SpriteMappingPiece> pieces = new ArrayList<>();
    private final SpriteMappingFrame frame = new SpriteMappingFrame(pieces);
    private final int[] colours = new int[16];
    private final Palette line = new Palette();
    private PlayerSpriteRenderer player;
    private PatternSpriteRenderer renderer;
    private ObjectVisualGraphicsAccess.ArtBank art;
    private AppearancePalettes.Block palette;
    private int paletteLine;
    private int used;
    private boolean dirty;

    public HostedPlayerBody() {
        Arrays.setAll(tiles, i -> new Pattern());
    }

    /** A scripted ride can own the entire picture while the regular player draw is hidden. */
    public static boolean drawRider(AbstractPlayableSprite rider, int x, int y) {
        var renderer = rider == null ? null : rider.getSpriteRenderer();
        return renderer != null && renderer.drawHostedBody(x, y);
    }

    /** Takes ownership of the caller's fresh ARGB copy, never a mod's mutable buffer. */
    public void submit(PlayerSpriteRenderer target, int width, int height, int ox, int oy, int[] pixels) {
        // Reuse the palette through pose changes. Rebuild only if a new colour needs a slot.
        int[] next = colours.clone();
        if (!index(next, pixels)) {
            Arrays.fill(next, 0);
            if (!index(next, pixels)) throw new IllegalArgumentException("Player picture exceeds 15 colours");
        }
        if (target == null) {
            clear(); // A simulation-only host has no sprite renderer.
            return;
        }
        if (target != player) {
            clear();
            player = target;
            player.setHostedBody(this);
            renderer = new PatternSpriteRenderer(this, player.graphics());
        }
        if (!Arrays.equals(colours, next)) {
            if (palette != null) palette.release();
            palette = null;
            for (int i = 1; i < next.length; i++) {
                int c = colours[i] = next[i];
                var colour = line.getColor(i);
                colour.r = (byte) (c >> 16);
                colour.g = (byte) (c >> 8);
                colour.b = (byte) c;
            }
        }
        // Emit occupied strips of up to four cells. Blank corners of a rotated picture
        // must not consume scanline slots, especially when the player is inside a loop.
        pieces.clear();
        used = 0;
        for (int y = 0; y < height; y += 8) {
            int start = used;
            for (int x = 0; x < width; x += 8) {
                var tile = tiles[used];
                boolean visible = false;
                for (int py = 0; py < 8; py++) {
                    for (int px = 0; px < 8; px++) {
                        int c = x + px < width && y + py < height ? pixels[(y + py) * width + x + px] : 0;
                        int entry = 0;
                        if (c >>> 24 != 0) {
                            visible = true;
                            do { entry++; } while (colours[entry] != c);
                        }
                        tile.setPixel(px, py, (byte) entry);
                    }
                }
                if (visible) used++;
                if (!visible || used - start == 4 || x + 8 >= width) {
                    int n = used - start;
                    if (n > 0) pieces.add(new SpriteMappingPiece(
                            x + (visible ? 8 : 0) - n * 8 - ox, y - oy, n, 1, start, false, false, 0));
                    start = used;
                }
            }
        }
        dirty = true;
    }

    private static boolean index(int[] table, int[] pixels) {
        for (int c : pixels) {
            if (c >>> 24 == 0) continue;
            if (c >>> 24 != 255) throw new IllegalArgumentException("Player picture needs binary transparency");
            int i = 1;
            while (i < table.length && table[i] != 0 && table[i] != c) i++;
            if (i == table.length) return false;
            table[i] = c;
        }
        return true;
    }

    boolean draw(int x, int y) {
        var graphics = player.graphics();
        if (palette == null) palette = AppearancePalettes.acquire(graphics, null, 0, line, false, null, 0);
        var context = palette == null ? null : palette.context();
        if (context == null) return false;
        paletteLine = context.getEffectivePaletteLine(0);
        if (!ObjectVisualGraphicsAccess.validArt(art, graphics, this)) {
            art = ObjectVisualGraphicsAccess.acquireArt(graphics, this, tiles.length);
            renderer.invalidatePatternBase();
            renderer.ensurePatternsCached(graphics, ObjectVisualGraphicsAccess.artBase(art, graphics, this));
        } else if (dirty) {
            renderer.updatePatternRange(graphics, 0, used);
        }
        dirty = false;
        // A published sprite table can outlive its staging bank. Freeze these exact
        // patterns with the strips before the next pose packs different cells here.
        SpritePresentationRenderer.bindPatternBank(graphics, renderer.getPatternBase(), tiles, frame);
        renderer.drawPieces(pieces, x, y, false, false);
        return true;
    }

    public void clear() {
        if (player != null) player.setHostedBody(null);
        if (palette != null) palette.release();
        ObjectVisualGraphicsAccess.releaseArt(art, this);
        player = null;
        renderer = null;
        art = null;
        palette = null;
    }

    @Override public Pattern[] getPatterns() { return tiles; }
    @Override public int getFrameCount() { return 1; }
    @Override public SpriteMappingFrame getFrame(int index) { return frame; }
    @Override public int getPaletteIndex() { return paletteLine; }
    @Override public int getFrameDelay() { return 0; }
}
