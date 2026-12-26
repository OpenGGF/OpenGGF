package com.openggf.mods.settings;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.control.PhysicalBinding;
import com.openggf.control.PhysicalGamepad;
import com.openggf.io.ModAssetRoot;
import com.openggf.io.ModInputLimits;
import com.openggf.mods.scene.SceneKeys;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Host-owned settings description. Nothing in a settings page calls into a mod. */
public record GroupedSettingsSchema(List<File> files) implements SettingsDeclaration {
    public static final String PATH = "META-INF/openggf-settings.json";

    // The saved keyboard format runs from Space through Menu, including keys outside SceneKeys.
    private static final int MENU_KEY = 348;

    public GroupedSettingsSchema { files = List.copyOf(files); }

    public record File(String name, String header, List<Group> groups) {
        public File { groups = List.copyOf(groups); }
    }

    public record Group(String label, List<Row> rows) {
        public Group { rows = List.copyOf(rows); }
    }

    public record Row(String key, String label, String help, String initial, Control control) { }

    public sealed interface Control permits Toggle, Slider, Choice, Binding { }
    public record Toggle() implements Control { }
    public record Slider(int min, int max, int step, String unit) implements Control { }
    public record Choice(List<String> options) implements Control {
        public Choice { options = List.copyOf(options); }
    }
    /** One action with two independently stored alternatives. */
    public record Binding(String padKey, String padInitial) implements Control { }

    public static GroupedSettingsSchema read(ModAssetRoot assets, ModInputLimits limits) throws IOException {
        byte[] bytes = assets.readBounded(PATH, Math.min(131_072L, limits.maxMetadataBytes()));
        String json = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        var constraints = StreamReadConstraints.builder().maxNestingDepth(Math.min(12, limits.maxYamlDepth()))
                .maxDocumentLength(limits.maxDocumentCodePoints()).maxTokenCount(8192)
                .maxStringLength(Math.min(512, limits.maxStringChars())).maxNameLength(32).maxNumberLength(11).build();
        var mapper = new ObjectMapper(JsonFactory.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                .streamReadConstraints(constraints).build());
        try (var parser = mapper.createParser(json)) {
            JsonNode root = mapper.readTree(parser);
            fields(root, "formatVersion", "files");
            if (parser.nextToken() != null || integer(root, "formatVersion") != 1)
                throw new IllegalArgumentException("Expected one settings document, formatVersion 1");
            var files = new ArrayList<File>();
            var names = new HashSet<String>();
            int limit = limits.maxCollectionEntries();
            for (JsonNode file : array(root, "files", Math.min(8, limit))) {
                fields(file, "name", "header", "groups");
                String name = text(file, "name");
                if (!name.matches("settings(?:-[a-z0-9_-]{1,48})?\\.txt") || !names.add(name))
                    throw new IllegalArgumentException("Expected distinct settings.txt or settings-<id>.txt files");
                String header = file.has("header") ? text(file, "header") : "formatVersion=1";
                if (!header.matches("[a-zA-Z][a-zA-Z0-9._-]{0,63}=[1-9][0-9]{0,8}"))
                    throw new IllegalArgumentException("Expected a version header such as formatVersion=1");
                var keys = new HashSet<String>();
                keys.add(header.substring(0, header.indexOf('=')));
                var groups = new ArrayList<Group>();
                for (JsonNode group : array(file, "groups", Math.min(16, limit))) {
                    fields(group, "label", "rows");
                    var rows = new ArrayList<Row>();
                    for (JsonNode row : array(group, "rows", Math.min(64, limit))) rows.add(row(row, keys, limit));
                    groups.add(new Group(text(group, "label"), rows));
                }
                files.add(new File(name, header, groups));
            }
            return new GroupedSettingsSchema(files);
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Invalid mod settings: " + invalid.getMessage(), invalid);
        }
    }

