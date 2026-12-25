package com.openggf.level;

import com.openggf.game.EngineOnly;
import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.data.Rom;
import com.openggf.game.GameServices;
import com.openggf.game.GameModule;
import com.openggf.game.ScrollHandlerProvider;
import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.game.rewind.snapshot.ParallaxSnapshot;
import com.openggf.game.session.SessionManager;
import com.openggf.game.session.WorldSession;
import com.openggf.level.scroll.BgTilemapUpdateMode;
import com.openggf.level.scroll.CameraDrivenScrollHandler;
import com.openggf.level.scroll.ScrollOutputRebuilder;
import com.openggf.level.scroll.ZoneScrollHandler;

import java.io.IOException;
import java.util.logging.Logger;

/**
 * Manages parallax scrolling effects.
 * Outputs scroll values compatible with the LevelManager rendering system.
 *
 * <p>All game-specific scroll logic is provided by the current
 * {@link ScrollHandlerProvider} obtained from the active {@link GameModule}.
 * ParallaxManager itself contains no game-specific imports or constants.
 */
@com.openggf.game.ModApi
public class ParallaxManager implements RewindSnapshottable<ParallaxSnapshot> {
    private static final Logger LOGGER = Logger.getLogger(ParallaxManager.class.getName());

    public static final int VISIBLE_LINES = 224;

    // Packed as (planeA << 16) | (planeB & 0xFFFF)
    private final int[] hScroll = new int[VISIBLE_LINES];
    // Optional per-line BG VScroll deltas (added on top of vscrollFactorBG).
    private final short[] vScrollPerLineBG = new short[VISIBLE_LINES];
    // Per-column VScroll buffer size: ceil(screenWidth / 16). 20 at native 320px.
    private int BG_VSCROLL_COLUMN_COUNT;
    private short[] vScrollPerColumnBG;
    private int FG_VSCROLL_COLUMN_COUNT;
    private short[] vScrollPerColumnFG;

