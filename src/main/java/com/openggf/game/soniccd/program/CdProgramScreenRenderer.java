package com.openggf.game.soniccd.program;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PatternAtlasRange;
import com.openggf.graphics.PresentationGraphicsAccess;
import com.openggf.level.Palette;
import com.openggf.level.PaletteDisplayColor;
import com.openggf.level.Pattern;
import com.openggf.level.PatternDesc;

import java.util.BitSet;
import java.util.List;
import java.util.function.IntUnaryOperator;

/**
 * Draws a program screen that the CD's non-level programs describe the way the hardware shows
 * them: a tile store, two 64x32 planes with per-line horizontal scroll, a 64-colour palette and a
 * sprite list, layered by priority (plane B, plane A and sprites low, then the same three high).
 * It is the shared presentation for every native program under {@code game/soniccd}; each program
 * owns its state and calls {@link #draw}. Pattern ids live in the results-screen atlas range,
 * which no level-free program shares.
 */
public final class CdProgramScreenRenderer {
    public record Sprite(int x, int y, int size, int tile) { }

    /**
     * One frame of program screen state. Tiles are 32-byte 4bpp patterns indexed by VRAM tile.
     * {@code vscrollA}/{@code vscrollB} are the full-screen vertical scroll words (VSRAM 0 and 2):
     * screen line {@code l} shows plane line {@code (l + vscroll) mod 256} of a 32-row plane.
     */
    public record Frame(byte[] tiles, BitSet dirtyTiles, int[] planeA, int[] planeB, int[] palette,
                        IntUnaryOperator scrollA, IntUnaryOperator scrollB, List<Sprite> sprites,
                        int width, boolean display, int vscrollA, int vscrollB) {
        public Frame(byte[] tiles, BitSet dirtyTiles, int[] planeA, int[] planeB, int[] palette,
                     IntUnaryOperator scrollA, IntUnaryOperator scrollB, List<Sprite> sprites,
                     int width, boolean display) {
            this(tiles, dirtyTiles, planeA, planeB, palette, scrollA, scrollB, sprites, width, display, 0, 0);
        }
    }

    private static final int BASE = PatternAtlasRange.RESULTS_SCREENS.base();
    private static final int TILES = 0x800;
    private final BitSet cached = new BitSet(TILES);
    // Engine-private admission is valid only for the graphics host that issued it.
    private PresentationGraphicsAccess.Batch rows;
    private final Pattern scratch = new Pattern();
    private final byte[] tile = new byte[32];

    /** Forget uploaded tiles (a new program reuses the atlas range). */
    public void reset() { cached.clear(); }

    public void setClearColor(Frame frame) { setClearColor(frame, 0); }

    /** Clears to CRAM entry {@code backdrop} (the program's VDP register 7), or black while the display is off. */
    public void setClearColor(Frame frame, int backdrop) {
        GraphicsManager gm = GameServices.graphics();
        if (gm.isHeadlessMode()) return;
        Palette line = new Palette();
        line.fromSegaFormat(lineBytes(frame.palette(), (backdrop >> 4) & 3));
        Palette.Color black = new Palette.Color();
        PaletteDisplayColor.glClear(frame.display() ? line.colors[backdrop & 0xF] : black, gm);
    }

    public void draw(Frame frame) {
        draw(frame, PlaneFill.WHOLE_PLANE, null, false);
    }

    /** Map words for the cells on either side of a program's native picture; column 0 is the picture's left edge. */
    @FunctionalInterface
    public interface SideCells {
        int word(int column, int row);
    }

