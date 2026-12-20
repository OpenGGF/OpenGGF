package com.openggf.mods.scene.host;

import static org.junit.jupiter.api.Assertions.*;

import com.openggf.control.InputHandler;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.ModStateSaveResult;
import com.openggf.mods.code.ModContextTestAccess;
import com.openggf.mods.code.ModFaultBoundary;
import com.openggf.mods.code.OwnedSceneFactory;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import com.openggf.mods.scene.SceneKeys;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** {@code SceneContext.keyCharacter} through a real scene host, with an in-memory key-name source. */
class TestSceneKeyboardLayout {
    @TempDir Path temp;

    /** One open scene whose host reads key names from {@code names} (null: the default host). */
    private final class Visit implements AutoCloseable {
        final ModSceneHost host = new ModSceneHost();
        final InputHandler input = new InputHandler(com.openggf.InputBindingFactory.standaloneSupplier(),
                com.openggf.control.GamepadStateSource.noop(), System::nanoTime);
        final Map<Integer, String> names = new HashMap<>();
        final AtomicInteger reads = new AtomicInteger();
        Consumer<SceneContext> action = ignored -> {};
        SceneContext ctx;

        Visit(boolean platform) {
            this(platform ? null : SceneKeyNames.unavailable(), platform);
        }

        /** {@code port} installs that port; null with {@code platform} installs the in-memory names. */
        Visit(SceneKeyNames port, boolean platform) {
            if (platform) {
                host.installKeyNames(new SceneKeyNames() {
                    @Override public boolean available() { return true; }
                    @Override public String keyName(int key) {
                        reads.incrementAndGet();
                        return names.get(key);
                    }
                });
            } else if (port == null) {
                // Leave the host's own default: what a headless host has.
            } else {
                host.installKeyNames(port);
            }
            var boundary = new ModFaultBoundary(Map.of(), new ModRuntimeFindingStore(),
                    owners -> new ModStateSaveResult.Saved(), owners -> {});
            OwnedSceneFactory factory = ModContextTestAccess.ownedScene("keys", () -> new ModScene() {
                public void enter(SceneContext context) { ctx = context; }
                public void update(SceneContext context) { action.accept(context); }
                public void draw(SceneContext context, SceneCanvas canvas) { }
            }, boundary);
            host.open(factory, new SceneServices(null, null, temp, null, null, () -> {}), 320, 224);
        }

        void layout(String rows) {
            // Four strings: number row, top, home and bottom letter rows, keyed from US positions.
            String[] row = rows.split("\\|");
            put(row[0], SceneKeys.GRAVE_ACCENT, SceneKeys.DIGIT_1, SceneKeys.DIGIT_2, SceneKeys.DIGIT_3,
                    SceneKeys.DIGIT_4, SceneKeys.DIGIT_5, SceneKeys.DIGIT_6, SceneKeys.DIGIT_7, SceneKeys.DIGIT_8,
                    SceneKeys.DIGIT_9, SceneKeys.DIGIT_0, SceneKeys.MINUS, SceneKeys.EQUAL);
            put(row[1], SceneKeys.Q, SceneKeys.W, SceneKeys.E, SceneKeys.R, SceneKeys.T, SceneKeys.Y,
                    SceneKeys.U, SceneKeys.I, SceneKeys.O, SceneKeys.P, SceneKeys.LEFT_BRACKET, SceneKeys.RIGHT_BRACKET);
            put(row[2], SceneKeys.A, SceneKeys.S, SceneKeys.D, SceneKeys.F, SceneKeys.G, SceneKeys.H,
                    SceneKeys.J, SceneKeys.K, SceneKeys.L, SceneKeys.SEMICOLON, SceneKeys.APOSTROPHE);
            put(row[3], SceneKeys.Z, SceneKeys.X, SceneKeys.C, SceneKeys.V, SceneKeys.B, SceneKeys.N,
                    SceneKeys.M, SceneKeys.COMMA, SceneKeys.PERIOD, SceneKeys.SLASH);
        }

        private void put(String chars, int... keys) {
            int[] points = chars.codePoints().toArray();
            for (int i = 0; i < keys.length && i < points.length; i++) {
                names.put(keys[i], new String(Character.toChars(points[i])));
            }
        }

        boolean available;

        int[] tick(int... keys) {
            int[] out = new int[keys.length];
            action = context -> {
                available = context.keyboardLayoutAvailable();
                for (int i = 0; i < keys.length; i++) out[i] = context.keyCharacter(keys[i]);
            };
            host.update(input);
            input.update();
            return out;
        }

        @Override public void close() { host.close(); }
    }

