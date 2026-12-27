package com.openggf.tools.modsdk;

import com.openggf.game.PlayableSkinDomain;
import com.openggf.game.PlayableSkinValidation;
import com.openggf.io.ModInputLimits;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.objects.BakedSheetReader;
import com.openggf.level.render.DynamicPatternBank;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpriteMappingPiece;
import com.openggf.level.render.SpritePieceRenderer;
import com.openggf.platform.image.PixelImage;
import com.openggf.sprites.art.SpriteArtSet;
import com.openggf.tools.modsdk.AirImportReport.Fate;
import com.openggf.tools.modsdk.AirSprites.Picture;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Turns the redrawn body frames of one character into {@code playable:<character>:<frame>} poses.
 * A.I.R. numbers these frames as the ROM does.
 */
final class AirPoses {
    static final List<String> CHARACTERS = List.of("sonic", "tails", "knuckles");
    private static final int CANVAS = 512, CENTRE = CANVAS / 2;

    private final AirMod mod;
    private final String character;
    private final AirImportReport report;
    private final List<Picture> stock = new ArrayList<>();
    /** The palette line the game draws this character with, as 0xRRGGBB. */
    private final int[] line;
    /** Frame index to its replacement, holding only frames that differ from the game's. */
    private final TreeMap<Integer, Picture> poses = new TreeMap<>();

    private AirPoses(AirMod mod, String character, SpriteArtSet art, Palette palette, AirImportReport report) {
        this.mod = mod;
        this.character = character;
        this.report = report;
        for (int frame = 0; frame < art.mappingFrames().size(); frame++) stock.add(draw(art, frame));
        line = AirColours.of(palette);
    }

    static String key(String character, int frame) { return "character_%s_0x%02x".formatted(character, frame); }

    /** For example {@code Sonic pose}. */
    static String kind(String character) { return Character.toUpperCase(character.charAt(0)) + character.substring(1) + " pose"; }

    /** Writes the poses and adds their manifest entries to {@code artOverrides}. */
    static void convert(AirMod mod, AirSprites sprites, Set<String> template, String character, SpriteArtSet art,
                        Palette palette, Path resources, Map<String, String> artOverrides,
                        AirImportReport report) throws IOException {
        new AirPoses(mod, character, art, palette, report).convert(sprites, template, resources, artOverrides);
    }

    private void convert(AirSprites sprites, Set<String> template, Path resources,
                         Map<String, String> artOverrides) throws IOException {
        String kind = kind(character), name = kind.substring(0, kind.indexOf(' '));
        int frames = PlayableSkinDomain.forBaseGame("s3k").frameCount(character);
        var untouched = new TreeSet<Integer>();
        var absent = new TreeSet<Integer>();
        var tooBig = new TreeSet<Integer>();
        for (int frame = 0; frame < 256; frame++) {
            Picture picture = sprites.pictures.get(key(character, frame));
            if (picture == null) continue;
            if (frame >= frames) absent.add(frame);
            else if (isStock(picture, frame) || template.contains(picture.fingerprint())) untouched.add(frame);
            else if (picture.x() < -CENTRE || picture.y() < -CENTRE || picture.x() + picture.width() > CENTRE
                    || picture.y() + picture.height() > CENTRE) tooBig.add(frame);
            else poses.put(frame, picture);
        }
        report.add(Fate.LEFT_OUT, absent.size(), "extra " + kind, "frames " + ranges(absent) + ". The game has no such frame");
        Set<Integer> rebuilt = rebuildSlopes();
        untouched.removeAll(rebuilt);
        report.add(Fate.LEFT_OUT, untouched.size(), "untouched " + kind, "frames " + ranges(untouched)
                + ". They match the original art, which a mod can't include");
        int[] colours = characterColours();
        if (poses.isEmpty()) {
            reportPalette(colours, frames, name);
            return;
        }

        Map<Integer, Integer> slots = stockSlots(colours);
        var written = new TreeSet<Integer>();
        for (var pose : poses.entrySet()) {
            byte[] sheet = bake(pose.getValue(), slots);
            if (sheet == null) {
                tooBig.add(pose.getKey());
                continue;
            }
            String asset = "art/" + character + "-" + pose.getKey() + ".ggfs";
            Files.createDirectories(resources.resolve("art"));
            Files.write(resources.resolve(asset), sheet);
            artOverrides.put("playable:" + character + ":" + pose.getKey(), asset);
            written.add(pose.getKey());
        }
        report.add(Fate.CARRIED, written.size(), kind, "frames " + ranges(written));
        reportPalette(colours, frames - written.size(), name);
        report.add(Fate.MISSING, tooBig.size(), "oversized " + kind, "frames " + ranges(tooBig) + ". A pose can use "
                + PlayableSkinValidation.MAX_POSE_TILES + " tiles");
        rebuilt.retainAll(written);
        if (!rebuilt.isEmpty()) {
            report.check("The " + name + " walking and running frames for slopes were made by turning the flat ones, as A.I.R. does. "
                    + "Look at frames " + ranges(rebuilt) + ".");
        }
        long changed = Math.round(100 * shareOfChangedColour(colours, slots));
        if (changed > 0) {
            report.check("About " + changed + "% of the pixels in the " + kind + "s change colour, because a skin uses the game's own palette. "
                    + "Redraw the poses in those colours, or make a full character mod.");
        }
    }

