package typinghog.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Which layout the guide uses: the player's setting ({@link KeyboardText#AUTO} or a manual
 * layout id), the operating system's reading (null or unreadable when the host cannot read it:
 * headless, Android, or a platform that names no keys) and the host's language. Engine-free.
 *
 * <p>{@code AUTO} builds the guide from a Latin reading. With no reading it falls back to the
 * layout the player's language usually types on ({@link KeyLayout#forLanguage}); with a reading
 * in another script (Cyrillic, Arabic...) it keeps that fallback for the guide and reports the
 * script, because the player has to switch to a Latin layout before English words can be typed.</p>
 */
public final class KeyboardChoice {
    private KeyboardChoice() {
    }

    /**
     * The resolved guide: {@code layout} to draw, {@code detected} when it came from the
     * operating system, and {@code foreign}, the non-Latin script the keyboard currently types
     * (null for Latin or unknown).
     */
    public record Active(KeyLayout layout, boolean automatic, boolean detected, Character.UnicodeScript foreign) {
        /** What the options row shows. */
        public String label() {
            return automatic ? KeyboardText.auto(layout.name()) : layout.name();
        }
    }

    /** The settings in the order the options cycle through them: AUTO, then every manual layout. */
    public static List<String> settings() {
        List<String> out = new ArrayList<>();
        out.add(KeyboardText.AUTO);
        for (KeyLayout layout : KeyLayout.manual()) out.add(layout.id());
        return out;
    }

    /** The setting {@code delta} steps from {@code setting} (unknown settings count as AUTO). */
    public static String cycle(String setting, int delta) {
        List<String> all = settings();
        int at = Math.max(0, all.indexOf(normalise(setting)));
        return all.get(Math.floorMod(at + delta, all.size()));
    }

    /** {@code setting} as saved: a known manual id, otherwise AUTO. */
    public static String normalise(String setting) {
        KeyLayout manual = KeyLayout.byId(setting);
        return manual == null ? KeyboardText.AUTO : manual.id();
    }

    public static Active resolve(String setting, int[] reading, String languageTag) {
        Character.UnicodeScript foreign = KeyLayout.foreignScript(reading);
        KeyLayout manual = KeyLayout.byId(setting);
        if (manual != null) return new Active(manual, false, false, foreign);
        if (KeyLayout.readable(reading) && foreign == null) return new Active(KeyLayout.detected(reading), true, true, null);
        return new Active(KeyLayout.forLanguage(languageTag), true, false, foreign);
    }

    /**
     * Whether to ask the player to confirm the guessed layout once: still on AUTO, never
     * confirmed, the layout cannot be read, and the host language is not English (an English
     * player's guess is QWERTY, which is what the guide always showed).
     */
    public static boolean needsConfirmation(boolean confirmed, String setting, int[] reading, String languageTag) {
        return !confirmed && KeyLayout.byId(setting) == null && !KeyLayout.readable(reading)
                && !KeyLayout.englishLanguage(languageTag);
    }

    // ---- typed text -------------------------------------------------------------------------

    /** True for a letter of a script other than Latin: typed on a non-Latin layout or IME. */
    public static boolean foreign(int codePoint) {
        if (!Character.isLetter(codePoint)) return false;
        Character.UnicodeScript script = Character.UnicodeScript.of(codePoint);
        return script != Character.UnicodeScript.LATIN && script != Character.UnicodeScript.COMMON
                && script != Character.UnicodeScript.INHERITED;
    }

    /** The script of the first foreign letter in {@code typed}, or null. */
    public static Character.UnicodeScript foreignScript(String typed) {
        if (typed == null) return null;
        for (int i = 0; i < typed.length(); ) {
            int cp = typed.codePointAt(i);
            if (foreign(cp)) return Character.UnicodeScript.of(cp);
            i += Character.charCount(cp);
        }
        return null;
    }

    /** {@code typed} without foreign letters, which are not misses: the player cannot type English yet. */
    public static String latinOnly(String typed) {
        if (typed == null || typed.isEmpty() || foreignScript(typed) == null) return typed == null ? "" : typed;
        StringBuilder out = new StringBuilder(typed.length());
        typed.codePoints().filter(cp -> !foreign(cp)).forEach(out::appendCodePoint);
        return out.toString();
    }
}
