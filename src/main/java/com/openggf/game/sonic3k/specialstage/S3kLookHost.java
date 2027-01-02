package com.openggf.game.sonic3k.specialstage;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.specialstage.look.LookHost;
import com.openggf.game.specialstage.look.LookImage;
import com.openggf.game.specialstage.look.LookImages;
import com.openggf.graphics.GraphicsManager;

import java.util.Arrays;
import java.util.Comparator;

import static com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageConstants.*;
import static com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageRenderer.SCREEN_HEIGHT;
import static com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageRenderer.SCREEN_WIDTH;

/** Reads the finished update. Only the few numbers which move need a history. */
final class S3kLookHost extends LookHost<S3kLookFrame> {
    private final Sonic3kSpecialStageManager stage;
    private S3kLookMotion motion = new S3kLookMotion();
    private final LookImages images = new LookImages();
    private final LookImage[] pictures = new LookImage[16 * 16 * 3];
    private Sonic3kSpecialStageRenderer renderer;
    private Sonic3kSpecialStagePalette exitColours;

    S3kLookHost(Sonic3kSpecialStageManager stage) {
        super(1, SCREEN_HEIGHT, S3kPlainLook::new, S3kModernLook::new);
        this.stage = stage;
    }

    @Override protected String choice() {
        return GameServices.configuration().getString(SonicConfiguration.S3K_SPECIAL_STAGE_DISPLAY);
    }

    boolean draw(GraphicsManager graphics, Sonic3kSpecialStageRenderer renderer) {
        if (!canDraw(graphics)) return false;
        this.renderer = renderer;
        boolean drawn = draw(graphics, stage.isEntryPresentationReady(), stage.getSpecialStageViewport().logicalWidth());
        // After the first switch, keep the clock in step even while Original
        // is on screen. A later change while paused must hold this tick's view.
        if (!drawn && motion.newest() != null) motion.show(now());
        return drawn;
    }

    void afterUpdate() {
        if (following() && renderer != null) sample();
    }

    void paused(boolean paused) {
        motion.paused(paused);
    }

    void rewind() {
        exitColours = null;
        motion.reset();
    }

    @Override public void close(GraphicsManager graphics) {
        super.close(graphics);
        renderer = null;
        exitColours = null;
        images.clear();
        Arrays.fill(pictures, null);
        motion = new S3kLookMotion();
    }

    private void sample() {
        var player = stage.getPlayer();
        long tick = stage.pacingOwner().captureSamples();
        int angle = player.getAngle();
        double east = Math.sin(angle * Math.PI / 128);
        motion.accept(new S3kLookMotion.View(tick,
                S3kLookMotion.position(player.getXPos(), east * east),
                S3kLookMotion.position(player.getYPos(), 1 - east * east),
                angle, stage.getBackground().getVScroll(),
                renderer.projectedPlayerY(player.getJumpHeight(), 0),
                renderer.projectedPlayerY(stage.getTailsJumpHeight(), -0x20),
                stage.getClearTimer(), renderer.bannerOffset(stage)), now());
        for (int i = 0; i < GRID_CELL_COUNT; i++) {
            if (stage.getGrid().getCellByIndex(i) == CELL_TOUCHED) motion.touched(i, stage.touchAge(i));
        }
    }

    @Override protected LookImage sky(GraphicsManager graphics) {
        images.use(graphics);
        return renderer.stars(images);
    }

    @Override protected S3kLookFrame frame(GraphicsManager graphics) {
        if (motion.newest() == null || motion.newest().update() != stage.pacingOwner().captureSamples()) sample();
        images.use(graphics);
        var frame = new S3kLookFrame(motion.show(now()), stage.lookPalette().firstCheckerColour());
        frame.time = (motion.newest().update() + motion.fraction()) / 60;
        frame.ringTurn = stage.ringTurn(motion.fraction());
        frame.whiteSteps = stage.whiteSteps();
        cells(frame);
        renderer.peopleAndSigns(stage, images, frame);
        return frame;
    }

