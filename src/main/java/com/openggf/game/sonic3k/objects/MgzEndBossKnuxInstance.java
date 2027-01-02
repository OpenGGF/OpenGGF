package com.openggf.game.sonic3k.objects;

import com.openggf.sprites.playable.CutsceneControl;
import com.openggf.game.sonic3k.audio.S3kLevelMusicRestore;
import com.openggf.camera.NativeViewportFraming;
import com.openggf.sprites.playable.PlayableSpriteInternalAccess;
import com.openggf.level.objects.PlayerControlOwners;
import com.openggf.game.PlayableEntity;
import com.openggf.game.AbstractLevelEventManager;
import com.openggf.game.sonic3k.difficulty.MarbleGardenBossRecipe;
import com.openggf.game.sonic3k.objects.bosses.S3kSharedBossCameraGate;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.audio.Sonic3kMusic;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.level.objects.NativeLevelExitInternalAccess;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TouchResponseResult;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.ObjectControlState;

/**
 * S3K object $A2, the Knuckles-only Marble Garden Act 2 boss.
 *
 * <p>The locked-on ROM dispatches this object through a ground-fight state
 * machine ({@code Obj_MGZEndBossKnux}, {@code loc_6C72A..loc_6C88A}) rather
 * than through Sonic's flying/carry sequence.  It deliberately reuses the
 * MGZ drill vehicle's art, palette, hit handling and child rendering while
 * owning the distinct native routine/timer progression here.
 */
public final class MgzEndBossKnuxInstance extends MgzDrillingRobotnikInstance {
    // Player-only native control tail; directing must not advance this controller's
    // routine, timers, world flags, camera or level transition.
    private final PlayerControlOwners visualControlOwners = new PlayerControlOwners();

    @Override
    public void releasePlayersForVisualDirection() {
        for (var player : visualControlOwners.players()) {
            ObjectControlState.none().applyTo(player);
            visualControlOwners.relinquish(player).setControlLocked(false);
            player.setForcedInputMask(0);
        }
        visualControlOwners.clear();
    }

    private static final int ROUTINE_INIT = 0x00;
    private static final int ROUTINE_OPENING_WAIT = 0x02;
    private static final int ROUTINE_WAIT_FOR_CHILD = 0x04;
    private static final int ROUTINE_FIRST_WAIT = 0x06;
    private static final int ROUTINE_FIRST_DROP = 0x08;
    private static final int ROUTINE_SECOND_WAIT = 0x0A;
    private static final int ROUTINE_SECOND_DROP = 0x0C;
    private static final int ROUTINE_RESET = 0x0E;

    private static final int INITIAL_TIMER = 0x3F;
    private static final int FIRST_WAIT_TIMER = 0x1F;
    private static final int FIRST_DROP_TIMER = 0x87;
    private static final int SECOND_WAIT_TIMER = 0x3F;
    private static final int SECOND_DROP_TIMER = 0x9F;
    private static final int RESET_TIMER = (2 * 60) - 1;
    private static final int RESET_X = 0x3E18;
    private static final int RESET_Y = -0x58;
    private static final int INVULNERABLE_FRAMES = 0x20;

    // Obj_MGZEndBossKnux -> loc_6C6F4 -> loc_6C702. These are native
    // code-pointer phases, separate from the fight's routine byte.
    private static final int DORMANT = 0, STAGING = 1, ACTIVE = 2;
    private int admissionPhase;
    private final S3kSharedBossCameraGate cameraGate = new S3kSharedBossCameraGate();
    // sub_85D6A banks these native previous bounds. This encounter's later
    // capsule continuation uses the destination bank, not these saved words.
    private int storedMinY, storedMaxY, storedMinX, storedMaxX;
    private int nativeRoutine;
    private int nativeTimer;
    private boolean childReady;
    private int collapseEmissionCount;
    private int defeatTimer;
    private boolean capsuleSpawned;
    private boolean completionReady;
    private boolean fatalHitPending;
    private boolean lowReturnUsed;
    private boolean lowReturn;
    private int lowHoldTicks;
    private boolean defeatLocEntered;
    private boolean postResultsContinuation;
    private int postResultsInputTimer;
    private MotionSeed pendingFirstMotionSeed;
    private MotionSeed pendingSecondMotionSeed;
    private MotionSeed fa82MotionSeed;

