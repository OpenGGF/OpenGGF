package com.openggf.platform;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Only overrides live here. An empty profile delegates to the original automatic layout. */
public record TouchProfile(boolean fixed, Look look, Map<Button, Placement> positions) {
    public enum Look { CLASSIC, OUTLINE, CONTRAST }
    public enum Button {
        MOVEMENT(13.5), JUMP(9.5), PAUSE(4.5), REWIND(4.5),
        A(6.5), B(6.5), C(6.5), X(6.5), Y(6.5), Z(6.5), START(5.5);

        public final double radiusMm;
        Button(double radiusMm) { this.radiusMm = radiusMm; }
    }
    public enum Preset { ORIGINAL, MIRROR, MOBILE, LARGE }

    /** Basis points across the safe travel of the centre, from the left and top edges. */
    public record Placement(int x, int y, int size) {
        public Placement {
            x = Math.clamp(x, 0, 10000);
            y = Math.clamp(y, 0, 10000);
            size = Math.clamp(size, 25, 300);
        }
    }

    public static final TouchProfile AUTO = new TouchProfile(false, Look.CLASSIC, Map.of());

    public TouchProfile {
        positions = Map.copyOf(positions);
    }

    public TouchProfile place(Button button, Placement value) {
        var next = new EnumMap<Button, Placement>(Button.class);
        next.putAll(positions);
        if (value == null) next.remove(button);
        else next.put(button, value);
        return new TouchProfile(fixed, look, next);
    }

    public static TouchProfile preset(Preset preset) {
        if (preset == Preset.ORIGINAL || preset == Preset.MIRROR) return AUTO;
        boolean large = preset == Preset.LARGE;
        return new TouchProfile(!large, large ? Look.CONTRAST : Look.OUTLINE, Map.of(
                Button.MOVEMENT, new Placement(large ? 50 : 350, 9300, large ? 140 : 115),
                Button.JUMP, new Placement(large ? 9950 : 9650, 9300, large ? 150 : 130),
                Button.PAUSE, new Placement(large ? 9900 : 8650, 100, large ? 160 : 120),
                Button.REWIND, new Placement(100, 100, large ? 160 : 120),
                Button.START, new Placement(large ? 5000 : 9900, 100, 105)));
    }

    /** Android string-set entries use stable names so a missing or damaged entry stays automatic. */
    public Set<String> encode() {
        var result = new HashSet<String>();
        if (fixed) result.add("fixed");
        result.add(look.name());
        positions.forEach((button, p) -> result.add(button.name() + "," + p.x + "," + p.y + "," + p.size));
        return result;
    }

    public static TouchProfile decode(Set<String> entries) {
        if (entries == null) return AUTO;
        var positions = new EnumMap<Button, Placement>(Button.class);
        for (String entry : entries) {
            if (entry == null) continue;
            String[] fields = entry.split(",", 4);
            if (fields.length != 4) continue;
            try {
                positions.put(Button.valueOf(fields[0]), new Placement(Integer.parseInt(fields[1]),
                        Integer.parseInt(fields[2]), Integer.parseInt(fields[3])));
            } catch (IllegalArgumentException ignored) {
                // Unknown control or invalid number. Keep the other positions.
            }
        }
        Look look = Look.CLASSIC;
        for (Look style : Look.values()) if (entries.contains(style.name())) look = style;
        return new TouchProfile(entries.contains("fixed"), look, positions);
    }
}
