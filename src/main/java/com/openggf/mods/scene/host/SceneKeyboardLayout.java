package com.openggf.mods.scene.host;

import com.openggf.mods.scene.SceneKeys;

/**
 * Engine-internal reader behind {@code SceneContext.keyCharacter}: which character each printable
 * key types in the operating system's active keyboard layout, from a host {@link SceneKeyNames}
 * port. Key codes are physical (US) positions, so the A-position key reads {@code q} on AZERTY
 * and {@code ф} on Russian ЙЦУКЕН.
 *
 * <p>The table is a snapshot. It is read lazily on the first lookup of a visit, then at most once
 * every {@link #REFRESH_TICKS} ticks while a scene keeps asking, so a layout switch (Win+Space,
 * Alt+Shift) shows up within half a second. A read that finds no characters at all marks the
 * platform as reporting nothing and stops polling until the window regains focus or another scene
 * opens. Reads happen only on the thread that installed the reader (GLFW's main thread); other
 * threads see the last snapshot. Lookups never allocate.</p>
 */
final class SceneKeyboardLayout {
    /** Ticks between reads of the OS layout while a scene keeps asking. */
    static final int REFRESH_TICKS = 30;

    /** GLFW's two non-US key codes: the ISO key beside left Shift and its JIS/ABNT neighbour. */
    static final int WORLD_1 = 161;
    static final int WORLD_2 = 162;

    /** Every printable key position read: the SceneKeys printable set and GLFW's non-US keys. */
    static final int[] KEYS = {
            SceneKeys.GRAVE_ACCENT,
            SceneKeys.DIGIT_1, SceneKeys.DIGIT_2, SceneKeys.DIGIT_3, SceneKeys.DIGIT_4, SceneKeys.DIGIT_5,
            SceneKeys.DIGIT_6, SceneKeys.DIGIT_7, SceneKeys.DIGIT_8, SceneKeys.DIGIT_9, SceneKeys.DIGIT_0,
            SceneKeys.MINUS, SceneKeys.EQUAL,
            SceneKeys.Q, SceneKeys.W, SceneKeys.E, SceneKeys.R, SceneKeys.T,
            SceneKeys.Y, SceneKeys.U, SceneKeys.I, SceneKeys.O, SceneKeys.P,
            SceneKeys.LEFT_BRACKET, SceneKeys.RIGHT_BRACKET, SceneKeys.BACKSLASH,
            SceneKeys.A, SceneKeys.S, SceneKeys.D, SceneKeys.F, SceneKeys.G,
            SceneKeys.H, SceneKeys.J, SceneKeys.K, SceneKeys.L,
            SceneKeys.SEMICOLON, SceneKeys.APOSTROPHE,
            SceneKeys.Z, SceneKeys.X, SceneKeys.C, SceneKeys.V, SceneKeys.B,
            SceneKeys.N, SceneKeys.M,
            SceneKeys.COMMA, SceneKeys.PERIOD, SceneKeys.SLASH,
            WORLD_1, WORLD_2,
    };

    private final Thread owner = Thread.currentThread();
    private final SceneKeyNames keyNames;
    private final int[] characters = new int[WORLD_2 + 1];
    private boolean stale = true;
    // Until the first read, nothing is known; an unavailable port is silent from the start.
    private boolean silent;
    private long readAt;

    /** Construct on the thread {@code keyNames} must be called from (GLFW's main thread). */
    SceneKeyboardLayout(SceneKeyNames keyNames) {
        this.keyNames = java.util.Objects.requireNonNull(keyNames, "keyNames");
    }

    /**
     * The code point {@code key} types unshifted in the active layout, or 0. {@code tick} is the
     * caller's monotonic tick; a value that goes backwards (a new visit) forces a fresh read.
     */
    int character(int key, long tick) {
        refresh(tick);
        return key >= 0 && key < characters.length ? characters[key] : 0;
    }

    /** True when the last read named at least one key: the host can read the layout. */
    boolean available(long tick) {
        refresh(tick);
        return keyNames.available() && !silent;
    }

    private void refresh(long tick) {
        if (keyNames.available() && Thread.currentThread() == owner && !silent
                && (stale || tick < readAt || tick - readAt >= REFRESH_TICKS)) {
            read(tick);
        }
    }

    /** Forces a fresh read on the next lookup, and resumes polling after a silent read. */
    void invalidate() {
        stale = true;
        silent = false;
    }

    private void read(long tick) {
        stale = false;
        readAt = tick;
        boolean any = false;
        for (int key : KEYS) {
            int character = 0;
            try {
                character = singleCharacter(keyNames.keyName(key));
            } catch (RuntimeException | LinkageError unavailable) {
                // No native GLFW, or a platform error: treat the key as unknown.
            }
            characters[key] = character;
            any |= character != 0;
        }
        silent = !any;
    }

    private static int singleCharacter(String name) {
        if (name == null || name.isEmpty()) return 0;
        int first = name.codePointAt(0);
        if (Character.charCount(first) != name.length()) return 0;
        if (Character.isISOControl(first) || Character.isWhitespace(first)) return 0;
        return first;
    }
}