    public record MotionSeed(int tableOffset, int angle, int baseX, int baseY) { }
    private static final int[][] DROP_OFFSETS = {
            {-0x0C, -0x2C}, {0x1A, -0x28}, {0x0C, -0x2C}, {-0x1A, -0x28},
            {0x14, 0x24}, {0x30, 0x1C}, {-0x14, 0x24}, {-0x30, 0x1C}
    };
    private static final int[][] FULL_VELOCITIES = {
            {-0x400, 0}, {-0x400, 0x400}, {0, 0x400}, {0x400, 0x400},
            {0x400, 0}, {0x400, -0x400}, {0, -0x400}, {-0x400, 0}
    };
    /** ROM: byte_6D598 (sonic3k.asm:144430-144431), written to $3A(a0) by loc_6D51A. */
    private static final int[] LOWER_DRILL_POSES = {0, 8, 0, 8, 0, 2, 0, 2};

    public MgzEndBossKnuxInstance(ObjectSpawn spawn) {
        this(spawn, false);
    }

    /** Internal finite encounter preset; native motion and endings remain owned here. */
    public MgzEndBossKnuxInstance(ObjectSpawn spawn, boolean counterCadence) {
        super(spawn, false, counterCadence);
    }

    @Override
    protected void initializeBossState() {
        super.initializeBossState();
        state.x = getSpawn().x();
        state.y = getSpawn().y();
        state.xFixed = state.x << 16;
        state.yFixed = state.y << 16;
        state.routine = ROUTINE_INIT;
        nativeRoutine = ROUTINE_INIT;
        nativeTimer = INITIAL_TIMER;
        childReady = false;
        collapseEmissionCount = 0;
        defeatTimer = 0;
        capsuleSpawned = false;
        completionReady = false;
        fatalHitPending = false;
        defeatLocEntered = false;
        postResultsContinuation = false;
        postResultsInputTimer = 0;
        pendingFirstMotionSeed = null;
        pendingSecondMotionSeed = null;
        fa82MotionSeed = null;
    }

    @Override
    protected void updateBossLogic(int vIntRunCount, PlayableEntity player) {
        if (admissionPhase == DORMANT) {
            admitPlacedBoss();
            return;
        }
        if (admissionPhase == STAGING) {
            prepareSharedBossAssetsAfterNativeFade();
            if (cameraGate.updateArena(services().camera(),
                    () -> S3kLevelMusicRestore.playCurrent(services(), Sonic3kMusic.MINIBOSS_S3.id))) {
                admissionPhase = ACTIVE;
            }
            // loc_6C6FA changes the code pointer and returns; children belong
            // to loc_6C72A on the following object update.
            return;
        }
        prepareSharedBossPresentation();
        if (state.invulnerable && --state.invulnerabilityTimer <= 0) {
            state.invulnerable = false;
        }
        if (state.defeated) {
            updateDefeat();
            return;
        }
        // loc_6C702 dispatches the current motion before loc_6D61E tests
        // the property cleared by the player (sonic3k.asm:143092-143098).
        updateAttack();
        if (fatalHitPending) {
            fatalHitPending = false;
            state.defeated = true;
            // loc_6D66A installs Wait_FadeToLevelMusic. BossDefeated_StopTimer
            // seeds $2E (sonic3k.asm:144513-144516,180905-180912).
            defeatTimer = 0x3F;
            stopLevelTimerOnBossDefeat();
            if (services().gameState() != null) {
                services().gameState().setBossDefeatConfirmedThisStep(true);
                services().gameState().addScore(1000);
            }
        }
    }

