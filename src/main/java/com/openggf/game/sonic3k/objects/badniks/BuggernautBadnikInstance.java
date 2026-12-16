package com.openggf.game.sonic3k.objects.badniks;

import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.graphics.GLCommand;
import com.openggf.level.WaterSystem;
import com.openggf.level.objects.NativeObjectQueries;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectPlayerParticipationPolicy;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSlotLayout;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.List;

/**
 * S3K Obj $95 — Buggernaut (HCZ Acts 1 &amp; 2).
 *
 * <p>A dragonfly-like badnik that hovers above water. Alternates between a
 * stationary hover phase and an active chase phase where it pursues the
 * nearest player. On init it spawns a single baby child
 * ({@link BuggernautBabyInstance}) that follows it. If the parent is
 * destroyed, orphaned babies attempt to adopt a new parent (max 4 per
 * parent), or flee in a straight line away from the player.
 *
 * <p>ROM reference: {@code Obj_Buggernaut} / {@code Obj_Buggernaut_2}
 * in {@code sonic3k.asm} (lines 183677–183858).
 *
 * <h3>State machine:</h3>
 * <pre>
 * [Init] → [Hover, 63f] → [Chase, 127f] → [Hover, 63f] → ...
 * </pre>
 *
 * <h3>Chase behaviour:</h3>
 * <ul>
 *   <li>Find nearest player via {@code Find_SonicTails}</li>
 *   <li>Accelerate toward player: max speed $200, accel $10</li>
 *   <li>Bounce off water surface at {@code Water_level - 8}</li>
 * </ul>
 *
 * <h3>Collision:</h3>
 * {@code collision_flags = $17}: type 0 (enemy), size index 23.
 * No shield reaction. No character-specific behaviour. No subtype usage.
 *
 * <h3>Animation:</h3>
 * Frames 0→1→2 loop (speed 0 = every frame). Wing flapping cycle.
 */
public final class BuggernautBadnikInstance extends AbstractS3kBadnikInstance implements SpawnRewindRecreatable, ObjectVisualFacing.Source {
    @Override public ObjectVisualFacing.Basis nativeFacing() {
        return facingLeft ? ObjectVisualFacing.Basis.LEFT : ObjectVisualFacing.Basis.RIGHT;
    }

    // --- ObjDat_Buggernaut constants ---

    // collision_flags = $17: type 0, size index $17 (23)
    private static final int COLLISION_SIZE_INDEX = 0x17;

    // dc.w $280 → priority bucket 5
    private static final int PRIORITY_BUCKET = 5;

    // --- Timers (Obj_Wait) ---

    // loc_87A5E: move.w #$3F,$2E(a0) — hover duration
    private static final int HOVER_TIMER = 0x3F;

    // loc_87A7C: move.w #$7F,$2E(a0) — chase duration
    private static final int CHASE_TIMER = 0x7F;

    // --- Chase physics ---

    // loc_87A92: move.w #$200,d0 — max speed
    private static final int CHASE_MAX_SPEED = 0x200;

    // loc_87A92: moveq #$10,d1 — acceleration (X and Y)
    private static final int CHASE_ACCEL = 0x10;

    // --- Water surface bounce (sub_87B88) ---

    // sub_87B88: subi.w #8,d1 — bounce threshold offset from water level
    private static final int WATER_BOUNCE_MARGIN = 8;

    // sub_87B88: move.w #-$200,y_vel(a0) — upward bounce velocity
    private static final int WATER_BOUNCE_Y_VEL = -0x200;

    // --- Baby spawn offset (ChildObjDat_Buggernaught_Baby) ---

    // dc.b $20,0 — baby spawned at parent + (32, 0) pixels
    private static final int BABY_SPAWN_X_OFFSET = 0x20;

    // --- Animation (AniRaw_Buggernaut) ---
    // dc.b 0, 0, 1, 2, $FC — speed 0, frames [0, 1, 2], loop
    private static final int[] ANIM_FRAMES = {0, 1, 2};

    // --- Child tracking ---

