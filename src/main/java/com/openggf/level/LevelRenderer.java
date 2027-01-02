package com.openggf.level;

import com.openggf.camera.CameraPresentationAccess;
import com.openggf.trace.replay.TraceGhostHook;
import com.openggf.audio.AudioManager;
import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.debug.DebugOverlayManager;
import com.openggf.debug.DebugOverlayToggle;
import com.openggf.debug.PerformanceProfiler;
import com.openggf.game.GameModule;
import com.openggf.game.GameServices;
import com.openggf.game.PhysicsProvider;
import com.openggf.game.ZoneFeatureProvider;
import com.openggf.game.ghost.GhostRenderRegistry;
import com.openggf.game.internal.SpriteTableBuildProfile;
import com.openggf.game.internal.SpriteTableBuildProfile.PlacedRings;
import com.openggf.game.palette.PaletteOwnershipRegistry;
import com.openggf.game.palette.PaletteWriteSupport;
import com.openggf.game.render.AdvancedRenderFrameState;
import com.openggf.game.render.AdvancedRenderModeContext;
import com.openggf.game.render.AdvancedRenderModeController;
import com.openggf.game.render.SpecialRenderEffectContext;
import com.openggf.game.render.SpecialRenderEffectRegistry;
import com.openggf.game.render.SpecialRenderEffectStage;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.GLCommandable;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.GraphicsSceneInternalAccess;
import com.openggf.graphics.SpritePresentation;
import com.openggf.graphics.PatternRenderCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.graphics.TilePriorityFBO;
import com.openggf.graphics.TilemapGpuRenderer;
import com.openggf.graphics.TilemapGpuRendererInternalAccess;
import com.openggf.graphics.WaterShaderProgram;
import com.openggf.level.objects.HudProfileAccess;
import com.openggf.level.objects.HudRenderManager;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.render.BackgroundRenderer;
import com.openggf.level.render.BackgroundRendererInternalAccess;
import com.openggf.level.render.ScenePresentationPass;
import com.openggf.game.mutators.LivePresentationRuntime;
import com.openggf.game.session.WorldSessionPolicyAccess;
import com.openggf.level.rings.RingManager;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.testmode.TraceRenderVisibility;
import com.openggf.util.ShortIndexedView;
import com.openggf.util.IntIndexedView;

import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import static com.openggf.platform.gl.GL.GL_BLEND;
import static com.openggf.platform.gl.GL.GL_DEPTH_TEST;
import static com.openggf.platform.gl.GL.GL_SCISSOR_TEST;
import static com.openggf.platform.gl.GL.GL_STENCIL_TEST;
import static com.openggf.platform.gl.GL.GL_ONE;
import static com.openggf.platform.gl.GL.GL_ZERO;
import static com.openggf.platform.gl.GL.glBlendEquationSeparate;
import static com.openggf.platform.gl.GL.GL_VIEWPORT;
import static com.openggf.platform.gl.GL.glBindTexture;
import static com.openggf.platform.gl.GL.glBlendFunc;
import static com.openggf.platform.gl.GL.glIsEnabled;
import static com.openggf.platform.gl.GL.glScissor;
import static com.openggf.platform.gl.GL.glDisable;
import static com.openggf.platform.gl.GL.glEnable;
import static com.openggf.platform.gl.GL.glGetIntegerv;
import static com.openggf.platform.gl.GL.GL_TEXTURE_2D;
import static com.openggf.platform.gl.GL.GL_TEXTURE0;
import static com.openggf.platform.gl.GL.GL_TEXTURE2;
import static com.openggf.platform.gl.GL.glActiveTexture;
import static com.openggf.platform.gl.GL.GL_FUNC_ADD;
import static com.openggf.platform.gl.GL.GL_MAX;
import static com.openggf.platform.gl.GL.glBlendEquation;
import static com.openggf.platform.gl.GL.glUniform1i;

/**
 * Owns the per-frame rendering pipeline previously inlined in {@link LevelManager}.
 *
 * <p>This is a pure extraction — the {@code draw()} / {@code drawWithRenderOptions()}
 * sequence, the pre-allocated {@link GLCommand} lambdas they enqueue, and the helper
 * methods that produce them all live here. {@link LevelManager} retains ownership of
 * level state, lifecycle, and frame counters, but delegates the rendering pass to
 * this class.
 *
 * <p>Behavioural parity is required: the order of {@code GLCommand} registrations
 * and the values written into shader uniforms must match the previous in-place
 * implementation pixel-for-pixel.
 */
public final class LevelRenderer {

    /**
     * Reference to the parent {@link LevelManager}. Captured by the
     * {@link GLCommand} field initializers below; non-final because Java's
     * definite-assignment rules flag the lambda captures otherwise.
     */
    private LevelManager lm;
    private final ScenePresentationPass scenePresentationPass = new ScenePresentationPass();
    LevelHudCoverAccess.JoinPainter runwayJoinPainter;

    private LivePresentationRuntime presentationRuntime() {
        return WorldSessionPolicyAccess.getService(lm.getWorldSession(), LivePresentationRuntime.class);
    }

    // Pre-allocated viewport buffer to avoid per-frame int[4] allocations inside GL commands.
    private final int[] viewportBuffer = new int[4];
    // GraphicsManager's published viewport, last confirmed equal to the live GL viewport.
    private final int[] verifiedViewportMirror = new int[4];
    private boolean verifiedViewportMirrorValid;
    /** Diagnostic opt-out of the published-viewport reuse in {@link #cacheViewportForFrame()}. */
    private static final boolean QUERY_VIEWPORT_EVERY_FRAME = Boolean.getBoolean("openggf.gl.queryViewportEveryFrame");
    private final FrameCommandPool frameCommandPool = new FrameCommandPool();
    private int pendingFrameCounter;
    private int[] pendingFgHScrollData;
    private short[] pendingFgDefaultVScrollData;
    private IntIndexedView pendingFgHScrollView;
    private ShortIndexedView pendingFgDefaultVScrollView;
    private boolean pendingFgVerticalWrap;

    // Mutable state for the pre-allocated water shader setup command.
    private float pendingWaterlineScreenY;
    private int pendingWaterShimmerStyle;
    private boolean pendingSuppressUnderwaterPalette;

    // Mutable state for the pre-allocated BG ensureCapacity command.
    private int pendingBgRenderWidth;
    private int pendingBgRenderHeight;

    // Mutable state for the pre-allocated BG renderWithScrollWide command.
    private int[] pendingBgHScrollData;
    private short[] pendingBgVScrollData;
    private short[] pendingBgVScrollColumnData;
    private int pendingBgShaderScrollMidpoint;
    private int pendingBgShaderExtraBuffer;
    private com.openggf.game.internal.BackgroundColumnRemap.Columns pendingBgColumns;
    private int pendingBgVOffset;
    private boolean pendingBgPerLineScroll;
    private IntIndexedView pendingBgHScrollView;
    private ShortIndexedView pendingBgVScrollView;
    private ShortIndexedView pendingBgVScrollColumnView;

    // Mutable state for the pre-allocated FG tilemap pass commands (low + high priority).
    private float pendingFgWorldOffsetX_low;
    private float pendingFgWorldOffsetY_low;
    private int pendingFgScreenW_low;
    private int pendingFgScreenH_low;
    private int pendingFgPriorityPass_low;
    private boolean pendingFgUseUnderwater_low;
    private float pendingFgWaterlineScreenY_low;
    private Integer pendingFgAtlasId_low;
    private Integer pendingFgPaletteId_low;
    private Integer pendingFgUnderwaterPaletteId_low;

    private float pendingFgWorldOffsetX_high;
    private float pendingFgWorldOffsetY_high;
    private int pendingFgScreenW_high;
    private int pendingFgScreenH_high;
    private int pendingFgPriorityPass_high;
    private boolean pendingFgUseUnderwater_high;
    private float pendingFgWaterlineScreenY_high;
    private Integer pendingFgAtlasId_high;
    private Integer pendingFgPaletteId_high;
    private Integer pendingFgUnderwaterPaletteId_high;

    // Mutable state for the pre-allocated high-priority FBO command.
    private int pendingFboScreenW;
    private int pendingFboScreenH;
    private float pendingFboFgWorldOffsetX;
    private int pendingFboSceneryWidth;
    private int pendingFboFrontWidth;
    private float pendingFboFgWorldOffsetY;
    private Integer pendingFboAtlasId;
    private Integer pendingFboPaletteId;
    private boolean pendingFboSuppressFrontScenery;

    // Mutable state for the pre-allocated BG tile pass command.
    private int pendingBgTilePassRenderWidth;
    private int pendingBgTilePassRenderHeight;
    private int pendingBgProjectionPeriod;
    private int pendingBgProjectionHeight;
    private float pendingBgShimmerWaterline;
    private int pendingBgTilePassRingBaseXTiles;
    private int pendingBgTilePassRingBaseYTiles;
    private int pendingBgTilePassContentGeneration;
    private int completedBgTilePassFrame = Integer.MIN_VALUE;
    private int completedBgTilePassSourceGeneration = -1;
    private int completedBgTilePassCurrentGeneration = -1;
    private boolean pendingBgTilePassHasWater;
    private float pendingBgTilePassFboWaterlineY;
    private int pendingBgTilePassAlignedBgY;
    private float pendingBgTilePassBgTilemapWorldOffsetX;
    private boolean pendingBgTilePassPerLineScroll;
    private int[] pendingBgTilePassHScrollData;
    private float pendingBgTilePassVdpWrapWidth;
    private float pendingBgTilePassNametableBase;
    private float pendingBgTilePassPerLineScrollSampleYOffsetPx;
    private float pendingBgTilePassUpperBandWrapHeightPx;
    private float pendingBgTilePassUpperBandWrapWidthTiles;
    private IntIndexedView pendingBgTilePassHScrollView;

    // Render-frame state (resolved each frame from the AdvancedRenderModeController).
    private AdvancedRenderFrameState currentAdvancedRenderFrameState = AdvancedRenderFrameState.disabled();

    // Trace render-visibility gates (resolved once per frame at the top of
    // drawWithRenderOptions). Honored by both live Trace Test Mode and the headless
    // capture recorder. The resolved value is stashed for the layered ghost hook.
    private TraceRenderVisibility currentTraceVisibility = TraceRenderVisibility.defaults();
    private final TraceGhostHook.GhostLayerRenderer layeredGhostHook = this::renderGhostsForLayer;

    // Shimmer style flag, sampled by background tile pass.
    private int currentShimmerStyle = 0;

    // Pre-allocated GLCommand instances. Safe to reuse — the command list is cleared
    // each frame in flushWithCamera().

    private final GLCommand disableShimmerCommand = new GLCommand(GLCommand.CommandType.CUSTOM, (cx, cy, cw, ch) -> {
        WaterShaderProgram waterShader = lm.graphicsManager.getWaterShaderProgram();
        if (waterShader != null) {
            waterShader.use();
            waterShader.setShimmerStyle(0);
        }
        WaterShaderProgram instancedWaterShader = lm.graphicsManager.getInstancedWaterShaderProgram();
        if (instancedWaterShader != null) {
            instancedWaterShader.use();
            instancedWaterShader.setShimmerStyle(0);
        }
        if (waterShader != null) {
            waterShader.use();
        }
        PatternRenderCommand.resetFrameState();
    });

    private final GLCommand disableWaterShaderCommand = new GLCommand(GLCommand.CommandType.CUSTOM, (cx, cy, cw, ch) -> {
        lm.graphicsManager.setUseWaterShader(false);
        PatternRenderCommand.resetFrameState();
    });