    private void updateAttack() {
        if (nativeRoutine == ROUTINE_INIT) {
            enter(ROUTINE_OPENING_WAIT, INITIAL_TIMER);
            return;
        }
        if (nativeRoutine == ROUTINE_OPENING_WAIT) {
            if (--nativeTimer < 0) enter(ROUTINE_WAIT_FOR_CHILD, 0);
            return;
        }
        switch (nativeRoutine) {
            case ROUTINE_WAIT_FOR_CHILD -> {
                if (childReady) {
                    enter(ROUTINE_FIRST_WAIT, FIRST_WAIT_TIMER);
                }
            }
            // The drill child retains the full trail warning. Shorten only
            // the vehicle's passes and turn, moving the collapse cues with it.
            case ROUTINE_FIRST_WAIT -> waitThen(ROUTINE_FIRST_DROP, hardEndBoss ? 123 : FIRST_DROP_TIMER);
            case ROUTINE_FIRST_DROP -> moveAndWait(hardEndBoss ? 37 : 0x28, ROUTINE_SECOND_WAIT,
                    hardEndBoss ? 55 : counterCadence && state.hitCount <= 4 ? 0x1F : SECOND_WAIT_TIMER);
            case ROUTINE_SECOND_WAIT -> waitThen(ROUTINE_SECOND_DROP, hardEndBoss ? 145 : SECOND_DROP_TIMER);
            case ROUTINE_SECOND_DROP -> {
                if (lowReturn && state.y <= services().camera().getY() + 0x90) {
                    lowReturn = false;
                    lowHoldTicks = 36;
                }
                if (lowHoldTicks > 0) lowHoldTicks--;
                else moveAndWait(hardEndBoss ? 66 : 0x48, ROUTINE_RESET, RESET_TIMER);
            }
            case ROUTINE_RESET -> {
                if (--nativeTimer < 0) {
                    state.x = RESET_X;
                    state.y = RESET_Y;
                    state.xFixed = state.x << 16;
                    state.yFixed = state.y << 16;
                    childReady = false;
                    enter(ROUTINE_WAIT_FOR_CHILD, INITIAL_TIMER);
                }
            }
            default -> throw new IllegalStateException("Unknown MGZ Knuckles boss routine " + nativeRoutine);
        }
    }

    private void admitPlacedBoss() {
        var camera = services().camera();
        if (camera == null) return;
        int x = NativeViewportFraming.nativeX(camera) & 0xFFFF, y = camera.getY() & 0xFFFF;
        // Check_CameraInRange, word_6C688: both ends inclusive; no character gate.
        if (y > 0x0128 || x < 0x3C78 || x > 0x3E78) {
            if (isCoarseXOutOfRange(state.x, x, coarseXCullRange())) {
                ObjectLifetimeOps.destroyRespawnableOffscreen(this);
            }
            return;
        }
        admitEndBossDifficulty();
        var module = services().gameModule();
        // Fresh intake at native admission, never construction/rewind. A new
        // provider abort propagates to frame discard and host teardown.
        var recipe = module == null ? null : module.getGameService(MarbleGardenBossRecipe.class);
        counterCadence = recipe == MarbleGardenBossRecipe.COUNTER_CADENCE;
        if (module != null && module.getLevelEventProvider() instanceof AbstractLevelEventManager events) {
            events.setBossActive(true);
        }
        if (services().gameState() != null) {
            services().gameState().setCurrentBossId(Sonic3kObjectIds.MGZ_END_BOSS_KNUX);
        }
        // sub_85D6A: flag, fade, raw 120 timer, stored previous bounds, destination.
        services().fadeOutMusic();
        storedMinY = camera.getMinY(); storedMaxY = camera.getMaxYTarget();
        storedMinX = camera.getMinX(); storedMaxX = camera.getMaxX();
        cameraGate.beginArena(camera, new S3kSharedBossCameraGate.LockBounds(
                0x0028, 0x0028, 0x3D78, 0x3D78), 120);
        admissionPhase = STAGING;
        prepareSharedBossAssetsAfterNativeFade();
    }

