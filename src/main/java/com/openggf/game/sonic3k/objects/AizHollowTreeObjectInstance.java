package com.openggf.game.sonic3k.objects;

import com.openggf.level.objects.ObjectVisualFacing;

import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.difficulty.AizTreeExitRecipe;
import com.openggf.game.sonic3k.objects.badniks.MonkeyDudeBadnikInstance;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.level.objects.TerrainSurface;
import com.openggf.game.rewind.RewindStateful;
import com.openggf.camera.Camera;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectPlayerParticipationPolicy;
import com.openggf.level.objects.SpawnCoordinateRewindRecreatable;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.physics.TrigLookupTable;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.ObjectControlState;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * S3K Obj 0x03 - AIZ Hollow Tree.
 *
 * <p>Primary disassembly references:
 * Obj_AIZHollowTree / sub_1F7CE / AIZTree_SetPlayerPos (sonic3k.asm:43641-43860).
 */
public class AizHollowTreeObjectInstance extends AbstractObjectInstance implements SpawnRewindRecreatable, ObjectVisualFacing.Container {
    private static final int TREE_CAPTURE_MIN_X = 0x2C99;
    private static final int TREE_CAPTURE_MAX_X = 0x2D66;

    private static final int CAMERA_LOCK_X = 0x2C60;
    private static final int CAMERA_RELEASE_MIN_X = 0x1300;
    private static final int CAMERA_RELEASE_MAX_X = 0x4000;
    private static final int CAMERA_LOCK_TIMER = 0x3C;

    private static final int MIN_CAPTURE_X_SPEED = 0x600;

    // AIZTree_PlayerFrames table.
    private static final int[] PLAYER_FRAMES = {
            0x69, 0x6A, 0x6B, 0x77, 0x6C, 0x6C, 0x6D, 0x6D, 0x6E, 0x6E, 0x6F, 0x6F,
            0x70, 0x70, 0x71, 0x71, 0x72, 0x72, 0x73, 0x73, 0x74, 0x74, 0x75, 0x75,
            0x76, 0x76, 0x77, 0x77, 0x6C, 0x6C, 0x6D, 0x6D, 0x6E, 0x6E, 0x6F, 0x6F,
            0x70, 0x70, 0x71, 0x71, 0x72, 0x72, 0x73, 0x73, 0x74, 0x74, 0x75, 0x75,
            0x6B, 0x6B, 0x6A, 0x6A, 0x69, 0x69
    };

    private static final int PLAYER_SLOT_MAIN = 0;
    private static final int PLAYER_SLOT_SIDEKICK = 1;
    private static final int P2_STANDING_MASK = 1 << 4;
    private static final int DPLC_STANDING_MASK = 1 << 1;
    // ROM global event word used by Obj_AIZ1TreeRevealControl and AIZ1_ScreenEvent.
    private static int eventsFg4;

    private int treeX;
    private int treeY;
    private final RideState[] nativeRideStates = {new RideState(), new RideState()};
    private final String[] lastDecision = {"init", "init"};
    private final Map<AbstractPlayableSprite, RideState> extensionRideStates = new IdentityHashMap<>();
    private AbstractPlayableSprite mainOwner;
    private AbstractPlayableSprite nativeP2Owner;
    private boolean nativeP2UsesExtensionState;
    private int nativeP2StandingBits;

    private int cameraLockTimer;
    private AizTreeExitRecipe exitRecipe = AizTreeExitRecipe.STOCK;
    private boolean exitReleaseSeen;
    private boolean exitLookoutAttempted;
    private MonkeyDudeBadnikInstance exitLookout;

    /** Internal finite factory bridge; no actor/coordinate editor is exposed. */
    public static AizHollowTreeObjectInstance withExitRecipe(ObjectSpawn spawn, AizTreeExitRecipe recipe) {
        java.util.Objects.requireNonNull(spawn, "spawn");
        if (spawn.objectId() != Sonic3kObjectIds.AIZ_HOLLOW_TREE) {
            throw new IllegalArgumentException("Exit lookout requires the original native hollow tree");
        }
        var tree = new AizHollowTreeObjectInstance(spawn);
        tree.exitRecipe = java.util.Objects.requireNonNull(recipe, "recipe");
        return tree;
    }

