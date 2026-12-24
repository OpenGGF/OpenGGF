package com.openggf.tools.modsdk;

import com.openggf.data.RomByteReader;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpriteMappingPiece;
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

/**
 * Builds the {@code monitor} sheet from A.I.R.'s separate case, broken case and icon sprites. An override
 * replaces all twelve frames at once, so it needs every one of them redrawn.
 */
final class AirMonitor {
    private static final String PREFIX = "monitor_", INTACT = "monitor_s3_intact", BROKEN = "monitor_s3_broken";
    /** The icons in the order of Map_Monitor's frames 1 to 10. */
    private static final List<String> ICONS = List.of("static", "sonic", "robotnik", "ring", "speedshoes", "fireshield",
            "lightningshield", "bubbleshield", "invincibility", "super");
    /** Choices in A.I.R.'s options menu that OpenGGF doesn't have. */
    private static final Set<String> AIR_ONLY = Set.of("monitor_s2_intact", "monitor_s2_broken", "monitor_icon_classicshield");
    /** A.I.R. draws the icon this far above the case's own centre. */
    private static final int ICON_RISE = 5;
    private static final int CELL = 32;
    private static final int ZONES = 13;

    private final int[][] lines;
    private final List<Pattern> tiles = new ArrayList<>();
    private long pixels, changed;

    private AirMonitor(int[][] lines) { this.lines = lines; }

    static boolean owns(String key) { return key.startsWith(PREFIX) && !AIR_ONLY.contains(key); }

    private static List<String> frames() {
        var keys = new ArrayList<String>();
        keys.add(INTACT);
        ICONS.forEach(icon -> keys.add(PREFIX + "icon_" + icon));
        keys.add(BROKEN);
        return keys;
    }

    /** Whether the mod redraws all twelve frames; if not, says in the report why they were left behind. */
    static boolean complete(AirSprites sprites, Set<String> template, AirImportReport report) {
        List<String> supplied = sprites.pictures.keySet().stream().filter(AirMonitor::owns).toList();
        List<String> redrawn = supplied.stream().filter(key -> !template.contains(sprites.pictures.get(key).fingerprint())).toList();
        report.add(Fate.LEFT_OUT, supplied.size() - redrawn.size(), "untouched monitor sprite",
                "They match the original art, which a mod can't include");
        if (redrawn.isEmpty()) return false;
        List<String> missing = frames().stream().filter(key -> !redrawn.contains(key)).toList();
        if (missing.isEmpty()) {
            List<String> extra = redrawn.stream().filter(key -> !frames().contains(key)).toList();
            report.add(Fate.MISSING, extra.size(), "monitor icon", AirImportReport.names(extra)
                    + ". OpenGGF uses one set of icons for every character");
            return true;
        }
        report.add(Fate.MISSING, redrawn.size(), "monitor sprite", AirImportReport.names(redrawn)
                + ". A monitor override replaces the whole sheet. Redraw these too: " + AirImportReport.names(missing));
        return false;
    }

    static void convert(AirMod mod, AirSprites sprites, Palette sonic, RomByteReader rom, Path resources,
                        Map<String, String> artOverrides, AirImportReport report) throws IOException {
        var monitor = new AirMonitor(new int[][] {AirColours.of(sonic), sharedSecondLine(rom)});
        AirSprites inColour = AirSprites.read(mod, true);
        List<Picture> pictures = frames().stream().map(key -> monitor.coloured(
                sprites.pictures.get(key), inColour.pictures.get(key))).toList();
        var mapping = new ArrayList<SpriteMappingFrame>();
        List<SpriteMappingPiece> body = monitor.pieces(pictures.getFirst(), 0, 1, CELL);
        mapping.add(new SpriteMappingFrame(body));
        for (Picture icon : pictures.subList(1, pictures.size() - 1)) {
            // The rising icon after a break is the frame's first piece, so it has to be a single one.
            var pieces = new ArrayList<>(monitor.pieces(icon, -ICON_RISE, 2, Math.max(8, Math.max(icon.width(), icon.height()))));
            if (pieces.isEmpty()) pieces.add(monitor.clearPiece());
            pieces.addAll(body);
            mapping.add(new SpriteMappingFrame(pieces));
        }
        mapping.add(new SpriteMappingFrame(monitor.pieces(pictures.getLast(), 0, 1, CELL)));
        Files.createDirectories(resources.resolve("art"));
        Files.write(resources.resolve("art/monitor.ggfs"), AirPoses.sheet(monitor.tiles, mapping));
        artOverrides.put("monitor", "art/monitor.ggfs");
        report.add(Fate.CARRIED, mapping.size(), "monitor frame", "the case, the broken case and " + ICONS.size() + " icons");
        long share = Math.round(100.0 * monitor.changed / Math.max(1, monitor.pixels));
        if (share > 0) report.check("About " + share + "% of the pixels in the monitors change colour, because they use the level's own palettes.");
    }

