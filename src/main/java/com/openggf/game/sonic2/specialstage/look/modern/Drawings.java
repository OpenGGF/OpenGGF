package com.openggf.game.sonic2.specialstage.look.modern;

import com.openggf.game.sonic2.specialstage.look.LookKit;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;

import static com.openggf.platform.gl.GL.*;

/**
 * The letters, the figures, the checkpoint's winged ring and its hand, drawn for this look out of corners and curves.
 *
 * <p>They are kept as distances to their lines, which the graphics card works out once. A line is then sharp at any size,
 * and an outline, a bevel or a shadow is only another distance from it.</p>
 */
final class Drawings implements AutoCloseable {
    /** How far a distance reaches to both sides of a line, in units of the drawing, and how finely it is kept. */
    static final double REACH = 4, PER_UNIT = 5;
    /** Capitals and figures are drawn this high, and most of them this wide. */
    static final double TALL = 16, WIDE = 10;
    /** The small capitals of the names: as wide as the others, and not half as high. */
    private static final double SMALL_WIDE = 0.86, SMALL_HIGH = 7 / TALL;
    private static final int SHEET_WIDE = 1024, SHEET_HIGH = 1280, ROW = 2048, ROWS = 2;
    private static final int GL_RGBA32F = 0x8814;
    /** How many letters one step of the opening works out. */
    private static final int AT_ONCE = 6;

    /** A drawing's place on the sheet from 0 to 1, and its box in units with the room around it. {@code advance} is its own width. */
    record Cell(double u, double v, double uWide, double vHigh, double left, double top, double width, double height, double advance) { }

    /** Pieces to be drawn into one channel of a cell: lines with a thickness, or the border of an area. */
    private record Job(Cell cell, int layer, int first, int count, boolean lines, double wide, double high) { }

    final int sheet = glGenTextures();
    private final Cell[] tall = new Cell[128], small = new Cell[128];
    Cell frame, wing, hand;

    private LookKit.Program program;
    private final int buffer = glGenFramebuffers(), pieces = glGenTextures();
    private final FloatBuffer lines = LookKit.floats(ROW * ROWS * 2 * 4);
    private final List<Job> jobs = new ArrayList<>();
    private int count, shelfX, shelfY, shelfHeight;

    Drawings(Scene scene) {
        for (int i = 0; i < LETTERS.length; i += AT_ONCE) {
            int from = i, to = Math.min(i + AT_ONCE, LETTERS.length);
            scene.making.add(() -> { for (int k = from; k < to; k++) letter(LETTERS[k]); });
        }
        scene.making.add(() -> {
            area(frame = cell(0, 0, 52, 26), 0, FRAME);
            wing = cell(8, -26, 48, 20);
            area(wing, 0, WING);
            strokes(wing, 1, WING_LINES);
            strokes(wing, 2, WING_SHINE);
            hand = cell(-24, -27, 26, 22);
            area(hand, 0, GLOVE);
            strokes(hand, 1, CREASES);
            area(hand, 2, CUFF);
            strokes(hand, 3, FOLDS);
        });
        scene.program("common/fullscreen.vert", "modern/draw.frag", made -> program = made);
        scene.making.add(() -> make(scene.screen));
    }

    /** One drawing, which may stand for several characters. */
    private void letter(String[] drawing) {
        String same = drawing[0];
        double width = Double.parseDouble(drawing[1]);
        Cell cell = cell(0, 0, width, TALL);
        area(cell, 0, drawing[2]);
        Job job = jobs.getLast();
        Cell little = cell(0, 0, width * SMALL_WIDE, TALL * SMALL_HIGH);
        jobs.add(new Job(little, 0, job.first, job.count, false, SMALL_WIDE, SMALL_HIGH));
        for (char c : same.toCharArray()) {
            tall[c] = cell;
            small[c] = little;
        }
    }

    /** Whether everything in a name but its spaces has a drawing. */
    static boolean has(String name) {
        for (char c : name.toCharArray()) if (c != ' ' && !(c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || "!\"-.".indexOf(c) >= 0)) return false;
        return true;
    }

