package com.openggf.level.objects;

import com.openggf.camera.Camera;
import com.openggf.camera.CameraPresentationAccess;
import com.openggf.game.GameStateManager;
import com.openggf.game.LevelState;
import com.openggf.game.PlayableEntity;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.SpritePresentation;
import com.openggf.level.Palette;
import com.openggf.level.PatternDesc;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpritePieceRenderer;

import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

@com.openggf.game.ModApi
public class HudRenderManager {
    /** A hosted run's scene covers the level with its menu: the HUD is not drawn (the timer runs). */
    boolean coveredByHost;
    /** TIME shows hundredths (0:00.00): the display setting, or a hosted run asking for it. */
    boolean timeHundredths;
    boolean hostTimeHundredths;
    /** A hosted run's own clock for TIME, in frames, or -1 for the act timer. Presentation only. */
    long hostTimeFrames = -1;
    /** Remaining attempts shown on the native lives row, or -1 for the game's lives. */
    int hostLives = -1;
    private static final long FRAMES_PER_TEN_MINUTES = 10L * 60 * 60;
    /**
     * The colon's ink columns (first and last, shadow included) in this game's HUD art, measured
     * from its lower tile when the art is installed; -1 until then. With hundredths the colon and
     * the point take only their ink plus a small gap, instead of a whole eight-pixel cell.
     */
    int separatorInkLeft = -1;
    int separatorInkRight = -1;
    int timePointPatternIndex = -1;
    com.openggf.game.session.WorldSession presentationWorld;

    private static final java.util.logging.Logger LOGGER =
            java.util.logging.Logger.getLogger(HudRenderManager.class.getName());

    private final GraphicsManager graphicsManager;
    /** Admitted once for this render host instead of one engine-caller stack walk per frame. */
    private com.openggf.graphics.SpriteSatInternalAccess.Engine satAccess;
    private final Camera camera;
    private final GameStateManager gameState;
    private final PatternDesc staticPieceDesc = new PatternDesc();

    private int digitPatternIndex;
    private int livesNumbersPatternIndex;
    private int hexDigitsPatternIndex;
    private HudStaticArt staticHudArt;
    private int staticHudPatternIndex;
    private com.openggf.game.internal.HudSatLayout nativeSatLayout;
    private boolean collectingSatFragments;
    // Reusable SAT geometry scratch and lambda-free callback for submitGroups().
    private final java.util.ArrayList<com.openggf.graphics.SpriteSatEntry> satGeometryScratch = new java.util.ArrayList<>(12);
    private LevelState pendingSatLevelState;
    private PlayableEntity pendingSatPlayer;
    private int pendingSatInset;
    private int pendingSatOrigin;
    private int pendingSatCamX;
    private int pendingSatCamY;
    private HudProfile pendingSatProfile;
    private boolean pendingSatDebugMode;
    private com.openggf.game.mutators.RingHungerRuntime.Indicator pendingSatHunger;
    private final Runnable satGroupDrawer = this::drawPendingSatGroup;

    // Screen-relative tile cache for steady-state HUD frames when no HUD mutator is active.
    // Stores coordinates relative to (hudOrigin + camX, camY) so camera scrolling hits the cache.
    private boolean tileCacheValid;
    private boolean recordingTileCache;
    private boolean currentHudLayerIsCounter;
    private int recordBaseX;
    private int recordBaseY;
    private int cachedTileCount;
    private int[] cachedTileRelX = new int[32];
    private int[] cachedTileRelY = new int[32];
    private int[] cachedTilePatternId = new int[32];
    // bits 0..15 = PatternDesc, bit 16 = HUD_COUNTERS, bits 17..20 = widthTiles,
    // bits 21..24 = heightTiles, bit 25 = static piece (pattern index bits vary per tile)
    private int[] cachedTileDescBits = new int[32];
    private com.openggf.level.render.SpriteMappingPiece[] cachedLabelPieces =
            new com.openggf.level.render.SpriteMappingPiece[16];
    private int[] cachedRowPieceCounts = new int[8];
    private int cachedLabelPieceCount;
    private HudProfile cachedProfile;
    private HudStaticArt cachedStaticHudArt;
    private com.openggf.game.internal.HudLivesNumberProvider cachedNativeLivesNumbers;
    private int cachedStaticHudPatternIndex;
    private int cachedDigitPatternIndex;
    private int cachedLivesNumbersPatternIndex;
    private int cachedHexDigitsPatternIndex;
    private int cachedTimePointPatternIndex;
    private int cachedSeparatorInkLeft;
    private int cachedSeparatorInkRight;
    private int cachedHudDescBits;
    private int cachedIconDescBits;
    private int cachedLivesDescBits;
    private int cachedScore;
    private int cachedRawRings;
    private int cachedDisplayedRings;
    private int cachedLives;
    private int cachedCacheFlags;
    private long cachedTimeKey;

    void setSatLayout(com.openggf.game.internal.HudSatLayout layout) {
        nativeSatLayout = layout;
    }

    /** First pattern of the {@link HudHungerDial} frames, or -1 before HUD art is installed. */
    private int hungerDialPatternIndex = -1;
    void setHungerDialPatternIndex(int index) {
        hungerDialPatternIndex = index;
        tileCacheValid = false;
    }

    /** The admitted ring hunger readout of the presented world; none without the mutator. */
    private com.openggf.game.mutators.RingHungerRuntime.Indicator hungerIndicator() {
        if (hungerDialPatternIndex < 0 || presentationWorld == null || bonusStageHudLayout)
            return com.openggf.game.mutators.RingHungerRuntime.Indicator.NONE;
        var runtime = com.openggf.game.session.WorldSessionPolicyAccess.getService(presentationWorld,
                com.openggf.game.mutators.RingHungerRuntime.class);
        return runtime == null ? com.openggf.game.mutators.RingHungerRuntime.Indicator.NONE : runtime.indicator();
    }

    /** The visible RINGS row the dial sits beside, or null. */
    private static HudRow ringsRow(List<HudRow> rows) {
        for (HudRow row : rows) if (row.visible() && row.metric() == HudMetric.RINGS) return row;
        return null;
    }

    /** Four pixels right of the row's widest counter, top-aligned with its 16-pixel digits. */
    private static int dialX(HudRow row) { return row.valueRightX() + row.maxDigits() * 8 + 4; }

    private void appendHungerDialGeometry(List<com.openggf.graphics.SpriteSatEntry> geometry, int origin,
                                          int camX, int camY, PlayableEntity player,
                                          com.openggf.game.mutators.RingHungerRuntime.Indicator indicator,
                                          boolean flash, HudProfile activeProfile) {
        if (player != null && player.isDebugMode()) return;
        if (indicator.phase() == com.openggf.game.mutators.RingHungerRuntime.Phase.OFF) return;
        HudRow row = ringsRow(activeProfile.rows());
        if (row == null) return;
        geometry.add(com.openggf.graphics.SpriteSatEntry.of(origin + dialX(row) + camX,
                row.valueY() + camY, 2, 2, 0, dialDesc(indicator, flash).getPaletteIndex(),
                false, false, true, true));
    }

    /** Starving uses the warning set on the HUD warning line; its last quarter blinks on the native cadence. */
    private boolean dialWarning(com.openggf.game.mutators.RingHungerRuntime.Indicator indicator, boolean flash) {
        return indicator.phase() == com.openggf.game.mutators.RingHungerRuntime.Phase.STARVING
                && (indicator.remainingSixteenths() > 4 || flash);
    }

    private PatternDesc dialDesc(com.openggf.game.mutators.RingHungerRuntime.Indicator indicator, boolean flash) {
        return dialWarning(indicator, flash) ? iconPatternDesc : hudPatternDesc;
    }

    private void drawHungerDial(List<HudRow> rows, int hudOrigin, int camX, int camY,
                                LevelState levelState,
                                com.openggf.game.mutators.RingHungerRuntime.Indicator indicator) {
        if (indicator.phase() == com.openggf.game.mutators.RingHungerRuntime.Phase.OFF) return;
        HudRow row = ringsRow(rows);
        if (row == null) return;
        boolean flash = flashCycle(levelState);
        PatternDesc desc = dialDesc(indicator, flash);
        boolean warning = dialWarning(indicator, flash);
        int base = hungerDialPatternIndex + (warning ? HudHungerDial.SET_SIZE : 0)
                + indicator.remainingSixteenths() * HudHungerDial.TILES_PER_FRAME;
        int x = hudOrigin + dialX(row) + camX, y = row.valueY() + camY;
        setHudCounterLayer(true);
        try {
            renderSafe(base, desc, x, y);
            renderSafe(base + 1, desc, x + 8, y);
            renderSafe(base + 2, desc, x, y + 8);
            renderSafe(base + 3, desc, x + 8, y + 8);
        } finally { setHudCounterLayer(false); }
    }


