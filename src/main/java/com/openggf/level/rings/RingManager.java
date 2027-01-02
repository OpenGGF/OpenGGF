package com.openggf.level.rings;

import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.game.ModApi;
import com.openggf.game.competition.NativeCompetitionRoster;
import com.openggf.audio.AudioManager;
import com.openggf.audio.GameSound;
import com.openggf.game.GameModule;
import com.openggf.game.internal.SpriteTableBuildProfile;
import com.openggf.game.GameServices;
import com.openggf.game.LevelState;
import com.openggf.game.internal.LostRingDisplayProfile;
import com.openggf.game.internal.RingExtraLifeReplacesPickupSound;
import com.openggf.game.internal.VerticalRingPlacement;
import com.openggf.physics.BackgroundPlaneCollisionProvider;
import com.openggf.physics.Direction;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.SpritePresentation;
import com.openggf.graphics.SpriteSatInternalAccess;
import com.openggf.level.LevelManager;
import com.openggf.level.SolidTile;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.SeamlessLevelTransitionRequest;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.level.spawn.AbstractPlacementManager;
import com.openggf.level.ChunkDesc;
import com.openggf.level.objects.TouchResponseTable;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.game.ShieldType;
import com.openggf.camera.Camera;
import com.openggf.game.GameStateManager;
import com.openggf.game.rules.GameRules;
import com.openggf.game.rules.ObjectInteractionRules;
import com.openggf.game.rules.PlayerCapabilityRules;
import com.openggf.game.rules.RingRules;
import com.openggf.physics.TrigLookupTable;

import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.game.rewind.snapshot.RingSnapshot;

import java.util.logging.Logger;
import java.util.logging.Level;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.function.ToIntFunction;

/**
 * Handles ring collection state, sparkle animation, rendering, and lost-ring behavior.
 */
@ModApi
public class RingManager implements RewindSnapshottable<RingSnapshot> {
    private static final Logger LOG = Logger.getLogger(RingManager.class.getName());
    private static final int SLOTLESS_ATTRACTION_CAPACITY = 32;
    // ROM: AttractedRing_Move — base acceleration is $30 subpixels/frame²
    private static final int ATTRACT_ACCEL = 0x30;
    // ROM: attraction detection uses a 128×128 box (±$40 from player centre)
    private static final int ATTRACT_BOX_HALF = 0x40;
    // ROM: ring collision half-width (d1=6 in Test_Ring_Collisions)
    private static final int RING_COLLISION_HALF = 6;
    // ROM: ReactToItem/Test_Ring_Collisions skip ring pickup while flashtime >= 90.
    private static final int RING_INVULNERABLE_BLOCK_THRESHOLD = 90;
    // ROM: Obj_Attracted_Ring collision_flags $47 -> Touch_Sizes index 7 = 6x6.
    private static final int ATTRACT_TOUCH_RADIUS = 6;

    private final RingPlacement placement;
    private final Camera verticalPlacementCamera;
    private NativeCompetitionRingStreaming nativeCompetitionStreaming;
    private final RingRenderer renderer;
    private PlacedRingDraw placedDrawScratch;
    private final LostRingPool lostRings;
    /** The spilled ring's object ID ({@link com.openggf.game.internal.LostRingObjectId}, else Sonic 1's $37). */
    private final int lostRingObjectId;
    private final LevelManager levelManager;
    private final com.openggf.game.session.WorldSession mutatorWorld;
    private final com.openggf.game.mutators.RingAcquisitionDomain acquisitionDomain;
    private final BackgroundPlaneCollisionProvider backgroundPlaneCollisionProvider;
    private final AudioManager audioManager;
    private final boolean stageRingsUseObjectTouchCollection;
    private final boolean ringExtraLifeReplacesPickupSound;
    private final SpriteTableBuildProfile spriteTableProfile;
    private PatternSpriteRenderer.FrameBounds spinBounds;
    private final AttractedRing[] attractedRings;
    /** Every index from here up is inactive. Attraction and restore raise it; the slot pass lowers it. */
    private int attractedRingLimit;
    private int attractedRingTargetX;
    private int attractedRingTargetY;
    private boolean attractedRingTargetCaptured;
    // Frame-local phase ownership, deliberately absent from RingSnapshot. The queue
    // restores numeric admissions; binders always dereference this manager's live DTOs.
    private boolean nativeRingPassBegun;
    private int nativeRingPassClock;


    public RingManager(List<RingSpawn> spawns, RingSpriteSheet spriteSheet,
                       LevelManager levelManager, TouchResponseTable touchResponseTable) {
        this(spawns, spriteSheet, levelManager, touchResponseTable, GameServices.audio());
    }

    public RingManager(List<RingSpawn> spawns, RingSpriteSheet spriteSheet,
                       LevelManager levelManager, TouchResponseTable touchResponseTable,
                       AudioManager audioManager) {
        // Feature-flag: ROM parity sources this from the current game's ring rules.
        // S1 routes stage rings through Obj25's touch-response pipeline (Touch_Rings);
        // S2/S3K collect them via the bounding-box sweep (Touch_Rings_Test).
        GameModule module = GameServices.currentOrBootstrapGameModule();
        this.spriteTableProfile = SpriteTableBuildProfile.forModule(module);
        var lostRingId = module != null
                ? module.getGameService(com.openggf.game.internal.LostRingObjectId.class) : null;
        this.lostRingObjectId = lostRingId != null
                ? lostRingId.lostRingObjectId() : LostRingObjectInstance.DEFAULT_OBJECT_ID;
        RingRules ringRules = moduleRingRules(module);
        var verticalPlacement = module != null ? module.getGameService(VerticalRingPlacement.class) : null;
        var level = levelManager != null ? levelManager.getCurrentLevel() : null;
        this.verticalPlacementCamera = verticalPlacement != null && level != null
                && verticalPlacement.appliesTo(level.getZoneIndex()) ? GameServices.camera() : null;
        this.placement = new RingPlacement(spawns,
                ringRules != null && ringRules.stageRingSweepUsesRawCameraWindow(),
                verticalPlacementCamera != null);
        this.renderer = (spriteSheet != null && spriteSheet.getFrameCount() > 0)
                ? new RingRenderer(spriteSheet)
                : null;
        this.levelManager = levelManager;
        var objectServices = levelManager != null && levelManager.getObjectManager() != null
                ? levelManager.getObjectManager().getObjectServices() : null;
        this.mutatorWorld = objectServices != null ? objectServices.worldSession() : null;
        this.acquisitionDomain = com.openggf.game.mutators.LevelMutatorPolicyAccess.domain(objectServices);
        BackgroundPlaneCollisionProvider collisionProvider = GameServices.backgroundPlaneCollisionOrNull();
        this.backgroundPlaneCollisionProvider = collisionProvider != null
                ? collisionProvider : BackgroundPlaneCollisionProvider.FOREGROUND_ONLY;
        this.audioManager = audioManager;
        this.lostRings = new LostRingPool(levelManager, this.renderer, touchResponseTable, audioManager,
                backgroundPlaneCollisionProvider);
        this.lostRings.objectId = lostRingObjectId;
        this.lostRings.spillAtOwnerTurn = module != null
                && module.getGameService(com.openggf.game.internal.LostRingSpillAtOwnerTurn.class) != null;
        this.lostRings.continuousSpin = module != null
                && module.getGameService(LostRingDisplayProfile.Spin.class) == LostRingDisplayProfile.Spin.CONTINUOUS;
        this.stageRingsUseObjectTouchCollection =
                ringRules != null && ringRules.stageRingsUseObjectTouchCollection();
        this.ringExtraLifeReplacesPickupSound = module != null
                && module.getGameService(RingExtraLifeReplacesPickupSound.class) != null;
        // Test_Ring_Collisions_AttractRing allocates an ordinary object
        // (sonic3k.asm:18580-18594). Storage must cover the entire dynamic
        // range. The shared slot allocator still decides each admission.
        var objects = nativeSlotObjectManager();
        int capacity = objects == null ? 0 : objects.getObjectSlotCapacity();
        this.attractedRings = new AttractedRing[capacity > 0 ? capacity : SLOTLESS_ATTRACTION_CAPACITY];
        for (int i = 0; i < attractedRings.length; i++) {
            attractedRings[i] = new AttractedRing();
        }
        bindNativeSlots();
    }

    private NativeCompetitionRoster nativeCompetitionRoster() {
        return NativeCompetitionRoster.from(mutatorWorld);
    }

    private boolean nativeCompetitionStreamingActive() {
        return nativeCompetitionStreaming != null && nativeCompetitionRoster() != null;
    }

    void enableNativeCompetitionStreaming(NativeCompetitionRingStreaming streaming) {
        if (nativeCompetitionRoster() == null) {
            throw new IllegalStateException("Native ring streaming requires an active explicit roster");
        }
        nativeCompetitionStreaming = java.util.Objects.requireNonNull(streaming);
    }

    Object captureNativeCompetitionStreaming() { return nativeCompetitionStreaming.capture(); }
    void restoreNativeCompetitionStreaming(Object snapshot) {
        nativeCompetitionStreaming.restore(snapshot);
        refreshNativeCompetitionRingInterest();
    }

    void swapNativeCompetitionStreamingSlots() {
        if (!nativeCompetitionStreamingActive()) throw new IllegalStateException("Native ring streaming is inactive");
        nativeCompetitionStreaming.swapSlots();
        refreshNativeCompetitionRingInterest();
    }

    private void refreshNativeCompetitionRingInterest() {
        placement.clearActiveIndices();
        for (int slot = 0; slot < 2; slot++) {
            for (int index = nativeCompetitionStreaming.start(slot); index < nativeCompetitionStreaming.end(slot); index++) {
                placement.addActiveIndex(index);
            }
        }
    }

    /** A runway has replaced the ground out there. Rings nobody has seen go with it. */
    void retireOutside(int left, int right) {
        for (RingSpawn ring : placement.getAllSpawns()) {
            if (ring.x() < left || ring.x() >= right) placement.markCollected(placement.getSpawnIndex(ring));
        }
    }

    /** A runway's wraps carry the ring in flight along with the player it follows. */
    void rebaseAttracted(int dx) {
        for (AttractedRing ring : attractedRings) if (ring != null && ring.active) ring.x += dx;
    }

    /** How far the runway's wraps have moved the fought room, and its rings, from the layout. */
    private int layoutShift() {
        return com.openggf.level.LevelFrameRuntimeAccess.runwayRoomShift(levelManager);
    }

    private boolean ringsAllowed() {
        // Once the repeated strip has replaced the arena, its rings go too. Layout
        // rings have a separate draw and touch window from ordinary object placement.
        return !com.openggf.level.LevelFrameRuntimeAccess.runwayOwnsPicture(levelManager)
                && com.openggf.game.mutators.LevelMutatorPolicyAccess.ringsAllowed(mutatorWorld, acquisitionDomain);
    }

    /** A room that a runway keeps in the picture is scenery, and so are its rings. */
    private boolean layoutRingsCollectable() {
        return ringsAllowed() && !com.openggf.level.LevelFrameRuntimeAccess.onRunwayStrip(levelManager);
    }

    public void reset(int cameraX) {
        releaseAttractedRingSlots();
        initializeActPlacement(cameraX);
        resetNativeRingPhase();
    }

    void initializeActPlacement(int cameraX) {
        placement.reset(placementCameraCoordinate(cameraX));
        if (nativeCompetitionStreamingActive()) {
            nativeCompetitionStreaming.reset(placement.getAllSpawns(), cameraX);
            refreshNativeCompetitionRingInterest();
        }
        lostRings.resetStage();
        spinBounds = null;
    }

    private int placementCameraCoordinate(int cameraX) {
        return verticalPlacementCamera != null ? Short.toUnsignedInt(verticalPlacementCamera.getY()) : cameraX;
    }

    /**
     * Replaces the ring spawn list with a new one from the editor.
     * Resets all collection state (collected BitSet, sparkle frames).
     * In editor mode this is acceptable -- all rings become uncollected.
     */
    public void resyncSpawnList(List<RingSpawn> newSpawns) {
        placement.replaceSpawnsAndReset(newSpawns);
        lostRings.reset();
        releaseAttractedRingSlots();
        resetNativeRingPhase();
    }

    public void ensurePatternsCached(GraphicsManager graphicsManager, int basePatternIndex) {
        if (renderer != null) {
            renderer.ensurePatternsCached(graphicsManager, basePatternIndex);
        }
    }

    public void update(int cameraX, AbstractPlayableSprite player, int frameCounter) {
        update(cameraX, player, frameCounter, true);
    }

    public void update(int cameraX, AbstractPlayableSprite player, int frameCounter,
                       boolean collectStageRingsInUpdate) {
        if (nativeCompetitionStreamingActive()) {
            var roster = nativeCompetitionRoster();
            nativeCompetitionStreaming.update(roster.camera(0).getX(), roster.camera(1).getX());
            refreshNativeCompetitionRingInterest();
        } else placement.update(placementCameraCoordinate(cameraX - layoutShift()));
        if (nativeCompetitionStreamingActive()) {
            if (collectStageRingsInUpdate && !stageRingsUseObjectTouchCollection) {
                // Native RunObjects reaches MainCharacter before Sidekick.
                collectStageRings(nativeCompetitionRoster().player(0), frameCounter);
                collectStageRings(nativeCompetitionRoster().player(1), frameCounter);
            }
            return;
        }
        if (player == null) return;
        if (player.getDead()) {
            // An actual native walk owns even a dead player's retained ring SSTs.
            // Only legacy callers without that clock may finish an accepted GiveRing.
            if (!nativeRingPassBegun || nativeRingPassClock != frameCounter) {
                nativeRingPassBegun = false;
                for (AttractedRing ring : activeAttractedRingsInSlotOrder()) {
                    if (ring.collected && ring.sparkleStartFrame == -1)
                        updateCollectedAttractedRing(ring, player, frameCounter);
                }
            }
            return;
        }

        if (collectStageRingsInUpdate && !stageRingsUseObjectTouchCollection) {
            collectStageRings(player, frameCounter);
        }

        // Retain the self-contained update contract used by editor/headless callers.
        // The gameplay loop passes false and performs this at the native player touch point.
        if (collectStageRingsInUpdate) {
            attractStageRings(player, frameCounter);
        }

        // Lightning shield ring attraction — S3K only
        RingRules ringRules = playerRingRules(player);
        boolean lightningAttractionActive = lightningShieldEnabled(player)
                && player.getShieldType() == ShieldType.LIGHTNING;
        if ((lightningAttractionActive || hasActiveAttractedRings())
                && (!nativeRingPassBegun || nativeRingPassClock != frameCounter)) {
            // Editor/self-contained callers retain the old late update only when
            // no actual object pass began for this ring clock. A shortened walk
            // must never advance its unvisited tail here.
            nativeRingPassBegun = false;
            updateAttractedRings(player, frameCounter, cameraX);
        }
    }

    /**
     * Runs S3K's lightning-shield branch of {@code Test_Ring_Collisions}.
     * The player calls this after its own movement but before later object slots
     * can carry or reposition it.
     */
    public void attractStageRings(AbstractPlayableSprite player) {
        attractStageRings(player, levelManager != null ? levelManager.getFrameCounter() : 0);
    }

    private com.openggf.mods.mutators.ObjectFieldPolicy.Mode ringFieldMode() {
        for (var entry : com.openggf.game.mutators.TransientMutatorPolicyAccess.entries(mutatorWorld)) {
            if (entry.policy() instanceof com.openggf.mods.mutators.ObjectFieldPolicy policy
                    && policy.target() == com.openggf.mods.mutators.ObjectFieldPolicy.Target.RING) return policy.mode();
        }
        return null;
    }

    private void attractStageRings(AbstractPlayableSprite player, int frameCounter) {
        if (!ringsAllowed()) return;
        if (player != null && !player.isCpuControlled()) {
            // Obj_Attracted_Ring can execute before later platform slots carry
            // Player 1. Capture the post-physics player-slot coordinates here
            // so the subsystem-backed late update sees the native target phase.
            attractedRingTargetX = player.getCentreX();
            attractedRingTargetY = player.getCentreY();
            attractedRingTargetCaptured = true;
        }
        if (!layoutRingsCollectable()) return;
        var fieldMode = ringFieldMode();
        // loc_10C7E (sonic3k.asm:22054-22061) and
        // loc_138E4 (sonic3k.asm:26302-26309) skip Test_Ring_Collisions
        // entirely while touch is suppressed. Gate
        // before consuming a source or entering the allocation-failure give path;
        // existing attracted rings still execute their independent object slots.
        if (player == null || player.getDead() || player.isTouchResponseSuppressedByObjectControl()
                || fieldMode == null && (!lightningShieldEnabled(player)
                || player.getShieldType() != ShieldType.LIGHTNING)) {
            return;
        }
        RingRules ringRules = playerRingRules(player);
        int pcx = player.getCentreX();
        int pcy = player.getCentreY();
        int ringHalf = ringRules != null ? ringRules.ringCollisionWidth() : RING_COLLISION_HALF;
        int effectiveHalf = ATTRACT_BOX_HALF + ringHalf;
        int activeCount = placement.activeIndexCount();
        for (int i = 0; i < activeCount; i++) {
            int index = placement.activeIndexAt(i);
            if (index < 0 || placement.isCollected(index)) {
                continue;
            }
            RingSpawn ring = placement.getSpawn(index);
            boolean overlaps = fieldMode == null
                    ? nativeAttractionAxisOverlaps(pcx, ring.x(), ringHalf)
                        && nativeAttractionAxisOverlaps(pcy, ring.y(), ringHalf)
                    : Math.abs(pcx - ring.x()) <= effectiveHalf && Math.abs(pcy - ring.y()) <= effectiveHalf;
            if (overlaps) {
                if (!addAttractedRing(index, ring.x(), ring.y())) {
                    // Test_Ring_Collisions_AttractRing loc_EB16 rejoins
                    // loc_EAC6 when AllocateObject fails: give this ring
                    // directly, then continue scanning the attraction box.
                    if (fieldMode == null) collectPlacedRingAtIndex(index, player, frameCounter);
                    continue;
                }
                placement.markCollected(index);
                // ROM Test_Ring_Collisions_AttractRing returns immediately after
                // allocating one Obj_Attracted_Ring. The remaining placement
                // records are not considered until the next player touch pass.
                return;
            }
        }
    }

