package com.openggf.game.sonic3k.scroll;

import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.runtime.HpzZoneRuntimeState;
import com.openggf.game.sonic3k.runtime.S3kRuntimeStates;
import com.openggf.level.scroll.compose.DeformationPlan;
import com.openggf.level.scroll.compose.ScrollEffectComposer;
import com.openggf.level.scroll.compose.ScrollValueTable;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import static com.openggf.level.scroll.M68KMath.negWord;

/**
 * Hidden Palace Zone (sanctuary) scroll handler for S3K.
 *
 * <p>Ports {@code HPZ_BackgroundInit} / {@code HPZ_BackgroundEvent} and their two
 * scroll-parameter subroutines {@code sub_5A32C} / {@code sub_5A334}
 * (sonic3k.asm:120115-120326). The giant-ring sanctuary ({@code $1701}) runs the
 * {@code HPZS_BackgroundInit} / {@code HPZS_BackgroundEvent} variants
 * (sonic3k.asm:120875-120901), which call {@code sub_5A334} unconditionally and
 * share the draw and deform tables. Both subroutines converge on {@code loc_5A33C},
 * which derives:
 * <ul>
 *   <li>{@code Camera_Y_pos_BG_copy} = 3/16 of (camera Y copy - shake + Y offset), with
 *       the shake added back afterwards;</li>
 *   <li>{@code HScroll_table} words 0 and 4 = 3/16 of (camera X - X offset);</li>
 *   <li>{@code HScroll_table} words 13 down to 5 = a descending gradient from 3/4
 *       to 1/4 of (camera X - X offset), stepping by 1/16 per band, with word 2
 *       mirroring word 13.</li>
 * </ul>
 *
 * <p>The offsets switch on the ROM's {@code Player_1+x_pos} test against
 * {@code $EC0}: the Master Emerald chamber to the left of the seam uses
 * ({@code $348}, {@code $000}), and the special-stage ring hall to the right uses
 * ({@code $E00}, {@code $700}). {@code HPZ_BackgroundEvent}'s routine index only
 * sequences the multi-frame plane redraw around that seam; the scroll parameters
 * it selects are the same either side, so this handler consumes the seam
 * predicate directly.
 *
 * <p>{@code ApplyDeformation} is entered with {@code a5 = HScroll_table+$008}
 * (word 4), so the topmost band scrolls at the full 3/16 rate and the bands below
 * it walk the 1/4-to-3/4 gradient.
 *
 * <p>{@code HPZ_BGDrawArray} fills the background nametable in two bands split at
 * plane Y {@code $200}: rows below it from {@code HScroll_table} word 2 (equal to
 * the scroll word 13, so the ring buffer matches this handler's infinite plane),
 * rows above it from word 0. In the sanctuary the split is pixel-identical: camera Y is pinned to
 * {@code $320}, so BG Y is {@code $1E6} and only plane rows {@code $1E6-$1FF} (lines
 * 0-25) use the upper band; they lie in BG layout row 3, whose chunks repeat
 * every 512 px, and the upper-band origin differs from the scroll by {@code $400},
 * two whole periods. On the playable act the visible rows sit in deform band 0 and the layout's
 * clouds are not 512-periodic, so {@link #getBgPeriodWidth()} widens the engine window to the
 * rightmost visible column instead of modelling the nametable ring.
 */
public class SwScrlHpz extends SwScrlS3kDefault {

    /** {@code HPZ_BGDeformArray}: nine finite bands followed by the remainder band. */
    private static final int[] HPZ_BG_DEFORM =
            {0x198, 0x008, 0x004, 0x004, 0x008, 0x008, 0x010, 0x008, 0x030, 0x7FFF};

    /** {@code ApplyDeformation} is entered with {@code a5 = HScroll_table+$008}. */
    private static final int DEFORM_TABLE_START_INDEX = 4;

    /** ROM {@code cmpi.w #$EC0,(Player_1+x_pos).w} seam between the two BG framings. */
    private static final int BACKGROUND_SEAM_X = 0xEC0;

    /** {@code sub_5A32C}: Master Emerald chamber framing. */
    private static final int NEAR_X_OFFSET = 0x348;
    private static final int NEAR_Y_OFFSET = 0x000;

    /** {@code sub_5A334}: special-stage ring hall framing. */
    private static final int FAR_X_OFFSET = 0x0E00;
    private static final int FAR_Y_OFFSET = 0x0700;

    /** Number of gradient words {@code loc_5A388} writes, ROM {@code moveq #9-1,d1}. */
    private static final int GRADIENT_WORD_COUNT = 9;

    /** {@code HScroll_table+$01A} is the highest word the gradient loop writes. */
    private static final int GRADIENT_TOP_INDEX = 13;

    /** {@code HScroll_table+$004} mirrors the first gradient word. */
    private static final int GRADIENT_MIRROR_INDEX = 2;

    private static final DeformationPlan.ScrollValueTransform NEGATE_WORD = value -> negWord(value);

