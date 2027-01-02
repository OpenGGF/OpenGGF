package com.openggf.game.soniccd.objects.shared;

import com.openggf.game.PlayableEntity;
import com.openggf.game.soniccd.objects.common.CdObject;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.List;

/**
 * Stardust Speedway's Hotaru spawner ({@code HotaruObject} with a secondary subtype that is neither $FF nor
 * $FE, objects/r7/hotaru.asm:3-143): an invisible object that, once the player is within $F0 pixels on both
 * axes, spawns two fireflies ({@link ObjHotaruFirefly}) at plus and minus an offset from the table
 * {@code word_20E33A} (row {@code subtype & $C}), and then watches them: a firefly that dies sets its bit
 * in the object's state byte; when both are gone the spawner deletes itself. Metallic Madness's Hotaru
 * (objects/r8/hotaru.asm) is another routine. The sparks between two fireflies are {@link ObjHotaruSpark}.
 *
 * <p>Not modelled: {@code object_states} (the state byte persisting across the spawner's unload); a firefly
 * killed on an earlier visit comes back after the spawner has left the range.
 */
public final class ObjHotaru extends CdObject implements ObjectVisualFacing.NonDirectional {
    /** The object ID the spawner, its fireflies and their sparks share (cmpi.b #$23, :149, 511, 513). */
    static final int ID = 0x23;

    private int routine;
    /** The state byte bits 0 and 1: the plus and minus firefly were destroyed (:70-71, 83-84, 114-125). */
    private int state;
    private int childSubtype;
    private int childTile;
    private int offsetX;
    private int offsetY;
    /**
     * {@code var_32} and {@code var_34}: the slots of the plus and minus firefly (:74, 87), -1 once cleared. Natively
     * they are slot addresses, never object pointers, so a retired firefly leaves only a number behind; the spawner
     * reads the ID byte there (:117-136) and the firefly clears its own on a range delete (loc_20E0AA, :417-425).
     */
    int plusSlot = -1;
    int minusSlot = -1;
    private boolean checkedThisFrame;

    public ObjHotaru(ObjectSpawn spawn) {
        super(spawn, "Hotaru");
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        checkedThisFrame = false;
        if (routine == 0 && !init()) return;
        switch (routine) {
            case 2 -> {                                                       // HotaruObject_2_Routine2 (:52-63)
                if (player instanceof AbstractPlayableSprite sprite && near(sprite, x, y, -0xF0, 0x1E0, -0xF0, 0x1E0)) {
                    routine = 4;
                }
                checkedThisFrame = true;                                      // jmp CheckObjectDespawn
            }
            case 4 -> spawnChildren();
            case 6 -> watchChildren();
            default -> { }
        }
    }

    /** HotaruObject_2_Routine0 (:23-50); it falls into Routine2 on the same frame. */
    private boolean init() {
        var level = cdLevel();
        var provider = artProvider();
        if (level == null || provider == null) return false;
        var payload = level.payload();
        routine = 2;
        int row = SharedObjectCatalogue.offset(artProvider().image(), "hotaruOffsets") + (getSpawn().subtype() & 0xC);
        offsetX = (short) provider.image().u16(row);
        offsetY = (short) provider.image().u16(row + 2);
        childSubtype = (getSpawn().subtype() & 1) != 0 ? 0xFF : 0;           // btst #0,obj.subtype(a0); sne d0 (:41-43)
        childTile = SharedObjectCatalogue.constant(payload, act() == 2 ? "hotaruTileAct3" : "hotaruTile");
        tileWord = childTile;
        return true;
    }

    /**
     * HotaruObject_2_Routine4 (:67-93): the plus child, then the minus child, unless their bits are set. Each is
     * {@code SpawnObjectAfter}; a failed allocation despawns the spawner ({@code bne.w loc_20E1F6}).
     */
    private void spawnChildren() {
        routine = 6;
        if ((state & 1) == 0) {
            plusSlot = spawnChild(offsetX, offsetY);
            if (plusSlot < 0) return;
        }
        if ((state & 2) == 0) {
            minusSlot = spawnChild(-offsetX, -offsetY);
        }
    }

    /** sub_20DD52 (:100-109) and the offset add (:76-80, 89-93); the child's slot, or -1 when none was free. */
    private int spawnChild(int dx, int dy) {
        var child = new ObjHotaruFirefly(new ObjectSpawn(x + dx, y + dy, getSpawn().objectId(), childSubtype, 0, false, 0),
                getSlotIndex(), childTile);
        if (!findNextObjSlot(child)) {
            com.openggf.level.objects.ObjectLifetimeOps.destroyRespawnableOffscreen(this);
            return -1;
        }
        child.ownSlot = child.getSlotIndex();
        return child.ownSlot;
    }

    /**
     * HotaruObject_2_Routine6 (:113-143): a set pointer whose slot no longer holds object $23 marks that child
     * destroyed (its bit is set and the pointer cleared); a child that left by range or rose away cleared its pointer
     * itself (loc_20E0AA, :417-425). Both bits set ({@code cmpi.b #$83,(a6)}) deletes the spawner with its loaded bit
     * kept (HotaruObject_1_Routine4, DeleteObject); no pointer left ({@code tst.l obj.var_32}) despawns it
     * (loc_20E1F6, DespawnObject), so its entry may spawn again.
     */
    private void watchChildren() {
        if ((state & 1) == 0 && plusSlot >= 0 && !slotHoldsId(plusSlot, ID)) {
            state |= 1;
            plusSlot = -1;
        }
        if ((state & 2) == 0 && minusSlot >= 0 && !slotHoldsId(minusSlot, ID)) {
            state |= 2;
            minusSlot = -1;
        }
        if (state == 3) {
            setDestroyed(true);
        } else if (plusSlot < 0 && minusSlot < 0) {
            com.openggf.level.objects.ObjectLifetimeOps.destroyRespawnableOffscreen(this);
        }
    }

    /**
     * loc_20E0AA (:417-425): the firefly in {@code slot} clears {@code var_32} when it holds that slot, otherwise
     * {@code var_34}.
     */
    void clearChildPointer(int slot) {
        if (plusSlot == slot) plusSlot = -1;
        else minusSlot = -1;
    }

    /**
     * sub_20E202 (:560-572): the player's centre inside a box, each axis by {@code sub.w d1; sub.w d2; bcc}
     * (an unsigned compare of the offset against the extent).
     */
    static boolean near(AbstractPlayableSprite player, int ox, int oy, int d1, int d2, int d3, int d4) {
        int dy = (player.getCentreY() - oy - d1) & 0xFFFF;
        if (dy >= (d2 & 0xFFFF)) return false;
        int dx = (player.getCentreX() - ox - d3) & 0xFFFF;
        return dx < (d4 & 0xFFFF);
    }

    /** The spawner is never drawn, so its on-screen bit stays clear (no DrawObject in Routine0 to Routine6). */
    @Override protected boolean renderFlagOnScreen() { return false; }

    /** CheckObjectDespawn runs only from Routine2 (:62-63). */
    @Override protected boolean despawnsByCheckObjDespawn() { return checkedThisFrame; }

    @Override public void appendRenderCommands(List<GLCommand> commands) { }

    public int routine() { return routine; }
}
