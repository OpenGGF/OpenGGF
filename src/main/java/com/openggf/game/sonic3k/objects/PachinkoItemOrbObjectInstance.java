package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.PerObjectRewindSnapshot;
import com.openggf.game.rewind.schema.RewindCaptureContext;
import com.openggf.level.objects.TouchActorContextPolicy;
import com.openggf.level.objects.TouchAttackBouncePolicy;
import com.openggf.level.objects.TouchCategoryDecodeMode;
import com.openggf.level.objects.TouchOverlapStopPolicy;
import com.openggf.level.objects.TouchResponseProfile;
import com.openggf.level.objects.TouchResponseListener;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.level.objects.TouchResponseResult;
import com.openggf.level.objects.TouchShieldDeflectCapability;
import com.openggf.level.render.PatternSpriteRenderer;

import java.util.List;

/**
 * Object 0xED - Pachinko Item Orb.
 *
 * <p>ROM reference: {@code Obj_PachinkoItemOrb} (sonic3k.asm:96813-96857). The orb animates
 * until touched, then arms itself ({@code loc_4A218}) and waits for the player to break
 * contact before resolving a reward subtype from the orb's Y position and
 * {@code Level_frame_counter} ({@code loc_4A238}, sonic3k.asm:96835-96850), turning into the
 * shared {@link GumballItemObjectInstance} Pachinko reward object. A touch that never releases
 * (collision_property stays set) never converts — ROM re-checks the touch signal every pass
 * ({@code loc_4A274}) and only proceeds once it reads clear.
 */
