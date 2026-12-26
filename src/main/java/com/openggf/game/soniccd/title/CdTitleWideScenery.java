package com.openggf.game.soniccd.title;

import com.openggf.configuration.WidescreenAspect;
import com.openggf.game.GameServices;
import com.openggf.game.soniccd.program.CdProgramScreenRenderer;
import com.openggf.game.soniccd.program.CdProgramScreenRenderer.Frame;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PatternAtlasRange;
import com.openggf.level.Pattern;
import com.openggf.level.PatternDesc;

import java.util.Arrays;

/**
 * Extends the title's scenery on wider displays. The picture in the middle is still the
 * program's own 256 x 224 pixels. The coast uses the title's mountain tiles and the clouds
 * continue the same projection and double buffering as the native image. The program renderer
 * draws the sea, emblem and sprites in their normal priority order.
 */
final class CdTitleWideScenery implements CdProgramScreenRenderer.TitleSides {
    private static final int NATIVE_WIDTH = CdTitleClouds.IMAGE_WIDTH;
    private static final int NATIVE_COLUMNS = NATIVE_WIDTH / 8;
    private static final int LEFT = 0, RIGHT = 1;
    private static final int PROGRAM_TILES = PatternAtlasRange.RESULTS_SCREENS.base();
    private static final int SIDE_TILES = PROGRAM_TILES + 0x1000;
    private static final int CLOUD_ROWS = CdTitleClouds.IMAGE_HEIGHT / 8;
    private static final int LAND_END = CdTitleProgram.WATER_TOP / 8;
    private static final int MAX_COLUMNS = (WidescreenAspect.SUPER_32_9.pixelWidth() - NATIVE_WIDTH) / 16;
    private static final int CLOUD_TILES = MAX_COLUMNS * CLOUD_ROWS;
    private static final int OPEN_SEA = -1, FLIP = 0x100;

    /**
     * Native land columns outward from each edge. Left: the big mountain's right slope (7-17),
     * flipped, falls to the sea, then the low hills' near end as an islet. Right: that slope follows
     * the native hills, then the whole hill range as a second island. Past the table is open sea.
     */
    private static final int[][] LAND = {
            columns(FLIP | 7, FLIP | 17, OPEN_SEA, 9, 17, 12, 23, 20),
            columns(12, 17, OPEN_SEA, 8, 20, 31, 12, 17)};

    private final Pattern pattern = new Pattern();
    private final PatternDesc desc = new PatternDesc();
    private final byte[] tile = new byte[32];
    private final byte[][][] uploadedClouds = new byte[2][2][];
    private int columns;
    private byte[] strip;

    /** Forget uploaded tiles: another program may have reused the atlas range. */
    void reset() { columns = 0; }

    void render(CdProgramScreenRenderer renderer, CdTitleProgram program) {
        Frame frame = program.screen();
        GraphicsManager graphics = GameServices.graphics();
        int projection = graphics.getProjectionWidth();
        if (projection <= WidescreenAspect.NATIVE_4_3.pixelWidth() || !frame.display() || graphics.isHeadlessMode()) {
            renderer.draw(frame);
            return;
        }
        // One column on each side adds 16 pixels to the projection.
        int needed = Math.min(MAX_COLUMNS, (projection - NATIVE_WIDTH + 15) / 16);
        boolean fresh = needed != columns;
        if (fresh) {
            columns = needed;
            strip = new byte[columns * CLOUD_ROWS * 32];
        }
        uploadClouds(graphics, program, fresh);
        renderer.drawWideTitle(frame, CdTitleProgram.WATER_TOP, this);
    }

    @Override
    public void draw(GraphicsManager graphics, Frame frame, int origin, boolean high) {
        graphics.beginPatternBatch();
        for (int side = LEFT; side <= RIGHT; side++) {
            int x = origin + firstColumn(side) * 8;
            if (high) drawSky(graphics, frame, side, x);
            else drawCoast(graphics, frame, side, x);
        }
        graphics.flushPatternBatch();
        graphics.flushScreenSpace();
    }

    private void drawSky(GraphicsManager graphics, Frame frame, int side, int startX) {
        desc.set(frame.planeB()[0]);
        for (int row = 0; row < CLOUD_ROWS; row++) {
            // ScrollBgBuf switches just the top 88 lines. The last row stays on buffer zero.
            int buffer = (frame.scrollB().applyAsInt(row * 8) & 0x100) >>> 8;
            int rowTile = cloudTile(buffer, side) + row;
            for (int column = 0; column < columns; column++) {
                graphics.renderPatternWithId(rowTile + column * CLOUD_ROWS, desc, startX + column * 8, row * 8);
            }
        }
    }

    private void drawCoast(GraphicsManager graphics, Frame frame, int side, int startX) {
        for (int column = 0; column < columns; column++) {
            int outward = side == LEFT ? columns - 1 - column : column;
            if (outward >= LAND[side].length) continue;
            int land = LAND[side][outward];
            if (land == OPEN_SEA) continue;
            for (int row = CLOUD_ROWS; row < LAND_END; row++) {
                int word = frame.planeB()[row * 64 + (land & 0xFF)];
                if ((word & 0x7FF) == 0) continue;
                desc.set((land & FLIP) != 0 ? word ^ 0x800 : word);
                graphics.renderPatternWithId(PROGRAM_TILES + (word & 0x7FF), desc, startX + column * 8, row * 8);
            }
        }
    }

    /** A side follows the native half beside it, so one side changes per frame, as the program copies halves. */
    private void uploadClouds(GraphicsManager graphics, CdTitleProgram program, boolean fresh) {
        graphics.beginPatternAtlasBatch();
        try {
            for (int buffer = 0; buffer < 2; buffer++) {
                for (int side = LEFT; side <= RIGHT; side++) {
                    byte[] trace = program.cloudTrace(buffer, side);
                    if (!fresh && trace == uploadedClouds[buffer][side]) continue;
                    program.clouds().sample(trace, firstColumn(side), strip);
                    int first = cloudTile(buffer, side);
                    for (int t = 0; t < columns * CLOUD_ROWS; t++) {
                        System.arraycopy(strip, t * 32, tile, 0, 32);
                        pattern.fromSegaFormat(tile);
                        graphics.cachePatternTexture(pattern, first + t);
                    }
                    uploadedClouds[buffer][side] = trace;
                }
            }
        } finally {
            graphics.endPatternAtlasBatch();
        }
    }

    private int firstColumn(int side) { return side == LEFT ? -columns : NATIVE_COLUMNS; }

    private static int cloudTile(int buffer, int side) { return SIDE_TILES + (buffer * 2 + side) * CLOUD_TILES; }

    /** Inclusive column runs, up or down; {@link #OPEN_SEA} is followed by a count. */
    private static int[] columns(int... runs) {
        int[] out = new int[0];
        for (int i = 0; i < runs.length; i += 2) {
            int from = runs[i], to = runs[i + 1];
            int length = from == OPEN_SEA ? to : Math.abs(to - from) + 1, at = out.length;
            out = Arrays.copyOf(out, at + length);
            for (int c = 0; c < length; c++) out[at + c] = from == OPEN_SEA ? OPEN_SEA : from + (to < from ? -c : c);
        }
        return out;
    }
}
