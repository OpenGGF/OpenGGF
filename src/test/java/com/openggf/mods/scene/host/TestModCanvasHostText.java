package com.openggf.mods.scene.host;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.opengl.GL11.GL_BLEND;
import static org.lwjgl.opengl.GL11.GL_COLOR_BUFFER_BIT;
import static org.lwjgl.opengl.GL11.GL_NO_ERROR;
import static org.lwjgl.opengl.GL11.glClear;
import static org.lwjgl.opengl.GL11.glClearColor;
import static org.lwjgl.opengl.GL11.glEnable;
import static org.lwjgl.opengl.GL11.glGetError;
import static org.lwjgl.opengl.GL11.glViewport;

import com.openggf.graphics.OrthoMatrix;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.graphics.text.HostText;
import com.openggf.graphics.text.HostTextContext;
import com.openggf.graphics.text.ShapedLine;
import com.openggf.graphics.text.TextFace;
import com.openggf.graphics.text.TextLanguage;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.ui.AtlasFont;
import com.openggf.mods.ui.BitmapFont;
import com.openggf.mods.ui.CompactFont;
import com.openggf.mods.ui.PixelCanvas;
import com.openggf.tools.PresentationOffscreenTestContext;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

/**
 * Mod canvas text through the real scene canvas, scene renderer and fill-only canvas: atlas
 * text is unchanged, and every other script draws shaped host text inside its measured box.
 */
@Isolated
class TestModCanvasHostText {
    private static final int W = 320;
    private static final int H = 224;
    private static final int BACKGROUND = 0x203040;
    private static final String ASCII = "Hello, World! 120 rings: 50% (x2)";
    /** Language, text, and the font family host text must choose for it. */
    private record Sample(String tag, String text, String font) { }
    private static final List<Sample> SAMPLES = List.of(
            new Sample("ja", "ゲームを始める", "fusion-pixel"),
            new Sample("ar", "ابدأ اللعبة الآن", "arabic"),
            new Sample("hi", "खेल शुरू करें", "devanagari"));

    private TextLanguage previous;

    @BeforeEach
    void rememberLanguage() {
        previous = HostTextContext.current();
    }

    @AfterEach
    void restoreLanguage() {
        HostTextContext.activate(previous);
    }

    @Test
    void asciiTextRecordsTheSameAtlasCellsAsBefore() {
        SceneFontAtlas font = SceneFontAtlas.load();
        assertNotNull(font, "pixel-font.png is bundled");
        HostTextContext.activate(TextLanguage.of("ja"));   // the language must not matter here
        RecordingCanvas canvas = new RecordingCanvas(W, H, font);
        canvas.text(ASCII, 7, 30, 0xFFFFCC00);
        List<SceneDrawOp> expected = new ArrayList<>();
        int x = 7;
        for (char c : ASCII.toCharArray()) {
            int[] glyph = font.glyph(c);
            if (glyph != null) {
                expected.add(new SceneDrawOp(font.image(), glyph[0], glyph[1], glyph[0] + 9, glyph[1] + 10,
                        x, 30, x + 9, 40, 0xFFFFCC00, 0, null));
            }
            x += 10;
        }
        assertEquals(expected.size(), canvas.ops().size());
        for (int i = 0; i < expected.size(); i++) {
            SceneDrawOp want = expected.get(i);
            SceneDrawOp got = canvas.ops().get(i);
            assertSame(want.image(), got.image());
            assertArrayEquals(new float[] {want.u0(), want.v0(), want.u1(), want.v1(), want.x0(), want.y0(),
                    want.x1(), want.y1()}, new float[] {got.u0(), got.v0(), got.u1(), got.v1(), got.x0(),
                    got.y0(), got.x1(), got.y1()});
            assertEquals(want.tint(), got.tint());
        }
        assertEquals(ASCII.length() * 10 - 1, canvas.textWidth(ASCII));
        assertEquals(10, canvas.textHeight(ASCII));
        assertTrue(SceneText.atlasCovers(ASCII));
        assertFalse(SceneText.atlasCovers("Énergie"), "accented Latin is outside the atlas");
    }

