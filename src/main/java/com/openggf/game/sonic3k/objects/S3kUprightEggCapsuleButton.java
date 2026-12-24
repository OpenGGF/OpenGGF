package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreateObjectLinks;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.RomObjectCodePointerProvider;
import com.openggf.level.objects.SolidExecutionMode;
import com.openggf.level.objects.SolidObjectParams;
import com.openggf.level.objects.SolidObjectProvider;

import java.util.List;

/** Separate top-button SST slot created by {@code Obj_EggCapsule}. */
public final class S3kUprightEggCapsuleButton extends AbstractObjectInstance
        implements SolidObjectProvider, RewindRecreatable, RomObjectCodePointerProvider,
        ObjectVisualFacing.NonDirectional {

    /**
     * Word 0 of this object's S3K SST holds its live ROM code pointer.
     * ROM {@code Obj_EggCapsule} is installed from the S3K object pointer table at
     * {@code $00086540} (table read from the user-supplied ROM; the
     * label is defined at docs/skdisasm/sonic3k.asm:181592).
     * Its whole code block lies in one bank, so the HIGH word that
     * {@code sub_13EFC} latches into {@code Tails_CPU_interact} and compares
     * on the next off-screen on-object frame is {@code $0008}
     * (docs/skdisasm/sonic3k.asm:26856-26883).
     */
    @Override
    public int romObjectCodePointerHighWord() {
        return 0x0008;
    }

    private static final SolidObjectParams SOLID_PARAMS = new SolidObjectParams(0x1B, 4, 6);

    private final AbstractS3kUprightEggCapsuleInstance parent;

    private boolean initialized;
    private boolean pressed;

    S3kUprightEggCapsuleButton(AbstractS3kUprightEggCapsuleInstance parent, int x, int y) {
        super(new ObjectSpawn(x, y, Sonic3kObjectIds.EGG_CAPSULE, 0, 0, false, y),
                "EggCapsuleButton");
        this.parent = parent;
    }

    @Override
    public S3kUprightEggCapsuleButton recreateForRewind(RewindRecreateContext ctx) {
        var restoredParent = ctx.hasKnownConstructionFamily()
                ? ctx.capturedParent(AbstractS3kUprightEggCapsuleInstance.class)
                : RewindRecreateObjectLinks.nearestLiveObject(ctx, AbstractS3kUprightEggCapsuleInstance.class);
        return restoredParent == null ? null : new S3kUprightEggCapsuleButton(
                restoredParent, ctx.spawn().x(), ctx.spawn().y());
    }

    @Override
    public SolidObjectParams getSolidParams() {
        return SOLID_PARAMS;
    }

    @Override
    public boolean isPersistent() {
        return true;
    }

    @Override
    public SolidExecutionMode solidExecutionMode() {
        return SolidExecutionMode.MANUAL_CHECKPOINT;
    }

    @Override
    public boolean allowsObjectControlledSolidContacts() {
        // SolidObjectFull_1P handles an existing standing bit before its later
        // signed object_control test, so Set_PlayerEndingPose must not clear the
        // rider. New contacts still reject bit-7 control below.
        return true;
    }

    @Override
    public boolean rejectsBit7ObjectControlNewSolidContact(PlayableEntity player) {
        return true;
    }

    @Override
    public boolean preservesObjectManagedRideWhileNotSolidFor(PlayableEntity player) {
        // The standing-bit branch precedes SolidObject_cont's signed
        // object_control rejection. Preserve only an already-established ride;
        // the new-contact path remains blocked by the predicate above.
        return player.isObjectControlled();
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        // loc_8671C (sonic3k.asm:181803-181806) installs the attributes
        // and returns before the first solid test.
        if (!initialized) {
            initialized = true;
            return;
        }
        // loc_8672A (sonic3k.asm:181809-181825) signals once and then
        // keeps the same full solid at the same Y under the recessed frame.
        var contacts = checkpointAll();
        if (!pressed && hasStandingContact(contacts) && com.openggf.level.AuthoredRules.tryGoal(tryServices())) {
            pressed = true;
            parent.signalButtonPressed();
        }
    }

    // word_86B3E (sonic3k.asm:182251-182253) supplies size, priority and the up frame.
    @Override public int getOnScreenHalfHeight() { return 8; }
    @Override public int getPriorityBucket() { return parent.getPriorityBucket(); }
    @Override public boolean isHighPriority() { return parent.isHighPriority(); }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (!initialized) return;
        var renderer = getRenderer(Sonic3kObjectArtKeys.EGG_CAPSULE);
        if (renderer != null && renderer.isReady()) {
            renderer.drawFrameIndex(pressed ? 0x0C : 5, getX(), getY(), false, false);
        }
    }
}
