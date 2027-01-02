package com.openggf.tools.crackers;

import com.openggf.desktop.DesktopGlProfile;
import com.openggf.graphics.color.DisplayColorExpansion;
import org.lwjgl.glfw.Callbacks;
import org.lwjgl.opengl.GL;

import java.io.IOException;

import static com.openggf.game.competition.NativeMenuRaster.HEIGHT;
import static com.openggf.game.competition.NativeMenuRaster.WIDTH;
import static com.openggf.tools.crackers.CrackersPad.*;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL30C.*;

/** Desktop presentation only. The same session and scene run without GLFW in --check. */
final class CrackersWindow {
    private static final long STEP = 1_000_000_000L / 60;
    private final int[] width = new int[1], height = new int[1];
    private CrackersSession session;
    private CrackersScene scene;
    private boolean paused;
    private int request;

    CrackersWindow(CrackersSession session) throws IOException {
        this.session = session;
        scene = new CrackersScene(session);
    }

    void run() throws IOException {
        if (!glfwInit()) throw new IllegalStateException("Unable to initialise GLFW");
        long window = 0;
        try {
            glfwDefaultWindowHints();
            window = DesktopGlProfile.createCoreWindow(WIDTH * 3, HEIGHT * 3, "OpenGGF");
            if (window == 0) throw new IllegalStateException("Unable to create the preview window");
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
                    case GLFW_KEY_R, GLFW_KEY_TAB, GLFW_KEY_T -> request = key;
                }
            });
            glfwSetWindowFocusCallback(window, (handle, focused) -> {
                if (!focused) {
                    paused = true;
                    title(handle);
                }
            });
            loop(window);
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
        String mode = session.following ? "1P" : "2P";
        String status = session.finished() ? session.result.label : paused ? "Paused" : "Arrows + Z";
        glfwSetWindowTitle(window, "OpenGGF  /  Sonic Crackers  /  " + session.stage.title + "  /  "
                + mode + "  /  " + status + "    P pause    R retry    Tab stage    T players");
    }

    private void loop(long window) throws IOException {
        int framebuffer = glGenFramebuffers();
        int texture = glGenTextures();
        try {
            glBindTexture(GL_TEXTURE_2D, texture);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGB8, WIDTH, HEIGHT, 0, GL_BGRA, GL_UNSIGNED_INT_8_8_8_8_REV, 0L);
            glBindFramebuffer(GL_READ_FRAMEBUFFER, framebuffer);
            glFramebufferTexture2D(GL_READ_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0);
            if (glCheckFramebufferStatus(GL_READ_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException("Cannot display the preview texture");
            }
            title(window);
            long next = System.nanoTime();
            boolean draw = true;
            while (!glfwWindowShouldClose(window)) {
                if (request != 0) {
                    var stage = session.stage;
                    if (request == GLFW_KEY_TAB) stage = stage == CrackersStage.TECHNO_TOWER
                            ? CrackersStage.SPEED_SLIDER : CrackersStage.TECHNO_TOWER;
                    boolean follow = request == GLFW_KEY_T ? !session.following : session.following;
                    session = new CrackersSession(session.image, stage, follow);
                    scene = new CrackersScene(session);
                    paused = false;
                    request = 0;
                    title(window);
                    next = System.nanoTime();
                    draw = true;
                }
                long now = System.nanoTime();
                if (paused || session.finished()) {
                    next = now;
                } else {
                    // Bound catch-up after a stall without tying movement to the monitor's refresh.
                    next = Math.max(next, now - 3 * STEP);
                    while (next <= now && !session.finished()) {
                        int one = pad(window, GLFW_KEY_UP, GLFW_KEY_DOWN, GLFW_KEY_LEFT, GLFW_KEY_RIGHT, GLFW_KEY_Z);
                        int two = pad(window, GLFW_KEY_W, GLFW_KEY_S, GLFW_KEY_A, GLFW_KEY_D, GLFW_KEY_SPACE);
                        scene.step(one, two);
                        if (session.finished()) title(window);
                        next += STEP;
                        draw = true;
                    }
                }
                if (draw) {
                    glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, WIDTH, HEIGHT, GL_BGRA, GL_UNSIGNED_INT_8_8_8_8_REV,
                            scene.pixels(DisplayColorExpansion.FULL));
                    draw = false;
                }
                present(window);
                double delay = paused || session.finished() ? 0.05 : (next - System.nanoTime()) * 1.0e-9;
                if (delay > 0) glfwWaitEventsTimeout(delay);
                else glfwPollEvents();
            }
        } finally {
            glDeleteFramebuffers(framebuffer);
            glDeleteTextures(texture);
        }
    }

    private static int pad(long window, int up, int down, int left, int right, int action) {
        return (glfwGetKey(window, up) == GLFW_PRESS ? UP : 0)
                | (glfwGetKey(window, down) == GLFW_PRESS ? DOWN : 0)
                | (glfwGetKey(window, left) == GLFW_PRESS ? LEFT : 0)
                | (glfwGetKey(window, right) == GLFW_PRESS ? RIGHT : 0)
                | (glfwGetKey(window, action) == GLFW_PRESS ? ACTION : 0);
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
