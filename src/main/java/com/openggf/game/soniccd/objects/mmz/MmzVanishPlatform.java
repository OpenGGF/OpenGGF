package com.openggf.game.soniccd.objects.mmz;

import com.openggf.game.PlayableEntity;
import com.openggf.game.soniccd.objects.common.CdAnimator;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.ReevaluatingSolidObject;
import com.openggf.level.objects.SpawnRewindRecreatable;

import java.util.List;

/**
 * Vanish platform, object $2C in every Metallic Madness index ({@code VanishPlatformObject}, objects/r8/vanish_platform.asm:3-188):
 * a $10 box that waits, animates in, stands solid for 120 frames (top only), vanishes and returns, forever. The placed
 * object (subtype 0-2) also spawns the platforms its data set lists (off_20D7F2, :168-188), each a copy with subtype
 * $FF that deletes itself when its parent is gone or has moved. Only the placed object runs CheckObjectDespawn2,
 * against its initial X (on-screen objects stay, object_spawn.asm:316-329). The parent link is the ROM's slot word, so
 * a destructive rewind rebuilds each child from its spawn and captured scalars without an object reference.
 */
@com.openggf.level.objects.CameraRelativeDraw(com.openggf.level.objects.CameraRelativeDraw.Use.CULL_ONLY)
public final class MmzVanishPlatform extends MmzObject
        implements ReevaluatingSolidObject, ObjectVisualFacing.NonDirectional, SpawnRewindRecreatable {
    /**
     * off_20D7F2 (:168-188): per subtype the first delay, then the children as (delay, dx, dy).
     */
    private static final int[][][] DATA = {
            {{0x3C}},
            {{0x3C}, {0x3C, 0x20, 0x00}},
            {{0x5A}, {0xB4, 0x20, 0x10}, {0x10E, 0x40, 0x20}},
    };

    /**
     * oVar2C of a child: the placed object's slot, whose ID byte and origin the child tests each turn. Captured as a
     * scalar so a rebuilt child keeps testing the same slot, as the ROM's word does.
     */
    private int parentSlot = -1;
    private int parentX;                         // oVar2E: the placed object's X
    private int parentY;                         // oVar30: the placed object's Y
    private int routine;
    private int delay;                           // oVar2A
    private int mapFrame;
    private boolean standing;                    // oVar3F
    /** AnimateObject's cursor (anim_id, previous anim, script frame, timer); the rewind keeps it through StageRewind. */
    private transient CdAnimator animator;
    private final CdAnimator.StageRewind rewindAnimation =
            new CdAnimator.StageRewind(() -> artProvider().image(), () -> animator, restored -> animator = restored);

    /**
     * The placed object, or a rewind shell of either kind. A child spawn (subtype $FF) gets the state loc_20D5D4 gives
     * it; the rewind capture then restores its timer, routine, animation and oVar2C/oVar2E/oVar30.
     */
    public MmzVanishPlatform(ObjectSpawn spawn) {
        super(spawn, "VanishPlatform");
        this.parentX = spawn.x();
        this.parentY = spawn.y();
        if (isChild()) setup();
    }

    /** loc_20D5D4 (:64-76): a child of {@code parent} with the listed delay and the parent's origin and slot. */
    private MmzVanishPlatform(ObjectSpawn spawn, MmzVanishPlatform parent, int delay) {
        this(spawn);
        this.parentSlot = parent.getSlotIndex();   // move.w a0,obj.var_2c(a1)
        this.delay = delay;                        // move.w (a5)+,obj.var_2a(a1)
        this.parentX = parent.parentX;             // sub_20D606: obj.x(a0) -> var_2e(a6)
        this.parentY = parent.parentY;             // sub_20D606: obj.y(a0) -> var_30(a6)
    }

    /** {@code tst.b obj.subtype(a0); bpl.s} (:4-5, :22-23): children carry subtype $FF. */
    private boolean isChild() {
        return (spawn.subtype() & 0x80) != 0;
    }

    /** sub_20D606 (objects/r8/vanish_platform.asm:84-99). */
    private void setup() {
        priority = 3;
        width = 0x10;
        yRadius = 0x10;
        tileWord = MmzObjectArt.VANISH_PLATFORM_TILE;
        mapFrame = 6;
        routine = 2;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (isChild() && !(slotHoldsId(parentSlot, spawn.objectId()) && slotOccupant(parentSlot) instanceof MmzVanishPlatform live
                && live.parentX == parentX && live.parentY == parentY)) {
            // The child compares its oVar2E/oVar30 with the slot occupant's own oVar2E/oVar30, not its position.
            setDestroyed(true);                   // loc_20D6C2: DeleteObject (VanishPlatformObject :3-15; loc_20D6C2 :155-158)
            return;
        }
        switch (routine) {
            case 0 -> routine0();
            case 2 -> {
                if (--delay == 0) routine += 2;   // VanishPlatformObject_0_Routine2 (:100-104)
            }
            case 4 -> {                           // Routine4: VanishPlatformObject_0_Routine4 (:110-117): AnimateObject until frame 0
                animate();
                if (mapFrame == 0) {
                    delay = 120;
                    routine += 2;
                }
            }
            case 6 -> routine6(player);
            case 8 -> {                           // VanishPlatformObject_0_Routine8 (:142-154)
                animate();
                if (mapFrame == 0) {
                    delay = 120;
                    routine -= 2;
                }
            }
            default -> { }
        }
    }

    /** VanishPlatformObject_0_Routine0 (objects/r8/vanish_platform.asm:43-83): set up the placed object and spawn the listed platforms. */
    private void routine0() {
        int[][] data = DATA[Math.min(spawn.subtype() & 0x7F, DATA.length - 1)];
        delay = data[0][0];
        setup();
        var objects = services().objectManager();
        for (int i = 1; i < data.length; i++) {
            int[] child = data[i];
            ObjectSpawn childSpawn = new ObjectSpawn(x + child[1], y + child[2], spawn.objectId(), 0xFF,
                    spawn.renderFlags(), false, 0);
            if (objects == null) break;
            var part = new MmzVanishPlatform(childSpawn, this, child[0]);
            objects.addDynamicObject(part);
            if (part.getSlotIndex() < 0) {
                setDestroyed(true);              // loc_20D5C6 deletes the parent on a failed SpawnObject.
                return;
            }
        }
    }

    /** VanishPlatformObject_0_Routine6 (objects/r8/vanish_platform.asm:123-141): TopSolidObject, then the stand time. */
    private void routine6(PlayableEntity player) {
        standing = solidObject(Entry.TOP);        // sne.b oVar3F
        if (--delay == 0) {
            if (animator == null) animator = mmzAnimator("vanishPlatformAnimations", 1);
            if (animator != null) {
                animator.anim = 1;                // move.w #$1FF,oAnim: anim 1, previous anim $FF
                animator.restart();
            }
            routine += 2;
            if (standing && player != null) {     // jmp GetOffObject
                ObjectManagerInternalAccess.releaseFromReevaluatingSolid(services().objectManager(), player, this);
            }
        }
    }

    private void animate() {
        if (animator == null) animator = mmzAnimator("vanishPlatformAnimations", 0);
        if (animator == null) return;
        animator.step();
        mapFrame = animator.mapFrame();
    }

    @Override protected boolean despawnsByCheckObjDespawn() { return !isChild(); }
    @Override protected int despawnX() { return parentX; }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (routine == 0) return;
        drawSheet(MmzObjectArt.VANISH_PLATFORM, mapFrame, hFlip(), vFlip());
    }
}
