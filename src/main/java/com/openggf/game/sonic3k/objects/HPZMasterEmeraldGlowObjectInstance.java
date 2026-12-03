package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.RewindTransient;
import com.openggf.game.rewind.identity.ObjectRefId;
import com.openggf.game.rewind.schema.RewindCaptureContext;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.PerObjectRewindSnapshot;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.render.PatternSpriteRenderer;

import java.util.List;

/** ROM {@code loc_90734}: completed Master Emerald glow child. */
public final class HPZMasterEmeraldGlowObjectInstance
        extends AbstractObjectInstance implements RewindRecreatable {
    @RewindTransient(reason = "RewindExtra owns the optional parent identity after the native parent slot clears")
    private HPZMasterEmeraldObjectInstance parentRef;

    private record RewindExtra(ObjectRefId parentId)
            implements PerObjectRewindSnapshot.ObjectSubclassRewindExtra {}

    HPZMasterEmeraldGlowObjectInstance(HPZMasterEmeraldObjectInstance parent) {
        super(new ObjectSpawn(parent.getX(), parent.getY(), 0xB0, 0, 0, false, 0),
                "HPZMasterEmeraldGlow");
        parentRef = parent;
    }

    private HPZMasterEmeraldGlowObjectInstance(ObjectSpawn spawn) {
        super(spawn, "HPZMasterEmeraldGlow");
    }

    @Override
    public HPZMasterEmeraldGlowObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        return new HPZMasterEmeraldGlowObjectInstance(ctx.spawn());
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        parentRef = liveParent();
    }

    private HPZMasterEmeraldObjectInstance liveParent() {
        // loc_65000 (sonic3k.asm:132913-132921) clears the Master Emerald's
        // slot. loc_90744 (sonic3k.asm:197642-197650) still runs in the
        // glow's slot and reads zero coordinates from the cleared parent.
        return parentRef != null && !parentRef.isDestroyed() && parentRef.getSlotIndex() >= 0
                ? parentRef : null;
    }

    @Override public int getX() {
        var parent = liveParent();
        return parent == null ? 0 : parent.getX();
    }

    @Override public int getY() {
        var parent = liveParent();
        return parent == null ? 0 : parent.getY();
    }
    @Override public int getOutOfRangeReferenceX() { return getX(); }
    @Override public int getPriorityBucket() { return 3; }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        var parent = liveParent();
        if (parent == null) return;
        PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.HPZ_MASTER_EMERALD);
        if (renderer != null) {
            renderer.drawFrameIndex(parent.glowFrameForTest(),
                    parent.getX(), parent.getY(), false, false, 2);
        }
    }

    @Override
    public PerObjectRewindSnapshot captureRewindState(RewindCaptureContext context) {
        ObjectRefId parentId = context.identityTable()
                .map(table -> table.encodeObject(liveParent())).orElse(null);
        return super.captureRewindState(context).withObjectSubclassExtra(
                new RewindExtra(parentId));
    }

    @Override
    public void restoreRewindState(
            PerObjectRewindSnapshot snapshot, RewindCaptureContext context) {
        super.restoreRewindState(snapshot, context);
        if (snapshot.objectSubclassExtra() instanceof RewindExtra extra) {
            parentRef = extra.parentId() == null ? null
                    : (HPZMasterEmeraldObjectInstance) context.requireIdentityTable()
                            .resolveObject(extra.parentId(), true);
        }
    }
}