    private static boolean nativeAttractionAxisOverlaps(int playerCentre, int ringCentre, int ringHalf) {
        // Test_Ring_Collisions (sonic3k.asm:18488-18498) forms unsigned
        // edges, then Test_Ring_Collisions_NextRing (18514-18542) tests
        // the borrow from the second subtraction and the carry on add-back.
        int playerEdge = (playerCentre - ATTRACT_BOX_HALF) & 0xFFFF;
        int ringEdge = (ringCentre - ringHalf) & 0xFFFF;
        int distance = ringEdge - playerEdge;
        return distance < 0
                ? (distance & 0xFFFF) + 2 * ringHalf > 0xFFFF
                : distance <= 2 * ATTRACT_BOX_HALF;
    }

    /**
     * Captures the attracted rings published to the prior frame's collision-response list.
     *
     * <p>ROM {@code Obj_Attracted_Ring} moves in its object slot and then calls
     * {@code Add_SpriteToCollisionResponseList}; the player consumes that retained list at
     * its next {@code ReactToItem}. A ring created by the current player slot has not run an
     * object slot yet and therefore must not be visible to a later player in the same frame.
     */
    public void prepareAttractedRingTouchSnapshot() {
        attractedRingTargetCaptured = false;
        for (int i = 0; i < attractedRingLimit; i++) {
            AttractedRing ring = attractedRings[i];
            ring.listedForTouchThisFrame = ring.active && !ring.collected;
        }
    }

    /**
     * Runs the attracted-ring portion of one player's retained collision-response pass.
     * ROM touch handling returns after the first matching response entry, so each player can
     * receive at most one attracted ring per object tick.
     */
    public void collectAttractedRing(AbstractPlayableSprite player, int frameCounter) {
        if (!ringsAllowed() || player == null || player.getDead() || cannotCollectRings(player)) {
            return;
        }
        for (AttractedRing ring : activeAttractedRingsInSlotOrder()) {
            if (!ring.listedForTouchThisFrame) {
                continue;
            }
            // Touch_Width (sonic3k.asm:20710-20715) clears the width
            // accumulator even when this retained attracted-ring entry misses.
            var objects = nativeSlotObjectManager();
            if (objects != null) ObjectManagerInternalAccess.publishSineCosineInputFraction(objects, player, 0);
            if (ring.collected || !attractedRingOverlapsPlayerTouchBox(ring, player)) continue;
            // Touch_ChkValue writes routine=4; the next actual ring SST pass owns GiveRing.
            // The native collision flag survives until the actual ring slot;
            // P2 can still read its width without accepting a second pickup.
            // Acceptance attribution stays with the actual collector, including P2.
            acceptAttractedRing(ring, player);
            return;
        }
    }

    boolean touchRetainedAttractedRing(int slot, AbstractPlayableSprite player,
            int playerLeft, int playerTop, int playerHeight, int playerWidth,
            int invulnerableFrames) {
        if (!ringsAllowed()) return false;
        var objects = nativeSlotObjectManager();
        if (objects != null && objects.objectIdInSlot(slot) >= 0) return false;
        for (AttractedRing ring : attractedRings) {
            if (!ring.active || ring.objectSlotIndex != slot || ring.sparkleStartFrame >= 0) continue;
            if (objects != null) ObjectManagerInternalAccess.publishSineCosineInputFraction(objects, player, 0);
            if (!ringOverlapsPlayer(playerLeft, playerTop, playerHeight, playerWidth,
                    ring.x, ring.y, ATTRACT_TOUCH_RADIUS, ATTRACT_TOUCH_RADIUS)) return false;
            // Touch_ChkValue (sonic3k.asm:20809-20833) returns on this overlap
            // even if the timer prevents the routine write. The native ring
            // slot clears collision_flags and awards the ring later.
            if (!ring.collected && invulnerableFrames < RING_INVULNERABLE_BLOCK_THRESHOLD) {
                acceptAttractedRing(ring, player);
            }
            return true;
        }
        return false;
    }

    private void acceptAttractedRing(AttractedRing ring, AbstractPlayableSprite player) {
        ring.collected = true;
        notifyNativeRingPickup(player);
    }

    /**
     * Touch-phase collection for placed rings.
     * <p>
     * ROM parity: normal ring pickup is part of the player/object touch pass
     * (ReactToItem/Test_Ring_Collisions), not a late end-of-frame sweep. Calling
     * this from the touch phase keeps ring routine transitions and SST slot
     * lifetimes aligned with the disassembly. {@link #update(int,
     * AbstractPlayableSprite, int, boolean)} keeps the legacy collection path
     * only for callers that explicitly request it.
     */
    public void collectStageRings(AbstractPlayableSprite player, int frameCounter) {
        // loc_138E4 (sonic3k.asm:26302-26309) calls TouchResponse for
        // Tails while a wire's $03 object control holds his movement.
        // Obj02_Control_Part2 (s2.asm:38972-39001) also admits the
        // player-slot ring scan when the object's control is nonnegative.
        if (playerTouchSuppressesRings(player)) {
            return;
        }
        // Test_Ring_Collisions chooses its lightning-shield branch instead
        // of Test_Ring_Collisions_NoAttraction (sonic3k.asm:18481-18512).
        // A successful allocation returns immediately; a second ordinary
        // overlap scan would collect later placement records prematurely.
        if (lightningShieldEnabled(player) && player.getShieldType() == ShieldType.LIGHTNING) {
            return;
        }
        if (!stageRingsUseObjectTouchCollection
                && player.getInvulnerableFrames() >= RING_INVULNERABLE_BLOCK_THRESHOLD) {
            return;
        }
        int slot = nativeCompetitionStreamingActive() ? nativeCompetitionRoster().slotOf(player) : -1;
        if (nativeCompetitionStreamingActive() && slot < 0) return;
        int rangeStart = slot >= 0 ? nativeCompetitionStreaming.start(slot) : 0;
        int activeCount = slot >= 0 ? nativeCompetitionStreaming.end(slot) - rangeStart : placement.activeIndexCount();
        if (activeCount == 0) {
            return;
        }

        RingRules ringRules = playerRingRules(player);
        int playerLeft = player.getCentreX() - 8;
        // ROM ReactToItem/Test_Ring_Collisions uses obHeight-3 for Sonic's
        // touch box before the ducking special-case; this is not limited to
        // rolling frames. Using the full standing radius makes airborne ring
        // pickups happen one frame too early in MZ1 trace replay.
        int playerYRadius = Math.max(1, player.getYRadius() - 3);
        int playerTop = player.getCentreY() - playerYRadius;
        int playerHeight = playerYRadius * 2;
        // ASSEMBLY FLAG: fixBugs (docs/s2disasm/s2.asm:27) / FixBugs
        // (docs/s1disasm/sonic.asm:20), both 0 in the shipped ROMs. THE ENGINE
        // IMPLEMENTS THE SHIPPED (UN-FIXED) BRANCH: Touch_Rings tests the mapping
        // frame (`cmpi.b #$4D,mapping_frame(a0)`, s2.asm:31956; `cmpi.b
        // #fr_Duck,obFrame(a0)` with fr_Duck = $39, S1 ReactToItem.asm:34), so the
        // 12px-down / 20px-tall box applies on exactly one frame of the duck
        // animation and never to Tails. With fixBugs = 1 the test would be the
        // animation id (AniIDSonAni_Duck), applying for the whole duck and to both
        // characters. S3K dropped the adjustment entirely
        // (Test_Ring_Collisions_NoAttraction, sonic3k.asm:18501-18512), which is
        // NO_DUCK_TOUCH_BOX. See ObjectInteractionRules#duckTouchBoxMappingFrame.
        ObjectInteractionRules interactionRules = playerObjectInteractionRules(player);
        if (interactionRules != null
                && interactionRules.isDuckTouchBoxMappingFrame(player.getMappingFrame())) {
            playerTop += ObjectInteractionRules.DUCK_TOUCH_BOX_TOP_SHIFT;
            playerHeight = ObjectInteractionRules.DUCK_TOUCH_BOX_HEIGHT;
        }
        int ringWidth = ringRules != null ? ringRules.ringCollisionWidth() : RING_COLLISION_HALF;
        int ringHeight = ringRules != null ? ringRules.ringCollisionHeight() : RING_COLLISION_HALF;

        for (int i = 0; i < activeCount; i++) {
            int index = slot >= 0 ? rangeStart + i : placement.activeIndexAt(i);
            if (index < 0 || placement.isCollected(index)) {
                continue;
            }
            RingSpawn ring = placement.getSpawn(index);

            if (!ringOverlapsPlayer(playerLeft, playerTop, playerHeight, 0x10,
                    ring.x(), ring.y(), ringWidth, ringHeight)) {
                continue;
            }

            collectPlacedRingAtIndex(index, player, frameCounter);
        }
    }

    int lostRingObjectId() {
        return lostRingObjectId;
    }

    public boolean usesObjectTouchCollection() {
        return stageRingsUseObjectTouchCollection;
    }

    private static RingRules moduleRingRules(GameModule module) {
        GameRules rules = moduleGameRules(module);
        return rules != null ? rules.ring() : null;
    }

    private static PlayerCapabilityRules modulePlayerCapabilityRules(GameModule module) {
        GameRules rules = moduleGameRules(module);
        return rules != null ? rules.playerCapability() : null;
    }

    private static GameRules moduleGameRules(GameModule module) {
        if (module == null) {
            return null;
        }
        try {
            var modulePolicies = module.getPolicies();
            GameRules rules = modulePolicies != null ? modulePolicies.rules() : null;
            if (rules != null) {
                return rules;
            }
        } catch (IllegalArgumentException | IllegalStateException ignored) {
        }
        return null;
    }

    private static RingRules playerRingRules(AbstractPlayableSprite player) {
        if (player == null) {
            return moduleRingRules(GameServices.currentOrBootstrapGameModule());
        }
        GameRules rules = player.getGameRules();
        if (rules != null && rules.ring() != null) {
            return rules.ring();
        }
        return moduleRingRules(GameServices.currentOrBootstrapGameModule());
    }

    private static ObjectInteractionRules playerObjectInteractionRules(AbstractPlayableSprite player) {
        GameRules rules = player != null ? player.getGameRules() : null;
        if (rules == null && player != null) {
            rules = moduleGameRules(player.currentGameModule());
        }
        return rules != null ? rules.objectInteraction() : null;
    }

    private static boolean lightningShieldEnabled(AbstractPlayableSprite player) {
        PlayerCapabilityRules rules = playerCapabilityRules(player);
        return rules != null && rules.lightningShieldEnabled();
    }

    private static PlayerCapabilityRules playerCapabilityRules(AbstractPlayableSprite player) {
        if (player == null) {
            return modulePlayerCapabilityRules(GameServices.currentOrBootstrapGameModule());
        }
        GameRules rules = player.getGameRules();
        if (rules != null && rules.playerCapability() != null) {
            return rules.playerCapability();
        }
        return modulePlayerCapabilityRules(GameServices.currentOrBootstrapGameModule());
    }

    public boolean collectPlacedRing(RingSpawn ring, AbstractPlayableSprite player, int frameCounter) {
        // S1 Obj25 collection is triggered from Sonic's ReactToItem slot, after
        // this engine has already run the ring object's update for the frame.
        // Start the Obj25 Ring_Sparkle/DeleteObject cadence on the next object
        // execution, matching the ROM routine that owns the slot lifetime.
        return collectPlacedRing(ring, player, frameCounter, frameCounter + 1);
    }

    /**
     * Collects a placed ring whose first sparkle execution is {@code firstSparkleFrame}: the frame on
     * which the ring object's own routine first runs its sparkle, from which its slot lives the
     * sparkle script's length (see {@link #isCollectedAndSparkleDone(RingSpawn, int)}).
     */
    boolean collectPlacedRing(RingSpawn ring, AbstractPlayableSprite player, int frameCounter,
                              int firstSparkleFrame) {
        if (!layoutRingsCollectable() || ring == null || cannotCollectRings(player)) {
            return false;
        }
        if (player.getInvulnerableFrames() >= RING_INVULNERABLE_BLOCK_THRESHOLD) {
            return false;
        }
        int index = placement.getSpawnIndex(ring);
        if (index < 0 || placement.isCollected(index)) {
            return false;
        }
        if (nativeCompetitionStreamingActive()) {
            int slot = nativeCompetitionRoster().slotOf(player);
            if (slot < 0 || index < nativeCompetitionStreaming.start(slot)
                    || index >= nativeCompetitionStreaming.end(slot)) return false;
        }
        collectPlacedRingAtIndex(index, player, firstSparkleFrame);
        return true;
    }

    private void notifyNativeRingPickup(AbstractPlayableSprite player) {
        var policies = com.openggf.game.session.WorldSessionPolicyAccess.getService(mutatorWorld,
                com.openggf.game.mutators.NativeObjectPolicyPort.class);
        if (policies != null) policies.ringAcquired(player);
    }

    private void collectPlacedRingAtIndex(int index, AbstractPlayableSprite player, int frameCounter) {
        if (!layoutRingsCollectable()) return;
        placement.markCollected(index);
        if (renderer != null && renderer.getSparkleFrameCount() > 0) {
            placement.setSparkleStartFrame(index, frameCounter);
        }
        awardStageRing(player);
    }

    boolean awardDynamicStageRing(AbstractPlayableSprite player) {
        if (!layoutRingsCollectable()) return false;
        awardStageRing(player);
        return true;
    }

    private void awardStageRing(AbstractPlayableSprite player) {
        if (acquisitionDomain == com.openggf.game.mutators.RingAcquisitionDomain.FLIGHT_FUEL) {
            // The hosted challenge consumes this balance as flight time. Refill it without
            // triggering the ordinary ring thresholds, bonus life or extra-life music.
            player.setRingCount(player.getRingCount() + 1);
            playRingAcquisitionSound();
            notifyNativeRingPickup(player);
            return;
        }
        if (!ringExtraLifeReplacesPickupSound) playRingAcquisitionSound();
        boolean awardedExtraLife;
        var roster = nativeCompetitionStreamingActive() ? nativeCompetitionRoster() : null;
        if (roster != null) {
            int slot = roster.slotOf(player);
            if (slot < 0) throw new IllegalArgumentException("Ring collector is not a native slot");
            var state = roster.levelState(slot);
            int previousLifeFlags = state.getRingExtraLifeFlags();
            state.addRings(1);
            awardedExtraLife = (state.getRingExtraLifeFlags() & ~previousLifeFlags) != 0;
            if (awardedExtraLife) {
                com.openggf.audio.AudioManagerInternalAccess.playRingExtraLife(audioManager);
            }
        } else {
            LevelState state = ringExtraLifeReplacesPickupSound ? player.currentLevelState() : null;
            int previousLifeFlags = state != null ? state.getRingExtraLifeFlags() : 0;
            player.addRings(1);
            awardedExtraLife = state != null && (state.getRingExtraLifeFlags() & ~previousLifeFlags) != 0;
        }
        if (ringExtraLifeReplacesPickupSound && !awardedExtraLife) {
            playRingAcquisitionSound();
        }
        notifyNativeRingPickup(player);
    }

    private void playRingAcquisitionSound() {
        // Sonic 2 CollectRing's original and REV01 gameRevision branches converge on
        // PlaySound2/SFX1; shipped World REV01 takes the else branch
        // (docs/s2disasm/s2.asm:25034-25063). No fixBugs conditional owns this call.
        audioManager.playSecondarySfx(GameSound.RING);
    }

    /**
     * Captures the engine's model of ROM {@code Ring_status_table}: which
     * layout rings are already collected.
     *
     * <p>Used only to carry that state across a level reload the ROM performs
     * with {@code Respawn_table_keep} set, where {@code sub_EB1A} skips its
     * {@code Ring_status_table} wipe
     * (docs/skdisasm/sonic3k.asm:18597-18606, reached from :18268-18274).
     */
    public long[] captureRingStatusTable() {
        return placement.collected.toLongArray();
    }

