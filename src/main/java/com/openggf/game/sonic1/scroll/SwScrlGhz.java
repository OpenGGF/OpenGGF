package com.openggf.game.sonic1.scroll;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.internal.CheckpointBackgroundScroll;
import com.openggf.game.internal.RetainedPlaneDescriptorSource;

import com.openggf.level.scroll.AbstractZoneScrollHandler;
import com.openggf.level.scroll.ScrollOutputRebuilder;
import com.openggf.level.scroll.ScrollProjectionContext;
import com.openggf.level.scroll.ScrollProjectionPhase;
import com.openggf.level.scroll.ScrollProjectionSource;
import com.openggf.level.scroll.compose.ScrollEffectComposer;

import java.util.logging.Logger;

import static com.openggf.level.scroll.M68KMath.*;

/**
 * ROM-accurate implementation of REV01 Deform_GHZ (Green Hill Zone scroll routine).
 * Reference: Deform_GHZ (docs/s1disasm/_inc/DeformLayers (REV01).asm:51-163).
 *
 * GHZ line layout is fixed and always totals 224 lines:
 * <ul>
 *   <li>Upper cloud band: 32-d4 lines (variable with camera Y)</li>
 *   <li>Middle cloud band: 16 lines</li>
 *   <li>Lower cloud band: 16 lines</li>
 *   <li>Distant mountains: 48 lines</li>
 *   <li>Hills/waterfalls: 40 lines</li>
 *   <li>Water deformation: 72+d4 lines (variable with camera Y)</li>
 * </ul>
 *
 * REV01 GHZ uses bg3screenposx (96/256 speed) and bg2screenposx (128/256 speed),
 * plus three auto-scroll cloud counters.
 */
