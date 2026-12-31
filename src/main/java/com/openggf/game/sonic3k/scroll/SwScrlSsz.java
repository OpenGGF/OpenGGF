package com.openggf.game.sonic3k.scroll;

import static com.openggf.level.scroll.M68KMath.VISIBLE_LINES;
import static com.openggf.level.scroll.M68KMath.negWord;

import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.runtime.S3kRuntimeStates;
import com.openggf.game.sonic3k.runtime.SszZoneRuntimeState;
import com.openggf.level.scroll.ScrollProjectionPhase;
import com.openggf.level.scroll.compose.DeformationPlan;
import com.openggf.level.scroll.compose.ScrollEffectComposer;
import com.openggf.level.scroll.compose.ScrollValueTable;

/**
 * Sky Sanctuary background scroll. Act 1: {@code SSZ1_BackgroundInit}, {@code SSZ1_BackgroundEvent}
 * and the two parameter subroutines {@code sub_579F0} (plain sky) and {@code sub_57A60} (cloud
 * band), sonic3k.asm:116431-116754.
 *
 * <p><b>Two background modes, selected by the wrapped camera Y.</b> Both {@code
 * SSZ1_BackgroundInit} and the event's routine 0 and 8 test {@code Camera_Y_pos &amp;
 * Screen_Y_wrap_value} ({@code $FFF}, {@code LevelSetup} sonic3k.asm:102251) against {@code $800}
 * and {@code $F00}:
 *
 * <ul>
 *   <li>inside {@code [$800,$F00)} the sanctuary sits in the cloud band and {@code sub_57A60}
 *       writes thirty per-band scroll words plus a halved, wrapped background Y;
 *   <li>outside it the sky is plain and {@code sub_579F0} moves the background 1:1 with the camera
 *       at a fixed offset.
 * </ul>
 *
 * <p><b>The four-state machine is the plane redraw, not the scroll.</b> {@code Events_routine_bg} 0
 * and 8 are the two steady modes; 4 and {@code $C} stage {@code Draw_PlaneVertBottomUp} / {@code
 * Draw_PlaneVertSingleBottomUp} while the nametable is refilled. Routine 0 saves the outgoing
 * {@code Camera_X/Y_pos_BG_copy} into {@code Events_bg+$0C}/{@code +$0E} and routine 4 keeps
 * rendering from them until the redraw finishes, so the visible switch to the cloud bands lags the
 * mode test. The engine draws the background from the whole layout instead of a 512-pixel
 * nametable, so each staged redraw completes in one frame here; the recorded consequence is that
 * the cloud bands appear one frame after the ROM would start filling them, and the return to plain
 * sky is likewise two frames rather than the ROM's redraw length.
 *
 * <p><b>The {@code $1800} toggle is not a mode.</b> {@code sub_579F0} keeps {@code Events_bg+$10}
 * as a latch: below {@code Camera_X_pos $1800} the background is ({@code Camera_X+$28}, {@code
 * Camera_Y+$160+_unkEE9C}); at or above it is ({@code Camera_X}, {@code Camera_Y+$180}). Crossing
 * the latch re-runs the subroutine and re-rounds {@code Camera_X_pos_BG_rounded}; it starts no
 * plane redraw.
 *
 * <p><b>{@code Apply_FGVScroll} is inert during ordinary play.</b> Routine 0's plain path ends in
 * {@code Apply_FGVScroll} with {@code word_577B2} and {@code HScroll_table+$0BE}, which fills
 * {@code Vscroll_buffer}. That buffer only reaches VSRAM through {@code SpecialVInt_VScrollCopy},
 * and {@code Special_V_int_routine} is non-zero in Sky Sanctuary only during the Death Egg launch
 * ({@code SSZ1_ScreenEvent}, sonic3k.asm:116007 and 116060). Ordinary act-1 frames therefore keep
 * the plain full-screen vertical scroll, and the per-column path belongs to the launch slice.
 *
 * <p><b>Camera words.</b> The ROM reads {@code Camera_X_pos} for the {@code $1800} latch and {@code
 * Camera_X_pos_copy}/{@code Camera_Y_pos_copy} for the arithmetic; {@code ParallaxManager} hands
 * this handler {@code Camera_X_pos}/{@code Camera_Y_pos}. The two differ only by the screen shake
 * {@code SSZ1_ScreenEvent} adds to the Y copy, which Sky Sanctuary raises during the Death Egg
 * launch, so the launch slice owns closing that gap.
 *
 * <p>Act 2's encounter path uses {@code sub_58D3E}/{@code sub_58FBC}: ROM-backed foreground bands,
 * background horizontal waves and gated background VSRAM columns. Its intermediate table and render
 * clock live in the rewindable runtime state. The ending redraws (foreground routine {@code $C}
 * onward) use the plain and island deformations, and background routine 4 uses {@code loc_58D44}'s
 * fan.
 */
