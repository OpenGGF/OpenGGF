package com.openggf.game;

import com.openggf.GameLoop;
import com.openggf.InputBindingFactory;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.GamepadStateSource;
import com.openggf.control.InputHandler;
import com.openggf.control.PlayerInputState;
import com.openggf.control.TouchControls;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.playback.RecordedInputSnapshots;
import com.openggf.game.recording.UserRecordingHudState;
import com.openggf.game.rewind.LiveRewindInputSource;
import com.openggf.game.session.EngineContext;
import com.openggf.game.session.EngineServices;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.graphics.PixelFontTextRenderer;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.mods.ui.MenuTheme;
import com.openggf.platform.HostWindow;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static com.openggf.configuration.SonicConfiguration.*;
import static com.openggf.control.InputActionMasks.*;
import static com.openggf.platform.gl.GL.*;
import static com.openggf.sprites.playable.AbstractPlayableSprite.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

class TestPlayerHud {
    @Test
    void drawingReadsThePublishedPortOneSampleWithoutPollingOrAcknowledgingIt(@TempDir Path dir) {
        var config = SonicConfigurationService.createStandalone(dir);
        config.setConfigValue(P1_A, GLFW_KEY_SPACE);
        config.setConfigValue(CONTROLLER_ENABLED, true);
        config.setConfigValue(CONTROLLER_PLAYER1, "auto");
        var polls = new AtomicInteger();
        var buttons = new boolean[GLFW_GAMEPAD_BUTTON_LAST + 1];
        var touch = new TouchControls(() -> {
            polls.incrementAndGet();
            return List.of(GamepadStateSource.DeviceState.connected(0, "Pad", buttons, 0, 0));
        });
        var input = new InputHandler(InputBindingFactory.supplier(config), touch);
        var base = EngineServices.current();
        int width = base.graphics().getProjectionWidth();
        try (var context = PresentationOffscreenTestContext.openConfigured(320, 224,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            var loop = new GameLoop(new EngineContext(config, base.graphics(), base.audio(), base.roms(),
                    base.profiler(), base.debugOverlay(), base.playbackDebug(), base.romDetection(),
                    base.crossGameFeatures()), input);
            base.graphics().setProjectionWidth(320);
            var text = PixelFontTextRenderer.compactMenu();
            try {
                glViewport(0, 0, 320, 224);
                glClearColor(0, 0, 0, 1);
                text.setProjectionMatrix(OrthoMatrix.ortho2D(0, 320, 0, 224));
                input.refreshLogicalSnapshot();
                input.update();
                input.handleKeyEvent(GLFW_KEY_SPACE, GLFW_PRESS);
                buttons[GLFW_GAMEPAD_BUTTON_DPAD_RIGHT] = true;
                buttons[GLFW_GAMEPAD_BUTTON_RIGHT_THUMB] = true;
                buttons[GLFW_GAMEPAD_BUTTON_A] = true; // physical south maps to Mega Drive B
                input.refreshLogicalSnapshot();
                var live = input.logical();
                int sampled = polls.get();
                assertEquals(0xff000000, picture(loop, text).argb(148, 203), "off by default");
                config.setSessionOverride(DISPLAY_INPUT_VISUALISER, true);
                var before = new LiveRewindInputSource();
                before.appendFrame(input, config);
                var first = picture(loop, text);
                assertEquals(MenuTheme.GOLD, first.argb(148, 203), "right");
                assertTrue(lit(first, 168, 205), "A");
                assertTrue(lit(first, 175, 204), "B");
                assertTrue(lit(first, 175, 196), "Y");
                assertFalse(lit(first, 168, 198), "X");
                assertFalse(lit(first, 181, 198), "Z");
                assertArrayEquals(first.pixels(), picture(loop, text).pixels());
                var after = new LiveRewindInputSource();
                after.appendFrame(input, config);
                assertEquals(before.read(1), after.read(1));
                assertSame(live, input.logical());
                assertTrue(input.isKeyPressed(GLFW_KEY_SPACE), "drawing must not consume an edge");
                assertEquals(sampled, polls.get());

                touch.enabled(true);
                var layout = TouchControls.Layout.fit(1600, 1120, 0, 1600, 1120, HostWindow.Insets.NONE, 16.5, true);
                var pad = layout.pad();
                touch.touch(1, HostWindow.TouchAction.DOWN, layout, pad.x(), pad.y() - pad.radius() / 2, false);
                input.refreshLogicalSnapshot();
                assertEquals(MenuTheme.GOLD, picture(loop, text).argb(143, 198), "touch up");
                sampled = polls.get();

                // Held across BK2 rows, with a pending press-only A and a different port two.
                var row = new Bk2FrameInput(2, INPUT_DOWN | INPUT_LEFT, ACTION_C | ACTION_X | ACTION_Z, true,
                        INPUT_UP | INPUT_RIGHT, ACTION_B | ACTION_Y, false, "");
                var replay = RecordedInputSnapshots.fromBk2(row, row, ACTION_A | ACTION_Y);
                input.setLogicalOverride(replay);
                loop.setGameMode(GameMode.SPECIAL_STAGE);
                var frame = picture(loop, text);
                assertEquals(MenuTheme.GOLD, frame.argb(143, 207), "down");
                assertEquals(MenuTheme.GOLD, frame.argb(138, 203), "left");
                assertTrue(lit(frame, 182, 205), "C");
                assertTrue(lit(frame, 158, 203), "Start");
                assertFalse(lit(frame, 168, 205), "edge without hold");
                assertFalse(lit(frame, 143, 198), "port two");
                assertFalse(lit(frame, 175, 204), "port two");
                assertTrue(lit(frame, 168, 198), "X");
                assertFalse(lit(frame, 175, 196), "Y pressed but only P2 holds it");
                assertTrue(lit(frame, 181, 198), "Z");
                assertSame(replay, input.logical());
                assertTrue(input.hasLogicalOverride());
                assertEquals(sampled, polls.get());
                loop.setGameMode(GameMode.TITLE_CARD);
                assertEquals(0xff000000, picture(loop, text).argb(138, 203));
            } finally {
                text.cleanup();
            }
        } finally {
            base.graphics().setProjectionWidth(width);
            EngineServices.configure(base);
        }
    }

    // At native resolution the letter can cover the centre, and the edge mixes with the well.
    private static boolean lit(RgbaImage frame, int x, int y) {
        for (int j = y - 2; j < y + 2; j++) {
            for (int i = x - 2; i < x + 2; i++) {
                int pixel = frame.argb(i, j);
                if ((pixel >> 16 & 255) > 176 && (pixel >> 8 & 255) > 135 && (pixel & 255) < 105) return true;
            }
        }
        return false;
    }

    @Test
    void wideReplayHasACentredStartAndAContinuousShellAroundTheButtons() {
        var graphics = EngineServices.current().graphics();
        int width = graphics.getProjectionWidth();
        try (var context = PresentationOffscreenTestContext.openConfigured(1600, 896,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            var text = PixelFontTextRenderer.compactMenu();
            try {
                graphics.setProjectionWidth(400);
                glViewport(0, 0, 1600, 896);
                glClearColor(0, 0, 0, 1);
                glClear(GL_COLOR_BUFFER_BIT);
                text.setProjectionMatrix(OrthoMatrix.ortho2D(0, 400, 0, 224));
                var replay = new UserRecordingHudState(true, "PLAYBACK 3/60", "VERIFY clean", 3, false, false);
                var pad = PlayerInputState.of(0, 0, ACTION_XYZ, 0, true, false);
                glDisable(GL_BLEND);
                glBlendFuncSeparate(GL_ONE, GL_ZERO, GL_ZERO, GL_ONE);
                PlayerHud.render(text, graphics, replay, GameMode.LEVEL, false, null, pad);
                assertFalse(glIsEnabled(GL_BLEND));
                assertEquals(GL_ZERO, glGetInteger(GL_BLEND_SRC_ALPHA));
                // Bottom-centred at y=184, above the replay plate. Inspect the real 4x framebuffer.
                var image = ScreenshotCapture.captureFramebufferRegion(672, 160, 256, 144);
                assertEquals(0xff000000, image.argb(0, 0), "transparent corner");
                assertEquals(MenuTheme.GOLD, image.argb(119, 76), "Start");
                int left = shellGap(image, -1, 0), right = shellGap(image, 1, 0);
                int above = shellGap(image, 0, -1), below = shellGap(image, 0, 1);
                assertTrue(Math.min(left, right) >= 6, "Start must clear both wells");
                assertTrue(Math.min(above, below) >= 21, "Start must clear the logo and the lower rim");
                assertEquals(left, right, 1, "horizontal clearance");
                assertEquals(above, below, 1, "vertical clearance");
                int navy = 0xff161e4e;
                assertEquals(navy, image.argb(153, 105), "shell below A");
                assertEquals(navy, image.argb(225, 39), "shell above Z");
            } finally {
                text.cleanup();
            }
        } finally {
            graphics.setProjectionWidth(width);
        }
    }

    // From the middle of Start, count the first continuous strip of navy beyond its recess.
    // Allow for filtering where the shell meets a rounded edge.
    private static int shellGap(RgbaImage image, int dx, int dy) {
        int width = 0;
        for (int i = 1; i <= 40; i++) {
            int rgb = image.argb(119 + dx * i, 76 + dy * i);
            if (Math.abs((rgb >> 16 & 255) - 22) <= 5 && Math.abs((rgb >> 8 & 255) - 30) <= 5
                    && Math.abs((rgb & 255) - 78) <= 5) width++;
            else if (width > 0) break;
        }
        return width;
    }

    private static RgbaImage picture(GameLoop loop, PixelFontTextRenderer text) {
        glClear(GL_COLOR_BUFFER_BIT);
        loop.renderPlayerHud(text);
        return ScreenshotCapture.captureFramebuffer(320, 224);
    }
}