    // One bounded scratch array serves every numeric row synchronously.
    private final int[] numericDigits = new int[9];

    // Icon/flash palette and HUD text palette — configurable per game
    private PatternDesc iconPatternDesc = new PatternDesc(0x8000);
    private PatternDesc hudPatternDesc = new PatternDesc(0xA000);
    private PatternDesc livesNumberPatternDesc = iconPatternDesc;
    private com.openggf.game.internal.HudLivesNumberProvider nativeLivesNumbers;
    private int iconPaletteLine;
    private Palette livesPaletteOverride;
    private boolean characterLifeIcon;

    void setCharacterLifeIcon(boolean enabled) {
        characterLifeIcon = enabled;
        tileCacheValid = false;
    }
    /** The palette line that shows a shared line as this level recolours its main character, or null. */
    private java.util.function.IntUnaryOperator levelLookLine;
    private final PatternDesc lookNumberDesc = new PatternDesc();

    void setLevelLookLine(java.util.function.IntUnaryOperator line) {
        levelLookLine = line;
        tileCacheValid = false;
    }
    /** Private palette line for a borrowed face or the current Heroes leader, if any. */
    private java.util.function.IntUnaryOperator lifeIconPaletteLine;

    void setFaceLine(java.util.function.IntUnaryOperator line) {
        lifeIconPaletteLine = line;
        tileCacheValid = false;
    }

    /**
     * Heroes mode: shows another character's life icon. The replacement static art is cached over
     * the current static art's patterns at the same base (it must not be larger), and the icon's
     * face tiles draw on {@code iconLine}'s palette line (null keeps the art's own lines).
     * Returns false, changing nothing, when there is no static art yet or the art does not fit.
     */
    boolean replaceStaticHudArt(HudStaticArt art, java.util.function.IntUnaryOperator iconLine) {
        if (art == null || art.patterns() == null || staticHudArt == null || staticHudArt.patterns() == null
                || staticHudPatternIndex <= 0 || art.patterns().length > staticHudArt.patterns().length) {
            return false;
        }
        for (int i = 0; i < art.patterns().length; i++) {
            graphicsManager.cachePatternTexture(art.patterns()[i], staticHudPatternIndex + i);
        }
        staticHudArt = art;
        lifeIconPaletteLine = iconLine != null ? iconLine : mappedIconPalette(art);
        tileCacheValid = false;
        return true;
    }

    /** The static art currently drawn (the lives frame shows the life icon). */
    HudStaticArt staticHudArt() {
        return staticHudArt;
    }
    private Palette lastAppliedLivesPaletteOverride;
    private Supplier<Palette> livesPaletteOverrideSupplier;
    private boolean routeLivesPaletteOverrideThroughOwnership;
    private boolean bonusStageHudLayout;
    private com.openggf.game.internal.HudWarningPolicyProvider warningPolicy;
    private java.util.function.IntSupplier warningClock;

    void setWarningPolicy(com.openggf.game.internal.HudWarningPolicyProvider policy,
                          java.util.function.IntSupplier clock) {
        this.warningPolicy = policy;
        this.warningClock = clock;
        tileCacheValid = false;
    }

    private boolean flashCycle(LevelState state) {
        return warningPolicy == null ? state.getFlashCycle()
                : warningPolicy.isFlashFrame(warningClock.getAsInt());
    }

    private boolean timerWarning(LevelState state) {
        return warningPolicy == null ? state.shouldFlashTimer()
                : warningPolicy.isTimerWarning(state.getElapsedSeconds(), state.getRings());
    }

    private HudProfile profile = HudProfile.stock();
    private HudProfile hostProfile;
    private int viewportWidth = 320;
    private boolean screenLeftAnchorEnabled;

    public HudRenderManager(GraphicsManager graphicsManager, Camera camera, GameStateManager gameState) {
        this.graphicsManager = graphicsManager;
        this.camera = camera;
        this.gameState = gameState;
    }

    /**
     * Sets the palette lines for HUD rendering.
     * Different games use different palette lines for the yellow text vs flash colors.
     *
     * @param textPalLine  palette line for HUD text labels (yellow)
     * @param flashPalLine palette line for icon and flash state (red)
     */
    public void setHudPalettes(int textPalLine, int flashPalLine) {
        this.hudPatternDesc = new PatternDesc(0x8000 | (textPalLine << 13));
        this.iconPatternDesc = new PatternDesc(0x8000 | (flashPalLine << 13));
        this.iconPaletteLine = flashPalLine;
        this.livesNumberPatternDesc = iconPatternDesc;
        tileCacheValid = false;
    }

    void installLivesNumbers(com.openggf.game.internal.HudLivesNumberProvider provider) {
        int paletteLine = provider.paletteLine();
        if (paletteLine < 0 || paletteLine > 3) throw new IllegalArgumentException("HUD palette line must be 0-3");
        nativeLivesNumbers = provider;
        livesNumberPatternDesc = new PatternDesc(0x8000 | (paletteLine << 13));
        tileCacheValid = false;
    }

    public void setBonusStageHudLayout(boolean enabled) {
        this.bonusStageHudLayout = enabled;
        tileCacheValid = false;
    }

    /** Supplies the current gameplay logical width for the next HUD draw. */
    public void setViewportWidth(int viewportWidth) {
        this.viewportWidth = Math.max(320, viewportWidth);
    }

    void setScreenLeftAnchorEnabled(boolean enabled) {
        this.screenLeftAnchorEnabled = enabled;
    }

    void installProfile(HudProfile profile) {
        this.profile = Objects.requireNonNull(profile, "profile");
        invalidateCache();
    }

    void installHostProfile(HudProfile profile) {
        if (hostProfile != profile) {
            hostProfile = profile;
            invalidateCache();
        }
    }

    HudProfile currentProfile() {
        if (hostProfile != null) return hostProfile;
        return hostLives >= 0 ? HudProfile.stock() : profile;
    }

    public void setDigitPatternIndex(int digitPatternIndex) {
        this.digitPatternIndex = digitPatternIndex;
        separatorInkLeft = separatorInkRight = -1;
        timePointPatternIndex = -1;
        tileCacheValid = false;
        LOGGER.fine("HudRenderManager Digit Index: " + digitPatternIndex);
    }

    public void setStaticHudArt(int basePatternIndex, HudStaticArt staticHudArt) {
        this.staticHudPatternIndex = basePatternIndex;
        this.staticHudArt = staticHudArt;
        lifeIconPaletteLine = mappedIconPalette(staticHudArt);
        tileCacheValid = false;
    }

    // The cached tile word has only two palette bits. Use the same full-width face
    // override as a Heroes switch when the starting icon belongs to a private palette.
    private static java.util.function.IntUnaryOperator mappedIconPalette(HudStaticArt art) {
        if (art == null || art.livesFrame() == null || art.livesFrame().pieces().isEmpty()) return null;
        int line = art.livesFrame().pieces().getFirst().paletteIndex();
        return line >= com.openggf.graphics.RenderContext.LINES_PER_CONTEXT ? ignored -> line : null;
    }

    public void setLivesNumbersPatternIndex(int livesNumbersPatternIndex) {
        this.livesNumbersPatternIndex = livesNumbersPatternIndex;
        tileCacheValid = false;
    }

    public void setLivesPaletteOverride(Palette palette) {
        this.livesPaletteOverride = palette != null ? palette.deepCopy() : null;
        this.lastAppliedLivesPaletteOverride = null;
    }

    public void setLivesPaletteOverrideSupplier(Supplier<Palette> supplier) {
        this.livesPaletteOverrideSupplier = supplier;
        this.lastAppliedLivesPaletteOverride = null;
    }

    void setRouteLivesPaletteOverrideThroughOwnership(boolean routed) {
        routeLivesPaletteOverrideThroughOwnership = routed;
        lastAppliedLivesPaletteOverride = null;
    }

    /**
     * Registers the base pattern index for the ROM-native ASCII-aligned hex font used
     * by the debug HUD. Tile layout: '0'-'9' at offsets 0-9, 'A'-'F' at offsets 17-22
     * (matches 'A'-'0' = 0x11). Set to 0 to disable (falls back to lives digits,
     * which only cover 0-9).
     */
    public void setHexDigitsPatternIndex(int hexDigitsPatternIndex) {
        this.hexDigitsPatternIndex = hexDigitsPatternIndex;
        tileCacheValid = false;
    }

    /**
     * Invalidates the HUD cache, forcing a full recalculation on next frame.
     * Call this when loading a new level or when HUD state needs full refresh.
     */
    public void invalidateCache() {
        lastAppliedLivesPaletteOverride = null;
        tileCacheValid = false;
        if (cachedLabelPieceCount > 0) {
            java.util.Arrays.fill(cachedLabelPieces, 0, cachedLabelPieceCount, null);
            cachedLabelPieceCount = 0;
        }
    }