public class SwScrlSsz extends SwScrlS3kDefault
        implements com.openggf.game.internal.ExplicitForegroundVerticalScroll {

    /** {@code SSZ1_BGDeformArray} (sonic3k.asm:117626): 29 finite bands then the remainder. */
    static final int[] SSZ1_BG_DEFORM = {
            0x1D0, 0x10, 0x08, 0x18, 0x10, 0x10, 0x08, 0x28, 0x10, 0x08,
            0x08, 0x28, 0x08, 0x20, 0x08, 0x08, 0x08, 0x10, 0x18, 0x20,
            0x40, 0x20, 0x18, 0x10, 0x08, 0x08, 0x08, 0x20, 0x08, 0x7FFF
    };

    /** {@code ApplyDeformation} is entered with {@code a5 = HScroll_table+$004}. */
    static final int DEFORM_TABLE_START_INDEX = 2;

    /** {@code sub_57A60} writes {@code HScroll_table+$004} through {@code +$03E}. */
    static final int SCROLL_WORD_COUNT = 32;

    /** {@code and.w (Screen_Y_wrap_value).w,d0} with {@code LevelSetup}'s {@code $FFF}. */
    static final int SCREEN_Y_WRAP_MASK = 0xFFF;
    /** {@code cmpi.w #$800,d0} / {@code cmpi.w #$F00,d0}: the cloud band. */
    static final int CLOUD_BAND_MIN_Y = 0x800;
    static final int CLOUD_BAND_MAX_Y = 0xF00;

    /** {@code sub_579F0}: {@code cmpi.w #$1800,(Camera_X_pos).w}. */
    static final int FAR_FRAMING_CAMERA_X = 0x1800;
    /** {@code loc_57A12}: the near framing's background offsets. */
    static final int NEAR_X_OFFSET = 0x28;
    static final int NEAR_Y_OFFSET = 0x160;
    /** {@code loc_57A4C}: the far framing drops the X offset and deepens the Y one. */
    static final int FAR_Y_OFFSET = 0x180;

    /** {@code sub_57A60}: {@code addi.l #$500,-4(a1)} on the {@code HScroll_table} longword. */
    static final int CLOUD_DRIFT_PER_FRAME = 0x500;

    /** {@code Events_routine_bg} stages. */
    static final int BG_PLAIN = 0;
    static final int BG_ENTERING_CLOUDS = 4;
    static final int BG_CLOUDS = 8;
    static final int BG_LEAVING_CLOUDS = 0xC;

    /** {@code Events_bg+$0C}/{@code +$0E}: the background copies frozen across the redraw. */
    static final int EV_SAVED_BG_X = 0x0C;
    static final int EV_SAVED_BG_Y = 0x0E;

    private static final DeformationPlan.ScrollValueTransform NEGATE_WORD = value -> negWord(value);

    private final ScrollEffectComposer composer;

    public SwScrlSsz() {
        this(224);
    }

    private SwScrlSsz(int height) {
        composer = new ScrollEffectComposer(height);
    }

    /** Set for a level without this act's events; it only remembers the last words written. */
    private SszZoneRuntimeState cloudsOnly;
    /** Where the top of a level that is not as deep as the clouds lies among them. */
    private static final int HIGH_LEVEL_TOP = 0xA00;

    /**
     * The drifting clouds of act 1 behind a level of any height. The act shows them between two
     * camera heights and starts $C00 deep; a level above that sees what the act shows near its start.
     */
    public static SwScrlSsz detachedPresentation() {
        var scroll = new SwScrlSsz();
        scroll.cloudsOnly = new SszZoneRuntimeState(0, com.openggf.game.PlayerCharacter.SONIC_ALONE);
        return scroll;
    }

    private void composeClouds(int[] horizScrollBuf, int cameraX, int cameraY, int frame) {
        resetScrollTracking();
        composer.reset();
        int height = Math.clamp(cameraY < CLOUD_BAND_MIN_Y ? cameraY + HIGH_LEVEL_TOP : cameraY, CLOUD_BAND_MIN_Y, CLOUD_BAND_MAX_Y - 1);
        cloudsOnly.setCloudDrift(frame * CLOUD_DRIFT_PER_FRAME);
        cloudParameters(cloudsOnly, cameraX, height);
        short bgY = (short) cloudsOnly.backgroundCameraY();
        composer.setVscrollFactorBG(bgY);
        DeformationPlan.applyTableBands(composer, bgY, negWord(cameraX), hScrollTable,
                SSZ1_BG_DEFORM, DEFORM_TABLE_START_INDEX, NEGATE_WORD);
        composer.copyPackedScrollWordsTo(horizScrollBuf);
        vscrollFactorBG = bgY;
        minScrollOffset = composer.getMinScrollOffset();
        maxScrollOffset = composer.getMaxScrollOffset();
    }

    private final ScrollValueTable hScrollTable = ScrollValueTable.ofLength(SCROLL_WORD_COUNT);

    private int currentBgPeriodWidth = 512;
    /** The VDP plane B width the cloud path fills whole ({@code moveq #$20,d6}). */
    private static final int VDP_PLANE_WIDTH_PX = 512;
    /** {@code move.w #$1C00,d1}: background layout column 56, four chunks wide. */
    public static final int CLOUD_WINDOW_LAYOUT_X = 0x1C00;

    private int[] act2ForegroundBands;
    private int[] act2IslandBands;
    private int[] act2EndingBackgroundBands;

    private void updateAct2(SszZoneRuntimeState state, int[] output, int cameraX, int cameraY, int frame) {
        // ParallaxManager supplies physical camera Y, whereas loc_58E6E and
        // ApplyFGDeformation consume Camera_Y_pos_copy, including the full shake.
        cameraY = (short) (cameraY + state.appliedScreenShakeOffset());
        if (act2ForegroundBands == null) {
            act2ForegroundBands = readBands(Sonic3kConstants.SSZ2_FG_DEFORM_TABLE_ADDR);
        }
        if (frame != state.backgroundScrollFrame()) {
            state.setBackgroundScrollFrame(frame);
            SszAct2Deformation.parameters(state, cameraX, cameraY);
        }
        SszAct2Deformation.compose(state, output, cameraY, act2ForegroundBands);
        resetScrollTracking();
        for (int i = 0; i < VISIBLE_LINES; i++) trackOffsetFromPacked(output[i]);
        vscrollFactorBG = (short) state.backgroundCameraY();
        currentBgPeriodWidth = SwScrlHpz.requiredBgPeriodWidth(output, viewportWidth());
    }

    /**
     * {@code SSZ2_BackgroundEvent} once {@code loc_58BBC} has set {@code Events_routine_bg}:
     * {@code sub_58D3E} takes {@code loc_58D44} and {@code sub_58FBC} applies
     * {@code SSZ2_BGDeformArray} against {@code Camera_Y_pos_BG_copy}, whatever the
     * foreground routine. Plane B's rows are {@code SszEndingBackgroundPlaneState}'s.
     */
    private void updateAct2EndingBackground(SszZoneRuntimeState state, int[] output, int frame) {
        if (act2EndingBackgroundBands == null) {
            act2EndingBackgroundBands = readBands(Sonic3kConstants.SSZ2_BG_DEFORM_TABLE_ADDR);
        }
        if (frame != state.backgroundScrollFrame()) {
            state.setBackgroundScrollFrame(frame);
            SszAct2Deformation.endingBackgroundParameters(state);
        }
        SszAct2Deformation.composeEndingBackground(state, output, GameServices.camera().getXCopy(),
                act2EndingBackgroundBands);
        vscrollFactorBG = (short) state.backgroundCameraY();
        resetScrollTracking();
        for (int i = 0; i < VISIBLE_LINES; i++) trackOffsetFromPacked(output[i]);
        currentBgPeriodWidth = SwScrlHpz.requiredBgPeriodWidth(output, viewportWidth());
    }

    /** A ROM band-height table through its {@code $7FFF} terminator. */
    private static int[] readBands(int address) {
        try {
            var rom = GameServices.level().getObjectManager().getObjectServices().romReader();
            var bands = new java.util.ArrayList<Integer>();
            for (; ; address += 2) {
                int height = rom.readU16BE(address);
                bands.add(height);
                if (height == 0x7FFF) break;
                if (bands.size() > 64) throw new IllegalStateException("SSZ2 deform table terminator missing");
            }
            return bands.stream().mapToInt(Integer::intValue).toArray();
        } catch (java.io.IOException failure) {
            throw new java.io.UncheckedIOException(failure);
        }
    }

    /**
     * ScreenEvents (sonic3k.asm:102299) writes V_scroll_value from Camera_Y_pos_copy after both
     * event passes, and SSZ2_ScreenEvent (sonic3k.asm:117796-117797) has already added
     * Screen_shake_offset to that copy, as Sonic3kSSZEvents does to the render copy. Event
     * routines that move Camera_Y_pos afterwards (the credits' loc_5B204) move Plane A on the
     * next pass, together with the sprite table.
     */
    @Override public short getVscrollFactorFG() {
        if (act2PlaneAFollowsCopy())
            return GameServices.camera().getYCopy();
        return super.getVscrollFactorFG();
    }

    /**
     * A copy of 0 is still V_scroll_value, e.g. when loc_5B204 has already moved Camera_Y_pos to 1.
     */
    @Override public boolean foregroundVerticalScrollExplicit() {
        return act2PlaneAFollowsCopy();
    }

    private boolean act2PlaneAFollowsCopy() {
        var state = state();
        return state != null && state.actIndex() == 1 && state.screenInitApplied();
    }

    @Override public short[] getPerColumnVScrollBG() {
        var state = state();
        return state != null && state.actIndex() == 1 && state.foregroundRoutine() < 0xC
                ? SszAct2Deformation.columns(state, viewportWidth()) : null;
    }

    @Override
    public void update(int[] horizScrollBuf, int cameraX, int cameraY, int frameCounter, int actId) {
        if (cloudsOnly != null) {
            composeClouds(horizScrollBuf, cameraX, cameraY, frameCounter);
            return;
        }
        SszZoneRuntimeState state = state();
        if (actId == 1 && state != null && state.screenInitApplied() && state.backgroundRoutine() != 0) {
            updateAct2EndingBackground(state, horizScrollBuf, frameCounter);
            return;
        }
        if (actId == 1 && state != null && state.screenInitApplied()
                && state.foregroundRoutine() >= 0x18 && state.backgroundRoutine() == 0) {
            if (act2IslandBands == null) {
                try {
                    var rom = GameServices.level().getObjectManager().getObjectServices().romReader();
                    act2IslandBands = new int[10];
                    for (int i = 0; i < act2IslandBands.length; i++)
                        act2IslandBands[i] = rom.readU16BE(0x58CCA + i * 2); // SSZ2_DeformArray
                } catch (java.io.IOException failure) { throw new java.io.UncheckedIOException(failure); }
            }
            if (frameCounter != state.backgroundScrollFrame()) {
                state.setBackgroundScrollFrame(frameCounter);
                SszAct2Deformation.islandParameters(state);
            }
            SszAct2Deformation.composeIsland(state, horizScrollBuf,
                    (short) (cameraY + state.appliedScreenShakeOffset()), act2IslandBands);
            vscrollFactorBG = (short) state.backgroundCameraY();
            resetScrollTracking();
            for (int i = 0; i < VISIBLE_LINES; i++) trackOffsetFromPacked(horizScrollBuf[i]);
            currentBgPeriodWidth = SwScrlHpz.requiredBgPeriodWidth(horizScrollBuf, viewportWidth());
            return;
        }
        if (actId == 1 && state != null && state.screenInitApplied()
                && state.foregroundRoutine() >= 0xC && state.foregroundRoutine() < 0x18) {
            // loc_58D6E stops parameter updates; loc_59064 uses PlainDeformation.
            // loc_58B7C clears physical X but leaves this pass's X-copy intact.
            int packed = ((-GameServices.camera().getXCopy() & 0xFFFF) << 16)
                    | (-state.backgroundCameraX() & 0xFFFF);
            java.util.Arrays.fill(horizScrollBuf, 0, VISIBLE_LINES, packed);
            vscrollFactorBG = (short) state.backgroundCameraY();
            resetScrollTracking(); trackOffsetFromPacked(packed);
            currentBgPeriodWidth = SwScrlHpz.requiredBgPeriodWidth(horizScrollBuf, viewportWidth());
            return;
        }
        if (actId == 1 && state != null && state.screenInitApplied() && state.foregroundRoutine() < 0xC) {
            updateAct2(state, horizScrollBuf, cameraX, cameraY, frameCounter);
            return;
        }
        if (actId != 0 || state == null || !state.screenInitApplied()) {
            // SSZ2_BackgroundInit/Event belong to the act-2 slice; before the screen init has
            // forced the camera there is no Sky Sanctuary framing to derive.
            super.update(horizScrollBuf, cameraX, cameraY, frameCounter, actId);
            return;
        }
        // SSZ1_BackgroundEvent is a once-per-frame routine with persistent state (the drift
        // accumulator and the redraw machine), but the engine can compose the same frame more
        // than once: a rewind restore re-renders the frame it restored. The frame the event
        // last ran for therefore lives in the runtime state, so a restore rewinds it too and
        // the re-render pays no second $500 of drift.
        boolean advance = frameCounter != state.backgroundScrollFrame();
        state.setBackgroundScrollFrame(frameCounter);
        composeFrame(state, horizScrollBuf, cameraX, cameraY, advance);
        currentBgPeriodWidth = SwScrlHpz.requiredBgPeriodWidth(horizScrollBuf, viewportWidth());
        if (advance && state.foregroundRoutine() >= 8)
            com.openggf.game.sonic3k.events.SszLaunchBackground.update(GameServices.level(), state);
    }

    @Override
    public ScrollProjectionPhase captureProjection(
            com.openggf.level.scroll.ScrollProjectionContext context) {
        var nativeState = state();
        if (nativeState == null || !nativeState.screenInitApplied())
            return super.captureProjection(context);
        int act = context.act(), foregroundRoutine = nativeState.foregroundRoutine();
        int backgroundRoutine = nativeState.backgroundRoutine();
        int bgX = nativeState.backgroundCameraX(), bgY = nativeState.backgroundCameraY();
        int oscillator = nativeState.cloudOscillator(), drift = nativeState.cloudDrift();
        int specialVInt = nativeState.specialVIntRoutine();
        int swing = nativeState.eventsBgWord(0);
        int shake = nativeState.appliedScreenShakeOffset();
        boolean clouds = nativeState.backgroundUsesCloudBands();
        short[] words = new short[0x198 / 2];
        for (int i = 0; i < words.length; i++) words[i] = (short) nativeState.act2ScrollWord(i * 2);
        int[] foregroundBands = act2ForegroundBands == null ? null : act2ForegroundBands.clone();
        int[] islandBands = act2IslandBands == null ? null : act2IslandBands.clone();
        int[] endingBands =
                act2EndingBackgroundBands == null ? null : act2EndingBackgroundBands.clone();
        int[] launchScroll = new int[10];
        for (int i = 0; i < launchScroll.length; i++)
            launchScroll[i] = nativeState.launch().scroll(i);
        int launchY = nativeState.launch().foregroundY();
        int copyDX = GameServices.camera().getXCopy() - context.cameraX();
        boolean departing = com.openggf.level.LevelFrameRuntimeAccess.onRunwayStrip(GameServices.levelOrNull());
        ScrollProjectionPhase phase = view -> {
            var scratch = new SwScrlSsz(view.height());
            var local = new SszZoneRuntimeState(act, com.openggf.game.PlayerCharacter.SONIC_ALONE);
            local.setForegroundRoutine(foregroundRoutine);
            local.setBackgroundRoutine(backgroundRoutine);
            local.setBackgroundCameraX(bgX);
            local.setBackgroundCameraY(bgY);
            local.setCloudOscillator(oscillator);
            local.setSpecialVIntRoutine(specialVInt);
            local.setEventsBgWord(0, swing);
            for (int i = 0; i < words.length; i++) local.setAct2ScrollWord(i * 2, words[i]);
            int[] horizontal = new int[view.height()];
            short[] bgColumns = null, fgColumns = null;
            int dx = view.cameraX() - context.cameraX(), dy = view.cameraY() - context.cameraY();
            if (act == 0) {
                short sampledBgY;
                if (clouds) {
                    // sub_57A60 adds $500 AFTER consuming its old cloud-drift longword.
                    // The held published table therefore belongs to this preceding value.
                    local.setCloudDrift(drift - CLOUD_DRIFT_PER_FRAME);
                    scratch.cloudParameters(local, view.cameraX(), view.cameraY());
                    sampledBgY = (short) local.backgroundCameraY();
                    scratch.composer.setVscrollFactorBG(sampledBgY);
                    DeformationPlan.applyTableBands(
                            scratch.composer,
                            sampledBgY,
                            negWord(view.cameraX()),
                            scratch.hScrollTable,
                            SSZ1_BG_DEFORM,
                            DEFORM_TABLE_START_INDEX,
                            NEGATE_WORD);
                } else {
                    // The entering redraw retains its outgoing plane. Other plain modes
                    // preserve their resolved near/far framing without firing the latch.
                    int sampledBgX = backgroundRoutine == BG_ENTERING_CLOUDS ? bgX : bgX + dx;
                    local.setBackgroundCameraX(sampledBgX);
                    sampledBgY = (short) (backgroundRoutine == BG_ENTERING_CLOUDS ? bgY : bgY + dy);
                    scratch.composer.setVscrollFactorBG(sampledBgY);
                    scratch.composer.fillPackedScrollWords(
                            0, view.height(), negWord(view.cameraX()), negWord(sampledBgX));
                }
                horizontal = scratch.composer.packedScrollWords();
                local.setBackgroundCameraY(sampledBgY);
                if (foregroundRoutine != 0) {
                    fgColumns = new short[(view.width() + 15) / 16];
                    for (int i = 0; i < fgColumns.length; i++) {
                        int channel = Math.clamp((view.cameraX() + i * 16 - 0x19A0) >> 5, 0, 9);
                        fgColumns[i] =
                                (short)
                                        ((foregroundRoutine == 4 ? launchScroll[channel] : launchY)
                                                - view.cameraY());
                    }
                }
            } else if (backgroundRoutine != 0) {
                SszAct2Deformation.composeEndingBackground(
                        local, horizontal, view.cameraX() + copyDX, endingBands);
            } else if (foregroundRoutine >= 0x18) {
                SszAct2Deformation.composeIsland(
                        local, horizontal, (short) (view.cameraY() + shake), islandBands);
                // Island Plane A has its own deformation; camera-X reframing is a
                // presentation translation, not a new island drift dispatch.
                for (int i = 0; i < horizontal.length; i++)
                    horizontal[i] =
                            ((short) ((short) (horizontal[i] >>> 16) - dx) << 16)
                                    | horizontal[i] & 65535;
            } else if (foregroundRoutine >= 0xC) {
                java.util.Arrays.fill(
                        horizontal, ((-view.cameraX() - copyDX & 65535) << 16) | -bgX & 65535);
            } else {
                // sub_58D3E consumes drift, then adds $1000. Rebuild only the numeric
                // parameter kernel in private RAM, with no event or frame dispatch.
                local.setCloudDrift(drift - 0x1000);
                SszAct2Deformation.parameters(
                        local, view.cameraX(), (short) (view.cameraY() + shake));
                SszAct2Deformation.compose(
                        local, horizontal, (short) (view.cameraY() + shake), foregroundBands);
                bgColumns = SszAct2Deformation.columns(local, view.width());
            }
            var output = context.nativeOutput();
            return new com.openggf.level.scroll.ScrollProjection(
                    horizontal,
                    null,
                    bgColumns,
                    fgColumns,
                    (short) (output.foregroundY() + dy),
                    (short) local.backgroundCameraY(),
                    act == 0
                            ? clouds ? CLOUD_WINDOW_LAYOUT_X : plainWindow(local, departing)
                            : output.backgroundX(),
                    // SSZ1 draws a fixed 512-pixel nametable in both native modes.
                    // The act-2 fan alone requires a camera-derived residency period.
                    act == 0
                            ? VDP_PLANE_WIDTH_PX
                            : SwScrlHpz.requiredBgPeriodWidth(horizontal, view.width()),
                    output.shakeX(),
                    output.shakeY(),
                    output.tilemapMode());
        };
        // loc_5786A always draws the full strip at $1C00. Only the scroll words
        // move with a wide view. Shifting the layout too exposes the preceding sky.
        return act == 0 && clouds ? (ScrollProjectionPhase.FixedBackgroundWindow) phase::sample : phase;
    }

    // shader_tilemap adds column values to WorldOffsetY. Convert the native absolute
    // VSRAM words to deltas, or the arena/Death Egg samples camera Y twice.
    @Override public short[] getPerColumnVScrollFG() {
        var state = state();
        if (state == null || state.actIndex() != 0 || state.foregroundRoutine() == 0) return null;
        int width = viewportWidth();
        short[] columns = new short[(width + 15) / 16];
        var camera = GameServices.camera();
        for (int i = 0; i < columns.length; i++) {
            if (state.foregroundRoutine() == 4) {
                int channel = Math.max(0, Math.min(9, (camera.getX() + i * 16 - 0x19A0) >> 5));
                columns[i] = (short) (state.launch().scroll(channel) - camera.getY());
            } else columns[i] = (short) (state.launch().foregroundY() - camera.getY());
        }
        return columns;
    }

    /**
     * One {@code SSZ1_BackgroundEvent} frame against an explicit state, so the machine and the
     * deformation can be exercised without a live runtime. Returns whether the frame rendered the
     * cloud bands.
     */
    boolean composeFrame(SszZoneRuntimeState state, int[] horizScrollBuf, int cameraX, int cameraY) {
        return composeFrame(state, horizScrollBuf, cameraX, cameraY, true);
    }

    private boolean composeFrame(SszZoneRuntimeState state, int[] horizScrollBuf,
                                 int cameraX, int cameraY, boolean advance) {
        resetScrollTracking();
        composer.reset();

        boolean clouds;
        if (advance) {
            if (!state.backgroundInitApplied()) {
                state.markBackgroundInitApplied();
                backgroundInit(state, cameraX, cameraY);
            }
            clouds = backgroundEvent(state, cameraX, cameraY);
            state.setBackgroundUsesCloudBands(clouds);
        } else {
            clouds = state.backgroundUsesCloudBands();
            if (clouds) {
                for (int i = 0; i < SCROLL_WORD_COUNT; i++) {
                    hScrollTable.set(i, state.cloudScrollWord(i));
                }
            }
        }

        short fgScroll = negWord(cameraX);
        short bgY = (short) state.backgroundCameraY();
        composer.setVscrollFactorBG(bgY);
        if (clouds) {
            DeformationPlan.applyTableBands(composer, bgY, fgScroll, hScrollTable,
                    SSZ1_BG_DEFORM, DEFORM_TABLE_START_INDEX, NEGATE_WORD);
        } else {
            // PlainDeformation: one background word for every line.
            composer.fillPackedScrollWords(0, VISIBLE_LINES, fgScroll,
                    negWord(state.backgroundCameraX()));
        }

        composer.copyPackedScrollWordsTo(horizScrollBuf);
        vscrollFactorBG = composer.getVscrollFactorBG();
        minScrollOffset = composer.getMinScrollOffset();
        maxScrollOffset = composer.getMaxScrollOffset();
        return clouds;
    }

    /**
     * {@code SSZ1_BackgroundInit} (sonic3k.asm:116431-116474) minus its object allocation, which
     * {@link com.openggf.game.sonic3k.events.Sonic3kSSZEvents} owns: {@code clr.w (Events_bg+$10)}
     * then the same cloud-band test the event routines use, entering either routine 0 with
     * {@code sub_579F0} or routine 8 with {@code sub_57A60}.
     */
    static void backgroundInit(SszZoneRuntimeState state, int cameraX, int cameraY) {
        state.setBackgroundFarFraming(0);
        if (inCloudBand(cameraY)) {
            state.setBackgroundRoutine(BG_CLOUDS);
        } else {
            state.setBackgroundRoutine(BG_PLAIN);
            plainParameters(state, cameraX, cameraY);
        }
    }

    /**
     * {@code SSZ1_BackgroundEvent}. Returns whether this frame renders the cloud bands
     * ({@code ApplyDeformation} with {@code SSZ1_BGDeformArray}) rather than
     * {@code PlainDeformation}.
     */
    private boolean backgroundEvent(SszZoneRuntimeState state, int cameraX, int cameraY) {
        switch (state.backgroundRoutine()) {
            case BG_PLAIN -> {
                // loc_578AA
                if (inCloudBand(cameraY)) {
                    state.setEventsBgWord(EV_SAVED_BG_X, state.backgroundCameraX() & 0xFFFF);
                    state.setEventsBgWord(EV_SAVED_BG_Y, state.backgroundCameraY() & 0xFFFF);
                    cloudParameters(state, cameraX, cameraY);
                    state.setBackgroundRoutine(BG_ENTERING_CLOUDS);
                    // loc_57946 falls into loc_5799A with Events_bg+$0C still set, so the frame
                    // that starts the redraw still renders the saved plain framing.
                    restoreSavedFraming(state);
                    return false;
                }
                plainParameters(state, cameraX, cameraY);
                return false;
            }
            case BG_ENTERING_CLOUDS -> {
                // loc_57942: Draw_PlaneVertBottomUp completes in one engine frame.
                cloudParameters(state, cameraX, cameraY);
                state.setEventsBgWord(EV_SAVED_BG_X, 0);
                state.setBackgroundRoutine(BG_CLOUDS);
                return true;
            }
            case BG_CLOUDS -> {
                // loc_57960
                if (!inCloudBand(cameraY)) {
                    plainParameters(state, cameraX, cameraY);
                    state.setBackgroundRoutine(BG_LEAVING_CLOUDS);
                    return false;
                }
                cloudParameters(state, cameraX, cameraY);
                return true;
            }
            case BG_LEAVING_CLOUDS -> {
                // loc_579D2: Draw_PlaneVertSingleBottomUp, then loc_578F0 either way.
                plainParameters(state, cameraX, cameraY);
                state.setBackgroundRoutine(BG_PLAIN);
                return false;
            }
            default -> throw new IllegalStateException(
                    "SSZ Events_routine_bg " + state.backgroundRoutine());
        }
    }

    /** {@code loc_5799A}: {@code Events_bg+$0C} non-zero restores the pre-redraw framing. */
    private static void restoreSavedFraming(SszZoneRuntimeState state) {
        state.setBackgroundCameraX(state.eventsBgWord(EV_SAVED_BG_X));
        state.setBackgroundCameraY(state.eventsBgWord(EV_SAVED_BG_Y));
    }

    /** {@code and.w (Screen_Y_wrap_value).w,d0} then the {@code $800}/{@code $F00} comparisons. */
    static boolean inCloudBand(int cameraY) {
        int wrapped = cameraY & SCREEN_Y_WRAP_MASK;
        return wrapped >= CLOUD_BAND_MIN_Y && wrapped < CLOUD_BAND_MAX_Y;
    }

    /**
     * {@code sub_579F0}. {@code Events_bg+$10} latches the framing; crossing
     * {@code Camera_X_pos $1800} in either direction flips the latch, re-runs the
     * subroutine and re-rounds {@code Camera_X_pos_BG_rounded}.
     */
    static void plainParameters(SszZoneRuntimeState state, int cameraX, int cameraY) {
        boolean far = state.backgroundFarFraming() != 0;
        boolean shouldBeFar = (cameraX & 0xFFFF) >= FAR_FRAMING_CAMERA_X;
        if (far != shouldBeFar) {
            state.setBackgroundFarFraming(shouldBeFar ? 0xFFFF : 0);
            plainParameters(state, cameraX, cameraY);
            state.setBackgroundCameraXRounded(state.backgroundCameraX() & 0xFFF0);
            return;
        }
        if (far) {
            // loc_57A4C
            state.setBackgroundCameraY(cameraY + FAR_Y_OFFSET);
            state.setBackgroundCameraX(cameraX);
        } else {
            // loc_57A12
            state.setBackgroundCameraY(cameraY + NEAR_Y_OFFSET + state.cloudOscillator());
            state.setBackgroundCameraX(cameraX + NEAR_X_OFFSET);
        }
    }

    /**
     * {@code sub_57A60}. {@code Camera_Y_pos_BG_copy} is half the wrapped camera Y measured from
     * {@code $800} plus {@code $A0}, with half the cloud oscillator folded in before the mask.
     * The thirty scroll words are a fixed fan built from two 16.16 rates — {@code Camera_X/64}
     * plus the drift accumulator for the topmost band, and {@code Camera_X/32} plus the
     * accumulator as the step between bands — so the accumulator's {@code $500} per frame drifts
     * each band at a multiple of its index.
     */
    void cloudParameters(SszZoneRuntimeState state, int cameraX, int cameraY) {
        int y = (short) (cameraY + (state.cloudOscillator() >> 1));
        y &= SCREEN_Y_WRAP_MASK;
        y = (short) (y - CLOUD_BAND_MIN_Y);
        state.setBackgroundCameraY((y >> 1) + 0xA0);

        int drift = state.cloudDrift();
        state.setCloudDrift(drift + CLOUD_DRIFT_PER_FRAME);

        int perThirtySecond = (((short) cameraX) << 16) >> 5;
        int step = perThirtySecond + drift;
        int value = (perThirtySecond >> 1) + drift;

        hScrollTable.clear();
        setWords(value, 0x00, 0x06, 0x0A, 0x14);
        value += step;
        setWords(value, 0x08, 0x0E);
        value += step;
        setWords(value, 0x04, 0x0C, 0x12, 0x16, 0x3A);
        value += step;
        setWords(value, 0x02, 0x10, 0x18, 0x38);
        value += step;
        setWords(value, 0x1A, 0x36);
        value += step;
        setWords(value, 0x1C, 0x34);
        value += step;
        setWords(value, 0x1E, 0x32);
        value += step;
        setWords(value, 0x20, 0x30);
        value += step;
        setWords(value, 0x22, 0x2E);
        value += 2 * step;
        setWords(value, 0x24, 0x2C);
        int halfStep = step >> 1;
        value += 2 * step + halfStep;
        setWords(value, 0x26, 0x2A);
        value += 2 * step + halfStep;
        setWords(value, 0x28);
        // HScroll_table is persistent native RAM. Re-rendering a restored frame
        // must use its words rather than the handler cache from a future frame.
        for (int i = 0; i < SCROLL_WORD_COUNT; i++) {
            state.setCloudScrollWord(i, (short) hScrollTable.get(i));
        }
    }

    /** {@code move.w d0,offset(a1)} with {@code a1 = HScroll_table+$004}. */
    private void setWords(int value, int... byteOffsets) {
        short word = (short) (value >> 16);
        for (int offset : byteOffsets) {
            hScrollTable.set(DEFORM_TABLE_START_INDEX + (offset >> 1), word);
        }
    }

    ScrollValueTable scrollWords() {
        return hScrollTable;
    }

    @Override
    public int getBgPeriodWidth() {
        // Cloud mode fills the whole 512-pixel plane from four chunks (loc_5799A's moveq #$20,d6)
        // and moves it only with the HScroll bands, so its period is the plane, not the fan width.
        // Act 1 draws Plane B as a nametable in both modes, so its period is the plane. Act 2's
        // layer is slice 9's and keeps the fan-derived period.
        return cloudsOnly != null || backgroundWindowActive() ? VDP_PLANE_WIDTH_PX : currentBgPeriodWidth;
    }

    /**
     * {@code loc_5786A}, {@code loc_57946} and {@code loc_5799A} each draw the cloud-mode plane
     * with a literal {@code move.w #$1C00,d1} — a fixed background-layout X, not a camera-derived
     * one. {@code sub_57A60} never writes {@code Camera_X_pos_BG_copy} at all, so that word is
     * stale throughout cloud mode and every pixel of horizontal motion comes from the
     * {@code HScroll_table} fan it builds instead.
     *
     * <p>{@code $1C00 >> 7} is background layout column 56, and {@code loc_5799A}'s
     * {@code moveq #$20,d6} is 32 cells — four 128-pixel chunks, exactly the 512-pixel plane
     * width. So the cloud band the player climbs past is layout columns 56-59, which is where the
     * ROM puts it: rows 3-7 of those four columns carry the cloud chunks and nothing else does.
     *
     * <p>Without this override the tilemap window stays at the camera-derived default, which over
     * this stretch is layout columns 0-22 — all the flat sky chunk — so the plane rendered as
     * empty blue for the whole ascent (s3k-known-bugs #41). During the entering redraw,
     * the whole-layout cache retains the outgoing plain source until its deformation
     * switches. Plain mode publishes {@code Camera_X_pos_BG_copy}, as consumed by
     * {@code Reset_TileOffsetPositionEff}.
     *
     * <p>This is the same mechanism {@code SwScrlMgz} state 8 uses, and the ICZ1 opening
     * ({@code d1 = $1880}) is the other zone that pins its plane this way.
     */
    @Override
    public int getBgCameraX() {
        if (cloudsOnly != null || cloudWindowActive()) {
            return CLOUD_WINDOW_LAYOUT_X;
        }
        // Plain mode is camera-derived on the cartridge, but the cache window still has to follow
        // the word rather than sit at layout X 0: sub_57A60 writes Camera_X_pos_BG_copy and
        // Reset_TileOffsetPositionEff refills Plane B from it. See s3k-known-bugs #41.
        SszZoneRuntimeState state = state();
        if (state == null || state.actIndex() != 0) {
            return Integer.MIN_VALUE;
        }
        return plainWindow(state, com.openggf.level.LevelFrameRuntimeAccess.onRunwayStrip(GameServices.levelOrNull()));
    }

    private static int plainWindow(SszZoneRuntimeState state, boolean departing) {
        int origin = state.backgroundCameraX() & 0xFFFF;
        // The run can travel beyond the last arena. Keep the final
        // sanctuary window rolling there instead of exposing the data
        // reserved for sub_57A60's cloud band (sonic3k.asm:116661-116683).
        return departing ? Math.min(origin, CLOUD_WINDOW_LAYOUT_X - VDP_PLANE_WIDTH_PX) : origin;
    }

    /**
     * Whether act 1's background plane is on the 512-pixel wrap model at all. True in both modes:
     * the cloud window pins the plane and plain mode moves it with the camera, but either way the
     * plane is a nametable and not a slice of a contiguous background.
     */
    public static boolean backgroundWindowActive() {
        SszZoneRuntimeState state = state();
        return state != null && state.actIndex() == 0;
    }

    /**
     * Whether the background plane is currently sourced from the fixed cloud window. Read by
     * {@link #getBgCameraX()} and by {@code Sonic3kZoneFeatureProvider.bgWrapsHorizontally()},
     * which has to agree with it for the window relocation to be applied at all.
     */
    public static boolean cloudWindowActive() {
        SszZoneRuntimeState state = state();
        if (state == null || state.actIndex() != 0) {
            return false;
        }
        // loc_5799A restores the outgoing plain framing while Events_bg+$0C
        // is set. The ROM gradually refills its retained nametable; our whole
        // layout cache must keep its outgoing window until deformation switches.
        // Moving it early pairs cloud-layout blank rows with plain vertical scroll.
        return state.backgroundUsesCloudBands();
    }

    private static int viewportWidth() {
        return GameServices.hasRuntime() && GameServices.cameraOrNull() != null
                ? GameServices.camera().getWidth() & 0xFFFF : 320;
    }

    private static SszZoneRuntimeState state() {
        if (!GameServices.hasRuntime()) {
            return null;
        }
        return S3kRuntimeStates.currentSsz(GameServices.zoneRuntimeRegistry()).orElse(null);
    }
}
