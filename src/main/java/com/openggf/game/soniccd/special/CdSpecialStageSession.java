package com.openggf.game.soniccd.special;

import com.openggf.configuration.WidescreenAspect;
import com.openggf.game.SpecialStageViewport;
import com.openggf.game.soniccd.program.CdProgramScreenRenderer.Sprite;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static com.openggf.game.soniccd.special.CdSpecialStageTitleCard.TEXT_START;
import static com.openggf.game.soniccd.special.CdSpecialStageTitleCard.TEXT_STEP;

/**
 * The special stage's frame loop: the main-CPU program's {@code MainLoop} (Main.asm:174-231)
 * pacing the sub-CPU updates of {@link CdSpecialStage}.
 *
 * <p><b>Pacing.</b> Each loop pass starts one stage update ({@code UpdateStage}, Main.asm:
 * 2137-2156) and waits three V-blanks (routines 0/2, 1/3 and 4; Main.asm:179-194, 207-222)
 * before collecting the update's output ({@code GetSubCPUData}, scddisasm/src/Special Stage/Main.asm:3207-3233). The game
 * therefore runs at one update per three frames (20 per second), the reason the timer counts
 * 60 / 3 updates per second ({@code UpdateTimer}, scddisasm/src/Special Stage/Sub.asm:1724-1727). The wait for the graphics
 * operation ({@code .WaitGfx}, Sub.asm:305-307) completes inside those three frames.
 *
 * <p><b>Input.</b> The controller is read in the first V-blank of each pass
 * ({@code VInt_CopyStage1_1}/{@code 2_1}, scddisasm/src/Special Stage/Main.asm:921-944), and the next pass's update reads
 * that value ({@code ObjSonic}, Sonic/Main.asm:55-59). Native SS1 confirms it: across 285
 * updates of the stage-select demo, update n read demo byte n - 2 (update 0 runs before the loop,
 * Main.asm:146). In temporary non-secret mode the read is replaced by demo input
 * ({@code RunDemo}, scddisasm/src/Special Stage/Main.asm:3638-3655) until Start is pressed.
 *
 * <p><b>Floor display.</b> The floor rendered in update n is collected at the end of pass n,
 * copied into the hidden buffer during pass n + 1 and shown from the first V-blank of pass n + 2
 * ({@code ShowStageBuf1}/{@code 2}, scddisasm/src/Special Stage/Main.asm:1022-1062).
 */
public final class CdSpecialStageSession {
    /** Frames per update: the three V-blanks of one {@code MainLoop} pass. */
    public static final int FRAMES_PER_UPDATE = 3;
    static final int TEXT_EXIT = WidescreenAspect.SUPER_32_9.pixelWidth() / 2 + 256;
    /** {@code FadeFromWhite}: three channels of eight steps, one V-blank each (scddisasm/src/Special Stage/Main.asm:2493-2525). */
    static final int FADE_IN_FRAMES = 1 + 3 * 8;

    private final CdSpecialStage stage;
    private final byte[] demo;
    private int demoCursor;
    private boolean demoActive;
    private int latchedHold;
    private int latchedTap;
    private int previousHold;
    private int frame;
    private int phase;
    private int fadeFrames;
    private boolean recordedFadeLagPending;
    private boolean ended;
    private final byte[] collected = new byte[CdStampFloor.IMAGE_WIDTH * CdStampFloor.IMAGE_HEIGHT];
    private final byte[][] buffers = new byte[2][CdStampFloor.IMAGE_WIDTH * CdStampFloor.IMAGE_HEIGHT];
    // Buffer 1 is index 0, buffer 2 index 1. Odd passes (V-blank routines 0, 1) show buffer 2
    // and fill buffer 1; even passes (routines 2, 3) the reverse (Main.asm:909-953).
    private int shownBuffer;
    private int pass;
    private int fillBuffer;
    private CdSpecialStageFloorSides projectedSides;
    private CdSpecialStageFloorSides collectedSides;
    private final CdSpecialStageFloorSides[] floorSides = new CdSpecialStageFloorSides[2];
    private List<Sprite> projectedWide = List.of(), collectedWide = List.of(), shownWide = List.of();
    private int textX;

    public CdSpecialStageSession(CdSpecialStageAssets assets, CdSpecialStageEntry entry) throws IOException {
        this(assets, entry, CdSpecialStageScreen.WIDTH);
    }

    CdSpecialStageSession(CdSpecialStageAssets assets, CdSpecialStageEntry entry, int logicalWidth) throws IOException {
        this(assets, entry, logicalWidth, new CdLookPose.History());
    }

