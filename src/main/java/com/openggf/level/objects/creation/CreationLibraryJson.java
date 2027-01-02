package com.openggf.level.objects.creation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Set;

/**
 * The one strict JSON shape for a creation library, shared by projects, level exports and shared
 * sprite files. Frame pixels are base64 of two palette indices per byte, high nibble first.
 */
public final class CreationLibraryJson {
    private CreationLibraryJson() { }

    public static ObjectNode toJson(CreationLibrary library) {
        ObjectNode root = JsonNodeFactory.instance.objectNode();
        ArrayNode palettes = root.putArray("palettes");
        for (CreationPalette palette : library.palettes()) {
            ObjectNode node = palettes.addObject().put("name", palette.name());
            ArrayNode colors = node.putArray("colors");
            for (int color : palette.colors()) colors.add(color);
        }
        ArrayNode creations = root.putArray("creations");
        for (CreationDefinition creation : library.creations()) creations.add(creation(creation));
        return root;
    }

    public static CreationLibrary parse(JsonNode node) throws IOException {
        try {
            only(node, Set.of("palettes", "creations"));
            var palettes = new ArrayList<CreationPalette>();
            for (JsonNode palette : array(node, "palettes", CreationLibrary.MAX_PALETTES)) {
                only(palette, Set.of("name", "colors"));
                JsonNode colors = array(palette, "colors", CreationPalette.SIZE);
                int[] words = new int[colors.size()];
                for (int i = 0; i < words.length; i++) words[i] = whole(colors.get(i), "colour");
                palettes.add(new CreationPalette(text(palette, "name"), words));
            }
            var creations = new ArrayList<CreationDefinition>();
            long tiles = 0;
            for (JsonNode creation : array(node, "creations", CreationLibrary.MAX_CREATIONS)) {
                int width = integer(creation, "width"), height = integer(creation, "height");
                if (width < 8 || height < 8 || width > 128 || height > 128 || (width | height) % 8 != 0)
                    throw new IOException("Invalid sprite size");
                tiles += (long) width * height / 64 * array(creation, "frames", CreationDefinition.MAX_FRAMES).size();
                if (tiles > CreationLibrary.MAX_TILES) throw new IOException("Too many sprite tiles");
                creations.add(creation(creation));
            }
            return new CreationLibrary(palettes, creations);
        } catch (IllegalArgumentException | NullPointerException invalid) {
            throw new IOException("Invalid creations: " + invalid.getMessage(), invalid);
        }
    }

    private static ObjectNode creation(CreationDefinition value) {
        ObjectNode node = JsonNodeFactory.instance.objectNode();
        node.put("id", value.id()).put("name", value.name()).put("width", value.width()).put("height", value.height())
                .put("palette", value.palette());
        ArrayNode frames = node.putArray("frames");
        for (CreationDefinition.Frame frame : value.frames()) {
            var source = frame.reference();
            if (source == null) frames.add(pack(frame));
            else {
                var linked = frames.addObject();
                linked.put("game", source.game()).put("sheet", source.sheet())
                        .put("pose", source.pose()).put("hash", source.hash());
                var changes = linked.putArray("changes");
                source.changes().forEach(changes::add);
            }
        }
        ArrayNode animations = node.putArray("animations");
        for (CreationDefinition.Animation animation : value.animations()) {
            ObjectNode entry = animations.addObject().put("role", animation.role().name()).put("loop", animation.loop().name());
            ArrayNode steps = entry.putArray("steps");
            for (CreationDefinition.Step step : animation.steps())
                steps.addObject().put("frame", step.frame()).put("duration", step.duration());
        }
        CreationDefinition.Hitbox box = value.hitbox();
        node.putObject("hitbox").put("x", box.x()).put("y", box.y()).put("width", box.width()).put("height", box.height());
        node.set("behaviour", behaviour(value.behaviour()));
        return node;
    }

