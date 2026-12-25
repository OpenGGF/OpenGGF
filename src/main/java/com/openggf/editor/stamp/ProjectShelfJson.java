package com.openggf.editor.stamp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.openggf.editor.selection.CellRectangle;
import com.openggf.editor.selection.PlacementSelection;
import com.openggf.game.ModKeySyntax;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.authored.AuthoredObjectPropertiesJson;
import com.openggf.level.objects.creation.CreationLibrary;
import com.openggf.level.objects.creation.CreationLibraryJson;
import com.openggf.level.rings.RingSpawn;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The one strict JSON shape of a {@link ProjectShelf}, stored in the project beside the level. */
public final class ProjectShelfJson {
    private static final int MAX_STATE = 256;
    /** As many as a level can hold. */
    private static final int MAX_LOCKED = 65535;

    private ProjectShelfJson() { }

    public static ObjectNode toJson(ProjectShelf shelf) {
        ObjectNode root = JsonNodeFactory.instance.objectNode();
        ArrayNode stamps = root.putArray("stamps");
        for (Stamp stamp : shelf.stamps()) stamps.add(stamp(stamp));
        shelf.favouriteObjects().forEach(root.putArray("favouriteObjects")::add);
        shelf.recentObjects().forEach(root.putArray("recentObjects")::add);
        shelf.favouriteBlocks().forEach(root.putArray("favouriteBlocks")::add);
        shelf.recentBlocks().forEach(root.putArray("recentBlocks")::add);
        if (!shelf.locked().isEmpty()) {
            ObjectNode locked = root.putObject("locked");
            shelf.locked().objects().stream().sorted().forEach(locked.putArray("objects")::add);
            shelf.locked().rings().stream().sorted().forEach(locked.putArray("rings")::add);
        }
        return root;
    }

    public static ProjectShelf parse(JsonNode node) throws IOException {
        try {
            only(node, "stamps", "favouriteObjects", "recentObjects", "favouriteBlocks", "recentBlocks", "locked");
            var stamps = new ArrayList<Stamp>();
            for (JsonNode stamp : array(node, "stamps", ProjectShelf.MAX_STAMPS)) stamps.add(stamp(stamp));
            return new ProjectShelf(stamps, names(node, "favouriteObjects", ProjectShelf.MAX_FAVOURITES), names(node, "recentObjects", ProjectShelf.MAX_RECENT),
                    numbers(node, "favouriteBlocks", ProjectShelf.MAX_FAVOURITES, 255), numbers(node, "recentBlocks", ProjectShelf.MAX_RECENT, 255),
                    node.has("locked") ? locked(node.get("locked")) : PlacementSelection.EMPTY);
        } catch (IllegalArgumentException | NullPointerException invalid) {
            throw new IOException("Invalid library shelf: " + invalid.getMessage(), invalid);
        }
    }

    private static PlacementSelection locked(JsonNode node) throws IOException {
        only(node, "objects", "rings");
        return new PlacementSelection(Set.copyOf(numbers(node, "objects", MAX_LOCKED, Integer.MAX_VALUE)),
                Set.copyOf(numbers(node, "rings", MAX_LOCKED, Integer.MAX_VALUE)));
    }

