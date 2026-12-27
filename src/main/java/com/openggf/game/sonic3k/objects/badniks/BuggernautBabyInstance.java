package com.openggf.game.sonic3k.objects.badniks;

import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.graphics.GLCommand;
import com.openggf.level.WaterSystem;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.NativeObjectQueries;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.List;

/**
 * S3K Buggernaut baby — a smaller dragonfly child that follows the parent
 * {@link BuggernautBadnikInstance}.
 *
 * <p>ROM reference: {@code Obj_Buggernaught_Baby} in {@code sonic3k.asm}
 * (lines 183804–183858).
 *
 * <h3>State machine:</h3>
 * <pre>
 * [Init] → [Follow parent]
 *               ├── parent alive: chase parent, mirror flip, water bounce
 *               └── parent dead: scan for new parent
 *                     ├── found: re-attach
 *                     └── not found: → [Free-fly away from player]
 * </pre>
 *
 * <h3>Follow physics:</h3>
 * Max speed $200, acceleration $20 (faster than parent's $10).
 * Bounces off water surface at {@code Water_level - 8}.
 *
 * <h3>Collision:</h3>
 * {@code collision_flags = $00}: no collision — baby is not hittable.
 *
 * <h3>Animation:</h3>
 * Frames 3→4→5 loop (speed 0). Uses parent's art/mappings.
 *
 * <h3>Deletion:</h3>
 * Uses {@code Sprite_CheckDeleteTouchXY} (both X and Y bounds check).
 */
public final class BuggernautBabyInstance extends AbstractObjectInstance implements SpawnRewindRecreatable {

    // --- Chase physics ---

    // loc_87B10: move.w #$200,d0 — max speed (same as parent)
    private static final int CHASE_MAX_SPEED = 0x200;

    // loc_87B10: moveq #$20,d1 — acceleration (faster than parent's $10)
    private static final int CHASE_ACCEL = 0x20;

    // --- Water surface bounce (sub_87B88) ---

    // sub_87B88: subi.w #8,d1
    private static final int WATER_BOUNCE_MARGIN = 8;

    // sub_87B88: move.w #-$200,y_vel(a0)
    private static final int WATER_BOUNCE_Y_VEL = -0x200;

    // --- Free-fly velocity ---

    // loc_87B24: move.w #$200,d1 — flee speed
    private static final int FLEE_SPEED = 0x200;

    // --- Animation (AniRaw_Buggernaut_Baby) ---
    // dc.b 0, 3, 4, 5, $FC — speed 0, frames [3, 4, 5], loop
    private static final int[] ANIM_FRAMES = {3, 4, 5};

    // --- Priority ---
    // ObjDat3_Buggernaught_Baby: dc.w $280
    private static final int PRIORITY_BUCKET = 5;

    // --- State ---

    private enum State { INIT, FOLLOW, FREE_FLY, DELETE }

    private State state = State.INIT;
    private int currentX;
    private int currentY;
    private int xVelocity;
    private int yVelocity;
    private int xSubpixel;
    private int ySubpixel;
    private int mappingFrame;
    private boolean facingLeft;
    private int animIndex;

    // parent3 is a slot, including after rewind. Follow the actual occupant
    // and check its routine before looking for another parent.
    private int parentSlot = -1;

    private BuggernautBabyInstance(ObjectSpawn spawn) {
        super(spawn, "BuggernautBaby");
        currentX = spawn.x();
        currentY = spawn.y();
        mappingFrame = 3;
    }

    BuggernautBabyInstance(ObjectSpawn ownerSpawn, int x, int y,
                           BuggernautBadnikInstance parent) {
        this(ownerSpawn);
        currentX = x;
        currentY = y;
        parentSlot = parent.getSlotIndex();
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        switch (state) {
            case INIT -> updateInit();
            case FOLLOW -> updateFollow(playerEntity);
            case FREE_FLY -> updateFreeFly();
            case DELETE -> {
                ObjectLifetimeOps.deleteNoRespawn(this);
                return;
            }
        }

        // Sprite_CheckDeleteTouchXY (sonic3k.asm:179123-179135) uses
        // coarse X and unsigned Y, then Go_Delete_Sprite (179227-179230).
        int yDistance = (currentY - services().camera().getY() + 0x80) & 0xFFFF;
        if (!isInRange() || yDistance > 0x200) {
            state = State.DELETE;
        }
    }

