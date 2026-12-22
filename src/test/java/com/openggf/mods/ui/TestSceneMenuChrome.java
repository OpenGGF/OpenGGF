package com.openggf.mods.ui;

import com.openggf.graphics.text.HostTextContext;
import com.openggf.graphics.text.TextLanguage;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.host.SceneText;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestSceneMenuChrome {
    @Test void creatorAndHostShareColourRolesAndPageDimensions() {
        assertEquals(MenuTheme.HEADER_H, com.openggf.game.MenuChrome.HEADER_H);
        assertEquals(MenuTheme.FOOTER_Y, com.openggf.game.MenuChrome.FOOTER_Y);
        assertRgb(MenuTheme.GOLD, com.openggf.game.MenuChrome.GOLD);
        assertRgb(MenuTheme.HEAD, com.openggf.game.MenuChrome.HEAD);
        assertRgb(MenuTheme.TEXT, com.openggf.game.MenuChrome.TEXT);
    }

    @Test void pageAndFooterUseTheActualWidescreenCanvas() {
        for (int width : new int[] {320, 400}) {
            SceneCanvas canvas = mock(SceneCanvas.class);
            when(canvas.width()).thenReturn(width);
            when(canvas.height()).thenReturn(224);
            when(canvas.textWidth(anyString())).thenAnswer(call -> NameFont.width(call.getArgument(0)));
            SceneMenuChrome.page(canvas, "Act practice");
            verify(canvas).fill(0, 0, width, MenuTheme.HEADER_H, MenuTheme.HEAD);
            var hints = List.of(SceneMenuChrome.hint("ENTER", "Play"), SceneMenuChrome.hint("ESC", "Back"));
            SceneMenuChrome.footer(canvas, hints);
            verify(canvas).fill(0, MenuTheme.FOOTER_Y, width, 19, MenuTheme.INK);
            int capX = width - MenuTheme.MARGIN - SceneMenuChrome.hintsWidth(hints);
            assertTrue(capX >= MenuTheme.MARGIN);
            verify(canvas).fill(capX, MenuTheme.FOOTER_Y + 4,
                    SceneMenuChrome.capWidth("ENTER"), 10, MenuTheme.CAP_FACE);
        }
    }

    @Test void footerAndParagraphsHaveLettersForEveryLanguage() {
        TextLanguage before = HostTextContext.current();
        try {
            for (String[] sample : new String[][] {
                    {"en", "Back", "Hold the button to fire. Let go to cool down."},
                    {"de", "Zurück", "Zum Feuern gedrückt halten. Loslassen zum Abkühlen."},
                    {"ru", "Назад", "Удерживайте кнопку для огня. Отпустите для охлаждения."},
                    {"ja", "戻る", "ボタンを押し続けると発射します。放すと冷えます。"},
                    {"ar", "رجوع", "استمر بالضغط على الزر لإطلاق النار ثم اتركه ليبرد."},
                    {"hi", "वापस", "फ़ायर के लिए बटन दबाए रखें। ठंडा करने के लिए छोड़ें।"},
                    {"th", "กลับ", "กดปุ่มค้างเพื่อยิง ปล่อยปุ่มเพื่อให้เย็นลง"}}) {
                HostTextContext.activate(TextLanguage.of(sample[0]));
                boolean shaped = List.of("ar", "hi", "th").contains(sample[0]);
                Letters footer = new Letters(MenuTheme.FOOTER_Y, 224, 320);
                var hints = List.of(SceneMenuChrome.hint("ESC", sample[1]));
                SceneMenuChrome.footer(footer, hints);
                assertTrue(footer.pixels > 0, sample[0]);
                assertEquals(shaped ? List.of(sample[1]) : List.of(), footer.shaped, "Only scripts that join or stack need the host");
                if (shaped) assertEquals(SceneMenuChrome.capWidth("ESC") + 4 + SceneText.width(sample[1]),
                        SceneMenuChrome.hintsWidth(hints), "The width comes from the face that draws the label");

                Letters page = new Letters(0, 224, 130);
                int end = SceneMenuChrome.paragraph(page, sample[2], 0, 0, 130, MenuTheme.TEXT);
                assertTrue(end >= 2 * NameFont.LINE_HEIGHT, sample[0] + " wraps");
                assertEquals(shaped, !page.shaped.isEmpty(), sample[0]);
                String drawn = String.join("", page.shaped).replaceAll("[ \\p{Cf}]", "");
                if (shaped) assertEquals(sample[2].replace(" ", ""), drawn, "Wrapping loses no text");
            }
            assertTrue(SceneMenuChrome.hintsWidth(List.of(SceneMenuChrome.hint("ESC", "Retour")))
                    < SceneMenuChrome.hintsWidth(List.of(SceneMenuChrome.hint("ESC", "Retournez"))));
        } finally {
            HostTextContext.activate(before);
        }
    }

    /** Checks that light letters stay inside a band, and keeps the texts the host was asked to letter. */
    private static final class Letters implements PixelCanvas {
        private final int top;
        private final int bottom;
        private final int right;
        private final List<String> shaped = new ArrayList<>();
        private int pixels;

        Letters(int top, int bottom, int right) {
            this.top = top;
            this.bottom = bottom;
            this.right = right;
        }

        @Override public int width() { return 320; }
        @Override public int height() { return 224; }
        @Override public void fill(int x, int y, int w, int h, int argb) {
            if (argb != MenuTheme.TEXT) return;
            pixels += w * h;
            assertTrue(x >= 0 && x + w <= right && y >= top && y + h <= bottom, x + "," + y + " " + w + "x" + h);
        }
        @Override public void text(String text, int x, int y, int argb) {
            shaped.add(text);
            PixelCanvas.super.text(text, x, y, argb);
        }
    }

    private static void assertRgb(int colour, float[] host) {
        assertEquals(colour >>> 16 & 255, Math.round(host[0] * 255));
        assertEquals(colour >>> 8 & 255, Math.round(host[1] * 255));
        assertEquals(colour & 255, Math.round(host[2] * 255));
    }
}
