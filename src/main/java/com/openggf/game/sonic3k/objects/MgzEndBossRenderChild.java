package com.openggf.game.sonic3k.objects;

import com.openggf.camera.Camera;
import com.openggf.camera.NativeViewportFraming;
import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.objects.bosses.S3kBossFlickerMove;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreateObjectLinks;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.boss.AbstractBossChild;

import java.util.List;

/**
 * Priority-bearing SST parts from {@code ChildObjDat_6D7C0}, {@code Child1_MakeRoboShip3},
 * {@code Child1_MakeRoboHead}, and post-defeat ship children ({@code Obj_RobotnikShipFlame}
 * and {@code Obj_CreateBossExplosion} subtype 4).
 */
public final class MgzEndBossRenderChild extends AbstractBossChild implements RewindRecreatable {
    public static final int ROLE_STATIC_BACK = 0;
    public static final int ROLE_ANGLED = 1;
    public static final int ROLE_POD = 2;
    public static final int ROLE_DRILL_HEAD = 3;
    public static final int ROLE_LOWER_FRONT = 4;
    public static final int ROLE_LOWER_BACK = 5;
    public static final int ROLE_FLAME_FRONT = 6;
    public static final int ROLE_FLAME_BACK = 7;
    public static final int ROLE_PILOT = 8;
    public static final int ROLE_FIRST = ROLE_STATIC_BACK;
    public static final int ROLE_LAST = ROLE_PILOT;
    /** Post-defeat escape thruster flame ({@code Child1_MakeRoboShipFlame} -> {@code Obj_RobotnikShipFlame}). */
    public static final int ROLE_SHIP_FLAME = 9;
    /** Post-defeat ship-owned explosion controller ({@code Child6_CreateBossExplosion} subtype 4). */
    public static final int ROLE_SHIP_EXPLOSION_CONTROLLER = 10;

    private static final int STATE_ATTACHED = 0;
    private static final int STATE_FLICKER_MOVE = 1;
    private static final int STATE_SHIP_WAIT = 2;
    private static final int STATE_SHIP_READY = 3;
    private static final int STATE_SHIP_ESCAPE = 4;
    private static final int STATE_SHIP_FLAME_INIT = 5;
    private static final int STATE_SHIP_FLAME_MAIN = 6;
    private static final int STATE_EXPLOSION_CONTROLLER = 7;

    /** ROM: MoveSprite (sonic3k.asm:36072-36082) adds $38 to y_vel per frame. */
    private static final int FLICKER_MOVE_GRAVITY = 0x38;

    private int role;
    private int lifecycleState = STATE_ATTACHED;
    private boolean pendingDelete;
    private int xFixed;
    private int yFixed;
    private int xVel;
    private int yVel;
    private int detachedFrame;
    private boolean detachedFlipX;
    private boolean flickerPhase;
    private boolean visibleThisFrame = true;
    private int timer;

    public MgzEndBossRenderChild(MgzDrillingRobotnikInstance boss, int role) {
        super(boss, "MGZEndBossPart", priorityFor(role), 0);
        this.role = role;
        if (role == ROLE_SHIP_FLAME || role == ROLE_SHIP_EXPLOSION_CONTROLLER) {
            lifecycleState = role == ROLE_SHIP_FLAME ? STATE_SHIP_FLAME_INIT : STATE_EXPLOSION_CONTROLLER;
            visibleThisFrame = false;
            if (boss != null) {
                currentX = boss.podCurrentWorldX();
                currentY = boss.podCurrentWorldY();
                updateDynamicSpawn();
            }
        }
    }

    /**
     * Existing generic rewind probe shape. Construction only records structural
     * parent/role data; it queues no art, allocates no actor and samples no service.
     * The captured role/priority are restored after recreateForRewind relinks A2.
     */
    MgzEndBossRenderChild(com.openggf.level.objects.ObjectSpawn ignored,
                         MgzDrillingRobotnikInstance boss, int role) {
        this(boss, role);
    }

    private static int priorityFor(int role) {
        return switch (role) {
            case ROLE_STATIC_BACK -> 7; // word_6D77C: $380
            case ROLE_POD, ROLE_PILOT, ROLE_DRILL_HEAD, ROLE_SHIP_FLAME -> 5; // $280
            case ROLE_LOWER_FRONT, ROLE_FLAME_FRONT -> 3; // word_6D79A/6D7A0: $180
            case ROLE_LOWER_BACK -> 7; // loc_6CEB0 subtype != 4: $380
            case ROLE_FLAME_BACK -> 6; // loc_6CF20 parent subtype != 0: $300
            default -> 6; // word_6D782: $300
        };
    }