    /**
     * Re-establishes a captured {@code Ring_status_table} on a freshly built
     * ring manager, for a reload the ROM performed without clearing it.
     *
     * <p>This only marks rings collected; it never un-collects one, because the
     * ROM's skipped branch leaves the table exactly as it stood and the fresh
     * table is all-zero. No window surgery is needed: both the touch scan and
     * the draw pass already skip an active index whose collected bit is set.
     *
     * @see #captureRingStatusTable()
     */
    public void restoreRingStatusTable(long[] bits) {
        if (bits == null || bits.length == 0) {
            return;
        }
        placement.collected.or(BitSet.valueOf(bits));
    }

    /**
     * Wipes the collected and sparkle state of every placed ring, as a native loop that clears
     * {@code Ring_status_table} does. Package-private: reached through {@link RingStatusTableWipe}
     * so the Mod API surface is unchanged.
     */
    void wipeRingStatusTable() {
        placement.collected.clear();
        Arrays.fill(placement.sparkleStartFrames, -1);
    }

    private static boolean cannotCollectRings(AbstractPlayableSprite player) {
        return playerTouchSuppressesRings(player)
                || (player.isCpuControlled() && player.isObjectControlled());
    }

    private static boolean playerTouchSuppressesRings(AbstractPlayableSprite player) {
        return player == null || player.getDead() || player.isTouchResponseSuppressedByObjectControl();
    }

    private static boolean ringOverlapsPlayer(int playerX, int playerY, int playerHeight,
                                              int playerWidth, int ringX, int ringY,
                                              int ringWidth, int ringHeight) {
        int dx = ringX - ringWidth - playerX;
        if (dx < 0) {
            int sum = (dx & 0xFFFF) + ((ringWidth * 2) & 0xFFFF);
            if (sum <= 0xFFFF) {
                return false;
            }
        } else if (dx > playerWidth) {
            return false;
        }

        int dy = ringY - ringHeight - playerY;
        if (dy < 0) {
            int sum = (dy & 0xFFFF) + ((ringHeight * 2) & 0xFFFF);
            if (sum <= 0xFFFF) {
                return false;
            }
        } else if (dy > playerHeight) {
            return false;
        }

        return true;
    }

    /**
     * Advance the shared spilled-ring spin one frame (ROM ChangeRingFrame,
     * s2.asm Obj37 / Ring_spill_anim_*). Per-ring physics now runs in the object
     * exec loop ({@link LostRingObjectInstance#updateMovement}); this call only
     * ticks the global spin owner once per frame.
     */
    public void updateLostRingPhysics(int frameCounter) {
        lostRings.tickSpillAnimation();
        updateLostRingHousekeeping();
    }

    void updateLostRingHousekeeping() {
        lostRings.retireEntriesWhoseObjectTwinIsGone(
                levelManager != null ? levelManager.getObjectManager() : null);
    }

    NativeCompetitionRingStreaming nativeDisplayStreaming() {
        if (!nativeCompetitionStreamingActive())
            throw new IllegalStateException("Native competition ring streaming is inactive");
        return nativeCompetitionStreaming;
    }

    int nativeDisplayStageFrame(int frameCounter) {
        if (levelManager != null && levelManager.getAnimatedPatternManager()
                instanceof com.openggf.level.animation.StageRingAnimationFrameProvider provider)
            return provider.stageRingAnimationFrame();
        return -1; // No retained native phase owner; never substitute the ordinary presentation clock.
    }

    private int stageRingFrame(int frameCounter) {
        // A provider owns retained ROM state; S1/S2 retain their existing
        // counter-derived presentation when no such provider is installed.
        if (levelManager != null && levelManager.getAnimatedPatternManager()
                instanceof com.openggf.level.animation.StageRingAnimationFrameProvider provider)
            return provider.stageRingAnimationFrame();
        return renderer.getSpinFrameIndex(frameCounter);
    }

    public void draw(int frameCounter) {
        drawPlaced(frameCounter);
        drawAttracted(frameCounter);
    }

    /** Placed stage-list emission; callers choose its native position in the SAT. */
    void drawPlaced(int frameCounter) {
        Camera camera = GameServices.camera();
        drawPlaced(frameCounter, camera.getYWithShake(), camera.screenYWrapValue());
    }

    void drawPlaced(int frameCounter, int cameraY, int screenYWrapMask) {
        if (!ringsAllowed() || renderer == null) return;
        int activeCount = placement.activeIndexCount();
        for (int i = 0; i < activeCount; i++) {
            int index = placement.activeIndexAt(i);
            if (index < 0) continue;
            RingSpawn ring = placement.getSpawn(index);
            var yRule = spriteTableProfile == null
                    ? SpriteTableBuildProfile.PlacedRingY.OBJECT_MAPPING
                    : spriteTableProfile.placedRingY();
            int drawY = ring.y();
            if (yRule != SpriteTableBuildProfile.PlacedRingY.OBJECT_MAPPING) {
                int shifted = yRule == SpriteTableBuildProfile.PlacedRingY.MASK_11_BEFORE_BIAS
                        ? ((ring.y() - cameraY) & 0x7FF) + 8
                        : (ring.y() - cameraY + 8) & screenYWrapMask;
                // BuildRings (s2.asm:32043-32057), FixBugs=0: mask before +8;
                // the fixed branch swaps them and keeps half-offscreen top rings.
                // Render_Rings (sonic3k.asm:18653-18673) already biases before its screen mask.
                if (shifted >= 240) continue;
                drawY = cameraY + shifted - 8;
            }
            drawPlacedObject(ring, frameCounter, drawY);
        }
        drawDormantMargins(frameCounter);
    }

    /**
     * NATIVE widescreen draw mode: layout rings in the extra display width that the native
     * 320-pixel window has not loaded are drawn at their layout position, outside the ring
     * window, on the same spin frame the live placed rings use for {@code frameCounter}, so a
     * ring turning live keeps its phase. Collected rings stay gone. Presentation only: no
     * placement, collection or touch state is read beyond the collected and active sets.
     * See docs/architecture/designs/2026-11-13-widescreen-native-draw-mode.md (D12, D15).
     */
    void drawDormantMargins(int frameCounter) {
        if (!ringsAllowed() || renderer == null) return;
        Camera camera = GameServices.camera();
        var style = dormantStyle(camera);
        if (style == null) return;
        List<RingSpawn> dormant = dormantMarginRings(camera);
        if (dormant.isEmpty()) return;
        boolean greyscale = style == com.openggf.configuration.WidescreenDormantStyle.GREYSCALE;
        GraphicsManager graphics = renderer.graphics;
        if (greyscale) {
            graphics.flushPatternBatch();
            graphics.beginGhostRenderEffect(1.0f, false);
            graphics.beginPatternBatch();
        }
        try {
            int spin = stageRingFrame(frameCounter);
            for (RingSpawn ring : dormant) renderer.drawFrameIndex(spin, ring.x() + layoutShift(), ring.y());
        } finally {
            if (greyscale) {
                graphics.flushPatternBatch();
                graphics.endGhostRenderEffect();
                graphics.beginPatternBatch();
            }
        }
    }

    /** The dormant style to draw with, or null when there is no NATIVE margin or the style is HIDDEN. */
    private static com.openggf.configuration.WidescreenDormantStyle dormantStyle(Camera camera) {
        if (camera == null || !com.openggf.camera.CameraPresentationAccess.hasMargin(camera)) return null;
        var config = GameServices.configuration();
        var style = config == null ? com.openggf.configuration.WidescreenDormantStyle.NORMAL
                : com.openggf.configuration.WidescreenDormantStyle.parse(
                        config.getString(com.openggf.configuration.SonicConfiguration.WIDESCREEN_DORMANT_STYLE));
        return style == com.openggf.configuration.WidescreenDormantStyle.HIDDEN ? null : style;
    }

    /**
     * Layout rings inside the presentation viewport but outside the native window that the
     * ring window has not loaded and that are not collected. Empty without a NATIVE margin.
     */
    List<RingSpawn> dormantMarginRings(Camera camera) {
        if (camera == null || !com.openggf.camera.CameraPresentationAccess.hasMargin(camera)) return List.of();
        int shift = layoutShift();
        int nativeLeft = camera.getX() - shift;
        int nativeRight = nativeLeft + camera.getWidth();
        int viewLeft = com.openggf.camera.CameraPresentationAccess.leftWithShake(camera) - shift - DORMANT_RING_MARGIN;
        int viewRight = viewLeft + com.openggf.camera.CameraPresentationAccess.width(camera) + 2 * DORMANT_RING_MARGIN;
        int top = camera.getYWithShake() - DORMANT_RING_MARGIN;
        int span = camera.getHeight() + 2 * DORMANT_RING_MARGIN;
        int wrap = camera.isVerticalWrapEnabled() ? camera.getVerticalWrapRange() : 0;
        List<RingSpawn> spawns = placement.getAllSpawns();
        List<RingSpawn> dormant = null;
        boolean vertical = placement.vertical;
        int first = vertical ? 0 : firstSpawnAtOrAfter(spawns, viewLeft, RingSpawn::x);
        for (int index = first; index < spawns.size(); index++) {
            RingSpawn ring = spawns.get(index);
            if (ring.x() >= viewRight && !vertical) break;
            if (ring.x() < viewLeft || ring.x() >= viewRight) continue;
            if (ring.x() >= nativeLeft && ring.x() < nativeRight) continue;
            if (placement.activeIndexMembership.get(index) || placement.isCollected(index)) continue;
            int dy = ring.y() - top;
            if (wrap > 0 ? Math.floorMod(dy, wrap) >= span : dy < 0 || dy >= span) continue;
            if (dormant == null) dormant = new ArrayList<>();
            dormant.add(ring);
        }
        return dormant == null ? List.of() : dormant;
    }

    private static final int DORMANT_RING_MARGIN = 16;

