package com.openggf.mods.settings;

import com.fasterxml.jackson.databind.JsonNode;
import com.openggf.game.ModKeySyntax;
import com.openggf.io.ModInputLimits;
import com.openggf.mods.ModManifestException;
import com.openggf.mods.ModManifestParser;
import com.openggf.mods.mutators.MutatorOption;
import com.openggf.mods.mutators.MutatorScope;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Bounded, strict parser for optional {@value #SETTINGS_PATH} schemas shipped inside a mod.
 *
 * <p>Rejects unknown or duplicate fields, YAML anchors/aliases/merge keys, explicit tags,
 * invalid bounds or slider lattices, unknown default choices, and oversized documents before
 * any control reaches the UI.</p>
 */
public final class ModSettingsSchemaParser {
    public static final String SETTINGS_PATH = "META-INF/openggf-settings.yaml";

    private static final Set<String> ROOT_FIELDS = Set.of("formatVersion", "settings");
    private static final Set<String> SWITCH_FIELDS = Set.of("id", "type", "label", "help", "applies", "default", "group");
    private static final Set<String> CHOICE_FIELDS = Set.of("id", "type", "label", "help", "applies", "default", "choices", "group");
    private static final Set<String> SLIDER_FIELDS = Set.of("id", "type", "label", "help", "applies", "default", "min", "max", "step", "unit", "group");
    private static final Set<String> CHOICE_ITEM_FIELDS = Set.of("id", "label");

    private final ModManifestParser metadata;

    public ModSettingsSchemaParser() {
        this(ModInputLimits.production());
    }

    public ModSettingsSchemaParser(ModInputLimits limits) {
        metadata = new ModManifestParser(limits);
    }

    public ModSettingsSchema parse(byte[] yamlBytes) throws ModSettingsSchemaException {
        try {
            return toSchema(metadata.readMetadata(yamlBytes));
        } catch (ModManifestException | IllegalArgumentException invalid) {
            throw new ModSettingsSchemaException("Invalid settings schema: " + invalid.getMessage(), invalid);
        }
    }

    private ModSettingsSchema toSchema(JsonNode root) throws ModSettingsSchemaException {
        requireOnlyFields(root, ROOT_FIELDS, "settings schema");
        int formatVersion = requiredInt(root, "formatVersion");
        if (formatVersion != ModSettingsSchema.CURRENT_FORMAT_VERSION) {
            throw new ModSettingsSchemaException("Unsupported settings schema formatVersion: " + formatVersion);
        }
        JsonNode settingsNode = required(root, "settings");
        if (!settingsNode.isArray() || settingsNode.isEmpty() || settingsNode.size() > ModSettingsSchema.MAX_SETTINGS) {
            throw new ModSettingsSchemaException("settings must be a sequence of 1.."
                    + ModSettingsSchema.MAX_SETTINGS + " entries");
        }
        List<ModSettingsSchema.Entry> entries = new ArrayList<>(settingsNode.size());
        Set<String> seenIds = new HashSet<>();
        for (JsonNode item : settingsNode) {
            if (!item.isObject()) {
                throw new ModSettingsSchemaException("Each setting entry must be a mapping");
            }
            ModSettingsSchema.Entry entry = parseEntry(item);
            if (!seenIds.add(entry.id())) {
                throw new ModSettingsSchemaException("Duplicate setting id: " + entry.id());
            }
            entries.add(entry);
        }
        return new ModSettingsSchema(formatVersion, entries);
    }

    private ModSettingsSchema.Entry parseEntry(JsonNode node) throws ModSettingsSchemaException {
        String type = requiredNonblankText(node, "type");
        return switch (type) {
            case "switch" -> parseSwitch(node);
            case "choice" -> parseChoice(node);
            case "slider" -> parseSlider(node);
            default -> throw new ModSettingsSchemaException(
                    "Setting type must be switch, choice, or slider: " + type);
        };
    }

    private ModSettingsSchema.Entry parseSwitch(JsonNode node) throws ModSettingsSchemaException {
        requireOnlyFields(node, SWITCH_FIELDS, "switch setting");
        String id = ModKeySyntax.requireLocalName(requiredText(node, "id"));
        String label = requiredNonblankText(node, "label");
        String help = optionalTextOrEmpty(node, "help");
        MutatorScope scope = parseScope(requiredNonblankText(node, "applies"));
        boolean defaultValue = requiredBoolean(node, "default");
        String group = optionalTextOrEmpty(node, "group");
        MutatorOption.Checkbox option = new MutatorOption.Checkbox(id, label, help, scope, defaultValue, group);
        return new ModSettingsSchema.Entry(option, Map.of(), group);
    }

    private ModSettingsSchema.Entry parseChoice(JsonNode node) throws ModSettingsSchemaException {
        requireOnlyFields(node, CHOICE_FIELDS, "choice setting");
        String id = ModKeySyntax.requireLocalName(requiredText(node, "id"));
        String label = requiredNonblankText(node, "label");
        String help = optionalTextOrEmpty(node, "help");
        MutatorScope scope = parseScope(requiredNonblankText(node, "applies"));
        String defaultValue = ModKeySyntax.requireLocalName(requiredText(node, "default"));
        String group = optionalTextOrEmpty(node, "group");
        JsonNode choicesNode = required(node, "choices");
        if (!choicesNode.isArray() || choicesNode.isEmpty() || choicesNode.size() > 16) {
            throw new ModSettingsSchemaException("choices must contain 1..16 entries");
        }
        List<String> tokens = new ArrayList<>(choicesNode.size());
        Map<String, String> labels = new LinkedHashMap<>(choicesNode.size());
        for (JsonNode choiceNode : choicesNode) {
            if (!choiceNode.isObject()) {
                throw new ModSettingsSchemaException("Each choice entry must be a mapping with id and label");
            }
            requireOnlyFields(choiceNode, CHOICE_ITEM_FIELDS, "choice entry");
            String token = ModKeySyntax.requireLocalName(requiredText(choiceNode, "id"));
            String choiceLabel = requiredNonblankText(choiceNode, "label");
            if (labels.putIfAbsent(token, choiceLabel) != null) {
                throw new ModSettingsSchemaException("Duplicate choice id '" + token + "' in setting '" + id + "'");
            }
            tokens.add(token);
        }
        MutatorOption.Choice option = new MutatorOption.Choice(id, label, help, scope, defaultValue, tokens);
        return new ModSettingsSchema.Entry(option, labels, group);
    }

    private ModSettingsSchema.Entry parseSlider(JsonNode node) throws ModSettingsSchemaException {
        requireOnlyFields(node, SLIDER_FIELDS, "slider setting");
        String id = ModKeySyntax.requireLocalName(requiredText(node, "id"));
        String label = requiredNonblankText(node, "label");
        String help = optionalTextOrEmpty(node, "help");
        MutatorScope scope = parseScope(requiredNonblankText(node, "applies"));
        int min = requiredInt(node, "min");
        int max = requiredInt(node, "max");
        int step = optionalInt(node, "step", 1);
        int defaultValue = requiredInt(node, "default");
        String unit = optionalTextOrEmpty(node, "unit");
        String group = optionalTextOrEmpty(node, "group");
        MutatorOption.IntegerSlider option = new MutatorOption.IntegerSlider(
                id, label, help, scope, defaultValue, min, max, step, unit);
        return new ModSettingsSchema.Entry(option, Map.of(), group);
    }

    private static MutatorScope parseScope(String value) throws ModSettingsSchemaException {
        return switch (value) {
            case "live" -> MutatorScope.LIVE;
            case "load" -> MutatorScope.LOAD;
            case "launch" -> MutatorScope.LAUNCH;
            default -> throw new ModSettingsSchemaException("applies must be live, load, or launch: " + value);
        };
    }

    private static void requireOnlyFields(JsonNode node, Set<String> allowed, String context)
            throws ModSettingsSchemaException {
        Iterator<String> names = node.fieldNames();
        while (names.hasNext()) {
            String name = names.next();
            if (name.equals("<<") || !allowed.contains(name)) {
                throw new ModSettingsSchemaException("Unknown " + context + " field: " + name);
            }
        }
    }

    private static JsonNode required(JsonNode object, String field) throws ModSettingsSchemaException {
        JsonNode value = object.get(field);
        if (value == null || value.isNull()) {
            throw new ModSettingsSchemaException("Missing or null required field: " + field);
        }
        return value;
    }

    private static String requiredText(JsonNode object, String field) throws ModSettingsSchemaException {
        JsonNode node = required(object, field);
        if (!node.isTextual()) {
            throw new ModSettingsSchemaException(field + " must be a string");
        }
        return node.textValue();
    }

    private static String requiredNonblankText(JsonNode object, String field) throws ModSettingsSchemaException {
        String value = requiredText(object, field);
        if (value.isBlank()) {
            throw new ModSettingsSchemaException(field + " must be nonblank");
        }
        return value;
    }

    private static String optionalTextOrEmpty(JsonNode object, String field) throws ModSettingsSchemaException {
        JsonNode value = object.get(field);
        if (value == null) return "";
        if (value.isNull() || !value.isTextual()) {
            throw new ModSettingsSchemaException(field + " must be a string");
        }
        return value.textValue();
    }

    private static boolean requiredBoolean(JsonNode object, String field) throws ModSettingsSchemaException {
        JsonNode node = required(object, field);
        if (!node.isBoolean()) {
            throw new ModSettingsSchemaException(field + " must be a boolean");
        }
        return node.booleanValue();
    }

    private static int requiredInt(JsonNode object, String field) throws ModSettingsSchemaException {
        JsonNode node = required(object, field);
        if (!node.isIntegralNumber() || !node.canConvertToInt()) {
            throw new ModSettingsSchemaException(field + " must be an integer");
        }
        return node.intValue();
    }

    private static int optionalInt(JsonNode object, String field, int defaultValue) throws ModSettingsSchemaException {
        JsonNode node = object.get(field);
        if (node == null) return defaultValue;
        if (node.isNull() || !node.isIntegralNumber() || !node.canConvertToInt()) {
            throw new ModSettingsSchemaException(field + " must be an integer");
        }
        return node.intValue();
    }
}