    public AizHollowTreeObjectInstance(ObjectSpawn spawn) {
        super(spawn, "AIZHollowTree");
        this.treeX = spawn.x();
        this.treeY = spawn.y();
        this.nativeP2StandingBits = spawn.renderFlags() & DPLC_STANDING_MASK;
    }

    public static void resetTreeRevealCounter() {
        eventsFg4 = 0;
    }

    public static int getTreeRevealCounter() {
        return eventsFg4;
    }

    public static void setTreeRevealCounter(int value) {
        eventsFg4 = Math.max(0, value);
    }

    @Override
    public void releasePlayersForVisualDirection() {
        releaseOwnedPlayer(mainOwner, nativeRideStates[PLAYER_SLOT_MAIN]);
        releaseOwnedPlayer(nativeP2Owner, nativeRideStates[PLAYER_SLOT_SIDEKICK]);
        for (var entry : extensionRideStates.entrySet()) releaseOwnedPlayer(entry.getKey(), entry.getValue());
        extensionRideStates.clear();
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        AbstractPlayableSprite player = (AbstractPlayableSprite) playerEntity;
        bindMainPlayer(player);
        var mainRide = nativeRideStates[PLAYER_SLOT_MAIN];
        int previousMainPose = player == null ? -1 : player.getMappingFrame();
        boolean mainAlreadyRiding = mainRide.riding;
        updatePlayer(player, mainRide, PLAYER_SLOT_MAIN, true, 0);
        updateExitLookout(player);
        // AIZHollowTree_CheckPlayers, FixBugs=0 (sonic3k.asm:43694-43707):
        // AIZTree_SetPlayerPos tail-calls Perform_Player_DPLC for a continuing
        // rider (sonic3k.asm:43856-43863). Each tree pose has nonempty cues and
        // the source art is tile-aligned. When the pose changes,
        // the shipped routine therefore tests bit 1 for P2. The fixed branch
        // always tests bit 4. The low-speed fall saves the standing-bit selection
        // across its pose update (AIZHollowTree_FallIfProgressComplete, :43803-43811).
        boolean newMainTreePose = player != null && mainAlreadyRiding && mainRide.riding
                && player.getMappingFrame() != previousMainPose;
        int p2StandingMask = newMainTreePose ? DPLC_STANDING_MASK : P2_STANDING_MASK;
        AbstractPlayableSprite sidekick = firstTrackedSidekick();
        bindNativeP2(sidekick);
        if (sidekick != null) {
            RideState nativeP2State = nativeRideStates[PLAYER_SLOT_SIDEKICK];
            if (nativeP2UsesExtensionState && sidekick.getDead()) {
                releaseOwnedPlayer(sidekick, nativeP2State);
            } else {
                updatePlayer(sidekick, nativeP2State, PLAYER_SLOT_SIDEKICK, false,
                        nativeP2UsesExtensionState ? 0 : p2StandingMask);
            }
        }
        List<PlayableEntity> participants = services().playerQuery().playersFor(
                ObjectPlayerParticipationPolicy.MAIN_PLUS_ENGINE_SIDEKICKS_AS_NATIVE_P2_EXTENDED);
        for (PlayableEntity candidate : participants) {
            if (candidate instanceof AbstractPlayableSprite extension
                    && extension != player && extension != sidekick) {
                RideState state = extensionRideStates.computeIfAbsent(extension, ignored -> new RideState());
                if (extension.getDead()) {
                    releaseExtension(extension, state);
                } else {
                    updatePlayer(extension, state, -1, false, 0);
                }
            }
        }
        releaseMissingExtensions(participants);
        updateCameraLock(player);
    }

