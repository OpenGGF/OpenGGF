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
    void stockZoneTransitionsKeepTheirSceneryAndAuthoredStagesKeepTheFullEnemyRoster() throws Exception {
        HeadlessTestFixture.builder().withZoneAndAct(0, 0).build();
        var art = new Sonic1ObjectArtProvider();

        art.loadArtForZone(ZONE_GHZ);
        requireSheets(art, BRIDGE, ROCK, GHZ_EDGE_WALL, BREAKABLE_WALL, CHOPPER, MOTOBUG, NEWTRON, BUZZ_BOMBER);
        assertNull(art.getSheet(SCENERY));
        assertNull(art.getSheet(BATBRAIN));
        assertNull(art.getSheet(ROLLER));

        art.loadArtForZone(ZONE_SLZ);
        requireSheets(art, SCENERY, BRIDGE, BREAKABLE_WALL);
        assertNull(art.getSheet(ROCK));
        assertNull(art.getSheet(MOTOBUG));

        art.loadArtForZone(ZONE_MZ);
        requireSheets(art, BATBRAIN, BUZZ_BOMBER, CATERKILLER, YADRIN);
        assertNull(art.getSheet(BREAKABLE_WALL));
        assertNull(art.getSheet(SCENERY));

        art.loadArtForZone(ZONE_SYZ);
        requireSheets(art, ROLLER, YADRIN, BUZZ_BOMBER, CRABMEAT);
        assertNull(art.getSheet(BATBRAIN));

        art.loadArtForZone(-1);
        requireSheets(art, CRABMEAT, BUZZ_BOMBER, CHOPPER, MOTOBUG, NEWTRON, CATERKILLER, BATBRAIN, YADRIN, ROLLER);
    }

    private static void requireSheets(Sonic1ObjectArtProvider art, String... keys) {
        for (String key : keys) {
            assertTrue(art.getSheet(key).getPatterns().length > 0, key);
            assertNotNull(art.getRenderer(key), key);
        }
    }
}
