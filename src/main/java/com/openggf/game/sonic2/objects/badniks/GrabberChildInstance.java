package com.openggf.game.sonic2.objects.badniks;

import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.RewindTransient;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.RewindRecreateContext;

import java.util.List;

/**
 * One of the three SST children {@code ObjA7_Init} creates with {@code LoadChildObject}
 * (s2.asm:76775-76790): ObjA9 box, ObjA8 legs and ObjAA string, from
 * {@code ChildObject_391E0}/{@code 391E4}/{@code 391E8} (s2.asm:77241-77243).
 * {@code LoadChildObject} (s2.asm:73128-73139) uses {@code AllocateObjectAfterCurrent},
 * so each child takes the first free slot after the Grabber and runs in the same
 * {@code RunObjects} pass when that slot is later.
 * <p>
 * The parent instance still owns the children's drawing and the legs' grab response,
 * so a child only occupies its slot, runs its own callback and retires itself. Every
 * child's main routine first checks its parent pointer and deletes itself when the
 * parent slot no longer holds a Grabber: {@code loc_38F88} (s2.asm:76963-76966),
 * {@code loc_39022} (s2.asm:77020-77023), {@code ObjA9_Main} (s2.asm:77049-77052)
 * and {@code ObjAA_Main} (s2.asm:77077-77080). None of them calls {@code MarkObjGone}.
 */
public final class GrabberChildInstance extends AbstractObjectInstance implements RewindRecreatable {
    @RewindTransient(reason = "ROM child keeps its parent SST pointer (objoff_2C); the graph relinks it")
    private final GrabberBadnikInstance parent;
    private boolean parentUnloaded;

    // Rewind can probe this child after the captured parent has retired.
    private GrabberChildInstance(ObjectSpawn spawn) {
        this(spawn, null);
    }

    GrabberChildInstance(ObjectSpawn spawn, GrabberBadnikInstance parent) {
        super(spawn, "GrabberChild");
        this.parent = parent;
    }

    @Override
    public AbstractObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        // A captured child can still occupy its slot after the Grabber retires.
        // Recreate it without a parent so its next dispatch deletes it.
        GrabberBadnikInstance restored = ctx.hasKnownConstructionFamily()
                ? ctx.capturedParent(GrabberBadnikInstance.class) : null;
        GrabberChildInstance child = new GrabberChildInstance(ctx.spawn(), restored);
        if (restored != null) restored.attachChildForRewind(child);
        return child;
    }

    void markParentUnloaded() {
        parentUnloaded = true;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (parentUnloaded || parent == null || parent.isDestroyed()) {
            ObjectLifetimeOps.expireDynamic(this);
        }
    }

    @Override
    public boolean usesCustomOutOfRangeCheck() {
        return true;
    }

    @Override
    public boolean isCustomOutOfRange(int cameraX) {
        return false;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        // GrabberBadnikInstance draws the box, legs and string with its body.
    }
}