    private static CreationDefinition creation(JsonNode node) throws IOException {
        only(node, Set.of("id", "name", "width", "height", "palette", "frames", "animations", "hitbox", "behaviour"));
        int width = integer(node, "width"), height = integer(node, "height");
        if (width < 1 || width > CreationDefinition.MAX_SIZE || height < 1 || height > CreationDefinition.MAX_SIZE)
            throw new IOException("Creation size is out of range");
        var frames = new ArrayList<CreationDefinition.Frame>();
        for (JsonNode frame : array(node, "frames", CreationDefinition.MAX_FRAMES)) {
            if (frame.isTextual()) frames.add(unpack(frame.textValue(), width * height));
            else {
                only(frame, Set.of("game", "sheet", "pose", "hash", "changes"));
                var changes = new ArrayList<Integer>();
                for (var change : array(frame, "changes", width * height)) changes.add(whole(change, "pose edit"));
                var reference = new PoseReference(text(frame, "game"), text(frame, "sheet"),
                        integer(frame, "pose"), text(frame, "hash"), changes);
                frames.add(CreationDefinition.Frame.linked(reference, width * height));
            }
        }
        var animations = new ArrayList<CreationDefinition.Animation>();
        for (JsonNode animation : array(node, "animations", CreationDefinition.Role.values().length)) {
            only(animation, Set.of("role", "loop", "steps"));
            var steps = new ArrayList<CreationDefinition.Step>();
            for (JsonNode step : array(animation, "steps", CreationDefinition.MAX_STEPS)) {
                only(step, Set.of("frame", "duration"));
                steps.add(new CreationDefinition.Step(integer(step, "frame"), integer(step, "duration")));
            }
            animations.add(new CreationDefinition.Animation(CreationDefinition.Role.valueOf(text(animation, "role")),
                    CreationDefinition.Loop.valueOf(text(animation, "loop")), steps));
        }
        JsonNode box = node.get("hitbox");
        only(box, Set.of("x", "y", "width", "height"));
        return new CreationDefinition(text(node, "id"), text(node, "name"), width, height, integer(node, "palette"),
                frames, animations, new CreationDefinition.Hitbox(integer(box, "x"), integer(box, "y"),
                integer(box, "width"), integer(box, "height")), behaviour(node.get("behaviour")));
    }

    private static ObjectNode behaviour(CreationBehaviour behaviour) {
        ObjectNode node = JsonNodeFactory.instance.objectNode();
        switch (behaviour) {
            case CreationBehaviour.Scenery b -> node.put("kind", "scenery").put("inFront", b.inFront());
            case CreationBehaviour.Solid b -> node.put("kind", "solid").put("topOnly", b.topOnly());
            case CreationBehaviour.Platform b -> node.put("kind", "platform").put("travelX", b.travelX())
                    .put("travelY", b.travelY()).put("periodFrames", b.periodFrames()).put("topOnly", b.topOnly())
                    .put("falls", b.falls());
            case CreationBehaviour.Hazard ignored -> node.put("kind", "hazard");
            case CreationBehaviour.Enemy b -> node.put("kind", "enemy").put("movement", b.movement().name())
                    .put("speed", b.speed()).put("range", b.range()).put("turnsAtEdges", b.turnsAtEdges())
                    .put("hits", b.hits());
            case CreationBehaviour.Spring b -> node.put("kind", "spring").put("direction", b.direction().name())
                    .put("power", b.power());
            case CreationBehaviour.Pickup b -> node.put("kind", "pickup").put("reward", b.reward().name())
                    .put("amount", b.amount());
            case CreationBehaviour.Talker b -> node.put("kind", "talker").put("message", b.message())
                    .put("pressUp", b.pressUp());
        }
        var actions = behaviour.actions();
        if (!actions.equals(CreationBehaviour.Actions.NONE)) {
            var options = node.putObject("actions").put("target", actions.target()).put("result", actions.result());
            actions.values().forEach((k,v) -> options.put(k.name(), v));
        }
        return node;
    }