    /**
     * Converts a number to digits and stores in the provided array.
     * Returns the number of digits written.
     * Avoids String allocation that would occur with String.valueOf().
     */
    private int numberToDigits(int value, int[] digits) {
        if (value == 0) {
            digits[0] = 0;
            return 1;
        }

        int temp = value;
        int count = 0;
        while (temp > 0) {
            count++;
            temp /= 10;
        }

        int idx = count - 1;
        temp = value;
        while (temp > 0) {
            digits[idx--] = temp % 10;
            temp /= 10;
        }

        return count;
    }

    private long vblankTimerFrames = -1;
    /** The act timer when its level has no time limit, so that it may pass ten minutes. Else -1. */
    private long unlimitedTimerFrames = -1;
    private long longClock() { return hostTimeFrames >= 0 ? hostTimeFrames : unlimitedTimerFrames; }
    private boolean heldByStop;

    /** Presentation-only projection of UpdateHUD; does not advance the gameplay timer. */
    void drawForCounterPublication(LevelState state, PlayableEntity player, boolean advanceTimer, boolean heldByStop) {
        if (state == null) return;
        // ROM UpdateHUD increments Timer during VBlank before rewriting numeric
        // tiles. The existing level-state owner advances later in this engine
        // loop; present that same increment without a second gameplay update.
        vblankTimerFrames = state.getTimerFrames() + (advanceTimer && !state.isTimerPaused() ? 1 : 0);
        // Only a linked stop can grant rings with the act and its ring publication frozen.
        this.heldByStop = heldByStop;
        try { draw(state, player); }
        finally {
            this.heldByStop = false;
            vblankTimerFrames = -1;
        }
    }

    public void draw(LevelState levelGamestate) {
        draw(levelGamestate, null);
    }

    public void draw(LevelState levelGamestate, PlayableEntity player) {
        if (levelGamestate == null) {
            return;
        }
        unlimitedTimerFrames = levelGamestate instanceof com.openggf.game.LevelGamestate state
                && state.getTimer().isUnlimited()
                ? vblankTimerFrames >= 0 ? vblankTimerFrames : state.getTimerFrames() : -1;
        int inset = CameraPresentationAccess.inset(camera);
        SpritePresentation.beginHud(graphicsManager, inset);
        int hudOrigin = bonusStageHudLayout ? 0
                : nativeOriginX(Math.max(viewportWidth, graphicsManager.getProjectionWidth())) - inset;
        int camX = camera.getXWithShake();
        int camY = camera.getYWithShake();
        boolean satActive = graphicsManager.isSpriteSatCollectionActive();
        HudProfile activeProfile = currentProfile();
        boolean debugMode = player != null && player.isDebugMode();
        if (satActive && nativeSatLayout != null
                && !collectingSatFragments && (activeProfile == HudProfile.stock()
                || activeProfile.equals(HudProfile.stock()) || bonusStageHudLayout || debugMode)) {
            boolean flash = flashCycle(levelGamestate);
            var frame = nativeSatLayout.frame(timerWarning(levelGamestate) && flash,
                    levelGamestate.getRings() == 0 && flash, bonusStageHudLayout);
            satGeometryScratch.clear();
            for (var piece : frame.pieces()) {
                satGeometryScratch.add(com.openggf.graphics.SpriteSatEntry.of(
                        hudOrigin + 16 + camX + piece.xOffset(),
                        136 + camY + piece.yOffset(), piece.widthTiles(), piece.heightTiles(),
                        0, piece.paletteIndex(), piece.hFlip(), piece.vFlip(), true, true));
            }
            appendOptionalTimeGeometry(satGeometryScratch, hudOrigin, camX, camY, player, activeProfile);
            com.openggf.game.mutators.RingHungerRuntime.Indicator hunger = null;
            if (!bonusStageHudLayout) {
                hunger = hungerIndicator();
                appendHungerDialGeometry(satGeometryScratch, hudOrigin, camX, camY, player, hunger, flash, activeProfile);
            }
            collectingSatFragments = true;
            pendingSatLevelState = levelGamestate;
            pendingSatPlayer = player;
            pendingSatInset = inset;
            pendingSatOrigin = hudOrigin;
            pendingSatCamX = camX;
            pendingSatCamY = camY;
            pendingSatProfile = activeProfile;
            pendingSatDebugMode = debugMode;
            pendingSatHunger = hunger;
            if (satAccess == null) satAccess = com.openggf.graphics.SpriteSatInternalAccess.engine(graphicsManager);
            try { satAccess.submitGroups(satGeometryScratch, satGroupDrawer); }
            finally {
                collectingSatFragments = false;
                pendingSatLevelState = null;
                pendingSatPlayer = null;
                pendingSatProfile = null;
                pendingSatHunger = null;
                satGeometryScratch.clear();
            }
            return;
        }
        drawResolved(levelGamestate, player, inset, hudOrigin, camX, camY, satActive, activeProfile, debugMode, null);
    }

    private void drawPendingSatGroup() {
        drawResolved(pendingSatLevelState, pendingSatPlayer, pendingSatInset, pendingSatOrigin,
                pendingSatCamX, pendingSatCamY, true, pendingSatProfile, pendingSatDebugMode, pendingSatHunger);
    }

    private void drawResolved(LevelState levelGamestate, PlayableEntity player, int inset, int hudOrigin,
                              int camX, int camY, boolean satActive, HudProfile activeProfile, boolean debugMode,
                              com.openggf.game.mutators.RingHungerRuntime.Indicator resolvedHunger) {
        var presentation = HudProfileAccess.runtime(graphicsManager);
        if (presentation != null && presentation.active() && !SpritePresentation.isPreparing(graphicsManager)) {
            var source = com.openggf.level.render.SpritePresentationRenderer.prepare(graphicsManager, camX, camY,
                    () -> draw(levelGamestate, player));
            com.openggf.level.render.SpritePresentationRenderer.draw(graphicsManager, source, camX, camY,
                    SpritePresentation.Layer::isHud, null, inset);
            return;
        }
        boolean tagReadouts = presentation != null && presentation.tags();
        com.openggf.game.mutators.RingHungerRuntime.Indicator hunger = resolvedHunger != null
                ? resolvedHunger
                : (bonusStageHudLayout || debugMode
                ? com.openggf.game.mutators.RingHungerRuntime.Indicator.NONE
                : hungerIndicator());

        boolean cacheEligible = !tagReadouts && !bonusStageHudLayout && !debugMode
                && !characterLifeIcon && lifeIconPaletteLine == null && !recoloured()
                && levelGamestate instanceof com.openggf.game.LevelGamestate
                && hunger.phase() == com.openggf.game.mutators.RingHungerRuntime.Phase.OFF;

        if (cacheEligible) {
            List<HudRow> rows = activeProfile.rows();
            boolean hasLivesRow = hasVisibleLivesRow(rows);
            if (!hasLivesRow || !shouldApplyLivesPaletteOverride()) {
                boolean hundredths = timeHundredths || hostTimeHundredths;
                int score = gameState.getScore();
                int rawRings = levelGamestate.getRings();
                int displayedRings = heldByStop ? rawRings : com.openggf.game.LevelRingDisplay.value(levelGamestate);
                int lives = displayedLives();
                int cacheFlags = (flashCycle(levelGamestate) ? 1 : 0)
                        | (timerWarning(levelGamestate) ? 2 : 0)
                        | (levelGamestate.getElapsedSeconds() == 0 ? 4 : 0)
                        | (hundredths ? 8 : 0)
                        | (hostLives >= 0 ? 16 : 0);
                long timeKey;
                long longClock = longClock();
                if (longClock >= FRAMES_PER_TEN_MINUTES) {
                    timeKey = hundredths ? longClock : longClock / 60L;
                } else {
                    long frames = longClock >= 0 ? longClock
                            : (vblankTimerFrames >= 0 ? vblankTimerFrames : levelGamestate.getTimerFrames());
                    long clamped = Math.max(0L, frames);
                    timeKey = hundredths ? clamped : Math.min(599L, clamped / 60L);
                }
                int hudDescBits = hudPatternDesc.get();
                int iconDescBits = iconPatternDesc.get();
                int livesDescBits = livesNumberPatternDesc.get();
                int baseX = hudOrigin + camX;
                if (matchesTileCache(activeProfile, hudDescBits, iconDescBits, livesDescBits,
                        score, rawRings, displayedRings, lives, cacheFlags, timeKey, rows, levelGamestate)) {
                    graphicsManager.beginPatternBatch();
                    try {
                        emitCachedTiles(baseX, camY, satActive, collectingSatFragments);
                    } finally {
                        graphicsManager.flushPatternBatch();
                    }
                    return;
                }
                // Cache miss: record screen-relative tiles during the normal draw so steady frames reuse them.
                cachedTileCount = 0;
                recordBaseX = baseX;
                recordBaseY = camY;
                recordingTileCache = true;
                currentHudLayerIsCounter = false;
                boolean recorded = false;
                graphicsManager.beginPatternBatch();
                try {
                    drawOrdinaryRows(rows, levelGamestate, player, false, hudOrigin, false);
                    for (int index = 0; index < rows.size(); index++) {
                        HudRow row = rows.get(index);
                        if (row.visible() && isLivesRow(row)) {
                            drawStaticFrame(selectLabelFrame(row, levelGamestate, false),
                                    row.labelX(), row.labelY(), hudOrigin);
                            drawMetric(row, levelGamestate, hudOrigin);
                        }
                    }
                    recorded = true;
                } finally {
                    boolean finishedRecording = recordingTileCache;
                    recordingTileCache = false;
                    currentHudLayerIsCounter = false;
                    graphicsManager.flushPatternBatch();
                    if (recorded && finishedRecording) {
                        storeTileCacheKey(activeProfile, hudDescBits, iconDescBits, livesDescBits,
                                score, rawRings, displayedRings, lives, cacheFlags, timeKey, rows, levelGamestate);
                    } else {
                        tileCacheValid = false;
                    }
                }
                return;
            }
        }

        graphicsManager.beginPatternBatch();
        boolean batchOpen = true;
        try {
            List<HudRow> rows;
            if (bonusStageHudLayout) {
                // RINGS only; the lives rows below are shared with the ordinary layout.
                drawBonusStageHud(levelGamestate, tagReadouts);
                rows = bonusStageRows();
            } else {
                rows = debugMode ? HudProfile.stock().rows() : activeProfile.rows();
                drawOrdinaryRows(rows, levelGamestate, player, debugMode, hudOrigin, tagReadouts);
                if (!debugMode) drawHungerDial(rows, hudOrigin, camX, camY, levelGamestate, hunger);
            }

            boolean hasLivesRow = hasVisibleLivesRow(rows);
            boolean paletteOverridden = hasLivesRow && shouldApplyLivesPaletteOverride();
            if (paletteOverridden) {
                graphicsManager.flushPatternBatch();
                graphicsManager.flush();
                batchOpen = false;
                applyLivesPaletteOverride();
                graphicsManager.beginPatternBatch();
                batchOpen = true;
            }
            for (int index = 0; index < rows.size(); index++) {
                HudRow row = rows.get(index);
                if (row.visible() && isLivesRow(row)) {
                    var previousSubject = HudProfileAccess.enterReadout(graphicsManager, tagReadouts, index);
                    try {
                        drawStaticFrame(selectLabelFrame(row, levelGamestate, debugMode),
                                row.labelX(), row.labelY(), hudOrigin);
                        drawMetric(row, levelGamestate, hudOrigin);
                    } finally {
                        HudProfileAccess.exitReadout(graphicsManager, previousSubject);
                    }
                }
            }
            graphicsManager.flushPatternBatch();
            batchOpen = false;
            if (paletteOverridden) {
                graphicsManager.flush();
            }
        } finally {
            if (batchOpen) {
                graphicsManager.flushPatternBatch();
            }
        }
    }

