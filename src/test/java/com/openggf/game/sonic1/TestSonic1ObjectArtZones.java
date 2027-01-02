package com.openggf.game.sonic1;

import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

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

    private static void requireSheets(Sonic1ObjectArtProvider art, String... keys) {
        for (String key : keys) {
            assertNotNull(art.getSheet(key), key);
            assertTrue(art.getSheet(key).getPatterns().length > 0, key);
            assertNotNull(art.getRenderer(key), key);
        }
    }
}