    @Override protected void colours(GraphicsManager graphics, S3kLookFrame frame) {
        if (frame.whiteSteps > 0 && exitColours == null) exitColours = stage.exitColours();
        var paint = frame.whiteSteps > 0 ? exitColours : stage.lookPalette();
        images.colours(graphics, frame, paint.getPalettes());
        if (frame.whiteSteps > 0 && frame.fade == S3kLookFrame.Fade.NONE) {
            frame.fade = S3kLookFrame.Fade.TO_WHITE;
            frame.fadeProgress = frame.whiteSteps / 21f;
        }
    }

    private void cells(S3kLookFrame frame) {
        var view = frame.view;
        var ball = S3kSpecialStageBall.at(view.angle());
        var grid = stage.getGrid();
        int side = stage.getSpecialStageViewport().outerOriginX();
        double speed = Math.max(1, stage.getPlayer().getRate() / (double) INITIAL_RATE);
        int left = (int) Math.floor(view.x()) - GRID_SIZE / 2;
        int top = (int) Math.floor(view.y()) - GRID_SIZE / 2;
        for (int y = top; y < top + GRID_SIZE; y++) for (int x = left; x < left + GRID_SIZE; x++) {
            int index = (y & GRID_MASK) * GRID_SIZE + (x & GRID_MASK);
            int type = grid.getCellByIndex(index);
            if (type <= CELL_EMPTY || type > CELL_SUPER_EMERALD) continue;
            var p = ball.cell(x - view.x(), view.y() - y);
            if (p.depth() <= 0 || p.y() > SCREEN_HEIGHT + 17) continue;
            double sx = (p.x() - 160) * view.spread() + 160, sy = p.y() - view.clear();
            if (sx < -side - 17 || sx >= SCREEN_WIDTH + side + 17 || sy < -17) continue;
            int size = Math.clamp((p.word() >> 2) - 6, 0, 15);
            // Leave room for the part of a dot added by continuous scaling.
            if (p.hidden(S3kSpecialStageSides.radius(size) + 1)) continue;
            int ring = type == CELL_RING ? stage.getRingAnimFrame() : 0;
            int key = (type * 3 + ring) * 16 + size;
            LookImage image = pictures[key];
            if (image == null) pictures[key] = image = renderer.cellPicture(images, type, size, ring);
            if (image == null) continue;
            int age = type >= CELL_RING_ANIM_1 && type <= CELL_TOUCHED ? stage.touchAge(index) : 0;
            frame.cells.add(new S3kLookFrame.Cell(index, type, (float) sx, (float) sy, scale(type, p.depth(), size), p.facing(),
                    image, (float) radius(type, p.depth()), (float) motion.change(type, index, age, speed)));
        }
        frame.cells.sort(Comparator.comparingDouble(S3kLookFrame.Cell::facing));
    }

    /** Grow continuously, changing to the next drawing where the ROM does. */
    static float scale(int type, double depth, int size) {
        if (type != CELL_BLUE && type != CELL_TOUCHED && type != CELL_RED && type != CELL_BUMPER && type != CELL_SPRING) {
            return 1;
        }
        return (float) (radius(depth) / S3kSpecialStageSides.radius(size));
    }

    static double radius(double depth) {
        // A frame lasts four depth words. Centre each drawing in its range.
        // The six smallest slots form pairs, so lose a pixel every two slots there.
        double level = Math.clamp(depth / 64 - 6.5, -1, 14.5);
        return level <= 9.5 ? 16 - level : 6.5 - (level - 9.5) * .5;
    }

    static double radius(int type, double depth) {
        // Map_SStageSuperEmerald (sonic3k.asm:13472-13473). Undoing perspective
        // at the middle of each size range gives a half-width of about 38 world units.
        if (type == CELL_SUPER_EMERALD) return 38 * S3kSpecialStageBall.FOCAL / depth;
        // Map_SStageChaosEmerald (sonic3k.asm:13470-13471). Two dots smaller on
        // each side than a sphere. The last two sizes have their own drawings
        // again, four and two dots across. Carry that slope down to zero.
        if (type == CELL_CHAOS_EMERALD) return Math.max(0, Math.min(radius(depth) - 2, 22.5 - depth / 64));
        return radius(depth);
    }
}