    private static ObjectNode stamp(Stamp stamp) {
        ObjectNode node = JsonNodeFactory.instance.objectNode().put("name", stamp.name());
        CellRectangle area = stamp.area();
        if (area != null) {
            ObjectNode terrain = node.putObject("terrain").put("x", area.x()).put("y", area.y()).put("width", area.width())
                    .put("height", area.height());
            stamp.blocks().forEach(terrain.putArray("blocks")::add);
            definitions(terrain.putArray("blockStates"), stamp.blockStates());
            definitions(terrain.putArray("chunkStates"), stamp.chunkStates());
            ArrayNode artwork = terrain.putArray("artwork");
            stamp.artwork().forEach((tile, picture) -> artwork.addObject().put("tile", tile).put("picture", picture));
        }
        ArrayNode objects = node.putArray("objects");
        for (ObjectSpawn object : stamp.objects()) {
            ObjectNode entry = objects.addObject().put("placement", object.layoutIndex()).put("x", object.x()).put("y", object.y())
                    .put("id", object.objectId()).put("subtype", object.subtype()).put("flags", object.renderFlags())
                    .put("respawn", object.respawnTracked()).put("rawY", object.rawYWord());
            if (object.objectKey() != null) entry.put("owner", object.ownerModId()).put("key", object.objectKey());
            if (object.authoredProperties() != null) entry.set("properties", AuthoredObjectPropertiesJson.toJson(object.authoredProperties()));
        }
        ArrayNode rings = node.putArray("rings");
        for (RingSpawn ring : stamp.rings()) rings.addObject().put("placement", ring.placementId()).put("x", ring.x()).put("y", ring.y());
        ArrayNode groups = node.putArray("groups");
        stamp.groups().forEach((object, members) -> {
            ObjectNode group = groups.addObject().put("object", object.layoutIndex());
            ArrayNode ids = group.putArray("rings");
            for (RingSpawn ring : members) ids.add(ring.placementId());
        });
        if (!stamp.sprites().isEmpty()) node.set("sprites", CreationLibraryJson.toJson(stamp.sprites()));
        return node;
    }

    private static Stamp stamp(JsonNode node) throws IOException {
        only(node, "name", "terrain", "objects", "rings", "groups", "sprites");
        var objects = new LinkedHashMap<Integer, ObjectSpawn>();
        for (JsonNode entry : array(node, "objects", Stamp.MAX_PLACEMENTS)) {
            only(entry, "placement", "x", "y", "id", "subtype", "flags", "respawn", "rawY", "owner", "key", "properties");
            String owner = entry.has("owner") ? text(entry, "owner") : null, key = entry.has("key") ? text(entry, "key") : null;
            if ((owner == null) != (key == null)) throw new IOException("Object owner and key belong together");
            if (key != null) {
                ModKeySyntax.requireManifestId(owner);
                ModKeySyntax.requireDisplayKey(key);
                if (!key.startsWith(owner + ":")) throw new IOException("Object key owner mismatch");
            }
            int placement = whole(entry, "placement", Integer.MAX_VALUE);
            var object = new ObjectSpawn(whole(entry, "x", 0xFFFF), whole(entry, "y", 0xFFFF), whole(entry, "id", 0xFF),
                    whole(entry, "subtype", 0xFF), whole(entry, "flags", 3), bool(entry, "respawn"), whole(entry, "rawY", 0xFFFF), placement,
                    owner, key, entry.has("properties") ? AuthoredObjectPropertiesJson.parse(entry.get("properties")) : null);
            if (objects.put(placement, object) != null) throw new IOException("Duplicate object in a stamp");
        }
        var rings = new LinkedHashMap<Integer, RingSpawn>();
        for (JsonNode entry : array(node, "rings", Stamp.MAX_PLACEMENTS)) {
            only(entry, "placement", "x", "y");
            int placement = whole(entry, "placement", Integer.MAX_VALUE);
            if (rings.put(placement, new RingSpawn(whole(entry, "x", 0xFFFF), whole(entry, "y", 0xFFFF), placement)) != null)
                throw new IOException("Duplicate ring in a stamp");
        }
        var groups = new LinkedHashMap<ObjectSpawn, List<RingSpawn>>();
        for (JsonNode entry : array(node, "groups", Stamp.MAX_PLACEMENTS)) {
            only(entry, "object", "rings");
            var members = new ArrayList<RingSpawn>();
            for (int id : numbers(entry, "rings", Stamp.MAX_PLACEMENTS, Integer.MAX_VALUE)) members.add(rings.get(id));
            if (members.isEmpty() || groups.put(objects.get(whole(entry, "object", Integer.MAX_VALUE)), members) != null)
                throw new IOException("Invalid ring group in a stamp");
        }
        CellRectangle area = null;
        List<Integer> blocks = List.of();
        Map<Integer, List<Integer>> blockStates = Map.of(), chunkStates = Map.of();
        var artwork = new LinkedHashMap<Integer, String>();
        if (node.has("terrain")) {
            JsonNode terrain = node.get("terrain");
            only(terrain, "x", "y", "width", "height", "artwork", "blocks", "blockStates", "chunkStates");
            area = new CellRectangle(whole(terrain, "x", 0xFFFF), whole(terrain, "y", 0xFFFF), whole(terrain, "width", Stamp.MAX_SIDE), whole(terrain, "height", Stamp.MAX_SIDE));
            blocks = repeatable(terrain, "blocks", Stamp.MAX_SIDE * Stamp.MAX_SIDE, 255);
            blockStates = definitions(terrain, "blockStates", 256);
            chunkStates = definitions(terrain, "chunkStates", 1024);
            for (JsonNode entry : array(terrain, "artwork", 2048)) {
                only(entry, "tile", "picture");
                if (artwork.put(whole(entry, "tile", 2047), text(entry, "picture")) != null) throw new IOException("Duplicate tile in a stamp");
            }
        }
        return new Stamp(text(node, "name"), area, blocks, blockStates, chunkStates, artwork,
                List.copyOf(objects.values()), List.copyOf(rings.values()), groups,
                node.has("sprites") ? CreationLibraryJson.parse(node.get("sprites")) : CreationLibrary.EMPTY);
    }

