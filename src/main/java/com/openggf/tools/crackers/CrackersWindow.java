package com.openggf.tools.crackers;

import com.openggf.control.InputActionMasks;
import com.openggf.control.PlayerInputState;
import com.openggf.desktop.DesktopGlProfile;
import com.openggf.game.crackers.CrackersConsole;
import com.openggf.game.crackers.CrackersGame;
import com.openggf.game.crackers.CrackersGame.Stage;
import com.openggf.graphics.color.DisplayColorExpansion;
import org.lwjgl.glfw.Callbacks;
import org.lwjgl.opengl.GL;

import java.io.IOException;

import static com.openggf.game.competition.NativeMenuRaster.HEIGHT;
import static com.openggf.game.competition.NativeMenuRaster.WIDTH;
import static com.openggf.game.crackers.CrackersGame.*;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL30C.*;

/** Desktop presentation only. The same session and scene run without GLFW in --check. */
final class CrackersWindow {
    private static final long STEP = 1_000_000_000L / 60;
    private final int[] width = new int[1], height = new int[1];
    private final CrackersGame game;
    private final boolean silent;
    private String lastTitle;
    private boolean paused;
    private int request;

    CrackersWindow(CrackersGame game, boolean silent) {
        this.game = game;
        this.silent = silent;
    }

    void run() throws IOException {
        if (!glfwInit()) throw new IllegalStateException("Unable to initialise GLFW");
        long window = 0;
        try {
            glfwDefaultWindowHints();
            window = DesktopGlProfile.createCoreWindow(WIDTH * 3, HEIGHT * 3, "OpenGGF");
            if (window == 0) throw new IllegalStateException("Unable to create the cartridge window");
            glfwMakeContextCurrent(window);
            GL.createCapabilities();
            glfwSwapInterval(1);
            glfwSetWindowSizeLimits(window, WIDTH, HEIGHT, GLFW_DONT_CARE, GLFW_DONT_CARE);
            glfwSetKeyCallback(window, (handle, key, scan, action, mods) -> {
                if (action != GLFW_PRESS) return;
                switch (key) {
                    case GLFW_KEY_ESCAPE -> glfwSetWindowShouldClose(handle, true);
                    case GLFW_KEY_P -> {
                        paused = !paused;
                        title(handle);
                    }
                    case GLFW_KEY_R, GLFW_KEY_TAB, GLFW_KEY_T, GLFW_KEY_HOME -> request = key;
                }
            });
            glfwSetWindowFocusCallback(window, (handle, focused) -> {
                if (!focused) {
                    paused = true;
                    title(handle);
                }
            });
            try (var console = new CrackersConsole(game, silent ? 0 : 100, 60)) {
                loop(window, console);
            }
        } finally {
            if (window != 0) {
                Callbacks.glfwFreeCallbacks(window);
                GL.setCapabilities(null);
                glfwDestroyWindow(window);
            }
            glfwTerminate();
        }
    }

    private void title(long window) {
        String mode = game.following() ? "1P" : "2P";
        String status = paused ? "P to resume" : game.paused() ? "Paused" : "Enter = Start";
        String next = "OpenGGF  /  " + game.location() + "  /  " + mode + "  /  " + status
                + "    Backspace rewind    Home reset    Esc exit";
        if (!next.equals(lastTitle)) glfwSetWindowTitle(window, next);
        lastTitle = next;
    }

