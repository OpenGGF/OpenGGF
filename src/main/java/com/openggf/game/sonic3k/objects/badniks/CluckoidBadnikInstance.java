package com.openggf.game.sonic3k.objects.badniks;

import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.RewindTransient;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.difficulty.MushroomHillWindRecipe;
import com.openggf.game.sonic3k.runtime.MhzZoneRuntimeState;
import com.openggf.game.sonic3k.objects.CluckoidWindPressure;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.physics.TrigLookupTable;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.List;
import java.util.Objects;

/**
 * S3K SKL Obj $90 - Cluckoid.
 *
 * <p>ROM reference: {@code Obj_Cluckoid} at {@code sonic3k.asm:194155}. The
 * Cluckoid idles until the player is within {@code $80} X and {@code $40} Y,
 * then runs the raw breath animation. Wind pressure starts once the mapping
 * frame reaches 7 and breath child particles are emitted every 8 frames.
 */
public final class CluckoidBadnikInstance extends AbstractS3kBadnikInstance implements SpawnRewindRecreatable, ObjectVisualFacing.Source {
    @Override public ObjectVisualFacing.Basis nativeFacing() {
        return facingLeft ? ObjectVisualFacing.Basis.LEFT : ObjectVisualFacing.Basis.RIGHT;
    }

    private static final int COLLISION_SIZE_INDEX = 0x1A;
    private static final int PRIORITY_BUCKET = 5;
    private static final int RENDER_HALF_WIDTH = 0x14;
    private static final int RENDER_HALF_HEIGHT = 0x10;
    private static final int WAIT_OFFSCREEN_MARGIN = 0x20;
    private static final int ARROW_CHILD_Y_OFFSET = 0x1C;
    private static final int ACTIVATION_X_RANGE = 0x80;
    private static final int ACTIVATION_Y_RANGE = 0x40;
    private static final int WIND_X_RANGE = 0x100;
    private static final int DUCK_ANIMATION_ID = 8;
    private static final int COOLDOWN_FRAMES = 0x60;
    private static final int BREATH_CHILD_X_ACCEL_LEFT = 0x20;
    private static final int BREATH_CHILD_Y_ACCELERATION = 8;
    private static final int[] BREATH_CHILD_X_SPEEDS = {0x600, 0x700, 0x800, 0x900};
    private static final int[] BREATH_CHILD_Y_SPEEDS = {-0x180, -0x200, -0x280, -0x300};
    private static final int[][] BREATH_CHILD_OFFSETS = {
            {0x10, 0x28}, {0x20, 0x28}, {0x30, 0x28}, {0x40, 0x28},
            {0x50, 0x28}, {0x60, 0x28}, {0x70, 0x28}, {0x80, 0x28},
            {0x10, 0x28}, {0x18, 0x28}, {0x30, 0x48}, {0x40, 0x48},
            {0x50, 0x48}, {0x60, 0x48}, {0x70, 0x48}, {0x80, 0x48},
            {0x10, 0x28}, {0x14, 0x28}, {0x18, 0x28}, {0x1C, 0x28},
            {0x20, 0x28}, {0, 0}, {0, 0}, {0, 0},
            {0x10, 0x28}, {0x18, 0x28}, {0x20, 0x28}, {0x30, 0x48},
            {0x40, 0x48}, {0x50, 0x48}, {0x60, 0x48}, {0x80, 0x68}
    };
    private static final int[] BREATH_SCRIPT = {
            0, 7,
            1, 7,
            2, 7,
            3, 7,
            4, 0x2F,
            5, 2,
            6, 2,
            7, 2,
            8, 2,
            9, 7,
            0x0A, 7,
            0x0B, 7,
            0x0C, 7,
            0x0D, 0x1F,
            0, 0x0F,
            0xF4
    };

    private enum State {
        IDLE,
        BREATHING,
        COOLDOWN
    }

    private State state = State.IDLE;
    private int timer;
    private int breathAnimationFrame;
    private int breathAnimationTimer;
    private boolean windActive;
    private int breathProjectileCount;
    private boolean waitingForOnscreen = true;
    private boolean placeholderSubmitted;
    private boolean retirementPending;
    private boolean initialized;
    // Generic native object capture restores both the recipe and its committed
    // phase after spawn-based reconstruction (whose constructor defaults STOCK).
    private MushroomHillWindRecipe windRecipe;
    private int windPulseUpdates;