    @Override
    protected boolean tracksViaChildComponents() {
        return role != ROLE_SHIP_FLAME && role != ROLE_SHIP_EXPLOSION_CONTROLLER;
    }

    @Override
    protected void afterRewindRestoreSettled() {
        super.afterRewindRestoreSettled();
        if (!tracksViaChildComponents() && parent instanceof MgzDrillingRobotnikInstance boss) {
            boss.detachRenderChild(this);
        }
    }

    @Override
    public boolean isPersistent() {
        if (pendingDelete || lifecycleState != STATE_ATTACHED) {
            return true;
        }
        if (parent instanceof MgzDrillingRobotnikInstance boss
                && boss.usesEndBossPartDefeatLifecycle()
                && boss.isEndBossDefeated()) {
            return true;
        }
        return super.isPersistent();
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (!shouldUpdate(vIntRunCount)) return;
        if (pendingDelete) {
            // Go_Delete_Sprite / Go_Delete_Sprite_2 / Go_Delete_Sprite_3
            // (sonic3k.asm:179227-179249) install Delete_Current_Sprite for the next pass.
            ObjectLifetimeOps.expireDynamic(this);
            return;
        }
        if (!(parent instanceof MgzDrillingRobotnikInstance boss)
                || !boss.usesEndBossPartDefeatLifecycle()) {
            syncPositionWithParent();
            updateDynamicSpawn();
            return;
        }

        switch (lifecycleState) {
            case STATE_ATTACHED -> updateAttached(boss);
            case STATE_FLICKER_MOVE -> updateFlickerMove();
            case STATE_SHIP_WAIT -> updateShipWait(boss);
            case STATE_SHIP_READY -> updateShipReady(boss);
            case STATE_SHIP_ESCAPE -> updateShipEscape(boss);
            case STATE_SHIP_FLAME_INIT -> updateShipFlameInit();
            case STATE_SHIP_FLAME_MAIN -> updateShipFlameMain(boss, vIntRunCount);
            case STATE_EXPLOSION_CONTROLLER -> updateExplosionController(boss);
            default -> {
                syncPositionWithParent();
                updateDynamicSpawn();
            }
        }
    }

