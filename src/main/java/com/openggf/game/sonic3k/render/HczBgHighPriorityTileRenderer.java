package com.openggf.game.sonic3k.render;

import static com.openggf.platform.gl.GL.GL_VIEWPORT;
import static com.openggf.platform.gl.GL.glGetIntegerv;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameServices;
import com.openggf.game.ZoneFeatureProvider;
import com.openggf.game.render.SpecialRenderEffectContext;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.GraphicsSceneInternalAccess;
import com.openggf.graphics.TilemapGpuRenderer;
import com.openggf.level.LevelManager;
import com.openggf.level.LevelSpritePresentation;
import com.openggf.level.LevelTilemapManager;
import com.openggf.level.Pattern;
import com.openggf.level.WaterSystem;
import com.openggf.level.render.BackgroundRenderer;
import com.openggf.level.render.BackgroundRendererInternalAccess;
import com.openggf.level.scroll.M68KMath;
import java.util.ArrayDeque;
import java.util.Arrays;

/**
 * Shared HCZ BG-high replay used when hardware BG priority must appear above
 * lower-priority foreground pixels. HCZ deformation varies by scanline, so the
 * replay must consume the same full HScroll table as the main background pass;
 * flattening it to one scanline reintroduces the opening wall during normal
 * HCZ2 parallax.
 *
 * <p>The replay must also sample exactly like the main tile-pass FBO plus the
 * parallax compositing pass: the compositor subtracts the BG window base
 * ({@code ScrollMidpoint = -bgTilemapBaseX}) and wraps at the FBO render width
 * (the 512px plane period). The replay reproduces that by biasing each
 * scanline's BG scroll word by the window base and forwarding the period as the
 * shader's VDP wrap width — otherwise a BG tilemap wider or offset relative to
 * the plane period (HCZ2's 2560px layout, or the chase window following the
 * wall BG camera) samples the wrong 512px strip in per-band blocks.
 */
final class HczBgHighPriorityTileRenderer {
    private static final ArrayDeque<OverlayCommand> COMMAND_POOL = new ArrayDeque<>();
    private HczBgHighPriorityTileRenderer() {
    }

    static void render(SpecialRenderEffectContext context) {
        render(context, false);
    }

    static void render(SpecialRenderEffectContext context, boolean wrapY) {
        render(context, wrapY, false);
    }

    /**
     * Replays the scroll generation the level's own tile passes are drawing. A NATIVE widescreen
     * picture, an interpolated frame and a published frame all differ from the live parallax
     * words; reading those paints Plane B a second time at the wrong place.
     */
    static void render(SpecialRenderEffectContext context, boolean wrapY, boolean priorityMask) {
        render(context, wrapY, priorityMask,
                LevelSpritePresentation.backgroundScrollForDraw(context.levelManager()));
    }

    static void render(SpecialRenderEffectContext context, boolean wrapY, boolean priorityMask,
            com.openggf.level.LevelSpritePresentation.BackgroundScroll displayed) {
        render(context, wrapY, priorityMask, 1, displayed);
    }

    /** Draws the whole plane, both priorities, at another scroll than the picture's own. */
    static void renderView(SpecialRenderEffectContext context,
            com.openggf.level.LevelSpritePresentation.BackgroundScroll view) {
        render(context, false, false, -1, view);
    }

    private static void render(SpecialRenderEffectContext context, boolean wrapY, boolean priorityMask,
            int priorityPass, com.openggf.level.LevelSpritePresentation.BackgroundScroll displayed) {
        GraphicsManager graphicsManager = context.graphicsManager();
        if (displayed == null || graphicsManager.isHeadlessMode() || !graphicsManager.isGlInitialized()) {
            return;
        }
        TilemapGpuRenderer renderer = graphicsManager.getTilemapGpuRenderer();
        BackgroundRenderer backgroundRenderer = graphicsManager.getBackgroundRenderer();
        if (renderer == null || backgroundRenderer == null) {
            return;
        }

        Integer atlasId = graphicsManager.getPatternAtlasTextureId();
        Integer paletteId = graphicsManager.getCombinedPaletteTextureId();
        if (atlasId == null || paletteId == null) {
            return;
        }

        int[] hScrollData = displayed.horizontal();
        float bgWorldOffsetY = displayed.y();
        short[] columns = displayed.columns();
        int backgroundPeriod = displayed.period();
        if (hScrollData.length == 0) {
            return;
        }

        SonicConfigurationService configService = GameServices.configuration();
        int screenW = configService.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS);
        int screenH = configService.getInt(SonicConfiguration.SCREEN_HEIGHT_PIXELS);

