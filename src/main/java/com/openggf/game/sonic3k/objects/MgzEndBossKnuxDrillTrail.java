package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.RewindCapturedReference;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.TouchResponseProvider;

import java.util.List;

/**
 * A moving, then stationary, drill spark ({@code loc_6CD42..loc_6CDE4},
 * sonic3k.asm:143618-143675). On boss defeat, {@code loc_6D6A6 -> loc_6D6BC}
 * (sonic3k.asm:144539-144551) draws {@code Random_Number}, masks {@code #$3C},
 * and hands off to {@code loc_849D8} ({@code Set_IndexedVelocity} + {@code Obj_FlickerMove}).
 */
final class MgzEndBossKnuxDrillTrail extends MgzEndBossLoosePart
        implements RewindRecreatable, TouchResponseProvider, ObjectVisualFacing.NonDirectional {
    /**
     * ROM: {@code Obj_VelocityIndex} entries $00..$40 (sonic3k.asm:179271-179288).
     * {@code loc_6D6BC} produces {@code d0 = random & $3C} and {@code Set_IndexedVelocity}
     * adds {@code subtype * 2} (0 or 4), spanning indices 0..16.
     */
    private static final int[][] OBJ_VELOCITY_INDEX = {
            {-0x100, -0x100}, { 0x100, -0x100}, {-0x200, -0x200}, { 0x200, -0x200},
            {-0x300, -0x200}, { 0x300, -0x200}, {-0x200, -0x200}, { 0x000, -0x200},
            {-0x400, -0x300}, { 0x400, -0x300}, { 0x300, -0x300}, {-0x400, -0x300},
            { 0x400, -0x300}, {-0x200, -0x200}, { 0x200, -0x200}, { 0x000, -0x100},
            {-0x040, -0x700}
    };

    @RewindCapturedReference(reason = "Only the emitting drill can stop and retire its trail")
    private MgzEndBossKnuxDrillChild drill;
    private int dx;
    private int dy;
    private int life = 0x2F;
    private boolean initialized;
    private boolean stopped;

    MgzEndBossKnuxDrillTrail(MgzEndBossKnuxDrillChild drill, int x, int y, int dx, int dy) {
        this(new ObjectSpawn(x, y, 0, dy < 0 ? 2 : 0, 0, false, 0));
        this.drill = drill;
        this.dx = dx;
        this.dy = dy;
    }

    private MgzEndBossKnuxDrillTrail(ObjectSpawn spawn) {
        super(spawn, "MGZKnuxDrillTrail");
    }

    @Override
    public boolean isPersistent() {
        return isDetached() || pendingDelete;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (updateIfReleased()) return;
        if (drill == null || drill.isDestroyed()) {
            ObjectLifetimeOps.expireDynamic(this);
            return;
        }
        if (!initialized) {
            // loc_6CD42 (sonic3k.asm:143618-143630) ends with bra.w loc_6D6A6,
            // testing parent3(drill) = ROLE_ANGLED status bit 7.
            initialized = true;
            if (drill.isAngledPartDetached()) {
                enterFlickerMove();
            }
            return;
        }
        if (stopped) {
            // loc_6CDB0 (sonic3k.asm:143649-143674) checks the angled joint's Y
            // before falling through to loc_6D6A6 (which tests boss status bit 7).
            if (drill.passedTrail(dy < 0, y)) {
                pendingDelete = true;
                visibleThisFrame = false;
                return;
            }
            if (drill.isBossDefeated()) {
                enterFlickerMove();
            }
            return;
        }
        if (drill.trailStopped(dy < 0)) {
            // loc_6CD9C (sonic3k.asm:143642-143646) switches to loc_6CDB0,
            // repoints $44 to ROLE_ANGLED, and branches to loc_6D6A6 (boss status bit 7).
            stopped = true;
            if (drill.isBossDefeated()) {
                enterFlickerMove();
            }
            return;
        }
        // loc_6CD80 (sonic3k.asm:143633-143639): MoveSprite2, Obj_Wait(Go_Delete_Sprite),
        // then bra.w loc_6D6A6 (if ROLE_ANGLED detached, loc_849D8 overwrites (a0)).
        x += dx;
        y += dy;
        updateDynamicSpawn(x, y);
        if (--life < 0) {
            pendingDelete = true;
            visibleThisFrame = false;
        }
        if (drill.isAngledPartDetached()) {
            enterFlickerMove();
        }
    }

    private void enterFlickerMove() {
        // loc_6D6BC (sonic3k.asm:144547-144550) -> loc_849D8 (sonic3k.asm:178212-178217)
        // -> Set_IndexedVelocity (sonic3k.asm:179254-179267).
        // CreateChild1_Normal (sonic3k.asm:177015-177045) does not copy render_flags,
        // so render_flags bit 0 is always 0 on loc_6CD42.
        int random = services().rng().nextRaw();
        int velocityIndex = ((random & 0x3C) + ((getSpawn().subtype() & 0xFF) << 1)) >> 2;
        int[] velocity = OBJ_VELOCITY_INDEX[velocityIndex];
        startFlight(velocity[0], velocity[1], true);
        // Once Obj_FlickerMove owns (a0), the trail no longer reads $44(a0)/drill.
        drill = null;
    }

    // word_6D794 (sonic3k.asm:144629-144631) supplies both the frame and touch size.
    // loc_849D8 (sonic3k.asm:178215) clears collision_flags on Obj_FlickerMove entry.
    @Override public int getCollisionFlags() { return (isDetached() || pendingDelete) ? 0 : 0x98; }
    @Override public int getCollisionProperty() { return 0; }
    @Override public int getPriorityBucket() { return 6; }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (pendingDelete || !visibleThisFrame) {
            return;
        }
        var renderer = getRenderer(Sonic3kObjectArtKeys.MGZ_ENDBOSS);
        if (renderer != null && renderer.isReady()) renderer.drawFrameIndex(0x16, x, y, false, false);
    }

    @Override
    public AbstractObjectInstance recreateForRewind(RewindRecreateContext context) {
        return new MgzEndBossKnuxDrillTrail(context.spawn());
    }
}
