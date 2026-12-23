package com.openggf.game.sonic2.scroll;

import com.openggf.level.LevelConstants;
import com.openggf.level.scroll.AbstractZoneScrollHandler;
import com.openggf.level.scroll.ScrollOutputRebuilder;
import com.openggf.level.scroll.ScrollProjectionContext;
import com.openggf.level.scroll.ScrollProjectionPhase;
import com.openggf.level.scroll.ScrollProjectionSource;
import com.openggf.level.scroll.M68KMath;
import com.openggf.level.scroll.compose.ScrollEffectComposer;

import java.util.function.IntUnaryOperator;

/**
 * ROM-accurate implementation of SwScrl_CPZ (Chemical Plant Zone scroll
 * routine).
 * Reference: s2.asm SwScrl_CPZ at ROM $D27C
 *
 * CPZ uses a two-layer parallax with an underwater split:
 * - BG1 (upper region): X scrolls at 1/8 camera, Y scrolls at 1/4 camera
 * - BG2 (lower "underwater" region): X scrolls at 1/2 camera, Y same as BG1
 *
 * The screen is processed in 16-line blocks (14 blocks for 224 lines).
 *
 * fixBugs (s2.asm:27 `fixBugs = 0`, blocks at s2.asm:17329-17339 and 17349-17370):
 * the shipped (fixBugs=0) branch loops `screen_height/block_height + 1` blocks so a
 * partially-offscreen top block still leaves a full block for the bottom, which writes
 * up to 16 longwords past the 224 visible entries of Horiz_Scroll_Buf. Those extra
 * longwords land in the reserved `ds.l 16` slack that the HorizontalScrollBuffer struct
 * declares for exactly this overrun (s2.constants.asm:1191-1195), so nothing else in
 * RAM is touched and no visible line reads them. The engine therefore fills exactly
 * VISIBLE_LINES and stops: behaviourally identical to the shipped branch, not an
 * implementation of the fixBugs=1 branch (which instead splits the run into a
 * remainder pass so no overrun occurs at all). The same pair of conditionals guards
 * the unused SwScrl_HPZ_Continued at s2.asm:17944-17984.
 *
 * Each block uses either BG1 or BG2 based on lineBlockIndex comparison:
 * - lineBlockIndex < 18: Use BG1 X (slow)
 * - lineBlockIndex > 18: Use BG2 X (fast)
 * - lineBlockIndex == 18: Seam block with ripple effect
 *
 * Key ROM data loaded:
 * - SwScrl_RippleData at $C682 (66 bytes): Signed offsets for wavy seam
 * - CPZ_CameraSections at $DDD0 (65 bytes): Camera selection map per block row
 *
 * Fixed-point camera model (16.16 format):
 * - bg1X_16_16 += (cameraXDiff_subpx << 5) -> effective 1/8 ratio
 * - bg2X_16_16 += (cameraXDiff_subpx << 7) -> effective 1/2 ratio
 * - bgY_16_16 += (cameraYDiff_subpx << 6) -> effective 1/4 ratio
 *
 * The ripple steps on every eighth V-int that runs deformation.
 */
public class SwScrlCpz extends AbstractZoneScrollHandler implements ScrollProjectionSource, ScrollOutputRebuilder {

    // Level_CPZ1 and Level_CPZ2 (s2.asm:90415-90417) repeat six layout
    // columns per populated background row, including the boss preview.
    public static final int BACKGROUND_PERIOD = 6 * LevelConstants.BLOCK_WIDTH;
    private static final int LINES_PER_BLOCK = 16;
    private static final int SEAM_BLOCK_INDEX = 18; // The water boundary block

    private final ParallaxTables tables;
    private final IntUnaryOperator vIntClock;
    private int lastVInt = -1;

    // 16.16 fixed-point background camera accumulators
    // These track the cumulative BG position across frames
    private int bg1X_16_16; // BG1 X position (upper region, 1/8 speed)
    private int bg2X_16_16; // BG2 X position (lower region, 1/2 speed)
    private int bgY_16_16; // BG Y position (shared, 1/4 speed)

    // Previous camera positions for diff calculation
    private int lastCameraX;
    private int lastCameraY;
    private boolean initialized;

    // TempArray_LayerDef counts executed deformations at qualifying services.
    private int ripplePhase;

    private final ScrollEffectComposer composer = new ScrollEffectComposer();

    public SwScrlCpz(ParallaxTables tables) {
        this(tables, IntUnaryOperator.identity());
    }

    SwScrlCpz(ParallaxTables tables, IntUnaryOperator vIntClock) {
        this.tables = tables;
        this.vIntClock = vIntClock;
    }

