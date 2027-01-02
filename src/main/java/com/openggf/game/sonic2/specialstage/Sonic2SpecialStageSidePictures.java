package com.openggf.game.sonic2.specialstage;

import com.openggf.game.SpecialStageViewport;
import com.openggf.game.sonic2.specialstage.look.HalfpipePictures;
import com.openggf.game.sonic2.specialstage.look.HalfpipeTrack;
import com.openggf.graphics.QuadRenderer;
import com.openggf.graphics.ShaderProgram;
import com.openggf.level.Pattern;
import com.openggf.platform.gl.GL;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.Arrays;

import static com.openggf.platform.gl.GL.*;

/**
 * Carries the original's track on past both edges of its 256 columns, for wider screens.
 *
 * <p>The ROM has 56 finished track pictures, exactly as wide as the console could show.
 * {@link HalfpipePictures} draws the same 56 from the 3D pipe that was measured from them, only wider,
 * in the same colours and the same large dots. The middle of the screen stays the ROM's own; this
 * supplies only what is beside it.</p>
 *
 * <p>The pipe and the ROM's pictures differ by a dot or so here and there. So each side is slid up or
 * down to meet the ROM's edge, line by line, and the slide dies away further out.</p>
 */
final class Sonic2SpecialStageSidePictures {
    private static final int PICTURES = Sonic2SpecialStageConstants.TRACK_FRAME_COUNT, LINES = HalfpipePictures.LINES;
    private static final int COLUMNS = SpecialStageViewport.H32_WIDTH, DOTS = HalfpipePictures.DOTS, ACROSS = 4;
    /** The slide is gone this many dots out. */
    private static final double SLIDE_OUT = 20;
    /** Lining up: what it costs to leave an edge without a partner, or to pair edges of different colours. */
    private static final int NO_PARTNER = 7, WRONG_COLOUR = 5;
    /** A track that shows every picture with its usual neighbours. */
    static final byte[] SAMPLE_LAYOUT = {1, 0, 1, 1, 2, 3, 3, 4, 1, 1};
    private static final int[] SAMPLE_SEGMENTS = {1, 3, 4, 5, 6, 7};
    /**
     * How far each picture's camera is off the smooth ride: along, right, up, heading, pitch, nearest ring.
     * {@code tools/special-stage-looks/look.sh cameras} works it out from the outer sixth of the ROM's pictures.
     */
    static final double[][] OFF = {
            {-.036, 0, -.001, -.0009, .0009, 0}, {-.006, .003, .006, .0025, 0, 0}, {.048, 0, 0, .0001, 0, 0}, {.033, -.001, 0, 0, 0, 0},
            {-.07, 0, 0, -.0043, 0, 0}, {0, .001, .005, 0, 0, -.017}, {-.002, 0, -.002, 0, 0, -.043}, {-.063, .001, 0, 0, 0, 0},
            {-.238, .004, 0, 0, -.0072, 0}, {.077, .005, .022, 0, -.0198, .034}, {0, -.003, .01, 0, -.0029, -.094}, {.119, 0, -.004, .0011, .0011, .288},
            {.025, 0, 0, 0, 0, 0}, {-.037, 0, -.008, 0, .0085, 0}, {-.006, 0, .009, 0, .0033, -.016}, {.07, -.007, 0, 0, 0, 0},
            {.026, .004, -.004, 0, 0, 0}, {-.072, .002, 0, 0, 0, -.078}, {.072, 0, .004, 0, 0, 0}, {0, 0, 0, 0, .0008, 0},
            {0, 0, 0, 0, .0009, 0}, {-.017, 0, 0, 0, 0, 0}, {0, .002, .006, 0, -.0026, -.001}, {.003, .003, 0, 0, 0, 0},
            {.002, 0, -.001, .0025, 0, 0}, {.027, -.011, -.002, 0, 0, 0}, {-.072, -.003, 0, 0, 0, -.005}, {0, 0, -.011, .0001, .01, -.053},
            {-.089, 0, 0, .0003, 0, 0}, {-.012, 0, 0, 0, -.0001, 0}, {-.078, 0, .007, 0, -.0098, 0}, {.016, 0, .025, 0, -.0064, -.043},
            {.054, 0, 0, 0, 0, 0}, {.074, -.004, 0, -.0009, 0, 0}, {.12, 0, .001, 0, -.0043, .048}, {.016, .004, 0, 0, 0, -.032},
            {.166, -.007, .004, .0026, 0, 0}, {.001, 0, 0, 0, 0, 0}, {-.036, -.002, -.005, -.0002, .0043, 0}, {-.048, 0, .001, -.0009, 0, 0},
            {0, .002, .01, 0, 0, -.001}, {.093, -.001, 0, .0016, -.0006, 0}, {-.014, -.008, 0, .0052, 0, 0}, {.044, -.003, -.002, .0032, 0, 0},
            {-.061, .003, 0, -.0041, 0, 0}, {0, .004, .004, 0, 0, 0}, {-.039, -.003, 0, .0017, 0, 0}, {-.072, 0, 0, 0, 0, 0},
            {-.043, -.001, 0, 0, 0, 0}, {0, 0, .002, 0, .0009, 0}, {.072, 0, .004, 0, 0, 0}, {0, -.001, 0, 0, 0, 0},
            {0, 0, 0, 0, .0008, 0}, {0, 0, .002, 0, .001, 0}, {.016, .004, -.004, 0, .0026, -.009}, {-.043, 0, .002, 0, .0001, 0}
    };

