package com.openggf.game.sonic3k.objects;

import com.openggf.level.objects.ObjectSpawn;

/**
 * S3K Obj $A1 — Marble Garden Act 2 end boss.
 *
 * <p>ROM: {@code Obj_MGZEndBoss} (sonic3k.asm:142785+) uses the same
 * drill vehicle, Robotnik ship, head, debris, palette and art setup as the
 * MGZ2 drilling-Robotnik mini-events, then drives the full boss arena sequence
 * from the dynamic-resize gate. This class currently shares the composite
 * vehicle implementation while the arena event owns the ROM spawn/lock path.
 */
public final class MgzEndBossInstance extends MgzDrillingRobotnikInstance {

    // loc_6C598 / loc_6C5C4 (sonic3k.asm:142993-143013) park the ship
    // at $3E80 and fly it back. This script never runs the layout-object
    // range check. A widened left edge puts that point one bucket outside
    // the usual window. Keep the vehicle and its attached parts together.
    private boolean retainParkedShip;

    @Override
    public boolean isPersistent() {
        return retainParkedShip;
    }

    public MgzEndBossInstance(ObjectSpawn spawn) {
        this(spawn, false);
    }

    /** Internal finite encounter preset; native motion and endings remain owned here. */
    public MgzEndBossInstance(ObjectSpawn spawn, boolean counterCadence) {
        super(spawn, false, counterCadence);
        // The admission decision belongs to this fight, even across a resize.
        var owner = tryServices();
        var camera = owner == null ? null : owner.camera();
        retainParkedShip = camera != null && camera.getWidth() > 320;
    }

}
