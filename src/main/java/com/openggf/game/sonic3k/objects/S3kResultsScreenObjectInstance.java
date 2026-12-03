package com.openggf.game.sonic3k.objects;

import com.openggf.game.sonic3k.resources.S3kRuntimeArtCoordinator;
import com.openggf.data.RomChannel;

import com.openggf.audio.GameMusic;
import com.openggf.data.Rom;
import com.openggf.game.PlayableEntity;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.TitleCardResetGates;
import com.openggf.game.rewind.schema.RewindCaptureContext;
import com.openggf.game.sonic3k.S3kFullSaveGame;
import com.openggf.game.timing.HardwareWorkHandle;
import com.openggf.game.timing.HardwareWorkKind;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.AbstractResultsScreen;
import com.openggf.game.sonic3k.Sonic3kObjectArt;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.titlecard.Sonic3kTitleCardManager;
import com.openggf.level.CarriedTitlePublicationTiming;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.events.S3kTransitionWriteSupport;
import com.openggf.game.sonic3k.resources.S3kKosModuleQueue;
import com.openggf.data.compression.NemesisReader;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.PatternAtlasRange;
import com.openggf.level.Pattern;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.level.objects.ObjectPlayerParticipationPolicy;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.objects.PerObjectRewindSnapshot;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpriteMappingPiece;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.ObjectControlState;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Logger;

/**
 * S3K results screen -- displays "{CHARACTER} GOT THROUGH ACT {N}" with
 * time bonus and ring bonus tally after the signpost lands.
 *
 * <p>ROM: Obj_LevelResults (sonic3k.asm lines 62539-63043).
 *
 * <p>Key differences from S2:
 * <ul>
 *   <li>No fade-to-black -- signals flags and lets level events handle transitions</li>
 *   <li>360-frame pre-tally delay (S2 uses 180)</li>
 *   <li>90-frame post-tally wait (S2 uses 180)</li>
 *   <li>No perfect bonus</li>
 *   <li>Act 1 exit shows act 2 title card; act 2 exit sets End_of_level_flag</li>
 * </ul>
 */
public class S3kResultsScreenObjectInstance extends AbstractResultsScreen implements RewindRecreatable {
    enum CarriedTitlePhase {
        RESULTS,
        TITLE_CARD_WAIT,
        TITLE_CARD_WAIT2,
        DONE,
        TITLE_CARD_INIT,
        TITLE_CARD_CREATE
    }
    private static final Logger LOG = Logger.getLogger(S3kResultsScreenObjectInstance.class.getName());

    // ROM-accurate timing
    private static final int S3K_PRE_TALLY_DELAY = 360;  // 6*60 frames (ROM line 62580)
    private static final int S3K_WAIT_DURATION = 90;      // ROM line 62676
    private static final int MUSIC_TRIGGER_FRAME = 71;    // 360 - 289 = 71 (ROM line 62626)
    private static final int MUTATED_TITLE_CARD_RESET_DISPATCHES = 38;

    // Time bonus table (ROM lines 62910-62918)
    private static final int[] TIME_BONUSES = {5000, 5000, 1000, 500, 400, 300, 100, 10};
    private static final int SPECIAL_TIME_BONUS = 10000;  // 9:59 override (ROM line 62559)
    private static final int MAX_TIMER_SECONDS = 599;     // 9:59 = 9*60 + 59

    // Pattern caching
    private static final int PATTERN_BASE = PatternAtlasRange.RESULTS_SCREENS.base();

    // Digit rendering constants
    private static final int DIGIT_OFFSET_X = -0x38;  // Digits start 0x38 pixels left of element X
    private static final int DIGIT_SPACING = 8;        // 8px per digit
    private static final int DIGIT_COUNT = 7;           // 7-digit display
    private static final int[] DIVISORS = {1000000, 100000, 10000, 1000, 100, 10, 1};

    // State
    // Un-finaled for rewind: character/act are constructor args not carried by any
    // ObjectSpawn, so recreate uses placeholders and GenericFieldCapturer (which
    // skips final scalars) reapplies the captured values
    // after recreate. Covers this class and its Mgz2 subclass.
    private PlayerCharacter character;
    private int act;  // 0-indexed: 0=Act 1, 1=Act 2
    private int waitDurationAdjustment;
    private int postControlHandoffDelayEntries;
    private S3kSignpostInstance.ResultsChildTimingAdjustment resultsChildTimingAdjustment =
            S3kSignpostInstance.ResultsChildTimingAdjustment.NONE;
    private boolean usesShortResultsChildRetireTail;
    private boolean controlsReleasedAheadOfHandoff;
    private boolean carriedAcrossSeamlessTransition;
    private boolean titlePublicationOwnedByCarriedObject;
    private boolean carriedTitleTimingExplicit;
    private boolean carriedTitleResetLevelGamestateAtDisplay;
    private int carriedTitleResetAdditionalDispatches;
    private int carriedTitleResetPhaseOneDispatchOverlap;
    private boolean carriedTitleLockPlayerControl;
    private int carriedTitleExitAdditionalDispatches;
    private int carriedTitleExitPhaseOneDispatchOverlap;
    private int carriedPreloadedActCameraReleaseDispatches = -1;

    // Tally values
    private int timeBonus;
    private int ringBonus;
    private int totalBonusCountUp;

    // Art
    private Pattern[] combinedPatterns;
    private List<SpriteMappingFrame> mappingFrames;
    private boolean artLoaded;
    @com.openggf.game.rewind.RewindTransient(reason = "Derived renderer cache rebuilt from claimed ROM art after restore")
    private boolean artCached;
    private boolean resultsArtLoadPending;
    private boolean initialResultsArtLoadDispatchDeferred;
    private boolean resultsArtLoadDispatchDeferred;
    private Sonic3kObjectArt.QueuedResultsArt queuedResultsArt;
    private Sonic3kObjectArt.ClaimedResultsArt claimedResultsArt;
    private long resultsGeneralArtOrdinal = -1;
    private long resultsNumberArtOrdinal = -1;
    private long resultsCharacterArtOrdinal = -1;

    // Rendering
    private ObjectSpriteSheet spriteSheet;
    private PatternSpriteRenderer renderer;

    // Music flag
    private boolean musicPlayed;

    // Player reference for control restoration on exit
    private AbstractPlayableSprite playerRef;

    // Native child-SST creation/exit queue state.
    private int exitQueueCounter;
    // ROM $30 is initialized to 12 before child allocation. A later CreateNewSprite4
    // failure does not repair this count, so a partial prefix intentionally leaves
    // Wait2 stalled with the residual count.
    private int childrenRemaining = S3kResultsElementObjectInstance.ENTRY_COUNT;
    private boolean actTransitionSignaled;
    private boolean resultsChildrenCreated;
    private boolean resultsArtClaimed;
    private CarriedTitlePhase carriedTitlePhase = CarriedTitlePhase.RESULTS;
    private int carriedTitleWaitTimer;
    private int carriedResultsRenderRetireDispatches;
    private boolean exitRetireDispatchesInitialized;
    private boolean exitPublicationComplete;
    private boolean titleInitializationPending;
    private boolean titleCardInitialized;
    private boolean pendingPreloadedTitleHandoff;
    private boolean pendingAizTitleHandoff;
    private boolean nativeTitleChildrenOwned;
    private boolean nativeTitleMovementLatch;
    private int nativeTitleChildrenLeft;
    private int nativeTitleStagger;
    private boolean pendingRetainedReloadTitleHandoff;
    private boolean postControlHandoffPending;
    private boolean postResultsEventHandoffPending;

    public S3kResultsScreenObjectInstance(PlayerCharacter character, int act) {
        this(character, act, 0, 0,
                S3kSignpostInstance.ResultsChildTimingAdjustment.NONE, false, true);
    }

    /** Zero-arg probe/recreate entry point required by the generic rewind harness. */
    private S3kResultsScreenObjectInstance() {
        this(true);
    }

    /** Side-effect-free shell used only by generic rewind recreation. */
    protected S3kResultsScreenObjectInstance(boolean rewindShell) {
        this(PlayerCharacter.SONIC_AND_TAILS, 0, 0, 0,
                S3kSignpostInstance.ResultsChildTimingAdjustment.NONE, false, !rewindShell);
    }

    @Override
    protected boolean skipsSameFrameUpdateAfterSpawn() {
        // The grounded short-tail owner is published by AllocateObject from an
        // earlier SST and does not run Obj_LevelResultsInit until the next
        // Process_Sprites pass (sonic3k.asm:62552-62571). Ordinary result
        // owners retain their native same-pass dispatch.
        return usesShortResultsChildRetireTail
                && resultsChildTimingAdjustment
                == S3kSignpostInstance.ResultsChildTimingAdjustment.UNSUPPORTED_GROUNDED_COMPENSATION;
    }

    S3kResultsScreenObjectInstance(PlayerCharacter character, int act, int waitDurationAdjustment,
            int postControlHandoffDelayEntries) {
        this(character, act, waitDurationAdjustment, postControlHandoffDelayEntries,
                S3kSignpostInstance.ResultsChildTimingAdjustment.NONE, false, true);
    }

    S3kResultsScreenObjectInstance(PlayerCharacter character, int act, int waitDurationAdjustment,
            int postControlHandoffDelayEntries,
            S3kSignpostInstance.ResultsChildTimingAdjustment resultsChildTimingAdjustment) {
        this(character, act, waitDurationAdjustment, postControlHandoffDelayEntries,
                resultsChildTimingAdjustment, false, true);
    }

