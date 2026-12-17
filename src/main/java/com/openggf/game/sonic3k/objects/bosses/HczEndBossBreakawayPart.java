package com.openggf.game.sonic3k.objects.bosses;

import com.openggf.camera.NativeViewportFraming;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.boss.AbstractBossChild;

/** The housing and fan keep their slots as debris when the body starts to fall. */
abstract class HczEndBossBreakawayPart extends AbstractBossChild {
    private int xFixed;
    private int yFixed;
    private int xVelocity;
    private int yVelocity;
    private int flickerPass;
    private boolean detached;
    private boolean pendingDelete;

    HczEndBossBreakawayPart(HczEndBossInstance boss, String name, int priority) {
        super(boss, name, priority, 0);
    }

    /** loc_849D8 (sonic3k.asm:178212-178217) draws before the first move. */
    final void detach(int velocityX) {
        collisionFlags = 0;
        detached = true;
        xFixed = currentX << 8;
        yFixed = currentY << 8;
        xVelocity = velocityX;
        yVelocity = -0x200;
    }

    /** Obj_FlickerMove (sonic3k.asm:179086-179101) takes over the existing slot. */
    final boolean updateIfDetached() {
        if (!detached) return false;
        if (pendingDelete) {
            ObjectLifetimeOps.expireDynamic(this);
            return true;
        }
        xFixed = S3kBossFlickerMove.integrate(xFixed, xVelocity);
        yFixed = S3kBossFlickerMove.integrate(yFixed, yVelocity);
        yVelocity += 0x38;
        currentX = xFixed >> 8;
        currentY = yFixed >> 8;
        updateDynamicSpawn();
        var camera = services().camera();
        if (camera != null && S3kBossFlickerMove.isOutsideNativeBounds(
                currentX, currentY, NativeViewportFraming.nativeX(camera), camera.getY())) {
            pendingDelete = true;
        }
        flickerPass++;
        return true;
    }

    final boolean visibleThisPass() {
        return !pendingDelete && !isDestroyed() && S3kBossFlickerMove.isVisible(flickerPass);
    }
}