    /** Null for a letter that has not been drawn. */
    Cell letter(char c, boolean isSmall) {
        return c >= 128 ? null : (isSmall ? small : tall)[c];
    }

    private Cell cell(double left, double top, double right, double bottom) {
        double width = right - left + REACH * 2, height = bottom - top + REACH * 2;
        int across = (int) Math.ceil(width * PER_UNIT), down = (int) Math.ceil(height * PER_UNIT);
        if (shelfX + across > SHEET_WIDE) {
            shelfX = 0;
            shelfY += shelfHeight;
            shelfHeight = 0;
        }
        if (shelfY + down > SHEET_HIGH) throw new IllegalStateException("The drawings no longer fit on their sheet");
        Cell cell = new Cell((double) shelfX / SHEET_WIDE, (double) shelfY / SHEET_HIGH, width * PER_UNIT / SHEET_WIDE, height * PER_UNIT / SHEET_HIGH,
                left - REACH, top - REACH, width, height, right - left);
        shelfX += across;
        shelfHeight = Math.max(shelfHeight, down);
        return cell;
    }

    /**
     * What lies inside an odd number of closed paths. A corner is "x,y", or "x,y,r" when it is rounded off more or less than others;
     * {@code ~} in front of a path makes one curve of it, which is sharp only where a corner stands twice.
     */
    private void area(Cell cell, int layer, String drawing) {
        int first = count;
        for (String path : drawing.split("\\|")) {
            double[][] at = corners(path);
            boolean curved = path.strip().startsWith("~");
            double[] from = null, start = null;
            for (int i = 0; i < at.length; i++) {
                double[] before = at[(i + at.length - 1) % at.length], here = at[i], after = at[(i + 1) % at.length];
                double[] in = towards(here, before, curved), out = towards(here, after, curved);
                if (from == null) start = in;
                else piece(from, in, 0, 0);
                from = bend(in, here, out, 0, 0, 0);
            }
            piece(from, start, 0, 0);
        }
        jobs.add(new Job(cell, layer, first, count - first, false, 1, 1));
    }

    /** Lines, each a curve along its points: "from,to:x,y x,y ..." with half its thickness at both ends. */
    private void strokes(Cell cell, int layer, String drawing) {
        int first = count;
        for (String each : drawing.split("\\|")) {
            String[] parts = each.strip().split(":"), thick = parts[0].split(",");
            double r0 = Double.parseDouble(thick[0]), r1 = Double.parseDouble(thick[1]);
            double[][] at = corners(parts[1]);
            double[] from = at[0];
            for (int i = 1; i < at.length - 1; i++) {
                double[] to = i == at.length - 2 ? at[i + 1] : towards(at[i], at[i + 1], true);
                double t0 = (i - 1.0) / (at.length - 2), t1 = (double) i / (at.length - 2);
                from = bend(from, at[i], to, r0 + (r1 - r0) * t0, r0 + (r1 - r0) * t1, 1);
            }
            if (at.length == 2) piece(from, at[1], r0, r1);
        }
        jobs.add(new Job(cell, layer, first, count - first, true, 1, 1));
    }

    private static double[][] corners(String path) {
        String[] each = path.strip().replace("~", "").strip().split("\\s+");
        double[][] at = new double[each.length][];
        for (int i = 0; i < each.length; i++) {
            String[] n = each[i].split(",");
            at[i] = new double[] {Double.parseDouble(n[0]), Double.parseDouble(n[1]), n.length > 2 ? Double.parseDouble(n[2]) : 0.9};
        }
        return at;
    }

    /** Where a corner's curve begins on the way to the next corner. */
    private static double[] towards(double[] here, double[] next, boolean curved) {
        double dx = next[0] - here[0], dy = next[1] - here[1], far = Math.hypot(dx, dy);
        double part = far == 0 ? 0 : curved ? 0.5 : Math.min(here[2] / far, 0.5);
        return new double[] {here[0] + dx * part, here[1] + dy * part};
    }

