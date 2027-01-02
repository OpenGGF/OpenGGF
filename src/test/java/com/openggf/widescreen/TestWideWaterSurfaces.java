package com.openggf.widescreen;

import com.openggf.camera.CameraPresentationAccess;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.WidescreenAspect;
import com.openggf.game.GameId;
import com.openggf.game.GameServices;
import com.openggf.game.render.SpecialRenderEffectContext;
import com.openggf.game.render.SpecialRenderEffectStage;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.game.soniccd.objects.ttz.ObjWaterSurface;
import com.openggf.level.render.SpriteFrameCaptureInternalAccess;
import com.openggf.level.render.SpriteFrameCaptureInternalAccess.FrameCall;
import com.openggf.tests.RomTestUtils;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@Isolated
class TestWideWaterSurfaces {
    @RegisterExtension static final CdTestDisc DISC = new CdTestDisc();

    @ParameterizedTest
    @CsvSource({"S1,3,0", "S2,1,1", "S3K,1,0", "SCD,2,0"})
    void alternatingDrawsCoverThePictureAndKeepNativePositions(GameId game, int zone, int act) throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            if (game == GameId.SCD) {
                session.boot(DISC.borrow(), new SonicCdGameModule(), zone, act, settings);
            } else {
                var rom = switch (game) {
                    case S1 -> RomTestUtils.ensureSonic1RomAvailable();
                    case S2 -> RomTestUtils.ensureSonic2RomAvailable();
                    case S3K -> RomTestUtils.ensureSonic3kRomAvailable();
                    default -> throw new AssertionError(game);
                };
                assumeTrue(rom != null);
                session.boot(rom.toPath(), zone, act, settings);
            }
            var level = GameServices.level();
            var camera = GameServices.camera();
            int aligned = 0x400;
            camera.setX((short) (aligned + 13)); // Between 32-pixel boundaries.
            camera.setY((short) (GameServices.water().getVisualWaterLevelY(
                    level.getFeatureZoneId(), level.getFeatureActId()) - 100));
            var nativeOrigins = switch (game) {
                case SCD -> List.of(13 + 64, 13 + 256);
                case S2 -> IntStream.range(0, 13).map(i -> -16 + 32 * i).boxed().toList();
                default -> List.of(96, 128, 288, 320);
            };
            var config = GameServices.configuration();
            config.setSessionOverride(SonicConfiguration.WIDESCREEN_DRAW_MODE, "NATIVE");
            for (var aspect : List.of(WidescreenAspect.NATIVE_4_3, WidescreenAspect.SUPER_32_9)) {
                config.setSessionOverride(SonicConfiguration.DISPLAY_ASPECT, aspect.name());
                config.resolveDisplayAspect();
                camera.refreshViewportDimensions(config);
                int width = aspect.pixelWidth();
                int left = CameraPresentationAccess.leftWithShake(camera);
                int[] hits = new int[width];
                List<Integer> origins = new ArrayList<>();
                for (int parity = 0; parity < 2; parity++) {
                    int frame = parity;
                    var calls = SpriteFrameCaptureInternalAccess.capture(() -> draw(game, frame)).calls();
                    assertFalse(calls.isEmpty());
                    var first = assertInstanceOf(FrameCall.class, calls.getFirst());
                    for (var call : calls) {
                        var strip = assertInstanceOf(FrameCall.class, call);
                        assertEquals(first.frameIndex(), strip.frameIndex());
                        origins.add(strip.originX() - aligned);
                        for (var piece : strip.sheet().getFrame(strip.frameIndex()).pieces()) {
                            int start = strip.originX() + piece.xOffset() - left;
                            int end = Math.min(width, start + piece.widthTiles() * 8);
                            for (int x = Math.max(0, start); x < end; x++) hits[x]++;
                        }
                    }
                }
                if (width == 320) assertEquals(nativeOrigins, origins.stream().sorted().toList());
                for (int x = 0; x < width; x++) assertEquals(1, hits[x], "surface column " + x + " of " + width);
            }
        }
    }

    private static void draw(GameId game, int frame) {
        var level = GameServices.level();
        switch (game) {
            case SCD -> {
                var surface = level.getObjectManager().activeObjectsOfType(ObjWaterSurface.class).getFirst();
                surface.update(frame, null);
                surface.appendRenderCommands(new ArrayList<>());
            }
            case S2 -> GameServices.specialRenderEffectRegistry().dispatch(SpecialRenderEffectStage.AFTER_SPRITES,
                    new SpecialRenderEffectContext(GameServices.camera(), frame, level, GameServices.graphics()));
            default -> level.getZoneFeatureProvider().render(GameServices.camera(), frame);
        }
    }
}
