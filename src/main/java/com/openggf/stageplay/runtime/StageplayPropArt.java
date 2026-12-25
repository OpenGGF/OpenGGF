package com.openggf.stageplay.runtime;

import com.openggf.platform.image.PngCodec;
import com.openggf.level.Pattern;
import com.openggf.level.PatternPackedInternalAccess;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.StageplayObjectDirection.PaletteColors;
import com.openggf.level.objects.StageplayObjectDirection.PatternPixels;
import com.openggf.level.objects.StageplayObjectDirection.VisualAnimation;
import com.openggf.level.objects.StageplayObjectDirection.VisualPart;
import com.openggf.level.objects.StageplayObjectDirection.VisualPose;
import com.openggf.level.objects.StageplayObjectDirection.VisualTemplate;
import com.openggf.level.objects.StageplayObjectDirection.VisualTile;
import com.openggf.stageplay.StageplayStaging.Prop;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Turns a creator's prop picture into a native directed visual: 8×8 four-bit patterns and one
 * sixteen-colour line (index 0 transparent), drawn through the same bucket, priority and tile
 * occlusion as any directed object. No ROM byte is involved.
 */
public final class StageplayPropArt {
    public static final int MAX_COLOURS = 15;
    public static final int MAX_FRAMES = 256;
    static final String PART = "picture";

    private StageplayPropArt() { }

    /** Decoded picture cut into frames; independent of bucket and priority. */
    public record Picture(int frameWidth, int frameHeight, int originX, int originY, int frameDelay,
                          List<int[]> frames, List<Integer> colours) {
        public Picture {
            frames = List.copyOf(frames);
            colours = List.copyOf(colours);
        }
    }

    /** A picture's width and height, from its PNG header only; editors default a frame to the whole picture. */
    public record Size(int width, int height) { }

    public static Size size(byte[] encoded) throws IOException {
        var info = PngCodec.info(encoded);
        return new Size(info.width(), info.height());
    }

    /** Decodes and checks a prop's PNG: frames must tile the image, at most 15 opaque colours, no partial alpha. */
    public static Picture decode(Prop prop, byte[] encoded) throws IOException {
        var info = PngCodec.info(encoded);
        if (info.width() > 1024 || info.height() > 1024)
            throw new IOException("Prop picture exceeds 1024 pixels per side: " + prop.picture());
        if (info.width() % prop.frameWidth() != 0 || info.height() % prop.frameHeight() != 0)
            throw new IOException("Prop picture " + prop.picture() + " (" + info.width() + "x" + info.height()
                    + ") is not a whole number of " + prop.frameWidth() + "x" + prop.frameHeight() + " frames");
        int columns = info.width() / prop.frameWidth(), rows = info.height() / prop.frameHeight();
        if (columns * rows > MAX_FRAMES) throw new IOException("Prop picture has more than " + MAX_FRAMES + " frames");
        var image = PngCodec.decode(encoded);
        int[] argb = image.pixels();
        Map<Integer, Integer> index = new LinkedHashMap<>();
        List<int[]> frames = new ArrayList<>();
        for (int row = 0; row < rows; row++) for (int column = 0; column < columns; column++) {
            int[] frame = new int[prop.frameWidth() * prop.frameHeight()];
            for (int y = 0; y < prop.frameHeight(); y++) for (int x = 0; x < prop.frameWidth(); x++) {
                int pixel = argb[(row * prop.frameHeight() + y) * info.width() + column * prop.frameWidth() + x];
                int alpha = pixel >>> 24;
                if (alpha == 0) continue;
                if (alpha != 255) throw new IOException("Prop picture " + prop.picture()
                        + " has partly transparent pixels; use fully opaque or fully transparent pixels");
                int rgb = pixel | 0xFF000000;
                Integer colour = index.get(rgb);
                if (colour == null) {
                    if (index.size() == MAX_COLOURS) throw new IOException("Prop picture " + prop.picture()
                            + " uses more than " + MAX_COLOURS + " colours; one native palette line holds 15 plus transparency");
                    colour = index.size() + 1;
                    index.put(rgb, colour);
                }
                frame[y * prop.frameWidth() + x] = colour;
            }
            frames.add(frame);
        }
        return new Picture(prop.frameWidth(), prop.frameHeight(), prop.originX(), prop.originY(), prop.frameDelay(),
                frames, List.copyOf(index.keySet()));
    }

    /**
     * Builds the directed visual. Tiles sit relative to the prop's origin, which is its position;
     * the facing pivot is the origin, so a left-facing prop mirrors about it. Tile priority and
     * occlusion follow {@code highPriority} exactly as a native sprite's art word would.
     */
    public static VisualTemplate template(Picture picture, int bucket, boolean highPriority) {
        List<PatternPixels> patterns = new ArrayList<>();
        Map<PatternPixels, Integer> ids = new HashMap<>();
        List<VisualPose> poses = new ArrayList<>();
        int tilesX = (picture.frameWidth() + 7) / 8, tilesY = (picture.frameHeight() + 7) / 8;
        for (int frameIndex = 0; frameIndex < picture.frames().size(); frameIndex++) {
            int[] frame = picture.frames().get(frameIndex);
            List<VisualTile> tiles = new ArrayList<>();
            for (int ty = 0; ty < tilesY; ty++) for (int tx = 0; tx < tilesX; tx++) {
                Pattern pattern = new Pattern();
                boolean any = false;
                for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) {
                    int px = tx * 8 + x, py = ty * 8 + y;
                    int value = px < picture.frameWidth() && py < picture.frameHeight()
                            ? frame[py * picture.frameWidth() + px] : 0;
                    if (value != 0) any = true;
                    pattern.setPixel(x, y, (byte) value);
                }
                if (!any) continue;
                var pixels = new PatternPixels(PatternPackedInternalAccess.word(pattern, 0),
                        PatternPackedInternalAccess.word(pattern, 1), PatternPackedInternalAccess.word(pattern, 2),
                        PatternPackedInternalAccess.word(pattern, 3));
                int id = ids.computeIfAbsent(pixels, p -> { patterns.add(p); return patterns.size() - 1; });
                tiles.add(new VisualTile(id, 0, false, false, highPriority,
                        tx * 8 - picture.originX(), ty * 8 - picture.originY(), 8, 8,
                        true, highPriority ? 0 : 0xF, 0, 8));
            }
            poses.add(new VisualPose(frameIndex, tiles, List.of()));
        }
        List<VisualAnimation> animations = new ArrayList<>();
        if (picture.frames().size() > 1) {
            List<Integer> order = new ArrayList<>();
            for (int i = 0; i < picture.frames().size(); i++) order.add(i);
            // Native animation delays count the frames after the first one shown.
            animations.add(new VisualAnimation(0, picture.frameDelay() - 1, order, "LOOP", 0));
        }
        List<Integer> palette = new ArrayList<>();
        palette.add(0);
        palette.addAll(picture.colours());
        while (palette.size() < 16) palette.add(0);
        var part = new VisualPart(PART, bucket, highPriority, 0, 0, ObjectVisualFacing.Basis.RIGHT, 0f, poses, animations);
        return new VisualTemplate(0, 0, ObjectVisualFacing.Basis.RIGHT, List.of(part), patterns,
                List.of(new PaletteColors(palette)), List.of());
    }
}