    private boolean matchesTileCache(HudProfile activeProfile, int hudDescBits, int iconDescBits, int livesDescBits,
                                     int score, int rawRings, int displayedRings, int lives,
                                     int cacheFlags, long timeKey, List<HudRow> rows, LevelState levelGamestate) {
        return tileCacheValid
                && cachedProfile == activeProfile
                && cachedStaticHudArt == staticHudArt
                && cachedNativeLivesNumbers == nativeLivesNumbers
                && cachedStaticHudPatternIndex == staticHudPatternIndex
                && cachedDigitPatternIndex == digitPatternIndex
                && cachedLivesNumbersPatternIndex == livesNumbersPatternIndex
                && cachedHexDigitsPatternIndex == hexDigitsPatternIndex
                && cachedTimePointPatternIndex == timePointPatternIndex
                && cachedSeparatorInkLeft == separatorInkLeft
                && cachedSeparatorInkRight == separatorInkRight
                && cachedHudDescBits == hudDescBits
                && cachedIconDescBits == iconDescBits
                && cachedLivesDescBits == livesDescBits
                && cachedScore == score
                && cachedRawRings == rawRings
                && cachedDisplayedRings == displayedRings
                && cachedLives == lives
                && cachedCacheFlags == cacheFlags
                && cachedTimeKey == timeKey
                && matchesLabelPieces(rows, levelGamestate);
    }

    private boolean matchesLabelPieces(List<HudRow> rows, LevelState levelGamestate) {
        int rn = rows.size();
        if (rn > cachedRowPieceCounts.length) return false;
        int matched = 0;
        int expected = cachedLabelPieceCount;
        for (int r = 0; r < rn; r++) {
            HudRow row = rows.get(r);
            if (!row.visible()) {
                if (cachedRowPieceCounts[r] != -1) return false;
                continue;
            }
            SpriteMappingFrame frame = selectLabelFrame(row, levelGamestate, false);
            List<com.openggf.level.render.SpriteMappingPiece> pieces = frame == null ? null : frame.pieces();
            int pn = pieces == null ? -1 : pieces.size();
            if (cachedRowPieceCounts[r] != pn) return false;
            if (pn <= 0) continue;
            if (matched + pn > expected) return false;
            for (int p = 0; p < pn; p++) {
                var current = pieces.get(p);
                var prev = cachedLabelPieces[matched++];
                if (current != prev && !Objects.equals(current, prev)) return false;
            }
        }
        return matched == expected;
    }

    private void storeTileCacheKey(HudProfile activeProfile, int hudDescBits, int iconDescBits, int livesDescBits,
                                   int score, int rawRings, int displayedRings, int lives,
                                   int cacheFlags, long timeKey, List<HudRow> rows, LevelState levelGamestate) {
        cachedProfile = activeProfile;
        cachedStaticHudArt = staticHudArt;
        cachedNativeLivesNumbers = nativeLivesNumbers;
        cachedStaticHudPatternIndex = staticHudPatternIndex;
        cachedDigitPatternIndex = digitPatternIndex;
        cachedLivesNumbersPatternIndex = livesNumbersPatternIndex;
        cachedHexDigitsPatternIndex = hexDigitsPatternIndex;
        cachedTimePointPatternIndex = timePointPatternIndex;
        cachedSeparatorInkLeft = separatorInkLeft;
        cachedSeparatorInkRight = separatorInkRight;
        cachedHudDescBits = hudDescBits;
        cachedIconDescBits = iconDescBits;
        cachedLivesDescBits = livesDescBits;
        cachedScore = score;
        cachedRawRings = rawRings;
        cachedDisplayedRings = displayedRings;
        cachedLives = lives;
        cachedCacheFlags = cacheFlags;
        cachedTimeKey = timeKey;
        snapshotLabelPieces(rows, levelGamestate);
        tileCacheValid = true;
    }

    private void snapshotLabelPieces(List<HudRow> rows, LevelState levelGamestate) {
        int rn = rows.size();
        if (rn > cachedRowPieceCounts.length) {
            cachedRowPieceCounts = new int[Math.max(rn, cachedRowPieceCounts.length * 2)];
        }
        int count = 0;
        for (int r = 0; r < rn; r++) {
            HudRow row = rows.get(r);
            if (!row.visible()) {
                cachedRowPieceCounts[r] = -1;
                continue;
            }
            SpriteMappingFrame frame = selectLabelFrame(row, levelGamestate, false);
            List<com.openggf.level.render.SpriteMappingPiece> pieces = frame == null ? null : frame.pieces();
            int pn = pieces == null ? -1 : pieces.size();
            cachedRowPieceCounts[r] = pn;
            if (pn <= 0) continue;
            if (count + pn > cachedLabelPieces.length) {
                cachedLabelPieces = java.util.Arrays.copyOf(cachedLabelPieces,
                        Math.max(count + pn, cachedLabelPieces.length * 2));
            }
            for (int p = 0; p < pn; p++) {
                cachedLabelPieces[count++] = pieces.get(p);
            }
        }
        if (count < cachedLabelPieceCount) {
            java.util.Arrays.fill(cachedLabelPieces, count, cachedLabelPieceCount, null);
        }
        cachedLabelPieceCount = count;
    }