    private double[] bend(double[] from, double[] over, double[] to, double r0, double r1, int thick) {
        int steps = Math.clamp(Math.round(2.4 * Math.sqrt(Math.hypot(to[0] - from[0], to[1] - from[1]))), 1, 10);
        double[] last = from;
        for (int i = 1; i <= steps; i++) {
            double t = (double) i / steps, a = (1 - t) * (1 - t), b = 2 * t * (1 - t), c = t * t;
            double[] next = {a * from[0] + b * over[0] + c * to[0], a * from[1] + b * over[1] + c * to[1]};
            piece(last, next, thick * (r0 + (r1 - r0) * (t - 1.0 / steps)), thick * (r0 + (r1 - r0) * t));
            last = next;
        }
        return to;
    }

    private void piece(double[] a, double[] b, double r0, double r1) {
        if (a[0] == b[0] && a[1] == b[1]) return;
        if (count == ROW * ROWS) throw new IllegalStateException("Too many pieces in the drawings");
        int at = (count / ROW * 2 * ROW + count % ROW) * 4;
        lines.put(at, (float) a[0]).put(at + 1, (float) a[1]).put(at + 2, (float) b[0]).put(at + 3, (float) b[1]);
        lines.put(at + ROW * 4, (float) r0).put(at + ROW * 4 + 1, (float) r1);
        count++;
    }