    /** As {@link #draw(Frame)}, with {@code sides} filling a wider window out to both edges; null leaves them clear. */
    public void draw(Frame frame, SideCells sides) {
        draw(frame);
        GraphicsManager gm = GameServices.graphics();
        if (sides == null || gm.isHeadlessMode() || !frame.display()) return;
        int origin = (Math.max(320, gm.getProjectionWidth()) - frame.width()) / 2;
        if (origin <= 0) return;
        int columns = (origin + 7) >> 3, right = frame.width() >> 3;
        PatternDesc desc = new PatternDesc();
        gm.beginPatternBatch();
        for (int row = 0; row < 28; row++) {
            for (int i = 0; i < columns; i++) {
                sideCell(gm, desc, sides, -1 - i, row, origin);
                sideCell(gm, desc, sides, right + i, row, origin);
            }
        }
        gm.flushPatternBatch();
        gm.flushScreenSpace();
    }

    private static void sideCell(GraphicsManager gm, PatternDesc desc, SideCells sides, int column, int row, int origin) {
        int word = sides.word(column, row);
        if ((word & 0x7FF) == 0) return;
        desc.set(word);
        gm.renderPatternWithId(BASE + (word & 0x7FF), desc, origin + column * 8, row * 8);
    }

    /**
     * The stage supplies signed sprite positions outside H32 and the extra floor tiles.
     * Pass a null floor callback to keep both planes inside H32 at native width.
     * {@code fixedScenery} is for a backdrop that never scrolls and is drawn for one native screen only.
     */
    public void drawWideSpecialStage(Frame frame, boolean fixedScenery, Runnable drawFloorSides) {
        draw(frame, fixedScenery ? PlaneFill.HOLD_SCREEN_EDGE : PlaneFill.WHOLE_PLANE, drawFloorSides, true);
    }

    /** The extra land (low) and clouds (high) outside the title's native picture. */
    @FunctionalInterface
    public interface TitleSides {
        void draw(GraphicsManager graphics, Frame frame, int origin, boolean high);
    }

    /**
     * The title's water already repeats across the plane. Extend its existing per-line draws
     * instead of composing and uploading a second copy. The emblem stays clipped to H32.
     * The planet and menu slides can extend past the native picture.
     */
    public void drawWideTitle(Frame frame, int waterTop, TitleSides sides) {
        GraphicsManager gm = GameServices.graphics();
        if (gm.isHeadlessMode()) return;
        upload(gm, frame);
        if (!frame.display()) return;
        int projection = gm.getProjectionWidth();
        int origin = (projection - frame.width()) / 2;
        var sky = new PlaneRegion(0, frame.width(), 0, waterTop);
        var water = new PlaneRegion(-origin, projection - origin, waterTop, 224);
        var emblem = new PlaneRegion(0, frame.width(), 0, 224);
        for (int priority = 0; priority < 2; priority++) {
            boolean high = priority == 1;
            plane(gm, frame.planeB(), frame.scrollB(), frame.vscrollB(), high, origin, sky);
            plane(gm, frame.planeB(), frame.scrollB(), frame.vscrollB(), high, origin, water);
            gm.disableScissor();
            sides.draw(gm, frame, origin, high);
            plane(gm, frame.planeA(), frame.scrollA(), frame.vscrollA(), high, origin, emblem);
            sprites(gm, frame, high, origin, 0, projection);
        }
        gm.disableScissor();
    }

    /** Which plane column fills a screen position. */
    private enum PlaneFill {
        /** The 512-pixel plane, wrapping as the hardware does. */
        WHOLE_PLANE,
        /** The first 256 pixels, repeated. */
        REPEAT_SCREEN,
        /** The first 256 pixels, with the tile at each edge carried on outwards. */
        HOLD_SCREEN_EDGE;

        int column(int planeX) {
            return switch (this) {
                case WHOLE_PLANE -> (planeX & 0x1FF) >> 3;
                case REPEAT_SCREEN -> (planeX & 0xFF) >> 3;
                case HOLD_SCREEN_EDGE -> Math.clamp(planeX >> 3, 0, 31);
            };
        }
    }

    private record PlaneRegion(int left, int right, int top, int bottom, PlaneFill fill) {
        PlaneRegion(int left, int right, int top, int bottom) {
            this(left, right, top, bottom, PlaneFill.WHOLE_PLANE);
        }
    }

