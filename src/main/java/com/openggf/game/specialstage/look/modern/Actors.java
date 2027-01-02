package com.openggf.game.specialstage.look.modern;

import com.openggf.game.specialstage.look.LookFrame;
import com.openggf.game.specialstage.look.LookImage;
import com.openggf.game.specialstage.look.LookKit;
import com.openggf.game.specialstage.look.LookTarget;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.openggf.platform.gl.GL.*;

/**
 * The ROM's pictures as smooth paintings, lit by the scene.
 *
 * <p>Each picture is repainted once, when it is first wanted, into an atlas several times the ROM's
 * size. The result depends on the picture, its colours and its use alone, so the atlas is only a store:
 * throwing it away changes nothing on the screen. When it is full, the shelf that has gone unseen
 * the longest is cleared for what comes next.</p>
 *
 * <p>All that is new in a frame is painted together: one upload, then two passes over it.</p>
 */
public final class Actors implements LookKit.Resource {
    private static final int LARGEST = 256, SHEET = 512, SHADES = 16, WIDTH = 2048, MARGIN = 2;
    /** How far down a mirror image can be seen, in 224-high pixels. */
    private static final double DEPTH = 26;

    /** How a picture is painted: how far its lines are followed, in pixels. */
    public enum Manner {
        FIGURE(1.1f),
        /** Followed only as far as leaves every stroke its own. */
        LETTERING(0.75f);

        final float flow;

        Manner(float flow) {
            this.flow = flow;
        }
    }

    /** A strip of the atlas, for pictures of about the same height. */
    private static final class Shelf {
        final int y, height;
        int tall, filled;
        /** The last frame that showed anything on it. */
        long seen;

        Shelf(int y, int height) {
            this.y = y;
            this.height = height;
        }
    }

    private record Painting(byte[] pixels, long colours, Manner manner, Shelf shelf, int x, int width, int height) { }

    /** What there is to know about a picture apart from its colours. Looking through its pixels once is enough. */
    private static final class Outline {
        final byte[] pixels;
        /** Every palette entry in it but 0, in the order they come. */
        final int[] entries;
        /** The first and the last solid pixel of every line that has one: x, x, y. */
        final int[] ends;

        Outline(LookImage image) {
            pixels = image.pixels;
            int[] entry = new int[256], end = new int[image.height * 3];
            boolean[] met = new boolean[256];
            int entryCount = 0, endCount = 0;
            for (int y = 0; y < image.height; y++) {
                int first = -1, last = -1;
                for (int x = 0; x < image.width; x++) {
                    int e = pixels[y * image.width + x] & 255;
                    if (e == 0) continue;
                    if (first < 0) first = x;
                    last = x;
                    if (met[e]) continue;
                    met[e] = true;
                    entry[entryCount++] = e;
                }
                if (first < 0) continue;
                end[endCount++] = first;
                end[endCount++] = last;
                end[endCount++] = y;
            }
            entries = Arrays.copyOf(entry, entryCount);
            ends = Arrays.copyOf(end, endCount);
        }
    }

    private final LookKit.Program grain, paint, program;
    private final Copies pictures;
    private final LookKit.Screen screen;
    /**
     * What is new goes to the graphics card on a sheet: each picture's pixels, and beside them its
     * shades. The sheets take turns, so that none is written while an earlier frame still reads it.
     */
    private final int[] sheets = new int[4];
    /** The next sheet, red in each number's highest byte, and the way it goes there. */
    private final int[] sheet = new int[SHEET * SHEET];
    private final ByteBuffer bytes = ByteBuffer.allocateDirect(sheet.length * 4);
    private final IntBuffer upload = bytes.asIntBuffer();
    private final int lines, atlas, atlasHeight;
    private int linesBuffer, atlasBuffer;
    /** How many times as large as the ROM's its paintings are. */
    private int detail = 4;
    private final Map<Integer, Painting> paintings = new HashMap<>();
    private final Map<Integer, Outline> outlines = new HashMap<>();
    private final List<Shelf> shelves = new ArrayList<>();
    private long now;
    /** The pictures this frame shows, and those of them that are still to be painted. */
    private final Map<LookImage, Manner> wanted = new LinkedHashMap<>();
    private final List<LookImage> missing = new ArrayList<>();
    /** The palette entries that any picture so far has used, and their colours in this frame. */
    private final int[] met = new int[LookFrame.PALETTE_COLOURS];
    private int metCount;
    private final int[] rgb = new int[LookFrame.PALETTE_COLOURS];
    /** What the sheet says of a pixel of each entry: its colour, and row * 16 + place among the shades. */
    private final int[] ink = new int[LookFrame.PALETTE_COLOURS];
    private final float[] bounce = new float[3];
    private final Floats queue = new Floats();
    /** The colours of this frame, with the ROM's fades and without. */
    private float[] palette, plainPalette;
    private LookTarget target;
    private boolean outlined;