    private void make(LookKit.Screen screen) {
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, sheet);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, SHEET_WIDE, SHEET_HIGH, 0, GL_RGBA, GL_UNSIGNED_BYTE, (ByteBuffer) null);
        LookKit.filter(GL_LINEAR, GL_CLAMP_TO_EDGE);
        glBindTexture(GL_TEXTURE_2D, pieces);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA32F, ROW, ROWS * 2, 0, GL_RGBA, GL_FLOAT, lines.rewind());
        LookKit.filter(GL_NEAREST, GL_CLAMP_TO_EDGE);
        glBindFramebuffer(GL_FRAMEBUFFER, buffer);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, sheet, 0);
        glDisable(GL_BLEND);
        glDisable(GL_DEPTH_TEST);
        glClearColor(0, 0, 0, 0);
        glClear(GL_COLOR_BUFFER_BIT);
        program.use().texture("uPieces", 0, pieces);
        glViewport(0, 0, SHEET_WIDE, SHEET_HIGH);
        glEnable(GL_SCISSOR_TEST);
        for (Job job : jobs) {
            Cell cell = job.cell;
            int x = (int) Math.round(cell.u * SHEET_WIDE), y = (int) Math.round(cell.v * SHEET_HIGH), layer = job.layer;
            glScissor(x, y, (int) Math.ceil(cell.width * PER_UNIT), (int) Math.ceil(cell.height * PER_UNIT));
            glColorMask(layer == 0, layer == 1, layer == 2, layer == 3);
            program.set("uCorner", x, y, (float) cell.left, (float) cell.top).set("uPerUnit", (float) PER_UNIT, (float) REACH)
                    .set("uFirst", job.first).set("uCount", job.count).set("uLines", job.lines ? 1 : 0)
                    .set("uSize", (float) job.wide, (float) job.high);
            screen.draw();
        }
        glColorMask(true, true, true, true);
        glDisable(GL_SCISSOR_TEST);
        program.close();
        glDeleteFramebuffers(buffer);
        glDeleteTextures(pieces);
    }

    @Override public void close() {
        glDeleteTextures(sheet);
    }

    // The drawings. Letters stand on a grid 10 wide and 16 high, everything else around its own middle.

    private static final String[][] LETTERS = {
            {"0O", "10", "0,0,3.2 10,0,3.2 10,16,3.2 0,16,3.2 | 3.5,3.5,1.1 6.5,3.5,1.1 6.5,12.5,1.1 3.5,12.5,1.1"},
            {"1", "7", "0,2.4 3.2,0 6.4,0 6.4,16 2.8,16 2.8,4.9 0,5.6"},
            {"2", "10", "0,0,3.2 10,0,3.2 10,8.2,2.4 3.8,11.2,0.8 3.8,12.5,0.3 10,12.5 10,16 0,16 0,9.6,2 6.5,6.6,0.8 6.5,3.5,0.8 3.5,3.5,0.8 3.5,5.6 0,5.6"},
            {"3", "10", "0,0,3.2 10,0,3.2 10,7,1.6 8.8,8,0.6 10,9,1.6 10,16,3.2 0,16,3.2 0,10.6 3.5,10.6 3.5,12.5,0.8 6.5,12.5,0.8 6.5,9.6,0.8 3.2,9.6 3.2,6.4 6.5,6.4,0.8 6.5,3.5,0.8 3.5,3.5,0.8 3.5,5.4 0,5.4"},
            {"4", "10.4", "4.2,0 8.5,0 8.5,8.7,0.3 10.4,8.7 10.4,12.1 8.5,12.1,0.3 8.5,16 5,16 5,12.1,0.3 0,12.1 0,8.6 | 5,4.9,0.3 5,8.7,0.3 3,8.7,0.4"},
            {"5", "10", "0,0 9.6,0 9.6,3.5 3.5,3.5,0.3 3.5,5.7,0.3 10,5.7,3.2 10,16,3.2 0,16,3.2 0,10.9 3.5,10.9 3.5,12.5,0.8 6.5,12.5,0.8 6.5,9.2,0.8 0,9.2"},
            {"6", "10", "0,0,3.2 10,0,3.2 10,5 6.5,5 6.5,3.5,0.8 3.5,3.5,0.8 3.5,6,0.3 10,6,3.2 10,16,3.2 0,16,3.2 | 3.5,9.4,0.8 6.5,9.4,0.8 6.5,12.6,0.8 3.5,12.6,0.8"},
            {"7", "10", "0,0 10,0 10,4.6,1.4 6.4,16 2.6,16 6.2,4.6,0.8 6.2,3.6,0.3 0,3.6"},
            {"8", "10", "0,0,3.2 10,0,3.2 10,6.8,1.6 8.9,7.8,0.6 10,8.8,1.6 10,16,3.2 0,16,3.2 0,8.8,1.6 1.1,7.8,0.6 0,6.8,1.6 | 3.5,3.3,0.8 6.5,3.3,0.8 6.5,6.3,0.8 3.5,6.3,0.8 | 3.5,9.4,0.8 6.5,9.4,0.8 6.5,12.7,0.8 3.5,12.7,0.8"},
            {"9", "10", "10,16,3.2 0,16,3.2 0,11 3.5,11 3.5,12.5,0.8 6.5,12.5,0.8 6.5,10,0.3 0,10,3.2 0,0,3.2 10,0,3.2 | 6.5,6.6,0.8 3.5,6.6,0.8 3.5,3.4,0.8 6.5,3.4,0.8"},
            {"A", "10", "0,0,3.6 10,0,3.6 10,16 6.5,16 6.5,11.4,0.3 3.5,11.4,0.3 3.5,16 0,16 | 3.5,3.6,1.1 6.5,3.6,1.1 6.5,8,0.3 3.5,8,0.3"},
            {"B", "10", "0,0 10,0,3.2 10,6.8,1.6 8.9,7.8,0.6 10,8.8,1.6 10,16,3.2 0,16 | 3.5,3.3,0.3 6.5,3.3,0.8 6.5,6.3,0.8 3.5,6.3,0.3 | 3.5,9.4,0.3 6.5,9.4,0.8 6.5,12.7,0.8 3.5,12.7,0.3"},
            {"C", "10", "0,0,3.2 10,0,3.2 10,5.8 6.5,5.8 6.5,3.5,0.8 3.5,3.5,0.8 3.5,12.5,0.8 6.5,12.5,0.8 6.5,10.2 10,10.2 10,16,3.2 0,16,3.2"},
            {"D", "10", "0,0 10,0,3.6 10,16,3.6 0,16 | 3.5,3.5,0.3 6.5,3.5,1.1 6.5,12.5,1.1 3.5,12.5,0.3"},
            {"E", "9.4", "0,0 9.4,0 9.4,3.5 3.5,3.5,0.3 3.5,6.25,0.3 8.4,6.25 8.4,9.75 3.5,9.75,0.3 3.5,12.5,0.3 9.4,12.5 9.4,16 0,16"},
            {"F", "9.4", "0,0 9.4,0 9.4,3.5 3.5,3.5,0.3 3.5,6.5,0.3 8.4,6.5 8.4,10 3.5,10,0.3 3.5,16 0,16"},
            {"G", "10", "0,0,3.2 10,0,3.2 10,5.4 6.5,5.4 6.5,3.5,0.8 3.5,3.5,0.8 3.5,12.5,0.8 6.5,12.5,0.8 6.5,10.7,0.3 5.2,10.7 5.2,7.6 10,7.6 10,16 7.3,16 6.8,15.2,0.3 5.6,16 0,16,3.2"},
            {"H", "10", "0,0 3.5,0 3.5,6.25,0.3 6.5,6.25,0.3 6.5,0 10,0 10,16 6.5,16 6.5,9.75,0.3 3.5,9.75,0.3 3.5,16 0,16"},
            {"I", "3.9", "0,0 3.9,0 3.9,16 0,16"},
            // For lines in which every letter has as much room as the next.
            {"|", "8", "0,0 8,0 8,3.4 5.8,3.4,0.3 5.8,12.6,0.3 8,12.6 8,16 0,16 0,12.6 2.2,12.6,0.3 2.2,3.4,0.3 0,3.4"},
            {"J", "10", "6.5,0 10,0 10,16,3.2 0,16,3.2 0,10.4 3.5,10.4 3.5,12.5,0.8 6.5,12.5,0.8"},
            {"K", "10.4", "0,0 3.5,0 3.5,6,0.3 6.4,0 10.3,0 7,7.6,0.8 10.4,16 6.5,16 3.5,9.6,0.3 3.5,16 0,16"},
            {"L", "9.4", "0,0 3.5,0 3.5,12.5,0.3 9.4,12.5 9.4,16 0,16"},
            {"M", "12.4", "0,0 3.6,0 6.2,6.4,0.4 8.8,0 12.4,0 12.4,16 9.1,16 9.1,8,0.3 7.1,12.6 5.3,12.6 3.3,8,0.3 3.3,16 0,16"},
            {"N", "10.6", "0,0 3.3,0 7.3,7.8,0.3 7.3,0 10.6,0 10.6,16 7.3,16 3.3,8.2,0.3 3.3,16 0,16"},
            {"P", "10", "0,0 10,0,3.2 10,10.2,3.2 3.5,10.2,0.3 3.5,16 0,16 | 3.5,3.4,0.3 6.5,3.4,0.8 6.5,6.8,0.8 3.5,6.8,0.3"},
            {"Q", "10.6", "0,0,3.2 10,0,3.2 10,12.8,0.8 10.6,16.4 7.6,16.4 7.1,16,0.3 0,16,3.2 | 3.5,3.5,1.1 6.5,3.5,1.1 6.5,12.5,1.1 3.5,12.5,1.1"},
            {"R", "10", "0,0 10,0,3.2 10,7.8,1.6 8.8,8.9,0.6 10,10,1.6 10,16 6.5,16 6.5,10.7,0.8 3.5,10.7,0.3 3.5,16 0,16 | 3.5,3.4,0.3 6.5,3.4,0.8 6.5,7.3,0.8 3.5,7.3,0.3"},
            {"S", "10", "0,0,3.2 10,0,3.2 10,5 6.5,5 6.5,3.5,0.8 3.5,3.5,0.8 3.5,6.25,0.8 10,6.25,3.2 10,16,3.2 0,16,3.2 0,11 3.5,11 3.5,12.5,0.8 6.5,12.5,0.8 6.5,9.75,0.8 0,9.75,3.2"},
            {"T", "10", "0,0 10,0 10,3.6 6.8,3.6,0.3 6.8,16 3.2,16 3.2,3.6,0.3 0,3.6"},
            {"U", "10", "0,0 3.5,0 3.5,12.5,0.8 6.5,12.5,0.8 6.5,0 10,0 10,16,3.2 0,16,3.2"},
            {"V", "10.6", "0,0 3.7,0 5.3,9.8,0.2 6.9,0 10.6,0 7.4,16,1.2 3.2,16,1.2"},
            {"W", "13", "0,0 3.4,0 4.2,9,0.2 5.4,4 7.6,4 8.8,9,0.2 9.6,0 13,0 11.3,16 7.9,16 6.5,10.4,0.2 5.1,16 1.7,16"},
            {"X", "10.4", "0,0 3.9,0 5.2,4.4,0.3 6.5,0 10.4,0 7.3,8,0.3 10.4,16 6.5,16 5.2,11.6,0.3 3.9,16 0,16 3.1,8,0.3"},
            {"Y", "10.4", "0,0 3.8,0 5.2,5.6,0.3 6.6,0 10.4,0 7,9.4,0.8 7,16 3.4,16 3.4,9.4,0.8"},
            {"Z", "10", "0,0 10,0 10,4.2 4.3,12.5,0.3 10,12.5 10,16 0,16 0,11.8 5.7,3.5,0.3 0,3.5"},
            {"!", "4.2", "0,0 4.2,0 3.7,10.2 0.5,10.2 | 0.2,12.1 4,12.1 4,16 0.2,16"},
            {"\"", "6.4", "0,0 2.6,0 2.2,6 0.4,6 | 3.8,0 6.4,0 6,6 4.2,6"},
            {"-", "7", "0,6.2 7,6.2 7,9.8 0,9.8"},
            {".", "3.8", "0,12.2 3.8,12.2 3.8,16 0,16"},
    };

    /** The total's frame, open at the top for the word that stands in it. */
    private static final String FRAME = "4.6,0,1.2 0,0,4.2 0,26,4.2 52,26,4.2 52,0,4.2 47.4,0,1.2 47.4,2.4,1.2 49.6,2.4,2.2 49.6,23.6,2.2 2.4,23.6,2.2 2.4,2.4,2.2 4.6,2.4,1.2";

    private static final String WING = "~ 10,-12 22,-12.5 30,-13.5 38,-17 47.5,-23.5 47.5,-23.5 47,-17 42,-9.5 35,-5.8 35,-5.8 40,-6 46.5,-9 46.5,-9 44.5,-3 38,2 32,4.2 32,4.2 "
            + "35,4.2 40.5,3 40.5,3 38,8.5 31,14.5 22,17 10,16";
    private static final String WING_LINES = "0.9,0.1:35,-5.8 28,-3.6 20,-3.2 | 0.9,0.1:32,4.2 26,6 19,6";
    private static final String WING_SHINE = "0.2,0.8:45,-20 38,-14 30,-10.4 22,-9.4 | 0.2,0.7:43.5,-6.6 36,-2.4 29,0.2 22,0.6 | 0.2,0.6:37.8,5.4 32,8.6 26,10.4 21,10.6";

    private static final String GLOVE = "~ 5.5,-25.5 12,-25.5 11.6,-16 11.2,-11 13,-5.5 16.5,1.5 19.5,3 20.5,7 18,13 15.5,19 10.5,19.8 8.3,17.6 5,19.6 -1.5,19.6 -5,16.8 -13,16.8 "
            + "-18.5,14.8 -20.6,11.5 -20.2,8.2 -22.2,5 -21.8,1 -20.3,-0.2 -21.3,-3.5 -20.4,-7 -18.5,-8.3 -19.6,-11 -18,-14.8 -12,-15 -3,-10.6 1,-12.8 3.2,-17 3.8,-22";
    private static final String CREASES = "0.3,0.7:-19,-8.2 -12,-5.2 -5,-2.8 -1,-3 | 0.7,0.2:-1,-3 0.4,-4.5 0.6,-7 -1.5,-9.5 | 0.3,0.7:-20.5,-0.2 -14,2.4 -7,4.2 -2.5,3.4 | 0.7,0.2:-2.5,3.4 -1,2 -1,-0.4 "
            + "| 0.3,0.7:-20,7.8 -14,9.6 -7,10.2 -3,9 | 0.7,0.2:-3,9 -1.9,7.4 -2.2,5.4";
    private static final String CUFF = "~ 21,6.3 24.3,7.2 24.6,11 22.8,16 20,20.6 16.2,19.8 15.6,18.4 18,14.5 20,10";
    private static final String FOLDS = "0.2,0.8:2,6.3 5,8.6 10,8.8 14,6 16,1.8 | 0.6,0.2:16,2.5 15,7 11.5,12 9.3,17.5";
}