    @Test
    void sceneCanvasDrawsAsciiPixelIdenticallyAndOtherScriptsInsideTheirMeasuredBox() throws Exception {
        SceneFontAtlas font = SceneFontAtlas.load();
        try (var context = PresentationOffscreenTestContext.openConfigured(W, H,
                PresentationOffscreenTestContext.LegacyProfile.CORE_41)) {
            SceneRenderer renderer = new SceneRenderer();
            renderer.init();
            try {
                // ASCII: canvas.text against the atlas cells drawn by hand.
                RecordingCanvas viaText = new RecordingCanvas(W, H, font);
                viaText.clear(0x203040);
                viaText.text(ASCII, 5, 11, 0xFFFFCC00);
                RgbaImage text = render(renderer, viaText.ops());
                RecordingCanvas viaAtlas = new RecordingCanvas(W, H, font);
                viaAtlas.clear(0x203040);
                int x = 5;
                for (char c : ASCII.toCharArray()) {
                    int[] glyph = font.glyph(c);
                    if (glyph != null) {
                        viaAtlas.drawRegion(font.image(), glyph[0], glyph[1], 9, 10, x, 11, 9, 10,
                                SceneDraw.plain().withTint(0xFFFFCC00));
                    }
                    x += 10;
                }
                RgbaImage atlas = render(renderer, viaAtlas.ops());
                assertArrayEquals(atlas.pixels(), text.pixels(), "ASCII is pixel-identical to the atlas path");

                // Japanese, Arabic and Hindi: shaped by host text, inked inside textWidth x textHeight.
                for (Sample sample : SAMPLES) {
                    HostTextContext.activate(TextLanguage.of(sample.tag()));
                    ShapedLine shaped = HostText.shared().shape(sample.text(), TextFace.LABEL, HostTextContext.current());
                    assertTrue(shaped.complete(), sample.tag() + " has no missing glyphs: " + shaped.missing());
                    assertTrue(shaped.glyphs().stream().anyMatch(g -> g.fontName().contains(sample.font())),
                            sample.tag() + " uses its script font");
                    RecordingCanvas canvas = new RecordingCanvas(W, H, font);
                    canvas.clear(BACKGROUND);
                    int left = 40;
                    int top = 60;
                    canvas.text(sample.text(), left, top, 0xFFFFFFFF);
                    assertEquals(2, canvas.ops().size(), "one cached image per string");
                    int width = canvas.textWidth(sample.text());
                    int height = canvas.textHeight(sample.text());
                    assertTrue(width > 30 && height >= 12, sample.tag() + " box " + width + "x" + height);
                    RgbaImage frame = render(renderer, canvas.ops());
                    int[] ink = ink(frame);
                    assertNotNull(ink, sample.tag() + " draws pixels");
                    String where = sample.tag() + " ink " + java.util.Arrays.toString(ink) + ", box at " + left
                            + "," + top + " size " + width + "x" + height;
                    assertTrue(ink[0] >= left && ink[1] >= top && ink[2] < left + width && ink[3] < top + height,
                            "drawn inside the measured box: " + where);
                    // Tight: outlined ink spans the box but for side bearings and a trailing gap.
                    assertTrue(ink[0] <= left + 3 && ink[2] >= left + width - 4, "width is measured: " + where);
                    int lit = 0;
                    for (int p : frame.pixels()) if ((p & 0xFF) > 200) lit++;
                    assertTrue(lit > 60, sample.tag() + " draws a readable amount of bright fill: " + lit);
                }
                exportSpecimen(renderer, font);
                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                renderer.cleanup();
            }
        }
    }

    @Test
    void fillOnlyCanvasesDrawTheSamePixelsAsTheSceneImage() {
        HostTextContext.activate(TextLanguage.of("hi"));
        String hindi = SAMPLES.get(2).text();
        Raster raster = new Raster(W, H);
        raster.text(hindi, 3, 4, 0xFFFFFFFF);
        SceneText.Layout layout = SceneText.host(hindi);
        assertEquals(layout.width(), raster.textWidth(hindi));
        assertEquals(layout.height(), raster.textHeight(hindi));
        for (int y = 0; y < layout.height(); y++) {
            for (int x = 0; x < layout.width(); x++) {
                assertEquals(layout.image().pixel(x, y), raster.pixel(3 + x, 4 + y), "pixel " + x + "," + y);
            }
        }
        assertEquals(0, raster.inkOutside(3, 4, layout.width(), layout.height()));

        // Atlas text on a fill-only canvas uses the same outlined cells, tinted per channel.
        Raster ascii = new Raster(W, H);
        ascii.text("OK", 0, 0, 0xFF00FF00);
        SceneFontAtlas font = SceneFontAtlas.load();
        int[] cell = font.glyph('O');
        for (int y = 0; y < 10; y++) {
            for (int x = 0; x < 9; x++) {
                int source = font.image().pixel(cell[0] + x, cell[1] + y);
                assertEquals((source >>> 24) == 0 ? 0 : SceneText.tint(source, 0xFF00FF00), ascii.pixel(x, y));
            }
        }
        assertEquals(0, ascii.inkOutside(0, 0, 19, 10));
    }

    @Test
    void shapedStringsAreCachedPerTextAndLanguage() {
        HostTextContext.activate(TextLanguage.of("ar"));
        String arabic = SAMPLES.get(1).text();
        RecordingCanvas first = new RecordingCanvas(W, H, null);
        first.text(arabic, 0, 0, 0xFFFFFFFF);
        RecordingCanvas second = new RecordingCanvas(W, H, null);
        second.text(arabic, 9, 9, 0x80FF0000);
        assertSame(first.ops().getFirst().image(), second.ops().getFirst().image(),
                "a string is rasterized once and keeps its texture across frames");
        HostTextContext.activate(TextLanguage.of("ur"));
        RecordingCanvas urdu = new RecordingCanvas(W, H, null);
        urdu.text(arabic, 0, 0, 0xFFFFFFFF);
        assertNotSame(first.ops().getFirst().image(), urdu.ops().getFirst().image(),
                "a language change shapes again");
    }