    private final ScrollEffectComposer composer = new ScrollEffectComposer();
    private final ScrollValueTable hScrollTable = ScrollValueTable.ofLength(GRADIENT_TOP_INDEX + 1);
    /**
     * ROM {@code V_scroll_value} = {@code Camera_Y_pos_copy} after
     * {@code HPZS_ScreenEvent} added {@code Screen_shake_offset} to it
     * (sonic3k.asm:120869-120871, 102300). Zero selects the parallax manager's
     * plain camera Y, which is also what an unshaken frame produces.
     */
    private short foregroundVscroll;

    private boolean presentationFarFraming;
    private int presentationShake;

    /** One framing everywhere, the hall's or the Master Emerald chamber's: another level has no seam between them. */
    public static SwScrlHpz detachedPresentation(boolean hall) {
        return new SwScrlHpz() {
            @Override protected boolean isFarFraming() { return hall; }
        };
    }

    private static final int DEFAULT_BG_PERIOD_WIDTH = 512;
    private static final int MAX_BG_PERIOD_WIDTH = 8192;
    private int currentBgPeriodWidth = DEFAULT_BG_PERIOD_WIDTH;

    @Override
    public void update(int[] horizScrollBuf,
                       int cameraX,
                       int cameraY,
                       int frameCounter,
                       int actId) {
        // ScreenEvents assigns HPZS_BackgroundEvent to $1701; $1700 is
        // DEZ3. Keep the existing fallback for the paired boss act.
        if (actId == 0) {
            foregroundVscroll = 0;
            super.update(horizScrollBuf, cameraX, cameraY, frameCounter, actId);
            return;
        }
        resetScrollTracking();
        composer.reset();

        short fgScroll = negWord(cameraX);
        boolean farFraming = isFarFraming();
        presentationFarFraming = farFraming;
        int xOffset = farFraming ? FAR_X_OFFSET : NEAR_X_OFFSET;
        int yOffset = farFraming ? FAR_Y_OFFSET : NEAR_Y_OFFSET;

        // HPZS_ScreenEvent: Camera_Y_pos_copy = Camera_Y_pos + Screen_shake_offset.
        int screenShakeOffset = screenShakeOffset();
        presentationShake = screenShakeOffset;
        int cameraYCopy = (short) (cameraY + screenShakeOffset);
        foregroundVscroll = (short) cameraYCopy;

        short bgY = backgroundY(cameraYCopy, screenShakeOffset, yOffset);
        composer.setVscrollFactorBG(bgY);
        buildHScrollTable(hScrollTable, cameraX, xOffset);

        DeformationPlan.applyTableBands(
                composer,
                bgY,
                fgScroll,
                hScrollTable,
                HPZ_BG_DEFORM,
                DEFORM_TABLE_START_INDEX,
                NEGATE_WORD);

        composer.copyPackedScrollWordsTo(horizScrollBuf);
        currentBgPeriodWidth = requiredBgPeriodWidth(horizScrollBuf, viewportWidth());
        vscrollFactorBG = composer.getVscrollFactorBG();
        minScrollOffset = composer.getMinScrollOffset();
        maxScrollOffset = composer.getMaxScrollOffset();
    }

    /**
     * ROM {@code cmpi.w #$EC0,(Player_1+x_pos).w}. The sanctuary reads the player
     * position rather than the camera, because the plane redraw has to start while
     * the camera is still clamped behind the seam.
     */
    protected boolean isFarFraming() {
        AbstractPlayableSprite player = mainPlayable();
        if (player == null) {
            return false;
        }
        return (player.getCentreX() & 0xFFFF) >= BACKGROUND_SEAM_X;
    }

    private AbstractPlayableSprite mainPlayable() {
        if (!GameServices.hasRuntime() || GameServices.spritesOrNull() == null) {
            return null;
        }
        return GameServices.sprites().getMainPlayable();
    }

    /**
     * {@code Draw_BG} keeps the 512 px nametable filled with the layout columns the camera is over,
     * and the Hidden Palace background is not periodic at 512 px (the clouds only occupy layout
     * columns 1-6). The engine samples its prebuilt plane modulo this width, so the width must reach
     * the rightmost visible background column (and cover every deform band at once), or the view
     * past X 512 wraps onto the empty chunks at column 0.
     */
    @Override
    public int getBgPeriodWidth() {
        return currentBgPeriodWidth;
    }

    static int requiredBgPeriodWidth(int[] packedHScroll, int viewportWidth) {
        int maxRight = Integer.MIN_VALUE;
        for (int packed : packedHScroll) {
            // Packed low word is the negated background scroll: background X = -word.
            int bgX = -(short) packed;
            maxRight = Math.max(maxRight, bgX + Math.max(320, viewportWidth));
        }
        int width = DEFAULT_BG_PERIOD_WIDTH;
        while (width < maxRight && width < MAX_BG_PERIOD_WIDTH) {
            width <<= 1;
        }
        return width;
    }