    @Override
    protected void recreateConstructionChildrenForRewind() {
        // This hook runs before phase-2 field restore. Dormant/staging A2 has
        // no constructor children. Captured fight children independently
        // recreate and reattach to this parent through their native links.
    }

    @Override
    public boolean isPersistent() {
        // loc_6C8F4 keeps the defeated object as the results waiter even
        // after the camera has left its spawn (sonic3k.asm:143247-143272).
        return defeatLocEntered;
    }

    @Override
    public boolean isHidden() {
        return admissionPhase != ACTIVE || defeatLocEntered || super.isHidden();
    }

    @Override
    public int getCollisionFlags() {
        return admissionPhase != ACTIVE ? 0 : super.getCollisionFlags();
    }

    private void waitThen(int nextRoutine, int nextTimer) {
        if (--nativeTimer < 0) {
            enter(nextRoutine, nextTimer);
        }
    }

    private void moveAndWait(int collapseAt, int nextRoutine, int nextTimer) {
        if (nativeTimer == collapseAt) {
            collapseEmissionCount++;
            services().playSfx(Sonic3kSfx.COLLAPSE.id);
            int cameraY = services().camera() == null ? state.y : services().camera().getY();
            boolean highBand = state.y > cameraY + 0x70;
            int emitterY = cameraY + (highBand ? 0xC8 : 0x18);
            spawnChild(() -> new MgzEndBossKnuxCollapseEmitter(state.x, emitterY, highBand));
        }
        state.xFixed += state.xVel << 8;
        state.yFixed += state.yVel << 8;
        state.updatePositionFromFixed();
        waitThen(nextRoutine, nextTimer);
    }

    private void enter(int routine, int timer) {
        nativeRoutine = routine;
        state.routine = routine;
        nativeTimer = timer;
        if (routine == ROUTINE_SECOND_WAIT && lowReturn && pendingSecondMotionSeed != null) {
            // Mark the same vertical return the tip and trail already previewed.
            int x = pendingSecondMotionSeed.baseX();
            int y = services().camera().getY() + 0xC8;
            services().playSfx(Sonic3kSfx.ALARM.id);
            spawnChild(() -> new MgzEndBossKnuxCollapseEmitter(x, y, true));
        }
        MotionSeed queuedSeed = routine == ROUTINE_FIRST_DROP ? pendingFirstMotionSeed
                : routine == ROUTINE_SECOND_DROP ? pendingSecondMotionSeed : null;
        if (queuedSeed != null) {
            MotionSeed seed = queuedSeed;
            int offsetIndex = Math.floorMod(seed.tableOffset() >> 1, DROP_OFFSETS.length);
            int velocityIndex = Math.floorMod(seed.angle() >> 1, FULL_VELOCITIES.length);
            // loc_6D51A writes byte_6D598 to $3A(a0) and halves the selector again
            // for byte_6D5A0 (sonic3k.asm:144385-144433).
            boolean flip = (offsetIndex >> 1) == 1 || (offsetIndex >> 1) == 2;
            setDrillPose(seed.angle(), flip, LOWER_DRILL_POSES[offsetIndex]);
            state.x = seed.baseX() + DROP_OFFSETS[offsetIndex][0];
            state.y = seed.baseY() + DROP_OFFSETS[offsetIndex][1];
            state.xFixed = state.x << 16; state.yFixed = state.y << 16;
            state.xVel = FULL_VELOCITIES[velocityIndex][0] >> 1;
            state.yVel = FULL_VELOCITIES[velocityIndex][1] >> 1;
            if (flip) state.xVel = -state.xVel;
            if (hardEndBoss) {
                state.xVel += state.xVel / 10;
                state.yVel += state.yVel / 10;
            }
            // loc_6D576 also allocates a fresh emitter on entry to each
            // drop. These are separate from both mid-drop collapse cues.
            services().playSfx(Sonic3kSfx.COLLAPSE.id);
            int cameraY = services().camera().getY();
            boolean highBand = state.y > cameraY + 0x70;
            int emitterY = cameraY + (highBand ? 0xC8 : 0x18);
            spawnChild(() -> new MgzEndBossKnuxCollapseEmitter(state.x, emitterY, highBand));
            if (routine == ROUTINE_FIRST_DROP) pendingFirstMotionSeed = null;
            else pendingSecondMotionSeed = null;
        }
    }