    // sub_87B72: cmpi.b #4,d1 — maximum children per parent
    static final int MAX_CHILDREN = 4;

    private static final ObjectPlayerParticipationPolicy TARGET_PARTICIPATION =
            ObjectPlayerParticipationPolicy.NATIVE_P1_P2;

    // --- State ---

    private enum State { WAIT_FOR_DRAW, INIT, HOVER, CHASE, DELETE }

    private State state;
    private int waitTimer;
    private int animIndex;

    /** Number of baby children attached to this parent ($39 in ROM). */
    int childCount;

    public BuggernautBadnikInstance(ObjectSpawn spawn) {
        super(spawn, "Buggernaut",
                Sonic3kObjectArtKeys.HCZ_BUGGERNAUT, COLLISION_SIZE_INDEX, PRIORITY_BUCKET);
        this.mappingFrame = 0;

        this.state = State.WAIT_FOR_DRAW;
        this.waitTimer = HOVER_TIMER;
        this.animIndex = 0;
    }

    private boolean placeholderVisible;

    @Override
    public void refreshPostCameraRenderState() {
        // Obj_WaitOffscreen (sonic3k.asm:180362-180393) draws with both
        // radii set to $20. The first dispatch that sees the result only
        // restores Obj_Buggernaut_Main. The next one initializes the family.
        if (state == State.WAIT_FOR_DRAW) {
            placeholderVisible = isWithinRenderSpriteBounds(0x20, 0x20);
        }
    }

    @Override
    protected void updateMovement(int vIntRunCount, PlayableEntity playerEntity) {
        switch (state) {
            case WAIT_FOR_DRAW -> {
                if (placeholderVisible) state = State.INIT;
                return;
            }
            case INIT -> {
                spawnBaby();
                state = State.HOVER;
            }
            case HOVER -> updateHover();
            case CHASE -> updateChase((AbstractPlayableSprite) playerEntity);
            case DELETE -> {
                ObjectLifetimeOps.destroyRespawnableOffscreen(this);
                return;
            }
        }
        // Obj_Buggernaut_Main always ends in Sprite_CheckDeleteTouch.
        // loc_85088 releases the placement now and frees the slot on the
        // next dispatch (sonic3k.asm:183778-183783,179103-179110,179039-179048).
        if (!isInRange()) {
            ObjectLifetimeOps.releaseSpawnForRespawn(services().objectManager(), this, spawn);
            state = State.DELETE;
        }
    }

    @Override
    public boolean usesCustomOutOfRangeCheck() {
        return state != State.WAIT_FOR_DRAW;
    }

    boolean runsMainRoutine() {
        return !isDestroyed() && state != State.WAIT_FOR_DRAW && state != State.DELETE;
    }

    // ObjDat_Buggernaut (sonic3k.asm:183940-183944) replaces the square
    // placeholder with the adult's own width and height.
    @Override
    public int getOnScreenHalfWidth() {
        return state == State.WAIT_FOR_DRAW || state == State.INIT ? 0x20 : 0x10;
    }

    @Override
    public int getOnScreenHalfHeight() {
        return state == State.WAIT_FOR_DRAW || state == State.INIT ? 0x20 : 0x0C;
    }

    @Override
    public boolean publishesTouchResponseListEntryThisFrame() {
        return state == State.HOVER || state == State.CHASE;
    }

    @Override
    public int getCollisionFlags() {
        return publishesTouchResponseListEntryThisFrame() ? super.getCollisionFlags() : 0;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (publishesTouchResponseListEntryThisFrame()) super.appendRenderCommands(commands);
    }

    // ── Routine 2: Hover ─────────────────────────────────────────────────

    /**
     * Hover in place, animating wings, until timer expires.
     * <pre>
     * loc_87A74:
     *     jsr    Animate_Raw(pc)
     *     jmp    Obj_Wait(pc)
     * </pre>
     */
    private void updateHover() {
        animateWings();

        // Obj_Wait: decrement timer, transition when expired
        waitTimer--;
        if (waitTimer < 0) {
            // loc_87A7C: transition to Chase
            state = State.CHASE;
            waitTimer = CHASE_TIMER;
        }
    }

