package com.openggf.game.sonic3k.scroll;

import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.runtime.LbzZoneRuntimeState;
import com.openggf.game.sonic3k.runtime.S3kRuntimeStates;
import com.openggf.level.scroll.AbstractZoneScrollHandler;
import com.openggf.level.scroll.compose.DeformationPlan;
import com.openggf.level.scroll.compose.ScrollEffectComposer;
import com.openggf.level.scroll.compose.ScrollValueTable;

import static com.openggf.level.scroll.M68KMath.negWord;

/**
 * Event-owned LBZ background continuation and completed scroll publication.
 * LBZ1BGE_Normal (sonic3k.asm:111252-111282), LBZ2_Deform
 * (sonic3k.asm:111632-111711) and LBZ2_DeathEggDeform
 * (sonic3k.asm:111898-111950) retain cloud/HScroll words and Death Egg latches.
 * This component runs once from the screen-event owner, never from live rendering.
 *
 * <p>Ports the normal LBZ1/LBZ2 background deformation paths from the S3K
 * disassembly. The late LBZ2 Death Egg launch path switches to the event-owned
 * Death Egg deformation table while the LBZ launch runtime state is active.
 */
public class LbzBackgroundEvents extends AbstractZoneScrollHandler implements com.openggf.level.scroll.ScrollProjectionSource {
    private boolean detachedPresentation;

    /** Fresh steady-state presentation; never consults or consumes live zone event state. */
    public static LbzBackgroundEvents detachedPresentation() {
        return detachedPresentation(null, null);
    }
    public static LbzBackgroundEvents detachedPresentation(byte[] waterline, byte[] waves) {
        var scroll = new LbzBackgroundEvents(waterline, waves);
        scroll.detachedPresentation = true;
        return scroll;
    }

    private static final int DEFAULT_BG_PERIOD_WIDTH = 512;
    private static final int VISIBLE_SCREEN_WIDTH_PX = 320;
    private static final int MAX_BG_PERIOD_WIDTH = 8192;

    static final int[] LBZ1_BG_DEFORM = {
            0xD0, 0x18, 8, 8, 0x7FFF
    };

    private static final int[] LBZ2_BG_DEFORM = {
            0xC0, 0x40, 0x38, 0x18, 0x28, 0x10, 0x10, 0x10, 0x18,
            0x40, 0x20, 0x10, 0x20, 0x70, 0x30, 0x80E0, 0x20, 0x7FFF
    };

    private static final int[] LBZ2_DEATH_EGG_BG_DEFORM = {
            0x38, 0x18, 0x28, 0x10, 0x10, 0x10, 0x18, 0x40,
            0x38, 0x18, 0x28, 0x10, 0x10, 0x10, 0x18, 0x40,
            0x20, 0x10, 0x20, 0x70, 0x60, 0x10, 0x805F, 0x7FFF
    };

    private static final int[] LBZ2_CLOUD_DEFORM_OFFSETS = {
            0x16, 0x0E, 0x0A, 0x14, 0x0C, 0x06, 0x18, 0x10, 0x12, 0x02, 0x08, 0x04, 0x00
    };

    private static final int[] LBZ2_BG_UNDERWATER_DEFORM_RANGE = {
            7, 1, 3, 1, 7
    };
    private static final int LBZ2_WATERLINE_UPPER_START_INDEX = 0x01E / 2;
    private static final int LBZ2_WATERLINE_ANCHOR_INDEX = 0x09E / 2;
    private static final int LBZ2_WATERLINE_LOWER_END_INDEX = 0x11E / 2;
    private static final int LBZ2_WATERLINE_LOOKUP_STRIDE = 0x40;

    private static final short[] LBZ_WATER_WAVE_ARRAY = {
            1, 1, 1, 0, 0, 0, -1, -1, -1, -1, -1, -1, 0, 0, 0, 1,
            1, 1, 1, 1, 1, 0, -1, -2, -2, -1, 0, 2, 2, 2, 2, 0,
            0, 0, -1, -1, -1, -1, -1, -1, 0, 0, 0, 1, 1, 1, 1, 1,
            1, 0, 0, 0, -1, -1, -1, -1, -1, -1, 0, 0, 0, 1, 1, 1
    };

    private static final DeformationPlan.ScrollValueTransform NEGATE_WORD = value -> negWord(value);

    private final ScrollEffectComposer composer;
    private final ScrollValueTable lbz1HScroll = ScrollValueTable.ofLength(9);
    private final ScrollValueTable lbz2HScroll = ScrollValueTable.ofLength(242);
    private final byte[] waterlineData;
    private final byte[] deathEggWaveData;
    /** Events_fg_3: one-shot $100 BG origin shift, distinct from Events_bg+$02. */
    private int deathEggYOffset;
    private DeathEggFrame lastDeathEggFrame;
    private short deathEggBgY;

    private LaunchProjectionInput lastLaunchProjectionInput;
    private boolean presentationLaunch;

    /** Inputs before the additive native launch compositor, not its already-waved output. */
    private record LaunchProjectionInput(DeathEggFrame input, int fgAccum, int bgAccum,
                                         int bgLaunchSpeed, int wrapLatch, short[] table) {
        LaunchProjectionInput { table = table.clone(); }
        @Override public short[] table() { return table.clone(); }
    }

