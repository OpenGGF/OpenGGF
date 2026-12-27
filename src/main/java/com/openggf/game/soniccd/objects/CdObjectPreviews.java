package com.openggf.game.soniccd.objects;

import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.objects.art.CdObjectArtProvider;
import com.openggf.game.soniccd.objects.ccz.CczObjectArt;
import com.openggf.game.soniccd.objects.mmz.MmzObjectArt;
import com.openggf.game.soniccd.objects.ppz.PpzObjectArt;
import com.openggf.game.soniccd.objects.qqz.QqzObjectArt;
import com.openggf.game.soniccd.objects.ssz.SszObjectArt;
import com.openggf.game.soniccd.objects.ttz.TtzObjectArt;
import com.openggf.level.metadata.ObjectPreview;
import com.openggf.level.objects.ObjectSpawn;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The picture of a Sonic CD placement, without making the object. {@code /soniccd/object-pictures.tsv} names
 * the sheet and frame each object draws first, recorded from the running objects by {@code CdObjectPictureSurvey};
 * the art itself comes from the loaded stage's {@link CdObjectArtProvider}. Many sheets exist once per tile word
 * (chosen by {@code oSubtype2}, SetObjectTileID, Level/Object Tile ID Set.asm:7-17) and once per camera section
 * (Section Art Load.asm:7-48), so the key is completed here for where the object stands.
 */
final class CdObjectPreviews {
    private record Row(String zones, String periods, List<String> subtypes, int layerBits, String art, ObjectPreview.Part pose) {
        boolean fits(char zone, char period, String subtype, int layer) {
            return (zones.equals("*") || zones.indexOf(zone) >= 0) && (periods.equals("*") || periods.indexOf(period) >= 0)
                    && (subtypes.contains("*") || subtypes.contains(subtype)) && (layer & layerBits) == layerBits;
        }
    }
    private record Wanted(String name, int subtype, int layer, int section) { }
    private static final int HALF_SCREEN = 160;
    private static final int KNOWN_LIMIT = 1024;
    private static Map<String, List<Row>> table;

    private final Map<Wanted, ObjectPreview> known = new HashMap<>();
    private Object source;

    /** @param level the loaded stage, or null in an act built from the common art */
    ObjectPreview preview(CdLevel level, CdObjectArtProvider art, String name, ObjectSpawn spawn) {
        var rows = table().get(name);
        if (rows == null || art == null) return ObjectPreview.empty();
        // A new load is a new stage image; an authored act has none.
        Object current = art.image() == null ? art : art.image();
        if (source != current || known.size() >= KNOWN_LIMIT) { known.clear(); source = current; }
        int cameraX = Math.max(0, place(level, spawn) - HALF_SCREEN);
        // Moving a brush asks again every 16 pixels; that close to a section's edge either side's art will do.
        var wanted = new Wanted(name, spawn.subtype(), level == null ? 0 : level.subtype2(spawn), cameraX >> 4);
        var preview = known.get(wanted);
        if (preview == null) known.put(wanted, preview = find(rows, level, art, wanted, cameraX));
        return preview;
    }

    /** Where the camera would be: a brush not yet in the world stands where the stage first uses its object. */
    private static int place(CdLevel level, ObjectSpawn spawn) {
        if (level == null || spawn.x() != 0 || spawn.y() != 0) return spawn.x();
        for (var placed : level.getObjects()) if (placed.objectId() == spawn.objectId() && placed.objectKey() == null) return placed.x();
        return 0;
    }

    private static ObjectPreview find(List<Row> rows, CdLevel level, CdObjectArtProvider art, Wanted wanted, int cameraX) {
        CdStagePayload payload = level == null ? null : level.payload();
        char zone = payload == null ? '?' : payload.name().charAt(1), period = payload == null ? '?' : payload.name().charAt(3);
        String subtype = "%02X".formatted(wanted.subtype() & 0xFF);
        for (var row : rows) {
            if (!row.fits(zone, period, subtype, wanted.layer())) continue;
            String key = row.art().equals("ring") ? row.art() : key(art, row.art(), wanted.layer(), cameraX);
            var sheet = key == null ? null : art.getSheet(key);
            var pose = row.pose();
            if (sheet == null ? row.art().equals("ring") : pose.frame() < sheet.getFrameCount())
                return new ObjectPreview(List.of(new ObjectPreview.Part(key, pose.frame(), pose.x(), pose.y(), pose.hFlip(), pose.vFlip(), pose.paletteLine())));
        }
        return ObjectPreview.empty();
    }