    // ── Routine 4: Chase ─────────────────────────────────────────────────

    /**
     * Chase the nearest player with acceleration-capped velocity.
     * <pre>
     * loc_87A92:
     *     tst.b  render_flags(a0)
     *     bpl.s  locret_87A90       ; skip if off-screen
     *     jsr    Find_SonicTails(pc)
     *     jsr    Change_FlipX(pc)
     *     move.w #$200,d0           ; max speed
     *     moveq  #$10,d1            ; acceleration
     *     jsr    Chase_Object(pc)
     *     bsr.w  sub_87B88          ; water surface bounce
     *     jsr    (MoveSprite2).l
     *     jsr    Animate_Raw(pc)
     *     jmp    Obj_Wait(pc)
     * </pre>
     */
    private void updateChase(AbstractPlayableSprite player) {
        // Buggernaut_Chase (sonic3k.asm:183820-183831) tests the prior
        // sprite pass on both axes before it advances movement or the timer.
        if (!isWithinSolidContactBounds()) return;

        // Find_SonicTails + Change_FlipX
        AbstractPlayableSprite target = findNearestPlayer(player);
        if (target != null) {
            facingLeft = target.getCentreX() < currentX;
        }

        // Chase_Object: accelerate toward target in both axes
        chaseTarget(target);

        // sub_87B88: water surface bounce
        applyWaterSurfaceBounce();

        // MoveSprite2: apply velocity (no gravity)
        moveWithVelocity();

        animateWings();

        // Obj_Wait timer
        waitTimer--;
        if (waitTimer < 0) {
            // loc_87A5E: transition back to Hover
            state = State.HOVER;
            waitTimer = HOVER_TIMER;
        }
    }

    // ── Chase_Object ─────────────────────────────────────────────────────

    /**
     * ROM {@code Chase_Object} (sonic3k.asm lines 179431–179477).
     *
     * <p>ROM-accurate semantics:
     * <ul>
     *   <li>When one axis position matches the target, that axis's velocity
     *       is NOT modified (preserved as-is). No zeroing per-axis.</li>
     *   <li>Only when BOTH X and Y positions match are both velocities zeroed
     *       (d5 flag / loc_85480).</li>
     *   <li>Velocity updates use refuse-to-store: if {@code old_vel + accel}
     *       falls outside [-max, +max], the old velocity is preserved
     *       unchanged (no clamping to max).</li>
     * </ul>
     */
    private void chaseTarget(AbstractPlayableSprite target) {
        if (target == null) return;

        int targetX = target.getCentreX();
        int targetY = target.getCentreY();
        boolean xEqual = (currentX == targetX);

        // X axis: skip entirely if positions match (seq d5 / beq.s loc_8545E)
        if (!xEqual) {
            int accelX = (currentX > targetX) ? -CHASE_ACCEL : CHASE_ACCEL;
            int newXVel = xVelocity + accelX;
            // Refuse-to-store if out of range (blt.s/bgt.s skip move.w)
            if (newXVel >= -CHASE_MAX_SPEED && newXVel <= CHASE_MAX_SPEED) {
                xVelocity = newXVel;
            }
        }

        // Y axis: skip acceleration if positions match
        boolean yEqual = (currentY == targetY);
        if (yEqual) {
            // loc_85480: both match → zero both velocities
            if (xEqual) {
                xVelocity = 0;
                yVelocity = 0;
            }
            // If only Y matches but X doesn't, return without modifying y_vel
            return;
        }

        int accelY = (currentY > targetY) ? -CHASE_ACCEL : CHASE_ACCEL;
        int newYVel = yVelocity + accelY;
        if (newYVel >= -CHASE_MAX_SPEED && newYVel <= CHASE_MAX_SPEED) {
            yVelocity = newYVel;
        }
    }

    // ── Water surface bounce (sub_87B88) ─────────────────────────────────

