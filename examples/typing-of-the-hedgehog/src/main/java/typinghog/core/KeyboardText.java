package typinghog.core;

import java.util.Locale;

/**
 * Every player-facing English string the keyboard-layout guide adds, in one place so the
 * translation pass can move them into the mod's message catalog. Engine-free.
 */
public final class KeyboardText {
    private KeyboardText() {
    }

    /** The options row. */
    public static final String OPTION = "KEYBOARD";
    /** The options row's help line. */
    public static final String OPTION_HELP =
            "The layout Tails' keyboard shows. AUTO follows your computer's layout when it can be read.";
    /** The automatic setting. */
    public static final String AUTO = "AUTO";
    /** A detected layout that matches none of the listed ones. */
    public static final String DETECTED = "YOUR LAYOUT";

    /** The first-launch confirmation screen. */
    public static final String CONFIRM_TITLE = "YOUR KEYBOARD";
    public static final String CONFIRM_BODY =
            "Tails guessed your keyboard from your language. Is this the keyboard you type on?";
    public static final String CONFIRM_HINT = "LEFT/RIGHT CHANGES IT, ENTER CONFIRMS";
    public static final String CONFIRM_LATER = "You can change it later in OPTIONS.";

    /** The value an AUTO setting shows: {@code AUTO: FRENCH AZERTY}. */
    public static String auto(String layoutName) {
        return AUTO + ": " + layoutName;
    }

    /** The one-line notice while the keyboard types another script. */
    public static String foreignScript(Character.UnicodeScript script) {
        return "YOUR KEYBOARD IS TYPING " + scriptName(script) + ": SWITCH TO A LATIN LAYOUT TO PLAY";
    }

    /** A script's name as players know it. */
    public static String scriptName(Character.UnicodeScript script) {
        return switch (script) {
            case HAN -> "CHINESE CHARACTERS";
            case HIRAGANA, KATAKANA -> "JAPANESE KANA";
            case HANGUL -> "KOREAN HANGUL";
            default -> script.name().replace('_', ' ').toUpperCase(Locale.ROOT);
        };
    }

    /** The options name of a manual layout id. */
    public static String layoutName(String id) {
        return switch (id) {
            case "US" -> "US QWERTY";
            case "UK" -> "UK QWERTY";
            case "AZERTY" -> "FRENCH AZERTY";
            case "QWERTZ" -> "GERMAN QWERTZ";
            case "ES" -> "SPANISH";
            case "IT" -> "ITALIAN";
            case "PT" -> "PORTUGUESE";
            case "ABNT2" -> "BRAZILIAN ABNT2";
            case "JIS" -> "JAPANESE JIS";
            case "DVORAK" -> "DVORAK";
            case "COLEMAK" -> "COLEMAK";
            default -> id;
        };
    }

    /** Catalog message ID for a layout's display name ({@code "DETECTED"} or a manual layout id), or null. */
    public static String layoutKey(String nameId) {
        if (nameId == null) return null;
        return switch (nameId) {
            case "US", "UK", "AZERTY", "QWERTZ", "ES", "IT", "PT", "ABNT2", "JIS", "DVORAK", "COLEMAK", "DETECTED" ->
                    "keyboard.layout." + nameId.toLowerCase(Locale.ROOT);
            default -> null;
        };
    }

    /** Catalog message ID for a non-Latin script's player-facing name, or null for uncommon scripts. */
    public static String scriptKey(Character.UnicodeScript script) {
        if (script == null) return null;
        return switch (script) {
            case HAN -> "keyboard.script.han";
            case HIRAGANA, KATAKANA -> "keyboard.script.kana";
            case HANGUL -> "keyboard.script.hangul";
            case CYRILLIC -> "keyboard.script.cyrillic";
            case ARABIC -> "keyboard.script.arabic";
            case DEVANAGARI -> "keyboard.script.devanagari";
            case BENGALI -> "keyboard.script.bengali";
            case THAI -> "keyboard.script.thai";
            case GREEK -> "keyboard.script.greek";
            case HEBREW -> "keyboard.script.hebrew";
            case ARMENIAN -> "keyboard.script.armenian";
            case GEORGIAN -> "keyboard.script.georgian";
            case GURMUKHI -> "keyboard.script.gurmukhi";
            case GUJARATI -> "keyboard.script.gujarati";
            case TAMIL -> "keyboard.script.tamil";
            case TELUGU -> "keyboard.script.telugu";
            case KANNADA -> "keyboard.script.kannada";
            case MALAYALAM -> "keyboard.script.malayalam";
            case MYANMAR -> "keyboard.script.myanmar";
            case KHMER -> "keyboard.script.khmer";
            case LAO -> "keyboard.script.lao";
            case TIBETAN -> "keyboard.script.tibetan";
            case ETHIOPIC -> "keyboard.script.ethiopic";
            default -> null;
        };
    }
}
