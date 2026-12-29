package com.openggf.game.soniccd.zones.wwz;

import com.openggf.game.GameServices;
import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.game.rewind.snapshot.PatternAnimatorSnapshot;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.level.CdStageImage;
import com.openggf.game.soniccd.objects.common.CdGlobalAnimations;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PatternAtlasInternalAccess;
import com.openggf.level.Level;
import com.openggf.level.Pattern;
import com.openggf.level.animation.AnimatedPatternManager;
import com.openggf.level.animation.StageRingAnimationFrameProvider;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/**
 * Wacky Workbench animated tiles, all ten stages, on the shared animated-pattern owner.
 *
 * <p>Sources (docs/scddisasm pin ca890322). Act 1 Present assembles {@code Level/Wacky Workbench/Animated Tiles
 * Update (Act 1 Present).asm:7-34} ({@code UpdateAnimTiles}); the other nine stages assemble {@code
 * r6/stage_gfx_animate_{1b,1c,1d,2a,2b,2c,2d,3c,3d}.asm} ({@code AnimateStageGfx}, :3-47), the same routines in the
 * other dialect. Each call is {@code AnimateTilesSimple} ({@code Level/Animate Tiles (Simple).asm:21-57}: a reload
 * timer, a frame count and frame art pointers) or {@code AnimateStageGfxScript} ({@code Level/Animate Tiles
 * (Scripted).asm:21-65}: per-frame lengths and art indices); a call that updates copies the frame into the work-RAM
 * art buffer and DMAs it to VRAM at a destination fixed by that stage ({@code move.w #dest,(a5)} plus the
 * {@code dma_stack} word, stage_gfx_animate_1b.asm:11-17). Tables, lengths and destinations are read from the stage
 * file at the offsets {@code tools/soniccd/wwz_presentation_catalogue.py} found; the frame art lives in the stage file
 * as plain tiles.
 *
 * <p>Three call shapes: <b>plain</b> (R61A, R61B, R61D, R62A, R62B, R62D, R63D): the animators in order, timer/frame
 * slots 0, 1, 2. <b>blink</b> (R61C, R62C; stage_gfx_animate_1c.asm:19-77): the first animator, then a hand-run
 * blinker on slot 2 that alternates a 90-frame period and a 30-frame period; in the second phase the next animator
 * runs, in the first phase the art buffer is cleared and zeros are uploaded to its destination every frame.
 * <b>bossgate</b> (R63C, R63D; stage_gfx_animate_3c.asm:10-51): the first animator uploads to its ordinary
 * destination unless {@code boss_flags} bit 6 is set (a request: {@code bclr #6}, {@code bset #7} and a one-off VRAM
 * clear of that destination) or bit 7 is set (then it uploads to the boss region, the electricity's tiles at $470). The
 * flags are the boss RAM's, read and written through an {@link IntSupplier}/{@link IntConsumer} pair (cleared RAM
 * before the boss binds it).
 *
 * <p>{@code LoadShieldArt}/{@code LoadPowerupArt}, called first by every stage, belongs to the powerup object and is
 * not modelled here. Shipped {@code FixBugs = 0}: timers and frames start at 0, so every animator fires on the first
 * frame and shows its frame 1; {@code subq.b #1,timer; bpl} makes a reload value of N a period of N+1 frames.
 *
 * <p>This is the stage's registered pattern manager: it also serves {@code UpdateGlobalAnims}' ring clock
 * ({@link CdGlobalAnimations#currentRingFrame}), so the player's spark check ({@code tst.b stage_anim_frames+2},
 * src/objects/r6/player.asm:425-426) reads these frames, and it is the {@code pattern-animator} rewind owner. A
 * snapshot holds the three timer/frame slots and what each destination last received; restore re-uploads that art
 * (VRAM is not captured) and never writes {@code boss_flags}.
 */