    private void updateExitLookout(AbstractPlayableSprite player) {
        if (exitRecipe != AizTreeExitRecipe.EXIT_LOOKOUT || exitLookoutAttempted || !exitReleaseSeen
                || player == null || player.getDead() || player.isObjectControlled()
                || player.isControlLocked() || player.getAir()) return;
        // The native exit lands above the tree at y=$33A before the $2F78
        // horizontal spring/cutscene. Wait for that real landing and control
        // release. Early falls, bypasses and scripted holds never arm this actor.
        int dx = player.getCentreX() - treeX;
        if (dx < 0x70 || dx >= 0x200) return;
        exitLookoutAttempted = true;
        int lookoutX = treeX + 0xE0, lookoutY = treeY - 0xB0;
        // One semantic landing opportunity, one admission attempt. Skip rather
        // than spawning a collidable body on either native participant, following
        // a moving player or retrying unpredictably after a crowded release.
        for (PlayableEntity participant : services().playerQuery().playersFor(
                ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS)) {
            if (participant != null && !participant.getDead()
                    && Math.abs(participant.getCentreX() - lookoutX) <= 48
                    && Math.abs(participant.getCentreY() - lookoutY) <= 64) return;
        }
        if (Math.abs(player.getCentreX() - lookoutX) <= 48
                && Math.abs(player.getCentreY() - lookoutY) <= 64) return;
        var renderManager = services().renderManager();
        var renderer = renderManager == null ? null : renderManager.getRenderer(Sonic3kObjectArtKeys.MONKEY_DUDE);
        if (renderer == null || !renderer.isReady()) return;
        TerrainSurface landing = services().floorSurface(lookoutX, treeY - 0x80,
                TerrainSurface.Layer.FOREGROUND, TerrainSurface.Path.PRIMARY);
        if (!landing.foundSurface() || landing.distance() < -16 || landing.distance() > 16) return;
        // Authoring anchor on the inspected ROM exit ledge, relative to the
        // original tree. Native Monkey Dude keeps its own visible wait, body,
        // coconut, contact, destruction and art; it is not the mod alarm role.
        ObjectSpawn lookout = new ObjectSpawn(lookoutX, lookoutY,
                Sonic3kObjectIds.MONKEY_DUDE, 0x10, 0, false, (treeY - 0xB0) & 0xFFF);
        exitLookout = spawnFreeChild(() -> new MonkeyDudeBadnikInstance(lookout));
        if (exitLookout.getSlotIndex() < 0 || exitLookout.isDestroyed()) exitLookout = null;
    }

    @Override
    public void onUnload() {
        // The tree can occupy a later SST than its free-slot lookout/arms.
        // Let that body publish native status7 at its next own dispatch rather
        // than clearing its physical parent record before the arms observe it.
        if (exitLookout != null) exitLookout.requestOwnedRetirement();
        releaseOwnedPlayer(mainOwner, nativeRideStates[PLAYER_SLOT_MAIN]);
        releaseOwnedPlayer(nativeP2Owner, nativeRideStates[PLAYER_SLOT_SIDEKICK]);
        for (Map.Entry<AbstractPlayableSprite, RideState> entry
                : new ArrayList<>(extensionRideStates.entrySet())) {
            releaseOwnedPlayer(entry.getKey(), entry.getValue());
        }
        extensionRideStates.clear();
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        // Object is logic-only in ROM (no mappings/art configured in Obj_AIZHollowTree init).
    }

    private AbstractPlayableSprite firstTrackedSidekick() {
        return services().playerQuery().nativeP2OrNull() instanceof AbstractPlayableSprite sidekick
                ? sidekick
                : null;
    }

