package com.openggf.editor.hud;

import com.openggf.Engine;
import com.openggf.InputBindingFactory;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.control.GamepadStateSource;
import com.openggf.control.InputHandler;
import com.openggf.control.InputHandlerInternalAccess;
import com.openggf.editor.EditorCommandPalette;
import com.openggf.editor.EditorInputHandler;
import com.openggf.editor.EditorWindowChrome;
import com.openggf.editor.LevelEditorController;
import com.openggf.editor.render.EditorCanvasRenderPass;
import com.openggf.editor.render.EditorOverlayRenderer;
import com.openggf.game.GameServices;
import com.openggf.game.LevelLoadMode;
import com.openggf.game.session.EditorCursorState;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.SessionManager;
import com.openggf.level.LevelManager;
import com.openggf.tools.HeadlessGameBoot;
import org.lwjgl.system.MemoryUtil;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL11.*;

/**
 * The built-in editor on a real ROM level without a window: pointer, key and pad events go through
 * {@link EditorInputHandler} and {@link EditorHudRuntime} exactly as the engine sends them, and
 * {@link #capture} saves the composed frame. Purpose: look at an editor gesture while it is held.
 * Origin: creator studio canvas work, 2026-12-24. One boot per JVM ({@code -DreuseForks=false}).
 */
final class EditorCanvasScreen implements AutoCloseable {
    static final int LOGICAL_WIDTH = 320, LOGICAL_HEIGHT = 224;
    private int width, height;
    private final Path output;
    private final HeadlessGameBoot boot;
    final Engine engine;
    final LevelEditorController controller;
    final EditorInputHandler editor;
    final EditorHudRuntime hud = new EditorHudRuntime();
    final InputHandler input;
    final boolean[] buttons = new boolean[15];
    final float[] axes = {0, 0, 0, 0, -1, -1};
    private boolean pad;
    private final EditorCanvasRenderPass canvasPass = new EditorCanvasRenderPass();
    private final float[] priorProjection;
    private final int priorProjectionWidth;
    private final int[] priorViewport;
    private final boolean priorBatching;

    /** Starts a game on a level; discs come with their own data source and module. */
    interface Start { void into(HeadlessGameBoot boot) throws Exception; }

    EditorCanvasScreen(Path rom, int zone, int act, int width, int height, boolean project, Path output) throws Exception {
        this(boot -> boot.boot(rom, zone, act), zone, act, width, height, project, output);
    }

    EditorCanvasScreen(Start start, int zone, int act, int width, int height, boolean project, Path output) throws Exception {
        this.width = width;
        this.height = height;
        this.output = output;
        var graphics = GameServices.graphics();
        priorProjectionWidth = graphics.getProjectionWidth();
        priorProjection = graphics.getProjectionMatrixBuffer() == null ? null : graphics.getProjectionMatrixBuffer().clone();
        priorViewport = new int[] {graphics.getViewportX(), graphics.getViewportY(), graphics.getViewportWidth(), graphics.getViewportHeight()};
        priorBatching = graphics.isBatchingEnabled();
        boot = new HeadlessGameBoot(width, height, LOGICAL_WIDTH, LOGICAL_HEIGHT, LOGICAL_WIDTH, LOGICAL_HEIGHT);
        boot.setBootToTitle(true);
        start.into(boot);
        GameServices.level().loadZoneAndAct(zone, act, LevelLoadMode.PREVIEW_CAPTURE);
        GameServices.configuration().setConfigValue(SonicConfiguration.EDITOR_ENABLED, true);
        engine = new Engine(EngineServices.current());
        engine.enterEditorFromCurrentPlayer(null, 640, 480);
        controller = engine.getLevelEditorController();
        if (project) engine.getEditorProjectWorkspace().adoptLoadedLevel(GameServices.module(), controller.currentLevel(), zone, act);
        editor = new EditorInputHandler(controller, () -> SessionManager.getCurrentEditorMode().getCamera(), GameServices::graphics);
        editor.setFrontEnd(new EditorInputHandler.FrontEnd() {
            public boolean update(InputHandler in) { return hud.update(in); }
            public void finishPendingEdits() { hud.finishPendingEdits(); }
            public boolean showStamps() { return hud.showStamps(); }
        });
        EditorCommandPalette.forController(controller).setHostActions(() -> { }, () -> { });
        hud.init(new EditorWindowChrome.Host() {
            public LevelEditorController controller() { return controller; }
            public void dispatch(EditorInputHandler.Action action) { editor.handleAction(action); }
            public List<EditorCommandPalette.HostCommand> commands() { return List.of(); }
        }, 1);
        assertTrue(hud.isAvailable());
        hud.setActive(true);
        GamepadStateSource source = () -> pad
                ? List.of(GamepadStateSource.DeviceState.connected(0, "Xbox Controller", buttons, axes)) : List.of();
        input = new InputHandler(InputBindingFactory.standaloneSupplier(), source);
        InputHandlerInternalAccess.suppressGamepad(input, true);
        var editorGraphics = GameServices.graphics();
        editorGraphics.setProjectionMatrixBuffer(null);
        editorGraphics.bindRuntimeManagedReferences(SessionManager.getCurrentEditorMode().getCamera(), editorGraphics.getFadeManager());
    }

    /** Same editor in a smaller window; the offscreen surface keeps the size it was booted with. */
    void resize(int newWidth, int newHeight) {
        width = newWidth;
        height = newHeight;
        tick(2);
    }