    /** The registered sheet behind {@code art} for a placement's layer byte and camera, or null when this stage has none. */
    private static String key(CdObjectArtProvider art, String wanted, int layer, int cameraX) {
        int section = art.sectionAt(cameraX);
        if (art.getSheet(wanted) != null) return art.sectionKey(wanted, section);
        int colon = wanted.indexOf(':');
        String name = colon < 0 ? wanted : wanted.substring(0, colon), fixed = colon < 0 ? null : wanted.substring(colon + 1);
        // <name>.<tile word>, <name>.<tile word>.<section>, <name>#<section> or <name>.<tile word>#<section>.
        // A common sheet's other sections are <key>@<section>, which only the provider's sectionKey picks.
        var tiles = new ArrayList<String>();
        for (String key : art.getRendererKeys()) {
            if (!key.startsWith(name) || key.length() == name.length() || key.indexOf('@') >= 0) continue;
            char next = key.charAt(name.length());
            if (next != '.' && next != '#') continue;
            String rest = key.substring(name.length() + 1);
            String tile = next == '#' ? "" : rest.split("[.#]", 2)[0];
            if (!tiles.contains(tile)) tiles.add(tile);
        }
        if (tiles.isEmpty()) return null;
        String tile = fixed != null ? fixed : tiles.get(layer < tiles.size() ? layer : 0);
        if (!tiles.contains(tile)) return null;
        String[] parts = name.split("\\.", 3);
        if (parts[1].equals("mmz")) return MmzObjectArt.key(art, tile.isEmpty() ? name : name + "." + tile, section);
        if (parts[1].equals("animal")) return name + "." + (tiles.contains("" + section) ? "" + section : tiles.getFirst());
        if (art.getSheet(name + "." + tile) != null) return art.sectionKey(name + "." + tile, section);
        int word = Integer.parseInt(tile, 16);
        return switch (parts[1]) {
            case "ppz" -> PpzObjectArt.key(art, parts[2], word, cameraX);
            case "ccz" -> CczObjectArt.key(art, parts[2], word, section);
            case "ttz" -> TtzObjectArt.key(art, parts[2], word, section);
            case "qqz" -> QqzObjectArt.key(art, parts[2], word, section);
            case "ssz" -> SszObjectArt.key(art, parts[2], word, section);
            default -> null;
        };
    }

    private static synchronized Map<String, List<Row>> table() {
        if (table != null) return table;
        var rows = new LinkedHashMap<String, List<Row>>();
        try (InputStream stream = CdObjectPreviews.class.getResourceAsStream("/soniccd/object-pictures.tsv")) {
            if (stream == null) throw new IllegalStateException("Missing /soniccd/object-pictures.tsv");
            var reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.US_ASCII));
            for (String line; (line = reader.readLine()) != null; ) {
                if (line.startsWith("#") || line.startsWith("name\t")) continue;
                String[] cell = line.split("\t", -1);
                var pose = new ObjectPreview.Part(cell[5], Integer.parseInt(cell[6]), Integer.parseInt(cell[7]), Integer.parseInt(cell[8]),
                        cell[9].contains("h"), cell[9].contains("v"), cell[10].equals("-") ? -1 : Integer.parseInt(cell[10]));
                rows.computeIfAbsent(cell[0], ignored -> new ArrayList<>())
                        .add(new Row(cell[1], cell[2], List.of(cell[3].split(",")), cell[4].equals("*") ? 0 : Integer.parseInt(cell[4], 16), cell[5], pose));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return table = rows;
    }
}
