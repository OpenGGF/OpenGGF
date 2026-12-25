package com.openggf.game.sonic2.scroll;

import com.openggf.level.scroll.AbstractZoneScrollHandler;
import com.openggf.level.scroll.ScrollOutputRebuilder;
import com.openggf.level.scroll.ScrollProjectionContext;
import com.openggf.level.scroll.ScrollProjectionPhase;
import com.openggf.level.scroll.ScrollProjectionSource;
import com.openggf.level.scroll.compose.ScrollEffectComposer;

import static com.openggf.level.scroll.M68KMath.*;

/**
 * ROM-accurate implementation of SwScrl_EHZ (Emerald Hill Zone scroll routine).
 * Reference: s2.asm SwScrl_EHZ at ROM $C57E
 *
 * EHZ uses banded per-scanline parallax with:
 * - Sky region (static)
 * - Cloud region (slow parallax)
 * - Water surface (far cloud speed plus the shared ripple)
 * - Hill bands (graduated parallax speeds)
 * - Bottom gradient (interpolated parallax for ground depth)
 *
 * Band structure (line counts):
 * 22 lines: BG = 0 (sky)
 * 58 lines: BG = d2 >> 6 (far clouds)
 * 21 lines: BG = (d2 >> 6) + ripple
 * 11 lines: BG = 0 (gap)
 * 16 lines: BG = d2 >> 4 (near hills)
 * 16 lines: BG = (d2 >> 4) * 1.5 (nearer hills)
 * 15 lines: gradient 0.25 -> 0.50 speed
 * 18 lines: gradient 0.50 -> 0.75 speed
 * 45 lines: gradient 0.75 -> 1.00 speed
 * Total: 222 lines (last 2 lines intentionally unwritten - original bug)
 *
 * fixBugs (s2.asm:27 `fixBugs = 0`, block at s2.asm:15405-15412): the engine
 * implements the SHIPPED (fixBugs=0) branch — only 222 of the 224 scanlines get an
 * H-scroll value, so the bottom two lines keep whatever was left in Horiz_Scroll_Buf.
 * The fixBugs=1 branch appends the four `move.w` writes that Knuckles in Sonic 2 added
 * to fill lines 222 and 223. See the partial arraycopy at the end of update().
 */
public class SwScrlEhz extends AbstractZoneScrollHandler implements ScrollProjectionSource, ScrollOutputRebuilder {

    private final ParallaxTables tables;
    private final Sonic2Ripple ripple;
    private final boolean writesFinalTwoLines;

    private final ScrollEffectComposer composer = new ScrollEffectComposer();

    public SwScrlEhz(ParallaxTables tables) {
        this(tables, false);
    }

    public SwScrlEhz(ParallaxTables tables, boolean writesFinalTwoLines) {
        this(tables, writesFinalTwoLines, new Sonic2Ripple());
    }

    SwScrlEhz(ParallaxTables tables, boolean writesFinalTwoLines, Sonic2Ripple ripple) {
        this.ripple = ripple;
        this.tables = tables;
        this.writesFinalTwoLines = writesFinalTwoLines;
    }

    @Override
    public void update(int[] horizScrollBuf,
            int cameraX,
            int cameraY,
            int frameCounter,
            int actId) {
        ripple.deformLevel(frameCounter);
        rebuildOutput(horizScrollBuf, cameraX, cameraY, frameCounter, actId);
    }

    @Override
    public Object captureRewindState() {
        return ripple.capture();
    }

    @Override
    public void restoreRewindState(Object state) {
        if (state instanceof Sonic2Ripple.State saved) ripple.restore(saved);
    }

    @Override
    public void rebuildOutput(int[] horizScrollBuf, int cameraX, int cameraY, int frameCounter, int actId) {
        resetScrollTracking();
        composer.reset();

        int lineIndex = compose(composer, cameraX, ripple.phase(), writesFinalTwoLines, tables::getRippleSigned);

        // ==================== Bug Reproduction ====================
        // Original EHZ only writes 222 lines, leaving last 2 uninitialized.
        // To preserve byte-identical behavior with the prior loop (lines 222/223
        // retain whatever was in horizScrollBuf coming in), copy only the
        // composed entries that correspond to lines actually written.
        int[] composed = composer.packedScrollWordsView();
        System.arraycopy(composed, 0, horizScrollBuf, 0, lineIndex);
        vscrollFactorBG = composer.getVscrollFactorBG();
        minScrollOffset = composer.getMinScrollOffset();
        maxScrollOffset = composer.getMaxScrollOffset();
    }