    @Override
    public int getBgPeriodWidth() {
        // Draw_BG3_CPZ (s2.asm:19129-19166) replaces columns separately for both
        // cameras. The 512px plane is a window into the longer layout.
        return BACKGROUND_PERIOD;
    }

    /**
     * Initialize CPZ background cameras.
     * Matches InitCam_CPZ at ROM $C372:
     * - Camera_BG_Y_pos = Camera_Y_pos >> 2
     * - Camera_BG2_X_pos = Camera_X_pos >> 1
     * - Camera_BG_X_pos = Camera_BG2_X_pos >> 2 (one eighth of camera X)
     *
     * Note: The implementation uses 16.16 fixed point for subpixel accuracy.
     */
    public void init(int cameraX, int cameraY) {
        // Convert to 16.16 fixed point
        // BG1 X: 1/8 of camera X
        bg1X_16_16 = (cameraX >> 3) << 16;
        // BG2 X: 1/2 of camera X
        bg2X_16_16 = (cameraX >> 1) << 16;
        // BG Y: 1/4 of camera Y
        bgY_16_16 = (cameraY >> 2) << 16;

        lastCameraX = cameraX;
        lastCameraY = cameraY;
        initialized = true;

        ripplePhase = 0;
        lastVInt = -1;
    }

    @Override
    public void update(int[] horizScrollBuf,
            int cameraX,
            int cameraY,
            int frameCounter,
            int actId) {

        if (!initialized) {
            init(cameraX, cameraY);
        }

        // ==================== Step 1: Calculate Camera Diffs ====================
        // Diffs in subpixels (1/256 pixel units, which is camera diff << 8)
        int cameraXDiff = cameraX - lastCameraX;
        int cameraYDiff = cameraY - lastCameraY;

        // Convert to 1/256 pixel units (8.8 fixed point as subpixels)
        int cameraXDiff_subpx = cameraXDiff << 8;
        int cameraYDiff_subpx = cameraYDiff << 8;

        lastCameraX = cameraX;
        lastCameraY = cameraY;

        // ==================== Step 2: Update BG Cameras (16.16 Fixed Point)
        // ====================
        // These shift values produce the correct parallax ratios:
        // bg1X: << 5 means += diff / 8 (since diff is already in 1/256, result
        // accumulates at 1/8 rate)
        // bg2X: << 7 means += diff / 2
        // bgY: << 6 means += diff / 4
        //
        // Derivation:
        // cameraXDiff_subpx is (cameraXDiff << 8)
        // bg1X_16_16 += (cameraXDiff_subpx << 5) = (cameraXDiff << 13)
        // After extracting integer: bg1X_16_16 >> 16 = cameraXDiff / 8
        bg1X_16_16 += (cameraXDiff_subpx << 5);
        bg2X_16_16 += (cameraXDiff_subpx << 7);
        bgY_16_16 += (cameraYDiff_subpx << 6);
        // Note: BG2 Y is same as BG1 Y (bgY_16_16), no separate tracking needed

        // SwScrl_CPZ (s2.asm:17311-17316) only decrements on an executed
        // deformation at Vint_runcount mod 8 == 0. Paused waits can skip that
        // service, and a refresh or a second draw must not count it twice.
        int vInt = vIntClock.applyAsInt(frameCounter);
        if (vInt != lastVInt && (vInt & 7) == 0) ripplePhase = (short) (ripplePhase - 1);
        lastVInt = vInt;
        rebuildOutput(horizScrollBuf, cameraX, cameraY, frameCounter, actId);
    }

    @Override
    public void rebuildOutput(int[] horizScrollBuf, int cameraX, int cameraY, int frameCounter, int actId) {
        resetScrollTracking();
        composer.reset();
        int x1 = initialized ? bg1X_16_16 : (cameraX >> 3) << 16;
        int x2 = initialized ? bg2X_16_16 : (cameraX >> 1) << 16;
        int y = initialized ? bgY_16_16 : (cameraY >> 2) << 16;
        compose(composer, cameraX, x1, x2, y, ripplePhase,
                tables == null ? null : tables::getRippleSigned);

        composer.copyPackedScrollWordsTo(horizScrollBuf);
        vscrollFactorBG = composer.getVscrollFactorBG();
        minScrollOffset = composer.getMinScrollOffset();
        maxScrollOffset = composer.getMaxScrollOffset();
    }

    /**
     * Reset state for zone change.
     */
    public void reset() {
        initialized = false;
        bg1X_16_16 = 0;
        bg2X_16_16 = 0;
        bgY_16_16 = 0;
        lastCameraX = 0;
        lastCameraY = 0;
        ripplePhase = 0;
        lastVInt = -1;
    }

    private record State(boolean initialized, int x1, int x2, int y, int cameraX, int cameraY,
                         int ripple, int lastVInt) { }

