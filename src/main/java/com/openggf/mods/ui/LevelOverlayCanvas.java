package com.openggf.mods.ui;

import com.openggf.graphics.GLCommand;
import com.openggf.graphics.GraphicsManager;
import java.util.Objects;

/** Queues immutable screen-space rectangles without changing the level camera. Use during drawing. */
@com.openggf.game.ModApi
public final class LevelOverlayCanvas implements PixelCanvas {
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
        if (right > left && bottom > top) graphics.registerCommand(
                GLCommand.screenSpaceRect(graphics, height, left, top, right - left, bottom - top, argb));
    }
}