    @Test
    void modBitmapFontsReportWhatTheyCannotDraw() {
        AtlasFont atlas = AtlasFont.parse("= A\n#.\n.#\n\n= B\n##\n##\n".getBytes(StandardCharsets.UTF_8), 2);
        assertTrue(atlas.covers("ab BA"));
        assertFalse(atlas.covers("ÄB"));
        assertFalse(atlas.covers("АБ"), "Cyrillic look-alikes are other characters");
        AtlasFont fallback = AtlasFont.parse("= A\n#\n\n= ?\n#\n".getBytes(StandardCharsets.UTF_8), 1,
                AtlasFont.GlyphCase.EXACT_FIRST, '?');
        assertFalse(fallback.covers("AZ"), "the fallback glyph does not count as coverage");
        BitmapFont bitmap = BitmapFont.binary("AB", "1001", 1, 2, 2);
        assertTrue(bitmap.covers("AB A"));
        assertFalse(bitmap.covers("ab"));
        assertTrue(CompactFont.covers("Score 10: ok?"));
        assertFalse(CompactFont.covers("Punktzahl: Größe"));
    }

    private static RgbaImage render(SceneRenderer renderer, List<SceneDrawOp> ops) {
        glViewport(0, 0, W, H);
        glEnable(GL_BLEND);
        glClearColor(0, 0, 0, 1);
        glClear(GL_COLOR_BUFFER_BIT);
        renderer.render(ops, OrthoMatrix.ortho2D(0, W, 0, H), W, H, new int[] {0, 0, W, H});
        return ScreenshotCapture.captureFramebuffer(W, H);
    }

    /** {minX, minY, maxX, maxY} of pixels that differ from the background, or null. */
    private static int[] ink(RgbaImage image) {
        int[] box = null;
        for (int y = 0; y < image.height(); y++) {
            for (int x = 0; x < image.width(); x++) {
                if ((image.argb(x, y) & 0xFFFFFF) == BACKGROUND) continue;
                if (box == null) box = new int[] {x, y, x, y};
                box[0] = Math.min(box[0], x);
                box[1] = Math.min(box[1], y);
                box[2] = Math.max(box[2], x);
                box[3] = Math.max(box[3], y);
            }
        }
        return box;
    }

    /** With OPENGGF_MOD_TEXT_SPECIMENS set, saves every bundled script on one scene canvas. */
    private static void exportSpecimen(SceneRenderer renderer, SceneFontAtlas font) throws Exception {
        String destination = System.getenv("OPENGGF_MOD_TEXT_SPECIMENS");
        if (destination == null || destination.isBlank()) return;
        String[][] lines = {
                {"en", "Start - 3 lives"}, {"de", "Spiel starten: Größe"}, {"pl", "Zacznij grę – łódź"},
                {"ru", "Начать игру"}, {"ja", "ゲームを始める"}, {"zh-Hans", "开始游戏"}, {"zh-Hant", "開始遊戲"},
                {"ko", "게임 시작"}, {"ar", "ابدأ اللعبة الآن"}, {"ur", "کھیل شروع کریں"}, {"hi", "खेल शुरू करें"},
                {"bn", "খেলা শুরু করুন"}, {"th", "เริ่มเกม"}, {"ru", "Score: 120 очков"}};
        RecordingCanvas canvas = new RecordingCanvas(W, H, font);
        canvas.clear(0x203040);
        int x = 6;
        int y = 4;
        for (String[] line : lines) {
            HostTextContext.activate(TextLanguage.of(line[0]));
            if (y + canvas.textHeight(line[1]) > H - 4) {
                x = W / 2 + 4;
                y = 4;
            }
            canvas.text(line[1], x, y, 0xFFFFE060);
            canvas.fill(x + canvas.textWidth(line[1]) + 2, y, 2, canvas.textHeight(line[1]), 0xFF60A0FF);
            y += canvas.textHeight(line[1]) + 2;
        }
        Path root = Path.of(destination);
        Files.createDirectories(root);
        ScreenshotCapture.savePNG(render(renderer, canvas.ops()), root.resolve("mod-canvas-host-text.png"));
    }

    /** A fill-only canvas over pixels, like a mod's own raster or a level overlay. */
    private static final class Raster implements PixelCanvas {
        private final int width;
        private final int height;
        private final int[] pixels;

        Raster(int width, int height) {
            this.width = width;
            this.height = height;
            this.pixels = new int[width * height];
        }

        @Override public int width() { return width; }
        @Override public int height() { return height; }

        @Override
        public void fill(int x, int y, int w, int h, int argb) {
            for (int yy = y; yy < y + h; yy++) {
                for (int xx = x; xx < x + w; xx++) {
                    assertEquals(0, pixels[yy * width + xx], "runs never overlap");
                    pixels[yy * width + xx] = argb;
                }
            }
        }

        int pixel(int x, int y) {
            return pixels[y * width + x];
        }

        int inkOutside(int left, int top, int w, int h) {
            int outside = 0;
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    boolean inside = x >= left && x < left + w && y >= top && y < top + h;
                    if (!inside && pixels[y * width + x] != 0) outside++;
                }
            }
            return outside;
        }
    }
}