    public CluckoidBadnikInstance(ObjectSpawn spawn) {
        this(spawn, MushroomHillWindRecipe.STOCK);
    }

    public CluckoidBadnikInstance(ObjectSpawn spawn, MushroomHillWindRecipe recipe) {
        super(spawn, "Cluckoid", Sonic3kObjectArtKeys.CLUCKOID,
                COLLISION_SIZE_INDEX, PRIORITY_BUCKET, true);
        windRecipe = Objects.requireNonNull(recipe, "recipe");
        mappingFrame = 0;
    }

    @Override
    public void onUnload() {
        if (windRecipe == MushroomHillWindRecipe.PULSED) {
            // Retire future pressure/emissions; detached native leaves keep
            // their own motion/offscreen lifetime. Host fault teardown is
            // independently responsible for its owned actor population.
            windActive = false;
            ObjectLifetimeOps.deleteNoRespawn(this);
        }
    }

    @Override public boolean usesCustomOutOfRangeCheck() { return true; }
    @Override public boolean isCustomOutOfRange(int cameraX) { return false; }

    @Override
    public int getOnScreenHalfWidth() {
        return initialized ? RENDER_HALF_WIDTH : WAIT_OFFSCREEN_MARGIN;
    }

    @Override
    public int getOnScreenHalfHeight() {
        return initialized ? RENDER_HALF_HEIGHT : WAIT_OFFSCREEN_MARGIN;
    }

    private boolean outsidePlacementWindow() {
        return services().camera() != null
                && isCoarseXOutOfRange(currentX, services().camera().getX(), coarseXCullRange());
    }

    @Override
    protected void updateMovement(int vIntRunCount, PlayableEntity playerEntity) {
        if (isDestroyed()) {
            return;
        }
        if (retirementPending) {
            ObjectLifetimeOps.destroyRespawnableOffscreen(this);
            return;
        }
        if (waitingForOnscreen) {
            // Obj_WaitOffscreen (sonic3k.asm:180362-180393) submits an
            // empty $20-by-$20 box. A visible pass restores the callback
            // for the following turn. The waiting slot exits immediately.
            if (placeholderSubmitted && isWithinSolidContactBounds()) {
                waitingForOnscreen = false;
            } else if (outsidePlacementWindow()) {
                ObjectLifetimeOps.releaseSpawnForRespawn(services().objectManager(), this, spawn);
                ObjectLifetimeOps.destroyRespawnableOffscreen(this);
            }
            placeholderSubmitted = true;
            return;
        }
        if (!initialized) {
            initialized = true;
            spawnChild(() -> new ArrowChild(this));
        } else {
            switch (state) {
                case IDLE -> updateIdle(playerEntity);
                case BREATHING -> updateBreathing(vIntRunCount, playerEntity);
                case COOLDOWN -> updateCooldown();
            }
        }
        updateDynamicSpawn(currentX, currentY);
        // Obj_Cluckoid (sonic3k.asm:194155-194163) finishes with
        // Sprite_CheckDeleteTouchSlotted (sonic3k.asm:179177-179186).
        // Go_Delete_SpriteSlotted (sonic3k.asm:179147-179155) releases
        // the placement now. The physical slot clears on its next turn.
        if (outsidePlacementWindow()) {
            retirementPending = true;
            ObjectLifetimeOps.releaseSpawnForRespawn(services().objectManager(), this, spawn);
        }
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (initialized && !retirementPending) super.appendRenderCommands(commands);
    }

    @Override
    public int getCollisionFlags() {
        return !initialized || retirementPending ? 0 : super.getCollisionFlags();
    }

    private void updateIdle(PlayableEntity playerEntity) {
        mappingFrame = 0;
        windActive = false;
        windPulseUpdates = 0;
        resetBreathAnimation();
        PlayableEntity target = com.openggf.game.mutators.NativeObjectPolicyAccess.permitsTargeting(services()) ? closestNativePlayerByHorizontalDistance(playerEntity) : null;
        if (target == null) {
            return;
        }

        int dx = findSonicTailsHorizontalDistance(target);
        int dy = Math.abs(currentY - target.getCentreY());
        if (dx >= ACTIVATION_X_RANGE || dy >= ACTIVATION_Y_RANGE) {
            return;
        }

        state = State.BREATHING;
    }

