package com.openggf.mods.settings;

import com.openggf.mods.ModMessageCatalog;
import com.openggf.mods.mutators.MutatorOption;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Validated declarative settings schema for one mod owner.
 *
 * <p>Each entry reuses {@link MutatorOption} semantics ({@link MutatorOption.Checkbox},
 * {@link MutatorOption.Choice}, {@link MutatorOption.IntegerSlider}) and
 * {@link com.openggf.mods.mutators.MutatorScope} timing declarations so ordinary mods share
 * the engine's bounded option validation and host controls without custom menu code.</p>
 */
public final class ModSettingsSchema implements SettingsDeclaration {
    public static final int CURRENT_FORMAT_VERSION = 1;
    public static final int MAX_SETTINGS = 32;
    public static final int MAX_CHOICE_LABEL_CHARS = 40;
    public static final int MAX_GROUP_CHARS = 28;

    /** One declared setting, pairing its canonical {@link MutatorOption} with display metadata. */
    public record Entry(MutatorOption option, Map<String, String> choiceLabels, String group) {
        public Entry {
            Objects.requireNonNull(option, "option");
            group = Objects.requireNonNull(group, "group");
            if (group.length() > MAX_GROUP_CHARS) {
                throw new IllegalArgumentException("Setting group label exceeds " + MAX_GROUP_CHARS + " characters");
            }
            Map<String, String> labels = new LinkedHashMap<>(Objects.requireNonNull(choiceLabels, "choiceLabels"));
            if (option instanceof MutatorOption.Choice choice) {
                for (String token : choice.tokens()) {
                    String label = labels.get(token);
                    if (label == null || label.isBlank() || label.length() > MAX_CHOICE_LABEL_CHARS) {
                        throw new IllegalArgumentException("Choice token '" + token + "' requires a 1.."
                                + MAX_CHOICE_LABEL_CHARS + " character label");
                    }
                }
                if (labels.size() != choice.tokens().size()) {
                    throw new IllegalArgumentException("Choice labels must match declared choice tokens");
                }
            } else if (!labels.isEmpty()) {
                throw new IllegalArgumentException("Choice labels are only valid for choice settings");
            }
            choiceLabels = Collections.unmodifiableMap(labels);
        }

        public String id() { return option.id(); }

        public String choiceLabel(String token) {
            return choiceLabels.getOrDefault(token, token);
        }
    }

    private final int formatVersion;
    private final List<Entry> entries;
    private final Map<String, Entry> entriesById;

    public ModSettingsSchema(int formatVersion, List<Entry> entries) {
        if (formatVersion != CURRENT_FORMAT_VERSION) {
            throw new IllegalArgumentException("Unsupported settings schema formatVersion: " + formatVersion);
        }
        Objects.requireNonNull(entries, "entries");
        if (entries.isEmpty() || entries.size() > MAX_SETTINGS) {
            throw new IllegalArgumentException("Settings schema must declare 1.." + MAX_SETTINGS + " settings");
        }
        Map<String, Entry> byId = new LinkedHashMap<>(entries.size());
        for (Entry entry : entries) {
            Objects.requireNonNull(entry, "entry");
            if (byId.putIfAbsent(entry.id(), entry) != null) {
                throw new IllegalArgumentException("Duplicate setting id: " + entry.id());
            }
        }
        this.formatVersion = formatVersion;
        this.entries = List.copyOf(entries);
        this.entriesById = Collections.unmodifiableMap(byId);
    }

    public int formatVersion() { return formatVersion; }

    public List<Entry> entries() { return entries; }

    public Entry entry(String id) {
        Entry found = entriesById.get(Objects.requireNonNull(id, "id"));
        if (found == null) throw new IllegalArgumentException("Unknown setting id: " + id);
        return found;
    }

    public boolean contains(String id) { return entriesById.containsKey(id); }

    public ModSettingsValues defaults() {
        Map<String, Object> values = new LinkedHashMap<>(entries.size());
        for (Entry entry : entries) {
            values.put(entry.id(), entry.option().defaultValue());
        }
        return new ModSettingsValues(this, values);
    }

    public String optionLabel(Entry entry, ModMessageCatalog messages) {
        return textOr(messages, messageId(entry.id(), "label"), entry.option().label());
    }

    public String optionHelp(Entry entry, ModMessageCatalog messages) {
        return textOr(messages, messageId(entry.id(), "help"), entry.option().help());
    }

    public String choiceLabel(Entry entry, String token, ModMessageCatalog messages) {
        return textOr(messages, messageId(entry.id(), "choice", token), entry.choiceLabel(token));
    }

    private static String textOr(ModMessageCatalog messages, String id, String fallback) {
        return messages == null ? fallback : messages.textOr(id, fallback);
    }

    private static String messageId(String localId, String... parts) {
        StringBuilder builder = new StringBuilder("settings.").append(localId.replace('/', '.'));
        for (String part : parts) {
            builder.append('.').append(part.replace('/', '.'));
        }
        return builder.toString();
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ModSettingsSchema schema
                && formatVersion == schema.formatVersion
                && entries.equals(schema.entries);
    }

    @Override
    public int hashCode() {
        return Objects.hash(formatVersion, entries);
    }
}
