package com.openggf.game.soniccd.objects.shared;

import com.openggf.game.PlayableEntity;
import com.openggf.game.soniccd.objects.common.CdAnimator;
import com.openggf.game.soniccd.objects.common.CdObject;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.level.objects.TouchResponseProvider;

import java.util.List;

/**
 * A spark between two Hotaru fireflies ({@code HotaruObject} with secondary subtype $FE,
 * objects/r7/hotaru.asm:508-546): three of them are placed on the line between the fireflies when the
 * left one reaches its electric phase; each plays the spark animation and hurts (collision type $B4), and
 * is deleted as soon as either firefly's slot no longer holds object $23 or the first firefly leaves routine $10.
 */
public final class ObjHotaruSpark extends CdObject implements TouchResponseProvider, ObjectVisualFacing.NonDirectional,
        SpawnRewindRecreatable {
    /** move.b #$B4,obj.collide_type(a0): category $80 (hurt), size $34 (:540). */
    private static final int COLLISION = 0xB4;

    /** {@code var_2a} and {@code var_2c}: the two fireflies' slots (sub_20E0F8, :491-492). */
    private int firstSlot = -1;
    private int secondSlot = -1;
    private boolean initialised;
    private transient CdAnimator animator;
    private final CdAnimator.StageRewind rewindAnimation =
            new CdAnimator.StageRewind(() -> artProvider().image(), () -> animator, restored -> animator = restored);
    private int mapFrame;

    /** A rewind restore rebuilds the spark from its spawn; its slots and animation restore as fields. */
    ObjHotaruSpark(ObjectSpawn spawn) {
        super(spawn, "Hotaru spark");
    }

    ObjHotaruSpark(ObjectSpawn spawn, int firstSlot, int secondSlot, int tile) {
        this(spawn);
        this.firstSlot = firstSlot;
        this.secondSlot = secondSlot;
        this.tileWord = tile;
    }

    /**
     * loc_20E172 (:508-518) tests both slots for object $23 and then the routine byte of the first firefly twice
     * ({@code cmpi.b #$10,obj.routine(a1)} at :515 and :517); the shipped code never reads the second firefly's
     * routine, so the second is only required to hold object $23. A fixed build would test {@code a2} at :517.
     */
    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (!slotHoldsId(firstSlot, ObjHotaru.ID) || !slotHoldsId(secondSlot, ObjHotaru.ID)
                || hotaruRoutine(firstSlot) != 0x10) {
            setDestroyed(true);                                          // HotaruObject_1_Routine4: DeleteObject
            return;
        }
        if (!initialised) {                                              // HotaruObject_1_Routine0 (:533-541)
            if (artProvider() == null || cdLevel() == null) return;
            priority = 2;
            width = 0x0C;
            yRadius = 0x0C;
            animator = new CdAnimator(artProvider().image(),
                    SharedObjectCatalogue.offset(artProvider().image(), "hotaruSparkAnims"), 0);
            initialised = true;
        }
        animator.step();                                                 // HotaruObject_1_Routine2 (:543-546)
        mapFrame = animator.mapFrame();
    }

    /** The routine byte of the object $23 in {@code slot}: the spawner, a firefly or a spark. */
    private int hotaruRoutine(int slot) {
        var occupant = slotOccupant(slot);
        if (occupant instanceof ObjHotaruFirefly firefly) return firefly.routine();
        if (occupant instanceof ObjHotaru spawner) return spawner.routine();
        if (occupant instanceof ObjHotaruSpark spark) return spark.initialised ? 2 : 0;
        return -1;
    }

    @Override public int getCollisionFlags() { return initialised ? COLLISION : 0; }
    @Override public int getCollisionProperty() { return 0; }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (initialised) drawFrame(SharedObjectArt.HOTARU_SPARK, mapFrame, false, false);
    }
}
