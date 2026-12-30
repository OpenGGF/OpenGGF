package com.openggf.debug;

import com.openggf.game.MenuChrome;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PixelFontTextRenderer;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.graphics.ShaderProgram;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.lang.reflect.Method;
import java.nio.FloatBuffer;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static com.openggf.platform.gl.GL.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Isolated
class TestPerformancePanelRenderer {

    @Test
    void legendIncludesAudioWhenItRanksBelowSixth() {
        ProfileSnapshot snapshot = snapshot(Map.of(
                "render", 9_000_000L, "update", 8_000_000L,
                "physics", 7_000_000L, "sprites", 6_000_000L,
                "collision", 5_000_000L, "input", 4_000_000L,
                "audio", 1_000_000L));

        List<SectionStats> selected = renderer().legendSections(snapshot);

        assertEquals(List.of("render", "update", "physics", "sprites", "collision", "audio"),
                selected.stream().map(SectionStats::name).toList());
    }

    @Test
    void legendDoesNotDuplicateAudioWhenAlreadyInTopSix() {
        ProfileSnapshot snapshot = snapshot(Map.of(
                "render", 9_000_000L, "audio", 8_000_000L,
                "update", 7_000_000L, "physics", 6_000_000L,
                "sprites", 5_000_000L, "input", 4_000_000L,
                "collision", 3_000_000L));

        List<SectionStats> selected = renderer().legendSections(snapshot);

        assertEquals(List.of("render", "audio", "update", "physics", "sprites", "input"),
                selected.stream().map(SectionStats::name).toList());
    }

    @Test
    void legendKeepsOrdinaryTopSixWhenAudioIsAbsent() {
        ProfileSnapshot snapshot = snapshot(Map.of(
                "render", 9_000_000L, "update", 8_000_000L,
                "physics", 7_000_000L, "sprites", 6_000_000L,
                "collision", 5_000_000L, "input", 4_000_000L,
                "timers", 3_000_000L));

        List<SectionStats> selected = renderer().legendSections(snapshot);

        assertEquals(List.of("render", "update", "physics", "sprites", "collision", "input"),
                selected.stream().map(SectionStats::name).toList());
    }

    private static ProfileSnapshot snapshot(Map<String, Long> rollingSums) {
        ProfileSnapshot snapshot = new ProfileSnapshot();
        snapshot.populate(rollingSums, 1, new float[] { 16.67f }, 0, 1, 16_670_000L);
        return snapshot;
    }

    private static PerformancePanelRenderer renderer() {
        return new PerformancePanelRenderer(320, 224,
                mock(PixelFontTextRenderer.class),
                mock(GraphicsManager.class),
                PerformanceProfiler.getInstance());
    }