    private static int viewportWidth() {
        return GameServices.hasRuntime() && GameServices.cameraOrNull() != null
                ? GameServices.camera().getWidth() & 0xFFFF : 320;
    }

    @Override
    public short getVscrollFactorFG() {
        return foregroundVscroll;
    }

    /**
     * ROM {@code Screen_shake_offset} as this frame's {@code HPZS_ScreenEvent} /
     * {@code HPZS_BackgroundEvent} read it. The sanctuary runtime state owns the
     * {@code Screen_shake_flag} countdown ({@code ShakeScreen_Setup}); outside a
     * gameplay runtime there is no shake.
     */
    protected int screenShakeOffset() {
        if (!GameServices.hasRuntime()) {
            return 0;
        }
        return S3kRuntimeStates.currentHpz(GameServices.zoneRuntimeRegistry())
                .map(HpzZoneRuntimeState::appliedScreenShakeOffset)
                .orElse(0);
    }

    /**
     * ROM {@code loc_5A33C} (sonic3k.asm:120250-120262): {@code Camera_Y_pos_BG_copy}
     * is 3/16 of the offset {@code Camera_Y_pos_copy} with {@code Screen_shake_offset}
     * removed before scaling ({@code sub.w d4,d0}) and added back afterwards
     * ({@code add.w d4,d0}), so the background shakes 1:1 with the foreground
     * instead of at 3/16 amplitude.
     */
    private static short backgroundY(int cameraYCopy, int screenShakeOffset, int yOffset) {
        int scaled = (((short) (cameraYCopy - screenShakeOffset + yOffset)) << 16) >> 4;
        return (short) (((scaled * 3) >> 16) + screenShakeOffset);
    }

    /**
     * Builds the {@code HScroll_table} words {@code loc_5A33C} and
     * {@code loc_5A388} write: the full 3/16 rate in words 0 and 4, and a
     * descending 3/4-to-1/4 gradient in words 13 down to 5 with word 2 mirroring
     * word 13.
     */
    private static void buildHScrollTable(ScrollValueTable hScrollTable, int cameraX, int xOffset) {
        hScrollTable.clear();

        // ROM: move.w (Camera_X_pos_copy).w,d0 / sub.w d2,d0 / swap d0 / clr.w d0
        int offsetX = ((short) (cameraX - xOffset)) << 16;

        // ROM: asr.l #4,d0 / move.l d0,d1 / add.l d0,d0 / add.l d1,d0 -> 3/16
        short base = (short) (((offsetX >> 4) * 3) >> 16);
        hScrollTable.set(0, base);
        hScrollTable.set(DEFORM_TABLE_START_INDEX, base);

        // ROM: move.l d2,d0 / asr.l #2,d2 / sub.l d2,d0 -> 3/4 ; asr.l #2,d2 -> 1/16 step
        int value = offsetX;
        int step = offsetX >> 2;
        value -= step;
        step >>= 2;
        for (int i = 0; i < GRADIENT_WORD_COUNT; i++) {
            hScrollTable.set(GRADIENT_TOP_INDEX - i, (short) (value >> 16));
            value -= step;
        }

        // ROM: move.w (HScroll_table+$01A).w,(HScroll_table+$004).w
        hScrollTable.set(GRADIENT_MIRROR_INDEX, hScrollTable.get(GRADIENT_TOP_INDEX));
    }
    @Override
    public com.openggf.level.scroll.ScrollProjectionPhase captureProjection(
            com.openggf.level.scroll.ScrollProjectionContext context) {
        if (context.act() == 0) return super.captureProjection(context);
        int xOffset = presentationFarFraming ? FAR_X_OFFSET : NEAR_X_OFFSET;
        int yOffset = presentationFarFraming ? FAR_Y_OFFSET : NEAR_Y_OFFSET;
        int shake = presentationShake;
        return view -> {
            var output = new ScrollEffectComposer(view.height());
            var table = ScrollValueTable.ofLength(GRADIENT_TOP_INDEX + 1);
            short bgY = backgroundY((short) (view.cameraY() + shake), shake, yOffset);
            output.setVscrollFactorBG(bgY);
            buildHScrollTable(table, view.cameraX(), xOffset);
            DeformationPlan.applyTableBands(output, bgY, negWord(view.cameraX()), table,
                    HPZ_BG_DEFORM, DEFORM_TABLE_START_INDEX, NEGATE_WORD);
            int[] words = output.packedScrollWords();
            return new com.openggf.level.scroll.ScrollProjection(words, null, null, null,
                    (short) (context.nativeOutput().foregroundY() + view.cameraY() - context.cameraY()),
                    bgY, context.nativeOutput().backgroundX(), requiredBgPeriodWidth(words, view.width()),
                    context.nativeOutput().shakeX(), context.nativeOutput().shakeY(), context.nativeOutput().tilemapMode());
        };
    }

}