    private void updatePlayer(AbstractPlayableSprite player,
            RideState state,
            int slot,
            boolean mainPlayer,
            int standingMask) {
        if (player == null) {
            setLastDecision(slot, "missing");
            return;
        }

        if (state.releaseObjectControlPending) {
            state.releaseObjectControlPending = false;
            ObjectControlState.none().applyTo(player);
            setLastDecision(slot, "release-control");
        }

        boolean riding = standingMask == 0 ? state.riding : (nativeP2StandingBits & standingMask) != 0;
        if (!riding) {
            tryCapturePlayer(player, state, slot, mainPlayer, standingMask);
            return;
        }

        advanceRideInertia(player);

        int absGroundSpeed = Math.abs(player.getGSpeed());
        if (absGroundSpeed < MIN_CAPTURE_X_SPEED) {
            if (progressWord(state.progress) >= 0x400) {
                setLastDecision(slot, "fall-low-speed-done");
                fallOffTree(player, state, standingMask);
                return;
            }
            if (state.riding || player.isOnObject()) {
                setPlayerOnTree(player, state, slot, standingMask);
            }
            setLastDecision(slot, "fall-low-speed-early");
            fallOffTree(player, state, standingMask);
            return;
        }

        if (!player.getAir()) {
            int dy = player.getCentreY() - treeY;
            int check = dy + 0x90;
            if (check < 0 || check > 0x130) {
                setLastDecision(slot, "fall-y-range");
                // Obj_AIZHollowTree's upper negative-Y exit is the completed
                // stunt. A late low-speed/air fall is not this outcome.
                if (mainPlayer && check < 0 && progressWord(state.progress) >= 0x400) {
                    exitReleaseSeen = true;
                }
                fallOffTree(player, state, standingMask);
                return;
            }
            if (state.riding || player.isOnObject()) {
                setPlayerOnTree(player, state, slot, standingMask);
            }
            setLastDecision(slot, "ride-ground");
            return;
        }

        if (player.getCentreX() < TREE_CAPTURE_MIN_X) {
            player.setCentreX((short) TREE_CAPTURE_MIN_X);
            player.setXSpeed((short) 0x400);
        }
        if (player.getCentreX() >= TREE_CAPTURE_MAX_X) {
            player.setCentreX((short) TREE_CAPTURE_MAX_X);
            player.setXSpeed((short) -0x400);
        }
        setLastDecision(slot, "fall-air");
        fallOffTree(player, state, standingMask);
    }

    private void tryCapturePlayer(AbstractPlayableSprite player, RideState state,
            int slot, boolean mainPlayer, int standingMask) {
        if (player.getAir()) {
            setLastDecision(slot, "no-capture-air");
            return;
        }
        int dx = (player.getCentreX() + 0x10) - treeX;
        if (dx < 0 || dx >= 0x40) {
            setLastDecision(slot, "no-capture-x");
            return;
        }
        int dy = player.getCentreY() - treeY;
        if (dy < -0x5A || dy > 0xA0) {
            setLastDecision(slot, "no-capture-y");
            return;
        }
        if (player.getXSpeed() < MIN_CAPTURE_X_SPEED) {
            setLastDecision(slot, "no-capture-speed");
            return;
        }
        if (isObjectControlActive(player)) {
            setLastDecision(slot, "no-capture-control");
            return;
        }

        state.riding = true;
        nativeP2StandingBits |= standingMask;
        state.progress = 0;
        state.releaseObjectControlPending = false;

        player.setOnObject(true);
        player.setLatchedSolidObject(Sonic3kObjectIds.AIZ_HOLLOW_TREE, this);
        player.setAngle((byte) 0);
        player.setYSpeed((short) 0);
        player.setObjectMappingFrameControl(true);
        player.setForcedAnimationId(Sonic3kAnimationIds.WALK);
        // The tree owns the player's vertical path and animation while riding.
        // setPlayerOnTree applies the preserved horizontal inertia before the
        // ROM path formula so the path delta still uses the moved x_pos.
        ObjectControlState.nativeBits0To6CpuAllowedMovementActive().applyTo(player);
        player.setSuppressGroundWallCollision(true);
        player.setControlLocked(false);
        player.setAir(false);
        // RideObject_SetRide semantics: preserve horizontal inertia as ground speed.
        player.setGSpeed(player.getXSpeed());
        player.setAnimationId(Sonic3kAnimationIds.WALK);
        setLastDecision(slot, "capture");
        // Obj_AIZHollowTree sets object_control bits 6 and 1 only
        // (sonic3k.asm:43728-43733). Bit 6 skips Sonic_WalkSpeed's
        // CalcRoomInFront wall probe (sonic3k.asm:22748-22749), while the
        // lack of bit 7 means CPU/touch dispatch is not suppressed.

        if (mainPlayer) {
            // Obj_AIZHollowTree writes Camera_min/max_X_pos=$2C60 and $38=$3C
            // immediately after Player_1 capture (sonic3k.asm:43742-43744).
            // Tails_Check_Screen_Boundaries reads Camera_min_X_pos+$10 on the
            // next Tails physics tick and clamps Tails there when crossed
            // (sonic3k.asm:28454-28490). The engine camera step runs later in
            // this frame, so defer only the visible horizontal clamp; keep the
            // boundary word live for sidekick/player boundary logic.
            Camera camera = services().camera();
            camera.setMinX((short) CAMERA_LOCK_X);
            camera.setMaxX((short) CAMERA_LOCK_X);
            camera.deferHorizontalBoundaryClampOnce();
            cameraLockTimer = CAMERA_LOCK_TIMER;
            spawnDynamicObject(new AizTreeRevealControlObjectInstance(treeX, treeY));
        }
    }