    /**
     * Gives every pixel its colour. A BMP holds palette numbers, and the first 32 are the two lines a monitor
     * uses. Any other number, or one whose colour changes from level to level, shows as in the BMP itself.
     */
    private Picture coloured(Picture picture, Picture inColour) {
        int[] colours = picture.pixels().clone();
        for (int i = 0; i < colours.length; i++) {
            int pixel = colours[i];
            if (pixel == 0 || pixel >= AirSprites.COLOUR) continue;
            int colour = pixel < 32 ? lines[pixel >> 4][pixel & 15] : -1;
            colours[i] = colour < 0 ? inColour.pixels()[i] : AirSprites.COLOUR | colour;
        }
        return new Picture(picture.x(), picture.y(), picture.width(), picture.height(), colours);
    }

    private SpriteMappingPiece clearPiece() {
        tiles.add(new Pattern());
        return new SpriteMappingPiece(0, 0, 1, 1, tiles.size() - 1, false, false, 0, false);
    }

    /** Cuts a picture into pieces of up to {@code cell} pixels, giving each the palette line that suits it best. */
    private List<SpriteMappingPiece> pieces(Picture picture, int dy, int lineCount, int cell) {
        var pieces = new ArrayList<SpriteMappingPiece>();
        for (int y = 0; y < picture.height(); y += cell) for (int x = 0; x < picture.width(); x += cell) {
            int left = picture.x() + x, top = picture.y() + y;
            int width = Math.min(cell, picture.width() - x), height = Math.min(cell, picture.height() - y);
            var uses = new HashMap<Integer, Integer>();
            for (int j = 0; j < height; j++) for (int i = 0; i < width; i++) uses.merge(picture.at(left + i, top + j), 1, Integer::sum);
            uses.remove(0);
            if (uses.isEmpty() && cell == CELL) continue;
            int line = 0;
            for (int other = 1; other < lineCount; other++) if (error(uses, lines[other]) < error(uses, lines[line])) line = other;
            int[] palette = lines[line];
            uses.forEach((pixel, count) -> {
                int colour = pixel & 0xFFFFFF;
                pixels += count;
                if (AirColours.visiblyDifferent(colour, palette[AirColours.nearest(colour, palette)])) changed += count;
            });
            int widthTiles = Math.ceilDiv(width, 8), heightTiles = Math.ceilDiv(height, 8);
            pieces.add(new SpriteMappingPiece(left, top + dy, widthTiles, heightTiles, tiles.size(), false, false, line, false));
            AirPoses.addTiles(tiles, widthTiles, heightTiles, (i, j) -> {
                int pixel = i < width && j < height ? picture.at(left + i, top + j) : 0;
                return pixel == 0 ? 0 : AirColours.nearest(pixel & 0xFFFFFF, palette);
            });
        }
        return pieces;
    }

    private static double error(Map<Integer, Integer> uses, int[] line) {
        return uses.entrySet().stream().mapToDouble(use -> use.getValue()
                * AirColours.distance(use.getKey() & 0xFFFFFF, line[AirColours.nearest(use.getKey() & 0xFFFFFF, line)])).sum();
    }

    /**
     * Palette line 1 changes from level to level. Keeps the colours that at least 16 of the 26 acts share, and
     * marks the rest -1. Reads each act's palette number from LevelLoadBlock and its colours through PalPointers.
     */
    static int[] sharedSecondLine(RomByteReader rom) {
        var counts = new ArrayList<Map<Integer, Integer>>();
        for (int i = 0; i < 16; i++) counts.add(new HashMap<>());
        for (int act = 0; act < ZONES * 2; act++) {
            int entry = Sonic3kConstants.LEVEL_LOAD_BLOCK_ADDR + act * Sonic3kConstants.LEVEL_LOAD_BLOCK_ENTRY_SIZE;
            // Angel Island act 1 changes to palette 0x2A after its intro.
            int palette = act == 0 ? 0x2A : rom.readU8(entry + 8);
            int source = rom.readU32BE(Sonic3kConstants.PAL_POINTERS_ADDR + palette * 8) & 0xFFFFFF;
            var line = new Palette();
            line.fromSegaFormat(rom.slice(source, Palette.PALETTE_SIZE_IN_ROM));
            int[] colours = AirColours.of(line);
            for (int i = 1; i < 16; i++) counts.get(i).merge(colours[i], 1, Integer::sum);
        }
        return counts.stream().mapToInt(colours -> colours.entrySet().stream().filter(colour -> colour.getValue() >= 16)
                .mapToInt(Map.Entry::getKey).findFirst().orElse(-1)).toArray();
    }
}