final class WwzAnimatedTiles implements AnimatedPatternManager, StageRingAnimationFrameProvider,
        RewindSnapshottable<PatternAnimatorSnapshot> {
    private static final int TILE_BYTES = Pattern.PATTERN_SIZE_IN_ROM;

    private enum Shape { PLAIN, BLINK, BOSSGATE }

    private record Animator(boolean script, int tileCount, int destTile, Pattern[][] frames, int[] lengths,
                            int[] picks, int reload) { }

    private final Level level;
    private final Shape shape;
    private final List<Animator> animators = new ArrayList<>();
    private final byte[] timers = new byte[3];                 // stage_anim_timers (Level/_Definitions.inc)
    private final byte[] frames = new byte[3];                 // stage_anim_frames
    private final int[] blinkDurations = new int[2];
    private final IntSupplier bossFlags;                       // boss_flags (read)
    private final IntConsumer setBossFlags;                    // boss_flags (bclr #6 / bset #7)

    /** VRAM $8E00 ({@code move.w #$4E00,(a5)} with {@code dma_stack} $82, stage_gfx_animate_3c.asm:19-21): tile $470. */
    private static final int BOSS_REGION_TILE = 0x470;

    /** Destination content: never written by this owner, or the zero fill/clear; else a frame art index. */
    private static final int UNTOUCHED = -2;
    private static final int ZEROS = -1;
    /** Per animator, what its ordinary destination last received. */
    private final int[] displayed;
    // A rewind before a destination's first update also needs its original stage tiles.
    // Keep one copy at level load. Snapshots only need the last art indices.
    private final Pattern[][] initialTiles;
    private final Pattern[] initialBossTiles;
    /** BOSSGATE: what the boss region ($470) last received from the first animator. */
    private int bossRegionArt = UNTOUCHED;

    WwzAnimatedTiles(CdStagePayload payload, Level level, CdStageImage image) {
        this(payload, level, image, () -> 0, value -> { });
    }

    WwzAnimatedTiles(CdStagePayload payload, Level level, CdStageImage image, IntSupplier bossFlags,
                     IntConsumer setBossFlags) {
        this.level = level;
        this.bossFlags = bossFlags;
        this.setBossFlags = setBossFlags;
        this.shape = switch (payload) {
            case R61C, R62C -> Shape.BLINK;
            case R63C, R63D -> Shape.BOSSGATE;
            default -> Shape.PLAIN;
        };
        int highest = 0;
        for (WwzCatalogue.Row row : WwzCatalogue.rows(payload)) {
            switch (row.kind()) {
                case "anim_simple", "anim_script" -> {
                    Animator animator = read(image, row, row.kind().equals("anim_script"));
                    animators.add(animator);
                    highest = Math.max(highest, animator.destTile() + animator.tileCount());
                }
                case "blink" -> {
                    blinkDurations[0] = image.u8(row.a());     // R6StageGfxSpecialFrameDurations (scddisasm/src/r6/stage_gfx_animate_1c.asm:40-42)
                    blinkDurations[1] = image.u8(row.a() + 1);
                }
                default -> { }
            }
        }
        if (shape == Shape.BOSSGATE && !animators.isEmpty()) {
            highest = Math.max(highest, BOSS_REGION_TILE + animators.getFirst().tileCount());
        }
        level.ensurePatternCapacity(highest);
        displayed = new int[animators.size()];
        java.util.Arrays.fill(displayed, UNTOUCHED);
        initialTiles = new Pattern[animators.size()][];
        for (int i = 0; i < animators.size(); i++) {
            Animator a = animators.get(i);
            initialTiles[i] = loadTiles(a.destTile(), a.tileCount());
        }
        initialBossTiles = shape == Shape.BOSSGATE && !animators.isEmpty()
                ? loadTiles(BOSS_REGION_TILE, animators.getFirst().tileCount()) : null;
    }

    private Pattern[] loadTiles(int first, int count) {
        Pattern[] tiles = new Pattern[count];
        for (int i = 0; i < count; i++) {
            tiles[i] = new Pattern();
            tiles[i].copyFrom(level.getPattern(first + i));
        }
        return tiles;
    }

    static boolean hasAnimation(CdStagePayload payload) {
        return !WwzCatalogue.rows(payload, "anim_simple").isEmpty() || !WwzCatalogue.rows(payload, "anim_script").isEmpty();
    }

    private static Animator read(CdStageImage image, WwzCatalogue.Row row, boolean script) {
        int table = row.a();
        int longs = row.b() + 1;                               // move.w #n-1,d6 ; dbf copies n longwords
        int count = script ? image.u8(table) : image.u8(table + 1);
        int pointers = script ? table + 2 + 2 * count : table + 2;
        int tiles = longs * 4 / TILE_BYTES;
        int[] lengths = new int[count];
        int[] picks = new int[count];
        for (int i = 0; i < count; i++) {
            if (script) {
                lengths[i] = image.u8(table + 2 + 2 * i);      // move.b 2(a1,d0.w),(a2)
                picks[i] = (byte) image.u8(table + 3 + 2 * i); // move.b 3(a1,d0.w),d0 ; ext.w d0
            }
        }
        int frameCount = script ? 0 : count;
        if (script) {
            for (int pick : picks) frameCount = Math.max(frameCount, pick + 1);
        }
        Pattern[][] art = new Pattern[frameCount][tiles];
        for (int i = 0; i < frameCount; i++) {
            int source = image.offsetOf(image.u32(pointers + 4 * i));
            for (int tile = 0; tile < tiles; tile++) {
                art[i][tile] = new Pattern();
                art[i][tile].fromSegaFormat(image.slice(source + tile * TILE_BYTES, TILE_BYTES));
            }
        }
        return new Animator(script, tiles, row.c() / TILE_BYTES, art, lengths, picks,
                script ? 0 : image.u8(table));
    }

    /** {@code aniArtFrames+slot}: the frame of one animator (the spark tiles are slot 2). */
    int frame(int slot) {
        return frames[slot] & 0xFF;
    }

    @Override
    public int stageRingAnimationFrame() {
        return CdGlobalAnimations.currentRingFrame();
    }

    @Override
    public void update() {
        // VBlankPaletteFade (common/main.asm:951-962) omits AnimateStageGfx.
        if (shape == Shape.BOSSGATE) {
            var levels = GameServices.levelOrNull();
            if (levels != null && levels.getCurrentLevel() == level
                    && com.openggf.game.internal.StagePaletteWait.pending(levels) != null) return;
        }
        switch (shape) {
            case PLAIN -> {
                for (int slot = 0; slot < animators.size(); slot++) animate(slot);
            }
            case BLINK -> {
                animate(0);                                  // stage_gfx_animate_1c.asm:7-17
                timers[2]--;                                    // subq.b #1,stage_anim_timers+2 ; bmi.s (:20-21)
                if (timers[2] < 0) {
                    frames[2] ^= 1;                             // eori.b #1,stage_anim_frames+2 (:27)
                    timers[2] = (byte) blinkDurations[frames[2] & 1];   // (:28-30)
                }
                if (frames[2] != 0) {
                    animate(1);                              // R6StageGfxAfterSpecialFrame (:46-57), timer/frame slot 1
                } else {
                    display(1, ZEROS);                          // R6StageGfxClearSpecialTiles (:64-78)
                }
            }
            case BOSSGATE -> {
                int next = advance(0);                         // AnimateTilesSimple (stage_gfx_animate_3c.asm:9-10)
                if (next >= 0) {
                    int flags = bossFlags.getAsInt();
                    if ((flags & 0x40) != 0) {                  // bclr #6,boss_flags ; bne (:11-12)
                        setBossFlags.accept((flags & ~0x40) | 0x80);    // bset #7,boss_flags (:27)
                        // VRAM fill: $8F01 (increment 1), length $FF, $9780 (fill), address $4600, data 0 (:28-33);
                        // the fill covers the ordinary destination's $100 bytes (the animator's 8 tiles).
                        display(0, ZEROS);
                    } else if ((flags & 0x80) != 0) {           // upload to $8E00 (:13-21)
                        displayBoss(next);
                    } else {
                        display(0, next);                       // R6StageGfxBossPaletteUpload, $4600 (:44-51)
                    }
                }
                for (int slot = 1; slot < animators.size(); slot++) animate(slot);
            }
        }
    }

    /** One AnimateTilesSimple / AnimateStageGfxScript call plus its DMA when it updated. */
    private void animate(int slot) {
        int next = advance(slot);
        if (next >= 0) display(slot, next);
    }

    /** The frame to upload on this call, or -1 while the timer is still running. */
    private int advance(int slot) {
        Animator a = animators.get(slot);
        timers[slot]--;                                         // subq.b #1,(a2)
        if (timers[slot] >= 0) return -1;                    // bpl: No update
        int frame = (frames[slot] & 0xFF) + 1;                  // addq.b #1,d0
        if (a.script()) {
            if (frame >= a.lengths().length) frame = 0;         // cmp.b (a1),d0 ; bcs (Scripted.asm:28-30)
            timers[slot] = (byte) a.lengths()[frame];           // move.b 2(a1,d0.w),(a2) (:36)
        } else {
            timers[slot] = (byte) a.reload();                   // move.b (a1),(a2) (Simple.asm:24)
            if (frame >= a.frames().length) frame = 0;          // cmp.b 1(a1),d0 ; bcs (:29-31)
        }
        frames[slot] = (byte) frame;
        return a.script() ? a.picks()[frame] : frame;
    }

    private void display(int slot, int art) {
        displayed[slot] = art;
        Animator animator = animators.get(slot);
        upload(animator.destTile(), art == UNTOUCHED ? initialTiles[slot]
                : art == ZEROS ? null : animator.frames()[art], animator.tileCount());
    }

    private void displayBoss(int art) {
        bossRegionArt = art;
        upload(BOSS_REGION_TILE, art == UNTOUCHED ? initialBossTiles : animators.getFirst().frames()[art],
                initialBossTiles.length);
    }

    /** A null source clears the window, as in R6StageGfxClearSpecialTiles. */
    private void upload(int first, Pattern[] source, int count) {
        GraphicsManager graphics = GameServices.graphics();
        boolean textures = graphics != null && graphics.isGlInitialized();
        boolean batch = textures && PatternAtlasInternalAccess.beginEmbeddedBatch(graphics);
        try {
            for (int i = 0; i < count; i++) {
                Pattern dest = level.getPattern(first + i);
                if (source == null) dest.clear();
                else dest.copyFrom(source[i]);
                if (textures) graphics.updatePatternTexture(dest, first + i);
            }
        } finally {
            if (batch) graphics.endPatternAtlasBatch();
        }
    }

    @Override
    public String key() {
        return "pattern-animator";
    }

    /** The third slot doubles as the blink clock. Only the first animator can reach the boss window. */
    @Override
    public PatternAnimatorSnapshot capture() {
        var slots = new PatternAnimatorSnapshot.HandlerCounter[timers.length];
        for (int i = 0; i < timers.length; i++) {
            int art = i < displayed.length ? displayed[i] : UNTOUCHED;
            slots[i] = new PatternAnimatorSnapshot.HandlerCounter(timers[i], frames[i], art);
        }
        return new PatternAnimatorSnapshot(new PatternAnimatorSnapshot.ScriptCounter[0], slots,
                initialBossTiles == null ? null : new byte[]{(byte) bossRegionArt});
    }

    /** Repaint without ticking the timers or repeating the boss flag writes. */
    @Override
    public void restore(PatternAnimatorSnapshot snapshot) {
        var slots = snapshot.handlerCounters();
        for (int i = 0; i < timers.length; i++) {
            timers[i] = (byte) slots[i].slot0();
            frames[i] = (byte) slots[i].slot1();
            if (i < displayed.length) display(i, slots[i].slot2());
        }
        if (initialBossTiles != null) displayBoss(snapshot.extra()[0]);
    }
}
