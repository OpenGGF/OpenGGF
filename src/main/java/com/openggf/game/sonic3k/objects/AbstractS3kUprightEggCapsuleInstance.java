package com.openggf.game.sonic3k.objects;

import com.openggf.level.objects.PlayerControlOwners;

import com.openggf.game.PlayableEntity;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.runtime.S3kRuntimeStates;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.EggPrisonAnimalInstance;
import com.openggf.level.objects.MultiPieceSolidProvider;
import com.openggf.level.objects.ObjectPlayerParticipationPolicy;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.SolidContact;
import com.openggf.level.objects.SolidExecutionMode;
import com.openggf.level.objects.SolidObjectParams;
import com.openggf.level.render.PatternSpriteRenderer;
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
        implements MultiPieceSolidProvider {
    protected static final int PIECE_BODY = 0;
    protected static final int PIECE_BUTTON = 1;

    private static final int BODY_HALF_WIDTH = 0x2B;
    private static final int BODY_HALF_HEIGHT = 0x18;
    private static final int BUTTON_Y_OFFSET = -0x24;
    private static final int BUTTON_HALF_WIDTH = 0x1B;
    private static final int BUTTON_AIR_HALF_HEIGHT = 4;
    private static final int BUTTON_GROUND_HALF_HEIGHT = 6;

    private int centreX;
    private int centreY;
    private boolean buttonTriggered;
    protected boolean resultsStarted;
    private boolean sidekickEndPoseWaiting;
    private final List<PlayableEntity> resultsSolidContactPlayers = new ArrayList<>();

    protected final PlayerControlOwners sidekickPoseOwners = new PlayerControlOwners();
    // The folded button keeps its own native push bits when the body poses a player.
    private final PlayerControlOwners buttonPushLatches = new PlayerControlOwners();
    private final PlayerControlOwners buttonPushContacts = new PlayerControlOwners();
    protected S3kBossExplosionController explosionController;
    // Recreated capsules must resume Obj_CreateBossExplosion's timers; its children draw the
    // shared Random_Number seed, which the RNG owner restores separately.
    private final com.openggf.game.rewind.RewindStateful<S3kBossExplosionController.Snapshot> explosionRewind =
            new com.openggf.game.rewind.RewindStateful<>() {
                @Override
                public S3kBossExplosionController.Snapshot captureRewindStateValue() {
                    return explosionController == null ? null : explosionController.captureSnapshot();
                }

                @Override
                public void restoreRewindStateValue(S3kBossExplosionController.Snapshot snapshot) {
                    explosionController = snapshot == null ? null
                            : S3kBossExplosionController.fromSnapshot(snapshot, services().rng());
                }
            };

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

        tickExplosionController();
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

    @Override
    public SolidObjectParams getSolidParams() {
        return getPieceParams(PIECE_BODY);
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

    @Override
    public int getPieceCount() {
        return 2;
    }

    @Override
    public int getPieceX(int pieceIndex) {
        return centreX;
    }

    @Override
    public int getPieceY(int pieceIndex) {
        return pieceIndex == PIECE_BUTTON
                ? centreY + BUTTON_Y_OFFSET
                : centreY;
    }

    @Override
    public int getPieceBalanceWidthPixels(int pieceIndex) {
        // Object-edge balance reads width_pixels, not the SolidObjectFull widths:
        // ObjDat_EggCapsule sets $20 and the button's word_86B3E sets $10
        // (sonic3k.asm:182246-182253), against solid half-widths $2B and $1B.
        return pieceIndex == PIECE_BUTTON ? 0x10 : 0x20;
    }

    @Override
    public SolidObjectParams getPieceParams(int pieceIndex) {
        if (pieceIndex == PIECE_BUTTON) {
            return SolidObjectParams.of(BUTTON_HALF_WIDTH, BUTTON_AIR_HALF_HEIGHT, BUTTON_GROUND_HALF_HEIGHT);
        }
        return SolidObjectParams.of(BODY_HALF_WIDTH, BODY_HALF_HEIGHT, BODY_HALF_HEIGHT);
    }

    @Override
    public void onPieceContact(int pieceIndex, PlayableEntity player, SolidContact contact, int frameCounter) {
        if (pieceIndex != PIECE_BUTTON || contact == null) {
            return;
        }
        if (contact.pushing() && player instanceof AbstractPlayableSprite sprite) {
            buttonPushContacts.add(sprite);
        }
        if (!opened && contact.standing()) {
            triggerButton();
        }
    }

    @Override
    public void setPlayerPushing(PlayableEntity player, boolean pushing) {
        if (player instanceof AbstractPlayableSprite sprite) {
            if (pushing && buttonPushContacts.players().contains(sprite)) {
                buttonPushLatches.add(sprite);
            } else {
                buttonPushLatches.remove(sprite);
            }
            buttonPushContacts.remove(sprite);
        }
    }

    protected final boolean isOpened() {
        return opened;
    }

    protected final boolean isResultsStarted() {
        return resultsStarted;
    }

    protected int animalCount() {
        return 9;
    }

    protected int animalYOffset() {
        return -8;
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

    protected final void triggerButton() {
        buttonTriggered = true;
    }

    /** loc_8672A signals the upright parent from a separately dispatched button. */
    public final void signalButtonPressed() {
        triggerButton();
    }

    protected final void openCapsule() {
        if (opened) {
            return;
        }
        initializeCapsuleOpening();
        // The fragments retire before sub_868F8 scans for the first free slot.
        // Allocating animals first would leave them in the results object's way.
        spawnOpeningFragments();
        // sub_865DE selects subtype $08 (sonic3k.asm:181665-181667).
        // CreateBossExp08 (sonic3k.asm:176802) uses normal explosions with child-owned sfx_Break.
        explosionController = new S3kBossExplosionController(centreX, centreY, 8, services().rng());
        spawnAnimals();
    }

    protected final void tickExplosionController() {
        if (explosionController == null || explosionController.isFinished()) {
            return;
        }
        explosionController.tick();
        for (var entry : explosionController.drainPendingExplosions()) {
            spawnChild(() -> new FbzEndEggCapsuleExplosionController.FbzEndEggCapsuleNormalExplosion(
                    new ObjectSpawn(entry.x(), entry.y(), 0, 0, 0, false, 0), services()));
        }
    }

    private void spawnAnimals() {
        for (int i = 0; i < animalCount(); i++) {
            int animalX = centreX + (i % 2 == 0 ? -(8 + i * 4) : (8 + i * 4));
            int animalY = centreY + animalYOffset();
            int delay = i * 4;
            int artVariant = services().rng().nextBits(1);
            ObjectSpawn animalSpawn = new ObjectSpawn(animalX, animalY, 0x28, 0, 0, false, 0);
            spawnCapsuleAnimal(animalSpawn, delay, artVariant);
        }
    }

    /** Preserve native allocation ownership when the capsule has real child SST slots. */
    protected void spawnCapsuleAnimal(ObjectSpawn animalSpawn, int delay, int artVariant) {
        spawnChild(() -> new EggPrisonAnimalInstance(animalSpawn, delay, artVariant));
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
            clearCapsuleBodyPushLatches(leader);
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
        clearCapsuleBodyPushLatches(sprite);
    }

    private void clearCapsuleBodyPushLatches(AbstractPlayableSprite leader) {
        // Set_PlayerEndingPose clears status bits 5 and 6 of this SST
        // (sonic3k.asm:182073-182082). The later button keeps its own bits.
        var manager = services().objectManager();
        if (manager == null) {
            return;
        }
        var buttonPushers = buttonPushLatches.players();
        if (buttonPushers.isEmpty()) {
            manager.solidContacts().releaseObjectPushLatchForAllPlayers(this);
            return;
        }
        for (var player : resultParticipants(leader)) {
            if (!buttonPushers.contains(player)) {
                manager.solidContacts().releaseObjectPushLatch(player, this);
            }
        }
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
        PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.EGG_CAPSULE);
        if (renderer == null || !renderer.isReady()) {
            return;
        }
        drawCapsuleBody();
        renderer.drawFrameIndex(buttonTriggered ? 0x0C : 5,
                centreX, centreY + BUTTON_Y_OFFSET, false, false);
    }
}
