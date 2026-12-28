package com.openggf.level.render;

import com.openggf.game.internal.BackgroundColumnRemap.Columns;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.GraphicsSceneInternalAccess;
import com.openggf.graphics.TilePriorityFBO;
import com.openggf.graphics.TilemapGpuRenderer;
import com.openggf.util.IntIndexedView;
import com.openggf.util.ShortIndexedView;

/** Internal presentation bridge, outside the published creator API. */
public final class BackgroundRendererInternalAccess {
    private BackgroundRendererInternalAccess() { }

    public static void setCinematicColumnPhase(BackgroundRenderer renderer, int phase) {
        renderer.setCinematicColumnPhase(phase);
    }

    public static void setColumns(BackgroundRenderer renderer, Columns columns) {
        renderer.setColumns(columns);
    }

    public static boolean canComposeTerrain(BackgroundRenderer renderer, int width, int height) {
        return renderer.canComposeTerrain(width, height);
    }

    public static TilePriorityFBO terrainWithPriority(BackgroundRenderer renderer, int width, int height) {
        return renderer.terrainWithPriority(width, height);
    }

    public static void unpackTerrainPriority(BackgroundRenderer renderer, int texture) {
        renderer.unpackTerrainPriority(texture);
    }

    public static void presentTerrain(BackgroundRenderer renderer, int texture, int[] viewport) {
        renderer.presentTerrain(texture, viewport);
    }

    public static void renderWithPriorityMetadata(BackgroundRenderer renderer,
            IntIndexedView hScroll, ShortIndexedView lineVScroll, ShortIndexedView columnVScroll,
            int midpoint, int extraBuffer, int vScroll, boolean noHScroll, boolean logical, boolean keepPriority) {
        renderer.renderWithPriorityMetadata(hScroll, lineVScroll, columnVScroll,
                midpoint, extraBuffer, vScroll, noHScroll, logical, keepPriority);
    }

    public static int beginProjectedTilePass(BackgroundRenderer renderer, int width, int height) {
        return renderer.beginProjectedTilePass(width, height);
    }

    public static int beginSceneTilePass(BackgroundRenderer renderer, int width, int height, boolean projected) {
        return renderer.beginSceneTilePass(width, height, projected);
    }

    public static void prepareTileProjection(BackgroundRenderer renderer, TilemapGpuRenderer tilemap,
            IntIndexedView hScroll, ShortIndexedView lineVScroll, ShortIndexedView columnVScroll,
            int period, int sourceHeight, int sourceX, int fineY, int style, float waterline) {
        renderer.prepareTileProjection(tilemap, hScroll, lineVScroll, columnVScroll,
                period, sourceHeight, sourceX, fineY, style, waterline);
    }

    /** Keep the logical terrain path available on scaled embedded displays. */
    public static GraphicsSceneInternalAccess.TerrainOverlay highPriorityOverlay(BackgroundRenderer renderer) {
        return new GraphicsSceneInternalAccess.TerrainOverlay() {
            private boolean drawn;

            @Override
            public boolean canDrawInTerrain(GraphicsManager graphics, int width, int height) {
                return !drawn && graphics.getBackgroundRenderer() == renderer;
            }

            @Override
            public void drawInTerrain() {
                renderer.renderHighPriorityColour(true);
                drawn = true;
            }

            @Override
            public void execute(int cameraX, int cameraY, int cameraWidth, int cameraHeight) {
                if (!drawn) renderer.renderHighPriorityColour(false);
            }
        };
    }

    public static void renderPriorityMask(BackgroundRenderer renderer) {
        renderer.renderPriorityMask();
    }

    public static int uploadOverlayHScroll(BackgroundRenderer renderer, int[] hScroll) {
        return renderer.uploadOverlayHScroll(hScroll);
    }
}
