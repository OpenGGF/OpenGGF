package com.openggf.game.sonic3k.objects;

import com.openggf.camera.NativeViewportFraming;
import com.openggf.level.objects.ObjectVisualFacing;

import com.openggf.game.PlayableEntity;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.rewind.RewindStateful;
import com.openggf.game.sonic3k.Sonic3kLevelEventManager;
import com.openggf.game.sonic3k.Sonic3kLevelTitlePlcService;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.Sonic3kObjectArtProvider;
import com.openggf.game.sonic3k.audio.Sonic3kMusic;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.resources.S3kRuntimeArtCoordinator;
import com.openggf.game.sonic3k.runtime.S3kRuntimeStates;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.MultiBucketRenderable;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.level.render.PatternSpriteRenderer;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Knuckles-route LBZ1 miniboss staging box.
 *
 * <p>ROM: {@code Obj_LBZMinibossBoxKnux} at {@code sonic3k.asm:192641}. It
 * locks the camera over the Knuckles arena ({@code word_8CF70}), hosts two
 * closed boxes ({@code loc_8D046}, dx ±$20), spawns two {@code Obj_LBZMiniboss}
 * instances (subtypes 0/2), and after both report defeat ({@code $38} bits 0/2)
 * runs the Knuckles end-of-act sequence: gradual max-Y raise to {@code $A80},
 * five wall explosions at {@code y=$A20}, the Knuckles box-chunk swap, and the
 * end-sign handoff once the camera descends past {@code $A7C}.
 */