    private record DeathEggFrame(int x, int y, int frame, int shake, int yOffset) { }
    private record RewindState(int cloudAccumulator, int cloudPublishedPhase,
                               int deathEggYOffset, DeathEggFrame lastDeathEggFrame,
                               short deathEggBgY, short[] table,
                               LaunchProjectionInput launchProjectionInput, boolean presentationLaunch) { }

    @Override
    public Object captureRewindState() {
        return new RewindState(cloudAccumulator, cloudPublishedPhase, deathEggYOffset, lastDeathEggFrame,
                deathEggBgY, lbz2HScroll.toArray(), lastLaunchProjectionInput, presentationLaunch);
    }

    @Override
    public void restoreRewindState(Object state) {
        if (state instanceof RewindState saved) {
            cloudAccumulator = saved.cloudAccumulator();
            cloudPublishedPhase = saved.cloudPublishedPhase();
            deathEggYOffset = saved.deathEggYOffset();
            lastDeathEggFrame = saved.lastDeathEggFrame();
            deathEggBgY = saved.deathEggBgY();
            lastLaunchProjectionInput = saved.launchProjectionInput();
            presentationLaunch = saved.presentationLaunch();
            for (int i = 0; i < lbz2HScroll.size(); i++) {
                lbz2HScroll.set(i, saved.table()[i]);
            }
        }
    }

    // Native HScroll_table+$1E2: read then add $E00 at every deformation
    // dispatch, independently of Level_frame_counter (sonic3k.asm:111803-111804,112045-112046).
    private int publicationAct;
    private int publicationSourceX;
    private int publicationSourceY;
    private int publicationLevelFrame;
    private int cloudAccumulator;
    private int cloudPublishedPhase;
    private int lastBgCameraX = Integer.MIN_VALUE;
    private int lastLbz2ScrollArtPhaseSource;
    private int screenShakeOffset;
    private int currentBgPeriodWidth = DEFAULT_BG_PERIOD_WIDTH;
    private short vscrollFactorFG;

    public LbzBackgroundEvents() {
        this(null);
    }

    public LbzBackgroundEvents(byte[] waterlineData) {
        this(waterlineData, null);
    }

    public LbzBackgroundEvents(byte[] waterlineData, byte[] deathEggWaveData) {
        this(waterlineData, deathEggWaveData, 224);
    }

    private LbzBackgroundEvents(byte[] waterlineData, byte[] deathEggWaveData, int lines) {
        this.waterlineData = waterlineData;
        this.deathEggWaveData = deathEggWaveData;
        composer = new ScrollEffectComposer(lines);
    }

    public void setScreenShakeOffset(int screenShakeOffset) {
        this.screenShakeOffset = screenShakeOffset;
    }

    @Override
    public void init(int actId, int cameraX, int cameraY) {
        // Fresh native background initialization clears the cloud longword.
        // Rebuilding a completed publication never calls this initializer.
        cloudAccumulator = cloudPublishedPhase = 0;
        deathEggYOffset = 0;
        lastDeathEggFrame = null;
        lastLaunchProjectionInput = null;
        presentationLaunch = false;
        deathEggBgY = 0;
        lbz2HScroll.clear();
    }

    private int advanceCloudAccumulator() {
        cloudPublishedPhase = cloudAccumulator;
        cloudAccumulator += 0xE00;
        return cloudPublishedPhase;
    }

    @Override
    public int getBgCameraX() {
        return lastBgCameraX;
    }

    @Override
    public int getShakeOffsetY() {
        return screenShakeOffset;
    }

    @Override
    public short getVscrollFactorFG() {
        return vscrollFactorFG;
    }

    short getLbz2HScrollWordForTest(int index) {
        return lbz2HScroll.get(index);
    }

