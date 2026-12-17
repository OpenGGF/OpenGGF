package com.openggf.game.sonic3k.objects;

import com.openggf.camera.NativeViewportFraming;
import com.openggf.game.sonic3k.objects.bosses.S3kBossFlickerMove;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectSpawn;

/** The drill tip, its sparks and the three fragments all end in Obj_FlickerMove. */
abstract class MgzEndBossLoosePart extends AbstractObjectInstance {
    protected int x;
    protected int y;
    protected boolean pendingDelete;
    protected boolean visibleThisFrame = true;
    private boolean detached;
    private int xFixed;
    private int yFixed;
    private int xVelocity;
    private int yVelocity;
    private int flickerPass;

    MgzEndBossLoosePart(ObjectSpawn spawn, String name) {
        super(spawn, name);
        x = spawn.x();
        y = spawn.y();
    }

    final boolean isDetached() {
        return detached;
    }

    /** loc_849D8 (sonic3k.asm:178212-178217) draws the tip and sparks on release. */
    final void startFlight(int vx, int vy, boolean drawNow) {
        detached = true;
        pendingDelete = false;
        visibleThisFrame = drawNow;
        xFixed = x << 8;
        yFixed = y << 8;
        xVelocity = vx;
        yVelocity = vy;
    }

    /** Returns true once the object no longer has an attached update to run. */
    final boolean updateIfReleased() {
        if (pendingDelete) {
            // Go_Delete_Sprite_3 (sonic3k.asm:179245-179249) waits until this dispatch.
            ObjectLifetimeOps.expireDynamic(this);
            return true;
        }
        if (!detached) return false;
        // Obj_FlickerMove (sonic3k.asm:179086-179100) moves first and tests the
        // old flicker bit. MoveSprite (sonic3k.asm:36072-36082) adds gravity.
        xFixed += xVelocity;
        yFixed += yVelocity;
        yVelocity = (short) (yVelocity + 0x38);
        x = xFixed >> 8;
        y = yFixed >> 8;
        updateDynamicSpawn(x, y);
        var camera = services().camera();
        pendingDelete = camera != null && S3kBossFlickerMove.isOutsideNativeBounds(
                x, y, NativeViewportFraming.nativeX(camera), camera.getY());
        visibleThisFrame = !pendingDelete && (++flickerPass & 1) == 0;
        return true;
    }

    @Override public final int getX() { return x; }
    @Override public final int getY() { return y; }
}
