package com.openggf.game.sonic2.render;

import static com.openggf.platform.gl.GL.GL_VIEWPORT;
import static com.openggf.platform.gl.GL.glGetIntegerv;
import static com.openggf.platform.gl.GL.glViewport;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameServices;
import com.openggf.game.render.SpecialRenderEffect;
import com.openggf.game.render.SpecialRenderEffectContext;
import com.openggf.game.render.SpecialRenderEffectStage;
import com.openggf.game.sonic2.runtime.HtzRuntimeState;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.GraphicsSceneInternalAccess;
import com.openggf.graphics.TilemapGpuRenderer;
import com.openggf.graphics.TilemapGpuRendererInternalAccess;
import com.openggf.level.LevelSpritePresentation;
import com.openggf.level.LevelTilemapManager;
import java.util.ArrayDeque;

/**
 * Renders the BG high-priority cave-ceiling overlay used by Hill Top Zone's
 * earthquake mode.
 *
 * <p>On real hardware the VDP layer order is BG-low -&gt; FG-low -&gt; BG-high -&gt;
 * FG-high. The engine's main BG pass renders all priorities behind FG, so this
 * effect draws only BG high-priority tiles between FG-low and FG-high to match
 * hardware layering. In earthquake mode the HTZ horizontal scroll is flat, so
 * a single tilemap render call with the BG scroll offset suffices.
 *
 * <p>Activation is driven entirely by the typed
 * {@link HtzRuntimeState#earthquakeActive()} runtime state — there is no
 * HTZ-specific flag on global game state.
 */
public final class HtzEarthquakeBgOverlayEffect implements SpecialRenderEffect {
    private final ArrayDeque<OverlayCommand> commandPool = new ArrayDeque<>();

    @Override
    public SpecialRenderEffectStage stage() {
        return SpecialRenderEffectStage.AFTER_FOREGROUND;
    }

    @Override
    public void render(SpecialRenderEffectContext context) {
        if (!isEarthquakeActive()) {
            return;
        }

        GraphicsManager graphicsManager = context.graphicsManager();
        if (graphicsManager.isHeadlessMode() || !graphicsManager.isGlInitialized()) {
            return;
        }
        TilemapGpuRenderer renderer = graphicsManager.getTilemapGpuRenderer();
        if (renderer == null) {
            return;
        }

        Integer atlasId = graphicsManager.getPatternAtlasTextureId();
        Integer paletteId = graphicsManager.getCombinedPaletteTextureId();
        if (atlasId == null || paletteId == null) {
            return;
        }

        // The generation the tile passes draw, not the live 320-pixel camera's words: a NATIVE
        // widescreen picture starts left of that camera.
        var displayed = LevelSpritePresentation.backgroundScrollForDraw(context.levelManager());
        int[] hScrollData = displayed == null ? null : displayed.horizontal();
        if (hScrollData == null || hScrollData.length == 0) {
            return;
        }

        short bgScroll = (short) (hScrollData[hScrollData.length - 1] & 0xFFFF);
        float bgWorldOffsetX = -bgScroll;
        float bgWorldOffsetY = displayed.y();

        SonicConfigurationService configService = GameServices.configuration();
        int screenW = configService.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS);
        int screenH = configService.getInt(SonicConfiguration.SCREEN_HEIGHT_PIXELS);