    private void setPlayerOnTree(AbstractPlayableSprite player, RideState state, int slot, int standingMask) {
        // This object is logic-only and not a SolidObjectProvider, so SolidContacts would
        // otherwise clear onObject each frame. Keep this sticky while the tree ride is active.
        player.setOnObject(true);
        player.setLatchedSolidObject(Sonic3kObjectIds.AIZ_HOLLOW_TREE, this);
        player.setObjectMappingFrameControl(true);
        player.setForcedAnimationId(Sonic3kAnimationIds.WALK);

        int progressValue = state.progress;
        progressValue += player.getGSpeed() << 8;
        state.progress = progressValue;
        if (progressValue < 0) {
            setLastDecision(slot, "fall-progress-negative");
            fallOffTree(player, state, standingMask);
            return;
        }

        int progressWord = progressWord(progressValue);
        if (progressWord >= 0x400) {
            Camera camera = services().camera();
            camera.setMinX((short) CAMERA_RELEASE_MIN_X);
            camera.setMaxX((short) CAMERA_RELEASE_MAX_X);
        }

        int oldX = player.getCentreX();
        int angle = (progressWord >>> 1) & 0xFF;
        int sin = TrigLookupTable.sinHex(angle);
        int xOffset = (sin * 0x7000) >> 16;
        int newX = treeX + xOffset;
        player.setCentreXPreserveSubpixel((short) newX);
        player.setXSpeed((short) ((newX - oldX) << 8));

        int oldY = player.getCentreY();
        int yOffset = 0x90 - (progressWord >>> 2);
        int newY = treeY + yOffset;
        player.setCentreYPreserveSubpixel((short) newY);
        player.setYSpeed((short) ((newY - oldY) << 8));

        int frameIndex = ((progressWord >>> 1) / 0x0B);
        frameIndex = Math.clamp(frameIndex, 0, PLAYER_FRAMES.length - 1);
        player.setMappingFrame(PLAYER_FRAMES[frameIndex]);
    }

    @Override
    public String traceDebugDetails() {
        return String.format("tree m=%s/%04X s=%s/%04X fg4=%04X cam=%02X",
                lastDecision[PLAYER_SLOT_MAIN],
                progressWord(nativeRideStates[PLAYER_SLOT_MAIN].progress),
                lastDecision[PLAYER_SLOT_SIDEKICK],
                progressWord(nativeRideStates[PLAYER_SLOT_SIDEKICK].progress),
                eventsFg4 & 0xFFFF,
                cameraLockTimer & 0xFF);
    }

    private void advanceRideInertia(AbstractPlayableSprite player) {
        if (!player.isObjectControlSuppressesMovement()) {
            return;
        }
        player.setXSpeed(player.getGSpeed());
        player.setYSpeed((short) 0);
        player.move(player.getGSpeed(), (short) 0);
    }

    private void fallOffTree(AbstractPlayableSprite player, RideState state, int standingMask) {
        nativeP2StandingBits &= ~standingMask;
        fallOffTree(player, state);
    }