    /** Centres the view on a world point. */
    void lookAt(int x, int y) {
        controller.setWorldCursor(new EditorCursorState(x, y));
        tick(2);
    }

    void tick(int frames) {
        for (int i = 0; i < frames; i++) {
            int[] game = hud.gameViewport(width, height, width, height, LOGICAL_WIDTH, LOGICAL_HEIGHT);
            // Without a window the pointer mapping reads the viewport from the top left.
            if (game != null && game.length == 4)
                GameServices.graphics().setViewport(game[0], height - game[1] - game[3], game[2], game[3]);
            input.refreshLogicalSnapshot();
            editor.update(input);
            engine.syncEditorState();
            SessionManager.getCurrentEditorMode().getCamera().captureRenderCopy();
            input.update();
            render();
        }
    }

    /** Window pixel under a world point. */
    double[] window(double worldX, double worldY) {
        var camera = SessionManager.getCurrentEditorMode().getCamera();
        int[] game = hud.gameViewport(width, height, width, height, LOGICAL_WIDTH, LOGICAL_HEIGHT);
        double unit = game[2] / (double) LOGICAL_WIDTH * controller.canvasView().zoom();
        return new double[] {game[0] + (worldX - Short.toUnsignedInt(camera.getX()) + .5) * unit,
                height - game[1] - game[3] + (worldY - camera.getY() + .5) * unit};
    }

    void pointAt(double worldX, double worldY) {
        double[] at = window(worldX, worldY);
        input.handleMouseMove(at[0], at[1]);
        tick(1);
    }

    void pointWindow(double x, double y) { input.handleMouseMove(x, y); tick(1); }
    void mouseDown(int button) { input.handleMouseButton(button, GLFW_PRESS); tick(1); }
    void mouseUp(int button) { input.handleMouseButton(button, GLFW_RELEASE); tick(1); }
    void click(double worldX, double worldY) { pointAt(worldX, worldY); mouseDown(0); mouseUp(0); }
    void keyDown(int key) { input.handleKeyEvent(key, GLFW_PRESS); tick(1); }
    void keyUp(int key) { input.handleKeyEvent(key, GLFW_RELEASE); tick(1); }
    void key(int key) { keyDown(key); keyUp(key); }
    void chord(int modifier, int key) { keyDown(modifier); key(key); keyUp(modifier); }
    void padConnected(boolean connected) {
        pad = connected;
        tick(1);
    }
    void padDown(int button) { buttons[button] = true; tick(1); }
    void padUp(int button) { buttons[button] = false; tick(1); }
    void padPress(int button) { padDown(button); padUp(button); }

    private void render() {
        int[] viewport = hud.gameViewport(width, height, width, height, LOGICAL_WIDTH, LOGICAL_HEIGHT);
        glViewport(0, 0, width, height);
        glDisable(GL_SCISSOR_TEST);
        glClearColor(0, 0, 0, 1);
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        var graphics = GameServices.graphics();
        graphics.setViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
        glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
        graphics.setProjectionWidth(LOGICAL_WIDTH);
        var mode = SessionManager.getCurrentEditorMode();
        var camera = mode.getCamera();
        canvasPass.renderWorld(graphics, mode.getLevelManager(), camera, controller.canvasView().zoom(), LOGICAL_WIDTH, LOGICAL_HEIGHT, () -> {
            // Same choice as Engine.drawEditor: the zoomed-out view is composed from native tiles.
            if (controller.canvasView().zoom() < 1) mode.getLevelManager().drawCinematicWorld(mode.getSpriteManager());
            else mode.getLevelManager().drawWithRenderOptions(null,
                    new LevelManager.LevelRenderOptions(false, false, false, false, false, false, false));
            new EditorOverlayRenderer(controller, graphics).renderWorldSpaceOverlay();
            graphics.flushWithCamera(camera.getXCopy(), camera.getYCopy(), (short) LOGICAL_WIDTH, (short) LOGICAL_HEIGHT);
        });
        glViewport(0, 0, width, height);
        hud.render(width, height, width, height);
    }

    void capture(String name) throws Exception {
        tick(1);
        glFinish();
        var pixels = MemoryUtil.memAlloc(width * height * 4);
        try {
            glPixelStorei(GL_PACK_ALIGNMENT, 1);
            glReadPixels(0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
            assertEquals(GL_NO_ERROR, glGetError(), "frame readback");
            var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
                int at = ((height - 1 - y) * width + x) * 4;
                image.setRGB(x, y, (pixels.get(at) & 255) << 16 | (pixels.get(at + 1) & 255) << 8 | pixels.get(at + 2) & 255);
            }
            Files.createDirectories(output);
            assertTrue(ImageIO.write(image, "png", output.resolve(name + ".png").toFile()));
        } finally { MemoryUtil.memFree(pixels); }
    }

    @Override
    public void close() throws Exception {
        try { hud.close(); canvasPass.close(); }
        finally {
            Engine.clearGlobalInstance();
            var graphics = GameServices.graphics();
            graphics.setProjectionWidth(priorProjectionWidth);
            graphics.setProjectionMatrixBuffer(priorProjection);
            graphics.setViewport(priorViewport[0], priorViewport[1], priorViewport[2], priorViewport[3]);
            graphics.setBatchingEnabled(priorBatching);
            boot.close();
        }
    }
}
