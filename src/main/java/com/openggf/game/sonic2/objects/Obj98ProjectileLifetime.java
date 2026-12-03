package com.openggf.game.sonic2.objects;

import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectDrawInternalAccess;
import com.openggf.level.objects.ObjectLifetimeOps;

/** Shared visibility lifetime for the native Obj98 projectile routines. */
public final class Obj98ProjectileLifetime {
    private Obj98ProjectileLifetime() {
    }

    public static void initializeVisibility(AbstractObjectInstance projectile) {
        // Obj98_Init (s2.asm:74790-74791) loads the set render bit in subObjData.
        ObjectDrawInternalAccess.seedObjectRenderVisibility(projectile);
    }

    public static boolean survivesObjectPass(AbstractObjectInstance projectile) {
        // Obj98_Main (s2.asm:74794-74799) deletes before dispatching movement.
        if (projectile.isWithinSolidContactBounds()) {
            return true;
        }
        ObjectLifetimeOps.deleteNoRespawn(projectile);
        return false;
    }
}
