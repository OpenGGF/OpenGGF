package com.openggf.game.sonic1;

import com.openggf.game.GameModule;
import com.openggf.game.GameServices;
import com.openggf.game.ObjectArtOverlayProvider;
import com.openggf.level.objects.InvincibilityStarsObjectInstance;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.objects.StubObjectServices;
import com.openggf.level.render.SpriteFrameCaptureInternalAccess;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static com.openggf.game.sonic1.constants.Sonic1Constants.*;
import static com.openggf.level.objects.ObjectArtKeys.*;
import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_1)
class TestSonic1ObjectArtZones {
    @Test
    void nativeAndAuthoredStagesKeepStandaloneArtAcrossZoneChanges() throws Exception {
        HeadlessTestFixture.builder().withZoneAndAct(0, 0).build();
        var art = new Sonic1ObjectArtProvider();

        for (int zone : new int[] {-1, ZONE_GHZ, ZONE_SLZ, ZONE_MZ, ZONE_SYZ, ZONE_LZ, ZONE_SBZ, -1}) {
            art.loadArtForZone(zone);
            var stars = art.getSheet(INVINCIBILITY_STARS);
            assertTrue(stars.getFrame(0).pieces().isEmpty(), "the invincibility trail blinks off");
            assertFalse(stars.getFrame(4).pieces().isEmpty(), "the first star keeps its ROM index");
            requireSheets(art, SCENERY, BRIDGE, ROCK, GHZ_EDGE_WALL, BREAKABLE_WALL);
            requireSheets(art, CRABMEAT, BUZZ_BOMBER, CHOPPER, MOTOBUG, NEWTRON, CATERKILLER, BATBRAIN, YADRIN, ROLLER);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {4, 8})
    void starReplacementUsesTheMatchingPictureLayout(int count) throws Exception {
        var sonic = HeadlessTestFixture.builder().withZoneAndAct(0, 0).build().sprite();
        var art = GameServices.module().getObjectArtProvider();
        var sheet = art.getSheet(INVINCIBILITY_STARS);
        var replacement = new ObjectSpriteSheet(sheet.getPatterns(),
                IntStream.range(8 - count, 8).mapToObj(sheet::getFrame).toList(), 0, 1);
        var renderer = new ObjectRenderManager(new ObjectArtOverlayProvider(art, Map.of(INVINCIBILITY_STARS, replacement)));
        var services = new StubObjectServices() {
            @Override public ObjectRenderManager renderManager() { return renderer; }
            @Override public GameModule gameModule() { return GameServices.module(); }
        };
        var stars = ObjectConstructionContext.construct(services, () -> new InvincibilityStarsObjectInstance(sonic));
        stars.setServices(services);
        stars.update(0, sonic);
        for (int tick = 0; tick < 24; tick++) {
            stars.update(tick + 1, sonic);
            var calls = SpriteFrameCaptureInternalAccess.capture(() -> stars.appendRenderCommands(List.of())).calls();
            assertEquals(count - 4 + tick / 6, ((SpriteFrameCaptureInternalAccess.FrameCall) calls.getFirst()).frameIndex());
            if (count == 4 && tick % 6 == 2) assertEquals(1, calls.size(), "three gaps must stay empty");
        }
    }

    private static void requireSheets(Sonic1ObjectArtProvider art, String... keys) {
        for (String key : keys) {
            assertNotNull(art.getSheet(key), key);
            assertTrue(art.getSheet(key).getPatterns().length > 0, key);
            assertNotNull(art.getRenderer(key), key);
        }
    }
}