    private void updateAttached(MgzDrillingRobotnikInstance boss) {
        switch (role) {
            case ROLE_POD -> {
                // Obj_RobotnikShipMain (sonic3k.asm:136484-136500):
                // Refresh_ChildPositionAdjusted, then on parent status bit 7
                // enter Obj_RobotnikShipWait and spawn Child6_CreateBossExplosion subtype 4.
                currentX = boss.podInitialWorldX();
                currentY = boss.podInitialWorldY();
                updateDynamicSpawn();
                if (boss.isEndBossDefeated()) {
                    lifecycleState = STATE_SHIP_WAIT;
                    boss.spawnShipExplosionController(getSlotIndex());
                }
            }
            case ROLE_STATIC_BACK -> {
                // loc_6CC58 (sonic3k.asm:143539-143544) -> Child_Draw_Sprite2
                // (sonic3k.asm:178178-178186): btst #4,$38(parent) -> Go_Delete_Sprite_2.
                syncPositionWithParent();
                updateDynamicSpawn();
                if (boss.isEndBossDefeatFadeStarted()) {
                    pendingDelete = true;
                    visibleThisFrame = false;
                }
            }
            case ROLE_ANGLED -> {
                // loc_6C948 (sonic3k.asm:143275-143281) -> Child_Draw_Sprite_FlickerMove
                // (sonic3k.asm:178205-178217): on boss status bit 7, set own status bit 7
                // (observed same pass by ROLE_DRILL_HEAD), switch to Obj_FlickerMove with
                // Set_IndexedVelocity(d0=0, subtype=2 -> Obj_VelocityIndex+4 = (+$100,-$100)),
                // and draw this pass.
                if (boss.isEndBossDefeated()) {
                    boss.markAngledPartDetached();
                    enterFlickerMove(boss, 0x100, -0x100);
                } else {
                    syncPositionWithParent();
                    updateDynamicSpawn();
                }
            }
            case ROLE_LOWER_FRONT -> {
                // loc_6CEF0 (sonic3k.asm:143764-143772) -> Child_Draw_Sprite2_FlickerMove
                // (sonic3k.asm:178220-178224): on boss $38 bit 4, Obj_FlickerMove with
                // Set_IndexedVelocity(d0=$14, subtype=0 -> (+$300,-$200)).
                if (boss.isEndBossDefeatFadeStarted()) {
                    enterFlickerMove(boss, 0x300, -0x200);
                } else {
                    syncPositionWithParent();
                    updateDynamicSpawn();
                }
            }
            case ROLE_LOWER_BACK -> {
                // loc_6CEF0 (sonic3k.asm:143764-143772) -> Child_Draw_Sprite2_FlickerMove:
                // on boss $38 bit 4, Obj_FlickerMove with Set_IndexedVelocity(d0=$14, subtype=2 -> (-$200,-$200)).
                if (boss.isEndBossDefeatFadeStarted()) {
                    enterFlickerMove(boss, -0x200, -0x200);
                } else {
                    syncPositionWithParent();
                    updateDynamicSpawn();
                }
            }
            case ROLE_PILOT -> {
                // Obj_RobotnikHead (sonic3k.asm:136100-136157) -> Child_Draw_Sprite2
                // (sonic3k.asm:178178-178186): follows ROLE_POD and runs Go_Delete_Sprite_2
                // when ROLE_POD sets $38 bit 4 at loc_67F4C.
                if (boss.isShipEscapeFinished()) {
                    pendingDelete = true;
                    visibleThisFrame = false;
                } else {
                    currentX = boss.podCurrentWorldX();
                    currentY = boss.podCurrentWorldY();
                    updateDynamicSpawn();
                }
            }
            case ROLE_DRILL_HEAD -> {
                // loc_6C9E8 (sonic3k.asm:143336-143342) -> Child_DrawTouch_Sprite_FlickerMove
                // (sonic3k.asm:178227-178232): tests status bit 7 of parent ROLE_ANGLED
                // in the same pass, entering Obj_FlickerMove with Set_IndexedVelocity(d0=0, subtype=0 -> (-$100,-$100)).
                if (boss.isAngledPartDetached()) {
                    enterFlickerMove(boss, -0x100, -0x100);
                } else {
                    syncPositionWithParent();
                    updateDynamicSpawn();
                }
            }
            case ROLE_FLAME_FRONT, ROLE_FLAME_BACK -> {
                // loc_6CF62 (sonic3k.asm:143802-143818): btst #7,status($44=boss) -> loc_6CF98 -> Go_Delete_Sprite_2.
                syncPositionWithParent();
                updateDynamicSpawn();
                if (boss.isEndBossDefeated()) {
                    pendingDelete = true;
                    visibleThisFrame = false;
                }
            }
            default -> {
                syncPositionWithParent();
                updateDynamicSpawn();
            }
        }
    }

    private void enterFlickerMove(MgzDrillingRobotnikInstance boss, int baseXVel, int baseYVel) {
        int[] pose = boss.captureDetachedPartPose(role);
        detachedFrame = pose[0];
        currentX = pose[1];
        currentY = pose[2];
        detachedFlipX = boss.isBossFlippedX();
        xFixed = currentX << 8;
        yFixed = currentY << 8;
        // Set_IndexedVelocity (sonic3k.asm:179254-179267) negates x_vel when render_flags bit 0 is set.
        xVel = detachedFlipX ? -baseXVel : baseXVel;
        yVel = baseYVel;
        flickerPhase = false;
        visibleThisFrame = true;
        lifecycleState = STATE_FLICKER_MOVE;
        updateDynamicSpawn();
    }

    private void updateFlickerMove() {
        // Obj_FlickerMove (sonic3k.asm:179086-179100): MoveSprite (sonic3k.asm:36072-36082),
        // unsigned coarse-X / camera-Y bounds check -> Go_Delete_Sprite_3, then bchg #6,$38(a0).
        xFixed += xVel;
        yFixed += yVel;
        yVel = (short) (yVel + FLICKER_MOVE_GRAVITY);
        currentX = xFixed >> 8;
        currentY = yFixed >> 8;
        updateDynamicSpawn();

        Camera camera = services().camera();
        if (camera != null && S3kBossFlickerMove.isOutsideNativeBounds(
                currentX, currentY, NativeViewportFraming.nativeX(camera), camera.getY())) {
            pendingDelete = true;
            visibleThisFrame = false;
            return;
        }
        boolean wasVisible = flickerPhase;
        flickerPhase = !flickerPhase;
        visibleThisFrame = wasVisible;
    }