    /**
     * On straights each painted ring goes from inside the ROM's picture to wider than any screen in one step, so a
     * wide screen would never show it leave. The sides show it in between instead, this many radii ahead of the
     * camera. Any further on, it would reach into the ROM's own columns, which no longer have it.
     */
    private static final double PASSING = 0.88;

    private final Sonic2SpecialStageDataLoader loader;
    private final QuadRenderer quad = new QuadRenderer();
    private ShaderProgram shader;
    private int texture, width;
    private Object context;

    Sonic2SpecialStageSidePictures(Sonic2SpecialStageDataLoader loader) {
        this.loader = loader;
    }

    /** Gets ready for this width. Call it where GL calls are allowed and the state is put back afterwards. */
    void prepare(int logicalWidth) {
        if (context != GL.getCapabilities()) {
            shader = null;
            texture = 0;
            context = GL.getCapabilities();
        }
        if (texture != 0 && width == logicalWidth) return;
        try {
            if (shader == null) {
                shader = new ShaderProgram(ShaderProgram.FULLSCREEN_VERTEX_SHADER, "shaders/shader_s2_track_sides.glsl");
                quad.init();
            }
            upload(sides(logicalWidth), logicalWidth);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException("Cannot widen the special stage track", e);
        }
    }

    boolean ready(int logicalWidth) {
        return texture != 0 && width == logicalWidth && context == GL.getCapabilities();
    }

    static HalfpipePictures.View[] views() {
        HalfpipeTrack track = new HalfpipeTrack(SAMPLE_LAYOUT);
        double[] places = places();
        HalfpipePictures.View[] views = new HalfpipePictures.View[PICTURES];
        for (int i = 0; i < PICTURES; i++) {
            double[] off = OFF[i];
            double s = places[i] + off[0];
            // A ring level with the camera was on its way out in the picture before.
            double[] passing = track.hoops(track.along(s, HalfpipeTrack.HOOP_HALF_WIDTH), track.along(s, PASSING));
            double ring = passing.length == 0 ? off[5] : PASSING - track.units(s, passing[0]);
            views[i] = new HalfpipePictures.View(s, off[1], off[2], off[3], off[4], ring);
        }
        return views;
    }

    /** Where on the sample track each picture belongs. */
    static double[] places() {
        double[] places = new double[PICTURES];
        Arrays.fill(places, -1);
        HalfpipeTrack.Segment[] segments = new HalfpipeTrack(SAMPLE_LAYOUT).segments();
        for (int index : SAMPLE_SEGMENTS) {
            int[] pictures = Sonic2SpecialStageDataLoader.getSegmentAnimation(SAMPLE_LAYOUT[index]);
            for (int k = 0; k < pictures.length; k++) {
                if (places[pictures[k]] < 0) places[pictures[k]] = segments[index].start() + k;
            }
        }
        for (double place : places) if (place < 0) throw new IllegalStateException("A track picture has no place");
        return places;
    }