    /** ROM child flag $38 bit 2, raised by the drill child after its opening motion. */
    public void signalDrillChildReady() {
        childReady = true;
    }

    /**
     * Consumes the semantic equivalent of the drill-child-owned ROM
     * {@code _unkFA82/_unkFA8A} four-word seed before loc_6D51A begins a drop.
     * The event owner supplies the four native words; this object resolves
     * {@code byte_6D588}, {@code byte_6D5A0}, and {@code word_6D34E} locally,
     * without global scratch RAM or route/frame branches.
     */
    void beginFirstDrop(MotionSeed fa82Seed) { pendingFirstMotionSeed = fa82Seed; }
    void beginSecondDrop(MotionSeed fa8aSeed) { pendingSecondMotionSeed = fa8aSeed; }

    /** Exact semantic publisher for {@code sub_6D42E -> _unkFA82}. */
    MotionSeed generateFa82MotionSeed() {
        int random = services().rng().nextRaw();
        int displacement = (random & 0xFF) - 0x80;
        int selector = random & 1;
        if (displacement < 0) selector += 2;
        int tableOffset = selector << 1;
        int[] angles = {4, 2, 4, 2, 0x0C, 0x0A, 0x0C, 0x0A};
        int cameraX = NativeViewportFraming.nativeX(services().camera()) & 0xFFFF;
        int cameraY = services().camera().getY() & 0xFFFF;
        fa82MotionSeed = new MotionSeed(tableOffset, angles[selector],
                cameraX + 0xA8 + displacement, cameraY + 8);
        return fa82MotionSeed;
    }

    /** Exact semantic publisher for {@code sub_6D4DC -> _unkFA8A}. */
    MotionSeed generateFa8aMotionSeed() {
        if (fa82MotionSeed == null) {
            throw new IllegalStateException("FA8A cannot be published before the drill child publishes FA82");
        }
        int random = services().rng().nextRaw();
        int displacement = random & 0x7F;
        int selector = (random & 1) + 4;
        int[] selectorDelta = {2, 0, 0, 2};
        int priorSelector = Math.floorMod(fa82MotionSeed.tableOffset() >> 1, 4);
        int delta = selectorDelta[priorSelector];
        if (delta != 0) displacement = -displacement;
        selector += delta;
        int[] angles = {4, 2, 4, 2, 0x0C, 0x0A, 0x0C, 0x0A};
        int cameraX = NativeViewportFraming.nativeX(services().camera()) & 0xFFFF;
        if (hardEndBoss && state.hitCount == 1 && !lowReturnUsed) {
            // Commit before the tip moves. Use a vertical drill in an inner
            // lane so the stationary low opening is clear of both walls.
            lowReturnUsed = true;
            lowReturn = true;
            selector = displacement < 0 ? 6 : 4;
            displacement = displacement < 0 ? -56 : 56;
        }
        return new MotionSeed(selector << 1, angles[selector],
                cameraX + 0xA8 + displacement, 0x00F8);
    }

