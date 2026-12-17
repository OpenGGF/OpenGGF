package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.runtime.S3kCameraStoredBounds;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;

import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * ROM {@code Obj_IncLevEndXGradual}, {@code Obj_DecLevStartXGradual},
 * {@code Obj_DecLevStartYGradual} and {@code Obj_IncLevEndYGradual} (sonic3k.asm:178250-178324)
 * as allocated by the Hidden Palace Knuckles cutscene, the Doomsday flight controller and end
 * boss, and Big Arm's settling floor. Each pass adds {@code $4000} ({@code $8000} for the Y end)
 * to a 16.16 accumulator and moves the boundary by its integer part. The target comes from
 * the current zone's {@link S3kCameraStoredBounds}, the loaded act or a word saved by the
 * caller. The worker clamps to that target and deletes itself on completion.
 *
 * <p>The ROM has no boundary easing for the X limits or the Y start, so those writes set the
 * engine's current and target words together. {@code Camera_max_Y_pos} keeps the target the
 * cutscene wrote to {@code Camera_target_max_Y_pos}.
 */
public final class S3kCameraGradualObjectInstance extends AbstractObjectInstance
        implements RewindRecreatable {
    static final int INC_END_X = 0;
    static final int DEC_START_X = 1;
    static final int DEC_START_Y = 2;
    static final int INC_END_Y = 3;

    private int kind;
    private int accumulator;
    private boolean actTwoLevelSizes;
    // A retained worker can outlive the cutscene that captured its target.
    private int storedCutsceneBound = Integer.MIN_VALUE;

    public S3kCameraGradualObjectInstance(int kind) {
        super(new ObjectSpawn(0, 0, 0, kind, 0, false, 0), "S3kCameraGradual");
        this.kind = kind;
    }

    /**
     * Change_Act2Sizes copies the loaded act's LevelSizes into Camera_stored_*.
     * For this shared handoff the loaded level supplies those targets, including
     * zones without a cutscene-owned S3kCameraStoredBounds runtime. Cutscene
     * workers retain their mutable runtime source; only the handoff opts in.
     * The source selector and accumulator are both captured by generic rewind.
     */
    static S3kCameraGradualObjectInstance forActTwoLevelSizes(int kind) {
        var worker = new S3kCameraGradualObjectInstance(kind);
        worker.actTwoLevelSizes = true;
        return worker;
    }

    static S3kCameraGradualObjectInstance forStoredCutsceneBound(int kind, int bound) {
        var worker = new S3kCameraGradualObjectInstance(kind);
        worker.storedCutsceneBound = bound;
        return worker;
    }

    /**
     * {@code CreateChild1_Normal} with {@code Child1_Act2LevelSize} (sonic3k.asm:180699-180706)
     * after its caller wrote literal {@code Camera_stored_max_X_pos}, {@code Camera_stored_min_Y_pos}
     * and {@code Camera_stored_max_Y_pos} words, as Big Arm's settling floor does at
     * {@code loc_74DA4} (sonic3k.asm:155271-155284). Each worker is allocated after the caller
     * ({@code AllocateObjectAfterCurrent}), so its first step runs later in the same object pass.
     * The table stops at the first failed allocation.
     *
     * @param allocateAfterCurrent the caller's after-current allocation
     * @return the number of workers that received an SST slot
     */
    public static int createChild1Act2LevelSize(
            Function<Supplier<S3kCameraGradualObjectInstance>, S3kCameraGradualObjectInstance> allocateAfterCurrent,
            int storedMaxX, int storedMinY, int storedMaxY) {
        int[] kinds = {INC_END_X, DEC_START_Y, INC_END_Y};
        int[] bounds = {storedMaxX & 0xFFFF, storedMinY & 0xFFFF, storedMaxY & 0xFFFF};
        int created = 0;
        for (int i = 0; i < kinds.length; i++) {
            int kind = kinds[i];
            int bound = bounds[i];
            var worker = allocateAfterCurrent.apply(() -> forStoredCutsceneBound(kind, bound));
            if (worker == null || worker.getSlotIndex() < 0) {
                break;
            }
            created++;
        }
        return created;
    }

    /**
     * Probe constructor for {@link com.openggf.level.objects.ObjectRewindDynamicCodecs}'s
     * {@code genericRecreate}: it must build an instance of a {@link RewindRecreatable} class
     * before it can call {@link #recreateForRewind}, and it only knows a fixed set of
     * signatures. Without one of them the whole child is silently dropped on restore, which is
     * how the Lava Reef crusher lost its four {@code Child7_ChangeLevSize} children. The kind
     * rides in the spawn's subtype, exactly as {@link #recreateForRewind} reads it back.
     */
    private S3kCameraGradualObjectInstance(ObjectSpawn spawn) {
        this(spawn.subtype());
    }

    @Override
    public S3kCameraGradualObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        return new S3kCameraGradualObjectInstance(ctx.spawn().subtype());
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        var registry = services().zoneRuntimeRegistry();
        S3kCameraStoredBounds storedBounds = registry != null
                && registry.current() instanceof S3kCameraStoredBounds bounds ? bounds : null;
        var level = actTwoLevelSizes ? services().currentLevel() : null;
        boolean usesCapturedBound = storedCutsceneBound != Integer.MIN_VALUE;
        if (!usesCapturedBound && (actTwoLevelSizes ? level == null : storedBounds == null)) {
            return;
        }
        var camera = services().camera();
        accumulator += kind == INC_END_Y ? 0x8000 : 0x4000;
        int step = (accumulator >>> 16) & 0xFFFF;
        switch (kind) {
            case INC_END_X -> {
                int stored = usesCapturedBound ? storedCutsceneBound
                        : (actTwoLevelSizes ? level.getMaxX() : storedBounds.cameraStoredMaxX());
                int next = ((camera.getMaxX() & 0xFFFF) + step) & 0xFFFF;
                camera.claimCustomMaxXBoundaryEasing();
                // cmp.w (Camera_stored_max_X_pos).w,d0 / bhs.s
                if (next >= stored) {
                    camera.setMaxX((short) stored);
                    ObjectLifetimeOps.expireDynamic(this);
                } else {
                    camera.setMaxX((short) next);
                }
            }
            case DEC_START_X -> {
                short stored = (short) (actTwoLevelSizes ? level.getMinX() : storedBounds.cameraStoredMinX());
                short next = (short) (camera.getMinX() - step);
                // cmp.w (Camera_stored_min_X_pos).w,d0 / ble.s
                if (next <= stored) {
                    camera.setMinX(stored);
                    ObjectLifetimeOps.expireDynamic(this);
                } else {
                    camera.setMinX(next);
                }
            }
            case DEC_START_Y -> {
                short stored = (short) (usesCapturedBound ? storedCutsceneBound
                        : (actTwoLevelSizes ? level.getMinY() : storedBounds.cameraStoredMinY()));
                short next = (short) (camera.getMinY() - step);
                if (next <= stored) {
                    camera.setMinY(stored);
                    ObjectLifetimeOps.expireDynamic(this);
                } else {
                    camera.setMinY(next);
                }
            }
            default -> {
                short stored = (short) (usesCapturedBound ? storedCutsceneBound
                        : (actTwoLevelSizes ? level.getMaxY() : storedBounds.cameraStoredMaxY()));
                short next = (short) (camera.getMaxY() + step);
                // cmp.w (Camera_stored_max_Y_pos).w,d0 / bgt.s
                if (next > stored) {
                    camera.setMaxYCurrent(stored);
                    ObjectLifetimeOps.expireDynamic(this);
                } else {
                    camera.setMaxYCurrent(next);
                }
            }
        }
    }

    @Override public boolean isPersistent() { return true; }
    @Override public void appendRenderCommands(List<GLCommand> commands) { }
}