    private void draw(Frame frame, PlaneFill sceneryFill, Runnable drawFloorSides, boolean specialStage) {
        GraphicsManager gm = GameServices.graphics();
        if (gm.isHeadlessMode()) return;
        upload(gm, frame);
        if (!frame.display()) return;
        int projection = Math.max(320, gm.getProjectionWidth());
        int offset = (projection - frame.width()) / 2;
        var nativeRegion = new PlaneRegion(0, frame.width(), 0, 224);
        var scenery = new PlaneRegion(-offset, projection - offset, 0, 128, sceneryFill);
        // The backdrop behind the floor is one fixed 256-pixel screen; the plane is empty beyond it.
        var floorBackdrop = new PlaneRegion(-offset, projection - offset, 128, 224, PlaneFill.REPEAT_SCREEN);
        for (int priority = 0; priority < 2; priority++) {
            boolean high = priority == 1;
            if (drawFloorSides == null) {
                plane(gm, frame.planeB(), frame.scrollB(), frame.vscrollB(), high, offset, nativeRegion, specialStage);
                plane(gm, frame.planeA(), frame.scrollA(), frame.vscrollA(), high, offset, nativeRegion, specialStage);
            } else {
                plane(gm, frame.planeB(), frame.scrollB(), frame.vscrollB(), high, offset, scenery, true);
                plane(gm, frame.planeB(), frame.scrollB(), frame.vscrollB(), high, offset, floorBackdrop);
                specialStageForeground(gm, frame, offset, scenery, high);
                if (!high) {
                    gm.disableScissor();
                    drawFloorSides.run();
                }
            }
            if (drawFloorSides == null) sprites(gm, frame, high, offset, offset, frame.width());
            else sprites(gm, frame, high, offset, 0, projection);
        }
        gm.disableScissor();
    }

    private void upload(GraphicsManager gm, Frame frame) {
        BitSet dirty = frame.dirtyTiles();
        // The title's clouds and the special stage floor change hundreds of tiles a frame.
        gm.beginPatternAtlasBatch();
        try {
            for (int t = 0; t < TILES; t++) {
                if (cached.get(t) && !dirty.get(t)) continue;
                System.arraycopy(frame.tiles(), t * 32, tile, 0, 32);
                scratch.fromSegaFormat(tile);
                if (cached.get(t)) gm.updatePatternTexture(scratch, BASE + t);
                else gm.cachePatternTexture(scratch, BASE + t);
                cached.set(t);
            }
        } finally {
            gm.endPatternAtlasBatch();
        }
        dirty.clear();
        for (int line = 0; line < 4; line++) {
            Palette palette = new Palette();
            palette.fromSegaFormat(lineBytes(frame.palette(), line));
            gm.cachePaletteTexture(palette, line);
        }
    }

    private static byte[] lineBytes(int[] cram, int line) {
        byte[] bytes = new byte[32];
        for (int i = 0; i < 16; i++) {
            int word = cram[line * 16 + i];
            bytes[2 * i] = (byte) (word >> 8);
            bytes[2 * i + 1] = (byte) word;
        }
        return bytes;
    }

