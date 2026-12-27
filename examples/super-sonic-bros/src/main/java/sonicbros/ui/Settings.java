package sonicbros.ui;

import com.openggf.mods.scene.SceneStorage;

/**
 * Player settings that are not match rules, saved as {@code key=value} lines in the mod's storage
 * ({@code saves/mods/super-sonic-bros/settings.txt}) like {@link Records}. Set on the Rules screen.
 */
public final class Settings {
    public static final String FILE = "settings.txt";
    /** Every fighter voice line's id starts with this. */
    public static final String FIGHTER_VOICE_PREFIX = "voice-";
    /** Every announcer line's id starts with this. */
    public static final String ANNOUNCER_PREFIX = "ann-";

    /** Whether fighters say their lines (the win lines). Off by default. */
    public boolean fighterVoices;
    /**
     * Whether the announcer speaks. On by default. Off, no {@code ann-} line plays; screens and
     * the countdown run on the tick count, so they keep their timing without it.
     */
    public boolean announcerVoice = true;

    /** Whether the voice line {@code id} may play with these settings. */
    public boolean allows(String id) {
        if (id.startsWith(FIGHTER_VOICE_PREFIX)) return fighterVoices;
        if (id.startsWith(ANNOUNCER_PREFIX)) return announcerVoice;
        return true;
    }

    private boolean writable = true;

    public void load(SceneStorage storage) {
        writable = false;
        try {
            String text = storage.read(FILE).orElse(null);
            writable = text != null || !storage.list().contains(FILE);
            if (text == null) return;
            for (String line : text.split("\n")) {
                int eq = line.indexOf('=');
                if (eq <= 0) continue;
                String key = line.substring(0, eq).trim();
                String value = line.substring(eq + 1).trim();
                if (key.equals("fighterVoices")) fighterVoices = Boolean.parseBoolean(value);
                if (key.equals("announcerVoice")) announcerVoice = Boolean.parseBoolean(value);
            }
        } catch (RuntimeException missing) {
            // No settings yet: the defaults stand.
        }
    }

    public void save(SceneStorage storage) {
        if (!writable) return;
        try {
            storage.write(FILE, "fighterVoices=" + fighterVoices + "\nannouncerVoice=" + announcerVoice + "\n");
        } catch (RuntimeException ignored) {
            // Settings are a nicety; a failed write must not end the game.
        }
    }
}