    /** @param poses sees every update from the one that runs before the fade */
    CdSpecialStageSession(CdSpecialStageAssets assets, CdSpecialStageEntry entry, int logicalWidth, CdLookPose.History poses)
            throws IOException {
        Objects.requireNonNull(entry, "entry");
        this.stage = new CdSpecialStage(assets, entry.stageId(), entry.flags(), entry.timeStones());
        this.demo = entry.flags().demoInput() ? assets.demo(entry.stageId() == 5 ? 5 : 0) : null;
        // Start (Main.asm:146-170): one update renders the first floor, then the fade from white.
        this.screen = new CdSpecialStageScreen(assets, entry.stageId(), entry.flags());
        poses.before(this);
        update(0, 0, logicalWidth);
        stage.finishUpdate(0);
        poses.updated(this);
        collect();
        fadeFrames = FADE_IN_FRAMES;
    }

    private final CdSpecialStageScreen screen;
    private List<CdSpecialSprites.Entry> collectedSprites = List.of();
    private final byte[] collectedArt = new byte[0x300];
    private final List<CdSpecialSound> pendingSounds = new ArrayList<>();

    /** FM requests collected since the last call ({@code PlaySubFMSounds}, scddisasm/src/Special Stage/Main.asm:2686-2696). */
    public List<CdSpecialSound> takeSounds() {
        List<CdSpecialSound> out = List.copyOf(pendingSounds);
        pendingSounds.clear();
        return out;
    }

    /** {@code GetSubCPUData} (scddisasm/src/Special Stage/Main.asm:3207-3233): the image, sprites, scroll flags and Sonic's art. */
    private void collect() {
        System.arraycopy(stage.image(), 0, collected, 0, collected.length);
        collectedSides = projectedSides;
        collectedWide = projectedWide;
        screen.scrollFlags = stage.scrollFlags;
        stage.scrollFlags = 0;
        collectedSprites = List.copyOf(stage.spriteEntries());
        pendingSounds.addAll(stage.sounds());
        System.arraycopy(stage.sonicArt, 0, collectedArt, 0, collectedArt.length);
    }

    /**
     * A V-blank running routine 0 or 2 ({@code VInt_CopyStage1_1}/{@code 2_1}, scddisasm/src/Special Stage/Main.asm:921-944):
     * palette upload, show one buffer, scroll copy, the first half of the floor into the other.
     */
    private void vblankFirst(int show) {
        screen.vblankPalette();
        shownBuffer = show;
        fillBuffer = show ^ 1;
        screen.showBuffer(show);
        screen.copyHScroll();
        System.arraycopy(collected, 0, buffers[fillBuffer], 0, collected.length / 2);
        screen.copyFloor(collected, fillBuffer, 0);
        // The other buffer stays hidden until both parts of its native floor have been copied.
        floorSides[fillBuffer] = collectedSides;
    }

    /**
     * Advances one 60 Hz frame with the pad state of this frame (held and newly pressed,
     * Genesis bit order: Start, A, C, B, Right, Left, Down, Up from bit 7).
     */
    public void frame(int padHold) {
        frame(padHold, CdSpecialStageScreen.WIDTH);
    }

    void frame(int padHold, int logicalWidth) {
        if (ended) return;
        frame++;
        if (recordedFadeLagPending) {
            // VInt_Lag (Special Stage/Main.asm:999-1007) does not publish
            // the palette, read the controller or finish the pending VSync.
            recordedFadeLagPending = false;
            return;
        }
        if (fadeFrames > 0) {
            // PrepFadeFromWhite then a VSync, then FadeFromWhite's 24 steps (Main.asm:162-166, 2493-2565);
            // each step's V-blank runs routine 0 (vintRoutine is cleared, Main.asm:92-97).
            int step = FADE_IN_FRAMES - fadeFrames;
            if (step == 0) screen.prepFadeFromWhite();
            else screen.fadeFromWhiteStep(step - 1);
            vblankFirst(1);
            readController(padHold);
            if (--fadeFrames == 0) {
                demoActive = demo != null; // Main.asm:168
            }
            return;
        }
        // A frame is one V-blank followed by the main-loop code that runs until the next VSync.
        switch (phase) {
            case 0 -> {
                // MainLoop requests UpdateStage after the preceding VSync.
                // SPSS publishes the new object state on the next physical row
                // (Special Stage/Main.asm:166-189,196-210; Sub.asm:276-303).
                passStart(logicalWidth);
                vblankFirst((pass & 1) != 0 ? 1 : 0);    // routine 0/2 (Main.asm:921-944)
                readController(padHold);
                // The sub-CPU's end checks see this read; the main CPU acts after the pass's waits.
                if (stage.finishUpdate(latchedHold)) endAfterPass = true;
                // DrawRingCount, DrawUFOCount, LoadTimeStonePal, BGScroll2 (Main.asm:184-189).
                screen.drawRingsAndUfos(stage.rings(), stage.ufoCount());
                screen.loadTimeStonePalette(stage.ufoCount());
                screen.bgScroll(2, endAfterPass);
            }
            case 1 -> {
                // Routine 1/3 (Main.asm:930-953), then DrawTimer and BGScroll3 (Main.asm:191-192).
                screen.vblankPalette();
                screen.copyHScrollSects();
                System.arraycopy(collected, collected.length / 2, buffers[fillBuffer], collected.length / 2,
                        collected.length / 2);
                screen.copyFloor(collected, fillBuffer, 1);
                screen.copySprites(collectedSprites, collectedArt); // CopySprites (scddisasm/src/Special Stage/Main.asm:1013-1016)
                shownWide = collectedWide;
                screen.paletteCycle();
                screen.drawTimer(stage.timer());
                screen.bgScroll(3, endAfterPass);
            }
            default -> {
                screen.vblankPalette();                // routine 4 (Main.asm:957-959)
                screen.copyHScrollSects();
                if (endAfterPass) {
                    ended = true;
                    return;
                }
                collect();                             // GetSubCPUData (Main.asm:196-201)
                phase = 0;
                return;
            }
        }
        phase++;
    }

