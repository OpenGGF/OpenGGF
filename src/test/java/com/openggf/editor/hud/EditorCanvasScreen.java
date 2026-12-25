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
    private static final int LOGICAL_HEIGHT = 224;
    /** The game's own picture: 320 wide, or 400 with {@code -Dopenggf.editor.canvasAspect=WIDE_16_9}. */
    private final int nativeWidth;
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
    private EditorOverlayRenderer overlay;
    private final EditorCanvasRenderPass canvasPass = new EditorCanvasRenderPass();
    private final com.openggf.editor.EditorCanvasCamera canvasCamera = new com.openggf.editor.EditorCanvasCamera();
    private final float[] priorProjection;
    private final int priorProjectionWidth;
    private final int[] priorViewport;
    private final boolean priorBatching;

    private final com.openggf.i18n.UiLocaleState priorLanguage = com.openggf.i18n.UiLocaleState.capture();
    private String language = "";
    private String picture = "";
    /** Texts that had to be shortened, by picture. */
    final java.util.Map<String, java.util.Set<String>> shortened = new java.util.TreeMap<>();

    /** Starts a game on a level; discs come with their own data source and module. */
    interface Start { void into(HeadlessGameBoot boot) throws Exception; }

    EditorCanvasScreen(Path rom, int zone, int act, int width, int height, boolean project, Path output) throws Exception {
        this(boot -> boot.boot(rom, zone, act), zone, act, width, height, project, output);
    }

    EditorCanvasScreen(Start start, int zone, int act, int width, int height, boolean project, Path output) throws Exception {
        this.width = width;
        this.height = height;
        this.output = output;
        // Never the machine's own config.yaml.
        var config = GameServices.configuration();
        config.resetToDefaults();
        config.setConfigValue(SonicConfiguration.DISPLAY_ASPECT, System.getProperty("openggf.editor.canvasAspect", "NATIVE_4_3"));
        config.resolveDisplayAspect();
        nativeWidth = config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS);
        var graphics = GameServices.graphics();
        priorProjectionWidth = graphics.getProjectionWidth();
        priorProjection = graphics.getProjectionMatrixBuffer() == null ? null : graphics.getProjectionMatrixBuffer().clone();
        priorViewport = new int[] {graphics.getViewportX(), graphics.getViewportY(), graphics.getViewportWidth(), graphics.getViewportHeight()};
        priorBatching = graphics.isBatchingEnabled();
        boot = new HeadlessGameBoot(width, height, nativeWidth, LOGICAL_HEIGHT, nativeWidth, LOGICAL_HEIGHT);
        boot.setBootToTitle(true);
        start.into(boot);
        GameServices.level().loadZoneAndAct(zone, act, LevelLoadMode.PREVIEW_CAPTURE);
        GameServices.configuration().setConfigValue(SonicConfiguration.EDITOR_ENABLED, true);
        engine = new Engine(EngineServices.current());
        engine.enterEditorFromCurrentPlayer(null, 640, 480);
        controller = engine.getLevelEditorController();
        if (project) engine.getEditorProjectWorkspace().adoptLoadedLevel(GameServices.module(), controller.currentLevel(), zone, act);
        // The card of the tour would lie over the level, and take the clicks meant for it.
        engine.getEditorProjectWorkspace().tour().pause();
        editor = new EditorInputHandler(controller, () -> SessionManager.getCurrentEditorMode().getCamera(), GameServices::graphics);
        editor.setFrontEnd(new EditorInputHandler.FrontEnd() {
            public boolean update(InputHandler in) { return hud.update(in); }
            public void finishPendingEdits() { hud.finishPendingEdits(); }
            public boolean showStamps() { return hud.showStamps(); }
            public boolean showOverview() { return hud.showOverview(); }
        });
        EditorCommandPalette.forController(controller).setHostActions(() -> { }, () -> { });
        hud.init(new EditorWindowChrome.Host() {
            public LevelEditorController controller() { return controller; }
            public void dispatch(EditorInputHandler.Action action) { editor.handleAction(action); }
            public List<EditorCommandPalette.HostCommand> commands() { return List.of(); }
            public com.openggf.editor.stageplay.StageplayWorkspace stageplay() { return workspace("stageplay"); }
            public com.openggf.editor.route.RouteTapeWorkspace routeTapes() { return workspace("routeTapes"); }
            public com.openggf.editor.sprite.SpriteStudioWorkspace spriteStudio() { return workspace("spriteStudio"); }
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

    /** The engine's own workspaces, which it hands to its window chrome the same way. */
    @SuppressWarnings("unchecked")
    private <T> T workspace(String name) {
        try {
            var field = Engine.class.getDeclaredField(name);
            field.setAccessible(true);
            return (T) field.get(engine);
        } catch (ReflectiveOperationException missing) { throw new IllegalStateException(missing); }
    }

    com.openggf.editor.sprite.SpriteStudioWorkspace studio() { return workspace("spriteStudio"); }

    /** The rest of the pictures in another language, with draft wording from {@code -Dopenggf.survey.drafts} where the catalog has none yet. */
    void speak(String code) throws Exception {
        String drafts = System.getProperty("openggf.survey.drafts", "");
        priorLanguage.restore();
        com.openggf.i18n.DraftTranslations.select(code, drafts.isEmpty() ? null : Path.of(drafts, code + ".json"));
        language = code + "-";
        EditorHudCanvas.shortened = text -> shortened.computeIfAbsent(picture, ignored -> new java.util.TreeSet<>()).add(text);
        tick(2);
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

    /** Follows a point without drawing, as one editor tick would. */
    void moveTo(int x, int y) {
        controller.setWorldCursor(new EditorCursorState(x, y));
        engine.syncEditorState();
        SessionManager.getCurrentEditorMode().getCamera().captureRenderCopy();
    }

    void tick(int frames) {
        for (int i = 0; i < frames; i++) {
            place();
            input.refreshLogicalSnapshot();
            editor.update(input);
            engine.syncEditorState();
            SessionManager.getCurrentEditorMode().getCamera().captureRenderCopy();
            input.update();
            render();
        }
    }

    /** Gives the level its frame, as the engine does before it draws. */
    private int[] place() {
        int[] game = hud.gameViewport(width, height, width, height, nativeWidth, LOGICAL_HEIGHT);
        // Without a window the pointer mapping reads the viewport from the top left.
        if (game != null && game.length == 4)
            GameServices.graphics().setViewport(game[0], height - game[1] - game[3], game[2], game[3]);
        canvasCamera.setFrame(controller, SessionManager.getCurrentEditorMode().getCamera(), hud.canvas());
        return game;
    }

    /** Window pixel under a world point. */
    double[] window(double worldX, double worldY) {
        var camera = SessionManager.getCurrentEditorMode().getCamera();
        int[] game = place();
        var frame = controller.canvasView().frame();
        double unit = (frame == null ? game[2] / (double) nativeWidth : frame.scale()) * controller.canvasView().zoom();
        double left = frame == null ? game[0] : frame.x(), top = frame == null ? height - game[1] - game[3] : frame.y();
        return new double[] {left + (worldX - Short.toUnsignedInt(camera.getX()) + .5) * unit, top + (worldY - camera.getY() + .5) * unit};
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
        renderWorld();
        renderChrome();
    }

    void renderWorld() {
        if (overlay == null) overlay = new EditorOverlayRenderer(controller, GameServices.graphics());
        int[] viewport = place();
        glViewport(0, 0, width, height);
        glDisable(GL_SCISSOR_TEST);
        glClearColor(0, 0, 0, 1);
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        var graphics = GameServices.graphics();
        graphics.setViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
        glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
        graphics.setProjectionWidth(nativeWidth);
        var mode = SessionManager.getCurrentEditorMode();
        var camera = mode.getCamera();
        mode.getLevelManager().processDirtyRegions();
        canvasPass.renderLevel(graphics, mode.getLevelManager(), camera, controller.canvasView(), nativeWidth, LOGICAL_HEIGHT, composed -> {
            if (composed) mode.getLevelManager().drawCinematicWorld(mode.getSpriteManager());
            else mode.getLevelManager().drawWithSpritePriority(mode.getSpriteManager());
            overlay.renderWorldSpaceOverlay();
            graphics.flushWithCamera(camera.getXCopy(), camera.getYCopy(), (short) nativeWidth, (short) LOGICAL_HEIGHT);
        });
        glViewport(0, 0, width, height);
    }

    void renderChrome() { hud.render(width, height, width, height); }

    void capture(String name) throws Exception {
        name = language + name;
        picture = name;
        tick(1);
        picture = "";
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
            EditorHudCanvas.shortened = null;
            priorLanguage.restore();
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
