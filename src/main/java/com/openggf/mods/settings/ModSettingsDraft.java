package com.openggf.mods.settings;

import com.openggf.mods.mutators.MutatorOption;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Editable draft of one mod owner's settings.
 *
 * <p>Cancel discards this object without touching storage; only {@link #apply} validates and
 * persists the draft. Resetting to defaults stays in the draft until saved.</p>
 */
public final class ModSettingsDraft {
    public record Change(String id, Object before, Object after) { }

    private final ModSettingsSchema schema;
    private ModSettingsValues initial;
    private final Map<String, Object> values;
    private ModSettingsStore.LoadStatus loadStatus;
    private List<String> recoveredOptionIds;
    private long revision;

    public ModSettingsDraft(ModSettingsSchema schema, ModSettingsStore.LoadResult loaded) {
        this.schema = Objects.requireNonNull(schema, "schema");
        Objects.requireNonNull(loaded, "loaded");
        this.initial = loaded.values();
        this.values = new LinkedHashMap<>(loaded.values().asMap());
        this.loadStatus = loaded.status();
        this.recoveredOptionIds = loaded.recoveredOptionIds();
    }

    public ModSettingsSchema schema() { return schema; }

    public long revision() { return revision; }

    public ModSettingsStore.LoadStatus loadStatus() { return loadStatus; }

    public List<String> recoveredOptionIds() { return recoveredOptionIds; }

    public boolean needsRepair() {
        return loadStatus == ModSettingsStore.LoadStatus.PARTIAL_RECOVERY
                || loadStatus == ModSettingsStore.LoadStatus.RECOVERED_DEFAULTS;
    }

    public Object value(String id) {
        schema.entry(id);
        return values.get(id);
    }

    public ModSettingsValues currentValues() {
        return new ModSettingsValues(schema, values);
    }

    public void set(String id, Object next) {
        ModSettingsSchema.Entry entry = schema.entry(id);
        entry.option().validate(next);
        if (!Objects.equals(values.get(id), next)) {
            values.put(id, next);
            revision++;
        }
    }

    public void step(String id, int direction) {
        stepSlider(id, direction, 1);
    }

    /** Steps a switch, choice, or bounded slider (respecting the slider's min+step lattice). */
    public void stepSlider(String id, int direction, int multiplier) {
        if (direction == 0) return;
        int sign = direction > 0 ? 1 : -1;
        int mult = Math.max(1, multiplier);
        ModSettingsSchema.Entry entry = schema.entry(id);
        Object current = values.get(id);
        Object next = switch (entry.option()) {
            case MutatorOption.Checkbox ignored -> !(Boolean) current;
            case MutatorOption.Choice choice -> {
                int index = choice.tokens().indexOf(current);
                yield choice.tokens().get(Math.floorMod(index + sign, choice.tokens().size()));
            }
            case MutatorOption.IntegerSlider slider -> {
                long last = slider.minimum()
                        + ((long) slider.maximum() - slider.minimum()) / slider.step() * slider.step();
                long candidate = (long) (Integer) current + (long) sign * mult * slider.step();
                yield (int) Math.clamp(candidate, (long) slider.minimum(), last);
            }
        };
        set(id, next);
    }

    /** Moves a slider to the nearest valid min+step lattice value for a 0..1 fraction. */
    public void setSliderFraction(String id, double fraction) {
        ModSettingsSchema.Entry entry = schema.entry(id);
        if (!(entry.option() instanceof MutatorOption.IntegerSlider slider)) return;
        double clamped = Math.clamp(fraction, 0.0, 1.0);
        long steps = ((long) slider.maximum() - slider.minimum()) / slider.step();
        long chosen = Math.round(clamped * steps);
        int value = (int) (slider.minimum() + chosen * slider.step());
        set(id, value);
    }

    public void resetOption(String id) {
        set(id, schema.entry(id).option().defaultValue());
    }

    public void resetToDefaults() {
        for (ModSettingsSchema.Entry entry : schema.entries()) {
            set(entry.id(), entry.option().defaultValue());
        }
    }

    public boolean changed(String id) {
        return !Objects.equals(value(id), initial.value(id));
    }

    public boolean nonDefault(String id) {
        return !Objects.equals(value(id), schema.entry(id).option().defaultValue());
    }

    public boolean anyNonDefault() {
        for (ModSettingsSchema.Entry entry : schema.entries()) {
            if (nonDefault(entry.id())) return true;
        }
        return false;
    }

    public int changedCount() {
        int count = 0;
        for (ModSettingsSchema.Entry entry : schema.entries()) {
            if (changed(entry.id())) count++;
        }
        return count;
    }

    public boolean dirty() { return changedCount() > 0; }

    public boolean canSave() { return dirty() || needsRepair(); }

    public List<Change> changes() {
        List<Change> result = new ArrayList<>();
        for (ModSettingsSchema.Entry entry : schema.entries()) {
            String id = entry.id();
            if (changed(id)) {
                result.add(new Change(id, initial.value(id), values.get(id)));
            }
        }
        return List.copyOf(result);
    }

    public ModSettingsStore.SaveResult apply(ModSettingsStore store) {
        Objects.requireNonNull(store, "store");
        if (!canSave()) return ModSettingsStore.SaveResult.saved();
        ModSettingsValues snapshot = currentValues();
        ModSettingsStore.SaveResult result = store.save(schema, snapshot);
        if (result.successful()) {
            initial = snapshot;
            loadStatus = ModSettingsStore.LoadStatus.LOADED;
            recoveredOptionIds = List.of();
            revision++;
        }
        return result;
    }
}