    private void updateShipWait(MgzDrillingRobotnikInstance boss) {
        // Obj_RobotnikShipWait (sonic3k.asm:136503-136513): wait for boss $38 bit 4,
        // then switch to Obj_RobotnikShipReady (frame $A) without rising on the same pass.
        if (boss.isEndBossDefeatFadeStarted()) {
            currentX = boss.podInitialWorldX();
            currentY = boss.podInitialWorldY();
            xFixed = currentX << 8;
            yFixed = currentY << 8;
            detachedFlipX = boss.isBossFlippedX();
            lifecycleState = STATE_SHIP_READY;
            boss.syncShipEscapeState(true, false, detachedFlipX, currentX, currentY);
            updateDynamicSpawn();
            return;
        }
        currentX = boss.podInitialWorldX();
        currentY = boss.podInitialWorldY();
        updateDynamicSpawn();
    }

    private void updateShipReady(MgzDrillingRobotnikInstance boss) {
        // Obj_RobotnikShipReady (sonic3k.asm:136516-136535): unsigned (Camera_Y+$40) >= y_pos
        // -> loc_67F18/loc_67F1E (flip right, x_vel=$300, $2E=$100, Child1_MakeRoboShipFlame).
        Camera camera = services().camera();
        int cameraY = camera != null ? camera.getY() & 0xFFFF : 0;
        int targetY = (cameraY + MgzDrillingRobotnikInstance.END_BOSS_MINI_CRAFT_RISE_TARGET_CAMERA_OFFSET_Y) & 0xFFFF;
        if (targetY >= (currentY & 0xFFFF)) {
            lifecycleState = STATE_SHIP_ESCAPE;
            detachedFlipX = true;
            xVel = MgzDrillingRobotnikInstance.END_BOSS_MINI_CRAFT_ESCAPE_X_VEL;
            yVel = 0;
            timer = MgzDrillingRobotnikInstance.END_BOSS_MINI_CRAFT_ESCAPE_TIMER;
            boss.syncShipEscapeState(true, true, true, currentX, currentY);
            boss.spawnShipFlameChild(getSlotIndex());
            return;
        }
        currentY = (currentY - 1) & 0xFFFF;
        yFixed = currentY << 8;
        boss.syncShipEscapeState(true, false, detachedFlipX, currentX, currentY);
        updateDynamicSpawn();
    }

    private void updateShipEscape(MgzDrillingRobotnikInstance boss) {
        // Obj_RobotnikShipEscape (sonic3k.asm:136537-136547): MoveSprite2, subq.w #1,$2E;
        // on underflow -> loc_67F4C (bset #5,$38 + Go_Delete_Sprite_2's bset #4,$38).
        xFixed += xVel;
        currentX = xFixed >> 8;
        updateDynamicSpawn();
        boss.syncShipEscapeState(true, true, true, currentX, currentY);
        timer--;
        if (timer < 0) {
            boss.markShipEscapeFinished();
            pendingDelete = true;
            visibleThisFrame = false;
        }
    }

    private void updateShipFlameInit() {
        // Obj_RobotnikShipFlame (sonic3k.asm:136652-136656): setup attributes and
        // install Obj_RobotnikShipFlameMain; does not draw on its init pass.
        lifecycleState = STATE_SHIP_FLAME_MAIN;
        visibleThisFrame = false;
    }

    private void updateShipFlameMain(MgzDrillingRobotnikInstance boss, int vIntRunCount) {
        // Obj_RobotnikShipFlameMain (sonic3k.asm:136659-136672): btst #4,$38(ship)
        // jumps directly to Delete_Current_Sprite (immediate same-pass slot release).
        if (boss.isShipEscapeFinished()) {
            visibleThisFrame = false;
            ObjectLifetimeOps.expireDynamic(this);
            return;
        }
        boolean craftFlipX = boss.podCurrentFlipX();
        int offX = craftFlipX
                ? -MgzDrillingRobotnikInstance.SHIP_FLAME_OFFSET_X
                : MgzDrillingRobotnikInstance.SHIP_FLAME_OFFSET_X;
        currentX = boss.podCurrentWorldX() + offX;
        currentY = boss.podCurrentWorldY();
        detachedFlipX = craftFlipX;
        updateDynamicSpawn();
        visibleThisFrame = boss.isShipEscapeFlyingRight() && boss.shouldDrawShipFlameForVInt(vIntRunCount);
    }