    private static void definitions(ArrayNode target, Map<Integer, List<Integer>> states) {
        states.forEach((index, state) -> state.forEach(target.addObject().put("index", index).putArray("state")::add));
    }

    private static Map<Integer, List<Integer>> definitions(JsonNode parent, String field, int limit) throws IOException {
        var states = new LinkedHashMap<Integer, List<Integer>>();
        for (JsonNode entry : array(parent, field, limit)) {
            only(entry, "index", "state");
            if (states.put(whole(entry, "index", limit - 1), repeatable(entry, "state", MAX_STATE, 0xFFFF)) != null)
                throw new IOException("Duplicate terrain definition in a stamp");
        }
        return states;
    }

    // ------------------------------------------------------------------ strict reading

    private static void only(JsonNode node, String... fields) throws IOException {
        if (node == null || !node.isObject()) throw new IOException("Expected an object");
        var allowed = Set.of(fields);
        var names = node.fieldNames();
        while (names.hasNext()) {
            String name = names.next();
            if (!allowed.contains(name)) throw new IOException("Unknown field " + name);
        }
    }

    private static JsonNode array(JsonNode node, String field, int limit) throws IOException {
        JsonNode value = node.get(field);
        if (value == null || !value.isArray() || value.size() > limit) throw new IOException("Expected at most " + limit + " " + field);
        return value;
    }

    private static List<String> names(JsonNode node, String field, int limit) throws IOException {
        var values = new ArrayList<String>();
        for (JsonNode value : array(node, field, limit)) {
            if (!value.isTextual() || value.textValue().length() > 200) throw new IOException("Expected names in " + field);
            values.add(value.textValue());
        }
        return values;
    }

    private static List<Integer> numbers(JsonNode node, String field, int limit, int highest) throws IOException {
        var values = repeatable(node, field, limit, highest);
        if (Set.copyOf(values).size() != values.size()) throw new IOException("Repeated entry in " + field);
        return values;
    }

    private static List<Integer> repeatable(JsonNode node, String field, int limit, int highest) throws IOException {
        var values = new ArrayList<Integer>();
        for (JsonNode value : array(node, field, limit)) values.add(wholeOf(value, field, highest));
        return values;
    }

    private static int whole(JsonNode node, String field, int highest) throws IOException { return wholeOf(node.get(field), field, highest); }

    private static int wholeOf(JsonNode value, String field, int highest) throws IOException {
        if (value == null || !value.isIntegralNumber() || !value.canConvertToInt() || value.intValue() < 0 || value.intValue() > highest)
            throw new IOException("Expected 0 to " + highest + " in " + field);
        return value.intValue();
    }

    private static boolean bool(JsonNode node, String field) throws IOException {
        JsonNode value = node.get(field);
        if (value == null || !value.isBoolean()) throw new IOException("Expected true or false in " + field);
        return value.booleanValue();
    }

    private static String text(JsonNode node, String field) throws IOException {
        JsonNode value = node.get(field);
        if (value == null || !value.isTextual()) throw new IOException("Expected text in " + field);
        return value.textValue();
    }
}
