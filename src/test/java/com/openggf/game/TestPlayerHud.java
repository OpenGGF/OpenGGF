package com.openggf.game;

import com.openggf.GameLoop;
import com.openggf.InputBindingFactory;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.GamepadStateSource;
import com.openggf.control.InputHandler;
import com.openggf.control.TouchControls;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.playback.RecordedInputSnapshots;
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
                assertEquals(0xff000000, picture(loop, text).argb(148, 207), "off by default");
                config.setSessionOverride(DISPLAY_INPUT_VISUALISER, true);
                var before = new LiveRewindInputSource();
                before.appendFrame(input, config);
                var first = picture(loop, text);
                assertEquals(MenuTheme.GOLD, first.argb(148, 207), "right");
                assertEquals(MenuTheme.GOLD, first.argb(163, 206), "A");
                assertEquals(MenuTheme.GOLD, first.argb(171, 205), "B");
                assertEquals(MenuTheme.GOLD, first.argb(171, 198), "Y");
                assertNotEquals(MenuTheme.GOLD, first.argb(163, 200), "X");
                assertNotEquals(MenuTheme.GOLD, first.argb(179, 201), "Z");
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
                assertEquals(MenuTheme.GOLD, picture(loop, text).argb(144, 202), "touch up");
                sampled = polls.get();

                // Held across BK2 rows, with a pending press-only A and a different port two.
                var row = new Bk2FrameInput(2, INPUT_DOWN | INPUT_LEFT, ACTION_C | ACTION_X | ACTION_Z, true,
                        INPUT_UP | INPUT_RIGHT, ACTION_B | ACTION_Y, false, "");
                var replay = RecordedInputSnapshots.fromBk2(row, row, ACTION_A | ACTION_Y);
                input.setLogicalOverride(replay);
                loop.setGameMode(GameMode.SPECIAL_STAGE);
                var frame = picture(loop, text);
                assertEquals(MenuTheme.GOLD, frame.argb(144, 211), "down");
                assertEquals(MenuTheme.GOLD, frame.argb(140, 207), "left");
                assertEquals(MenuTheme.GOLD, frame.argb(179, 204), "C");
                assertEquals(MenuTheme.GOLD, frame.argb(157, 203), "Start");
                assertNotEquals(MenuTheme.GOLD, frame.argb(163, 206), "edge without hold");
                assertNotEquals(MenuTheme.GOLD, frame.argb(144, 202), "port two");
                assertNotEquals(MenuTheme.GOLD, frame.argb(171, 205), "port two");
                assertEquals(MenuTheme.GOLD, frame.argb(163, 200), "X");
                assertNotEquals(MenuTheme.GOLD, frame.argb(171, 198), "Y pressed but only P2 holds it");
                assertEquals(MenuTheme.GOLD, frame.argb(179, 201), "Z");
                assertSame(replay, input.logical());
                assertTrue(input.hasLogicalOverride());
                assertEquals(sampled, polls.get());
                loop.setGameMode(GameMode.TITLE_CARD);
                assertEquals(0xff000000, picture(loop, text).argb(140, 207));
            } finally {
                text.cleanup();
            }
        } finally {
            base.graphics().setProjectionWidth(width);
            EngineServices.configure(base);
        }
    }

    private static RgbaImage picture(GameLoop loop, PixelFontTextRenderer text) {
        glClear(GL_COLOR_BUFFER_BIT);
        loop.renderPlayerHud(text);
        return ScreenshotCapture.captureFramebuffer(320, 224);
    }
}
