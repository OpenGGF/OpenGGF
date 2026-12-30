package com.openggf.game.sonic3k.objects;

import com.openggf.sprites.playable.CutsceneControl;
import com.openggf.game.sonic3k.audio.S3kLevelMusicRestore;
import com.openggf.level.objects.PlayerControlOwners;
import com.openggf.game.rewind.identity.PlayerRefId;
import com.openggf.game.rewind.schema.RewindCaptureContext;

import com.openggf.camera.Camera;
import com.openggf.game.CharacterKey;
import com.openggf.game.PlayableEntity;
import com.openggf.game.save.SaveReason;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.game.sonic3k.audio.Sonic3kMusic;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectPlayerParticipationPolicy;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.SpawnCoordinateRewindRecreatable;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.ObjectControlState;
import com.openggf.sprites.playable.PlayableSpriteInternalAccess;

import java.util.List;

/**
 * AIZ2 post-boss controller. All routes wait for the floating capsule and walk
 * to the same arena-relative stop. Sonic and Tails wait for the cutscene button.
 * Knuckles jumps and falls under the boss controller's direct control.
 *
 * <p>ROM reference: loc_694D4 onward.
 *
 * <p>Sonic and Tails sequence:
 * <ol>
 *   <li>Wait for egg capsule release (results screen finished)</li>
 *   <li>Play level music, force Sonic right until X &ge; stop coordinate</li>
 *   <li>Stop Sonic, spawn cutscene Knuckles</li>
 *   <li>Wait for Knuckles to finish his laugh/jump/button sequence</li>
 *   <li>Bridge collapses, Sonic falls in hurt animation</li>
 *   <li>Transition to HCZ when Sonic falls past Y threshold</li>
 * </ol>
 */
