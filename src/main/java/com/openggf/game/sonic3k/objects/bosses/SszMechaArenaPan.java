package com.openggf.game.sonic3k.objects.bosses;

import com.openggf.camera.NativeViewportFraming;
import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.runtime.SszArenaCamera;
import com.openggf.game.sonic3k.runtime.SszZoneRuntimeState;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import java.util.List;

/** loc_7C9E8: lock the camera, then pan six pixels per pass to Mecha's new arena. */
public final class SszMechaArenaPan extends AbstractObjectInstance implements SpawnRewindRecreatable {
    private boolean initialized;
    private int nativeX;

    public SszMechaArenaPan(ObjectSpawn spawn) { super(spawn, "SSZMechaArenaPan"); }

    @Override public void update(int vIntRunCount, PlayableEntity player) {
        var camera = services().camera();
        if (!initialized) {
            initialized = true;
            nativeX = SszArenaCamera.nativeX(camera, (SszZoneRuntimeState) services().zoneRuntimeState());
            camera.setScrollLocked(true);
            return; // loc_7C9E8 does not fall through to loc_7C9F6.
        }
        // sub_7D150 stops native P1, independent of the updating object's player argument.
        if (services().playerQuery().mainPlayerOrNull() instanceof AbstractPlayableSprite p1) {
            p1.setXSpeed((short) 0);
            p1.setYSpeed((short) 0);
            p1.setGSpeed((short) 0);
        }
        int next = (nativeX + 6) & 0xFFFF;
        int limit = camera.getMaxX() & 0xFFFF;
        if (next < limit) {
            nativeX = next;
            publishCamera();
            return;
        }
        nativeX = limit;
        publishCamera();
        // The transformation owns release later at loc_7BBE0. Do not unfreeze here,
        // and do not clear H_scroll_frame_offset before that native release point.
        ObjectLifetimeOps.deleteNoRespawn(this);
    }

    private void publishCamera() {
        var camera = services().camera();
        // loc_7C9F6 (sonic3k.asm:166223-166242). Keep all six pixels of
        // native travel even when the new room already fills a wide view.
        if (((SszZoneRuntimeState) services().zoneRuntimeState()).centerNativeArenaCamera()) {
            NativeViewportFraming.panArena(camera, nativeX);
        } else {
            camera.setX((short) nativeX);
        }
    }

    @Override public boolean isPersistent() { return true; }
    @Override public void appendRenderCommands(List<GLCommand> commands) { }
}