    private void updateExplosionController(MgzDrillingRobotnikInstance boss) {
        // Obj_CreateBossExplosion subtype 4 -> Obj_WaitForParent + Obj_BossExpControl1
        // (sonic3k.asm:176750-176866): $39=$80 (negative = repeat every 3 frames),
        // $3A=$20, $3B=$20; deletes via Go_Delete_Sprite when ship sets $38 bit 5.
        if (boss.isShipEscapeFinished() || boss.isDestroyed()) {
            pendingDelete = true;
            return;
        }
        currentX = boss.podCurrentWorldX() & 0xFFFF;
        currentY = boss.podCurrentWorldY() & 0xFFFF;
        updateDynamicSpawn();
        timer = (short) (timer - 1);
        if (timer >= 0) {
            return;
        }
        timer = 2;
        S3kBossExplosionChild explosion = spawnChild(
                () -> S3kBossExplosionChild.createWithNativeInitSfx(currentX, currentY));
        if (explosion == null || explosion.isDestroyed() || explosion.getSlotIndex() < 0) {
            return; // CreateChild6_Simple must succeed before Random_Number.
        }
        int random = services().rng().nextRaw();
        int x = (currentX + S3kExplosionOffsets.xOffset(random, 0x20)) & 0xFFFF;
        int y = (currentY + S3kExplosionOffsets.yOffset(random, 0x20)) & 0xFFFF;
        explosion.writeNativePositionWords(x, y);
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (pendingDelete || !visibleThisFrame) {
            return;
        }
        if (!(parent instanceof MgzDrillingRobotnikInstance boss) || boss.isDestroyed()) {
            return;
        }
        if (lifecycleState == STATE_FLICKER_MOVE) {
            boss.drawDetachedDrillPart(detachedFrame, currentX, currentY, detachedFlipX);
            return;
        }
        if (role == ROLE_SHIP_FLAME) {
            boss.drawShipEscapeFlame(currentX, currentY, detachedFlipX);
            return;
        }
        if (role == ROLE_SHIP_EXPLOSION_CONTROLLER) {
            return;
        }
        boss.appendCompositeChild(role);
    }

    @Override
    public boolean isHighPriority() {
        // Child1_MakeRoboShip3 copies the parent's art_tile, then
        // Child_SyncDraw (sonic3k.asm:138906-138919) mirrors bit 7 from that
        // parent. Obj_MGZ2DrillingRobotnik's surprise path only loads
        // ObjDat_MGZDrillBoss (142440), while Obj_MGZEndBoss additionally sets
        // bit 7 at loc_6C354 (142754). The pod must therefore remain behind
        // high-priority terrain during the Act 2 surprise, but render above it
        // for the actual end boss.
        // Obj_RobotnikHeadInit applies Child_SyncDraw to the ship too
        // (sonic3k.asm:136112-136115), and Obj_RobotnikShipFlame
        // (sonic3k.asm:136652-136654) copies the ship's art_tile via SetUp_ObjAttributes3.
        return (role == ROLE_POD || role == ROLE_PILOT || role == ROLE_SHIP_FLAME) && parent.isHighPriority();
    }

    @Override
    public int getPriorityBucket() {
        if (parent instanceof MgzDrillingRobotnikInstance boss) {
            return boss.compositePriority(role);
        }
        return priorityFor(role);
    }

    public int role() {
        return role;
    }

    boolean isPendingDeleteForTest() {
        return pendingDelete;
    }

    @Override
    public AbstractObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        MgzDrillingRobotnikInstance restoredBoss = RewindRecreateObjectLinks.nearestLiveObject(
                ctx, MgzDrillingRobotnikInstance.class);
        if (restoredBoss == null) return null;
        MgzEndBossRenderChild restored = new MgzEndBossRenderChild(restoredBoss, role);
        if (restored.tracksViaChildComponents()) {
            restoredBoss.attachRenderChild(restored);
        }
        return restored;
    }
}