    private static CreationBehaviour behaviour(JsonNode node) throws IOException {
        if (node != null && node.has("actions")) {
            var base = ((ObjectNode)node).deepCopy();
            var options = base.remove("actions");
            var values = new java.util.EnumMap<CreationBehaviour.Option,Integer>(CreationBehaviour.Option.class);
            for (var fields = options.fieldNames(); fields.hasNext();) {
                String k = fields.next();
                if (!k.equals("target") && !k.equals("result"))
                    values.put(CreationBehaviour.Option.valueOf(k), integer(options,k));
            }
            return behaviour(base).withActions(new CreationBehaviour.Actions(values,text(options,"target"),text(options,"result")));
        }
        return switch (text(node, "kind")) {
            case "scenery" -> { only(node, Set.of("kind", "inFront")); yield new CreationBehaviour.Scenery(bool(node, "inFront")); }
            case "solid" -> { only(node, Set.of("kind", "topOnly")); yield new CreationBehaviour.Solid(bool(node, "topOnly")); }
            case "platform" -> {
                only(node, Set.of("kind", "travelX", "travelY", "periodFrames", "topOnly", "falls"));
                yield new CreationBehaviour.Platform(integer(node, "travelX"), integer(node, "travelY"),
                        integer(node, "periodFrames"), bool(node, "topOnly"), bool(node, "falls"));
            }
            case "hazard" -> { only(node, Set.of("kind")); yield new CreationBehaviour.Hazard(); }
            case "enemy" -> {
                only(node, Set.of("kind", "movement", "speed", "range", "turnsAtEdges", "hits"));
                yield new CreationBehaviour.Enemy(CreationBehaviour.Movement.valueOf(text(node, "movement")),
                        integer(node, "speed"), integer(node, "range"), bool(node, "turnsAtEdges"), integer(node, "hits"));
            }
            case "spring" -> {
                only(node, Set.of("kind", "direction", "power"));
                yield new CreationBehaviour.Spring(CreationBehaviour.Direction.valueOf(text(node, "direction")), integer(node, "power"));
            }
            case "pickup" -> {
                only(node, Set.of("kind", "reward", "amount"));
                yield new CreationBehaviour.Pickup(CreationBehaviour.Reward.valueOf(text(node, "reward")), integer(node, "amount"));
            }
            case "talker" -> {
                only(node, Set.of("kind", "message", "pressUp"));
                yield new CreationBehaviour.Talker(text(node, "message"), bool(node, "pressUp"));
            }
            default -> throw new IOException("Unknown creation behaviour");
        };
    }

    private static String pack(CreationDefinition.Frame frame) {
        byte[] packed = new byte[frame.length() / 2];
        for (int i = 0; i < packed.length; i++) packed[i] = (byte) (frame.pixel(i * 2) << 4 | frame.pixel(i * 2 + 1));
        return Base64.getEncoder().encodeToString(packed);
    }

    private static CreationDefinition.Frame unpack(String text, int length) throws IOException {
        if (text.length() != ((length / 2 + 2) / 3) * 4)
            throw new IOException("Creation frame has the wrong encoded size");
        byte[] packed = Base64.getDecoder().decode(text);
        if (length % 2 != 0 || packed.length != length / 2) throw new IOException("Creation frame has the wrong size");
        byte[] pixels = new byte[length];
        for (int i = 0; i < packed.length; i++) {
            pixels[i * 2] = (byte) (packed[i] >> 4 & 15);
            pixels[i * 2 + 1] = (byte) (packed[i] & 15);
        }
        return new CreationDefinition.Frame(pixels);
    }

    private static ArrayNode array(JsonNode node, String field, int maximum) throws IOException {
        if (!(node.get(field) instanceof ArrayNode array) || array.size() > maximum)
            throw new IOException("Creation " + field + " must be a list of at most " + maximum);
        return array;
    }

    private static void only(JsonNode node, Set<String> fields) throws IOException {
        if (node == null || !node.isObject() || node.size() != fields.size())
            throw new IOException("Creation fields must be exactly " + new java.util.TreeSet<>(fields));
        for (String field : fields) if (!node.hasNonNull(field)) throw new IOException("Missing creation field: " + field);
    }

    private static int integer(JsonNode node, String field) throws IOException { return whole(node.get(field), field); }

    private static int whole(JsonNode value, String label) throws IOException {
        if (value == null || !value.isIntegralNumber() || !value.canConvertToInt())
            throw new IOException("Creation " + label + " must be a whole number");
        return value.intValue();
    }

    private static boolean bool(JsonNode node, String field) throws IOException {
        JsonNode value = node.get(field);
        if (value == null || !value.isBoolean()) throw new IOException("Creation " + field + " must be true or false");
        return value.booleanValue();
    }

    private static String text(JsonNode node, String field) throws IOException {
        JsonNode value = node == null ? null : node.get(field);
        if (value == null || !value.isTextual() || value.textValue().length() > 1024)
            throw new IOException("Creation " + field + " must be text");
        return value.textValue();
    }
}
