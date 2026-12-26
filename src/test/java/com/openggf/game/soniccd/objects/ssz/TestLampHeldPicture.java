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
            lamp.setServices(new TestObjectServices().withCamera(camera)
                    .withLevelManager(GameServices.level()).withGameModule(GameServices.module()));
            lamp.update(0, null);

            camera.setX((short) 0);
            lamp.update(1, null);
            int nativeStart = lamp.getX();
            float held = left(lamp);
            camera.setX((short) 40);
            lamp.update(2, null);
            assertNotEquals(nativeStart, lamp.getX(), "the native column still follows the native camera");
            assertEquals(held, left(lamp), "the 400-pixel picture has not moved yet");

            float offset = left(lamp) - lamp.getX();
            camera.setX((short) 41);
            lamp.update(3, null);
            float centred = left(lamp) - lamp.getX();
            assertEquals(offset, centred, "once centred, the lamp draws at its native column");
        }
    }

    private static float left(ObjLamp lamp) {
        var frame = SpritePresentationRenderer.prepare(GameServices.graphics(), 0, 0,
                () -> lamp.appendRenderCommands(new ArrayList<>()));
        return (float) frame.tiles().stream().mapToDouble(tile -> tile.x()).min().orElseThrow();
    }
}
