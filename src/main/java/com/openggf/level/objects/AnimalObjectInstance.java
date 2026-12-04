package com.openggf.level.objects;

import com.openggf.camera.Camera;
import com.openggf.game.GameModule;
import com.openggf.game.PlayableEntity;
import com.openggf.game.mutators.NativeObjectPolicyAccess;
import com.openggf.game.rules.GameRules;
import com.openggf.game.rules.ObjectInteractionRules;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.physics.ObjectTerrainUtils;
import com.openggf.physics.TerrainCheckResult;

import java.util.List;
import java.util.Objects;

public class AnimalObjectInstance extends AbstractObjectInstance
        implements ObjectVisualAnimationSource, SpawnServicesDefaultArgsRewindRecreatable,
        RomWorldPositionedObject, ObjectVisualFacing.Source {
    private static final int GRAVITY = 0x38;
    private static final int FLY_GRAVITY = 0x18;
    private static final int INITIAL_POP_VEL = -0x400;
    private static final int ANIM_TIMER_INIT = 7;
    private static final int FRAMES_PER_MAPPING = 3;
    private static final int ART_VARIANT_COUNT = 2;
    private static final int RENDER_HALF_WIDTH = 8;
    private static final int APPROX_RENDER_HALF_HEIGHT = 32;

    private enum State {
        MAIN,
        WALK,
        FLY
    }

    private enum LaunchMode {
        POP,
        WALK_OR_FLY
    }

    // Persist beyond the RNG gate: loc_917C0's flags5 keeps hFlip set for either X sign.
    // Mutable scalar/enum fields use the existing generic rewind codecs, including before init.
    private LaunchMode launchMode = LaunchMode.POP;
    private AnimalType launchTypeA;
    private AnimalType launchTypeB;
    private boolean launchParentFlipX;

    private final PatternSpriteRenderer renderer;
    private int currentX;
    private int currentY;
    private int xSubpixel;
    private int ySubpixel;
    private int xVelocity;
    private int yVelocity;
    private int groundXVelocity;
    private int groundYVelocity;
    private int animFrameTimer;
    private int animFrame;
    private int mappingSetIndex;
    private int artVariant;
    private int pointsValue;
    private State state;
    private AnimalType definition;
    private boolean firstDisplayFrame;
    private boolean spawnedPoints;
    private boolean deferArtVariantRng;
    private boolean romRenderOnScreen;
    private transient DestructionEffects.PointsFactory pointsFactory;

    // Construction policy can be needed after capture but before the first
    // animal dispatch. Keep its exact factory, as ExplosionObjectInstance does;
    // the default rewind constructor intentionally has no points factory.
    private record AnimalRewindPolicy(DestructionEffects.PointsFactory pointsFactory)
            implements PerObjectRewindSnapshot.ObjectSubclassRewindExtra { }

    @Override
    public PerObjectRewindSnapshot captureRewindState(
            com.openggf.game.rewind.schema.RewindCaptureContext context) {
        var snapshot = super.captureRewindState(context);
        // Explicit policy capture must not disable the existing generic scalar
        // coverage (firstDisplayFrame, spawnedPoints, deferred RNG and motion).
        var scalars = com.openggf.game.rewind.GenericFieldCapturer
                .captureObjectSubclassScalarsCompact(this, context);
        snapshot = scalars.isPresent() ? snapshot.withCompactGenericState(scalars.get())
                : snapshot.withGenericState(com.openggf.game.rewind.GenericFieldCapturer.captureObjectSubclassScalars(this));
        return snapshot.withObjectSubclassExtra(new AnimalRewindPolicy(pointsFactory));
    }

    @Override
    public void restoreRewindState(PerObjectRewindSnapshot snapshot,
            com.openggf.game.rewind.schema.RewindCaptureContext context) {
        super.restoreRewindState(snapshot, context);
        if (snapshot.objectSubclassExtra() instanceof AnimalRewindPolicy policy)
            pointsFactory = policy.pointsFactory();
    }

    @Override public ObjectVisualFacing.Basis nativeFacing() {
        // appendRenderCommands uses this exact sign test; zero keeps the raw
        // right-facing picture during the initial pop, before walking starts.
        return xVelocity < 0 ? ObjectVisualFacing.Basis.LEFT : ObjectVisualFacing.Basis.RIGHT;
    }

    /**
     * Probe/rewind-compatible constructor with the same deferred ownership as
     * {@link #deferredArtVariant(ObjectSpawn, ObjectServices, DestructionEffects.PointsFactory)}.
     */
    public AnimalObjectInstance(ObjectSpawn spawn, ObjectServices services) {
        this(spawn, services, 0, null, true);
    }

    /**
     * Creates a subtype-0 animal without consuming RNG until its own first object dispatch.
     * Both S2 {@code Obj28_InitRandom} and S3K {@code loc_2C924} run after the
     * explosion has allocated the animal SST.
     */
    public static AnimalObjectInstance deferredArtVariant(
            ObjectSpawn spawn, ObjectServices services,
            DestructionEffects.PointsFactory pointsFactory) {
        return new AnimalObjectInstance(spawn, services, 0, pointsFactory, true);
    }

    /**
     * Defers an already-walking/flying animal launch to its own first SST dispatch.
     * The caller supplies the two native table definitions and the consumed parent
     * facing bit; this mode bypasses the normal zone-pair/MAIN pop initialization.
     * S3K loc_917C0..loc_9181C (skdisasm044fa467:198774..198819) consumes one full
     * Random_Number: low bit chooses the row, original high word the initial Y speed.
     */
    public static AnimalObjectInstance deferredWalkingFlyingLaunch(
            ObjectSpawn spawn, ObjectServices services, AnimalType typeA, AnimalType typeB,
            boolean parentFlipX) {
        Objects.requireNonNull(typeA, "first launch profile");
        Objects.requireNonNull(typeB, "second launch profile");
        AnimalObjectInstance animal = new AnimalObjectInstance(spawn, services, 0, null, true);
        animal.launchMode = LaunchMode.WALK_OR_FLY;
        animal.launchTypeA = typeA;
        animal.launchTypeB = typeB;
        animal.launchParentFlipX = parentFlipX;
        return animal;
    }

    /**
     * Rewind recreate path uses {@link SpawnServicesDefaultArgsRewindRecreatable}
     * to skip the {@code services.rng()} draw. The captured {@code artVariant}
     * and all other scalars are reapplied by the generic scalar pass.
     */
    private AnimalObjectInstance(ObjectSpawn spawn, ObjectServices services, int artVariant,
            DestructionEffects.PointsFactory pointsFactory) {
        this(spawn, services, artVariant, pointsFactory, false);
    }

    private AnimalObjectInstance(ObjectSpawn spawn, ObjectServices services, int artVariant,
            DestructionEffects.PointsFactory pointsFactory, boolean deferArtVariantRng) {
        super(spawn, "Animal");
        ObjectRenderManager renderManager = services.renderManager();
        this.renderer = renderManager != null ? renderManager.getAnimalRenderer() : null;
        this.currentX = spawn.x();
        this.currentY = spawn.y();
        this.animFrameTimer = ANIM_TIMER_INIT;
        this.animFrame = 2;
        this.state = State.MAIN;
        this.firstDisplayFrame = true;
        this.romRenderOnScreen = true;

        this.artVariant = artVariant;
        this.pointsValue = spawn.rawYWord();
        this.pointsFactory = pointsFactory;
        this.deferArtVariantRng = deferArtVariantRng;
        applyAnimalDefinition(renderManager);
        this.xVelocity = 0;
        this.yVelocity = INITIAL_POP_VEL;
    }

    private void applyAnimalDefinition(ObjectRenderManager renderManager) {
        int typeA = AnimalType.RABBIT.ordinal();
        int typeB = AnimalType.RABBIT.ordinal();
        if (renderManager != null) {
            typeA = renderManager.getAnimalTypeA();
            typeB = renderManager.getAnimalTypeB();
        }
        int animalIndex = artVariant == 0 ? typeA : typeB;
        this.definition = AnimalType.fromIndex(animalIndex);
        this.mappingSetIndex = definition.mappingSet().ordinal();
        this.groundXVelocity = definition.xVel();
        this.groundYVelocity = definition.yVel();
    }

    @Override
    public java.util.Optional<Cycle> visualAnimationCycle(int mappingFrame) {
        // Obj28_Fly (s2.asm:24690-24720) and loc_2CABA (sonic3k.asm:61209-61218)
        // toggle 0/1 with an independent two-tick timer. Obj28_Walk
        // (s2.asm:24671-24683) and loc_2CA3C (sonic3k.asm:61172-61182) instead
        // test y_vel, so directed walking keeps that physics-owned hop frame held.
        if (!definition.flying()) return java.util.Optional.empty();
        int base = mappingFrame / FRAMES_PER_MAPPING * FRAMES_PER_MAPPING;
        return java.util.Optional.of(new Cycle(1, List.of(base, base + 1)));
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        initializeDeferredArtVariant();
        if (firstDisplayFrame) {
            firstDisplayFrame = false;
            spawnPointsOnce();
            return;
        }
        switch (state) {
            case MAIN -> updateMain();
            case WALK -> updateWalk();
            case FLY -> updateFly();
        }
    }

    private void initializeDeferredArtVariant() {
        if (!deferArtVariantRng) {
            return;
        }
        deferArtVariantRng = false;
        ObjectServices svc = services();
        if (launchMode == LaunchMode.WALK_OR_FLY) {
            // loc_917E2 selects word_2C7EA directly, not the current zone's animal pair.
            int random = svc.rng().nextRaw();
            artVariant = random & 1;
            definition = artVariant == 0 ? launchTypeA : launchTypeB;
            mappingSetIndex = definition.mappingSet().ordinal();
            groundXVelocity = definition.xVel();
            groundYVelocity = definition.yVel();
            xVelocity = launchParentFlipX ? -groundXVelocity : groundXVelocity;
            // swap d0 retains Random_Number's original high word; [100,1FF] then neg.w.
            yVelocity = -Math.max(0x100, (random >>> 16) & 0x1FF);
            animFrame = 1;
            state = definition.flying() ? State.FLY : State.WALK;
            return; // Existing firstDisplayFrame branch draws without moving on this pass.
        }
        this.artVariant = svc.rng().nextBits(1);
        applyAnimalDefinition(svc.renderManager());
    }

    private void spawnPointsOnce() {
        if (spawnedPoints || pointsFactory == null || pointsValue <= 0) {
            return;
        }
        spawnedPoints = true;
        ObjectServices svc = tryServices();
        ObjectManager objectManager = svc != null ? svc.objectManager() : null;
        if (objectManager == null) {
            return;
        }
        // Obj28_InitRandom (s2.asm:24596-24636) and loc_2C940
        // (sonic3k.asm:61097-61131) allocate from the first free slot.
        var popup = objectManager.createDynamicObject(() -> pointsFactory.create(
                new ObjectSpawn(currentX, currentY, 0x29, 0, 0, false, 0), svc, pointsValue));
        var policies = NativeObjectPolicyAccess.port(svc);
        if (policies != null && popup != null) {
            policies.childSpawned(this, popup);
        }
    }

    private void updateMain() {
        // S3K loc_2C9E0 polls the preceding Render_Sprites bit before MoveSprite;
        // walk/fly loc_2CA68/loc_2CAD0 poll after their routine work instead
        // (skdisasm044fa467:61139-61217). The init draw still returns above.
        if (usesRenderFlagDeleteBounds() && usesScreenYWrapRenderBounds() && !romRenderOnScreen) {
            setDestroyed(true);
            return;
        }
        objectMoveAndFall();
        if (yVelocity >= 0 && checkFloorCollision()) {
            xVelocity = groundXVelocity;
            yVelocity = groundYVelocity;
            animFrame = 1;
            state = definition.flying() ? State.FLY : State.WALK;
        }
        if (!onScreen(64)) {
            setDestroyed(true);
        }
    }

    private void updateWalk() {
        objectMoveAndFall();
        animFrame = 1;
        if (yVelocity >= 0) {
            animFrame = 0;
            if (checkFloorCollision()) {
                yVelocity = groundYVelocity;
            }
        }
        if (!onScreen(64)) {
            setDestroyed(true);
        }
    }

    private void updateFly() {
        objectMove();
        yVelocity += FLY_GRAVITY;
        if (yVelocity >= 0 && checkFloorCollision()) {
            yVelocity = groundYVelocity;
        }

        animFrameTimer--;
        if (animFrameTimer < 0) {
            animFrameTimer = 1;
            animFrame = (animFrame + 1) & 1;
        }

        if (!onScreen(64)) {
            setDestroyed(true);
        }
    }

    private void objectMoveAndFall() {
        if (preservesObjectMoveXSubpixel()) {
            SubpixelMotion.State motion = new SubpixelMotion.State(
                    currentX, currentY, xSubpixel, ySubpixel, xVelocity, yVelocity);
            SubpixelMotion.objectFallXY(motion, GRAVITY);
            applyMotion(motion);
            return;
        }

        currentX += (xVelocity >> 8);
        SubpixelMotion.State motion = new SubpixelMotion.State(
                currentX, currentY, 0, ySubpixel, 0, yVelocity);
        SubpixelMotion.objectFall(motion, GRAVITY);
        applyVerticalMotion(motion);
    }

    private void objectMove() {
        if (preservesObjectMoveXSubpixel()) {
            SubpixelMotion.State motion = new SubpixelMotion.State(
                    currentX, currentY, xSubpixel, ySubpixel, xVelocity, yVelocity);
            SubpixelMotion.speedToPos(motion);
            applyMotion(motion);
            return;
        }

        currentX += (xVelocity >> 8);
        SubpixelMotion.State motion = new SubpixelMotion.State(
                currentX, currentY, 0, ySubpixel, 0, yVelocity);
        SubpixelMotion.speedToPosY(motion);
        applyVerticalMotion(motion);
    }

    private void applyMotion(SubpixelMotion.State motion) {
        currentX = motion.x;
        xSubpixel = motion.xSub;
        applyVerticalMotion(motion);
    }

    private void applyVerticalMotion(SubpixelMotion.State motion) {
        currentY = motion.y;
        ySubpixel = motion.ySub;
        yVelocity = motion.yVel;
    }

    private boolean preservesObjectMoveXSubpixel() {
        ObjectInteractionRules rules = animalObjectInteractionRules();
        return rules != null && rules.animalObjectPreservesObjectMoveXSubpixel();
    }

    private boolean usesRenderFlagDeleteBounds() {
        ObjectInteractionRules rules = animalObjectInteractionRules();
        return rules != null && rules.animalObjectUsesRenderFlagDeleteBounds();
    }

    private boolean usesScreenYWrapRenderBounds() {
        ObjectServices ctx = tryServices();
        GameModule module = ctx != null ? ctx.gameModule() : null;
        var modulePolicies = module != null ? module.getPolicies() : null;
        GameRules rules = modulePolicies != null ? modulePolicies.rules() : null;
        return rules != null && rules.camera().useScreenYWrapValueForVisibility();
    }

    private ObjectInteractionRules animalObjectInteractionRules() {
        ObjectServices ctx = tryServices();
        GameModule module = ctx != null ? ctx.gameModule() : null;
        var modulePolicies = module != null ? module.getPolicies() : null;
        GameRules rules = modulePolicies != null ? modulePolicies.rules() : null;
        return rules != null ? rules.objectInteraction() : null;
    }

    private boolean checkFloorCollision() {
        // Use centralized terrain API (mirrors ROM's ObjCheckFloorDist)
        TerrainCheckResult result = ObjectTerrainUtils.checkFloorDist(currentX, currentY, 12);
        // S2 Obj28_Main/Walk/Fly and S3K Obj_Animal all accept only d1 < 0:
        // ObjCheckFloorDist; tst.w d1; bpl.s DisplaySprite/no-floor branch.
        if (result.distance() < 0) {
            currentY = currentY + result.distance();
            return true;
        }
        return false;
    }

    private int getFrameIndex() {
        int base = ((mappingSetIndex * ART_VARIANT_COUNT) + artVariant) * FRAMES_PER_MAPPING;
        return base + animFrame;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (isDestroyed()) {
            return;
        }
        if (renderer == null || !renderer.isReady()) {
            return;
        }
        boolean hFlip = launchMode == LaunchMode.WALK_OR_FLY || xVelocity < 0;
        renderer.drawFrameIndex(getFrameIndex(), currentX, currentY, hFlip, false);
    }

    private boolean onScreen(int margin) {
        Camera camera = services().camera();
        if (usesRenderFlagDeleteBounds()) {
            // S2 Obj28 tests render_flags.on_screen during its routine; that bit
            // is the prior BuildSprites result, not a fresh post-move bounds test.
            return romRenderOnScreen;
        }

        if (stageplayVisible(currentX, currentY, margin, margin)) return true;
        int cameraX = camera.getX();
        int cameraY = camera.getY();
        int screenWidth = viewportWidth();
        int screenHeight = viewportHeight();
        if (currentX < cameraX - margin || currentX > cameraX + screenWidth + margin)
            return false;
        if (currentY < cameraY - margin || currentY > cameraY + screenHeight + margin)
            return false;
        return true;
    }

    @Override
    public int getOnScreenHalfWidth() {
        return RENDER_HALF_WIDTH;
    }

    @Override
    public void refreshPostCameraRenderState() {
        if (!usesRenderFlagDeleteBounds()) {
            return;
        }
        // BuildSprites updates render_flags.on_screen after Obj28 has displayed.
        // Include the shared cast windows at this same boundary, preserving the native
        // one-frame flag delay and ordinary gameplay bounds without suppressing destruction.
        Camera camera = services().camera();
        if (usesScreenYWrapRenderBounds()) {
            // Obj_Animal sets width_pixels=8 and y_radius=$C but leaves
            // height_pixels=0. Render_Sprites reads that zero height, copied
            // camera words and Screen_Y_wrap_value, not the collision radius
            // or S2's approximate 32px Y band (044fa467:61087-61110,
            // 36376-36417). Keep this captured flag until the next render.
            int relativeX = (short) (currentX - camera.getXCopy());
            int relativeY = (currentY - camera.getYCopy()) & camera.screenYWrapValue();
            romRenderOnScreen = (short) (relativeX + RENDER_HALF_WIDTH) >= 0
                    && (short) (relativeX - RENDER_HALF_WIDTH) < viewportWidth()
                    && relativeY < viewportHeight();
            return;
        }
        int cameraX = camera.getX();
        int cameraY = camera.getY();
        romRenderOnScreen = currentX >= cameraX - getOnScreenHalfWidth()
                && currentX < cameraX + viewportWidth() + getOnScreenHalfWidth()
                && currentY >= cameraY - APPROX_RENDER_HALF_HEIGHT
                && currentY < cameraY + viewportHeight() + APPROX_RENDER_HALF_HEIGHT
                || stageplayVisible(currentX, currentY, getOnScreenHalfWidth(), APPROX_RENDER_HALF_HEIGHT);
    }

    @Override
    public boolean participatesInRomWorldTransitionOffset() {
        // loc_1E5F6 (sonic3k.asm:42215-42222) leaves render_flags clear until
        // loc_2C940 (sonic3k.asm:61097-61113) or loc_917C0 (sonic3k.asm:198779-198814) sets bit 2.
        return !deferArtVariantRng;
    }

    @Override
    public void offsetNativePositionWordsPreserveSubpixel(int offsetX, int offsetY) {
        currentX = (currentX + offsetX) & 0xFFFF;
        currentY = (currentY + offsetY) & 0xFFFF;
        updateDynamicSpawn(currentX, currentY);
    }

    public int getX() {
        return currentX;
    }

    public int getY() {
        return currentY;
    }

    public void setX(int x) {
        this.currentX = x;
    }

    public void setY(int y) {
        this.currentY = y;
    }

    /**
     * Freed-animal sprite bucket, identical in all three games: S1 Obj28
     * {@code move.b #6,obPriority(a0)} (_incObj/28, 29 Animals and Points.asm:142),
     * S2 Obj28 {@code move.b #6,priority(a0)} (s2.asm:24590), S3K Obj_Animal
     * {@code move.w #$300,priority(a0)} (sonic3k.asm:61083).
     */
    private static final int ANIMAL_PRIORITY_BUCKET = RenderPriority.bucket(6);

    @Override
    public int getPriorityBucket() {
        return ANIMAL_PRIORITY_BUCKET;
    }
}
