package com.openggf.game;

import com.openggf.control.GamepadStateSource;
import com.openggf.control.InputHandler;
import com.openggf.control.InputHandlerInternalAccess;
import com.openggf.control.TouchControlContext;
import com.openggf.control.TouchControls;
import com.openggf.control.TouchStageControls;
import com.openggf.graphics.MenuPixelFont;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.graphics.PixelFontTextRenderer;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.graphics.TexturedQuadRenderer;
import com.openggf.graphics.TitleScreenArt;
import com.openggf.mods.ui.MenuTheme;
import com.openggf.platform.HostWindow;
import com.openggf.platform.TouchPreferences;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.nio.file.Files;
import java.nio.file.Path;

import static com.openggf.platform.gl.GL.*;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_DOWN;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_LEFT;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT;
import static org.junit.jupiter.api.Assertions.*;

@Isolated
class TestCreditsFlightPixels {
    private final TexturedQuadRenderer quads = new TexturedQuadRenderer();
    private final TitleScreenArt art = new TitleScreenArt();
    private final MenuPixelFont font = new MenuPixelFont();

    @Test void theFlightUsesNativePixelsAndTheTouchFooterOpensTheFullRoster() throws Exception {
        try (var context = PresentationOffscreenTestContext.openConfigured(800, 224,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            quads.init();
            try {
                font.init(null, quads);
                art.initialize();
                glEnable(GL_BLEND);
                glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
                for (int width : new int[]{320, 528, 800}) {
                    glViewport(0, 0, width, 224);
                    quads.setProjectionMatrix(OrthoMatrix.ortho2D(0, width, 0, 224));
                    checkFlight(width);
                    checkReversePass(width);
                    checkTouchReader(width);
                    assertEquals(GL_NO_ERROR, glGetError());
                }
            } finally {
                font.cleanup();
                art.cleanup();
                quads.cleanup();
            }
        }
    }

    private void checkFlight(int width) throws Exception {
        var renderer = new CreditsFlightRenderer();
        var flight = new CreditsFlight(width, new int[]{renderer.widths()[0]});
        var name = flight.names().getFirst();
        for (int i = 0; i < 300 && name.x() > flight.pilot().x() + 14; i++) flight.step(0, false);
        var approaching = draw(renderer, flight);
        export("approach", approaching);
        int x = flight.pilot().x(), y = flight.pilot().y();
        int yellow = count(approaching, 0xffe211, 0, 25, width, 164);
        assertTrue(yellow > 30, "the Super O is gold");
        assertEquals(yellow, count(approaching, 0xffe211, x - 18, y - 16, x + 10, y + 12),
                "one 28 by 28 sprite around the rim");
        assertEquals(0, count(approaching, MenuTheme.GOLD, name.x(), y - 9, name.x() + name.width, y + 10));
        assertArrayEquals(approaching.pixels(), draw(renderer, flight).pixels(), "painting never advances the clock");

        for (int i = 0; i < 4; i++) flight.step(INPUT_RIGHT, i == 0);
        var crossing = draw(renderer, flight);
        export("crossing", crossing);
        int split = name.x() + name.litWidth(), end = name.x() + name.width;
        assertTrue(count(crossing, MenuTheme.GOLD, name.x(), y - 9, split, y + 10) > 10);
        assertEquals(0, count(crossing, MenuTheme.GOLD, split, y - 9, end, y + 10));
        assertTrue(count(crossing, 0xffffff, split, y - 9, end, y + 10) > 10, "the remainder stays white");

        for (int i = 0; i < 20 && flight.showing() < 0; i++) flight.step(INPUT_RIGHT, false);
        assertEquals(0, flight.showing());
        var complete = draw(renderer, flight);
        export("showcase", complete);
        int gold = count(complete, MenuTheme.GOLD, 0, 166, width, 204);
        assertTrue(gold > 40);
        assertEquals(gold, count(complete, MenuTheme.GOLD, width / 2 - 50, 166, width / 2 + 50, 189));
        int halfway = CreditsFlight.SLIDE_TICKS / 2;
        for (int tick = 0; tick < CreditsFlight.SHOW_TICKS + halfway; tick++) flight.step(0, false);
        var slide = draw(renderer, flight);
        assertEquals(gold, count(slide, MenuTheme.GOLD, 0, 166, width / 2, 189), "the name slides to the left");
        assertTrue(count(complete, MenuTheme.TEXT, 0, 186, width, 204) > 30, "role below the name");
        for (int row = 166; row < 204; row++) {
            for (int col = flight.slide(); col < width; col++) {
                int pixel = complete.argb(col, row);
                if (pixel == MenuTheme.GOLD || pixel == MenuTheme.TEXT)
                    assertEquals(pixel, slide.argb(col - flight.slide(), row), "name and role travel together");
            }
        }
        for (int i = halfway; i < CreditsFlight.SLIDE_TICKS - 1; i++) flight.step(0, false);
        var clear = draw(renderer, flight);
        assertEquals(0, count(clear, MenuTheme.GOLD, 0, 166, width, 204));
        assertEquals(0, count(clear, MenuTheme.TEXT, 0, 166, width, 204));
        assertEquals(0, flight.stashed());
        flight.step(0, false);
        assertTrue(flight.hyper());
        var reward = draw(renderer, flight);
        export("hyper", reward);
        int ox = flight.pilot().x();
        assertEquals(0, count(reward, 0xffe211, 0, 25, width, 164));
        assertTrue(count(reward, 0xffffff, ox - 8, y - 8, ox + 8, y + 8) > 30, "white Hyper rim");
        for (int i = 0; i < 2; i++) {
            int echo = ox - ((flight.tick() & 1) == 0 ? 20 : 40);
            assertTrue(count(draw(renderer, flight), 0xffffff, echo - 8, y - 8, echo + 8, y + 8) > 30,
                    "the delayed rim alternates between two and four ticks");
            flight.step(0, false);
        }
    }

    private void checkReversePass(int width) throws Exception {
        var renderer = new CreditsFlightRenderer();
        var flight = new CreditsFlight(width, new int[]{renderer.widths()[0]});
        var name = flight.names().getFirst();
        // Make room on the left for the entire line to be visible.
        for (int i = 0; i < 30; i++) flight.step(INPUT_RIGHT, false);
        for (int i = 0; i < 250 && name.x() + name.width > flight.pilot().x() - 9; i++) flight.step(0, false);
        for (int i = 0; i < 5; i++) flight.step(INPUT_LEFT, i == 0);
        var image = draw(renderer, flight);
        int split = name.x() + name.litStart();
        assertEquals(0, count(image, MenuTheme.GOLD, name.x(), name.y - 9, split, name.y + 10));
        assertTrue(count(image, MenuTheme.GOLD, split, name.y - 9, name.x() + name.width, name.y + 10) > 10,
                "the right end lights first on a leftward pass");
    }

    private void checkTouchReader(int width) throws Exception {
        var input = new InputHandler();
        var screen = new CreditsFlightScreen(width, MasterTitleScreen.AudioSink.NO_OP);
        screen.update(input, null, 0);
        for (int i = 0; i < 180; i++) screen.flight().step(i < 10 ? INPUT_DOWN : 0, false);
        var footer = new TouchMenuFooter();
        InputHandlerInternalAccess.noteTouch(input);
        footer.draw(input, () -> screen.draw(input, art, quads, font));
        var before = ScreenshotCapture.captureFramebuffer(width, 224);
        assertEquals(2, screen.flight().names().size());
        for (var name : screen.flight().names()) {
            assertTrue(count(before, 0xffffff, name.x(), name.y - 9, Math.min(width, name.x() + name.width),
                    name.y + 10) > 30, "both lanes show full-size labels");
        }
        var controls = new TouchControls(GamepadStateSource.noop());
        var context = TouchControlContext.CREDITS;
        controls.context(context);
        var layout = TouchControls.Layout.fit(width * 5, 1120, 0, width * 5, 1120,
                HostWindow.Insets.NONE, 16, context, false, TouchPreferences.DEFAULT);
        var overlay = PixelFontTextRenderer.menu();
        try {
            overlay.setProjectionMatrix(OrthoMatrix.ortho2D(0, width, 0, 224));
            new TouchControlsRenderer().draw(layout, controls.appearance(layout), overlay, context,
                    TouchStageControls.Directions.ALL, .7f);
            var touch = ScreenshotCapture.captureFramebuffer(width, 224);
            export("touch", touch);
            assertNotEquals(before.argb(layout.jump().x(), layout.jump().y()),
                    touch.argb(layout.jump().x(), layout.jump().y()));
            for (int y = 0; y < 224; y++) {
                if (y < TouchControlContext.CREDITS_SHOWCASE_TOP
                        && Math.abs(y - CreditsFlight.UPPER) > 7 && Math.abs(y - CreditsFlight.LOWER) > 7) continue;
                for (int x = 0; x < width; x++) assertEquals(before.argb(x, y), touch.argb(x, y),
                        "resting controls leave both lines, the showcase and the reader clear");
            }
        } finally {
            overlay.cleanup();
        }
        assertTrue(footer.tap(input, width, width - 20, 215), "tap the drawn Read credits button");
        assertFalse(screen.update(input, null, 17_000_000));
        assertTrue(screen.reading());
        footer.draw(input, () -> screen.draw(input, art, quads, font));
        var reader = ScreenshotCapture.captureFramebuffer(width, 224);
        export("reader", reader);
        assertTrue(count(reader, MenuTheme.TEXT, 0, 24, width, 180) > 30, "reader rows are visible");
    }

    private RgbaImage draw(CreditsFlightRenderer renderer, CreditsFlight flight) {
        renderer.draw(flight, null, art, quads, font);
        return ScreenshotCapture.captureFramebuffer(flight.width(), 224);
    }

    private static int count(RgbaImage image, int rgb, int left, int top, int right, int bottom) {
        int count = 0;
        for (int y = top; y < bottom; y++) {
            for (int x = left; x < right; x++) {
                if ((image.argb(x, y) & 0xffffff) == (rgb & 0xffffff)) count++;
            }
        }
        return count;
    }

    private static void export(String name, RgbaImage image) throws Exception {
        String destination = System.getenv("OPENGGF_I18N_UI_SPECIMENS");
        if (destination == null || destination.isBlank()) return;
        Path root = Files.createDirectories(Path.of(destination));
        ScreenshotCapture.savePNG(image, root.resolve("credits-" + name + "-" + image.width() + ".png"));
    }
}