    private void updateBreathing(int vIntRunCount, PlayableEntity playerEntity) {
        if (mappingFrame >= 7) {
            if (!windActive) {
                services().playSfx(Sonic3kSfx.ENEMY_BREATH.id);
            }
            windActive = true;
            // Keep the native sound latch above set across pulse gaps. Only
            // pressure and existing debris are gated, never the animation or
            // the native wind-up/cooldown. First wind update commits phase 0.
            boolean pressureActive = windRecipe == MushroomHillWindRecipe.STOCK
                    || (windPulseUpdates++ & 0x1F) < 20;
            if (pressureActive) {
                applyWindPressure(playerEntity);
                PlayableEntity sidekick = tryServices() != null ? tryServices().playerQuery().nativeP2OrNull() : null;
                applyWindPressure(sidekick);
                // sub_8E2D4 reads the low three V_int_run_count bits. Pulse
                // gaps do not reset that clock or retry failed emissions.
                if ((vIntRunCount & 0x07) == 0) {
                    spawnBreathDebris();
                    breathProjectileCount++;
                }
            }
        }

        animateBreathRawNoSstMultiDelay();
    }

    private void applyWindPressure(PlayableEntity playerEntity) {
        CluckoidWindPressure.apply(currentX, currentY, facingLeft, playerEntity);
    }

    private void updateCooldown() {
        timer--;
        // ROM loc_8E21A exits only after subq.w #1,$2E makes the word negative.
        if (timer >= 0) {
            return;
        }

        timer = 0;
        mappingFrame = 0;
        windActive = false;
        resetBreathAnimation();
        state = State.IDLE;
    }

    private void animateBreathRawNoSstMultiDelay() {
        breathAnimationTimer--;
        if (breathAnimationTimer >= 0) {
            return;
        }

        breathAnimationFrame += 2;
        int scriptValue = BREATH_SCRIPT[breathAnimationFrame];
        if (scriptValue < 0x80) {
            mappingFrame = scriptValue;
            breathAnimationTimer = BREATH_SCRIPT[breathAnimationFrame + 1];
            return;
        }

        if (scriptValue == 0xF4) {
            breathAnimationTimer = 0;
            breathAnimationFrame = 0;
            state = State.COOLDOWN;
            timer = COOLDOWN_FRAMES;
            return;
        }

        throw new IllegalStateException("Unsupported Cluckoid Animate_RawNoSSTMultiDelay command: " + scriptValue);
    }

    private void resetBreathAnimation() {
        breathAnimationFrame = 0;
        breathAnimationTimer = 0;
    }

    private void spawnBreathDebris() {
        // CreateChild6_Simple (sonic3k.asm:177210-177229) takes a later
        // slot at the parent's position. No free slot means no random draw.
        spawnChild(() -> new BreathDebrisChild(new ObjectSpawn(currentX, currentY,
                spawn.objectId(), spawn.subtype(), facingLeft ? 1 : 0, false, currentY)));
    }

