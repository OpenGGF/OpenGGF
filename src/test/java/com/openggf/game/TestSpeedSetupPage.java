package com.openggf.game;

import com.openggf.Engine;
import com.openggf.graphics.*;
import com.openggf.i18n.UiMessages;
import com.openggf.platform.SpeedSetup;
import com.openggf.platform.SpeedSetup.Step;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.nio.file.Path;

import static com.openggf.platform.gl.GL.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Isolated
class TestSpeedSetupPage {
    private final SpeedSetup setup = mock(SpeedSetup.class);

    private SpeedSetupPage page(Step step) {
        when(setup.step()).thenReturn(step);
        return new SpeedSetupPage(setup);
    }

    @Test void noIsRememberedAndSaysWhereToFindItLater() {
        var page = page(Step.IDLE);
        page.move(1);
        assertFalse(page.choose());
        verify(setup).decline();
        verify(setup, never()).start();
        assertTrue(page.message().contains(UiMessages.text("speed.title")));
        assertTrue(page.message().contains(UiMessages.text("hub.ui.advanced_caps")));
        assertTrue(page.choose());
        verify(setup, times(1)).decline();
    }

    @Test void backOnTheQuestionMeansNo() {
        var page = page(Step.IDLE);
        assertFalse(page.back());
        verify(setup).decline();
        assertTrue(page.back());
    }

    @Test void aFailureSaysNothingChangedAndWhereToTryAgain() {
        for (Step step : new Step[]{Step.NOT_ALLOWED, Step.CANCELLED, Step.BLOCKED, Step.NO_SPACE, Step.FAILED}) {
            var page = page(Step.WORKING);
            assertFalse(page.choose());
            verify(setup, atLeastOnce()).start();
            when(setup.step()).thenReturn(step);
            assertTrue(page.message().contains(UiMessages.text("speed.title")), step.name());
            assertTrue(page.choose(), step.name());
        }
        verify(setup, never()).decline();
    }

    @Test void cancellingLeavesOnlyOnceTheAttemptHasStopped() {
        var page = page(Step.WORKING);
        page.choose();
        doAnswer(call -> { when(setup.step()).thenReturn(Step.CANCELLED); return null; }).when(setup).cancel();
        assertFalse(page.back());
        assertTrue(page.back());
        // Once the system has the package it cannot be stopped, but the player is never held on the page.
        reset(setup);
        page = page(Step.WORKING);
        page.choose();
        assertTrue(page.back());
    }

    @Test void everyStateFitsInEveryLanguage() throws Exception {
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
            var renderer = new TexturedQuadRenderer();
            var font = new MenuPixelFont();
            try {
                graphics.init(Engine.RESOURCES_SHADERS_PIXEL_SHADER_GLSL);
                var projection = OrthoMatrix.ortho2D(0, width, 0, 224);
                graphics.setViewport(0, 0, width * 3, 672);
                graphics.setProjectionMatrixBuffer(projection);
                renderer.init();
                renderer.setProjectionMatrix(projection);
                font.init(null, renderer);
                for (var language : UiMessages.languages()) {
                    UiMessages.selectLanguage(language.tag());
                    for (String state : new String[]{"ask", "no", "WORKING", "NOT_ALLOWED", "BLOCKED", "NO_SPACE"}) {
                        var page = page(Step.IDLE);
                        if (state.equals("no")) page.back();
                        else if (!state.equals("ask")) {
                            page.choose();
                            when(setup.step()).thenReturn(Step.valueOf(state));
                        }
                        glViewport(0, 0, width * 3, 672);
                        glEnable(GL_BLEND);
                        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
                        glClearColor(.09f, .29f, .46f, 1);
                        glClear(GL_COLOR_BUFFER_BIT);
                        font.beginMegaBatch();
                        page.draw(font, width, 12, null);
                        font.endMegaBatch();
                        assertEquals(GL_NO_ERROR, glGetError());
                        assertTrue(page.textTop() >= 26, language.tag() + " " + width + " " + state + " starts at " + page.textTop());
                        String output = System.getProperty("openggf.speed.render");
                        if (output != null) ScreenshotCapture.captureAndSavePNG(width * 3, 672,
                                Path.of(output, language.tag() + "-" + width + "-" + state + ".png"));
                    }
                }
            } finally {
                font.cleanup();
                renderer.cleanup();
                graphics.cleanup();
            }
        }
    }
}