    private static int firstSpawnAtOrAfter(List<RingSpawn> spawns, int edge,
                                           ToIntFunction<RingSpawn> coordinate) {
        int low = 0, high = spawns.size();
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (coordinate.applyAsInt(spawns.get(mid)) < edge) low = mid + 1; else high = mid;
        }
        return low;
    }

    /** Object-slot emission uses the same resident art/collection state without a second list draw. */
    void drawPlacedObject(RingSpawn ring, int frameCounter) {
        drawPlacedObject(ring, frameCounter, ring.y());
    }

    private void drawPlacedObject(RingSpawn ring, int frameCounter, int drawY) {
        if (renderer == null) return;
        GraphicsManager graphics = renderer.graphics;
        if (graphics == null || !SpritePresentation.isPreparing(graphics)) {
            drawPlacedArt(ring, frameCounter, drawY);
            return;
        }
        // withLayer invokes its producer synchronously. Borrow a callback for this
        // invocation only, so a nested draw cannot overwrite the outer arguments.
        var draw = placedDrawScratch != null ? placedDrawScratch : new PlacedRingDraw();
        placedDrawScratch = null;
        draw.ring = ring;
        draw.frameCounter = frameCounter;
        draw.y = drawY;
        try {
            SpritePresentation.withLayer(graphics, SpritePresentation.Layer.RINGS, draw);
        } finally {
            draw.ring = null;
            placedDrawScratch = draw;
        }
    }

    private final class PlacedRingDraw implements Runnable {
        RingSpawn ring;
        int frameCounter;
        int y;

        @Override public void run() {
            drawPlacedArt(ring, frameCounter, y);
        }
    }

    private void drawPlacedArt(RingSpawn ring, int frameCounter, int drawY) {
        if (!ringsAllowed() || renderer == null) return;
        int index = placement.getSpawnIndex(ring);
        if (index < 0) return;
        if (!placement.isCollected(index)) {
            renderer.drawFrameIndex(stageRingFrame(frameCounter), ring.x() + layoutShift(), drawY);
            return;
        }
        int started = placement.getSparkleStartFrame(index);
        if (started < 0 || renderer.getSparkleFrameCount() <= 0) return;
        int elapsed = Math.max(0, frameCounter - started);
        int offset = elapsed / renderer.getSparkleFrameDelay();
        if (offset < renderer.getSparkleFrameCount()) {
            renderer.drawFrameIndex(renderer.getSparkleStartIndex() + offset, ring.x() + layoutShift(), drawY);
        }
        // Rendering never clears placement state; its object/collection owner controls lifetime.
    }

    ObjectManager nativeSlotObjectManager() {
        return levelManager == null ? null : levelManager.getObjectManager();
    }

    void bindNativeSlots() { RingSlotDispatch.bind(this); }

    private int nativeRingClock() {
        // Preserve the pre-existing LevelManager.update late-ring clock. Neither
        // V_int_run_count nor ObjectManager's independent local counter owns it.
        return levelManager == null ? 0 : levelManager.getFrameCounter() + 1;
    }

    private void resetNativeRingPhase() {
        attractedRingTargetCaptured = false;
        attractedRingTargetX = 0;
        attractedRingTargetY = 0;
        nativeRingPassBegun = false;
        nativeRingPassClock = 0;
        bindNativeSlots();
    }

    void beginNativeSlotPass() {
        nativeRingPassClock = nativeRingClock();
        nativeRingPassBegun = true; // even empty/truncated passes suppress late fallback
        while (attractedRingLimit > 0 && !attractedRings[attractedRingLimit - 1].active) attractedRingLimit--;
        ObjectManager objects = nativeSlotObjectManager();
        if (objects != null) for (int i = 0; i < attractedRingLimit; i++) {
            AttractedRing ring = attractedRings[i];
            if (ring.active && ring.objectSlotIndex >= 0
                    && objects.objectIdInSlot(ring.objectSlotIndex) >= 0) {
                // A real SST replacement owns its reservation. Retiring an old
                // external DTO must not release or clear that replacement.
                clearAttractedRing(ring);
            }
        }
    }

    /** Whether {@link #dispatchNativeSlot} can find a ring for this slot; reads no other state. */
    boolean reservesNativeSlot(int slot) {
        for (int i = 0; i < attractedRingLimit; i++) {
            AttractedRing ring = attractedRings[i];
            if (ring.active && !ring.slotAllocationPending && ring.objectSlotIndex == slot) return true;
        }
        return false;
    }

    void dispatchNativeSlot(int slot, com.openggf.game.PlayableEntity target, int cameraX) {
        if (!(target instanceof AbstractPlayableSprite player)) return;
        // loc_1A88C (sonic3k.asm:35763-35787) and loc_1A920
        // (sonic3k.asm:35821-35830) have no P1-dead gate: existing SSTs keep
        // moving, drawing and deleting while the player's death routine runs.
        for (AttractedRing ring : attractedRings) {
            if (!ring.active || ring.slotAllocationPending || ring.objectSlotIndex != slot) continue;
            boolean publishesTouch = !ring.collected;
            int bucket = ring.collected ? 1 : 2;
            if (updateAttractedRing(ring, player, nativeRingPassClock, cameraX)) {
                if (publishesTouch) {
                    // loc_1A8C6 (sonic3k.asm:35780-35787) publishes this
                    // slot after movement, including its in-place conversion.
                    ObjectManagerInternalAccess.publishAttractedRingTouchSlot(nativeSlotObjectManager(), slot);
                }
                // Draw_Sprite (sonic3k.asm:36171-36192) admits the pointer at
                // the genuine routine tail, spilling full lists through bucket 7.
                com.openggf.level.objects.NativeSpriteSubmissionAccess.submitSpilling(
                        nativeSlotObjectManager(), slot, bucket);
            }
            return;
        }
    }

    List<com.openggf.level.render.SpriteSlotEmission> legacyAttractedRenderEntries() {
        // Rejected admissions and unvisited tail slots must not receive a legacy
        // draw. The late resolver below still exposes all currently live rings.
        return nativeRingPassBegun
                || com.openggf.level.objects.NativeSpriteSubmissionAccess.nativePassPresent(nativeSlotObjectManager())
                ? List.of() : attractedRenderEntries();
    }

    /** The queue dereferences this frame's current reserved occupant, never a captured ring DTO. */
    com.openggf.level.render.SpriteSlotEmission resolveNativeSlot(int slot) {
        if (!ringsAllowed() || renderer == null) return null;
        for (int i = 0; i < attractedRingLimit; i++) {
            AttractedRing ring = attractedRings[i];
            if (ring.active && !ring.slotAllocationPending && ring.objectSlotIndex == slot)
                return attractedRenderEntry(ring);
        }
        return null;
    }

    /** Frozen native object-slot emissions; no placement or animation state changes while drawing. */
    List<com.openggf.level.render.SpriteSlotEmission> attractedRenderEntries() {
        if (!ringsAllowed() || renderer == null) return List.of();
        var entries = new ArrayList<com.openggf.level.render.SpriteSlotEmission>();
        for (AttractedRing ar : activeAttractedRingsInSlotOrder()) {
            var entry = attractedRenderEntry(ar);
            if (entry != null) entries.add(entry);
        }
        return entries;
    }

    private com.openggf.level.render.SpriteSlotEmission attractedRenderEntry(AttractedRing ar) {
        boolean awarded = ar.collected && ar.sparkleStartFrame != -1;
        int mapping = awarded ? attractedSparkleFrame(ar, 0) : ar.mappingFrame;
        if (mapping < 0) return null;
        int x = ar.x, y = ar.y;
        int slot = ar.objectSlotIndex >= 0 ? ar.objectSlotIndex : Integer.MAX_VALUE;
        // Obj_Attracted_Ring priority $100; AttractedRing_GiveRing writes $80.
        // Snapshot only render primitives; the queued lookup never retains ar.
        return new com.openggf.level.render.SpriteSlotEmission(slot, awarded ? 1 : 2, 0,
                () -> drawAttractedFrame(mapping, x, y));
    }

    private void drawAttractedFrame(int mapping, int x, int y) {
        GraphicsManager graphics = renderer.graphics;
        boolean high = graphics.getCurrentSpriteHighPriority();
        int mask = graphics.getCurrentSpriteTileOcclusionPaletteMask();
        graphics.setCurrentSpriteHighPriority(true);
        try { com.openggf.graphics.SpritePresentation.withLayer(graphics,
                com.openggf.graphics.SpritePresentation.Layer.RINGS, () -> renderer.drawFrameIndex(mapping, x, y)); }
        finally {
            graphics.setCurrentSpriteHighPriority(high);
            graphics.setCurrentSpriteTileOcclusionPaletteMask(mask);
        }
    }

    void drawAttracted(int frameCounter) {
        for (var entry : attractedRenderEntries()) entry.draw().run();
    }

    public void drawLostRings(int frameCounter) {
        // Per-ring Obj37 rendering now belongs to LostRingObjectInstance, the
        // same owner that advances per-ring physics. The legacy pool still owns
        // allocation/spawn bookkeeping during the cutover, but drawing it here
        // would render stale spawn-point positions.
    }

    /**
     * Draw a ring sprite at a specific position (for prize rings, etc.).
     * Uses the animated spin frame based on the frame counter.
     *
     * @param x            Screen X position (center of ring)
     * @param y            Screen Y position (center of ring)
     * @param frameCounter Current frame counter for animation
     */
    public void drawRingAt(int x, int y, int frameCounter) {
        if (!ringsAllowed() || renderer == null) {
            return;
        }
        int spinFrameIndex = stageRingFrame(frameCounter);
        renderer.drawFrameIndex(spinFrameIndex, x, y);
    }

    /**
     * Draw a ring sprite using an exact spin-frame index.
     * Used by spilled rings, whose display frame is driven by the shared
     * decelerating Ring_spill_anim_* state rather than a constant frame timer.
     */
    public void drawRingFrameAt(int x, int y, int spinFrameIndex) {
        if (!ringsAllowed() || renderer == null) {
            return;
        }
        int spinCount = renderer.getSpinFrameCount();
        if (spinCount <= 0) {
            return;
        }
        renderer.drawFrameIndex(Math.floorMod(spinFrameIndex, spinCount), x, y);
    }

    /**
     * Draw a sparkle animation at a specific position (for collected prize rings, etc.).
     * Calculates the sparkle frame based on elapsed frames since sparkle started.
     *
     * @param x                  Screen X position (center of sparkle)
     * @param y                  Screen Y position (center of sparkle)
     * @param sparkleFrameOffset Frame offset into sparkle animation (0 = first sparkle frame)
     */
    public void drawSparkleAt(int x, int y, int sparkleFrameOffset) {
        if (renderer == null || renderer.getSparkleFrameCount() <= 0) {
            return;
        }
        int frameIndex = renderer.getSparkleStartIndex() +
                (sparkleFrameOffset % renderer.getSparkleFrameCount());
        renderer.drawFrameIndex(frameIndex, x, y);
    }

    void drawLostRingSparkle(int x, int y, int elapsed) {
        if (renderer == null || renderer.getSparkleFrameCount() <= 0) return;
        int count = renderer.getSparkleFrameCount();
        int delay = renderer.getSparkleFrameDelay();
        int offset = elapsed / delay;
        // loc_1AC68 (sonic3k.asm:36254-36260) leaves mapping_frame alone.
        // loc_1A7D6 (sonic3k.asm:35705-35712) still draws it before the next pass deletes.
        if (elapsed == count * delay && renderer.spriteSheet.drawsLastSparkleOnAdvance()) {
            offset = count - 1;
        }
        if (offset < count) drawSparkleAt(x, y, offset);
    }

    /**
     * Check if ring rendering is available.
     */
    public boolean canRenderRings() {
        return renderer != null;
    }

    public void spawnLostRings(AbstractPlayableSprite player, int ringCount, int frameCounter) {
        lostRings.spawnLostRings(player, ringCount, frameCounter,
                player.getCentreX(), player.getCentreY(), -1);
    }

    /**
     * Ringfall full-inventory seam, reached through {@link RingManagerInternalAccess} rather
     * than the creator-facing API. It lifts Obj37_Init's $20 ceiling; rings past it are
     * slotless continuations of the native spill (see LostRingPool).
     */
    void spawnLostRingsBeyondNativeLimit(AbstractPlayableSprite player, int ringCount, int frameCounter) {
        lostRings.spawnLostRings(player, ringCount, frameCounter, player.getCentreX(), player.getCentreY(),
                new int[0], false, false, false, true);
    }

    public void spawnLostRings(AbstractPlayableSprite player, int ringCount, int frameCounter, int x, int y) {
        lostRings.spawnLostRings(player, ringCount, frameCounter, x, y, -1);
    }

    public void spawnLostRings(AbstractPlayableSprite player, int ringCount, int frameCounter,
                               int x, int y, int preallocatedFirstSlot) {
        lostRings.spawnLostRings(player, ringCount, frameCounter, x, y, preallocatedFirstSlot);
    }

    /**
     * S3K delayed-hurt bridge: the engine materializes pending Obj37 rings from
     * the post-player frame phase, after the normal object loop has already run.
     * ROM S3K allocates the Obj_Bouncing_Ring owner during the player slot and
     * then reaches the new Obj37 slots later in the same ExecuteObjects pass
     * (docs/skdisasm/sonic3k.asm:21101-21124, 35530-35656), so apply that first
     * Obj37 movement step immediately when the delayed spawn is flushed.
     */
    public void spawnLostRingsWithInitialObjectStep(AbstractPlayableSprite player, int ringCount,
                                                    int frameCounter, int x, int y,
                                                    int preallocatedFirstSlot) {
        int[] slots = preallocatedFirstSlot >= 0
                ? new int[] {preallocatedFirstSlot}
                : new int[0];
        lostRings.spawnLostRings(player, ringCount, frameCounter, x, y, slots,
                false, true);
    }

    public void spawnLostRingsWithInitialObjectStep(AbstractPlayableSprite player, int ringCount,
                                                    int frameCounter, int x, int y,
                                                    int[] preallocatedSlots,
                                                    boolean slotsFullyReserved) {
        spawnLostRingsWithInitialObjectStep(player, ringCount, frameCounter, x, y,
                preallocatedSlots, slotsFullyReserved, false);
    }

    public void spawnLostRingsWithInitialObjectStep(AbstractPlayableSprite player, int ringCount,
                                                    int frameCounter, int x, int y,
                                                    int[] preallocatedSlots,
                                                    boolean slotsFullyReserved,
                                                    boolean forceDeferredOwnerRingClear) {
        lostRings.spawnLostRings(player, ringCount, frameCounter, x, y,
                preallocatedSlots, slotsFullyReserved, true, forceDeferredOwnerRingClear);
    }

    /** Deferred-spill form of the Ringfall full-inventory seam. */
    void spawnLostRingsBeyondNativeLimitWithInitialObjectStep(AbstractPlayableSprite player, int ringCount,
                                                              int frameCounter, int x, int y,
                                                              int[] preallocatedSlots,
                                                              boolean slotsFullyReserved,
                                                              boolean forceDeferredOwnerRingClear) {
        lostRings.spawnLostRings(player, ringCount, frameCounter, x, y,
                preallocatedSlots, slotsFullyReserved, true, forceDeferredOwnerRingClear, true);
    }

    void spawnLayeredLostRingsWithInitialObjectStep(AbstractPlayableSprite player, int ringCount,
                                                    int frameCounter, int x, int y, int[] preallocatedSlots,
                                                    boolean slotsFullyReserved, boolean forceDeferredOwnerRingClear,
                                                    boolean beyondNativeLimit, int touchLayer) {
        lostRings.spawnLostRings(player, ringCount, frameCounter, x, y, preallocatedSlots,
                slotsFullyReserved, true, forceDeferredOwnerRingClear, beyondNativeLimit, null, touchLayer);
    }

    void admitNativeSpillOwner(AbstractPlayableSprite player, int ringCount, int ownerDeltaX16_16) {
        if (renderer == null) return;
        var objects = levelManager.getObjectManager();
        if (objects == null) return;
        int slot = objects.allocateDynamicSlot();
        if (slot < 0) return;
        // HurtCharacter claims one slot (sonic3k.asm:21101-21121).
        // loc_1A67A (sonic3k.asm:35588-35663) allocates the children on the owner's turn.
        // loc_1A7B0 (sonic3k.asm:35692-35696) publishes the resulting ring.
        var owner = LostRingObjectInstance.pendingSpillOwner(
                lostRings.objectId, player.getCentreX(), player.getCentreY(), Math.min(ringCount, 32),
                ownerDeltaX16_16);
        owner.captureNativeLossOwner(player);
        owner.setTouchLayer(com.openggf.game.internal.PlayerStageRoutines.captureLostRingTouchLayer(player));
        objects.spawnLostRingObjectAtSlot(owner, slot);
    }

    void spillFromPendingOwner(LostRingObjectInstance owner, AbstractPlayableSprite player, int ringCount,
                               int frameCounter, int x, int y) {
        // ObjLostRing_Init (Level/_Objects/Ring/Main.asm:332-345) reads the bank now. A pickup
        // can run between HurtPlayer and this slot. A configured Ringfall keeps its resolved limit.
        if (lostRings.spillAtOwnerTurn && player.getRingCount() > 0) {
            var source = com.openggf.game.session.WorldSessionPolicyAccess.getService(mutatorWorld,
                    com.openggf.game.mutators.GameplayMutatorPolicySource.class);
            var policy = source == null ? com.openggf.game.mutators.GameplayMutatorPolicy.STOCK : source.policy();
            if (!policy.ringfallFullInventory() && policy.ringfallPercent() == 100 && policy.ringfallCap() == 0) {
                ringCount = player.getRingCount();
            }
        }
        lostRings.spawnLostRings(player, ringCount, frameCounter, x, y, new int[0], false, false, false,
                false, owner, owner.touchLayer());
    }

    /** Shared spilled-ring spin owner feeding the LostRingObjectInstance object path. */
    public SpillAnimationState getSpillAnimationState() {
        return lostRings.spillAnimation;
    }

    public List<LostRing> getActiveLostRings() {
        return lostRings.getActiveRingsSnapshot();
    }

    public boolean areAllCollected() {
        return placement.areAllCollected();
    }

    public boolean isRenderable(RingSpawn ring, int frameCounter) {
        if (ring == null) {
            return false;
        }
        int index = placement.getSpawnIndex(ring);
        if (index < 0) {
            return false;
        }
        if (!placement.isCollected(index)) {
            return true;
        }
        int sparkleStartFrame = placement.getSparkleStartFrame(index);
        if (sparkleStartFrame < 0 || renderer == null || renderer.getSparkleFrameCount() <= 0) {
            return false;
        }
        int elapsed = frameCounter - sparkleStartFrame;
        if (elapsed < 0) {
            return true;
        }
        int sparkleFrameOffset = elapsed / renderer.getSparkleFrameDelay();
        if (sparkleFrameOffset >= renderer.getSparkleFrameCount()) {
            if (isCollectedAndSparkleDone(index, frameCounter)) {
                placement.clearSparkle(index);
            }
            return false;
        }
        return true;
    }

    public boolean isCollected(RingSpawn ring) {
        if (ring == null) {
            return false;
        }
        int index = placement.getSpawnIndex(ring);
        return placement.isCollected(index);
    }

    /**
     * Checks whether a ring at the given position has been collected.
     * Used by Sonic1RingInstance to detect collection
     * without any frame counter dependency.
     */
    public boolean isRingCollected(int x, int y) {
        int index = placement.findSpawnIndex(x, y);
        return index >= 0 && placement.isCollected(index);
    }

    public int getSparkleStartFrame(RingSpawn ring) {
        if (ring == null) {
            return -1;
        }
        int index = placement.getSpawnIndex(ring);
        return placement.getSparkleStartFrame(index);
    }

    /**
     * ROM parity: checks whether a ring at the given position has been collected
     * AND its sparkle animation has finished (equivalent to ROM's DeleteObject
     * call at the end of Ring_Sparkle).
     * <p>
     * Used by Sonic1RingInstance to free SST slots at the correct time,
     * matching the ROM's slot lifecycle where a ring's slot is freed only after
     * the sparkle animation completes.
     *
     * @param x            ring X position
     * @param y            ring Y position
     * @param frameCounter current frame counter
     * @return true if the ring was collected and sparkle has finished
     */
    public boolean isCollectedAndSparkleDone(int x, int y, int frameCounter) {
        int index = placement.findSpawnIndex(x, y);
        return isCollectedAndSparkleDone(index, frameCounter);
    }

    public boolean isCollectedAndSparkleDone(RingSpawn ring, int frameCounter) {
        if (ring == null) {
            return false;
        }
        int index = placement.getSpawnIndex(ring);
        return isCollectedAndSparkleDone(index, frameCounter);
    }

    private boolean isCollectedAndSparkleDone(int index, int frameCounter) {
        if (index < 0 || !placement.isCollected(index)) {
            return false;
        }
        int sparkleStart = placement.getSparkleStartFrame(index);
        if (sparkleStart < 0) {
            // Sparkle already cleared (or no sparkle) — collection is done
            return true;
        }
        if (renderer == null || renderer.getSparkleFrameCount() <= 0) {
            return true;
        }
        int elapsed = frameCounter - sparkleStart;
        // ROM parity: Ani_Ring sparkle uses its own delay byte (5 in S1 = 6 VBlanks/frame
        // via AnimateSprite), distinct from SynchroAnimate's spin rate (8 VBlanks/frame).
        // sparkleStart is the first Ring_Sparkle execution, rather than the
        // ReactToItem collection frame. At frameCount × delay executions the
        // next Ring_Delete dispatch frees the SST slot on this update.
        int sparkleDelay = renderer.getSparkleFrameDelay();
        int totalDuration = renderer.getSparkleFrameCount() * sparkleDelay + 1;
        return elapsed >= totalDuration;
    }

    public PatternSpriteRenderer.FrameBounds getSpinBounds() {
        if (spinBounds == null) {
            spinBounds = renderer != null ? renderer.getSpinBounds() : new PatternSpriteRenderer.FrameBounds(0, 0, 0, 0);
        }
        return spinBounds;
    }

    public PatternSpriteRenderer.FrameBounds getFrameBounds(int frameCounter) {
        if (renderer == null) {
            return new PatternSpriteRenderer.FrameBounds(0, 0, 0, 0);
        }
        return renderer.renderer.getFrameBoundsForIndex(stageRingFrame(frameCounter));
    }

    public int getSparkleStartIndex() {
        return renderer != null ? renderer.getSparkleStartIndex() : 0;
    }

    public int getSparkleFrameCount() {
        return renderer != null ? renderer.getSparkleFrameCount() : 0;
    }

    public int getFrameDelay() {
        return renderer != null ? renderer.getFrameDelay() : 1;
    }

    public int getSparkleFrameDelay() {
        return renderer != null ? renderer.getSparkleFrameDelay() : 1;
    }

    public void drawFrameIndex(int frameIndex, int originX, int originY) {
        if (renderer != null) {
            renderer.drawFrameIndex(frameIndex, originX, originY);
        }
    }

    public boolean hasRenderer() {
        return renderer != null;
    }

    public Collection<RingSpawn> getActiveSpawns() {
        return ringsAllowed() ? placement.getActiveSpawns() : List.of();
    }

    /**
     * Resolves the canonical {@link RingSpawn} reference tracked by this manager for
     * the given coordinates, or {@code null} if no ring spawn exists there.
     * <p>
     * Recreate paths (e.g. rewind/checkpoint restore) must reuse this reference
     * rather than constructing a fresh {@code new RingSpawn(x, y)}: {@link
     * AbstractPlacementManager#getSpawnIndex} keys spawns by identity ({@code
     * IdentityHashMap}), so an equal-but-different instance always misses that
     * fast path and permanently falls back to the equals-based linear scan
     * (logging a warning on every lookup for the rest of the ring's lifetime).
     */
    public RingSpawn resolveCanonicalSpawn(int x, int y) {
        int index = placement.findSpawnIndex(x, y);
        return index >= 0 ? placement.getAllSpawns().get(index) : null;
    }

    int spawnIndexForRewind(RingSpawn spawn) {
        return placement.getSpawnIndex(spawn);
    }

    RingSpawn resolveSpawnForRewind(RingSpawn value, int index) {
        List<RingSpawn> spawns = placement.getAllSpawns();
        if (index >= 0 && index < spawns.size() && spawns.get(index).equals(value)) {
            return spawns.get(index);
        }
        // Unregistered recipes and capture without a manager remain supported.
        // Full placement values include persisted IDs; coordinate lookup would
        // collapse distinct placements. The normal collection lookup also defines
        // compatibility for caller-supplied equal, noncanonical records.
        int reboundIndex = placement.getSpawnIndex(value);
        return reboundIndex >= 0 ? spawns.get(reboundIndex) : value;
    }

    private boolean addAttractedRing(int sourceIndex, int x, int y) {
        for (int i = 0; i < attractedRings.length; i++) {
            AttractedRing ar = attractedRings[i];
            if (!ar.active) {
                ObjectManager objectManager = levelManager != null ? levelManager.getObjectManager() : null;
                // Test_Ring_Collisions_AttractRing runs from the player's SST inside
                // Process_Sprites, after Load_Sprites has filled first-free slots
                // (sonic3k.asm:7916-7926). The engine runs the player before the
                // object load, so reserve the SST after that load instead.
                boolean deferSlot = objectManager != null;
                int objectSlotIndex = -1;
                if (deferSlot && !objectManager.hasFreeDynamicSlotForDeferredAllocation(
                        pendingAttractedRingSlotCount())) {
                    return false;
                }
                ar.slotAllocationPending = deferSlot;
                ar.sourceIndex = sourceIndex;
                ar.x = x;
                ar.y = y;
                ar.xSub = 0;
                ar.ySub = 0;
                ar.xVel = 0;
                ar.yVel = 0;
                ar.objectSlotIndex = objectSlotIndex;
                ar.collected = false;
                ar.sparkleStartFrame = -1;
                ar.mappingFrame = 0;
                ar.animationFrameTimer = 0;
                ar.sparkleAnimationFrame = 0;
                ar.active = true;
                attractedRingLimit = Math.max(attractedRingLimit, i + 1);
                return true;
            }
        }
        return false;
    }

    /**
     * ROM: AttractedRing_Move (sonic3k.asm:35835-35880).
     * Per-axis acceleration of $30 subpixels/frame². When the ring's velocity
     * opposes the direction to the player, acceleration is 4× stronger to
     * reverse quickly. Position updated via MoveSprite2 (velocity→subpixel).
     */
    private void updateAttractedRings(AbstractPlayableSprite player, int frameCounter, int cameraX) {
        for (AttractedRing ring : activeAttractedRingsInSlotOrder()) {
            if (ring.active) updateAttractedRing(ring, player, frameCounter, cameraX);
        }
    }

    /** One native SST routine; true only when its actual tail calls Draw_Sprite. */
    private boolean updateAttractedRing(AttractedRing ar, AbstractPlayableSprite player, int frameCounter, int cameraX) {
        ObjectManager objectManager = nativeSlotObjectManager();
        var fieldMode = ringFieldMode();
        boolean lightningShieldActive = fieldMode != null || lightningShieldEnabled(player)
                && player.getShieldType() == ShieldType.LIGHTNING;

        if (updateCollectedAttractedRing(ar, player, frameCounter)) return ar.active;

        boolean hasSlotTarget = objectManager != null
                && objectManager.hasPlayerCentreAtObjectSlotStart(ar.objectSlotIndex);
        int pcx = hasSlotTarget
                ? objectManager.getPlayerCentreXAtObjectSlotStart(ar.objectSlotIndex)
                : attractedRingTargetCaptured ? attractedRingTargetX : player.getCentreX();
        int pcy = hasSlotTarget
                ? objectManager.getPlayerCentreYAtObjectSlotStart(ar.objectSlotIndex)
                : attractedRingTargetCaptured ? attractedRingTargetY : player.getCentreY();

        if (fieldMode == com.openggf.mods.mutators.ObjectFieldPolicy.Mode.REPEL) {
            pcx = ar.x + Integer.signum(ar.x - pcx) * 96;
            pcy = ar.y + Integer.signum(ar.y - pcy) * 96;
        } else if (fieldMode == com.openggf.mods.mutators.ObjectFieldPolicy.Mode.ORBIT) {
            int phase = (frameCounter * 2 + ar.sourceIndex * 32) & 0xFF;
            pcx += com.openggf.physics.TrigLookupTable.cosHex(phase) * 40 >> 8;
            pcy += com.openggf.physics.TrigLookupTable.sinHex(phase) * 40 >> 8;
        }

        // --- X axis acceleration (AttractedRing_Move) ---
        int accelX = ATTRACT_ACCEL;
        if (Integer.compareUnsigned(pcx & 0xFFFF, ar.x & 0xFFFF) >= 0) {
            // Player is right of ring: accelerate right (+)
            if (ar.xVel < 0) {
                // Moving wrong way: 4× to reverse
                accelX *= 4;
            }
        } else {
            // Player is left of ring: accelerate left (-)
            accelX = -accelX;
            if (ar.xVel >= 0) {
                accelX *= 4;
            }
        }
        ar.xVel = (short) (ar.xVel + accelX);

        // --- Y axis acceleration ---
        int accelY = ATTRACT_ACCEL;
        if (Integer.compareUnsigned(pcy & 0xFFFF, ar.y & 0xFFFF) >= 0) {
            if (ar.yVel < 0) {
                accelY *= 4;
            }
        } else {
            accelY = -accelY;
            if (ar.yVel >= 0) {
                accelY *= 4;
            }
        }
        ar.yVel = (short) (ar.yVel + accelY);

        if (fieldMode != null) {
            ar.xVel = Math.clamp(ar.xVel, -0x300, 0x300);
            ar.yVel = Math.clamp(ar.yVel, -0x300, 0x300);
        }

        // --- MoveSprite2: apply velocity to position (subpixel precision) ---
        int xLong = (ar.x << 16) | (ar.xSub & 0xFFFF);
        xLong += ar.xVel << 8;
        ar.x = (short) (xLong >> 16);
        ar.xSub = xLong & 0xFFFF;

        int yLong = (ar.y << 16) | (ar.ySub & 0xFFFF);
        yLong += ar.yVel << 8;
        ar.y = (short) (yLong >> 16);
        ar.ySub = yLong & 0xFFFF;

        boolean nativeLightningRing = lightningShieldEnabled(player);
        boolean convertToBouncer = !lightningShieldActive;
        if (nativeLightningRing && convertToBouncer) {
            // loc_1A88C (sonic3k.asm:35763-35778) writes the routine2
            // code pointer and spill counter before animation and range deletion.
            // Stage that transition here; install the Java owner only if the
            // same native invocation survives its following range check.
            lostRings.spillAnimation.restartCounter();
        }

        advanceAttractedRingSpin(ar);

        if (attractedRingOutsideObjectWindow(ar, cameraX)) {
            deactivateAttractedRing(ar);
            return false;
        } else if (convertToBouncer) {
            boolean drawable = objectManager != null && ar.objectSlotIndex >= 0;
            convertAttractedRingToBouncingRing(ar, nativeLightningRing);
            return drawable;
        }
        return true;
    }

    /**
     * ROM loc_1A88C changes an active Obj_Attracted_Ring into
     * Obj_Bouncing_Ring routine 2 after movement when Player 1 no longer has a
     * lightning shield. The same SST slot and full motion state are retained.
     */
    private void convertAttractedRingToBouncingRing(AttractedRing ar, boolean nativeLightningRing) {
        ObjectManager objectManager = levelManager != null ? levelManager.getObjectManager() : null;
        if (objectManager == null || ar.objectSlotIndex < 0) {
            deactivateAttractedRing(ar);
            return;
        }

        int slotIndex = ar.objectSlotIndex;
        int phaseOffset = RingManagerInternalAccess.spillPhaseForSlot(objectManager, slotIndex);
        if (!nativeLightningRing) lostRings.spillAnimation.restartCounter();
        LostRingObjectInstance bouncingRing = nativeLightningRing
                ? LostRingObjectInstance.fromAttractedRing(ar.x, ar.y, ar.xSub, ar.ySub, ar.xVel, ar.yVel,
                        phaseOffset, lostRings.spillAnimation, new LostRingRenderState(2, ar.mappingFrame, true))
                : LostRingObjectInstance.fromAttractedRing(ar.x, ar.y, ar.xSub, ar.ySub, ar.xVel, ar.yVel,
                        phaseOffset, lostRings.spillAnimation);

        // The native object changes code pointer in place; keep the reservation
        // while transferring ownership from the subsystem-backed attracted ring
        // to the dynamic Obj37 object.
        clearAttractedRing(ar);
        objectManager.spawnLostRingObjectAtSlot(bouncingRing, slotIndex);
    }

    private static boolean attractedRingOutsideObjectWindow(AttractedRing ring, int cameraX) {
        int coarseBack = (cameraX - 0x80) & 0xFF80;
        int coarseRingX = ring.x & 0xFF80;
        int unsignedDelta = (coarseRingX - coarseBack) & 0xFFFF;
        return unsignedDelta > 0x280;
    }

    private List<AttractedRing> activeAttractedRingsInSlotOrder() {
        List<AttractedRing> active = new ArrayList<>();
        for (int i = 0; i < attractedRingLimit; i++) {
            AttractedRing ring = attractedRings[i];
            if (ring.active) {
                active.add(ring);
            }
        }
        active.sort(Comparator.comparingInt(
                ring -> ring.objectSlotIndex >= 0 ? ring.objectSlotIndex : Integer.MAX_VALUE));
        return active;
    }

    private boolean attractedRingOverlapsPlayerTouchBox(AttractedRing ar, AbstractPlayableSprite player) {
        int playerLeft = player.getCentreX() - 8;
        int playerTopHalf = Math.max(0, player.getYRadius() - 3);
        int playerTop = player.getCentreY() - playerTopHalf;
        return ringOverlapsPlayer(
                playerLeft,
                playerTop,
                playerTopHalf * 2,
                0x10,
                ar.x,
                ar.y,
                ATTRACT_TOUCH_RADIUS,
                ATTRACT_TOUCH_RADIUS);
    }

    private boolean hasActiveAttractedRings() {
        for (int i = 0; i < attractedRingLimit; i++) {
            AttractedRing ar = attractedRings[i];
            if (ar.active) {
                return true;
            }
        }
        return false;
    }

    /** Runs the accepted/spinning -> GiveRing -> in-place sparkle owner phase. */
    private boolean updateCollectedAttractedRing(AttractedRing ring,
                                                 AbstractPlayableSprite player, int frameCounter) {
        if (!ring.collected) return false;
        if (ring.sparkleStartFrame == -1) {
            // Native $1A900 clears touch flags, then $1A910 (6100FC84) calls
            // GiveRing $1A596, which writes GLOBAL Ring_count even for a P2
            // acceptance. The update player supplies that same world ledger;
            // no collector reference or policy attribution is reconstructed here.
            ring.sparkleStartFrame = frameCounter;
            player.addRings(1);
            playRingAcquisitionSound();
        }
        // loc_1A920 falls through into Animate_Sprite in the award pass, using
        // the existing timer/mapping bytes. No movement runs after acceptance.
        if (advanceAttractedRingSparkle(ring)) deactivateAttractedRing(ring);
        return true;
    }

    private int attractedSparkleFrame(AttractedRing ar, int frameCounter) {
        if (!ar.collected || ar.sparkleStartFrame == -1 || renderer == null) {
            return -1;
        }
        return ar.mappingFrame;
    }

    private static void advanceAttractedRingSpin(AttractedRing ar) {
        ar.animationFrameTimer = (ar.animationFrameTimer - 1) & 0xFF;
        if ((byte) ar.animationFrameTimer < 0) {
            ar.animationFrameTimer = 3;
            ar.mappingFrame = (ar.mappingFrame + 1) & 3;
        }
    }

    /**
     * Runs one pass of {@code Animate_Sprite(Ani_RingSparkle)} for the attracted
     * ring's in-place routine transition. The preceding attract routine owns the
     * same SST bytes, so its custom {@code anim_frame_timer} value must carry into
     * the sparkle instead of starting a fresh elapsed-time animation.
     */
    private boolean advanceAttractedRingSparkle(AttractedRing ar) {
        if (renderer == null || renderer.getSparkleFrameCount() <= 0) {
            return true;
        }
        if (ar.sparkleAnimationFrame > renderer.getSparkleFrameCount()) {
            // loc_1A934 runs on the object slot pass after $FC increments routine.
            return true;
        }
        int previousTimer = ar.animationFrameTimer & 0xFF;
        ar.animationFrameTimer = (previousTimer - 1) & 0xFF;
        if (previousTimer != 0) {
            return false;
        }

        // loc_1AC00 (sonic3k.asm:36206-36215) reloads the script byte on
        // underflow. A reload of 5 holds the mapping for six object passes.
        ar.animationFrameTimer = renderer.spriteSheet.getSparkleTimerReload();
        if (ar.sparkleAnimationFrame >= renderer.getSparkleFrameCount()) {
            ar.sparkleAnimationFrame++;
            return false; // $FC advances routine; the next object pass deletes.
        }
        ar.mappingFrame = renderer.getSparkleStartIndex() + ar.sparkleAnimationFrame;
        ar.sparkleAnimationFrame++;
        return false;
    }

    /**
     * Frees attracted rings whose sparkle finished on an earlier pass, so their
     * {@code loc_1A934} {@code Delete_Current_Sprite} has already cleared the SST
     * by the time a later fixed slot (the lightning shield after
     * {@code Dynamic_object_RAM}) calls {@code AllocateObject} in the same frame
     * loc_1A920 (sonic3k.asm:35821-35830). This sweep remains only for the legacy late
     * update; actual native slot dispatch owns its own deletion point.
     */
    public void releaseAttractedRingsDeletingThisPass() {
        // With native dispatch, $FC still draws on this pass and the following
        // slot invocation deletes. The old pre-late-update sweep cannot run now.
        if (nativeRingPassBegun && nativeRingPassClock == nativeRingClock()) return;
        if (renderer == null || renderer.getSparkleFrameCount() <= 0) {
            return;
        }
        for (int i = 0; i < attractedRingLimit; i++) {
            AttractedRing ar = attractedRings[i];
            if (ar.active && ar.collected && ar.sparkleStartFrame != -1
                    && ar.sparkleAnimationFrame > renderer.getSparkleFrameCount()) {
                deactivateAttractedRing(ar);
            }
        }
    }

    private int pendingAttractedRingSlotCount() {
        int count = 0;
        for (AttractedRing ar : attractedRings) {
            if (ar.active && ar.slotAllocationPending) {
                count++;
            }
        }
        return count;
    }

    /**
     * Reserves the SSTs of rings attracted during this frame's player step, in
     * attraction order, once the object load has taken its first-free slots.
     */
    public void assignPendingAttractedRingSlots() {
        ObjectManager objectManager = levelManager != null ? levelManager.getObjectManager() : null;
        if (objectManager == null) {
            return;
        }
        for (int i = 0; i < attractedRingLimit; i++) {
            AttractedRing ar = attractedRings[i];
            if (!ar.active || !ar.slotAllocationPending) {
                continue;
            }
            ar.slotAllocationPending = false;
            ar.objectSlotIndex = objectManager.allocateDynamicSlot();
        }
    }

    private void releaseAttractedRingSlots() {
        for (AttractedRing ar : attractedRings) {
            deactivateAttractedRing(ar);
        }
    }

    private void deactivateAttractedRing(AttractedRing ar) {
        if (ar == null) {
            return;
        }
        ObjectManager objectManager = levelManager != null ? levelManager.getObjectManager() : null;
        if (objectManager != null && ar.objectSlotIndex >= 0
                && objectManager.objectIdInSlot(ar.objectSlotIndex) < 0) {
            objectManager.releaseDynamicSlot(ar.objectSlotIndex);
        }
        clearAttractedRing(ar);
    }

    private static void clearAttractedRing(AttractedRing ar) {
        ar.active = false;
        ar.sourceIndex = 0;
        ar.x = 0;
        ar.y = 0;
        ar.xSub = 0;
        ar.ySub = 0;
        ar.xVel = 0;
        ar.yVel = 0;
        ar.objectSlotIndex = -1;
        ar.slotAllocationPending = false;
        ar.collected = false;
        ar.sparkleStartFrame = -1;
        ar.mappingFrame = 0;
        ar.animationFrameTimer = 0;
        ar.sparkleAnimationFrame = 0;
        ar.listedForTouchThisFrame = false;
    }

    // --- RewindSnapshottable<RingSnapshot> ---

    @Override
    public String key() {
        return "rings";
    }

    @Override
    public RingSnapshot capture() {
        // --- RingPlacement state ---
        long[] collectedWords = placement.collected.toLongArray();
        List<RingSnapshot.SparkleEntry> sparkleTimers = new ArrayList<>();
        for (int i = 0; i < placement.sparkleStartFrames.length; i++) {
            int startFrame = placement.sparkleStartFrames[i];
            if (startFrame != RingPlacement.NO_SPARKLE) {
                sparkleTimers.add(new RingSnapshot.SparkleEntry(i, startFrame));
            }
        }
        int cursorIndex = placement.cursorIndex;
        int lastCameraCoordinate = placement.lastCameraCoordinate;
        int[] activeSpawnIndices = placement.snapshotActiveSpawnIndices();

        // --- Shared spilled-ring spin owner ---
        // Per-ring lost-ring state is no longer snapshotted here: physics runs in the
        // object exec loop and each LostRingObjectInstance round-trips via the generic
        // field capture + LostRingObjectInstance generic recreate. Only the small GLOBAL spin
        // (Ring_spill_anim_counter/accum/frame) is captured, via SpillAnimationState.
        int[] spin = lostRings.spillAnimation.snapshot();

        // --- AttractedRing state ---
        List<RingSnapshot.AttractedRingEntry> atEntries = new ArrayList<>();
        for (int i = 0; i < attractedRingLimit; i++) {
            AttractedRing ar = attractedRings[i];
            if (!ar.active) {
                continue;
            }
            atEntries.add(ar.snapshot(i));
        }

        return new RingSnapshot(
                collectedWords,
                sparkleTimers.toArray(RingSnapshot.SparkleEntry[]::new),
                cursorIndex,
                lastCameraCoordinate,
                activeSpawnIndices,
                0,                // lostRingActiveCount: per-ring pool retired (object loop owns rings)
                spin[0],          // spillAnimCounter
                spin[1],          // spillAnimAccum
                spin[2],          // spillAnimFrame
                0,                // lostRingFrameCounter: retired with per-ring physics
                new RingSnapshot.LostRingEntry[0],
                atEntries.toArray(RingSnapshot.AttractedRingEntry[]::new));
    }

    @Override
    public void restore(RingSnapshot snap) {
        // --- RingPlacement ---
        placement.collected.clear();
        placement.collected.or(snap.collected());
        Arrays.fill(placement.sparkleStartFrames, RingPlacement.NO_SPARKLE);
        RingSnapshot.SparkleEntry[] snapSparkles = snap.sparkleTimers();
        for (RingSnapshot.SparkleEntry entry : snapSparkles) {
            int ringIndex = entry.ringIndex();
            if (ringIndex >= 0 && ringIndex < placement.sparkleStartFrames.length) {
                placement.sparkleStartFrames[ringIndex] = entry.startFrame();
            }
        }
        placement.cursorIndex = snap.placementCursorIndex();
        // The existing snapshot slot holds the active axis of this level's ring table.
        placement.lastCameraCoordinate = snap.placementLastCameraX();
        placement.restoreActiveSpawnIndices(snap.activeSpawnIndices());

        // --- Shared spilled-ring spin owner ---
        // Only the GLOBAL spin is restored here; the spilled rings themselves are
        // dynamic objects recreated via LostRingObjectInstance generic recreate. The legacy
        // per-ring ringPool restore is retired with the per-ring physics loop.
        lostRings.spillAnimation.restore(new int[] {
                snap.spillAnimCounter(), snap.spillAnimAccum(), snap.spillAnimFrame() });

        // --- AttractedRings ---
        // ObjectManager restores its owned SST reservations before this adapter;
        // attracted-ring reservations are excluded from that snapshot and rebuilt
        // below. Clear future ring records without releasing their old numeric slots:
        // those SSTs may now belong to restored objects. Normal deletion/reset still
        // releases live reservations (ROM Obj_Attracted_Ring / Delete_Current_Sprite).
        // Rewind has no ROM counterpart; its bookkeeping must preserve the restored
        // AllocateObject first-free scan rather than freeing slots from the future.
        for (AttractedRing ring : attractedRings) {
            clearAttractedRing(ring);
        }
        for (var entry : snap.attractedRings()) {
            restoreAttractedRing(entry, 0, 0);
        }
        resetNativeRingPhase();
    }

    void inheritAttractedRings(RingManager previous, SeamlessLevelTransitionRequest request) {
        if (previous == null || request == null || request.objectSurvivalPolicy()
                != SeamlessLevelTransitionRequest.ObjectSurvivalPolicy.ALL_LIVE_SST) return;
        // ScreenEvents can rebuild the manager after this pass already moved
        // the ring. Leave Load_Rings free to re-window the new placement, but
        // keep the completed slot walk visible to the late update.
        nativeRingPassBegun = previous.nativeRingPassBegun;
        nativeRingPassClock = previous.nativeRingPassClock;
        // Once attracted, a ring lives in a dynamic world-space slot, independent of
        // the source placement list. Offset_ObjectsDuringTransition changes only
        // the position words (sonic3k.asm:104212-104227), including during a sparkle.
        for (int i = 0; i < previous.attractedRings.length; i++) {
            AttractedRing ring = previous.attractedRings[i];
            if (!ring.active || ring.objectSlotIndex < 0) continue;
            boolean offset = request.shouldApplyRomWorldOffset(ring.objectSlotIndex, true, true);
            restoreAttractedRing(ring.snapshot(i), offset ? request.playerOffsetX() : 0,
                    offset ? request.playerOffsetY() : 0);
        }
    }

    private void restoreAttractedRing(RingSnapshot.AttractedRingEntry entry, int dx, int dy) {
        int slotIndex = entry.slotIndex();
        if (slotIndex < 0 || slotIndex >= attractedRings.length) return;
        AttractedRing ar = attractedRings[slotIndex];
        int objectSlotIndex = restoreAttractedRingObjectSlot(entry);
        ar.active = entry.active() && (entry.objectSlotIndex() < 0 || objectSlotIndex >= 0);
        attractedRingLimit = Math.max(attractedRingLimit, slotIndex + 1);
        ar.sourceIndex = entry.sourceIndex();
        ar.x = (short) (entry.x() + dx);
        ar.y = (short) (entry.y() + dy);
        ar.xSub = entry.xSub() & 0xFFFF;
        ar.ySub = entry.ySub() & 0xFFFF;
        ar.xVel = (short) entry.xVel();
        ar.yVel = (short) entry.yVel();
        ar.objectSlotIndex = objectSlotIndex;
        ar.collected = ar.active && entry.collected();
        ar.sparkleStartFrame = entry.sparkleStartFrame();
        ar.mappingFrame = entry.mappingFrame();
        ar.animationFrameTimer = entry.animationFrameTimer();
        ar.sparkleAnimationFrame = entry.sparkleAnimationFrame();
    }

    private int restoreAttractedRingObjectSlot(RingSnapshot.AttractedRingEntry entry) {
        if (!entry.active() || entry.objectSlotIndex() < 0) {
            return entry.objectSlotIndex();
        }
        ObjectManager objectManager = levelManager != null ? levelManager.getObjectManager() : null;
        if (objectManager == null) {
            return entry.objectSlotIndex();
        }
        return objectManager.reserveDynamicSlot(entry.objectSlotIndex()) ? entry.objectSlotIndex() : -1;
    }

    private static final class AttractedRing {
        int sourceIndex;
        int x, y;
        int xSub, ySub;    // subpixel fraction (ROM: x_sub/y_sub, lower word of position long)
        int xVel, yVel;    // velocity in subpixels/frame (ROM: x_vel/y_vel, 16-bit signed)
        int objectSlotIndex = -1;
        boolean slotAllocationPending;
        // collected + start=-1 is accepted/pending; a non-sentinel start is sparkle.
        boolean collected;
        int sparkleStartFrame = -1;
        int mappingFrame;
        int animationFrameTimer;
        int sparkleAnimationFrame;
        boolean listedForTouchThisFrame;
        boolean active;

        RingSnapshot.AttractedRingEntry snapshot(int index) {
            return new RingSnapshot.AttractedRingEntry(active, sourceIndex, x, y,
                    xSub, ySub, xVel, yVel, index, objectSlotIndex, collected, sparkleStartFrame,
                    mappingFrame, animationFrameTimer, sparkleAnimationFrame);
        }
    }

    private static final class RingPlacement extends AbstractPlacementManager<RingSpawn> {
        private static final int EXTRA_AHEAD = 0x140; // 320; native -> 0x280 window
        private static final int UNLOAD_BEHIND = 0x300;
        private static final int RAW_WINDOW_MARGIN = 0x08;
        private static final int VERTICAL_WINDOW_HEIGHT = 0xF0;
        private static final int NO_SPARKLE = -1;

        private final boolean useRawCameraWindow;
        private final boolean vertical;
        private final BitSet collected = new BitSet();
        private int[] activeIndices = new int[256];
        private int activeIndexCount;
        private final BitSet activeIndexMembership = new BitSet();
        private int[] sparkleStartFrames;
        private int cursorIndex = 0;
        private int lastCameraCoordinate = Integer.MIN_VALUE;
        private long[] coordinateKeys;
        private int[] coordinateIndices;
        private boolean[] coordinateOccupied;

        private RingPlacement(List<RingSpawn> spawns, boolean useRawCameraWindow, boolean vertical) {
            super(vertical ? List.of() : sortedByX(spawns), EXTRA_AHEAD, UNLOAD_BEHIND,
                    com.openggf.level.spawn.PlacementViewportWidth::simulation);
            this.useRawCameraWindow = useRawCameraWindow;
            this.vertical = vertical;
            if (vertical) {
                setStoredOrder(true);
                replaceSpawns(sortedByY(spawns));
            }
            this.sparkleStartFrames = new int[this.spawns.size()];
            Arrays.fill(this.sparkleStartFrames, NO_SPARKLE);
            rebuildCoordinateIndex();
        }

        /** Replaces spawns and resets all collection/sparkle state. */
        private void replaceSpawnsAndReset(List<RingSpawn> newSpawns) {
            replaceSpawns(vertical ? sortedByY(newSpawns) : sortedByX(newSpawns));
            clearActiveIndices();
            collected.clear();
            sparkleStartFrames = new int[this.spawns.size()];
            Arrays.fill(sparkleStartFrames, NO_SPARKLE);
            rebuildCoordinateIndex();
            cursorIndex = 0;
            lastCameraCoordinate = Integer.MIN_VALUE;
        }

        private void rebuildCoordinateIndex() {
            int capacity = 8;
            while (capacity < spawns.size() * 2) capacity <<= 1;
            coordinateKeys = new long[capacity];
            coordinateIndices = new int[capacity];
            coordinateOccupied = new boolean[capacity];
            int mask = capacity - 1;
            for (int index = 0; index < spawns.size(); index++) {
                RingSpawn spawn = spawns.get(index);
                long key = coordinateKey(spawn.x(), spawn.y());
                int slot = hashCoordinate(key) & mask;
                while (coordinateOccupied[slot]) {
                    if (coordinateKeys[slot] == key) break; // first duplicate is canonical
                    slot = (slot + 1) & mask;
                }
                if (!coordinateOccupied[slot]) {
                    coordinateOccupied[slot] = true;
                    coordinateKeys[slot] = key;
                    coordinateIndices[slot] = index;
                }
            }
        }

        private static List<RingSpawn> sortedByX(List<RingSpawn> spawns) {
            // Ring pointer scans and binary searches require full-X ordering,
            // including editor input. The parent's stable chunk sort preserves
            // this order; object placement keeps its separate ROM table order.
            List<RingSpawn> sorted = new ArrayList<>(spawns);
            sorted.sort(Comparator.comparingInt(RingSpawn::x));
            return sorted;
        }

        private static List<RingSpawn> sortedByY(List<RingSpawn> spawns) {
            // Restore the ROM's order for equal Y after the ring decoder's X sort.
            List<RingSpawn> sorted = new ArrayList<>(spawns);
            sorted.sort(Comparator.comparingInt(RingSpawn::y).thenComparingInt(RingSpawn::placementId));
            return sorted;
        }

        private int findSpawnIndex(int x, int y) {
            long key = coordinateKey(x, y);
            int mask = coordinateKeys.length - 1;
            int slot = hashCoordinate(key) & mask;
            while (coordinateOccupied[slot]) {
                if (coordinateKeys[slot] == key) return coordinateIndices[slot];
                slot = (slot + 1) & mask;
            }
            return -1;
        }

        private static long coordinateKey(int x, int y) {
            return ((long) x << 32) ^ (y & 0xFFFF_FFFFL);
        }

        private static int hashCoordinate(long key) {
            key ^= key >>> 33;
            key *= 0xff51afd7ed558ccdl;
            key ^= key >>> 33;
            return (int) key;
        }

        private void reset(int cameraCoordinate) {
            clearActiveIndices();
            collected.clear();
            Arrays.fill(sparkleStartFrames, NO_SPARKLE);
            cursorIndex = 0;
            lastCameraCoordinate = cameraCoordinate;
            refreshWindow(cameraCoordinate);
        }

        private boolean isCollected(int index) {
            return index >= 0 && collected.get(index);
        }

        private void markCollected(int index) {
            if (index >= 0) {
                collected.set(index);
            }
        }

        private int getSparkleStartFrame(int index) {
            if (index < 0 || index >= sparkleStartFrames.length) {
                return NO_SPARKLE;
            }
            return sparkleStartFrames[index];
        }

        private void setSparkleStartFrame(int index, int startFrame) {
            if (index < 0 || index >= sparkleStartFrames.length) {
                return;
            }
            sparkleStartFrames[index] = startFrame;
        }

        private void clearSparkle(int index) {
            if (index < 0 || index >= sparkleStartFrames.length) {
                return;
            }
            sparkleStartFrames[index] = NO_SPARKLE;
        }

        private void update(int cameraCoordinate) {
            if (spawns.isEmpty()) {
                return;
            }
            if (lastCameraCoordinate == Integer.MIN_VALUE) {
                reset(cameraCoordinate);
                return;
            }

            int delta = cameraCoordinate - lastCameraCoordinate;
            if (vertical) {
                if (delta != 0) refreshWindow(cameraCoordinate);
            } else if (delta < 0 || delta > (getLoadAhead() + getUnloadBehind())) {
                refreshWindow(cameraCoordinate);
            } else {
                spawnForward(cameraCoordinate);
                trimActive(cameraCoordinate);
            }

            lastCameraCoordinate = cameraCoordinate;
        }

        private void spawnForward(int cameraX) {
            int spawnLimit = ringWindowEnd(cameraX);
            while (cursorIndex < spawns.size() && spawns.get(cursorIndex).x() <= spawnLimit) {
                addActiveIndex(cursorIndex);
                cursorIndex++;
            }
        }

        private void trimActive(int cameraX) {
            int windowStart = ringWindowStart(cameraX);
            int windowEnd = ringWindowEnd(cameraX);
            // Order-preserving compaction: active-ring order feeds collection
            // and draw order, so removals must not reorder survivors.
            int write = 0;
            for (int read = 0; read < activeIndexCount; read++) {
                int index = activeIndices[read];
                RingSpawn spawn = spawns.get(index);
                if (spawn.x() < windowStart || spawn.x() > windowEnd) {
                    activeIndexMembership.clear(index);
                } else {
                    activeIndices[write++] = index;
                }
            }
            activeIndexCount = write;
        }

        private void refreshWindow(int cameraCoordinate) {
            int start;
            int end;
            if (vertical) {
                // loc_E904 (sonic3k.asm:18305-18328) initializes the Y window.
                // loc_E9CA (sonic3k.asm:18424-18477) refreshes it after the player pass.
                int top = Math.max(1, cameraCoordinate - RAW_WINDOW_MARGIN);
                start = firstSpawnAtOrAfter(spawns, top, RingSpawn::y);
                end = firstSpawnAtOrAfter(spawns, top + VERTICAL_WINDOW_HEIGHT, RingSpawn::y);
            } else {
                start = lowerBound(ringWindowStart(cameraCoordinate));
                end = upperBound(ringWindowEnd(cameraCoordinate));
            }
            cursorIndex = end;
            clearActiveIndices();
            for (int i = start; i < end; i++) {
                addActiveIndex(i);
            }
        }

        private int[] snapshotActiveSpawnIndices() {
            return Arrays.copyOf(activeIndices, activeIndexCount);
        }

        private void restoreActiveSpawnIndices(int[] activeSpawnIndices) {
            clearActiveIndices();
            if (activeSpawnIndices == null) {
                return;
            }
            for (int index : activeSpawnIndices) {
                if (index >= 0 && index < spawns.size()) {
                    addActiveIndex(index);
                }
            }
        }

        @Override
        public Collection<RingSpawn> getActiveSpawns() {
            if (activeIndexCount == 0) {
                return List.of();
            }
            List<RingSpawn> activeSpawns = new ArrayList<>(activeIndexCount);
            for (int i = 0; i < activeIndexCount; i++) {
                activeSpawns.add(spawns.get(activeIndices[i]));
            }
            return List.copyOf(activeSpawns);
        }

        private int activeIndexCount() {
            return activeIndexCount;
        }

        private int activeIndexAt(int position) {
            return activeIndices[position];
        }

        private RingSpawn getSpawn(int index) {
            return spawns.get(index);
        }

        private void addActiveIndex(int index) {
            if (activeIndexMembership.get(index)) {
                return;
            }
            activeIndexMembership.set(index);
            if (activeIndexCount == activeIndices.length) {
                activeIndices = Arrays.copyOf(activeIndices, activeIndices.length * 2);
            }
            activeIndices[activeIndexCount++] = index;
        }

        private void clearActiveIndices() {
            activeIndexCount = 0;
            activeIndexMembership.clear();
        }

        private int ringWindowStart(int cameraX) {
            if (!useRawCameraWindow) {
                return getWindowStart(cameraX);
            }
            return Math.max(0, cameraX - RAW_WINDOW_MARGIN);
        }

        private int ringWindowEnd(int cameraX) {
            if (!useRawCameraWindow) {
                return getWindowEnd(cameraX);
            }
            // S2 RingsManager_Main adds screen_width + 16 to cameraX - 8;
            // S3K loc_E942 uses the equivalent native $150. Preserve that
            // eight-pixel margin at wider viewports so visible rings load.
            // The ROM end pointer is exclusive, hence the final -1.
            return cameraX + com.openggf.level.spawn.PlacementViewportWidth.simulation()
                    + RAW_WINDOW_MARGIN - 1;
        }

        private boolean areAllCollected() {
            return !spawns.isEmpty() && collected.cardinality() >= spawns.size();
        }
    }

    private static final class RingRenderer {
        private final RingSpriteSheet spriteSheet;
        private final GraphicsManager graphics;
        private final PatternSpriteRenderer renderer;
        private PatternSpriteRenderer.FrameBounds spinBoundsCache;
        private SpriteSatInternalAccess.Engine satAccess;

        private RingRenderer(RingSpriteSheet spriteSheet) {
            this.spriteSheet = spriteSheet;
            this.graphics = GameServices.graphics();
            this.renderer = new PatternSpriteRenderer(spriteSheet, graphics);
        }

        private void ensurePatternsCached(GraphicsManager graphicsManager, int basePatternIndex) {
            renderer.ensurePatternsCached(graphicsManager, basePatternIndex);
        }

        private int getSpinFrameCount() {
            int count = spriteSheet.getSpinFrameCount();
            return (count > 0) ? count : spriteSheet.getFrameCount();
        }

        private int getSpinFrameIndex(int frameCounter) {
            int frameCount = getSpinFrameCount();
            if (frameCount <= 0) {
                return 0;
            }
            int delay = Math.max(1, spriteSheet.getFrameDelay());
            return (frameCounter / delay) % frameCount;
        }

        private PatternSpriteRenderer.FrameBounds getFrameBounds(int frameCounter) {
            return renderer.getFrameBoundsForIndex(getSpinFrameIndex(frameCounter));
        }

        private PatternSpriteRenderer.FrameBounds getSpinBounds() {
            if (spinBoundsCache != null) {
                return spinBoundsCache;
            }
            int spinCount = spriteSheet.getSpinFrameCount();
            if (spinCount <= 0) {
                spinCount = spriteSheet.getFrameCount();
            }
            if (spinCount <= 0) {
                spinBoundsCache = new PatternSpriteRenderer.FrameBounds(0, 0, 0, 0);
                return spinBoundsCache;
            }
            boolean first = true;
            int minX = 0;
            int minY = 0;
            int maxX = 0;
            int maxY = 0;
            for (int i = 0; i < spinCount; i++) {
                PatternSpriteRenderer.FrameBounds bounds = renderer.getFrameBoundsForIndex(i);
                if (bounds.width() <= 0 || bounds.height() <= 0) {
                    continue;
                }
                if (first) {
                    minX = bounds.minX();
                    minY = bounds.minY();
                    maxX = bounds.maxX();
                    maxY = bounds.maxY();
                    first = false;
                } else {
                    minX = Math.min(minX, bounds.minX());
                    minY = Math.min(minY, bounds.minY());
                    maxX = Math.max(maxX, bounds.maxX());
                    maxY = Math.max(maxY, bounds.maxY());
                }
            }
            spinBoundsCache = first ? new PatternSpriteRenderer.FrameBounds(0, 0, 0, 0)
                    : new PatternSpriteRenderer.FrameBounds(minX, minY, maxX, maxY);
            return spinBoundsCache;
        }

        /** Every ring is its own table object, so a ring off screen takes no sprite-table place. */
        private void drawFrameIndex(int frameIndex, int originX, int originY) {
            if (graphics == null || !graphics.isSpriteSatCollectionActive()) {
                renderer.drawFrameIndex(frameIndex, originX, originY);
                return;
            }
            if (satAccess == null) satAccess = SpriteSatInternalAccess.engine(graphics);
            int start = satAccess.beginObject();
            renderer.drawFrameIndex(frameIndex, originX, originY);
            satAccess.endObject(start);
        }

        private int getSparkleStartIndex() {
            return spriteSheet.getSparkleStartIndex();
        }

        private int getSparkleFrameCount() {
            return spriteSheet.getSparkleFrameCount();
        }

        private int getFrameDelay() {
            return Math.max(1, spriteSheet.getFrameDelay());
        }

        private int getSparkleFrameDelay() {
            return Math.max(1, spriteSheet.getSparkleFrameDelay());
        }
    }

    private static final class LostRingPool {
        private static final int MAX_LOST_RINGS = 0x20;
        /** Ringfall full inventory: the native ring counter's 999 ceiling bounds the spill. */
        private static final int MAX_FULL_INVENTORY_RINGS = 999;
        /** One full pass of the native scatter fan: 16 rings at each of the three speed scales. */
        private static final int SCATTER_FAN_CYCLE = 48;
        private static final int GRAVITY = 0x18;
        private static final int LIFETIME_FRAMES = 0xFF;
        private static final int RING_TOUCH_SIZE_INDEX = 0x07;
        private static final int SOLIDITY_TOP = 0x0C;
        // ROM: Obj37_Init sets y_radius(a1) = 8. RingCheckFloorDist adds y_radius
        // to y_pos before probing, so it checks from the ring's bottom edge.
        private static final int RING_Y_RADIUS = 8;
        /** The spilled ring's object ID (RingManager's {@code lostRingObjectId}). */
        private int objectId = LostRingObjectInstance.DEFAULT_OBJECT_ID;
        /** {@link com.openggf.game.internal.LostRingSpillAtOwnerTurn}. */
        private boolean spillAtOwnerTurn;
        private boolean continuousSpin;

        private final LevelManager levelManager;
        private final RingRenderer renderer;
        private final TouchResponseTable touchResponseTable;
        private final AudioManager audioManager;
        private final BackgroundPlaneCollisionProvider backgroundPlaneCollisionProvider;
        private final LostRing[] ringPool = new LostRing[MAX_LOST_RINGS];
        private int activeRingCount = 0;
        // Shared spilled-ring spin owner (ROM Ring_spill_anim_counter/accum/frame,
        // s2.asm Obj37 ChangeRingFrame). The counter doubles as both lifetime and
        // animation-speed input: the accumulator increases by counter each frame,
        // producing a decelerating spin. This is the SOLE owner of the spin now —
        // per-ring physics runs in the object exec loop (LostRingObjectInstance),
        // and this owner feeds every live ring's displayed mapping frame.
        private final SpillAnimationState spillAnimation = new SpillAnimationState();

        private LostRingPool(LevelManager levelManager, RingRenderer renderer, TouchResponseTable touchResponseTable,
                             AudioManager audioManager,
                             BackgroundPlaneCollisionProvider backgroundPlaneCollisionProvider) {
            this.levelManager = levelManager;
            this.renderer = renderer;
            this.touchResponseTable = touchResponseTable;
            this.audioManager = audioManager;
            this.backgroundPlaneCollisionProvider = backgroundPlaneCollisionProvider;
            for (int i = 0; i < MAX_LOST_RINGS; i++) {
                ringPool[i] = new LostRing();
            }
        }

        private void resetStage() {
            reset();
            // GM_Level (sonic.asm:2740-2743) clears all three Sync4 values.
            if (continuousSpin) spillAnimation.restore(new int[3]);
        }

        private void startSpill(boolean synchronizedSpin) {
            reset();
            // RLoss_Count (_incObj/25, 37 Rings.asm:270) writes only v_ani3_time.
            // Sync4 (sonic.asm:3165-3175) continues from the previous accumulator.
            if (synchronizedSpin) spillAnimation.restartCounter();
            else spillAnimation.reset();
        }

        private void reset() {
            // LostRingObjectInstance owns the Obj37 slots.
            // RingLoss (_incObj/25, 37 Rings.asm:219-229) dispatches to RLoss_Count.
            // RLoss_Count (_incObj/25, 37 Rings.asm:234-311) uses FindFreeObj and resets
            // v_ani3_time without sweeping existing Obj37 slots first.
            // Releasing the legacy LostRing slot here can mark a still-live or
            // later-reused SST slot free, corrupting the allocator before the
            // next ObjPosLoad.
            for (LostRing ring : ringPool) {
                ring.deactivate();
                ring.setSlotIndex(-1);
            }
            activeRingCount = 0;
        }

        /** Retires only the mirror after its object-owned SST twin has gone. */
        private void retireEntriesWhoseObjectTwinIsGone(ObjectManager objectManager) {
            if (objectManager == null || activeRingCount == 0) {
                return;
            }
            for (int i = 0; i < activeRingCount; i++) {
                LostRing ring = ringPool[i];
                if (ring == null || !ring.isActive() || ring.getSlotIndex() < 0) {
                    continue;
                }
                if (!objectManager.hasLiveLostRingAtSlot(ring.getSlotIndex())) {
                    ring.deactivate();
                }
            }
        }

        private void spawnLostRings(AbstractPlayableSprite player, int ringCount, int frameCounter,
                                    int x, int y, int preallocatedFirstSlot) {
            spawnLostRings(player, ringCount, frameCounter, x, y, preallocatedFirstSlot, false);
        }

        private void spawnLostRings(AbstractPlayableSprite player, int ringCount, int frameCounter,
                                    int x, int y, int preallocatedFirstSlot,
                                    boolean applyInitialObjectStep) {
            int[] slots = preallocatedFirstSlot >= 0
                    ? new int[] {preallocatedFirstSlot}
                    : new int[0];
            spawnLostRings(player, ringCount, frameCounter, x, y, slots,
                    false, applyInitialObjectStep, false);
        }

        private void spawnLostRings(AbstractPlayableSprite player, int ringCount, int frameCounter,
                                    int x, int y, int[] preallocatedSlots,
                                    boolean slotsFullyReserved,
                                    boolean applyInitialObjectStep) {
            spawnLostRings(player, ringCount, frameCounter, x, y, preallocatedSlots,
                    slotsFullyReserved, applyInitialObjectStep, false);
        }

        private void spawnLostRings(AbstractPlayableSprite player, int ringCount, int frameCounter,
                                    int x, int y, int[] preallocatedSlots,
                                    boolean slotsFullyReserved,
                                    boolean applyInitialObjectStep,
                                    boolean forceDeferredOwnerRingClear) {
            spawnLostRings(player, ringCount, frameCounter, x, y, preallocatedSlots,
                    slotsFullyReserved, applyInitialObjectStep, forceDeferredOwnerRingClear, false);
        }

        private void spawnLostRings(AbstractPlayableSprite player, int ringCount, int frameCounter,
                                    int x, int y, int[] preallocatedSlots,
                                    boolean slotsFullyReserved,
                                    boolean applyInitialObjectStep,
                                    boolean forceDeferredOwnerRingClear,
                                    boolean beyondNativeLimit) {
            spawnLostRings(player, ringCount, frameCounter, x, y, preallocatedSlots, slotsFullyReserved,
                    applyInitialObjectStep, forceDeferredOwnerRingClear, beyondNativeLimit, null,
                    com.openggf.game.internal.PlayerStageRoutines.captureLostRingTouchLayer(player));
        }

        /**
         * {@code existingOwner}: the owner placed by an earlier hurt under
         * {@link com.openggf.game.internal.LostRingSpillAtOwnerTurn}, now on its own turn; it becomes ring 0 in its
         * slot and the ring count is cleared at once ({@code ObjLostRing_Init}, Ring/Main.asm:332-405).
         */
        private void spawnLostRings(AbstractPlayableSprite player, int ringCount, int frameCounter,
                                    int x, int y, int[] preallocatedSlots,
                                    boolean slotsFullyReserved,
                                    boolean applyInitialObjectStep,
                                    boolean forceDeferredOwnerRingClear,
                                    boolean beyondNativeLimit,
                                    LostRingObjectInstance existingOwner, int touchLayer) {
            if (player == null || renderer == null) {
                return;
            }
            if (ringCount <= 0) {
                return;
            }
            // ROM Obj37_Init (s2.asm:25127-25130): cap spilled rings at $20 (32).
            // Ringfall's full-inventory choice (beyondNativeLimit) is the only path past it.
            int toSpawn = Math.min(ringCount, beyondNativeLimit ? MAX_FULL_INVENTORY_RINGS : MAX_LOST_RINGS);
            LevelManager playerLevel = player.currentLevelManagerIfAvailable();
            var nativeRoster = playerLevel != null
                    ? com.openggf.game.competition.NativeCompetitionRoster.from(playerLevel.getWorldSession()) : null;
            int nativeSlot = nativeRoster != null ? nativeRoster.slotOf(player) : -1;
            int angle = 0x288;
            int xVel = 0;
            int yVel = 0;
            // HurtCharacter's failed owner allocation never enters Obj37_Init
            // (s2.asm:85615-85623), so leave existing native spills untouched.
            boolean spillInitialized = nativeSlot < 0;
            ObjectManager objectManager = levelManager != null ? levelManager.getObjectManager() : null;
            // Atomic stop-on-(-1) slot-allocation contract (ROM Obj37_Init s2.asm:25143-25144:
            // `bsr.w AllocateObject; bne.w +++` — a failed AllocateObject branches PAST the
            // spill loop, truncating the spill). S1 allocates every Obj37 from the loop. S2
            // HurtCharacter (s2.asm:85604-85622) preallocates ring 0 with AllocateObject.
            // Obj37_Init (s2.asm:25125-25146) uses AllocateObject for the remaining rings. S3K
            // uses the owner slot and AllocateObjectAfterCurrent for the rest
            // (sonic3k.asm:21101-21124,35589-35631).
            boolean preallocateOwnerSlot = objectManager != null && objectManager.preallocatesLostRingOwnerSlot();
            boolean allocateRemainderAfterOwner = objectManager != null
                    && objectManager.lostRingRemainderAllocatesAfterOwnerSlot();
            int firstReservedSlot = existingOwner != null ? existingOwner.getSlotIndex()
                    : preallocatedSlots.length > 0 ? preallocatedSlots[0] : -1;
            if (preallocateOwnerSlot && firstReservedSlot < 0) {
                firstReservedSlot = objectManager.allocateDynamicSlot();
            }
            boolean deferRingCountClear = existingOwner == null && (forceDeferredOwnerRingClear
                    || (objectManager != null && firstReservedSlot >= 0
                    && objectManager.reservedSlotWaitsForNextObjectPass(firstReservedSlot)));
            boolean ownerWaitsForNextPass = existingOwner == null && objectManager != null
                    && firstReservedSlot >= 0
                    && objectManager.reservedSlotWaitsForNextObjectPass(firstReservedSlot);
            // S3K HurtCharacter only stamps the owner (sonic3k.asm:21101-21121).
            // Its slot dispatch runs loc_1A67A (sonic3k.asm:35588-35653) and
            // allocates the rest with AllocateObjectAfterCurrent (sonic3k.asm:37957-37971).
            // Direct spawns outside slot dispatch have no intervening object turns.
            boolean directAfterOwnerSpill = allocateRemainderAfterOwner && existingOwner == null
                    && preallocatedSlots.length == 0
                    && com.openggf.level.objects.ObjectManagerInternalAccess.isDispatchingObjectSlots(objectManager);
            // HurtPlayer stamps one owner (Level/Palmtree Panic/Player Object Collision.asm:229-238).
            // This includes touches during the player's turn before the object pass starts. Earlier objects
            // may free slots before ObjLostRing_Init takes the rest (Level/_Objects/Ring/Main.asm:332-405).
            // An explicit reservation keeps its existing dispatch contract.
            boolean ownerTurnSpill = spillAtOwnerTurn && existingOwner == null && objectManager != null
                    && (ownerWaitsForNextPass || preallocatedSlots.length == 0);
            if ((directAfterOwnerSpill || ownerTurnSpill)
                    && !beyondNativeLimit && !applyInitialObjectStep && !forceDeferredOwnerRingClear) {
                if (firstReservedSlot >= 0) {
                    LostRingObjectInstance owner = LostRingObjectInstance.pendingSpillOwner(objectId, x, y, toSpawn, 0);
                    owner.setTouchLayer(touchLayer);
                    if (directAfterOwnerSpill || levelManager != null
                            && com.openggf.game.coop.CoopRoster.from(levelManager.getWorldSession()) != null) {
                        owner.captureNativeLossOwner(player);
                    }
                    objectManager.spawnLostRingObjectAtSlot(owner, firstReservedSlot);
                }
                return;
            }
            boolean synchronizedSpin = continuousSpin && !beyondNativeLimit;
            if (spillInitialized) startSpill(synchronizedSpin);
            int previousSlot = firstReservedSlot;
            int spawned = 0;
            for (int i = 0; i < toSpawn; i++) {
                if (angle >= 0) {
                    // Rings 0-47 are the native fan (the stock 32 plus the scale-0 tier the ROM
                    // generator would reach without its ceiling). Each later 48-ring cycle is
                    // rotated between earlier directions so full-inventory rings do not stack.
                    int fanOffset = fanCycleAngleOffset(i / SCATTER_FAN_CYCLE);
                    int sin = calcSine((angle + fanOffset) & 0xFF);
                    int cos = calcCosine((angle + fanOffset) & 0xFF);
                    int scale = (angle >> 8) & 0xFF;
                    xVel = sin << scale;
                    yVel = cos << scale;
                    // ROM: addi.b #$10,d4 — byte-only add, high byte (scale) unchanged.
                    // Only the low byte increments; carry from the byte add triggers
                    // the $80 subtraction which eventually drops the scale 2→1→0.
                    int lowByte = (angle & 0xFF) + 0x10;
                    boolean carry = lowByte > 0xFF;
                    angle = (angle & 0xFF00) | (lowByte & 0xFF);
                    if (carry) {
                        angle -= 0x80;
                        if (angle < 0) {
                            angle = 0x288;
                        }
                    }
                }

                // Rings past the native $20 ceiling (Ringfall's full-inventory choice)
                // allocate like any other entry; the retired mirror covers only the native 32.
                boolean beyondNativeEntry = i >= MAX_LOST_RINGS;
                int slotIndex = -1;
                if (i < preallocatedSlots.length) {
                    slotIndex = preallocatedSlots[i];
                } else if (slotsFullyReserved) {
                    break;
                } else if (i == 0 && (preallocateOwnerSlot || existingOwner != null)) {
                    slotIndex = firstReservedSlot;
                } else if (objectManager != null) {
                    slotIndex = com.openggf.level.objects.ObjectManagerInternalAccess
                            .allocateLostRingSpillSlot(objectManager, previousSlot);
                }
                // Truncation: the first failed allocation ends the spill and the rest is
                // lost (ObjectManagerInternalAccess.allocateLostRingSpillSlot cites each
                // ROM). No spill entry ever runs without an SST slot.
                if (slotIndex < 0) {
                    int truncated = toSpawn - spawned;
                    LOG.log(Level.FINE, () -> "spawnLostRings: dynamic slot pool "
                            + "exhausted; " + truncated + " of " + toSpawn + " rings truncated");
                    break;
                }

                if (!spillInitialized) {
                    startSpill(synchronizedSpin);
                    spillInitialized = true;
                }

                // Process_Sprites' d7 countdown supplies both animation phase and
                // floor-probe cadence.
                int phase = RingManagerInternalAccess.spillPhaseForSlot(objectManager, slotIndex);
                // The retired mirror covers only the native entries; extras are object-only.
                if (!beyondNativeEntry) {
                    LostRing ring = ringPool[activeRingCount];
                    ring.reset(phase, x, y,
                            xVel, yVel, LIFETIME_FRAMES);
                    ring.setSlotIndex(slotIndex);
                }
                // Parallel object path: register a LostRingObjectInstance twin onto the
                // SAME reserved slot (no second allocation). The legacy LostRing remains
                // the OWNER of collection/rewind during this stage; the object is exec-only.
                if (objectManager != null && i == 0 && existingOwner != null) {
                    // .DoInit with a1 = a0: the owner turns into the first ring in its own slot.
                    existingOwner.beginSpill(x, y, xVel, yVel, phase, LIFETIME_FRAMES, spillAnimation);
                    existingOwner.initializeNativeDisplayState(synchronizedSpin);
                } else if (objectManager != null) {
                    LostRingObjectInstance ringObject = LostRingObjectInstance.spawn(objectId,
                            x, y, xVel, yVel,
                            phase, LIFETIME_FRAMES, spillAnimation);
                    // loc_208B5A (objects/ring.asm:346-354) copies the owner's layer to every ring.
                    ringObject.setTouchLayer(touchLayer);
                    if (i == 0 && deferRingCountClear) {
                        // Obj37_Init clears Ring_count when the owner SST runs.
                        // An owner allocated behind the live Process_Sprites
                        // cursor remains routine 0 until the following pass
                        // (docs/skdisasm/sonic3k.asm:21101-21124,35589-35656).
                        ringObject.clearMainPlayerRingsOnFirstUpdate(player);
                    }
                    if (i > 0 && ownerWaitsForNextPass
                            && !objectManager.reservedSlotWaitsForNextObjectPass(slotIndex)) {
                        // Native AllocateObjectAfterCurrent does not create the
                        // remainder until the behind-cursor owner initializes on
                        // its next pass. Eager engine allocation preserves slot
                        // ownership, but these ahead-cursor children must not
                        // receive an extra movement step in the allocation pass.
                        ringObject.deferFirstUpdateUntilOwnerPass();
                    }
                    objectManager.spawnLostRingObjectAtSlot(ringObject, slotIndex);
                    ringObject.initializeNativeDisplayState(synchronizedSpin);
                    if (applyInitialObjectStep
                            && appliesInitialObj37Step(slotIndex, firstReservedSlot)) {
                        ringObject.updateMovement();
                        // This deferred materialization has already consumed the
                        // same-pass Obj37_Main movement represented by its live
                        // x_pos/y_pos. S3K's previous collision-response list
                        // holds the SST pointer, so the following player pass must
                        // read that post-movement position rather than the ordinary
                        // pre-update snapshot used by an immediate spill.
                        if (!forceDeferredOwnerRingClear) {
                            ringObject.markTouchStateAlreadyPostMovement();
                        }
                    }
                    // S3K's Obj37 chain is published through live SST pointers.
                    // That remains true when an after-current owner lands behind
                    // the Process_Sprites cursor and therefore skips the explicit
                    // same-pass movement step above: the following player pass
                    // must still read the ring's live x_pos/y_pos, not the
                    // engine's older pre-update cache. The forced deferred-owner
                    // path deliberately retains its previously published state.
                    if (allocateRemainderAfterOwner && !forceDeferredOwnerRingClear) {
                        ringObject.markTouchStateAlreadyPostMovement();
                    }
                    if (objectManager.hasInheritedRingCounterPhase()) {
                        ringObject.markTouchStateAlreadyPostMovement();
                    }
                }
                if (!beyondNativeEntry) {
                    activeRingCount++;
                }
                previousSlot = slotIndex;
                spawned++;
                xVel = -xVel;
                angle = -angle;
            }

            // HurtCharacter (s2.asm:85604-85623) leaves the native bank intact
            // when AllocateObject cannot produce an Obj37 owner. Ordinary callers
            // retain their existing shared-bank path.
            if (!deferRingCountClear && (nativeSlot < 0 || spawned > 0)) {
                // S3K Obj_Bouncing_Ring clears Ring_count and Extra_life_flags in
                // the owner init (sonic3k.asm:35657-35661).
                LevelState levelState = nativeSlot >= 0 ? nativeRoster.levelState(nativeSlot) : player.currentLevelState();
                if (levelState != null) {
                    levelState.resetRingsForLoss();
                } else {
                    player.setRingCount(0);
                }
            }
            if (spillInitialized) {
                audioManager.playSfx(GameSound.RING_SPILL);
            }
        }

        /**
         * Angle rotation for full-inventory fan cycles: cycle 0 is native, later cycles step
         * through the 4-bit bit-reversal of the native $10 angle step (8, 4, 12, 2, ...).
         */
        private static int fanCycleAngleOffset(int cycle) {
            return Integer.reverse(cycle & 0xF) >>> 28;
        }

        private static boolean appliesInitialObj37Step(int slotIndex, int ownerSlot) {
            // S2 ARZ2 PC probe: HurtCharacter reserves the owner Obj37 slot (56)
            // before same-pass lower slots (48,49,54,55) free. Obj37_Init then
            // allocates child rings into those lower slots, but ExecuteObjects has
            // already passed them, so only owner-or-later slots run Obj37_Main in
            // that frame (docs/s2disasm/s2.asm:85444-85461, 25125-25245).
            return ownerSlot < 0 || slotIndex >= ownerSlot;
        }

        /**
         * Advance the shared decelerating spin one frame (ROM ChangeRingFrame,
         * s2.asm Obj37: accumulator += counter; frame = bits 10:9; counter--).
         * <p>
         * The per-ring physics loop (velocity integrate, gravity, per-game floor/
         * ceiling probe, lifetime/off-bottom deletion) has been retired from the
         * legacy pool — it now runs in the object exec loop via
         * {@link LostRingObjectInstance#updateMovement}. This call only ticks the
         * global spin owner shared by every live spilled ring.
         */
        private void tickSpillAnimation() {
            spillAnimation.tick();
        }

        private void deactivateRing(LostRing ring, ObjectManager objectManager) {
            if (ring == null || !ring.isActive()) {
                return;
            }
            releaseReservedSlot(ring, objectManager);
            ring.deactivate();
        }

        private void releaseReservedSlots() {
            ObjectManager objectManager = levelManager != null ? levelManager.getObjectManager() : null;
            for (LostRing ring : ringPool) {
                releaseReservedSlot(ring, objectManager);
                ring.deactivate();
            }
        }

        private void releaseReservedSlot(LostRing ring, ObjectManager objectManager) {
            if (ring == null || ring.getSlotIndex() < 0 || objectManager == null) {
                return;
            }
            objectManager.releaseDynamicSlot(ring.getSlotIndex());
            ring.setSlotIndex(-1);
        }

        private List<LostRing> getActiveRingsSnapshot() {
            List<LostRing> active = new ArrayList<>();
            for (int i = 0; i < activeRingCount; i++) {
                LostRing ring = ringPool[i];
                if (ring.isActive()) {
                    active.add(ring);
                }
            }
            return List.copyOf(active);
        }

        private void draw(int frameCounter) {
            if (renderer == null || activeRingCount == 0) {
                return;
            }

            // ROM: scattered rings use shared spillAnimFrame (0-3) driven by the
            // decelerating accumulator, NOT the constant-speed placed-ring animation.
            // Clamp to available spin frames in case sprite sheet differs.
            int spinCount = renderer.getSpinFrameCount();
            int spinFrameIndex = (spinCount > 0) ? (spillAnimation.frame() % spinCount) : 0;

            for (int i = 0; i < activeRingCount; i++) {
                LostRing ring = ringPool[i];
                if (!ring.isActive()) {
                    continue;
                }

                if (!ring.isCollected()) {
                    // ROM: Obj37_Main always calls DisplaySprite — no blink effect.
                    // Rings display every frame until the counter hits 0, then delete.
                    renderer.drawFrameIndex(spinFrameIndex, ring.getX(), ring.getY());
                    continue;
                }

                int sparkleStartFrame = ring.getSparkleStartFrame();
                if (sparkleStartFrame < 0 || renderer.getSparkleFrameCount() <= 0) {
                    continue;
                }

                int elapsed = frameCounter - sparkleStartFrame;
                if (elapsed < 0) {
                    elapsed = 0;
                }
                int sparkleFrameOffset = elapsed / renderer.getSparkleFrameDelay();
                if (sparkleFrameOffset >= renderer.getSparkleFrameCount()) {
                    continue;
                }
                int sparkleFrameIndex = renderer.getSparkleStartIndex() + sparkleFrameOffset;
                renderer.drawFrameIndex(sparkleFrameIndex, ring.getX(), ring.getY());
            }
        }

        private boolean collectedSparkleFinished(LostRing ring, int frameCounter) {
            if (ring == null || !ring.isCollected()) {
                return false;
            }
            if (renderer == null || renderer.getSparkleFrameCount() <= 0) {
                return true;
            }
            int sparkleStartFrame = ring.getSparkleStartFrame();
            if (sparkleStartFrame < 0) {
                return true;
            }
            int elapsed = Math.max(0, frameCounter - sparkleStartFrame);
            int sparkleFrameOffset = elapsed / renderer.getSparkleFrameDelay();
            return sparkleFrameOffset >= renderer.getSparkleFrameCount();
        }

        private int ringCheckFloorDist(int x, int y) {
            if (levelManager == null) {
                return 0;
            }
            RingTerrainResult foreground = ringCheckFloorDist((byte) 0, x, y);
            BackgroundPlaneCollisionProvider.State state = backgroundPlaneCollisionProvider.state(levelManager);
            if (!state.active()) return foreground.distance();
            RingTerrainResult background = ringCheckFloorDist((byte) 1,
                    backgroundPlaneCollisionProvider.backgroundX(state, x, Direction.DOWN),
                    backgroundPlaneCollisionProvider.backgroundY(state, y));
            return nearer(foreground, background).distance();
        }

        private RingTerrainResult ringCheckFloorDist(byte layer, int x, int y) {
            ChunkDesc chunkDesc = levelManager.getChunkDescAt(layer, x, y);
            SolidTile tile = getSolidTile(chunkDesc, SOLIDITY_TOP);
            SensorMetric metric = getMetric(tile, chunkDesc, x, y);
            if (metric.metric == 0) {
                return RingTerrainResult.NONE;
            }
            if (metric.metric == 16) {
                // ROM: sub.w a3,d2 with a3=$10 → check tile above
                int prevY = y - 16;
                ChunkDesc prevDesc = levelManager.getChunkDescAt(layer, x, prevY);
                SolidTile prevTile = getSolidTile(prevDesc, SOLIDITY_TOP);
                SensorMetric prevMetric = getMetric(prevTile, prevDesc, x, prevY);
                if (prevMetric.metric > 0 && prevMetric.metric < 16) {
                    return new RingTerrainResult(true, calculateDistance(prevMetric.metric, x, y, prevY));
                }
                return new RingTerrainResult(true, calculateDistance(metric.metric, x, y, y));
            }
            return new RingTerrainResult(true, calculateDistance(metric.metric, x, y, y));
        }

        /**
         * Ceiling distance check for S3K reverse gravity rings.
         * ROM: RingCheckFloorDist_ReverseGravity — same as floor check but probes
         * upward (stride -$10 → check tile below when fully solid).
         */
        private int ringCheckCeilingDist(int x, int y) {
            if (levelManager == null) {
                return 0;
            }
            RingTerrainResult foreground = ringCheckCeilingDist((byte) 0, x, y);
            BackgroundPlaneCollisionProvider.State state = backgroundPlaneCollisionProvider.state(levelManager);
            if (!state.active()) return foreground.distance();
            RingTerrainResult background = ringCheckCeilingDist((byte) 1,
                    backgroundPlaneCollisionProvider.backgroundX(state, x, Direction.UP),
                    backgroundPlaneCollisionProvider.backgroundY(state, y));
            return nearer(foreground, background).distance();
        }

        private RingTerrainResult ringCheckCeilingDist(byte layer, int x, int y) {
            ChunkDesc chunkDesc = levelManager.getChunkDescAt(layer, x, y);
            SolidTile tile = getSolidTile(chunkDesc, SOLIDITY_TOP);
            SensorMetric metric = getMetric(tile, chunkDesc, x, y);
            if (metric.metric == 0) {
                return RingTerrainResult.NONE;
            }
            if (metric.metric == 16) {
                // ROM: sub.w a3,d2 with a3=-$10 → check tile below
                int nextY = y + 16;
                ChunkDesc nextDesc = levelManager.getChunkDescAt(layer, x, nextY);
                SolidTile nextTile = getSolidTile(nextDesc, SOLIDITY_TOP);
                SensorMetric nextMetric = getMetric(nextTile, nextDesc, x, nextY);
                if (nextMetric.metric > 0 && nextMetric.metric < 16) {
                    return new RingTerrainResult(true, calculateDistance(nextMetric.metric, x, y, nextY));
                }
                return new RingTerrainResult(true, calculateDistance(metric.metric, x, y, y));
            }
            return new RingTerrainResult(true, calculateDistance(metric.metric, x, y, y));
        }

        private RingTerrainResult nearer(RingTerrainResult foreground, RingTerrainResult background) {
            if (!background.found()) return foreground;
            if (!foreground.found() || background.distance() <= foreground.distance()) return background;
            return foreground;
        }

        private SolidTile getSolidTile(ChunkDesc chunkDesc, int solidityBitIndex) {
            if (chunkDesc == null || !chunkDesc.isSolidityBitSet(solidityBitIndex)) {
                return null;
            }
            return levelManager.getSolidTileForChunkDesc(chunkDesc, solidityBitIndex);
        }

        private SensorMetric getMetric(SolidTile tile, ChunkDesc desc, int x, int y) {
            if (tile == null) {
                return new SensorMetric((byte) 0);
            }
            int index = x & 0x0F;
            if (desc != null && desc.getHFlip()) {
                index = 15 - index;
            }
            byte metric = tile.getHeightAt((byte) index);
            if (metric != 0 && metric != 16) {
                boolean invert = (desc != null && desc.getVFlip());
                if (invert) {
                    metric = (byte) (16 - metric);
                }
            }
            return new SensorMetric(metric);
        }

        private int calculateDistance(byte metric, int x, int y, int checkY) {
            int tileY = checkY & ~0x0F;
            return (tileY + 16 - metric) - y;
        }

        private int calcSine(int angle) {
            return TrigLookupTable.sinHex(angle);
        }

        private int calcCosine(int angle) {
            return TrigLookupTable.cosHex(angle);
        }

        private record SensorMetric(byte metric) {
        }

        private record RingTerrainResult(boolean found, int distance) {
            private static final RingTerrainResult NONE = new RingTerrainResult(false, 0);
        }
    }
}
