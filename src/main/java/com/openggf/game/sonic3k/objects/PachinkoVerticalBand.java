package com.openggf.game.sonic3k.objects;

import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectServices;

/** Shared lifetime check for Pachinko's vertically streamed objects. */
final class PachinkoVerticalBand {
    private PachinkoVerticalBand() {
    }

    static boolean retireOutsideBand(AbstractObjectInstance object, ObjectServices services) {
        var camera = services != null ? services.camera() : null;
        if (camera == null) {
            return false;
        }
        // loc_49B4E (sonic3k.asm:96352-96371) subtracts the trailing camera
        // chunk from the object's Y chunk and deletes on unsigned distance > $200.
        int cameraBack = (camera.getY() - 0x80) & 0xFF80;
        int distance = ((object.getY() & 0xFF80) - cameraBack) & 0xFFFF;
        if (distance > 0x200) {
            ObjectLifetimeOps.destroyRespawnableOffscreen(object);
            return true;
        }
        return false;
    }
}