    private void emitCachedTiles(int baseX, int baseY, boolean satActive, boolean groupedFragments) {
        boolean isCounter = false;
        try {
            if (satActive) {
                if (satAccess == null) satAccess = com.openggf.graphics.SpriteSatInternalAccess.engine(graphicsManager);
                for (int i = 0, n = cachedTileCount; i < n; i++) {
                    int packed = cachedTileDescBits[i];
                    boolean tileCounter = (packed & 0x10000) != 0;
                    if (tileCounter != isCounter) {
                        SpritePresentation.layer(graphicsManager,
                                tileCounter ? SpritePresentation.Layer.HUD_COUNTERS : SpritePresentation.Layer.HUD);
                        isCounter = tileCounter;
                    }
                    int patternId = cachedTilePatternId[i];
                    int w = (packed >>> 17) & 0xF;
                    int h = (packed >>> 21) & 0xF;
                    int x = baseX + cachedTileRelX[i];
                    int y = baseY + cachedTileRelY[i];
                    int palette = (packed >>> 13) & 3;
                    boolean hFlip = (packed & 0x800) != 0;
                    boolean vFlip = (packed & 0x1000) != 0;
                    boolean priority = (packed & 0x8000) != 0;
                    if (groupedFragments || (w == 1 && h == 1)) {
                        satAccess.submitMappedPiece(x, y, w, h, patternId, patternId & 0x7FF,
                                palette, hFlip, vFlip, priority, true, com.openggf.graphics.SpriteMaskReplayRole.NORMAL);
                    } else {
                        // Outside native SAT groups each submission occupies a real SAT table slot,
                        // so expand into one 1x1 entry per tile to preserve native 80-sprite admission.
                        for (int sourceRow = 0; sourceRow < h; sourceRow++) {
                            int drawRow = vFlip ? h - 1 - sourceRow : sourceRow;
                            for (int sourceCol = 0; sourceCol < w; sourceCol++) {
                                int drawCol = hFlip ? w - 1 - sourceCol : sourceCol;
                                int tilePattern = patternId + sourceCol * h + sourceRow;
                                satAccess.submitMappedPiece(x + drawCol * 8, y + drawRow * 8, 1, 1,
                                        tilePattern, tilePattern & 0x7FF, palette, hFlip, vFlip, priority, true,
                                        com.openggf.graphics.SpriteMaskReplayRole.NORMAL);
                            }
                        }
                    }
                }
            } else {
                for (int i = 0, n = cachedTileCount; i < n; i++) {
                    int packed = cachedTileDescBits[i];
                    boolean tileCounter = (packed & 0x10000) != 0;
                    if (tileCounter != isCounter) {
                        SpritePresentation.layer(graphicsManager,
                                tileCounter ? SpritePresentation.Layer.HUD_COUNTERS : SpritePresentation.Layer.HUD);
                        isCounter = tileCounter;
                    }
                    int patternId = cachedTilePatternId[i];
                    int w = (packed >>> 17) & 0xF;
                    int h = (packed >>> 21) & 0xF;
                    int x = baseX + cachedTileRelX[i];
                    int y = baseY + cachedTileRelY[i];
                    if (w == 1 && h == 1) {
                        staticPieceDesc.set(packed & 0xFFFF);
                        graphicsManager.renderPatternWithId(patternId, staticPieceDesc, x, y);
                    } else {
                        boolean hFlip = (packed & 0x800) != 0;
                        boolean vFlip = (packed & 0x1000) != 0;
                        boolean staticPiece = (packed & 0x2000000) != 0;
                        int baseBits = packed & 0xF800;
                        for (int sourceRow = 0; sourceRow < h; sourceRow++) {
                            int drawRow = vFlip ? h - 1 - sourceRow : sourceRow;
                            for (int sourceCol = 0; sourceCol < w; sourceCol++) {
                                int drawCol = hFlip ? w - 1 - sourceCol : sourceCol;
                                int tilePattern = patternId + sourceCol * h + sourceRow;
                                staticPieceDesc.set(baseBits | (staticPiece ? (tilePattern & 0x7FF) : 0));
                                graphicsManager.renderPatternWithId(tilePattern, staticPieceDesc,
                                        x + drawCol * 8, y + drawRow * 8);
                            }
                        }
                    }
                }
            }
        } finally {
            if (isCounter) {
                SpritePresentation.layer(graphicsManager, SpritePresentation.Layer.HUD);
            }
        }
    }

    private void setHudCounterLayer(boolean counter) {
        currentHudLayerIsCounter = counter;
        SpritePresentation.layer(graphicsManager,
                counter ? SpritePresentation.Layer.HUD_COUNTERS : SpritePresentation.Layer.HUD);
    }

    private void appendOptionalTimeGeometry(List<com.openggf.graphics.SpriteSatEntry> geometry,
                                            int origin, int camX, int camY, PlayableEntity player,
                                            HudProfile activeProfile) {
        if (bonusStageHudLayout || player != null && player.isDebugMode()) return;
        boolean hundredths = timeHundredths || hostTimeHundredths;
        int colon = minuteDigits();
        if (!hundredths && colon == 1) return;
        for (var row : activeProfile.rows()) {
            if (!row.visible() || row.metric() != HudMetric.TIME) continue;
            // Native whole-second boxes remain unchanged. Packed punctuation can
            // straddle their edge, so added groups must own full fragment boxes,
            // not just the ink or the nominal .HH cells. Each group is <=4 tiles.
            int cursor = 0, start = -1, end = 0;
            int cells = colon + (hundredths ? 6 : 3);
            for (int i = 0; i < cells; i++) {
                boolean separator = i == colon || i == colon + 3;
                boolean packed = hundredths && separatorInkLeft >= 0 && separator;
                int cell = packed ? cursor + 2 - separatorInkLeft : cursor;
                cursor += packed ? timeSeparatorWidth() : 8;
                if (cell + 8 <= row.maxDigits() * 8) continue;
                if (start >= 0 && cell + 8 - start > 32) {
                    appendTimeGroup(geometry, row, origin, camX, camY, start, end);
                    start = -1;
                }
                if (start < 0) start = cell;
                end = cell + 8;
            }
            if (start >= 0) appendTimeGroup(geometry, row, origin, camX, camY, start, end);
        }
    }

    private void appendTimeGroup(List<com.openggf.graphics.SpriteSatEntry> geometry,
                                 HudRow row, int origin, int camX, int camY, int start, int end) {
        geometry.add(com.openggf.graphics.SpriteSatEntry.of(
                origin + row.valueRightX() + start + camX,
                row.valueY() + camY, (end - start + 7) / 8, 2, 0,
                hudPatternDesc.getPaletteIndex(), false, false, true, true));
    }

    private void drawOrdinaryRows(List<HudRow> rows, LevelState levelGamestate, PlayableEntity player,
                                  boolean debugMode, int hudOrigin, boolean tagReadouts) {
        for (int index = 0; index < rows.size(); index++) {
            HudRow row = rows.get(index);
            if (row.visible() && !isLivesRow(row)) {
                var previousSubject = HudProfileAccess.enterReadout(graphicsManager, tagReadouts, index);
                try {
                    drawStaticFrame(selectLabelFrame(row, levelGamestate, debugMode),
                            row.labelX(), row.labelY(), hudOrigin);
                } finally {
                    HudProfileAccess.exitReadout(graphicsManager, previousSubject);
                }
            }
        }

        if (debugMode) {
            int hexStartX = 48;
            int playerX = player.getCentreX() & 0xFFFF;
            int playerY = player.getCentreY() & 0xFFFF;
            int camX = camera.getX() & 0xFFFF;
            int camY = camera.getY() & 0xFFFF;
            var previousSubject = HudProfileAccess.enterReadout(graphicsManager, tagReadouts, 0);
            try {
                drawSmallHexCoordinates(hexStartX, 8, playerX, playerY, hudOrigin);
                drawSmallHexCoordinates(hexStartX, 16, camX, camY, hudOrigin);
            } finally {
                HudProfileAccess.exitReadout(graphicsManager, previousSubject);
            }
        }
        for (int index = 0; index < rows.size(); index++) {
            HudRow row = rows.get(index);
            if (row.visible() && !isLivesRow(row)
                    && !(debugMode && row.metric() == HudMetric.SCORE)) {
                var previousSubject = HudProfileAccess.enterReadout(graphicsManager, tagReadouts, index);
                try {
                    drawMetric(row, levelGamestate, hudOrigin);
                } finally {
                    HudProfileAccess.exitReadout(graphicsManager, previousSubject);
                }
            }
        }
    }

    /**
     * Render_HUD (sonic3k.asm:17616-17628) selects Map_HUD frame 4/5 (word_DC96 / word_DCB6)
     * in zones $13-$15: the RINGS label plus the two lives-icon pieces at y +$40, the same
     * lives row the ordinary frames carry; HUD_Lives keeps the digits current.
     */
    private List<HudRow> bonusStageRows() {
        var rows = new java.util.ArrayList<HudRow>(2);
        rows.add(new HudRow(true, HudLabel.RINGS, HudMetric.RINGS, 16, 8, 64, 8, 3, HudWarningPolicy.ZERO_FLASH));
        for (HudRow row : currentProfile().rows()) {
            if (row.visible() && isLivesRow(row)) {
                rows.add(row);
            }
        }
        return rows;
    }

