package com.openggf.game.soniccd.objects.ttz;

import com.openggf.game.PlayableEntity;
import com.openggf.game.soniccd.objects.common.CdAnimator;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.ReevaluatingSolidObject;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.RewindRecreateContext;

import java.util.List;

/**
 * Geyser, object $2A in R41A ({@code GeyserObject}, objects/r4/geyser.asm:3-130): a water column on the surface (tile
 * $6300, priority 1, $40 wide, $78 tall) that stays at {@code water_y - $30}, animates, and is top-solid. Every
 * 16 frames ({@code addi.b #$10,oVar3B} carries) it throws a drop ({@link Drop}, the same ID with subtype $FF, frame
 * 5) from one of the first four rows of {@code word_20D250} (the kind counter is masked with 3). Drops fly
 * on {@code (xSpeed, ySpeed)} with ySpeed gaining 8 a frame and delete when the byte {@code oVar3B} carries
 * again after counting up by 2 (about 128 frames).
 */
@com.openggf.level.objects.CameraRelativeDraw(com.openggf.level.objects.CameraRelativeDraw.Use.CULL_ONLY)
public final class ObjGeyser extends TtzObject implements ReevaluatingSolidObject, ObjectVisualFacing.NonDirectional {
    /** word_20D250 (objects/r4/geyser.asm:82-92): x offset, y offset, x speed, y speed. */
    private static final int[][] DROPS = {
            {-0x28, -0x48, -0x20, -0x80}, {8, -0x48, 0x20, -0x80}, {0x28, -0x48, 0x40, -0x80}, {-8, -0x48, -0x40, -0x80},
            {-0x28, -0x48, 0, -0x80}, {-8, -0x48, 0, -0x80}, {8, -0x48, 0, -0x80}, {0x28, -0x48, 0, -0x80}};

    private int routine;
    private int timer;        // oVar3B
    private int kind;         // oVar3A
    private transient CdAnimator animator;
    private final CdAnimator.StageRewind rewindAnimation =
            new CdAnimator.StageRewind(() -> artProvider().image(), () -> animator, restored -> animator = restored);
    private int mapFrame;

    public ObjGeyser(ObjectSpawn spawn) {
        super(spawn, "Geyser");
    }

    @Override protected boolean despawnsByCheckObjDespawn() { return true; }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (routine == 0) {
            // GeyserObject_0_Routine0 (objects/r4/geyser.asm:30-34) changes only the dry palette.
            var line = services().levelManager().getCurrentLevel().getPalette(3);
            byte[] colors = new byte[32];
            for (int i = 0; i < 16; i++) {
                int word = switch (i) {
                    case 7 -> 0x646;
                    case 8 -> 0xA8A;
                    case 9 -> 0xEEE;
                    default -> com.openggf.game.palette.PaletteWriteSupport.segaWordFromColor(line.getColor(i));
                };
                colors[i * 2] = (byte) (word >> 8);
                colors[i * 2 + 1] = (byte) word;
            }
            services().updatePalette(3, colors);
            routine = 2;
            priority = 1;
            tileWord = TtzObjectArt.GEYSER_TILE;
            width = 0x20;
            yRadius = 0x3C;
            animator = TtzObjectArt.animator(artProvider(), "geyserAnimations", 0);
        }
        timer += 0x10;                                       // sub_20D1FA (objects/r4/geyser.asm:54-77)
        if (timer > 0xFF) {
            timer &= 0xFF;
            int[] d = DROPS[kind & 3];
            spawnChild(new Drop(x + d[0], y + d[1], d[2], d[3], kind & 3));
            kind = (kind + 1) & 0xFF;
        }
        if (animator != null) {
            animator.step();
            mapFrame = animator.mapFrame();
        }
        y = (waterY() - 0x30) & 0xFFFF;
        solidObject(Entry.TOP);                              // loc_20D190
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (routine == 0) return;
        drawSheet(TtzObjectArt.GEYSER, mapFrame, false, false);
    }

    /** A thrown drop (loc_20D290 and GeyserObject_0_Routine4, objects/r4/geyser.asm:94-127): a free-flying frame-5 sprite. */
    @com.openggf.level.objects.CameraRelativeDraw(com.openggf.level.objects.CameraRelativeDraw.Use.CULL_ONLY)
    static final class Drop extends TtzObject implements ObjectVisualFacing.NonDirectional, RewindRecreatable {
        private int xFixed;
        private int yFixed;
        private int xVel;
        private int yVel;
        private int counter;
        private transient CdAnimator animator;
        private final CdAnimator.StageRewind rewindAnimation =
                new CdAnimator.StageRewind(() -> artProvider().image(), () -> animator, restored -> animator = restored);
        private int mapFrame = 5;

        Drop(int x, int y, int xVel, int yVel, int kind) {
            super(childSpawn(x, y, 0x2A, 0xFF, 0), "GeyserDrop");
            this.xFixed = x << 16;
            this.yFixed = y << 16;
            this.xVel = xVel;
            this.yVel = yVel;
            this.priority = 3;
            this.width = 0x10;
            this.yRadius = 0x10;
            this.tileWord = TtzObjectArt.GEYSER_TILE;
        }

        /** A restore rebuilds the drop alone: it reads nothing of the geyser after loc_20D290 sets it up. */
        private Drop(ObjectSpawn spawn) {
            this(spawn.x(), spawn.y(), 0, 0, 0);
        }

        @Override
        public Drop recreateForRewind(RewindRecreateContext ctx) {
            return new Drop(ctx.spawn());
        }

        @Override protected boolean despawnsByCheckObjDespawn() { return true; }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (animator == null) animator = TtzObjectArt.animator(artProvider(), "geyserAnimations", 1);
            counter += 2;                                    // addq.b #2,obj.var_3b(a0); bcs -> DeleteObject
            if (counter > 0xFF) { setDestroyed(true); return; }
            xFixed += xVel << 8;
            yFixed += yVel << 8;
            x = xFixed >> 16;
            y = yFixed >> 16;
            yVel += 8;
            if (animator != null) {
                animator.step();
                mapFrame = animator.mapFrame();
            }
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            drawSheet(TtzObjectArt.GEYSER, mapFrame, false, false);
        }
    }
}
