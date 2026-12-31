package com.openggf.game.sonic3k.objects;

import com.openggf.sprites.playable.CutsceneControl;
import com.openggf.camera.NativeViewportFraming;
import com.openggf.level.objects.PlayerControlOwners;

import com.openggf.game.PlayableEntity;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.runtime.S3kRuntimeStates;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectPlayerParticipationPolicy;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.SolidExecutionMode;
import com.openggf.level.objects.SolidObjectParams;
import com.openggf.level.objects.SolidObjectProvider;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.ObjectControlState;

import java.util.List;

/**
 * Shared route-8 floating egg prison used by S3K end sequences.
 *
 * <p>ROM reference: Obj_EggCapsule routine 8 (camera-relative descent/hover).
 * The capsule floats upside-down, pans with the camera, opens when its
 * separately dispatched underside button child ({@link S3kFloatingEggCapsuleButton})
 * sets parent {@code $38} bit 1, then runs the explosion, animal, and results
 * flow. The two propellers are their own child slots as well
 * ({@link S3kFloatingEggCapsulePropeller}).
 */
public abstract class AbstractS3kFloatingEndEggCapsuleInstance extends AbstractS3kEggCapsuleInstance
        implements SolidObjectProvider {
    private static final int OBJECT_ID = Sonic3kObjectIds.EGG_CAPSULE;
    protected static final int X_OFFSET = 0xA0;
    protected static final int Y_START_OFFSET = -0x40;
    private static final int Y_TARGET_OFFSET = 0x40;
    private static final int LEFT_BOUND_OFFSET = 0x30;
    private static final int RIGHT_BOUND_OFFSET = 0x110;

    private static final int SOLID_HALF_WIDTH = 0x2B;
    private static final int SOLID_HALF_HEIGHT = 0x18;
    // ChildObjDat_86B64 / ChildObjDat_86B6C (sonic3k.asm:182269-182278).
    private static final int BUTTON_CHILD_DY = 0x24;
    private static final int PROPELLER_CHILD_DX = 0x14;
    private static final int PROPELLER_CHILD_DY = -0x24;
    private static final int PROPELLER_COUNT = 2;
    private static final int SWING_MAX_SPEED = 0xC0;
    private static final int SWING_ACCELERATION = 0x10;

    private int currentX;
    private int currentY;
    private int ySubpixel;
    private int yVelocity = SWING_MAX_SPEED;
    private boolean swingDescending;
    private int xDirection = 1;
    private boolean buttonTriggered;

    protected final PlayerControlOwners resultControlOwners = new PlayerControlOwners();
    private boolean resultsStarted;
    private boolean releaseTriggered;
    private int buttonTriggerSource;
    private int buttonTriggerVIntRunCount = -1;
    private int openFrame = -1;
    private boolean routeInitPending;
    private boolean childAllocationAttempted;

    @Override
    public void releasePlayersForVisualDirection() {
        for (var sprite : resultControlOwners.players()) {
            ObjectControlState.none().applyTo(sprite);
            sprite.setControlLocked(false);
            sprite.setForcedAnimationId(-1);
        }
        resultControlOwners.clear();
    }

    protected AbstractS3kFloatingEndEggCapsuleInstance(int initialX, int initialY, String debugName) {
        this(initialX, initialY, debugName, false);
    }

    protected AbstractS3kFloatingEndEggCapsuleInstance(int initialX, int initialY, String debugName,
            boolean routeInitPending) {
        super(new ObjectSpawn(initialX, initialY, OBJECT_ID, 0, 0, false, 0), debugName);
        this.currentX = initialX;
        this.currentY = initialY;
        this.routeInitPending = routeInitPending;
    }

    @Override
    public int getX() {
        return currentX;
    }

    @Override
    public int getY() {
        return currentY;
    }

    @Override
    public boolean isPersistent() {
        return true;
    }

    @Override
    public String traceDebugDetails() {
        return String.format("cap=%s/%04X t=%s o=%s r=%s mf=%02X btn=%02X src=%s tf=%04X of=%04X",
                opened ? (resultsStarted ? "results" : "open") : "float",
                postOpenTimer & 0xFFFF,
                buttonTriggered ? "1" : "0",
                opened ? "1" : "0",
                resultsStarted ? "1" : "0",
                mappingFrame & 0xFF,
                buttonTriggered ? 8 : 0,
                switch (buttonTriggerSource) {
                    case 1 -> "p1";
                    case 2 -> "p2";
                    default -> "--";
                },
                buttonTriggerVIntRunCount & 0xFFFF,
                openFrame & 0xFFFF);
    }

    // ObjDat_EggCapsule (sonic3k.asm:182246-182250).
    @Override public int getOnScreenHalfWidth() { return 0x20; }
    @Override public int getOnScreenHalfHeight() { return 0x20; }

    @Override
    public boolean skipsCpuSidekickWhenRenderFlagOffScreen() {
        // Obj_EggCapsule (sonic3k.asm:181592-181603) delegates the body to
        // SolidObjectFull (sonic3k.asm:41045-41054), just like the button.
        return true;
    }

    @Override
    public SolidObjectParams getSolidParams() {
        return SolidObjectParams.of(SOLID_HALF_WIDTH, SOLID_HALF_HEIGHT, SOLID_HALF_HEIGHT);
    }

    @Override
    public SolidExecutionMode solidExecutionMode() {
        return SolidExecutionMode.MANUAL_CHECKPOINT;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        // Obj_EggCapsule pushes the routine-entry x_pos as SolidObjectFull's
        // d4 and tests the moved body (sonic3k.asm:181592-181603). The
        // engine's manual checkpoint supplies that same entry d4.
        onBeforeCapsuleUpdate();
        if (!opened) {
            if (routeInitPending) {
                // loc_8657A sees render_flags bit 1 and takes loc_86592: it
                // places the capsule from the camera, creates the button and
                // propeller children, then returns through SolidObjectFull and
                // Draw_Sprite. loc_8662A motion begins on the next entry
                // (sonic3k.asm:181618-181641,181684-181729).
                routeInitPending = false;
                initializeRoute8FromCamera();
                allocateRoute8Children();
                checkpointAll();
                return;
            }
            // A capsule placed directly at its patrol position has no
            // loc_86592 pass to observe; it still owns the same three slots.
            allocateRoute8Children();
            updateRoute8BeforeTrigger();
            if (buttonTriggered) {
                openCapsule();
            }
            // The routine-$08 opening entry changes the callback to LBZ's
            // table-selected $10, then falls through only the shared
            // Swing_UpAndDown/MoveSprite2 tail. loc_866F4 starts next entry.
            updateSwingAndMove(false);
            checkpointAll();
        } else if (!resultsStarted) {
            // Both sub_868F8 and sub_86984 pre-decrement the $40 word and
            // branch while the signed result remains non-negative.
            postOpenTimer--;
            if (postOpenTimer < 0
                    && playerEntity instanceof AbstractPlayableSprite player
                    && shouldStartResults(player)) {
                startResults(player);
            }
            updateSwingAndMove(true);
            checkpointAll();
        } else if (resultsStarted && !releaseTriggered) {
            onResultsActiveWait();
            if (services().gameState().isEndOfLevelFlag()) {
                releaseTriggered = true;
                onEndingPoseLockClear();
                onResultsComplete();
            }
            updateSwingAndMove(true);
            checkpointAll();
        } else {
            updateSwingAndMove(true);
            checkpointAll();
        }
    }

    protected void onBeforeCapsuleUpdate() {
        // Route-specific pre-dispatch state.
    }

    /** Camera origin for the native capsule patrol, independent of presentation framing. */
    protected int patrolCameraX() {
        return NativeViewportFraming.nativeX(services().camera());
    }

    /**
     * loc_86592 creates ChildObjDat_86B64 (one loc_8675C button), then
     * tail-calls CreateChild1_Normal for ChildObjDat_86B6C (two loc_86802
     * propellers) whatever the first result was (sonic3k.asm:181638-181641,
     * 182269-182278). Each AllocateObjectAfterCurrent search starts after
     * this capsule (sonic3k.asm:177015-177044); a full table stops the group
     * and leaves those parts absent, so a capsule without a button never opens.
     */
    private void allocateRoute8Children() {
        if (childAllocationAttempted) {
            return;
        }
        childAllocationAttempted = true;
        int parentX = currentX & 0xFFFF;
        int parentY = currentY & 0xFFFF;
        spawnChild(() -> new S3kFloatingEggCapsuleButton(new ObjectSpawn(
                parentX, (parentY + BUTTON_CHILD_DY) & 0xFFFF, OBJECT_ID, 0, 0, false, 0), this));
        for (int i = 0; i < PROPELLER_COUNT; i++) {
            int dx = i == 0 ? -PROPELLER_CHILD_DX : PROPELLER_CHILD_DX;
            int subtype = i << 1;
            var propeller = spawnChild(() -> new S3kFloatingEggCapsulePropeller(new ObjectSpawn(
                    (parentX + dx) & 0xFFFF, (parentY + PROPELLER_CHILD_DY) & 0xFFFF,
                    OBJECT_ID, subtype, 0, false, 0), this));
            if (propeller.getSlotIndex() < 0) {
                return;
            }
        }
    }

    /**
     * loc_867AA (sonic3k.asm:181858-181862): the button child sets parent
     * {@code $38} bit 1. loc_8662A tests it after its movement on the
     * parent's next routine entry (sonic3k.asm:181684-181729).
     */
    final void signalButtonPressed(boolean nativeP1, int vIntRunCount) {
        buttonTriggered = true;
        buttonTriggerSource = nativeP1 ? 1 : 2;
        buttonTriggerVIntRunCount = vIntRunCount;
    }

    private void initializeRoute8FromCamera() {
        int cameraX = patrolCameraX();
        int cameraY = services().camera().getY();

        currentX = (cameraX + X_OFFSET) & 0xFFFF;
        currentY = (cameraY + Y_START_OFFSET) & 0xFFFF;
        ySubpixel = 0;
        xDirection = 1;
        yVelocity = SWING_MAX_SPEED;
        swingDescending = false;
    }

    private void updateRoute8BeforeTrigger() {
        int cameraX = patrolCameraX();
        int cameraY = services().camera().getY();

        // ROM loc_8662A compares the current x_pos against the current
        // camera-relative edge, possibly negates $3A, then adds $3A. It does
        // not clamp overshoot (sonic3k.asm:181695-181716).
        if (xDirection >= 0) {
            int rightBound = (cameraX + RIGHT_BOUND_OFFSET) & 0xFFFF;
            if (Integer.compareUnsigned(rightBound, currentX & 0xFFFF) < 0) {
                xDirection = -xDirection;
            }
        } else {
            int leftBound = (cameraX + LEFT_BOUND_OFFSET) & 0xFFFF;
            if (Integer.compareUnsigned(leftBound, currentX & 0xFFFF) >= 0) {
                xDirection = -xDirection;
            }
        }
        currentX = (currentX + xDirection) & 0xFFFF;

        int targetY = (cameraY + targetYOffset()) & 0xFFFF;
        int yStep = Integer.compareUnsigned(targetY, currentY & 0xFFFF) > 0 ? 0x4000 : -0x4000;
        addYLongword(yStep);
    }

    protected int targetYOffset() {
        return Y_TARGET_OFFSET;
    }

    private void updateSwingAndMove(boolean postOpenRouteEntry) {
        updateSwingVelocity();
        if (!opened || !postOpenRouteEntry || applyPostOpenRouteMovement()) {
            addYLongword(yVelocity << 8);
        }
    }

    /**
     * Route-specific work performed after {@code Swing_UpAndDown} on each
     * opened-capsule entry and immediately before the ordinary
     * {@code MoveSprite2} Y step.
     *
     * <p>The shared routes return {@code true}. A route may return
     * {@code false} only when its native branch replaces that entry's movement;
     * the swing velocity has already advanced.</p>
     */
    protected boolean applyPostOpenRouteMovement() {
        return true;
    }

    /** Native capsule {@code x_pos}; exposed for a route-owned movement hook. */
    protected final int capsuleX() {
        return currentX & 0xFFFF;
    }

    /** Native capsule {@code x_pos}; preserves word-width writes. */
    protected final void setCapsuleX(int x) {
        currentX = x & 0xFFFF;
    }

    private void updateSwingVelocity() {
        int velocity;
        if (!swingDescending) {
            velocity = yVelocity - SWING_ACCELERATION;
            if (velocity <= -SWING_MAX_SPEED) {
                swingDescending = true;
                velocity += SWING_ACCELERATION;
            }
        } else {
            velocity = yVelocity + SWING_ACCELERATION;
            if (velocity >= SWING_MAX_SPEED) {
                swingDescending = false;
                velocity -= SWING_ACCELERATION;
            }
        }
        yVelocity = velocity;
    }

    private void addYLongword(int delta) {
        int full = ((currentY & 0xFFFF) << 16) | (ySubpixel & 0xFFFF);
        full += delta;
        currentY = (full >>> 16) & 0xFFFF;
        ySubpixel = full & 0xFFFF;
    }

    private void openCapsule() {
        if (opened) {
            return;
        }
        initializeCapsuleOpening();
        openFrame = buttonTriggerVIntRunCount + 1;
        spawnOpeningChildren();
        onParentOpen();
    }

    protected void onParentOpen() {
        // Zone-specific sub_865DE side effects.
    }

    @Override
    protected final boolean locksNativeP2CpuOnOpen() {
        // sub_865DE excludes MGZ (sonic3k.asm:181652-181657). The other
        // routes retain their existing boss or onParentOpen lock ownership.
        return false;
    }

    @Override
    protected final AbstractObjectInstance createCapsuleAnimal(ObjectSpawn spawn) {
        return new Mgz2CapsuleAnimalInstance(spawn, this);
    }

    final boolean hasStartedResults() {
        return resultsStarted;
    }

    boolean isResultsWindowCleared() {
        if (!resultsStarted) {
            return false;
        }
        var gameState = services().gameState();
        return gameState != null && !gameState.isEndOfLevelActive();
    }

    protected boolean shouldStartResults(AbstractPlayableSprite player) {
        return !player.getAir()
                && player.getXSpeed() == 0
                && player.getYSpeed() == 0
                && player.getGSpeed() == 0;
    }

    protected void startResults(AbstractPlayableSprite player) {
        if (resultsStarted) {
            return;
        }
        resultsStarted = true;
        services().gameState().setEndOfLevelFlag(false);
        services().gameState().setEndOfLevelActive(true);
        if (shouldLockPlayersForResults()) {
            for (PlayableEntity candidate : playerQuery(player)
                    .playersFor(resultsLockParticipationPolicy())) {
                if (candidate instanceof AbstractPlayableSprite sprite) {
                    lockForResults(sprite);
                }
            }
        }
        spawnResultsScreen();
    }

    protected AbstractObjectInstance createResultsScreen() {
        return com.openggf.level.objects.ObjectConstructionContext.construct(
                services(),
                () -> new S3kResultsScreenObjectInstance(
                        getPlayerCharacter(), services().currentAct()));
    }

    protected void spawnResultsScreen() {
        spawnChild(this::createResultsScreen);
    }

    protected boolean shouldLockPlayersForResults() {
        return true;
    }

    protected ObjectPlayerParticipationPolicy resultsLockParticipationPolicy() {
        return ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS;
    }

    protected void lockForResults(AbstractPlayableSprite sprite) {
        resultControlOwners.add(sprite);
        CutsceneControl.lockInput(sprite);
        ObjectControlState.nativeBit7FullControl().applyTo(sprite);
        sprite.setXSpeed((short) 0);
        sprite.setYSpeed((short) 0);
        sprite.setGSpeed((short) 0);
        sprite.setAnimationId(Sonic3kAnimationIds.VICTORY);
        sprite.setForcedAnimationId(Sonic3kAnimationIds.VICTORY);
    }

    protected PlayerCharacter getPlayerCharacter() {
        return S3kRuntimeStates.resolvePlayerCharacter(
                services().zoneRuntimeRegistry(),
                services().configuration());
    }

    protected void onResultsComplete() {
        // Zone-specific post-results handoff.
    }

    protected void onResultsActiveWait() {
        // Zone-specific Obj_EggCapsule routine $0C side effects.
    }

    protected void onEndingPoseLockClear() {
        // Zone-specific Check_TailsEndPose side effects.
    }

    private ObjectPlayerQuery playerQuery(PlayableEntity updatePlayer) {
        ObjectPlayerQuery query = services().playerQuery();
        return new ObjectPlayerQuery(() -> updatePlayer, query::sidekicks);
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.EGG_CAPSULE);
        if (renderer == null || !renderer.isReady()) {
            return;
        }
        // The button and propellers draw from their own slots.
        renderer.drawFrameIndex(mappingFrame, currentX, currentY, false, true);
    }
}
