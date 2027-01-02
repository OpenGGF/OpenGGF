package com.openggf.game.sonic3k.objects;

import com.openggf.game.sonic3k.audio.S3kLevelMusicRestore;
import com.openggf.level.LevelFrameRuntimeAccess;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.camera.Camera;
import com.openggf.game.PlayableEntity;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.sonic3k.S3kPaletteOwners;
import com.openggf.game.sonic3k.S3kPaletteWriteSupport;
import com.openggf.game.sonic3k.audio.Sonic3kMusic;
import com.openggf.game.sonic3k.events.S3kCnzEventWriteSupport;
import com.openggf.game.sonic3k.objects.bosses.CnzEndBossBoundaryController;
import com.openggf.game.sonic3k.objects.bosses.S3kSharedBossCameraGate;
import com.openggf.game.sonic3k.runtime.S3kRuntimeStates;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.Level;
import com.openggf.level.Palette;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectRangeOps;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.level.objects.SubpixelMotion;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.physics.ObjectTerrainUtils;

import java.util.List;

/**
 * Rival Knuckles cutscene for the first CNZ Act 2 encounter.
 *
 * <p>ROM reference: {@code CutsceneKnux_CNZ2A}.
 */
public class CutsceneKnucklesCnz2AInstance extends AbstractObjectInstance
        implements SpawnRewindRecreatable, ObjectVisualFacing.Source {
    @Override public ObjectVisualFacing.Basis nativeFacing() {
        // This legacy-named field is the native cutscene X-flip bit. Set mirrors the right-facing Knuckles basis to left.
        return facingRight ? ObjectVisualFacing.Basis.LEFT : ObjectVisualFacing.Basis.RIGHT;
    }

    private static final int CAMERA_LOCK_X = 0x1D00;
    private static final int CAMERA_LOCK_Y = 0x0280;
    private static final int CAMERA_RANGE_MIN_X = 0x1C00;
    private static final int CAMERA_RANGE_MAX_X = 0x1E00;
    private static final int CAMERA_RANGE_MIN_Y = 0x0176;
    private static final int CAMERA_RANGE_MAX_Y = 0x0300;
    private static final int MUSIC_FADE_WAIT = 2 * 60;
    private static final int PRE_JUMP_WAIT = 0x3F;
    private static final int POST_BOUNCE_WAIT = 0x3F;
    private static final int FIRST_JUMP_X_VEL = 0x0140;
    private static final int FIRST_JUMP_Y_VEL = -0x0600;
    private static final int FINAL_JUMP_X_VEL = 0x0400;
    private static final int FINAL_JUMP_Y_VEL = -0x0600;
    // ObjSlot_CutsceneKnux: width_pixels=$1C, height_pixels=$18.
    private static final int RENDER_HALF_WIDTH = 0x1C;
    private static final int RENDER_HALF_HEIGHT = 0x18;

    // Raw animation data at byte_666AF, byte_666B9, and byte_666BF.
    private static final int[] RAW_JUMP = {1, 8, 4, 8, 5, 8, 6, 8, 7, 0xFC};
    private static final int[] RAW_LAND_TO_LAUGH = {7, 0x1C, 0x1C, 0x1D, 0xF8, 6};
    private static final int[] RAW_LAUGH_LOOP = {7, 0x1E, 0x1F, 0xFC};

    private enum Phase { INIT, CAMERA_LOCK, PRE_JUMP_WAIT, MULTI_BOUNCE, LAUGH_WAIT, FINAL_JUMP }
    private enum RawAnimationScript { LAUGH_LOOP, JUMP, LAND_TO_LAUGH }

    private Phase phase = Phase.INIT;
    private int currentX;
    private int currentY;
    private int xSub;
    private int ySub;
    private int xVel;
    private int yVel;
    private int timer;
    private int bounceIndex;
    private int mappingFrame;
    private int animationTick;
    private int animationIndex;
    private RawAnimationScript rawAnimationScript = RawAnimationScript.LAUGH_LOOP;
    private int storedMinX;
    private int storedMaxX;
    private int storedMinY;
    private int storedMaxYTarget;
    private final S3kSharedBossCameraGate cameraGate = new S3kSharedBossCameraGate();
    private boolean facingRight;
    private boolean visible = true;
    private byte[] savedPaletteLine2;
    private CutsceneKnuxCnz2WallInstance blockingWall;

    // ROM ChildObjDat_66560: the blocking wall child is placed at parentX-$20,
    // parentY-$6C (docs/skdisasm/sonic3k.asm:135028, applied by CreateChild1_Normal
    // at :177022-177033).
    private static final int WALL_OFFSET_X = -0x20;
    private static final int WALL_OFFSET_Y = -0x6C;

    private static volatile CutsceneKnucklesCnz2AInstance activeInstance;

    public CutsceneKnucklesCnz2AInstance(ObjectSpawn spawn) {
        super(spawn, "CutsceneKnuxCNZ2A");
        this.currentX = spawn.x();
        this.currentY = spawn.y();
    }

    @Override
    public int getX() {
        return currentX;
    }

    @Override
    public int getY() {
        return currentY;
    }

    public int getRoutine() {
        return phase.ordinal() * 2;
    }

    public static CutsceneKnucklesCnz2AInstance getActiveInstance() {
        return activeInstance;
    }

    static CutsceneKnucklesCnz2AInstance activeInstance(ObjectManager objectManager) {
        if (objectManager != null) {
            CutsceneKnucklesCnz2AInstance managed = objectManager
                    .activeObjectsOfType(CutsceneKnucklesCnz2AInstance.class).stream()
                    .filter(CutsceneKnucklesCnz2AInstance::isButtonTargetActive)
                    .findFirst()
                    .orElse(null);
            if (managed != null) {
                return managed;
            }
        }
        return activeInstance != null && !activeInstance.isDestroyed() ? activeInstance : null;
    }

    private boolean isButtonTargetActive() {
        return phase != Phase.INIT && !isDestroyed();
    }


    void rewindAttachBlockingWall(CutsceneKnuxCnz2WallInstance wall) {
        blockingWall = wall;
    }

    public static void clearActiveInstance() {
        activeInstance = null;
    }

    public static void clearActiveInstanceForTests() {
        clearActiveInstance();
    }


    @Override
    public boolean isPersistent() {
        return true;
    }

    @Override
    public boolean isHighPriority() {
        return true;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        if (!passesNativeCameraRangeGate()) {
            return;
        }
        if (phase == Phase.INIT && isPlayerKnuckles()) {
            setDestroyed(true);
            return;
        }

        switch (phase) {
            case INIT -> routineInit();
            case CAMERA_LOCK -> routineCameraLock();
            case PRE_JUMP_WAIT -> routinePreJumpWait();
            case MULTI_BOUNCE -> routineMultiBounce();
            case LAUGH_WAIT -> routineLaughWait();
            case FINAL_JUMP -> routineFinalJump();
        }
    }

    private void routineInit() {
        snapshotPaletteLine2();
        AizIntroArtLoader.loadAllIntroArt(services());
        AizIntroArtLoader.applyKnucklesPalette(services());

        Camera camera = services().camera();
        storedMinX = camera.getMinX() & 0xFFFF;
        storedMaxX = camera.getMaxX() & 0xFFFF;
        storedMinY = camera.getMinY() & 0xFFFF;
        storedMaxYTarget = camera.getMaxYTarget() & 0xFFFF;

        services().fadeOutMusic();
        // loc_622E4 (sonic3k.asm:129121-129128) closes the room at $1D00.
        // The solid in front of Knuckles stops even a 352px left edge short.
        var bounds = new S3kSharedBossCameraGate.LockBounds(
                CAMERA_LOCK_Y, CAMERA_LOCK_Y, CAMERA_LOCK_X, CAMERA_LOCK_X);
        if (LevelFrameRuntimeAccess.usesWideEventWindow(camera)) {
            cameraGate.beginArena(camera, bounds, MUSIC_FADE_WAIT);
        } else {
            cameraGate.begin(camera, bounds, MUSIC_FADE_WAIT);
        }
        activeInstance = this;
        phase = Phase.CAMERA_LOCK;
        // ObjSlot_CutsceneKnux supplies mapping_frame=$16. loc_622E4 installs
        // byte_666BF but leaves the fresh SST animation timer/index at zero.
        mappingFrame = 0x16;
        animationTick = 0;
        animationIndex = 0;
        rawAnimationScript = RawAnimationScript.LAUGH_LOOP;

        // ROM loc_622E4: CreateChild1_Normal(ChildObjDat_66560) spawns the invisible
        // SolidObjectFull2 wall (loc_62458) that blocks Sonic from running past
        // Knuckles for the duration of the cutscene.
        int wallX = getSpawn().x() + WALL_OFFSET_X;
        int wallY = getSpawn().y() + WALL_OFFSET_Y;
        blockingWall = spawnChild(() ->
                new CutsceneKnuxCnz2WallInstance(buildSpawnAt(wallX, wallY), this));
    }

    private void routineCameraLock() {
        animateRaw();
        Camera camera = services().camera();
        if (!cameraGate.update(camera,
                () -> S3kLevelMusicRestore.playCurrent(services(), Sonic3kMusic.KNUCKLES.id),
                LevelFrameRuntimeAccess.eventTriggerX(camera) & 0xFFFF)) {
            return;
        }
        timer = PRE_JUMP_WAIT;
        phase = Phase.PRE_JUMP_WAIT;
    }

    private void routinePreJumpWait() {
        animateRaw();
        if (timer > 0) {
            timer--;
            return;
        }
        facingRight = true;
        startJump(FIRST_JUMP_X_VEL, FIRST_JUMP_Y_VEL);
        phase = Phase.MULTI_BOUNCE;
    }

    private void routineMultiBounce() {
        updateJumpMotion();
        if (yVel < 0) {
            return;
        }
        var floor = ObjectTerrainUtils.checkFloorDist(currentX, currentY, 0x13);
        if (!floor.hasCollision() || floor.distance() >= 0) {
            return;
        }

        applyFloorContact(floor.distance());
    }

    private void applyFloorContact(int floorDistance) {
        if (bounceIndex == 0) {
            bounceIndex = 1;
            xVel = -0x0100;
            yVel = -0x0400;
            facingRight = !facingRight;
            return;
        }
        if (bounceIndex == 1) {
            bounceIndex = 2;
            xVel = 0x0100;
            yVel = -0x0400;
            facingRight = !facingRight;
            return;
        }

        currentY += floorDistance;
        facingRight = false;
        timer = POST_BOUNCE_WAIT;
        phase = Phase.LAUGH_WAIT;
        mappingFrame = 0x1C;
        animationTick = 0;
        animationIndex = 0;
        rawAnimationScript = RawAnimationScript.LAND_TO_LAUGH;
    }

    @Override
    protected void afterRewindRestoreSettled() {
        if (phase != Phase.INIT && !isDestroyed()) {
            activeInstance = this;
        } else if (activeInstance == this) {
            activeInstance = null;
        }
    }

    private void routineLaughWait() {
        animateRaw();
        if (timer > 0) {
            timer--;
            return;
        }
        facingRight = true;
        startJump(FINAL_JUMP_X_VEL, FINAL_JUMP_Y_VEL);
        phase = Phase.FINAL_JUMP;
    }

    private void routineFinalJump() {
        updateJumpMotion();
        // loc_623FE tests render_flags bit 7 after MoveSprite. That flag was
        // produced by the preceding frame's Draw_Sprite, so its position is
        // this frame's pre-update anchor, with the ObjSlot_CutsceneKnux
        // width/height bytes as the renderer's bounds.
        if (isPreUpdateWithinRenderSpriteBounds(RENDER_HALF_WIDTH, RENDER_HALF_HEIGHT)) {
            return;
        }

        S3kCnzEventWriteSupport.setWallGrabSuppressed(services(), false);
        restoreStoredCameraBounds();
        restorePaletteLine2Snapshot();
        spawnFreeChild(() -> SongFadeTransitionInstance.toLevelMusic(Sonic3kMusic.CNZ2.id));
        if (blockingWall != null) {
            // ROM loc_62458 deletes the wall child once the parent's destroyed
            // status bit is set; mirror that immediately on cutscene completion.
            blockingWall.setDestroyed(true);
            blockingWall = null;
        }
        activeInstance = null;
        setDestroyed(true);
    }

    @Override
    public int getOnScreenHalfWidth() {
        return RENDER_HALF_WIDTH;
    }

    @Override
    public int getOnScreenHalfHeight() {
        return RENDER_HALF_HEIGHT;
    }

    private void snapshotPaletteLine2() {
        Level level = services().currentLevel();
        if (level == null || level.getPaletteCount() <= 1) {
            return;
        }
        Palette palette = level.getPalette(1);
        savedPaletteLine2 = new byte[Palette.PALETTE_SIZE * 3];
        for (int i = 0; i < Palette.PALETTE_SIZE; i++) {
            Palette.Color color = palette.getColor(i);
            savedPaletteLine2[i * 3] = color.r;
            savedPaletteLine2[i * 3 + 1] = color.g;
            savedPaletteLine2[i * 3 + 2] = color.b;
        }
    }

    private void restorePaletteLine2Snapshot() {
        Level level = services().currentLevel();
        if (level == null || level.getPaletteCount() <= 1
                || savedPaletteLine2 == null || savedPaletteLine2.length != Palette.PALETTE_SIZE * 3) {
            return;
        }
        Palette restored = new Palette();
        for (int i = 0; i < Palette.PALETTE_SIZE; i++) {
            restored.setColor(i, new Palette.Color(
                    savedPaletteLine2[i * 3],
                    savedPaletteLine2[i * 3 + 1],
                    savedPaletteLine2[i * 3 + 2]));
        }
        S3kPaletteWriteSupport.applyPaletteLine(
                services().paletteOwnershipRegistryOrNull(),
                level,
                services().graphicsManager(),
                S3kPaletteOwners.CNZ2_CUTSCENE_RESTORE,
                S3kPaletteOwners.PRIORITY_CUTSCENE_OVERRIDE,
                1,
                restored,
                true);
    }

    private void restoreStoredCameraBounds() {
        // CreateChild1_Normal (sonic3k.asm:177015-177045) consumes
        // ChildObjDat_66568 (sonic3k.asm:135034-135041) until a slot is unavailable.
        var minY = spawnAfterCurrentSibling(() -> CnzEndBossBoundaryController.decreaseMinY(
                currentX, currentY, storedMinY));
        if (minY.getSlotIndex() >= 0) {
            var minX = spawnAfterCurrentSibling(() -> CnzEndBossBoundaryController.decreaseMinX(
                    currentX, currentY, storedMinX));
            if (minX.getSlotIndex() >= 0) {
                spawnAfterCurrentSibling(() -> CnzEndBossBoundaryController.increaseMaxX(
                        currentX, currentY, storedMaxX));
            }
        }
        // loc_623FE (sonic3k.asm:129209-129216) restores the Y target even if allocation stopped.
        services().camera().setMaxYTarget((short) storedMaxYTarget);
    }

    private boolean isCameraInActivationRange() {
        Camera camera = services().camera();
        // word_6228E (sonic3k.asm:129091-129101) selects the first encounter.
        int cameraX = LevelFrameRuntimeAccess.eventTriggerX(camera) & 0xFFFF;
        int cameraY = camera.getY() & 0xFFFF;
        return cameraX >= CAMERA_RANGE_MIN_X && cameraX <= CAMERA_RANGE_MAX_X
                && cameraY >= CAMERA_RANGE_MIN_Y && cameraY <= CAMERA_RANGE_MAX_Y;
    }

    private boolean passesNativeCameraRangeGate() {
        Camera camera = services().camera();
        if (isCameraInActivationRange()) {
            return true;
        }
        if (isOutsideNativeDeleteRange(camera)) {
            ObjectLifetimeOps.destroyRespawnableOffscreen(this);
        }
        return false;
    }

    private boolean isOutsideNativeDeleteRange(Camera camera) {
        int range = LevelFrameRuntimeAccess.usesWideEventWindow(camera)
                ? coarseXCullRange() : ObjectRangeOps.OUT_OF_RANGE_BOUND;
        return isCoarseXOutOfRange(currentX, camera.getX(), range);
    }

    private void startJump(int newXVel, int newYVel) {
        xVel = newXVel;
        yVel = newYVel;
        mappingFrame = 8;
        animationTick = 0;
        animationIndex = 0;
        rawAnimationScript = RawAnimationScript.JUMP;
    }

    private void updateJumpMotion() {
        animateRaw();
        SubpixelMotion.State motion = new SubpixelMotion.State(
                currentX, currentY, xSub, ySub, xVel, yVel);
        SubpixelMotion.objectFallXY(motion, SubpixelMotion.S3K_GRAVITY);
        currentX = motion.x;
        currentY = motion.y;
        xSub = motion.xSub;
        ySub = motion.ySub;
        xVel = motion.xVel;
        yVel = motion.yVel;
    }

    private boolean isPlayerKnuckles() {
        return S3kRuntimeStates.resolvePlayerCharacter(
                services().zoneRuntimeRegistry(),
                services().configuration()) == PlayerCharacter.KNUCKLES;
    }

    /** Mirrors Animate_Raw/Animate_RawNoSST for the three CNZ2A scripts. */
    private void animateRaw() {
        animationTick = (animationTick - 1) & 0xFF;
        if ((animationTick & 0x80) == 0) {
            return;
        }

        int[] script = rawAnimationData();
        animationIndex = (animationIndex + 1) & 0xFF;
        int value = script[animationIndex + 1];
        if (value < 0x80) {
            animationTick = script[0];
            mappingFrame = value;
            return;
        }

        if (value == 0xF8) {
            // byte_666B9's relative +6 target is byte_666BF.
            rawAnimationScript = RawAnimationScript.LAUGH_LOOP;
            script = RAW_LAUGH_LOOP;
        } else if (value != 0xFC) {
            throw new IllegalStateException("Unsupported CutsceneKnux raw animation command: " + value);
        }

        animationIndex = 0;
        animationTick = script[0];
        mappingFrame = script[1];
    }

    private int[] rawAnimationData() {
        return switch (rawAnimationScript) {
            case LAUGH_LOOP -> RAW_LAUGH_LOOP;
            case JUMP -> RAW_JUMP;
            case LAND_TO_LAUGH -> RAW_LAND_TO_LAUGH;
        };
    }

    // ObjSlot_CutsceneKnux priority $180, written by SetUp_ObjAttributesSlotted
    // (sonic3k.asm:134857, 178977).
    private static final int PRIORITY_BUCKET = RenderPriority.fromS3kWord(0x180);

    @Override
    public int getPriorityBucket() {
        return PRIORITY_BUCKET;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (!visible) {
            return;
        }
        PatternSpriteRenderer renderer = AizIntroArtLoader.getKnucklesRenderer(services());
        if (renderer == null || !renderer.isReady()) {
            return;
        }
        renderer.drawFrameIndex(mappingFrame, currentX, currentY, facingRight, false);
    }
}