    @Override
    public boolean usesCustomOutOfRangeCheck() {
        return true;
    }

    // ── Routine 0: Init ──────────────────────────────────────────────────

    /**
     * ROM parity: the baby's first execution only performs init/setup and
     * leaves movement/animation for the next frame.
     */
    private void updateInit() {
        state = State.FOLLOW;
    }

    // ── Routine 2: Follow Parent ─────────────────────────────────────────

    /**
     * Follow the parent Buggernaut. If parent is dead, try to find a new one.
     * <pre>
     * loc_87AE6:
     *     jsr    Animate_Raw(pc)
     *     movea.w parent3(a0),a1
     *     cmpi.l #Obj_Buggernaut_2,(a1)   ; parent still alive?
     *     beq.s  loc_87AFC                 ; yes → follow normally
     *     bsr.w  sub_87B56                 ; no → try to find new parent
     *     beq.s  loc_87B24                 ; none found → free-fly
     * </pre>
     */
    private void updateFollow(PlayableEntity playerEntity) {
        animateWings();

        // Buggernaut_Baby_Follow (sonic3k.asm:183854-183873) requires
        // Obj_Buggernaut_Main, even if the placeholder is the same type.
        var objects = services().objectManager();
        var parent = NativeObjectQueries.liveAtSlot(objects, parentSlot, BuggernautBadnikInstance.class);
        if (parent == null || !parent.runsMainRoutine()) {
            parent = BuggernautBadnikInstance.findAdoptiveParent(objects);
            if (parent == null) {
                enterFreeFly(playerEntity);
                return;
            }
            parent.childCount++;
            parentSlot = parent.getSlotIndex();
        }

        // loc_87AFC: mirror parent's horizontal flip
        // bclr #0,render_flags(a0)
        // btst #0,render_flags(a1)
        // beq.s +
        // bset #0,render_flags(a0)
        facingLeft = parent.badnikFacingLeft();

        // Chase_Object toward parent (not player)
        chaseParent(parent);

        // sub_87B88: water surface bounce
        applyWaterSurfaceBounce();

        // MoveSprite2: apply velocity
        moveWithVelocity();
    }

    // ── Routine 4: Free-fly ──────────────────────────────────────────────

    /**
     * Fly away in a straight line. No chasing, no water bounce.
     * <pre>
     * loc_87B4C:
     *     jsr    Animate_Raw(pc)
     *     jmp    (MoveSprite2).l
     * </pre>
     */
    private void updateFreeFly() {
        animateWings();
        moveWithVelocity();
    }

    // ── Free-fly entry ───────────────────────────────────────────────────

    /**
     * Enter free-fly mode: fly away from Player_1.
     * <pre>
     * loc_87B24:
     *     move.b #4,routine(a0)
     *     move.w x_pos(a0),d0
     *     move.w #$200,d1
     *     bset   #0,render_flags(a0)       ; default: face right
     *     cmp.w  (Player_1+x_pos).w,d0
     *     bhs.s  loc_87B46                 ; if baby >= player, fly LEFT
     *     neg.w  d1
     *     bclr   #0,render_flags(a0)       ; face left
     * loc_87B46:
     *     move.w d1,x_vel(a0)
     * </pre>
     */
    private void enterFreeFly(PlayableEntity playerEntity) {
        state = State.FREE_FLY;
        parentSlot = -1;

        // Buggernaut_Baby_Flee (sonic3k.asm:183876-183888) compares P1's X word
        // even on the death pass. Equality selects the rightward escape.
        if (playerEntity instanceof AbstractPlayableSprite player
                && (currentX & 0xFFFF) >= (player.getCentreX() & 0xFFFF)) {
            // Baby is to the right of or at player → fly right (positive X)
            xVelocity = FLEE_SPEED;
            facingLeft = false; // bset #0 → face right in ROM render_flags bit 0
        } else {
            // Baby is to the left of player → fly left (negative X)
            xVelocity = -FLEE_SPEED;
            facingLeft = true; // bclr #0 → face left
        }
        // Y velocity stays at whatever it was
    }