    @Test void headlessHostAndDefaultContextReportNoLayout() {
        try (var visit = new Visit(null, false)) {
            int[] keys = {SceneKeys.A, SceneKeys.Q, SceneKeys.DIGIT_1, SceneKeys.SEMICOLON, SceneKeys.ENTER};
            assertArrayEquals(new int[keys.length], visit.tick(keys));
            assertFalse(visit.available);
        }
        // The explicit unavailable port (hosts without layout-aware key names) behaves the same,
        // however long the scene keeps asking and whatever focus does.
        try (var visit = new Visit(SceneKeyNames.unavailable(), false)) {
            for (int i = 0; i < 2 * SceneKeyboardLayout.REFRESH_TICKS; i++) {
                assertArrayEquals(new int[] {0, 0}, visit.tick(SceneKeys.A, SceneKeys.DIGIT_1));
                assertFalse(visit.available);
            }
            visit.host.windowFocusChanged(true);
            assertArrayEquals(new int[] {0}, visit.tick(SceneKeys.A));
            assertFalse(visit.available);
            assertNull(SceneKeyNames.unavailable().keyName(SceneKeys.A));
        }
        SceneContext bare = new SceneContext() {
            public String ownerModId() { return "x"; }
            public int width() { return 320; }
            public int height() { return 224; }
            public long ticks() { return 0; }
            public boolean buttonDown(int b) { return false; }
            public boolean buttonPressed(int b) { return false; }
            public boolean buttonRepeated(int b) { return false; }
            public com.openggf.control.LogicalInputSnapshot input() { return null; }
            public boolean keyDown(int k) { return false; }
            public boolean keyPressed(int k) { return false; }
            public com.openggf.mods.scene.SceneMouse mouse() { return null; }
            public com.openggf.mods.scene.SceneArt art() { return null; }
            public com.openggf.mods.scene.SceneAudio audio() { return null; }
            public com.openggf.mods.scene.SceneStorage storage() { return null; }
            public void exitToGameTitle() { }
            public void exitToMasterTitle() { }
        };
        assertEquals(0, bare.keyCharacter(SceneKeys.A));
    }

    @Test void azertyQwertzAndCyrillicKeysReportTheirOwnCharacters() {
        try (var visit = new Visit(true)) {
            visit.layout("²&é\"'(-è_çà)=|azertyuiop^$|qsdfghjklmù|wxcvbn,;:!");
            assertArrayEquals(new int[] {'q', 'a', 'z', 'w', 'm', '&', ','},
                    visit.tick(SceneKeys.A, SceneKeys.Q, SceneKeys.W, SceneKeys.Z, SceneKeys.SEMICOLON,
                            SceneKeys.DIGIT_1, SceneKeys.M));
            assertTrue(visit.available);
        }
        try (var visit = new Visit(true)) {
            visit.layout("^1234567890ß´|qwertzuiopü+|asdfghjklöä|yxcvbnm,.-");
            assertArrayEquals(new int[] {'z', 'y', 'ö', 'ß'},
                    visit.tick(SceneKeys.Y, SceneKeys.Z, SceneKeys.SEMICOLON, SceneKeys.MINUS));
        }
        try (var visit = new Visit(true)) {
            visit.layout("ё1234567890-=|йцукенгшщзхъ|фывапролджэ|ячсмитьбю.");
            int[] got = visit.tick(SceneKeys.A, SceneKeys.Q, SceneKeys.SEMICOLON, SceneKeys.DIGIT_5);
            assertArrayEquals(new int[] {'ф', 'й', 'ж', '5'}, got);
            assertEquals(Character.UnicodeScript.CYRILLIC, Character.UnicodeScript.of(got[0]));
        }
    }

    @Test void unnamedMultiCharacterAndOutOfRangeKeysReportZero() {
        try (var visit = new Visit(true)) {
            visit.names.put(SceneKeys.A, "a");
            visit.names.put(SceneKeys.S, "ss");
            visit.names.put(SceneKeys.D, "");
            visit.names.put(SceneKeys.F, " ");
            assertArrayEquals(new int[] {'a', 0, 0, 0, 0, 0, 0},
                    visit.tick(SceneKeys.A, SceneKeys.S, SceneKeys.D, SceneKeys.F, SceneKeys.G, SceneKeys.ENTER, -1));
        }
    }

    @Test void layoutRereadsAreBoundedAndFollowFocusAndLayoutSwitches() {
        try (var visit = new Visit(true)) {
            visit.layout("`1234567890-=|qwertyuiop[]|asdfghjkl;'|zxcvbnm,./");
            assertEquals(0, visit.reads.get(), "nothing is read until a scene asks");
            assertArrayEquals(new int[] {'a'}, visit.tick(SceneKeys.A));
            int perRead = visit.reads.get();
            assertEquals(SceneKeyboardLayout.KEYS.length, perRead, "one read covers every key once");

            visit.layout("²&é\"'(-è_çà)=|azertyuiop^$|qsdfghjklmù|wxcvbn,;:!");
            for (int i = 1; i < SceneKeyboardLayout.REFRESH_TICKS; i++) {
                assertArrayEquals(new int[] {'a', 'q'}, visit.tick(SceneKeys.A, SceneKeys.Q),
                        "the snapshot holds between rereads");
            }
            assertEquals(perRead, visit.reads.get());
            assertArrayEquals(new int[] {'q', 'a'}, visit.tick(SceneKeys.A, SceneKeys.Q),
                    "a switched layout shows up at the next reread");
            assertEquals(2 * perRead, visit.reads.get());

            visit.layout("ё1234567890-=|йцукенгшщзхъ|фывапролджэ|ячсмитьбю.");
            visit.host.windowFocusChanged(true);
            assertArrayEquals(new int[] {'ф'}, visit.tick(SceneKeys.A), "regaining focus rereads at once");
            assertEquals(3 * perRead, visit.reads.get());
        }
    }

    @Test void aPlatformThatNamesNothingStopsPollingUntilFocusReturns() {
        try (var visit = new Visit(true)) {
            for (int i = 0; i < 5 * SceneKeyboardLayout.REFRESH_TICKS; i++) {
                assertArrayEquals(new int[] {0}, visit.tick(SceneKeys.A));
                assertFalse(visit.available, "a platform that names no key is not a readable layout");
            }
            assertEquals(SceneKeyboardLayout.KEYS.length, visit.reads.get());
            visit.names.put(SceneKeys.A, "a");
            visit.host.windowFocusChanged(true);
            assertArrayEquals(new int[] {'a'}, visit.tick(SceneKeys.A));
            assertTrue(visit.available);
        }
    }
}