    @Override
    public void update(int[] horizScrollBuf,
                       int cameraX,
                       int cameraY,
                       int frameCounter,
                       int actId) {
        publicationAct = actId;
        publicationSourceX = (short) cameraX;
        publicationSourceY = (short) cameraY;
        publicationLevelFrame = frameCounter;
        resetScrollTracking();
        composer.reset();
        LbzZoneRuntimeState runtimeState = currentRuntimeState();
        if (runtimeState != null) {
            screenShakeOffset = runtimeState.screenShakeOffset();
        }

        short fgScroll = negWord(cameraX);
        presentationLaunch = actId != 0 && runtimeState != null && runtimeState.isLaunchActive();
        if (actId == 0) {
            updateAct1(cameraX, cameraY, fgScroll);
        } else if (presentationLaunch) {
            // LBZ2BGE_Falling stops calling LBZ2_DeathEggDeform. Preserve the
            // nametable scroll words and cloud phase, including across rewind.
            DeathEggFrame input = lastDeathEggFrame;
            if (input == null || !runtimeState.isFinalFallActive()) {
                input = new DeathEggFrame(cameraX, cameraY, frameCounter, screenShakeOffset, deathEggYOffset);
                lastDeathEggFrame = input;
                lastLaunchProjectionInput = new LaunchProjectionInput(input, runtimeState.getFgAccum(),
                        runtimeState.getBgAccum(), runtimeState.getBgLaunchSpeed(),
                        runtimeState.getDeathEggDeformWrapLatch(), lbz2HScroll.toArray());
                updateAct2DeathEgg(input, negWord(input.x()), runtimeState);
            } else {
                composer.setVscrollFactorBG(deathEggBgY);
                composer.setVscrollFactorFG((short) cameraY);
                applyDeathEggBands(negWord(input.x()));
            }
            if (runtimeState.isFinalFallActive()) {
                composer.setVscrollFactorFG((short) cameraY);
            }
        } else {
            updateAct2(cameraX, cameraY, frameCounter, fgScroll, runtimeState);
        }

        if (screenShakeOffset != 0) {
            if (actId == 0) {
                composer.setVscrollFactorBG((short) (composer.getVscrollFactorBG() + screenShakeOffset));
            }
            composer.setVscrollFactorFG((short) (cameraY + screenShakeOffset));
        }
        // ROM LBZ2BGE_PlatformDetach: once the copied platform is exposed in
        // the VDP window, Events_bg+$16 is still added to Scroll A so the
        // uncovered Death Egg/top band detaches.
        int detachScroll = runtimeState != null ? runtimeState.getDetachScroll() : 0;
        if (detachScroll != 0) {
            short base = composer.getVscrollFactorFG() != 0
                    ? composer.getVscrollFactorFG()
                    : (short) cameraY;
            composer.setVscrollFactorFG((short) (base + detachScroll));
        }
        composer.copyPackedScrollWordsTo(horizScrollBuf);
        composer.copyPackedScrollWordsTo(publishedWords);
        currentBgPeriodWidth = computeBgPeriodWidth(horizScrollBuf);
        vscrollFactorBG = composer.getVscrollFactorBG();
        vscrollFactorFG = composer.getVscrollFactorFG();
        minScrollOffset = composer.getMinScrollOffset();
        maxScrollOffset = composer.getMaxScrollOffset();
    }

    private LbzZoneRuntimeState currentRuntimeState() {
        if (detachedPresentation || !GameServices.hasRuntime()) {
            return null;
        }
        return S3kRuntimeStates.currentLbz(GameServices.zoneRuntimeRegistry()).orElse(null);
    }

    @Override
    public int getBgPeriodWidth() {
        return currentBgPeriodWidth;
    }

    private void updateAct1(int cameraX, int cameraY, short fgScroll) {
        lbz1HScroll.clear();

        int bgY = asrSignedWord(cameraY, 4);
        composer.setVscrollFactorBG((short) bgY);

        int fineX = fixedFromWord(cameraX) >> 4;
        int halfFineX = fineX >> 1;
        int bgX = wordFromFixed(fineX);
        int firstBand = wordFromFixed(halfFineX);

        lastBgCameraX = (short) (bgX + 0x0A);
        lbz1HScroll.set(0, (short) (bgX + 0x0A));
        lbz1HScroll.set(4, (short) (bgX + 0x0A));

        int value = fineX + halfFineX + halfFineX;
        int step = halfFineX >> 2;
        for (int index = 5; index <= 8; index++) {
            lbz1HScroll.set(index, wordFromFixed(value));
            value += step;
        }

        lbz1HScroll.set(5, (short) (lbz1HScroll.get(5) + 4));
        lbz1HScroll.set(6, (short) (lbz1HScroll.get(6) - 2));
        lbz1HScroll.set(7, (short) (lbz1HScroll.get(7) + 7));

        DeformationPlan.applyTableBands(
                composer,
                composer.getVscrollFactorBG(),
                fgScroll,
                lbz1HScroll,
                LBZ1_BG_DEFORM,
                4,
                NEGATE_WORD);
    }

    private void updateAct2(int cameraX,
                            int cameraY,
                            int frameCounter,
                            short fgScroll,
                            LbzZoneRuntimeState runtimeState) {
        lbz2HScroll.clear();

        // LBZ2_Deform reads Camera_Y_pos_copy - Screen_shake_offset;
        // the producer input is the base copy before its foreground shake add.
        int relativeY = (short) (cameraY - 0x5F0);
        int bgYFixed = fixedFromWord(relativeY) >> 1;
        int step = bgYFixed >> 3;
        bgYFixed -= step;
        bgYFixed -= step >> 2;
        int bgYWithoutBase = wordFromFixed(bgYFixed);
        int equilibriumDelta = (short) (bgYWithoutBase - relativeY);
        composer.setVscrollFactorBG((short) (bgYWithoutBase + 0x2C0 + screenShakeOffset));

        int cameraXFixed = fixedFromWord(cameraX);
        buildWaterlineGradient(cameraXFixed, equilibriumDelta);
        buildUnderwaterBands(cameraXFixed, equilibriumDelta);
        buildCloudBands(cameraXFixed, frameCounter);
        buildLowerBackgroundBands(cameraXFixed, equilibriumDelta);
        applyWaterWaves(equilibriumDelta, frameCounter);
        publishLbz2DeformOutputs(runtimeState, equilibriumDelta, lastLbz2ScrollArtPhaseSource, lastBgCameraX);

        DeformationPlan.applyFlaggedTableBands(
                composer,
                composer.getVscrollFactorBG(),
                fgScroll,
                lbz2HScroll,
                LBZ2_BG_DEFORM,
                0,
                NEGATE_WORD);
    }

