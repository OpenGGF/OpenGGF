package com.openggf.editor.sprite;

import com.openggf.editor.share.SpritePictures;
import com.openggf.level.objects.creation.CreationBehaviour;
import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.CreationDefinition.Frame;
import com.openggf.level.objects.creation.CreationLibrary;
import com.openggf.platform.image.PixelImage;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * A picture on its way into the studio. It is made to fit by itself: enlarged pixel art goes back to
 * one pixel per pixel, a big drawing is reduced, a plain background is cleared and a sheet is split
 * into frames. Each of those is a choice the creator can change while looking at the result.
 */
public final class SpriteStudioImport {
    /** Behind a photographed or saved drawing the background is never quite one colour. */
    private static final int TOLERANCE = 28;

    private final String name;
    private final PixelImage picture;
    private final int[] background;
    private final int smallest, natural, largest;
    private boolean clearing, sheet, dotted;
    private int reduction;
    private PixelImage prepared;
    private CreationLibrary result;

    /** Throws {@link IOException} when no reduction makes the picture small enough for a sprite. */
    public SpriteStudioImport(String name, PixelImage picture) throws IOException {
        this.name = Objects.requireNonNull(name, "name");
        this.picture = Objects.requireNonNull(picture, "picture");
        background = background(picture);
        clearing = background != null;
        natural = enlargement(picture);
        largest = Math.max(natural, Math.min(64, Math.max(picture.getWidth(), picture.getHeight()) / 8));
        prepare();
        sheet = SpritePictures.detectSheet(prepared, new SpritePictures.Transparency.Alpha(), 1).cells().size() > 1;
        reduction = natural;
        if (!fit() && sheet) { sheet = false; reduction = natural; fit(); }
        if (result == null) throw new IOException("The picture is too big for a sprite");
        smallest = reduction;
    }

    public String name() { return name; }

    /** The picture as one sprite with its own colours, never yet part of the project. */
    public CreationLibrary result() { return result; }
    public CreationDefinition sprite() { return result.creations().getFirst(); }

    /** Whether a plain background was found, so that clearing it is a choice. */
    public boolean hasBackground() { return background != null; }
    public boolean clearing() { return clearing; }
    public void clearing(boolean value) { change(() -> clearing = value); }
    /** Whether separate figures in the picture become frames. */
    public boolean sheet() { return sheet; }
    public void sheet(boolean value) { change(() -> sheet = value); }
    /** Whether missing in-between shades are drawn as a pattern of dots. */
    public boolean dotted() { return dotted; }
    public void dotted(boolean value) { change(() -> dotted = value); }
    /** How many picture pixels become one sprite pixel, across. */
    public int reduction() { return reduction; }
    public void reduction(int value) { change(() -> reduction = Math.clamp(value, natural, largest)); }
    public int smallestReduction() { return smallest; }
    public int largestReduction() { return largest; }

    /** Adds the picture to the project as a new sprite and opens it. */
    public CreationDefinition addTo(SpriteStudioSession session) {
        var sprite = sprite();
        return session.create(name, sprite.width(), sprite.height(), sprite.frames(), result.palettes().getFirst(),
                new CreationBehaviour.Scenery(false));
    }

    /**
     * Puts the picture into the open sprite in that sprite's colours: one picture hangs above the canvas
     * until it is dropped, several become frames after the open one. The canvas grows when it has to.
     */
    public boolean addToOpen(SpriteStudioSession session) {
        var sprite = sprite();
        var open = session.creation();
        int width = Math.max(open.width(), sprite.width()), height = Math.max(open.height(), sprite.height());
        session.beginChange();
        if ((width != open.width() || height != open.height()) && !session.resize(width, height, 0, 1)) { session.cancelChange(); return false; }
        int[] mine = session.colors(), theirs = result.palettes().getFirst().colors();
        if (sprite.frames().size() > 1) {
            int[] table = SpriteStudioPalettes.closest(theirs, mine);
            for (Frame frame : sprite.frames()) {
                byte[] pixels = new byte[width * height];
                SpritePixels.blit(SpritePixels.mapped(frame.pixels(), table), sprite.width(), sprite.height(), pixels, width, height,
                        (width - sprite.width()) / 2, height - sprite.height(), true);
                if (!session.insertFrame(new Frame(pixels))) { session.cancelChange(); return false; }
            }
            session.endChange();
            return true;
        }
        session.endChange();
        return session.paste(new SpriteStudioSession.Clip((width - sprite.width()) / 2, height - sprite.height(),
                sprite.width(), sprite.height(), sprite.frames().getFirst().pixels(), theirs));
    }

    // ------------------------------------------------------------------ fitting

    private void change(Runnable choice) {
        boolean wasClearing = clearing;
        choice.run();
        if (clearing != wasClearing) prepare();
        fit();
    }

    /** Imports at the chosen reduction or the next one that fits a sprite; keeps the last result when none does. */
    private boolean fit() {
        for (int by = reduction; by <= largest; by++) {
            PixelImage small = reduced(sheet ? prepared : trimmed(prepared), by);
            if (!sheet && Math.max(small.getWidth(), small.getHeight()) > CreationDefinition.MAX_SIZE) continue;
            try {
                var preview = SpritePictures.importImage(small, SpritePictures.ImportOptions.defaults().withPaletteName(name)
                        .withSheetMode(sheet ? new SpritePictures.SheetMode.AutoSheet() : new SpritePictures.SheetMode.Single())
                        .withTransparency(new SpritePictures.Transparency.Alpha()).withOrderedDither(dotted));
                result = new CreationLibrary(List.of(preview.palette()), List.of(preview.toCreation("picture", name,
                        CreationDefinition.CUSTOM_PALETTE, new CreationBehaviour.Scenery(false))));
                reduction = by;
                return true;
            } catch (IOException tooBig) {
                // The next reduction may fit.
            }
        }
        return false;
    }

