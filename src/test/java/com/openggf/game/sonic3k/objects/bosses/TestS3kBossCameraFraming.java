package com.openggf.game.sonic3k.objects.bosses;

import com.openggf.camera.Camera;
import com.openggf.camera.CameraBoundaryPresentation;
import com.openggf.camera.NativeViewportFraming;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.TestEnvironment;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Exercise both directions of loc_85D06 (sonic3k.asm:180609-180638). */
class TestS3kBossCameraFraming {
    @Test
    void slidingPictureRetainsItsNativePositionAcrossRewindAndRelease(@TempDir Path temp) {
        TestEnvironment.resetAll();
        var config = SonicConfigurationService.createStandalone(temp);
        config.setSessionOverride(SonicConfiguration.SCREEN_WIDTH_PIXELS, 426);
        config.setSessionOverride(SonicConfiguration.WIDESCREEN_DRAW_MODE, "EDGE");
        var camera = new Camera(config);
        var player = mock(AbstractPlayableSprite.class);
        camera.setFocusedSprite(player);
        camera.setMaxX((short) 0x2000);
        camera.setMaxY((short) 0x400);
        camera.setY((short) 0x100);
        camera.setX((short) (0x1070 - 53));
        var gate = new S3kSharedBossCameraGate();
        var room = new S3kSharedBossCameraGate.LockBounds(0x100, 0x300, 0x1000, 0x1050);
        gate.beginArena(camera, room, 0);
        assertFalse(gate.updateArena(camera, null));
        assertEquals(0x1070, camera.getMaxX(), "the approaching right wall follows the native camera");
        when(player.getCentreX()).thenReturn((short) 0x1000);
        when(player.getCentreY()).thenReturn((short) 0x280);
        for (int i = 0; i < 10 && !gate.isComplete(); i++) {
            camera.updatePosition();
            gate.updateArena(camera, null);
        }
        assertTrue(gate.isComplete());
        assertEquals(0x1000, camera.getMinX());
        assertEquals(0x1050, camera.getMaxX());
        for (int i = 0; i < 32; i++) camera.updatePosition();
        assertEquals(0x1000 - 13, camera.getX(), "13 + 400 + 13");
        assertEquals(0x1000, NativeViewportFraming.nativeX(camera));
        assertTrue(camera.getY() > 0x100, "horizontal fitting leaves Y free");

        var snapshot = camera.capture();
        Runnable restoreProjection = restorePoint(CameraBoundaryPresentation.rewindAdapter(camera));
        when(player.getCentreX()).thenReturn((short) 0x1170);
        for (int i = 0; i < 8; i++) {
            int before = NativeViewportFraming.nativeX(camera);
            int preview = camera.previewNextX();
            assertEquals(before, NativeViewportFraming.nativeX(camera), "a preview consumes no travel");
            camera.updatePosition();
            assertEquals(preview, camera.getX());
            assertEquals(0x1000 - 13, camera.getX());
        }
        assertEquals(0x1050, NativeViewportFraming.nativeX(camera), "the script sees the far edge");
        camera.restore(snapshot);
        restoreProjection.run();
        assertEquals(0x1000, NativeViewportFraming.nativeX(camera), "rewind restores the near edge");

        camera.setMaxX((short) 0x2000);
        for (int i = 0; i < 20; i++) {
            int before = camera.getX();
            camera.updatePosition();
            assertTrue(Math.abs(camera.getX() - before) <= camera.getFastScrollCap());
        }
        assertEquals(0x1170 - 213, camera.getX(), "walking through the open exit resumes ordinary follow");
    }

    private static <T> Runnable restorePoint(RewindSnapshottable<T> owner) {
        T value = owner.capture();
        return () -> owner.restore(value);
    }
}
