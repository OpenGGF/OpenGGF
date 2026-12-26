package com.openggf.mods.settings;

import com.openggf.control.PhysicalBinding;
import com.openggf.mods.ModStorage;
import com.openggf.mods.settings.GroupedSettingsSchema.*;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/** One edit session. Preserve other groups and unknown metadata in the same owner file. */
public final class GroupedSettingsDraft {
    private final ModStorage storage;
    private final File file;
    private Optional<String> original;
    private Map<String, String> start;
    private final Map<String, String> values = new LinkedHashMap<>();

    public GroupedSettingsDraft(ModStorage storage, File file) {
        this.storage = storage;
        this.file = file;
        original = read();
        original.ifPresent(this::parse);
        for (Group group : file.groups()) {
            for (Row row : group.rows()) {
                values.putIfAbsent(row.key(), row.initial());
                String value = values.get(row.key());
                switch (row.control()) {
                    case Toggle ignored -> {
                        if (!"true".equals(value) && !"false".equals(value)) throw invalid();
                    }
                    case Slider slider -> {
                        int number = Integer.parseInt(value);
                        if (number < slider.min() || number > slider.max()) throw invalid();
                    }
                    case Choice choice -> {
                        if (!choice.options().contains(value)) throw invalid();
                    }
                    case Binding binding -> {
                        values.putIfAbsent(binding.padKey(), binding.padInitial());
                        GroupedSettingsSchema.checkBinding(value, false);
                        GroupedSettingsSchema.checkBinding(values.get(binding.padKey()), true);
                    }
                }
            }
        }
        start = Map.copyOf(values);
    }

    private Optional<String> read() {
        Optional<String> text = storage.read(file.name());
        // A present file with invalid UTF-8 or too many bytes is not an absent file.
        if (text.isEmpty() && storage.list().contains(file.name())) throw invalid();
        return text;
    }

    private void parse(String text) {
        if (text.length() > 65_536) throw invalid();
        var lines = text.lines().limit(129).toList();
        if (lines.isEmpty() || lines.size() > 128 || !lines.getFirst().equals(file.header())) throw invalid();
        String versionKey = file.header().substring(0, file.header().indexOf('='));
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i);
            int split = line.indexOf('=');
            if (split <= 0 || line.length() > 512) throw invalid();
            String key = line.substring(0, split);
            if (key.equals(versionKey) || values.putIfAbsent(key, line.substring(split + 1)) != null) throw invalid();
        }
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Unreadable or incompatible settings");
    }

    public boolean anyNonDefault() {
        for (Group group : file.groups()) {
            for (Row row : group.rows()) {
                if (!row.initial().equals(value(row)) || row.control() instanceof Binding binding
                        && !binding.padInitial().equals(values.get(binding.padKey()))) return true;
            }
        }
        return false;
    }

    public boolean dirty() { return !start.equals(values); }
    public boolean changed(Row row) {
        return !start.get(row.key()).equals(value(row)) || row.control() instanceof Binding binding
                && !start.get(binding.padKey()).equals(values.get(binding.padKey()));
    }
    public String value(Row row) { return values.get(row.key()); }
    public PhysicalBinding binding(Row row, boolean gamepad) {
        return PhysicalBinding.decode(values.get(gamepad ? ((Binding) row.control()).padKey() : row.key()));
    }
    public void bind(Row row, PhysicalBinding input) {
        Binding binding = (Binding) row.control();
        boolean pad = input.kind() != 'K';
        GroupedSettingsSchema.checkBinding(input.encode(), pad);
        values.put(pad ? binding.padKey() : row.key(), input.encode());
    }

    public void step(Row row, int direction) {
        String value = value(row);
        String next = switch (row.control()) {
            case Toggle ignored -> Boolean.toString(!Boolean.parseBoolean(value));
            case Slider slider -> Integer.toString(Math.clamp(Integer.parseInt(value) + (long) direction * slider.step(),
                    slider.min(), slider.max()));
            case Choice choice -> choice.options().get(Math.floorMod(
                    choice.options().indexOf(value) + direction, choice.options().size()));
            case Binding ignored -> throw new IllegalArgumentException("Capture a physical binding");
        };
        values.put(row.key(), next);
    }

    public void slide(Row row, double fraction) {
        Slider slider = (Slider) row.control();
        long span = (long) slider.max() - slider.min();
        long steps = Math.round(fraction * span / slider.step());
        int value = fraction >= 1 ? slider.max() : Math.clamp(slider.min() + steps * slider.step(),
                slider.min(), slider.max());
        values.put(row.key(), Integer.toString(value));
    }

    public void reset(Group group) {
        for (Row row : group.rows()) {
            values.put(row.key(), row.initial());
            if (row.control() instanceof Binding binding) values.put(binding.padKey(), binding.padInitial());
        }
    }

    /** Do not overwrite a newer save or emit a file the reader would reject. */
    public boolean save() {
        if (!dirty()) return true;
        if (values.size() > 127) return false;
        try {
            if (!original.equals(read())) return false;
        } catch (IllegalArgumentException invalid) {
            return false;
        }
        var text = new StringBuilder(file.header()).append('\n');
        values.forEach((key, value) -> text.append(key).append('=').append(value).append('\n'));
        if (text.length() > 65_536) return false;
        String saved = text.toString();
        if (!storage.write(file.name(), saved)) return false;
        original = Optional.of(saved);
        start = Map.copyOf(values);
        return true;
    }
}