    private void prepare() { prepared = clearing ? cleared(picture, background) : picture; }

    /** The corners' colour when all four agree and nothing is transparent yet; otherwise null. */
    private static int[] background(PixelImage image) {
        for (int pixel : image.pixels()) if (pixel >>> 24 < 128) return null;
        int right = image.getWidth() - 1, bottom = image.getHeight() - 1;
        int first = image.getRGB(0, 0);
        for (int corner : new int[] {image.getRGB(right, 0), image.getRGB(0, bottom), image.getRGB(right, bottom)})
            if (!close(corner, first)) return null;
        return new int[] {first};
    }

    private static boolean close(int a, int b) {
        return Math.abs((a >> 16 & 255) - (b >> 16 & 255)) <= TOLERANCE && Math.abs((a >> 8 & 255) - (b >> 8 & 255)) <= TOLERANCE
                && Math.abs((a & 255) - (b & 255)) <= TOLERANCE;
    }

    /** Clears the background from the edges inwards, so the same colour inside a figure stays. */
    private static PixelImage cleared(PixelImage image, int[] background) {
        int width = image.getWidth(), height = image.getHeight(), waiting = 0;
        int[] pixels = image.pixels().clone(), queue = new int[pixels.length];
        for (int x = 0; x < width; x++) for (int at : new int[] {x, (height - 1) * width + x}) waiting = clear(pixels, at, background[0], queue, waiting);
        for (int y = 0; y < height; y++) for (int at : new int[] {y * width, y * width + width - 1}) waiting = clear(pixels, at, background[0], queue, waiting);
        while (waiting > 0) {
            int at = queue[--waiting], x = at % width;
            if (x > 0) waiting = clear(pixels, at - 1, background[0], queue, waiting);
            if (x < width - 1) waiting = clear(pixels, at + 1, background[0], queue, waiting);
            if (at >= width) waiting = clear(pixels, at - width, background[0], queue, waiting);
            if (at < pixels.length - width) waiting = clear(pixels, at + width, background[0], queue, waiting);
        }
        for (int pixel : pixels) if (pixel != 0) return new PixelImage(width, height, pixels);
        return image;
    }

    private static int clear(int[] pixels, int at, int background, int[] queue, int waiting) {
        if (pixels[at] == 0 || !close(pixels[at], background)) return waiting;
        pixels[at] = 0;
        queue[waiting] = at;
        return waiting + 1;
    }

    private static PixelImage trimmed(PixelImage image) {
        int width = image.getWidth(), left = width, top = image.getHeight(), right = -1, bottom = -1;
        for (int i = 0; i < image.pixels().length; i++) if (image.pixels()[i] >>> 24 >= 128) {
            left = Math.min(left, i % width);
            right = Math.max(right, i % width);
            top = Math.min(top, i / width);
            bottom = Math.max(bottom, i / width);
        }
        if (right < 0 || right - left + 1 == width && bottom - top + 1 == image.getHeight()) return image;
        int[] pixels = new int[(right - left + 1) * (bottom - top + 1)];
        for (int y = top; y <= bottom; y++) System.arraycopy(image.pixels(), y * width + left, pixels, (y - top) * (right - left + 1), right - left + 1);
        return new PixelImage(right - left + 1, bottom - top + 1, pixels);
    }

    /** How many times enlarged pixel art was enlarged: the largest even block size the whole picture keeps to. */
    private static int enlargement(PixelImage image) {
        int width = image.getWidth(), height = image.getHeight();
        search:
        for (int by = 16; by > 1; by--) {
            if (width % by != 0 || height % by != 0 || Math.max(width, height) / by < 16) continue;
            for (int y = 0; y < height; y++) for (int x = 0; x < width; x++)
                if (image.pixels()[y * width + x] != image.pixels()[(y - y % by) * width + x - x % by]) continue search;
            return by;
        }
        return 1;
    }

    /** Averages every block of pixels; a block that is mostly clear stays clear. */
    private static PixelImage reduced(PixelImage image, int by) {
        if (by == 1) return image;
        int width = (image.getWidth() + by - 1) / by, height = (image.getHeight() + by - 1) / by;
        int[] pixels = new int[width * height];
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
            int red = 0, green = 0, blue = 0, seen = 0, cells = 0;
            for (int sy = y * by; sy < Math.min(image.getHeight(), (y + 1) * by); sy++) for (int sx = x * by; sx < Math.min(image.getWidth(), (x + 1) * by); sx++) {
                int pixel = image.pixels()[sy * image.getWidth() + sx];
                cells++;
                if (pixel >>> 24 < 128) continue;
                red += pixel >> 16 & 255;
                green += pixel >> 8 & 255;
                blue += pixel & 255;
                seen++;
            }
            if (seen * 2 >= cells && seen > 0) pixels[y * width + x] = 0xFF000000 | red / seen << 16 | green / seen << 8 | blue / seen;
        }
        return new PixelImage(width, height, pixels);
    }
}
