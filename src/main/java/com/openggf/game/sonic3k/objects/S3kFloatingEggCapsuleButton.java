package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.RewindCapturedReference;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.RomObjectCodePointerProvider;
import com.openggf.level.objects.SolidExecutionMode;
import com.openggf.level.objects.SolidObjectParams;
import com.openggf.level.objects.SolidObjectProvider;
import com.openggf.level.objects.SpawnDefaultArgsRewindRecreatable;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.List;
import java.util.Locale;

/**
 * Underside button slot of the route-8 floating {@code Obj_EggCapsule}.
 *
 * <p>ROM: {@code loc_86592} creates it with {@code ChildObjDat_86B64}
 * ({@code child_dy=+$24}). {@code loc_8675C} sets render_flags bit 1 and the
 * {@code word_86B3E} attributes, then returns. Each later {@code loc_86770}
 * entry refreshes from the parent, runs {@code sub_86A54}'s full solid and
 * tests {@code word_867C2}; a hit moves the button eight pixels into the
 * capsule and sets parent {@code $38} bit 1. {@code loc_867CA} keeps the
 * refresh and solid (sonic3k.asm:181828-181874,182145-182150).
 */
public final class S3kFloatingEggCapsuleButton extends AbstractObjectInstance
        implements SolidObjectProvider, SpawnDefaultArgsRewindRecreatable, RomObjectCodePointerProvider,
        ObjectVisualFacing.NonDirectional {
    private static final int INITIAL_CHILD_DY = 0x24;
    private static final int PRESS_CHILD_DY_STEP = 8;
    // sub_86A54: d1=$1B, d2=5, d3=9 (sonic3k.asm:182145-182150).
    private static final SolidObjectParams SOLID_PARAMS = SolidObjectParams.of(0x1B, 5, 9);
    // word_867C2 (sonic3k.asm:181867-181868).
    private static final int RANGE_LEFT = -0x1A;
    private static final int RANGE_WIDTH = 0x34;
    private static final int RANGE_TOP = -0x1C;
    private static final int RANGE_HEIGHT = 0x38;
    // word_86B3E: priority $200, width $10, height 8, frame 5 (sonic3k.asm:182251-182253).
    private static final int PRIORITY_BUCKET = RenderPriority.fromS3kWord(0x200);
    private static final int BUTTON_FRAME = 5;

    @RewindCapturedReference(reason = "ROM Refresh_ChildPosition and loc_867AA read and write parent3(a0)")
    private AbstractS3kFloatingEndEggCapsuleInstance parent;

    private int currentX;
    private int currentY;
    private int childDy = INITIAL_CHILD_DY;
    private boolean initialized;
    private boolean drawn;
    private boolean pressed;

    public S3kFloatingEggCapsuleButton(ObjectSpawn spawn, AbstractS3kFloatingEndEggCapsuleInstance parent) {
        super(spawn, "FloatingEggCapsuleButton");
        this.parent = parent;
        this.currentX = spawn.x() & 0xFFFF;
        this.currentY = spawn.y() & 0xFFFF;
    }

    private S3kFloatingEggCapsuleButton() {
        this(new ObjectSpawn(0, 0, Sonic3kObjectIds.EGG_CAPSULE, 0, 0, false, 0), null);
    }

    /**
     * {@code loc_86770} lives in the same ROM bank as {@code Obj_EggCapsule}
     * (docs/skdisasm/sonic3k.asm:181835), so Tails' interact latch reads
     * high word {@code $0008}.
     */
    @Override
    public int romObjectCodePointerHighWord() {
        return 0x0008;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (parent == null || parent.isDestroyed()) {
            // Child_Draw_Sprite deletes the child with its parent (sonic3k.asm:178137-178141).
            ObjectLifetimeOps.expireDynamic(this);
            return;
        }
        if (!initialized) {
            // loc_8675C installs loc_86770 and returns without drawing.
            initialized = true;
            return;
        }
        currentX = parent.getX() & 0xFFFF;
        currentY = (parent.getY() + (byte) childDy) & 0xFFFF;
        // sub_86A54 loads d4 from the refreshed x_pos, so a rider is not carried.
        checkpointAll(currentX);
        if (!pressed) {
            testPlayerRange(vIntRunCount, player);
        }
        drawn = true;
    }

    /**
     * {@code Check_PlayerInRange} returns Player_1 in the low word and Player_2
     * in the high word (sonic3k.asm:180085-180118). Player_1 must also be
     * rising and rolling or Tails; otherwise a rising Player_2 in range presses
     * (sonic3k.asm:181838-181856). When only Player_1 is in range, the swapped
     * zero word reads ROM word {@code $00001A} ({@code $0200}, positive), so no
     * press follows.
     */
    private void testPlayerRange(int vIntRunCount, PlayableEntity updatePlayer) {
        ObjectPlayerQuery query = new ObjectPlayerQuery(() -> updatePlayer, services().playerQuery()::sidekicks);
        AbstractPlayableSprite p1 = query.mainPlayerOrNull() instanceof AbstractPlayableSprite s ? s : null;
        AbstractPlayableSprite p2 = query.nativeP2OrNull() instanceof AbstractPlayableSprite s ? s : null;
        if (inRange(p1) && p1.getYSpeed() < 0
                && (p1.getAnimationId() == Sonic3kAnimationIds.ROLL.id() || isTails(p1))) {
            press(true, vIntRunCount);
        } else if (inRange(p2) && p2.getYSpeed() < 0) {
            press(false, vIntRunCount);
        }
    }

    private boolean inRange(AbstractPlayableSprite player) {
        if (player == null) {
            return false;
        }
        int left = (currentX + RANGE_LEFT) & 0xFFFF;
        int right = (left + RANGE_WIDTH) & 0xFFFF;
        int top = (currentY + RANGE_TOP) & 0xFFFF;
        int bottom = (top + RANGE_HEIGHT) & 0xFFFF;
        int x = player.getCentreX() & 0xFFFF;
        int y = player.getCentreY() & 0xFFFF;
        return x >= left && x < right && y >= top && y < bottom;
    }

    private static boolean isTails(AbstractPlayableSprite player) {
        // cmpi.b #1,character_id(a1)
        return player.getCode().toLowerCase(Locale.ROOT).contains("tails");
    }

    private void press(boolean nativeP1, int vIntRunCount) {
        // loc_867AA: subq.b #8,child_dy then bset #1,$38(parent). This
        // entry has already refreshed and drawn from the old child_dy.
        if (!com.openggf.level.AuthoredRules.tryGoal(tryServices())) return;
        pressed = true;
        childDy = (byte) (childDy - PRESS_CHILD_DY_STEP);
        parent.signalButtonPressed(nativeP1, vIntRunCount);
    }

    boolean isPressed() {
        return pressed;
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
    public SolidObjectParams getSolidParams() {
        return SOLID_PARAMS;
    }

    @Override
    public SolidExecutionMode solidExecutionMode() {
        return SolidExecutionMode.MANUAL_CHECKPOINT;
    }

    @Override
    public boolean skipsCpuSidekickWhenRenderFlagOffScreen() {
        // sub_86A54 tail-calls SolidObjectFull, which skips Player_2 while its
        // render_flags bit 7 is clear (sonic3k.asm:41045-41054).
        return true;
    }

    @Override
    public boolean isPersistent() {
        return true;
    }

    @Override public int getOnScreenHalfWidth() { return 0x10; }
    @Override public int getOnScreenHalfHeight() { return 8; }
    @Override public int getPriorityBucket() { return PRIORITY_BUCKET; }
    // CreateChild1_Normal copies ObjDat_EggCapsule's high-priority art_tile.
    @Override public boolean isHighPriority() { return true; }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (!drawn || isDestroyed()) {
            return;
        }
        var renderer = getRenderer(Sonic3kObjectArtKeys.EGG_CAPSULE);
        if (renderer != null && renderer.isReady()) {
            // loc_867AA moves the button; it never changes mapping_frame.
            renderer.drawFrameIndex(BUTTON_FRAME, currentX, currentY, false, true);
        }
    }
}