public class SwScrlGhz extends AbstractZoneScrollHandler
        implements Sonic1CheckpointScrollHandler, ScrollProjectionSource, ScrollOutputRebuilder {

    private static final Logger LOG = Logger.getLogger(SwScrlGhz.class.getName());

    // Persistent BG camera positions (16.16 fixed point, matching original RAM)
    // v_bg2screenposx: accumulated at scrshiftx * 128
    protected long bg2XPos;
    // v_bg3screenposx: accumulated at scrshiftx * 96
    protected long bg3XPos;

    // GHZ cloud auto-scroll accumulators (16.16 fixed point).
    // High word is added to BG3 X to create layered cloud drift at idle.
    // Deform_GHZ (docs/s1disasm/_inc/DeformLayers (REV01).asm:93-97) adds
    // fixed increments. Derive them once per frame, even on repeated updates.
    protected int cloudLayer1Counter;
    protected int cloudLayer2Counter;
    protected int cloudLayer3Counter;

    // Frame the cloud counters are anchored to. Captured on the first update()
    // after init() so that (frameCounter - cloudBaseFrame) counts frames since
    // the counters were last zeroed — matching the ROM's clear-at-zone-init +
    // add-every-frame behaviour regardless of the frameCounter's absolute value.
    protected int cloudBaseFrame;
    protected boolean cloudBaseFrameSet = false;

    protected int lastCameraX;
    protected boolean initialized = false;
    private boolean firstFrameLogged = false;

    private final Sonic1BackgroundColumns mountainColumns = new Sonic1BackgroundColumns();
    private final Sonic1BackgroundColumns hillColumns = new Sonic1BackgroundColumns();
    // This invalidates the renderer's cache when source columns change or rewind.
    private long backgroundRevision;

    private final ScrollEffectComposer composer = new ScrollEffectComposer();

    /**
     * Initialize BG camera positions.
     * BgScroll_GHZ (JP1) clears bgscreenposx, bgscreenposy, and cloud counters,
     * but bg2screenposx and bg3screenposx retain their values from BgScrollSpeed
     * (= cameraX).
     */
    public void init(int cameraX) {
        // BgScrollSpeed sets bg2screenposx = bg3screenposx = cameraX.
        // BgScroll_GHZ does NOT clear these, only bgscreenposx.
        bg2XPos = (long) cameraX << 16;
        bg3XPos = (long) cameraX << 16;
        cloudLayer1Counter = 0;
        cloudLayer2Counter = 0;
        cloudLayer3Counter = 0;
        cloudBaseFrameSet = false;
        lastCameraX = cameraX;
        initializeBackgroundColumns();
        initialized = true;
        LOG.info("SwScrlGhz.init: cameraX=" + cameraX +
                " bg2XPos=" + (bg2XPos >> 16) + " bg3XPos=" + (bg3XPos >> 16));
    }

    @Override
    public void init(int actId, int cameraX, int cameraY) {
        init(cameraX);
    }

    @Override
    public void update(int[] horizScrollBuf,
            int cameraX,
            int cameraY,
            int frameCounter,
            int actId) {
        if (!initialized) {
            init(cameraX);
        }

        // Compute camera movement delta (equivalent to v_scrshiftx)
        int deltaX = cameraX - lastCameraX;
        lastCameraX = cameraX;

        int previous2 = (int) (bg2XPos >> 16);
        int previous3 = (int) (bg3XPos >> 16);

        // BGScroll_Block3: bg3screenposx += scrshiftx * 96
        // scrshiftx = deltaX << 8 (8.8 fixed point)
        // d4 = scrshiftx * 96 = deltaX * 96 * 256
        bg3XPos += (long) deltaX * 24576;

        // BGScroll_Block2: bg2screenposx += scrshiftx * 128
        // d0 = scrshiftx << 7 = deltaX * 128 * 256 = deltaX * 32768
        bg2XPos += (long) deltaX * 32768;
        boolean hillsChanged = hillColumns.advance(previous2, (int) (bg2XPos >> 16));
        boolean mountainsChanged = mountainColumns.advance(previous3, (int) (bg3XPos >> 16));
        if (hillsChanged || mountainsChanged) backgroundRevision++;

        // GHZ auto-scroll clouds (JP1 Deform_GHZ behavior):
        // +0x10000/frame, +0xC000/frame, +0x8000/frame since zone init.
        // Derived from the frame counter (not accumulated on the update call
        // count) so the offsets are a deterministic, rewind-safe function of
        // the current frame. See the field docs above.
        if (!cloudBaseFrameSet) {
            // Anchor so the first update() after init reproduces one frame of
            // drift, exactly as a single "+= increment" would have.
            cloudBaseFrame = frameCounter - 1;
            cloudBaseFrameSet = true;
        }
        int cloudFrames = frameCounter - cloudBaseFrame;
        // int multiply wraps mod 2^32 identically to repeated addition, so the
        // 16.16 sub-pixel accumulation matches the original behaviour bit-for-bit.
        cloudLayer1Counter = cloudFrames * 0x00010000;
        cloudLayer2Counter = cloudFrames * 0x0000C000;
        cloudLayer3Counter = cloudFrames * 0x00008000;

        writeHorizontalScroll(horizScrollBuf, cameraX, cameraY);
        vscrollFactorBG = composer.getVscrollFactorBG();
        minScrollOffset = composer.getMinScrollOffset();
        maxScrollOffset = composer.getMaxScrollOffset();

        // One-time diagnostic dump to verify scroll state against ROM
        if (!firstFrameLogged) {
            firstFrameLogged = true;
            int d4 = composer.getVscrollFactorBG();
            int bg3XInt = (int) (bg3XPos >> 16);
            int bg2XInt = (int) (bg2XPos >> 16);
            LOG.info("SwScrlGhz first frame: cameraX=" + cameraX + " cameraY=" + cameraY +
                    " bg3X=" + bg3XInt + " bg2X=" + bg2XInt +
                    " d4(vscrollFactorBG)=" + vscrollFactorBG +
                    " bands: upperClouds=" + Math.max(0, 0x20 - d4) +
                    " midClouds=16 lowClouds=16 mountains=48 hills=40 water=" + (0x48 + d4));
            // Sample HScroll at key scanlines
            LOG.info("SwScrlGhz HScroll samples: " +
                    "line0=BG:" + (short)(horizScrollBuf[0] & 0xFFFF) +
                    " line80=BG:" + (short)(horizScrollBuf[Math.min(80, 223)] & 0xFFFF) +
                    " line120=BG:" + (short)(horizScrollBuf[Math.min(120, 223)] & 0xFFFF) +
                    " line200=BG:" + (short)(horizScrollBuf[Math.min(200, 223)] & 0xFFFF));
        }
    }

    @Override
    public void rebuildOutput(int[] horizScrollBuf, int cameraX, int cameraY, int frameCounter, int actId) {
        // A shot can save after init but before its first Deform_GHZ. Only the next update
        // may anchor cloud drift and consume the camera delta. Scalar outputs are already
        // in the snapshot, so reconstruct only the packed lines.
        writeHorizontalScroll(horizScrollBuf, cameraX, cameraY);
    }

    private void writeHorizontalScroll(int[] horizScrollBuf, int cameraX, int cameraY) {
        composer.reset();
        compose(composer, cameraX, cameraY, bg2XPos, bg3XPos,
                cloudLayer1Counter, cloudLayer2Counter, cloudLayer3Counter);
        composer.copyPackedScrollWordsTo(horizScrollBuf);
    }

    private static int fillBand(ScrollEffectComposer composer, int lineIndex, int lineCount, short fgScroll, short bgScroll) {
        if (lineCount <= 0 || lineIndex >= composer.visibleLineCount()) {
            return lineIndex;
        }
        int writeCount = Math.min(lineCount, composer.visibleLineCount() - lineIndex);
        composer.fillPackedScrollWords(lineIndex, writeCount, fgScroll, bgScroll);
        return lineIndex + writeCount;
    }

    private void initializeBackgroundColumns() {
        mountainColumns.initialize((int) (bg3XPos >> 16));
        hillColumns.initialize((int) (bg2XPos >> 16));
        backgroundRevision++;
    }

    public RetainedPlaneDescriptorSource.Plane retainedBackground(
            java.util.function.IntBinaryOperator layoutDescriptor) {
        if (!initialized) return null;
        return new RetainedPlaneDescriptorSource.Plane() {
            @Override public int widthTiles() { return Sonic1BackgroundColumns.PERIOD / 8; }
            @Override public int heightTiles() { return 32; }
            @Override public long revision() { return initialized ? backgroundRevision : 0; }

            @Override
            public int descriptorAt(int pixelX, int pixelY) {
                // Draw_GHZ_BG and DrawBG_RowForBGIndex
                // (docs/s1disasm/_inc/Level Drawing (REV01).asm:933-955, 1028-1047)
                // fill the stationary rows from zero. DrawBG_Bottom and
                // DrawBG_Block3 (lines 238-274 and 354-389) stream three rows each.
                int y = Math.floorMod(pixelY, 256);
                int sourceX = Math.floorMod(pixelX, Sonic1BackgroundColumns.PERIOD);
                if (y >= 64 && y < 112) sourceX = mountainColumns.sourceX(pixelX);
                if (y >= 112 && y < 160) sourceX = hillColumns.sourceX(pixelX);
                return sourceX == Sonic1BackgroundColumns.UNDRAWN
                        ? 0 : layoutDescriptor.applyAsInt(sourceX, y);
            }
        };
    }

    /** Mountain scroll position for the layout-window and camera projection paths. */
    @Override
    public int getBgCameraX() {
        return (int) (bg3XPos >> 16);
    }

    /**
     * Layout-backed views cover the spread of their different scroll rates.
     * The retained renderer takes its separate period from the descriptor
     * source, whose columns already include the cartridge's 512-pixel wrap.
     */
    @Override
    public int getBgPeriodWidth() {
        int bg3X = (int) (bg3XPos >> 16);
        return requiredBgPeriodWidth(lastCameraX, bg3X,
                cloudLayer1Counter, cloudLayer2Counter, cloudLayer3Counter, viewportWidth());
    }

    static int requiredBgPeriodWidth(int cameraX, int bg3X,
            int cloud1Counter, int cloud2Counter, int cloud3Counter, int viewportWidth) {
        int coverageWidth = Math.max(320, viewportWidth);
        // Camera spread: water band interpolates through the active right edge.
        int cameraSpread = cameraX + coverageWidth - bg3X;

        // Cloud bands scroll at bg3X + cloudOffset. The fastest layer (cloud1)
        // advances 1 pixel/frame. Include the maximum absolute cloud offset so
        // the tilemap covers the full visible cloud range without a mid-screen
        // wrap seam.
        int c1 = Math.abs((short) (cloud1Counter >> 16));
        int c2 = Math.abs((short) (cloud2Counter >> 16));
        int c3 = Math.abs((short) (cloud3Counter >> 16));
        int cloudSpread = Math.max(c1, Math.max(c2, c3)) + coverageWidth;

        int spread = Math.max(cameraSpread, cloudSpread);

        // Round up to next power of 2, minimum 512
        int width = 512;
        while (width < spread) {
            width <<= 1;
        }
        // Cap at full BG map extent (32 blocks × 256px). Beyond this, the seam
        // is at the BG map's natural wrap point — the same boundary the VDP
        // encounters when the nametable cycles through the full map.
        return Math.min(width, 8192);
    }

    private int viewportWidth() {
        try {
            return GameServices.configuration().getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS);
        } catch (RuntimeException ignored) {
            return 320;
        }
    }

    @Override
    public Object captureRewindState() {
        return new State(
                bg2XPos, bg3XPos, cloudLayer1Counter, cloudLayer2Counter, cloudLayer3Counter, cloudBaseFrame,
                cloudBaseFrameSet, lastCameraX, initialized, vscrollFactorBG, minScrollOffset,
                maxScrollOffset, mountainColumns.capture(), hillColumns.capture());
    }

    @Override
    public void restoreRewindState(Object state) {
        if (state instanceof State saved) {
            bg2XPos = saved.bg2XPos;
            bg3XPos = saved.bg3XPos;
            cloudLayer1Counter = saved.cloudLayer1Counter;
            cloudLayer2Counter = saved.cloudLayer2Counter;
            cloudLayer3Counter = saved.cloudLayer3Counter;
            cloudBaseFrame = saved.cloudBaseFrame;
            cloudBaseFrameSet = saved.cloudBaseFrameSet;
            lastCameraX = saved.lastCameraX;
            initialized = saved.initialized;
            vscrollFactorBG = saved.vscrollFactorBG;
            minScrollOffset = saved.minScrollOffset;
            maxScrollOffset = saved.maxScrollOffset;
            if (!mountainColumns.capture().equals(saved.mountainColumns)
                    || !hillColumns.capture().equals(saved.hillColumns)) {
                mountainColumns.restore(saved.mountainColumns);
                hillColumns.restore(saved.hillColumns);
                backgroundRevision++;
            }
        }
    }

    private record State(
                long bg2XPos, long bg3XPos, int cloudLayer1Counter, int cloudLayer2Counter,
                int cloudLayer3Counter, int cloudBaseFrame, boolean cloudBaseFrameSet, int lastCameraX,
                boolean initialized, short vscrollFactorBG, int minScrollOffset, int maxScrollOffset,
                Sonic1BackgroundColumns.State mountainColumns, Sonic1BackgroundColumns.State hillColumns) { }

    @Override
    public CheckpointBackgroundScroll captureBackgroundScroll() {
        return new CheckpointBackgroundScroll(0, 0, (int) (bg2XPos >> 16), 0, (int) (bg3XPos >> 16), 0);
    }

    @Override
    public void restoreBackgroundScroll(CheckpointBackgroundScroll state) {
        bg2XPos = (long) state.bg2X() << 16;
        bg3XPos = (long) state.bg3X() << 16;
        initializeBackgroundColumns();
    }

    private static void compose(ScrollEffectComposer composer, int cameraX, int cameraY,
                                long bg2XPos, long bg3XPos, int cloudLayer1Counter,
                                int cloudLayer2Counter, int cloudLayer3Counter) {
        // Extract integer pixel positions (high word of 16.16)
        int bg3X = (int) (bg3XPos >> 16);
        int bg2X = (int) (bg2XPos >> 16);

        // d4 = max(0, 0x20 - ((screenposy & 0x7FF) >> 5))
        int d4 = 0x20 - ((cameraY & 0x7FF) >> 5);
        if (d4 < 0) {
            d4 = 0;
        }
        composer.setVscrollFactorBG((short) d4);

        // FG scroll = -screenposx (constant for all lines)
        short fgScroll = negWord(cameraX);

        int lineIndex = 0;

        // ==================== Cloud + mountain bands ====================
        short cloud1Offset = (short) (cloudLayer1Counter >> 16);
        short cloud2Offset = (short) (cloudLayer2Counter >> 16);
        short cloud3Offset = (short) (cloudLayer3Counter >> 16);

        // Upper clouds: 32-d4 lines
        lineIndex = fillBand(composer, lineIndex, Math.max(0, 0x20 - d4), fgScroll,
                negWord(bg3X + cloud1Offset));
        // Middle clouds: 16 lines
        lineIndex = fillBand(composer, lineIndex, 16, fgScroll, negWord(bg3X + cloud2Offset));
        // Lower clouds: 16 lines
        lineIndex = fillBand(composer, lineIndex, 16, fgScroll, negWord(bg3X + cloud3Offset));
        // Mountains: 48 lines
        lineIndex = fillBand(composer, lineIndex, 48, fgScroll, negWord(bg3X));

        // ==================== Section 2: BG2 (distant hills) ====================
        // 40 lines (0x28) with BG = -bg2X
        lineIndex = fillBand(composer, lineIndex, 40, fgScroll, negWord(bg2X));

        // Deform_GHZ (docs/s1disasm/_inc/DeformLayers (REV01).asm:143-163) truncates the
        // signed word quotient before shifting it back to a 16.16 increment.
        int diff = (short) (cameraX - bg2X);
        int increment16 = (short) ((diff << 8) / 0x68) << 8;
        int currentVal = bg2X << 16;
        for (; lineIndex < composer.visibleLineCount(); lineIndex++) {
            composer.writePackedScrollWord(lineIndex, fgScroll, negWord(currentVal >> 16));
            currentVal += increment16;
        }
    }

    @Override
    public ScrollProjectionPhase captureProjection(ScrollProjectionContext context) {
        long captured2 = bg2XPos, captured3 = bg3XPos;
        int cloud1 = cloudLayer1Counter, cloud2 = cloudLayer2Counter, cloud3 = cloudLayer3Counter;
        return view -> {
            int dx = view.cameraX() - context.cameraX();
            long x2 = captured2 + (long) dx * 32768, x3 = captured3 + (long) dx * 24576;
            var output = new ScrollEffectComposer(view.height());
            compose(output, view.cameraX(), view.cameraY(), x2, x3, cloud1, cloud2, cloud3);
            int bg3 = (int) (x3 >> 16);
            return Sonic1ProjectionOutput.finish(context, view, output, bg3,
                    requiredBgPeriodWidth(view.cameraX(), bg3, cloud1, cloud2, cloud3, view.width()));
        };
    }

}