    // ---- Original art -------------------------------------------------------------------------------

    static Picture draw(SpriteArtSet art, int frame) {
        int[] canvas = new int[CANVAS * CANVAS];
        var bank = new DynamicPatternBank(0, Math.max(1, art.bankSize()));
        bank.applyRequests(art.dplcFrames().get(frame).requests(), art.artTiles());
        Pattern[] tiles = bank.getPatterns();
        // The first piece is in front, so it is drawn last.
        for (SpriteMappingPiece piece : art.mappingFrames().get(frame).pieces().reversed()) {
            SpritePieceRenderer.renderPiece(piece, CENTRE, CENTRE, 0, 0, false, false, (tile, hFlip, vFlip, unused, left, top) -> {
                if (tile < 0 || tile >= tiles.length) return;
                for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) {
                    int pixel = tiles[tile].getPixel(hFlip ? 7 - x : x, vFlip ? 7 - y : y) & 15;
                    int px = left + x, py = top + y;
                    if (pixel != 0 && px >= 0 && py >= 0 && px < CANVAS && py < CANVAS) canvas[py * CANVAS + px] = pixel;
                }
            });
        }
        return Picture.crop(canvas, CANVAS, CANVAS, -CENTRE, -CENTRE);
    }

    private boolean isStock(Picture picture, int frame) {
        Picture original = stock.get(frame);
        if (picture.same(original)) return true;
        if (picture.x() != original.x() || picture.y() != original.y() || picture.width() != original.width()
                || picture.height() != original.height() || !picture.coloured()) return false;
        // A PNG copy holds the colours the original indices show.
        for (int i = 0; i < picture.pixels().length; i++) {
            int pixel = picture.pixels()[i], index = original.pixels()[i];
            if ((pixel == 0) != (index == 0) || pixel != 0 && !AirColours.same(pixel, line[index])) return false;
        }
        return true;
    }

    // ---- Slopes -------------------------------------------------------------------------------------

    /**
     * The game has four drawings of each walking and running step, 45 degrees apart. A.I.R. rotates the flat
     * one instead, so authors rarely finish the rest. Replaces the ones left blank, original or unrelated.
     */
    private Set<Integer> rebuildSlopes() {
        var doubtful = new TreeMap<Integer, Picture>();
        var plausible = new TreeMap<Integer, Picture>();
        int needed = 0;
        for (int[] steps : character.equals("tails") ? new int[][] {{0x01, 8}, {0x21, 4}, {0xC3, 2}} : new int[][] {{0x01, 8}, {0x21, 4}}) {
            for (int step = steps[0]; step < steps[0] + steps[1]; step++) {
                Picture flat = poses.get(step);
                if (flat == null) continue;
                needed += 3;
                if (flat.blank()) continue;
                for (int turn = 1; turn < 4; turn++) {
                    int frame = step + turn * steps[1];
                    Picture supplied = poses.get(frame), turned = rotate(flat, turn);
                    // The game's own frames never overlap their rotated flat frame by less than 0.46.
                    boolean unfinished = supplied == null || supplied.blank() || overlap(supplied, turned) < 0.45
                            || overlap(supplied, stock.get(frame)) >= 0.9 && overlap(flat, stock.get(step)) < 0.8;
                    (unfinished ? doubtful : plausible).put(frame, turned);
                }
            }
        }
        // An outline can match by luck, so a set that is half unfinished is rebuilt as a whole.
        if (2 * doubtful.size() >= needed) {
            var supplied = new TreeSet<>(plausible.keySet());
            report.add(Fate.MISSING, supplied.size(), kind(character).replace(" pose", " slope drawing"), "frames " + ranges(supplied)
                    + ". At least half of the slope frames are unfinished, so all of them were made by turning the flat ones");
            doubtful.putAll(plausible);
        }
        poses.putAll(doubtful);
        return new TreeSet<>(doubtful.keySet());
    }

    /** Turns a picture counter-clockwise about its drawing point by {@code eighths} of a circle. */
    private static Picture rotate(Picture picture, int eighths) {
        double angle = eighths * Math.PI / 4, cos = Math.cos(angle), sin = Math.sin(angle);
        int size = CANVAS / 2, half = size / 2;
        int[] turned = new int[size * size];
        for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) {
            double u = x - half + .5, v = y - half + .5;
            turned[y * size + x] = picture.at((int) Math.floor(u * cos - v * sin), (int) Math.floor(u * sin + v * cos));
        }
        return Picture.crop(turned, size, size, -half, -half);
    }

    /** Shared visible area as a fraction of the combined visible area. */
    private static double overlap(Picture a, Picture b) {
        int both = 0, either = 0;
        int right = Math.max(a.x() + a.width(), b.x() + b.width()), bottom = Math.max(a.y() + a.height(), b.y() + b.height());
        for (int y = Math.min(a.y(), b.y()); y < bottom; y++) for (int x = Math.min(a.x(), b.x()); x < right; x++) {
            boolean inA = a.at(x, y) != 0, inB = b.at(x, y) != 0;
            if (inA && inB) both++;
            if (inA || inB) either++;
        }
        return either == 0 ? 1 : both / (double) either;
    }

    // ---- Colours ------------------------------------------------------------------------------------

    /** The 32 colours A.I.R. gives the character on land: the mod's own palette over the game's. */
    private int[] characterColours() throws IOException {
        int[] colours = new int[32];
        System.arraycopy(line, 0, colours, 0, 16);
        String path = "palettes/character_palette_" + character + ".png";
        if (!mod.contains(path)) return colours;
        try {
            PixelImage image = AirSprites.decodePng(mod.read(path), ModInputLimits.production());
            for (int i = 0; i < Math.min(32, image.getWidth()); i++) colours[i] = image.getRGB(i, 0) & 0xFFFFFF;
        } catch (IOException unreadable) {
            report.add(Fate.MISSING, 1, "palette", "`" + path + "`: " + unreadable.getMessage());
        }
        return colours;
    }

    /** The mod's palette also recolours the original frames in A.I.R., which only redrawn poses can do here. */
    private void reportPalette(int[] colours, int originals, String name) {
        boolean recoloured = false;
        for (int i = 1; i < 16; i++) recoloured |= AirColours.visiblyDifferent(colours[i], line[i]);
        if (recoloured && originals > 0) report.add(Fate.MISSING, 1, "palette", "`character_palette_" + character + ".png`. "
                + originals + " " + name + " frames keep the game's own colours");
    }

    private static int colour(int pixel, int[] colours) {
        return pixel >= AirSprites.COLOUR ? pixel & 0xFFFFFF : pixel < colours.length ? colours[pixel] : 0;
    }

    /** Pixel value to the stock palette index that shows its colour best, preferring the index it already has. */
    private Map<Integer, Integer> stockSlots(int[] colours) {
        var slots = new HashMap<Integer, Integer>();
        for (Picture picture : poses.values()) for (int pixel : picture.pixels()) {
            if (pixel == 0 || slots.containsKey(pixel)) continue;
            int colour = colour(pixel, colours);
            slots.put(pixel, pixel < 16 && AirColours.same(colour, line[pixel]) ? pixel : AirColours.nearest(colour, line));
        }
        return slots;
    }

    private double shareOfChangedColour(int[] colours, Map<Integer, Integer> slots) {
        long total = 0, changed = 0;
        for (Picture picture : poses.values()) for (int pixel : picture.pixels()) {
            if (pixel == 0) continue;
            total++;
            if (AirColours.visiblyDifferent(colour(pixel, colours), line[slots.get(pixel)])) changed++;
        }
        return total == 0 ? 0 : changed / (double) total;
    }

    // ---- Output -------------------------------------------------------------------------------------

    /** One pose as a GGFS sheet, or null when it needs more tiles than a pose may use. */
    private static byte[] bake(Picture picture, Map<Integer, Integer> slots) throws IOException {
        List<AirTilePacker.Piece> cover = List.of(new AirTilePacker.Piece(0, 0, 1, 1));
        if (!picture.blank()) {
            boolean[][] mask = new boolean[picture.height()][picture.width()];
            for (int i = 0; i < picture.pixels().length; i++) mask[i / picture.width()][i % picture.width()] = picture.pixels()[i] != 0;
            cover = AirTilePacker.pack(mask, PlayableSkinValidation.MAX_POSE_TILES);
            if (AirTilePacker.tiles(cover) > PlayableSkinValidation.MAX_POSE_TILES) return null;
        }
        var tiles = new ArrayList<Pattern>();
        var pieces = new ArrayList<SpriteMappingPiece>();
        for (AirTilePacker.Piece piece : cover) {
            int left = picture.x() + piece.x(), top = picture.y() + piece.y();
            pieces.add(new SpriteMappingPiece(left, top, piece.widthTiles(), piece.heightTiles(), tiles.size(), false, false, 0, false));
            addTiles(tiles, piece.widthTiles(), piece.heightTiles(), (x, y) -> slots.getOrDefault(picture.at(left + x, top + y), 0));
        }
        return sheet(tiles, List.of(new SpriteMappingFrame(pieces)));
    }

    interface Pixels { int at(int x, int y); }

    /** Cuts a piece into tiles, which run down each column in turn. */
    static void addTiles(List<Pattern> tiles, int widthTiles, int heightTiles, Pixels pixels) {
        for (int column = 0; column < widthTiles; column++) for (int row = 0; row < heightTiles; row++) {
            Pattern tile = new Pattern();
            for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++)
                tile.setPixel(x, y, (byte) pixels.at(column * 8 + x, row * 8 + y));
            tiles.add(tile);
        }
    }

    static byte[] sheet(List<Pattern> tiles, List<SpriteMappingFrame> frames) throws IOException {
        return BakedSheetWriter.write(new BakedSheetReader.BakedSheet(tiles.toArray(Pattern[]::new),
                frames.stream().map(frame -> new BakedSheetReader.Frame(0, frame)).toList(), java.util.Optional.empty()));
    }

    /** For example {@code 1-8, 33, 40-44}. */
    static String ranges(Set<Integer> numbers) {
        var runs = new ArrayList<int[]>();
        for (int number : new TreeSet<>(numbers)) {
            if (!runs.isEmpty() && runs.getLast()[1] == number - 1) runs.getLast()[1] = number;
            else runs.add(new int[] {number, number});
        }
        return runs.stream().map(run -> run[0] == run[1] ? "" + run[0] : run[0] + "-" + run[1]).collect(Collectors.joining(", "));
    }
}
