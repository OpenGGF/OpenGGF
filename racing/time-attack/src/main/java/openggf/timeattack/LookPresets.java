package openggf.timeattack;

import com.openggf.mods.ModMessages;
import com.openggf.net.identity.PlayerAppearance;

import java.util.List;

/**
 * The named looks offered before a custom one: the stock "Classic" look and a set of base
 * colours spread around the wheel, each a Mega Drive colour word ({@code 0x0BGR}, even nibbles)
 * bright enough for a body ramp to step one level lighter and two darker.
 */
public final class LookPresets {
    /** One preset; {@code baseColour} is {@link PlayerAppearance#NO_BASE_COLOUR} for Classic. */
    public record Preset(String id, String name, int baseColour) {
        public Preset(String name, int baseColour) {
            this(name.toLowerCase(java.util.Locale.ROOT), name, baseColour);
        }
    }

    private LookPresets() { }

    public static List<Preset> all() {
        return List.of(
                new Preset("classic", "Classic", PlayerAppearance.NO_BASE_COLOUR),
                new Preset("crimson", "Crimson", 0x022E),
                new Preset("ember", "Ember", 0x006E),
                new Preset("gold", "Gold", 0x00CE),
                new Preset("emerald", "Emerald", 0x04C2),
                new Preset("teal", "Teal", 0x0AA0),
                new Preset("azure", "Azure", 0x0E62),
                new Preset("violet", "Violet", 0x0E46),
                new Preset("rose", "Rose", 0x0A6E),
                new Preset("silver", "Silver", 0x0AAA));
    }

    /** The preset with {@code baseColour}, or null when the colour is the player's own. */
    public static Preset forBase(int baseColour) {
        return all().stream().filter(preset -> preset.baseColour() == baseColour).findFirst().orElse(null);
    }

    /** Localized preset name via {@code messages}. */
    public static String name(Preset preset, ModMessages messages) {
        return messages == null ? preset.name() : messages.text("look.preset." + preset.id());
    }

    /** What a settings row shows for a look: the preset name, "Custom colour" or "Custom palette". */
    public static String label(TimeAttackSettings settings, String gameId, String character) {
        return label(settings, gameId, character, null);
    }

    /** Localized look label via {@code messages}. */
    public static String label(TimeAttackSettings settings, String gameId, String character, ModMessages messages) {
        if (settings.lookBase() == PlayerAppearance.NO_BASE_COLOUR) {
            return messages == null ? "Classic" : messages.text("look.preset.classic");
        }
        if (gameId != null && character != null && settings.customPalette(gameId, character) != null) {
            return messages == null ? "Custom palette" : messages.text("look.custom_palette");
        }
        Preset preset = forBase(settings.lookBase());
        if (preset != null) return name(preset, messages);
        return messages == null ? "Custom colour" : messages.text("look.custom_colour");
    }
}
