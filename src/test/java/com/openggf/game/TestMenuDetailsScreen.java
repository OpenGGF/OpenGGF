package com.openggf.game;

import com.openggf.control.InputHandler;
import com.openggf.graphics.MenuPixelFont;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.graphics.PixelFont;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.graphics.TexturedQuadRenderer;
import com.openggf.platform.gl.GL;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

class TestMenuDetailsScreen {
    @Test void sharedHelpUsesThePageHeaderAndKeyCapFooterAndAWorkingBackButton() {
        var screen=new MenuDetailsScreen("Audio cue","A readable explanation.");
        var draws=new ArrayList<String>();var titleScale=new float[1];
        screen.render(new PixelFont(){@Override public void drawText(String text,int x,int y,float scale,float r,float g,float b,float a){
            draws.add(text);if(text.equals("AUDIO CUE"))titleScale[0]=scale;
        }},320);
        assertEquals(1f,titleScale[0],"Details share the gold page header used by every menu page");
        assertTrue(draws.contains("Back"));
        assertTrue(draws.containsAll(java.util.List.of("ENTER","CHOOSE","ESC","BACK")),"Footer hints are key caps with labels");
        assertTrue(draws.stream().noneMatch(t->t.equals("DETAILS")||t.contains("Lines 1-")));
        var input=new InputHandler();input.handleKeyEvent(GLFW_KEY_ENTER,GLFW_PRESS);input.refreshLogicalSnapshot();
        assertTrue(screen.update(input),"Enter activates the primary Back button");
    }
    @Test void longDetailsRemainScrollableAndTheFullWidthButtonsStayVisible() {
        var screen=new MenuDetailsScreen("Long help",java.util.stream.IntStream.range(0,40)
                .mapToObj(i->"Line "+i).collect(java.util.stream.Collectors.joining("\n")));
        var draws=new ArrayList<String>();
        var font=new PixelFont(){@Override public void drawText(String t,int x,int y,float scale,float r,float g,float b,float a){draws.add(t);}};
        screen.render(font,320);assertTrue(draws.contains("Line 0"));assertFalse(draws.contains("Line 39"));assertTrue(draws.contains("Back"));
        for(int i=0;i<8;i++) {var input=new InputHandler();input.handleKeyEvent(GLFW_KEY_RIGHT,GLFW_PRESS);input.refreshLogicalSnapshot();screen.update(input);}
        draws.clear();screen.render(font,320);assertTrue(draws.contains("Line 39"));assertTrue(draws.contains("Back"));
        assertEquals("Unsupported [U+1F600]",MenuDetailsScreen.readable("Unsupported 😀"));
    }

    @Test
    void scrollingReplacesTheRetainedHelpText() throws Exception {
        try (var context = PresentationOffscreenTestContext.openConfigured(320, 224,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            var renderer = new TexturedQuadRenderer();
            var font = new MenuPixelFont();
            try {
                renderer.init();
                font.init("pixel-font.png", renderer);
                GL.glViewport(0, 0, 320, 224);
                GL.glEnable(GL.GL_BLEND);
                GL.glBlendFunc(GL.GL_SRC_ALPHA, GL.GL_ONE_MINUS_SRC_ALPHA);
                renderer.setProjectionMatrix(OrthoMatrix.ortho2D(0, 320, 0, 224));
                String text = "First line\n" + "More information\n".repeat(30);
                var screen = new MenuDetailsScreen("Help", text);
                var first = drawBody(screen, font);
                var input = new InputHandler();
                input.handleKeyEvent(GLFW_KEY_RIGHT, GLFW_PRESS);
                input.refreshLogicalSnapshot();
                screen.update(input);
                var scrolled = drawBody(screen, font);
                assertFalse(java.util.Arrays.equals(first, scrolled), "the old first line must scroll away");
                var fresh = new MenuDetailsScreen("Help", text);
                fresh.update(input);
                assertArrayEquals(drawBody(fresh, font), scrolled);
            } finally {
                font.cleanup();
                renderer.cleanup();
            }
        }
    }

    private static int[] drawBody(MenuDetailsScreen screen, MenuPixelFont font) {
        font.beginMegaBatch();
        screen.render(font, 320);
        font.endMegaBatch();
        // Exclude the animated button and footer, header and scrollbar.
        int[] pixels = ScreenshotCapture.captureFramebuffer(320, 224).pixels();
        int[] firstLine = new int[180 * 10];
        for (int y = 0; y < 10; y++) {
            System.arraycopy(pixels, (35 + y) * 320 + 12, firstLine, y * 180, 180);
        }
        return firstLine;
    }
}
