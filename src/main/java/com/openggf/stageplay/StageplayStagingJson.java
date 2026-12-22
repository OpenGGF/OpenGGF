package com.openggf.stageplay;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.openggf.stageplay.StageplayDocument.Facing;
import com.openggf.stageplay.StageplayDocument.Interpolation;
import com.openggf.stageplay.StageplayStaging.Hold;
import com.openggf.stageplay.StageplayStaging.HoldLayer;
import com.openggf.stageplay.StageplayStaging.Prop;
import com.openggf.stageplay.StageplayStaging.PropKey;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * Explicit, strict JSON binding for {@link StageplayStaging}: no reflection (the native image only
 * registers Mod API types), unknown or mistyped fields are errors, and saved scenes write every
 * field in a fixed order. The screenplay uses the same prop fields with shot-local key frames.
 */
public final class StageplayStagingJson {
    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;
    static final Set<String> PROP_FIELDS = Set.of("id", "name", "picture", "frameWidth", "frameHeight",
            "originX", "originY", "frameDelay", "bucket", "highPriority", "keys");
    static final Set<String> KEY_FIELDS = Set.of("frame", "x", "y", "facing", "visible", "pose", "interpolation");
    static final Set<String> HOLD_FIELDS = Set.of("id", "frame", "item", "holder", "offsetX", "offsetY", "layer");

    private StageplayStagingJson() { }

    /** Writes {@code props} and {@code holds} into a saved scene object, each only when non-empty. */
    public static void write(StageplayStaging staging, ObjectNode scene) {
        if (!staging.props().isEmpty()) {
            ArrayNode props = scene.putArray("props");
            for (var prop : staging.props()) {
                ObjectNode value = propHeader(prop);
                ArrayNode keys = value.putArray("keys");
                for (var key : prop.keys()) keys.add(key(key, key.frame()));
                props.add(value);
            }
        }
        if (!staging.holds().isEmpty()) {
            ArrayNode holds = scene.putArray("holds");
            for (var hold : staging.holds()) holds.add(hold(hold, hold.frame()));
        }
    }

    /** Removes and reads {@code props}/{@code holds} from a saved scene object. */
    public static StageplayStaging take(ObjectNode scene) throws IOException {
        JsonNode props = scene.remove("props");
        JsonNode holds = scene.remove("holds");
        if (props == null && holds == null) return StageplayStaging.EMPTY;
        return new StageplayStaging(
                props == null ? List.of() : list(props, "props", node -> readProp(node, readKeys(node.get("keys"), 0))),
                holds == null ? List.of() : list(holds, "holds", node -> readHold(node, 0)));
    }

    public static ObjectNode propHeader(Prop prop) {
        ObjectNode value = NODES.objectNode();
        value.put("id", prop.id());
        value.put("name", prop.name());
        value.put("picture", prop.picture());
        value.put("frameWidth", prop.frameWidth());
        value.put("frameHeight", prop.frameHeight());
        value.put("originX", prop.originX());
        value.put("originY", prop.originY());
        value.put("frameDelay", prop.frameDelay());
        value.put("bucket", prop.bucket());
        value.put("highPriority", prop.highPriority());
        return value;
    }

    public static ObjectNode key(PropKey key, int frame) {
        ObjectNode value = NODES.objectNode();
        value.put("frame", frame);
        value.put("x", key.x());
        value.put("y", key.y());
        value.put("facing", key.facing().name());
        value.put("visible", key.visible());
        value.put("pose", key.pose());
        value.put("interpolation", key.interpolation().name());
        return value;
    }

    public static ObjectNode hold(Hold hold, int frame) {
        ObjectNode value = NODES.objectNode();
        value.put("id", hold.id());
        value.put("frame", frame);
        value.put("item", hold.item());
        value.put("holder", hold.holder());
        value.put("offsetX", hold.offsetX());
        value.put("offsetY", hold.offsetY());
        value.put("layer", hold.layer().name());
        return value;
    }

    /** Reads a prop; {@code keys} have already been read (saved scenes absolute, screenplays rebased). */
    public static Prop readProp(JsonNode node, List<PropKey> keys) throws IOException {
        object(node, "prop", PROP_FIELDS, Set.of("id", "name", "picture", "frameWidth", "frameHeight"));
        try {
            return new Prop(text(node, "id", null), text(node, "name", null), text(node, "picture", null),
                    integer(node, "frameWidth", null), integer(node, "frameHeight", null),
                    integer(node, "originX", 0), integer(node, "originY", 0), integer(node, "frameDelay", 8),
                    integer(node, "bucket", 3), bool(node, "highPriority", false), keys);
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Invalid prop: " + invalid.getMessage(), invalid);
        }
    }