        LevelManager levelManager = context.levelManager();
        Camera camera = context.camera();
        WaterSystem waterSystem = GameServices.water();
        int featureZone = levelManager.getFeatureZoneId();
        int featureAct = levelManager.getFeatureActId();
        boolean hasWater = waterSystem.hasWater(featureZone, featureAct);
        ZoneFeatureProvider zoneFeatureProvider = levelManager.getZoneFeatureProvider();
        boolean suppressUnderwaterPalette = zoneFeatureProvider != null
                && zoneFeatureProvider.shouldSuppressUnderwaterPalette(featureZone, featureAct);
        Integer underwaterPaletteId = graphicsManager.getUnderwaterPaletteTextureId();
        boolean useUnderwaterPalette = hasWater && !suppressUnderwaterPalette && underwaterPaletteId != null;
        int waterLevel = hasWater ? waterSystem.getVisualWaterLevelY(featureZone, featureAct) : 0;
        float waterlineScreenY = (float) (waterLevel - camera.getYWithShake());
        int uwPalId = useUnderwaterPalette ? underwaterPaletteId : 0;

        LevelTilemapManager tilemapManager = levelManager.getTilemapManager();
        int bgScrollBias = 0;
        int planePeriodWrapTiles = 0;
        if (tilemapManager != null) {
            bgScrollBias = tilemapManager.getBgTilemapBaseX();
            planePeriodWrapTiles = computePlanePeriodWrapTiles(screenW,
                    tilemapManager.getBackgroundTilemapWidthTiles(),
                    backgroundPeriod);
        }