    private void loop(long window, CrackersConsole console) throws IOException {
        int framebuffer = glGenFramebuffers();
        int texture = glGenTextures();
        try {
            glBindTexture(GL_TEXTURE_2D, texture);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGB8, WIDTH, HEIGHT, 0, GL_BGRA, GL_UNSIGNED_INT_8_8_8_8_REV, 0L);
            glBindFramebuffer(GL_READ_FRAMEBUFFER, framebuffer);
            glFramebufferTexture2D(GL_READ_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0);
            if (glCheckFramebufferStatus(GL_READ_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException("Cannot display the cartridge texture");
            }
            title(window);
            long next = System.nanoTime();
            boolean draw = true;
            while (!glfwWindowShouldClose(window)) {
                if (request != 0) {
                    Stage stage = game.stage();
                    if (request == GLFW_KEY_TAB) stage = stage == Stage.TECHNO_TOWER
                            ? Stage.SPEED_SLIDER : Stage.TECHNO_TOWER;
                    if (request == GLFW_KEY_HOME) stage = null;
                    console.restart(stage, request == GLFW_KEY_T ? game.following() : !game.following());
                    paused = false;
                    request = 0;
                    title(window);
                    next = System.nanoTime();
                    draw = true;
                }
                long now = System.nanoTime();
                if (paused) {
                    next = now;
                } else {
                    // Bound catch-up after a stall without tying movement to the monitor's refresh.
                    next = Math.max(next, now - 3 * STEP);
                    while (next <= now) {
                        var one = pad(window, GLFW_KEY_UP, GLFW_KEY_DOWN, GLFW_KEY_LEFT, GLFW_KEY_RIGHT,
                                GLFW_KEY_Z, GLFW_KEY_X, GLFW_KEY_C, GLFW_KEY_ENTER);
                        var two = pad(window, GLFW_KEY_W, GLFW_KEY_S, GLFW_KEY_A, GLFW_KEY_D,
                                GLFW_KEY_SPACE, GLFW_KEY_F, GLFW_KEY_G, GLFW_KEY_RIGHT_SHIFT);
                        console.step(one, two, glfwGetKey(window, GLFW_KEY_BACKSPACE) == GLFW_PRESS);
                        title(window);
                        next += STEP;
                        draw = true;
                    }
                }
                if (draw) {
                    glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, WIDTH, HEIGHT, GL_BGRA, GL_UNSIGNED_INT_8_8_8_8_REV,
                            game.pixels(DisplayColorExpansion.FULL));
                    draw = false;
                }
                present(window);
                double delay = paused ? 0.05 : (next - System.nanoTime()) * 1.0e-9;
                if (delay > 0) glfwWaitEventsTimeout(delay);
                else glfwPollEvents();
            }
        } finally {
            glDeleteFramebuffers(framebuffer);
            glDeleteTextures(texture);
        }
    }

    private static PlayerInputState pad(long window, int up, int down, int left, int right,
                                        int a, int b, int c, int start) {
        int directions = (glfwGetKey(window, up) == GLFW_PRESS ? BUTTON_UP : 0)
                | (glfwGetKey(window, down) == GLFW_PRESS ? BUTTON_DOWN : 0)
                | (glfwGetKey(window, left) == GLFW_PRESS ? BUTTON_LEFT : 0)
                | (glfwGetKey(window, right) == GLFW_PRESS ? BUTTON_RIGHT : 0);
        int actions = (glfwGetKey(window, a) == GLFW_PRESS ? InputActionMasks.ACTION_A : 0)
                | (glfwGetKey(window, b) == GLFW_PRESS ? InputActionMasks.ACTION_B : 0)
                | (glfwGetKey(window, c) == GLFW_PRESS ? InputActionMasks.ACTION_C : 0);
        return PlayerInputState.of(directions, 0, actions, 0, glfwGetKey(window, start) == GLFW_PRESS, false);
    }

    private void present(long window) {
        glfwGetFramebufferSize(window, width, height);
        int scale = Math.min(width[0] / WIDTH, height[0] / HEIGHT);
        if (scale <= 0) return;
        int x = (width[0] - WIDTH * scale) / 2, y = (height[0] - HEIGHT * scale) / 2;
        glClear(GL_COLOR_BUFFER_BIT);
        glBlitFramebuffer(0, 0, WIDTH, HEIGHT, x, y + HEIGHT * scale, x + WIDTH * scale, y,
                GL_COLOR_BUFFER_BIT, GL_NEAREST);
        glfwSwapBuffers(window);
    }
}