    /** How many dots each side needs. The outermost may be cut in half by the edge of the screen. */
    static int dots(int logicalWidth) {
        return ((logicalWidth - COLUMNS) / 2 + 1) / 2;
    }

    /**
     * The new dots of every picture, {@link #ACROSS} pictures to a row and top line first, as palette entries.
     * Each picture has its left side and then its right one, with the ROM's own dots left out between them.
     */
    byte[] sides(int logicalWidth) throws IOException {
        int side = dots(logicalWidth), stored = side * 2, wide = DOTS + stored, w = stored * ACROSS;
        byte[] pictures = HalfpipePictures.draw(new HalfpipeTrack(SAMPLE_LAYOUT), views(), wide);
        byte[] texels = new byte[w * ((PICTURES + ACROSS - 1) / ACROSS * LINES)];
        for (int picture = 0; picture < PICTURES; picture++) {
            byte[] rom = romPicture(loader, picture);
            int start = picture * LINES * wide, corner = picture / ACROSS * LINES * w + picture % ACROSS * stored;
            for (int right = 0; right < 2; right++) {
                int inner = right * (DOTS - 1);
                double[] slide = slide(column(rom, inner, DOTS), column(pictures, start + side + inner, wide));
                for (int out = 0; out < side; out++) {
                    int x = right == 0 ? side - 1 - out : side + out;
                    double t = Math.min(1, out / SLIDE_OUT);
                    copySlid(pictures, start + x + right * DOTS, wide, slide, 1 - t * t * (3 - 2 * t), texels, corner + x, w);
                }
            }
        }
        return texels;
    }

    private static byte[] column(byte[] picture, int top, int wide) {
        byte[] column = new byte[LINES];
        for (int line = 0; line < LINES; line++) column[line] = picture[top + line * wide];
        return column;
    }

    /**
     * Copies one column of dots, slid by this much of each line's slide. It is a method of its own because
     * Java 25's compiler crashed in about one run of five when this loop was the innermost of four.
     */
    private static void copySlid(byte[] from, int top, int wide, double[] slide, double much, byte[] to, int toTop, int toWide) {
        for (int line = 0; line < LINES; line++) {
            int slid = (int) Math.floor(line + slide[line] * much + 0.5);
            to[toTop + line * toWide] = from[top + Math.clamp(slid, 0, LINES - 1) * wide];
        }
    }

