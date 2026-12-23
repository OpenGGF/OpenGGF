package com.openggf.mods.settings;

import com.openggf.mods.mutators.MutatorOption;
import com.openggf.mods.mutators.MutatorOptions;
import com.openggf.mods.state.VersionedSettings;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable, schema-validated setting values for one mod owner.
 *
 * <p>Backed by {@link MutatorOptions} and serialized as canonical {@link VersionedSettings}
 * ({@code formatVersion=1}) so any ordinary mod can read its own saved values directly from
 * {@link com.openggf.mods.ModStorage} without new public API types.</p>
 */
public final class ModSettingsValues {
    private final Map<String, Object> values;
    private final MutatorOptions mutatorOptions;

    public ModSettingsValues(ModSettingsSchema schema, Map<String, Object> candidate) {
        Objects.requireNonNull(schema, "schema");
        Objects.requireNonNull(candidate, "candidate");
        Map<String, Object> validated = new LinkedHashMap<>(schema.entries().size());
        for (ModSettingsSchema.Entry entry : schema.entries()) {
            String id = entry.id();
            Object value = candidate.get(id);
            if (value == null) {
                throw new IllegalArgumentException("Missing setting value for: " + id);
            }
            entry.option().validate(value);
            validated.put(id, value);
        }
        for (String key : candidate.keySet()) {
            if (!schema.contains(key)) {
                throw new IllegalArgumentException("Unknown setting id: " + key);
            }
        }
        this.values = Collections.unmodifiableMap(validated);
        this.mutatorOptions = new MutatorOptions(validated);
    }

    public int integer(String id) { return mutatorOptions.integer(id); }

    public boolean checkbox(String id) { return mutatorOptions.checkbox(id); }

    public String choice(String id) { return mutatorOptions.choice(id); }

    public Object value(String id) {
        Object found = values.get(id);
        if (found == null) throw new IllegalArgumentException("Unknown setting id: " + id);
        return found;
    }

    public Map<String, Object> asMap() { return values; }

    public MutatorOptions toMutatorOptions() { return mutatorOptions; }

    /** Serializes into canonical {@link VersionedSettings} text ({@code formatVersion=1}). */
    public String serialize(ModSettingsSchema schema) {
        Objects.requireNonNull(schema, "schema");
        VersionedSettings encoded = VersionedSettings.empty(ModSettingsSchema.CURRENT_FORMAT_VERSION);
        for (ModSettingsSchema.Entry entry : schema.entries()) {
            Object value = value(entry.id());
            entry.option().validate(value);
            encoded = encoded.with(entry.id(), formatWireValue(entry.option(), value));
        }
        return encoded.serialize();
    }

    public static String formatWireValue(MutatorOption option, Object value) {
        option.validate(value);
        return switch (option) {
            case MutatorOption.Checkbox ignored -> Boolean.toString((Boolean) value);
            case MutatorOption.Choice ignored -> (String) value;
            case MutatorOption.IntegerSlider ignored -> Integer.toString((Integer) value);
        };
    }

    public static Object parseWireValue(MutatorOption option, String raw) {
        Objects.requireNonNull(option, "option");
        if (raw == null) throw new IllegalArgumentException("Missing value for " + option.id());
        String trimmed = raw.trim();
        Object parsed = switch (option) {
            case MutatorOption.Checkbox ignored -> {
                if ("true".equals(trimmed)) yield Boolean.TRUE;
                if ("false".equals(trimmed)) yield Boolean.FALSE;
                throw new IllegalArgumentException("Expected true or false for " + option.id());
            }
            case MutatorOption.Choice ignored -> trimmed;
            case MutatorOption.IntegerSlider ignored -> {
                try {
                    yield Integer.valueOf(trimmed);
                } catch (NumberFormatException invalid) {
                    throw new IllegalArgumentException("Expected integer for " + option.id(), invalid);
                }
            }
        };
        option.validate(parsed);
        return parsed;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ModSettingsValues that && values.equals(that.values);
    }

    @Override
    public int hashCode() { return values.hashCode(); }

    @Override
    public String toString() { return values.toString(); }
}
