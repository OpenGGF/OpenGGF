package com.openggf.game.sonic3k.objects.badniks;

import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.level.objects.*;
import com.openggf.graphics.GLCommand;
import java.util.List;

/** SKL $95: Obj_Sandworm ($8EA6A), body chain, sand warning and splash slots. */
public final class SandwormBadnikInstance extends AbstractS3kBadnikInstance
        implements SpawnRewindRecreatable, ObjectVisualFacing.Source, RomObjectCodePointerProvider {
    private static final int SANDWORM_CODE_WORD = 0x0008;
    private static final int DELETE_CURRENT_SPRITE_CODE_WORD = 0x0001;

    @Override public ObjectVisualFacing.Basis nativeFacing() {
        return facingLeft ? ObjectVisualFacing.Basis.LEFT : ObjectVisualFacing.Basis.RIGHT;
    }

    private int routine;
    private int timer;
    private int homeY;
    private boolean waiting = true;
    private boolean placeholderSubmitted;
    private boolean placeholderRenderedOnscreen;
    private boolean deletePending;
    public SandwormBadnikInstance(ObjectSpawn spawn) {
        super(spawn, "Sandworm", Sonic3kObjectArtKeys.SANDWORM, 0, 5);
    }
    @Override protected void updateMovement(int vIntRunCount, PlayableEntity player) {
        if (deletePending) {
            ObjectLifetimeOps.destroyRespawnableOffscreen(this);
            return;
        }
        if (waiting) {
            // Obj_WaitOffscreen/loc_85AD2 queues a $20-by-$20 placeholder; only the
            // previous Render_Sprites on-screen bit releases the saved entry
            // (loc_85B02), which returns so loc_8EA88 first runs on the next pass.
            if (placeholderRenderedOnscreen) { waiting = false; placeholderSubmitted = false; }
            else if (!isInRange()) ObjectLifetimeOps.destroyRespawnableOffscreen(this);
            else placeholderSubmitted = true;
            return;
        }
        updateSandworm();
        // Obj_Sandworm (sonic3k.asm:194953-194959) ends in Sprite_CheckDeleteTouch
        // (sonic3k.asm:179103-179110). loc_85088 (sonic3k.asm:179039-179048)
        // marks the parent before later children run and leaves its slot occupied.
        if (!isInRange()) {
            deletePending = true;
        }
    }

    private void updateSandworm() {
        if (routine == 0) {
            routine = 2; timer = 0x7F;
            for (int i = 0; i < 5; i++) {
                int index = i;
                if (spawnChild(() -> new Segment(getSpawn(), this, index)) == null) break;
            }
            warning(); return;
        }
        if (routine == 2) { if (--timer < 0) emerge(); return; }
        if (routine == 6) {
            if (--timer < 0) { routine = 2; facingLeft = !facingLeft; timer = 0x7F; warning(); }
            return;
        }
        if (--animTimer < 0) { animTimer = 9; mappingFrame = (mappingFrame == 0 ? 2 : 0); }
        moveWithVelocity(); yVelocity = (short)(yVelocity + 0x20);
        if ((currentY & 0xFFFF) >= (homeY & 0xFFFF)) {
            currentY = homeY; routine = 6; timer = 0x3F; splash();
        }
    }
    @Override public void refreshPostCameraRenderState() {
        if (waiting && placeholderSubmitted) placeholderRenderedOnscreen = isWithinRenderSpriteBounds(0x20, 0x20);
    }
    private void emerge() {
        routine = 4; homeY = currentY; yVelocity = -0x400;
        currentX += facingLeft ? -0x60 : 0x60; xVelocity = facingLeft ? -0x200 : 0x200;
        splash();
    }
    private void warning() {
        for (int i = 0; i < 8; i++) {
            int index = i;
            if (spawnChild(() -> new SandEffect(getSpawn(), false, index, facingLeft)) == null) break;
        }
    }
    private void splash() {
        services().playSfx(Sonic3kSfx.SPLASH_2.id);
        for (int i = 0; i < 3; i++) {
            int index = i;
            if (spawnChild(() -> new SandEffect(getSpawn(), true, index, facingLeft)) == null) break;
        }
    }
    @Override protected void onRemovedFromObjectManager() {
        // Child_DrawTouch_Sprite_FlickerMove uses the root's retirement to
        // enter debris; the child keeps its own position/velocity, not its owner.
        var manager = services().objectManager();
        if (manager != null) for (var object : manager.getActiveObjects()) {
            if (object instanceof Segment segment && segment.owner == this) segment.owner = null;
        }
    }
    @Override public boolean usesCustomOutOfRangeCheck() { return true; }
    @Override public int romObjectCodePointerHighWord() {
        return deletePending ? DELETE_CURRENT_SPRITE_CODE_WORD : SANDWORM_CODE_WORD;
    }
    @Override public int getCollisionFlags() { return routine == 4 && !deletePending ? 0x0B : 0; }
    @Override public void appendRenderCommands(List<GLCommand> commands) {
        if (!deletePending) super.appendRenderCommands(commands);
    }
    @Override public int getOnScreenHalfWidth() { return 8; }
    @Override public int getOnScreenHalfHeight() { return 12; }

    static final class Segment extends AbstractS3kBadnikInstance
            implements RewindRecreatable, RomObjectCodePointerProvider {
        private SandwormBadnikInstance owner;
        private int routine;
        private int timer;
        private int homeY;
        private int index;
        private boolean debris;
        private boolean flicker;
        private boolean deletePending;
        Segment(ObjectSpawn spawn, SandwormBadnikInstance owner, int index) {
            super(spawn, "SandwormSegment", Sonic3kObjectArtKeys.SANDWORM, 0, 5);
            this.owner = owner; this.index = index; mappingFrame = 1;
        }
        @Override public Segment recreateForRewind(RewindRecreateContext context) { return new Segment(context.spawn(), null, 0); }
        @Override protected void updateMovement(int vIntRunCount, PlayableEntity player) {
            if (deletePending) {
                // Delete_Current_Sprite (sonic3k.asm:36148-36164) clears the slot on this pass.
                ObjectLifetimeOps.expireDynamic(this);
                return;
            }
            if (debris) {
                updateDebris();
                return;
            }
            updateAttached();
            // loc_8EB8E (sonic3k.asm:195042-195048) dispatches the body routine
            // before Child_DrawTouch_Sprite_FlickerMove (sonic3k.asm:178227-178232).
            if (owner == null || owner.isDestroyed() || owner.deletePending) {
                // loc_849D8 (sonic3k.asm:178212-178217) installs Obj_FlickerMove
                // and Set_IndexedVelocity(d0=0) without running debris motion.
                debris = true;
                owner = null;
                xVelocity = new int[]{-0x100,0x100,-0x200,0x200,-0x300}[index];
                yVelocity = index < 2 ? -0x100 : -0x200;
                if (!facingLeft) xVelocity = -xVelocity;
            }
        }

        private void updateDebris() {
            // Obj_FlickerMove (sonic3k.asm:179086-179100) moves before testing range.
            moveWithVelocity();
            yVelocity = (short) (yVelocity + 0x38);
            int dy = (currentY - cameraTop() + 0x80) & 0xFFFF;
            if (isCoarseXOutOfRange(currentX, cameraLeft(), coarseXCullRange()) || dy > 0x200) {
                // Go_Delete_Sprite_3 (sonic3k.asm:179245-179249) installs the next routine in place.
                deletePending = true;
                return;
            }
            flicker = !flicker;
        }

        private void updateAttached() {
            if (routine == 0) {
                routine = 1;
                timer = index * 6 + 5;
                if (owner != null) facingLeft = owner.badnikFacingLeft();
                return;
            }
            if (routine == 1) { if (--timer < 0) { routine = 2; timer = 0x7F; } return; }
            if (routine == 2) {
                if (--timer < 0) {
                    routine = 4; homeY = currentY; yVelocity = -0x400;
                    currentX += facingLeft ? -0x60 : 0x60; xVelocity = facingLeft ? -0x200 : 0x200;
                }
                return;
            }
            if (routine == 6) { if (--timer < 0) { routine = 2; facingLeft = !facingLeft; timer = 0x7F; } return; }
            moveWithVelocity(); yVelocity = (short)(yVelocity + 0x20);
            if ((currentY & 65535) >= (homeY & 65535)) { currentY = homeY; routine = 6; timer = 0x3F; }
        }
        // The attached body uses its parent status. Obj_FlickerMove owns the debris range check.
        @Override public boolean usesCustomOutOfRangeCheck() { return true; }
        @Override public int romObjectCodePointerHighWord() {
            // loc_8EB8E and Obj_FlickerMove share bank $0008. Tails reads the
            // pending delete word in sub_13EFC (sonic3k.asm:26856-26883).
            return deletePending ? DELETE_CURRENT_SPRITE_CODE_WORD : SANDWORM_CODE_WORD;
        }
        @Override public int getOnScreenHalfWidth() { return 8; }
        @Override public int getOnScreenHalfHeight() { return 8; }
        @Override public int getCollisionFlags() { return routine == 4 && !debris && !isDestroyed() ? 0x8B : 0; }
        @Override public void appendRenderCommands(List<GLCommand> commands) {
            if (!deletePending && (!debris || !flicker)) super.appendRenderCommands(commands);
        }
        @Override public void onPlayerAttack(PlayableEntity player, TouchResponseResult result) { }
        @Override public void onPoweredScreenAttack(PlayableEntity player) { }
    }

    /** loc_8EBE2 warning and loc_8EC74 splash are independent self-expiring children. */
    static final class SandEffect extends AbstractS3kBadnikInstance
            implements RewindRecreatable, RomObjectCodePointerProvider {
        private boolean deletePending;
        private boolean splash;
        private int routine;
        private int timer;
        private int index;
        SandEffect(ObjectSpawn spawn) { this(spawn, false, 0, true); }
        SandEffect(ObjectSpawn spawn, boolean splash, int index, boolean left) {
            super(spawn, "SandwormSand", Sonic3kObjectArtKeys.SANDWORM, 0, 4);
            this.splash = splash; this.index = index; facingLeft = left;
            currentY += splash ? 4 : -8;
            currentX += splash ? new int[]{0,-4,4}[index] : (left ? -1 : 1) * index * 8;
            timer = splash ? index * 4 : index * 8 - 1;
            mappingFrame = splash ? 5 : 3;
        }
        @Override public SandEffect recreateForRewind(RewindRecreateContext context) { return new SandEffect(context.spawn(), false, 0, true); }
        // Both effects end at Draw_Sprite or Obj_Wait. Neither calls the
        // range or touch tail (sonic3k.asm:195076-195130,195192-195193).
        @Override public boolean usesCustomOutOfRangeCheck() { return true; }
        @Override public boolean publishesTouchResponseListEntryThisFrame() { return false; }
        @Override public int romObjectCodePointerHighWord() {
            // loc_8EBE2 (sonic3k.asm:195076-195112) and loc_8EC74
            // (sonic3k.asm:195122-195127) keep the live sand effect in bank $0008.
            // sub_13EFC can read this slot through a previous object's interact pointer.
            return deletePending ? DELETE_CURRENT_SPRITE_CODE_WORD : SANDWORM_CODE_WORD;
        }
        @Override protected void updateMovement(int vIntRunCount, PlayableEntity player) {
            if (deletePending) {
                ObjectLifetimeOps.deleteNoRespawn(this);
                return;
            }
            // loc_8EBE2 and loc_8EC92 fall directly into Obj_Wait. Each
            // final callback installs Delete_Current_Sprite for the following
            // dispatch (sonic3k.asm:195089-195118,195136-195193,179227-179230).
            if (routine == 0) routine = 1;
            if (routine == 1) {
                if (--timer < 0) { routine = 2; yVelocity = splash ? -0x400 : -0x80; timer = splash ? 7 : 15; }
                return;
            }
            if (!splash) {
                animate(1, 3, 4); moveWithVelocity();
                if (--timer < 0) {
                    if (routine == 2) {
                        routine = 3;
                        yVelocity = 0x40;
                        timer = 31;
                    } else {
                        deletePending = true;
                    }
                }
                return;
            }
            if (routine == 2) {
                animate(1, 5, 6); moveWithVelocity();
                if (--timer < 0) { routine = 3; timer = 23; }
            } else if (routine == 3) {
                currentY += (timer & 1) == 0 ? -8 : 8; animate(1, 5, 6);
                if (--timer < 0) { routine = 4; animTimer = 0; animFrame = 0; }
            } else {
                // byte_8ED98: frame 7/3, frame 7/3, frame 8/5, callback delete.
                if (--animTimer < 0) {
                    if (++animFrame >= 3) deletePending = true;
                    else { mappingFrame = animFrame == 2 ? 8 : 7; animTimer = animFrame == 2 ? 5 : 3; }
                }
            }
        }
        private void animate(int delay, int a, int b) { if (--animTimer < 0) { animTimer = delay; mappingFrame = (++animFrame & 1) == 0 ? a : b; } }
        @Override public void appendRenderCommands(List<GLCommand> commands) {
            if (isDestroyed() || routine <= 1) return;
            var renderer = getRenderer(Sonic3kObjectArtKeys.SANDWORM);
            if (renderer != null && renderer.isReady()) renderer.drawFrameIndex(mappingFrame, currentX, currentY, false, false, 2);
        }
        @Override public int getOnScreenHalfWidth() { return splash ? 4 : 8; }
        @Override public int getOnScreenHalfHeight() { return splash ? 16 : 4; }
        @Override public int getCollisionFlags() { return 0; }
        @Override public void onPlayerAttack(PlayableEntity player, TouchResponseResult result) { }
        @Override public void onPoweredScreenAttack(PlayableEntity player) { }
    }
}
