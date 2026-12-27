package com.openggf.editor.hud;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.function.IntFunction;

import static com.openggf.platform.Keys.*;

/**
 * Where the keys are that type what the shortcuts show. Key codes are places on a US keyboard, so with
 * another layout a shortcut moves to the key that has its letter on it. A sign that needs Shift or more
 * there keeps its place, or takes a free one, and is shown as what is printed on that key.
 */
final class SpriteStudioKeys {
    /** The keys that shortcuts use, letters first. Digits stay where they are, whatever they type without Shift. */
    private static final int[] SHOWN = {
            GLFW_KEY_A, GLFW_KEY_B, GLFW_KEY_C, GLFW_KEY_D, GLFW_KEY_E, GLFW_KEY_F, GLFW_KEY_G, GLFW_KEY_H, GLFW_KEY_I,
            GLFW_KEY_J, GLFW_KEY_K, GLFW_KEY_L, GLFW_KEY_M, GLFW_KEY_N, GLFW_KEY_O, GLFW_KEY_P, GLFW_KEY_Q, GLFW_KEY_R,
            GLFW_KEY_S, GLFW_KEY_T, GLFW_KEY_U, GLFW_KEY_V, GLFW_KEY_W, GLFW_KEY_X, GLFW_KEY_Y, GLFW_KEY_Z,
            GLFW_KEY_COMMA, GLFW_KEY_PERIOD, GLFW_KEY_MINUS, GLFW_KEY_EQUAL, GLFW_KEY_LEFT_BRACKET, GLFW_KEY_RIGHT_BRACKET, GLFW_KEY_SLASH};
    /** The other places there are to print something. */
    private static final int[] SPARE = {GLFW_KEY_SEMICOLON, GLFW_KEY_APOSTROPHE, GLFW_KEY_BACKSLASH, GLFW_KEY_GRAVE_ACCENT};
    private static final long REFRESH = 500_000_000L;

    private record Place(int code, String print) { }

    private final IntFunction<String> names;
    private String[] read = {};
    private Map<Integer, Place> places = Map.of();
    private long readAt, revision;

    /** {@code names} gives what a key types without Shift in the layout in use, or null when nobody knows. */
    SpriteStudioKeys(IntFunction<String> names) { this.names = names; }

    /** Changes when the layout does. A switch of layout shows within half a second. */
    long revision() {
        long now = System.nanoTime();
        if (read.length != 0 && now - readAt < REFRESH) return revision;
        readAt = now;
        String[] next = new String[SHOWN.length + SPARE.length];
        for (int i = 0; i < next.length; i++) next[i] = names.apply(key(i));
        if (!Arrays.equals(next, read)) { read = next; places = places(next); revision++; }
        return revision;
    }

    /** The key that does what {@code code} does on a US keyboard, or 0 for none. */
    int code(int code) { Place place = places.get(code); return place == null ? code : place.code(); }

    /** What a shortcut such as {@code Ctrl+[} is called with this layout. */
    String shown(int code, String key) {
        Place place = places.get(code);
        return place == null || place.print() == null ? key : key.substring(0, key.length() - 1) + place.print();
    }

    private static int key(int index) { return index < SHOWN.length ? SHOWN[index] : SPARE[index - SHOWN.length]; }

    private static Map<Integer, Place> places(String[] types) {
        var places = new HashMap<Integer, Place>();
        if (Arrays.stream(types).allMatch(java.util.Objects::isNull)) return places;
        boolean[] taken = new boolean[types.length];
        for (int code : SHOWN) for (int i = 0; i < types.length; i++) if (!taken[i] && types(types[i], code)) {
            taken[i] = true;
            places.put(code, new Place(key(i), null));
            break;
        }
        for (int own = 0; own < SHOWN.length; own++) {
            int code = SHOWN[own];
            if (places.containsKey(code)) continue;
            int at = own;
            if (taken[at]) for (at = types.length - 1; at >= 0 && taken[at]; at--) { }
            if (at >= 0) taken[at] = true;
            // Keyboards for other scripts have the Latin letters printed beside their own, and "?" is taken as it is typed.
            boolean latin = code >= GLFW_KEY_A && code <= GLFW_KEY_Z && at == own || code == GLFW_KEY_SLASH;
            places.put(code, new Place(at < 0 ? 0 : key(at), latin || at < 0 || types[at] == null ? null : types[at].toUpperCase(java.util.Locale.ROOT)));
        }
        return places;
    }

    /** Whether a key types what a US key does; the one for a closer view shows "+", which has a key of its own on many keyboards. */
    private static boolean types(String typed, int code) {
        return typed != null && (typed.equalsIgnoreCase(String.valueOf((char) code)) || code == GLFW_KEY_EQUAL && typed.equals("+"));
    }
}