    static final class BreathDebrisChild extends AbstractObjectInstance
            implements SpawnRewindRecreatable {
        private static final int RENDER_HALF_WIDTH = 0x08;
        private static final int RENDER_HALF_HEIGHT = 0x08;

        private boolean bigLeaf;
        private boolean hFlip;
        private int x;
        private int y;
        private int xSubpixel;
        private int ySubpixel;
        private int xVelocity;
        private int yVelocity;
        private int xAcceleration;
        private boolean floating;
        private int angle;
        private int mappingFrame;
        private int animFrameTimer;
        private boolean releasedPollenCounter;

        private boolean initialized;

        BreathDebrisChild(ObjectSpawn spawn) {
            super(spawn, "CluckoidBreathDebris");
            x = spawn.x();
            y = spawn.y();
            hFlip = (spawn.renderFlags() & 1) != 0;
        }

        // loc_8E236 (sonic3k.asm:194234-194239) draws the initial pose
        // without accelerating, moving or testing the previous render bit.
        private void initialize() {
            initialized = true;
            // sub_8E2EA (sonic3k.asm:194311-194365) discards a zero Y
            // entry only after consuming the child's own random word.
            int random = services().rng().nextRaw();
            int tableIndex = ((getSpawn().subtype() & 0xFF) << 3) + ((random & 0x1C) >> 2);
            if (tableIndex >= BREATH_CHILD_OFFSETS.length || BREATH_CHILD_OFFSETS[tableIndex][1] == 0) {
                ObjectLifetimeOps.deleteNoRespawn(this);
                return;
            }
            int direction = hFlip ? -1 : 1;
            x += direction * BREATH_CHILD_OFFSETS[tableIndex][0];
            y += BREATH_CHILD_OFFSETS[tableIndex][1];
            xVelocity = direction * BREATH_CHILD_X_SPEEDS[(random & 0x06) >> 1];
            xAcceleration = -direction * BREATH_CHILD_X_ACCEL_LEFT;
            yVelocity = BREATH_CHILD_Y_SPEEDS[((random >>> 16) & 0x06) >> 1];
            bigLeaf = random < 0;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity playerEntity) {
            if (!initialized) {
                initialize();
                return;
            }
            if (floating) {
                xVelocity = TrigLookupTable.sinHex(angle);
                angle = (angle + 4) & 0xFF;
                move();
                yVelocity += 2;
                // loc_3DBE0 (sonic3k.asm:81828-81843) shares the pollen
                // exit even though the blower never increments its byte.
                if (!isWithinSolidContactBounds()) {
                    x = 0x7F00;
                    releasePollenCounter();
                }
                animatePollenMappingFrame();
                coarseXCullViewport(x);
                return;
            }

            // loc_8E250 (sonic3k.asm:194242-194285) reads the retained
            // render flag before the move. Only floating debris decrements
            // the shared counter when it leaves the screen.
            if (!isWithinSolidContactBounds()) {
                ObjectLifetimeOps.deleteNoRespawn(this);
                return;
            }

            int nextXVelocity = xVelocity + xAcceleration;
            boolean xSettled = nextXVelocity >= -0x80 && nextXVelocity <= 0x80;
            if (!xSettled) {
                xVelocity = nextXVelocity;
            }

            int nextYVelocity = yVelocity + BREATH_CHILD_Y_ACCELERATION;
            boolean ySettled = nextYVelocity >= 0x80;
            if (!ySettled) {
                yVelocity = nextYVelocity;
            }

            if (xSettled && ySettled) {
                floating = true;
            }
            animatePollenMappingFrame();
            move();
        }

        // loc_8E236 ObjDat3_8E3F6 priority word 0 (sonic3k.asm:194432): display list 0 is the
        // ROM value.
        private static final int PRIORITY_BUCKET = RenderPriority.bucket(0);

        @Override
        public int getPriorityBucket() {
            return PRIORITY_BUCKET;
        }

        @Override
        public boolean isHighPriority() {
            // ObjDat3_8E3F6 art make_art_tile(ArtTile_MHZMisc+$1C,3,1) sets bit 15 (sonic3k.asm:194431).
            return true;
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            ObjectRenderManager renderManager = services().renderManager();
            if (renderManager == null) {
                return;
            }
            PatternSpriteRenderer renderer = renderManager.getRenderer(bigLeaf
                    ? Sonic3kObjectArtKeys.MHZ_BIG_LEAVES
                    : Sonic3kObjectArtKeys.MHZ_POLLEN_SPRING);
            if (renderer == null || !renderer.isReady()) {
                return;
            }
            renderer.drawFrameIndexForcedPriority(mappingFrame, x, y, hFlip, false, -1, true);
        }

        @Override
        public int getX() {
            return x;
        }

        @Override
        public int getY() {
            return y;
        }

        @Override
        public int getOnScreenHalfWidth() {
            return RENDER_HALF_WIDTH;
        }

        @Override
        public int getOnScreenHalfHeight() {
            return RENDER_HALF_HEIGHT;
        }

        int getXVelocity() {
            return xVelocity;
        }

        int getYVelocity() {
            return yVelocity;
        }

        int getXAcceleration() {
            return xAcceleration;
        }

        boolean isFloatingRoutineForTest() {
            return floating;
        }

        private void move() {
            int xPos24 = (x << 8) | (xSubpixel & 0xFF);
            int yPos24 = (y << 8) | (ySubpixel & 0xFF);
            xPos24 += xVelocity;
            yPos24 += yVelocity;
            x = xPos24 >> 8;
            y = yPos24 >> 8;
            xSubpixel = xPos24 & 0xFF;
            ySubpixel = yPos24 & 0xFF;
        }

        private void animatePollenMappingFrame() {
            animFrameTimer--;
            if (animFrameTimer >= 0) {
                return;
            }
            animFrameTimer = 7;
            mappingFrame = (mappingFrame + 1) & 1;
            if (xVelocity < 0) {
                mappingFrame += 2;
            }
        }

        private void releasePollenCounter() {
            if (releasedPollenCounter) {
                return;
            }
            if (services().zoneRuntimeState() instanceof MhzZoneRuntimeState state) {
                state.releasePollenParticle();
            }
            releasedPollenCounter = true;
        }
    }

