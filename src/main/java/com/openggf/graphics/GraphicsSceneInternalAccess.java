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

    /** The target must have a private, disposable 8-bit stencil attachment. */
    public static void withOwnedStencil(GraphicsManager graphics, int target, Runnable draw) {
        graphics.nativeSpriteScratch().withOwnedStencil(target, draw);
    }

    public interface PatternRun extends AutoCloseable {
        @Override void close();
    }

    /** One ordered run of tiles with fixed render state. Keep shader, clip and mask
     * commands outside the run. Existing batches stay owned by their caller. */
    public static PatternRun orderedPatterns(GraphicsManager graphics) {
        return graphics.beginEffectPatterns() ? graphics::flushPatternBatch : () -> { };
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

    /** Only the surface producer's own immediate tiles can share a draw, even inside a capture. */
    public static void drawWaterSurface(GraphicsManager graphics, Runnable draw) {
        if (graphics.getClass() != GraphicsManager.class || !graphics.isBatchingEnabled()
                || graphics.isUseSpritePriorityShader() || graphics.isSpriteSatCollectionActive()
                || graphics.spritePresentationBuilder != null || graphics.spritePresentationSubject != SpritePresentation.Subject.WORLD
                || graphics.currentSpritePixelOperation != SpriteSatEntry.PixelOperation.NORMAL) {
            draw.run();
            return;
        }
        var queue = graphics.activeCommandQueue();
        int start = queue.size();
        draw.run();
        PatternRenderCommand.groupWaterSurface(graphics, queue, start);
    }

    /**
     * A captured tile draw that samples the same logical pixels as the visible
     * planes. Drawing it early retains its queue lease. Its ordinary turn must
     * then release the command without drawing it again.
     */
    public interface TerrainOverlay extends GLCommandable {
        boolean canDrawInTerrain(GraphicsManager graphics, int width, int height);
        void drawInTerrain();
    }

    /** Inspect adjacency without removing commands or crossing a capture boundary. */
    public static GLCommandable queuedFromEnd(GraphicsManager graphics, int offset) {
        var queue = graphics.activeCommandQueue();
        return queue != null && offset >= 0 && offset < queue.size() ? queue.get(queue.size() - 1 - offset) : null;
    }

    public static void beginOpaqueTerrain(TilePriorityFBO terrain, int[] viewport) {
        terrain.beginHosted(viewport, false);
    }

    public static void handOffToMask(TilePriorityFBO terrain, TilePriorityFBO mask) {
        terrain.handOffToMask(mask);
    }

    public static void beginSceneTilePriorityPass(GraphicsManager graphics, TilePriorityFBO fbo) {
        graphics.beginSceneTilePriorityPass(fbo);
    }
}