    // How the next picture is drawn; see reset().
    public float opacity, lightX, lightY, light;
    /** The strength of a fine dark edge, and of a broad outline that is dark at {@link #pale} 0 and light at 1. */
    public float edge, outline, pale;

    public Actors(ModernScene<?> scene) throws IOException {
        screen = scene.screen;
        met[metCount++] = 0;
        grain = new LookKit.Program("common/fullscreen.vert", "modern/grain.frag");
        paint = new LookKit.Program("common/fullscreen.vert", "modern/paint.frag");
        program = new LookKit.Program("modern/actor.vert", "modern/actor.frag");
        pictures = new Copies(new int[0], new float[0], new int[] {2, 4, 4, 4, 4, 2}, 64);
        for (int i = 0; i < sheets.length; i++) sheets[i] = texture(SHEET, SHEET);
        lines = texture(SHEET, SHEET);
        atlasHeight = Math.min(4096, glGetInteger(GL_MAX_TEXTURE_SIZE));
        atlas = texture(WIDTH, atlasHeight);
        for (int i = 0; i < sheets.length; i++) scene.rehearse(this::rehearse);
        scene.rehearse(false, () -> {
            program.use().texture("uAtlas", 0, atlas);
            pictures.rehearse(GL_TRIANGLE_STRIP);
        });
    }