    public ParallaxManager() {
        int screenWidth;
        try {
            screenWidth = GameServices.configuration().getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS);
        } catch (Exception e) {
            screenWidth = 320;
        }
        BG_VSCROLL_COLUMN_COUNT = columnCount(screenWidth);
        FG_VSCROLL_COLUMN_COUNT = columnCount(screenWidth);
        vScrollPerColumnBG = new short[BG_VSCROLL_COLUMN_COUNT];
        vScrollPerColumnFG = new short[FG_VSCROLL_COLUMN_COUNT];
    }

    private static int columnCount(int width) {
        return (width + 15) / 16;
    }

    /** Per-column VScroll entries: one per 16 pixels of the picture width. */
    int vScrollColumnCount() {
        return BG_VSCROLL_COLUMN_COUNT;
    }

    /**
     * Resizes the per-column VScroll tables after the picture width changes mid-level (a game
     * resumed from the master title at a new aspect). Column values are refilled every frame.
     */
    void resizeForDisplayWidth(int screenWidth) {
        int columns = columnCount(Math.max(1, screenWidth));
        if (columns == BG_VSCROLL_COLUMN_COUNT && columns == FG_VSCROLL_COLUMN_COUNT) return;
        BG_VSCROLL_COLUMN_COUNT = columns;
        FG_VSCROLL_COLUMN_COUNT = columns;
        vScrollPerColumnBG = new short[columns];
        vScrollPerColumnFG = new short[columns];
    }

    private boolean hasPerLineVScrollBG = false;
    private boolean hasPerColumnVScrollBG = false;
    private boolean hasPerColumnVScrollFG = false;

    private int minScroll = 0;
    private int maxScroll = 0;

    private short vscrollFactorFG;
    private short vscrollFactorBG;

    // Game-agnostic scroll handler provider (from current GameModule)
    private ScrollHandlerProvider scrollProvider;
    private boolean providerLoaded = false;
    /** The level that actually injected this manager, never a borrowed singleton level. */
    private LevelManager loadedLevelOwner;
    private int contributedZone = -1;
    private ZoneScrollHandler contributedHandler;

    // Host capture intent is installed before advancing a service. It survives
    // picture-history cuts and does not depend on renderer attachment/publication.
    private boolean motionCaptureEnabled;

    void motionCaptureEnabled(boolean enabled) {
        motionCaptureEnabled = enabled;
    }

    private com.openggf.level.scroll.ScrollProjectionPhase projectionPhase;
    private BackgroundBuildParameters backgroundBuild;
    private com.openggf.game.internal.BackgroundColumnProjection backgroundColumns;

    private int currentZone = -1;
    private int currentAct = -1;

    // Screen shake offsets propagated from zone handlers
    private int currentShakeOffsetX = 0;
    private int currentShakeOffsetY = 0;

    // Cached BG camera X from the active scroll handler (Integer.MIN_VALUE = no offset)
    private int cachedBgCameraX = Integer.MIN_VALUE;
    private int cachedBgPeriodWidth = 512;
    private BgTilemapUpdateMode cachedBgTilemapUpdateMode = BgTilemapUpdateMode.STATIC_WINDOW;

    /**
     * Reset zone state to force reinitialization on next initZone call.
     * Useful for tests to ensure deterministic state.
     */
    public void resetZoneState() {
        currentZone = -1;
        currentAct = -1;
        if (scrollProvider != null) {
            scrollProvider.resetZoneState();
        }
    }

    /**
     * Resets all mutable state without destroying the singleton instance.
     * Clears scroll factors and provider so the next load starts fresh.
     */
    public void resetState() {
        resetZoneState();
        scrollProvider = null;
        providerLoaded = false;
        loadedLevelOwner = null;
        contributedZone = -1;
        contributedHandler = null;
        vscrollFactorFG = 0;
        vscrollFactorBG = 0;
        currentShakeOffsetX = 0;
        currentShakeOffsetY = 0;
        cachedBgCameraX = Integer.MIN_VALUE;
        projectionPhase = null;
        backgroundBuild = null;
        backgroundColumns = null;
        cachedBgPeriodWidth = 512;
        cachedBgTilemapUpdateMode = BgTilemapUpdateMode.STATIC_WINDOW;
        minScroll = 0;
        maxScroll = 0;
        java.util.Arrays.fill(hScroll, 0);
        java.util.Arrays.fill(vScrollPerLineBG, (short) 0);
        java.util.Arrays.fill(vScrollPerColumnBG, (short) 0);
        java.util.Arrays.fill(vScrollPerColumnFG, (short) 0);
        hasPerLineVScrollBG = false;
        hasPerColumnVScrollBG = false;
        hasPerColumnVScrollFG = false;
    }

    public void load(Rom rom) {
        bindLoadedLevelOwner(GameServices.levelOrNull());
        if (providerLoaded) {
            return;
        }

        // Get the game-specific scroll handler provider
        GameModule module = GameServices.module();

        if (module != null) {
            scrollProvider = module.getScrollHandlerProvider();
            if (scrollProvider != null) {
                try {
                    scrollProvider.load(rom);
                    providerLoaded = true;
                } catch (IOException e) {
                    LOGGER.warning("Failed to load game scroll provider: " + e.getMessage());
                    scrollProvider = null;
                }
            }
        }
    }

    private void bindLoadedLevelOwner(LevelManager candidate) {
        loadedLevelOwner = candidate != null && candidate.parallaxManager == this ? candidate : null;
    }

    /**
     * Compatibility overload for callers that supplied the obsolete game-level
     * background-Y hint. The active zone handler is authoritative.
     */
    @EngineOnly
    @Deprecated
    public void update(int zoneId, int actId, Camera camera, int frameCounter, int ignoredBackgroundY) {
        update(zoneId, actId, camera, frameCounter);
    }

    /** Compatibility overload retaining the obsolete background-Y hint. */
    @EngineOnly
    @Deprecated
    public void update(int zoneId, int actId, Camera camera, int frameCounter,
            int ignoredBackgroundY, Level level) {
        update(zoneId, actId, camera, frameCounter, level);
    }

    public void initZone(int zoneId, int actId, int cameraX, int cameraY) {
        if (zoneId != currentZone || actId != currentAct) {
            currentZone = zoneId;
            currentAct = actId;
            if (zoneId == contributedZone) {
                if (contributedHandler != null) contributedHandler.init(actId, cameraX, cameraY);
            } else if (scrollProvider != null) {
                scrollProvider.initForZone(zoneId, actId, cameraX, cameraY);
            }
        }
    }

    public int[] getHScroll() {
        return hScroll;
    }

    public int getMinScroll() {
        return minScroll;
    }

    public int getMaxScroll() {
        return maxScroll;
    }

    /**
     * Get the raw hScroll buffer for shader-based rendering.
     * This returns the packed (FG << 16 | BG) format array.
     * The BackgroundRenderer extracts BG values during upload.
     */
    public int[] getHScrollForShader() {
        return hScroll;
    }

    public short getVscrollFactorFG() {
        return vscrollFactorFG;
    }

    public short getVscrollFactorBG() {
        return vscrollFactorBG;
    }

    /**
     * Returns the active zone scroll handler for the given zone, or null.
     * Used by event handlers that need to communicate directly with
     * their zone's scroll handler (e.g., HCZ2 wall-chase driving SwScrlHcz).
     */
    public ZoneScrollHandler getHandler(int zoneId) {
        return zoneId == contributedZone ? contributedHandler
                : scrollProvider != null ? scrollProvider.getHandler(zoneId) : null;
    }

    /**
     * Optional per-line BG VScroll values for shader-based heat haze effects.
     *
     * @return 224-entry per-line VScroll array, or null when not active
     */
    public short[] getVScrollPerLineBGForShader() {
        return hasPerLineVScrollBG ? vScrollPerLineBG : null;
    }

    /**
     * Optional per-column BG VScroll values for shader-based column distortion effects.
     *
     * @return per-column VScroll array (ceil(screenWidth/16) entries), or null when not active
     */
    public short[] getVScrollPerColumnBGForShader() {
        return hasPerColumnVScrollBG ? vScrollPerColumnBG : null;
    }

    /**
     * Optional per-column FG VScroll values for shader-based column distortion effects.
     * Used by the S3K Gumball bonus stage to make machine body tiles drift with the
     * gumball machine object.
     *
     * @return per-column FG VScroll array (ceil(screenWidth/16) entries), or null when not active
     */
    public short[] getVScrollPerColumnFGForShader() {
        return hasPerColumnVScrollFG ? vScrollPerColumnFG : null;
    }

    /**
     * Get the BG camera X position from the active scroll handler.
     * Used by LevelManager to determine which region of a wide BG map
     * to render into the 512px VDP nametable tilemap.
     *
     * @return BG camera X in pixels, or Integer.MIN_VALUE if no offset needed
     */
    public int getBgCameraX() {
        return cachedBgCameraX;
    }

    /**
     * Get the required BG tilemap period width from the active scroll handler.
     *
     * @return Period width in pixels (default 512)
     */
    public int getBgPeriodWidth() {
        return cachedBgPeriodWidth;
    }

    /** Returns the active handler's Plane B residency model. */
    public BgTilemapUpdateMode getBgTilemapUpdateMode() {
        return cachedBgTilemapUpdateMode;
    }

    /**
     * Get the current horizontal shake offset for this frame.
     * This is propagated from the active zone scroll handler when screen shake is active.
     * Used by LevelManager to set camera shake offsets for FG tiles and sprites.
     *
     * @return Horizontal shake offset in pixels, or 0 if no shake
     */
    public int getShakeOffsetX() {
        return currentShakeOffsetX;
    }

    /**
     * Get the current vertical shake offset for this frame.
     * This is propagated from the active zone scroll handler when screen shake is active.
     * Used by LevelManager to set camera shake offsets for FG tiles and sprites.
     *
     * @return Vertical shake offset in pixels, or 0 if no shake
     */
    public int getShakeOffsetY() {
        return currentShakeOffsetY;
    }

    /**
     * Get the current Tornado X velocity (pixels per frame) for SCZ objects.
     * ROM: loc_36776 adds Tornado_Velocity_X to object x_pos each frame.
     */
    public int getTornadoVelocityX() {
        return scrollProvider != null ? scrollProvider.getTornadoVelocityX() : 0;
    }

    /**
     * Get the current Tornado Y velocity (pixels per frame) for SCZ objects.
     * ROM: loc_36776 adds Tornado_Velocity_Y to object y_pos each frame.
     */
    public int getTornadoVelocityY() {
        return scrollProvider != null ? scrollProvider.getTornadoVelocityY() : 0;
    }

    /**
     * Get the current background camera X offset used by WFZ scripted objects.
     * ROM equivalent: Camera_BG_X_offset.
     */
    public int getCameraBgXOffset() {
        return scrollProvider != null ? scrollProvider.getCameraBgXOffset() : 0;
    }

    /**
     * Set the screen shake flag for MCZ.
     * @deprecated Use GameServices.gameState().setScreenShakeActive() directly.
     *             Screen shake is now a global state that all zones check.
     */
    @EngineOnly
    @Deprecated
    public void setScreenShakeFlag(boolean screenShakeFlag) {
        GameServices.gameState().setScreenShakeActive(screenShakeFlag);
    }

    public void update(int zoneId, int actId, Camera cam, int frameCounter) {
        updateScrollOutput(zoneId, actId, cam, frameCounter, false, 0);
    }

    private void updateScrollOutput(int zoneId, int actId, Camera cam, int frameCounter,
                                    boolean rebuild, int xOffset) {
        // Clear scroll buffer to ensure deterministic state
        // (some zone handlers intentionally leave lines unwritten)
        java.util.Arrays.fill(hScroll, 0);

        minScroll = Integer.MAX_VALUE;
        maxScroll = Integer.MIN_VALUE;

        // Reset shake offsets at start of frame
        currentShakeOffsetX = 0;
        currentShakeOffsetY = 0;
        java.util.Arrays.fill(vScrollPerLineBG, (short) 0);
        java.util.Arrays.fill(vScrollPerColumnBG, (short) 0);
        java.util.Arrays.fill(vScrollPerColumnFG, (short) 0);
        hasPerLineVScrollBG = false;
        hasPerColumnVScrollBG = false;
        hasPerColumnVScrollFG = false;

        int cameraX = cam.getX() + xOffset;
        int cameraY = cam.getY();
        vscrollFactorFG = (short) cameraY;

        ZoneScrollHandler sampledHandler = null;
        // Native providers and contributed handlers use the same update path.
        if (scrollProvider != null || zoneId == contributedZone) {
            // Reconciliation is not the pending native initialization dispatch.
            // In particular, a capture before initial Process_Sprites must keep
            // that first init owned by the next ordinary scroll pass.
            if (!rebuild) initZone(zoneId, actId, cameraX, cameraY);

            ZoneScrollHandler handler = getHandler(zoneId);
            sampledHandler = handler;
            if (handler != null) {
                if (rebuild && (currentZone != zoneId || currentAct != actId)
                        && !(handler instanceof ScrollOutputRebuilder)
                        && handler.captureRewindState() != null) {
                    // This handler has not published its first native output,
                    // and exposes no separate output-only reconstruction. Keep
                    // the pending scene flat instead of consuming that dispatch.
                    cachedBgCameraX = Integer.MIN_VALUE;
                    cachedBgPeriodWidth = 512;
                    cachedBgTilemapUpdateMode = BgTilemapUpdateMode.STATIC_WINDOW;
                    vscrollFactorBG = 0;
                    fillMinimal(cameraX);
                    offsetForegroundWords(hScroll, xOffset);
                    return;
                }
                if (rebuild && handler instanceof ScrollOutputRebuilder rebuilder) {
                    rebuilder.rebuildOutput(hScroll, cameraX, cameraY, frameCounter, actId);
                } else {
                    handler.update(hScroll, cameraX, cameraY, frameCounter, actId);
                }
                minScroll = handler.getMinScrollOffset();
                maxScroll = handler.getMaxScrollOffset();
                vscrollFactorBG = handler.getVscrollFactorBG();
                currentShakeOffsetX = handler.getShakeOffsetX();
                currentShakeOffsetY = handler.getShakeOffsetY();
                cachedBgCameraX = handler.getBgCameraX();
                cachedBgPeriodWidth = handler.getBgPeriodWidth();
                cachedBgTilemapUpdateMode = handler.getBgTilemapUpdateMode();
                capturePerLineVScroll(handler);
                capturePerColumnVScroll(handler);
                capturePerColumnVScrollFG(handler);

                // FG vscroll: handlers that apply screen shake (MCZ, HTZ earthquake)
                // return a non-zero value including the ripple offset.
                // Handlers that don't override FG vscroll return 0 (the default).
                // An internal ExplicitForegroundVerticalScroll handler means its 0 as well.
                short handlerFgVscroll = handler.getVscrollFactorFG();
                if (handlerFgVscroll != 0
                        || handler instanceof com.openggf.game.internal.ExplicitForegroundVerticalScroll explicit
                        && explicit.foregroundVerticalScrollExplicit()) {
                    vscrollFactorFG = handlerFgVscroll;
                } else if (handler instanceof CameraDrivenScrollHandler) {
                    // A driver can move the live camera after publishing the
                    // foreground Y and sprite camera together.
                    vscrollFactorFG = cam.getYCopy();
                } else {
                    vscrollFactorFG = (short) cam.getY();
                }
            } else {
                cachedBgCameraX = Integer.MIN_VALUE;
                cachedBgPeriodWidth = 512;
                cachedBgTilemapUpdateMode = BgTilemapUpdateMode.STATIC_WINDOW;
                fillMinimal(cameraX);
            }
        } else {
            cachedBgTilemapUpdateMode = BgTilemapUpdateMode.STATIC_WINDOW;
            fillMinimal(cameraX);
        }
        freezeProjection(sampledHandler, cam, frameCounter, actId, xOffset);
        offsetForegroundWords(hScroll, xOffset);
    }

    private static void offsetForegroundWords(int[] words, int offset) {
        if (offset == 0) return;
        for (int line = 0; line < words.length; line++) {
            if (words[line] != 0) words[line] += offset << 16;
        }
    }

    private void freezeProjection(ZoneScrollHandler handler, Camera camera, int frame, int act, int xOffset) {
        var level = GameServices.levelOrNull();
        boolean directed = level != null && level.gameModule != null
                && level.gameModule.getGameService(
                        com.openggf.level.scroll.DirectedScrollPresentation.class) != null;
        // A NATIVE widescreen picture held at a camera bound resamples the background
        // from this phase (LevelScrollPresentation.insetForPresentation).
        boolean heldPicture = camera != null && com.openggf.camera.CameraPresentationAccess.hasMargin(camera);
        if (!directed && (!(motionCaptureEnabled || heldPicture)
                || !(handler instanceof com.openggf.level.scroll.ScrollProjectionSource))) {
            projectionPhase = null;
            backgroundBuild = null;
            backgroundColumns = null;
            return;
        }
        // Live interpolation needs a frozen scroll phase to match deformation bands
        // during vertical pans. Descriptor and column capture remain director-only.
        backgroundBuild = directed ? BackgroundBuildParameters.capture(level) : null;
        backgroundColumns = directed && level.zoneFeatureProvider
                instanceof com.openggf.game.internal.BackgroundColumnProjectionSource source
                ? source.captureBackgroundColumns() : null;
        var output =
                new com.openggf.level.scroll.ScrollProjection(
                        hScroll,
                        getVScrollPerLineBGForShader(),
                        getVScrollPerColumnBGForShader(),
                        getVScrollPerColumnFGForShader(),
                        vscrollFactorFG,
                        vscrollFactorBG,
                        cachedBgCameraX,
                        cachedBgPeriodWidth,
                        currentShakeOffsetX,
                        currentShakeOffsetY,
                        cachedBgTilemapUpdateMode);
        var context =
                new com.openggf.level.scroll.ScrollProjectionContext(
                        camera.getX() + xOffset,
                        camera.getY(),
                        frame,
                        act,
                        camera.getWidth(),
                        camera.getHeight(),
                        output);
        if (handler instanceof com.openggf.level.scroll.ScrollProjectionSource source) {
            var nativePhase = source.captureProjection(context);
            projectionPhase = xOffset == 0 || nativePhase == null ? nativePhase : view -> {
                var sampled = nativePhase.sample(new com.openggf.level.scroll.ScrollView(
                        view.cameraX() + xOffset, view.cameraY(), view.width(), view.height()));
                int[] words = sampled.horizontal();
                offsetForegroundWords(words, xOffset);
                return new com.openggf.level.scroll.ScrollProjection(words, sampled.backgroundLines(),
                        sampled.backgroundColumns(), sampled.foregroundColumns(), sampled.foregroundY(),
                        sampled.backgroundY(), sampled.backgroundX(), sampled.backgroundPeriod(),
                        sampled.shakeX(), sampled.shakeY(), sampled.tilemapMode(), sampled.spritePositions());
            };
        } else if (handler == null) {
            // This is the existing fillMinimal arithmetic, without a native handler to advance.
            projectionPhase =
                    view -> {
                        int[] horizontal = new int[view.height()];
                        short foreground = (short) -view.cameraX();
                        short background = (short) (-(view.cameraX() + xOffset) + ((view.cameraX() + xOffset) >> 1));
                        java.util.Arrays.fill(horizontal, packScrollWords(foreground, background));
                        return new com.openggf.level.scroll.ScrollProjection(
                                horizontal,
                                null,
                                null,
                                null,
                                (short) view.cameraY(),
                                output.backgroundY(),
                                output.backgroundX(),
                                output.backgroundPeriod(),
                                0,
                                0,
                                output.tilemapMode());
                    };
        } else {
            // Contributed native handlers remain valid gameplay handlers. Only a directed
            // sampling request needs the additional, explicit presentation capability.
            projectionPhase = null;
        }
    }

    com.openggf.level.scroll.ScrollProjectionPhase projectionPhase() {
        return projectionPhase;
    }

    com.openggf.game.internal.BackgroundColumnProjection backgroundColumnProjection() {
        return backgroundColumns;
    }

    BackgroundBuildParameters backgroundBuildParameters() {
        return backgroundBuild;
    }

    /**
     * Advances scroll routines that drive foreground camera movement as gameplay
     * state. Render-time parallax updates must only consume the resulting state.
     */
    public boolean advanceCameraDrivenScroll(int zoneId, int actId, Camera cam, int frameCounter) {
        if (!providerLoaded) {
            WorldSession worldSession = SessionManager.getCurrentWorldSession();
            if (worldSession != null) {
                Rom rom = worldSession.getDataSource().rom().orElse(null);
                if (rom != null) {
                    load(rom);
                }
            }
        }
        if (scrollProvider == null && zoneId != contributedZone || cam == null) {
            return false;
        }
        initZone(zoneId, actId, cam.getX(), cam.getY());
        ZoneScrollHandler handler = getHandler(zoneId);
        if (handler instanceof CameraDrivenScrollHandler cameraDriven) {
            return cameraDriven.advanceCameraForFrame(cam, actId);
        }
        return false;
    }

    /**
     * Update parallax scrolling with dynamic art streaming support.
     * This overload handles zone-specific dynamic art updates (HTZ mountains/clouds).
     *
     * @param zoneId Zone identifier
     * @param actId Act identifier
     * @param cam Camera instance
     * @param frameCounter Current frame counter
     * @param level Level instance for dynamic art updates (may be null)
     */
    public void update(int zoneId, int actId, Camera cam, int frameCounter, Level level) {
        updateLevelOutput(zoneId, actId, cam, frameCounter, level, false, 0);
    }

    /** Rewind may rebuild the output without advancing handler state. */
    void rebuildDerivedOutput(int zoneId, int actId, Camera cam, int frameCounter, Level level) {
        updateLevelOutput(zoneId, actId, cam, frameCounter, level, true, 0);
    }

    /** Compose the background from the continuous X, then publish foreground words in world space. */
    void updateLevelOutput(int zoneId, int actId, Camera cam, int frameCounter, Level level,
                           boolean rebuild, int xOffset) {
        updateScrollOutput(zoneId, actId, cam, frameCounter, rebuild, xOffset);
        if (level == null) return;
        if (zoneId == contributedZone) {
            if (contributedHandler instanceof com.openggf.game.internal.ScrollDrivenArt art) art.redraw(level, cam.getX() + xOffset);
        } else if (scrollProvider != null) {
            scrollProvider.updateDynamicArt(level, cam.getX() + xOffset);
        }
    }

    /**
     * Update parallax for the ending cutscene.
     * <p>
     * Uses camera (0,0) and a fixed BG vscroll value from the ending provider.
     * Delegates to the scroll provider's ending handler for the
     * zone-specific scroll behavior during the ending sequence.
     *
     * @param zoneId     zone ID for the ending zone
     * @param actId      act ID
     * @param frameCounter current frame counter
     * @param bgVscroll  ending BG vertical scroll (ROM: Camera_BG_Y_pos)
     */
    public void updateForEnding(int zoneId, int actId, int frameCounter, int bgVscroll) {
        // This separate owner publishes special-ending output, not the ordinary
        // handler's camera projection. Never pair it with an older directed phase.
        projectionPhase = null;
        backgroundBuild = null;
        backgroundColumns = null;
        java.util.Arrays.fill(hScroll, 0);
        minScroll = Integer.MAX_VALUE;
        maxScroll = Integer.MIN_VALUE;

        // Camera is (0,0) during ending
        vscrollFactorFG = 0;
        vscrollFactorBG = (short) bgVscroll;
        cachedBgTilemapUpdateMode = BgTilemapUpdateMode.STATIC_WINDOW;

        // Initialize zone if needed
        initZone(zoneId, actId, 0, 0);

        // Delegate to the provider for game-specific ending scroll
        if (scrollProvider != null) {
            if (scrollProvider.updateForEnding(hScroll, zoneId, actId, frameCounter, vscrollFactorBG)) {
                // Provider handled the ending - extract results from the handler
                ZoneScrollHandler handler = getHandler(zoneId);
                if (handler != null) {
                    minScroll = handler.getMinScrollOffset();
                    maxScroll = handler.getMaxScrollOffset();
                    vscrollFactorBG = handler.getVscrollFactorBG();
                    cachedBgCameraX = handler.getBgCameraX();
                    cachedBgPeriodWidth = handler.getBgPeriodWidth();
                    cachedBgTilemapUpdateMode = handler.getBgTilemapUpdateMode();
                }
            }
        }
    }

    // ========== Helper Methods ==========

    private static int packScrollWords(short fg, short bg) {
        return ((fg & 0xFFFF) << 16) | (bg & 0xFFFF);
    }

    private void fillMinimal(int cameraX) {
        short fgScroll = (short) -cameraX;
        int offset = cameraX >> 1;
        short bgScroll = (short) (fgScroll + offset);
        int packed = packScrollWords(fgScroll, bgScroll);

        int offsetShort = (short) offset;
        minScroll = offsetShort;
        maxScroll = offsetShort;

        for (int line = 0; line < VISIBLE_LINES; line++) {
            hScroll[line] = packed;
        }
    }

    private void capturePerLineVScroll(ZoneScrollHandler handler) {
        short[] perLine = handler.getPerLineVScrollBG();
        if (perLine == null || perLine.length == 0) {
            hasPerLineVScrollBG = false;
            return;
        }
        int count = Math.min(VISIBLE_LINES, perLine.length);
        System.arraycopy(perLine, 0, vScrollPerLineBG, 0, count);
        if (count < VISIBLE_LINES) {
            java.util.Arrays.fill(vScrollPerLineBG, count, VISIBLE_LINES, (short) 0);
        }
        hasPerLineVScrollBG = true;
    }

    private void capturePerColumnVScroll(ZoneScrollHandler handler) {
        short[] perColumn = handler.getPerColumnVScrollBG();
        if (perColumn == null || perColumn.length == 0) {
            hasPerColumnVScrollBG = false;
            return;
        }
        int count = Math.min(BG_VSCROLL_COLUMN_COUNT, perColumn.length);
        System.arraycopy(perColumn, 0, vScrollPerColumnBG, 0, count);
        if (count < BG_VSCROLL_COLUMN_COUNT) {
            java.util.Arrays.fill(vScrollPerColumnBG, count, BG_VSCROLL_COLUMN_COUNT, (short) 0);
        }
        hasPerColumnVScrollBG = true;
    }

    private void capturePerColumnVScrollFG(ZoneScrollHandler handler) {
        short[] perColumn = handler.getPerColumnVScrollFG();
        if (perColumn == null || perColumn.length == 0) {
            hasPerColumnVScrollFG = false;
            return;
        }
        int count = Math.min(FG_VSCROLL_COLUMN_COUNT, perColumn.length);
        System.arraycopy(perColumn, 0, vScrollPerColumnFG, 0, count);
        if (count < FG_VSCROLL_COLUMN_COUNT) {
            java.util.Arrays.fill(vScrollPerColumnFG, count, FG_VSCROLL_COLUMN_COUNT, (short) 0);
        }
        hasPerColumnVScrollFG = true;
    }

    // ── RewindSnapshottable ───────────────────────────────────────────────

    @Override
    public String key() {
        return "parallax";
    }

    private record HandlerSelection(int zone, int act) { }

    /** Immutable logical data only; no level, provider or handler reference enters history. */
    private record HandlerRewindState(int initializedZone, int initializedAct,
                                      HandlerSelection selection, Object logicalState) { }

    @Override
    public ParallaxSnapshot capture() {
        // The owning loaded handler already has logical state before the first
        // init/scroll dispatch. Keep it together with the exact init cursor so
        // restoring that valid boundary neither loses state nor consumes init.
        HandlerSelection selection = rewindSelection();
        if (selection == null) return new ParallaxSnapshot(captureActiveHandlerRewindState());
        ZoneScrollHandler handler = getHandler(selection.zone());
        return new ParallaxSnapshot(new HandlerRewindState(currentZone, currentAct, selection,
                handler != null ? handler.captureRewindState() : null));
    }

    @Override
    public void restore(ParallaxSnapshot s) {
        if (s.handlerRewindState() instanceof HandlerRewindState saved) {
            currentZone = saved.initializedZone();
            currentAct = saved.initializedAct();
            ZoneScrollHandler handler = getHandler(saved.selection().zone());
            if (handler != null) {
                handler.restoreRewindState(saved.logicalState());
            } else if (saved.logicalState() != null) {
                throw new IllegalStateException("Missing restored parallax handler for " + saved.selection());
            }
            return;
        }
        // Legacy markers retain their former behavior. Dense/scalar output is
        // still rebuilt by GameplayModeContext after all logical owners restore.
        ZoneScrollHandler handler = activeHandler();
        if (handler != null) {
            handler.restoreRewindState(s.handlerRewindState());
        }
    }

    private HandlerSelection rewindSelection() {
        // A loaded context is admitted only by load()'s injected-owner identity
        // check. Standalone/contributed managers never borrow the active level.
        if (loadedLevelOwner != null && loadedLevelOwner.getCurrentLevel() != null) {
            return new HandlerSelection(loadedLevelOwner.getCurrentZone(), loadedLevelOwner.getCurrentAct());
        }
        if (currentZone >= 0) return new HandlerSelection(currentZone, currentAct);
        if (contributedZone >= 0) return new HandlerSelection(contributedZone, -1);
        return null;
    }

    private Object captureActiveHandlerRewindState() {
        ZoneScrollHandler handler = activeHandler();
        return handler != null ? handler.captureRewindState() : null;
    }

    /**
     * Engine load lifecycle: a null contributed handler explicitly retains flat hosted scrolling.
     */
    void installContributedHandler(int logicalZone, ZoneScrollHandler handler) {
        if (contributedZone >= 0 || logicalZone >= 0) {
            currentZone = -1;
            currentAct = -1;
        }
        contributedZone = logicalZone;
        contributedHandler = handler;
    }

    ScrollHandlerProvider checkpointScrollProvider() {
        return currentZone == contributedZone ? null : scrollProvider;
    }

    private ZoneScrollHandler activeHandler() {
        return getHandler(currentZone);
    }
}
