package com.openggf.mods.ui;

import com.openggf.graphics.GLCommand;
import com.openggf.graphics.GraphicsManager;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.util.Objects;

/** Queues screen-space rectangles in painter order without changing the level camera. Use during drawing. */
@com.openggf.game.ModApi
public final class LevelOverlayCanvas implements PixelCanvas {
    // Resolve the engine-only entry point once. Neither public Mod API type exposes
    // the mutable batch or the host's command list.
    private static final MethodHandle QUEUE_RECT;
    static {
        try {
            var method = GLCommand.class.getDeclaredMethod("queueScreenRect", GraphicsManager.class,
                    int.class, int.class, int.class, int.class, int.class, int.class);
            method.setAccessible(true);
            QUEUE_RECT = MethodHandles.lookup().unreflect(method);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private final GraphicsManager graphics;
    private final int width;
    private final int height;
    private final int worldX;
    private final int worldY;
    private final int clipLeft, clipRight;
    public LevelOverlayCanvas(GraphicsManager graphics, int width, int height) {
        this(graphics, width, height, 0, 0);
    }
    private LevelOverlayCanvas(GraphicsManager graphics, int width, int height, int worldX, int worldY) {
        this(graphics, width, height, worldX, worldY, 0, width);
    }
    LevelOverlayCanvas(GraphicsManager graphics, int width, int height, int worldX, int worldY,
                       int clipLeft, int clipRight) {
        this.graphics = Objects.requireNonNull(graphics, "graphics");
        if (width <= 0 || height <= 0 || width > 4096 || height > 4096)
            throw new IllegalArgumentException("Invalid logical viewport");
        this.width = width; this.height = height;
        this.worldX = worldX; this.worldY = worldY;
        this.clipLeft = clipLeft; this.clipRight = clipRight;
    }
    /**
     * A canvas over the whole drawn level picture of the level camera bound to {@code graphics}.
     * In NATIVE widescreen draw mode the picture is wider than the camera's 320-pixel gameplay
     * window, so this canvas includes the margins drawn beside it; {@link #worldX()} and {@link #worldY()} name the world pixel at its top-left,
     * including camera shake. Subtract them from world positions to draw world-anchored pictures.
     */
    public static LevelOverlayCanvas levelPicture(GraphicsManager graphics) {
        var frame = com.openggf.graphics.LevelPictureAccess.frame(graphics);
        return new LevelOverlayCanvas(graphics, frame.width(), frame.height(), frame.worldX(), frame.worldY());
    }
    public int width() { return width; }
    public int height() { return height; }
    /** World X at this canvas's left edge; zero for a canvas not made by {@link #levelPicture}. */
    public int worldX() { return worldX; }
    /** World Y at this canvas's top edge; zero for a canvas not made by {@link #levelPicture}. */
    public int worldY() { return worldY; }
    /**
     * Screen-space origin of the native HUD's 320-pixel frame at this canvas width,
     * honouring the live HUD anchor. Add native row offsets to align overlay text.
     * Without an installed HUD the frame is centered; bonus-stage HUDs use zero.
     */
    public int hudOriginX() {
        return com.openggf.level.objects.HudProfileAccess.nativeOriginX(graphics, width);
    }
    public void fill(int x, int y, int w, int h, int argb) {
        if (w <= 0 || h <= 0 || (argb >>> 24) == 0) return;
        int left = Math.max(clipLeft, x), top = Math.max(0, y);
        int right = (int) Math.min(clipRight, (long) x + w);
        int bottom = (int) Math.min(height, (long) y + h);
        if (right <= left || bottom <= top) return;
        try {
            QUEUE_RECT.invokeExact(graphics, height, left, top, right, bottom, argb);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }
}