    private void updateAct2DeathEgg(DeathEggFrame input,
                                    short fgScroll,
                                    LbzZoneRuntimeState runtimeState) {
        int cameraX = input.x();
        int cameraY = input.y();
        int frameCounter = input.frame();
        int shake = input.shake();
        // ROM retains words not overwritten by this dispatch. In particular,
        // the underwater tail still receives additive waves after d2 becomes $7FFF.

        int adjustedCameraY = cameraY
                - (runtimeState.getFgAccum() >> 16)
                - (runtimeState.getBgAccum() >> 16);
        int relativeY = (short) (adjustedCameraY - 0x5F0);
        int bgYFixed = fixedFromWord(relativeY) >> 1;
        int step = bgYFixed >> 3;
        bgYFixed -= step;
        bgYFixed -= step >> 2;
        int bgYWithoutBase = wordFromFixed(bgYFixed);
        int equilibriumDelta = (short) (bgYWithoutBase - relativeY);
        int bgY = (short) (bgYWithoutBase + 0x2C0 - input.yOffset() + shake);
        // loc_5485C writes the latch for the NEXT deformation dispatch.
        if (input.yOffset() == 0 && bgY == 0x100) {
            deathEggYOffset = 0x100;
        }
        int latch = runtimeState.getDeathEggDeformWrapLatch();
        if (bgY < 0) {
            int wrap = 0;
            int wrapped = bgY;
            while (wrapped < 0) {
                wrap += 0x100;
                wrapped += 0x100;
            }
            if (wrap >= latch) {
                latch = wrap;
                runtimeState.setDeathEggDeformWrapLatch(latch);
            }
        }
        bgY = (short) (bgY + latch);
        if (latch != 0) {
            while (bgY >= 0x100) {
                bgY -= 0x100;
            }
        }
        deathEggBgY = (short) bgY;
        composer.setVscrollFactorBG(deathEggBgY);
        // ROM LBZ2BGE_PlatformDetach writes Camera_Y_pos_copy into
        // V_scroll_value before layering Events_bg+$16 on top.
        composer.setVscrollFactorFG((short) cameraY);

        // loc_5488A substitutes d2 before every band calculation.
        if (runtimeState.getBgLaunchSpeed() < 0 || equilibriumDelta < 0) {
            equilibriumDelta = 0x7FFF;
        }
        int cameraXFixed = fixedFromWord(cameraX);
        buildDeathEggUpperGradient(cameraXFixed);
        remapDeathEggWaterline(equilibriumDelta);
        buildDeathEggUnderwaterBands(cameraXFixed, equilibriumDelta);
        buildDeathEggCloudBands(cameraXFixed, frameCounter);
        buildDeathEggLowerBackgroundBands(cameraXFixed);
        applyDeathEggWaterWaves(equilibriumDelta, frameCounter);
        int waterlinePhase = equilibriumDelta;
        publishLbz2DeformOutputs(
                runtimeState,
                waterlinePhase,
                runtimeState.lbz2ScrollArtPhaseSource(),
                runtimeState.publishedBgCameraX());

        applyDeathEggBands(fgScroll);
    }

    private void applyDeathEggBands(short fgScroll) {
        DeformationPlan.applyFlaggedTableBands(
                composer,
                composer.getVscrollFactorBG(),
                fgScroll,
                lbz2HScroll,
                LBZ2_DEATH_EGG_BG_DEFORM,
                0,
                NEGATE_WORD);
    }

    private void buildDeathEggUpperGradient(int cameraXFixed) {
        int value = cameraXFixed;
        int step = cameraXFixed >> 6;
        step -= step >> 3;
        int index = 0x0AC / 2;
        for (int i = 0; i < 0x20 && index > 1; i++) {
            lbz2HScroll.set(--index, wordFromFixed(value));
            value -= step;
            lbz2HScroll.set(--index, wordFromFixed(value));
            value -= step;
        }
    }

    private void remapDeathEggWaterline(int equilibriumDelta) {
        if (waterlineData == null || equilibriumDelta <= 0 || equilibriumDelta >= 0x40) {
            return;
        }
        // loc_548F2/loc_548FA read and write the SAME table, in forward order.
        int lookup = (0x40 - equilibriumDelta) << 6;
        int origin = 0x02C / 2;
        for (int i = 0; i < equilibriumDelta; i++) {
            int source = origin + (waterlineData[lookup + i] & 0xFF);
            lbz2HScroll.set(origin + i, lbz2HScroll.get(source));
        }
    }

    private void buildDeathEggUnderwaterBands(int cameraXFixed, int equilibriumDelta) {
        int value = cameraXFixed >> 1;
        int step = value >> 3;
        lastBgCameraX = wordFromFixed(value);
        for (int i = 0; i < 7; i++) {
            value -= step;
        }

        int count = 0x60 - 1 - equilibriumDelta;
        if (count < 0) {
            return;
        }
        int index = 0x0EC / 2;
        short word = wordFromFixed(value);
        for (int i = 0; i <= count && index > 0; i++) {
            lbz2HScroll.set(--index, word);
        }
    }