    // loc_6C7A0 switches the attacking subtype to 0. loc_6C81A sets 2
    // (sonic3k.asm:143144-143162,143186-143196). The angled joint, not
    // the body centre, retires the matching trail as the boss passes.
    boolean passedDrillTrail(boolean upward, int y) {
        boolean second = nativeRoutine < ROUTINE_FIRST_WAIT || nativeRoutine >= ROUTINE_SECOND_DROP;
        if (second != upward) return false;
        return upward ? angledDrillY() - 8 <= y : angledDrillY() + 8 >= y;
    }

    public int getNativeRoutineForTesting() { return nativeRoutine; }
    public int getNativeTimerForTesting() { return nativeTimer; }
    public int getCollapseEmissionCountForTesting() { return collapseEmissionCount; }
    public int getNativeXVelocityForTesting() { return state.xVel; }
    public int getNativeYVelocityForTesting() { return state.yVel; }
    public static int getCapsuleX() { return 0x3F40; }
    public static int getCapsuleY() { return 0x00B0; }

    @Override
    public void onPlayerAttack(PlayableEntity player, TouchResponseResult result) {
        if (admissionPhase != ACTIVE || state.invulnerable || state.defeated) {
            return;
        }
        state.hitCount--;
        if (state.hitCount <= 0) {
            state.hitCount = 0;
            fatalHitPending = true;
            return;
        }
        state.invulnerable = true;
        state.invulnerabilityTimer = INVULNERABLE_FRAMES;
        services().playSfx(Sonic3kSfx.BOSS_HIT.id);
    }

    @Override
    boolean isEndBossDefeatFadeStarted() {
        // loc_6C890 sets $38 bit 4 (sonic3k.asm:143224-143228), releasing
        // Obj_RobotnikShipWait, loc_6CC58, and both loc_6CEF0 lower drill parts.
        return defeatLocEntered;
    }

    private void updateDefeat() {
        // Wait_FadeToLevelMusic reloads the timer and jumps directly to
        // loc_6C890. Obj_Wait then owns the full 120 passes before loc_6C8B4
        // (sonic3k.asm:179747-179761,143224-143251).
        if (!defeatLocEntered) {
            if (--defeatTimer >= 0) return;
            defeatLocEntered = true;
            spawnFreeChild(() -> SongFadeTransitionInstance.toLevelMusic(Sonic3kMusic.MGZ2.id));
            defeatTimer = (2 * 60) - 1;
            spawnEndBossDefeatDebris();
            return;
        }
        if (!capsuleSpawned) {
            if (--defeatTimer >= 0) return;
            capsuleSpawned = true;
            // loc_6C8B4 clears Boss_flag before AllocateObject, including the
            // exhausted-slot outcome. Resume MGZ AniPLC at this same boundary.
            var module = services().gameModule();
            if (module != null && module.getLevelEventProvider() instanceof AbstractLevelEventManager events) {
                events.setBossActive(false);
            }
            services().gameState().setCurrentBossId(0);
            // loc_6C8B4 (sonic3k.asm:143232-143255) sets the wait flag even
            // on allocation failure. The results screen clears it (sonic3k.asm:62748-62757).
            services().gameState().setEndOfLevelActive(true);
            spawnFreeChild(() -> new MgzEndBossKnuxEggCapsuleInstance(new ObjectSpawn(
                    getCapsuleX(), getCapsuleY(), Sonic3kObjectIds.EGG_CAPSULE, 0, 0, false, 0)));
            if (services().camera() != null) {
                services().camera().setMinX(NativeViewportFraming.ratchetX(services().camera()));
                int targetMaxX = (services().camera().getMaxX() & 0xFFFF) + 0x118;
                services().camera().setMaxXTarget((short) targetMaxX);
                spawnChild(() -> new S3kIncLevelEndXGradualInstance(state.x, state.y));
            }
            return;
        }
        if (postResultsContinuation) {
            updatePostResultsContinuation();
        } else {
            if (services().camera() != null) {
                services().camera().setMinX(NativeViewportFraming.ratchetX(services().camera()));
            }
            if (!services().gameState().isEndOfLevelActive()) beginPostResultsContinuation();
        }
    }