    private static Row row(JsonNode row, Set<String> keys, int limit) {
        String key = key(row, "key", keys);
        String label = text(row, "label");
        String help = row.has("help") ? text(row, "help") : "";
        JsonNode value = row.path("default");
        Control control = switch (text(row, "type")) {
            case "toggle" -> {
                rowFields(row);
                if (!value.isBoolean()) throw new IllegalArgumentException("Expected a boolean default for " + key);
                yield new Toggle();
            }
            case "slider" -> {
                rowFields(row, "min", "max", "step", "unit");
                int min = integer(row, "min"), max = integer(row, "max"), step = integer(row, "step");
                int initial = integer(row, "default");
                if (min >= max || initial < min || initial > max || step <= 0 || step > (long) max - min)
                    throw new IllegalArgumentException("Invalid slider bounds for " + key);
                yield new Slider(min, max, step, row.has("unit") ? text(row, "unit") : "");
            }
            case "choice" -> {
                rowFields(row, "options");
                var options = new ArrayList<String>();
                for (JsonNode option : array(row, "options", Math.min(32, limit))) {
                    if (!option.isTextual() || !option.textValue().matches("[A-Za-z0-9._-]{1,64}")
                            || options.contains(option.textValue()))
                        throw new IllegalArgumentException("Expected distinct choice tokens for " + key);
                    options.add(option.textValue());
                }
                if (!options.contains(text(row, "default")))
                    throw new IllegalArgumentException("Unknown default for " + key);
                yield new Choice(options);
            }
            case "binding" -> {
                rowFields(row, "padKey", "padDefault");
                checkBinding(text(row, "default"), false);
                String padDefault = text(row, "padDefault");
                checkBinding(padDefault, true);
                yield new Binding(key(row, "padKey", keys), padDefault);
            }
            default -> throw new IllegalArgumentException("Unknown control type for " + key);
        };
        return new Row(key, label, help, value.asText(), control);
    }

    static void checkBinding(String encoded, boolean pad) {
        PhysicalBinding binding = PhysicalBinding.decode(encoded);
        // Older cleared keyboard entries used device 0. Their negative code still means unbound.
        boolean valid = switch (binding.kind()) {
            case 'K' -> !pad && (binding.code() < 0 || binding.device() == -1 && binding.direction() == 1
                    && binding.code() >= SceneKeys.SPACE && binding.code() <= MENU_KEY);
            case 'B' -> pad && (binding.code() < 0 || binding.device() >= 0 && binding.direction() == 1
                    && binding.code() <= PhysicalGamepad.BUTTON_DPAD_LEFT);
            case 'A' -> pad && binding.device() >= 0 && binding.code() >= 0
                    && binding.code() <= PhysicalGamepad.AXIS_RIGHT_TRIGGER
                    && (binding.code() < PhysicalGamepad.AXIS_LEFT_TRIGGER || binding.direction() == 1);
            default -> false;
        };
        if (!valid)
            throw new IllegalArgumentException("Expected a " + (pad ? "gamepad" : "keyboard") + " binding");
    }

    private static String key(JsonNode row, String name, Set<String> keys) {
        String key = text(row, name);
        if (!key.matches("[a-zA-Z0-9._-]{1,64}") || !keys.add(key) || keys.size() > 128)
            throw new IllegalArgumentException("Invalid or duplicate setting key, or more than 127 keys in one file");
        return key;
    }

    private static JsonNode array(JsonNode parent, String name, int max) {
        JsonNode node = parent.path(name);
        if (!node.isArray() || node.isEmpty() || node.size() > max)
            throw new IllegalArgumentException("Expected 1.." + max + " " + name);
        return node;
    }

    private static void rowFields(JsonNode row, String... extra) {
        var allowed = new HashSet<>(List.of("type", "key", "label", "help", "default"));
        allowed.addAll(List.of(extra));
        fields(row, allowed.toArray(String[]::new));
    }

    private static void fields(JsonNode node, String... allowed) {
        if (node == null || !node.isObject()) throw new IllegalArgumentException("Expected a settings object");
        Set<String> names = Set.of(allowed);
        node.fieldNames().forEachRemaining(name -> {
            if (!names.contains(name)) throw new IllegalArgumentException("Unknown settings field " + name);
        });
    }

    private static int integer(JsonNode node, String name) {
        JsonNode value = node.path(name);
        if (!value.isIntegralNumber() || !value.canConvertToInt())
            throw new IllegalArgumentException("Expected an integer for " + name);
        return value.intValue();
    }

    private static String text(JsonNode node, String name) {
        JsonNode value = node.path(name);
        if (!value.isTextual() || value.textValue().isBlank() || value.textValue().chars().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Expected single-line text for " + name);
        return value.textValue();
    }
}
