package com.openggf.game.sonic3k.events;

import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.runtime.S3kRuntimeStates;
import com.openggf.game.sonic3k.runtime.SszZoneRuntimeState;
import com.openggf.sprites.NativePositionOps;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Verifies {@link Sonic3kSSZEvents} guards against negative camera/player X
 * wrapping into {@code FINAL_ARENA_CAMERA_X} even outside an active runway approach.
 */
@RequiresRom(SonicGame.SONIC_3K)
class TestSonic3kSszNegativeCameraWrap {

    @Test
    void negativeCameraXOutsideRunwayApproachDoesNotWrapIntoFinalArena() {
        HeadlessTestFixture.builder().withZoneAndAct(10, 0).withSkippedZoneIntro().build();
        var camera = GameServices.camera();
        var player = camera.getFocusedSprite();
        assertNotNull(player);
        SszZoneRuntimeState state = S3kRuntimeStates.currentSsz(GameServices.zoneRuntimeRegistry()).orElseThrow();
        Sonic3kSSZEvents events = new Sonic3kSSZEvents();

        camera.setMinX((short) -160);
        camera.setMaxX((short) 0x19A0);
        camera.setX((short) -120);
        camera.setY((short) 0x560);
        NativePositionOps.writeXPosResetSubpixel(player, -40);
        NativePositionOps.writeYPosResetSubpixel(player, 0x600);

        events.dynamicResize(state);

        assertEquals(0, state.eventsBgByte(Sonic3kSSZEvents.EV_FINAL_ARENA),
                "negative camera X must not wrap to 0xFFxx and spuriously trigger EV_FINAL_ARENA");
        assertNotEquals(Sonic3kSSZEvents.FINAL_ARENA_CAMERA_X, camera.getMinX(),
                "negative camera X must not snap minX to FINAL_ARENA_CAMERA_X");
    }
}