    S3kResultsScreenObjectInstance(PlayerCharacter character, int act, int waitDurationAdjustment,
            int postControlHandoffDelayEntries, boolean usesShortResultsChildRetireTail) {
        this(character, act, waitDurationAdjustment, postControlHandoffDelayEntries,
                S3kSignpostInstance.ResultsChildTimingAdjustment.NONE,
                usesShortResultsChildRetireTail, true);
    }

    S3kResultsScreenObjectInstance(PlayerCharacter character, int act, int waitDurationAdjustment,
            int postControlHandoffDelayEntries,
            S3kSignpostInstance.ResultsChildTimingAdjustment resultsChildTimingAdjustment,
            boolean usesShortResultsChildRetireTail) {
        this(character, act, waitDurationAdjustment, postControlHandoffDelayEntries,
                resultsChildTimingAdjustment, usesShortResultsChildRetireTail, true);
    }

    /**
     * Canonical constructor. {@code initializeRuntimeState} is false only for the
     * generic rewind shell, which must not recalculate bonuses, fade music, or
     * load art before its captured scalars are restored.
     */
    S3kResultsScreenObjectInstance(PlayerCharacter character, int act,
            int waitDurationAdjustment, int postControlHandoffDelayEntries,
            S3kSignpostInstance.ResultsChildTimingAdjustment timingAdjustment,
            boolean usesShortResultsChildRetireTail,
            boolean initializeRuntimeState) {
        super("S3kResults");
        setRomWorldPositioned(false);
        this.character = character;
        this.act = act;
        this.waitDurationAdjustment = Math.max(0, waitDurationAdjustment);
        this.postControlHandoffDelayEntries = Math.max(0, postControlHandoffDelayEntries);
        this.resultsChildTimingAdjustment = timingAdjustment;
        this.usesShortResultsChildRetireTail = usesShortResultsChildRetireTail;

        if (!initializeRuntimeState) {
            return;
        }

        // Calculate bonuses from current game state (ROM lines 62550-62578)
        calculateBonuses();

        // Fade out current music immediately (ROM line 62513)
        fadeOutMusic();

        // Rewind restoration reconstructs a scalar shell, then rebinds the
        // captured hardware ordinals after GenericFieldCapturer restores them.
        if (!ObjectConstructionContext.isRewindActiveRestore()) {
            resultsArtLoadPending = true;
        }

        LOG.fine(() -> String.format("S3K results init: character=%s act=%d timeBonus=%d ringBonus=%d",
                character, act, timeBonus, ringBonus));
    }

    @Override
    public AbstractResultsScreen recreateForRewind(RewindRecreateContext ctx) {
        return ObjectConstructionContext.construct(ctx.objectServices(),
                () -> new S3kResultsScreenObjectInstance(true));
    }

    @Override
    public PerObjectRewindSnapshot captureRewindState(RewindCaptureContext context) {
        return super.captureRewindState(context).withObjectSubclassExtra(
                claimedResultsArt == null ? null : new ClaimedArtSnapshot(claimedResultsArt));
    }

    @Override
    public void restoreRewindState(PerObjectRewindSnapshot snapshot, RewindCaptureContext context) {
        var restoredArt = snapshot.objectSubclassExtra() instanceof ClaimedArtSnapshot art
                ? art.claimedResultsArt() : null;
        if (claimedResultsArt != restoredArt) {
            renderer = null;
            spriteSheet = null;
            combinedPatterns = null;
            mappingFrames = null;
        }
        claimedResultsArt = restoredArt;
        super.restoreRewindState(snapshot, context);
    }

    private record ClaimedArtSnapshot(Sonic3kObjectArt.ClaimedResultsArt claimedResultsArt)
            implements PerObjectRewindSnapshot.ObjectSubclassRewindExtra { }

    @Override
    protected void afterGenericRewindStateRestored(RewindCaptureContext context) {
        if (mappingFrames == null) {
            loadDerivedMappingsFromRom();
        }
        if (artLoaded && renderer == null) {
            combinedPatterns = claimedResultsArt.assemblePatterns();
            rebuildArtRenderOwner();
        }
    }

    @Override
    public String traceDebugDetails() {
        return String.format(
                "state=%02X timer=%04X total=%04X act=%d kos=%02X children=%d sig=%b time=%d ring=%d total=%d music=%b complete=%b",
                state,
                stateTimer & 0xFFFF,
                totalFrames & 0xFFFF,
                act,
                queuedResultsArt != null ? 1 : 0,
                childrenRemaining,
                actTransitionSignaled,
                timeBonus,
                ringBonus,
                totalBonusCountUp,
                musicPlayed,
                complete);
    }

    /**
     * Returns the mapping frame index for the character name.
     * ROM: character-specific name art frames in Map_LevelResults.
     */
    private int getCharNameFrame() {
        return switch (character) {
            case TAILS_ALONE -> 0x13 + 2;
            case KNUCKLES -> 0x13 + 3;
            default -> 0x13;
        };
    }

    private void enqueueResultsKosModules() {
        Rom rom;
        try {
            rom = services().rom();
        } catch (Exception e) {
            LOG.fine("Results KosM queue unavailable in construction fixture: " + e.getMessage());
            return;
        }
        if (rom == null) {
            LOG.fine("Results KosM queue skipped because no ROM is attached");
            return;
        }

        int zone = services().romZoneId();
        int numberSource = act == 0 && zone != 0x16
                ? Sonic3kConstants.ART_KOSM_TITLE_CARD_NUM1_ADDR
                : Sonic3kConstants.ART_KOSM_TITLE_CARD_NUM2_ADDR;
        int characterSource = switch (character) {
            case KNUCKLES -> Sonic3kConstants.ART_KOSM_RESULTS_KNUCKLES_ADDR;
            case TAILS_ALONE -> Sonic3kConstants.ART_KOSM_RESULTS_TAILS_ADDR;
            default -> Sonic3kConstants.ART_KOSM_RESULTS_SONIC_ADDR;
        };
        int characterDestination = (act == 0
                ? Sonic3kConstants.VRAM_RESULTS_CHAR_NAME_ACT1
                : Sonic3kConstants.VRAM_RESULTS_CHAR_NAME_ACT2) * Pattern.PATTERN_SIZE_IN_ROM;

        enqueueRequiredKosArchive(rom, Sonic3kConstants.ART_KOSM_RESULTS_GENERAL_ADDR,
                Sonic3kConstants.VRAM_RESULTS_BASE * Pattern.PATTERN_SIZE_IN_ROM);
        enqueueRequiredKosArchive(rom, numberSource,
                Sonic3kConstants.VRAM_RESULTS_NUMBERS * Pattern.PATTERN_SIZE_IN_ROM);
        enqueueRequiredKosArchive(rom, characterSource, characterDestination);
    }

    private void enqueueRequiredKosArchive(Rom rom, int sourceAddress, int destinationVramBytes) {
        try {
            if (!com.openggf.game.sonic3k.resources.S3kRuntimeArtCoordinator.queueGlobalPatternModule(
                    services(), sourceAddress, destinationVramBytes)) {
                throw new IllegalStateException("S3K KosM queue capacity exhausted while queuing results art");
            }
        } catch (java.io.IOException e) {
            throw new IllegalStateException(String.format(
                    "Could not read results KosM header at $%06X", sourceAddress), e);
        }
    }

    /**
     * ROM {@code Obj_LevelResultsCreate}: wait for {@code Kos_modules_left==0},
     * then allocate the 12 entries from {@code ObjArray_LevResults}. A failed
     * first AllocateObjectAfterCurrent leaves this routine active for a retry;
     * later CreateNewSprite4 failures leave the already-created prefix intact.
     */
    /** @return false when the first child allocation failed, leaving Create active. */
    private boolean createResultChildSsts() {
        if (services().objectManager() == null) {
            return false;
        }
        for (int entryIndex = 0; entryIndex < S3kResultsElementObjectInstance.ENTRY_COUNT; entryIndex++) {
            int index = entryIndex;
            S3kResultsElementObjectInstance child = spawnAfterCurrentSibling(
                    () -> new S3kResultsElementObjectInstance(this, index, character));
            if (child.isDestroyed() || child.getSlotIndex() < 0) {
                if (entryIndex == 0) {
                    return false;
                }
                break;
            }
        }
        signalActTransitionIfNeeded();
        actTransitionSignaled = true;
        // Create advances directly to Obj_LevelResultsWait and returns. The
        // first 360-frame countdown decrement belongs to the next dispatch.
        state = STATE_PRE_TALLY_DELAY;
        stateTimer = 0;
        return true;
    }

    // ---- Bonus calculation ----

    private void calculateBonuses() {
        var levelGamestate = services().levelGamestate();
        int elapsedSeconds = (levelGamestate != null) ? levelGamestate.getElapsedSeconds() : 0;

        // Pause the timer (ROM line 62550)
        if (levelGamestate != null) {
            levelGamestate.pauseTimer();
        }

        // Special case: 9:59 -> 10000 (ROM lines 62557-62559)
        if (elapsedSeconds == MAX_TIMER_SECONDS) {
            timeBonus = SPECIAL_TIME_BONUS;
        } else {
            int index = Math.min(elapsedSeconds / 30, TIME_BONUSES.length - 1);
            timeBonus = TIME_BONUSES[index];
        }

        // Ring bonus: rings x 10 (ROM lines 62576-62578)
        int ringCount = (levelGamestate != null) ? levelGamestate.getRings() : 0;
        ringBonus = ringCount * 10;

        totalBonusCountUp = 0;
    }

