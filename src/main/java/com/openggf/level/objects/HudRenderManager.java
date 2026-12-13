package com.openggf.level.objects;

import com.openggf.camera.Camera;
import com.openggf.game.GameStateManager;
import com.openggf.game.LevelState;
import com.openggf.game.PlayableEntity;
import com.openggf.game.internal.HudSatLayout.RaceTime;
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

    int raceTimePatternIndex = -1;

    void setSatLayout(com.openggf.game.internal.HudSatLayout layout) {
        nativeSatLayout = layout;
        raceTimePatternIndex = -1;
    }

    private RaceTime raceTime(boolean debug) {
        return !debug && !bonusStageHudLayout && hostTimeFrames >= 0 && hostTimeHundredths
                && raceTimePatternIndex >= 0 && nativeSatLayout != null && currentProfile().equals(HudProfile.stock())
                ? nativeSatLayout.raceTime() : null;
    }

    /** First pattern of the {@link HudHungerDial} frames, or -1 before HUD art is installed. */
    private int hungerDialPatternIndex = -1;
    void setHungerDialPatternIndex(int index) { hungerDialPatternIndex = index; }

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
                                          PlayableEntity player, LevelState levelState) {
        if (player != null && player.isDebugMode()) return;
        var indicator = hungerIndicator();
        HudRow row = ringsRow(currentProfile().rows());
        if (indicator.phase() == com.openggf.game.mutators.RingHungerRuntime.Phase.OFF || row == null) return;
        geometry.add(com.openggf.graphics.SpriteSatEntry.of(origin + dialX(row) + camera.getXWithShake(),
                row.valueY() + camera.getYWithShake(), 2, 2, 0, dialDesc(indicator, flashCycle(levelState)).getPaletteIndex(),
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

    private void drawHungerDial(List<HudRow> rows, int hudOrigin, LevelState levelState) {
        var indicator = hungerIndicator();
        HudRow row = ringsRow(rows);
        if (indicator.phase() == com.openggf.game.mutators.RingHungerRuntime.Phase.OFF || row == null) return;
        PatternDesc desc = dialDesc(indicator, flashCycle(levelState));
        boolean warning = dialWarning(indicator, flashCycle(levelState));
        int base = hungerDialPatternIndex + (warning ? HudHungerDial.SET_SIZE : 0)
                + indicator.remainingSixteenths() * HudHungerDial.TILES_PER_FRAME;
        int x = hudOrigin + dialX(row) + camera.getXWithShake(), y = row.valueY() + camera.getYWithShake();
        SpritePresentation.layer(graphicsManager, SpritePresentation.Layer.HUD_COUNTERS);
        try {
            renderSafe(base, desc, x, y);
            renderSafe(base + 1, desc, x + 8, y);
            renderSafe(base + 2, desc, x, y + 8);
            renderSafe(base + 3, desc, x + 8, y + 8);
        } finally { SpritePresentation.layer(graphicsManager, SpritePresentation.Layer.HUD); }
    }


    // One bounded scratch array serves every numeric row synchronously.
    private final int[] numericDigits = new int[9];

    // Icon/flash palette and HUD text palette — configurable per game
    private PatternDesc iconPatternDesc = new PatternDesc(0x8000);
    private PatternDesc hudPatternDesc = new PatternDesc(0xA000);
    private PatternDesc livesNumberPatternDesc = iconPatternDesc;
    private int iconPaletteLine;
    private Palette livesPaletteOverride;
    private boolean characterLifeIcon;

    void setCharacterLifeIcon(boolean enabled) { characterLifeIcon = enabled; }
    /** Heroes mode: the palette line the life icon's face draws on (the leader's), or null. */
    private java.util.function.IntUnaryOperator lifeIconPaletteLine;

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
        lifeIconPaletteLine = iconLine;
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
    }

    private boolean flashCycle(LevelState state) {
        return warningPolicy == null ? state.getFlashCycle()
                : warningPolicy.isFlashFrame(warningClock.getAsInt());
    }

    private boolean timerWarning(LevelState state) {
        return warningPolicy == null ? state.shouldFlashTimer()
                : warningPolicy.isTimerWarning(state.getElapsedSeconds());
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
    }

    void setLivesNumberPaletteLine(int paletteLine) {
        if (paletteLine < 0 || paletteLine > 3) throw new IllegalArgumentException("HUD palette line must be 0-3");
        livesNumberPatternDesc = new PatternDesc(0x8000 | (paletteLine << 13));
    }

    public void setBonusStageHudLayout(boolean enabled) {
        this.bonusStageHudLayout = enabled;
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
        LOGGER.fine("HudRenderManager Digit Index: " + digitPatternIndex);
    }

    public void setStaticHudArt(int basePatternIndex, HudStaticArt staticHudArt) {
        this.staticHudPatternIndex = basePatternIndex;
        this.staticHudArt = staticHudArt;
    }

    public void setLivesNumbersPatternIndex(int livesNumbersPatternIndex) {
        this.livesNumbersPatternIndex = livesNumbersPatternIndex;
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
    }

    /**
     * Invalidates the HUD cache, forcing a full recalculation on next frame.
     * Call this when loading a new level or when HUD state needs full refresh.
     */
    public void invalidateCache() {
        lastAppliedLivesPaletteOverride = null;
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
    private boolean heldByStop;

    /** Presentation-only projection of UpdateHUD; does not advance the gameplay timer. */
    void drawForCounterPublication(LevelState state, PlayableEntity player, boolean advanceTimer, boolean heldByStop) {
        if (state == null) return;
        var timer = new com.openggf.game.LevelTimer();
        // ROM UpdateHUD increments Timer during VBlank before rewriting numeric
        // tiles. The existing level-state owner advances later in this engine
        // loop; present that same increment without a second gameplay update.
        timer.setTotalFrames(state.getTimerFrames() + (advanceTimer && !state.isTimerPaused() ? 1 : 0));
        vblankTimerFrames = timer.getTotalFrames();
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
        SpritePresentation.layer(graphicsManager, SpritePresentation.Layer.HUD);
        if (graphicsManager.isSpriteSatCollectionActive() && nativeSatLayout != null
                && !collectingSatFragments && (currentProfile().equals(HudProfile.stock()) || bonusStageHudLayout
                || player != null && player.isDebugMode())) {
            var frame = nativeSatLayout.frame(timerWarning(levelGamestate) && flashCycle(levelGamestate),
                    levelGamestate.getRings() == 0 && flashCycle(levelGamestate), bonusStageHudLayout);
            int satOrigin = bonusStageHudLayout ? 0 : nativeOrigin();
            var geometry = new java.util.ArrayList<com.openggf.graphics.SpriteSatEntry>();
            var race = raceTime(player != null && player.isDebugMode());
            var time = HudProfile.stock().rows().get(1);
            for (var piece : frame.pieces()) {
                if (race != null && piece.xOffset() + 16 == time.valueRightX()
                        && piece.yOffset() + 136 == time.valueY()) {
                    // Replace the ordinary TIME counter in place, preserving SAT order.
                    emitRaceTime(race, time, satOrigin, timeText(levelGamestate), geometry);
                    continue;
                }
                geometry.add(com.openggf.graphics.SpriteSatEntry.of(
                        satOrigin + 16 + camera.getXWithShake() + piece.xOffset(),
                        136 + camera.getYWithShake() + piece.yOffset(), piece.widthTiles(), piece.heightTiles(),
                        0, piece.paletteIndex(), piece.hFlip(), piece.vFlip(), true, true));
            }
            if (race == null) appendOptionalTimeGeometry(geometry, satOrigin, player);
            if (!bonusStageHudLayout) appendHungerDialGeometry(geometry, satOrigin, player, levelGamestate);
            collectingSatFragments = true;
            if (satAccess == null) satAccess = com.openggf.graphics.SpriteSatInternalAccess.engine(graphicsManager);
            try { satAccess.submitGroups(geometry, () -> draw(levelGamestate, player)); }
            finally { collectingSatFragments = false; }
            return;
        }

        var presentation = HudProfileAccess.runtime(graphicsManager);
        if (presentation != null && presentation.active() && !SpritePresentation.isPreparing(graphicsManager)) {
            int cameraX = camera.getXWithShake(), cameraY = camera.getYWithShake();
            var source = com.openggf.level.render.SpritePresentationRenderer.prepare(graphicsManager, cameraX, cameraY,
                    () -> draw(levelGamestate, player));
            com.openggf.level.render.SpritePresentationRenderer.draw(graphicsManager, source, cameraX, cameraY,
                    SpritePresentation.Layer::isHud, null, com.openggf.camera.CameraPresentationAccess.inset(camera));
            return;
        }

        graphicsManager.beginPatternBatch();
        boolean batchOpen = true;
        try {
            boolean debugMode = player != null && player.isDebugMode();
            int hudOrigin;
            List<HudRow> rows;
            if (bonusStageHudLayout) {
                // RINGS only; the lives rows below are shared with the ordinary layout.
                drawBonusStageHud(levelGamestate);
                hudOrigin = 0;
                rows = bonusStageRows();
            } else {
                hudOrigin = nativeOrigin();
                rows = debugMode ? HudProfile.stock().rows() : currentProfile().rows();
                drawOrdinaryRows(rows, levelGamestate, player, debugMode, hudOrigin);
                if (!debugMode) drawHungerDial(rows, hudOrigin, levelGamestate);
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
                    int id = index;
                    HudProfileAccess.withReadout(graphicsManager, id, () -> {
                        drawStaticFrame(selectLabelFrame(row, levelGamestate, debugMode),
                                row.labelX(), row.labelY(), hudOrigin);
                        drawMetric(row, levelGamestate, hudOrigin, debugMode);
                    });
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

    private void appendOptionalTimeGeometry(List<com.openggf.graphics.SpriteSatEntry> geometry,
                                            int origin, PlayableEntity player) {
        if (bonusStageHudLayout || player != null && player.isDebugMode()) return;
        boolean hundredths = timeHundredths || hostTimeHundredths;
        int colon = minuteDigits();
        if (!hundredths && colon == 1) return;
        for (var row : currentProfile().rows()) {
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
                    appendTimeGroup(geometry, row, origin, start, end);
                    start = -1;
                }
                if (start < 0) start = cell;
                end = cell + 8;
            }
            if (start >= 0) appendTimeGroup(geometry, row, origin, start, end);
        }
    }

    private void appendTimeGroup(List<com.openggf.graphics.SpriteSatEntry> geometry,
                                 HudRow row, int origin, int start, int end) {
        geometry.add(com.openggf.graphics.SpriteSatEntry.of(
                origin + row.valueRightX() + start + camera.getXWithShake(),
                row.valueY() + camera.getYWithShake(), (end - start + 7) / 8, 2, 0,
                hudPatternDesc.getPaletteIndex(), false, false, true, true));
    }

    private void drawOrdinaryRows(List<HudRow> rows, LevelState levelGamestate, PlayableEntity player,
                                  boolean debugMode, int hudOrigin) {
        for (int index = 0; index < rows.size(); index++) {
            HudRow row = rows.get(index);
            if (row.visible() && !isLivesRow(row)) {
                int id = index;
                HudProfileAccess.withReadout(graphicsManager, id, () ->
                        drawStaticFrame(selectLabelFrame(row, levelGamestate, debugMode),
                                row.labelX(), row.labelY(), hudOrigin));
            }
        }

        if (debugMode) {
            int hexStartX = 48;
            int playerX = player.getCentreX() & 0xFFFF;
            int playerY = player.getCentreY() & 0xFFFF;
            int camX = camera.getX() & 0xFFFF;
            int camY = camera.getY() & 0xFFFF;
            HudProfileAccess.withReadout(graphicsManager, 0, () -> {
                drawSmallHexCoordinates(hexStartX, 8, playerX, playerY, hudOrigin);
                drawSmallHexCoordinates(hexStartX, 16, camX, camY, hudOrigin);
            });
        }
        for (int index = 0; index < rows.size(); index++) {
            HudRow row = rows.get(index);
            if (row.visible() && !isLivesRow(row)
                    && !(debugMode && row.metric() == HudMetric.SCORE)) {
                int id = index;
                HudProfileAccess.withReadout(graphicsManager, id, () -> drawMetric(row, levelGamestate, hudOrigin, debugMode));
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
            var race = row.metric() == HudMetric.TIME ? raceTime(debug) : null;
            int topOffset = race == null ? 0 : race.topOffset();
            int valueWidth = debug && row.metric() == HudMetric.SCORE ? 64
                    : race != null ? race.width(minuteDigits())
                    : row.metric() == HudMetric.TIME ? timeDisplayWidth() : row.maxDigits() * 8;
            int valueHeight = row.metric() == HudMetric.LIVES ? 8 : 16 - topOffset;
            readouts.add(new com.openggf.game.mutators.HudPresentationRuntime.Readout(index,
                    origin + row.labelX() + (hasLabel ? minX : 0), row.labelY() + (hasLabel ? minY : 0),
                    hasLabel ? maxX - minX : 0, hasLabel ? maxY - minY : 0, row.valueY() + topOffset, valueWidth, valueHeight));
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

    private void drawMetric(HudRow row, LevelState levelState, int hudOrigin, boolean debug) {
        SpritePresentation.layer(graphicsManager, SpritePresentation.Layer.HUD_COUNTERS);
        try {
            switch (row.metric()) {
                case SCORE -> drawNumberRightAligned(row.valueRightX(), row.valueY(),
                        gameState.getScore(), row.maxDigits(), hudOrigin);
                case TIME -> {
                    var race = raceTime(debug);
                    if (race != null) emitRaceTime(race, row, hudOrigin, timeText(levelState), null);
                    else drawTime(row.valueRightX(), row.valueY(), timeText(levelState), hudOrigin);
                }
                case RINGS -> drawNumberRightAligned(row.valueRightX(), row.valueY(),
                        heldByStop ? levelState.getRings() : com.openggf.game.LevelRingDisplay.value(levelState),
                        row.maxDigits(), hudOrigin);
                case LIVES -> drawLives(displayedLives(), row.valueRightX(), row.valueY(),
                        row.maxDigits(), hudOrigin);
            }
        } finally { SpritePresentation.layer(graphicsManager, SpritePresentation.Layer.HUD); }
    }

    private void drawBonusStageHud(LevelState levelGamestate) {
        HudProfileAccess.withReadout(graphicsManager, 0, () -> {
            drawStaticFrame(selectRingsFrame(levelGamestate.getRings(), flashCycle(levelGamestate)), 16, 8, 0);
            drawRings(com.openggf.game.LevelRingDisplay.value(levelGamestate), 8, 0);
        });
    }

    private void drawRings(int rings, int y, int hudOrigin) {
        SpritePresentation.layer(graphicsManager, SpritePresentation.Layer.HUD_COUNTERS);
        try {
            drawNumberRightAligned(64, y, rings, 3, hudOrigin);
        } finally { SpritePresentation.layer(graphicsManager, SpritePresentation.Layer.HUD); }
    }

    private void drawLives(int lives, int numDrawX, int line2Y, int maxDigits, int hudOrigin) {
        int camX = camera.getXWithShake();
        int camY = camera.getYWithShake();

        if (livesNumbersPatternIndex <= 0) {
            return;
        }
        int digitCount = numberToDigits(saturateNumeric(lives, maxDigits), numericDigits);
        // Native Hud_Lives writes the tens and units into the last two bottom
        // cells of the name piece: x48/x56. The units anchor stays x56 for 0..9.
        int firstDigitX = numDrawX - (digitCount - 1) * 8;
        for (int i = 0; i < digitCount; i++) {
            int digit = numericDigits[i];
            renderSafe(livesNumbersPatternIndex + digit, livesNumberPatternDesc,
                    hudOrigin + firstDigitX + camX + (i * 8), line2Y + camY);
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
        if ((characterLifeIcon || lifeIconPaletteLine != null) && staticHudArt != null
                && staticHudArt.livesFrame() != null) {
            int first = staticHudPatternIndex + staticHudArt.livesFrame().pieces().getFirst().tileIndex();
            if (patternId >= first && patternId < first + 4) {
                int line = characterLifeIcon
                        ? com.openggf.game.presentation.CharacterIconPalette.activeLine(paletteIndex) : paletteIndex;
                staticPieceDesc.setPaletteIndex(lifeIconPaletteLine != null ? lifeIconPaletteLine.applyAsInt(line) : line);
            }
        }
        // renderPatternWithId consumes the desc immediately (batch copies
        // floats; PatternRenderCommand.init copies fields), so the reusable
        // desc can be passed without a copy.
        renderSafe(patternId, staticPieceDesc, drawX, drawY);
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
            renderSafe(digitPatternIndex + (digit * 2), hudPatternDesc, xPos + camX, y + camY);
            renderSafe(digitPatternIndex + (digit * 2) + 1, hudPatternDesc, xPos + camX, y + camY + 8);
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
        // M:SS[.HH] and supply the higher minute digits only for a run clock.
        if (hostTimeFrames >= FRAMES_PER_TEN_MINUTES) {
            return hostTimeFrames / FRAMES_PER_TEN_MINUTES
                    + com.openggf.game.LevelTimer.displayTime(hostTimeFrames % FRAMES_PER_TEN_MINUTES, hundredths);
        }
        long frames = hostTimeFrames >= 0 ? hostTimeFrames : vblankTimerFrames;
        if (frames < 0 && !hundredths) {
            return levelState.getDisplayTime();
        }
        return com.openggf.game.LevelTimer.displayTime(frames >= 0 ? frames : levelState.getTimerFrames(),
                hundredths);
    }

    /** Use identical native cells for slot accounting and the published counter tiles. */
    private void emitRaceTime(RaceTime race, HudRow row, int origin, String text,
                              List<com.openggf.graphics.SpriteSatEntry> geometry) {
        var cells = race.cells();
        int extra = text.length() - cells.size();
        int left = origin + row.valueRightX() + camera.getXWithShake() - cells.getFirst().xOffset();
        int top = row.valueY() + camera.getYWithShake() - cells.getFirst().yOffset();
        for (int i = 0; i < text.length(); i++) {
            var cell = cells.get(Math.max(0, i - extra));
            int x = left + cell.xOffset() + Math.min(i, extra) * race.minuteAdvance();
            char c = text.charAt(i);
            var piece = c == ':' || c == '.' ? cell : race.digits().get(c - '0');
            if (geometry != null) {
                geometry.add(com.openggf.graphics.SpriteSatEntry.of(x, top + piece.yOffset(),
                        piece.widthTiles(), piece.heightTiles(), 0, piece.paletteIndex(),
                        piece.hFlip(), piece.vFlip(), true, true));
            } else {
                SpritePieceRenderer.renderPiece(piece, x - piece.xOffset(), top, raceTimePatternIndex,
                        -1, false, false, staticPieceConsumer);
            }
        }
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
                // The games' HUD art has no point, so it is the colon's lower dot. That dot
                // straddles the colon's two tiles (rows 7-9 of 16; the upper tile also holds the
                // upper dot), so the lower tile is drawn twice, one row apart, to rebuild all of
                // it, two rows lower so it sits on the digits' baseline (their ink ends on row 10,
                // their shadow on row 11, in all three games).
                int px = hudOrigin + x + camX + cell;
                renderSafe(digitPatternIndex + 21, hudPatternDesc, px, y + camY + 9);
                renderSafe(digitPatternIndex + 21, hudPatternDesc, px, y + camY + 10);
                continue;
            }
            int patternIdx = (c == ':')
                    ? digitPatternIndex + 20
                    : digitPatternIndex + ((c - '0') * 2);
            renderSafe(patternIdx, hudPatternDesc, hudOrigin + x + camX + cell, y + camY);
            renderSafe(patternIdx + 1, hudPatternDesc, hudOrigin + x + camX + cell, y + camY + 8);
        }
    }

    private int timeSeparatorWidth() {
        return separatorInkLeft >= 0 ? 2 + (separatorInkRight - separatorInkLeft + 1) + 1 : 8;
    }

    private int minuteDigits() {
        int digits = 1;
        for (long prefix = hostTimeFrames / FRAMES_PER_TEN_MINUTES; prefix > 0; prefix /= 10) digits++;
        return digits;
    }

    private int timeDisplayWidth() {
        int minutesWidth = minuteDigits() * 8;
        return minutesWidth + (timeHundredths || hostTimeHundredths ? 4 * 8 + 2 * timeSeparatorWidth() : 3 * 8);
    }

    private int nativeOrigin() {
        if (bonusStageHudLayout) return 0;
        return HudProfileAccess.cameraRelativeOriginX(
                Math.max(viewportWidth, graphicsManager.getProjectionWidth()), screenLeftAnchorEnabled, camera);
    }

    int nativeOriginX(int width) {
        return bonusStageHudLayout ? 0 : HudProfileAccess.nativeOriginX(width, screenLeftAnchorEnabled);
    }

    private void renderSafe(int patternId, PatternDesc desc, int x, int y) {
        if (graphicsManager.isSpriteSatCollectionActive()) {
            // Direct SAT ingress: same 1x1 piece as a PreparedPiece submission, without the snapshot.
            if (satAccess == null) satAccess = com.openggf.graphics.SpriteSatInternalAccess.engine(graphicsManager);
            satAccess.submitMappedPiece(x, y, 1, 1, patternId, patternId & 0x7FF, desc.getPaletteIndex(),
                    desc.getHFlip(), desc.getVFlip(), desc.getPriority(), true,
                    com.openggf.graphics.SpriteMaskReplayRole.NORMAL);
        } else graphicsManager.renderPatternWithId(patternId, desc, x, y);
    }
}