    private static boolean isLivesRow(HudRow row) {
        return row.label() == HudLabel.LIVES || row.metric() == HudMetric.LIVES;
    }

    List<com.openggf.game.mutators.HudPresentationRuntime.Readout> presentationReadouts() {
        var player = camera.getFocusedSprite();
        boolean debug = player != null && player.isDebugMode();
        List<HudRow> rows = bonusStageHudLayout ? bonusStageRows() : debug ? HudProfile.stock().rows() : currentProfile().rows();
        int origin = nativeOriginX(graphicsManager.getProjectionWidth());
        var readouts = new java.util.ArrayList<com.openggf.game.mutators.HudPresentationRuntime.Readout>();
        for (int index = 0; index < rows.size(); index++) {
            var row = rows.get(index); if (!row.visible()) continue;
            List<SpriteMappingFrame> frames = staticHudArt == null ? List.of() : switch (row.label()) {
                case SCORE -> java.util.Collections.singletonList(debug ? staticHudArt.debugScoreFrame() : staticHudArt.scoreFrame());
                case TIME -> java.util.Arrays.asList(staticHudArt.timeFrame(), staticHudArt.timeFlashFrame());
                case RINGS -> java.util.Arrays.asList(staticHudArt.ringsFrame(), staticHudArt.ringsFlashFrame());
                case LIVES -> java.util.Collections.singletonList(staticHudArt.livesFrame());
            };
            int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE;
            for (var frame : frames) if (frame != null) for (var piece : frame.pieces()) {
                minX = Math.min(minX, piece.xOffset()); minY = Math.min(minY, piece.yOffset());
                maxX = Math.max(maxX, piece.xOffset() + piece.widthTiles() * 8);
                maxY = Math.max(maxY, piece.yOffset() + piece.heightTiles() * 8);
            }
            boolean hasLabel = minX != Integer.MAX_VALUE;
            int valueWidth = debug && row.metric() == HudMetric.SCORE ? 64
                    : row.metric() == HudMetric.TIME ? timeDisplayWidth() : row.maxDigits() * 8;
            int valueHeight = row.metric() == HudMetric.LIVES ? 8 : 16;
            readouts.add(new com.openggf.game.mutators.HudPresentationRuntime.Readout(index,
                    origin + row.labelX() + (hasLabel ? minX : 0), row.labelY() + (hasLabel ? minY : 0),
                    hasLabel ? maxX - minX : 0, hasLabel ? maxY - minY : 0, row.valueY(), valueWidth, valueHeight));
        }
        return List.copyOf(readouts);
    }

    private static boolean hasVisibleLivesRow(List<HudRow> rows) {
        for (HudRow row : rows) {
            if (row.visible() && isLivesRow(row)) {
                return true;
            }
        }
        return false;
    }

    private SpriteMappingFrame selectLabelFrame(HudRow row, LevelState levelState,
                                                boolean debugMode) {
        if (staticHudArt == null) {
            return null;
        }
        if (debugMode && row.label() == HudLabel.SCORE) {
            return staticHudArt.debugScoreFrame();
        }
        boolean flash = switch (row.warning()) {
            case TIMER_FLASH -> timerWarning(levelState) && flashCycle(levelState);
            case ZERO_FLASH -> metricIsZero(row.metric(), levelState) && flashCycle(levelState);
            case NONE -> false;
        };
        return switch (row.label()) {
            case SCORE -> staticHudArt.scoreFrame();
            case TIME -> flash ? staticHudArt.timeFlashFrame() : staticHudArt.timeFrame();
            case RINGS -> flash ? staticHudArt.ringsFlashFrame() : staticHudArt.ringsFrame();
            case LIVES -> staticHudArt.livesFrame();
        };
    }

    private int displayedLives() {
        return hostLives >= 0 ? hostLives : gameState.getLives();
    }

    private boolean metricIsZero(HudMetric metric, LevelState levelState) {
        return switch (metric) {
            case SCORE -> gameState.getScore() == 0;
            case TIME -> levelState.getElapsedSeconds() == 0;
            case RINGS -> levelState.getRings() == 0;
            case LIVES -> displayedLives() == 0;
        };
    }

    private void drawMetric(HudRow row, LevelState levelState, int hudOrigin) {
        setHudCounterLayer(true);
        try {
            switch (row.metric()) {
                case SCORE -> drawNumberRightAligned(row.valueRightX(), row.valueY(),
                        gameState.getScore(), row.maxDigits(), hudOrigin);
                case TIME -> drawTime(row.valueRightX(), row.valueY(), timeText(levelState), hudOrigin);
                case RINGS -> drawNumberRightAligned(row.valueRightX(), row.valueY(),
                        heldByStop ? levelState.getRings() : com.openggf.game.LevelRingDisplay.value(levelState),
                        row.maxDigits(), hudOrigin);
                case LIVES -> drawLives(displayedLives(), row.valueRightX(), row.valueY(),
                        row.maxDigits(), hudOrigin);
            }
        } finally { setHudCounterLayer(false); }
    }

    private void drawBonusStageHud(LevelState levelGamestate, boolean tagReadouts) {
        var previousSubject = HudProfileAccess.enterReadout(graphicsManager, tagReadouts, 0);
        try {
            drawStaticFrame(selectRingsFrame(levelGamestate.getRings(), flashCycle(levelGamestate)), 16, 8, 0);
            drawRings(com.openggf.game.LevelRingDisplay.value(levelGamestate), 8, 0);
        } finally {
            HudProfileAccess.exitReadout(graphicsManager, previousSubject);
        }
    }

    private void drawRings(int rings, int y, int hudOrigin) {
        setHudCounterLayer(true);
        try {
            drawNumberRightAligned(64, y, rings, 3, hudOrigin);
        } finally { setHudCounterLayer(false); }
    }

    private void drawLives(int lives, int numDrawX, int line2Y, int maxDigits, int hudOrigin) {
        if (livesNumbersPatternIndex <= 0) {
            return;
        }
        int right = hudOrigin + numDrawX + camera.getXWithShake();
        int y = line2Y + camera.getYWithShake();
        // An authored profile, even one with the same rows, retains HudRow's saturation contract.
        if (nativeLivesNumbers != null && profile == HudProfile.stock() && hostProfile == null
                && hostLives < 0 && !bonusStageHudLayout) {
            int tens = nativeLivesNumbers.tensPattern(lives, livesNumbersPatternIndex, hexDigitsPatternIndex);
            if (tens >= 0) renderSafe(tens, livesNumberDesc(), right - 8, y);
            int units = nativeLivesNumbers.unitsPattern(lives, livesNumbersPatternIndex);
            renderSafe(units, livesNumberDesc(), right, y);
            return;
        }
        int digitCount = numberToDigits(saturateNumeric(lives, maxDigits), numericDigits);
        int firstDigitX = right - (digitCount - 1) * 8;
        for (int i = 0; i < digitCount; i++) {
            int digit = numericDigits[i];
            renderSafe(livesNumbersPatternIndex + digit, livesNumberDesc(), firstDigitX + i * 8, y);
        }
    }

    private boolean applyLivesPaletteOverride() {
        Palette paletteOverride = resolveLivesPaletteOverride();
        if (paletteOverride == null) {
            lastAppliedLivesPaletteOverride = null;
            return false;
        }
        Palette uploadedOverride = paletteOverride.deepCopy();
        graphicsManager.cachePaletteTexture(uploadedOverride, iconPaletteLine);
        lastAppliedLivesPaletteOverride = uploadedOverride;
        return true;
    }

    private boolean shouldApplyLivesPaletteOverride() {
        if (routeLivesPaletteOverrideThroughOwnership) {
            lastAppliedLivesPaletteOverride = null;
            return false;
        }
        Palette paletteOverride = resolveLivesPaletteOverride();
        if (paletteOverride == null) {
            lastAppliedLivesPaletteOverride = null;
            return false;
        }
        if (lastAppliedLivesPaletteOverride != null && lastAppliedLivesPaletteOverride.dataEquals(paletteOverride)) {
            return false;
        }
        return true;
    }

    private Palette resolveLivesPaletteOverride() {
        if (livesPaletteOverrideSupplier != null) {
            Palette supplied = livesPaletteOverrideSupplier.get();
            if (supplied != null) {
                return supplied;
            }
        }
        return livesPaletteOverride;
    }