    // ---- Timing overrides ----

    @Override
    protected int getSlideDuration() {
        return 0;  // Children handle their own sliding; skip SLIDE_IN entirely
    }

    @Override
    protected int getPreTallyDelay() {
        return S3K_PRE_TALLY_DELAY;
    }

    @Override
    protected int getWaitDuration() {
        return S3K_WAIT_DURATION + waitDurationAdjustment;
    }

    // ---- Update with element sliding ----

    /**
     * Fully overrides base update() because S3K has a slide-out exit phase
     * that the base class doesn't support (base STATE_EXIT immediately sets
     * complete=true, but S3K needs exit queue animation first).
     *
     * ROM flow: Obj_LevelResultsWait2 counts down 90 frames, THEN runs exit
     * queue each frame until all children are off-screen, THEN transitions.
     */
    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        AbstractPlayableSprite player = (AbstractPlayableSprite) playerEntity;
        this.playerRef = player;
        if (carriedTitlePhase != CarriedTitlePhase.RESULTS) {
            updateCarriedTitleCard();
            return;
        }
        this.frameCounter = vIntRunCount;
        if (postControlHandoffPending) {
            if (postControlHandoffDelayEntries > 0) {
                postControlHandoffDelayEntries--;
            }
            if (postControlHandoffDelayEntries <= 0) {
                postControlHandoffPending = false;
                completePostResultsEventHandoff();
                restoreNativeEndSignControlAtPublication();
            }
        }
        if (resultsArtLoadPending) {
            if (shouldDeferInitialResultsArtLoadDispatch()
                    && !initialResultsArtLoadDispatchDeferred) {
                // Keep the capsule's player/control handoff on its native
                // dispatch while Obj_LevelResultsInit crosses the separate
                // result-art service boundary before its three Kosinski jobs.
                initialResultsArtLoadDispatchDeferred = true;
                return;
            }
            if (usesShortResultsChildRetireTail
                    && resultsChildTimingAdjustment
                    == S3kSignpostInstance.ResultsChildTimingAdjustment.UNSUPPORTED_GROUNDED_COMPENSATION
                    && !resultsArtLoadDispatchDeferred) {
                // Obj_EndSignResults publishes the general-allocation results
                // owner on its own pass before Obj_LevelResultsInit submits
                // the three KosM jobs.
                resultsArtLoadDispatchDeferred = true;
                return;
            }
            // Obj_LevelResultsInit runs on the first dispatch after the SST
            // is allocated.  Keep the ROM's one-frame gap between the object
            // publication and its three Kosinski submissions.
            loadArt();
            resultsArtLoadPending = false;
        }
        if (!updateCreateGate()) {
            return;
        }
        stateTimer++;
        totalFrames++;