    /**
     * Bounce off the water surface. Keeps the Buggernaut above water.
     * <pre>
     * sub_87B88:
     *     move.w y_pos(a0),d0
     *     move.w (Water_level).w,d1
     *     subi.w #8,d1
     *     cmp.w  d1,d0
     *     blo.s  locret_87B9E     ; if above threshold, skip
     *     move.w #-$200,y_vel(a0) ; bounce upward
     * </pre>
     */
    private void applyWaterSurfaceBounce() {
        int waterLevel = resolveWaterLevel();
        if (waterLevel == 0) return; // No water configured
        int threshold = waterLevel - WATER_BOUNCE_MARGIN;
        if (currentY >= threshold) {
            yVelocity = WATER_BOUNCE_Y_VEL;
        }
    }

    // ── Animation ────────────────────────────────────────────────────────

    /**
     * AniRaw_Buggernaut: speed 0, frames [0, 1, 2], $FC loop.
     * Speed 0 = advance every frame.
     */
    private void animateWings() {
        mappingFrame = ANIM_FRAMES[animIndex];
        animIndex++;
        if (animIndex >= ANIM_FRAMES.length) {
            animIndex = 0;
        }
    }

    // ── Baby spawning ────────────────────────────────────────────────────

    /**
     * ROM: {@code CreateChild1_Normal} — spawn one baby at parent + ($20, 0).
     * Increments child count ($39).
     */
    private void spawnBaby() {
        int babyX = currentX + BABY_SPAWN_X_OFFSET;
        int babyY = currentY;
        // Buggernaut_Init (sonic3k.asm:183791-183797) increments the
        // adoption count even when CreateChild1_Normal found no slot.
        spawnChild(() -> new BuggernautBabyInstance(spawn, babyX, babyY, this));
        childCount++;
    }

    // ── Player proximity (Find_SonicTails) ───────────────────────────────

    /**
     * Find nearest native player (Player_1 or Player_2) by horizontal distance.
     */
    private AbstractPlayableSprite findNearestPlayer(AbstractPlayableSprite mainPlayer) {
        ObjectServices svc = tryServices();
        ObjectPlayerQuery query = new ObjectPlayerQuery(
                () -> mainPlayer,
                () -> svc != null ? svc.playerQuery().sidekicks() : List.of());
        PlayableEntity nearest = query.nearestByRomX(
                TARGET_PARTICIPATION,
                currentX,
                BuggernautBadnikInstance::isLivePlayable).player();
        return nearest instanceof AbstractPlayableSprite sprite ? sprite : null;
    }

    private static boolean isLivePlayable(PlayableEntity player) {
        return player instanceof AbstractPlayableSprite sprite && !sprite.getDead();
    }

    // ── Water level resolution ───────────────────────────────────────────

    private int resolveWaterLevel() {
        ObjectServices svc = tryServices();
        if (svc == null) return 0;
        WaterSystem waterSystem = svc.waterSystem();
        if (waterSystem == null) return 0;
        return waterSystem.getWaterLevelY(svc.featureZoneId(), svc.featureActId());
    }

    // ── Parent adoption for orphaned babies ──────────────────────────────

    /**
     * ROM: {@code sub_87B56} — scan dynamic objects for a living Buggernaut
     * parent that can accept another child (child count &lt; 4).
     *
     * @return an adoptable parent, or null if none found
     */
    static BuggernautBadnikInstance findAdoptiveParent(ObjectManager objectManager) {
        if (objectManager == null) return null;
        // Buggernaut_Baby_FindAdoptiveParent (sonic3k.asm:183898-183920)
        // checks main-routine owners in slot order, including the count limit.
        for (int slot = ObjectSlotLayout.SONIC_3K.firstDynamicSlot();
                slot < objectManager.getLastDynamicSlotExclusive(); slot++) {
            var parent = NativeObjectQueries.liveAtSlot(objectManager, slot, BuggernautBadnikInstance.class);
            if (parent != null && parent.runsMainRoutine() && parent.childCount < MAX_CHILDREN) return parent;
        }
        return null;
    }
}