    @Override
    public Object captureRewindState() {
        return new State(initialized, bg1X_16_16, bg2X_16_16, bgY_16_16,
                lastCameraX, lastCameraY, ripplePhase, lastVInt);
    }

    @Override
    public void restoreRewindState(Object state) {
        if (state instanceof State s) {
            initialized = s.initialized;
            bg1X_16_16 = s.x1;
            bg2X_16_16 = s.x2;
            bgY_16_16 = s.y;
            lastCameraX = s.cameraX;
            lastCameraY = s.cameraY;
            ripplePhase = s.ripple;
            lastVInt = s.lastVInt;
        }
    }

    /**
     * Get BG1 X position in pixels for testing.
     */
    public int getBg1Xpx() {
        return bg1X_16_16 >> 16;
    }

    /**
     * Get BG2 X position in pixels for testing.
     */
    public int getBg2Xpx() {
        return bg2X_16_16 >> 16;
    }

    /**
     * Get BG Y position in pixels for testing.
     */
    public int getBgYpx() {
        return bgY_16_16 >> 16;
    }

    /**
     * Get current ripple phase for testing.
     */
    public int getRipplePhase() {
        return ripplePhase;
    }

    private static void compose(ScrollEffectComposer composer, int cameraX, int bg1X_16_16,
                                int bg2X_16_16, int bgY_16_16, int ripplePhase,
                                IntUnaryOperator rippleReader) {
        // ==================== Step 4: Extract Integer Pixel Values
        // ====================
        int bg1Xpx = bg1X_16_16 >> 16;
        int bg2Xpx = bg2X_16_16 >> 16;
        int bgYpx = bgY_16_16 >> 16;

        // Set vscrollFactorBG for external use (renderer vertical scroll)
        composer.setVscrollFactorBG((short) bgYpx);

        // ==================== Step 5: Calculate Block Position ====================
        // Position within the current 16-pixel block (0-15)
        int lineInBlock = bgYpx & 0xF;
        // How many lines remain in this block before moving to the next
        int remainingInBlock = LINES_PER_BLOCK - lineInBlock;
        // Current block index (unwrapped to support deep levels)
        int currentBlockIdx = (bgYpx >> 4);

        // ==================== Step 6: Build Per-Scanline Scroll Buffer
        // ====================
        // FG scroll is constant for all lines
        short fgScroll = M68KMath.negWord(cameraX);

        int screenLine = 0;

        while (screenLine < composer.visibleLineCount()) {
            // Use current block index directly for logic
            int blockIdx = currentBlockIdx;

            // How many lines to fill for this block (limited by screen end)
            int linesToFill = Math.min(remainingInBlock, composer.visibleLineCount() - screenLine);

            // Determine BG X scroll for this block
            short bgScroll;

            if (blockIdx < SEAM_BLOCK_INDEX) {
                // Above seam: use BG1 (slow scroll)
                bgScroll = M68KMath.negWord(bg1Xpx);
                composer.fillPackedScrollWords(screenLine, linesToFill, fgScroll, bgScroll);
                screenLine += linesToFill;
            } else if (blockIdx > SEAM_BLOCK_INDEX) {
                // Below seam: use BG2 (fast scroll)
                bgScroll = M68KMath.negWord(bg2Xpx);
                composer.fillPackedScrollWords(screenLine, linesToFill, fgScroll, bgScroll);
                screenLine += linesToFill;
            } else {
                // SwScrl_CPZ.doPartialSpecialLineBlock and .doLine
                // (s2.asm:17395-17420) shorten a clipped first block but still
                // start at the phase byte. Add its signed value to -BG1 X.
                int rippleStart = ripplePhase & 0x1F;
                for (int i = 0; i < linesToFill; i++) {
                    int ripple = rippleReader == null ? 0 : rippleReader.applyAsInt(rippleStart + i);
                    bgScroll = (short) (ripple - bg1Xpx);
                    composer.writePackedScrollWord(screenLine++, fgScroll, bgScroll);
                }
            }

            // Move to next block - reset to full 16 lines
            currentBlockIdx++;
            remainingInBlock = LINES_PER_BLOCK;
        }

    }

    @Override
    public ScrollProjectionPhase captureProjection(ScrollProjectionContext context) {
        int x1 = bg1X_16_16, x2 = bg2X_16_16, y = bgY_16_16, phase = ripplePhase;
        var ripple = Sonic2ProjectionOutput.captureRipple(tables);
        return view -> {
            int dx = view.cameraX() - context.cameraX(), dy = view.cameraY() - context.cameraY();
            var output = new ScrollEffectComposer(view.height());
            compose(output, view.cameraX(), x1 + (dx << 13), x2 + (dx << 15), y + (dy << 14), phase, ripple);
            return Sonic2ProjectionOutput.finish(context, view, output);
        };
    }
}
