package com.openggf.configuration;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalInt;

/**
 * Resolves human-readable key name strings (e.g. "Q", "SPACE", "LEFT_SHIFT")
 * to GLFW integer key codes and vice versa. The table uses the GLFW numeric vocabulary shared by window hosts.
 *
 * <p>Accepted input formats for {@link #resolve(String)}:
 * <ul>
 *   <li>{@code "Q"} — short key name</li>
 *   <li>{@code "GLFW_KEY_Q"} — full GLFW constant name (prefix stripped)</li>
 *   <li>{@code "KEY_Q"} — partial prefix (stripped)</li>
 *   <li>All lookups are case-insensitive</li>
 * </ul>
 */
public final class GlfwKeyNameResolver {

    private static final String GLFW_KEY_PREFIX = "GLFW_KEY_";
    private static final String KEY_PREFIX = "KEY_";

    private GlfwKeyNameResolver() {
    }

    private static class Holder {
        static final Map<String, Integer> NAME_TO_CODE;
        static final Map<Integer, String> CODE_TO_NAME;

        static {
            Map<String, Integer> ntc = new HashMap<>();
            Map<Integer, String> ctn = new HashMap<>();

            add(ntc, ctn, 32, "SPACE");
            add(ntc, ctn, 39, "APOSTROPHE");
            add(ntc, ctn, 44, "COMMA", "MINUS", "PERIOD", "SLASH");
            for (char digit = '0'; digit <= '9'; digit++) add(ntc, ctn, digit, String.valueOf(digit));
            add(ntc, ctn, 59, "SEMICOLON");
            add(ntc, ctn, 61, "EQUAL");
            for (char letter = 'A'; letter <= 'Z'; letter++) add(ntc, ctn, letter, String.valueOf(letter));
            add(ntc, ctn, 91, "LEFT_BRACKET", "BACKSLASH", "RIGHT_BRACKET");
            add(ntc, ctn, 96, "GRAVE_ACCENT");
            add(ntc, ctn, 161, "WORLD_1", "WORLD_2");
            add(ntc, ctn, 256, "ESCAPE", "ENTER", "TAB", "BACKSPACE", "INSERT", "DELETE",
                    "RIGHT", "LEFT", "DOWN", "UP", "PAGE_UP", "PAGE_DOWN", "HOME", "END");
            add(ntc, ctn, 280, "CAPS_LOCK", "SCROLL_LOCK", "NUM_LOCK", "PRINT_SCREEN", "PAUSE");
            for (int i = 1; i <= 25; i++) add(ntc, ctn, 289 + i, "F" + i);
            for (int i = 0; i <= 9; i++) add(ntc, ctn, 320 + i, "KP_" + i);
            add(ntc, ctn, 330, "KP_DECIMAL", "KP_DIVIDE", "KP_MULTIPLY", "KP_SUBTRACT", "KP_ADD", "KP_ENTER", "KP_EQUAL");
            add(ntc, ctn, 340, "LEFT_SHIFT", "LEFT_CONTROL", "LEFT_ALT", "LEFT_SUPER",
                    "RIGHT_SHIFT", "RIGHT_CONTROL", "RIGHT_ALT", "RIGHT_SUPER", "MENU");
            ntc.put("#", ntc.get("WORLD_1"));
            ntc.put("LAST", ntc.get("MENU"));

            NAME_TO_CODE = Map.copyOf(ntc);
            CODE_TO_NAME = Map.copyOf(ctn);
        }
    }

    private static void add(Map<String, Integer> names, Map<Integer, String> codes, int first, String... keys) {
        for (int i = 0; i < keys.length; i++) {
            names.put(keys[i], first + i);
            codes.put(first + i, keys[i]);
        }
    }

    /**
     * Resolves a key name string to its GLFW key code.
     *
     * @param name the key name (e.g. "Q", "SPACE", "GLFW_KEY_ENTER"); case-insensitive
     * @return the GLFW key code, or {@link OptionalInt#empty()} if unrecognised
     */
    public static OptionalInt resolve(String name) {
        if (name == null || name.isEmpty()) {
            return OptionalInt.empty();
        }
        String normalised = normalise(name);
        Integer code = Holder.NAME_TO_CODE.get(normalised);
        return code != null ? OptionalInt.of(code) : OptionalInt.empty();
    }

    /**
     * Returns the short key name for a GLFW key code (e.g. 81 &rarr; "Q",
     * 32 &rarr; "SPACE"). Returns the numeric string if the code has no
     * known GLFW_KEY_* constant.
     */
    public static String nameOf(int keyCode) {
        String name = Holder.CODE_TO_NAME.get(keyCode);
        return name != null ? name : Integer.toString(keyCode);
    }

    private static String normalise(String name) {
        String upper = name.toUpperCase(Locale.ROOT);
        if (upper.startsWith(GLFW_KEY_PREFIX)) {
            return upper.substring(GLFW_KEY_PREFIX.length());
        }
        if (upper.startsWith(KEY_PREFIX)) {
            return upper.substring(KEY_PREFIX.length());
        }
        return upper;
    }
}