    /** Reads prop keys, adding {@code frameBase} to each (0 for saved scenes, the shot start in screenplays). */
    public static List<PropKey> readKeys(JsonNode keys, int frameBase) throws IOException {
        if (keys == null) throw new IOException("Prop keys are required");
        return list(keys, "prop keys", node -> readKey(node, frameBase));
    }

    public static PropKey readKey(JsonNode node, int frameBase) throws IOException {
        object(node, "prop key", KEY_FIELDS, Set.of("frame"));
        try {
            return new PropKey(Math.addExact(integer(node, "frame", null), frameBase),
                    number(node, "x", 0), number(node, "y", 0),
                    enumeration(node, "facing", Facing.class, Facing.RIGHT), bool(node, "visible", true),
                    integer(node, "pose", -1), enumeration(node, "interpolation", Interpolation.class, Interpolation.LINEAR));
        } catch (IllegalArgumentException | ArithmeticException invalid) {
            throw new IOException("Invalid prop key: " + invalid.getMessage(), invalid);
        }
    }

    /** Reads a hold; {@code id} may be absent only when {@code generatedId} is supplied (screenplays). */
    public static Hold readHold(JsonNode node, int frameBase) throws IOException {
        return readHold(node, frameBase, null);
    }

    public static Hold readHold(JsonNode node, int frameBase, String generatedId) throws IOException {
        object(node, "hold", HOLD_FIELDS, generatedId == null ? Set.of("id", "frame", "item") : Set.of("frame", "item"));
        try {
            return new Hold(text(node, "id", generatedId), Math.addExact(integer(node, "frame", null), frameBase),
                    text(node, "item", null), text(node, "holder", ""), number(node, "offsetX", 0),
                    number(node, "offsetY", 0), enumeration(node, "layer", HoldLayer.class, HoldLayer.FRONT));
        } catch (IllegalArgumentException | ArithmeticException invalid) {
            throw new IOException("Invalid hold: " + invalid.getMessage(), invalid);
        }
    }

    @FunctionalInterface
    public interface Reader<T> { T read(JsonNode node) throws IOException; }

    public static <T> List<T> list(JsonNode node, String field, Reader<T> reader) throws IOException {
        if (node == null || !node.isArray()) throw new IOException(field + " must be an array");
        var result = new ArrayList<T>(node.size());
        for (JsonNode element : node) result.add(reader.read(element));
        return result;
    }

    public static ObjectNode object(JsonNode node, String what, Set<String> allowed, Set<String> required) throws IOException {
        if (!(node instanceof ObjectNode object)) throw new IOException(what + " must be an object");
        for (Iterator<String> names = object.fieldNames(); names.hasNext(); ) {
            String name = names.next();
            if (!allowed.contains(name)) throw new IOException("Unknown " + what + " field: " + name);
        }
        for (String name : required) if (!object.has(name)) throw new IOException("Missing " + what + " field: " + name);
        return object;
    }

    private static String text(JsonNode node, String field, String fallback) throws IOException {
        JsonNode value = node.get(field);
        if (value == null) {
            if (fallback == null) throw new IOException("Missing field: " + field);
            return fallback;
        }
        if (!value.isTextual()) throw new IOException(field + " must be a string");
        return value.textValue();
    }

    private static int integer(JsonNode node, String field, Integer fallback) throws IOException {
        JsonNode value = node.get(field);
        if (value == null) {
            if (fallback == null) throw new IOException("Missing field: " + field);
            return fallback;
        }
        if (!value.isIntegralNumber() || !value.canConvertToInt()) throw new IOException(field + " must be an integer");
        return value.intValue();
    }

    private static double number(JsonNode node, String field, double fallback) throws IOException {
        JsonNode value = node.get(field);
        if (value == null) return fallback;
        if (!value.isNumber()) throw new IOException(field + " must be a number");
        return value.doubleValue();
    }

    private static boolean bool(JsonNode node, String field, boolean fallback) throws IOException {
        JsonNode value = node.get(field);
        if (value == null) return fallback;
        if (!value.isBoolean()) throw new IOException(field + " must be true or false");
        return value.booleanValue();
    }

    private static <E extends Enum<E>> E enumeration(JsonNode node, String field, Class<E> type, E fallback) throws IOException {
        JsonNode value = node.get(field);
        if (value == null) return fallback;
        if (!value.isTextual()) throw new IOException(field + " must be a string");
        for (E constant : type.getEnumConstants()) if (constant.name().equals(value.textValue())) return constant;
        throw new IOException("Unknown " + field + ": " + value.textValue());
    }

}
