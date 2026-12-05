package com.openggf.game.sonic2.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic2.Sonic2LevelEventManager;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.SpawnRewindRecreatable;

import java.util.List;

/**
 * OOZ's oil surface. Level_ChkWater (s2.asm:4965-4967) writes its id into the
 * reserved {@code Oil} slot ($FFB380, aliased with WaterSurface1). RunObjects reaches it
 * after both players and before Dynamic_Object_RAM, so it occupies that slot and runs its
 * callback there. The per-player submersion counters and the support plane stay with the
 * zone's oil state, which LevEvents_OOZ2 also writes through {@code (Oil+y_pos).w}; this
 * callback runs Obj07_Main (s2.asm:50145-50214) on that state. Obj07 never displays.
 */
public final class OilSurfaceObjectInstance extends AbstractObjectInstance implements SpawnRewindRecreatable {
    /** Absolute SST slot of {@code Oil} ($FFB380). */
    public static final int NATIVE_SLOT = 0x0E;

    public OilSurfaceObjectInstance(ObjectSpawn spawn) {
        super(spawn, "OilSurface");
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (services().levelEventProvider() instanceof Sonic2LevelEventManager events) {
            events.runOilSurfaceObject();
        }
    }

    @Override
    public boolean usesCustomOutOfRangeCheck() {
        return true;
    }

    @Override
    public boolean isCustomOutOfRange(int cameraX) {
        return false;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        // Obj07 has no mappings and never calls DisplaySprite.
    }
}
