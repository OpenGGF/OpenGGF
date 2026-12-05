package com.openggf.game.sonic2.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.RewindRecreateContext;

import java.util.List;

/**
 * The multi-sprite log child that {@code Obj81_Init} (s2.asm:57063-57115) allocates
 * after the drawbridge. It takes the first free slot after the parent, carries the
 * same id ($81) with {@code render_flags.multi_sprite} set, and runs in the same
 * {@code RunObjects} pass when that slot is later. Its callback only displays it: the
 * {@code Obj81} entry (s2.asm:57044-57053) sends a multi-sprite object straight to
 * display. The parent's out-of-range tail {@code loc_2A1B4} (s2.asm:57176-57194)
 * deletes it through {@code objoff_3C} before deleting itself.
 * <p>
 * The parent instance still draws the eight logs and owns the solid response, so the
 * child only occupies its slot and runs its callback.
 */
public final class MCZDrawbridgeLogChildInstance extends AbstractObjectInstance implements RewindRecreatable {
    MCZDrawbridgeLogChildInstance(ObjectSpawn spawn) {
        super(spawn, "MCZDrawbridgeLogs");
    }

    @Override
    public AbstractObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        MCZDrawbridgeObjectInstance restored = ctx.hasKnownConstructionFamily()
                ? ctx.capturedParent(MCZDrawbridgeObjectInstance.class) : null;
        MCZDrawbridgeLogChildInstance child = new MCZDrawbridgeLogChildInstance(ctx.spawn());
        if (restored != null) restored.attachLogChildForRewind(child);
        return child;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        // DisplaySprite3 only; the parent's tail deletes this slot through objoff_3C.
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
        // MCZDrawbridgeObjectInstance draws the eight logs with its body.
    }
}