public class PachinkoItemOrbObjectInstance extends AbstractObjectInstance
        implements TouchResponseProvider, TouchResponseListener, RewindRecreatable, ObjectVisualFacing.NonDirectional {

    // The native orb/reward icon animation has no horizontal-facing owner.

    private static final int COLLISION_FLAGS = 0x40 | 0x17;
    private static final int[] ANIMATION = {0, 1, 2, 3, 4, 3, 2, 1};
    private static final int[] REWARD_TABLE = {
            1, 3, 1, 3, 8, 3, 8, 5, 1, 3, 6, 4, 1, 7, 6, 5, 8, 6, 4, 3,
            4, 3, 4, 5, 8, 4, 5, 3, 7, 3, 8, 3, 6, 5, 6, 7, 4, 3, 7, 5,
            6, 4, 6, 4, 7, 3, 3, 5, 4, 3, 4, 6, 3, 4, 3, 7, 4, 3, 4, 3,
            4, 3, 4, 3
    };
    // ROM collision_flags $D7 -> $C0 category (Touch_Special / collision_property notify):
    // Add_SpriteToCollisionResponseList (loc_4A31A) re-registers the orb every frame and the
    // player's Touch_Loop sets collision_property for EVERY overlapping $C0 object each pass, so
    // the orb polls continuously (not once per overlap edge). The armed->convert state machine
    // relies on that per-frame poll to detect RELEASE (collision_property reading clear), which
    // is when the reward subtype is rolled -- an edge-triggered profile would report release one
    // frame after the first touch and roll the subtype against the wrong Level_frame_counter
    // phase. Mirror standardEnemy() but with continuousCallbacks=true.
    private static final TouchResponseProfile TOUCH_RESPONSE_PROFILE = new TouchResponseProfile(
            TouchCategoryDecodeMode.NORMAL,
            true,
            true,
            false,
            TouchShieldDeflectCapability.NONE,
            0,
            false,
            TouchAttackBouncePolicy.STANDARD_ENEMY_KILL,
            TouchActorContextPolicy.MAIN_FULL_SIDEKICK_HURT_ONLY,
            TouchOverlapStopPolicy.STOP_AFTER_FIRST_OVERLAP_FOR_ALL_ACTORS);

    private int animationVIntRunCount;

    /**
     * Mirrors ROM {@code collision_property}: set by {@link #onTouchResponse} whenever the
     * touch-response pass (which runs after this object's own {@link #update}) resolves an
     * overlap this frame, and consumed at the top of the NEXT {@link #update} call — matching
     * the ROM's one-frame-delayed collision-response-list signal.
     */
    private boolean touchedLastResolvedFrame;

    /**
     * Mirrors the ROM state split between {@code loc_4A218} (idle, waiting for the first touch)
     * and {@code loc_4A238} (armed, waiting for the player to RELEASE contact before the orb
     * converts). ROM: sonic3k.asm:96823-96832 (loc_4A218 arms on touch, does not convert same
     * frame) and sonic3k.asm:96835-96837 (loc_4A238 re-checks collision_property and stays armed
     * — loc_4A274 — for as long as the touch persists).
     */
    private boolean armed;
    private GumballItemObjectInstance rewardItem;

    public PachinkoItemOrbObjectInstance(ObjectSpawn spawn) {
        super(spawn, "PachinkoItemOrb");
    }

    /**
     * loc_4A238 changes the same SST into loc_4A34C's reward. The Java
     * delegate is embedded in this slot, so it must be captured by its owner,
     * rather than encoded as a reference to another managed object.
     */
    private record RewardState(ObjectSpawn originalSpawn, ObjectSpawn rewardSpawn,
                               PerObjectRewindSnapshot rewardState)
            implements PerObjectRewindSnapshot.ObjectSubclassRewindExtra { }

    @Override
    public PachinkoItemOrbObjectInstance recreateForRewind(RewindRecreateContext context) {
        // getSpawn() exposes the live converted reward. Constructor ownership
        // must still retain the original orb for a later reverse restore.
        ObjectSpawn original = context.state() != null
                && context.state().objectSubclassExtra() instanceof RewardState state
                ? state.originalSpawn() : context.spawn();
        return new PachinkoItemOrbObjectInstance(original);
    }

    @Override
    public PerObjectRewindSnapshot captureRewindState(RewindCaptureContext context) {
        // Context overloads retain the inherited generic compact scalar path
        // for armed/touch/animation state; only the embedded lifetime is added.
        return super.captureRewindState(context).withObjectSubclassExtra(new RewardState(spawn,
                rewardItem == null ? null : rewardItem.getSpawn(),
                rewardItem == null ? null : rewardItem.captureRewindState(context)));
    }

    @Override
    public void restoreRewindState(PerObjectRewindSnapshot snapshot, RewindCaptureContext context) {
        super.restoreRewindState(snapshot, context);
        // An absent delegate is an actual pre-conversion state; reverse restore
        // must retire a later reward as well as hydrate a captured active one.
        rewardItem = null;
        if (snapshot.objectSubclassExtra() instanceof RewardState state && state.rewardState() != null) {
            rewardItem = GumballItemObjectInstance.createPachinkoItem(state.rewardSpawn());
            rewardItem.setServices(services());
            rewardItem.restoreRewindState(state.rewardState(), context);
        }
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        animationVIntRunCount = vIntRunCount;
        if (rewardItem != null) {
            rewardItem.update(vIntRunCount, playerEntity);
            if (rewardItem.isDestroyedRespawnable()) {
                setDestroyedByOffscreen();
            } else if (rewardItem.isDestroyed()) {
                setDestroyed(true);
            }
            return;
        }

        updateUnconvertedOrb(vIntRunCount);
        // loc_4A31A (sonic3k.asm:96890-96909) checks the band after the orb routine.
        PachinkoVerticalBand.retireOutsideBand(this, tryServices());
    }

    private void updateUnconvertedOrb(int vIntRunCount) {
        // ROM sonic3k.asm:96836 (loc_4A238): tst.b collision_property(a0) / bne.s loc_4A274 —
        // conversion only proceeds once the touch signal reads clear (the player has broken
        // contact since arming). Consume the resolved signal now; onTouchResponse will set it
        // again if the touch-response pass (which runs after this update) finds a fresh overlap.
        boolean touchedNow = touchedLastResolvedFrame;
        touchedLastResolvedFrame = false;

        if (!armed) {
            // ROM sonic3k.asm:96824-96827 (loc_4A218): tst.b collision_property(a0) / beq.s
            // loc_4A228 — a nonzero property arms the orb but does NOT convert this frame.
            if (touchedNow) {
                armed = true;
            }
            return;
        }

        if (touchedNow) {
            // ROM loc_4A238->loc_4A274: still touching — stay armed, try again next frame.
            return;
        }

        // ROM loc_4A238 fallthrough (sonic3k.asm:96838-96850): touch has been released —
        // resolve the reward subtype from Level_frame_counter and convert.
        //
        // The object-visible vIntRunCount is ROM V_int_run_count, but this lookup reads the
        // distinct Level_frame_counter. Those clocks de-phase across lag frames, so resolve
        // the ROM-aligned level counter explicitly instead of substituting the update clock.
        int romFrameCounter = resolveRomFrameCounter(vIntRunCount);
        convertToReward(romFrameCounter);
    }

    /**
     * Reads {@code Level_frame_counter}, not the object manager's dispatch ordinal:
     * the initial {@code Process_Sprites} setup advances only the latter. Bare
     * component fixtures without a level manager retain their declared update clock.
     */
    private int resolveRomFrameCounter(int vIntRunCount) {
        var levelManager = services().levelManager();
        return levelManager != null ? levelManager.getFrameCounter() : vIntRunCount;
    }

    @Override
    public int getCollisionFlags() {
        return rewardItem != null ? rewardItem.getCollisionFlags() : COLLISION_FLAGS;
    }

    @Override
    public int getCollisionProperty() {
        return rewardItem != null ? rewardItem.getCollisionProperty() : 0;
    }

    @Override
    public TouchResponseProfile getTouchResponseProfile() {
        return TOUCH_RESPONSE_PROFILE;
    }

    @Override
    public TouchResponseProfile getTouchResponseProfile(boolean multiRegionSource) {
        return TOUCH_RESPONSE_PROFILE;
    }

    @Override
    public void onTouchResponse(PlayableEntity player, TouchResponseResult result, int frameCounter) {
        if (rewardItem != null) {
            rewardItem.onTouchResponse(player, result, frameCounter);
            return;
        }
        touchedLastResolvedFrame = true;
    }

    @Override
    public int getX() {
        return rewardItem != null ? rewardItem.getX() : super.getX();
    }

    @Override
    public int getY() {
        return rewardItem != null ? rewardItem.getY() : super.getY();
    }

    @Override
    public ObjectSpawn getSpawn() {
        return rewardItem != null ? rewardItem.getSpawn() : super.getSpawn();
    }

    private void convertToReward(int frameCounter) {
        playSfx(Sonic3kSfx.BLUE_SPHERE);

        int rewardSubtype = resolveRewardSubtype(getY(), frameCounter);

        ObjectSpawn rewardSpawn = new ObjectSpawn(
                getX(), getY(), spawn.objectId() - 2, rewardSubtype,
                spawn.renderFlags(), false, 0, spawn.layoutIndex());
        rewardItem = GumballItemObjectInstance.createPachinkoItem(rewardSpawn);
        rewardItem.setServices(services());
    }

    static int resolveRewardSubtype(int yPos, int levelFrameCounter) {
        // ROM loc_4A238 (sonic3k.asm:96841-96848):
        //   move.b  y_pos(a0),d1   ; big-endian byte read = HIGH byte of the y_pos word
        //   andi.w  #$F,d1         ; -> (y_pos >> 8) & $F, i.e. bits 8-11 of the pixel Y
        //   lsl.w   #2,d1
        //   move.w  (Level_frame_counter).w,d0 / andi.w #3,d0 / add.w d1,d0
        //   move.b  (byte_1E4484,d0.w),subtype(a0)
        // The reward index keys on the HIGH byte of y_pos, NOT the low nibble of the full
        // position (`move.b` on a big-endian word reads the MSB). Reading the low nibble
        // (`yPos & $F`) collapses the base to a wrong 0-15 band and selects the wrong
        // reward subtype (e.g. the y=$08B0 orb resolves to subtype 7 / bubble shield via
        // base ($08 & $F)<<2 = $20, not subtype 1/3 via base 0).
        int rewardIndex = ((((yPos >> 8) & 0x0F) << 2) + (levelFrameCounter & 3)) & 0x3F;
        return REWARD_TABLE[rewardIndex];
    }

    private void playSfx(Sonic3kSfx sfx) {
        try {
            services().playSfx(sfx.id);
        } catch (Exception e) {
            // Keep gameplay logic independent from audio state.
        }
    }

    @Override
    public int getPriorityBucket() {
        return rewardItem != null ? rewardItem.getPriorityBucket() : RenderPriority.clamp(4);
    }

    @Override
    public boolean isHighPriority() {
        return rewardItem == null || rewardItem.isHighPriority();
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (rewardItem != null) {
            rewardItem.appendRenderCommands(commands);
            return;
        }
        PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.PACHINKO_ITEM_ORB);
        if (renderer == null) {
            return;
        }
        boolean hFlip = (spawn.renderFlags() & 0x1) != 0;
        boolean vFlip = (spawn.renderFlags() & 0x2) != 0;
        int frame = ANIMATION[animationVIntRunCount & 0x7];
        renderer.drawFrameIndex(frame, spawn.x(), spawn.y(), hFlip, vFlip);
    }
}