    private static int compose(ScrollEffectComposer composer, int cameraX, int ripplePhase,
                               boolean writesFinalTwoLines, java.util.function.IntUnaryOperator ripple) {
        // d2 = -Camera_X_pos (FG scroll, constant for all lines)
        short d2 = negWord(cameraX);

        // FG scroll word is constant for all lines
        short fgScroll = d2;

        // Vscroll_Factor_BG for EHZ is 0 (BG doesn't scroll vertically independently)
        composer.setVscrollFactorBG((short) 0);

        int lineIndex = 0;

        // ==================== Band 1: Sky (22 lines) ====================
        composer.fillPackedScrollWords(lineIndex, 22, fgScroll, (short) 0);
        lineIndex = Math.min(composer.visibleLineCount(), lineIndex + 22);

        // ==================== Band 2: Far Clouds (58 lines) ====================
        composer.fillPackedScrollWords(lineIndex, 58, fgScroll, asrWord(d2, 6));
        lineIndex = Math.min(composer.visibleLineCount(), lineIndex + 58);

        // ==================== Band 3: Water Surface (21 lines) ====================
        // Water surface with ripple effect using SwScrl_RippleData
        {
            short baseBgScroll = asrWord(d2, 6);
            int limit = Math.min(composer.visibleLineCount(), lineIndex + 21);

            int rippleIndex = ripplePhase & 0x1F;

            for (; lineIndex < limit; lineIndex++) {
                int wobble = ripple.applyAsInt(rippleIndex);
                short bgScroll = (short) (baseBgScroll + wobble);
                composer.writePackedScrollWord(lineIndex, fgScroll, bgScroll);
                rippleIndex++;
            }
        }

        // ==================== Band 4: Gap (11 lines) ====================
        composer.fillPackedScrollWords(lineIndex, 11, fgScroll, (short) 0);
        lineIndex = Math.min(composer.visibleLineCount(), lineIndex + 11);

        // ==================== Band 5: Near Hills (16 lines) ====================
        composer.fillPackedScrollWords(lineIndex, 16, fgScroll, asrWord(d2, 4));
        lineIndex = Math.min(composer.visibleLineCount(), lineIndex + 16);

        // ==================== Band 6: Nearer Hills (16 lines) ====================
        // BG = (d2 >> 4) * 1.5, FG = d2
        {
            short d0 = asrWord(d2, 4);
            short d3 = asrWord(d0, 1);
            short bgScroll = (short) (d0 + d3);
            composer.fillPackedScrollWords(lineIndex, 16, fgScroll, bgScroll);
            lineIndex = Math.min(composer.visibleLineCount(), lineIndex + 16);
        }

        // ==================== Bottom Gradient Region ====================
        // ROM-accurate implementation matching s2.asm lines 15330-15380.
        // Uses 68k-style 16.16 fixed-point with swapped word order:
        //   d3 normal: integer in low word, fraction in high word
        //   d3 swapped: fraction in low word, integer in high word (for add.l)
        //
        // Compute per-line increment:
        //   diff = d2/2 - d2/8 = 3*d2/8
        //   increment = ((diff << 8) / 0x30) << 8  (16.16 fixed-point)
        //
        // Starting BG value: d3 = d2 >> 3 (0.125x speed, integer only)
        {
            // Increment calculation (s2.asm lines 15332-15341)
            short halfD2 = asrWord(d2, 1);       // d2/2
            short eighthD2 = asrWord(d2, 3);     // d2/8
            short diff = (short) (halfD2 - eighthD2); // 3*d2/8
            int diffExt = diff;                   // ext.l d0 (sign-extend to 32-bit)
            diffExt <<= 8;                        // asl.l #8,d0
            // divs.w #$30,d0 : 32-bit dividend / 16-bit divisor, quotient in low word
            int quotient;
            if (diffExt == 0) {
                quotient = 0;
            } else {
                quotient = diffExt / 0x30;
            }
            short quotientWord = (short) quotient; // ext.l d0 (take low word, sign-extend)
            int increment = ((int) quotientWord) << 8; // asl.l #8,d0

            // Starting BG value (s2.asm lines 15342-15344)
            short d3_integer = asrWord(d2, 3);    // d2/8
            int d3 = (d3_integer & 0xFFFF) << 16; // fraction = 0

            // ===== 15-line band: 1 line per iteration (s2.asm lines 15347-15353) =====
            {
                int limit = Math.min(composer.visibleLineCount(), lineIndex + 15);
                for (; lineIndex < limit; lineIndex++) {
                    short bgScroll = (short) (d3 >> 16); // integer part from high word
                    composer.writePackedScrollWord(lineIndex, fgScroll, bgScroll);
                    d3 += increment;
                }
            }

            // ===== 18-line band: 2 lines per iteration (s2.asm lines 15356-15365) =====
            // Pairs of lines share the same BG value (stairstep effect)
            {
                int limit = Math.min(composer.visibleLineCount(), lineIndex + 18);
                for (int pair = 0; pair < 9 && lineIndex < limit; pair++) {
                    short bgScroll = (short) (d3 >> 16);
                    composer.writePackedScrollWord(lineIndex++, fgScroll, bgScroll);
                    if (lineIndex < limit) {
                        composer.writePackedScrollWord(lineIndex++, fgScroll, bgScroll);
                    }
                    d3 += increment;
                    d3 += increment;
                }
            }

            // ===== 45-line band: 3 lines per iteration (s2.asm lines 15368-15380) =====
            // Triplets of lines share the same BG value
            {
                int limit = Math.min(composer.visibleLineCount(), lineIndex + 45);
                for (int trip = 0; trip < 15 && lineIndex < limit; trip++) {
                    short bgScroll = (short) (d3 >> 16);
                    composer.writePackedScrollWord(lineIndex++, fgScroll, bgScroll);
                    if (lineIndex < limit) {
                        composer.writePackedScrollWord(lineIndex++, fgScroll, bgScroll);
                    }
                    if (lineIndex < limit) {
                        composer.writePackedScrollWord(lineIndex++, fgScroll, bgScroll);
                    }
                    d3 += increment;
                    d3 += increment;
                    d3 += increment;
                }
            }
            // KiS2 SwScrl_EHZ (gameRevision=3, fixBugs=0) writes d3 after
            // the final three increments, rather than repeating the last triplet.
            if (writesFinalTwoLines) {
                composer.fillPackedScrollWords(lineIndex, 2, fgScroll, (short) (d3 >> 16));
                lineIndex = Math.min(composer.visibleLineCount(), lineIndex + 2);
            }
        }

        return lineIndex;
    }

    @Override
    public ScrollProjectionPhase captureProjection(ScrollProjectionContext context) {
        int phase = ripple.phase();
        var rippleData = Sonic2ProjectionOutput.captureRipple(tables);
        boolean finalLines = writesFinalTwoLines;
        return view -> {
            var output = new ScrollEffectComposer(view.height());
            int written = compose(output, view.cameraX(), phase, finalLines, rippleData);
            // ROM only defines the native 222/224 scanlines; retain that exact native
            // unwritten tail and continue the final defined band in additional raster rows.
            int[] nativeWords = context.nativeOutput().horizontal();
            for (int line = written; line < Math.min(224, view.height()); line++) {
                int packed = nativeWords[line];
                output.writePackedScrollWord(line, (short) ((packed >>> 16) - view.cameraX() + context.cameraX()), (short) packed);
            }
            int tail = output.packedScrollWordAt(Math.min(Math.max(written - 1, 0), view.height() - 1));
            for (int line = Math.max(224, written); line < view.height(); line++) output.writePackedScrollWord(line, tail);
            return Sonic2ProjectionOutput.finish(context, view, output);
    };
    }

}