    private void beginPostResultsContinuation() {
        postResultsContinuation = true;
        services().playMusic(S3kLevelMusicRestore.resolve(services(), Sonic3kMusic.MGZ2.id));
        var camera = services().camera();
        if (camera != null) {
            camera.setScrollLocked(true);
            camera.setMaxX((short) (camera.getMaxX() + 0x30));
        }
        if (services().playerQuery().mainPlayerOrNull() instanceof AbstractPlayableSprite main) {
            // loc_6C8F4 calls Restore_PlayerControl for P1, then clears the
            // logical pad and locks it (sonic3k.asm:143251-143264,180452-180462).
            S3kBossDefeatSignpostFlow.restoreNativePlayerControl(main);
            main.clearLogicalInputState();
            main.setForcedInputMask(0);
            CutsceneControl.lockInput(visualControlOwners.acquire(main));
        }
    }

    private void updatePostResultsContinuation() {
        PlayableEntity main = services().playerQuery().mainPlayerOrNull();
        int cameraX = services().camera() == null ? 0 : NativeViewportFraming.nativeX(services().camera()) & 0xFFFF;
        if (main == null || (main.getCentreX() & 0xFFFF) < cameraX + 0x150) {
            publishPostResultsInput(main);
            return;
        }
        completionReady = true;
        if (services().camera() != null) services().camera().setScrollLocked(false);
        // loc_6C932 branches to loc_6D13C at the right edge. Only this
        // exit selects CNZ1 (sonic3k.asm:143266-143271,143963-143966).
        NativeLevelExitInternalAccess.exitAct(services(), () ->
                NativeLevelExitInternalAccess.requestNamedLevelAdvance(services(), Sonic3kZoneIds.ZONE_CNZ, 0));
        ObjectLifetimeOps.destroyLatched(this);
    }

    /** ROM loc_86334: locked-player RIGHT, with an A+RIGHT pulse after pushing. */
    private void publishPostResultsInput(PlayableEntity player) {
        if (!(player instanceof AbstractPlayableSprite sprite)) return;
        int input = AbstractPlayableSprite.INPUT_RIGHT;
        if (postResultsInputTimer > 0) {
            postResultsInputTimer--;
            input |= AbstractPlayableSprite.INPUT_JUMP;
        }
        if (sprite.getPushing()) {
            postResultsInputTimer = 0x1F;
            input |= AbstractPlayableSprite.INPUT_JUMP;
        }
        // loc_86334 (sonic3k.asm:181382-181396) presses RIGHT every pass.
        // A is pressed on push, then held for the remainder of the pulse.
        int pressed = AbstractPlayableSprite.INPUT_RIGHT
                | (sprite.getPushing() ? AbstractPlayableSprite.INPUT_JUMP : 0);
        PlayableSpriteInternalAccess.setForcedInputMasks(visualControlOwners.acquire(sprite), input, pressed);
        sprite.setLogicalInputState(false, false, false, true,
                (input & AbstractPlayableSprite.INPUT_JUMP) != 0, sprite.getPushing());
    }

    public boolean isCapsuleSpawnedForTesting() { return capsuleSpawned; }
    public boolean isCompletionReady() { return completionReady; }

    @Override
    public boolean isHighPriority() {
        // loc_6C72A keeps ObjDat_MGZDrillBoss's low art priority, so the
        // cockpit passes behind the turf. Only loc_6C354 raises it on the
        // flying route (sonic3k.asm:143111-143129,144612-144616,142813-142816).
        return false;
    }

    @Override
    public int getPriorityBucket() {
        return defeatLocEntered ? 4 : 6;
    }

    @Override
    public boolean playingDefeat() {
        return state.defeated && !capsuleSpawned;
    }
}