    private void upload(byte[] sides, int logicalWidth) {
        int w = dots(logicalWidth) * 2 * ACROSS, h = sides.length / w;
        ByteBuffer texels = ByteBuffer.allocateDirect(sides.length).put(sides).flip();
        if (texture == 0) texture = glGenTextures();
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, texture);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_R8, w, h, 0, GL_RED, GL_UNSIGNED_BYTE, texels);
        glPixelStorei(GL_UNPACK_ALIGNMENT, 4);
        width = logicalWidth;
    }

    /**
     * One of the ROM's pictures as palette entries, {@link HalfpipePictures#DOTS} to a line. Each tile row holds four
     * lines of 32 tiles, and in every tile the lines are the same and the pixels come in pairs.
     */
    static byte[] romPicture(Sonic2SpecialStageDataLoader loader, int picture) throws IOException {
        int[] tiles = Sonic2TrackFrameDecoder.decodeFrameCached(picture, loader.getTrackFrame(picture), false);
        Pattern[] art = loader.getTrackArtPatterns();
        byte[] entries = new byte[LINES * DOTS];
        for (int i = 0; i < entries.length; i++) {
            int line = i / DOTS, dot = i % DOTS;
            int word = tiles[line / 4 * Sonic2TrackFrameDecoder.VDP_PLANE_WIDTH + line % 4 * (DOTS / 4) + dot / 4];
            int colour = art[word & 0x7FF].getPixel(((word & 0x800) != 0 ? 3 - dot % 4 : dot % 4) * 2, line % 4 * 2) & 15;
            entries[i] = (byte) (colour == 0 ? 0 : (word >> 13 & 3) * 16 + colour);
        }
        return entries;
    }

    /** How far down the drawn column to look for what belongs on each line beside the ROM's. */
    private static double[] slide(byte[] rom, byte[] drawn) {
        int[][] a = changes(rom), b = changes(drawn);
        int[][] cost = new int[a.length + 1][b.length + 1];
        for (int i = 1; i <= a.length; i++) cost[i][0] = i * NO_PARTNER;
        for (int j = 1; j <= b.length; j++) cost[0][j] = j * NO_PARTNER;
        for (int i = 1; i <= a.length; i++) {
            for (int j = 1; j <= b.length; j++) {
                cost[i][j] = Math.min(cost[i - 1][j - 1] + pair(a[i - 1], b[j - 1]),
                        Math.min(cost[i - 1][j], cost[i][j - 1]) + NO_PARTNER);
            }
        }
        double[] slide = new double[LINES];
        int i = a.length, j = b.length, below = LINES - 1;
        double last = Double.NaN;
        int lastLine = 0;
        while (i > 0 && j > 0) {
            if (cost[i][j] == cost[i - 1][j - 1] + pair(a[i - 1], b[j - 1])) {
                int line = a[i - 1][0];
                double here = b[j - 1][0] - line;
                for (int y = below; y >= line; y--) {
                    slide[y] = Double.isNaN(last) || lastLine == line ? here : here + (last - here) * (y - line) / (lastLine - line);
                }
                below = line - 1;
                last = here;
                lastLine = line;
                i--;
                j--;
            } else if (cost[i][j] == cost[i - 1][j] + NO_PARTNER) {
                i--;
            } else {
                j--;
            }
        }
        for (int y = below; y >= 0; y--) slide[y] = Double.isNaN(last) ? 0 : last;
        return slide;
    }

    private static int pair(int[] a, int[] b) {
        return Math.abs(a[0] - b[0]) + (a[1] == b[1] ? 0 : WRONG_COLOUR) + (a[2] == b[2] ? 0 : WRONG_COLOUR);
    }

    /** Every change of paint down a column: its line, then the paint above and below it. */
    private static int[][] changes(byte[] column) {
        int[][] found = new int[LINES][];
        int count = 0;
        for (int y = 1; y < LINES; y++) {
            int above = paint(column[y - 1]), below = paint(column[y]);
            if (above != below) found[count++] = new int[] {y, above, below};
        }
        return Arrays.copyOf(found, count);
    }

    /** Sky, pipe, stripe or yellow, whatever the shade. */
    static int paint(byte entry) {
        return switch (entry) {
            case 49, 51, 54 -> 1;
            case 50, 52, 53 -> 2;
            case 55 -> 3;
            default -> 0;
        };
    }

    /** Fills the columns of the current viewport that the ROM's picture leaves. The caller puts the GL state back. */
    void draw(int picture, boolean mirrored, int paletteTexture, int paletteRow) {
        int[] view = new int[4];
        glGetIntegerv(GL_VIEWPORT, view);
        int program = shader.getProgramId(), side = dots(width);
        shader.use();
        glActiveTexture(GL_TEXTURE1);
        glBindTexture(GL_TEXTURE_2D, texture);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, paletteTexture);
        glUniform1i(glGetUniformLocation(program, "Palette"), 0);
        glUniform1i(glGetUniformLocation(program, "Sides"), 1);
        glUniform1i(glGetUniformLocation(program, "PaletteRow"), paletteRow);
        glUniform4f(glGetUniformLocation(program, "DrawViewport"), view[0], view[1], view[2], view[3]);
        glUniform1i(glGetUniformLocation(program, "LogicalWidth"), width);
        glUniform1i(glGetUniformLocation(program, "Left"), (width - COLUMNS) / 2);
        glUniform1i(glGetUniformLocation(program, "Side"), side);
        GL.glUniform2i(glGetUniformLocation(program, "Picture"), picture % ACROSS * side * 2, picture / ACROSS * LINES);
        glUniform1i(glGetUniformLocation(program, "Mirrored"), mirrored ? 1 : 0);
        quad.draw(0, 0, width, SpecialStageViewport.NATIVE_HEIGHT);
    }

    void cleanup() {
        if (shader != null && context == GL.getCapabilities()) {
            shader.cleanup();
            quad.cleanup();
            if (texture != 0) glDeleteTextures(texture);
        }
        shader = null;
        texture = 0;
        width = 0;
    }
}
