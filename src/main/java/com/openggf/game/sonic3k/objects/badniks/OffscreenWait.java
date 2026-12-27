package com.openggf.game.sonic3k.objects.badniks;

/**
 * Obj_WaitOffscreen (sonic3k.asm:180362-180393) queues an empty sprite.
 * Only a queued sprite can pick up the on-screen bit during the camera
 * pass. The next dispatch restores the saved routine and returns.
 */
enum OffscreenWait {
    PLACED, QUEUED, VISIBLE, RESTORED;

    OffscreenWait dispatch() {
        return this == VISIBLE ? RESTORED : QUEUED;
    }

    OffscreenWait afterDraw(boolean visible) {
        return switch (this) {
            case PLACED, RESTORED -> this;
            case QUEUED, VISIBLE -> visible ? VISIBLE : QUEUED;
        };
    }
}