public final class LbzMinibossBoxKnuxInstance extends AbstractObjectInstance implements SpawnRewindRecreatable,
        MultiBucketRenderable, ObjectVisualFacing.Container {
    /** ROM word_8CF70 row 1: activation camera range (yMin,yMax,xMin,xMax). */
    private static final int PLC_BOSS_EXPLOSION = 0x83D64;
    private static final int RANGE_Y_MIN = 0x7B6;
    private static final int RANGE_Y_MAX = 0x9C0;
    private static final int RANGE_X_MIN = 0x3BA0;
    private static final int RANGE_X_MAX = 0x3CA0;
    /** ROM word_8CF70 row 2: locked camera bounds for the fight. */
    private static final int CAMERA_MIN_Y = 0x7B6;
    private static final int CAMERA_MAX_Y = 0x936;
    private static final int CAMERA_MIN_X = 0x3BC0;
    private static final int CAMERA_MAX_X = 0x3C80;
    private static final int BOX_CHILD_DX = 0x20;
    private static final int FIGHT_START_CAMERA_Y = 0x932;
    private static final int ARM_WAIT_FRAMES = 2 * 60 - 1;
    private static final int POST_DEFEAT_CHUNK_SWAP_WAIT = 0x1F;
    private static final int POST_DEFEAT_MAX_Y = 0xA80;
    /** ROM Obj_IncLevEndYGradual accumulates $8000 per frame. */
    private static final int INC_LEVEL_END_Y_STEP = 0x8000;
    private static final int SIGNPOST_CAMERA_Y = 0xA7C;
    private static final int[] WALL_EXPLOSION_X = {0x3C40, 0x3C80, 0x3CC0, 0x3D00, 0x3D40};
    private static final int WALL_EXPLOSION_Y = 0xA20;
    private static final int MUSIC_FADE_FRAMES = 90;
    private static final int LEVEL_MUSIC_FADE_FRAMES = 2 * 60;
    private static final int BOX_PALETTE_LINE = 2;
    private static final int SIGNPOST_APPARENT_ACT = 0;
    private static final int DEFEAT_BITS_COMPLETE = 0b101;

    private enum Phase {
        WAIT_CAMERA_RANGE,
        WAIT_FIGHT_START,
        ARM_WAIT,
        FIGHT,
        POST_DEFEAT,
        AWAIT_SIGNPOST_CAMERA,
        FADE_TO_LEVEL_MUSIC
    }

    private Phase phase = Phase.WAIT_CAMERA_RANGE;
    private final OptionalBoxRig leftRig = new OptionalBoxRig();
    private final OptionalBoxRig rightRig = new OptionalBoxRig();
    private int armTimer;
    // Both loc_72480 copies target the same _unkFA82 byte. Each boss has
    // its own animation cursor and $2E wait, but consumes that shared delay.
    private int openingDelay;
    private int defeatBits;
    private int chunkSwapTimer = -1;
    private boolean maxYRaiseActive;
    private int maxYAccumulator;
    private final WallExplosionState wallExplosions = new WallExplosionState();

    public LbzMinibossBoxKnuxInstance(ObjectSpawn spawn) {
        super(spawn, "LBZMinibossBoxKnux");
    }

    @Override
    public boolean isPersistent() {
        return true;
    }

    void setOpeningDelay(int delay) {
        openingDelay = delay;
    }

    int openingDelay() {
        return openingDelay;
    }

    /** ROM loc_72584: each defeated miniboss sets $38 bit(subtype) on this box. */
    public void onKnucklesMinibossDefeated(int subtype) {
        defeatBits |= 1 << (subtype & 0x07);
    }

    public int getDefeatBitsForTest() {
        return defeatBits;
    }

    public Phase getPhaseForTest() {
        return phase;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        if (isDestroyed()) {
            return;
        }
        if (!isPlayerKnuckles()) {
            ObjectLifetimeOps.deleteNoRespawn(this);
            return;
        }
        if (leftRig.value != null) {
            leftRig.value.update(services());
            rightRig.value.update(services());
        }
        tickWallExplosions();
        tickChunkSwap();
        switch (phase) {
            case WAIT_CAMERA_RANGE -> initializeWhenCameraInRange();
            case WAIT_FIGHT_START -> updateWaitFightStart();
            case ARM_WAIT -> updateArmWait();
            case FIGHT -> updateFight();
            case POST_DEFEAT -> {
                // POST_DEFEAT work is one-shot; tickChunkSwap advances to
                // AWAIT_SIGNPOST_CAMERA once the $1F wait expires.
            }
            case AWAIT_SIGNPOST_CAMERA -> updateAwaitSignpostCamera();
            case FADE_TO_LEVEL_MUSIC -> startSignpost();
        }
        // loc_8CFC8 creates the Child6_IncLevY worker with CreateChild6_Simple
        // -> AllocateObjectAfterCurrent (sonic3k.asm:192664-192699,177210-177231,
        // 37917-37930), which only ever returns a slot after this object. The
        // ascending Process_Sprites walk therefore reaches the worker later in
        // the same pass, including the pass that creates it.
        updateGradualMaxYRaise();
    }

    private void initializeWhenCameraInRange() {
        int cameraX = NativeViewportFraming.nativeX(services().camera()) & 0xFFFF;
        int cameraY = services().camera().getY() & 0xFFFF;
        if (cameraY < RANGE_Y_MIN || cameraY > RANGE_Y_MAX
                || cameraX < RANGE_X_MIN || cameraX > RANGE_X_MAX) {
            return;
        }
        ensureArtLoaded();
        var camera = services().camera();
        camera.setMinY((short) CAMERA_MIN_Y);
        camera.setMaxY((short) CAMERA_MAX_Y);
        camera.setMinX((short) CAMERA_MIN_X);
        camera.setMaxX((short) CAMERA_MAX_X);
        NativeViewportFraming.frameArena(camera);
        queueArenaArt();
        leftRig.value = new LbzMinibossBoxRig(getX() - BOX_CHILD_DX, getY());
        rightRig.value = new LbzMinibossBoxRig(getX() + BOX_CHILD_DX, getY());
        phase = Phase.WAIT_FIGHT_START;
    }

    private void updateWaitFightStart() {
        if ((services().camera().getY() & 0xFFFF) < FIGHT_START_CAMERA_Y) {
            return;
        }
        // ROM loc_8CFB2 -> bit 1: the subtype-0 box child starts the miniboss
        // music fade and both children arm the 2*60-1 frame wait.
        spawnFreeChild(() -> new SongFadeTransitionInstance(
                MUSIC_FADE_FRAMES, Sonic3kMusic.MINIBOSS_S3.id));
        armTimer = ARM_WAIT_FRAMES;
        phase = Phase.ARM_WAIT;
    }

    private void updateArmWait() {
        armTimer--;
        if (armTimer >= 0) {
            return;
        }
        // ROM loc_8D082: each box child releases its pieces, plays
        // sfx_BossActivate, and spawns Obj_LBZMiniboss with this box as parent.
        leftRig.value.release();
        rightRig.value.release();
        services().playSfx(Sonic3kSfx.BOSS_ACTIVATE.id);
        spawnKnucklesMiniboss(getX() - BOX_CHILD_DX, getY(), 0);
        spawnKnucklesMiniboss(getX() + BOX_CHILD_DX, getY(), 2);
        phase = Phase.FIGHT;
    }

    private void spawnKnucklesMiniboss(int x, int y, int subtype) {
        spawnChild(() -> {
            LbzMinibossInstance miniboss = new LbzMinibossInstance(new ObjectSpawn(
                    x & 0xFFFF, y & 0xFFFF, Sonic3kObjectIds.LBZ_MINIBOSS, subtype, 0, false, 0));
            miniboss.setKnucklesFightParent(this);
            return miniboss;
        });
    }

    private void updateFight() {
        if ((defeatBits & DEFEAT_BITS_COMPLETE) != DEFEAT_BITS_COMPLETE) {
            return;
        }
        // ROM loc_8CFC8: stop the HUD timer, fade to the level music, start the
        // gradual max-Y raise, blow open the wall, and arm the chunk swap.
        if (services().levelGamestate() != null) {
            services().levelGamestate().pauseTimer();
        }
        int levelMusicId = services().getCurrentLevelMusicId();
        if (levelMusicId > 0) {
            spawnFreeChild(() -> SongFadeTransitionInstance.toLevelMusic(levelMusicId));
        }
        maxYRaiseActive = true;
        maxYAccumulator = 0;
        // loc_8CFC8 writes Camera_stored_max_Y_pos and Camera_target_max_Y_pos
        // once, here; Obj_IncLevEndYGradual then moves Camera_max_Y_pos alone.
        var armCamera = services().camera();
        if (armCamera != null) {
            armCamera.setMaxYTarget((short) POST_DEFEAT_MAX_Y);
        }
        for (int x : WALL_EXPLOSION_X) {
            wallExplosions.add(new S3kBossExplosionController(x, WALL_EXPLOSION_Y, 0, services().rng()));
        }
        chunkSwapTimer = POST_DEFEAT_CHUNK_SWAP_WAIT;
        phase = Phase.POST_DEFEAT;
    }

    private void tickChunkSwap() {
        if (chunkSwapTimer < 0) {
            return;
        }
        chunkSwapTimer--;
        if (chunkSwapTimer >= 0) {
            return;
        }
        // ROM loc_8D020: Events_fg_4=$55 -> loc_53F50 swaps the three Knuckles
        // boss-area chunks.
        if (services().levelEventProvider() instanceof Sonic3kLevelEventManager manager
                && manager.getLbzEvents() != null) {
            manager.getLbzEvents().applyMinibossBoxOpenedChunkSwap(true);
        }
        if (phase == Phase.POST_DEFEAT) {
            phase = Phase.AWAIT_SIGNPOST_CAMERA;
        }
    }

    private void updateAwaitSignpostCamera() {
        if ((services().camera().getY() & 0xFFFF) < SIGNPOST_CAMERA_Y) {
            return;
        }
        // loc_8D02E merely installs Wait_FadeToLevelMusic. Its expired
        // $2E branches to Obj_EndSignControl on the next dispatch
        // (sonic3k.asm:192698-192703,179747-179762).
        phase = Phase.FADE_TO_LEVEL_MUSIC;
    }

    private void startSignpost() {
        // The music worker scans from the start of the object array, while
        // Obj_EndSignControl takes over this exact SST and installs $77 now.
        spawnDynamicObjectLowestFreeSlot(SongFadeTransitionInstance.toLevelMusic(services().getCurrentLevelMusicId()));
        int signpostX = getX();
        int slot = ObjectLifetimeOps.detachSlotForTransfer(this);
        ObjectLifetimeOps.deleteNoRespawn(this);
        var flow = ObjectConstructionContext.construct(services(), () -> new S3kBossDefeatSignpostFlow(
                signpostX, SIGNPOST_APPARENT_ACT,
                S3kBossDefeatSignpostFlow.CleanupAction.LOAD_MHZ2_OBJECT_PALETTE,
                0, 0, 0, 0, true, false, true));
        ObjectLifetimeOps.addReplacementAtTransferredSlot(services().objectManager(), flow, slot);
        flow.beginNativeReplacement(slot);
    }

    private void updateGradualMaxYRaise() {
        if (!maxYRaiseActive) {
            return;
        }
        var camera = services().camera();
        int currentMax = camera.getMaxY() & 0xFFFF;
        if (currentMax >= POST_DEFEAT_MAX_Y) {
            camera.setMaxY((short) POST_DEFEAT_MAX_Y);
            maxYRaiseActive = false;
            return;
        }
        maxYAccumulator += INC_LEVEL_END_Y_STEP;
        int delta = maxYAccumulator >>> 16;
        int nextMax = Math.min(POST_DEFEAT_MAX_Y, currentMax + delta);
        camera.setMaxYCurrent((short) nextMax);
    }

    private void tickWallExplosions() {
        for (S3kBossExplosionController controller : wallExplosions) {
            if (controller.isFinished()) {
                continue;
            }
            controller.tick();
            for (S3kBossExplosionController.PendingExplosion explosion : controller.drainPendingExplosions()) {
                if (explosion.playSfx()) {
                    services().playSfx(Sonic3kSfx.EXPLODE.id);
                }
                spawnChild(() -> new S3kBossExplosionChild(explosion.x(), explosion.y()));
            }
        }
    }

    /** Keeps absence before the camera gate distinct from an initialized box. */
    private static final class OptionalBoxRig implements RewindStateful<LbzMinibossBoxRig.Snapshot> {
        private LbzMinibossBoxRig value;

        @Override
        public LbzMinibossBoxRig.Snapshot captureRewindStateValue() {
            return value == null ? null : value.captureRewindStateValue();
        }

        @Override
        public void restoreRewindStateValue(LbzMinibossBoxRig.Snapshot state) {
            if (state == null) {
                value = null;
                return;
            }
            // The fixed piece-table order reconstructs each final index and its rig
            // owner. Every mutable position (including the anchor) is in the snapshot.
            value = new LbzMinibossBoxRig(0, 0);
            value.restoreRewindStateValue(state);
        }
    }

    /** Keeps the folded controllers on the default owner/base capture path. */
    private final class WallExplosionState implements Iterable<S3kBossExplosionController>,
            RewindStateful<WallExplosionState.Snapshot> {
        private final List<S3kBossExplosionController> entries = new ArrayList<>();

        private record Snapshot(S3kBossExplosionController.Snapshot[] controllers) {
            private Snapshot {
                controllers = controllers.clone();
            }

            @Override
            public S3kBossExplosionController.Snapshot[] controllers() { return controllers.clone(); }
        }

        private void add(S3kBossExplosionController controller) { entries.add(controller); }

        private boolean allFinished() {
            return entries.stream().allMatch(S3kBossExplosionController::isFinished);
        }

        @Override
        public Iterator<S3kBossExplosionController> iterator() { return entries.iterator(); }

        @Override
        public Snapshot captureRewindStateValue() {
            return new Snapshot(entries.stream().map(S3kBossExplosionController::captureSnapshot)
                    .toArray(S3kBossExplosionController.Snapshot[]::new));
        }

        @Override
        public void restoreRewindStateValue(Snapshot state) {
            entries.clear();
            var controllers = state.controllers();
            if (controllers.length == 0) {
                return;
            }
            // The registry restores the session RNG separately. Every controller must
            // share its current instance, in captured order, rather than clone its cursor.
            var sharedRng = services().rng();
            for (S3kBossExplosionController.Snapshot controller : controllers) {
                entries.add(S3kBossExplosionController.fromSnapshot(controller, sharedRng));
            }
        }
    }

    // Obj_LBZMinibossBoxKnux never draws itself; each loc_8D046 box child spawns ChildObjDat_8D25C
    // pieces that take ObjDat3_8D23C priority $100 at loc_8CE64 (sonic3k.asm:192888) and each
    // drifting piece rewrites $380 at loc_8CF10 (sonic3k.asm:192603). The rigs track the per-piece
    // word and this owner draws each piece in that piece's bucket.
    private static final int PRIORITY_BUCKET = LbzMinibossBoxRig.PIECE_PRIORITY_BUCKET;

    @Override
    public int getPriorityBucket() {
        return PRIORITY_BUCKET;
    }

    @Override
    public boolean isHighPriority(int bucket) {
        // ObjDat3_8D23C art make_art_tile(ArtTile_LBZMinibossBox,2,0) leaves bit 15 clear
        // (sonic3k.asm:192887) for every piece.
        return false;
    }

    @Override
    public int[] extraRenderBuckets() {
        return LbzMinibossBoxRig.extraRenderBuckets(PRIORITY_BUCKET, leftRig.value, rightRig.value);
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        appendRenderCommands(commands, PRIORITY_BUCKET);
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands, int bucket) {
        if (isDestroyed() || leftRig.value == null) {
            return;
        }
        PatternSpriteRenderer boxRenderer = getRenderer(Sonic3kObjectArtKeys.LBZ_MINIBOSS_BOX);
        if (boxRenderer == null) {
            return;
        }
        leftRig.value.draw(boxRenderer, BOX_PALETTE_LINE, bucket);
        rightRig.value.draw(boxRenderer, BOX_PALETTE_LINE, bucket);
    }

    private boolean isPlayerKnuckles() {
        return S3kRuntimeStates.resolvePlayerCharacter(
                services().zoneRuntimeRegistry(),
                services().configuration()) == PlayerCharacter.KNUCKLES;
    }

    // Obj_LBZMinibossBoxKnux calls sub_8D0EA once at the camera gate,
    // before creating either box. The jobs are global and the two rigs
    // do not wait on their completion (sonic3k.asm:192641-192653,192760-192771).
    private void queueArenaArt() {
        try {
            if (!S3kRuntimeArtCoordinator.queueGlobalPatternModule(services(),
                    Sonic3kConstants.ART_KOSM_LBZ_MINIBOSS_ADDR, Sonic3kConstants.ART_TILE_LBZ_MINIBOSS * 32)
                    || !S3kRuntimeArtCoordinator.queueGlobalPatternModule(services(),
                    Sonic3kConstants.ART_KOSM_LBZ_MINIBOSS_BOX_ADDR, Sonic3kConstants.ART_TILE_LBZ_MINIBOSS_BOX * 32)) {
                throw new IllegalStateException("LBZ miniboss art queue full");
            }
            var plc = services().gameService(Sonic3kLevelTitlePlcService.class);
            if (plc != null) plc.appendRaw(PLC_BOSS_EXPLOSION);
        } catch (java.io.IOException failure) {
            throw new java.io.UncheckedIOException("Unable to load LBZ miniboss art", failure);
        }
    }

    private void ensureArtLoaded() {
        ObjectRenderManager renderManager = services().renderManager();
        if (renderManager != null && Sonic3kObjectArtProvider.of(renderManager.getArtProvider()) instanceof Sonic3kObjectArtProvider provider) {
            provider.ensureStandaloneArtLoaded(Sonic3kObjectArtKeys.LBZ_MINIBOSS);
            provider.ensureStandaloneArtLoaded(Sonic3kObjectArtKeys.LBZ_MINIBOSS_BOX);
        }
    }
}