    private void buildDeathEggCloudBands(int cameraXFixed, int frameCounter) {
        int value = cameraXFixed >> 6;
        int step = value;
        int cloudPhase = advanceCloudAccumulator();
        int baseIndex = 0x00C / 2;

        for (int offset : LBZ2_CLOUD_DEFORM_OFFSETS) {
            value += cloudPhase;
            int index = baseIndex + (offset / 2);
            if (index >= 0 && index < lbz2HScroll.size()) {
                lbz2HScroll.set(index, wordFromFixed(value));
            }
            value += step;
        }
        for (int i = 0; i < 8; i++) {
            lbz2HScroll.set(i, lbz2HScroll.get(8 + i));
        }
    }

    private void buildDeathEggLowerBackgroundBands(int cameraXFixed) {
        int value = cameraXFixed >> 4;
        int step = value >> 1;
        int index = 0x026 / 2;

        for (int i = 0; i < 3 && index < lbz2HScroll.size(); i++) {
            lbz2HScroll.set(index++, wordFromFixed(value));
            value += step;
        }
    }

    private void applyDeathEggWaterWaves(int equilibriumDelta, int frameCounter) {
        if (deathEggWaveData == null) {
            return;
        }
        // loc_549A0 uses unsigned word comparison after SUB/ADD. In particular
        // d2=$7FFF wraps the count and selects all 96 words, not an empty fill.
        int count = Math.min((0x5F - equilibriumDelta) & 0xFFFF, 0x5F);
        // ASR.W #1 / ANDI.W #$7E gives a BYTE offset (one phase per four ticks).
        int waveIndex = 96 + (((short) frameCounter >> 1) & 0x7E) / 2;
        int tableIndex = 0x0EC / 2;
        for (int i = 0; i <= count; i++) {
            int offset = --waveIndex * 2;
            int wave = (short) (((deathEggWaveData[offset] & 0xFF) << 8)
                    | (deathEggWaveData[offset + 1] & 0xFF));
            --tableIndex;
            lbz2HScroll.set(tableIndex, (short) (lbz2HScroll.get(tableIndex) + wave));
        }
    }

    private void buildWaterlineGradient(int cameraXFixed, int equilibriumDelta) {
        if (equilibriumDelta == 0) {
            return;
        }

        int value = cameraXFixed;
        int gradientStep = (cameraXFixed >> 6) - (cameraXFixed >> 9);
        if (equilibriumDelta <= -0x40) {
            fillForwardGradient(LBZ2_WATERLINE_UPPER_START_INDEX, value, gradientStep, LBZ2_WATERLINE_LOOKUP_STRIDE);
            return;
        }

        fillBackwardGradient(LBZ2_WATERLINE_LOWER_END_INDEX, value, gradientStep, LBZ2_WATERLINE_LOOKUP_STRIDE);
        if (equilibriumDelta >= 0x40) {
            return;
        }
        applyLbz2WaterlineLookup(equilibriumDelta);
    }

    private void applyLbz2WaterlineLookup(int equilibriumDelta) {
        if (waterlineData == null) {
            return;
        }
        if (equilibriumDelta > 0) {
            int dataOffset = (LBZ2_WATERLINE_LOOKUP_STRIDE - equilibriumDelta) * LBZ2_WATERLINE_LOOKUP_STRIDE;
            for (int i = 0; i < equilibriumDelta; i++) {
                int lookupIndex = dataOffset + i;
                if (lookupIndex >= waterlineData.length) {
                    break;
                }
                int readIndex = LBZ2_WATERLINE_ANCHOR_INDEX + (waterlineData[lookupIndex] & 0xFF);
                int writeIndex = LBZ2_WATERLINE_ANCHOR_INDEX + i;
                copyWaterlineLookupWord(readIndex, writeIndex);
            }
            return;
        }

        int count = -equilibriumDelta;
        int dataOffset = (equilibriumDelta + LBZ2_WATERLINE_LOOKUP_STRIDE) * LBZ2_WATERLINE_LOOKUP_STRIDE;
        for (int i = 0; i < count; i++) {
            int lookupIndex = dataOffset + i;
            if (lookupIndex >= waterlineData.length) {
                break;
            }
            int readIndex = LBZ2_WATERLINE_ANCHOR_INDEX + (waterlineData[lookupIndex] & 0xFF);
            int writeIndex = LBZ2_WATERLINE_ANCHOR_INDEX - 1 - i;
            copyWaterlineLookupWord(readIndex, writeIndex);
        }
    }

    private void copyWaterlineLookupWord(int readIndex, int writeIndex) {
        if (readIndex < 0 || readIndex >= lbz2HScroll.size()
                || writeIndex < 0 || writeIndex >= lbz2HScroll.size()) {
            return;
        }
        lbz2HScroll.set(writeIndex, lbz2HScroll.get(readIndex));
    }

    private void fillForwardGradient(int startIndex, int value, int step, int count) {
        int index = startIndex;
        for (int i = 0; i < count && index < lbz2HScroll.size(); i++) {
            lbz2HScroll.set(index++, wordFromFixed(value));
            value -= step;
        }
    }

    private void fillBackwardGradient(int endExclusive, int value, int step, int count) {
        int index = endExclusive;
        for (int i = 0; i < count && index > 0; i++) {
            lbz2HScroll.set(--index, wordFromFixed(value));
            value -= step;
        }
    }