    /** Run one physical frame with a qualified entry-fade VInt_Lag admission. */
    public void serviceRecordedFadeLag(Runnable frameStep) {
        if (!fadingIn() || frame == 0 || recordedFadeLagPending) {
            throw new IllegalStateException("Special-stage entry fade cannot service recorded lag");
        }
        recordedFadeLagPending = true;
        try {
            frameStep.run();
            if (recordedFadeLagPending) {
                throw new IllegalStateException("Recorded special-stage fade lag was not serviced");
            }
        } finally {
            recordedFadeLagPending = false;
        }
    }

    /** {@code MainLoop}'s head (Main.asm:176-180): start the sub-CPU update, scroll section 1. */
    private void passStart(int logicalWidth) {
        update(latchedHold, latchedTap, logicalWidth);
        screen.bgScroll(1, false);
        pass++;
    }

    private void update(int hold, int tap, int width) {
        boolean wide = width > SpecialStageViewport.NATIVE_WIDTH;
        var sides = wide ? new CdSpecialSprites.Sides(width, !stage.stageInactive()) : null;
        var title = stage.titleCard();
        boolean writingText = title.textAlive;
        // Keep the deleted text moving in its old place in the draw order. No object lives
        // longer in the stage. Even a signed byte's largest left offset is then out of sight.
        if (!writingText && textX < TEXT_EXIT) {
            textX += TEXT_STEP;
            if (wide) stage.sprites().title(sides, title.textSprite, textX);
        }
        stage.sprites().collectSides(sides);
        try {
            stage.update(hold, tap);
        } finally {
            stage.sprites().collectSides(null);
        }
        if (writingText) textX = title.textX - 128;
        projectedSides = CdSpecialStageFloorSides.project(stage, width);
        projectedWide = wide ? sides.picture() : List.of();
    }

    int titleX() { return textX; }

    /** How long until CopySprites first shows the card, two waits after the fade. Recorded lag holds it up. 0 from then on. */
    int waitsForTitle() { return pass == 0 ? fadeFrames + 2 : pass == 1 && phase == 1 ? 1 : 0; }

    List<Sprite> wideSprites(int width) {
        int waits = waitsForTitle();
        if (waits == 0) return shownWide;
        // Work backwards from there, one 32-dot step per pass.
        var sides = new CdSpecialSprites.Sides(width, false);
        stage.sprites().title(sides, stage.titleCard().textSprite, TEXT_START + (waits - 1) / FRAMES_PER_UPDATE * TEXT_STEP);
        return sides.picture();
    }

    private boolean endAfterPass;

    /** {@code ReadController} (scddisasm/src/Special Stage/Main.asm:3562-3608) with {@code RunDemo} (scddisasm/src/Special Stage/Main.asm:3638-3655). */
    private void readController(int pad) {
        int value = pad & 0xFF;
        if (stage.flags().demoInput()) {
            if ((value & 0x80) != 0) {
                demoActive = false;
            } else if (demoActive) {
                value = demoCursor < demo.length ? demo[demoCursor] & 0xFF : 0;
                demoCursor++;
            }
        }
        latchedTap = value & ~previousHold & 0xFF;
        latchedHold = value;
        previousHold = value;
    }

