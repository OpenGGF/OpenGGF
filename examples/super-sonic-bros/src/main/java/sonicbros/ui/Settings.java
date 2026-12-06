package sonicbros.ui;

import com.openggf.mods.scene.SceneStorage;

/**
 * Player settings that are not match rules, saved as {@code key=value} lines in the mod's storage
 * ({@code saves/mods/super-sonic-bros/settings.txt}) like {@link Records}. Set on the Rules screen.
 */
public final class Settings {
    public static final String FILE = "settings.txt";
    /** Every fighter voice line's id starts with this; announcer lines start with {@code ann-}. */
    public static final String FIGHTER_VOICE_PREFIX = "voice-";

    /** Whether fighters say their lines (the win lines). Off by default; the announcer always speaks. */
    public boolean fighterVoices;

    /** Whether the voice line {@code id} may play with these settings. */
    public boolean allows(String id) {
        return fighterVoices || !id.startsWith(FIGHTER_VOICE_PREFIX);
    }

    public void load(SceneStorage storage) {
        try {
            String text = storage.read(FILE).orElse(null);
            if (text == null) return;
            for (String line : text.split("\n")) {
                int eq = line.indexOf('=');
                if (eq <= 0) continue;
                String key = line.substring(0, eq).trim();
                String value = line.substring(eq + 1).trim();
                if (key.equals("fighterVoices")) fighterVoices = Boolean.parseBoolean(value);
            }
        } catch (RuntimeException missing) {
            // No settings yet: the defaults stand.
        }
    }

    public void save(SceneStorage storage) {
        try {
            storage.write(FILE, "fighterVoices=" + fighterVoices + "\n");
        } catch (RuntimeException ignored) {
            // Settings are a nicety; a failed write must not end the game.
        }
    }
}