    /** The phase that AnimateTiles_LBZ2 takes from {@link #buildUnderwaterBands}, for a level without the act's runtime state. */
    public static int tilePhase(int cameraX) {
        int value = fixedFromWord(cameraX) >> 1;
        return (wordFromFixed(value - (value >> 3)) - wordFromFixed(value)) & 0x0F;
    }

    private void buildUnderwaterBands(int cameraXFixed, int equilibriumDelta) {
        int value = cameraXFixed >> 1;
        int step = value >> 3;
        lastBgCameraX = wordFromFixed(value);

        int index = 241;
        lbz2HScroll.set(--index, wordFromFixed(value));
        value -= step;
        lastLbz2ScrollArtPhaseSource = wordFromFixed(value) & 0xFFFF;
        lbz2HScroll.set(--index, wordFromFixed(value));

        value -= step;
        for (int range : LBZ2_BG_UNDERWATER_DEFORM_RANGE) {
            value -= step;
            short word = wordFromFixed(value);
            for (int i = 0; i <= range && index > 0; i++) {
                for (int copy = 0; copy < 4 && index > 0; copy++) {
                    lbz2HScroll.set(--index, word);
                }
            }
        }

        int fillCount = 0x3F;
        if (equilibriumDelta >= 0) {
            fillCount -= equilibriumDelta;
            if (fillCount < 0) {
                return;
            }
        }
        short word = wordFromFixed(value);
        for (int i = 0; i <= fillCount && index > 0; i++) {
            lbz2HScroll.set(--index, word);
        }
    }

    private void buildCloudBands(int cameraXFixed, int frameCounter) {
        int value = cameraXFixed >> 6;
        int step = value;
        int cloudPhase = advanceCloudAccumulator();

        for (int offset : LBZ2_CLOUD_DEFORM_OFFSETS) {
            value += cloudPhase;
            lbz2HScroll.set(offset / 2, wordFromFixed(value));
            value += step;
        }
    }

    private void buildLowerBackgroundBands(int cameraXFixed, int equilibriumDelta) {
        int value = cameraXFixed >> 4;
        int step = value >> 1;
        int index = 0x1A / 2;

        lbz2HScroll.set(index++, wordFromFixed(value));
        value += step;
        lbz2HScroll.set(index++, wordFromFixed(value));

        int count;
        if (equilibriumDelta < 0) {
            count = 0x40 - 1 + equilibriumDelta;
            if (count < 0) {
                return;
            }
            if (count >= 0x30) {
                count -= 0x30;
                fillCountedPairs(index, value, 0x18 - 1);
                value += step;
                index += 0x18 * 2;
            }
        } else {
            count = 0x10 - 1;
            fillCountedPairs(index, value, 0x18 - 1);
            value += step;
            index += 0x18 * 2;
        }

        short word = wordFromFixed(value);
        for (int i = 0; i <= count && index < lbz2HScroll.size(); i++) {
            lbz2HScroll.set(index++, word);
        }
    }

    private void fillCountedPairs(int startIndex, int fixedValue, int dbfCount) {
        int index = startIndex;
        short word = wordFromFixed(fixedValue);
        for (int i = 0; i <= dbfCount && index + 1 < lbz2HScroll.size(); i++) {
            lbz2HScroll.set(index++, word);
            lbz2HScroll.set(index++, word);
        }
    }

    private void applyWaterWaves(int equilibriumDelta, int frameCounter) {
        int count = 0x3F - equilibriumDelta;
        if (count < 0) {
            return;
        }
        count += 0x60;
        if (count >= 0xE0) {
            count = 0xE0 - 1;
        }

        int waveIndex = (frameCounter >> 1) & 0x3F;
        int tableIndex = 0x1DE / 2;
        for (int i = 0; i <= count && tableIndex > 0; i++) {
            waveIndex = (waveIndex - 1) & 0x3F;
            tableIndex--;
            lbz2HScroll.set(tableIndex, (short) (lbz2HScroll.get(tableIndex) + LBZ_WATER_WAVE_ARRAY[waveIndex]));
        }
    }

    private static void publishLbz2DeformOutputs(LbzZoneRuntimeState runtimeState,
                                                 int waterlinePhase,
                                                 int scrollArtPhaseSource,
                                                 int bgCameraX) {
        if (runtimeState != null) {
            runtimeState.publishLbz2DeformOutputs(waterlinePhase, scrollArtPhaseSource, bgCameraX);
        }
    }

    private static int fixedFromWord(int value) {
        return ((short) value) << 16;
    }

    private static short wordFromFixed(int fixed) {
        return (short) (fixed >> 16);
    }

    private static int asrSignedWord(int value, int shift) {
        return ((short) value) >> shift;
    }

    private static int computeBgPeriodWidth(int[] packedHScroll) {
        return computeBgPeriodWidth(packedHScroll, VISIBLE_SCREEN_WIDTH_PX);
    }

    private static int computeBgPeriodWidth(int[] packedHScroll, int viewportWidth) {
        int minBgScroll = Integer.MAX_VALUE;
        int maxBgScroll = Integer.MIN_VALUE;
        for (int packed : packedHScroll) {
            int bgScroll = (short) packed;
            if (bgScroll < minBgScroll) {
                minBgScroll = bgScroll;
            }
            if (bgScroll > maxBgScroll) {
                maxBgScroll = bgScroll;
            }
        }
        if (minBgScroll == Integer.MAX_VALUE) {
            return DEFAULT_BG_PERIOD_WIDTH;
        }

        int requiredWidth = viewportWidth + (maxBgScroll - minBgScroll);
        int width = DEFAULT_BG_PERIOD_WIDTH;
        while (width < requiredWidth && width < MAX_BG_PERIOD_WIDTH) {
            width <<= 1;
        }
        return Math.min(width, MAX_BG_PERIOD_WIDTH);
    }