    private void drawStaticFrame(SpriteMappingFrame frame, int originX, int originY, int hudOrigin) {
        if (frame == null || staticHudArt == null || staticHudPatternIndex <= 0) {
            return;
        }
        int camX = camera.getXWithShake();
        int camY = camera.getYWithShake();
        boolean satActive = graphicsManager.isSpriteSatCollectionActive();
        boolean groupedFragments = satActive && collectingSatFragments;
        if (!characterLifeIcon && lifeIconPaletteLine == null && !recoloured() && (recordingTileCache || groupedFragments)) {
            int baseX = originX + hudOrigin + camX;
            int baseY = originY + camY;
            if (satActive && satAccess == null) {
                satAccess = com.openggf.graphics.SpriteSatInternalAccess.engine(graphicsManager);
            }
            for (var piece : frame.pieces()) {
                int w = piece.widthTiles();
                int h = piece.heightTiles();
                if (w <= 0 || h <= 0) continue;
                int patternId = staticHudPatternIndex + piece.tileIndex();
                int x = baseX + piece.xOffset();
                int y = baseY + piece.yOffset();
                int palette = piece.paletteIndex() & 0x3;
                boolean hFlip = piece.hFlip();
                boolean vFlip = piece.vFlip();
                boolean priority = hostLives >= 0;
                if (recordingTileCache) {
                    if (w > 15 || h > 15) {
                        recordingTileCache = false;
                        tileCacheValid = false;
                    } else {
                        int descBits = (patternId & 0x7FF)
                                | (hFlip ? 0x800 : 0)
                                | (vFlip ? 0x1000 : 0)
                                | (palette << 13)
                                | (priority ? 0x8000 : 0);
                        recordCachedPiece(x, y, w, h, patternId, descBits, true);
                    }
                }
                if (groupedFragments) {
                    satAccess.submitMappedPiece(x, y, w, h, patternId, patternId & 0x7FF,
                            palette, hFlip, vFlip, priority, true, com.openggf.graphics.SpriteMaskReplayRole.NORMAL);
                } else if (satActive) {
                    for (int sourceRow = 0; sourceRow < h; sourceRow++) {
                        int drawRow = vFlip ? h - 1 - sourceRow : sourceRow;
                        for (int sourceCol = 0; sourceCol < w; sourceCol++) {
                            int drawCol = hFlip ? w - 1 - sourceCol : sourceCol;
                            int tilePattern = patternId + sourceCol * h + sourceRow;
                            satAccess.submitMappedPiece(x + drawCol * 8, y + drawRow * 8, 1, 1,
                                    tilePattern, tilePattern & 0x7FF, palette, hFlip, vFlip, priority, true,
                                    com.openggf.graphics.SpriteMaskReplayRole.NORMAL);
                        }
                    }
                } else {
                    int baseBits = (hFlip ? 0x800 : 0) | (vFlip ? 0x1000 : 0) | (palette << 13) | (priority ? 0x8000 : 0);
                    for (int sourceRow = 0; sourceRow < h; sourceRow++) {
                        int drawRow = vFlip ? h - 1 - sourceRow : sourceRow;
                        for (int sourceCol = 0; sourceCol < w; sourceCol++) {
                            int drawCol = hFlip ? w - 1 - sourceCol : sourceCol;
                            int tilePattern = patternId + sourceCol * h + sourceRow;
                            staticPieceDesc.set(baseBits | (tilePattern & 0x7FF));
                            graphicsManager.renderPatternWithId(tilePattern, staticPieceDesc,
                                    x + drawCol * 8, y + drawRow * 8);
                        }
                    }
                }
            }
            return;
        }
        SpritePieceRenderer.renderPieces(
                frame.pieces(),
                originX + hudOrigin + camX,
                originY + camY,
                staticHudPatternIndex,
                -1,
                false,
                false,
                staticPieceConsumer);
    }

    // Reused tile consumer (captures only `this`), hoisted so drawStaticFrame
    // doesn't allocate a capturing lambda per piece batch per frame.
    private final SpritePieceRenderer.TileConsumer staticPieceConsumer = this::renderStaticPiece;

    private void renderStaticPiece(int patternId, boolean hFlip, boolean vFlip,
            int paletteIndex, int drawX, int drawY) {
        int descIndex = patternId & 0x7FF;
        if (hFlip) {
            descIndex |= 0x800;
        }
        if (vFlip) {
            descIndex |= 0x1000;
        }
        descIndex |= (paletteIndex & 0x3) << 13;
        // The hosted HUD is published independently of the ordinary sprite
        // table. Carry its high priority on labels and lives as on the digits.
        if (hostLives >= 0) descIndex |= 0x8000;
        staticPieceDesc.set(descIndex);
        if ((characterLifeIcon || lifeIconPaletteLine != null || levelLookLine != null) && staticHudArt != null
                && staticHudArt.livesFrame() != null) {
            int first = staticHudPatternIndex + staticHudArt.livesFrame().pieces().getFirst().tileIndex();
            if (patternId >= first && patternId < first + 4) {
                int line = characterLifeIcon
                        ? com.openggf.game.presentation.CharacterIconPalette.activeLine(paletteIndex) : lookLine(paletteIndex);
                staticPieceDesc.setPaletteIndex(lifeIconPaletteLine != null ? lifeIconPaletteLine.applyAsInt(line) : line);
            } else if (patternId >= first) {
                // The name follows too where it shares the character's line, as in Sonic 1.
                staticPieceDesc.setPaletteIndex(lookLine(paletteIndex));
            }
        }
        // renderPatternWithId consumes the desc immediately (batch copies
        // floats; PatternRenderCommand.init copies fields), so the reusable
        // desc can be passed without a copy.
        renderSafe(patternId, staticPieceDesc, drawX, drawY);
    }

    private int lookLine(int line) { return levelLookLine == null ? line : levelLookLine.applyAsInt(line); }

    /** A recoloured line has no number in the four shared ones, so neither the tile cache nor a grouped piece can name it. */
    private boolean recoloured() {
        for (int line = 0; levelLookLine != null && line < 4; line++) if (lookLine(line) != line) return true;
        return false;
    }

    private PatternDesc livesNumberDesc() {
        if (levelLookLine == null) return livesNumberPatternDesc;
        lookNumberDesc.set(livesNumberPatternDesc.get());
        lookNumberDesc.setPaletteIndex(lookLine(livesNumberPatternDesc.getPaletteIndex()));
        return lookNumberDesc;
    }

    private SpriteMappingFrame selectTimeFrame(boolean shouldFlashTimer, boolean flashCycle) {
        if (staticHudArt == null) {
            return null;
        }
        return (shouldFlashTimer && flashCycle) ? staticHudArt.timeFlashFrame() : staticHudArt.timeFrame();
    }

    private SpriteMappingFrame selectRingsFrame(int rings, boolean flashCycle) {
        if (staticHudArt == null) {
            return null;
        }
        return (rings == 0 && flashCycle) ? staticHudArt.ringsFlashFrame() : staticHudArt.ringsFrame();
    }

    /**
     * Draws hex coordinates using small 8x8 font (like original Sonic 2 debug
     * mode).
     * Format: XXXXYYYY (8 hex digits total, no gap between X and Y)
     * Uses the smaller lives number font for digits 0-9.
     *
     * @param x      Base X position on screen
     * @param y      Base Y position on screen
     * @param xCoord X coordinate to display (will be masked to 16-bit)
     * @param yCoord Y coordinate to display (will be masked to 16-bit)
     */
    private void drawSmallHexCoordinates(int x, int y, int xCoord, int yCoord, int hudOrigin) {
        SpritePresentation.layer(graphicsManager, SpritePresentation.Layer.HUD_COUNTERS);
        try {
            int camX = camera.getXWithShake();
            int camY = camera.getYWithShake();

            for (int i = 0; i < 4; i++) {
                int nibble = (xCoord >> (12 - i * 4)) & 0xF;
                drawSmallHexDigit(hudOrigin + x + camX + (i * 8), y + camY, nibble);
            }

            int yStartX = x + 32;
            for (int i = 0; i < 4; i++) {
                int nibble = (yCoord >> (12 - i * 4)) & 0xF;
                drawSmallHexDigit(hudOrigin + yStartX + camX + (i * 8), y + camY, nibble);
            }
        } finally { SpritePresentation.layer(graphicsManager, SpritePresentation.Layer.HUD); }
    }

    /**
     * Draws a single hex digit (0-F) using the ROM-native debug font when available.
     * Matches the disasm routine (S1 HudDb_XY2, S2 HudDb_XY2, S3K sub_EC90): each
     * nibble indexes an ASCII-aligned tile table where 0-9 are contiguous and A-F
     * start at offset 17 (+7 beyond '9'). Falls back to the lives-number font (0-9
     * only) when the debug font has not been registered.
     */
    private void drawSmallHexDigit(int x, int y, int digit) {
        if (hexDigitsPatternIndex > 0) {
            int tileOffset = digit < 0xA ? digit : digit + 7;
            renderSafe(hexDigitsPatternIndex + tileOffset, hudPatternDesc, x, y);
            return;
        }

        if (livesNumbersPatternIndex <= 0) {
            return;
        }
        if (digit < 10) {
            renderSafe(livesNumbersPatternIndex + digit, iconPatternDesc, x, y);
        }
    }