        OverlayCommand command = COMMAND_POOL.pollFirst();
        if (command == null) command = new OverlayCommand();
        graphicsManager.registerCommand(command.configureCaptured(renderer, backgroundRenderer, screenW, screenH,
                hScrollData, bgScrollBias, planePeriodWrapTiles, bgWorldOffsetY,
                graphicsManager.getPatternAtlasWidth(),
                graphicsManager.getPatternAtlasHeight(), atlasId, paletteId, uwPalId,
                useUnderwaterPalette, waterlineScreenY, null).withSceneTarget(graphicsManager)
                .withVerticalWrap(wrapY).withPriorityMask(priorityMask).withPriorityPass(priorityPass)
                .withColumns(columns));
    }

    /**
     * Mirrors the main tile pass's source period, capped by the tilemap's width.
     * A wider viewport repeats that period; it does not enlarge it.
     */
    static int computePlanePeriodWrapTiles(int screenWidthPx, int tilemapWidthTiles, int bgPeriodWidthPx) {
        int tilemapWidthPx = tilemapWidthTiles * Pattern.PATTERN_WIDTH;
        int periodPx = Math.min(tilemapWidthPx, bgPeriodWidthPx);
        return periodPx / Pattern.PATTERN_WIDTH;
    }

    static OverlayCommand acquireCaptured(TilemapGpuRenderer renderer, int[] viewport, int marker) {
        OverlayCommand command = COMMAND_POOL.pollFirst();
        if (command == null) command = new OverlayCommand();
        int[] hScroll = new int[224];
        hScroll[0] = marker;
        return command.configureCaptured(renderer, new BackgroundRenderer(), 320, 224,
                hScroll, 0, 0, 0, 1, 1, 2, 3, 0, false, 0, viewport);
    }

    static final class OverlayCommand implements GraphicsSceneInternalAccess.TerrainOverlay {
        private final int[] viewport = new int[4];
        private final int[] hScroll = new int[224];
        private short[] columns;
        private TilemapGpuRenderer renderer;
        private BackgroundRenderer backgroundRenderer;
        private GraphicsManager sceneTarget;
        private int screenW, screenH, atlasWidth, atlasHeight, atlasId, paletteId, underwaterPaletteId;
        private float offsetY, waterlineY, planePeriodWrapTiles;
        private boolean underwater, leased, wrapY, priorityMask, drawnInTerrain;
        private int priorityPass;

        OverlayCommand withSceneTarget(GraphicsManager graphics) {
            sceneTarget = graphics;
            return this;
        }

        OverlayCommand configureCaptured(TilemapGpuRenderer renderer, BackgroundRenderer backgroundRenderer,
                int screenW, int screenH, int[] hScroll, int bgScrollBias, int planePeriodWrapTiles,
                float offsetY, int atlasWidth, int atlasHeight,
                int atlasId, int paletteId, int underwaterPaletteId,
                boolean underwater, float waterlineY, int[] capturedViewport) {
            this.renderer = renderer; this.backgroundRenderer = backgroundRenderer;
            this.screenW = screenW; this.screenH = screenH;
            this.offsetY = offsetY; this.atlasId = atlasId;
            this.atlasWidth = atlasWidth; this.atlasHeight = atlasHeight;
            this.paletteId = paletteId; this.underwaterPaletteId = underwaterPaletteId;
            this.planePeriodWrapTiles = planePeriodWrapTiles;
            if (capturedViewport != null) System.arraycopy(capturedViewport, 0, viewport, 0, 4);
            int copyLength = Math.min(this.hScroll.length, hScroll != null ? hScroll.length : 0);
            for (int i = 0; i < copyLength; i++) {
                // Bias the BG (low) scroll word into window-local coordinates,
                // mirroring the compositing pass's ScrollMidpoint = -bgTilemapBaseX.
                int packed = hScroll[i];
                this.hScroll[i] = M68KMath.packScrollWords(M68KMath.unpackFG(packed),
                        (short) (M68KMath.unpackBG(packed) + bgScrollBias));
            }
            Arrays.fill(this.hScroll, copyLength, this.hScroll.length, 0);
            this.underwater = underwater; this.waterlineY = waterlineY; leased = true; wrapY = false; priorityMask = false;
            priorityPass = 1;
            columns = null;
            drawnInTerrain = false;
            return this;
        }

        OverlayCommand withVerticalWrap(boolean enabled) {
            wrapY = enabled;
            return this;
        }

        OverlayCommand withPriorityMask(boolean enabled) {
            priorityMask = enabled;
            return this;
        }

        OverlayCommand withPriorityPass(int pass) {
            priorityPass = pass;
            return this;
        }

        OverlayCommand withColumns(short[] values) {
            // The main background compositor consumes screen-column VSRAM deltas.
            // This replay bypasses that compositor, so it must snapshot and apply
            // the same deltas itself (SSZ2's island otherwise has a different Y).
            columns = values == null ? null : values.clone();
            return this;
        }

        @Override public boolean canDrawInTerrain(GraphicsManager graphics, int width, int height) {
            return leased && !drawnInTerrain && !priorityMask && sceneTarget == graphics
                    && screenW == width && screenH == height
                    && renderer == graphics.getTilemapGpuRenderer()
                    && backgroundRenderer == graphics.getBackgroundRenderer();
        }

        @Override public void drawInTerrain() {
            setLogicalViewport(screenW, screenH);
            draw();
            drawnInTerrain = true;
        }

        private void setLogicalViewport(int width, int height) {
            viewport[0] = viewport[1] = 0;
            viewport[2] = width;
            viewport[3] = height;
        }

        @Override public void execute(int cx, int cy, int cw, int ch) {
            try {
                if (drawnInTerrain || renderer == null || backgroundRenderer == null) return;
                // The nested mask always owns a logical-size FBO. Host ownership
                // of the visible pass is established at flush, after submission.
                if (priorityMask) {
                    setLogicalViewport(cw, ch);
                } else if (sceneTarget != null) {
                    int[] host = GraphicsSceneInternalAccess.ownedSceneViewport(sceneTarget);
                    if (host != null) System.arraycopy(host, 0, viewport, 0, 4);
                    else glGetIntegerv(GL_VIEWPORT, viewport);
                }
                draw();
            } finally { release(); }
        }

        private void draw() {
            int scrollTexture = BackgroundRendererInternalAccess.uploadOverlayHScroll(backgroundRenderer, hScroll);
            renderer.enablePerLineScroll(scrollTexture,
                    hScroll.length, planePeriodWrapTiles, 0.0f, 0.0f);
            renderer.enablePerColumnVScroll(columns);
            renderer.render(TilemapGpuRenderer.Layer.BACKGROUND, screenW, screenH,
                    viewport[0], viewport[1], viewport[2], viewport[3], 0.0f, offsetY,
                    atlasWidth, atlasHeight, atlasId,
                    paletteId, underwaterPaletteId, priorityPass, wrapY, priorityMask, underwater, waterlineY);
        }

        @Override public void discard() { release(); }
        private void release() {
            if (!leased) return;
            leased = false; renderer = null; backgroundRenderer = null; sceneTarget = null;
            columns = null; COMMAND_POOL.addFirst(this);
        }
    }
}