    @Override
    public com.openggf.level.scroll.ScrollProjectionPhase captureProjection(
            com.openggf.level.scroll.ScrollProjectionContext context) {
        boolean launch = presentationLaunch;
        LaunchProjectionInput dispatch = lastLaunchProjectionInput;
        if (launch && dispatch == null) throw new IllegalStateException("LBZ launch has no captured native dispatch");
        byte[] waterline = waterlineData == null ? null : waterlineData.clone();
        byte[] waves = deathEggWaveData == null ? null : deathEggWaveData.clone();
        int cloudPhase = cloudPublishedPhase;
        int pictureAct = publicationAct;
        int sourceX = publicationSourceX, sourceY = publicationSourceY, nativeFrame = publicationLevelFrame;
        int shake = screenShakeOffset;
        return view -> {
            var scratch = new LbzBackgroundEvents(waterline, waves, view.height());
            scratch.detachedPresentation = true;
            scratch.cloudAccumulator = cloudPhase;
            scratch.cloudPublishedPhase = cloudPhase;
            scratch.screenShakeOffset = shake;
            if (pictureAct == 0) {
                scratch.updateAct1(sourceX + view.cameraX() - context.cameraX(),
                        sourceY + view.cameraY() - context.cameraY(), negWord(view.cameraX()));
                if (shake != 0) scratch.composer.setVscrollFactorBG((short) (scratch.composer.getVscrollFactorBG() + shake));
            } else if (!launch) {
                scratch.updateAct2(sourceX + view.cameraX() - context.cameraX(),
                        sourceY + view.cameraY() - context.cameraY(), nativeFrame, negWord(view.cameraX()), null);
            } else {
                short[] previous = dispatch.table();
                for (int i = 0; i < previous.length; i++) scratch.lbz2HScroll.set(i, previous[i]);
                var input = dispatch.input();
                int dx = view.cameraX() - context.cameraX(), dy = view.cameraY() - context.cameraY();
                var directed = new DeathEggFrame(input.x() + dx, input.y() + dy, input.frame(), input.shake(), input.yOffset());
                // This private numeric owner receives only local compositor writes.
                // It has no service references and never ticks gameplay/event routines.
                var local = new LbzZoneRuntimeState(context.act(), com.openggf.game.PlayerCharacter.SONIC_ALONE);
                local.setFgAccum(dispatch.fgAccum());
                local.setBgAccum(dispatch.bgAccum());
                local.setBgLaunchSpeed(dispatch.bgLaunchSpeed());
                local.setDeathEggDeformWrapLatch(dispatch.wrapLatch());
                scratch.updateAct2DeathEgg(directed, negWord(directed.x()), local);
            }
            int[] words = scratch.composer.packedScrollWords();
            return new com.openggf.level.scroll.ScrollProjection(words, null, null, null,
                    (short) (context.nativeOutput().foregroundY() + view.cameraY() - context.cameraY()),
                    scratch.composer.getVscrollFactorBG(), scratch.lastBgCameraX,
                    computeBgPeriodWidth(words, view.width()), context.nativeOutput().shakeX(),
                    context.nativeOutput().shakeY(), context.nativeOutput().tilemapMode());
        };
    }

    private final int[] publishedWords = new int[224];
    public void publish(int x, int y, int frame, int act) { update(publishedWords, x, y, frame, act); }
    /** loc_5432E retains LBZ1 deformation and the cloud longword across Load_Level. */
    public void beginSeamlessAct2(int foregroundX) {
        deathEggYOffset = 0; deathEggBgY = 0;
        lastDeathEggFrame = null; lastLaunchProjectionInput = null; presentationLaunch = false;
        holdTransitionForeground(foregroundX, vscrollFactorFG);
    }

    /** loc_5432E (sonic3k.asm:111330-111334): ApplyDeformation without another LBZ1_Deform. */
    public void holdTransitionForeground(int foregroundX, int foregroundY) {
        vscrollFactorFG = (short) foregroundY;
        resetScrollTracking();
        int fg = negWord(foregroundX) & 0xFFFF;
        for (int i = 0; i < publishedWords.length; i++) {
            publishedWords[i] = (fg << 16) | (publishedWords[i] & 0xFFFF);
            trackOffsetFromPacked(publishedWords[i]);
        }
        currentBgPeriodWidth = computeBgPeriodWidth(publishedWords);
    }

    public void copyPublishedWords(int[] destination) {
        System.arraycopy(publishedWords, 0, destination, 0, Math.min(destination.length, publishedWords.length));
    }

