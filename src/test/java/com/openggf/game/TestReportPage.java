package com.openggf.game;

import com.openggf.Engine;
import com.openggf.i18n.UiMessages;
import com.openggf.game.presentation.TransportHud;
import com.openggf.graphics.*;
import com.openggf.platform.PerformanceReport;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.nio.file.Path;

import static com.openggf.platform.gl.GL.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Isolated
class TestReportPage {
    @Test void shareIsExplicitAndDoesNotStartAnotherMeasurement() {
        var host = mock(PerformanceReport.Host.class);
        when(host.reportSaved()).thenReturn(true);
        var page = new ReportPage(host);
        verify(host, never()).shareReport();
        assertFalse(page.choose());
        verify(host).shareReport();
        page.move(-1);
        assertTrue(page.choose());
        verify(host, never()).openReport();
    }

    @Test void playerCanStartAndCancelFromAdvanced() {
        var host = mock(PerformanceReport.Host.class);
        var device = mock(PerformanceReport.Device.class);
        when(host.openReport()).thenReturn(device);
        try {
            assertTrue(new ReportPage(host).choose());
            assertEquals(30, PerformanceReport.active().remaining());
            assertTrue(new ReportPage(host).choose());
            assertNull(PerformanceReport.active());
            verify(device).close();
            verify(host, never()).shareReport();
        } finally {
            PerformanceReport.cancel();
        }
    }

    @Test void pageAndWindowOnlyPlatesRenderInEveryLanguage() throws Exception {
        String previous = UiMessages.locale().toLanguageTag();
        try {
            for (int width : new int[]{320, 400}) render(width);
        } finally {
            UiMessages.selectLanguage(previous);
        }
    }

    private void render(int width) throws Exception {
        try (var context = PresentationOffscreenTestContext.openConfigured(width * 3, 672,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            var graphics = new GraphicsManager();
            var text = PixelFontTextRenderer.compactMenu();
            var renderer = new TexturedQuadRenderer();
            var font = new MenuPixelFont();
            try {
                graphics.init(Engine.RESOURCES_SHADERS_PIXEL_SHADER_GLSL);
                var projection = OrthoMatrix.ortho2D(0, width, 0, 224);
                graphics.setViewport(0, 0, width * 3, 672);
                graphics.setProjectionMatrixBuffer(projection);
                text.setProjectionMatrix(projection);
                renderer.init();
                renderer.setProjectionMatrix(projection);
                font.init(null, renderer);
                var host = mock(PerformanceReport.Host.class);
                var overflow = new java.util.ArrayList<String>();
                for (var language : UiMessages.languages()) {
                    UiMessages.selectLanguage(language.tag());
                    for (boolean saved : new boolean[]{false, true}) {
                        when(host.reportSaved()).thenReturn(saved);
                        clear(width);
                        var page = new ReportPage(host);
                        font.beginMegaBatch();
                        page.draw(font, width, 12, null);
                        font.endMegaBatch();
                        save(width, saved ? "share" : "page");
                    }
                    for (int seconds : new int[]{12, 0, -1}) {
                        clear(width);
                        var placement = seconds <= 0 ? TransportHud.Placement.NOTICE : TransportHud.Placement.COUNTDOWN;
                        var message = ReportPage.plate(Math.max(0, seconds), seconds < 0);
                        var bounds = TransportHud.bounds(text, width, placement, message);
                        if (text.measureWidth(message.title(), 1) + 21 > bounds.width()) {
                            overflow.add(language.tag() + " " + message.title());
                        }
                        TransportHud.render(text, graphics, width, placement, message);
                        save(width, seconds < 0 ? "failed" : seconds == 0 ? "ready" : "running");
                    }
                }
                assertTrue(overflow.isEmpty(), overflow::toString);
            } finally {
                text.cleanup();
                font.cleanup();
                renderer.cleanup();
                graphics.cleanup();
            }
        }
    }

    private static void clear(int width) {
        glViewport(0, 0, width * 3, 672);
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        glClearColor(.09f, .29f, .46f, 1);
        glClear(GL_COLOR_BUFFER_BIT);
    }

    private static void save(int width, String name) throws Exception {
        assertEquals(GL_NO_ERROR, glGetError());
        String output = System.getProperty("openggf.report.render");
        if (output != null) ScreenshotCapture.captureAndSavePNG(width * 3, 672, Path.of(output, UiMessages.locale().toLanguageTag() + "-" + width + "-" + name + ".png"));
    }
}
