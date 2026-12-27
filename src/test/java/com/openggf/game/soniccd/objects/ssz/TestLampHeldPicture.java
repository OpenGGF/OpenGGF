package com.openggf.game.soniccd.objects.ssz;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameServices;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.render.SpritePresentationRenderer;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The Act 3 street lamp is background-speed scenery: a held wide picture holds it too. */
class TestLampHeldPicture {
    @Test
    void lampHoldsStillWithAHeldWidePictureAndKeepsItsNativePosition() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(CdStagePayload.R73C),
                    SonicCdZoneRegistry.actIndex(CdStagePayload.R73C));
            var config = mock(SonicConfigurationService.class);
            when(config.getShort(SonicConfiguration.SCREEN_WIDTH_PIXELS)).thenReturn((short) 400);
            when(config.getShort(SonicConfiguration.SCREEN_HEIGHT_PIXELS)).thenReturn((short) 224);
            when(config.getString(SonicConfiguration.WIDESCREEN_DRAW_MODE)).thenReturn("NATIVE");
            var camera = new Camera(config);
            camera.setMinX((short) 0);
            camera.setMaxX((short) 0x4000);
            var lamp = new ObjLamp(new ObjectSpawn(0, 0, 0x36, 0, 0, false, 0));
            var services = new TestObjectServices().withCamera(camera)
                    .withLevelManager(GameServices.level()).withGameModule(GameServices.module());
            lamp.setServices(services);
            lamp.update(0, null);

            // The object manager runs children itself, so build the pole and link it as the head's spawn does.
            var pole = new ObjLamp(new ObjectSpawn(0, 0, 0x36, 1, 0, false, 0));
            pole.setServices(services);
            pole.update(0, null);
            var partner = ObjLamp.class.getDeclaredField("partner");
            partner.setAccessible(true);
            partner.set(pole, lamp);

            for (ObjLamp part : new ObjLamp[] {lamp, pole}) {
                String name = part == lamp ? "head" : "pole";
                move(camera, 0, lamp, pole);
                int nativeStart = part.getX();
                float held = left(part);
                move(camera, 40, lamp, pole);
                assertNotEquals(nativeStart, part.getX(), name + ": the native column still follows the native camera");
                assertEquals(held, left(part), name + ": the 400-pixel picture has not moved yet");

                float offset = left(part) - part.getX();
                // 40 and 41 share a lamp column; 80 is well past it, so a lamp that stayed held would show.
                move(camera, 80, lamp, pole);
                assertNotEquals(held, left(part), name + ": a moving picture releases the lamp");
                assertEquals(offset, left(part) - part.getX(), name + ": once centred, it draws at its native column");
            }
        }
    }

    private static void move(Camera camera, int x, ObjLamp head, ObjLamp pole) {
        camera.setX((short) x);
        head.update(1, null);
        pole.update(1, null);
    }

    private static float left(ObjLamp lamp) {
        var frame = SpritePresentationRenderer.prepare(GameServices.graphics(), 0, 0,
                () -> lamp.appendRenderCommands(new ArrayList<>()));
        return (float) frame.tiles().stream().mapToDouble(tile -> tile.x()).min().orElseThrow();
    }
}
