package com.openggf.game.sonic3k.objects;

import com.openggf.level.objects.PlayerControlOwners;

import com.openggf.game.PlayableEntity;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.runtime.S3kRuntimeStates;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.ObjectPlayerParticipationPolicy;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RomObjectCodePointerProvider;
import com.openggf.level.objects.SolidExecutionMode;
import com.openggf.level.objects.SolidObjectParams;
import com.openggf.level.objects.SolidObjectProvider;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.ObjectControlState;

import java.util.ArrayList;
import java.util.List;

/**
 * Shared S3K upright {@code Obj_EggCapsule} behavior.
 *
 * <p>ROM contract: body runs {@code SolidObjectFull} with
 * {@code d1=$2B,d2=$18,d3=$18}; the top button is a child at
 * {@code child_dy=-$24} using {@code d1=$1B,d2=4,d3=6}. Standing contact with
 * that child sets the parent trigger bit consumed by the capsule-open routine.
 */
public abstract class AbstractS3kUprightEggCapsuleInstance extends AbstractS3kEggCapsuleInstance
        implements SolidObjectProvider, RomObjectCodePointerProvider {
    private static final int BODY_HALF_WIDTH = 0x2B;
    private static final int BODY_HALF_HEIGHT = 0x18;
    private static final int BUTTON_Y_OFFSET = -0x24;

    private int centreX;
    private int centreY;
    private boolean buttonTriggered;
    protected boolean resultsStarted;
    private boolean sidekickEndPoseWaiting;
    private final List<PlayableEntity> resultsSolidContactPlayers = new ArrayList<>();

    protected final PlayerControlOwners sidekickPoseOwners = new PlayerControlOwners();
    private boolean buttonAllocationAttempted;

    protected AbstractS3kUprightEggCapsuleInstance(ObjectSpawn spawn, String name) {
        super(spawn, name);
        this.centreX = spawn.x();
        this.centreY = spawn.y();
    }

    protected AbstractS3kUprightEggCapsuleInstance(int x, int y, String name) {
        this(new ObjectSpawn(x, y, Sonic3kObjectIds.EGG_CAPSULE, 0, 0, false, 0), name);
    }

    @Override
    public void releasePlayersForVisualDirection() {
        sidekickEndPoseWaiting = false;
        // Release only players acquired by this capsule; idle removal must not
        // reset an unrelated native holder or the world's team.
        for (var owned : List.copyOf(resultsSolidContactPlayers)) {
            if (owned instanceof AbstractPlayableSprite sprite) {
                ObjectControlState.none().applyTo(sprite);
                sprite.setControlLocked(false);
            }
        }
        resultsSolidContactPlayers.clear();
        for (var sprite : sidekickPoseOwners.players()) {
            if (sprite.getCpuController() != null) sprite.getCpuController().cancelQueuedNativeEndingPose();
            if (sprite.isObjectControlled() && sprite.getAnimationId() == Sonic3kAnimationIds.VICTORY.id()) {
                ObjectControlState.none().applyTo(sprite);
                sprite.setForcedAnimationId(-1);
            }
        }
        super.releasePlayersForVisualDirection();
        sidekickPoseOwners.clear();
    }

    @Override
    public int getX() {
        return centreX;
    }

    @Override
    public int getY() {
        return centreY;
    }

    @Override
    public boolean isPersistent() {
        return true;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        installButton();
        // Obj_EggCapsule dispatches its routine before its SolidObjectFull
        // tail (sonic3k.asm:181592-181603). A landing at the tail should
        // reach sub_868F8's grounded check on the following dispatch.
        updateCapsuleRoutine(vIntRunCount, player);
        checkpointAll();
    }

    private void updateCapsuleRoutine(int vIntRunCount, PlayableEntity player) {
        if (!opened) {
            if (buttonTriggered) {
                openCapsule();
            }
            return;
        }

        if (resultsStarted) {
            if (sidekickEndPoseWaiting && endOfLevelFlagSet()) {
                // loc_86626 runs Check_TailsEndPose before SolidObjectFull
                // (sonic3k.asm:181680-181682,182013-182035).
                sidekickEndPoseWaiting = applySidekickEndPosesNow(player);
            }
            updateAfterResultsStarted(vIntRunCount, player);
            return;
        }
        if (--postOpenTimer < 0 && player instanceof AbstractPlayableSprite sprite
                && !sprite.getAir() && !sprite.getDead()) {
            startResults(sprite);
        }
    }

    /** loc_8657A (sonic3k.asm:181618-181624) tries once, after the body. */
    protected final void installButton() {
        if (buttonAllocationAttempted) return;
        buttonAllocationAttempted = true;
        spawnChild(() -> new S3kUprightEggCapsuleButton(this, getX(), getY() + BUTTON_Y_OFFSET));
    }

    // ObjDat_EggCapsule (sonic3k.asm:182246-182250) sets the sprite extents.
    // Player balance uses that width, independently of SolidObjectFull's padding.
    @Override public int getOnScreenHalfWidth() { return 0x20; }
    @Override public int getOnScreenHalfHeight() { return 0x20; }
    @Override public int romObjectCodePointerHighWord() { return 0x0008; }

    @Override
    public SolidObjectParams getSolidParams() {
        return SolidObjectParams.of(BODY_HALF_WIDTH, BODY_HALF_HEIGHT, BODY_HALF_HEIGHT);
    }

    @Override
    public SolidExecutionMode solidExecutionMode() {
        return SolidExecutionMode.MANUAL_CHECKPOINT;
    }

    @Override
    public boolean skipsCpuSidekickWhenRenderFlagOffScreen() {
        // Obj_EggCapsule calls SolidObjectFull, whose wrapper tests Player_2's
        // render_flags sign before dispatching SolidObjectFull_1P.
        return true;
    }

    protected final boolean isOpened() {
        return opened;
    }

    protected final boolean isResultsStarted() {
        return resultsStarted;
    }

    /**
     * ROM {@code _unkFAA8}, which {@code Check_TailsEndPose} requires before it ends
     * Player_2 (sonic3k.asm:182015-182036). Bosses normally set it before their
     * capsule opens.
     */
    protected boolean endOfLevelFlagSet() {
        return true;
    }

    protected void updateAfterResultsStarted(int frameCounter, PlayableEntity player) {
    }

    /**
     * Whether a folded route's native {@code Obj_LevelResults} slot is known to
     * execute later than the capsule during the allocation pass.
     */
    protected boolean nativeResultsRunsInAllocationPass() {
        return false;
    }

    protected PlayerCharacter resolvePlayerCharacter() {
        if (services().configuration() == null) {
            return PlayerCharacter.SONIC_ALONE;
        }
        return S3kRuntimeStates.resolvePlayerCharacter(
                services().zoneRuntimeRegistry(),
                services().configuration());
    }

    /** loc_8672A signals the upright parent from a separately dispatched button. */
    public final void signalButtonPressed() {
        buttonTriggered = true;
    }

    protected final void openCapsule() {
        if (opened) {
            return;
        }
        initializeCapsuleOpening();
        spawnOpeningChildren();
    }

    protected final boolean isButtonTriggered() {
        return buttonTriggered;
    }

    private void startResults(AbstractPlayableSprite player) {
        resultsStarted = true;
        if (services().gameState() != null) {
            services().gameState().setEndOfLevelActive(true);
        }
        for (PlayableEntity candidate : resultParticipants(player)) {
            if (candidate instanceof AbstractPlayableSprite sprite
                    && (sprite == player || sprite.getCpuController() == null)) {
                lockForResults(sprite);
            }
        }
        sidekickEndPoseWaiting = true;
        PlayerCharacter character = resolvePlayerCharacter();
        int currentAct = services().currentAct();
        spawnResultsScreen(character, currentAct, player);
    }

    protected void spawnResultsScreen(PlayerCharacter character, int currentAct, AbstractPlayableSprite player) {
        // sub_868F8 calls AllocateObject, so Obj_LevelResults takes the lowest
        // free SST. If that slot has already run, Obj_LevelResultsInit and its
        // three KosM submissions wait for the next Process_Sprites pass
        // (sonic3k.asm:181994-182008).
        S3kResultsScreenObjectInstance result =
                spawnFreeChild(() -> createResultsScreen(character, currentAct));
        if (result != null && nativeResultsRunsInAllocationPass()
                && services().objectManager().reservedSlotWaitsForNextObjectPass(result.getSlotIndex())) {
            // A folded native object graph can leave the engine capsule in a
            // later SST than the ROM capsule even though the ROM's newly
            // allocated results slot is still ahead of its execution cursor.
            // Consume that real Obj_LevelResultsInit dispatch here; the child
            // remains in its allocated SST for all subsequent passes.
            result.update(services().objectManager().getVblaCounter(), player);
        }
    }

    /** Allows a retained post-capsule owner to keep control of its native handoff. */
    protected S3kResultsScreenObjectInstance createResultsScreen(PlayerCharacter character, int act) {
        return new S3kResultsScreenObjectInstance(character, act);
    }

    private boolean applySidekickEndPosesNow(PlayableEntity player) {
        if (!(player instanceof AbstractPlayableSprite leader)) {
            return true;
        }
        boolean waiting = false;
        for (PlayableEntity candidate : resultParticipants(leader)) {
            if (!(candidate instanceof AbstractPlayableSprite sprite)
                    || sprite == leader || sprite.getCpuController() == null
                    || sidekickPoseOwners.players().contains(sprite)) {
                continue;
            }
            if (sprite.getDead() || sprite.getAir()) {
                waiting = true;
                continue;
            }
            S3kSignpostInstance.applySidekickEndingPose(sidekickPoseOwners.acquire(sprite));
            clearCapsuleBodyPushLatches();
        }
        return waiting;
    }

    private List<PlayableEntity> resultParticipants(AbstractPlayableSprite player) {
        try {
            List<PlayableEntity> queried = services().playerQuery()
                    .playersFor(ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS);
            if (queried.contains(player)) {
                return queried;
            }
            List<PlayableEntity> participants = new ArrayList<>(queried.size() + 1);
            participants.add(player);
            participants.addAll(queried);
            return participants;
        } catch (RuntimeException ignored) {
            List<PlayableEntity> participants = new ArrayList<>();
            participants.add(player);
            participants.addAll(services().playerQuery()
                    .playersFor(ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS));
            return participants;
        }
    }

    private void lockForResults(AbstractPlayableSprite sprite) {
        // Set_PlayerEndingPose keeps the capsule's standing bit. Its signed
        // control still rejects position writes and later fresh contacts.
        if (!resultsSolidContactPlayers.contains(sprite)) {
            resultsSolidContactPlayers.add(sprite);
        }
        // Set_PlayerEndingPose pins movement while leaving Ctrl_1_locked alone
        // (sonic3k.asm:182073-182082). Sonic_RecordPos stores the live logical pad.
        S3kSignpostInstance.applyMainPlayerEndingPose(sprite);
        clearCapsuleBodyPushLatches();
    }

    private void clearCapsuleBodyPushLatches() {
        // Set_PlayerEndingPose clears both push bits on the body only
        // (sonic3k.asm:182073-182082). The later button owns its own contact.
        var manager = services().objectManager();
        if (manager != null) manager.solidContacts().releaseObjectPushLatchForAllPlayers(this);
    }

    @Override
    public boolean preservesObjectManagedRideWhileNotSolidFor(PlayableEntity player) {
        // The standing bit survives loc_1E1CA's signed object_control
        // rejection before it writes the rider's X or Y (sonic3k.asm:41707-41722).
        return resultsStarted && player instanceof AbstractPlayableSprite sprite
                && sprite.isObjectControlled() && !sprite.isObjectControlAllowsCpu()
                && (resultsSolidContactPlayers.contains(player) || sidekickPoseOwners.players().contains(sprite));
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        drawCapsuleBody();
    }
}