    private static int texture(int width, int height) {
        int texture = glGenTextures();
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, texture);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, width, height, 0, GL_RGBA, GL_UNSIGNED_BYTE, (ByteBuffer) null);
        LookKit.filter(GL_NEAREST, GL_CLAMP_TO_EDGE);
        return texture;
    }

    private static int buffer(int texture) {
        int buffer = glGenFramebuffers();
        glBindFramebuffer(GL_FRAMEBUFFER, buffer);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0);
        return buffer;
    }

    /**
     * Start a frame. The finished picture is faded as a whole, so the ROM's own colours go in
     * unfaded. Then {@link #want} every picture the frame will show, and {@link #paint}.
     */
    public void begin(LookFrame frame, LookTarget newTarget, int screenHeight, int floorColour) {
        palette = frame.palette;
        plainPalette = frame.plainPalette;
        target = newTarget;
        queue.clear();
        for (int i = 0; i < metCount; i++) mix(met[i]);
        System.arraycopy(plainPalette, floorColour * 3, bounce, 0, 3);
        int size = Math.clamp(Math.round(screenHeight / 224f), 3, 7);
        if (size != detail) empty();
        detail = size;
        wanted.clear();
        reset();
    }

    private void mix(int entry) {
        float[] from = entry >= 64 ? palette : plainPalette;
        rgb[entry] = Math.round(from[entry * 3] * 255) << 16 | Math.round(from[entry * 3 + 1] * 255) << 8 | Math.round(from[entry * 3 + 2] * 255);
    }

    /**
     * Paint a made-up picture from the next sheet and throw it away again, so that the first real ones find brushes,
     * sheets and code in use already.
     */
    private void rehearse() {
        palette = plainPalette = new float[LookFrame.PALETTE_COLOURS * 3];
        for (int i = 0; i < palette.length; i++) palette[i] = i * 37 % 256 / 255f;
        byte[] pixels = new byte[64 * 64];
        for (int i = 0; i < pixels.length; i++) pixels[i] = (byte) (i / 5 % 48);
        LookImage image = new LookImage(-1, 64, 64, 32, 32, pixels);
        for (int i = 0; i < 10; i++) {
            outlines.clear();
            write(image, 0, 0);
        }
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, sheets[0]);
        upload.clear();
        upload.put(sheet);
        glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, SHEET, SHEET, GL_RGBA, GL_UNSIGNED_BYTE, bytes);
        glDisable(GL_BLEND);
        glDisable(GL_DEPTH_TEST);
        wanted.clear();
        wanted.put(image, Manner.FIGURE);
        paint();
        empty();
        outlines.clear();
        putAway();
    }

    private void putAway() {
        for (int each : new int[] {linesBuffer, atlasBuffer}) glDeleteFramebuffers(each);
        linesBuffer = atlasBuffer = 0;
    }

    public void reset() {
        opacity = 1;
        lightX = lightY = light = edge = outline = pale = 0;
    }

    /** Somebody who stands on ground that lies towards ({@code nx}, {@code ny}): light from over their head and a fine dark edge. */
    public void standing(double nx, double ny) {
        double x = nx / target.pixelAspect, n = Math.hypot(x, ny);
        lightX = (float) (-x / n);
        lightY = (float) (-ny / n);
        light = 0.5f;
        edge = 0.8f;
    }

    private Outline outline(LookImage image) {
        Outline known = outlines.get(image.id);
        if (known != null && known.pixels == image.pixels) return known;
        outlines.put(image.id, known = new Outline(image));
        for (int entry : known.entries) {
            boolean isNew = true;
            for (int i = 0; i < metCount; i++) isNew &= met[i] != entry;
            if (!isNew) continue;
            met[metCount++] = entry;
            mix(entry);
        }
        return known;
    }

    /** The palette entries of a picture, without the clear one. */
    public int[] entries(LookImage image) {
        return outline(image).entries;
    }

    private long colours(LookImage image) {
        long hash = rgb[0];
        for (int entry : entries(image)) hash = hash * 31 + rgb[entry];
        return hash;
    }

    /**
     * Sort a picture's colours into materials: rows of shades, dark to light, that are close enough in
     * hue and in brightness to belong together. They go on the sheet at {@code x}, {@code y}, and
     * {@link #ink} then says where each entry went. The console's two shadow colours get the last
     * rows to themselves.
     */
    private void sort(LookImage image, int x, int y) {
        int[] used = entries(image).clone();
        double[] bright = new double[used.length];
        for (int i = 0; i < used.length; i++) {
            int entry = used[i], to = i;
            double own = brightness(rgb[entry]);
            for (; to > 0 && bright[to - 1] > own; to--) {
                bright[to] = bright[to - 1];
                used[to] = used[to - 1];
            }
            bright[to] = own;
            used[to] = entry;
        }
        int[] last = new int[16], count = new int[16];
        int found = 0;
        ink[0] = rgb[0] << 8;
        for (int n = 0; n < used.length; n++) {
            int entry = used[n], row = 0;
            if (entry == 62 || entry == 63) {
                row = entry - 48;
            } else {
                double nearest = 0.32;
                for (int i = 1; i <= found; i++) {
                    if (bright[n] - brightness(last[i]) >= 0.34) continue;
                    double apart = apart(rgb[entry], last[i]);
                    if (apart < nearest) {
                        nearest = apart;
                        row = i;
                    }
                }
                if (row == 0) row = found < 13 ? ++found : 13;
            }
            if (count[row] == 0 || last[row] != rgb[entry]) count[row] = Math.min(count[row] + 1, 16);
            last[row] = rgb[entry];
            ink[entry] = rgb[entry] << 8 | row * 16 + count[row] - 1;
            int at = (y + row) * SHEET + x;
            Arrays.fill(sheet, at + count[row] - 1, at + 16, rgb[entry] << 8 | 255);
        }
    }

    /** Put a picture and its shades on the sheet, with the corner of its margin at {@code x}, {@code y}. */
    private void write(LookImage image, int x, int y) {
        sort(image, x + image.width + MARGIN * 2, y);
        for (int line = 0, i = 0; line < image.height; line++) {
            int at = (y + MARGIN + line) * SHEET + x + MARGIN;
            for (int end = at + image.width; at < end; at++) sheet[at] = ink[image.pixels[i++] & 255];
        }
    }

    private static double brightness(int c) {
        return ((c >> 16 & 255) * 0.299 + (c >> 8 & 255) * 0.587 + (c & 255) * 0.114) / 255;
    }

    /** How far apart two colours are on the colour wheel, where greys are the middle and pure colours the rim. */
    private static double apart(int a, int b) {
        double x = 0, y = 0;
        for (int i = 0; i < 2; i++) {
            int c = i == 0 ? a : b, r = c >> 16 & 255, g = c >> 8 & 255, l = c & 255, most = Math.max(r, Math.max(g, l));
            if (most == 0) continue;
            double sign = i == 0 ? 1.0 / most : -1.0 / most;
            x += sign * (r - (g + l) / 2.0);
            y += sign * (g - l) * 0.866;
        }
        return Math.hypot(x, y);
    }

    public void want(LookImage image, Manner manner) {
        if (image != null && image.width <= LARGEST && image.height <= LARGEST) wanted.put(image, manner);
    }

    /** Paint what this frame wants and the atlas does not have. Needs blending and depth testing off. */
    public void paint() {
        now++;
        missing.clear();
        for (Map.Entry<LookImage, Manner> want : wanted.entrySet()) {
            LookImage image = want.getKey();
            Painting had = paintings.get(image.id);
            if (had != null && had.pixels == image.pixels && had.manner == want.getValue() && had.colours == colours(image)) had.shelf.seen = now;
            else missing.add(image);
        }
        boolean room = true;
        for (int i = 0; room && i < missing.size(); i++) room = place(missing.get(i));
        if (!room) {
            // This very frame fills the atlas. Begin it again without what earlier frames left.
            empty();
            missing.clear();
            for (LookImage image : wanted.keySet()) if (place(image)) missing.add(image);
        }
        for (int done = 0; done < missing.size(); ) done = paint(done);
    }

    private void empty() {
        paintings.clear();
        shelves.clear();
    }

    /** Find room in the atlas. False if there is none. */
    private boolean place(LookImage image) {
        int width = (image.width + MARGIN * 2) * detail, height = (image.height + MARGIN * 2) * detail, step = 20 * detail;
        int tall = (height + step - 1) / step * step, top = 0;
        Shelf on = null;
        for (Shelf shelf : shelves) {
            if (on == null && shelf.tall == tall && shelf.filled + width <= WIDTH) on = shelf;
            top = shelf.y + shelf.height;
        }
        if (on == null && top + tall <= atlasHeight) {
            on = new Shelf(top, tall);
            on.tall = tall;
            shelves.add(on);
        }
        if (on == null) {
            for (Shelf shelf : shelves) {
                if (shelf.seen == now || shelf.height < tall) continue;
                if (on == null || shelf.height < on.height || shelf.height == on.height && shelf.seen < on.seen) on = shelf;
            }
            if (on == null) return false;
            Shelf cleared = on;
            paintings.values().removeIf(painting -> painting.shelf == cleared);
            on.tall = tall;
            on.filled = 0;
        }
        paintings.put(image.id, new Painting(image.pixels, colours(image), wanted.get(image), on, on.filled, width, height));
        on.filled += width;
        on.seen = now;
        return true;
    }

    /** Paint as many of the missing pictures as fit on one sheet, from the first one given, and return the next. */
    private int paint(int first) {
        if (atlasBuffer == 0) {
            linesBuffer = buffer(lines);
            atlasBuffer = buffer(atlas);
        }
        int[] left = new int[missing.size()], top = new int[missing.size()];
        int x = 0, y = 0, high = 0, next = first;
        for (; next < missing.size(); next++) {
            LookImage image = missing.get(next);
            int width = image.width + MARGIN * 2 + SHADES, height = Math.max(image.height + MARGIN * 2, SHADES);
            if (x + width > SHEET) {
                x = 0;
                y += high;
                high = 0;
            }
            if (y + height > SHEET) break;
            left[next] = x + MARGIN;
            top[next] = y + MARGIN;
            write(image, x, y);
            x += width;
            high = Math.max(high, height);
        }
        int texture = sheets[0];
        System.arraycopy(sheets, 1, sheets, 0, sheets.length - 1);
        sheets[sheets.length - 1] = texture;
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, texture);
        upload.clear();
        upload.put(sheet, 0, SHEET * (y + high));
        glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, SHEET, y + high, GL_RGBA, GL_UNSIGNED_BYTE, bytes);
        glBindFramebuffer(GL_FRAMEBUFFER, linesBuffer);
        grain.use().texture("uSheet", 0, texture);
        for (int i = first; i < next; i++) {
            LookImage image = missing.get(i);
            glViewport(left[i] - MARGIN, top[i] - MARGIN, image.width + MARGIN * 2, image.height + MARGIN * 2);
            grain.set("uPicture", left[i], top[i], image.width, image.height);
            screen.draw();
        }
        glBindFramebuffer(GL_FRAMEBUFFER, atlasBuffer);
        paint.use().texture("uSheet", 0, texture).texture("uGrain", 1, lines).set("uReach", 3);
        for (int i = first; i < next; i++) {
            LookImage image = missing.get(i);
            Painting to = paintings.get(image.id);
            glViewport(to.x, to.shelf.y, to.width, to.height);
            paint.set("uPicture", left[i], top[i], image.width, image.height).set("uPlace", to.x, to.shelf.y, detail, MARGIN)
                    .set("uFlow", wanted.get(image).flow);
            screen.draw();
        }
        return next;
    }

    /** {@code x}, {@code y} place the picture's origin in 224-high pixels from the top left; {@code degrees} turn it clockwise. */
    public void add(LookImage image, double x, double y, double wide, double high, double degrees) {
        if (image == null) return;
        double a = Math.toRadians(degrees), c = Math.cos(a), s = Math.sin(a), w = wide * target.pixelAspect;
        double dx = (image.width / 2.0 - image.originX) * w, dy = (image.height / 2.0 - image.originY) * high;
        double hw = (image.width / 2.0 + MARGIN) * w, hh = (image.height / 2.0 + MARGIN) * high;
        place(image, x + dx * c - dy * s, y + dx * s + dy * c, hw * c, hw * s, -hh * s, hh * c, 1, 0, 0);
    }

    /** How far a picture turned by {@code degrees} reaches from its origin towards ({@code nx}, {@code ny}). */
    public double reach(LookImage image, double degrees, double nx, double ny) {
        double a = Math.toRadians(degrees), c = Math.cos(a), s = Math.sin(a), most = Double.NEGATIVE_INFINITY;
        double across = (nx * c + ny * s) * target.pixelAspect, down = ny * c - nx * s;
        int[] ends = outline(image).ends;
        for (int i = across > 0 ? 1 : 0, y = 2; y < ends.length; i += 3, y += 3) {
            most = Math.max(most, (ends[i] + 0.5 - image.originX) * across + (ends[y] + 0.5 - image.originY) * down);
        }
        return most;
    }

    /**
     * The same picture turned over at a line through ({@code gx}, {@code gy}) that faces ({@code nx}, {@code ny}).
     * It is clearest at the line and soon gone.
     */
    public void mirrored(LookImage image, double x, double y, double degrees, double gx, double gy, double nx, double ny) {
        if (image == null) return;
        double a = Math.toRadians(degrees), c = Math.cos(a), s = Math.sin(a), w = target.pixelAspect;
        double dx = (image.width / 2.0 - image.originX) * w, dy = image.height / 2.0 - image.originY;
        double cx = x + dx * c - dy * s, cy = y + dx * s + dy * c;
        double hw = (image.width / 2.0 + MARGIN) * w, hh = image.height / 2.0 + MARGIN;
        double rx = hw * c, ry = hw * s, ux = -hh * s, uy = hh * c;
        double over = (cx - gx) * nx + (cy - gy) * ny, r = rx * nx + ry * ny, u = ux * nx + uy * ny;
        place(image, cx - 2 * over * nx, cy - 2 * over * ny, rx - 2 * r * nx, ry - 2 * r * ny, ux - 2 * u * nx, uy - 2 * u * ny,
                1 + over / DEPTH, r / DEPTH, u / DEPTH);
    }

    /** {@code seen}: how clearly its middle is seen, and how that changes towards its right and its lower edge. */
    private void place(LookImage image, double cx, double cy, double rx, double ry, double dx, double dy, double seen, double seenRight, double seenDown) {
        Painting p = paintings.get(image.id);
        if (p == null) return;
        outlined |= outline > 0;
        double toX = 2 / target.logicalWidth, toY = 2 / 224.0;
        queue.add(cx * toX - 1, 1 - cy * toY, opacity, seen, seenRight, seenDown, rx * toX, -ry * toY, dx * toX, -dy * toY,
                p.x, p.shelf.y, p.width, p.height, lightX, lightY, light, edge, outline, pale);
    }

    /** In front of everything. */
    public void flush() {
        flush(-1);
    }

    /**
     * Draw what was added, first added furthest back, on top of the broad outlines of it all.
     * Expects blending with premultiplied colours.
     *
     * @param depth in clip space, for what a depth test should hide
     */
    public void flush(float depth) {
        if (queue.count == 0) return;
        program.use().texture("uAtlas", 0, atlas).set("uPixel", (float) detail).set("uBounce", bounce[0], bounce[1], bounce[2])
                .set("uDepth", depth);
        pictures.of(queue);
        for (int part = outlined ? 0 : 1; part < 2; part++) {
            program.set("uOutlines", 1f - part);
            pictures.draw(GL_TRIANGLE_STRIP);
        }
        outlined = false;
        queue.clear();
    }

    @Override public void close() {
        for (LookKit.Program each : List.of(grain, paint, program)) each.close();
        pictures.close();
        for (int each : sheets) glDeleteTextures(each);
        putAway();
        for (int each : new int[] {lines, atlas}) glDeleteTextures(each);
    }
}
