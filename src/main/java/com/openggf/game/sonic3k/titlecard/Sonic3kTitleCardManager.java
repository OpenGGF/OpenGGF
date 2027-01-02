package com.openggf.game.sonic3k.titlecard;

import com.openggf.game.sonic3k.resources.S3kRuntimeArtCoordinator;

import com.openggf.data.Rom;
import com.openggf.game.GameServices;
import com.openggf.game.RuntimeArtAdmissionLease;
import com.openggf.game.RuntimeArtAdmissionOwnerKind;
import com.openggf.game.TitleCardProvider;
import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.game.sonic3k.events.S3kTransitionWriteSupport;
import com.openggf.game.sonic3k.Sonic3kObjectArtProvider;
import com.openggf.game.sonic3k.resources.S3kKosModuleQueue;
import com.openggf.game.timing.HardwareWorkHandle;
import com.openggf.game.timing.HardwareWorkKind;
import com.openggf.game.titlecard.OwnTitleArt;
import com.openggf.game.titlecard.OwnTitleCard;
import com.openggf.game.titlecard.TitleCardMappings;
import com.openggf.game.sonic3k.Sonic3kNativeLettering;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PatternAtlasRange;
import com.openggf.game.titlecard.TitleCardSpriteRenderer;
import com.openggf.level.Pattern;
import com.openggf.level.objects.FreshLevelTitleOwnerReplacement;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.logging.Logger;

/**
 * Manages the Sonic 3&K title card display.
 *
 * <p>Key differences from S2 title card:
 * <ul>
 *   <li>Art uses KosinskiM compression (not Nemesis)</li>
 *   <li>4 art blocks loaded to VRAM offsets $500, $510, $53D, $54D</li>
 *   <li>Staggered exit via priority values (not cascading states)</li>
 *   <li>Supports in-level mode (no background) for AIZ intro</li>
 * </ul>
 *
 * <p>Elements from ObjArray_TtlCard (disasm):
 * <table>
 *   <tr><th>Element</th><th>Start</th><th>Target</th><th>Direction</th><th>Exit Priority</th></tr>
 *   <tr><td>Red Banner</td><td>(96,-112)</td><td>(96,64)</td><td>Vertical</td><td>1</td></tr>
 *   <tr><td>Zone Name</td><td>(480,96)</td><td>(160,96)</td><td>Horizontal</td><td>3</td></tr>
 *   <tr><td>"ZONE"</td><td>(636,128)</td><td>(252,128)</td><td>Horizontal</td><td>5</td></tr>
 *   <tr><td>Act Number</td><td>(708,160)</td><td>(260,160)</td><td>Horizontal</td><td>7</td></tr>
 * </table>
 */
