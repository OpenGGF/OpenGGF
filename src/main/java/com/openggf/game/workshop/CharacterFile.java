package com.openggf.game.workshop;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.game.workshop.CharacterRecipe.Ink;
import com.openggf.game.workshop.CharacterRecipe.Moves;
import com.openggf.game.workshop.CharacterRecipe.Pack;
import com.openggf.game.workshop.CharacterRecipe.Part;
import com.openggf.game.workshop.CharacterRecipe.Slot;
import com.openggf.mods.SemanticVersion;
import com.openggf.serialization.EngineMappers;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;

/** Closed v1 .ogfoc format. Parse only plain values, never a class name or a mod manifest. */
public final class CharacterFile {
    public static final String EXTENSION = ".ogfoc";
    public static final int MAX_BYTES = 4096;
    private static final int MAX_RECIPE_BYTES = 3072;
    private static final ObjectMapper JSON = EngineMappers.json(JsonFactory.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .streamReadConstraints(StreamReadConstraints.builder().maxDocumentLength(MAX_BYTES)
                    .maxNestingDepth(6).maxTokenCount(512).maxNameLength(96).maxStringLength(96)
                    .maxNumberLength(3).build())
            .build());

    private CharacterFile() {}

    public static CharacterRecipe read(Path path) throws IOException {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)
                || !path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(EXTENSION)) {
            throw new IOException("Expected a regular .ogfoc file");
        }
        try (var input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
            return decode(input.readNBytes(MAX_BYTES + 1));
        }
    }

    public static CharacterRecipe decode(byte[] bytes) throws IOException {
        return decode(bytes, false);
    }

    static CharacterRecipe decodeLook(byte[] bytes) throws IOException {
        return decode(bytes, true);
    }

    private static CharacterRecipe decode(byte[] bytes, boolean look) throws IOException {
        if (bytes.length > (look ? MAX_RECIPE_BYTES : MAX_BYTES)) throw new IOException("Character file is too large");
        // Supplying characters also prevents JSON's byte-source BOM/UTF-16 auto-detection.
        String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        try (var parser = JSON.createParser(text)) {
            JsonNode root = JSON.readTree(parser);
            require(root != null && root.isObject() && parser.nextToken() == null);
            if (root.has("badges")) throw new IOException("Drawings are unsupported");
            if (look) fields(root, "v", "moves", "rig", "fit", "packs", "parts", "colors", "inks");
            else fields(root, "v", "name", "moves", "rig", "fit", "packs", "parts", "colors", "inks");
            require(integer(root.get("v")) == 1 && CharacterRecipe.RIG.equals(string(root.get("rig")))
                    && CharacterRecipe.FIT.equals(string(root.get("fit"))));
            List<Pack> packs = new ArrayList<>();
            for (var pin : array(root.get("packs"), 0, 2)) {
                fields(pin, "id", "version", "sha256");
                packs.add(new Pack(string(pin.get("id")), SemanticVersion.parse(string(pin.get("version"))),
                        string(pin.get("sha256"))));
            }
            var parts = new EnumMap<Slot, Part>(Slot.class);
            var slots = root.get("parts");
            require(slots.isObject() && slots.size() == Slot.values().length);
            for (Slot slot : Slot.values()) {
                var pair = array(slots.get(slot.id), 2, 2);
                parts.put(slot, new Part(string(pair.get(0)), string(pair.get(1))));
            }
            List<Integer> colors = new ArrayList<>(15);
            for (var c : array(root.get("colors"), 15, 15)) {
                if (c.isTextual() && c.textValue().equals("base")) colors.add(CharacterRecipe.BASE);
                else {
                    int value = integer(c);
                    require(value >= 0);
                    colors.add(value);
                }
            }
            List<Ink> inks = new ArrayList<>();
            for (var item : array(root.get("inks"), 0, 60)) {
                array(item, 3, 3);
                inks.add(new Ink(Slot.from(string(item.get(0))), integer(item.get(1)), integer(item.get(2))));
            }
            return new CharacterRecipe(look ? "Player" : string(root.get("name")), Moves.from(string(root.get("moves"))),
                    packs, parts, colors, inks);
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Invalid character file", invalid);
        }
    }

    private static void fields(JsonNode node, String... names) {
        require(node.isObject() && node.size() == names.length);
        for (String key : names) require(node.hasNonNull(key));
    }

    private static JsonNode array(JsonNode node, int min, int max) {
        require(node != null && node.isArray() && node.size() >= min && node.size() <= max);
        return node;
    }

    private static String string(JsonNode node) {
        require(node.isTextual() && node.textValue().getBytes(StandardCharsets.UTF_8).length <= 96);
        return node.textValue();
    }

    private static int integer(JsonNode node) {
        require(node.isInt());
        return node.intValue();
    }

    private static void require(boolean ok) {
        if (!ok) throw new IllegalArgumentException("Invalid character file field");
    }

    public static byte[] encode(CharacterRecipe recipe) throws IOException {
        return encode(recipe, false);
    }

    static byte[] encodeLook(CharacterRecipe recipe) throws IOException {
        return encode(recipe, true);
    }

    private static byte[] encode(CharacterRecipe recipe, boolean look) throws IOException {
        var root = JSON.createObjectNode();
        root.put("v", 1);
        if (!look) root.put("name", recipe.name());
        root.put("moves", recipe.moves().id())
                .put("rig", CharacterRecipe.RIG).put("fit", CharacterRecipe.FIT);
        var packs = root.putArray("packs");
        for (var pin : recipe.packs()) {
            packs.addObject().put("id", pin.id()).put("version", pin.version().toString()).put("sha256", pin.sha256());
        }
        var parts = root.putObject("parts");
        for (Slot slot : Slot.values()) {
            var part = recipe.parts().get(slot);
            parts.putArray(slot.id).add(part.source()).add(part.id());
        }
        var colors = root.putArray("colors");
        for (int color : recipe.colors()) {
            if (color == CharacterRecipe.BASE) colors.add("base");
            else colors.add(color);
        }
        var inks = root.putArray("inks");
        for (Ink ink : recipe.inks()) inks.addArray().add(ink.slot().id).add(ink.source()).add(ink.swatch());
        byte[] bytes = JSON.writeValueAsBytes(root);
        if (bytes.length > MAX_RECIPE_BYTES) throw new IOException("Character recipe is too large");
        return bytes;
    }
}