    private void fallOffTree(AbstractPlayableSprite player, RideState state) {
        state.riding = false;
        state.progress = 0;

        player.setAir(true);
        // Hollow-tree fall-off in ROM updates collision radius (center-based) directly.
        // In this engine, unrolling changes sprite height from top-left coordinates;
        // offset by half the height delta to keep center alignment equivalent.
        if (player.getRolling()) {
            player.setY((short) (player.getY() - (player.getRollHeightAdjustment() / 2)));
        }
        player.setRolling(false);
        // AIZTree_FallOff writes literal x_radius=9 / y_radius=$13 for every
        // character. Tails_TouchFloor restores Tails' default $0F on landing;
        // restoring it here would shorten the falling collision sensors.
        player.applyCustomRadii(9, 0x13);
        // move.w #1,anim writes the adjacent big-endian bytes anim=Walk and
        // prev_anim=Run; it does not select the engine's Run animation id.
        player.setAnimationId(Sonic3kAnimationIds.WALK);
        player.publishRunAsPreviousAnimation();
        player.setOnObject(false);
        player.setLatchedSolidObjectId(0);
        player.setFlipsRemaining(0);
        player.setFlipSpeed(4);
        player.setForcedAnimationId(-1);
        player.setObjectMappingFrameControl(false);
        player.setControlLocked(false);
        ObjectControlState.none().applyTo(player);
        player.setSuppressGroundWallCollision(false);
        state.releaseObjectControlPending = false;
        player.setXSpeed((short) (player.getXSpeed() >> 1));
        player.setYSpeed((short) (player.getYSpeed() >> 1));
    }

    // 68k move.w (a2) over a long reads the upper 16 bits (big-endian layout).
    private static int progressWord(int progressLong) {
        return (progressLong >>> 16) & 0xFFFF;
    }

    private static boolean isObjectControlActive(AbstractPlayableSprite player) {
        // Disasm capture gate is "tst.b object_control(a1)" (any bit set).
        // In the engine, bit-0 control lock and full object control are separate flags,
        // and bit-1 parity for this object maps to objectMappingFrameControl ownership.
        return player.isObjectControlled()
                || player.isControlLocked()
                || player.isObjectMappingFrameControl();
    }

    private void updateCameraLock(AbstractPlayableSprite mainPlayer) {
        if (nativeRideStates[PLAYER_SLOT_MAIN].riding || nativeRideStates[PLAYER_SLOT_SIDEKICK].riding
                || extensionRideStates.values().stream().anyMatch(state -> state.riding)
                || cameraLockTimer <= 0 || mainPlayer == null) {
            return;
        }

        Camera camera = services().camera();
        cameraLockTimer--;
        if (cameraLockTimer == 0) {
            camera.setMinX((short) CAMERA_RELEASE_MIN_X);
            camera.setMaxX((short) CAMERA_RELEASE_MAX_X);
            return;
        }

        if (camera.getMinX() != CAMERA_RELEASE_MIN_X) {
            if (mainPlayer.getCentreX() >= 0x2D00) {
                camera.setMinX((short) CAMERA_RELEASE_MIN_X);
            } else {
                camera.setMinX((short) (camera.getMinX() - 4));
            }
        }

        if (camera.getMaxX() != CAMERA_RELEASE_MAX_X) {
            if (mainPlayer.getCentreX() < 0x2D00) {
                camera.setMaxX((short) CAMERA_RELEASE_MAX_X);
            } else {
                camera.setMaxX((short) (camera.getMaxX() + 4));
            }
        }
    }

    private void bindNativeP2(AbstractPlayableSprite current) {
        if (nativeP2Owner == current) {
            return;
        }
        RideState nativeState = nativeRideStates[PLAYER_SLOT_SIDEKICK];
        if (nativeP2Owner != null) {
            if (nativeState.isActive()) {
                extensionRideStates.computeIfAbsent(nativeP2Owner, ignored -> new RideState()).copyFrom(nativeState);
            }
            nativeP2StandingBits = 0;
        }
        nativeState.clear();
        nativeP2UsesExtensionState = false;
        if (current != null) {
            RideState restored = extensionRideStates.remove(current);
            if (restored != null) {
                nativeState.copyFrom(restored);
                nativeP2UsesExtensionState = true;
            }
        }
        nativeP2Owner = current;
    }

