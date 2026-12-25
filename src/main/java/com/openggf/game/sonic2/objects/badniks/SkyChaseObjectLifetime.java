package com.openggf.game.sonic2.objects.badniks;

import com.openggf.game.sonic2.competition.Sonic2CompetitionObjectAccess;
import com.openggf.game.sonic2.objects.S2ObjectWindowing;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectServices;

/** The Sky Chase flyers use Obj_DeleteBehindScreen instead of MarkObjGone. */
final class SkyChaseObjectLifetime {
    private SkyChaseObjectLifetime() {}

    static void deleteBehindScreen(AbstractObjectInstance object, ObjectServices services) {
        // Obj_DeleteBehindScreen (s2.asm:73099-73109) skips the check in
        // competition. ObjectsManager_Main (s2.asm:33032-33036) provides
        // the coarse camera boundary. The word subtraction tests its sign.
        var camera = services.camera();
        if (camera == null || Sonic2CompetitionObjectAccess.session(services) != null) {
            return;
        }
        int cameraCoarse = S2ObjectWindowing.unloadCoarse(camera.getX());
        if ((short) ((object.getX() & 0xFF80) - cameraCoarse) < 0) {
            ObjectLifetimeOps.deleteNoRespawn(object);
        }
    }
}
