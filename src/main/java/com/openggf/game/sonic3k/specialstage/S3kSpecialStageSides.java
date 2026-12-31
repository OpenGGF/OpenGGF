package com.openggf.game.sonic3k.specialstage;

import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.SpritePresentation.PatternVersion;
import com.openggf.level.Pattern;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;

import static com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageConstants.*;
import static com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageRenderer.*;
import static com.openggf.util.PackedPatternWords.pack;

/** The original picture outside the ROM's 320 columns. All coordinates are relative to those columns. */
final class S3kSpecialStageSides {
    // Below the masked sprite tiles, well above the stage art. Equal tiles share one slot
    // across both sides and all nine maps, irrespective of the colours currently on screen.
    private static final int TILE_BASE = S3kSpecialStageSpriteLayer.MASK_PATTERN_BASE - 0x4000;
    private static final int ROWS = SCREEN_HEIGHT / TILE_SIZE;
    private final GraphicsManager graphics;
    private final Map<PatternVersion, Integer> tiles = new HashMap<>();
    private final int[][] maps = new int[9][];
    private final Cell[][] cells = new Cell[23][];
    private long perfectDeparture = -1;

    S3kSpecialStageSides(GraphicsManager graphics) {
        this.graphics = graphics;
    }

    void release() {
        for (int id : tiles.values()) graphics.uncachePattern(id);
    }

    /** Pairs of columns, starting at the join and growing outwards when the window widens. */
    int[] floor(int picture, int columns) {
        int[] map = maps[picture];
        int old = map == null ? 0 : map.length;
        int size = columns * 2 * ROWS;
        if (old >= size) return map;
        map = map == null ? new int[size] : Arrays.copyOf(map, size);
        var ball = S3kSpecialStageBall.floor(picture);
        byte[] pixels = new byte[Pattern.PATTERN_SIZE_IN_MEM];
        for (int i = old; i < size; i++) {
            int pair = i / (2 * ROWS);
            int x = i % 2 == 0 ? -(pair + 1) * TILE_SIZE : SCREEN_WIDTH + pair * TILE_SIZE;
            int y = i / 2 % ROWS * TILE_SIZE;
            for (int p = 0; p < pixels.length; p++) {
                pixels[p] = (byte) ball.index(x + p % TILE_SIZE, y + p / TILE_SIZE);
            }
            map[i] = tile(pixels);
        }
        return maps[picture] = map;
    }

    private int tile(byte[] pixels) {
        long a = pack(pixels, 0), b = pack(pixels, 16), c = pack(pixels, 32), d = pack(pixels, 48);
        if ((a | b | c | d) == 0) return 0;
        var key = new PatternVersion(a, b, c, d);
        Integer existing = tiles.get(key);
        if (existing != null) return existing;
        int id = TILE_BASE + tiles.size();
        if (id >= S3kSpecialStageSpriteLayer.MASK_PATTERN_BASE) {
            throw new IllegalStateException("Blue Sphere floor pattern range exhausted");
        }
        var tile = new Pattern();
        for (int p = 0; p < pixels.length; p++) tile.setPixel(p % TILE_SIZE, p / TILE_SIZE, pixels[p]);
        graphics.cachePatternTexture(tile, id);
        tiles.put(key, id);
        return id;
    }

    record Cell(int across, int ahead, int x, int y, int size, int priorityWord, double facing) {
        // The ROM drops the entire sprite as soon as its centre leaves the picture.
        // At that step put the whole sprite just outside it. The opaque radii of
        // Map_SStageSphere_ fall by one dot per size, then repeat in pairs.
        int outsideX(int type) {
            int radius = radius(size);
            if (type >= CELL_RING_ANIM_1 && type <= CELL_RING_ANIM_4) radius = 12;
            return x < 0 ? Math.min(x, -radius) : Math.max(x, SCREEN_WIDTH + radius);
        }
    }

    private static int radius(int size) {
        return size < 10 ? 16 - size : 6 - (size - 10) / 2;
    }

    /** Continue the tables around the limb, including the last few spheres peeping over it. */
    Cell[] cells(int frame) {
        if (frame < 16) frame &= 7;
        if (cells[frame] != null) return cells[frame];
        var ball = S3kSpecialStageBall.perspective(frame);
        var list = new ArrayList<Cell>();
        // A full centred copy of the wrapping grid. Only keep the camera-facing cap
        // and its rim. The far side must never fly up through the floor on a clear.
        int half = GRID_SIZE / 2;
        for (int row = -half; row < half; row++) for (int col = -half; col < half; col++) {
            var p = ball.project(col, row);
            if (p.depth() <= 0) continue;
            int x = (int) Math.floor(p.x()), y = (int) Math.floor(p.y());
            if ((x >= 0 && x < SCREEN_WIDTH) || y >= SCREEN_HEIGHT + 16) continue;
            // loc_99CC (sonic3k.asm:12380-12400). Depth still selects the size.
            // Beyond the ends of the table the horizon curves down, so let the
            // high floor hide the far side even at a short camera depth.
            int size = Math.clamp((p.word() >> 2) - 6, 0, 15);
            if (p.hidden(radius(size))) continue;
            int priority = p.behind() ? 0x54 : p.word();
            list.add(new Cell(col, row, x, y, size, priority, p.facing()));
        }
        list.sort(Comparator.comparingDouble(Cell::facing).reversed());
        return cells[frame] = list.toArray(Cell[]::new);
    }

    /**
     * loc_8EA4 (sonic3k.asm:11371-11384) retires the halves just past the old edge.
     * Finish their journey at the same speed, counting stage updates, never draws.
     * PERFECT can only start coming in when the last ring is taken. Fit its extra
     * travel into the part of the approach still entirely outside the old screen.
     */
    int bannerOffset(Sonic3kSpecialStageBanner banner, long tick, int side) {
        int offset = banner.getSlideOffset();
        if (banner.getPhase() == Sonic3kSpecialStageBanner.Phase.SLIDING_IN && offset > SCREEN_WIDTH / 2) {
            return offset + (offset - SCREEN_WIDTH / 2) * side / (BANNER_MAX_OFFSET - SCREEN_WIDTH / 2);
        }
        if (banner.isShowPerfect() && banner.getPhase() == Sonic3kSpecialStageBanner.Phase.SLIDING_OUT) {
            perfectDeparture = tick - offset / BANNER_SLIDE_SPEED;
        }
        if (banner.isVisible()) return offset;
        long start = banner.isShowPerfect() ? perfectDeparture : BANNER_DISPLAY_FRAMES;
        long distance = (tick - start) * BANNER_SLIDE_SPEED;
        return start >= 0 && distance > BANNER_MAX_OFFSET && distance < SCREEN_WIDTH / 2 + side
                ? (int) distance : -1;
    }
}