    private void specialStageForeground(GraphicsManager gm, Frame frame, int offset, PlaneRegion wide, boolean high) {
        // DrawHUDBase (scddisasm/src/Special Stage/Main.asm:836-845) writes two tile rows.
        // Leave the clock in the middle, including the wider time attack clock.
        int edge = "LEFT_EDGE".equals(GameServices.configuration().getString(SonicConfiguration.DISPLAY_HUD_ANCHOR))
                ? offset : 0;
        plane(gm, frame.planeA(), frame.scrollA(), frame.vscrollA(), high, offset,
                new PlaneRegion(wide.left(), wide.right(), 0, 8, wide.fill()));
        plane(gm, frame.planeA(), frame.scrollA(), frame.vscrollA(), high, offset - edge,
                new PlaneRegion(0, 64, 8, 24));
        plane(gm, frame.planeA(), frame.scrollA(), frame.vscrollA(), high, offset,
                new PlaneRegion(64, 176, 8, 24));
        plane(gm, frame.planeA(), frame.scrollA(), frame.vscrollA(), high, offset + edge,
                new PlaneRegion(176, frame.width(), 8, 24));
        plane(gm, frame.planeA(), frame.scrollA(), frame.vscrollA(), high, offset,
                new PlaneRegion(wide.left(), wide.right(), 24, 128, wide.fill()), true);
        plane(gm, frame.planeA(), frame.scrollA(), frame.vscrollA(), high, offset,
                new PlaneRegion(0, frame.width(), 128, 224));
    }

    /** A 64x32 plane, in runs of lines that share one horizontal scroll value. */
    private void plane(GraphicsManager gm, int[] map, IntUnaryOperator scroll, int vscroll,
                       boolean high, int offset, PlaneRegion region) {
        plane(gm, map, scroll, vscroll, high, offset, region, false);
    }

    private void plane(GraphicsManager gm, int[] map, IntUnaryOperator scroll, int vscroll,
                       boolean high, int offset, PlaneRegion region, boolean allowBands) {
        PatternDesc desc = new PatternDesc();
        int v = vscroll & 0xFF;
        // Only an integral viewport puts every logical scanline on a physical pixel edge.
        // At fractional scales the original scissor decides ties, including shared tile edges.
        int height = gm.getViewportHeight();
        boolean integral = height > 0 && height % 224 == 0;
        boolean batchingRows = false;
        boolean bands = false;
        int top = region.top();
        while (top < region.bottom()) {
            int value = scroll.applyAsInt(top) & 0x1FF;
            int bottom = top;
            while (bottom + 1 < region.bottom() && (scroll.applyAsInt(bottom + 1) & 0x1FF) == value) bottom++;
            boolean drawn = batchingRows;
            int low = 0, edge = 0;
            if (allowBands && !integral) {
                low = clipBottom(gm, bottom, v);
                edge = Math.max(low + 1, clipTop(gm, top));
            }
            for (int screenRow = (top + (v & 7)) >> 3; screenRow <= (bottom + (v & 7)) >> 3; screenRow++) {
                // Screen line l shows plane line (l + vscroll) mod 256.
                int row = (screenRow + (v >> 3)) & 31;
                int screenY = screenRow * 8 - (v & 7);
                // Iterate visible columns, sampling the native 512-pixel plane. This also
                // fills a wide tunnel beyond its first plane period; fixed programs keep width 320/256.
                int firstX = region.left() - ((region.left() - value) & 7);
                for (int screenX = firstX; screenX < region.right(); screenX += 8) {
                    int column = region.fill().column(screenX - value);
                    int word = map[row * 64 + column];
                    if ((word & 0x7FF) == 0 || ((word & 0x8000) != 0) != high) continue;
                    if (!drawn) {
                        // The water scrolls every line, so skip the draw when a run has no tiles at this priority.
                        gm.beginPatternBatch();
                        if ((integral || allowBands) && bottom + 1 < region.bottom()) {
                            if (rows == null || !rows.boundTo(gm)) rows = PresentationGraphicsAccess.batch(gm);
                            bands = !integral && rows.beginScreenBands();
                            batchingRows = bands || (integral && rows.maskIsPerInstance());
                        }
                        clip(gm, offset + region.left(), region.right() - region.left(),
                                batchingRows ? region.top() : top, batchingRows ? region.bottom() - 1 : bottom, v);
                        drawn = true;
                    }
                    if (bands) {
                        rows.screenBandTile(BASE + (word & 0x7FF), word, offset + screenX, screenY, low, edge);
                        continue;
                    }
                    desc.set(word);
                    int id = BASE + desc.getPatternIndex();
                    if (batchingRows && (screenY < top || screenY + 7 > bottom)) {
                        rows.renderTileRows(id, desc, desc.getPaletteIndex(), desc.getHFlip(), desc.getVFlip(),
                                high, offset + screenX, screenY, Math.max(0, top - screenY),
                                Math.min(8, bottom + 1 - screenY));
                    } else {
                        gm.renderPatternWithId(id, desc, offset + screenX, screenY);
                    }
                }
            }
            if (drawn && (!batchingRows || bottom + 1 == region.bottom())) {
                if (bands) rows.finishScreenBands();
                gm.flushPatternBatch();
                gm.flushScreenSpace();
            }
            top = bottom + 1;
        }
    }

