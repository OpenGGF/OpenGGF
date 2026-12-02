package com.openggf.level.objects;

import com.openggf.camera.Camera;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.physics.ObjectTerrainUtils;
import com.openggf.physics.TerrainCheckResult;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic2.Sonic2Rng;

import java.util.List;

/**
 * Animal released from Egg Prison (Object 0x28 routine $1C).
 * <p>
 * ROM-accurate implementation based on s2.asm Obj28_Prison (loc_11BF4).
 * <p>
 * Prison mode behavior:
 * <ul>
 *   <li>Waits for objoff_36 delay to count down</li>
 *   <li>Then transitions to routine=2 (normal animal main state)</li>
 *   <li>Uses objoff_38=1 flag to indicate prison spawn</li>
 * </ul>
 * <p>
 * Normal animal behavior after activation:
 * <ul>
 *   <li>Falls with gravity until hitting ground</li>
 *   <li>On ground, bounces with zone-specific velocities</li>
 *   <li>Walking or flying depending on animal type</li>
 * </ul>
 */
public class EggPrisonAnimalInstance extends AbstractObjectInstance
        implements ObjectVisualAnimationSource, SpawnTrailingZeroIntsRewindRecreatable, ObjectVisualFacing.Source {
    @Override
    public ObjectVisualFacing.Basis nativeFacing() {
        // This is appendRenderCommands' exact native hFlip owner: xVelocity < 0.
        // Raw prison-animal art faces RIGHT, including zero-speed/wait poses;
        // use that established render rule rather than guessing from travel.
        return xVelocity < 0 ? ObjectVisualFacing.Basis.LEFT : ObjectVisualFacing.Basis.RIGHT;
    }

    // Physics constants from s2.asm
    private static final int GRAVITY = 0x38;        // Standard gravity
    private static final int FLY_GRAVITY = 0x18;    // Reduced gravity for flying animals
    private static final int ANIM_TIMER_INIT = 7;
    private static final int FRAMES_PER_MAPPING = 3;
    private static final int ART_VARIANT_COUNT = 2;

    // Routine states matching ROM Obj28_Index
    private enum State {
        PRISON_WAIT,   // routine=$1C - waiting for delay
        MAIN,          // routine=2 - falling after spawn
        WALK,          // routine=4,8,A,C,10,14,16,18,1A - ground movement
        FLY,           // routine=6,E,12 - flying movement
        INIT_RANDOM    // routine=0 - defer the art draw to this slot's first dispatch
    }

    private int currentX;
    private int currentY;
    private int xVelocity;      // Fixed-point (8.8)
    private int yVelocity;      // Fixed-point (8.8)
    private int xSub = 0;       // 16.16 sub-pixel accumulator for ObjectMove/ObjectFall
    private int ySub = 0;
    private int groundXVelocity;
    private int groundYVelocity;
    private int animFrameTimer;
    private int animFrame;
    private int mappingSetIndex;
    private int artVariant;
    private int waitDelay;
    private State state;
    private AnimalType definition;
    private boolean romRenderOnScreen = true;

    public EggPrisonAnimalInstance(ObjectSpawn spawn, int delay, int artVariant) {
        this(spawn, delay, State.PRISON_WAIT);
        selectArt(artVariant);
    }

    private EggPrisonAnimalInstance(ObjectSpawn spawn, int delay, State state) {
        super(spawn, "Animal");
        this.currentX = spawn.x();
        this.currentY = spawn.y();
        this.animFrameTimer = ANIM_TIMER_INIT;
        this.animFrame = 2;
        this.waitDelay = delay;
        this.state = state;
    }

    /**
     * The capsule supplies the raw wait timer; the animal's own first object
     * dispatch selects its art and enters the waiting routine.
     */
    public static EggPrisonAnimalInstance deferredArtVariant(ObjectSpawn spawn, int delay) {
        return new EggPrisonAnimalInstance(spawn, delay, State.INIT_RANDOM);
    }

    private void selectArt(int artVariant) {
        ObjectRenderManager renderManager = getRenderManager();
        this.artVariant = artVariant & (ART_VARIANT_COUNT - 1);
        int animalIndex = AnimalType.RABBIT.ordinal();
        if (renderManager != null) {
            animalIndex = this.artVariant == 0 ? renderManager.getAnimalTypeA() : renderManager.getAnimalTypeB();
        }
        this.definition = AnimalType.fromIndex(animalIndex);
        this.mappingSetIndex = definition.mappingSet().ordinal();
        this.groundXVelocity = definition.xVel();
        this.groundYVelocity = definition.yVel();
    }

    EggPrisonAnimalInstance(ObjectSpawn spawn) {
        this(spawn, 0, 0);
    }

    @Override
    public java.util.Optional<Cycle> visualAnimationCycle(int mappingFrame) {
        // Obj28_Fly (s2.asm:24690-24720) and loc_2CABA (sonic3k.asm:61209-61218)
        // toggle 0/1 with an independent two-tick timer. Obj28_Walk
        // (s2.asm:24671-24683) and loc_2CA3C (sonic3k.asm:61172-61182) instead
        // test y_vel, so directed walking keeps that physics-owned hop frame held.
        if (definition == null || !definition.flying()) return java.util.Optional.empty();
        int base = mappingFrame / FRAMES_PER_MAPPING * FRAMES_PER_MAPPING;
        return java.util.Optional.of(new Cycle(1, List.of(base, base + 1)));
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        switch (state) {
            case INIT_RANDOM -> {
                // Obj28_InitRandom (s2.asm:24596-24637) draws its variant and
                // dispatches to DisplaySprite without decrementing the wait.
                selectArt(Sonic2Rng.nextAnimalArtVariant(services().rng()));
                yVelocity = -0x400;
                state = State.PRISON_WAIT;
            }
            case PRISON_WAIT -> updatePrisonWait(vIntRunCount);
            case MAIN -> updateMain(vIntRunCount);
            case WALK -> updateWalk();
            case FLY -> updateFly();
        }
    }

    /**
     * ROM: Obj28_Prison (loc_11BF4)
     * Waits for delay, then activates.
     */
    private void updatePrisonWait(int vIntRunCount) {
        // Check if still on screen
        if (!isOnScreen(64)) {
            setDestroyed(true);
            return;
        }

        // ROM: subq.w #1,objoff_36(a0) / bne.w DisplaySprite
        waitDelay--;
        if (waitDelay > 0) {
            return;
        }

        // ROM: move.b #2,routine(a0) / move.b #1,priority(a0)
        state = State.MAIN;
        yVelocity = -0x400;  // Initial upward velocity
        animFrame = 2;
    }

    /**
     * ROM: Obj28_Main (loc_11ADE)
     * Falling after initial spawn.
     */
    private void updateMain(int vIntRunCount) {
        objectMoveAndFall();

        if (yVelocity >= 0 && checkFloorCollision()) {
            // Hit ground - start moving
            xVelocity = groundXVelocity;
            yVelocity = groundYVelocity;
            animFrame = 1;
            state = definition.flying() ? State.FLY : State.WALK;
            // Prison animals sample Vint_runcount only after floor contact,
            // while Obj28_Main switches to the walking/flying routine
            // (docs/s2disasm/s2.asm:24644-24667).
            if ((vIntRunCount & 0x10) != 0) {
                xVelocity = -xVelocity;
                groundXVelocity = -groundXVelocity;
            }
        }

        if (!isOnScreen(64)) {
            setDestroyed(true);
        }
    }

    /**
     * ROM: Obj28_Walk (loc_11B38)
     * Ground movement with bouncing.
     */
    private void updateWalk() {
        objectMoveAndFall();
        animFrame = 1;

        if (yVelocity >= 0) {
            animFrame = 0;
            if (checkFloorCollision()) {
                yVelocity = groundYVelocity;
            }
        }

        if (!isOnScreen(64)) {
            setDestroyed(true);
        }
    }

    /**
     * ROM: Obj28_Fly (loc_11B74)
     * Flying movement with reduced gravity.
     */
    private void updateFly() {
        objectMove();
        yVelocity += FLY_GRAVITY;

        if (yVelocity >= 0 && checkFloorCollision()) {
            yVelocity = groundYVelocity;
        }

        // Animate wings
        animFrameTimer--;
        if (animFrameTimer < 0) {
            animFrameTimer = 1;
            animFrame = (animFrame + 1) & 1;
        }

        if (!isOnScreen(64)) {
            setDestroyed(true);
        }
    }

    /**
     * ROM: ObjectMoveAndFall
     * Apply gravity and move.
     */
    private void objectMoveAndFall() {
        SubpixelMotion.State motion = new SubpixelMotion.State(
                currentX, currentY, xSub, ySub, xVelocity, yVelocity);
        SubpixelMotion.objectFallXY(motion, GRAVITY);
        applyMotion(motion);
    }

    /**
     * ROM: ObjectMove
     * Apply velocities to position.
     */
    private void objectMove() {
        SubpixelMotion.State motion = new SubpixelMotion.State(
                currentX, currentY, xSub, ySub, xVelocity, yVelocity);
        SubpixelMotion.speedToPos(motion);
        applyMotion(motion);
    }

    private void applyMotion(SubpixelMotion.State motion) {
        currentX = motion.x;
        currentY = motion.y;
        xSub = motion.xSub;
        ySub = motion.ySub;
        yVelocity = motion.yVel;
    }

    /**
     * ROM: ObjCheckFloorDist
     * Check for floor collision and snap to it.
     */
    private boolean checkFloorCollision() {
        TerrainCheckResult result = ObjectTerrainUtils.checkFloorDist(currentX, currentY, 12);
        // S2 Obj28_Main/Walk/Fly accepts only a negative ObjCheckFloorDist:
        // tst.w d1 / bpl.s DisplaySprite, so a zero-distance probe must not
        // advance the prison animal into its walk/fly routine early.
        if (result.distance() < 0) {
            currentY = currentY + result.distance();
            return true;
        }
        return false;
    }

    /**
     * Calculate the sprite frame index based on animal type and variant.
     */
    private int getFrameIndex() {
        int base = ((mappingSetIndex * ART_VARIANT_COUNT) + artVariant) * FRAMES_PER_MAPPING;
        return base + animFrame;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (isDestroyed()) {
            return;
        }
        // Don't render during wait state (invisible in prison)
        if (state == State.INIT_RANDOM || state == State.PRISON_WAIT) {
            return;
        }
        // Resolved per draw: rewind recreates the animal through its spawn
        // constructor before services are injected, so a constructor-cached
        // renderer would stay null and hide the restored animal.
        ObjectRenderManager renderManager = getRenderManager();
        PatternSpriteRenderer renderer = renderManager != null ? renderManager.getAnimalRenderer() : null;
        if (renderer == null || !renderer.isReady()) {
            return;
        }
        boolean hFlip = xVelocity < 0;
        renderer.drawFrameIndex(getFrameIndex(), currentX, currentY, hFlip, false);
    }

    @Override
    protected boolean isOnScreen(int margin) {
        return romRenderOnScreen;
    }

    @Override
    public int getOnScreenHalfWidth() {
        return 8;
    }

    @Override
    public void refreshPostCameraRenderState() {
        Camera camera = services().camera();
        if (camera == null) {
            romRenderOnScreen = true;
            return;
        }
        int cameraX = camera.getX();
        int cameraY = camera.getY();
        int screenWidth = viewportWidth();
        int screenHeight = viewportHeight();
        // S2 Obj28_Prison/Main/Walk/Fly delete through the cached
        // render_flags.on_screen bit, not a fresh wide margin
        // (docs/s2disasm/s2.asm:24732-24734,24644-24646,24683-24686,24713-24716).
        romRenderOnScreen = currentX >= cameraX - getOnScreenHalfWidth()
                && currentX < cameraX + screenWidth + getOnScreenHalfWidth()
                && currentY >= cameraY - 32
                && currentY < cameraY + screenHeight + 32;
    }

    @Override
    public int getX() {
        return currentX;
    }

    @Override
    public int getY() {
        return currentY;
    }

    /**
     * The capsule creates its animals without writing {@code priority} (S2 Obj3E
     * s2.asm:85045, S3K sonic3k.asm:198780), so they display from the zeroed SST
     * slot, bucket 0, until the delay expires and Obj28_Prison writes
     * {@code move.b #1,priority(a0)} (s2.asm:24738) / Obj_Animal writes
     * {@code move.w #$80,priority(a0)} (sonic3k.asm:61243).
     */
    private static final int WAITING_PRIORITY_BUCKET = RenderPriority.bucket(0);
    private static final int RELEASED_PRIORITY_BUCKET = RenderPriority.bucket(1);

    @Override
    public int getPriorityBucket() {
        return state == State.INIT_RANDOM || state == State.PRISON_WAIT
                ? WAITING_PRIORITY_BUCKET : RELEASED_PRIORITY_BUCKET;
    }
}