    @Test
    void sixTimingRowsAndFullLiveStatsLeaveThePieItsOwnColumn() throws Exception {
        ProfileSnapshot profile = snapshot(Map.of(
                "render.water_setup", 8_000_000L, "render.fbo_compose", 7_000_000L,
                "render.gpu_wait", 6_000_000L, "rewind.capture", 5_000_000L,
                "render.sprites", 4_000_000L, "render.hud", 3_000_000L, "audio", 2_000_000L));
        MemoryStats.Snapshot memory = new MemoryStats.Snapshot();
        memory.topAllocators = profile.getSectionsSortedByTime().stream().limit(5)
                .map(s -> new MemoryStats.SectionAllocation(s.name(), 4096)).toList();
        List<String> live = List.of("pic 120.0 svc 60.0", "blend 60.0 a0.50",
                "int AUTO", "lvl UNSUPPORTED_SCENE");
        try (var context = PresentationOffscreenTestContext.openConfigured(1280, 896,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            var shader = new ShaderProgram("shaders/shader_debug_color.vert", "shaders/shader_debug_color.glsl");
            var graphics = mock(GraphicsManager.class);
            when(graphics.getDebugShaderProgram()).thenReturn(shader);
            var text = PixelFontTextRenderer.menu();
            var panel = new PerformancePanelRenderer(320, 224, text, graphics, PerformanceProfiler.getInstance());
            try {
                glEnable(GL_BLEND);
                glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
                record Viewport(int width, int height, int scale) { }
                for (var viewport : List.of(new Viewport(320, 224, 1), new Viewport(400, 224, 1),
                        new Viewport(640, 448, 1), new Viewport(1280, 896, 2))) {
                    int width = viewport.width(), height = viewport.height(), scale = viewport.scale();
                    glViewport(0, 0, width, height);
                    glClear(GL_COLOR_BUFFER_BIT);
                    panel.updateViewport(width, height);
                    var box = panel.renderStats(profile, memory, live);
                    RgbaImage image = ScreenshotCapture.captureFramebuffer(width, height);
                    assertEquals(GL_NO_ERROR, glGetError());
                    assertTrue(box.x() > MenuChrome.GAMEPLAY_HUD_RIGHT);
                    assertTrue(box.right() * scale < width && box.bottom() * scale < height);
                    assertTrue(box.liveY() + 3 * box.pitch() + 8 < box.bottom());
                    assertTrue(box.nameX() + MenuChrome.compactWidth("render.fbo_compose")
                            < box.right() - MenuChrome.compactWidth("7.00"));
                    assertPieAndLegendAreSeparate(image, box, scale);
                    int x = (box.right() - 3) * scale;
                    int top = box.graphY() * scale;
                    int bottom = (box.graphY() + box.graphHeight() - 1) * scale;
                    int edge = image.argb(box.x() * scale, top);
                    assertEquals(edge, image.argb(x, top));
                    assertEquals(edge, image.argb(x, bottom));
                    assertNotEquals(edge, image.argb(x, top - 1));
                    assertNotEquals(edge, image.argb(x, bottom + scale));
                    assertNotEquals(image.argb(x, top + scale),
                            image.argb(x, top + box.graphHeight() / 2 * scale), "missing midline");
                }
            } finally {
                panel.cleanup();
                text.cleanup();
                shader.cleanup();
            }
        }
    }

    private static void assertPieAndLegendAreSeparate(RgbaImage image, PerformancePanelRenderer.Layout box, int scale) {
        int background = image.argb(box.left() * scale, box.legendY() * scale);
        var slices = new HashSet<Integer>();
        for (int y = box.legendY(); y < box.graphY(); y++) {
            // A continuous strip of bare panel must separate all six rows from the GL plot.
            assertEquals(background, image.argb((box.swatchX() - 2) * scale, y * scale), "chart crossed the gutter at " + y);
            for (int x = box.pieX() - 15; x <= box.pieX() + 15; x++) {
                if (Math.abs(y - box.pieY()) <= 10) slices.add(image.argb(x * scale, y * scale));
            }
        }
        var swatches = new HashSet<Integer>();
        for (int row = 0; row < 6; row++) {
            int color = image.argb((box.swatchX() + 2) * scale, (box.legendY() + row * box.pitch() + 3) * scale);
            assertTrue(slices.contains(color), "missing sector for row " + row);
            swatches.add(color);
        }
        assertEquals(6, swatches.size());
        assertEquals(7, slices.size(), "the unlisted section has its own muted sector");
    }

    @Test
    void memoryRowsIncludeUnitsAndFitTheNativePanel() {
        var sb = new StringBuilder();
        String heap = PerformancePanelRenderer.formatHeapLine(sb, 123, 456, 27);
        String gc = PerformancePanelRenderer.formatGcLine(sb, 12L, 345L, 6.7);
        assertEquals("123/456 MB  27%", heap);
        assertEquals("12 / 345 ms   6.7 MB/s", gc);
        assertTrue(MenuChrome.compactWidth("Heap") + 4 + MenuChrome.compactWidth(heap) <= 180);
        assertTrue(MenuChrome.compactWidth("GC") + 4 + MenuChrome.compactWidth(gc) <= 180);
    }

    @Test
    void appendPieSliceTriangles_emitsTriangleListForSingleBatchedDraw() throws Exception {
        Method append = PerformancePanelRenderer.class.getDeclaredMethod(
                "appendPieSliceTriangles", FloatBuffer.class, int.class, int.class, int.class,
                float.class, float.class, float[].class);
        append.setAccessible(true);
        FloatBuffer buffer = FloatBuffer.allocate(64 * 6);

        int vertices = (int) append.invoke(null, buffer, 100, 80, 16, 90.0f, 20.0f,
                new float[] { 0.2f, 0.6f, 1.0f });

        assertEquals(6, vertices);
        assertEquals(6 * 6, buffer.position());
    }
}