    private void drawNumberRightAligned(int startX, int y, int value, int maxDigits, int hudOrigin) {
        int camX = camera.getXWithShake();
        int camY = camera.getYWithShake();
        int digitCount = numberToDigits(saturateNumeric(value, maxDigits), numericDigits);
        int padding = maxDigits - digitCount;

        for (int i = 0; i < digitCount; i++) {
            int digit = numericDigits[i];
            int xPos = hudOrigin + startX + (padding + i) * 8;
            renderSafeTallTile(digitPatternIndex + (digit * 2), hudPatternDesc, xPos + camX, y + camY);
        }
    }

    private static int saturateNumeric(int value, int maxDigits) {
        if (maxDigits < 1 || maxDigits > 9) {
            throw new IllegalArgumentException("numeric HUD width must be between 1 and 9");
        }
        int maximum = 0;
        for (int i = 0; i < maxDigits; i++) {
            maximum = maximum * 10 + 9;
        }
        return Math.max(0, Math.min(value, maximum));
    }

    /**
     * TIME's text: the act timer as the game shows it, or a hosted run's own clock, with
     * hundredths when the display setting or the run asks for them.
     */
    private String timeText(LevelState levelState) {
        boolean hundredths = timeHundredths || hostTimeHundredths;
        // The act timer saturates at ten minutes. Let it format the trailing
        // M:SS[.HH] and supply the higher minute digits only for a clock without a limit.
        long frames = longClock();
        if (frames >= FRAMES_PER_TEN_MINUTES) {
            return frames / FRAMES_PER_TEN_MINUTES
                    + com.openggf.game.LevelTimer.displayTime(frames % FRAMES_PER_TEN_MINUTES, hundredths);
        }
        if (frames < 0) frames = vblankTimerFrames;
        if (frames < 0 && !hundredths) {
            return levelState.getDisplayTime();
        }
        return com.openggf.game.LevelTimer.displayTime(frames >= 0 ? frames : levelState.getTimerFrames(),
                hundredths);
    }

    private void drawTime(int x, int y, String timeStr, int hudOrigin) {
        int camX = camera.getXWithShake();
        int camY = camera.getYWithShake();
        // Whole seconds keep the games' own fixed eight-pixel cells. With hundredths the colon and
        // point are packed: two pixels after the previous digit's shadow column, their ink, one
        // pixel, then the next digit (the games leave three and two around the colon).
        boolean packed = timeStr.indexOf('.') >= 0 && separatorInkLeft >= 0;
        int cursor = 0;
        for (int i = 0; i < timeStr.length(); i++) {
            char c = timeStr.charAt(i);
            boolean separator = c == '.' || c == ':';
            int cell = cursor;
            if (packed && separator) {
                cell = cursor + 2 - separatorInkLeft;
                cursor += timeSeparatorWidth();
            } else {
                cursor += 8;
            }
            if (c == '.') {
                // Align the lower dot with the digits' ink and shadow on rows 10 and 11.
                if (timePointPatternIndex >= 0) {
                    renderSafe(timePointPatternIndex, hudPatternDesc, hudOrigin + x + camX + cell, y + camY + 9);
                }
                continue;
            }
            int patternIdx = (c == ':')
                    ? digitPatternIndex + 20
                    : digitPatternIndex + ((c - '0') * 2);
            renderSafeTallTile(patternIdx, hudPatternDesc, hudOrigin + x + camX + cell, y + camY);
        }
    }

    private int timeSeparatorWidth() {
        return separatorInkLeft >= 0 ? 2 + (separatorInkRight - separatorInkLeft + 1) + 1 : 8;
    }

    private int minuteDigits() {
        int digits = 1;
        for (long prefix = longClock() / FRAMES_PER_TEN_MINUTES; prefix > 0; prefix /= 10) digits++;
        return digits;
    }

    private int timeDisplayWidth() {
        int minutesWidth = minuteDigits() * 8;
        return minutesWidth + (timeHundredths || hostTimeHundredths ? 4 * 8 + 2 * timeSeparatorWidth() : 3 * 8);
    }

    int nativeOriginX(int width) {
        return bonusStageHudLayout ? 0 : HudProfileAccess.nativeOriginX(width, screenLeftAnchorEnabled);
    }

    private void recordCachedPiece(int x, int y, int w, int h, int patternId, int descBits, boolean staticPiece) {
        int idx = cachedTileCount++;
        if (idx == cachedTileRelX.length) {
            int newLen = cachedTileRelX.length * 2;
            cachedTileRelX = java.util.Arrays.copyOf(cachedTileRelX, newLen);
            cachedTileRelY = java.util.Arrays.copyOf(cachedTileRelY, newLen);
            cachedTilePatternId = java.util.Arrays.copyOf(cachedTilePatternId, newLen);
            cachedTileDescBits = java.util.Arrays.copyOf(cachedTileDescBits, newLen);
        }
        cachedTileRelX[idx] = x - recordBaseX;
        cachedTileRelY[idx] = y - recordBaseY;
        cachedTilePatternId[idx] = patternId;
        cachedTileDescBits[idx] = (descBits & 0xFFFF)
                | (currentHudLayerIsCounter ? 0x10000 : 0)
                | ((w & 0xF) << 17)
                | ((h & 0xF) << 21)
                | (staticPiece ? 0x2000000 : 0);
    }

    /**
     * Emits a 1x2 column-major HUD digit or colon as one piece inside native SAT groups,
     * or as two 1x1 entries outside native groups (preserving the 80-sprite SAT table cap)
     * and in direct draw mode.
     */
    private void renderSafeTallTile(int patternId, PatternDesc desc, int x, int y) {
        if (recordingTileCache) {
            int descBits = (desc.getPatternIndex() & 0x7FF)
                    | (desc.getHFlip() ? 0x800 : 0)
                    | (desc.getVFlip() ? 0x1000 : 0)
                    | ((desc.getPaletteIndex() & 3) << 13)
                    | (desc.getPriority() ? 0x8000 : 0);
            recordCachedPiece(x, y, 1, 2, patternId, descBits, false);
        }
        if (graphicsManager.isSpriteSatCollectionActive()) {
            if (satAccess == null) satAccess = com.openggf.graphics.SpriteSatInternalAccess.engine(graphicsManager);
            int palette = desc.getPaletteIndex();
            boolean hFlip = desc.getHFlip();
            boolean vFlip = desc.getVFlip();
            boolean priority = desc.getPriority();
            if (collectingSatFragments) {
                satAccess.submitMappedPiece(x, y, 1, 2, patternId, patternId & 0x7FF, palette,
                        hFlip, vFlip, priority, true, com.openggf.graphics.SpriteMaskReplayRole.NORMAL);
            } else {
                satAccess.submitMappedPiece(x, y, 1, 1, patternId, patternId & 0x7FF, palette,
                        hFlip, vFlip, priority, true, com.openggf.graphics.SpriteMaskReplayRole.NORMAL);
                satAccess.submitMappedPiece(x, y + 8, 1, 1, patternId + 1, (patternId + 1) & 0x7FF, palette,
                        hFlip, vFlip, priority, true, com.openggf.graphics.SpriteMaskReplayRole.NORMAL);
            }
        } else {
            graphicsManager.renderPatternWithId(patternId, desc, x, y);
            graphicsManager.renderPatternWithId(patternId + 1, desc, x, y + 8);
        }
    }

    private void renderSafe(int patternId, PatternDesc desc, int x, int y) {
        if (recordingTileCache) {
            int descBits = (desc.getPatternIndex() & 0x7FF)
                    | (desc.getHFlip() ? 0x800 : 0)
                    | (desc.getVFlip() ? 0x1000 : 0)
                    | ((desc.getPaletteIndex() & 3) << 13)
                    | (desc.getPriority() ? 0x8000 : 0);
            recordCachedPiece(x, y, 1, 1, patternId, descBits, false);
        }
        if (graphicsManager.isSpriteSatCollectionActive()) {
            // Direct SAT ingress: same 1x1 piece as a PreparedPiece submission, without the snapshot.
            if (satAccess == null) satAccess = com.openggf.graphics.SpriteSatInternalAccess.engine(graphicsManager);
            satAccess.submitMappedPiece(x, y, 1, 1, patternId, patternId & 0x7FF, desc.getPaletteIndex(),
                    desc.getHFlip(), desc.getVFlip(), desc.getPriority(), true,
                    com.openggf.graphics.SpriteMaskReplayRole.NORMAL);
        } else graphicsManager.renderPatternWithId(patternId, desc, x, y);
    }
}