    /** Same-build native continuation; includes retained HScroll words and the completed picture. */
    public byte[] capturePublication() {
        var b = java.nio.ByteBuffer.allocate(4096);
        b.putInt(cloudAccumulator).putInt(cloudPublishedPhase).putInt(deathEggYOffset).putInt(publicationAct)
                .putInt(publicationSourceX).putInt(publicationSourceY).putInt(publicationLevelFrame);
        putFrame(b, lastDeathEggFrame);
        b.putShort(deathEggBgY);
        for (short word : lbz2HScroll.toArray()) b.putShort(word);
        b.putInt(lastLaunchProjectionInput == null ? 0 : 1);
        if (lastLaunchProjectionInput != null) {
            var input = lastLaunchProjectionInput;
            putFrame(b, input.input());
            b.putInt(input.fgAccum()).putInt(input.bgAccum()).putInt(input.bgLaunchSpeed()).putInt(input.wrapLatch());
            for (short word : input.table()) b.putShort(word);
        }
        b.putInt(presentationLaunch ? 1 : 0).putInt(lastBgCameraX).putInt(lastLbz2ScrollArtPhaseSource);
        b.putInt(screenShakeOffset).putInt(currentBgPeriodWidth).putShort(vscrollFactorFG).putShort(vscrollFactorBG);
        b.putInt(minScrollOffset).putInt(maxScrollOffset);
        for (int word : publishedWords) b.putInt(word);
        return java.util.Arrays.copyOf(b.array(), b.position());
    }
    private static void putFrame(java.nio.ByteBuffer b, DeathEggFrame f) {
        b.putInt(f == null ? 0 : 1);
        if (f != null) b.putInt(f.x()).putInt(f.y()).putInt(f.frame()).putInt(f.shake()).putInt(f.yOffset());
    }
    private static boolean readBoolean(java.nio.ByteBuffer b) {
        int value = b.getInt();
        if (value != 0 && value != 1) throw new IllegalArgumentException("Invalid LBZ boolean");
        return value == 1;
    }
    private static DeathEggFrame readFrame(java.nio.ByteBuffer b) {
        return readBoolean(b) ? new DeathEggFrame(b.getInt(), b.getInt(), b.getInt(), b.getInt(), b.getInt()) : null;
    }
    public void restorePublication(byte[] bytes) {
        // Decode into a private probe before touching the live continuation.
        var p = new LbzBackgroundEvents(waterlineData, deathEggWaveData);
        var b = java.nio.ByteBuffer.wrap(bytes);
        p.cloudAccumulator = b.getInt(); p.cloudPublishedPhase = b.getInt(); p.deathEggYOffset = b.getInt(); p.publicationAct = b.getInt();
        p.publicationSourceX = b.getInt(); p.publicationSourceY = b.getInt(); p.publicationLevelFrame = b.getInt();
        p.lastDeathEggFrame = readFrame(b); p.deathEggBgY = b.getShort();
        for (int i = 0; i < p.lbz2HScroll.size(); i++) p.lbz2HScroll.set(i, b.getShort());
        if (readBoolean(b)) {
            var frame = readFrame(b);
            if (frame == null) throw new IllegalArgumentException("Missing LBZ launch frame");
            int fg = b.getInt(), bg = b.getInt(), speed = b.getInt(), latch = b.getInt();
            short[] table = new short[242];
            for (int i = 0; i < table.length; i++) table[i] = b.getShort();
            p.lastLaunchProjectionInput = new LaunchProjectionInput(frame, fg, bg, speed, latch, table);
        }
        p.presentationLaunch = readBoolean(b); p.lastBgCameraX = b.getInt(); p.lastLbz2ScrollArtPhaseSource = b.getInt();
        p.screenShakeOffset = b.getInt(); p.currentBgPeriodWidth = b.getInt();
        p.vscrollFactorFG = b.getShort(); p.vscrollFactorBG = b.getShort();
        p.minScrollOffset = b.getInt(); p.maxScrollOffset = b.getInt();
        for (int i = 0; i < p.publishedWords.length; i++) p.publishedWords[i] = b.getInt();
        if (b.hasRemaining() || p.publicationSourceX != (short) p.publicationSourceX
                || p.publicationSourceY != (short) p.publicationSourceY || p.publicationAct < 0 || p.publicationAct > 1 || (p.deathEggYOffset != 0 && p.deathEggYOffset != 0x100)
                || p.screenShakeOffset != (short) p.screenShakeOffset
                || p.currentBgPeriodWidth < 512 || p.currentBgPeriodWidth > 8192
                || (p.presentationLaunch && p.lastLaunchProjectionInput == null))
            throw new IllegalArgumentException("Invalid LBZ background publication");
        restoreRewindState(p.captureRewindState());
        publicationAct = p.publicationAct;
        publicationSourceX = p.publicationSourceX; publicationSourceY = p.publicationSourceY;
        publicationLevelFrame = p.publicationLevelFrame;
        lastBgCameraX = p.lastBgCameraX; lastLbz2ScrollArtPhaseSource = p.lastLbz2ScrollArtPhaseSource;
        screenShakeOffset = p.screenShakeOffset; currentBgPeriodWidth = p.currentBgPeriodWidth;
        vscrollFactorFG = p.vscrollFactorFG; vscrollFactorBG = p.vscrollFactorBG;
        minScrollOffset = p.minScrollOffset; maxScrollOffset = p.maxScrollOffset;
        System.arraycopy(p.publishedWords, 0, publishedWords, 0, publishedWords.length);
    }

}