        OverlayCommand command = commandPool.pollFirst();
        if (command == null) command = new OverlayCommand();
        command.configure(graphicsManager, renderer, screenW, screenH, bgWorldOffsetX, bgWorldOffsetY,
                graphicsManager.getPatternAtlasWidth(), graphicsManager.getPatternAtlasHeight(), atlasId, paletteId);
        // An empty command between the foreground passes would still prevent
        // GLES from combining terrain colour and sprite priority.
        if (command.visible(context.levelManager().getTilemapManager())) {
            graphicsManager.registerCommand(command);
        } else {
            command.discard();
        }
    }

    /** Bounds in top-down logical pixels. Only the flat, full-width earthquake map uses this path. */
    static final class Coverage {
        int left, top, right, bottom;

        void find(byte[] map, int columns, int rows, int x, int y, int width, int height) {
            left = width;
            top = height;
            right = bottom = 0;
            // shader_tilemap wraps X and clips Y. The high bits of green and
            // alpha carry priority and presence respectively (signed Java bytes).
            int firstColumn = Math.floorMod(x >> 3, columns);
            for (int row = Math.max(0, y >> 3); row < rows && row * 8 < y + height; row++) {
                int column = firstColumn;
                for (int dx = -(x & 7); dx < width; dx += 8) {
                    int cell = (row * columns + column) * 4;
                    if (map[cell + 1] < 0 && map[cell + 3] < 0) {
                        left = Math.min(left, dx);
                        right = Math.max(right, dx + 8);
                        top = Math.min(top, row * 8 - y);
                        bottom = row * 8 - y + 8;
                    }
                    if (++column == columns) column = 0;
                }
            }
            left = Math.max(0, left);
            top = Math.max(0, top);
            right = Math.min(width, right);
            bottom = Math.min(height, bottom);
        }
    }

    private final class OverlayCommand implements GraphicsSceneInternalAccess.TerrainOverlay {
        private final int[] viewport = new int[4];
        private final Coverage coverage = new Coverage();
        private GraphicsManager graphics;
        private int generation;
        private TilemapGpuRenderer renderer;
        private int screenW, screenH, atlasWidth, atlasHeight, atlasId, paletteId;
        private float offsetX, offsetY;
        private boolean drawn;

        void configure(GraphicsManager graphics, TilemapGpuRenderer renderer,
                int screenW, int screenH, float offsetX, float offsetY,
                int atlasWidth, int atlasHeight, int atlasId, int paletteId) {
            this.graphics = graphics;
            this.renderer = renderer; this.screenW = screenW; this.screenH = screenH;
            this.offsetX = offsetX; this.offsetY = offsetY;
            this.atlasWidth = atlasWidth; this.atlasHeight = atlasHeight;
            this.atlasId = atlasId; this.paletteId = paletteId;
            drawn = false;
            generation = renderer.getBackgroundContentGeneration();
        }

        boolean visible(LevelTilemapManager tiles) {
            // The foreground combination guard also verifies the stock tile
            // shader, no pending scroll effects and no private cinematic map.
            // For any other mapping keep the original full pass.
            coverage.left = coverage.top = 0;
            coverage.right = screenW;
            coverage.bottom = screenH;
            if (tiles == null || renderer.getBackgroundRingBaseXTiles() != 0
                    || renderer.getBackgroundRingBaseYTiles() != 0
                    || !TilemapGpuRendererInternalAccess.canCombineForeground(renderer)) return true;
            byte[] map = tiles.getBackgroundTilemapData();
            int columns = tiles.getBackgroundTilemapWidthTiles();
            int rows = tiles.getBackgroundTilemapHeightTiles();
            if (map == null || columns <= 0 || !renderer.hasBackgroundBaseline(map, columns, rows)) return true;
            coverage.find(map, columns, rows, (int) offsetX, (int) Math.floor(offsetY), screenW, screenH);
            return coverage.right > 0;
        }

        @Override public boolean canDrawInTerrain(GraphicsManager target, int width, int height) {
            return !drawn && graphics == target && screenW == width && screenH == height
                    && renderer == target.getTilemapGpuRenderer();
        }

        @Override public void drawInTerrain() {
            draw(0, 0, screenW, screenH);
            drawn = true;
        }

        @Override public void execute(int cx, int cy, int cw, int ch) {
            try {
                if (drawn || renderer == null) return;
                int[] host = GraphicsSceneInternalAccess.ownedSceneViewport(graphics);
                if (host == null) {
                    // Private captures may own a different target from the published window.
                    glGetIntegerv(GL_VIEWPORT, viewport);
                    host = viewport;
                }
                draw(host[0], host[1], host[2], host[3]);
            } finally { discard(); }
        }

        private void draw(int x, int y, int width, int height) {
            // Round outwards. gl_FragCoord and all sampling uniforms retain
            // the full viewport. Never apply stale bounds to a replacement map.
            int left = 0, top = 0, right = width, bottom = height;
            if (renderer.isBackgroundContentGenerationCurrent(generation)) {
                left = coverage.left * width / screenW;
                top = coverage.top * height / screenH;
                right = Math.ceilDiv(coverage.right * width, screenW);
                bottom = Math.ceilDiv(coverage.bottom * height, screenH);
            }
            boolean clipped = left != 0 || top != 0 || right != width || bottom != height;
            float savedWrapHeight = renderer.getBgVdpWrapHeight();
            try {
                if (clipped) glViewport(x + left, y + height - bottom, right - left, bottom - top);
                renderer.setBgVdpWrapHeight(0.0f);
                renderer.render(TilemapGpuRenderer.Layer.BACKGROUND, screenW, screenH,
                        x, y, width, height, offsetX, offsetY, atlasWidth, atlasHeight,
                        atlasId, paletteId, 0, 1, false, false, false, 0.0f);
            } finally {
                renderer.setBgVdpWrapHeight(savedWrapHeight);
                if (clipped) glViewport(x, y, width, height);
            }
        }

        @Override public void discard() {
            if (renderer == null) return;
            renderer = null;
            graphics = null;
            commandPool.addFirst(this);
        }
    }

    private static boolean isEarthquakeActive() {
        return GameServices.zoneRuntimeRegistry()
                .currentAs(HtzRuntimeState.class)
                .map(HtzRuntimeState::earthquakeActive)
                .orElse(false);
    }
}