        switch (state) {
            case STATE_SLIDE_IN -> updateSlideIn();
            case STATE_PRE_TALLY_DELAY -> updatePreTallyDelay();
            case STATE_TALLY -> updateTally();
            case STATE_WAIT -> updateWait();
            case STATE_EXIT -> updateExitQueue();
            // Do NOT set complete=true here — exitQueue handles it
        }
    }

    /**
     * Override: transition to STATE_EXIT without calling onExitReady().
     * ROM: Obj_LevelResultsWait2 first counts down 90 frames, then the
     * exit queue runs. onExitReady() fires only after ALL children are gone.
     */
    @Override
    protected void updateWait() {
        if (stateTimer >= getWaitDuration()) {
            state = STATE_EXIT;
            stateTimer = 0;
            // Do NOT call onExitReady() here — wait for exit queue to finish
        }
    }

    private boolean updateCreateGate() {
        if (resultsChildrenCreated) {
            return true;
        }
        // ROM Obj_LevelResultsInit queues three Kosinski module loads and advances
        // to Obj_LevelResultsCreate; Create polls Kos_modules_left before
        // allocating child objects and setting Events_fg_5
        // (docs/skdisasm/sonic3k.asm:62552-62624, 62626-62656).
        // Obj_LevelResultsCreate rechecks global Kos_modules_left on every
        // allocation retry, including after its own three archives were claimed.
        if (S3kRuntimeArtCoordinator.from(services()).moduleQueue().hasPendingPhysicalModules()) {
            return false;
        }
        if (!resultsArtClaimed) {
            rebindQueuedResultsArtAfterRestore();
            if (queuedResultsArt == null || !queuedResultsArt.isReady()) {
                return false;
            }
            finishQueuedArt();
            resultsArtClaimed = true;
        }
        // A failed first AllocateObjectAfterCurrent leaves Create active for a
        // retry: nothing is published and Events_fg_5 stays clear until at least
        // the first child exists. The art stays claimed across that retry while
        // the global queue poll still runs (sonic3k.asm:62626-62656).
        if (!createResultChildSsts()) {
            return false;
        }
        resultsChildrenCreated = true;
        // Create advances to Obj_LevelResultsWait and returns; the first wait
        // decrement belongs to the next dispatch, so this pass stops here.
        return false;
    }

    /**
     * ROM: Obj_LevelResultsWait2 after 90-frame wait (sonic3k.asm lines 62726-62730).
     * Increments exit queue counter each frame. Children start sliding out when
     * the counter reaches their priority. When all are gone, fire onExitReady().
     */
    private void updateExitQueue() {
        if (childrenRemaining <= 0) {
            if (!exitRetireDispatchesInitialized) {
                carriedResultsRenderRetireDispatches += additionalChildRetireDispatches();
                exitRetireDispatchesInitialized = true;
            }
            if (carriedResultsRenderRetireDispatches > 0) {
                onAdditionalChildRetireDispatch(carriedResultsRenderRetireDispatches);
                carriedResultsRenderRetireDispatches--;
                return;
            }
            onExitReady();
            complete = !titleInitializationPending
                    && carriedTitlePhase == CarriedTitlePhase.RESULTS;
            return;
        }
        exitQueueCounter++;
    }

    boolean shouldExitElement(int priority) {
        return state == STATE_EXIT && exitQueueCounter >= priority;
    }

    void childExited(S3kResultsElementObjectInstance child) {
        if (childrenRemaining > 0) {
            childrenRemaining--;
            if (childrenRemaining == 0) {
                onResultsChildrenRetired();
            }
        }
    }

    int nativeChildrenRemaining() {
        return childrenRemaining;
    }

    int activeResultsFrames() {
        return totalFrames;
    }

    boolean hasPlayedResultsMusic() {
        return musicPlayed;
    }

    PlayerCharacter resultsCharacter() {
        return character;
    }

    int resultsAct() {
        return act;
    }

    boolean hasLoadedResultsArt() {
        return artLoaded;
    }

    /** Additional owner dispatches after the dynamic result children retire. */
    protected int additionalChildRetireDispatches() {
        return 0;
    }

    /**
     * Whether this result owner waits one dispatch before submitting its
     * initial ROM-backed art jobs.
     */
    protected boolean shouldDeferInitialResultsArtLoadDispatch() {
        return false;
    }

    /**
     * Hook for an event-owned results parent whose retained child slots have
     * dispatch-visible work before the parent's final exit callback.
     */
    protected void onAdditionalChildRetireDispatch(int dispatchesRemaining) {
        // Default results parents have no retained slot work.
    }

    /**
     * Called when the final dynamic results child retires.  Route owners can
     * publish the ROM's child-count handoff before their parent performs its
     * final exit callback on the next object pass.
     */
    protected void onResultsChildrenRetired() {
        // Default results parents have no early release owner.
    }

    @Override
    public void onCarriedAcrossSeamlessTransition(int offsetX, int offsetY) {
        // Load_Level retains this owner and its twelve real child SSTs;
        // Obj_LevelResultsWait2 counts them on the next parent pass.
        carriedAcrossSeamlessTransition = true;
    }

    @Override
    public void onCarriedAcrossSeamlessTransition(
            int offsetX,
            int offsetY,
            CarriedTitlePublicationTiming titleTiming) {
        onCarriedAcrossSeamlessTransition(offsetX, offsetY);
        carriedTitleTimingExplicit = titleTiming.explicitTiming();
        titlePublicationOwnedByCarriedObject =
                titleTiming.titlePublicationOwnedByCarriedObject();
        carriedTitleResetLevelGamestateAtDisplay =
                titleTiming.resetLevelGamestateAtDisplay();
        carriedTitleResetAdditionalDispatches = titleTiming.resetAdditionalDispatches();
        carriedTitleResetPhaseOneDispatchOverlap = titleTiming.resetPhaseOneDispatchOverlap();
        carriedTitleLockPlayerControl = titleTiming.lockPlayerControl();
        carriedTitleExitAdditionalDispatches = titleTiming.exitAdditionalDispatches();
        carriedTitleExitPhaseOneDispatchOverlap = titleTiming.exitPhaseOneDispatchOverlap();
        carriedPreloadedActCameraReleaseDispatches =
                titleTiming.preloadedActCameraReleaseDispatches();
    }

    // ---- Pre-tally delay with music trigger ----

    @Override
    protected void updatePreTallyDelay() {
        // Trigger music at frame 71 of the 360-frame countdown
        // ROM: checks counter == 289 (360 - 71) at line 62626
        if (!musicPlayed && stateTimer == MUSIC_TRIGGER_FRAME) {
            musicPlayed = true;
            for (PlayableEntity candidate : playerQuery()
                    .playersFor(ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS)) {
                if (candidate instanceof AbstractPlayableSprite sprite
                        && sprite.getDrowningController() != null) {
                    // Native writes air_left=30 for Player_1 and Player_2.
                    // The extension applies the same state to every configured
                    // engine player without restarting the old zone music.
                    sprite.getDrowningController().restoreAirForExternalMusicOverride();
                }
            }
            try {
                services().playMusic(GameMusic.ACT_CLEAR);
            } catch (Exception e) {
                // Ignore audio errors
            }
        }

        super.updatePreTallyDelay();
    }

    // ---- Tally logic ----

    @Override
    protected TallyResult performTallyStep() {
        int totalIncrement = 0;

        // Decrement time bonus by 10 (ROM line 62639)
        int[] timeResult = decrementBonus(timeBonus);
        timeBonus = timeResult[0];
        totalIncrement += timeResult[1];

        // Decrement ring bonus by 10 (ROM line 62645)
        int[] ringResult = decrementBonus(ringBonus);
        ringBonus = ringResult[0];
        totalIncrement += ringResult[1];

        // Track running total (ROM line 62648)
        totalBonusCountUp += totalIncrement;

        boolean anyRemaining = (timeBonus > 0 || ringBonus > 0);
        return tallyResult(anyRemaining, totalIncrement);
    }

    @Override
    protected void updateTally() {
        TallyResult result = performTallyStep();

        if (result.totalIncrement() > 0) {
            // HUD_AddToScore uses tens of points; the engine HUD uses points.
            services().gameState().addScore(result.totalIncrement() * 10);
            // ROM tests the amount removed on this dispatch, not whether any
            // counter remains. The final decrement can therefore still tick.
            if ((this.frameCounter & 3) == 0) {
                playTickSound();
            }
            return;
        }

        // Only the following zero-increment dispatch completes the tally.
        playTallyEndSound();
        int zone = services().romZoneId();
        if ((act != 0) || (zone == 0x0A)) {
            S3kFullSaveGame.complete(services());
        }
        state = STATE_WAIT;
        // Native falls through from tally completion into Wait2 and
        // immediately decrements 90 to 89 in this same dispatch.
        stateTimer = 1;
    }

    // ---- Audio overrides ----

    @Override
    protected void playTickSound() {
        try {
            services().playSfx(Sonic3kSfx.SWITCH.id);
        } catch (Exception e) {
            // Ignore audio errors
        }
    }

    @Override
    protected void playTallyEndSound() {
        try {
            services().playSfx(Sonic3kSfx.REGISTER.id);
        } catch (Exception e) {
            // Ignore audio errors
        }
    }

    private void fadeOutMusic() {
        try {
            services().fadeOutMusic();
        } catch (Exception e) {
            // Ignore audio errors
        }
    }

    /**
     * ROM: Obj_LevelResultsCreate (sonic3k.asm line 62650-62656).
     * Sets Events_fg_5 for Act 1 zones (except AIZ zone 0 and ICZ zone 5)
     * to trigger the background event handler's seamless act transition.
     *
     * <p>ROM Obj_LevelResultsInit queues the Kosinski module loads first; the
     * create gate above models Obj_LevelResultsCreate polling Kos_modules_left
     * before this flag is written.
     */
    private void signalActTransitionIfNeeded() {
        if (act != 0) return;  // Act 2 — no transition
        try {
            int zone = services().romZoneId();
            if (zone == 0x00) return;  // AIZ — handled by fire transition
            if (zone == 0x05) return;  // ICZ — different transition mechanism
            S3kTransitionWriteSupport.signalActTransition(services());
        } catch (Exception e) {
            LOG.fine("Could not signal act transition: " + e.getMessage());
        }
    }

    // ---- Exit behavior ----

    @Override
    protected void onExitReady() {
        if (exitPublicationComplete) {
            if (titleInitializationPending && nativeTitleChildrenOwned) {
                updateCarriedTitleCard();
                return;
            }
            if (titleInitializationPending) {
                // loc_2DD06 only replaces the routine pointer and returns.
                // Obj_TitleCardInit submits art on this next owner dispatch,
                // after the separate EndSignControl slot can observe _unkFAA8.
                if (!titleCardInitialized) {
                    initializePublishedTitleCard();
                    titleCardInitialized = true;
                }
                titleInitializationPending = false;
                complete = true;
                ObjectLifetimeOps.deleteNoRespawn(this);
            }
            return;
        }
        // Not a ROM branch: a run whose GameplayRunPolicy returns to its host on
        // act completion ends here instead of any of the below: the in-place Apparent_act flip
        // (most Act 1 zones), arming the seamless-reload trigger via
        // End_of_level_flag (HCZ/MGZ Act 1 -- see hasSeamlessTransition below
        // and Sonic3kHCZEvents/Sonic3kMGZEvents), or setting End_of_level_flag
        // for Act 2 / Sky Sanctuary / LRZ boss (which gates every zone's
        // post-boss "next zone" handoff, e.g. AbstractS3kFloatingEndEggCapsuleInstance).
        // Every S3K results-screen subclass (Mgz2ResultsScreenObjectInstance,
        // the private Aiz2ResultsScreenObjectInstance) shares this onExitReady(),
        // so gating here covers all S3K zones' act completion in one place. The
        // stock policy continues to the ROM exit below.
        if (services().runPolicy().returnsToHostOnActCompletion()) {
            services().requestHostReturn();
            ObjectLifetimeOps.deleteNoRespawn(this);
            return;
        }
        exitPublicationComplete = true;

        int zone = services().romZoneId();
        // Zones whose Act 1 → Act 2 boundary is a seamless level reload:
        //   HCZ (zone $01): HCZ1BGE_DoTransition
        //   MGZ (zone $02): MGZ1BGE_Transition
        boolean hasSeamlessTransition = (act == 0) && (zone == 0x01 || zone == 0x02 || zone == 0x04);
        boolean fbzCarriedTitleOwner = act == 0 && zone == 0x04;
        boolean retainedReloadState = act == 0 && carriedAcrossSeamlessTransition;

        // Restore player controls (locked by signpost in Set_PlayerEndingPose).
        // For zones with seamless transitions (HCZ), defer unlocking — the player
        // must remain in the victory pose (objectControlled) while the terrain
        // changes underneath. The seamless transition handler in executeActTransition
        // resets the player state after the layout reload, so they fall naturally.
        boolean lbzAct2PostBossHandoff = zone == 0x06 && act == 1;
        boolean preloadedNextActHandoff = isPreloadedNextActHandoff(act, services().currentAct());
        boolean aizAct1MinibossTitleHandoff = zone == 0x00 && act == 0;

        // Restore camera. AIZ Act 1 is excluded because ROM Obj_LevelResults
        // changes into the in-level Act 2 title card without touching camera
        // bounds; Obj_EndSignControlDoStart waits for that title card to set
        // End_of_level_flag before Change_Act2Sizes creates the gradual
        // level-size objects (sonic3k.asm:62748-62760,62316-62319,
        // 180415-180419,180575-180609).
        // When the AIZ2 cutscene override is active, the
        // Aiz2BossEndSequenceController manages camera bounds for the walk-right
        // sequence. Restoring full level bounds here would snap the camera back
        // to the pre-boss area (ROM: loc_694D4 uses Obj_IncLevEndXGradual).
        boolean iczAct2EndBossHandoff = zone == 0x05 && act == 1;
        var cam = services().camera();
        if (!preloadedNextActHandoff) {
            applyCameraFollowExitState(cam, lbzAct2PostBossHandoff);
        }
        if (!hasSeamlessTransition && !retainedReloadState
                && !preloadedNextActHandoff
                && shouldRestoreCameraBoundsOnExit(zone, act)
                && !Aiz2BossEndSequenceState.isCutsceneOverrideObjectsActive()) {
            var level = services().currentLevel();
            if (level != null) {
                if (!iczAct2EndBossHandoff) {
                    cam.setMinX((short) level.getMinX());
                }
                cam.setMaxX((short) level.getMaxX());
                cam.setMinY((short) level.getMinY());
                cam.setMaxY((short) level.getMaxY());
            }
        }

        // Act 2, Sky Sanctuary ($A), or LRZ boss ($16): set End_of_level_flag
        // ROM lines 62694-62705
        boolean isAct2OrSpecial = (act != 0) || (zone == 0x0A) || (zone == 0x16);

        services().gameState().setEndOfLevelActive(false);
        // Obj_EndSignControlAwaitStart is a separate retained owner that runs
        // later in this object pass once _unkFAA8 clears. Route the handoff
        // through the transition bridge so only an armed native event consumes
        // it; no zone or trace identity is consulted here.
        boolean retainedTransitionFlagOwner = false;
        if (postControlHandoffDelayEntries > 0) {
            // A retained EndSignControl slot that precedes this results owner
            // has already run in the current Process_Sprites walk. Preserve
            // that slot boundary before asking the event-owned replacement to
            // consume the _unkFAA8-clear publication.
            postResultsEventHandoffPending = true;
        } else {
            retainedTransitionFlagOwner =
                    S3kTransitionWriteSupport.completePostResultsHandoff(services());
        }

        if (isAct2OrSpecial || (!fbzCarriedTitleOwner && retainedTransitionFlagOwner)) {
            // ROM loc_2DCF8 sets End_of_level_flag directly for Act 2/Sky
            // Sanctuary/LRZ boss results (sonic3k.asm:62733-62745).
            // A retained native transition owner can request the same ready
            // flag through the event bridge without this object inferring its
            // transition policy from the current zone.
            services().gameState().setEndOfLevelFlag(true);
        }

        if (!isAct2OrSpecial) {
            // Act 1: transition to act 2 (ROM lines 62708-62720)
            // ROM loc_2DD06 mutates the results object into Obj_TitleCard
            // without setting End_of_level_flag. The in-level title-card wait
            // path sets it after its children are gone (sonic3k.asm:62748-62760,
            // 62244-62279).
            // ROM: move.b #1,(Apparent_act).w — update display act so
            // death/restart title cards show "Act 2" from this point on.
            services().setApparentAct(1);
            if (fbzCarriedTitleOwner && services().levelManager() != null) {
                services().levelManager().clearCheckpointAndBonusReturnForActTitle();
            }
            // The level data continues seamlessly (S3K acts share the same level).

            // loc_2DD06 only hands this owner to Obj_TitleCard; it does not
            // request music (sonic3k.asm:62713-62729). Obj_TitleCardWait
            // restores level music at its display/reset gate (loc_2D810,
            // sonic3k.asm:62227-62241), through the carried owner or title
            // manager. Starting it here would restart it again at that gate.

            // Show act 2 title card (except SOZ zone $8, DEZ zone $B, and zones
            // with seamless transitions like HCZ — the seamless transition will
            // show its own title card after the level reload).
            // ROM lines 62713-62720
            boolean skipTitleCard = (zone == 0x08) || (zone == 0x0B);
            if (!skipTitleCard
                    && (!hasSeamlessTransition || retainedReloadState || fbzCarriedTitleOwner)
                    && (!carriedAcrossSeamlessTransition
                    || titlePublicationOwnedByCarriedObject || fbzCarriedTitleOwner)) {
                var gameModule = services().gameModule();
                var objectArtProvider = gameModule == null
                        ? null : gameModule.getObjectArtProvider();
                if (objectArtProvider != null) {
                    objectArtProvider.prepareRuntimeArtForInLevelTitleCard();
                }
                titleInitializationPending = true;
                pendingPreloadedTitleHandoff = preloadedNextActHandoff;
                pendingAizTitleHandoff = aizAct1MinibossTitleHandoff;
                pendingRetainedReloadTitleHandoff = retainedReloadState;
                boolean nativeCarriedTitleWait = retainedReloadState
                        && titlePublicationOwnedByCarriedObject
                        && carriedTitleResetAdditionalDispatches
                                == com.openggf.game.TitleCardResetGates.NATIVE_WAIT_GATE;
                if (fbzCarriedTitleOwner || aizAct1MinibossTitleHandoff || nativeCarriedTitleWait) {
                    nativeTitleChildrenOwned = aizAct1MinibossTitleHandoff || nativeCarriedTitleWait;
                    // loc_2DD06 only replaces this SST's code pointer. The
                    // following Process_Sprites pass runs Obj_TitleCardInit.
                    carriedTitlePhase = CarriedTitlePhase.TITLE_CARD_INIT;
                    carriedTitleWaitTimer = 0;
                }
            }

            // The in-level title owner clears the HUD in Obj_TitleCardWait
            // after its children stop moving (sonic3k.asm:62260-62281).
            // AIZ's retained SST and IceCap's title manager own that gate.
            // loc_2DD06 deletes the results owner for Sandopolis 1 and Death Egg 1
            // without creating Obj_TitleCard, so nothing clears Timer/Ring_count
            // here; the later act title card's Obj_TitleCardWait owns that reset
            // (sonic3k.asm:62748-62770, 62260-62275).
            if (!hasSeamlessTransition && !retainedReloadState
                    && !aizAct1MinibossTitleHandoff && !isIceCapActOneTitleHandoff(zone)
                    && !skipTitleCard) {
                resetLevelGamestateForActTransition();
            }
        }

        if (!titleInitializationPending && !controlsReleasedAheadOfHandoff) {
            releasePlayerControlsForExit();
            controlsReleasedAheadOfHandoff = true;
        }
        if (postControlHandoffDelayEntries > 0) {
            // Obj_EndSignControl's lower SST slot restores control on the
            // following Process_Sprites pass. Keep the results publication
            // (and its title-art submissions) on this pass, but defer the
            // player-control writes until that owner pass.
            postControlHandoffPending = true;
        } else {
            restoreNativeEndSignControlAtPublication();
        }
        if (!titleInitializationPending && !fbzCarriedTitleOwner) {
            ObjectLifetimeOps.deleteNoRespawn(this);
        }
        LOG.fine(() -> String.format("S3K results exit: zone=%X act=%d isAct2OrSpecial=%b",
                zone, act, isAct2OrSpecial));
    }

    private boolean usesCarriedTitleResetDispatchOverlap() {
        // Short-tail/explicit carried owners share one create dispatch with
        // the title manager, shortening the display-reset count by one. This
        // is unrelated to title art submission, which follows loc_2DD06.
        return carriedAcrossSeamlessTransition
                && titlePublicationOwnedByCarriedObject
                && (usesShortResultsChildRetireTail || carriedTitleTimingExplicit);
    }

    /**
     * ROM {@code Obj_LevelResultsWait2} has already changed this retained SST
     * into {@code Obj_TitleCard}; its next object dispatch performs
     * {@code Obj_TitleCardInit} and queues the four ROM-backed KosM jobs
     * (docs/skdisasm/sonic3k.asm:62148-62206, 62724-62765).
     */
    private void initializePublishedTitleCard() {
        int zone = services().romZoneId();
        var titleCardProvider = services().titleCardProvider();
        titleCardProvider.initializeInLevel(zone, 1);
        if (isIceCapActOneTitleHandoff(zone) && !pendingRetainedReloadTitleHandoff
                && titleCardProvider instanceof Sonic3kTitleCardManager title) {
            // loc_2DD06 (sonic3k.asm:62753-62765) changes the results owner;
            // loc_2D810 (sonic3k.asm:62267-62281) clears live HUD state later.
            title.requestLevelGamestateResetAfterCreateDispatches(TitleCardResetGates.NATIVE_WAIT_GATE);
        }
        if (titleCardProvider instanceof Sonic3kTitleCardManager s3kTitleCard) {
            boolean retainedSstTitleOwner = carriedTitlePhase == CarriedTitlePhase.TITLE_CARD_INIT;
            if (retainedSstTitleOwner) {
                if (nativeTitleChildrenOwned) s3kTitleCard.useNativeInLevelSstChildren();
                else s3kTitleCard.useExternalInLevelGameplayOwner();
                if (carriedTitleTimingExplicit && carriedTitleLockPlayerControl) {
                    s3kTitleCard.requestInLevelPlayerControlLock();
                }
            }
            if (pendingPreloadedTitleHandoff && !retainedSstTitleOwner) {
                int releaseDispatches = carriedPreloadedActCameraReleaseDispatches;
                if (releaseDispatches < 0) {
                    releaseDispatches =
                            S3kTransitionWriteSupport
                                    .preloadedActCameraReleaseAdditionalDispatches(services());
                }
                if (releaseDispatches < 0) {
                    s3kTitleCard.requestPreloadedActCameraReleaseOnComplete();
                } else if (releaseDispatches > 0) {
                    s3kTitleCard.requestPreloadedActCameraReleaseOnComplete(
                            releaseDispatches);
                }
            }
            if (pendingAizTitleHandoff && !retainedSstTitleOwner) {
                s3kTitleCard.requestLevelGamestateResetAtInLevelDisplay();
            } else if (pendingRetainedReloadTitleHandoff && !retainedSstTitleOwner) {
                // This Obj_LevelResults survived an earlier Load_Level and now
                // dispatches as Obj_TitleCard. The title owner resets the
                // counters after its native create dispatches.
                if (carriedTitleTimingExplicit) {
                    if (carriedTitleResetLevelGamestateAtDisplay) {
                        s3kTitleCard.requestLevelGamestateResetAtInLevelDisplay(
                                carriedTitleResetAdditionalDispatches,
                                carriedTitleResetPhaseOneDispatchOverlap);
                    }
                    if (carriedTitleLockPlayerControl) {
                        s3kTitleCard.requestInLevelPlayerControlLock();
                    }
                    s3kTitleCard.requestInLevelExitAdditionalDispatches(
                            carriedTitleExitAdditionalDispatches,
                            carriedTitleExitPhaseOneDispatchOverlap);
                } else {
                    s3kTitleCard.requestLevelGamestateResetAfterCreateDispatches(
                            // Ordinary retained owners poll Obj_TitleCardWait's $34
                            // child-movement latch (sonic3k.asm:62295-62318);
                            // short-tail owners use a dispatch count.
                            usesShortResultsChildRetireTail
                                    ? mutatedTitleCardResetDispatches(true,
                                            carriedPreloadedActCameraReleaseDispatches,
                                            usesCarriedTitleResetDispatchOverlap())
                                    : com.openggf.game.TitleCardResetGates.NATIVE_WAIT_GATE);
                    if (carriedPreloadedActCameraReleaseDispatches == 0) {
                        s3kTitleCard.requestInLevelExitAdditionalDispatches(1);
                    }
                }
            }
        }
        pendingPreloadedTitleHandoff = false;
        pendingAizTitleHandoff = false;
        pendingRetainedReloadTitleHandoff = false;
    }

    private boolean isIceCapActOneTitleHandoff(int zone) {
        return zone == Sonic3kZoneIds.ZONE_ICZ && act == 0;
    }

    /**
     * Mirrors the later native EndSignControl slot when it follows this
     * results owner in the same object pass. The owner is discovered by its
     * live flow state; no zone or trace identity participates in the handoff.
     */
    private void restoreNativeEndSignControlAtPublication() {
        var objectManager = services().objectManager();
        if (objectManager == null || playerRef == null) {
            return;
        }
        for (S3kBossDefeatSignpostFlow flow :
                objectManager.activeObjectsOfType(S3kBossDefeatSignpostFlow.class)) {
            if (!flow.isDestroyed()) {
                if (isRunBeforeThisResultsOwner(flow)) {
                    return;
                }
                flow.restoreNativeControlAtResultsPublication(playerRef);
                return;
            }
        }
    }

    /**
     * A live EndSignControl owner in a lower SST slot has already run in this
     * Process_Sprites pass. Its Obj_EndSignControlAwaitStart poll observes the
     * cleared _unkFAA8 and calls Restore_PlayerControl on the next pass
     * (sonic3k.asm:180489-180494), so this results owner must not restore early.
     */
    private boolean lowerSlotEndSignControlOwnsRestore() {
        var objectManager = services().objectManager();
        if (objectManager == null) {
            return false;
        }
        for (S3kBossDefeatSignpostFlow flow :
                objectManager.activeObjectsOfType(S3kBossDefeatSignpostFlow.class)) {
            if (!flow.isDestroyed() && isRunBeforeThisResultsOwner(flow)) {
                return true;
            }
        }
        return false;
    }

    private boolean isRunBeforeThisResultsOwner(AbstractObjectInstance owner) {
        return owner.getSlotIndex() >= 0 && getSlotIndex() >= 0 && owner.getSlotIndex() < getSlotIndex();
    }

    private void completePostResultsEventHandoff() {
        if (!postResultsEventHandoffPending) {
            return;
        }
        postResultsEventHandoffPending = false;
        if (S3kTransitionWriteSupport.completePostResultsHandoff(services())) {
            services().gameState().setEndOfLevelFlag(true);
        }
    }

    static int mutatedTitleCardResetDispatches(boolean usesShortResultsChildRetireTail) {
        return mutatedTitleCardResetDispatches(usesShortResultsChildRetireTail, -1);
    }

    static int mutatedTitleCardResetDispatches(
            boolean usesShortResultsChildRetireTail,
            int preloadedActCameraReleaseDispatches) {
        return mutatedTitleCardResetDispatches(
                usesShortResultsChildRetireTail,
                preloadedActCameraReleaseDispatches,
                false);
    }

    static int mutatedTitleCardResetDispatches(
            boolean usesShortResultsChildRetireTail,
            int preloadedActCameraReleaseDispatches,
            boolean retainedCreateDispatchOverlap) {
        // A short child-retirement tail hands ownership to the mutated title
        // card one frame earlier, before the native child/create phase has
        // exposed its final two dispatches.
        int dispatches = MUTATED_TITLE_CARD_RESET_DISPATCHES
                + (usesShortResultsChildRetireTail ? 2 : 0);
        if (retainedCreateDispatchOverlap) {
            // Shared create dispatch with the title manager.
            dispatches--;
        }
        // When the retained transition explicitly has no preloaded-camera
        // tail, its virtual child retirement also has no synthetic owner pass.
        // The title initializes one replay row earlier; keep the native
        // display-time gamestate reset at the same absolute dispatch.
        return dispatches + (preloadedActCameraReleaseDispatches == 0 ? 1 : 0);
    }

    private void releasePlayerControlsForExit() {
        int zone = services().romZoneId();
        // HCZ/MGZ retain a separate post-transition control owner. CNZ carries
        // this results object through its reload and Restore_PlayerControl still
        // belongs to the results exit itself.
        boolean hasSeamlessTransition = (act == 0) && (zone == 0x01 || zone == 0x02);
        // FBZ2 loc_708AA and LBZ2's retained boss own Restore_PlayerControl.
        // Results loc_2DCF8 only clears _unkFAA8; releasing here lets the next
        // player slot move/animate one dispatch before the boss restores it.
        boolean retainedAct2PostBossHandoff = act == 1 && (zone == 0x04 || zone == 0x06);
        if (!hasSeamlessTransition && !retainedAct2PostBossHandoff && shouldRestorePlayerControlsOnExit()
                && !lowerSlotEndSignControlOwnsRestore()) {
            for (PlayableEntity candidate : playerQuery()
                    .playersFor(ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS)) {
                if (candidate instanceof AbstractPlayableSprite sprite) {
                    sprite.setControlLocked(false);
                    ObjectControlState.none().applyTo(sprite);
                    sprite.setForcedAnimationId(-1);
                    if (shouldPublishWaitAnimationOnControlRestore()) {
                        // Restore_PlayerControl writes anim/prev_anim to Wait.
                        // A retained results owner runs after player animation,
                        // so publish the new animation id while retaining the
                        // current mapping for this object entry.
                        sprite.setAnimationId(Sonic3kAnimationIds.WAIT);
                    }
                }
            }
        }
    }

    static boolean shouldPublishWaitAnimationOnControlRestore(
            int waitDurationAdjustment, boolean carriedAcrossSeamlessTransition) {
        return waitDurationAdjustment > 0 || carriedAcrossSeamlessTransition;
    }

    protected boolean shouldPublishWaitAnimationOnControlRestore() {
        return shouldPublishWaitAnimationOnControlRestore(
                waitDurationAdjustment, carriedAcrossSeamlessTransition);
    }

    static boolean shouldRestoreLevelCameraBoundsOnExit(int zone, int act) {
        boolean actOneInLevelTitleHandoff = act == 0
                && (zone == 0x00 || zone == 0x01 || zone == 0x02 || zone == 0x04);
        // Obj_LevelResults loc_2DCF8 leaves FBZ2's arena words intact.
        // The surviving boss's loc_708AA owns its later gradual expansion.
        boolean actTwoPostBossHandoff = act == 1 && (zone == 0x04 || zone == 0x06);
        // Obj_LevelResults never writes the camera bounds. After SOZ1's golem,
        // loc_76E5C spawns Obj_DecLevStartXGradual and Obj_EndSignControlDoStart
        // spawns Obj_IncLevEndXGradual, which open the arena words gradually
        // (sonic3k.asm:158262-158276, 158777-158780).
        boolean actOneBossOwnedGradualExpansion = act == 0 && zone == 0x08;
        return !actOneInLevelTitleHandoff && !actTwoPostBossHandoff
                && !actOneBossOwnedGradualExpansion;
    }

    static boolean isPreloadedNextActHandoff(int resultsAct, int currentAct) {
        // Some mid-act bosses run after the next act's level state has already
        // been loaded while Apparent_act still belongs to the results owner.
        // The in-level title card, not Obj_LevelResults, later releases the
        // retained Scroll_lock and camera bounds.
        return resultsAct == 0 && currentAct > resultsAct;
    }

    protected boolean shouldRestoreCameraBoundsOnExit(int zone, int act) {
        return !carriedAcrossSeamlessTransition
                && shouldRestoreLevelCameraBoundsOnExit(zone, act);
    }

    private void updateCarriedTitleCard() {
        switch (carriedTitlePhase) {
            case TITLE_CARD_INIT -> {
                initializePublishedTitleCard();
                titleInitializationPending = false;
                titleCardInitialized = true;
                carriedTitleWaitTimer = 90; // Obj_TitleCardInit seeds $2E, not Wait.
                carriedTitlePhase = nativeTitleChildrenOwned
                        ? CarriedTitlePhase.TITLE_CARD_CREATE : CarriedTitlePhase.TITLE_CARD_WAIT;
            }
            case TITLE_CARD_CREATE -> {
                // Obj_TitleCardCreate polls the global Kos_modules_left on every retry.
                if (S3kRuntimeArtCoordinator.from(services()).moduleQueue().hasPendingPhysicalModules()) return;
                if (!(services().titleCardProvider() instanceof Sonic3kTitleCardManager title)
                        || !title.prepareNativeInLevelTitleArt()) return;
                for (int index=0;index<4;index++) {
                    int element=index;
                    var child=spawnChild(() -> S3kInLevelTitleCardElementObjectInstance.create(this,element));
                    if (child==null || child.isDestroyed()) {
                        if (index==0) return; // First checked allocation retries; a partial prefix proceeds.
                        break;
                    }
                    nativeTitleChildrenLeft++;
                }
                carriedTitlePhase=CarriedTitlePhase.TITLE_CARD_WAIT;
            }
            case TITLE_CARD_WAIT -> {
                if (nativeTitleChildrenOwned) {
                    // Lower-slot owner consumes the preceding higher-slot children's $34 writes.
                    if (nativeTitleMovementLatch) { nativeTitleMovementLatch=false; return; }
                } else
                if (services().titleCardProvider() instanceof Sonic3kTitleCardManager title
                        && !title.isExternalInLevelWaitReady()) {
                    com.openggf.game.sonic3k.titlecard.S3kTitleCardWorldAccess.updateExternalChildren(title,
                            services().levelManager() == null ? null : services().levelManager().getWorldSession());
                    return;
                }
                // ROM mutates this same SST owner into Obj_TitleCardWait, then
                // clears Timer/Ring_count, restores air and music, and advances
                // it to Wait2. Visual children are managed by the shared title
                // renderer; this carried object owns every gameplay mutation.
                resetLevelGamestateForActTransition();
                for (PlayableEntity candidate : playerQuery()
                        .playersFor(ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS)) {
                    if (candidate instanceof AbstractPlayableSprite sprite
                            && sprite.getDrowningController() != null) {
                        sprite.getDrowningController().resetAirTimerFromFixedCountdownDeath();
                    }
                }
                int musicId = services().gameModule().getZoneRegistry()
                        .getMusicId(services().romZoneId(), 1);
                if (musicId >= 0) {
                    services().playMusic(musicId);
                }
                carriedTitleWaitTimer = 90;
                carriedTitlePhase = CarriedTitlePhase.TITLE_CARD_WAIT2;
                if (nativeTitleChildrenOwned && services().titleCardProvider() instanceof Sonic3kTitleCardManager title)
                    title.publishNativeInLevelTitleHold(carriedTitleWaitTimer);
                else advanceExternalTitleChildren();
            }
            case TITLE_CARD_WAIT2 -> {
                if (nativeTitleChildrenOwned) {
                    updateNativeTitleWait2();
                    return;
                }
                if (carriedTitleWaitTimer > 0) {
                    carriedTitleWaitTimer--;
                    advanceExternalTitleChildren();
                    return; // Obj_TitleCardWait2 returns; child polling starts next dispatch.
                }
                var provider = services().titleCardProvider();
                boolean childrenGone = provider instanceof Sonic3kTitleCardManager title
                        ? title.areExternalInLevelChildrenRetired() : provider.isComplete();
                if (childrenGone) {
                    if (provider instanceof Sonic3kTitleCardManager title) {
                        title.completeExternalInLevelTitle();
                    }
                    services().gameState().setEndOfLevelFlag(true);
                    carriedTitlePhase = CarriedTitlePhase.DONE;
                    complete = true;
                    ObjectLifetimeOps.deleteNoRespawn(this);
                } else if (provider instanceof Sonic3kTitleCardManager title) {
                    title.startExternalInLevelChildExit();
                    com.openggf.game.sonic3k.titlecard.S3kTitleCardWorldAccess.updateExternalChildren(title,
                            services().levelManager() == null ? null : services().levelManager().getWorldSession());
                }
            }
            case RESULTS, DONE -> {
                // RESULTS is handled by the ordinary results state machine;
                // DONE is retained only for rewind-visible routine identity.
            }
        }
    }

    private void updateNativeTitleWait2() {
        var title=(Sonic3kTitleCardManager) services().titleCardProvider();
        if (carriedTitleWaitTimer!=0) {
            carriedTitleWaitTimer=(carriedTitleWaitTimer-1)&0xFFFF;
            title.publishNativeInLevelTitleHold(carriedTitleWaitTimer);
            return;
        }
        if (nativeTitleChildrenLeft!=0) {
            nativeTitleStagger=(nativeTitleStagger+1)&0xFFFF;
            title.publishNativeInLevelTitleExit(nativeTitleStagger);
            return;
        }
        // loc_2D86E runs after the final child has decremented $30 on the preceding scan.
        title.completeExternalInLevelTitle();
        services().gameState().setEndOfLevelFlag(true);
        carriedTitlePhase=CarriedTitlePhase.DONE;
        complete=true;
        ObjectLifetimeOps.deleteNoRespawn(this);
    }

    void nativeTitleChildMoved() { nativeTitleMovementLatch=true; }
    void nativeTitleChildRetired() { nativeTitleChildrenLeft=(nativeTitleChildrenLeft-1)&0xFFFF; }
    int nativeTitleStagger() { return nativeTitleStagger; }

    private void advanceExternalTitleChildren() {
        if (services().titleCardProvider() instanceof Sonic3kTitleCardManager title) {
            com.openggf.game.sonic3k.titlecard.S3kTitleCardWorldAccess.updateExternalChildren(title,
                            services().levelManager() == null ? null : services().levelManager().getWorldSession());
        }
    }

    CarriedTitlePhase carriedTitlePhase() {
        return carriedTitlePhase;
    }

    int carriedTitleWaitTimer() {
        return carriedTitleWaitTimer;
    }

    /**
     * Applies the route-specific camera-follow state at the results handoff.
     * Most routes resume normal following; retained boss/cutscene owners can
     * preserve or assert the ROM {@code Scroll_lock} state instead.
     */
    protected void applyCameraFollowExitState(com.openggf.camera.Camera camera,
                                              boolean lbzAct2PostBossHandoff) {
        if (!lbzAct2PostBossHandoff) {
            camera.setFrozen(false);
        }
    }
    protected boolean shouldRestorePlayerControlsOnExit() {
        return true;
    }

    private ObjectPlayerQuery playerQuery() {
        ObjectPlayerQuery query = services().playerQuery();
        return new ObjectPlayerQuery(() -> playerRef, query::sidekicks);
    }

    /**
     * Resets the LevelGamestate (timer + rings) for a non-seamless act transition.
     * ROM: Timer and ring count reset to zero when entering a new act.
     * Score carries over.
     */
    private void resetLevelGamestateForActTransition() {
        var levelManager = services().levelManager();
        if (levelManager != null) {
            var gameModule = services().gameModule();
            if (gameModule != null) {
                levelManager.resetLevelGamestate(gameModule.createLevelState());
            }
        }
    }

    // ---- Persistence ----

    @Override
    public boolean isPersistent() {
        return true;  // Survives screen boundary checks
    }

    // ---- Art loading ----

    private void loadArt() {
        try {
            var rom = services().rom();
            var reader = services().romReader();
            Sonic3kObjectArt objectArt = new Sonic3kObjectArt(null, reader);
            queuedResultsArt = objectArt.queueResultsArt(
                    rom,
                    character,
                    act,
                    services().romZoneId(),
                    S3kRuntimeArtCoordinator.from(services()).moduleQueue());
            List<HardwareWorkHandle> resultsHandles = queuedResultsArt.handles();
            resultsGeneralArtOrdinal = resultsHandles.get(0).ordinal();
            resultsNumberArtOrdinal = resultsHandles.get(1).ordinal();
            resultsCharacterArtOrdinal = resultsHandles.get(2).ordinal();
            loadDerivedMappings(objectArt);
            artLoaded = false;

            // Note: The level results screen uses the existing level palette.
            // Pal_Results in the ROM is for the special stage results screen, not here.
            // (S2 results screen also does not load a palette.)
        } catch (java.io.IOException e) {
            throw new IllegalStateException(
                    "Unable to queue results-screen ROM art", e);
        }
    }

    private void loadDerivedMappingsFromRom() {
        try {
            loadDerivedMappings(new Sonic3kObjectArt(null, services().romReader()));
        } catch (java.io.IOException e) {
            throw new IllegalStateException(
                    "Unable to restore results-screen ROM mappings", e);
        }
    }

    private void loadDerivedMappings(Sonic3kObjectArt objectArt) {
        List<SpriteMappingFrame> rawMappings = objectArt.loadResultsMappings();
        mappingFrames = Sonic3kObjectArt.adjustTileIndices(
                rawMappings, -Sonic3kConstants.VRAM_RESULTS_BASE);
        if (act != 0) {
            int charNameTileOffset = Sonic3kConstants.VRAM_RESULTS_CHAR_NAME_ACT2
                    - Sonic3kConstants.VRAM_RESULTS_CHAR_NAME_ACT1;
            adjustCharNameFrameTiles(charNameTileOffset);
        }
    }

    private void finishQueuedArt() {
        claimedResultsArt = queuedResultsArt.claim();
        queuedResultsArt = null;
        combinedPatterns = claimedResultsArt.assemblePatterns();
        rebuildArtRenderOwner();
    }

    private void rebuildArtRenderOwner() {
        Rom rom;
        try {
            rom = services().rom();
        } catch (java.io.IOException e) {
            throw new IllegalStateException(
                    "Unable to resolve results-screen ROM", e);
        }
        loadHudTextIntoPatterns(rom, combinedPatterns);
        if (mappingFrames == null || mappingFrames.isEmpty()) {
            throw new IllegalStateException(
                    "Results-screen mapping table is empty");
        }
        try {
            var custom = com.openggf.game.sonic3k.Sonic3kCharacterPresentation.results(
                    rom, combinedPatterns, mappingFrames,
                    com.openggf.game.sonic3k.Sonic3kCharacterPresentation.active(), 0);
            combinedPatterns = custom.patterns();
            mappingFrames = custom.mappings();
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Unable to compose results character name", e);
        }
        spriteSheet = new ObjectSpriteSheet(combinedPatterns, mappingFrames, 0, 1);
        renderer = new PatternSpriteRenderer(spriteSheet);
        artLoaded = true;
        artCached = false;
    }

    private void rebindQueuedResultsArtAfterRestore() {
        if (artLoaded || queuedResultsArt != null || resultsGeneralArtOrdinal < 0) {
            return;
        }
        var timing = services().hardwareTiming();
        HardwareWorkHandle general = timing.pendingHandle(
                        HardwareWorkKind.KOS_MODULE_QUEUE,
                        resultsGeneralArtOrdinal)
                .orElseThrow(() -> missingRestoredResultsJob(resultsGeneralArtOrdinal));
        HardwareWorkHandle numbers = timing.pendingHandle(
                        HardwareWorkKind.KOS_MODULE_QUEUE,
                        resultsNumberArtOrdinal)
                .orElseThrow(() -> missingRestoredResultsJob(resultsNumberArtOrdinal));
        HardwareWorkHandle characterName = timing.pendingHandle(
                        HardwareWorkKind.KOS_MODULE_QUEUE,
                        resultsCharacterArtOrdinal)
                .orElseThrow(() -> missingRestoredResultsJob(resultsCharacterArtOrdinal));
        int charDestination = act == 0
                ? Sonic3kConstants.VRAM_RESULTS_CHAR_NAME_ACT1
                : Sonic3kConstants.VRAM_RESULTS_CHAR_NAME_ACT2;
        queuedResultsArt = Sonic3kObjectArt.QueuedResultsArt.restore(
                S3kRuntimeArtCoordinator.from(services()).moduleQueue(),
                List.of(general, numbers, characterName),
                new int[] {
                        0,
                        Sonic3kConstants.VRAM_RESULTS_NUMBERS
                                - Sonic3kConstants.VRAM_RESULTS_BASE,
                        charDestination - Sonic3kConstants.VRAM_RESULTS_BASE
                });
    }

    private static IllegalStateException missingRestoredResultsJob(long ordinal) {
        return new IllegalStateException(
                "restored results owner cannot find KosM ordinal " + ordinal);
    }

    /**
     * Loads HUD text tiles from ArtNem_RingHUDText and places them at the correct
     * VRAM offsets in the combined pattern array.
     *
     * ROM: ArtNem_RingHUDText loads to ArtTile_Ring ($6BC). First 14 tiles are
     * ring art ($6BC-$6C9), tiles 14+ are HUD text starting at $6CA.
     * The results mapping frames reference these tiles for TIME/RING/BONUS labels.
     */
    private void loadHudTextIntoPatterns(Rom rom, Pattern[] patterns) {
        try {
            byte[] data;
            try (var channel = RomChannel.at(rom, Sonic3kConstants.ART_NEM_RING_HUD_TEXT_ADDR)) {
                data = NemesisReader.decompress(channel);
            }

            int totalTiles = data.length / Pattern.PATTERN_SIZE_IN_ROM;
            // ArtTile_Ring = $6BC. Place ALL tiles starting at array index $6BC - $520 = $19C
            int vramBase = 0x6BC;
            for (int i = 0; i < totalTiles; i++) {
                int arrayIdx = (vramBase + i) - Sonic3kConstants.VRAM_RESULTS_BASE;
                if (arrayIdx >= 0 && arrayIdx < patterns.length) {
                    byte[] tileData = Arrays.copyOfRange(data,
                            i * Pattern.PATTERN_SIZE_IN_ROM,
                            (i + 1) * Pattern.PATTERN_SIZE_IN_ROM);
                    Pattern pat = new Pattern();
                    pat.fromSegaFormat(tileData);
                    patterns[arrayIdx] = pat;
                }
            }
            LOG.fine("Loaded " + totalTiles + " ring/HUD text tiles from ROM");
        } catch (java.io.IOException e) {
            throw new IllegalStateException(
                    "Unable to load results-screen HUD text from ROM", e);
        }
    }

    /**
     * Adjusts tile indices for character name mapping frames to account for the
     * act-dependent VRAM destination. Character name frames are $13 (Sonic),
     * $14 (Sonic & Tails label), $15 (Tails), $16 (Knuckles).
     *
     * <p>ROM: Character name child object art_tile = 0 (act 1) or $28 (act 2).
     * Since we use a single combined pattern array without per-element art_tile,
     * we must offset the character name frame tile indices by this amount.
     */
    private void adjustCharNameFrameTiles(int tileOffset) {
        if (mappingFrames == null || !(mappingFrames instanceof ArrayList)) {
            mappingFrames = new ArrayList<>(mappingFrames);
        }
        // Adjust all possible character name frames ($13 through $16)
        for (int frameIdx = 0x13; frameIdx <= 0x16; frameIdx++) {
            if (frameIdx >= mappingFrames.size()) continue;
            SpriteMappingFrame frame = mappingFrames.get(frameIdx);
            if (frame.pieces().isEmpty()) continue;
            List<SpriteMappingPiece> adjusted = new ArrayList<>(frame.pieces().size());
            for (SpriteMappingPiece piece : frame.pieces()) {
                adjusted.add(new SpriteMappingPiece(
                        piece.xOffset(), piece.yOffset(),
                        piece.widthTiles(), piece.heightTiles(),
                        piece.tileIndex() + tileOffset,
                        piece.hFlip(), piece.vFlip(),
                        piece.paletteIndex(), piece.priority()));
            }
            mappingFrames.set(frameIdx, new SpriteMappingFrame(adjusted));
        }
    }

    // ---- Pattern caching ----

    private void ensureArtCached() {
        if (artCached || !artLoaded || renderer == null) return;
        var gm = services().graphicsManager();
        if (gm == null) return;
        renderer.ensurePatternsCached(gm, PATTERN_BASE);
        artCached = true;
    }

    // ---- Rendering ----

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        // Obj_LevelResults is the tally/controller SST. Each visual entry is a
        // real child SST and issues its own DisplaySprite-equivalent draw.
    }

    void appendElementRender(S3kResultsElementObjectInstance element,
                             List<GLCommand> commands) {
        if (!artLoaded || renderer == null) return;
        ensureArtCached();
        if (!renderer.isReady()) return;

        var camera = services().camera();
        if (camera == null) return;

        // xOffset() is (viewportWidth - 320) / 2; 0 at native 320 (byte-identical).
        int baseX = pictureLeftWorldX(camera) + xOffset();
        int baseY = camera.getY();

        int worldX = baseX + element.currentScreenX();
        int worldY = baseY + element.screenY();
        switch (element.role()) {
            case TIME_BONUS -> renderBonusDigits(worldX, worldY, timeBonus);
            case RING_BONUS -> renderBonusDigits(worldX, worldY, ringBonus);
            case TOTAL -> renderBonusDigits(worldX, worldY, totalBonusCountUp);
            default -> renderMappingFrame(element.mappingFrame(), worldX, worldY);
        }
    }

    /**
     * Renders a mapping frame at the given world position using the PatternSpriteRenderer.
     */
    private void renderMappingFrame(int frameIndex, int worldX, int worldY) {
        if (frameIndex < 0 || frameIndex >= spriteSheet.getFrameCount()) return;
        // Results use render_flags=$40, including the main mapping. The multi-draw
        // expander rejects piece origins outside the padded raster before SAT admission:
        // loc_1B07A (sonic3k.asm:36743-36766). Normal mapping expansion does not.
        var camera = services().camera();
        int width = Math.max(320, services().graphicsManager().getProjectionWidth());
        var pieces = spriteSheet.getFrame(frameIndex).pieces();
        for (int i = 0; i < pieces.size(); i++) {
            var piece = pieces.get(i);
            int screenX = worldX - pictureLeftWorldX(camera) + piece.xOffset();
            int screenY = worldY - camera.getY() + piece.yOffset();
            if (screenX > -32 && screenX < width && screenY > -32 && screenY < 224) {
                renderer.drawFramePieceByIndex(frameIndex, i, worldX, worldY, false, false);
            }
        }
    }

    /**
     * Renders a 7-digit BCD value with leading zero suppression.
     * ROM: LevResults_DisplayScore (sonic3k.asm lines 62829-62855).
     *
     * Each digit uses a mapping frame from Map_Results:
     *   Frame 0 = blank (suppressed leading zero)
     *   Frame 1 = "0", Frame 2 = "1", ... Frame 10 = "9"
     * These frames reference tiles from ArtKosM_ResultsGeneral ($520+),
     * NOT the act number art at $568.
     */
    private void renderBonusDigits(int worldX, int worldY, int value) {
        int x = worldX + DIGIT_OFFSET_X;
        boolean hasNonZero = false;
        // LevResults_DisplayScore rotates the six-digit BCD word through a
        // seventh zero nibble, displaying the native bonus word times ten.
        int remaining = value * 10;

        for (int i = 0; i < DIGIT_COUNT; i++) {
            int digit = remaining / DIVISORS[i];
            remaining %= DIVISORS[i];
            if (digit != 0) hasNonZero = true;

            // ROM: mapping_frame = (hasNonZero) ? digit + 1 : 0
            // Frame 0 = blank, Frame 1 = "0", Frame 2 = "1", ..., Frame 10 = "9"
            int frameIdx;
            if (hasNonZero || i == DIGIT_COUNT - 1) {
                frameIdx = digit + 1;
            } else {
                frameIdx = 0; // Suppress leading zero
            }

            if (frameIdx > 0) {
                renderMappingFrame(frameIdx, x + i * DIGIT_SPACING, worldY);
            }
        }
    }
}