    /** Sprites in reverse list order, so the first entry is drawn last and lands on top. */
    private void sprites(GraphicsManager gm, Frame frame, boolean high, int offset, int left, int width) {
        clip(gm, left, width, 0, 223, 0);
        gm.beginPatternBatch();
        PatternDesc desc = new PatternDesc();
        List<Sprite> list = frame.sprites();
        for (int i = list.size() - 1; i >= 0; i--) {
            Sprite sprite = list.get(i);
            if (((sprite.tile() & 0x8000) != 0) != high) continue;
            int w = ((sprite.size() >> 2) & 3) + 1, h = (sprite.size() & 3) + 1;
            boolean hFlip = (sprite.tile() & 0x800) != 0, vFlip = (sprite.tile() & 0x1000) != 0;
            for (int cx = 0; cx < w; cx++) {
                for (int cy = 0; cy < h; cy++) {
                    int index = ((sprite.tile() & 0x7FF) + cx * h + cy) & 0x7FF;
                    desc.set((sprite.tile() & 0xF800) | index);
                    int dx = hFlip ? w - 1 - cx : cx, dy = vFlip ? h - 1 - cy : cy;
                    gm.renderPatternWithId(BASE + index, desc, offset + sprite.x() + dx * 8, sprite.y() + dy * 8);
                }
            }
        }
        gm.flushPatternBatch();
        gm.flushScreenSpace();
    }

    /** Scissor to the program's active display lines [top, bottom], in the window's pixels. */
    private static void clip(GraphicsManager gm, int offset, int width, int top, int bottom, int vscroll) {
        int projection = Math.max(320, gm.getProjectionWidth());
        int x = gm.getViewportX() + firstPixel(offset, gm.getViewportWidth(), projection);
        int y = clipBottom(gm, bottom, vscroll);
        // Neighbours share an edge: rounding a size on its own can leave a one-pixel gap at fractional scales.
        int right = gm.getViewportX() + firstPixel(offset + width, gm.getViewportWidth(), projection);
        int edge = clipTop(gm, top);
        gm.enableScissor(x, y, right - x, Math.max(1, edge - y));
    }

    private static int clipTop(GraphicsManager gm, int top) {
        return gm.getViewportY() + Math.round((224 - top) * ((float) gm.getViewportHeight() / 224));
    }

    private static int clipBottom(GraphicsManager gm, int bottom, int vscroll) {
        float sy = (float) gm.getViewportHeight() / 224;
        int below = 223 - bottom;
        // Where runs meet on a tile edge, each draws only its own tile. If that edge lands exactly on a pixel row's
        // centre, the GPU decides which tile owns the row, so both runs must include it or it can stay unpainted.
        boolean tileEdge = ((bottom + 1 + vscroll) & 7) == 0;
        return gm.getViewportY() + (tileEdge ? firstPixel(below, gm.getViewportHeight(), 224) : Math.round(below * sy));
    }

    /**
     * The first window pixel whose centre is at or past projection column {@code x}. The GPU gives a pixel centred
     * exactly on a shared edge to the quad on its right; {@code Math.round} would give it to the left.
     */
    private static int firstPixel(int x, int viewport, int projection) {
        return (int) Math.ceil((double) x * viewport / projection - 0.5);
    }
}