public class Sonic3kTitleCardManager
        implements S3kTitleCardWorldAccess.ContextualUpdate, TitleCardProvider,
        com.openggf.game.internal.FreshLevelTitleBoundaryPublication,
        com.openggf.game.internal.TitleCardBeneathLevelHud,
        com.openggf.game.internal.TitleCardVintPublication,
        RewindSnapshottable<Sonic3kTitleCardManager.Snapshot> {
    private static final Logger LOG = Logger.getLogger(Sonic3kTitleCardManager.class.getName());
    public static final String REWIND_KEY = "s3k-title-card";

    // Animation speeds (pixels per frame, matching disasm $10 / $20)
    private static final int SLIDE_SPEED_IN = 16;
    private static final int SLIDE_SPEED_OUT = 32;

    // Display hold duration (frames). ROM: Obj_TitleCardInit stores 90; Level/loc_64DC
    // overwrites $2E with $16 (22) for LevelLoop (sonic3k.asm:62202, 7918-7920),
    // synchronizing the hold with Palette_fade_timer.
    private static final int DISPLAY_HOLD_FRAMES = 90;
    private static final int FRESH_LEVEL_TRANSITION_HOLD_FRAMES = 22;

    /** Native game width (320-pixel frame everything is authored for). */
    private static final int SCREEN_WIDTH = 320;
    private static final int SCREEN_HEIGHT = 224;

    /**
     * Returns the configured viewport width in game pixels.
     * At native 320 equals SCREEN_WIDTH exactly (xOffset == 0 — byte-identical).
     */
    /** Gameplay screen width for element retirement; a wider picture never changes it. */
    private java.util.function.IntSupplier gameplayScreenWidth =
            com.openggf.camera.CameraPresentationAccess::simulationScreenWidth;

    private int viewportWidth() {
        try {
            int w = GameServices.graphics().getProjectionWidth();
            return w > 0 ? w : SCREEN_WIDTH;
        } catch (Exception ignored) {
            return SCREEN_WIDTH;
        }
    }

    /**
     * Horizontal offset to centre the 320-wide title-card composition in the
     * configured viewport.  Zero at native 320 — byte-identical.
     */
    private int xOffset() {
        return (viewportWidth() - SCREEN_WIDTH) / 2;
    }

    // Pattern base ID for GPU caching (high to avoid conflicts)
    private static final int PATTERN_BASE = PatternAtlasRange.MENU_AND_DATA_SELECT.base();

    // VRAM base tile for title card art
    private static final int VRAM_BASE = Sonic3kConstants.VRAM_TITLE_CARD_BASE;

    // Max VRAM extent (zone art can extend to ~$57D)
    private static final int VRAM_ARRAY_SIZE = 0x100;  // 256 tiles covers $500-$5FF

    // ---- Element definitions ----
    // Each element: frameIndex, startX, startY, targetX, targetY, isVertical, exitPriority

    private static final int ELEM_BANNER = 0;
    private static final int ELEM_ZONE_NAME = 1;
    private static final int ELEM_ZONE_TEXT = 2;
    private static final int ELEM_ACT_NUM = 3;
    private static final int ELEMENT_COUNT = 4;

    // Element positions (screen coordinates, derived from disasm ObjArray_TtlCard)
    private static final int[] START_X = {96, 480, 636, 708};
    private static final int[] START_Y = {-112, 96, 128, 160};
    private static final int[] TARGET_X = {96, 160, 252, 260};
    private static final int[] TARGET_Y = {64, 96, 128, 160};
    private static final boolean[] IS_VERTICAL = {true, false, false, false};
    private static final int[] EXIT_PRIORITY = {1, 3, 5, 7};
    // Render_Sprites bounds consumed by the following object pass. The red
    // banner overwrites height_pixels with $70; the remaining values are the
    // width_pixels bytes in ObjArray_TtlCard.
    private static final int BANNER_RENDER_HEIGHT = 0x70;
    private static final int PRELOADED_ACT_CAMERA_RELEASE_DISPATCHES = 11;
    private static final int[] ELEMENT_RENDER_WIDTH = {0, 0x80, 0x24, 0x1C};

    // ---- State ----
    private Sonic3kTitleCardState state = Sonic3kTitleCardState.COMPLETE;
    private int stateTimer;
    private int phaseCounter;  // Exit phase counter for staggered exit
    private boolean exitChildrenGone;
    private boolean inLevelMode;  // No black background, control released immediately
    private boolean resetLevelGamestateOnInLevelDisplay;
    private int resetLevelGamestateCountdown;
    private boolean heldLevelCounterDispatchOwned;
    private boolean retainedResultsHeldLevelCounterOwned;
    private boolean inLevelPlayerControlLockOwned;
    private boolean inLevelGameplayOwnedExternally;
    private int inLevelExitDelayFrames;
    private boolean retainedControlPollFollowsTitleCompletion;
    // Obj_TitleCardWait2 observes the drained child counter once, then reaches
    // LoadEnemyArt on its following owner dispatch. This poll is independent
    // of any retained camera-release tail that keeps the title owner alive.
    private boolean inLevelArtAdmissionPollObserved;
    private boolean releasePreloadedActCameraOnComplete;
    private boolean preloadedActCompletionPrepared;
    private boolean bonusMode;  // 2-element "BONUS STAGE" layout

    // Bonus mode element definitions (ObjArray_TtlCardBonus, sonic3k.asm line 62522)
    // VDP coords converted to screen coords (subtract 128)
    private static final int BONUS_ELEMENT_COUNT = 2;
    private static final int BONUS_ELEM_BONUS = 0;
    private static final int BONUS_ELEM_STAGE = 1;
    private static final int[] BONUS_START_X = {264, 360};
    private static final int[] BONUS_TARGET_X = {72, 168};
    private static final int BONUS_Y = 104;
    private static final int[] BONUS_EXIT_PRIORITY = {1, 1};

    private int currentZone;
    private int currentAct;

    // Per-element animation state
    private final int[] elemX = new int[ELEMENT_COUNT];
    private final int[] elemY = new int[ELEMENT_COUNT];
    private final int[] elemFrame = new int[ELEMENT_COUNT];
    private final boolean[] elemAtTarget = new boolean[ELEMENT_COUNT];
    private final boolean[] elemExiting = new boolean[ELEMENT_COUNT];
    private final boolean[] elemOutsideViewport = new boolean[ELEMENT_COUNT];
    private final boolean[] elemExited = new boolean[ELEMENT_COUNT];
    private boolean actNumberVisible;  // False for single-act zones

    /**
     * The card pieces are sprite objects: Render_Sprites places them in the sprite table during
     * a frame's logic and the next V-int uploads it (title-card VInt_C, LevelLoop VInt_8), so the
     * screen shows the generation latched at that publication, not the state logic has advanced to.
     * Null until the host has published the card once (drawing without a publication uses the
     * live state, as callers outside the level presentation do).
     */
    private PublishedCard publishedCard;
    /** The generation the last Render_Sprites point placed in the sprite table, awaiting its V-int. */
    private PublishedCard preparedCard;

    /** One published generation of the card's drawn inputs. */
    record PublishedCard(int[] x, int[] y, int[] frame, boolean[] exited,
                         boolean opaqueBackdrop, boolean bonusMode, boolean actNumberVisible) {
        PublishedCard {
            x = x.clone();
            y = y.clone();
            frame = frame.clone();
            exited = exited.clone();
        }
    }

    // Art data
    private final OwnTitleCard ownCard = new OwnTitleCard(new OwnTitleCard.Look(
            new OwnTitleArt.Style(3, 256, 32, false, 20, 2, 1, 0, 15),
            new OwnTitleArt.Style(4, 64, 0, true, 28, 4, 1, 15, 0), 2), Sonic3kNativeLettering.INSTANCE);
    /** Where a creator's own letters are cached: after the card's VRAM image. */
    private static final int OWN_PATTERN_BASE = PatternAtlasRange.MENU_AND_DATA_SELECT.base() + VRAM_ARRAY_SIZE;
    private Pattern[] combinedPatterns;
    /** Immutable combinedPatterns reference shared with the most recent capture/restore when unmodified. */
    private Pattern[] sharedCombinedPatternsSnapshot;
    /** Most recent captured/restored immutable snapshot, reused when all fields remain unchanged. */
    private Snapshot lastSnapshot;
    private boolean artLoaded;
    private boolean artCached;
    private boolean omittedFreshLevelOwnerActive;
    private final List<HardwareWorkHandle> omittedOwnerHandles = new ArrayList<>();
    private S3kKosModuleQueue omittedOwnerQueue;
    private int lastLoadedZone = -1;
    private int lastLoadedAct = -1;
    private S3kKosModuleQueue artQueue;
    private final List<HardwareWorkHandle> artHandles = new ArrayList<>();
    private final List<Integer> artDestinations = new ArrayList<>();
    private boolean artLoading;
    private long runtimeArtAdmissionLeaseId = -1;
    private boolean runtimeArtAdmissionConsumed;
    private int freshLevelRuntimeArtHandoffLevelIndex = -1;
    private int displayHoldFrames = DISPLAY_HOLD_FRAMES;
    private boolean freshLevelTransitionMode;
    private boolean freshLevelTitleOwnerReplacedAtAssembly;
    private boolean freshLevelChildMovementObserved;
    private boolean freshLevelTitleReady;
    private boolean freshLevelTerrainStarted;
    private boolean freshLevelTerrainDrained;

    /**
     * Immutable live-title snapshot. Array accessors clone their payload so a
     * captured rewind frame cannot be mutated by the continuing live manager.
     */
    public record Snapshot(
            Sonic3kTitleCardState state,
            int stateTimer,
            int phaseCounter,
            boolean exitChildrenGone,
            boolean inLevelMode,
            int displayHoldFrames,
            boolean freshLevelTransitionMode,
            boolean freshLevelTitleOwnerReplacedAtAssembly,
            boolean freshLevelChildMovementObserved,
            boolean freshLevelTitleReady,
            boolean freshLevelTerrainStarted,
            boolean freshLevelTerrainDrained,
            boolean resetLevelGamestateOnInLevelDisplay,
            int resetLevelGamestateCountdown,
            boolean heldLevelCounterDispatchOwned,
            boolean retainedResultsHeldLevelCounterOwned,
            boolean inLevelPlayerControlLockOwned,
            boolean inLevelGameplayOwnedExternally,
            int inLevelExitDelayFrames,
            boolean retainedControlPollFollowsTitleCompletion,
            boolean inLevelArtAdmissionPollObserved,
            boolean releasePreloadedActCameraOnComplete,
            boolean preloadedActCompletionPrepared,
            boolean bonusMode,
            int currentZone,
            int currentAct,
            int[] elemX,
            int[] elemY,
            int[] elemFrame,
            boolean[] elemAtTarget,
            boolean[] elemExiting,
            boolean[] elemOutsideViewport,
            boolean[] elemExited,
            boolean actNumberVisible,
            Pattern[] combinedPatterns,
            boolean artLoaded,
            boolean artCached,
            int lastLoadedZone,
            int lastLoadedAct,
            List<HardwareWorkHandle> artHandles,
            List<Integer> artDestinations,
            boolean artLoading,
            long runtimeArtAdmissionLeaseId,
            boolean runtimeArtAdmissionConsumed,
            int freshLevelRuntimeArtHandoffLevelIndex,
            PublishedCard publishedCard,
            PublishedCard preparedCard) {
        public Snapshot {
            Objects.requireNonNull(state, "state");
            elemX = elemX.clone();
            elemY = elemY.clone();
            elemFrame = elemFrame.clone();
            elemAtTarget = elemAtTarget.clone();
            elemExiting = elemExiting.clone();
            elemOutsideViewport = elemOutsideViewport.clone();
            elemExited = elemExited.clone();
            combinedPatterns = combinedPatterns == null
                    ? null : combinedPatterns.clone();
            artHandles = List.copyOf(artHandles);
            artDestinations = List.copyOf(artDestinations);
        }

        @Override public int[] elemX() { return elemX.clone(); }
        @Override public int[] elemY() { return elemY.clone(); }
        @Override public int[] elemFrame() { return elemFrame.clone(); }
        @Override public boolean[] elemAtTarget() { return elemAtTarget.clone(); }
        @Override public boolean[] elemExiting() { return elemExiting.clone(); }
        @Override public boolean[] elemOutsideViewport() { return elemOutsideViewport.clone(); }
        @Override public boolean[] elemExited() { return elemExited.clone(); }
        @Override public Pattern[] combinedPatterns() {
            return combinedPatterns == null ? null : combinedPatterns.clone();
        }
    }

    public Sonic3kTitleCardManager() {}

    @Override
    public String key() {
        return REWIND_KEY;
    }

    @Override
    public Snapshot capture() {
        Snapshot cached = lastSnapshot;
        if (cached != null && matchesSnapshot(cached)) {
            return cached;
        }
        Snapshot captured = new Snapshot(
                state, stateTimer, phaseCounter, exitChildrenGone, inLevelMode,
                displayHoldFrames,
                freshLevelTransitionMode,
                freshLevelTitleOwnerReplacedAtAssembly,
                freshLevelChildMovementObserved,
                freshLevelTitleReady,
                freshLevelTerrainStarted,
                freshLevelTerrainDrained,
                resetLevelGamestateOnInLevelDisplay, resetLevelGamestateCountdown,
                heldLevelCounterDispatchOwned, retainedResultsHeldLevelCounterOwned,
                inLevelPlayerControlLockOwned, inLevelGameplayOwnedExternally,
                inLevelExitDelayFrames,
                retainedControlPollFollowsTitleCompletion,
                inLevelArtAdmissionPollObserved,
                releasePreloadedActCameraOnComplete, preloadedActCompletionPrepared,
                bonusMode, currentZone, currentAct,
                elemX, elemY, elemFrame, elemAtTarget, elemExiting,
                elemOutsideViewport, elemExited, actNumberVisible,
                combinedPatterns, artLoaded, artCached, lastLoadedZone,
                lastLoadedAct, artHandles, artDestinations, artLoading,
                runtimeArtAdmissionLeaseId, runtimeArtAdmissionConsumed,
                freshLevelRuntimeArtHandoffLevelIndex, publishedCard, preparedCard);
        sharedCombinedPatternsSnapshot = captured.combinedPatterns;
        lastSnapshot = captured;
        return captured;
    }

    private boolean matchesSnapshot(Snapshot s) {
        return state == s.state
                && stateTimer == s.stateTimer
                && phaseCounter == s.phaseCounter
                && exitChildrenGone == s.exitChildrenGone
                && inLevelMode == s.inLevelMode
                && displayHoldFrames == s.displayHoldFrames
                && freshLevelTransitionMode == s.freshLevelTransitionMode
                && freshLevelTitleOwnerReplacedAtAssembly == s.freshLevelTitleOwnerReplacedAtAssembly
                && freshLevelChildMovementObserved == s.freshLevelChildMovementObserved
                && freshLevelTitleReady == s.freshLevelTitleReady
                && freshLevelTerrainStarted == s.freshLevelTerrainStarted
                && freshLevelTerrainDrained == s.freshLevelTerrainDrained
                && resetLevelGamestateOnInLevelDisplay == s.resetLevelGamestateOnInLevelDisplay
                && resetLevelGamestateCountdown == s.resetLevelGamestateCountdown
                && heldLevelCounterDispatchOwned == s.heldLevelCounterDispatchOwned
                && retainedResultsHeldLevelCounterOwned == s.retainedResultsHeldLevelCounterOwned
                && inLevelPlayerControlLockOwned == s.inLevelPlayerControlLockOwned
                && inLevelGameplayOwnedExternally == s.inLevelGameplayOwnedExternally
                && inLevelExitDelayFrames == s.inLevelExitDelayFrames
                && retainedControlPollFollowsTitleCompletion == s.retainedControlPollFollowsTitleCompletion
                && inLevelArtAdmissionPollObserved == s.inLevelArtAdmissionPollObserved
                && releasePreloadedActCameraOnComplete == s.releasePreloadedActCameraOnComplete
                && preloadedActCompletionPrepared == s.preloadedActCompletionPrepared
                && bonusMode == s.bonusMode
                && currentZone == s.currentZone
                && currentAct == s.currentAct
                && actNumberVisible == s.actNumberVisible
                && artLoaded == s.artLoaded
                && artCached == s.artCached
                && lastLoadedZone == s.lastLoadedZone
                && lastLoadedAct == s.lastLoadedAct
                && artLoading == s.artLoading
                && runtimeArtAdmissionLeaseId == s.runtimeArtAdmissionLeaseId
                && runtimeArtAdmissionConsumed == s.runtimeArtAdmissionConsumed
                && freshLevelRuntimeArtHandoffLevelIndex == s.freshLevelRuntimeArtHandoffLevelIndex
                && Objects.equals(publishedCard, s.publishedCard)
                && Objects.equals(preparedCard, s.preparedCard)
                && (combinedPatterns == null
                        ? s.combinedPatterns == null
                        : (s.combinedPatterns != null && sharedCombinedPatternsSnapshot == s.combinedPatterns))
                && Arrays.equals(elemX, s.elemX)
                && Arrays.equals(elemY, s.elemY)
                && Arrays.equals(elemFrame, s.elemFrame)
                && Arrays.equals(elemAtTarget, s.elemAtTarget)
                && Arrays.equals(elemExiting, s.elemExiting)
                && Arrays.equals(elemOutsideViewport, s.elemOutsideViewport)
                && Arrays.equals(elemExited, s.elemExited)
                && artHandles.equals(s.artHandles)
                && artDestinations.equals(s.artDestinations);
    }

    @Override
    public void restore(Snapshot snapshot) {
        Objects.requireNonNull(snapshot, "snapshot");
        requireElementArrayLength(snapshot.elemX.length);
        requireElementArrayLength(snapshot.elemY.length);
        requireElementArrayLength(snapshot.elemFrame.length);
        requireElementArrayLength(snapshot.elemAtTarget.length);
        requireElementArrayLength(snapshot.elemExiting.length);
        requireElementArrayLength(snapshot.elemOutsideViewport.length);
        requireElementArrayLength(snapshot.elemExited.length);
        if (snapshot.artHandles().size() != snapshot.artDestinations().size()) {
            throw new IllegalStateException("title-card rewind handle/destination count mismatch");
        }
        state = snapshot.state();
        stateTimer = snapshot.stateTimer();
        phaseCounter = snapshot.phaseCounter();
        exitChildrenGone = snapshot.exitChildrenGone();
        inLevelMode = snapshot.inLevelMode();
        displayHoldFrames = snapshot.displayHoldFrames();
        freshLevelTransitionMode = snapshot.freshLevelTransitionMode();
        freshLevelChildMovementObserved = snapshot.freshLevelChildMovementObserved();
        freshLevelTitleReady = snapshot.freshLevelTitleReady();
        freshLevelTerrainStarted = snapshot.freshLevelTerrainStarted();
        freshLevelTerrainDrained = snapshot.freshLevelTerrainDrained();
        freshLevelTitleOwnerReplacedAtAssembly =
                snapshot.freshLevelTitleOwnerReplacedAtAssembly();
        resetLevelGamestateOnInLevelDisplay =
                snapshot.resetLevelGamestateOnInLevelDisplay();
        resetLevelGamestateCountdown = snapshot.resetLevelGamestateCountdown();
        heldLevelCounterDispatchOwned = snapshot.heldLevelCounterDispatchOwned();
        retainedResultsHeldLevelCounterOwned = snapshot.retainedResultsHeldLevelCounterOwned();
        inLevelPlayerControlLockOwned = snapshot.inLevelPlayerControlLockOwned();
        inLevelGameplayOwnedExternally = snapshot.inLevelGameplayOwnedExternally();
        inLevelExitDelayFrames = snapshot.inLevelExitDelayFrames();
        retainedControlPollFollowsTitleCompletion =
                snapshot.retainedControlPollFollowsTitleCompletion();
        inLevelArtAdmissionPollObserved = snapshot.inLevelArtAdmissionPollObserved();
        releasePreloadedActCameraOnComplete =
                snapshot.releasePreloadedActCameraOnComplete();
        preloadedActCompletionPrepared = snapshot.preloadedActCompletionPrepared();
        bonusMode = snapshot.bonusMode();
        currentZone = snapshot.currentZone();
        currentAct = snapshot.currentAct();
        copy(snapshot.elemX, elemX);
        copy(snapshot.elemY, elemY);
        copy(snapshot.elemFrame, elemFrame);
        copy(snapshot.elemAtTarget, elemAtTarget);
        copy(snapshot.elemExiting, elemExiting);
        copy(snapshot.elemOutsideViewport, elemOutsideViewport);
        copy(snapshot.elemExited, elemExited);
        actNumberVisible = snapshot.actNumberVisible();
        publishedCard = snapshot.publishedCard();
        preparedCard = snapshot.preparedCard();
        Pattern[] snapPatterns = snapshot.combinedPatterns;
        if (snapPatterns == null) {
            combinedPatterns = null;
            sharedCombinedPatternsSnapshot = null;
        } else if (sharedCombinedPatternsSnapshot != snapPatterns) {
            if (combinedPatterns == null || combinedPatterns.length != snapPatterns.length) {
                combinedPatterns = snapPatterns.clone();
            } else {
                System.arraycopy(snapPatterns, 0, combinedPatterns, 0, snapPatterns.length);
            }
            sharedCombinedPatternsSnapshot = snapPatterns;
        }
        artLoaded = snapshot.artLoaded();
        artCached = snapshot.artCached();
        lastLoadedZone = snapshot.lastLoadedZone();
        lastLoadedAct = snapshot.lastLoadedAct();
        artHandles.clear();
        artDestinations.clear();
        artLoading = snapshot.artLoading();
        runtimeArtAdmissionLeaseId = snapshot.runtimeArtAdmissionLeaseId();
        runtimeArtAdmissionConsumed = snapshot.runtimeArtAdmissionConsumed();
        freshLevelRuntimeArtHandoffLevelIndex =
                snapshot.freshLevelRuntimeArtHandoffLevelIndex();
        if (!snapshot.artHandles().isEmpty()) {
            var timing = GameServices.hardwareTiming();
            for (HardwareWorkHandle captured : snapshot.artHandles()) {
                HardwareWorkHandle rebound = timing.pendingHandle(
                                HardwareWorkKind.KOS_MODULE_QUEUE, captured.ordinal())
                        .orElseThrow(() -> new IllegalStateException(
                                "restored title owner cannot find " + captured.kind()
                                        + " ordinal " + captured.ordinal()));
                if (!captured.equals(rebound)) {
                    throw new IllegalStateException(
                            "restored title job identity mismatch: expected "
                                    + captured + ", actual " + rebound);
                }
                artHandles.add(rebound);
            }
            artDestinations.addAll(snapshot.artDestinations());
            artQueue = S3kRuntimeArtCoordinator.current().moduleQueue();
        } else {
            artQueue = null;
        }
        lastSnapshot = snapshot;
    }

    @Override
    public void resetForMissingSnapshot() {
        reset();
    }

    private static void requireElementArrayLength(int length) {
        if (length != ELEMENT_COUNT) {
            throw new IllegalStateException(
                    "title-card rewind element count mismatch: " + length);
        }
    }

    private static void copy(int[] source, int[] destination) {
        System.arraycopy(source, 0, destination, 0, destination.length);
    }

    private static void copy(boolean[] source, boolean[] destination) {
        System.arraycopy(source, 0, destination, 0, destination.length);
    }

    /** Read-only evidence/debug view; title-card behavior remains owned by this manager. */
    public String getStateName() {
        return state.name();
    }

    /** Read-only evidence/debug view of the current native title-card timer. */
    public int getStateTimer() {
        return stateTimer;
    }

    // ---- TitleCardProvider interface ----

    /**
     * Every {@code Level:} entry -- a data-select launch, a death's
     * {@code Restart_level_flag} reload, a bonus-stage return, a direct boot --
     * installs this owner at loc_62B6 and runs the same loc_62CC wait,
     * {@code LoadLevelLoadBlock} and loc_64DC hold before LevelLoop
     * (sonic3k.asm:7762-7910). A zone request differs only in also holding its
     * destination players, which LevelManager's fresh boundary owns.
     */
    @Override
    public void initialize(int zoneIndex, int actIndex) {
        initializeLevelRoutineTitle(zoneIndex, actIndex);
    }

    @Override
    public void initializeFreshLevelTransition(int zoneIndex, int actIndex) {
        initializeLevelRoutineTitle(zoneIndex, actIndex);
    }

    /**
     * Obj_TitleCardInit (sonic3k.asm:62148-62160) deletes at {@code $D01} before
     * queuing archives or creating children. Level: still installs the owner at
     * loc_62B6 (sonic3k.asm:7762-7767) and loops at loc_62CC (sonic3k.asm:7769-7781)
     * until it is gone; LoadLevelLoadBlock (sonic3k.asm:9737-9771) then queues the
     * terrain parents and loc_7870 (sonic3k.asm:9772-9780) waits for them.
     */
    @Override
    public boolean freshLevelTitleOwnerDeletesAtInit(int zoneIndex, int actIndex) {
        return zoneIndex == 0x0D && actIndex == 1;
    }

    private void initializeDeletedLevelRoutineTitle(int zoneIndex, int actIndex) {
        // The owner never reaches Obj_TitleCardCreate: no archives, children,
        // display or LoadEnemyArt tail. Reuse the fresh-level gates only; keep
        // the armed terrain handoff and any retained title art.
        publishedCard = null;
        preparedCard = null;
        currentZone = zoneIndex;
        currentAct = actIndex;
        bonusMode = false;
        inLevelMode = false;
        displayHoldFrames = DISPLAY_HOLD_FRAMES;
        resetLevelGamestateOnInLevelDisplay = false;
        resetLevelGamestateCountdown = 0;
        heldLevelCounterDispatchOwned = false;
        retainedResultsHeldLevelCounterOwned = false;
        inLevelPlayerControlLockOwned = false;
        inLevelGameplayOwnedExternally = false;
        inLevelExitDelayFrames = 0;
        retainedControlPollFollowsTitleCompletion = false;
        inLevelArtAdmissionPollObserved = false;
        releasePreloadedActCameraOnComplete = false;
        preloadedActCompletionPrepared = false;
        freshLevelChildMovementObserved = false;
        freshLevelTitleReady = false;
        freshLevelTerrainStarted = false;
        freshLevelTerrainDrained = false;
        artLoading = false;
        state = Sonic3kTitleCardState.COMPLETE;
        stateTimer = 0;
        phaseCounter = 0;
        exitChildrenGone = false;
        enterLevelRoutineTitleLoop(zoneIndex, actIndex);
    }

    private void initializeLevelRoutineTitle(int zoneIndex, int actIndex) {
        if (freshLevelTitleOwnerDeletesAtInit(zoneIndex, actIndex)) {
            initializeDeletedLevelRoutineTitle(zoneIndex, actIndex);
            return;
        }
        // Obj_TitleCardInit stores 90, then Level overwrites the same owner
        // with #$16 just before LevelLoop (sonic3k.asm:62202, 7910).
        // Obj_TitleCardInit queues its archives on every Level: entry even
        // when this process already retains decoded art from the same act.
        artLoaded = false;
        initInternal(zoneIndex, actIndex, false, DISPLAY_HOLD_FRAMES);
        enterLevelRoutineTitleLoop(zoneIndex, actIndex);
    }

    /**
     * Arms the Level routine's loc_62CC gates for this owner: the Nemesis queue
     * Level filled before installing it, and the terrain parents
     * LoadLevelLoadBlock queues once the card has settled.
     */
    private void enterLevelRoutineTitleLoop(int zoneIndex, int actIndex) {
        freshLevelTransitionMode = true;
        var objectManager = GameServices.level().getObjectManager();
        freshLevelTitleOwnerReplacedAtAssembly = objectManager != null
                && objectManager.getActiveObjects().stream()
                .anyMatch(FreshLevelTitleOwnerReplacement.class::isInstance);
    }

    @Override
    public void requestFreshLevelRuntimeArtHandoff(int levelIndex) {
        freshLevelRuntimeArtHandoffLevelIndex = levelIndex;
    }

    @Override
    public void completeOmittedPresentationFreshLevelRuntimeArtHandoff() {
        // The omitted presentation still has a native title owner. Its teardown
        // callback is the same loc_2D86E handoff as the visible owner's EXIT tail.
        publishTitleOwnerRetirement();
        publishFreshLevelRuntimeArtHandoffIfNeeded();
    }

    @Override
    public void completeFreshLevelRuntimeArtHandoff() {
        if (!freshLevelTransitionMode) {
            return;
        }
        // Level/loc_64DC overwrites the carried owner's timer only after
        // LoadLevelLoadBlock has drained, immediately before LevelLoop.
        displayHoldFrames = FRESH_LEVEL_TRANSITION_HOLD_FRAMES;
        stateTimer = 0;
        freshLevelTransitionMode = false;
        freshLevelTitleOwnerReplacedAtAssembly = false;
    }

    /**
     * Initializes for in-level mode (no black background, control released immediately).
     * Used during AIZ intro when the level is already visible.
     */
    public void initializeInLevel(int zoneIndex, int actIndex) {
        initInternal(zoneIndex, actIndex, true, DISPLAY_HOLD_FRAMES);
    }

    /** Use the fresh level's shorter hold so the first patrol is visible on approach. */
    public void initializeAtPlayableStart(int zoneIndex, int actIndex) {
        initInternal(zoneIndex, actIndex, true, FRESH_LEVEL_TRANSITION_HOLD_FRAMES);
    }

    /**
     * Carries the Act 1 results HUD reset into the in-level title card. The
     * native Obj_TitleCardWait reset becomes visible when the engine's title
     * card children finish sliding to their display positions.
     */
    @Override
    public void requestLevelGamestateResetAtInLevelDisplay() {
        if (inLevelMode) {
            resetLevelGamestateOnInLevelDisplay = true;
            heldLevelCounterDispatchOwned = true;
            int modulePhase = GameServices.level().getObjectManager().getVblaCounter() & 3;
            // The slotless manager reaches its predicted display point after
            // 24 updates. At module phases 1 and 2 the native children are not
            // live until the next phase-0 handoff, followed by their
            // object/render visibility pass; preserve those six additional
            // updates. Phase 3 has already crossed that handoff and needs no
            // compensation.
            boolean needsChildVisibilityCompensation = modulePhase == 1 || modulePhase == 2;
            resetLevelGamestateCountdown = 24 + (needsChildVisibilityCompensation ? 6 : 0);
            // The same child-visibility handoff reaches the later Wait2 poll
            // five updates after the slotless manager would otherwise predict
            // completion when initialization precedes phase 0.
            // At phase 2 the final child retirement is visible only after the
            // retained title owner has crossed one more Process_Sprites poll.
            // Phase 1 additionally waits for the phase-0 create/render handoff.
            inLevelExitDelayFrames = modulePhase == 1 ? 5 : modulePhase == 2 ? 1 : 0;
            retainedControlPollFollowsTitleCompletion = modulePhase == 2;
        }
    }

    /**
     * Whether the retained {@code Obj_EndSignControl} slot has already run in
     * the object pass that publishes the in-level title completion flag.
     */
    public boolean retainedControlPollFollowsTitleCompletion() {
        return retainedControlPollFollowsTitleCompletion;
    }

    @Override
    public void requestLevelGamestateResetAtInLevelDisplay(int additionalDispatches) {
        requestLevelGamestateResetAtInLevelDisplay(additionalDispatches, 0);
    }

    @Override
    public void requestLevelGamestateResetAtInLevelDisplay(
            int additionalDispatches, int phaseOneDispatchOverlap) {
        if (additionalDispatches == com.openggf.game.TitleCardResetGates.NATIVE_WAIT_GATE) {
            if (inLevelMode) {
                resetLevelGamestateOnInLevelDisplay = true;
                heldLevelCounterDispatchOwned = true;
                resetLevelGamestateCountdown = com.openggf.game.TitleCardResetGates.NATIVE_WAIT_GATE;
            }
            return;
        }
        int modulePhase = GameServices.level().getObjectManager().getVblaCounter() & 3;
        requestLevelGamestateResetAtInLevelDisplay();
        if (resetLevelGamestateOnInLevelDisplay) {
            int overlap = modulePhase == 1 ? Math.max(0, phaseOneDispatchOverlap) : 0;
            resetLevelGamestateCountdown += Math.max(0, additionalDispatches - overlap);
        }
    }

    /**
     * Arms the in-level {@code Obj_TitleCardWait} counter reset, either at the
     * native child-movement gate ({@code NATIVE_WAIT_GATE}) or after a fixed
     * number of dispatches. Counter ownership persists until the reset.
     */
    public void requestLevelGamestateResetAfterCreateDispatches(int dispatches) {
        if (inLevelMode) {
            resetLevelGamestateOnInLevelDisplay = true;
            heldLevelCounterDispatchOwned = true;
            retainedResultsHeldLevelCounterOwned = true;
            resetLevelGamestateCountdown =
                    dispatches == com.openggf.game.TitleCardResetGates.NATIVE_WAIT_GATE
                            ? dispatches : Math.max(1, dispatches);
        }
    }

    @Override
    public void requestInLevelPlayerControlLock() {
        if (inLevelMode) {
            inLevelPlayerControlLockOwned = true;
        }
    }

    /**
     * Models the owner {@code Level:} installs when the presentation is omitted.
     *
     * <p>{@code Obj_TitleCardInit} (docs/skdisasm/sonic3k.asm:62161-62204)
     * queues four archives — RedAct {@code $500}, Zone {@code $510}, act number
     * {@code $53D} and the zone graphic {@code $54D} — on its first dispatch,
     * before anything is drawn. {@code Level:} installs the owner at 7735 and
     * enters the locked loop regardless of what the host displays, so those
     * {@code Queue_Kos_Module} calls belong to the object's creation rather
     * than to its presentation — the same reason
     * {@link #onTitleCardPresentationSkipped} already keeps the owner's later
     * {@code Obj_TitleCardWait2} {@code LoadEnemyArt} handoff.
     *
     * <p>The caller reaches this only for a load that owns the destination's
     * fresh runtime art, which is the same ownership the level's own
     * {@code LoadLevelLoadBlock} art already carries. Nothing here establishes
     * an overlay: no element is created and no state machine is started.
     */
    @Override
    public void beginOmittedFreshLevelOwner(int zoneIndex, int actIndex) {
        if (!GameServices.rom().isRomAvailable()) {
            return;
        }
        int actArtAddr = Sonic3kTitleCardMappings.actNumberArt(zoneIndex, actIndex);
        int artIndex = Sonic3kTitleCardMappings.zoneArtIndex(zoneIndex, actIndex);
        try {
            Rom rom = GameServices.rom().getRom();
            S3kKosModuleQueue queue =
                    S3kRuntimeArtCoordinator.current().moduleQueue();
            omittedOwnerHandles.clear();
            omittedOwnerHandles.add(queue.queue(rom,
                    Sonic3kConstants.ART_KOSM_TITLE_CARD_RED_ACT_ADDR,
                    VRAM_BASE));
            omittedOwnerHandles.add(queue.queue(rom,
                    Sonic3kConstants.ART_KOSM_TITLE_CARD_S3K_ZONE_ADDR,
                    Sonic3kConstants.VRAM_TITLE_CARD_ZONE_TEXT));
            omittedOwnerHandles.add(queue.queue(rom, actArtAddr,
                    Sonic3kConstants.VRAM_TITLE_CARD_ACT_NUM));
            if (artIndex >= 0
                    && artIndex < Sonic3kConstants.TITLE_CARD_ZONE_ART_ADDRS.length) {
                omittedOwnerHandles.add(queue.queue(rom,
                        Sonic3kConstants.TITLE_CARD_ZONE_ART_ADDRS[artIndex],
                        Sonic3kConstants.VRAM_TITLE_CARD_ZONE_ART));
            }
            omittedOwnerQueue = queue;
            omittedFreshLevelOwnerActive = true;
        } catch (Exception e) {
            throw new IllegalStateException(
                    "Unable to queue omitted S3K title-card owner art", e);
        }
    }

    @Override
    public boolean ownsOmittedFreshLevelPresentation() {
        return omittedFreshLevelOwnerActive;
    }

    /**
     * One dispatch of the omitted owner: the locked loop's iteration retires
     * whatever the module queue has made ready, which is what
     * {@code Obj_TitleCardCreate}'s {@code tst.b (Kos_modules_left).w} gate
     * (docs/skdisasm/sonic3k.asm:62209-62211) waits on before the owner
     * advances. Renders nothing.
     */
    @Override
    public void updateOmittedFreshLevelOwner() {
        if (!omittedFreshLevelOwnerActive) {
            return;
        }
        for (HardwareWorkHandle handle : omittedOwnerHandles) {
            if (!omittedOwnerQueue.isReady(handle)) {
                return;
            }
        }
        try {
            for (HardwareWorkHandle handle : omittedOwnerHandles) {
                omittedOwnerQueue.claim(handle);
            }
        } catch (Exception e) {
            throw new IllegalStateException(
                    "Unable to claim omitted S3K title-card owner art", e);
        }
        omittedOwnerHandles.clear();
        omittedOwnerQueue = null;
        omittedFreshLevelOwnerActive = false;
        // Retiring here is this engine's form of Kos_modules_left reaching
        // zero, which is the gate Obj_TitleCardCreate holds on
        // (docs/skdisasm/sonic3k.asm:62209-62211). Once it clears the ROM
        // builds the card's pieces (:62252), Obj_TitleCardWait clears
        // objoff_48 (:62284), loc_62CC exits and Level: runs
        // LoadLevelLoadBlock (:7793) -- so the destination's terrain art is
        // queued a few dispatches later, still inside the transition window.
        // Publishing it from the destination's own frames instead put it past
        // the segment seam, where the parents could never meet the completions
        // recorded against the window and stayed pending for the rest of the
        // run, blocking every later module behind them.
        //
        // The Level title wait owns Nemesis readiness separately. Omitted
        // presentation completes that work before ordinary event loads.
        publishFreshLevelRuntimeArtHandoffIfNeeded();
    }

    @Override
    public boolean advancesOnHeldLevelCounter() {
        return inLevelMode && heldLevelCounterDispatchOwned && isOverlayActive();
    }

    @Override
    public boolean ownsHeldLevelCounter() {
        return inLevelMode && heldLevelCounterDispatchOwned;
    }

    @Override
    public boolean ownsRetainedResultsHeldLevelCounter() {
        return inLevelMode && retainedResultsHeldLevelCounterOwned;
    }

    @Override
    public boolean ownsInLevelPlayerControlLock() {
        return inLevelPlayerControlLockOwned;
    }

    @Override
    public boolean shouldLockPlayerControlForInLevelOverlay() {
        return inLevelPlayerControlLockOwned && inLevelMode;
    }

    @Override
    public void releaseInLevelPlayerControlLockOwnership() {
        inLevelPlayerControlLockOwned = false;
    }

    public void requestPreloadedActCameraReleaseOnComplete() {
        requestPreloadedActCameraReleaseOnComplete(PRELOADED_ACT_CAMERA_RELEASE_DISPATCHES);
    }

    public void requestPreloadedActCameraReleaseOnComplete(int dispatches) {
        if (inLevelMode) {
            releasePreloadedActCameraOnComplete = true;
            // A results SST that mutates into Obj_TitleCard retains the parent
            // Wait2/child retirement entries which the slotless overlay folds
            // away. Keep Scroll_lock through those remaining dispatches.
            inLevelExitDelayFrames += Math.max(0, dispatches);
        }
    }

    @Override
    public void requestInLevelExitAdditionalDispatches(int dispatches) {
        requestInLevelExitAdditionalDispatches(dispatches, 0);
    }

    @Override
    public void requestInLevelExitAdditionalDispatches(
            int dispatches, int phaseOneDispatchOverlap) {
        if (inLevelMode) {
            int modulePhase = GameServices.level().getObjectManager().getVblaCounter() & 3;
            int overlap = modulePhase == 1 ? Math.max(0, phaseOneDispatchOverlap) : 0;
            inLevelExitDelayFrames += Math.max(0, dispatches - overlap);
        }
    }

    /**
     * Marks this in-level card as a visual child presentation only. The native
     * SST owner remains responsible for Obj_TitleCardWait/Wait2 gameplay writes.
     */
    public void useExternalInLevelGameplayOwner() {
        if (inLevelMode) {
            inLevelGameplayOwnedExternally = true;
            resetLevelGamestateOnInLevelDisplay = false;
            resetLevelGamestateCountdown = 0;
        }
    }

    /** Actual in-level SST children own movement and retirement; this owner presents their words. */
    public void useNativeInLevelSstChildren() {
        useExternalInLevelGameplayOwner();
        Arrays.fill(elemExited,true); // Unallocated/partial-prefix elements are not rendered.
    }

    /** Obj_TitleCardCreate claims prepared title art without advancing a visual child. */
    public boolean prepareNativeInLevelTitleArt() {
        return !artLoading || finishQueuedArtIfReady();
    }

    /** ObjArray_TtlCard order differs from the renderer's banner-first order. */
    public void publishNativeInLevelTitleElement(int tableIndex,int x,int y,boolean retired) {
        int index=tableIndex==3 ? ELEM_BANNER : tableIndex+1;
        elemX[index]=(short)x-128;
        elemY[index]=(short)y-128;
        elemExited[index]=retired;
    }

    public void publishNativeInLevelTitleHold(int remainingWait) {
        state=Sonic3kTitleCardState.DISPLAY;
        stateTimer=90-remainingWait;
    }

    public void publishNativeInLevelTitleExit(int stagger) {
        state=Sonic3kTitleCardState.EXIT;
        phaseCounter=stagger;
    }

    /** The retained SST consumes the preceding children's movement latch. */
    public boolean isExternalInLevelWaitReady() {
        // Last movement enters DISPLAY with timer zero. The next parent clears
        // $34 and returns; its children publish one stationary dispatch. Only
        // the following parent sees the cleared latch (Obj_TitleCardWait).
        return inLevelMode && !artLoading
                && state == Sonic3kTitleCardState.DISPLAY && stateTimer >= 1;
    }

    /** Advances higher-slot visual children after their real parent dispatch. */
    public void updateExternalInLevelChildren() {
        updateExternalInLevelChildrenWithPlc(null);
    }

    void updateExternalInLevelChildrenWithPlc(com.openggf.game.sonic3k.Sonic3kLevelTitlePlcService plc) {
        if (!inLevelGameplayOwnedExternally) {
            throw new IllegalStateException("Title children have no retained gameplay owner");
        }
        updateOwnedChildren(plc);
    }

    /** Obj_TitleCardWait2 publishes $32 only after its own wait reaches zero. */
    public void startExternalInLevelChildExit() {
        if (state == Sonic3kTitleCardState.DISPLAY) {
            state = Sonic3kTitleCardState.EXIT;
            phaseCounter = 0;
        }
    }

    public boolean areExternalInLevelChildrenRetired() {
        if (state != Sonic3kTitleCardState.EXIT) return false;
        for (int i = 0; i < ELEMENT_COUNT; i++) {
            if (!actNumberVisible && i == ELEM_ACT_NUM) continue;
            if (!elemExited[i]) return false;
        }
        return true;
    }

    /** loc_2D86E: the parent observes $30 == 0 and publishes LoadEnemyArt. */
    public void completeExternalInLevelTitle() {
        if (!areExternalInLevelChildrenRetired()) {
            throw new IllegalStateException("Title children have not retired");
        }
        consumeRuntimeArtAdmissionIfNeeded();
        state = Sonic3kTitleCardState.COMPLETE;
        publishFreshLevelRuntimeArtHandoffIfNeeded();
    }

    /**
     * Initializes for bonus stage mode — shows "BONUS STAGE" text.
     * Uses 2 horizontal elements (frames 19/20) instead of the normal 4-element layout.
     * Both elements have exit priority 1 (exit simultaneously).
     *
     * <p>ROM reference: ObjArray_TtlCardBonus (sonic3k.asm line 62527). A bonus
     * stage is entered through the same {@code Level:} routine as any zone, so
     * this owner takes the same loc_62CC gates and loc_64DC hold.
     */
    @Override
    public void initializeBonus() {
        // Obj_TitleCardInit queues the archives again on every Level: entry.
        artLoaded = false;
        publishedCard = null;
        preparedCard = null;
        this.bonusMode = true;
        this.inLevelMode = false;
        // loc_60DE clears the old SST before loc_62B6 installs a new title
        // owner (sonic3k.asm:7649-7652,7762-7767); no prior in-level owner dispatches it.
        this.inLevelGameplayOwnedExternally = false;
        this.freshLevelTransitionMode = false;
        freshLevelChildMovementObserved = false;
        freshLevelTitleReady = false;
        freshLevelTerrainStarted = false;
        freshLevelTerrainDrained = false;
        this.freshLevelTitleOwnerReplacedAtAssembly = false;
        this.displayHoldFrames = DISPLAY_HOLD_FRAMES;
        this.state = Sonic3kTitleCardState.SLIDE_IN;
        this.stateTimer = 0;
        this.phaseCounter = 0;
        this.exitChildrenGone = false;

        // Set up 2 bonus elements — reuse the first 2 slots of the 4-element arrays
        elemFrame[0] = Sonic3kTitleCardMappings.FRAME_BONUS;
        elemFrame[1] = Sonic3kTitleCardMappings.FRAME_STAGE;

        for (int i = 0; i < BONUS_ELEMENT_COUNT; i++) {
            elemX[i] = BONUS_START_X[i];
            elemY[i] = BONUS_Y;
            elemAtTarget[i] = false;
            elemExiting[i] = false;
            elemOutsideViewport[i] = false;
            elemExited[i] = false;
        }

        // Load bonus art (no zone/act needed — bonus art is always the same)
        if (!artLoaded || lastLoadedZone != -2) {
            loadBonusArt();
        }

        artCached = false;
        // The bonus card has no zone/act of its own; the loaded bonus zone's
        // LevelLoadBlock PLC fills the Nemesis queue loc_62CC waits on.
        var level = GameServices.level();
        enterLevelRoutineTitleLoop(level.getCurrentZone(), level.getCurrentAct());
        LOG.info("S3K bonus title card initialized");
    }

    private void initInternal(
            int zoneIndex, int actIndex, boolean inLevel, int displayHoldFrames) {
        // A new title owns a new sprite-table generation. Never redraw or
        // republish the preceding card across the level-load boundary.
        publishedCard = null;
        preparedCard = null;
        this.currentZone = zoneIndex;
        this.currentAct = actIndex;
        this.bonusMode = false;
        this.inLevelMode = inLevel;
        this.displayHoldFrames = displayHoldFrames;
        this.resetLevelGamestateOnInLevelDisplay = false;
        this.resetLevelGamestateCountdown = 0;
        this.heldLevelCounterDispatchOwned = false;
        this.retainedResultsHeldLevelCounterOwned = false;
        this.inLevelPlayerControlLockOwned = false;
        this.inLevelGameplayOwnedExternally = false;
        this.inLevelExitDelayFrames = 0;
        this.retainedControlPollFollowsTitleCompletion = false;
        this.inLevelArtAdmissionPollObserved = false;
        this.releasePreloadedActCameraOnComplete = false;
        this.preloadedActCompletionPrepared = false;
        this.runtimeArtAdmissionConsumed = false;
        this.freshLevelTransitionMode = false;
        freshLevelChildMovementObserved = false;
        freshLevelTitleReady = false;
        freshLevelTerrainStarted = false;
        freshLevelTerrainDrained = false;
        this.freshLevelTitleOwnerReplacedAtAssembly = false;
        this.state = Sonic3kTitleCardState.SLIDE_IN;
        this.stateTimer = 0;
        this.phaseCounter = 0;
        this.exitChildrenGone = false;
        RuntimeArtAdmissionLease admissionLease = GameServices.module()
                .getObjectArtProvider()
                .bindPendingRuntimeArtAdmission(
                        RuntimeArtAdmissionOwnerKind.TITLE_OWNER);
        this.runtimeArtAdmissionLeaseId = admissionLease.id();

        ownCard.begin();
        OwnTitleCard own = ownCard.of(zoneIndex, actIndex);

        // Load art if needed. Another creator's act can have the same zone and act but another number.
        if (own != null || !artLoaded || lastLoadedZone != zoneIndex || lastLoadedAct != actIndex) {
            loadAllArt(zoneIndex, actIndex);
        }

        // Set up elements
        actNumberVisible = own != null ? own.number() > 0
                : !Sonic3kTitleCardMappings.isSingleActZone(zoneIndex, actIndex);
        int zoneFrame = Sonic3kTitleCardMappings.getZoneFrame(zoneIndex, actIndex);

        elemFrame[ELEM_BANNER] = Sonic3kTitleCardMappings.FRAME_BANNER;
        elemFrame[ELEM_ZONE_NAME] = zoneFrame;
        elemFrame[ELEM_ZONE_TEXT] = Sonic3kTitleCardMappings.FRAME_ZONE;
        elemFrame[ELEM_ACT_NUM] = Sonic3kTitleCardMappings.FRAME_ACT;

        for (int i = 0; i < ELEMENT_COUNT; i++) {
            elemX[i] = START_X[i];
            elemY[i] = START_Y[i];
            elemAtTarget[i] = false;
            elemExiting[i] = false;
            elemOutsideViewport[i] = false;
            elemExited[i] = false;
        }

        artCached = false;
        LOG.info("S3K title card initialized: zone=" + zoneIndex + " act=" + actIndex
                + " inLevel=" + inLevel);
    }

    @Override
    public void update() {
        updateWithPlc(null);
    }

    @Override
    public void updateInWorld(com.openggf.game.session.WorldSession world) {
        updateWithPlc(world == null ? null : com.openggf.game.session.WorldPlcLifecycleAccess.require(
                world, com.openggf.game.sonic3k.Sonic3kLevelTitlePlcService.class));
    }

    void updateWithPlc(com.openggf.game.sonic3k.Sonic3kLevelTitlePlcService plc) {
        // The overlay remains renderable, but its real retained SST owns the
        // only child dispatch. An earlier generic overlay tick must not run it.
        if (!inLevelGameplayOwnedExternally) updateOwnedChildren(plc);
    }

    /**
     * Whether the hold is the one {@code Level/loc_64DC} armed for LevelLoop
     * (sonic3k.asm:7906-7910): {@code Pal_FillBlack} over
     * {@code Palette_fade_info = $202F}, then {@code Palette_fade_timer} and
     * this owner's {@code $2E} both set to {@code $16}. Every Level-routine
     * owner, the bonus card included, receives that hold at its handoff; an
     * in-level card never passes through the Level routine. The lines 1-3 fade
     * itself belongs to that routine ({@code Sonic3kLevelAnimationManager}'s
     * {@code Animate_Palette}).
     */
    private boolean levelLoopHoldArmed() {
        return displayHoldFrames == FRESH_LEVEL_TRANSITION_HOLD_FRAMES && !inLevelMode;
    }

    private void updateOwnedChildren(com.openggf.game.sonic3k.Sonic3kLevelTitlePlcService plc) {
        if (freshLevelTransitionMode && freshLevelTerrainStarted) {
            // LoadLevelLoadBlock/loc_7870 services the queues but does not call
            // Process_Sprites. The carried title owner resumes in LevelLoop.
            return;
        }
        if (freshLevelTransitionMode && state == Sonic3kTitleCardState.COMPLETE
                && !freshLevelTitleReady) {
            // A deleted-at-init owner: this loc_62CC Process_Sprites pass ran
            // Obj_TitleCardInit's Delete_Current_Sprite, clearing objoff_48.
            freshLevelTitleReady = true;
        }
        if (freshLevelTransitionMode && state == Sonic3kTitleCardState.DISPLAY
                && !freshLevelTitleReady) {
            // Obj_TitleCardWait first clears $34 from the preceding child
            // movement pass; only its following idle poll clears $48.
            if (freshLevelChildMovementObserved) {
                freshLevelChildMovementObserved = false;
            } else {
                freshLevelTitleReady = true;
            }
        }
        if (artLoading) {
            if (!finishQueuedArtIfReady()) {
                if (retainedResultsHeldLevelCounterOwned
                        && resetLevelGamestateOnInLevelDisplay
                        && resetLevelGamestateCountdown > 0
                        && --resetLevelGamestateCountdown == 0) {
                    consumeLevelGamestateResetRequest();
                }
                return;
            }
            // A Level-routine owner publishes at LoadLevelLoadBlock (terrain
            // start below); once released, any armed level is a later load's.
            if (inLevelMode) {
                publishFreshLevelRuntimeArtHandoffIfNeeded();
            }
        } else if (artLoaded) {
            // A repeated same-zone in-level card reuses the already-ready title
            // sheet. Publish at the same readiness boundary as the queued-art path
            // instead of waiting for EXIT, where another load could replace
            // the armed level identity.
            if (inLevelMode) {
                publishFreshLevelRuntimeArtHandoffIfNeeded();
            }
        }
        if (resetLevelGamestateOnInLevelDisplay && resetLevelGamestateCountdown > 0
                && --resetLevelGamestateCountdown == 0) {
            consumeLevelGamestateResetRequest();
        }
        if (resetLevelGamestateOnInLevelDisplay
                && resetLevelGamestateCountdown == com.openggf.game.TitleCardResetGates.NATIVE_WAIT_GATE
                && isExternalInLevelWaitReady()) {
            // Obj_TitleCardWait clears Timer/Ring_count on the pass after the children
            // stop publishing movement (sonic3k.asm:62260-62275).
            resetLevelGamestateCountdown = 0;
            consumeLevelGamestateResetRequest();
            // loc_2D810 clears global Timer/Ring_count, not the owner's $2E.
            // Only non-retained owners start Wait2's hold from this gate.
            if (!retainedResultsHeldLevelCounterOwned) {
                stateTimer = 0;
            }
        }
        switch (state) {
            case SLIDE_IN -> updateSlideIn();
            case DISPLAY -> updateDisplay();
            case EXIT -> updateExit();
            case COMPLETE -> {}
        }
        if (freshLevelTransitionMode && freshLevelTitleReady && !freshLevelTerrainStarted) {
            if (plc == null) throw new IllegalStateException("Fresh S3K title polling requires an explicit world PLC owner");
            if (!plc.isBusy()) {
                // loc_62CC's two gates have opened. LoadLevelLoadBlock owns
                // these terrain parents; Wait2/LoadEnemyArt remains separate.
                // The resumable Level owner continues after this scan's real
                // module/direct queue tail, where loc_62CC tests its gates.
                if (!com.openggf.level.NativeLevelLoadAccess.isPending(GameServices.level()))
                    beginNativeFreshTerrain();
            }
        }
    }

    /** The production continuation observes the existing loc_62CC gates only. */
    public boolean nativeFreshTitleWaitComplete() {
        if (!freshLevelTransitionMode) return false;
        var world = GameServices.level().getWorldSession();
        var plc = com.openggf.game.session.WorldPlcLifecycleAccess.require(
                world, com.openggf.game.sonic3k.Sonic3kLevelTitlePlcService.class);
        return freshLevelTitleReady && !plc.isBusy();
    }

    /** Called after the continuation's real camera/deformation prefix. */
    public void beginNativeFreshTerrain() {
        freshLevelTerrainStarted = true;
        publishFreshLevelRuntimeArtHandoffIfNeeded();
    }

    /** The real loc_62CC tail already ran; the next POST_OBJECTS may start the first child. */
    public void beginNativeFreshTerrainAfterQueueTail() {
        freshLevelTerrainStarted = true;
        publishFreshLevelRuntimeArtHandoffIfNeeded(false);
    }

    /** loc_7870 (sonic3k.asm:9772-9780) has returned to the native load. */
    public void finishNativeFreshTerrainWait() {
        if (!freshLevelTerrainStarted) throw new IllegalStateException("Terrain wait has not started");
        freshLevelTerrainDrained = true;
    }

    @Override
    public boolean shouldReleaseControl() {
        if (inLevelMode) {
            return true;  // Player already has control during in-level mode
        }
        return state == Sonic3kTitleCardState.EXIT
                || state == Sonic3kTitleCardState.COMPLETE;
    }

    @Override
    public boolean installsImmediateFreshLevelPalette() {
        // Both outgoing colours join loc_6000. The ending also installs
        // line 0 at loc_61DA, then services Nemesis at loc_62CC even though
        // its title object deletes itself (sonic3k.asm:7561-7568,7698-7701,7769-7781).
        return true;
    }

    @Override
    public boolean hasImmediateFreshLevelPalette() {
        // Level/loc_61DA calls LoadPalette_Immediate before loc_62CC.
        // The later level reveal uses Palette_fade_timer at loc_64DC,
        // not a blocking Pal_FadeFromBlack around the title loop.
        return freshLevelTransitionMode;
    }

    @Override
    public boolean shouldPublishFreshLevelTransitionInitialBoundary() {
        return freshLevelTransitionMode ? freshLevelTerrainStarted : shouldReleaseControl();
    }

    @Override
    public boolean releaseScanServicesLoadLoopVBlank() {
        // Only a Level-routine owner waits in LoadLevelLoadBlock's loc_7870
        // loop; its release is observed after that loop's last Wait_VSync.
        return freshLevelTransitionMode && freshLevelTerrainStarted;
    }

    @Override
    public boolean shouldCompleteFreshLevelTransitionBoundary() {
        var loadingManager = GameServices.levelOrNull();
        if (loadingManager != null && com.openggf.level.NativeLevelLoadAccess.isPending(loadingManager)) return false;
        if (!freshLevelTransitionMode) return shouldReleaseControl();
        // The initial Process_Sprites can submit new archives after loc_7870
        // has returned (loc_6468, sonic3k.asm:7880-7887). Those jobs remain
        // pending in LevelLoop and cannot reopen the earlier terrain wait.
        return freshLevelTerrainStarted && (freshLevelTerrainDrained
                || !com.openggf.game.sonic3k.resources.S3kRuntimeArtCoordinator.current()
                        .freshLevelArtWaitsForModuleQueue());
    }

    @Override
    public boolean isOverlayActive() {
        if (inLevelMode) {
            return state != Sonic3kTitleCardState.COMPLETE;
        }
        return state == Sonic3kTitleCardState.EXIT
                || (freshLevelTitleReady && state == Sonic3kTitleCardState.DISPLAY);
    }

    @Override
    public boolean isComplete() {
        return state == Sonic3kTitleCardState.COMPLETE;
    }

    public boolean isInLevelExitPhaseFor(int zoneIndex, int actIndex) {
        return inLevelMode
                && currentZone == zoneIndex
                && currentAct == actIndex
                && state == Sonic3kTitleCardState.EXIT;
    }

    public boolean willSetInLevelEndOfLevelFlagThisUpdate() {
        if (!inLevelMode || inLevelGameplayOwnedExternally || state != Sonic3kTitleCardState.EXIT) {
            return false;
        }
        // Engine ordering: Sonic3kTitleCardManager advances before object
        // updates, while the ROM title-card wait object and end-sign
        // controller run in the same object pass. Once every child consumed
        // its preceding off-screen render flag, predict the parent wait's next
        // dispatch so AIZ's level-size proxy starts on the native frame.
        if (!exitChildrenGone || inLevelExitDelayFrames > 1) {
            return false;
        }
        int count = bonusMode ? BONUS_ELEMENT_COUNT : ELEMENT_COUNT;
        for (int i = 0; i < count; i++) {
            if (!bonusMode && !actNumberVisible && i == ELEM_ACT_NUM) {
                continue;
            }
            if (!elemExited[i]) {
                return false;
            }
        }
        return true;
    }

    /**
     * Reports the in-level title owner's native post-child handoff. The
     * {@code LoadEnemyArt} admission is the first published boundary at which
     * retained AIZ end-sign owners may begin their act-size transition; the
     * later title completion still owns {@code End_of_level_flag}.
     */
    public boolean hasPublishedInLevelRuntimeArtAdmission() {
        return inLevelMode
                && state == Sonic3kTitleCardState.EXIT
                && runtimeArtAdmissionConsumed;
    }

    public int getExitPhaseCounter() {
        return phaseCounter;
    }

    /**
     * S3K ROM: the pre-level title card completes its blocking setup work before
     * normal gameplay begins, so the player does not keep advancing physics during
     * the locked title-card phase. This matters for airborne starts like HCZ1 and
     * LRZ1, where Sonic must remain frozen until the title card releases control.
     */
    @Override
    public boolean shouldRunPlayerPhysics() {
        return false;
    }

    @Override
    public boolean shouldRunLevelObjectsDuringLockedPhase() {
        return false;
    }

    @Override
    public boolean shouldAdvanceVblankClockDuringLockedPhase() {
        return true;
    }

    /**
     * Whether {@link #draw} paints the opaque black field behind the card:
     * native lines 1-3 stay black through the locked title loop. Once loc_64DC
     * hands the hold to LevelLoop those lines fade in through the level's
     * {@code Animate_Palette} instead, and line 0 (players, HUD) shows at full
     * colour behind the card, so the field would hide what the ROM displays.
     */
    public boolean drawsOpaqueLevelBackdrop() {
        return !inLevelMode && !levelLoopHoldArmed()
                && (state == Sonic3kTitleCardState.SLIDE_IN || state == Sonic3kTitleCardState.DISPLAY);
    }

    /**
     * {@code Render_Sprites} emits {@code Render_HUD} (and the rings) ahead of
     * every object priority bucket once {@code Level_started_flag} is set
     * (sonic3k.asm:36366-36369), and earlier sprite-table entries are drawn in
     * front, so the HUD covers the card's pieces while it holds over the running
     * level. The native Knuckles HPZ entry (campaign-visual {@code hpz-entry}
     * seq131-152) shows the score, time and ring digits over the red banner.
     * While the card paints the locked loop's black field the level has not
     * started and the card covers the screen.
     */
    @Override
    public boolean drawsBeneathLevelHud() {
        return isOverlayActive() && !drawsOpaqueLevelBackdrop();
    }

    @Override
    public void draw() {
        ensureArtCached();

        GraphicsManager gm = GameServices.graphics();
        if (gm == null) return;

        PublishedCard shown = publishedCard != null ? publishedCard
                : new PublishedCard(elemX, elemY, elemFrame, elemExited,
                        drawsOpaqueLevelBackdrop(), bonusMode, actNumberVisible);

        // Black background during the locked SLIDE_IN/DISPLAY (not in-level mode).
        // The bonus card is the same Obj_TitleCard: its stage fades in through the
        // level's Animate_Palette once LevelLoop runs, not through the card.
        if (shown.opaqueBackdrop()) {
            // Span the full viewport so no level bleeds through on wider screens.
            // viewportWidth()==SCREEN_WIDTH at native 320 — byte-identical.
            int vw = viewportWidth();
            gm.registerCommand(new GLCommand(
                    GLCommand.CommandType.RECTI, -1,
                    0.0f, 0.0f, 0.0f,
                    0, 0, vw, SCREEN_HEIGHT
            ));
        }

        OwnTitleCard own = shown.bonusMode() ? null : ownCard.of(currentZone, currentAct);
        if (own != null) {
            own.cache(gm, OWN_PATTERN_BASE);
        }

        gm.beginPatternBatch();

        if (shown.bonusMode()) {
            renderElement(gm, shown, BONUS_ELEM_BONUS);
            renderElement(gm, shown, BONUS_ELEM_STAGE);
        } else {
            renderElement(gm, shown, ELEM_BANNER);
            renderElement(gm, shown, ELEM_ZONE_NAME);
            renderElement(gm, shown, ELEM_ZONE_TEXT);
            if (shown.actNumberVisible()) {
                renderElement(gm, shown, ELEM_ACT_NUM);
            }
        }

        gm.flushPatternBatch();
    }

    @Override
    public void reset() {
        ownCard.reset();
        state = Sonic3kTitleCardState.COMPLETE;
        stateTimer = 0;
        phaseCounter = 0;
        exitChildrenGone = false;
        inLevelMode = false;
        inLevelGameplayOwnedExternally = false;
        displayHoldFrames = DISPLAY_HOLD_FRAMES;
        resetLevelGamestateOnInLevelDisplay = false;
        resetLevelGamestateCountdown = 0;
        heldLevelCounterDispatchOwned = false;
        retainedResultsHeldLevelCounterOwned = false;
        inLevelExitDelayFrames = 0;
        retainedControlPollFollowsTitleCompletion = false;
        inLevelArtAdmissionPollObserved = false;
        releasePreloadedActCameraOnComplete = false;
        preloadedActCompletionPrepared = false;
        inLevelPlayerControlLockOwned = false;
        bonusMode = false;
        currentZone = 0;
        currentAct = 0;
        actNumberVisible = false;
        artLoaded = false;
        artCached = false;
        omittedFreshLevelOwnerActive = false;
        lastLoadedZone = -1;
        lastLoadedAct = -1;
        combinedPatterns = null;
        sharedCombinedPatternsSnapshot = null;
        lastSnapshot = null;
        artQueue = null;
        artHandles.clear();
        artDestinations.clear();
        artLoading = false;
        runtimeArtAdmissionLeaseId = -1;
        runtimeArtAdmissionConsumed = false;
        freshLevelRuntimeArtHandoffLevelIndex = -1;
        freshLevelTransitionMode = false;
        freshLevelChildMovementObserved = false;
        freshLevelTitleReady = false;
        freshLevelTerrainStarted = false;
        freshLevelTerrainDrained = false;
        freshLevelTitleOwnerReplacedAtAssembly = false;
        Arrays.fill(elemX, 0);
        Arrays.fill(elemY, 0);
        Arrays.fill(elemFrame, 0);
        Arrays.fill(elemAtTarget, false);
        Arrays.fill(elemExiting, false);
        Arrays.fill(elemOutsideViewport, false);
        Arrays.fill(elemExited, false);
        publishedCard = null;
        preparedCard = null;
    }

    @Override
    public int getCurrentZone() {
        return currentZone;
    }

    @Override
    public int getCurrentAct() {
        return currentAct;
    }

    // ---- State machine ----

    private void updateSlideIn() {
        int count = bonusMode ? BONUS_ELEMENT_COUNT : ELEMENT_COUNT;
        boolean allAtTarget = true;
        for (int i = 0; i < count; i++) {
            if (!bonusMode && !actNumberVisible && i == ELEM_ACT_NUM) continue;
            if (!elemAtTarget[i]) {
                slideElement(i, true);
                if (!elemAtTarget[i]) allAtTarget = false;
            }
        }
        if (allAtTarget) {
            state = Sonic3kTitleCardState.DISPLAY;
            stateTimer = 0;
            if (freshLevelTransitionMode) freshLevelChildMovementObserved = true;
            LOG.fine("S3K title card: DISPLAY");
        }
    }

    private void consumeLevelGamestateResetRequest() {
        if (!resetLevelGamestateOnInLevelDisplay) {
            return;
        }
        resetLevelGamestateOnInLevelDisplay = false;
        var levelManager = GameServices.levelOrNull();
        if (levelManager != null) {
            levelManager.resetLevelGamestate(GameServices.module().createLevelState());
        }
        // Obj_TitleCardWait resets both native air_left bytes with rings and
        // timers. Apply the same semantic reset to every configured engine
        // participant; the fixed countdown owners survive in-place reloads.
        var sprites = GameServices.spritesOrNull();
        if (sprites != null) {
            var main = sprites.getMainPlayable();
            if (main != null && main.getDrowningController() != null) {
                main.getDrowningController().resetAirTimerFromFixedCountdownDeath();
            }
            for (var sidekick : sprites.getSidekicks()) {
                if (sidekick.getDrowningController() != null) {
                    sidekick.getDrowningController().resetAirTimerFromFixedCountdownDeath();
                }
            }
        }
        int musicId = GameServices.module().getZoneRegistry().getMusicId(currentZone, currentAct);
        if (musicId >= 0) {
            GameServices.audio().playMusic(musicId);
        }
    }

    private void updateDisplay() {
        stateTimer++;
        if (!inLevelGameplayOwnedExternally && stateTimer >= displayHoldFrames) {
            state = Sonic3kTitleCardState.EXIT;
            phaseCounter = 0;
            LOG.fine("S3K title card: EXIT");
        }
    }

    private void updateExit() {
        phaseCounter++;
        int count = bonusMode ? BONUS_ELEMENT_COUNT : ELEMENT_COUNT;
        int[] priorities = bonusMode ? BONUS_EXIT_PRIORITY : EXIT_PRIORITY;

        boolean allExited = true;
        for (int i = 0; i < count; i++) {
            if (!bonusMode && !actNumberVisible && i == ELEM_ACT_NUM) continue;
            if (elemExited[i]) continue;

            // Obj_TitleCardElement consumes render bit 7 from the preceding
            // Render_Sprites pass. Keep the child alive for that one stale
            // render-flag tick after it first moves wholly off-screen.
            allExited = false;
            if (elemOutsideViewport[i]) {
                elemExited[i] = true;
                continue;
            }

            // Start exiting when phase counter reaches element's priority
            if (phaseCounter >= priorities[i]) {
                elemExiting[i] = true;
            }

            if (elemExiting[i]) {
                slideElement(i, false);
                elemOutsideViewport[i] = isOutsideNativeViewport(i);
            }
        }

        if (allExited) {
            if (inLevelGameplayOwnedExternally) return;
            // Obj_TitleCardWait2 (sonic3k.asm:62289-62302) spins only while
            // $30(a0) -- the count of card children still on screen -- is
            // non-zero. Each child clears itself out of that count from a
            // higher SST slot (Obj_TitleCardCreate uses AllocateObjectAfterCurrent,
            // sonic3k.asm:62212; Obj_TitleCardRedBanner decrements $30(a1) at
            // :62351), so the owner cannot see the drained counter until its
            // following dispatch. On that dispatch loc_2D86E (:62303-62342)
            // falls straight through to LoadEnemyArt and
            // Delete_Current_Sprite with no further wait, so exactly one
            // dispatch separates the last child leaving from retirement --
            // there is no additional post-exit owner delay to model.
            if (!exitChildrenGone) {
                exitChildrenGone = true;
                return;
            }
            if (inLevelMode && inLevelExitDelayFrames > 0) {
                // The first owner poll observes the drained child counter;
                // the following poll reaches LoadEnemyArt. Do not derive this
                // from inLevelExitDelayFrames: a retained preloaded-act title
                // can keep its camera-release tail alive for longer than the
                // native title-owner handoff.
                if (inLevelArtAdmissionPollObserved) {
                    consumeRuntimeArtAdmissionIfNeeded();
                } else {
                    inLevelArtAdmissionPollObserved = true;
                }
                inLevelExitDelayFrames--;
                if (inLevelExitDelayFrames == 0
                        && releasePreloadedActCameraOnComplete
                        && !preloadedActCompletionPrepared) {
                    // The retained EndSignControl slot runs one object pass
                    // before Obj_TitleCard publishes its completion flag. It
                    // installs Change_Act2Sizes workers while Scroll_lock is
                    // still held for this frame.
                    preloadedActCompletionPrepared = true;
                    S3kTransitionWriteSupport.preparePreloadedActTitleCardCompletion(
                            GameServices.module().getLevelEventProvider());
                }
                return;
            }
            // Title KosM payload readiness only makes the card renderable.
            // Obj_TitleCardWait2 reaches LoadEnemyArt after the title owner has
            // observed every child retire, which is this sole EXIT -> COMPLETE
            // transition.
            if (!freshLevelTransitionMode) {
                consumeRuntimeArtAdmissionIfNeeded();
            }
            state = Sonic3kTitleCardState.COMPLETE;
            if (inLevelMode) {
                publishFreshLevelRuntimeArtHandoffIfNeeded();
            }
            if (inLevelMode && !inLevelGameplayOwnedExternally) {
                // ROM Obj_TitleCardWait2 sets End_of_level_flag only after the
                // in-level title-card timer has elapsed and its child objects
                // have disappeared (sonic3k.asm:62284-62319).
                GameServices.gameState().setEndOfLevelFlag(true);
                releasePreloadedActCamera();
            }
            LOG.fine("S3K title card: COMPLETE");
        }
    }

    /** Called only by the surviving fresh owner at its native SST dispatch. */
    public void retireFreshTitleCardSstOwner(boolean ownsRuntimeArtAdmission) {
        // Omitted presentation can hold a teardown lease of its own on
        // a declared native start. Let the real object retire it during
        // its turn so later slots can run this pass. A placement-only
        // graph without either lease must leave the visible owner alone.
        if (Sonic3kObjectArtProvider.of(GameServices.module().getObjectArtProvider()) instanceof Sonic3kObjectArtProvider art
                && art.retireSkippedFreshTitleCardSstOwner()) return;
        if (ownsRuntimeArtAdmission) consumeRuntimeArtAdmissionIfNeeded(true);
    }

    private void consumeRuntimeArtAdmissionIfNeeded() {
        consumeRuntimeArtAdmissionIfNeeded(false);
    }

    private void consumeRuntimeArtAdmissionIfNeeded(boolean freshSstDispatch) {
        if (!freshSstDispatch && !inLevelMode && GameServices.level().getObjectManager()!=null
                && GameServices.level().getObjectManager().activeObjectsOfType(
                        com.openggf.game.sonic3k.objects.S3kFreshTitleCardOwnerObjectInstance.class)
                        .stream().anyMatch(owner -> !owner.isDestroyed() && owner.ownsRuntimeArtAdmission())) return;
        if (bonusMode || runtimeArtAdmissionConsumed) {
            return;
        }
        var provider = GameServices.module().getObjectArtProvider();
        if (provider == null || runtimeArtAdmissionLeaseId < 0) {
            throw new IllegalStateException(
                    "title owner is missing its runtime-art admission lease");
        }
        // Native loc_2D86E allocates Hyudoro before LoadEnemyArt. The consumed
        // gate above keeps this publication once per title owner, including rewind.
        publishTitleOwnerRetirement();
        RuntimeArtAdmissionLease lease = provider.rebindRuntimeArtAdmission(
                runtimeArtAdmissionLeaseId,
                RuntimeArtAdmissionOwnerKind.TITLE_OWNER);
        if (inLevelMode && !heldLevelCounterDispatchOwned) {
            provider.onInLevelTitleCardCompleted(lease);
        } else {
            provider.consumeRuntimeArtAdmission(
                    lease, RuntimeArtAdmissionOwnerKind.TITLE_OWNER);
        }
        runtimeArtAdmissionConsumed = true;
        if (inLevelMode
                && releasePreloadedActCameraOnComplete) {
            // The LBZ retained EndSignControl owner reaches Change_Act2Sizes
            // at this publication boundary; other transition providers keep
            // their own completion-owned handoff timing.
            S3kTransitionWriteSupport.preparePreloadedActTitleCardRuntimeArtAdmission(
                    GameServices.module().getLevelEventProvider());
        }
    }

    private void publishTitleOwnerRetirement() {
        // $44(a0) suppresses this allocation for bonus/special title owners.
        if (!bonusMode) {
            var events = GameServices.module().getLevelEventProvider();
            if (events != null) events.onTitleCardOwnerRetired();
        }
    }

    private void publishFreshLevelRuntimeArtHandoffIfNeeded() {
        publishFreshLevelRuntimeArtHandoffIfNeeded(true);
    }

    private void publishFreshLevelRuntimeArtHandoffIfNeeded(boolean insideObjectScan) {
        int levelIndex = freshLevelRuntimeArtHandoffLevelIndex;
        if (levelIndex < 0) {
            return;
        }
        freshLevelRuntimeArtHandoffLevelIndex = -1;
        try {
            // loc_62CC has already called Process_Kos_Module_Queue when
            // its title/Nem gates open. LoadLevelLoadBlock then queues terrain
            // parents; their first direct child belongs to the next loc_7870
            // iteration. Keep that late-producer boundary on fresh loads too.
            if (insideObjectScan && (freshLevelTransitionMode || freshLevelTitleOwnerReplacedAtAssembly)) {
                GameServices.runtimeArtCoordinator()
                        .deferProductionFirstChildForLateProducer();
            }
            GameServices.level().getGame().queueFreshLevelRuntimeArt(levelIndex);
        } catch (java.io.IOException exception) {
            throw new IllegalStateException(
                    "Failed to publish fresh S3K runtime art for level " + levelIndex,
                    exception);
        }
    }

    private void releasePreloadedActCamera() {
        if (!releasePreloadedActCameraOnComplete) {
            return;
        }
        releasePreloadedActCameraOnComplete = false;
        var camera = GameServices.camera();
        // Scroll_lock does not clear H_scroll_frame_offset, so the horizontal
        // history accumulated before the boss remains parked until this release.
        camera.setScrollLocked(false);
    }

    private boolean isOutsideNativeViewport(int idx) {
        if (!bonusMode && IS_VERTICAL[idx]) {
            return elemY[idx] + BANNER_RENDER_HEIGHT < 0;
        }
        int renderWidth = bonusMode ? 0x80 : ELEMENT_RENDER_WIDTH[idx];
        // Elements are authored in native 320-space. Retirement is gameplay timing, so it
        // uses the gameplay screen width (centred the same way), never a wider picture.
        int screen = Math.max(SCREEN_WIDTH, gameplayScreenWidth.getAsInt());
        return elemX[idx] + (screen - SCREEN_WIDTH) / 2 - renderWidth >= screen;
    }

    /** Slides an element toward its target or outward until its render bounds leave the screen. */
    private void slideElement(int idx, boolean slideIn) {
        int speed = slideIn ? SLIDE_SPEED_IN : SLIDE_SPEED_OUT;

        if (bonusMode) {
            // Bonus mode: all elements are horizontal
            if (!slideIn) {
                elemX[idx] += speed;
                return;
            }
            int goalX = BONUS_TARGET_X[idx];
            int dir = Integer.compare(goalX, elemX[idx]);
            if (dir == 0) {
                elemAtTarget[idx] = true;
                return;
            }
            elemX[idx] += dir * speed;
            if ((dir > 0 && elemX[idx] >= goalX) || (dir < 0 && elemX[idx] <= goalX)) {
                elemX[idx] = goalX;
                elemAtTarget[idx] = true;
            }
            return;
        }

        // Normal mode
        if (!slideIn) {
            if (IS_VERTICAL[idx]) {
                elemY[idx] -= speed;
            } else {
                elemX[idx] += speed;
            }
            return;
        }
        int goalX = TARGET_X[idx];
        int goalY = TARGET_Y[idx];

        if (IS_VERTICAL[idx]) {
            int dir = Integer.compare(goalY, elemY[idx]);
            if (dir == 0) {
                elemAtTarget[idx] = true;
                return;
            }
            elemY[idx] += dir * speed;
            if ((dir > 0 && elemY[idx] >= goalY) || (dir < 0 && elemY[idx] <= goalY)) {
                elemY[idx] = goalY;
                elemAtTarget[idx] = true;
            }
        } else {
            int dir = Integer.compare(goalX, elemX[idx]);
            if (dir == 0) {
                elemAtTarget[idx] = true;
                return;
            }
            elemX[idx] += dir * speed;
            if ((dir > 0 && elemX[idx] >= goalX) || (dir < 0 && elemX[idx] <= goalX)) {
                elemX[idx] = goalX;
                elemAtTarget[idx] = true;
            }
        }
    }

    // ---- Art loading ----

    private void loadAllArt(int zoneIndex, int actIndex) {
        sharedCombinedPatternsSnapshot = null;
        try {
            if (!GameServices.rom().isRomAvailable()) {
                LOG.warning("ROM not available for title card art");
                return;
            }
            Rom rom = GameServices.rom().getRom();

            combinedPatterns = new Pattern[VRAM_ARRAY_SIZE];
            Pattern empty = new Pattern();
            Arrays.fill(combinedPatterns, empty);
            beginArtQueue();

            // 1. Load RedAct art → VRAM $500 (index 0)
            queueKosmArt(rom, Sonic3kConstants.ART_KOSM_TITLE_CARD_RED_ACT_ADDR, 0);

            // 2. Load S3KZone text → VRAM $510 (index $10), overwrites part of RedAct
            queueKosmArt(rom, Sonic3kConstants.ART_KOSM_TITLE_CARD_S3K_ZONE_ADDR,
                    Sonic3kConstants.VRAM_TITLE_CARD_ZONE_TEXT - VRAM_BASE);

            // 3. Load act number art → VRAM $53D (index $3D)
            OwnTitleCard own = ownCard.of(zoneIndex, actIndex);
            int actArtAddr = own != null ? Sonic3kTitleCardMappings.actNumberArt(0, own.number() > 1 ? 1 : 0)
                    : Sonic3kTitleCardMappings.actNumberArt(zoneIndex, actIndex);
            queueKosmArt(rom, actArtAddr,
                    Sonic3kConstants.VRAM_TITLE_CARD_ACT_NUM - VRAM_BASE);

            // 4. Load zone-specific art → VRAM $54D (index $4D)
            // Zone 22 (HPZ) maps to art array index 13
            int artIndex = Sonic3kTitleCardMappings.zoneArtIndex(zoneIndex, actIndex);
            if (artIndex >= 0 && artIndex < Sonic3kConstants.TITLE_CARD_ZONE_ART_ADDRS.length) {
                queueKosmArt(rom, Sonic3kConstants.TITLE_CARD_ZONE_ART_ADDRS[artIndex],
                        Sonic3kConstants.VRAM_TITLE_CARD_ZONE_ART - VRAM_BASE);
            }

            artLoading = true;
            artLoaded = false;
            artCached = false;
            lastLoadedZone = zoneIndex;
            lastLoadedAct = actIndex;
            LOG.info("S3K title card art loaded for zone " + zoneIndex);
        } catch (IOException failure) {
            throw new UncheckedIOException("Failed to load S3K title card art for zone " + zoneIndex, failure);
        }
    }

    /**
     * Loads bonus stage title card art.
     * Queues all four native archives: RedAct, S3KZone text, the act number,
     * and ArtKosM_BonusTitleCard at VRAM $54D instead of zone-specific art.
     */
    private void loadBonusArt() {
        sharedCombinedPatternsSnapshot = null;
        try {
            if (!GameServices.rom().isRomAvailable()) {
                LOG.warning("ROM not available for bonus title card art");
                return;
            }
            Rom rom = GameServices.rom().getRom();

            combinedPatterns = new Pattern[VRAM_ARRAY_SIZE];
            Pattern empty = new Pattern();
            Arrays.fill(combinedPatterns, empty);
            beginArtQueue();

            // 1. Load RedAct art -> VRAM $500 (index 0)
            queueKosmArt(rom, Sonic3kConstants.ART_KOSM_TITLE_CARD_RED_ACT_ADDR, 0);

            // 2. Load S3KZone text -> VRAM $510 (index $10)
            queueKosmArt(rom, Sonic3kConstants.ART_KOSM_TITLE_CARD_S3K_ZONE_ADDR,
                    Sonic3kConstants.VRAM_TITLE_CARD_ZONE_TEXT - VRAM_BASE);

            // 3. Obj_TitleCardInit queues the act number even when BONUS/STAGE does not draw it.
            // Native Apparent_act selects Num1 for zero, Num2 otherwise.
            int actArtAddr = (GameServices.level().getApparentAct() == 0)
                    ? Sonic3kConstants.ART_KOSM_TITLE_CARD_NUM1_ADDR
                    : Sonic3kConstants.ART_KOSM_TITLE_CARD_NUM2_ADDR;
            queueKosmArt(rom, actArtAddr,
                    Sonic3kConstants.VRAM_TITLE_CARD_ACT_NUM - VRAM_BASE);

            // 4. Load bonus-specific letter art -> VRAM $54D (index $4D)
            queueKosmArt(rom, Sonic3kConstants.ART_KOSM_BONUS_TITLE_CARD_ADDR,
                    Sonic3kConstants.VRAM_TITLE_CARD_ZONE_ART - VRAM_BASE);

            artLoading = true;
            artLoaded = false;
            artCached = false;
            lastLoadedZone = -2;  // Sentinel for "bonus art loaded"
            lastLoadedAct = -1;
            LOG.info("S3K bonus title card art loaded");
        } catch (IOException failure) {
            throw new UncheckedIOException("Failed to load S3K bonus title card art", failure);
        }
    }

    private void beginArtQueue() {
        artQueue = S3kRuntimeArtCoordinator.current().moduleQueue();
        artHandles.clear();
        artDestinations.clear();
    }

    private void queueKosmArt(Rom rom, int romAddr, int destIndex) throws IOException {
        artHandles.add(artQueue.queue(rom, romAddr, VRAM_BASE + destIndex));
        artDestinations.add(destIndex);
    }

    private boolean finishQueuedArtIfReady() {
        for (HardwareWorkHandle handle : artHandles) {
            if (!artQueue.isReady(handle)) {
                return false;
            }
        }
        for (int job = 0; job < artHandles.size(); job++) {
            placeArt(artQueue.claim(artHandles.get(job)), artDestinations.get(job));
        }
        artHandles.clear();
        artDestinations.clear();
        artLoading = false;
        artLoaded = true;
        artCached = false;
        return true;
    }

    private void placeArt(byte[] decompressed, int destIndex) {
        int tileCount = decompressed.length / Pattern.PATTERN_SIZE_IN_ROM;
        for (int i = 0; i < tileCount; i++) {
            int idx = destIndex + i;
            if (idx >= 0 && idx < combinedPatterns.length) {
                byte[] tileData = Arrays.copyOfRange(decompressed,
                        i * Pattern.PATTERN_SIZE_IN_ROM,
                        (i + 1) * Pattern.PATTERN_SIZE_IN_ROM);
                Pattern pat = new Pattern();
                pat.fromSegaFormat(tileData);
                combinedPatterns[idx] = pat;
                sharedCombinedPatternsSnapshot = null;
            }
        }
    }

    private void ensureArtCached() {
        if (artCached || !artLoaded || combinedPatterns == null) return;

        GraphicsManager gm = GameServices.graphics();
        if (gm == null) return;

        gm.beginPatternAtlasBatch();
        try {
            for (int i = 0; i < combinedPatterns.length; i++) {
                if (combinedPatterns[i] != null) {
                    gm.cachePatternTexture(combinedPatterns[i], PATTERN_BASE + i);
                }
            }
        } finally {
            gm.endPatternAtlasBatch();
        }
        ownCard.reload();
        artCached = true;
    }

    // ---- Rendering ----

    @Override
    public void prepareTitleCardPresentation() {
        preparedCard = new PublishedCard(elemX, elemY, elemFrame, elemExited,
                drawsOpaqueLevelBackdrop(), bonusMode, actNumberVisible);
    }

    @Override
    public void publishTitleCardPresentation() {
        publishedCard = preparedCard;
    }

    private void renderElement(GraphicsManager gm, PublishedCard shown, int elemIdx) {
        if (!artLoaded || combinedPatterns == null) return;
        if (shown.exited()[elemIdx]) return;

        int frameIndex = shown.frame()[elemIdx];
        TitleCardMappings.SpritePiece[] pieces = Sonic3kTitleCardMappings.getFrame(frameIndex);
        // xOffset() centres the 320-wide composition in the viewport.
        // At native 320 xOffset()==0 — byte-identical.
        int centerX = shown.x()[elemIdx] + xOffset();
        int centerY = shown.y()[elemIdx];

        OwnTitleCard own = shown.bonusMode() ? null : ownCard.of(currentZone, currentAct);
        if (own != null && elemIdx == ELEM_ZONE_NAME) {
            own.drawName(gm, OWN_PATTERN_BASE, centerX, centerY);
            return;
        }
        int pieceCount = pieces.length;
        // The stock digits stand in the four columns from 11 pixels left of the element.
        if (own != null && elemIdx == ELEM_ACT_NUM && own.drawNumber(gm, OWN_PATTERN_BASE, centerX + 5, centerY)) {
            pieceCount = 1; // The word ACT comes first in the mapping, before the digit.
        }

        // Render back-to-front: VDP sprites earlier in the mapping have higher
        // priority (appear in front). Drawing in reverse ensures the highest-priority
        // pieces (e.g. game name text on the banner) end up on top of lower-priority
        // pieces (e.g. the red fill blocks).
        for (int i = pieceCount - 1; i >= 0; i--) {
            TitleCardSpriteRenderer.renderSpritePiece(
                    gm, pieces[i], centerX, centerY,
                    VRAM_BASE, PATTERN_BASE, VRAM_ARRAY_SIZE);
        }
    }
}