    private final GLCommand waterShaderSetupCommand = new GLCommand(GLCommand.CommandType.CUSTOM, (cx, cy, cw, ch) -> {
        GraphicsManager graphics = lm.graphicsManager;
        SonicConfigurationService configuration = lm.configService;
        graphics.setUseWaterShader(true);

        Integer underwaterTextureId = resolveUnderwaterPaletteTextureForFrame();

        WaterShaderProgram shader = graphics.getWaterShaderProgram();
        shader.use();

        // viewportBuffer is cached once per frame at the top of drawWithRenderOptions /
        // renderEndingBackground — see cacheViewportForFrame(). Avoids per-site
        // glGetIntegerv pipeline syncs.
        float windowHeight = (float) viewportBuffer[3];
        float screenHeightPixels = (float) configuration.getInt(SonicConfiguration.SCREEN_HEIGHT_PIXELS);

        shader.setWindowHeight(windowHeight);
        shader.setWaterlineScreenY(pendingWaterlineScreenY);
        shader.setFrameCounter(pendingFrameCounter);
        shader.setDistortionAmplitude(0.0f);
        shader.setShimmerStyle(pendingWaterShimmerStyle);
        shader.setIndexedTextureWidth(graphics.getPatternAtlasWidth());
        shader.setScreenDimensions((float) configuration.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS),
                screenHeightPixels);

        graphics.setWaterEnabled(!pendingSuppressUnderwaterPalette);
        graphics.setWaterlineScreenY(pendingWaterlineScreenY);
        graphics.setWindowHeight(windowHeight);
        graphics.setScreenHeight(screenHeightPixels);

        if (underwaterTextureId != null) {
            int loc = shader.getUnderwaterPaletteLocation();

            if (loc != -1) {
                glActiveTexture(GL_TEXTURE2);
                glBindTexture(GL_TEXTURE_2D, underwaterTextureId);
                glUniform1i(loc, 2);
                glActiveTexture(GL_TEXTURE0);
            }
        }

        TilemapGpuRenderer tilemapRenderer = graphics.getTilemapGpuRenderer();
        if (tilemapRenderer != null) {
            tilemapRenderer.setShimmerState(pendingFrameCounter, pendingWaterShimmerStyle);
        }

        WaterShaderProgram instancedShader = graphics.getInstancedWaterShaderProgram();
        if (instancedShader != null) {
            instancedShader.use();
            instancedShader.cacheUniformLocations();
            instancedShader.setWindowHeight(windowHeight);
            instancedShader.setWaterlineScreenY(pendingWaterlineScreenY);
            instancedShader.setFrameCounter(pendingFrameCounter);
            instancedShader.setDistortionAmplitude(0.0f);
            instancedShader.setShimmerStyle(pendingWaterShimmerStyle);
            instancedShader.setIndexedTextureWidth(graphics.getPatternAtlasWidth());
            instancedShader.setScreenDimensions((float) configuration.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS),
                    (float) configuration.getInt(SonicConfiguration.SCREEN_HEIGHT_PIXELS));

            if (underwaterTextureId != null) {
                int loc = instancedShader.getUnderwaterPaletteLocation();
                if (loc != -1) {
                    glActiveTexture(GL_TEXTURE2);
                    glBindTexture(GL_TEXTURE_2D, underwaterTextureId);
                    glUniform1i(loc, 2);
                    glActiveTexture(GL_TEXTURE0);
                }
            }
            shader.use();
        }
    });

    private final GLCommand bgEnsureCapacityCommand = new GLCommand(GLCommand.CommandType.CUSTOM, (cx, cy, cw, ch) -> {
        BackgroundRenderer bgRenderer = lm.graphicsManager.getBackgroundRenderer();
        if (bgRenderer != null) {
            bgRenderer.ensureCapacity(pendingBgRenderWidth, pendingBgRenderHeight);
        }
    });

    private void renderBackgroundWithScroll(boolean logical, boolean keepPriority) {
        BackgroundRenderer bgRenderer = lm.graphicsManager.getBackgroundRenderer();
        TilemapGpuRenderer tilemapRenderer = lm.graphicsManager.getTilemapGpuRenderer();
        if (bgRenderer != null && tilemapRenderer != null
                && isBackgroundCompositeCurrent(tilemapRenderer)) {
            boolean projected = pendingBgProjectionPeriod > 0;
            bgRenderer.setShimmerState(pendingFrameCounter, projected ? 0 : currentShimmerStyle,
                    pendingBgShimmerWaterline);
            BackgroundRendererInternalAccess.setColumns(bgRenderer, pendingBgColumns);
            BackgroundRendererInternalAccess.renderWithPriorityMetadata(
                    bgRenderer, pendingBgHScrollView, pendingBgVScrollView, pendingBgVScrollColumnView,
                    projected ? 0 : pendingBgShaderScrollMidpoint, projected ? 0 : pendingBgShaderExtraBuffer,
                    projected ? 0 : pendingBgVOffset, projected || pendingBgPerLineScroll, logical, keepPriority);
        }
    }

    private void renderForeground(boolean logical, int priorityPass) {
        TilemapGpuRenderer tilemapRenderer = lm.graphicsManager.getTilemapGpuRenderer();
        if (tilemapRenderer == null) {
            return;
        }
        applyForegroundScrollFeatures(tilemapRenderer);
        enableForegroundPerColumnVScroll(tilemapRenderer);
        // viewportBuffer cached once per frame; see cacheViewportForFrame().
        tilemapRenderer.render(
                foregroundPlaneSource(currentAdvancedRenderFrameState),
                pendingFgScreenW_low,
                pendingFgScreenH_low,
                logical ? 0 : viewportBuffer[0],
                logical ? 0 : viewportBuffer[1],
                logical ? pendingFgScreenW_low : viewportBuffer[2],
                logical ? pendingFgScreenH_low : viewportBuffer[3],
                pendingFgWorldOffsetX_low,
                pendingFgWorldOffsetY_low,
                lm.graphicsManager.getPatternAtlasWidth(),
                lm.graphicsManager.getPatternAtlasHeight(),
                pendingFgAtlasId_low,
                pendingFgPaletteId_low,
                pendingFgUnderwaterPaletteId_low != null ? pendingFgUnderwaterPaletteId_low : 0,
                priorityPass,
                pendingFgVerticalWrap,
                false,
                pendingFgUseUnderwater_low,
                pendingFgWaterlineScreenY_low);
    }

    private boolean hasForegroundWindowOrSplit() {
        if (lm.zoneFeatureProvider != null && lm.zoneFeatureProvider.foregroundWindow() != null) return true;
        return lm.zoneFeatureProvider instanceof com.openggf.game.internal.ForegroundVerticalScrollSplit split
                && split.foregroundVerticalScrollSplit() != null;
    }

    /** pairTerrain already matched both colours to an adjacent, independent mask with no overlay. */
    private boolean canCombineDesktopForeground(FrameCommand low, FrameCommand high) {
        var graphics = lm.graphicsManager;
        int[] viewport = GraphicsSceneInternalAccess.ownedSceneViewport(graphics);
        if (viewport == null || com.openggf.platform.gl.GL.isEmbedded()
                || low.advancedState.reversePlaneAssignment() || lm.runway.onStrip() || drawingLinkedStop()) return false;
        var mask = graphics.getTilePriorityFBO();
        if (mask == null || !mask.isInitialized() || !low.matchesTarget(viewport, mask.getWidth(), mask.getHeight())
                || !Arrays.equals(high.viewport, viewport)) return false;
        var tiles = graphics.getTilemapGpuRenderer();
        if (tiles == null || !isBackgroundCompositeCurrent(tiles)
                || !TilemapGpuRendererInternalAccess.canCombineForeground(tiles)) return false;

        // Mask effects run at execution time. They can observe the low pass or
        // change what the high pass samples without a visible queued command.
        var effects = GameServices.specialRenderEffectRegistryOrNull();
        if (effects != null && (effects.size(SpecialRenderEffectStage.AFTER_FOREGROUND) != 0
                || effects.size(SpecialRenderEffectStage.SPRITE_PRIORITY_MASK) != 0)) return false;
        return !hasForegroundWindowOrSplit() && !glIsEnabled(GL_BLEND)
                && !glIsEnabled(GL_SCISSOR_TEST) && !glIsEnabled(GL_DEPTH_TEST) && !glIsEnabled(GL_STENCIL_TEST);
    }

    /**
     * Both planes snap to the same logical pixel. When the queued sprite mask
     * has the same inputs, keep its priority in the colour target's spare alpha.
     * Otherwise borrow the mask target before its normal clear and rebuild.
     */
    private boolean renderLogicalTerrain(FrameCommand low, FrameCommand mask,
            GraphicsSceneInternalAccess.TerrainOverlay overlay) {
        GraphicsManager graphics = lm.graphicsManager;
        int[] viewport = GraphicsSceneInternalAccess.ownedSceneViewport(graphics);
        if (viewport == null || !com.openggf.platform.gl.GL.isEmbedded()
                || currentAdvancedRenderFrameState.reversePlaneAssignment()) return false;
        TilePriorityFBO target = graphics.getTilePriorityFBO();
        BackgroundRenderer background = graphics.getBackgroundRenderer();
        TilemapGpuRenderer tiles = graphics.getTilemapGpuRenderer();
        if (target == null || !target.isInitialized() || background == null || tiles == null
                || !isBackgroundCompositeCurrent(tiles)) return false;
        int width = target.getWidth(), height = target.getHeight();
        // Below 2x the extra target switch and full-screen copy have less work to amortise.
        if (viewport[2] < 2 * width || viewport[3] < 2 * height
                || !low.matchesTarget(viewport, width, height)
                || (overlay != null && !overlay.canDrawInTerrain(graphics, width, height))
                || pendingBgHScrollView == null || pendingBgHScrollView.size() != height
                || !BackgroundRendererInternalAccess.canComposeTerrain(background, width, height)) return false;
        // Physical scissor edges can cut through a logical pixel at fractional scales.
        if (hasForegroundWindowOrSplit()) return false;

        // Foreground water shimmer displaces the colour sample but the sprite
        // mask deliberately reads the undistorted tile. Keep its own pass.
        TilePriorityFBO combined = mask != null && tiles.getShimmerStyle() == 0
                && !lm.runway.onStrip() && !drawingLinkedStop()
                ? BackgroundRendererInternalAccess.terrainWithPriority(background, width, height) : null;
        if (combined != null) target = combined;
        try {
            if (combined != null) {
                // The rear compositor fills transparent pixels with the backdrop.
                // Replace every channel, including the previous picture's priority.
                GraphicsSceneInternalAccess.beginOpaqueTerrain(target, viewport);
                glDisable(GL_BLEND);
            } else {
                GraphicsSceneInternalAccess.beginSceneTilePriorityPass(graphics, target);
            }
            renderBackgroundWithScroll(true, combined != null);
            low.load();
            // The two passes have identical captured foreground inputs. Only the
            // priority selector differs. Without a replay both can be drawn at once.
            if (combined != null) {
                // The rear and front planes use the same priority/palette codes.
                glEnable(GL_BLEND);
                glBlendEquationSeparate(GL_FUNC_ADD, GL_MAX);
                glBlendFunc(GL_ONE, GL_ZERO);
                renderForeground(true, -2);

                // This mask immediately follows the paired planes. Keep the window
                // untouched until the priority texture is ready for the sprites.
                mask.load();
                renderPriorityMask(combined);
                mask.kind = FrameCommand.Kind.CONSUMED;
            } else {
                renderForeground(true, overlay == null ? -1 : 0);
            }
            if (overlay != null) {
                overlay.drawInTerrain();
                renderForeground(true, 1);
            }
        } finally {
            if (combined != null) {
                glBlendEquation(GL_FUNC_ADD);
                glDisable(GL_BLEND);
                glBlendFunc(GL_ONE, GL_ONE);
            }
            target.end();
        }
        BackgroundRendererInternalAccess.presentTerrain(background, target.getTextureId(), viewport);
        // presentTerrain restores the entry blend state. The mask used to run
        // last and always left blending disabled for the next command.
        if (combined != null) glDisable(GL_BLEND);
        return true;
    }

    /** An intervening hook can change the camera or palette without queuing a draw. */
    private boolean sameForegroundInputs() {
        return pendingFgScreenW_low == pendingFgScreenW_high && pendingFgScreenH_low == pendingFgScreenH_high
                && pendingFgWorldOffsetX_low == pendingFgWorldOffsetX_high
                && pendingFgWorldOffsetY_low == pendingFgWorldOffsetY_high
                && pendingFgWaterlineScreenY_low == pendingFgWaterlineScreenY_high
                && pendingFgUseUnderwater_low == pendingFgUseUnderwater_high
                && Objects.equals(pendingFgAtlasId_low, pendingFgAtlasId_high)
                && Objects.equals(pendingFgPaletteId_low, pendingFgPaletteId_high)
                && Objects.equals(pendingFgUnderwaterPaletteId_low, pendingFgUnderwaterPaletteId_high);
    }

    private boolean maskMatchesForeground() {
        return !pendingFboSuppressFrontScenery
                && pendingFboScreenW == pendingFgScreenW_low && pendingFboScreenH == pendingFgScreenH_low
                && pendingFboFgWorldOffsetX == pendingFgWorldOffsetX_low
                && pendingFboFgWorldOffsetY == pendingFgWorldOffsetY_low
                && Objects.equals(pendingFboAtlasId, pendingFgAtlasId_low)
                && Objects.equals(pendingFboPaletteId, pendingFgPaletteId_low);
    }

    private final GLCommand fgTilemapPassHighCommand = new GLCommand(GLCommand.CommandType.CUSTOM, (cx, cy, cw, ch) -> {
        TilemapGpuRenderer tilemapRenderer = lm.graphicsManager.getTilemapGpuRenderer();
        if (tilemapRenderer == null) {
            return;
        }
        applyForegroundScrollFeatures(tilemapRenderer);
        enableForegroundPerColumnVScroll(tilemapRenderer);
        // viewportBuffer cached once per frame; see cacheViewportForFrame().
        tilemapRenderer.render(
                foregroundPlaneSource(currentAdvancedRenderFrameState),
                pendingFgScreenW_high,
                pendingFgScreenH_high,
                viewportBuffer[0],
                viewportBuffer[1],
                viewportBuffer[2],
                viewportBuffer[3],
                pendingFgWorldOffsetX_high,
                pendingFgWorldOffsetY_high,
                lm.graphicsManager.getPatternAtlasWidth(),
                lm.graphicsManager.getPatternAtlasHeight(),
                pendingFgAtlasId_high,
                pendingFgPaletteId_high,
                pendingFgUnderwaterPaletteId_high != null ? pendingFgUnderwaterPaletteId_high : 0,
                pendingFgPriorityPass_high,
                pendingFgVerticalWrap,
                false,
                pendingFgUseUnderwater_high,
                pendingFgWaterlineScreenY_high);
    });

    private final GLCommand reversedRearHighCommand = new GLCommand(GLCommand.CommandType.CUSTOM,
            (cx, cy, cw, ch) -> renderReversedRearHighTiles(false));

    /** How much of the picture, from its left edge, lies before a level column. */
    private int columnsBefore(int end) {
        return (int) Math.clamp((long) end - presentationCameraXWithShake(), 0, lm.cachedScreenWidth);
    }

    /** Whether the picture being drawn already has the repeating floor. It can be a step late. */
    boolean showsRunwayFloor() {
        return lm.runway != null && lm.runway.onStrip()
                && lm.runway.shown(currentScrollPresentation).roomEnd() != Integer.MAX_VALUE;
    }

    boolean drawsExchangedPlanes() { return currentAdvancedRenderFrameState.reversePlaneAssignment(); }

    int shownRunwayTravel() {
        return lm.runway == null ? 0 : lm.runway.shown(currentScrollPresentation).travel();
    }

    /** A hosted exit keeps the waves or lava the fought room had in view, and lays none over the strip. */
    void drawInRoom(GraphicsManager graphics, Runnable draw) {
        drawColumns(graphics, 0, roomColumns(), draw);
    }

    /** What lies behind the strip, when the fought room still shows another view. */
    void drawPastRoom(GraphicsManager graphics, Runnable draw) {
        drawColumns(graphics, roomColumns(), lm.cachedScreenWidth, draw);
    }

    private int roomColumns() {
        return lm.runway == null ? lm.cachedScreenWidth
                : columnsBefore(lm.runway.shown(currentScrollPresentation).roomEnd());
    }

    private void drawColumns(GraphicsManager graphics, int first, int end, Runnable draw) {
        if (first >= end) return;
        int screenWidth = lm.cachedScreenWidth;
        boolean cut = first > 0 || end < screenWidth;
        if (cut) graphics.registerCommand((x, y, width, height) -> {
            int[] viewport = new int[4];
            glGetIntegerv(GL_VIEWPORT, viewport);
            int left = Math.ceilDiv(viewport[2] * first, screenWidth);
            glScissor(viewport[0] + left, viewport[1],
                    Math.ceilDiv(viewport[2] * end, screenWidth) - left, viewport[3]);
            glEnable(GL_SCISSOR_TEST);
        });
        draw.run();
        if (cut) graphics.registerCommand((x, y, width, height) -> glDisable(GL_SCISSOR_TEST));
    }

    private void renderPriorityMask(TilePriorityFBO terrain) {
        TilePriorityFBO tileFbo = lm.graphicsManager.getTilePriorityFBO();
        TilemapGpuRenderer tilemapRenderer = lm.graphicsManager.getTilemapGpuRenderer();
        if (tileFbo == null || tilemapRenderer == null) {
            return;
        }

        // TilePriorityFBO already restores both bindings and the viewport. The
        // admitted host path borrows the scene viewport, private targets query GL.
        try {
            if (terrain != null) GraphicsSceneInternalAccess.handOffToMask(terrain, tileFbo);
            else GraphicsSceneInternalAccess.beginSceneTilePriorityPass(lm.graphicsManager, tileFbo);

            glEnable(GL_BLEND);
            glBlendEquation(GL_MAX);
            glBlendFunc(GL_ONE, GL_ONE);

            BackgroundRenderer background = lm.graphicsManager.getBackgroundRenderer();
            if (terrain != null) {
                BackgroundRendererInternalAccess.unpackTerrainPriority(background, terrain.getTextureId());
            } else if (background != null && isBackgroundCompositeCurrent(tilemapRenderer)) {
                // Reuse the completed rear compositor's exact window, scroll,
                // priority and transparency, including reversed plane assignment.
                // A hosted strip's runner stays in front of them.
                if (pendingFboSceneryWidth > 0 && !drawingLinkedStop()) {
                    boolean cut = pendingFboSceneryWidth < pendingFboScreenW;
                    if (cut) {
                        glEnable(GL_SCISSOR_TEST);
                        glScissor(0, 0, pendingFboSceneryWidth, pendingFboScreenH);
                    }
                    try {
                        BackgroundRendererInternalAccess.renderPriorityMask(background);
                    } finally {
                        if (cut) glDisable(GL_SCISSOR_TEST);
                    }
                }
            } else if (currentAdvancedRenderFrameState.reversePlaneAssignment()) {
                // Indexed/outline scene terrain bypasses the rear compositor.
                renderReversedRearHighTiles(true);
            }
            if (terrain == null && !pendingFboSuppressFrontScenery && pendingFboFrontWidth > 0) {
                boolean cut = pendingFboFrontWidth < pendingFboScreenW;
                if (cut) {
                    glEnable(GL_SCISSOR_TEST);
                    glScissor(0, 0, pendingFboFrontWidth, pendingFboScreenH);
                }
                applyForegroundScrollFeatures(tilemapRenderer);
                enableForegroundPerColumnVScroll(tilemapRenderer);
                tilemapRenderer.render(
                        foregroundPlaneSource(currentAdvancedRenderFrameState),
                        pendingFboScreenW,
                        pendingFboScreenH,
                        0, 0, pendingFboScreenW, pendingFboScreenH,
                        pendingFboFgWorldOffsetX,
                        pendingFboFgWorldOffsetY,
                        lm.graphicsManager.getPatternAtlasWidth(),
                        lm.graphicsManager.getPatternAtlasHeight(),
                        pendingFboAtlasId,
                        pendingFboPaletteId,
                        0, 1, pendingFgVerticalWrap, true, false, 0.0f);
                if (cut) glDisable(GL_SCISSOR_TEST);
            }
            lm.graphicsManager.executeCapturedCommands(
                    () -> dispatchSpecialRenderEffects(SpecialRenderEffectStage.SPRITE_PRIORITY_MASK, pendingFrameCounter),
                    Math.round(pendingFboFgWorldOffsetX),
                    Math.round(pendingFboFgWorldOffsetY),
                    pendingFboScreenW,
                    pendingFboScreenH);
        } finally {
            try { tileFbo.end(); }
            finally {
                glBlendEquation(GL_FUNC_ADD);
                glDisable(GL_BLEND);
            }
        }
    }

    private final GLCommand bgTilePassCommand = new GLCommand(GLCommand.CommandType.CUSTOM, (cx, cy, cw, ch) -> {
        BackgroundRenderer bgRenderer = lm.graphicsManager.getBackgroundRenderer();
        TilemapGpuRenderer tilemapRenderer = lm.graphicsManager.getTilemapGpuRenderer();
        if (bgRenderer == null || tilemapRenderer == null
                || !tilemapRenderer.isBackgroundContentGenerationCurrent(
                        pendingBgTilePassContentGeneration)) {
            return;
        }
        int savedShimmerStyle = tilemapRenderer.getShimmerStyle();
        try {
            boolean projected = pendingBgProjectionPeriod > 0;
            int tileHeight = projected ? pendingBgProjectionHeight : pendingBgTilePassRenderHeight;
            int tileViewportY = BackgroundRendererInternalAccess.beginSceneTilePass(
                    bgRenderer, pendingBgTilePassRenderWidth, tileHeight, projected);
            tilemapRenderer.setShimmerState(pendingFrameCounter, 0);
            try {
                Integer atlasId = lm.graphicsManager.getPatternAtlasTextureId();
                Integer paletteId = lm.graphicsManager.getCombinedPaletteTextureId();
                Integer underwaterPaletteId = lm.graphicsManager.getUnderwaterPaletteTextureId();
                boolean useUnderwaterPalette = pendingBgTilePassHasWater && underwaterPaletteId != null;
                if (atlasId != null && paletteId != null) {
                    if (projected) {
                        BackgroundRendererInternalAccess.prepareTileProjection(
                                bgRenderer, tilemapRenderer, pendingBgTilePassHScrollView,
                                pendingBgVScrollView, pendingBgVScrollColumnView,
                                pendingBgProjectionPeriod, pendingBgTilePassRenderHeight,
                                -pendingBgShaderScrollMidpoint - pendingBgShaderExtraBuffer, pendingBgVOffset,
                                currentShimmerStyle, pendingBgShimmerWaterline);
                    } else if (pendingBgTilePassPerLineScroll) {
                        bgRenderer.uploadHScroll(pendingBgTilePassHScrollView);
                        tilemapRenderer.enablePerLineScroll(
                                bgRenderer.getHScrollTextureId(), pendingBgTilePassHScrollView.size(),
                                pendingBgTilePassVdpWrapWidth, pendingBgTilePassNametableBase,
                                pendingBgTilePassPerLineScrollSampleYOffsetPx);
                    }
                    tilemapRenderer.setUpperBandWrap(
                            pendingBgTilePassUpperBandWrapHeightPx,
                            pendingBgTilePassUpperBandWrapWidthTiles);
                    tilemapRenderer.setBackgroundRenderRingBaseOverride(
                            pendingBgTilePassRingBaseXTiles,
                            pendingBgTilePassRingBaseYTiles,
                            pendingBgTilePassContentGeneration);
                    tilemapRenderer.render(
                            backgroundPlaneSource(currentAdvancedRenderFrameState),
                            pendingBgTilePassRenderWidth,
                            tileHeight,
                            0, tileViewportY,
                            pendingBgTilePassRenderWidth,
                            tileHeight,
                            pendingBgTilePassBgTilemapWorldOffsetX,
                            (float) pendingBgTilePassAlignedBgY,
                            lm.graphicsManager.getPatternAtlasWidth(),
                            lm.graphicsManager.getPatternAtlasHeight(),
                            atlasId, paletteId,
                            underwaterPaletteId != null ? underwaterPaletteId : 0,
                            -2, true, false, useUnderwaterPalette,
                            pendingBgTilePassFboWaterlineY);
                    completedBgTilePassFrame = pendingFrameCounter;
                    completedBgTilePassSourceGeneration = pendingBgTilePassContentGeneration;
                    completedBgTilePassCurrentGeneration = tilemapRenderer.getBackgroundContentGeneration();
                }
            } finally {
                tilemapRenderer.setShimmerState(pendingFrameCounter, savedShimmerStyle);
            }
        } finally {
            try {
                bgRenderer.endTilePass();
            } finally {
                lm.graphicsManager.setUseUnderwaterPaletteForBackground(false);
            }
        }
    });

    private static void restoreFramebufferBindings(int drawFbo, int readFbo) {
        com.openggf.platform.gl.GL.glBindFramebuffer(com.openggf.platform.gl.GL.GL_DRAW_FRAMEBUFFER, drawFbo);
        com.openggf.platform.gl.GL.glBindFramebuffer(com.openggf.platform.gl.GL.GL_READ_FRAMEBUFFER, readFbo);
    }

    static final class FrameCommandPool {
        private final ArrayDeque<FrameCommand> available = new ArrayDeque<>();
        private final Set<FrameCommand> outstanding = Collections.newSetFromMap(new IdentityHashMap<>());

        FrameCommand obtain(LevelRenderer owner, FrameCommand.Kind kind) {
            FrameCommand command = available.pollLast();
            if (command == null) command = new FrameCommand(this);
            command.leased = true;
            command.cancelled = false;
            outstanding.add(command);
            command.capture(owner, kind);
            return command;
        }

        FrameCommand obtainForTesting(int[] viewport, int[] scroll) {
            return obtainForTesting(viewport, scroll, null);
        }

        FrameCommand obtainForTesting(int[] viewport, int[] scroll, short[] shortScroll) {
            return obtainForTesting(viewport, scroll, shortScroll, (short[]) null);
        }

        FrameCommand obtainForTesting(int[] viewport, int[] scroll, short[] shortScroll,
                                      short[] columnShortScroll) {
            return obtainForTesting(viewport, scroll, shortScroll, columnShortScroll,
                    FrameCommand.Kind.TEST, false);
        }

        FrameCommand obtainForTesting(int[] viewport, int[] scroll, short[] shortScroll, FrameCommand.Kind kind) {
            return obtainForTesting(viewport, scroll, shortScroll, null, kind, false);
        }

        FrameCommand obtainForTesting(int[] viewport, int[] scroll, short[] shortScroll,
                                      FrameCommand.Kind kind, boolean verticalWrap) {
            return obtainForTesting(viewport, scroll, shortScroll, null, kind, verticalWrap);
        }

        private FrameCommand obtainForTesting(int[] viewport, int[] scroll, short[] shortScroll,
                                              short[] columnShortScroll, FrameCommand.Kind kind,
                                              boolean verticalWrap) {
            FrameCommand command = available.pollLast();
            if (command == null) command = new FrameCommand(this);
            command.leased = true;
            command.cancelled = false;
            outstanding.add(command);
            command.owner = null;
            command.kind = kind;
            command.bools[6] = verticalWrap;
            System.arraycopy(viewport, 0, command.viewport, 0, 4);
            command.setScroll0(scroll);
            command.setShort0(shortScroll);
            command.setShort1(columnShortScroll);
            return command;
        }

        void cancelOutstanding() {
            for (FrameCommand command : outstanding) command.cancelForReset();
            outstanding.clear();
        }

        private void onDiscard(FrameCommand command) { outstanding.remove(command); }
        private void release(FrameCommand command) { available.addLast(command); }
    }

    static final class FrameCommand implements GLCommandable {
        enum Kind { WATER, BG_ENSURE, BG_RENDER, FG_LOW, FG_HIGH, FG_BOTH, REVERSED_REAR_HIGH, REVERSED_REAR_ALL, HIGH_FBO, BG_TILE, CONSUMED, TEST }

        private final FrameCommandPool pool;
        private final int[] viewport = new int[4];
        private final int[] ints = new int[26];
        private final float[] floats = new float[18];
        private final boolean[] bools = new boolean[8];
        private final Object[] refs = new Object[9];
        private int[] scroll0;
        private short[] short0;
        private short[] short1;
        private int scroll0Length;
        private int short0Length;
        private int short1Length;
        private boolean scroll0Present;
        private boolean short0Present;
        private boolean short1Present;
        private final IntIndexedView scroll0View = new IntIndexedView() {
            @Override public int size() { return scroll0Length; }
            @Override public int get(int index) { return scrollAt(index); }
        };
        private final ShortIndexedView short0View = new ShortIndexedView() {
            @Override public int size() { return short0Length; }
            @Override public short get(int index) { return shortScrollAt(index); }
        };
        private final ShortIndexedView short1View = new ShortIndexedView() {
            @Override public int size() { return short1Length; }
            @Override public short get(int index) {
                if (index < 0 || index >= short1Length) throw new IndexOutOfBoundsException(index);
                return short1[index];
            }
        };
        private LevelRenderer owner;
        private Kind kind;
        private FrameCommand pairedLow, pairedHigh, pairedMask;
        private GraphicsSceneInternalAccess.TerrainOverlay pairedOverlay;
        private boolean leased;
        private boolean cancelled;

        private FrameCommand(FrameCommandPool pool) { this.pool = pool; }

        private FrameCommand preceding(GraphicsManager graphics, int offset, Kind expected) {
            return GraphicsSceneInternalAccess.queuedFromEnd(graphics, offset) instanceof FrameCommand command
                    && command.kind == expected && command.owner == owner ? command : null;
        }

        /** Only an explicitly compatible tile replay may sit between the visible priorities. */
        private void pairTerrain(GraphicsManager graphics) {
            FrameCommand mask = preceding(graphics, 0, Kind.HIGH_FBO);
            if (mask == null) return;
            var overlay = GraphicsSceneInternalAccess.queuedFromEnd(graphics, 1)
                    instanceof GraphicsSceneInternalAccess.TerrainOverlay replay ? replay : null;
            int lowIndex = overlay == null ? 1 : 2;
            FrameCommand low = preceding(graphics, lowIndex, Kind.FG_LOW);
            FrameCommand bg = preceding(graphics, lowIndex + 1, Kind.BG_RENDER);
            if (low == null || bg == null || preceding(graphics, lowIndex + 2, Kind.BG_TILE) == null
                    || !owner.sameForegroundInputs() || !low.sameScrollAs(this)) return;
            bg.pairedOverlay = overlay;
            bg.pairedLow = low;
            bg.pairedHigh = this;
            // An overlay may draw its own alpha. The mask also has independent
            // scenery suppression and may have been captured after a camera change.
            if (overlay == null && owner.maskMatchesForeground() && mask.sameScrollAs(low)) {
                bg.pairedMask = mask;
            }
        }

        private boolean sameScrollAs(FrameCommand high) {
            if (advancedState != high.advancedState || bools[6] != high.bools[6]
                    || scroll0Present != high.scroll0Present || short0Present != high.short0Present
                    || scroll0Length != high.scroll0Length || short0Length != high.short0Length) return false;
            for (int i = 0; i < scroll0Length; i++) if (scroll0[i] != high.scroll0[i]) return false;
            for (int i = 0; i < short0Length; i++) if (short0[i] != high.short0[i]) return false;
            return true;
        }

        private boolean matchesTarget(int[] hostViewport, int width, int height) {
            return ints[7] == width && ints[8] == height && Arrays.equals(viewport, hostViewport);
        }

        private void capture(LevelRenderer r, Kind kind) {
            owner = r;
            this.kind = kind;
            System.arraycopy(r.viewportBuffer, 0, viewport, 0, 4);
            ints[0] = r.lm.frameCounter;
            ints[1] = r.pendingWaterShimmerStyle;
            ints[2] = r.pendingBgRenderWidth;
            ints[3] = r.pendingBgRenderHeight;
            ints[4] = r.pendingBgShaderScrollMidpoint;
            ints[5] = r.pendingBgShaderExtraBuffer;
            ints[6] = r.pendingBgVOffset;
            ints[7] = r.pendingFgScreenW_low;
            ints[8] = r.pendingFgScreenH_low;
            ints[9] = r.pendingFgPriorityPass_low;
            ints[10] = r.pendingFgScreenW_high;
            ints[11] = r.pendingFgScreenH_high;
            ints[12] = r.pendingFgPriorityPass_high;
            ints[13] = r.pendingFboScreenW;
            ints[14] = r.pendingFboScreenH;
            ints[15] = r.pendingBgTilePassRenderWidth;
            ints[16] = r.pendingBgTilePassRenderHeight;
            ints[17] = r.pendingBgTilePassAlignedBgY;
            ints[18] = r.currentShimmerStyle;
            ints[19] = r.pendingBgTilePassRingBaseXTiles;
            ints[20] = r.pendingBgTilePassRingBaseYTiles;
            ints[21] = r.pendingBgTilePassContentGeneration;
            ints[22] = r.pendingBgProjectionPeriod;
            ints[23] = r.pendingBgProjectionHeight;
            ints[24] = r.pendingFboSceneryWidth;
            ints[25] = r.pendingFboFrontWidth;
            floats[0] = r.pendingWaterlineScreenY;
            floats[1] = r.pendingFgWorldOffsetX_low;
            floats[2] = r.pendingFgWorldOffsetY_low;
            floats[3] = r.pendingFgWaterlineScreenY_low;
            floats[4] = r.pendingFgWorldOffsetX_high;
            floats[5] = r.pendingFgWorldOffsetY_high;
            floats[6] = r.pendingFgWaterlineScreenY_high;
            floats[7] = r.pendingFboFgWorldOffsetX;
            floats[8] = r.pendingFboFgWorldOffsetY;
            floats[9] = r.pendingBgTilePassFboWaterlineY;
            floats[10] = r.pendingBgTilePassBgTilemapWorldOffsetX;
            floats[11] = r.pendingBgTilePassVdpWrapWidth;
            floats[12] = r.pendingBgTilePassNametableBase;
            floats[13] = r.pendingBgTilePassPerLineScrollSampleYOffsetPx;
            floats[14] = r.pendingBgTilePassUpperBandWrapHeightPx;
            floats[15] = r.pendingBgTilePassUpperBandWrapWidthTiles;
            floats[16] = r.pendingBgShimmerWaterline;
            bools[0] = r.pendingSuppressUnderwaterPalette;
            bools[1] = r.pendingBgPerLineScroll;
            bools[2] = r.pendingFgUseUnderwater_low;
            bools[3] = r.pendingFgUseUnderwater_high;
            bools[4] = r.pendingBgTilePassHasWater;
            bools[5] = r.pendingBgTilePassPerLineScroll;
            bools[6] = r.retainedPlane(foregroundPlaneSource(r.currentAdvancedRenderFrameState)) != null
                    || (r.cinematicFullScroll != null
                        ? r.cinematicFullScroll.backgroundBuildParameters().foregroundVerticalWrap()
                            || r.cinematicFullScroll.backgroundBuildParameters().foregroundRingRows() > 0
                        : r.lm.foregroundPlaneWrapsVertically());
            bools[7] = r.pendingFboSuppressFrontScenery;
            refs[0] = r.pendingFgAtlasId_low;
            refs[1] = r.pendingFgPaletteId_low;
            refs[2] = r.pendingFgUnderwaterPaletteId_low;
            refs[3] = r.pendingFgAtlasId_high;
            refs[4] = r.pendingFgPaletteId_high;
            refs[5] = r.pendingFgUnderwaterPaletteId_high;
            refs[6] = r.pendingFboAtlasId;
            refs[7] = r.pendingFboPaletteId;
            refs[8] = r.pendingBgColumns;
            advancedState = r.currentAdvancedRenderFrameState;
            scroll0Length = 0;
            short0Length = 0;
            short1Length = 0;
            scroll0Present = false;
            short0Present = false;
            short1Present = false;

            switch (kind) {
                case BG_RENDER -> {
                    setScroll0(r.pendingBgHScrollData);
                    if (r.pendingBgProjectionPeriod == 0) {
                        setShort0(r.pendingBgVScrollData);
                        setShort1(r.pendingBgVScrollColumnData);
                    }
                }
                case FG_LOW, FG_HIGH, FG_BOTH, REVERSED_REAR_HIGH, REVERSED_REAR_ALL, HIGH_FBO -> {
                    setScroll0(r.presentationHScroll());
                    setShort0(r.presentationForegroundColumns());
                }
                case BG_TILE -> {
                    setScroll0(r.pendingBgTilePassHScrollData);
                    if (r.pendingBgProjectionPeriod > 0) {
                        setShort0(r.pendingBgVScrollData);
                        setShort1(r.pendingBgVScrollColumnData);
                    }
                }
                default -> { }
            }
        }

        private AdvancedRenderFrameState advancedState;

        private void load() {
            LevelRenderer r = owner;
            System.arraycopy(viewport, 0, r.viewportBuffer, 0, 4);
            r.pendingFrameCounter = ints[0];
            r.pendingWaterShimmerStyle = ints[1];
            r.pendingBgRenderWidth = ints[2];
            r.pendingBgRenderHeight = ints[3];
            r.pendingBgShaderScrollMidpoint = ints[4];
            r.pendingBgShaderExtraBuffer = ints[5];
            r.pendingBgVOffset = ints[6];
            r.pendingFgScreenW_low = ints[7];
            r.pendingFgScreenH_low = ints[8];
            r.pendingFgPriorityPass_low = ints[9];
            r.pendingFgScreenW_high = ints[10];
            r.pendingFgScreenH_high = ints[11];
            r.pendingFgPriorityPass_high = ints[12];
            r.pendingFboScreenW = ints[13];
            r.pendingFboScreenH = ints[14];
            r.pendingBgTilePassRenderWidth = ints[15];
            r.pendingBgTilePassRenderHeight = ints[16];
            r.pendingBgTilePassAlignedBgY = ints[17];
            r.currentShimmerStyle = ints[18];
            r.pendingBgTilePassRingBaseXTiles = ints[19];
            r.pendingBgTilePassRingBaseYTiles = ints[20];
            r.pendingBgTilePassContentGeneration = ints[21];
            r.pendingBgProjectionPeriod = ints[22];
            r.pendingBgProjectionHeight = ints[23];
            r.pendingFboSceneryWidth = ints[24];
            r.pendingFboFrontWidth = ints[25];
            r.pendingWaterlineScreenY = floats[0];
            r.pendingFgWorldOffsetX_low = floats[1];
            r.pendingFgWorldOffsetY_low = floats[2];
            r.pendingFgWaterlineScreenY_low = floats[3];
            r.pendingFgWorldOffsetX_high = floats[4];
            r.pendingFgWorldOffsetY_high = floats[5];
            r.pendingFgWaterlineScreenY_high = floats[6];
            r.pendingFboFgWorldOffsetX = floats[7];
            r.pendingFboFgWorldOffsetY = floats[8];
            r.pendingBgTilePassFboWaterlineY = floats[9];
            r.pendingBgTilePassBgTilemapWorldOffsetX = floats[10];
            r.pendingBgTilePassVdpWrapWidth = floats[11];
            r.pendingBgTilePassNametableBase = floats[12];
            r.pendingBgTilePassPerLineScrollSampleYOffsetPx = floats[13];
            r.pendingBgTilePassUpperBandWrapHeightPx = floats[14];
            r.pendingBgTilePassUpperBandWrapWidthTiles = floats[15];
            r.pendingBgShimmerWaterline = floats[16];
            r.pendingSuppressUnderwaterPalette = bools[0];
            r.pendingBgPerLineScroll = bools[1];
            r.pendingFgUseUnderwater_low = bools[2];
            r.pendingFgUseUnderwater_high = bools[3];
            r.pendingBgTilePassHasWater = bools[4];
            r.pendingBgTilePassPerLineScroll = bools[5];
            r.pendingFgVerticalWrap = bools[6];
            r.pendingFboSuppressFrontScenery = bools[7];
            r.pendingFgAtlasId_low = (Integer) refs[0];
            r.pendingFgPaletteId_low = (Integer) refs[1];
            r.pendingFgUnderwaterPaletteId_low = (Integer) refs[2];
            r.pendingFgAtlasId_high = (Integer) refs[3];
            r.pendingFgPaletteId_high = (Integer) refs[4];
            r.pendingFgUnderwaterPaletteId_high = (Integer) refs[5];
            r.pendingFboAtlasId = (Integer) refs[6];
            r.pendingFboPaletteId = (Integer) refs[7];
            r.pendingBgColumns = (com.openggf.game.internal.BackgroundColumnRemap.Columns) refs[8];
            r.currentAdvancedRenderFrameState = advancedState;
            switch (kind) {
                case BG_RENDER -> {
                    r.pendingBgHScrollView = scroll0Present ? scroll0View : null;
                    r.pendingBgVScrollView = short0Present ? short0View : null;
                    r.pendingBgVScrollColumnView = short1Present ? short1View : null;
                }
                case FG_LOW, FG_HIGH, FG_BOTH, REVERSED_REAR_HIGH, REVERSED_REAR_ALL, HIGH_FBO -> {
                    r.pendingFgHScrollView = scroll0Present ? scroll0View : null;
                    r.pendingFgDefaultVScrollView = short0Present ? short0View : null;
                }
                case BG_TILE -> {
                    r.pendingBgTilePassHScrollView = scroll0Present ? scroll0View : null;
                    r.pendingBgVScrollView = short0Present ? short0View : null;
                    r.pendingBgVScrollColumnView = short1Present ? short1View : null;
                }
                default -> { }
            }
        }

        @Override
        public void execute(int cameraX, int cameraY, int cameraWidth, int cameraHeight) {
            try {
                if (owner == null || kind == Kind.TEST || kind == Kind.CONSUMED) return;
                load();
                switch (kind) {
                    case WATER -> owner.waterShaderSetupCommand.execute(cameraX, cameraY, cameraWidth, cameraHeight);
                    case BG_ENSURE -> owner.bgEnsureCapacityCommand.execute(cameraX, cameraY, cameraWidth, cameraHeight);
                    case BG_RENDER -> {
                        if (pairedLow != null && owner.renderLogicalTerrain(pairedLow, pairedMask, pairedOverlay)) {
                            pairedLow.kind = pairedHigh.kind = Kind.CONSUMED;
                        } else {
                            owner.renderBackgroundWithScroll(false, false);
                            if (pairedMask != null && owner.canCombineDesktopForeground(pairedLow, pairedHigh)) {
                                // Each descriptor has one priority. Draw both after the mask
                                // so the last tile draw still binds the visible palette and viewport.
                                pairedLow.kind = Kind.CONSUMED;
                                pairedHigh.kind = Kind.FG_BOTH;
                            }
                        }
                    }
                    case FG_LOW -> owner.renderForeground(false, owner.pendingFgPriorityPass_low);
                    case FG_BOTH -> owner.renderForeground(false, -1);
                    case FG_HIGH -> owner.fgTilemapPassHighCommand.execute(cameraX, cameraY, cameraWidth, cameraHeight);
                    case REVERSED_REAR_HIGH -> owner.reversedRearHighCommand.execute(cameraX, cameraY, cameraWidth, cameraHeight);
                    case REVERSED_REAR_ALL -> owner.renderReversedRearTiles(false, -1);
                    case HIGH_FBO -> owner.renderPriorityMask(null);
                    case BG_TILE -> owner.bgTilePassCommand.execute(cameraX, cameraY, cameraWidth, cameraHeight);
                    case TEST, CONSUMED -> { }
                }
            } finally { discard(); }
        }

        @Override
        public void discard() {
            if (!leased && !cancelled) return;
            if (leased) pool.onDiscard(this);
            leased = false;
            cancelled = false;
            owner = null;
            pairedLow = pairedHigh = pairedMask = null;
            pairedOverlay = null;
            advancedState = null;
            pool.release(this);
        }

        private void cancelForReset() {
            if (!leased) return;
            leased = false;
            cancelled = true;
            owner = null;
            pairedLow = pairedHigh = pairedMask = null;
            pairedOverlay = null;
            advancedState = null;
        }

        private void setScroll0(int[] source) {
            scroll0Present = source != null;
            scroll0Length = source == null ? 0 : source.length;
            if (scroll0Length == 0) return;
            if (scroll0 == null || scroll0.length < scroll0Length) {
                int capacity = scroll0 == null ? scroll0Length : Math.max(scroll0Length, scroll0.length * 2);
                scroll0 = new int[capacity];
            }
            System.arraycopy(source, 0, scroll0, 0, scroll0Length);
        }

        private void setShort0(short[] source) {
            short0Present = source != null;
            short0Length = source == null ? 0 : source.length;
            if (short0Length == 0) return;
            if (short0 == null || short0.length < short0Length) {
                int capacity = short0 == null ? short0Length : Math.max(short0Length, short0.length * 2);
                short0 = new short[capacity];
            }
            System.arraycopy(source, 0, short0, 0, short0Length);
        }

        private void setShort1(short[] source) {
            short1Present = source != null;
            short1Length = source == null ? 0 : source.length;
            if (short1Length == 0) return;
            if (short1 == null || short1.length < short1Length) {
                int capacity = short1 == null ? short1Length : Math.max(short1Length, short1.length * 2);
                short1 = new short[capacity];
            }
            System.arraycopy(source, 0, short1, 0, short1Length);
        }

        int viewportAt(int index) { return viewport[index]; }
        int scrollAt(int index) {
            if (index < 0 || index >= scroll0Length) throw new IndexOutOfBoundsException(index);
            return scroll0[index];
        }
        short shortScrollAt(int index) {
            if (index < 0 || index >= short0Length) throw new IndexOutOfBoundsException(index);
            return short0[index];
        }
        short columnShortScrollAt(int index) {
            if (index < 0 || index >= short1Length) throw new IndexOutOfBoundsException(index);
            return short1[index];
        }
        int scrollLength() { return scroll0Length; }
        int shortScrollLength() { return short0Length; }
        int columnShortScrollLength() { return short1Length; }
        int scrollCapacity() { return scroll0 == null ? 0 : scroll0.length; }
        int shortScrollCapacity() { return short0 == null ? 0 : short0.length; }
        int columnShortScrollCapacity() { return short1 == null ? 0 : short1.length; }
        Object viewportBackingIdentity() { return viewport; }
        Object scrollBackingIdentity() { return scroll0; }
        Object shortScrollBackingIdentity() { return short0; }
        Object columnShortScrollBackingIdentity() { return short1; }
        boolean isCancelledForTesting() { return cancelled; }
        boolean isLeasedForTesting() { return leased; }
        boolean verticalWrapForTesting() { return bools[6]; }
    }

    LevelRenderer(LevelManager levelManager) {
        this.lm = levelManager;
    }

    /** Allocation-free source routing for the universal tilemap hot path. */
    static TilemapGpuRenderer.Layer foregroundPlaneSource(AdvancedRenderFrameState state) {
        return state.reversePlaneAssignment()
                ? TilemapGpuRenderer.Layer.BACKGROUND
                : TilemapGpuRenderer.Layer.FOREGROUND;
    }

    static TilemapGpuRenderer.Layer backgroundPlaneSource(AdvancedRenderFrameState state) {
        return state.reversePlaneAssignment()
                ? TilemapGpuRenderer.Layer.FOREGROUND
                : TilemapGpuRenderer.Layer.BACKGROUND;
    }

    static float foregroundVScroll(AdvancedRenderFrameState state, float defaultValue) {
        return state.hasForegroundVScrollOverride() ? state.foregroundVScrollOverride() : defaultValue;
    }

    static float backgroundVScroll(AdvancedRenderFrameState state, float defaultValue) {
        return state.hasBackgroundVScrollOverride() ? state.backgroundVScrollOverride() : defaultValue;
    }

    private boolean isBackgroundCompositeCurrent(TilemapGpuRenderer tilemapRenderer) {
        return completedBgTilePassFrame == pendingFrameCounter
                && completedBgTilePassSourceGeneration == pendingBgTilePassContentGeneration
                && tilemapRenderer.isBackgroundContentGenerationCurrent(
                        completedBgTilePassCurrentGeneration);
    }

    void setBackgroundCompositeStateForTesting(int pendingFrame, int pendingSourceGeneration,
            int completedFrame, int completedSourceGeneration, int completedCurrentGeneration) {
        pendingFrameCounter = pendingFrame;
        pendingBgTilePassContentGeneration = pendingSourceGeneration;
        completedBgTilePassFrame = completedFrame;
        completedBgTilePassSourceGeneration = completedSourceGeneration;
        completedBgTilePassCurrentGeneration = completedCurrentGeneration;
    }

    boolean isBackgroundCompositeCurrentForTesting(TilemapGpuRenderer renderer) {
        return isBackgroundCompositeCurrent(renderer);
    }

    /** Returns the AdvancedRenderFrameState resolved for the current frame. */
    public AdvancedRenderFrameState getCurrentAdvancedRenderFrameState() {
        return currentAdvancedRenderFrameState;
    }

    final LevelSpritePresentation.Tables spriteTables = new LevelSpritePresentation.Tables();
    final LevelMotionPackets motionPackets = new LevelMotionPackets();
    final LevelMotionHistory motionHistory = new LevelMotionHistory();
    final java.util.Map<MotionCut, Long> motionCuts = new java.util.HashMap<>();
    long motionCutOrdinal;
    LevelMotionHistory.Offer motionOffer;
    boolean motionScope;
    /** Diagnostics only: what the last live picture did with its selection. */
    enum MotionOutcome { NOT_DRAWN, LATEST, INACTIVE, PRIMING, UNSUPPORTED_SCENE, STALE, SNAPPED, BLENDED }
    MotionOutcome motionOutcome = MotionOutcome.NOT_DRAWN;
    boolean motionRequestedBlend;
    long motionBlendedPictures;
    private boolean motionAdopted;
    private int motionObservedFrame;
    private com.openggf.graphics.SpriteMotionProjection motionSpriteProjection;
    final ActEndRunOff runOff = new ActEndRunOff();
    final LevelBoundsMaskTransition boundsMask = new LevelBoundsMaskTransition();
    private boolean preparingSpritePresentation;
    private SpritePresentation.Frame liveSpriteFrame;
    private LevelScrollPresentation currentScrollPresentation;
    private LevelScrollPresentation nativeCompetitionScroll;

    boolean supportsMotion() {
        if (lm.level == null || lm.camera == null || lm.graphicsManager == null || lm.parallaxManager == null
                || lm.gameModule == null || lm.authoringView || lm.hasContributedZoneRuntime()
                || cinematicDraw || cinematicScroll != null || nativeCompetitionScroll != null) return false;
        var profile = lm.gameModule.getLevelInitProfile();
        if (!(profile instanceof com.openggf.game.internal.LevelMotionPresentation)
                || profile.getClass().getClassLoader() != LevelRenderer.class.getClassLoader()) return false;
        if (lm.gameModule.getBonusStageProvider().getActiveType() != com.openggf.game.BonusStageType.NONE
                || lm.gameModule.getSpecialStageProvider().isInitialized()) return false;
        if (!com.openggf.game.render.SpecialRenderMotionPolicy.permitsScene(
                GameServices.specialRenderEffectRegistryOrNull(),
                new SpecialRenderEffectContext(lm.camera, lm.frameCounter, lm, lm.graphicsManager))) return false;
        var runtime = presentationRuntime();
        return runtime == null || runtime.scenePolicies().isEmpty();
    }

    private LevelMotionPair.Metadata motionMetadata() {
        var camera = lm.camera;
        return new LevelMotionPair.Metadata(camera.getXCopy(), camera.getYCopy(), lm.cachedScreenWidth,
                lm.cachedScreenHeight, camera.getFastScrollCap(), camera.didWrapLastFrame(),
                com.openggf.camera.CameraMotionInternalAccess.forcedRecentreSerial(camera));
    }
    private java.util.Map<MotionCut, Long> motionCutSnapshot() {
        return java.util.Map.copyOf(motionCuts);
    }
    private void retireMotionCuts(SpriteManager sprites, com.openggf.graphics.MotionPacket motion) {
        motionCuts.keySet().removeIf(cut -> {
            if (cut instanceof MotionCut.Camera || motion.owners().keySet().stream().anyMatch(cut::matches)) return false;
            return switch (cut) {
                case MotionCut.Camera ignored -> false;
                case MotionCut.ObjectOwner owner -> lm.objectManager == null
                        || lm.objectManager.objectQuery().resolve(owner.id()).isEmpty();
                case MotionCut.Player player -> sprites == null || sprites.getMainPlayable() != player.incarnation()
                        && sprites.getRegisteredSidekicks().stream().noneMatch(sprite -> sprite == player.incarnation());
            };
        });
    }

    private boolean usesPublishedPicture() {
        return LevelSpritePresentation.enabled(lm) || (spriteTables.publishedScroll() != null
                && LevelSpritePresentation.usesServicePicture(lm));
    }

    void observeMotionService(SpriteManager sprites, boolean active) {
        if (!active || !supportsMotion()) { invalidateMotion(); return; }
        motionPackets.active = true;
        LevelMotionPackets.Picture picture;
        if (usesPublishedPicture()) {
            picture = motionPackets.forFrame(spriteTables.published());
            if (picture == null || picture.sample().scroll() != spriteTables.publishedScroll()) {
                motionHistory.invalidate();
                return;
            }
        } else {
            currentTraceVisibility = TraceRenderVisibility.fromConfig(lm.configService);
            resolveAdvancedRenderFrameState(lm.frameCounter);
            var scroll = LevelScrollPresentation.capture(lm, currentAdvancedRenderFrameState);
            var metadata = motionMetadata();
            var cuts = motionCutSnapshot();
            var capture = com.openggf.graphics.SpriteMotionInternalAccess.collect(lm.graphicsManager,
                    lm.camera.getXWithShake(), lm.camera.getYWithShake(), () -> captureSceneSpriteTable(sprites));
            picture = new LevelMotionPackets.Picture(capture.frame(),
                    new LevelMotionPair.Sample(capture.motion(), scroll, metadata, cuts));
        }
        motionHistory.observe(picture);
        retireMotionCuts(sprites, picture.sample().motion());
        motionObservedFrame = lm.frameCounter;
    }
    void invalidateMotion() {
        motionHistory.invalidate();
        motionPackets.active = false;
        motionPackets.clear();
        motionCuts.clear();
        motionOffer = null;
        clearMotionDraw();
        if (lm != null && lm.graphicsManager != null) com.openggf.graphics.SpriteMotionInternalAccess.clearProjection(lm.graphicsManager);
    }
    private void adoptMotion() {
        if (!motionScope) return;
        if (!motionRequestedBlend) { motionOutcome = MotionOutcome.LATEST; }
        else if (!motionPackets.active) { motionOutcome = MotionOutcome.INACTIVE; }
        else if (!supportsMotion()) { motionOutcome = MotionOutcome.UNSUPPORTED_SCENE; }
        else if (motionOffer == null) { motionOutcome = MotionOutcome.PRIMING; }
        if (motionOffer == null || !motionPackets.active || !supportsMotion() || motionObservedFrame != lm.frameCounter) {
            if (motionRequestedBlend && motionOffer != null && motionPackets.active && supportsMotion())
                motionOutcome = MotionOutcome.STALE;
            return;
        }
        if (usesPublishedPicture() && spriteTables.published() != motionOffer.frame()) {
            if (motionRequestedBlend) motionOutcome = MotionOutcome.STALE;
            return;
        }
        if (motionRequestedBlend) {
            motionOutcome = motionOffer.sprites() == null ? MotionOutcome.SNAPPED : MotionOutcome.BLENDED;
            if (motionOffer.sprites() != null) motionBlendedPictures++;
        }
        motionAdopted = true;
        currentScrollPresentation = motionOffer.scroll();
        liveSpriteFrame = motionOffer.frame();
        motionSpriteProjection = motionOffer.sprites();
        com.openggf.graphics.SpriteMotionInternalAccess.installCameraOffset(lm.graphicsManager,
                motionSpriteProjection == null ? null : motionOffer.camera());
    }
    void clearMotionDraw() {
        if (motionAdopted) { currentScrollPresentation = null; liveSpriteFrame = null; }
        motionAdopted = false;
        motionSpriteProjection = null;
    }
    private void drawPresentedSprites(SpritePresentation.Frame frame, int cameraX, int cameraY,
                                      java.util.function.Predicate<SpritePresentation.Layer> visible) {
        int flushInset = CameraPresentationAccess.inset(lm.camera, lm.camera.getX()
                + com.openggf.graphics.SpriteMotionInternalAccess.cameraOffset(lm.graphicsManager).x());
        // At a bound the last completed picture can have a different margin
        // from the live camera that GraphicsManager.flush will subtract.
        var picture = motionAdopted ? motionOffer.scroll() : scrollForDraw();
        int inset = picture != null && !cinematicDraw && CameraPresentationAccess.hasMargin(lm.camera)
                ? CameraPresentationAccess.inset(lm.camera, picture.registers().cameraX()) : flushInset;
        int originX = cameraX + inset - flushInset;
        if (motionSpriteProjection == null) {
            com.openggf.level.render.SpritePresentationRenderer.drawNative(lm.graphicsManager, frame,
                    originX, cameraY, visible, presentationRuntime(), inset);
        } else {
            com.openggf.graphics.SpriteMotionInternalAccess.withProjection(lm.graphicsManager, motionSpriteProjection,
                    () -> com.openggf.level.render.SpritePresentationRenderer.drawNative(lm.graphicsManager, frame,
                            originX, cameraY, visible, presentationRuntime(), inset));
        }
    }

    private com.openggf.game.internal.RetainedPlaneDescriptorSource nativeViewPlanes;

    void withNativeCompetitionView(NativeCompetitionRenderer.View view, Runnable draw) {
        if (nativeCompetitionScroll != null) throw new IllegalStateException("Nested native competition view");
        var camera = lm.camera;
        var previousScroll = currentScrollPresentation;
        var previousMode = currentAdvancedRenderFrameState;
        var projection = new Camera(lm.configService);
        projection.restore(view.camera(), camera.getFocusedSprite());
        // Native VSRAM includes the lower view's screen origin. Keep the full
        // screen coordinate system; the final compositor selects its raster rows.
        projection.setY((short) view.foregroundVScroll());
        projection.setYCopy(projection.getY());
        var registers = new LevelScrollPresentation.Registers(projection.getX(), projection.getY(),
                projection.getXWithShake(), (short) view.foregroundVScroll(),
                (short) view.backgroundVScroll(), view.backgroundX(), view.backgroundPeriod(),
                false, true, false, false, (short) 0, false, (short) 0,
                new com.openggf.graphics.ArenaMaskState(0, NativeCompetitionRenderer.WIDTH, 0));
        nativeCompetitionScroll = new LevelScrollPresentation(registers, view.horizontalScroll(),
                null, null, null, null);
        lm.camera = projection;
        // The tile passes span the display's cached size. A native view is always 320 columns:
        // at a wider logical width they would squeeze that many columns into its 320.
        int previousWidth = lm.cachedScreenWidth, previousHeight = lm.cachedScreenHeight;
        lm.cachedScreenWidth = NativeCompetitionRenderer.WIDTH;
        lm.cachedScreenHeight = view.horizontalScroll().length;
        var background = lm.graphicsManager.getBackgroundRenderer();
        if (background != null) com.openggf.level.render.BackgroundRendererWidth.pin(background, NativeCompetitionRenderer.WIDTH);
        nativeViewPlanes = view.planes();
        lm.tilemapManager.setRetainedPlaneOverride(view.planes());
        try { draw.run(); }
        finally {
            lm.camera = camera;
            nativeCompetitionScroll = null;
            nativeViewPlanes = null;
            lm.cachedScreenWidth = previousWidth;
            if (background != null) com.openggf.level.render.BackgroundRendererWidth.pin(background, 0);
            lm.cachedScreenHeight = previousHeight;
            lm.tilemapManager.setRetainedPlaneOverride(null);
            currentScrollPresentation = previousScroll;
            currentAdvancedRenderFrameState = previousMode;
        }
    }
    /** One draw's {@link LevelHudUnderlay}; cleared once painted. */
    Runnable hudUnderlay;

    /** Capture the same full player/object/ring pass used for gameplay, before any GPU submission.
     * Includes native HUD admission; consumers may hide it after evaluation. Never resolves
     * deformation/camera-follow/world events.
     */
    SpritePresentation.Frame captureSceneSpriteTable(SpriteManager sprites) {
        if (lm.graphicsManager == null || lm.camera == null) throw new IllegalStateException("Renderer not attached");
        boolean previous = preparingSpritePresentation;
        preparingSpritePresentation = true;
        try {
            return com.openggf.level.render.SpritePresentationRenderer.prepare(lm.graphicsManager,
                    lm.camera.getXWithShake(), lm.camera.getYWithShake(), () -> prepareOrDrawLiveSprites(sprites));
        } finally {
            preparingSpritePresentation = previous;
        }
    }

    /** Select the VDP scroll generation paired with the displayed sprite table. */
    private boolean cinematicDraw;
    private boolean cinematicBoundsMaskSuppressed;

    /** A directed full-view presentation may omit native-window wings without changing bounds. */
    void withoutCinematicBoundsMask(Runnable draw) {
        boolean previous = cinematicBoundsMaskSuppressed;
        try {
            cinematicBoundsMaskSuppressed = true;
            draw.run();
        } finally {
            cinematicBoundsMaskSuppressed = previous;
        }
    }
    private LevelScrollPresentation cinematicScroll;
    private LevelScrollPresentation cinematicFullScroll;
    private LevelTilemapManager cinematicBackground;
    private final com.openggf.graphics.CinematicBackgroundResidency cinematicBackgroundGpu =
            new com.openggf.graphics.CinematicBackgroundResidency();

    void withCinematicView(com.openggf.level.scroll.ScrollView view, Runnable draw) {
        withCinematicView(view.cameraX(), view.cameraY(), view.width(), view.height(), draw);
    }

    /** Capture one immutable phase for the complete bounded raster, before slicing native tiles. */
    void withCinematicView(int x, int y, int width, int height, Runnable draw) {
        if (cinematicFullScroll != null || cinematicScroll != null)
            throw new IllegalStateException("Nested cinematic view");
        var savedMode = LevelScrollPresentation.capture(lm, currentAdvancedRenderFrameState).renderMode();
        var savedScroll = currentScrollPresentation;
        try {
            resolveAdvancedRenderFrameState(lm.frameCounter);
            cinematicFullScroll = LevelScrollPresentation.capture(lm, currentAdvancedRenderFrameState)
                    .forCinematicView(x, y, width, height);
            withCinematicBackgroundResidency(cinematicFullScroll, draw);
        } catch (RuntimeException | Error failure) {
            lm.graphicsManager.discardQueuedCommands();
            throw failure;
        } finally {
            cinematicFullScroll = null;
            currentScrollPresentation = savedScroll;
            currentAdvancedRenderFrameState = savedMode;
        }
    }

    /** Both director entry points install frozen authority before touching private texture residency. */
    private void withCinematicBackgroundResidency(LevelScrollPresentation scroll, Runnable draw) {
        var parameters = java.util.Objects.requireNonNull(scroll.backgroundBuildParameters(),
                "Native scroll has no captured background build policy");
        var nativeTilemaps = lm.tilemapManager;
        boolean kept = nativeTilemaps != null && lm.authoringView && keepAuthoringTilemaps(nativeTilemaps);
        boolean published = kept && authoringTilemapsPublished;
        try {
            cinematicBackground = nativeTilemaps == null ? null
                    : kept ? authoringTilemaps : nativeTilemaps.cinematicBackgroundCopy();
            if (cinematicBackground != null) {
                cinematicBackground.setCinematicBackgroundParameters(parameters);
                cinematicBackground.setForegroundRingCamera(scroll.registers().cameraX(), lm.camera.getWidth());
                lm.tilemapManager = cinematicBackground;
            }
            var gpu = lm.graphicsManager.getTilemapGpuRenderer();
            Runnable privateDraw = () -> {
                if (cinematicBackground != null && !published) cinematicBackground.publishCinematicBackgroundBaseline();
                draw.run();
            };
            if (gpu == null) privateDraw.run();
            else com.openggf.graphics.TilemapGpuRendererInternalAccess.withCinematicBackground(
                    gpu, kept ? authoringTilemapsGpu : cinematicBackgroundGpu, privateDraw);
            authoringTilemapsPublished = kept;
        } catch (RuntimeException | Error failure) {
            authoringTilemapsPublished = false;
            throw failure;
        } finally {
            lm.tilemapManager = nativeTilemaps;
            cinematicBackground = null;
        }
    }

    // The editor draws the same level again and again: its private images and their textures stay
    // until an edit, instead of being copied and uploaded for every picture.
    private LevelTilemapManager authoringTilemaps, authoringTilemapsSource;
    private int authoringTilemapsChange;
    private boolean authoringTilemapsPublished;
    private final com.openggf.graphics.CinematicBackgroundResidency authoringTilemapsGpu =
            new com.openggf.graphics.CinematicBackgroundResidency(true);

    /** Leaves {@link #authoringTilemaps} matching the native images, or returns false where they cannot be kept. */
    private boolean keepAuthoringTilemaps(LevelTilemapManager nativeTilemaps) {
        // An edit redraws only the changed cells of the native image; copy the finished result.
        if (nativeTilemaps.isForegroundTilemapDirty()) lm.ensureForegroundTilemapData();
        if (!nativeTilemaps.cinematicCopyStaysValid()) {
            authoringTilemaps = authoringTilemapsSource = null;
            return false;
        }
        if (authoringTilemaps == null || authoringTilemapsSource != nativeTilemaps
                || authoringTilemapsChange != nativeTilemaps.sourceChanges()) {
            authoringTilemaps = nativeTilemaps.cinematicBackgroundCopy();
            authoringTilemapsSource = nativeTilemaps;
            authoringTilemapsChange = nativeTilemaps.sourceChanges();
            authoringTilemapsPublished = false;
            authoringTilemapsGpu.forget();
        }
        return true;
    }

    void withCinematicTile(int left, int top, int width, int height, Runnable draw) {
        if (cinematicFullScroll == null || cinematicScroll != null)
            throw new IllegalStateException("Cinematic tile requires its outer view");
        var camera = lm.camera;
        var savedCamera = camera.capture();
        var cameraOwner = camera.getFocusedSprite();
        var savedScroll = currentScrollPresentation;
        try {
            camera.setX((short) (cinematicFullScroll.registers().cameraX() + left));
            camera.setY((short) (cinematicFullScroll.registers().cameraY() + top));
            camera.setXCopy(camera.getX()); camera.setYCopy(camera.getY());
            cinematicScroll = cinematicFullScroll.slice(left, top, width, height);
            if (cinematicBackground != null)
                cinematicBackground.setForegroundRingCamera(camera.getX(), width);
            withCinematicColumnPhase(cinematicScroll.columnPhaseX(), draw);
        } catch (RuntimeException | Error failure) {
            lm.graphicsManager.discardQueuedCommands();
            throw failure;
        } finally {
            cinematicScroll = null;
            com.openggf.camera.CameraPresentationState.restore(camera, savedCamera, cameraOwner);
            currentScrollPresentation = savedScroll;
        }
    }

    com.openggf.level.scroll.ScrollSpritePosition spritePositionForDraw(
            com.openggf.level.scroll.ScrollSpriteKey key) {
        return cinematicFullScroll == null || currentScrollPresentation == null ? null
                : currentScrollPresentation.spritePositionForDraw(key);
    }

    private void withCinematicColumnPhase(int phase, Runnable draw) {
        var gpu = lm.graphicsManager.getTilemapGpuRenderer();
        var bg = lm.graphicsManager.getBackgroundRenderer();
        if (gpu != null) com.openggf.graphics.TilemapGpuRendererInternalAccess.setCinematicColumnPhase(gpu, phase);
        if (bg != null) com.openggf.level.render.BackgroundRendererInternalAccess.setCinematicColumnPhase(bg, phase);
        try { draw.run(); }
        finally {
            if (gpu != null) com.openggf.graphics.TilemapGpuRendererInternalAccess.setCinematicColumnPhase(gpu, 0);
            if (bg != null) com.openggf.level.render.BackgroundRendererInternalAccess.setCinematicColumnPhase(bg, 0);
        }
    }


    /** A directed view consumes a private scroll snapshot; gameplay camera, deformation,
     * published SAT/scroll and the previous draw's presentation remain native-owned.
     */
    void withCinematicCamera(int x, int y, Runnable draw) {
        if (cinematicFullScroll != null || cinematicScroll != null)
            throw new IllegalStateException("Nested cinematic camera");
        var camera = lm.camera;
        var savedCamera = camera.capture();
        var savedScroll = currentScrollPresentation;
        // Controller results are double-buffered; retain an owned copy across resolution.
        var savedMode = LevelScrollPresentation.capture(lm, currentAdvancedRenderFrameState).renderMode();
        try {
            // Contributors read the native camera. Do not resolve again under the director camera.
            resolveAdvancedRenderFrameState(lm.frameCounter);
            var nativeScroll = LevelScrollPresentation.capture(lm, currentAdvancedRenderFrameState);
            camera.setX((short) x); camera.setY((short) y);
            camera.setXCopy(camera.getX()); camera.setYCopy(camera.getY());
            cinematicScroll = nativeScroll.forCinematicCamera(camera.getX(), camera.getY(), camera.getWidth());
            cinematicFullScroll = cinematicScroll;
            withCinematicBackgroundResidency(cinematicFullScroll, draw);
        } catch (RuntimeException | Error failure) {
            lm.graphicsManager.discardQueuedCommands();
            throw failure;
        } finally {
            cinematicScroll = null;
            cinematicFullScroll = null;
            camera.restore(savedCamera, camera.getFocusedSprite());
            currentScrollPresentation = savedScroll;
            currentAdvancedRenderFrameState = savedMode;
        }
    }

    /** Presentation-only view of the current world from a director camera; native SAT/scroll publication is retained. */
    void drawCinematicWorld(SpriteManager sprites) {
        if (cinematicDraw) throw new IllegalStateException("Nested cinematic world draw");
        cinematicDraw = true;
        try { drawWithRenderOptions(sprites, new LevelManager.LevelRenderOptions(true, true, true, false, false, false, true)); }
        finally { cinematicDraw = false; }
    }

    /**
     * NATIVE widescreen draw mode: the simulation camera is the 320-pixel ROM window and
     * the picture adds an equal presentation-only inset each side. Rebase the displayed
     * scroll generation so the tile passes cover the margins; sprites and world commands
     * follow through {@code GraphicsManager}'s presentation flush origin.
     */
    private void insetNativePresentation() {
        if (!CameraPresentationAccess.hasMargin(lm.camera) || nativeCompetitionScroll != null || cinematicDraw) return;
        var base = currentScrollPresentation != null ? currentScrollPresentation
                : LevelScrollPresentation.capture(lm, currentAdvancedRenderFrameState);
        currentScrollPresentation = nativePresentation(base);
        if (currentScrollPresentation.registers().perLineForeground() && !base.registers().perLineForeground()) {
            currentAdvancedRenderFrameState = currentScrollPresentation.renderMode();
        }
    }

    LevelScrollPresentation nativePresentation(LevelScrollPresentation base) {
        // The frozen or interpolated picture can precede the live camera. Framing
        // must use that picture's camera or a held background oscillates each tick.
        int inset = CameraPresentationAccess.inset(lm.camera, base.registers().cameraX());
        var sampled = boundsMask.sample();
        int linkedLines = lm.zoneFeatureProvider instanceof com.openggf.game.internal.ForegroundDescriptorOverride owner
                ? owner.foregroundLinesFollowingBackground() : 0;
        return base.insetForPresentation(inset, CameraPresentationAccess.centredInset(lm.camera),
                lm.camera.getWidth(), CameraPresentationAccess.width(lm.camera),
                sampled != null ? sampled : LevelScrollPresentation.captureArenaMask(lm), linkedLines);
    }

    private LevelScrollPresentation scrollForDraw() {
        if (nativeCompetitionScroll != null) return nativeCompetitionScroll;
        if (cinematicDraw) return cinematicScroll;
        var held = paletteWaitPicture();
        if (held != null) return held.scroll();
        return usesPublishedPicture() ? spriteTables.publishedScroll() : null;
    }

    private LevelSpritePresentation.HeldPicture paletteWaitPicture() {
        return !cinematicDraw && spriteTables.heldPicture != null
                && com.openggf.game.internal.StagePaletteWait.pending(lm) != null
                ? spriteTables.heldPicture : null;
    }

    private SpritePresentation.Frame liveSpriteTableForDraw(SpriteManager sprites) {
        var held = paletteWaitPicture();
        if (held == null && !cinematicDraw && usesPublishedPicture()) return spriteTables.published();
        return held == null ? captureSceneSpriteTable(sprites) : held.sprites();
    }

    void retainForPaletteWait(SpriteManager sprites) {
        currentTraceVisibility = TraceRenderVisibility.fromConfig(lm.configService);
        resolveAdvancedRenderFrameState(lm.frameCounter);
        var scroll = lm.parallaxManager == null ? null
                : LevelScrollPresentation.capture(lm, currentAdvancedRenderFrameState);
        spriteTables.heldPicture = new LevelSpritePresentation.HeldPicture(captureSceneSpriteTable(sprites), scroll);
    }

    LevelSpritePresentation.BackgroundScroll backgroundScrollForDraw() {
        var displayed = currentScrollPresentation == null ? scrollForDraw() : currentScrollPresentation;
        if (displayed != null) {
            return new LevelSpritePresentation.BackgroundScroll(displayed.horizontal(),
                    backgroundVScroll(displayed.renderMode(), displayed.registers().backgroundY()),
                    displayed.backgroundColumns(), displayed.registers().backgroundPeriod());
        }
        if (lm.parallaxManager == null || lm.parallaxManager.getHScrollForShader() == null) return null;
        return new LevelSpritePresentation.BackgroundScroll(lm.parallaxManager.getHScrollForShader(),
                backgroundVScroll(currentAdvancedRenderFrameState, lm.parallaxManager.getVscrollFactorBG()),
                lm.parallaxManager.getVScrollPerColumnBGForShader(), lm.parallaxManager.getBgPeriodWidth());
    }

    int presentationCameraX() {
        return currentScrollPresentation == null ? lm.camera.getX()
                : currentScrollPresentation.registers().cameraX();
    }

    int presentationCameraY() {
        return currentScrollPresentation == null ? lm.camera.getY()
                : currentScrollPresentation.registers().cameraY();
    }

    private int presentationCameraXWithShake() {
        return currentScrollPresentation == null ? lm.camera.getXWithShake()
                : currentScrollPresentation.registers().cameraXWithShake();
    }

    private int[] presentationHScroll() {
        return currentScrollPresentation == null ? lm.parallaxManager.getHScrollForShader()
                : currentScrollPresentation.horizontalView();
    }

    private short[] presentationForegroundColumns() {
        return currentScrollPresentation == null ? lm.parallaxManager.getVScrollPerColumnFGForShader()
                : currentScrollPresentation.foregroundColumnsView();
    }

    private short presentationForegroundY() {
        if (drawingLinkedStop()) return (short) lm.runway.stop.terrainTop();
        // Authoring owns a free camera without a live deformation update. Align the terrain
        // with placement origins instead of inheriting the parked gameplay Plane A VScroll.
        if (lm.authoringView) return lm.camera.getY();
        return currentScrollPresentation == null ? lm.parallaxManager.getVscrollFactorFG()
                : currentScrollPresentation.registers().foregroundY();
    }

    private short presentationBackgroundY() {
        return currentScrollPresentation == null ? lm.parallaxManager.getVscrollFactorBG()
                : currentScrollPresentation.registers().backgroundY();
    }

    LevelScrollPresentation captureLevelScroll() {
        if (lm.camera == null || lm.parallaxManager == null) return null;
        resolveAdvancedRenderFrameState(lm.frameCounter);
        return LevelScrollPresentation.capture(lm, currentAdvancedRenderFrameState);
    }

    void prepareSpritePresentation(SpriteManager sprites) {
        if (lm.graphicsManager == null || lm.camera == null) return;
        prepareSpritePresentation(sprites, captureLevelScroll());
    }

    void prepareSpritePresentation(SpriteManager sprites, LevelScrollPresentation scroll) {
        if (lm.graphicsManager == null || lm.camera == null) return;
        currentTraceVisibility = lm.configService == null
                ? TraceRenderVisibility.defaults() : TraceRenderVisibility.fromConfig(lm.configService);
        preparingSpritePresentation = true;
        try {
            SpritePresentation.Frame frame;
            if (motionPackets.active) {
                var capture = com.openggf.graphics.SpriteMotionInternalAccess.collect(lm.graphicsManager,
                        lm.camera.getXWithShake(), lm.camera.getYWithShake(),
                        () -> com.openggf.level.render.SpritePresentationRenderer.prepare(lm.graphicsManager,
                                lm.camera.getXWithShake(), lm.camera.getYWithShake(),
                                () -> { renderSpriteObjectPass(sprites, false); }));
                motionPackets.prepared(new LevelMotionPackets.Picture(capture.frame(),
                        new LevelMotionPair.Sample(capture.motion(), scroll, motionMetadata(), motionCutSnapshot())),
                        spriteTables.published());
                frame = capture.frame();
            } else {
                frame = com.openggf.level.render.SpritePresentationRenderer.prepare(lm.graphicsManager,
                        lm.camera.getXWithShake(), lm.camera.getYWithShake(),
                        () -> { renderSpriteObjectPass(sprites, false); });
            }
            spriteTables.prepare(frame, scroll);
        } finally {
            preparingSpritePresentation = false;
        }
    }

    void publishHudCounters(boolean advanceTimer) {
        if (lm.hudRenderManager == null || lm.graphicsManager == null || lm.camera == null || lm.isHudSuppressed()) return;
        spriteTables.publishCounters(hudFrame(advanceTimer, false));
    }

    private SpritePresentation.Frame hudFrame(boolean advanceTimer, boolean heldByStop) {
        return com.openggf.level.render.SpritePresentationRenderer.prepare(lm.graphicsManager,
                lm.camera.getXWithShake(), lm.camera.getYWithShake(), () -> {
                    SpritePresentation.layer(lm.graphicsManager, SpritePresentation.Layer.HUD);
                    HudProfileAccess.bindWorld(lm.hudRenderManager, lm.getWorldSession());
                    prepareHudForDraw(lm.hudRenderManager, lm.graphicsManager);
                    HudProfileAccess.drawVBlankCounters(lm.hudRenderManager,
                            lm.levelGamestate, lm.camera.getFocusedSprite(), advanceTimer, heldByStop);
                });
    }

    /** Homing-attack mutator presentation: sampled from, and drawn behind, the displayed sprite table. */
    private void drawHomingAttackEffects(SpritePresentation.Frame frame) {
        var homing = com.openggf.game.session.WorldSessionPolicyAccess.getService(lm.getWorldSession(),
                com.openggf.game.mutators.HomingAttackRuntime.class);
        if (homing == null || lm.graphicsManager == null || lm.camera == null) return;
        int cameraX = lm.camera.getXWithShake(), cameraY = lm.camera.getYWithShake();
        homing.observeFrame(frame, cameraX, cameraY);
        homing.drawEffects(lm.graphicsManager, CameraPresentationAccess.leftWithShake(lm.camera), cameraY);
    }

    /** Homing reticle and Instagib heat, drawn over the displayed sprite table. */
    private void drawHomingAttackOverlay() {
        var homing = com.openggf.game.session.WorldSessionPolicyAccess.getService(lm.getWorldSession(),
                com.openggf.game.mutators.HomingAttackRuntime.class);
        if (homing == null || lm.graphicsManager == null || lm.camera == null) return;
        homing.drawOverlay(lm.graphicsManager, CameraPresentationAccess.leftWithShake(lm.camera), lm.camera.getYWithShake());
    }

    private void drawPublishedSprites(java.util.function.Predicate<SpritePresentation.Layer> visible) {
        drawPresentedSprites(spriteTables.published(), lm.camera.getXWithShake(), lm.camera.getYWithShake(), visible);
    }

    /** Resets per-frame derived state (used when the level is unloaded). */
    void resetState() {
        spriteTables.reset();
        invalidateMotion();
        liveSpriteFrame = null;
        if (lm != null && lm.graphicsManager != null && lm.graphicsManager.isGlInitialized()) {
            scenePresentationPass.cleanup();
            cinematicBackgroundGpu.close();
            authoringTilemapsGpu.close();
        }
        authoringTilemaps = authoringTilemapsSource = null;
        boundsMask.reset();
        runOff.reset();
        currentScrollPresentation = null;
        frameCommandPool.cancelOutstanding();
        currentShimmerStyle = 0;
        currentAdvancedRenderFrameState = AdvancedRenderFrameState.disabled();
        completedBgTilePassFrame = Integer.MIN_VALUE;
        completedBgTilePassSourceGeneration = -1;
        completedBgTilePassCurrentGeneration = -1;
    }

    /** Resolves and content-validates the underwater texture once for this shader setup command. */
    Integer resolveUnderwaterPaletteTextureForFrame() {
        int zoneId = lm.getFeatureZoneId();
        Palette[] underwater = lm.waterSystem.getUnderwaterPalette(zoneId, lm.currentAct);
        if (underwater == null) {
            return null;
        }
        Palette normalLine0 = lm.level != null ? lm.level.getPalette(0) : null;
        return lm.graphicsManager.cacheUnderwaterPaletteTexture(underwater, normalLine0);
    }

    /** Drains the GLCommand to disable water shader (used by callers needing post-pass cleanup). */
    GLCommand getDisableWaterShaderCommand() {
        return disableWaterShaderCommand;
    }

    /** Exposes the deferred water setup command to package-level render integration tests. */
    GLCommand getWaterShaderSetupCommand() {
        pendingFrameCounter = lm.frameCounter;
        return waterShaderSetupCommand;
    }

    /**
     * Reads the current GL viewport into {@link #viewportBuffer} once per frame.
     *
     * <p>The pre-allocated {@link GLCommand} lambdas for water shader setup and
     * FG low/high passes expect the screen-space viewport. The BG tile pass runs
     * inside the background FBO and passes that viewport explicitly.
     * Skipped in headless mode where there is no GL context.
     */
    private void cacheViewportForFrame() {
        GraphicsManager graphics = lm.graphicsManager;
        if (graphics == null || !graphics.isGlInitialized()) {
            return;
        }
        int x = graphics.getViewportX(), y = graphics.getViewportY();
        int width = graphics.getViewportWidth(), height = graphics.getViewportHeight();
        // Hosts that set the GL viewport also publish it through GraphicsManager.setViewport.
        // Once a query has shown that this published viewport is the live GL viewport, the
        // same published value is trusted without another glGetIntegerv (a driver round trip
        // that drains Mesa's command thread). Any newly published value, a disagreeing query,
        // or a cinematic/foreign target falls back to the exact query.
        boolean foreignTarget = cinematicDraw || cinematicFullScroll != null || QUERY_VIEWPORT_EVERY_FRAME;
        if (!foreignTarget && verifiedViewportMirrorValid
                && verifiedViewportMirror[0] == x && verifiedViewportMirror[1] == y
                && verifiedViewportMirror[2] == width && verifiedViewportMirror[3] == height) {
            viewportBuffer[0] = x; viewportBuffer[1] = y;
            viewportBuffer[2] = width; viewportBuffer[3] = height;
            return;
        }
        glGetIntegerv(GL_VIEWPORT, viewportBuffer);
        verifiedViewportMirrorValid = !foreignTarget && width > 0 && height > 0
                && viewportBuffer[0] == x && viewportBuffer[1] == y
                && viewportBuffer[2] == width && viewportBuffer[3] == height;
        verifiedViewportMirror[0] = x; verifiedViewportMirror[1] = y;
        verifiedViewportMirror[2] = width; verifiedViewportMirror[3] = height;
    }

    private boolean drawingLinkedStop() {
        return !cinematicDraw && lm.runway.showingLinkedStop();
    }

    // The linked bank scrolls in its own coordinate space. Leave the held script's
    // scroll and retained planes intact for the first resumed gameplay pass.
    float foregroundOriginX() {
        return drawingLinkedStop() ? lm.runway.stop.terrainX() : presentationCameraXWithShake();
    }

    float foregroundOriginY() {
        return foregroundVScroll(currentAdvancedRenderFrameState, presentationForegroundY());
    }

    private void applyForegroundScrollFeatures(TilemapGpuRenderer tilemapRenderer) {
        // Native cameras hide finite layout edges behind their 320px bounds; the
        // Genesis nametable itself wraps. Widescreen can expose those hidden edges
        // (e.g. a centered arena carried into a seamless act's negative camera X).
        // Do not sample unrelated far-end terrain there. This affects rendering only:
        // native boundary words, player walls and intentional foreground rings remain.
        com.openggf.graphics.TilemapGpuRendererInternalAccess.setClipHorizontal(tilemapRenderer, CameraPresentationAccess.width(lm.camera) > 320
                && foregroundPlaneSource(currentAdvancedRenderFrameState) == TilemapGpuRenderer.Layer.FOREGROUND
                && retainedPlane(foregroundPlaneSource(currentAdvancedRenderFrameState)) == null
                && !ownsWidescreenMargins()
                && (cinematicFullScroll != null ? !cinematicFullScroll.backgroundBuildParameters().foregroundWraps()
                : lm.zoneFeatureProvider == null || !lm.zoneFeatureProvider.foregroundWrapsHorizontally()));
        boolean completeForeground = drawingLinkedStop() || retainedPlane(TilemapGpuRenderer.Layer.FOREGROUND) != null;
        tilemapRenderer.setForegroundWindow(completeForeground ? null : cinematicFullScroll != null
                ? cinematicFullScroll.backgroundBuildParameters().foregroundWindow()
                : lm.zoneFeatureProvider == null ? null : lm.zoneFeatureProvider.foregroundWindow());
        com.openggf.graphics.TilemapGpuRendererInternalAccess.setForegroundVerticalScrollSplit(tilemapRenderer,
                completeForeground ? null : cinematicFullScroll != null
                ? cinematicFullScroll.backgroundBuildParameters().foregroundSplit()
                : lm.zoneFeatureProvider instanceof com.openggf.game.internal.ForegroundVerticalScrollSplit owner
                ? owner.foregroundVerticalScrollSplit() : null);
        if (!drawingLinkedStop() && (currentAdvancedRenderFrameState.enableForegroundHeatHaze()
                || currentAdvancedRenderFrameState.enablePerLineForegroundScroll())) {
            tilemapRenderer.enablePerLineForegroundScroll(pendingFgHScrollView);
        }
    }

    /** A scene drawing its own margins addresses Plane A by plane, not camera, coordinates
     * (final DEZ's robot scrolls with the boss past the 2560px layout); the finite
     * camera-space clip would discard it. */
    private boolean ownsWidescreenMargins() {
        return lm.zoneFeatureProvider instanceof com.openggf.game.internal.NativeArenaCameraFraming framing
                && framing.ownsWidescreenMargins();
    }

    private com.openggf.game.internal.RetainedPlaneDescriptorSource.Plane retainedPlane(
            TilemapGpuRenderer.Layer layer) {
        if (cinematicFullScroll != null) {
            var parameters = java.util.Objects.requireNonNull(cinematicFullScroll.backgroundBuildParameters(),
                    "Directed draw requires captured plane authority");
            var image = layer == TilemapGpuRenderer.Layer.FOREGROUND
                    ? parameters.retainedForeground() : parameters.retainedBackground();
            return image.active() ? image : null;
        }
        if (nativeViewPlanes != null) {
            var plane = layer == TilemapGpuRenderer.Layer.FOREGROUND
                    ? nativeViewPlanes.foregroundPlane() : nativeViewPlanes.backgroundPlane();
            return plane != null && plane.revision() != 0 ? plane : null;
        }
        if (!(lm.zoneFeatureProvider instanceof com.openggf.game.internal.RetainedPlaneDescriptorSource source)) {
            return null;
        }
        var plane = layer == TilemapGpuRenderer.Layer.FOREGROUND
                ? source.foregroundPlane() : source.backgroundPlane();
        return plane != null && plane.revision() != 0 ? plane : null;
    }

    private void enableForegroundPerColumnVScroll(TilemapGpuRenderer tilemapRenderer) {
        if (drawingLinkedStop()) return;
        ShortIndexedView override = currentAdvancedRenderFrameState.foregroundPerColumnVScrollView();
        if (override != null) {
            tilemapRenderer.enablePerColumnVScroll(override);
            return;
        }
        ShortIndexedView defaultColumns = pendingFgDefaultVScrollView;
        if (defaultColumns != null) {
            tilemapRenderer.enablePerColumnVScroll(defaultColumns);
        }
    }

    /**
     * Game-agnostic fallback resolution for {@link PaletteOwnershipRegistry}
     * writes. Per-game palette cyclers resolve where they exist (S2 cycling
     * zones, S3K); games and zones without one (S1, S2 SCZ/DEZ) would
     * otherwise silently drop registry-submitted writes such as the shared
     * boss hit-flash. No-op when the registry already resolved this frame.
     */
    void resolvePendingPaletteOwnershipWrites() {
        PaletteOwnershipRegistry registry = GameServices.paletteOwnershipRegistryOrNull();
        if (registry == null || lm.level == null) {
            return;
        }
        Palette[] underwaterPalettes = lm.waterSystem != null
                ? lm.waterSystem.getUnderwaterPalette(lm.getFeatureZoneId(), lm.getFeatureActId())
                : null;
        PaletteWriteSupport.resolvePendingFrameWrites(registry, lm.level, underwaterPalettes, lm.graphicsManager);
    }

    private void resolveAdvancedRenderFrameState(int frameCounter) {
        AdvancedRenderModeController controller = GameServices.advancedRenderModeControllerOrNull();
        if (controller == null || controller.isEmpty() || lm.camera == null) {
            currentAdvancedRenderFrameState = AdvancedRenderFrameState.disabled();
            return;
        }
        currentAdvancedRenderFrameState = controller.resolve(new AdvancedRenderModeContext(
                lm.camera,
                frameCounter,
                lm,
                lm.getFeatureZoneId(),
                lm.getFeatureActId(),
                lm.camera.getX()));
    }

    void dispatchSpecialRenderEffects(SpecialRenderEffectStage stage, int frameCounter) {
        // Keep event-owned priority replays and object effects on the
        // held picture. They must not overwrite the room's floor.
        if (drawingLinkedStop() && stage != SpecialRenderEffectStage.AFTER_BACKGROUND) return;
        SpecialRenderEffectRegistry registry = GameServices.specialRenderEffectRegistryOrNull();
        if (registry == null || registry.isEmpty() || lm.camera == null || lm.graphicsManager == null) {
            return;
        }
        registry.dispatch(stage, new SpecialRenderEffectContext(lm.camera, frameCounter, lm, lm.graphicsManager));
    }

    public void drawWithRenderOptions(SpriteManager spriteManager, LevelManager.LevelRenderOptions renderOptions) {
        if (lm.level == null) {
            LevelManager.LOGGER.warning("No level loaded to draw.");
            return;
        }
        LevelManager.LevelRenderOptions options = renderOptions != null ? renderOptions : LevelManager.LevelRenderOptions.gameplay();

        // Resolve trace render-visibility gates once per frame. Honored by both live
        // Trace Test Mode and the headless capture recorder (shared renderer). The
        // ghost site checks traceSession != null as well, so normal gameplay (no active
        // trace session) is unaffected regardless of these flags.
        currentTraceVisibility = TraceRenderVisibility.fromConfig(lm.configService);

        // Cache the GL viewport once per frame so the deferred GL commands below
        // (water shader setup, FG low/high passes) can reuse it
        // instead of issuing redundant glGetIntegerv pipeline syncs.
        cacheViewportForFrame();

        Camera camera = lm.camera;
        liveSpriteFrame = null;
        resolvePendingPaletteOwnershipWrites();
        currentScrollPresentation = scrollForDraw();
        if (paletteWaitPicture() == null) adoptMotion();
        // The held camera may publish the arena on the opposite plane. The
        // private room always draws its own foreground over the scenery.
        if (drawingLinkedStop()) currentAdvancedRenderFrameState = AdvancedRenderFrameState.disabled();
        else if (currentScrollPresentation == null) resolveAdvancedRenderFrameState(lm.frameCounter);
        else currentAdvancedRenderFrameState = currentScrollPresentation.renderMode();
        insetNativePresentation();

        List<GLCommand> collisionCommands = lm.debugRenderer != null
                ? lm.debugRenderer.getCollisionCommands() : new ArrayList<>();
        collisionCommands.clear();

        LivePresentationRuntime runtime = presentationRuntime();
        var player = camera.getFocusedSprite();
        var sceneFrame = runtime == null ? ScenePresentationPass.Frame.stock(0, 0)
                : ScenePresentationPass.resolve(runtime.scenePolicies(), runtime.sceneInput(),
                        player == null ? lm.cachedScreenWidth / 2f : player.getCentreX() - presentationCameraXWithShake(),
                        player == null ? lm.cachedScreenHeight / 2f : player.getCentreY() - presentationCameraY());
        com.openggf.level.render.ZonePictureSource.Picture scenery = runtime == null ? null : runtime.sceneryPicture();
        if (sceneFrame.sceneryIndex() >= 0 && scenery == null) sceneFrame = sceneFrame.withoutScenery();
        if (sceneFrame.active() && runtime != null) runtime.registerRenderResource(scenePresentationPass, scenePresentationPass::cleanup);
        var runway = cinematicDraw || lm.graphicsManager.isHeadlessMode() ? null : lm.runway.background();
        ScenePresentationPass.Scope sceneScope = sceneFrame.active() && !lm.graphicsManager.isHeadlessMode()
                ? scenePresentationPass.open(lm.graphicsManager, sceneFrame, scenery, lm.cachedScreenWidth, lm.cachedScreenHeight) : null;
        boolean foreignTarget = sceneScope != null || cinematicDraw || cinematicFullScroll != null;
        GraphicsSceneInternalAccess.noteLevelViewport(lm.graphicsManager, viewportBuffer, foreignTarget);
        int viewportX = viewportBuffer[0], viewportY = viewportBuffer[1];
        if (sceneScope != null) {
            lm.graphicsManager.registerCommand(sceneScope.beginCommand());
            viewportBuffer[0] = 0; viewportBuffer[1] = 0;
        }
        com.openggf.graphics.ArenaMaskState drawnMask = null;
        try {
            // While the edge is outside the viewport all its pixels belong to
            // the runway. Let native movement and object placement begin without
            // drawing a second, entirely occluded world on the same tick.
            if (lm.runway.approach == null || cinematicDraw || !options.hasGameplayPass()
                    || !scenePresentationPass.hasRetainedTerrain()
                    || !lm.runway.approach.coversViewport(presentationCameraXWithShake())) {
                drawSceneTerrain(camera, collisionCommands, sceneScope == null ? null : sceneFrame, sceneScope, runway);
                if (lm.runway.approach == null) enqueueRunwayTerrainDissolve(options);
                drawnMask = drawSceneSprites(spriteManager, options, camera);
            }
            if (lm.runway.approach != null) enqueueRunwayTerrainDissolve(options);
            if (sceneScope != null) lm.graphicsManager.registerCommand(sceneScope.endCommand());
        } finally {
            viewportBuffer[0] = viewportX; viewportBuffer[1] = viewportY;
        }
        PerformanceProfiler profiler = lm.profiler;
        DebugOverlayManager overlayManager = lm.overlayManager;
        if (options.includeHud() && hudUnderlay != null) {
            Runnable underlay = hudUnderlay;
            hudUnderlay = null;
            underlay.run();
            // The level and screen-space flushes consumed the queued viewport.
            // The HUD is still part of this level. Its flush rechecks both framebuffer bindings.
            cacheViewportForFrame();
            GraphicsSceneInternalAccess.noteLevelViewport(lm.graphicsManager, viewportBuffer, foreignTarget);
        }
        profiler.beginSection("render.hud");
        var join = lm.runway.approach == null ? null : lm.runway.approach.drawnJoin();
        if (join != null && options.includeHud() && options.hasGameplayPass() && !cinematicDraw
                && runwayJoinPainter != null) {
            runwayJoinPainter.draw(lm.graphicsManager, lm.cachedScreenWidth, lm.cachedScreenHeight, drawnMask);
        }
        boolean hosted = HudProfileAccess.hasHostLives(lm.hudRenderManager);
        if (options.includeHud() && lm.hudRenderManager != null && !HudProfileAccess.coveredByHost(lm.hudRenderManager)
                && (TraceGhostHook.active() == null || currentTraceVisibility.showGameHud())) {
            if (hosted) {
                drawHostedHud(join);
            } else if (LevelSpritePresentation.enabled(lm)) {
                drawPublishedSprites(layer -> layer == SpritePresentation.Layer.HUD);
                if (spriteTables.published().hasLayer(SpritePresentation.Layer::isHud)) {
                    drawPresentedSprites(spriteTables.counters(), camera.getXWithShake(), camera.getYWithShake(),
                            layer -> layer == SpritePresentation.Layer.HUD_COUNTERS);
                }
            } else if (!lm.isHudSuppressed()) {
                if (liveSpriteFrame == null) liveSpriteFrame = liveSpriteTableForDraw(spriteManager);
                drawPresentedSprites(liveSpriteFrame, camera.getXWithShake(), camera.getYWithShake(), SpritePresentation.Layer::isHud);
            }
        }
        profiler.endSection("render.hud");

        boolean debugViewEnabled = lm.configService.getBoolean(SonicConfiguration.DEBUG_VIEW_ENABLED);
        boolean overlayEnabled = options.includeDebugOverlays()
                && debugViewEnabled
                && overlayManager.isEnabled(DebugOverlayToggle.OVERLAY);
        if (options.includeDebugOverlays() && lm.debugRenderer != null
                && (TraceGhostHook.active() == null || currentTraceVisibility.showDebugHud())) {
            lm.debugRenderer.renderDebugOverlays(overlayEnabled, lm.objectManager, lm.ringManager,
                    spriteManager, lm.gameModule, lm.configService, lm.frameCounter);
        }
        lm.graphicsManager.enqueueDefaultShaderState();
    }

    private void drawHostedHud(LevelFrameRuntimeAccess.RunwayJoin join) {
        // A held encounter can change the runner's loadout with its sprite
        // table frozen. Sample the live counters without publishing that table
        // or advancing the native timer a second time.
        // A hidden HUD still contributes a transparent side of the wipe.
        // Keep the other cartridge's rows until the barrier passes them.
        var frame = lm.isHudSuppressed() ? null : hudFrame(false, lm.runway.showingLinkedStop());
        var handoff = lm.runway.gameChange();
        ScenePresentationPass.HudScope scope = null;
        if (!lm.graphicsManager.isHeadlessMode() && !cinematicDraw
                && (join != null || handoff != null && handoff.retainingStrip())) {
            scope = scenePresentationPass.runwayHud(lm.graphicsManager, lm.cachedScreenWidth,
                    lm.cachedScreenHeight, join == null ? null : join.x());
            lm.graphicsManager.registerCommand(scope.beginCommand());
        }
        if (frame != null) {
            drawPresentedSprites(frame, lm.camera.getXWithShake(), lm.camera.getYWithShake(),
                    SpritePresentation.Layer::isHud);
        }
        if (scope != null) lm.graphicsManager.registerCommand(scope.endCommand());
    }

    /**
     * Both planes and the runway preview are already composited here. Retain
     * that picture before sprites draw. The sprite pass reads the live priority
     * mask, which stays independent of the retained colors.
     */
    private void enqueueRunwayTerrainDissolve(LevelManager.LevelRenderOptions options) {
        if (cinematicDraw || !options.hasGameplayPass() || lm.graphicsManager.isHeadlessMode()) return;
        if (lm.runway.retaining()) {
            if (lm.runway.gameChange() == null) {
                lm.graphicsManager.registerCommand((x, y, w, h) -> scenePresentationPass.retainTerrain());
            }
        } else if (lm.runway.approach != null) {
            var view = lm.runway.approach.view(presentationCameraXWithShake(), presentationCameraY());
            if (view == null) return;
            lm.graphicsManager.registerCommand((x, y, w, h) -> scenePresentationPass.drawRunway(
                    lm.graphicsManager, view.edge(), view.dx(), view.dy(), view.floor(), view.period(),
                    view.width(), view.height(), options.includePlayerSprites() && view.actor() != null
                            ? view.actor().pixels() : null, view.playerX(), view.playerY()));
        } else {
            float opacity = lm.runway.opacity();
            if (opacity > 0) {
                lm.graphicsManager.registerCommand(
                        (x, y, w, h) -> scenePresentationPass.blendRetainedTerrain(lm.graphicsManager, opacity));
            } else if (lm.runway.dissolved() && scenePresentationPass.hasRetainedTerrain()) {
                lm.graphicsManager.registerCommand((x, y, w, h) -> scenePresentationPass.releaseRetainedTerrain());
            }
        }
    }

    void prepareRunway() {
        if (lm.graphicsManager != null && lm.graphicsManager.isGlInitialized() && !lm.graphicsManager.isHeadlessMode()) {
            scenePresentationPass.prepareRunway(lm.graphicsManager, lm.cachedScreenWidth, lm.cachedScreenHeight);
        }
    }

    void moveRunwayTerrainTo(ScenePresentationPass destination) {
        destination.takeTerrainFrom(scenePresentationPass);
    }

    void takeRunwayTerrainFrom(ScenePresentationPass source) {
        scenePresentationPass.takeTerrainFrom(source);
    }

    boolean hasRunwayStrip() {
        return scenePresentationPass.hasRunwayStrip();
    }

    boolean hasRunwayTerrain() {
        return scenePresentationPass.hasRetainedTerrain();
    }

    void releaseRunwayTerrain() {
        if (lm.graphicsManager.isGlInitialized()) scenePresentationPass.releaseRetainedTerrain();
    }

    private void drawSceneTerrain(Camera camera, List<GLCommand> collisionCommands,
                                  ScenePresentationPass.Frame sceneFrame, ScenePresentationPass.Scope sceneScope,
                                  RunwayBackground runway) {
        PerformanceProfiler profiler = lm.profiler;
        // Update water shader state before rendering level
        profiler.beginSection("render.water_setup");
        updateWaterShaderState();
        profiler.endSection("render.water_setup");

        boolean reversedSceneTerrain = sceneFrame != null && currentAdvancedRenderFrameState.reversePlaneAssignment()
                && (sceneFrame.outline() >= 0 || sceneFrame.sceneryIndex() >= 0);
        if (reversedSceneTerrain) {
            // In a reversed VDP assignment, the rear pass reads native foreground terrain.
            // Draw it directly so transparent terrain pixels do not acquire the BG backdrop fill.
            lm.ensureForegroundTilemapData(lm.runway.drawnStrip(currentScrollPresentation));
            enqueueForegroundTilemapPass(0, false);
            if (sceneScope != null) lm.graphicsManager.registerCommand(sceneScope.beginTerrainCommand());
            lm.graphicsManager.registerCommand(frameCommandPool.obtain(this, FrameCommand.Kind.REVERSED_REAR_ALL));
            if (sceneScope != null) lm.graphicsManager.registerCommand(sceneScope.endTerrainCommand());
        } else {
            profiler.beginSection("render.bg");
            if ((sceneFrame == null || sceneFrame.sceneryIndex() < 0)
                    && lm.useShaderBackground && lm.graphicsManager.getBackgroundRenderer() != null) {
                renderBackgroundShader(collisionCommands);
            }
            profiler.endSection("render.bg");
        }
        if (lm.zoneFeatureProvider != null) lm.zoneFeatureProvider.renderAfterBackground(camera, lm.frameCounter);
        if (!cinematicDraw && lm.runway.gameChange() != null && lm.runway.gameChange().retainingStrip()
                && !lm.graphicsManager.isHeadlessMode()) {
            int cameraX = presentationCameraXWithShake();
            int[] scroll = presentationHScroll();
            boolean perLine = currentAdvancedRenderFrameState.enableForegroundHeatHaze()
                    || currentAdvancedRenderFrameState.enablePerLineForegroundScroll();
            // A reversed assignment draws the ground as its rear plane.
            // An ordinary background can hold a wall in front of it.
            boolean reversed = currentAdvancedRenderFrameState.reversePlaneAssignment();
            int top = (int) (reversed ? backgroundVScroll(currentAdvancedRenderFrameState, presentationForegroundY())
                    : foregroundOriginY());
            LevelRunway.Deck deck = null;
            var wall = lm.runway.backgroundOverGround();
            if (wall != null) {
                deck = new LevelRunway.Deck((short) -scroll[0],
                        (int) backgroundVScroll(currentAdvancedRenderFrameState, presentationBackgroundY()), wall.columns());
            }
            var floor = lm.runway.retainGround(cameraX, top, perLine && !reversed ? scroll : null, deck);
            // Allocate the sky and capture the stock rows on the last
            // seeding draw. The next draw can then upload the actual bank
            // and runner without also creating both framebuffer targets.
            if (floor != null || lm.runway.canCaptureSky()) {
                int phase = lm.runway.sourcePhase();
                int travel = cameraX + lm.runway.distance();
                var actor = lm.runway.gameChange().outgoingActor();
                lm.graphicsManager.registerCommand((x, y, w, h) -> scenePresentationPass.retainRunway(
                        lm.graphicsManager, floor, actor, phase, travel, scroll, lm.cachedScreenWidth, lm.cachedScreenHeight));
            }
        }
        if (runway != null) runway.enqueue(lm.frameCounter, lm.cachedScreenWidth, lm.cachedScreenHeight);
        dispatchSpecialRenderEffects(SpecialRenderEffectStage.AFTER_BACKGROUND, lm.frameCounter);
        if (sceneScope != null && !currentAdvancedRenderFrameState.reversePlaneAssignment())
            lm.graphicsManager.registerCommand(sceneScope.beginTerrainCommand());
        boolean replaceFrontScenery = sceneFrame != null && sceneFrame.sceneryIndex() >= 0
                && currentAdvancedRenderFrameState.reversePlaneAssignment();

        // Draw Foreground (Layer 0) low-priority pass. The AIZ2 forest-loop
        // plane ring takes its camera and Level_repeat_offset from the gameplay
        // step (LevelForegroundPlane.drawAsYouMove), never from the
        // retained scroll presentation: ROM DrawTilesAsYouMove writes Plane A
        // from the live CPU camera inside ScreenEvents.
        profiler.beginSection("render.fg");
        lm.ensureForegroundTilemapData(lm.runway.drawnStrip(currentScrollPresentation));
        // A hosted strip is ordinary foreground. Its room keeps a reversed assignment until it has gone.
        boolean reversed = currentAdvancedRenderFrameState.reversePlaneAssignment();
        if (reversed) {
            enqueueForegroundTilemapPass(0, false);
            drawPastRoom(lm.graphicsManager, () -> lm.graphicsManager.registerCommand(
                    frameCommandPool.obtain(this, FrameCommand.Kind.REVERSED_REAR_ALL)));
        }
        if (!replaceFrontScenery) drawFrontPlane(reversed, 0);
        if (reversed && !reversedSceneTerrain) {
            // VDP order: B-low, A-low, B-high, A-high. The normal background
            // composite includes both priorities, so replay B-high above A-low.
            drawInRoom(lm.graphicsManager, () -> lm.graphicsManager.registerCommand(
                    frameCommandPool.obtain(this, FrameCommand.Kind.REVERSED_REAR_HIGH)));
        }

        // Generate collision debug overlay commands (independent of GPU/CPU path)
        DebugOverlayManager overlayManager = lm.overlayManager;
        if (lm.debugRenderer != null && overlayManager.isEnabled(DebugOverlayToggle.COLLISION_VIEW)) {
            lm.debugRenderer.generateCollisionDebugCommands(collisionCommands, camera, lm::getBlockAtPosition);
        }

        // Render collision debug overlay on top of foreground tiles
        if (!collisionCommands.isEmpty() && overlayManager.isEnabled(DebugOverlayToggle.COLLISION_VIEW)) {
            for (GLCommand cmd : collisionCommands) {
                lm.graphicsManager.registerCommand(cmd);
            }
        }

        // Generate tile priority debug overlay commands (shows high-priority tiles in red)
        if (lm.debugRenderer != null && overlayManager.isEnabled(DebugOverlayToggle.TILE_PRIORITY_VIEW)) {
            List<GLCommand> priorityDebugCommands = lm.debugRenderer.getPriorityDebugCommands();
            priorityDebugCommands.clear();
            lm.debugRenderer.generateTilePriorityDebugCommands(priorityDebugCommands, camera, lm::getBlockAtPosition);

            // Render tile priority debug overlay on top of foreground tiles
            if (!priorityDebugCommands.isEmpty()) {
                for (GLCommand cmd : priorityDebugCommands) {
                    lm.graphicsManager.registerCommand(cmd);
                }
            }
        }

        profiler.endSection("render.fg");

        // Render zone features that should appear as part of foreground layer (before sprites)
        // (e.g., CNZ slot machine display that covers corrupted tiles but sprites render on top)
        if (lm.zoneFeatureProvider != null) {
            lm.zoneFeatureProvider.renderAfterForeground(camera);
        }
        dispatchSpecialRenderEffects(SpecialRenderEffectStage.AFTER_FOREGROUND, lm.frameCounter);

        // Draw Foreground (Layer 0) high-priority pass to tile priority FBO
        // This captures high-priority tile pixels for the sprite priority shader.
        // Section name reflects that the registered command sets up GL_MAX blend
        // mode and renders into the TilePriorityFBO ("FBO compose").
        profiler.beginSection("render.fbo_compose");
        // Both courses of the repeated bank remain visible. Its old
        // foreground (a palm trunk, or an entire waterfall) is scenery
        // behind the stop, so omit only its sprite occlusion mask.
        renderHighPriorityTilesToFBO(replaceFrontScenery || (!cinematicDraw && lm.runway.stop != null));
        profiler.endSection("render.fbo_compose");

        // The HTZ earthquake BG high-priority cave-ceiling overlay used to render
        // here. It now runs as a SpecialRenderEffect at AFTER_FOREGROUND stage
        // (registered by Sonic2ZoneFeatureProvider) and dispatches above with the
        // CNZ slot overlay and other AFTER_FOREGROUND effects.

        // Draw Foreground (Layer 0) high-priority pass to screen
        if (!replaceFrontScenery) drawFrontPlane(reversed, 1);
        if (sceneScope != null && !currentAdvancedRenderFrameState.reversePlaneAssignment())
            lm.graphicsManager.registerCommand(sceneScope.endTerrainCommand());
    }

    private com.openggf.graphics.ArenaMaskState drawSceneSprites(
            SpriteManager spriteManager, LevelManager.LevelRenderOptions options, Camera camera) {
        DebugOverlayManager overlayManager = lm.overlayManager;
        if (options.hasGameplayPass()) {
            if (options.includePlayerSprites()
                    && options.includeObjectSprites()
                    && options.includeRings()) {
                renderSpriteObjectPass(spriteManager, options.includeWaterSurface());
            } else {
                renderSpriteObjectPassFiltered(spriteManager, options);
            }
            if (options.includeObjectSprites() && !cinematicDraw && lm.runway.stop != null) {
                lm.runway.stop.drawBreakEffects();
            }
        }
        if (options.includeObjectArtViewer()) {
            overlayManager.getObjectArtViewer().draw(lm.objectRenderManager, camera);
        }

        // The HCZ2 wall-chase BG high-priority overlay used to render here. It now
        // runs as a SpecialRenderEffect at AFTER_SPRITES stage (registered by
        // Sonic3kZoneFeatureProvider) and is dispatched inside renderSpriteObjectPass
        // alongside other AFTER_SPRITES effects.

        if (!options.hasGameplayPass()) {
            // No sprite/object pass this frame; restore the default shader state for
            // any later screen-space rendering after the level tiles.
            lm.graphicsManager.registerCommand(disableWaterShaderCommand);
        }

        // Share only the mask enqueued for this picture with the join painter.
        if (!options.hasGameplayPass() || drawingLinkedStop() || (cinematicDraw && cinematicBoundsMaskSuppressed)) return null;
        var mask = displayedArenaMask();
        com.openggf.graphics.ArenaMaskRenderer.enqueue(lm.graphicsManager, mask);
        return mask;
    }

    com.openggf.graphics.ArenaMaskState displayedArenaMask() {
        if (currentScrollPresentation != null) return currentScrollPresentation.registers().arenaMask();
        var mask = boundsMask.sample();
        return mask == null ? LevelScrollPresentation.captureArenaMask(lm) : mask;
    }

    /** Package-private owner seam for executable HUD viewport wiring tests. */
    static void prepareHudForDraw(HudRenderManager hud, GraphicsManager graphics) {
        hud.setViewportWidth(graphics.getProjectionWidth());
    }

    private void updateWaterShaderState() {
        int zoneId = lm.getFeatureZoneId();
        int actId = lm.getFeatureActId();
        if (lm.waterSystem.hasWater(zoneId, actId)) {
            // Set uniforms via custom command - this also enables the water shader
            // Use visual water level (with oscillation) for rendering effects
            int waterLevel = lm.waterSystem.getVisualWaterLevelY(zoneId, actId);

            // Determine shimmer style from current game module's typed camera rules.
            // 0 = S2/S3K smooth sine wave, 1 = S1 integer-snapped shimmer
            int shimmerStyle = 0;
            boolean waterShimmerEnabled = false;
            GameModule currentModule = lm.activeGameModule();
            if (currentModule != null
                    && currentModule.getPolicies() != null
                    && currentModule.getPolicies().rules().camera() != null) {
                waterShimmerEnabled = currentModule.getPolicies().rules().camera().waterShimmerEnabled();
                if (waterShimmerEnabled) {
                    shimmerStyle = 1;
                }
            }

            // S2/S3K split starts 8px above water level so the surface strip is tinted.
            // S1 uses v_waterpos1 directly as the underwater split (ROM-accurate boundary).
            float waterlineOffset = -8.0f;
            if (waterShimmerEnabled) {
                waterlineOffset = 0.0f;
            }
            // Zone feature provider can override waterline offset (e.g. zones with
            // ROM-driven water surface rendering that conflicts with the -8 split).
            if (lm.zoneFeatureProvider != null) {
                float zoneOffset = lm.zoneFeatureProvider.getWaterlineOffset(zoneId, actId);
                if (zoneOffset != -8.0f) {
                    waterlineOffset = zoneOffset;
                }
            }
            float waterlineScreenY = (float) (waterLevel - presentationCameraY() + waterlineOffset);
            currentShimmerStyle = shimmerStyle;

            // Set mutable state for pre-allocated water shader setup command
            pendingWaterlineScreenY = waterlineScreenY;
            pendingWaterShimmerStyle = shimmerStyle;
            pendingSuppressUnderwaterPalette = lm.shouldSuppressUnderwaterPalette(zoneId, actId);
            lm.graphicsManager.registerCommand(frameCommandPool.obtain(this, FrameCommand.Kind.WATER));
        } else {
            // No water in this zone - disable underwater palette for sprite priority shader
            currentShimmerStyle = 0;
            lm.graphicsManager.setWaterEnabled(false);
        }
        // Note: We don't disable water shader here - that's done later before HUD
        // rendering
    }

    void renderBackgroundShader(List<GLCommand> commands) {
        if (lm.level == null || lm.level.getMap() == null)
            return;

        BackgroundRenderer bgRenderer = lm.graphicsManager.getBackgroundRenderer();
        if (bgRenderer == null)
            return;

        Palette.Color backdropColor = lm.resolveLevelBackdropColor();
        int displayedBackdrop = com.openggf.level.PaletteDisplayColor.packedDisplayed(backdropColor, lm.graphicsManager);
        bgRenderer.setBackdropColor(
                com.openggf.level.PaletteDisplayColor.red(displayedBackdrop),
                com.openggf.level.PaletteDisplayColor.green(displayedBackdrop),
                com.openggf.level.PaletteDisplayColor.blue(displayedBackdrop));

        int[] hScrollData = presentationHScroll();
        short[] vScrollData = currentScrollPresentation == null
                ? lm.parallaxManager.getVScrollPerLineBGForShader() : currentScrollPresentation.backgroundLinesView();
        short[] vScrollColumnData = currentScrollPresentation == null
                ? lm.parallaxManager.getVScrollPerColumnBGForShader() : currentScrollPresentation.backgroundColumnsView();

        int bgCameraX = currentScrollPresentation == null ? lm.parallaxManager.getBgCameraX()
                : currentScrollPresentation.registers().backgroundX();
        var backgroundTiles = cinematicBackground == null ? lm.tilemapManager : cinematicBackground;
        boolean mgzStateEightPerLineTilemap;
        if (cinematicBackground == null) {
            mgzStateEightPerLineTilemap = lm.applyBackgroundTilemapWindowSelection(bgCameraX);
            lm.ensureBackgroundTilemapData(bgCameraX);
        } else {
            mgzStateEightPerLineTilemap = LevelCinematicBackground.prepare(lm, backgroundTiles, currentScrollPresentation);
        }

        int bgPeriodWidthPixels = backgroundTiles.getBackgroundTilemapWidthTiles() * Pattern.PATTERN_WIDTH;
        // Pass the tilemap's source anchor to the shader so it offsets worldX before wrapping.
        // Shader: fboWorldOffsetX = -ScrollMidpoint - ExtraBuffer
        // We want fboWorldOffsetX = sourceX, so ScrollMidpoint = -sourceX.
        int shaderScrollMidpoint = -backgroundTiles.getBackgroundTilemapSourceX();
        int shaderExtraBuffer = 0;
        float bgTilemapWorldOffsetX = 0.0f;
        boolean perLineScrollActive = false;
        float vdpWrapWidthTiles = 0.0f;
        float nametableBaseTile = 0.0f;
        float upperBandWrapHeightPx = 0.0f;
        float upperBandWrapWidthTiles = 0.0f;
        boolean retainedBackground = retainedPlane(backgroundPlaneSource(currentAdvancedRenderFrameState)) != null;
        if (currentAdvancedRenderFrameState.reversePlaneAssignment()) {
            // This pass now reads the foreground world texture. A 512px
            // background cache window would wrap camera X into unrelated
            // foreground columns. Sample the physical Plane B HScroll word
            // directly, just as the front pass samples Plane A's word.
            bgPeriodWidthPixels = lm.cachedScreenWidth;
            shaderScrollMidpoint = 0;
            shaderExtraBuffer = 0;
            perLineScrollActive = true;
        } else if (retainedBackground) {
            // Complete images keep their captured zero anchor and exact period.
            shaderScrollMidpoint = 0;
        } else if (cinematicFullScroll != null ? currentScrollPresentation.backgroundBuildParameters().introOcean()
                : lm.zoneFeatureProvider != null && lm.zoneFeatureProvider.isIntroOceanPhaseActive(lm.currentZone, lm.currentAct)) {
            // Per-scanline HScroll in the tilemap shader, matching VDP behavior.
            // Each pixel computes worldX = pixelX - hScroll[scanline] directly,
            // then looks up the correct tile from the full-width tilemap.
            bgPeriodWidthPixels = lm.cachedScreenWidth;
            bgTilemapWorldOffsetX = 0;
            shaderScrollMidpoint = 0;
            shaderExtraBuffer = 0;
            perLineScrollActive = true;

            // VDP nametable ring buffer: overflow count tracks how many positions
            // have been overwritten with beach tiles as the camera advances.
            // Ocean phase (introScrollOffset < 0): overflow=0 (all ocean).
            // Camera tracking: overflow gradually increases, revealing beach tiles.
            vdpWrapWidthTiles = 64.0f;
            nametableBaseTile = cinematicFullScroll != null
                    ? (float) currentScrollPresentation.backgroundBuildParameters().projection().nametableBase().applyAsDouble(cinematicFullScroll.registers().cameraX())
                    : lm.zoneFeatureProvider.getVdpNametableBase(lm.currentZone, lm.currentAct,
                            presentationCameraX(), backgroundTiles.getBackgroundTilemapWidthTiles());
        } else if (mgzStateEightPerLineTilemap) {
            // MGZ2 state 8 still uses Draw_BG on hardware, but the 64-cell plane is
            // refreshed incrementally as the camera advances. Our rebuild-from-scratch
            // renderer cannot represent that with a single wrapped 512px cache window.
            // Instead, render the full contiguous MGZ BG strip with per-line HScroll
            // applied during the tile pass so clouds and the locked floor band can
            // coexist without cache-window seams.
            bgPeriodWidthPixels = lm.cachedScreenWidth;
            bgTilemapWorldOffsetX = 0;
            shaderScrollMidpoint = 0;
            shaderExtraBuffer = 0;
            perLineScrollActive = true;
            // MGZ2 BG layout rows 0-3 only populate cols 0-7 with the "real"
            // cloud background; rows 4-6 hold the wider fake-floor strip. Wrapping
            // the upper rows inside their populated cloud span avoids exposing empty
            // high-X layout columns while preserving the floor rows below.
            upperBandWrapHeightPx = 4.0f * lm.blockPixelSize;
            upperBandWrapWidthTiles = (8.0f * lm.blockPixelSize) / Pattern.PATTERN_WIDTH;
        }
        // Cap BG period at the scroll handler's required width.
        // Zones with a single BG scroll speed cap at VDP nametable width (512px).
        // Zones with multi-speed parallax (e.g., GHZ) need a wider period to
        // avoid a visible wrap seam where slower and faster layers overlap.
        int bgPeriodCap = currentScrollPresentation == null ? lm.parallaxManager.getBgPeriodWidth()
                : currentScrollPresentation.registers().backgroundPeriod();
        if (!retainedBackground && !perLineScrollActive && bgPeriodWidthPixels > bgPeriodCap) {
            bgPeriodWidthPixels = bgPeriodCap;
        }
        pendingBgColumns = cinematicFullScroll != null ? currentScrollPresentation.backgroundColumnsRemap()
                : lm.zoneFeatureProvider instanceof com.openggf.game.internal.BackgroundColumnRemap owner
                        ? owner.backgroundColumns() : null;
        // The tile shader can resolve the compositor's source coordinates while
        // drawing only visible pixels. Retain the period and world anchor so
        // long-running cloud scroll and widescreen repeats use the same seams.
        boolean projectToScreen = !perLineScrollActive && !retainedBackground
                && nativeCompetitionScroll == null && cinematicBackground == null && !cinematicDraw
                && pendingBgColumns == null
                && bgPeriodWidthPixels > lm.cachedScreenWidth;
        pendingBgProjectionPeriod = projectToScreen ? bgPeriodWidthPixels : 0;
        pendingBgProjectionHeight = lm.cachedScreenHeight;
        int renderWidth = projectToScreen ? lm.cachedScreenWidth : bgPeriodWidthPixels;
        // Add CHUNK_HEIGHT (16px) to cover VScroll range
        // This prevents bottom clipping when VScroll > 0 (max VScroll = 15, max gameY = 223, max fboY = 238 < 272)
        int renderHeight = Math.max(256, lm.cachedScreenHeight) + LevelConstants.CHUNK_HEIGHT;

        // ROM parity: use the full background plane period and direct wrap sampling.
        // The intro path still uses the same VDP hscroll semantics as normal gameplay.
        // Get pattern renderer's screen height for correct Y coordinate handling
        int screenHeightPixels = lm.cachedScreenHeight;

        // Use zone-specific vertical scroll from parallax manager
        // This ensures zones like MCZ use their act-dependent BG Y calculations
        int actualBgScrollY = Math.round(backgroundVScroll(currentAdvancedRenderFrameState,
                presentationBackgroundY()));

        // 1. Ensure FBO capacity (grow-only, no per-frame reallocation)
        pendingBgRenderWidth = renderWidth;
        pendingBgRenderHeight = renderHeight;
        lm.graphicsManager.registerCommand(frameCommandPool.obtain(this, FrameCommand.Kind.BG_ENSURE));

        // 2. Begin Tile Pass (Bind FBO)
        // Use water shader in screen-space mode for FBO, with adjusted waterline
        int featureZone = lm.getFeatureZoneId();
        int featureAct = lm.getFeatureActId();
        boolean hasWater = lm.waterSystem.hasWater(featureZone, featureAct);
        boolean suppressUnderwaterPalette = lm.shouldSuppressUnderwaterPalette(featureZone, featureAct);
        // Use visual water level (with oscillation) for background rendering
        int waterLevelWorldY = hasWater ? lm.waterSystem.getVisualWaterLevelY(featureZone, featureAct) : 9999;

        // Calculate chunk-aligned Y for tilemap rendering
        int chunkHeight = LevelConstants.CHUNK_HEIGHT;
        int alignedBgY = (actualBgScrollY / chunkHeight) * chunkHeight;
        if (actualBgScrollY < 0 && actualBgScrollY % chunkHeight != 0) {
            alignedBgY -= chunkHeight; // Handle negative rounding
        }

        // Calculate waterline for FBO - use SCREEN-SPACE waterline PLUS parallax offset
        // The parallax shader shifts the FBO sampling by (actualBgScrollY - alignedBgY)
        // so we must shift the waterline by the same amount to keep it steady on screen
        int vOffset = actualBgScrollY - alignedBgY;
        int tilePassWorldOffsetY =
                alignedBgY - (currentAdvancedRenderFrameState.reversePlaneAssignment()
                        ? 0 : backgroundTiles.getBackgroundTilemapSourceY());
        float fboWaterlineY = (float) ((waterLevelWorldY - presentationCameraY()) + vOffset);

        // Capture the source projection and screen-space shimmer with the tile
        // command so deferred draws cannot sample a later frame's scroll state.
        pendingBgShimmerWaterline = (float) (waterLevelWorldY - presentationCameraY());
        pendingBgShaderScrollMidpoint = shaderScrollMidpoint;
        pendingBgShaderExtraBuffer = shaderExtraBuffer;
        pendingBgVOffset = vOffset;
        pendingBgVScrollData = vScrollData;
        pendingBgVScrollColumnData = vScrollColumnData;

        if (cinematicBackground == null) lm.ensureBackgroundTilemapData(bgCameraX);
        pendingBgTilePassRenderWidth = renderWidth;
        pendingBgTilePassRenderHeight = renderHeight;
        pendingBgTilePassHasWater = hasWater && !suppressUnderwaterPalette;
        pendingBgTilePassFboWaterlineY = fboWaterlineY;
        pendingBgTilePassAlignedBgY = tilePassWorldOffsetY;
        pendingBgTilePassBgTilemapWorldOffsetX = bgTilemapWorldOffsetX;
        pendingBgTilePassPerLineScroll = perLineScrollActive;
        // Per-column BG VScroll is screen-column VSRAM state, so the parallax
        // compositing pass owns it. Applying it during the FBO tile pass as well
        // doubles AIZ fire-wave offsets.
        pendingBgTilePassHScrollData = hScrollData;
        pendingBgTilePassVdpWrapWidth = vdpWrapWidthTiles;
        pendingBgTilePassNametableBase = nametableBaseTile;
        pendingBgTilePassPerLineScrollSampleYOffsetPx = perLineScrollActive ? (float) vOffset : 0.0f;
        pendingBgTilePassUpperBandWrapHeightPx = upperBandWrapHeightPx;
        pendingBgTilePassUpperBandWrapWidthTiles = upperBandWrapWidthTiles;
        TilemapGpuRenderer tilemapRenderer = lm.graphicsManager.getTilemapGpuRenderer();
        TilemapGpuRenderer.BackgroundRenderState bgRenderState = tilemapRenderer != null
                ? tilemapRenderer.captureBackgroundRenderState()
                : new TilemapGpuRenderer.BackgroundRenderState(0, 0, 0);
        pendingBgTilePassRingBaseXTiles = bgRenderState.ringBaseXTiles();
        pendingBgTilePassRingBaseYTiles = bgRenderState.ringBaseYTiles();
        pendingBgTilePassContentGeneration = bgRenderState.contentGeneration();
        lm.graphicsManager.registerCommand(frameCommandPool.obtain(this, FrameCommand.Kind.BG_TILE));

        // Both color and priority-mask passes sample the completed BG image.
        if (lm.graphicsManager.getCombinedPaletteTextureId() != null) {
            pendingBgHScrollData = hScrollData;
            pendingBgPerLineScroll = perLineScrollActive;
            lm.graphicsManager.registerCommand(frameCommandPool.obtain(this, FrameCommand.Kind.BG_RENDER));
        }
    }

    // Called only for effects that replay the high background above low foreground.
    // Test the whole horizontal period so even a one-line scroll band is covered.
    // For a remapped or wrapped source, keep the draw rather than risk a false miss.
    boolean mayShowHighBackgroundTiles() {
        if (cinematicBackground != null || pendingBgColumns != null || pendingBgVScrollData != null
                || pendingBgVScrollColumnData != null || pendingBgTilePassRingBaseYTiles != 0
                || currentAdvancedRenderFrameState.reversePlaneAssignment()) return true;
        var tiles = lm.getTilemapManager();
        if (tiles == null || tiles.getBackgroundVdpWrapHeightTiles() != 0) return true;
        byte[] map = tiles.getBackgroundTilemapData();
        int y = pendingBgTilePassAlignedBgY + pendingBgVOffset;
        int end = y + lm.cachedScreenHeight;
        if (map == null || y < 0 || end > tiles.getBackgroundTilemapHeightTiles() * Pattern.PATTERN_HEIGHT) {
            return true;
        }
        int stride = tiles.getBackgroundTilemapWidthTiles() * 4;
        int first = y / Pattern.PATTERN_HEIGHT;
        int last = (end - 1) / Pattern.PATTERN_HEIGHT;
        // LevelTilemapManager packs the priority bit in the green byte.
        for (int i = first * stride + 1; i < (last + 1) * stride; i += 4) {
            if (map[i] < 0) return true;
        }
        return false;
    }

    record BackgroundTilemapSampling(int compositorWorldAnchorX, int tilePassWorldOffsetY) {
    }

    static BackgroundTilemapSampling backgroundTilemapSampling(
            LevelTilemapManager tilemapManager, int alignedBgY) {
        return new BackgroundTilemapSampling(
                tilemapManager.getBackgroundTilemapSourceX(),
                alignedBgY - tilemapManager.getBackgroundTilemapSourceY());
    }

    /**
     * Renders the shared sprite/object gameplay pass used after tile rendering.
     * This can also be called separately after a full-screen fade to keep
     * sprites/objects visible while the level tiles remain hidden.
     */
    public void renderSpriteObjectPass(SpriteManager spriteManager, boolean includeWaterSurface) {
        if (beginStopSpritePass(true, true, includeWaterSurface)) return;
        if (!preparingSpritePresentation && LevelSpritePresentation.enabled(lm) && !cinematicDraw) {
            drawHomingAttackEffects(spriteTables.published());
            drawPublishedSprites(layer -> !layer.isHud());
            drawHomingAttackOverlay();
        } else if (preparingSpritePresentation) {
            prepareOrDrawLiveSprites(spriteManager);
        } else {
            if (!motionAdopted || liveSpriteFrame == null) liveSpriteFrame = liveSpriteTableForDraw(spriteManager);
            drawHomingAttackEffects(liveSpriteFrame);
            drawPresentedSprites(liveSpriteFrame, lm.camera.getXWithShake(), lm.camera.getYWithShake(), layer -> !layer.isHud());
            drawHomingAttackOverlay();
        }
        if (preparingSpritePresentation) return;
        GraphicsManager graphicsManager = lm.graphicsManager;
        ZoneFeatureProvider zoneFeatureProvider = lm.zoneFeatureProvider;

        if (includeWaterSurface) {
            graphicsManager.registerCommand(disableShimmerCommand);
        }
        if (zoneFeatureProvider != null) {
            zoneFeatureProvider.render(lm.camera, lm.frameCounter);
        }
        dispatchSpecialRenderEffects(SpecialRenderEffectStage.AFTER_SPRITES, lm.frameCounter);

        // Revert to default shader for any following HUD/debug/screen-space rendering.
        graphicsManager.registerCommand(disableWaterShaderCommand);
    }

    /** Admitted once per render host instead of one engine-caller stack walk per frame. */
    private com.openggf.graphics.SpriteSatInternalAccess.Engine satAccess;
    private com.openggf.level.objects.ObjectDrawInternalAccess.BucketPass objectPass;
    private com.openggf.level.rings.RingDrawInternalAccess.Engine ringAccess;

    private com.openggf.level.objects.ObjectDrawInternalAccess.BucketPass objectPass(
            ObjectManager objectManager, GraphicsManager graphicsManager) {
        if (objectPass == null || !objectPass.boundTo(objectManager, graphicsManager)) {
            objectPass = com.openggf.level.objects.ObjectDrawInternalAccess.bucketPass(objectManager, graphicsManager);
        }
        return objectPass;
    }

    private com.openggf.level.rings.RingDrawInternalAccess.Engine ringAccess(RingManager ringManager) {
        if (ringAccess == null || !ringAccess.boundTo(ringManager)) {
            ringAccess = com.openggf.level.rings.RingDrawInternalAccess.engine(ringManager);
        }
        return ringAccess;
    }

    private void prepareOrDrawLiveSprites(SpriteManager spriteManager) {
        // Render ALL sprites in unified bucket order (7→0)
        // Sprite-to-sprite ordering is by bucket number regardless of isHighPriority
        // The sprite priority shader composites sprites with tile priority awareness
        PerformanceProfiler profiler = lm.profiler;
        profiler.beginSection("render.sprites");

        // Priority membership is mutable at runtime (plane switchers, hurt/death,
        // zone event overrides, follower objects mirroring player priority).
        // Re-validate the cached buckets against live state right before drawing
        // the unified pass; they only rebuild when the inputs actually changed.
        ObjectManager objectManager = lm.objectManager;
        RingManager ringManager = lm.ringManager;
        GraphicsManager graphicsManager = lm.graphicsManager;
        ZoneFeatureProvider zoneFeatureProvider = lm.zoneFeatureProvider;
        if (objectManager != null) {
            objectManager.refreshRenderBucketsIfChanged();
        }

        graphicsManager.setUseSpritePriorityShader(true);
        graphicsManager.setCurrentSpriteHighPriority(false);
        graphicsManager.beginPatternBatch();

        TraceGhostHook.GhostLayerRenderer traceGhostHook = selectGhostLayerHook(
                currentTraceVisibility, TraceGhostHook.active());
        GhostRenderRegistry gameplayGhosts = resolveGameplayGhostRegistry();
        TraceGhostHook.GhostLayerRenderer ghostLayerHook =
                (traceGhostHook != null || (gameplayGhosts != null && !gameplayGhosts.isEmpty()))
                        ? layeredGhostHook : null;
        if (spriteManager != null) spriteManager.prepareRenderBucketsForPass();
        // Render_Sprites lets a zone splice its own sprites into the end of a priority level
        // (Lava Reef's rocks at Render_Sprites_NextLevel). Sprite-table order is behaviour.
        com.openggf.level.render.PriorityBucketSpriteSource bucketSpriteSource =
                zoneFeatureProvider instanceof com.openggf.level.render.PriorityBucketSpriteSource source
                        ? source : null;
        {
            if (satAccess == null || !satAccess.boundTo(graphicsManager)) {
                satAccess = com.openggf.graphics.SpriteSatInternalAccess.engine(graphicsManager);
            }
            // SAT visibility uses the displayed raster. In NATIVE mode its left
            // edge can be well outside the simulation camera, even inside an arena.
            int rasterX = CameraPresentationAccess.leftWithShake(lm.camera);
            if ((lm.cachedScreenWidth & 7) == 0) {
                satAccess.beginCollection(
                        com.openggf.graphics.SpriteSatMaskPostProcessor.Raster.extended(
                                rasterX, lm.camera.getYWithShake(),
                                lm.cachedScreenWidth, lm.cachedScreenHeight));
            } else {
                satAccess.beginLogicalCollection(
                        com.openggf.graphics.SpriteSatMaskPostProcessor.LogicalViewport.h40(
                                rasterX, lm.camera.getYWithShake(),
                                lm.cachedScreenWidth, lm.cachedScreenHeight));
            }
            SpriteTableBuildProfile spriteProfile = SpriteTableBuildProfile.forModule(lm.gameModule);
            // BuildHUD/Render_HUD occupy the table head, before ordinary object buckets.
            // Its decoded native footprints compete once, even though digits have scattered art.
            if (lm.hudRenderManager != null && !lm.isHudSuppressed()) {
                SpritePresentation.layer(graphicsManager, SpritePresentation.Layer.HUD);
                HudProfileAccess.bindWorld(lm.hudRenderManager, lm.getWorldSession());
                prepareHudForDraw(lm.hudRenderManager, graphicsManager);
                graphicsManager.setCurrentSpriteHighPriority(true);
                if (spriteProfile != null && spriteProfile.projectsHudTimerAtPublication()
                        && !LevelSpritePresentation.enabled(lm)) {
                    boolean advanceTimer = !com.openggf.game.LevelDebugPlacement
                            .freezesLevelTimer(lm, lm.boundaryGameState());
                    HudProfileAccess.drawVBlankCounters(
                            lm.hudRenderManager, lm.levelGamestate, lm.camera.getFocusedSprite(), advanceTimer);
                } else {
                    lm.hudRenderManager.draw(lm.levelGamestate, lm.camera.getFocusedSprite());
                }
                graphicsManager.setCurrentSpriteHighPriority(false);
            }
            PlacedRings placedRings = spriteProfile == null ? null : spriteProfile.placedRingEmission();
            if (ringManager != null && placedRings == PlacedRings.BEFORE_OBJECT_BUCKETS) {
                SpritePresentation.layer(graphicsManager, SpritePresentation.Layer.RINGS);
                ringAccess(ringManager).drawPlaced(lm.frameCounter,
                        lm.camera.getYWithShake(), lm.camera.screenYWrapValue());
            }
            // One engine-caller check per render host, not one stack walk per bucket or frame.
            var objectPass = objectManager == null ? null : objectPass(objectManager, graphicsManager);
            var attractedRings = objectPass == null || ringManager == null ? null : ringAccess(ringManager);
            // SAT collection must follow sprite-table order, not painter order.
            // Draw_Sprite inserts into Sprite_table_input by ascending priority bucket,
            // and lower sprite slots end up in front later during rasterization.
            // Players occupy the first SST slots, ahead of same-bucket objects.
            for (int bucket = RenderPriority.MIN; bucket <= RenderPriority.MAX; bucket++) {
                graphicsManager.setCurrentSpriteSatBucket(bucket);
                if (spriteManager != null) {
                    SpritePresentation.layer(graphicsManager, SpritePresentation.Layer.PLAYER);
                    // Ghosts join the table behind their layer's players; a sprite mask clips
                    // them like the players they stand for but never arms on them.
                    spriteManager.drawPreparedUnifiedBucketWithPriority(bucket, graphicsManager, ghostLayerHook);
                }
                if (objectPass != null) {
                    SpritePresentation.layer(graphicsManager, SpritePresentation.Layer.OBJECT);
                    objectPass.draw(bucket, lm.runway.withRemnants(bucket, satAccess,
                            attractedRings == null ? java.util.List.of() : attractedRings.slottedAttracted(bucket)));
                }
                if (placedRings == null || placedRings == PlacedRings.OBJECT_SLOTS_WITH_LAYOUT_MARGINS) {
                    drawStageRingsForBucket(ringManager, graphicsManager, bucket, placedRings != null);
                }
                if (bucketSpriteSource != null) {
                    // Appended after this level's own entries, exactly as the ROM does.
                    SpritePresentation.layer(graphicsManager, SpritePresentation.Layer.OBJECT);
                    bucketSpriteSource.appendSpritesAfterPriorityBucket(bucket);
                }
            }
            graphicsManager.endSpriteSatCollectionAndReplay();
        }
        graphicsManager.flushPatternBatch();
        graphicsManager.setUseSpritePriorityShader(false);
        profiler.endSection("render.sprites");

    }

    private void renderGhostsForLayer(int bucket, boolean highPriority) {
        GhostRenderRegistry gameplayGhosts = resolveGameplayGhostRegistry();
        if (gameplayGhosts != null && !gameplayGhosts.isEmpty()) {
            gameplayGhosts.renderForLayer(bucket, highPriority);
        }
        TraceGhostHook.GhostLayerRenderer traceGhosts = selectGhostLayerHook(
                currentTraceVisibility, TraceGhostHook.active());
        if (traceGhosts != null) {
            traceGhosts.renderGhostsForLayer(bucket, highPriority);
        }
    }

    static TraceGhostHook.GhostLayerRenderer selectGhostLayerHook(
            TraceRenderVisibility visibility, TraceGhostHook.GhostLayerRenderer activeHook) {
        return visibility.showGhosts() ? activeHook : null;
    }

    private GhostRenderRegistry resolveGameplayGhostRegistry() {
        return GameServices.ghostRenderRegistryOrNull();
    }

    private boolean beginStopSpritePass(boolean player, boolean objects, boolean water) {
        if (preparingSpritePresentation || cinematicDraw || lm.runway.stop == null) return false;
        // The stop is behind the player in both the live and held rooms. Its
        // private runner replaces the held script's sprite table only.
        lm.runway.stop.draw(player, objects);
        if (!drawingLinkedStop()) return false;
        if (water) lm.graphicsManager.registerCommand(disableShimmerCommand);
        lm.graphicsManager.registerCommand(disableWaterShaderCommand);
        return true;
    }

    private void renderSpriteObjectPassFiltered(SpriteManager spriteManager, LevelManager.LevelRenderOptions options) {
        if (beginStopSpritePass(options.includePlayerSprites(), options.includeObjectSprites(), options.includeWaterSurface())) return;
        PerformanceProfiler profiler = lm.profiler;
        ObjectManager objectManager = lm.objectManager;
        RingManager ringManager = lm.ringManager;
        GraphicsManager graphicsManager = lm.graphicsManager;
        ZoneFeatureProvider zoneFeatureProvider = lm.zoneFeatureProvider;
        profiler.beginSection("render.sprites");

        if (LevelSpritePresentation.enabled(lm)) {
            drawPublishedSprites(layer -> switch (layer) {
                case PLAYER -> options.includePlayerSprites();
                case OBJECT -> options.includeObjectSprites();
                case RINGS -> options.includeRings();
                case HUD, HUD_COUNTERS -> false;
            });
        } else {
            if (!motionAdopted || liveSpriteFrame == null) liveSpriteFrame = liveSpriteTableForDraw(spriteManager);
            drawPresentedSprites(liveSpriteFrame, lm.camera.getXWithShake(), lm.camera.getYWithShake(), layer -> switch (layer) {
                        case PLAYER -> options.includePlayerSprites();
                        case OBJECT -> options.includeObjectSprites();
                        case RINGS -> options.includeRings();
                        case HUD, HUD_COUNTERS -> false;
                    });
        }
        graphicsManager.flushPatternBatch();
        graphicsManager.setUseSpritePriorityShader(false);
        profiler.endSection("render.sprites");

        if (options.includeWaterSurface()) {
            graphicsManager.registerCommand(disableShimmerCommand);
        }
        if (zoneFeatureProvider != null) {
            zoneFeatureProvider.render(lm.camera, lm.frameCounter);
        }
        graphicsManager.registerCommand(disableWaterShaderCommand);
    }

    private void drawStageRingsForBucket(RingManager ringManager,
                                         GraphicsManager graphicsManager,
                                         int bucket,
                                         boolean dormantOnly) {
        if (ringManager == null || bucket != RenderPriority.PLAYER_DEFAULT) {
            return;
        }

        SpritePresentation.layer(graphicsManager, SpritePresentation.Layer.RINGS);
        Camera camera = lm.camera;
        boolean verticalWrapEnabled = camera != null && camera.isVerticalWrapEnabled();
        if (verticalWrapEnabled) {
            graphicsManager.enableVerticalWrapAdjust(camera.getVerticalWrapRange(), camera.getY());
        }
        try {
            graphicsManager.flushPatternBatch();
            graphicsManager.setCurrentSpriteHighPriority(false);
            graphicsManager.beginPatternBatch();
            if (dormantOnly) {
                ringAccess(ringManager).drawDormantMargins(lm.frameCounter);
            } else {
                ringManager.draw(lm.frameCounter);

                // ROM: Lost rings (Ring_LostRing) use art_tile with priority bit set,
                // rendering them in front of both playfield layers (including waterfalls).
                graphicsManager.flushPatternBatch();
                graphicsManager.setCurrentSpriteHighPriority(true);
                graphicsManager.beginPatternBatch();
                ringManager.drawLostRings(lm.frameCounter);
            }

            graphicsManager.flushPatternBatch();
            graphicsManager.setCurrentSpriteHighPriority(false);
            graphicsManager.beginPatternBatch();
        } finally {
            if (verticalWrapEnabled) {
                graphicsManager.disableVerticalWrapAdjust();
            }
        }
    }

    /**
     * Renders the DEZ background during the ending cutscene (1-arg form).
     */
    public void renderEndingBackground(int bgVscroll) {
        renderEndingBackground(bgVscroll, null);
    }

    /**
     * Renders the DEZ star field background for the ending cutscene, with an
     * optional backdrop color override.
     */
    public void renderEndingBackground(int bgVscroll, float[] backdropOverride) {
        if (lm.level == null || lm.level.getMap() == null) {
            return;
        }
        if (!lm.useShaderBackground || lm.graphicsManager.getBackgroundRenderer() == null) {
            return;
        }

        // Refresh the cached viewport for the deferred BG tile pass command. The
        // ending cutscene re-enters the BG render path outside drawWithRenderOptions.
        cacheViewportForFrame();

        // This separate scene owns live scrolling, not the parked level's SAT.
        currentScrollPresentation = null;

        // The admitted ending update already published parallax with camera=(0,0)
        // and the provider's BG Y. Repeated pictures must not advance its clock or handler.

        // Force background tilemap FBO re-render every frame during the ending.
        // The cutscene fades palette lines 2-3 from white → sky colors; the tilemap
        // FBO bakes palette colors at render time, so it must be rebuilt each frame
        // to reflect the evolving palette state. Without this, the DEZ star field
        // appears at full color instantly instead of fading in with the palette.
        if (lm.tilemapManager != null) {
            lm.tilemapManager.setBackgroundTilemapDirty(true);
        }

        // Render using the existing shader pipeline
        List<GLCommand> endingCollisionCommands = lm.debugRenderer != null
                ? lm.debugRenderer.getCollisionCommands() : new ArrayList<>();
        renderBackgroundShader(endingCollisionCommands);

        // Override backdrop color for ending cutscene palette fade.
        // The deferred commands read bgRenderer fields at execution time, so
        // setting the backdrop AFTER renderBackgroundShader but BEFORE flush()
        // ensures the override takes effect.
        if (backdropOverride != null && backdropOverride.length >= 3) {
            BackgroundRenderer bgRenderer = lm.graphicsManager.getBackgroundRenderer();
            if (bgRenderer != null) {
                bgRenderer.setBackdropColor(
                        backdropOverride[0], backdropOverride[1], backdropOverride[2]);
            }
        }
    }

    /** High-priority rear-plane pixels participate in both VDP tile order and sprite occlusion. */
    private void renderReversedRearHighTiles(boolean mask) { renderReversedRearTiles(mask, 1); }

    private void renderReversedRearTiles(boolean mask, int priorityPass) {
        TilemapGpuRenderer renderer = lm.graphicsManager.getTilemapGpuRenderer();
        BackgroundRenderer background = lm.graphicsManager.getBackgroundRenderer();
        Integer atlas = mask ? pendingFboAtlasId : pendingFgAtlasId_low;
        Integer palette = mask ? pendingFboPaletteId : pendingFgPaletteId_low;
        if (renderer == null || background == null || atlas == null || palette == null) return;
        int width = mask ? pendingFboScreenW : pendingFgScreenW_low;
        int height = mask ? pendingFboScreenH : pendingFgScreenH_low;
        // The background buffer extracts the low, physical Plane B HScroll word.
        background.uploadHScroll(pendingFgHScrollView);
        renderer.enablePerLineScroll(background.getHScrollTextureId(), pendingFgHScrollView.size(), 0, 0, 0);
        float worldY = backgroundVScroll(currentAdvancedRenderFrameState, 0);
        float waterline = pendingFgWaterlineScreenY_low + pendingFgWorldOffsetY_low - worldY;
        renderer.render(backgroundPlaneSource(currentAdvancedRenderFrameState), width, height,
                mask ? 0 : viewportBuffer[0], mask ? 0 : viewportBuffer[1],
                mask ? width : viewportBuffer[2], mask ? height : viewportBuffer[3],
                0, worldY, lm.graphicsManager.getPatternAtlasWidth(), lm.graphicsManager.getPatternAtlasHeight(),
                atlas, palette,
                !mask && pendingFgUnderwaterPaletteId_low != null ? pendingFgUnderwaterPaletteId_low : 0,
                priorityPass, pendingFgVerticalWrap, mask, !mask && pendingFgUseUnderwater_low, waterline);
    }

    private void drawFrontPlane(boolean reversed, int priorityPass) {
        if (reversed) drawInRoom(lm.graphicsManager, () -> enqueueForegroundTilemapPass(priorityPass));
        else enqueueForegroundTilemapPass(priorityPass);
    }

    private void enqueueForegroundTilemapPass(int priorityPass) { enqueueForegroundTilemapPass(priorityPass, true); }

    private void enqueueForegroundTilemapPass(int priorityPass, boolean draw) {
        TilemapGpuRenderer renderer = lm.graphicsManager.getTilemapGpuRenderer();
        if (renderer == null) {
            return;
        }

        int featureZone = lm.getFeatureZoneId();
        int featureAct = lm.getFeatureActId();
        boolean hasWater = lm.waterSystem.hasWater(featureZone, featureAct);
        boolean suppressUnderwaterPalette = lm.shouldSuppressUnderwaterPalette(featureZone, featureAct);
        int waterLevel = hasWater ? lm.waterSystem.getVisualWaterLevelY(featureZone, featureAct) : 0;

        int screenW = lm.cachedScreenWidth;
        int screenH = lm.cachedScreenHeight;
        // FG tile world offsets.
        // Y: vscrollFactorFG already includes scroll-handler shake (HTZ earthquake,
        //    HCZ2 wall push, MCZ boss, etc.).  Do NOT add getShakeOffsetY() again
        //    — that caused double-amplitude shake on FG tiles.
        float worldOffsetX = foregroundOriginX();
        float worldOffsetY = foregroundOriginY();
        // Waterline tracks the same Y offset as tile rendering
        float waterlineScreenY = (float) (waterLevel - worldOffsetY);

        Integer atlasId = lm.graphicsManager.getPatternAtlasTextureId();
        Integer paletteId = lm.graphicsManager.getCombinedPaletteTextureId();
        Integer underwaterPaletteId = lm.graphicsManager.getUnderwaterPaletteTextureId();
        boolean useUnderwaterPalette = hasWater && !suppressUnderwaterPalette && underwaterPaletteId != null;

        if (atlasId == null || paletteId == null) {
            return;
        }

        // Use separate pre-allocated commands for low (0) and high (1) priority passes
        // since both are registered in the same frame
        if (priorityPass == 0) {
            pendingFgWorldOffsetX_low = worldOffsetX;
            pendingFgWorldOffsetY_low = worldOffsetY;
            pendingFgScreenW_low = screenW;
            pendingFgScreenH_low = screenH;
            pendingFgPriorityPass_low = priorityPass;
            pendingFgUseUnderwater_low = useUnderwaterPalette;
            pendingFgWaterlineScreenY_low = waterlineScreenY;
            pendingFgAtlasId_low = atlasId;
            pendingFgPaletteId_low = paletteId;
            pendingFgUnderwaterPaletteId_low = underwaterPaletteId;
            if (draw) lm.graphicsManager.registerCommand(frameCommandPool.obtain(this, FrameCommand.Kind.FG_LOW));
        } else {
            pendingFgWorldOffsetX_high = worldOffsetX;
            pendingFgWorldOffsetY_high = worldOffsetY;
            pendingFgScreenW_high = screenW;
            pendingFgScreenH_high = screenH;
            pendingFgPriorityPass_high = priorityPass;
            pendingFgUseUnderwater_high = useUnderwaterPalette;
            pendingFgWaterlineScreenY_high = waterlineScreenY;
            pendingFgAtlasId_high = atlasId;
            pendingFgPaletteId_high = paletteId;
            pendingFgUnderwaterPaletteId_high = underwaterPaletteId;
            if (draw) {
                FrameCommand high = frameCommandPool.obtain(this, FrameCommand.Kind.FG_HIGH);
                high.pairTerrain(lm.graphicsManager);
                lm.graphicsManager.registerCommand(high);
            }
        }
    }

    /**
     * Render high-priority foreground tiles to the tile priority FBO.
     * This FBO is sampled by the sprite priority shader to determine
     * if low-priority sprites should be hidden behind high-priority tiles.
     */
    void renderHighPriorityTilesToFBO(boolean suppressFrontScenery) {
        if (!lm.graphicsManager.isGlInitialized() || lm.graphicsManager.isHeadlessMode()) return;
        pendingFboSuppressFrontScenery = suppressFrontScenery;
        TilePriorityFBO fbo = lm.graphicsManager.getTilePriorityFBO();
        // Only allocation or resize can disturb a caller's framebuffer here.
        if (fbo == null || !fbo.isInitialized()
                || fbo.getWidth() != lm.cachedScreenWidth || fbo.getHeight() != lm.cachedScreenHeight) {
            int drawFbo = com.openggf.platform.gl.GL.glGetInteger(com.openggf.platform.gl.GL.GL_DRAW_FRAMEBUFFER_BINDING);
            int readFbo = com.openggf.platform.gl.GL.glGetInteger(com.openggf.platform.gl.GL.GL_READ_FRAMEBUFFER_BINDING);
            try { fbo = lm.graphicsManager.getTilePriorityFBO(lm.cachedScreenWidth, lm.cachedScreenHeight); }
            finally { restoreFramebufferBindings(drawFbo, readFbo); }
        }
        if (fbo == null || !fbo.isInitialized()) {
            return;
        }

        TilemapGpuRenderer renderer = lm.graphicsManager.getTilemapGpuRenderer();
        if (renderer == null) {
            return;
        }

        Integer atlasId = lm.graphicsManager.getPatternAtlasTextureId();
        Integer paletteId = lm.graphicsManager.getCombinedPaletteTextureId();
        if (atlasId == null || paletteId == null) {
            return;
        }

        int screenW = lm.cachedScreenWidth;
        int screenH = lm.cachedScreenHeight;
        float fgWorldOffsetX = foregroundOriginX();
        // The mask must use the same Plane A origin as the visible foreground pass;
        // S3K scroll handlers can decouple foreground VScroll from camera Y.
        float fgWorldOffsetY = foregroundOriginY();

        pendingFboScreenW = screenW;
        pendingFboScreenH = screenH;
        pendingFboFgWorldOffsetX = fgWorldOffsetX;
        pendingFboSceneryWidth = lm.runway == null ? screenW
                : columnsBefore(lm.runway.shown(currentScrollPresentation).sceneryEnd());
        pendingFboFrontWidth = currentAdvancedRenderFrameState.reversePlaneAssignment() ? roomColumns() : screenW;
        pendingFboFgWorldOffsetY = fgWorldOffsetY;
        pendingFboAtlasId = atlasId;
        pendingFboPaletteId = paletteId;
        lm.graphicsManager.registerCommand(frameCommandPool.obtain(this, FrameCommand.Kind.HIGH_FBO));
    }
}
