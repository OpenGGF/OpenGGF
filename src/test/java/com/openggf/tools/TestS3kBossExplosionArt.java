package com.openggf.tools;

import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.Sonic3kObjectArtProvider;
import com.openggf.game.sonic3k.Sonic3kPlcLoader;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.level.objects.ObjectArtKeys;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@Isolated
@RequiresRom(SonicGame.SONIC_3K)
class TestS3kBossExplosionArt {
    @ParameterizedTest
    @CsvSource({
            "0x06, 0, false", // Launch Base 1
            "0x09, 0, true", // Lava Reef 1
            "0x16, 0, true", // Lava Reef boss
            "0x0A, 1, false", // Sky Sanctuary, Knuckles
            "0x0B, 1, false", // Death Egg 2
            "0x17, 0, true"  // Giant Eggman and the chase
    })
    void bossArenasPublishDrawableExplosionArt(int zone, int act, boolean levelBacked) throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, zone == 0x0A ? "knuckles" : "sonic", "", "off", null, null, null);
        try (var game = new GameplayCaptureSession(settings)) {
            game.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), zone, act, settings);
            var render = GameServices.level().getObjectRenderManager();
            var explosion = render.getBossExplosionRenderer();
            assertNotNull(explosion);
            assertTrue(explosion.isReady());
            var sheet = render.getSheet(ObjectArtKeys.BOSS_EXPLOSION);
            assertEquals(0, sheet.getPaletteIndex());
            assertEquals(6, sheet.getFrameCount()); // Map_BossExplosion
            if (!levelBacked) return;

            // PLC_BossExplosion (sonic3k.asm:176733-176735) replaces the level tiles
            // after boot. A cached renderer alone can still show stale patterns.
            var art = Sonic3kObjectArtProvider.of(render.getArtProvider());
            var firstTile = new Sonic3kPlcLoader.TileRange(Sonic3kConstants.ART_TILE_BOSS_EXPLOSION, 1);
            assertTrue(art.getAffectedRendererKeys(List.of(firstTile)).contains(ObjectArtKeys.BOSS_EXPLOSION));
        }
    }
}