    private static CluckoidBadnikInstance findLiveCluckoidParentForRewind(RewindRecreateContext ctx) {
        if (ctx == null || ctx.objectServices() == null || ctx.objectServices().objectManager() == null) {
            return null;
        }
        ObjectSpawn spawn = ctx.spawn();
        CluckoidBadnikInstance nearest = null;
        int nearestDistance = Integer.MAX_VALUE;
        for (ObjectInstance instance : ctx.objectServices().objectManager().getActiveObjects()) {
            if (!(instance instanceof CluckoidBadnikInstance cluckoid) || cluckoid.isDestroyed()) {
                continue;
            }
            ObjectSpawn candidateSpawn = cluckoid.getSpawn();
            if (spawn.layoutIndex() >= 0 && candidateSpawn.layoutIndex() == spawn.layoutIndex()) {
                return cluckoid;
            }
            int distance = Math.abs(candidateSpawn.x() - spawn.x())
                    + Math.abs(candidateSpawn.y() - spawn.y());
            if (distance < nearestDistance) {
                nearest = cluckoid;
                nearestDistance = distance;
            }
        }
        return nearest;
    }

    static final class ArrowChild extends AbstractObjectInstance implements RewindRecreatable {
        private static final int RENDER_HALF_WIDTH = 0x10;
        private static final int RENDER_HALF_HEIGHT = 0x0C;

        @RewindTransient(reason = "Structural parent link; arrow position and lifetime derive from the Cluckoid parent.")
        private final CluckoidBadnikInstance parent;
        private boolean retirementPending;

        // loc_8E2CE (sonic3k.asm:194288-194294) delegates range and
        // retirement to the parent via Child_Draw_Sprite.
        @Override public boolean usesCustomOutOfRangeCheck() { return true; }
        @Override public boolean isCustomOutOfRange(int cameraX) { return false; }

        ArrowChild(CluckoidBadnikInstance parent) {
            super(parent.getSpawn(), "CluckoidArrow");
            this.parent = parent;
        }

        @Override
        public ArrowChild recreateForRewind(RewindRecreateContext ctx) {
            CluckoidBadnikInstance liveParent = findLiveCluckoidParentForRewind(ctx);
            return liveParent == null ? null : new ArrowChild(liveParent);
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity playerEntity) {
            // Child_Draw_Sprite (sonic3k.asm:178137-178141) sees the
            // parent's status bit 7 and installs its own deletion callback.
            if (retirementPending || parent.isDestroyed()) {
                ObjectLifetimeOps.deleteNoRespawn(this);
            } else if (parent.retirementPending) {
                retirementPending = true;
            }
        }

        // loc_8E2BE ObjDat3_8E3EA priority $280 (sonic3k.asm:194427).
        private static final int PRIORITY_BUCKET = RenderPriority.fromS3kWord(0x280);

        @Override
        public int getPriorityBucket() {
            return PRIORITY_BUCKET;
        }

        @Override
        public boolean isHighPriority() {
            // ObjDat3_8E3EA art make_art_tile(ArtTile_Cluckoid+$22,1,1) sets bit 15 (sonic3k.asm:194426).
            return true;
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            if (isDestroyed() || retirementPending) {
                return;
            }
            ObjectRenderManager renderManager = services().renderManager();
            if (renderManager == null) {
                return;
            }
            PatternSpriteRenderer renderer = renderManager.getRenderer(Sonic3kObjectArtKeys.CLUCKOID_ARROW);
            if (renderer == null || !renderer.isReady()) {
                return;
            }
            renderer.drawFrameIndexForcedPriority(0, getX(), getY(), !parent.facingLeft, false, -1, true);
        }

        @Override
        public int getX() {
            return parent.getBodyAnchorX();
        }

        @Override
        public int getY() {
            return parent.getBodyAnchorY() + ARROW_CHILD_Y_OFFSET;
        }

        @Override
        public int getOnScreenHalfWidth() {
            return RENDER_HALF_WIDTH;
        }

        @Override
        public int getOnScreenHalfHeight() {
            return RENDER_HALF_HEIGHT;
        }
    }

    public String getStateName() {
        return state.name();
    }

    public int getTimer() {
        return timer;
    }

    public int getMappingFrame() {
        return mappingFrame;
    }

    public boolean isWindActive() {
        return windActive;
    }

    public int getBreathProjectileCount() {
        return breathProjectileCount;
    }
}
