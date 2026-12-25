package com.openggf.game;

import com.openggf.control.InputHandler;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.graphics.PixelFont;
import com.openggf.graphics.TexturedQuadRenderer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TestLegalDisclaimerWidescreenLayout {

    @Test
    void drawForTestingEmitsWideBackdropAndNativeAlignedTextCommands() throws Exception {
        LegalDisclaimerScreen screen = new LegalDisclaimerScreen(new com.openggf.graphics.FadeManager());
        RecordingRenderer renderer = new RecordingRenderer();
        RecordingFont font = new RecordingFont();
        setField(screen, "renderer", renderer);
        setField(screen, "font", font);
        setField(screen, "solidWhiteTextureId", 7);
        setField(screen, "wrappedBodyLines", List.of("BODY"));
        screen.setViewportWidth(400);

        screen.drawForTesting();

        assertEquals(new Quad(7, 0, 0, 400, 224), renderer.quad);
        // The page header (and its scope tag at the window's right edge) spans the window; the body
        // stays inside the centred native 320 page.
        int tagX = 400 - 8 - (MenuChrome.compactWidth("FAN PROJECT") + 10) + 5;
        int continueX = 400 - 8 - MenuChrome.compactWidth("CONTINUE");
        int enterX = continueX - 4 - MenuChrome.keyCapWidth("Enter") + 3;
        assertEquals(List.of(new Text("LEGAL NOTICE", 9, 9), new Text("FAN PROJECT", tagX, 10),
                new Text("BODY", 40 + 22, 41), new Text("ENTER", enterX, MenuChrome.FOOTER_Y + 6),
                new Text("CONTINUE", continueX, MenuChrome.FOOTER_Y + 6)), font.texts);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, LegalDisclaimerState.READING_FRAMES})
    void nextWorksBeforeAndAfterTheWaitAndOnlyTheLastPageShowsContinue(int readingFrames) throws Exception {
        LegalDisclaimerScreen screen = new LegalDisclaimerScreen(new com.openggf.graphics.FadeManager());
        RecordingFont font = new RecordingFont();
        setField(screen, "renderer", new RecordingRenderer());
        setField(screen, "font", font);
        setField(screen, "wrappedBodyLines", Collections.nCopies(20, "BODY"));
        Field state = LegalDisclaimerScreen.class.getDeclaredField("state");
        state.setAccessible(true);
        ((LegalDisclaimerState) state.get(screen)).onFadeInComplete();

        InputHandler input = new InputHandler();
        for (int i = 0; i < readingFrames; i++) {
            screen.update(input);
        }
        screen.drawForTesting();
        assertEquals("NEXT (1/2)", font.texts.getLast().text());

        input.setLogicalOverride(LogicalInputSnapshot.ofPlayers(
                PlayerInputState.of(0, 0, 0, 0, false, true), PlayerInputState.neutral()));
        screen.update(input);
        screen.drawForTesting();
        assertEquals("CONTINUE", font.texts.getLast().text());
    }

    @Test
    void waitingOnTheFirstPageShowsItsNumberThenContinueOnTheLastPage() throws Exception {
        LegalDisclaimerScreen screen = new LegalDisclaimerScreen(new com.openggf.graphics.FadeManager());
        RecordingFont font = new RecordingFont();
        setField(screen, "renderer", new RecordingRenderer());
        setField(screen, "font", font);
        setField(screen, "wrappedBodyLines", Collections.nCopies(20, "BODY"));
        Field state = LegalDisclaimerScreen.class.getDeclaredField("state");
        state.setAccessible(true);
        ((LegalDisclaimerState) state.get(screen)).onFadeInComplete();

        InputHandler input = new InputHandler();
        for (int i = 0; i < LegalDisclaimerState.READING_FRAMES; i++) {
            screen.update(input);
        }
        screen.drawForTesting();
        assertEquals("NEXT (1/2)", font.texts.getLast().text());

        input.setLogicalOverride(LogicalInputSnapshot.ofPlayers(
                PlayerInputState.of(0, 0, 0, 0, false, true), PlayerInputState.neutral()));
        screen.update(input);
        screen.drawForTesting();
        assertEquals("CONTINUE", font.texts.getLast().text());
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private record Quad(int texture, int x, int y, int width, int height) { }
    private record Text(String text, int x, int y) { }

    private static final class RecordingRenderer extends TexturedQuadRenderer {
        private Quad quad;

        @Override
        public void drawTexture(int textureId, float x, float y, float width, float height,
                                float r, float g, float b, float a) {
            quad = new Quad(textureId, (int) x, (int) y, (int) width, (int) height);
        }
    }

    private static final class RecordingFont extends PixelFont {
        private final java.util.ArrayList<Text> texts = new java.util.ArrayList<>();

        @Override
        public int measureWidth(String text) {
            return text.length() * 9;
        }

        @Override
        public int measureWidth(String text, float scale) {
            return Math.round(text.length() * 9 * scale);
        }

        @Override
        public void drawText(String text, float x, float y, float scale,
                             float r, float g, float b, float a) {
            texts.add(new Text(text, Math.round(x), Math.round(y)));
        }

        @Override public void beginMegaBatch() { }
        @Override public void endMegaBatch() { }
    }
}