    private void bindMainPlayer(AbstractPlayableSprite current) {
        if (mainOwner == current) {
            return;
        }
        RideState mainState = nativeRideStates[PLAYER_SLOT_MAIN];
        if (mainOwner != null) {
            // Engine extension: a runtime main-character replacement is a new
            // identity, not the ROM's fixed Player_1 RAM slot. Release the old
            // owner and start the replacement with a clean native P1 state.
            releaseOwnedPlayer(mainOwner, mainState);
            mainState.clear();
        }
        mainOwner = current;
    }

    private void releaseMissingExtensions(List<PlayableEntity> participants) {
        for (Map.Entry<AbstractPlayableSprite, RideState> entry
                : new ArrayList<>(extensionRideStates.entrySet())) {
            if (containsIdentity(participants, entry.getKey())) {
                continue;
            }
            releaseExtension(entry.getKey(), entry.getValue());
            extensionRideStates.remove(entry.getKey());
        }
    }

    private void releaseExtension(AbstractPlayableSprite player, RideState state) {
        if (state.isActive()) {
            fallOffTree(player, state);
        }
    }

    private void releaseOwnedPlayer(AbstractPlayableSprite player, RideState state) {
        if (player != null && state.isActive()) {
            fallOffTree(player, state);
        }
    }

    private static boolean containsIdentity(List<PlayableEntity> participants, PlayableEntity target) {
        for (PlayableEntity participant : participants) {
            if (participant == target) {
                return true;
            }
        }
        return false;
    }

    private void setLastDecision(int slot, String decision) {
        if (slot >= 0) {
            lastDecision[slot] = decision;
        }
    }

    private static final class RideState implements RewindStateful<RideState.Snapshot> {
        private int progress;
        private boolean riding;
        private boolean releaseObjectControlPending;

        private boolean isActive() {
            return riding || releaseObjectControlPending;
        }

        private void clear() {
            progress = 0;
            riding = false;
            releaseObjectControlPending = false;
        }

        private void copyFrom(RideState other) {
            progress = other.progress;
            riding = other.riding;
            releaseObjectControlPending = other.releaseObjectControlPending;
        }

        @Override
        public Snapshot captureRewindStateValue() {
            return new Snapshot(progress, riding, releaseObjectControlPending);
        }

        @Override
        public void restoreRewindStateValue(Snapshot snapshot) {
            progress = snapshot.progress();
            riding = snapshot.riding();
            releaseObjectControlPending = snapshot.releaseObjectControlPending();
        }

        private record Snapshot(int progress, boolean riding, boolean releaseObjectControlPending) {
        }
    }

    /**
     * Obj_AIZ1TreeRevealControl parity shim.
     * Tracks the Events_fg_4 counter used by AIZ terrain reveal scripting.
     */
    // Package-private so session-level rewind tests can name the type directly.
    // The parent only spawns this control shim on the one-shot first-capture
    // transition, so a held rewind must recreate it.
    static final class AizTreeRevealControlObjectInstance extends AbstractObjectInstance
            implements SpawnCoordinateRewindRecreatable {
        // Mirrors object RAM word $2E (with low byte at $2F used for odd/even gating).
        private int timer2EWord;

        private AizTreeRevealControlObjectInstance() {
            this(0, 0);
        }

        AizTreeRevealControlObjectInstance(int x, int y) {
            super(new ObjectSpawn(x, y, 0, 0, 0, false, 0), "AIZ1TreeRevealControl");
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity playerEntity) {
            AbstractPlayableSprite player = (AbstractPlayableSprite) playerEntity;
            if (timer2EWord != 0 && eventsFg4 == 0) {
                setDestroyed(true);
                return;
            }

            timer2EWord = (timer2EWord - 1) & 0xFFFF;
            if (player == null) {
                return;
            }

            // Disasm parity:
            // move.w #$480,d0 / sub.w (Player_1+y_pos).w,d0 / lsr.w #3,d0 / addq.w #3,d0
            int target = (0x480 - (player.getCentreY() & 0xFFFF)) & 0xFFFF;
            target = (target >>> 3) + 3;
            if (Integer.compareUnsigned(target, eventsFg4) < 0 && (timer2EWord & 1) == 0) {
                return;
            }
            eventsFg4++;
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            // Logic-only control object.
        }
    }
}