public class Aiz2BossEndSequenceController extends AbstractObjectInstance
        implements SpawnCoordinateRewindRecreatable {

    // ROM: Camera_stored_max_X_pos = _unkFA84 + $158
    private static final int MAX_X_TARGET_OFFSET = 0x158;
    // ROM: loc_69526 — stop walking when x_pos >= _unkFA84 + $1F8
    private static final int PLAYER_STOP_X_OFFSET = 0x1F8;
    // ROM: loc_695A8 — transition when y_pos >= _unkFA86 + $1E6
    private static final int NEXT_LEVEL_Y_OFFSET = 0x1E6;
    private static final int POST_RESULTS_CONTROL_RESTORE_DELAY = 1;
    private static final int POST_DEFEAT_CAMERA_MAX_Y_TARGET = 0x1000;
    private static final int INC_LEVEL_END_Y_GRADUAL_STEP = 0x8000;
    private static final int AIRBORNE_CAMERA_TARGET_OFFSET = 0x80;
    private static final int KNUCKLES_FALL_MAPPING = 0xCB;
    private static final int NORMAL_OBJECT_GRAVITY = 0x38;

    enum KnucklesEndingPhase { NONE, JUMP, FALL }

    // Non-final so the generic rewind field capturer reapplies them after a
    // generic recreate. The captured spawn x/y make these correct before reapply.
    private int arenaMaxX;
    private int arenaBaseY;
    private boolean initialized;
    private boolean postCapsuleSequenceStarted;
    private boolean pendingButtonInputRelease;
    private boolean knucklesSpawned;
    private boolean buttonHandled;
    private boolean transitionRequested;
    private boolean pendingLookUpInputAfterStop;
    private boolean postButtonMaxYReleaseActive;
    private int postButtonMaxYAccumulator;
    private int postResultsControlRestoreDelay = -1;
    private KnucklesEndingPhase knucklesEndingPhase = KnucklesEndingPhase.NONE;

    private final PlayerControlOwners objectControlOwners = new PlayerControlOwners();

    private final PlayerControlOwners inputLockOwners = new PlayerControlOwners();

    private final PlayerControlOwners forcedInputOwners = new PlayerControlOwners();

    public Aiz2BossEndSequenceController(int arenaMaxX, int arenaBaseY) {
        super(new ObjectSpawn(arenaMaxX, arenaBaseY, Sonic3kObjectIds.EGG_CAPSULE, 0, 0, false, 0),
                "AIZ2BossEndSequence");
        this.arenaMaxX = arenaMaxX;
        this.arenaBaseY = arenaBaseY;
    }

    Aiz2BossEndSequenceController(ObjectSpawn spawn) {
        this(spawn.x(), spawn.y());
    }

    @Override
    public void releasePlayersForVisualDirection() {
        for (var player : objectControlOwners.players()) {
            ObjectControlState.none().applyTo(player);
            if (knucklesEndingPhase == KnucklesEndingPhase.FALL) {
                player.setObjectMappingFrameControl(false);
            }
            player.setForcedAnimationId(-1);
        }
        for (var player : inputLockOwners.players()) player.setControlLocked(false);
        for (var player : forcedInputOwners.players()) {
            player.clearForcedInputMask();
            player.setForceInputRight(false);
        }
        objectControlOwners.clear();
        inputLockOwners.clear();
        forcedInputOwners.clear();
    }

    ControlOwners captureControlOwners(RewindCaptureContext context) {
        return new ControlOwners(objectControlOwners.capture(context), inputLockOwners.capture(context), forcedInputOwners.capture(context));
    }

    void restoreControlOwners(ControlOwners state, RewindCaptureContext context) {
        objectControlOwners.restore(state.object(), context);
        inputLockOwners.restore(state.input(), context);
        forcedInputOwners.restore(state.forced(), context);
    }

    record ControlOwners(List<PlayerRefId> object, List<PlayerRefId> input, List<PlayerRefId> forced) { }

    void configureArena(int arenaMaxX, int arenaBaseY) {
        this.arenaMaxX = arenaMaxX;
        this.arenaBaseY = arenaBaseY;
    }

    SequenceSnapshot captureSequenceState() {
        return new SequenceSnapshot(arenaMaxX, arenaBaseY, initialized,
                postCapsuleSequenceStarted, pendingButtonInputRelease,
                knucklesSpawned, buttonHandled, transitionRequested,
                pendingLookUpInputAfterStop, postButtonMaxYReleaseActive,
                postButtonMaxYAccumulator, postResultsControlRestoreDelay, knucklesEndingPhase);
    }

    void restoreSequenceState(SequenceSnapshot snapshot) {
        arenaMaxX = snapshot.arenaMaxX();
        arenaBaseY = snapshot.arenaBaseY();
        initialized = snapshot.initialized();
        postCapsuleSequenceStarted = snapshot.postCapsuleSequenceStarted();
        pendingButtonInputRelease = snapshot.pendingButtonInputRelease();
        knucklesSpawned = snapshot.knucklesSpawned();
        buttonHandled = snapshot.buttonHandled();
        transitionRequested = snapshot.transitionRequested();
        pendingLookUpInputAfterStop = snapshot.pendingLookUpInputAfterStop();
        postButtonMaxYReleaseActive = snapshot.postButtonMaxYReleaseActive();
        postButtonMaxYAccumulator = snapshot.postButtonMaxYAccumulator();
        postResultsControlRestoreDelay = snapshot.postResultsControlRestoreDelay();
        knucklesEndingPhase = snapshot.knucklesEndingPhase();
    }

    record SequenceSnapshot(int arenaMaxX, int arenaBaseY, boolean initialized,
                            boolean postCapsuleSequenceStarted, boolean pendingButtonInputRelease,
                            boolean knucklesSpawned, boolean buttonHandled, boolean transitionRequested,
                            boolean pendingLookUpInputAfterStop, boolean postButtonMaxYReleaseActive,
                            int postButtonMaxYAccumulator, int postResultsControlRestoreDelay,
                            KnucklesEndingPhase knucklesEndingPhase) { }

    @Override
    public int getX() {
        return arenaMaxX;
    }

    @Override
    public int getY() {
        return arenaBaseY;
    }

    @Override
    public boolean isPersistent() {
        return true;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        if (!(playerEntity instanceof AbstractPlayableSprite player)) {
            return;
        }

        if (!initialized) {
            initialize(player);
        }

        // Wait for results screen to finish (egg capsule sets this flag)
        if (!Aiz2BossEndSequenceState.isEggCapsuleReleased()) {
            player.clearForcedInputMask();
            player.setForceInputRight(false);
            return;
        }

        if (postResultsControlRestoreDelay < 0) {
            postResultsControlRestoreDelay = postResultsControlRestoreDelay();
        }
        if (postResultsControlRestoreDelay > 0) {
            postResultsControlRestoreDelay--;
            clearPositiveLockedSidekickLogicalWord(player);
            if (postResultsControlRestoreDelay == 0) {
                // loc_694D4 calls Restore_PlayerControl/2 after the results
                // owner clears _unkFAA8.  That entry clears object_control
                // and publishes WAIT, but leaves Ctrl_1_locked set; the
                // following loc_69526 entry publishes the first RIGHT word
                // after the next player pass.
                restoreNativePlayerControlsAfterResults(player);
            } else {
                holdEndingPose(player);
            }
            return;
        }

        if (knucklesEndingPhase != KnucklesEndingPhase.NONE) {
            updateKnucklesEnding(player);
            return;
        }

        if (pendingButtonInputRelease) {
            pendingButtonInputRelease = false;
            player.clearForcedInputMask();
            player.setForceInputRight(false);
        }

        // Start post-capsule sequence (music + walk right)
        boolean startedPostCapsuleSequenceNow = !postCapsuleSequenceStarted;
        if (startedPostCapsuleSequenceNow) {
            startPostCapsuleSequence(player);
        }
        clearPositiveLockedSidekickLogicalWord(player);
        if (pendingLookUpInputAfterStop) {
            pendingLookUpInputAfterStop = false;
            player.setForceInputRight(false);
            player.clearForcedInputMask();
            forcedInputOwners.add(player);
            player.setForcedInputMask(AbstractPlayableSprite.INPUT_UP);
        }

        // Phase: Walk right until reaching stop coordinate
        if (!knucklesSpawned) {
            int stopX = arenaMaxX + PLAYER_STOP_X_OFFSET;
            if (player.getCentreX() < stopX) {
                // ROM: loc_69526 — force right until x_pos >= threshold
                inputLockOwners.add(player);
                CutsceneControl.lockInput(player);
                forceRightLogicalInput(player);
                setSidekickControlLocked(player, true);
                return;
            }

            // AIZEndBoss_StopPlayer (sonic3k.asm:138361-138378) zeroes speed
            // before branching on Player_1's character.
            inputLockOwners.add(player);
            CutsceneControl.lockInput(player);
            player.setXSpeed((short) 0);
            player.setYSpeed((short) 0);
            player.setGSpeed((short) 0);
            if (CharacterKey.KNUCKLES.equals(player.characterKey())) {
                forcedInputOwners.add(player);
                player.setForcedInputMask(AbstractPlayableSprite.INPUT_JUMP);
                knucklesEndingPhase = KnucklesEndingPhase.JUMP;
                return;
            }
            knucklesSpawned = true;
            // ROM loc_69546 only runs Stop_Object and advances the controller.
            // loc_69588 writes UP on the next object pass, after the next
            // player physics tick has consumed the previous RIGHT logical word.
            pendingLookUpInputAfterStop = true;
            setSidekickControlLocked(player, true);
            // AIZEndBoss_StopPlayer uses AllocateObject, not
            // CreateChild6_Simple (sonic3k.asm:138364-138369). A lower free
            // SST slot waits for the next scan; allocating after this owner
            // instead can start the cutscene on this same scan.
            spawnFreeChild(CutsceneKnucklesAiz2Instance::createDefault);
        }

        // Phase: Wait for button press (triggered by Knuckles animation)
        if (!buttonHandled && Aiz2BossEndSequenceState.isButtonPressed()) {
            buttonHandled = true;
            // The button already owns P1's unlock and input-override release.
            // Retain the cleanup for standalone controller callers which only
            // publish the flag, without a live button owner.
            pendingButtonInputRelease = true;
            inputLockOwners.remove(player);
            player.setControlLocked(false);
            beginMaxYRelease();
            // AIZEndBoss_StartLevelTransitionCheck changes this SST's routine
            // and returns. Only the next dispatch tests Y (sonic3k.asm:
            // 138327-138340). The folded independent camera child still runs.
            updatePostButtonCameraMaxYRelease();
            return;
        }
        // Phase: Wait for player to fall past Y threshold, then transition
        if (buttonHandled && requestTransitionAtFallThreshold(player)) {
            return;
        }
        updatePostButtonCameraMaxYRelease();
    }

    private void updateKnucklesEnding(AbstractPlayableSprite player) {
        if (knucklesEndingPhase == KnucklesEndingPhase.JUMP) {
            // AIZEndBoss_KnucklesFallSetup (sonic3k.asm:138409-138423)
            // replaces the takeoff press with held C only. Continuing to
            // press C here would start a glide before reaching the apex.
            PlayableSpriteInternalAccess.setForcedInputMasks(player, AbstractPlayableSprite.INPUT_JUMP, 0);
            player.setHighPriority(true);
            if (player.getYSpeed() >= 0) {
                knucklesEndingPhase = KnucklesEndingPhase.FALL;
                objectControlOwners.add(player);
                ObjectControlState.nativeBit7FullControl().applyTo(player);
                // loc_16614 (sonic3k.asm:30489-30498) skips Animate_Knuckles
                // and Knuckles_Load_PLC while object_control bit 1 is set.
                player.setObjectMappingFrameControl(true);
                player.setMappingFrame(KNUCKLES_FALL_MAPPING);
                beginMaxYRelease();
                updatePostButtonCameraMaxYRelease();
            }
            return;
        }

        // AIZEndBoss_KnucklesFall calls MoveSprite_NormGravity, which uses
        // the old 8.8 velocity for position and adds $38 to Y speed
        // (sonic3k.asm:138426-138429,178468-178479).
        NativePositionOps.addXPos16_16(player, player.getXSpeed() << 8);
        NativePositionOps.addYPos16_16(player, player.getYSpeed() << 8);
        player.setYSpeed((short) (player.getYSpeed() + NORMAL_OBJECT_GRAVITY));
        if (!requestTransitionAtFallThreshold(player)) {
            updatePostButtonCameraMaxYRelease();
        }
    }

    private void beginMaxYRelease() {
        services().camera().setMaxYTarget((short) POST_DEFEAT_CAMERA_MAX_Y_TARGET);
        postButtonMaxYReleaseActive = true;
        postButtonMaxYAccumulator = 0;
    }

    private boolean requestTransitionAtFallThreshold(AbstractPlayableSprite player) {
        if (transitionRequested || (player.getCentreY() & 0xFFFF) < arenaBaseY + NEXT_LEVEL_Y_OFFSET) {
            return false;
        }
        transitionRequested = true;
        // AIZEndBoss_CheckLevelTransitionY requests the new level before the
        // camera pass or the later camera child (sonic3k.asm:138396-138406).
        Camera camera = services().camera();
        if (knucklesEndingPhase != KnucklesEndingPhase.FALL) {
            camera.setY((short) ((player.getPrePhysicsCentreY() & 0xFFFF) - AIRBORNE_CAMERA_TARGET_OFFSET));
        }
        camera.setFrozen(true);
        services().requestSessionSave(SaveReason.PROGRESSION_SAVE);
        services().requestZoneAndAct(Sonic3kZoneIds.ZONE_HCZ, 0, true);
        return true;
    }

    private void initialize(AbstractPlayableSprite player) {
        initialized = true;
        Aiz2BossEndSequenceState.triggerBridgeDrop();
        player.clearForcedInputMask();
        player.setForceInputRight(false);
    }

    private void holdEndingPose(AbstractPlayableSprite player) {
        objectControlOwners.add(player);
        inputLockOwners.add(player);
        CutsceneControl.lockInput(player);
        player.clearForcedInputMask();
        player.setForceInputRight(false);
        player.setXSpeed((short) 0);
        player.setYSpeed((short) 0);
        player.setGSpeed((short) 0);
        ObjectControlState.nativeBit7FullControl().applyTo(player);
    }

    private int postResultsControlRestoreDelay() {
        // The first boss entry that reads _unkFAA8 clear restores controls
        // and returns; walking starts on its following dispatch
        // (AIZEndBoss_StartPostDefeatCutscene, sonic3k.asm:138328-138341).
        // One phase entry is consumed here, without adding a synthetic wait.
        return POST_RESULTS_CONTROL_RESTORE_DELAY;
    }

    private void restoreNativePlayerControlsAfterResults(AbstractPlayableSprite player) {
        for (PlayableEntity candidate : services().playerQuery().playersFor(
                ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS)) {
            if (!(candidate instanceof AbstractPlayableSprite sprite)) {
                continue;
            }
            ObjectControlState.none().applyTo(sprite);
            objectControlOwners.remove(sprite);
            sprite.setAir(false);
            sprite.setForcedAnimationId(-1);
            sprite.setAnimationId(Sonic3kAnimationIds.WAIT);
            sprite.getAnimationManager().publishPreviousAnimationId(
                    Sonic3kAnimationIds.WAIT.id());
            sprite.setAnimationFrameIndex(0);
            sprite.setAnimationTick(0);
        }
        // AIZEndBoss_StartPostDefeatCutscene restores music after results,
        // before the first walk dispatch (sonic3k.asm:138263-138275).
        int music = services().levelManager() != null
                ? services().levelManager().getApparentLevelMusicId()
                : services().getCurrentLevelMusicId();
        S3kLevelMusicRestore.select(services(), music);
        if (player.getInvincibleFrames() > 0 || player.isSuperSonic()) {
            music = Sonic3kMusic.INVINCIBILITY.id;
        }
        if (music >= 0) services().playMusic(music);
        // Restore_PlayerControl does not clear Ctrl_1_locked; loc_694D4
        // explicitly leaves the main input latch asserted for loc_69526.
        inputLockOwners.add(player);
        CutsceneControl.lockInput(player);
        spawnChild(() -> new PostResultsGradualMaxX(
                arenaMaxX + MAX_X_TARGET_OFFSET));
    }

    private void startPostCapsuleSequence(AbstractPlayableSprite player) {
        postCapsuleSequenceStarted = true;
        ObjectControlState.none().applyTo(player);
        objectControlOwners.remove(player);
        inputLockOwners.add(player);
        CutsceneControl.lockInput(player);
        forceRightLogicalInput(player);
        restoreSidekickPostResultsControl(player);
        setSidekickControlLocked(player, true);
    }

    private void forceRightLogicalInput(AbstractPlayableSprite player) {
        forcedInputOwners.add(player);
        // ROM writes Ctrl_1_logical after both playable slots have already run.
        // The next Sonic_RecordPos call therefore records this word; do not
        // overwrite the current follower-history slot here.
        player.setForceInputRight(false);
        player.setForcedInputMask(AbstractPlayableSprite.INPUT_RIGHT);
    }

    private void updatePostButtonCameraMaxYRelease() {
        if (!postButtonMaxYReleaseActive) {
            return;
        }

        Camera camera = services().camera();
        if (camera == null) {
            return;
        }

        postButtonMaxYAccumulator = (postButtonMaxYAccumulator + INC_LEVEL_END_Y_GRADUAL_STEP) & 0xFFFFFFFF;
        int yDelta = (postButtonMaxYAccumulator >>> 16) & 0xFFFF;
        int nextMaxY = (camera.getMaxY() & 0xFFFF) + yDelta;
        if (nextMaxY >= POST_DEFEAT_CAMERA_MAX_Y_TARGET) {
            camera.setMaxY((short) POST_DEFEAT_CAMERA_MAX_Y_TARGET);
            postButtonMaxYReleaseActive = false;
            return;
        }

        camera.setMaxY((short) nextMaxY);
        camera.setMaxYTarget((short) POST_DEFEAT_CAMERA_MAX_Y_TARGET);
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
    }

    private void setSidekickControlLocked(AbstractPlayableSprite player, boolean locked) {
        ObjectPlayerQuery query = new ObjectPlayerQuery(
                () -> player,
                () -> services().playerQuery().sidekicks());
        for (PlayableEntity sidekick : query.playersFor(
                ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS)) {
            if (sidekick == player) {
                continue;
            }
            if (sidekick instanceof AbstractPlayableSprite sprite) {
                if (locked) inputLockOwners.add(sprite); else inputLockOwners.remove(sprite);
                sprite.setControlLocked(locked);
                if (!locked) {
                    sprite.clearForcedInputMask();
                }
            }
        }
    }

    private void clearPositiveLockedSidekickLogicalWord(AbstractPlayableSprite player) {
        ObjectPlayerQuery query = new ObjectPlayerQuery(
                () -> player,
                () -> services().playerQuery().sidekicks());
        for (PlayableEntity sidekick : query.playersFor(
                ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS)) {
            if (sidekick == player) {
                continue;
            }
            if (sidekick instanceof AbstractPlayableSprite sprite
                    && sprite.getCpuController() != null) {
                // ROM loc_863C0 runs after Player_2 and uses a positive
                // Ctrl_2_locked byte: CPU control still executes, then this
                // object clears Ctrl_2_logical before the frame is observed.
                sprite.getCpuController().clearController2LogicalLatch();
            }
        }
    }

    /** ROM {@code Child6_IncLevX}/{@code Obj_IncLevEndXGradual}. */
    static final class PostResultsGradualMaxX extends AbstractObjectInstance
            implements SpawnRewindRecreatable {
        private static final int ACCELERATION = 0x4000;

        private int targetMaxX;
        private int accumulator;

        PostResultsGradualMaxX(int targetMaxX) {
            super(new ObjectSpawn(targetMaxX, 0, 0, 0, 0, false, 0),
                    "AIZ2PostResultsGradualMaxX");
            this.targetMaxX = targetMaxX;
        }

        PostResultsGradualMaxX(ObjectSpawn spawn) {
            this(spawn.x());
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            Camera camera = services().camera();
            accumulator += ACCELERATION;
            int next = (camera.getMaxX() & 0xFFFF) + (accumulator >>> 16);
            if (next >= targetMaxX) {
                camera.setMaxX((short) targetMaxX);
                ObjectLifetimeOps.expireDynamic(this);
                return;
            }
            camera.setMaxX((short) next);
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
        }
    }

    private void restoreSidekickPostResultsControl(AbstractPlayableSprite player) {
        ObjectPlayerQuery query = new ObjectPlayerQuery(
                () -> player,
                () -> services().playerQuery().sidekicks());
        for (PlayableEntity sidekick : query.playersFor(
                ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS)) {
            if (sidekick == player) {
                continue;
            }
            if (sidekick instanceof AbstractPlayableSprite sprite) {
                ObjectControlState.none().applyTo(sprite);
                sprite.setForcedAnimationId(-1);
            }
        }
    }
}
