package com.openggf.game.sonic3k.objects;

import com.openggf.game.sonic3k.S3kTopSolidProvider;
import com.openggf.level.objects.ObjectVisualFacing;

import com.openggf.level.objects.ObjectPlayerParticipationPolicy;
import com.openggf.level.objects.PlayerControlOwners;
import com.openggf.game.EmeraldRewardKind;
import com.openggf.game.PlayableEntity;
import com.openggf.game.SpecialStageEntryRequest;
import com.openggf.game.sonic3k.S3kEmeraldProgression;
import com.openggf.game.sonic3k.S3kSanctuaryRuntimeState;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.PerObjectRewindSnapshot;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.SolidExecutionMode;
import com.openggf.level.objects.SolidObjectParams;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.game.rewind.identity.ObjectRefId;
import com.openggf.game.rewind.schema.RewindCaptureContext;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.ObjectControlState;
import java.util.List;

/** ROM {@code Obj_HPZSuperEmerald} (SKL object $B4). */
public final class HPZSuperEmeraldObjectInstance extends AbstractObjectInstance
        implements S3kTopSolidProvider, RewindRecreatable, ObjectVisualFacing.NonDirectional {

    private final PlayerControlOwners directedControlPlayers =
            new PlayerControlOwners();

    private static final int[][] POSITIONS = {
            {0x1640, 0x368}, {0x15E0, 0x3A0}, {0x16A0, 0x3A0},
            {0x15A0, 0x350}, {0x16E0, 0x350}, {0x1550, 0x390},
            {0x1730, 0x390}
    };
    private static final SolidObjectParams SOLID = new SolidObjectParams(0x1B, 0x10, 0x10);
    private static final int[] COMPLETED_PALETTE_LINES = {2, 0, 2, 0, 0, 1, 3};
    private static final int[] KNUCKLES_COMPLETED_PALETTE_LINES = {2, 1, 2, 1, 0, 0, 3};

    public enum Display { GRAY, COLORED }
    public enum SanctuaryPlayerMode { SONIC_TAILS, KNUCKLES }

    private int subtype;
    private HPZSSEntryControlObjectInstance parentRef;
    private S3kEmeraldProgression progression;
    private S3kSanctuaryRuntimeState runtime;
    private boolean requestPublished;
    private long stageEntryPermit = -1;
    private int lastFrameCounter;

    private record RewindExtra(
            S3kSanctuaryRuntimeState.Snapshot runtime,
            boolean requestPublished,
            long stageEntryPermit,
            int lastFrameCounter,
            int subtype,
            ObjectRefId parentId)
            implements PerObjectRewindSnapshot.ObjectSubclassRewindExtra {}

    public HPZSuperEmeraldObjectInstance(ObjectSpawn spawn) {
        this(spawn, null, null);
    }

    public HPZSuperEmeraldObjectInstance(
            ObjectSpawn spawn, S3kEmeraldProgression progression, S3kSanctuaryRuntimeState runtime) {
        super(spawn, "HPZSuperEmerald");
        subtype = Math.min(6, spawn.subtype());
        this.progression = progression;
        this.runtime = runtime;
        if (progression != null && progression.state(subtype) == S3kEmeraldProgression.EmeraldState.ABSENT) {
            ObjectLifetimeOps.deleteNoRespawn(this);
        }
    }

    public HPZSuperEmeraldObjectInstance(
            ObjectSpawn spawn, HPZSSEntryControlObjectInstance parent) {
        this(spawn, parent.progressionForChild(), parent.runtimeForChild());
        parentRef = parent;
    }

    @Override
    public HPZSuperEmeraldObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        return new HPZSuperEmeraldObjectInstance(ctx.spawn());
    }

    private void ensureState() {
        if (parentRef != null) {
            progression = parentRef.progressionForChild();
            runtime = parentRef.runtimeForChild();
        }
        if (progression == null) {
            progression = S3kEmeraldProgression.from(services().gameState());
        }
        if (runtime == null) {
            runtime = new S3kSanctuaryRuntimeState(progression, true);
        }
        if (progression.state(subtype) == S3kEmeraldProgression.EmeraldState.ABSENT) {
            ObjectLifetimeOps.deleteNoRespawn(this);
        }
    }

    /**
     * {@code loc_908DE} (sonic3k.asm:197812-197826) calls SolidObjectTop before
     * testing p1_standing_bit, so the landing frame already selects and applies
     * object_control $81. The solid is resolved at that call point. Once selected,
     * loc_90926 only counts down and draws; it never calls the solid helper again.
     */
    @Override
    public SolidExecutionMode solidExecutionMode() {
        return SolidExecutionMode.MANUAL_CHECKPOINT;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        lastFrameCounter = vIntRunCount;
        ensureState();
        if (isDestroyed()) {
            return;
        }
        // loc_90926 (sonic3k.asm:197832-197848) only decrements the entry
        // timer, publishes the stage request, and draws. Keep the shipped
        // FixBugs=0 landing state: no solid call means no standing-bit or air
        // write for either player during this countdown (no conditional here).
        if (requestPublished) {
            return;
        }
        if (runtime.phase() == S3kSanctuaryRuntimeState.Phase.SELECTING
                && runtime.selectedStage() == subtype) {
            updateSelection();
            return;
        }
        if (!isSelectable() || tryServices() == null || services().objectManager() == null) {
            resolveOwnSolid(player);
            return;
        }
        Boolean standingNow = resolveOwnSolid(player);
        boolean standing = standingNow != null
                ? standingNow
                : services().objectManager().isRidingObject(player, this);
        if (standing) {
            beginSelection(player instanceof AbstractPlayableSprite sprite ? sprite : null);
        }
    }

    /**
     * Resolves this pedestal's SolidObjectTop now and reports whether {@code player} stands on it;
     * {@code null} only when no solid execution context is active.
     */
    private Boolean resolveOwnSolid(PlayableEntity player) {
        if (tryServices() == null) {
            return null;
        }
        var solid = services().solidExecution();
        if (solid == null || solid.isInert()) {
            return null;
        }
        var batch = solid.resolveSolidNowAll();
        if (player == null) {
            return false;
        }
        var contact = batch.perPlayer().get(player);
        return contact != null && contact.standingNow();
    }

    public boolean beginSelection() {
        return beginSelection(null);
    }

    boolean beginSelection(AbstractPlayableSprite sprite) {
        ensureState();
        stageEntryPermit = com.openggf.game.mutators.LevelMutatorPolicyAccess.admit(tryServices(), com.openggf.game.mutators.StageEntryKind.SPECIAL);
        if (stageEntryPermit == 0) return false;
        if (!runtime.beginPedestalSelection(subtype)) {
            com.openggf.game.mutators.LevelMutatorPolicyAccess.discard(tryServices(), stageEntryPermit);
            return false;
        }
        if (sprite != null) {
            directedControlPlayers.add(sprite);
            ObjectControlState.nativeBits0To6CpuAllowedMovementSuppressed().applyTo(sprite);
            sprite.setAnimationId(5);
        }
        return true;
    }

    @Override
    public void releasePlayersForVisualDirection() {
        for (AbstractPlayableSprite player : directedControlPlayers.players())
            ObjectControlState.none().applyTo(player);
        directedControlPlayers.clear();
    }

    public void updateSelection() {
        ensureState();
        if (!requestPublished && runtime.updatePedestalSelection()) {
            requestPublished = true;
            com.openggf.game.mutators.LevelMutatorPolicyAccess.publish(services(),
                    com.openggf.game.mutators.StageEntryKind.SPECIAL, stageEntryPermit,
                    () -> {
                        // loc_90926: move.b (Player_1+status_secondary).w,
                        // (Saved2_status_secondary).w (sonic3k.asm:197843).
                        com.openggf.game.sonic3k.Sonic3kLevelInitProfile.saveSaved2StatusSecondary(
                                services().levelManager().getTransitions(), services().playerQuery().mainPlayerOrNull());
                        services().requestSpecialStageEntry(
                                new SpecialStageEntryRequest(subtype, EmeraldRewardKind.SUPER_EMERALD));
                    });
        }
    }

    public boolean isSelectable() {
        ensureState();
        return isRomSelectableState(progression.state(subtype));
    }

    /**
     * {@code off_9079A} (sonic3k.asm:197670-197674) routes states 1 and 2 to the same routine.
     * {@code loc_907A8} (sonic3k.asm:197681-197684) sets $38 bit 0.
     * {@code loc_908DE} (sonic3k.asm:197812-197826) tests that selection gate.
     * Nothing clears it, so a Chaos Emerald pedestal placed in $1601 is selectable too.
     */
    public static boolean isRomSelectableState(S3kEmeraldProgression.EmeraldState state) {
        return state == S3kEmeraldProgression.EmeraldState.CHAOS
                || state == S3kEmeraldProgression.EmeraldState.GRAY_SUPER;
    }

    public Display display() {
        ensureState();
        if (runtime.forceGrayPedestal(subtype)) {
            return Display.GRAY;
        }
        return (progression.state(subtype) == S3kEmeraldProgression.EmeraldState.SUPER
                || runtime.revealPending(subtype))
                ? Display.COLORED : Display.GRAY;
    }

    public int completedPaletteLine() {
        return COMPLETED_PALETTE_LINES[subtype];
    }

    public int completedPaletteLine(SanctuaryPlayerMode playerMode) {
        return playerMode == SanctuaryPlayerMode.KNUCKLES
                ? KNUCKLES_COMPLETED_PALETTE_LINES[subtype]
                : COMPLETED_PALETTE_LINES[subtype];
    }

    private SanctuaryPlayerMode sanctuaryPlayerMode() {
        if (tryServices() != null) {
            for (PlayableEntity player : services().playerQuery().playersFor(
                    ObjectPlayerParticipationPolicy.MAIN_ONLY_NATIVE)) {
                if (player instanceof AbstractPlayableSprite sprite
                        && "knuckles".equalsIgnoreCase(sprite.getCode())) {
                    return SanctuaryPlayerMode.KNUCKLES;
                }
            }
        }
        return SanctuaryPlayerMode.SONIC_TAILS;
    }

    boolean sharesRuntimeWithForTest(HPZSSEntryControlObjectInstance controller) {
        ensureState();
        return parentRef == controller && runtime == controller.runtimeForChild();
    }

    int mappingFrameForTest(int frameCounter) {
        ensureState();
        return progression.state(subtype) == S3kEmeraldProgression.EmeraldState.SUPER
                && !runtime.forceGrayPedestal(subtype) && (frameCounter & 1) != 0
                ? 7 : display() == Display.COLORED ? subtype : 0x1E;
    }

    /**
     * The sanctuary pedestals are created by the {@code $B5} controller
     * ({@code SingleObjLoad}), have no respawn-table entry, and carry no
     * off-screen delete tail — the controller owns them for the whole scene.
     * <p>
     * Without this the shared {@code out_of_range} unload deletes a pedestal
     * whose X falls more than $80 behind the camera and nothing can bring a
     * dynamic child back: pedestal 5 ($1550, the leftmost) dies as soon as the
     * camera reaches $1600 (which the conversion pan and any walk to the right
     * side of the sanctuary both do), so its Super Emerald stage became
     * permanently unreachable. Pedestal 6 ($1730) survives only because the
     * window extends $C0 further ahead of the camera than behind it.
     */
    @Override public boolean isPersistent() { return true; }

    @Override public SolidObjectParams getSolidParams() { return SOLID; }
    @Override public boolean isTopSolidOnly() { return true; }
    @Override public boolean isSolidFor(PlayableEntity player) { return !isDestroyed(); }
    @Override public int getX() { return POSITIONS[subtype][0]; }
    @Override public int getY() { return POSITIONS[subtype][1]; }
    @Override public int getOutOfRangeReferenceX() { return getX(); }
    @Override public int getPriorityBucket() {
        ensureState();
        int state = progression.state(subtype).romValue();
        return state == 1 || state == 2 ? 1 : 4;
    }
    @Override public boolean isHighPriority() { return true; }

    @Override
    public PerObjectRewindSnapshot captureRewindState(RewindCaptureContext context) {
        ensureState();
        ObjectRefId parentId = context.identityTable()
                .map(table -> table.encodeObject(parentRef)).orElse(null);
        return super.captureRewindState(context).withObjectSubclassExtra(
                new RewindExtra(runtime.capture(), requestPublished, stageEntryPermit, lastFrameCounter,
                        subtype, parentId));
    }

    @Override
    public void restoreRewindState(
            PerObjectRewindSnapshot snapshot, RewindCaptureContext context) {
        super.restoreRewindState(snapshot, context);
        if (snapshot.objectSubclassExtra() instanceof RewindExtra extra) {
            if (extra.parentId() != null) {
                parentRef = (HPZSSEntryControlObjectInstance) context.requireIdentityTable()
                        .resolveObject(extra.parentId(), true);
            }
            ensureState();
            runtime.restore(extra.runtime());
            requestPublished = extra.requestPublished();
            stageEntryPermit = extra.stageEntryPermit();
            lastFrameCounter = extra.lastFrameCounter();
            subtype = extra.subtype();
        }
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (isDestroyed()) return;
        boolean colored = display() == Display.COLORED;
        boolean flicker = progression.state(subtype) == S3kEmeraldProgression.EmeraldState.SUPER
                && !runtime.forceGrayPedestal(subtype) && (lastFrameCounter & 1) != 0;
        String key = colored
                ? Sonic3kObjectArtKeys.HPZ_MASTER_EMERALD
                : Sonic3kObjectArtKeys.HPZ_GRAY_EMERALD;
        PatternSpriteRenderer renderer = getRenderer(key);
        if (renderer != null) {
            renderer.drawFrameIndex(flicker ? 7 : colored ? subtype : 0,
                    getX(), getY(), false, false,
                    flicker ? 0 : colored
                            ? completedPaletteLine(sanctuaryPlayerMode()) : 0);
        }
    }
}