    // ── Chase parent (Chase_Object) ──────────────────────────────────────

    /**
     * ROM {@code Chase_Object} toward parent (not player). Uses higher
     * acceleration ($20 vs parent's $10) so baby catches up faster.
     *
     * <p>ROM-accurate: refuse-to-store when velocity exceeds range, axis
     * velocity untouched when position matches, both zeroed only when both
     * axes match. See {@code sonic3k.asm} lines 179340–179386.
     */
    private void chaseParent(BuggernautBadnikInstance parent) {
        int targetX = parent.getX();
        int targetY = parent.getY();
        boolean xEqual = (currentX == targetX);

        // X axis: skip if positions match (preserve old x velocity)
        if (!xEqual) {
            int accelX = (currentX > targetX) ? -CHASE_ACCEL : CHASE_ACCEL;
            int newXVel = xVelocity + accelX;
            if (newXVel >= -CHASE_MAX_SPEED && newXVel <= CHASE_MAX_SPEED) {
                xVelocity = newXVel;
            }
        }

        // Y axis
        boolean yEqual = (currentY == targetY);
        if (yEqual) {
            if (xEqual) {
                xVelocity = 0;
                yVelocity = 0;
            }
            return;
        }

        int accelY = (currentY > targetY) ? -CHASE_ACCEL : CHASE_ACCEL;
        int newYVel = yVelocity + accelY;
        if (newYVel >= -CHASE_MAX_SPEED && newYVel <= CHASE_MAX_SPEED) {
            yVelocity = newYVel;
        }
    }

    // ── Water surface bounce (sub_87B88) ─────────────────────────────────

    private void applyWaterSurfaceBounce() {
        int waterLevel = resolveWaterLevel();
        if (waterLevel == 0) return;
        int threshold = waterLevel - WATER_BOUNCE_MARGIN;
        if (currentY >= threshold) {
            yVelocity = WATER_BOUNCE_Y_VEL;
        }
    }

    // ── Animation ────────────────────────────────────────────────────────

    /**
     * AniRaw_Buggernaut_Baby: speed 0, frames [3, 4, 5], $FC loop.
     */
    private void animateWings() {
        mappingFrame = ANIM_FRAMES[animIndex];
        animIndex++;
        if (animIndex >= ANIM_FRAMES.length) {
            animIndex = 0;
        }
    }

    // ── Movement ─────────────────────────────────────────────────────────

    /** MoveSprite2: 16:8 fixed-point position update, no gravity. */
    private void moveWithVelocity() {
        int xPos24 = (currentX << 8) | (xSubpixel & 0xFF);
        int yPos24 = (currentY << 8) | (ySubpixel & 0xFF);
        xPos24 += xVelocity;
        yPos24 += yVelocity;
        currentX = xPos24 >> 8;
        currentY = yPos24 >> 8;
        xSubpixel = xPos24 & 0xFF;
        ySubpixel = yPos24 & 0xFF;
    }

    // ── Utility ──────────────────────────────────────────────────────────

    private int resolveWaterLevel() {
        ObjectServices svc = tryServices();
        if (svc == null) return 0;
        WaterSystem waterSystem = svc.waterSystem();
        if (waterSystem == null) return 0;
        return waterSystem.getWaterLevelY(svc.featureZoneId(), svc.featureActId());
    }

    // ── Rendering ────────────────────────────────────────────────────────

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (state == State.DELETE) return;
        ObjectRenderManager renderManager = services().renderManager();
        if (renderManager == null) return;
        // Baby uses same art as parent (ROM: CreateChild1_Normal copies mappings/art_tile)
        PatternSpriteRenderer renderer = renderManager.getRenderer(
                Sonic3kObjectArtKeys.HCZ_BUGGERNAUT);
        if (renderer == null || !renderer.isReady()) return;
        // S3K render_flags bit 0: 0=face left, 1=face right
        // PatternSpriteRenderer hFlip: true=flip. facingLeft=true → hFlip=true
        renderer.drawFrameIndex(mappingFrame, currentX, currentY, !facingLeft, false);
    }

    @Override
    public ObjectSpawn getSpawn() {
        return buildSpawnAt(currentX, currentY);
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
    public int getPriorityBucket() {
        return PRIORITY_BUCKET;
    }
}
