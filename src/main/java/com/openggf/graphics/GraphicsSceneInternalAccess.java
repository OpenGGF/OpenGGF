package com.openggf.graphics;

/** Engine access to the stock level queue's default framebuffer and viewport. */
public final class GraphicsSceneInternalAccess {
    private GraphicsSceneInternalAccess() { }

    /** The last submitted terrain colour, or zero before a row is resident. */
    public static int terrainColour(GraphicsManager graphics, int line, int index, boolean submerged) {
        return graphics.paletteTextures().terrainColour(line, index, submerged);
    }

    public static void noteLevelViewport(GraphicsManager graphics, int[] viewport, boolean foreignTarget) {
        graphics.noteLevelViewport(viewport, foreignTarget);
    }

    public static void flushHostScene(GraphicsManager graphics) {
        graphics.flushHostScene();
    }

    public static void flushHostSceneWithCamera(GraphicsManager graphics, short x, short y, short width, short height) {
        graphics.flushHostSceneWithCamera(x, y, width, height);
    }

    public static int[] ownedSceneViewport(GraphicsManager graphics) {
        return graphics.ownedSceneViewport();
    }

    public static void beginSceneTilePriorityPass(GraphicsManager graphics, TilePriorityFBO fbo) {
        graphics.beginSceneTilePriorityPass(fbo);
    }
}