    public CdSpecialStage stage() { return stage; }
    public CdSpecialStageScreen screen() { return screen; }
    public boolean ended() { return ended; }
    public int frameCount() { return frame; }
    public int phase() { return phase; }
    public boolean fadingIn() { return fadeFrames > 0; }

    /** How many colours the fade from white has finished: red, then green, then blue. At 0 everything is still white. */
    float fadedIn() {
        // The first wait shows the white palette, and so does a colour's first step of eight.
        int step = FADE_IN_FRAMES - 2 - fadeFrames;
        return step < 0 ? 0 : step / 8 + step % 8 / 7f;
    }
    /** The floor image on screen this frame (row-major 256 x 96 colour indices, palette line 1). */
    public byte[] displayedFloor() { return buffers[shownBuffer]; }
    byte[] pendingSonicArt() { return phase == 1 ? collectedArt : stage.sonicArt; }

    CdSpecialStageFloorSides displayedFloorSides() { return floorSides[shownBuffer]; }

    /** The exit contract for the program-flow owner. */
    public CdSpecialStageResult result() {
        if (!ended) throw new IllegalStateException("The special stage has not ended");
        return CdSpecialStageResult.of(stage);
    }

    State capture() { return new State(
            buffers[0], buffers[1], collectedSprites, List.copyOf(pendingSounds), demoCursor, latchedHold,
            latchedTap, previousHold, frame, phase, fadeFrames, shownBuffer, pass, fillBuffer, demoActive, ended,
            endAfterPass, collected, collectedArt, stage.capture(), screen.capture(),
            new Sides(projectedSides, collectedSides, floorSides[0], floorSides[1],
                    projectedWide, collectedWide, shownWide, textX)); }
    void restore(State s) {
        CdStampFloor.restoreImage(s.buffer0, buffers[0]);
        CdStampFloor.restoreImage(s.buffer1, buffers[1]);
        collectedSprites = s.collectedSprites();
        pendingSounds.clear();
        pendingSounds.addAll(s.pendingSounds());
        demoCursor = s.demoCursor();
        latchedHold = s.latchedHold();
        latchedTap = s.latchedTap();
        previousHold = s.previousHold();
        frame = s.frame();
        phase = s.phase();
        fadeFrames = s.fadeFrames();
        shownBuffer = s.shownBuffer();
        pass = s.pass();
        fillBuffer = s.fillBuffer();
        demoActive = s.demoActive();
        ended = s.ended();
        endAfterPass = s.endAfterPass();
        CdStampFloor.restoreImage(s.collected, collected);
        System.arraycopy(s.collectedArt, 0, collectedArt, 0, collectedArt.length);
        stage.restore(s.stage());
        screen.restore(s.screen());
        Sides sides = s.sides();
        projectedSides = sides.projected();
        collectedSides = sides.collected();
        floorSides[0] = sides.floor0();
        floorSides[1] = sides.floor1();
        projectedWide = sides.projectedWide();
        collectedWide = sides.collectedWide();
        shownWide = sides.shownWide();
        textX = sides.textX();
    }

    /** Width-dependent pictures at each hand-off. The lists and packed floor tiles are immutable. */
    record Sides(CdSpecialStageFloorSides projected, CdSpecialStageFloorSides collected,
                 CdSpecialStageFloorSides floor0, CdSpecialStageFloorSides floor1,
                 List<Sprite> projectedWide, List<Sprite> collectedWide, List<Sprite> shownWide, int textX) {}
    record State(
            byte[] buffer0, byte[] buffer1, List<CdSpecialSprites.Entry> collectedSprites,
            List<CdSpecialSound> pendingSounds, int demoCursor, int latchedHold, int latchedTap,
            int previousHold, int frame, int phase, int fadeFrames, int shownBuffer, int pass, int fillBuffer,
            boolean demoActive, boolean ended, boolean endAfterPass, byte[] collected, byte[] collectedArt,
            CdSpecialStage.State stage, CdSpecialStageScreen.State screen,
            Sides sides) {
        State {
            // Stage, collection and each half-written buffer can hold different images.
            buffer0 = CdStampFloor.packPixels(buffer0);
            buffer1 = CdStampFloor.packPixels(buffer1);
            collectedSprites = List.copyOf(collectedSprites); pendingSounds = List.copyOf(pendingSounds);
            collected = CdStampFloor.packPixels(collected);
            collectedArt = collectedArt.clone();
        }
        @Override public byte[] buffer0() { return CdStampFloor.copyImage(buffer0); }
        @Override public byte[] buffer1() { return CdStampFloor.copyImage(buffer1); }
        @Override public byte[] collected() { return CdStampFloor.copyImage(collected); }
        @Override public byte[] collectedArt() { return collectedArt.clone(); }
    }
}
