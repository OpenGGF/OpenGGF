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
}
