package com.openggf.level;

import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.Sonic3kLevel;
import com.openggf.game.sonic3k.Sonic3kObjectArt;
import com.openggf.game.sonic3k.Sonic3kObjectArtProvider;
import com.openggf.game.sonic3k.Sonic3kPlcArtRegistry;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies that worker-prepared S3K standalone object/boss art sheets are byte-for-byte
 * identical to synchronous registry loading, consumed at most once on the frame thread,
 * and safely rejected on ROM/zone/act mismatch.
 */
@RequiresRom(SonicGame.SONIC_3K)
class TestS3kPreparedStandaloneArtEquivalence {

    @AfterEach
    void cleanup() {
        LevelLoadPreparer.setEnabledForTests(true);
        SessionManager.clear();
        TestEnvironment.activeGameplayMode();
    }

    @Test
    void preparedStandaloneArtMatchesSynchronousBuildAcrossZones() throws Exception {
        HeadlessTestFixture.builder().withZoneAndAct(Sonic3kZoneIds.ZONE_AIZ, 0).build();
        Rom rom = GameServices.rom().getRom();
        RomByteReader reader = RomByteReader.fromRom(rom);
        Sonic3kObjectArt syncArt = new Sonic3kObjectArt(null, reader);

        int[][] targets = {
                {Sonic3kZoneIds.ZONE_AIZ, 1},
                {Sonic3kZoneIds.ZONE_HCZ, 0},
                {Sonic3kZoneIds.ZONE_HCZ, 1},
                {Sonic3kZoneIds.ZONE_CNZ, 1},
                {Sonic3kZoneIds.ZONE_ICZ, 0},
                {Sonic3kZoneIds.ZONE_LRZ, 1}
        };

        for (int[] target : targets) {
            int zone = target[0];
            int act = target[1];
            Sonic3kObjectArtProvider.PreparedStandaloneArt prepared =
                    Sonic3kObjectArtProvider.buildStandaloneArtSheets(rom, zone, act);
            assertSame(rom, prepared.rom());
            assertEquals(zone, prepared.zoneIndex());
            assertEquals(act, prepared.actIndex());

            Sonic3kPlcArtRegistry.ZoneArtPlan plan = Sonic3kPlcArtRegistry.getPlan(zone, act);
            assertEquals(plan.standaloneArt().size(), prepared.sheets().size(),
                    "sheet count mismatch for zone " + zone + " act " + act);

            for (int i = 0; i < plan.standaloneArt().size(); i++) {
                Sonic3kPlcArtRegistry.StandaloneArtEntry entry = plan.standaloneArt().get(i);
                Sonic3kObjectArtProvider.PreparedStandaloneSheet built = prepared.sheets().get(i);
                assertEquals(entry.key(), built.key());
                ObjectSpriteSheet expected = syncArt.loadStandaloneSheet(rom, entry);
                assertSheetsEqual(expected, built.sheet(),
                        "zone " + zone + " act " + act + " key " + entry.key());
            }
        }
    }

    @Test
    void respawnConsumesPreparedStandaloneArtAndMatchesSynchronous() throws Exception {
        HeadlessTestFixture.builder().withZoneAndAct(Sonic3kZoneIds.ZONE_HCZ, 0).build();
        LevelManager manager = GameServices.level();
        Sonic3kObjectArtProvider provider = (Sonic3kObjectArtProvider) GameServices.module().getObjectArtProvider();
        int beforeConsume = provider.getPreparedStandaloneArtConsumeCount();

        assertTrue(LevelReloadPreparationAccess.prepareCurrentLevelReload(manager));
        manager.respawnPlayer();

        assertEquals(beforeConsume + 1, provider.getPreparedStandaloneArtConsumeCount(),
                "prepared reload must consume worker-built standalone art on the frame thread");
        Sonic3kLevel preparedLevel = assertInstanceOf(Sonic3kLevel.class, manager.getCurrentLevel());
        assertNull(preparedLevel.takePreparedStandaloneArt(),
                "prepared standalone art must be single-use and cleared on consumption");
        assertNull(preparedLevel.takePreparedLevelArt(),
                "prepared level art must be single-use and cleared on consumption");

        Map<String, ObjectSpriteSheet> preparedSheets = snapshotStandaloneSheets(
                provider, Sonic3kZoneIds.ZONE_HCZ, 0);
        assertFalse(preparedSheets.isEmpty(), "HCZ1 must register standalone sheets");

        SessionManager.clear();
        TestEnvironment.activeGameplayMode();

        LevelLoadPreparer.setEnabledForTests(false);
        HeadlessTestFixture.builder().withZoneAndAct(Sonic3kZoneIds.ZONE_HCZ, 0).build();
        LevelManager syncManager = GameServices.level();
        Sonic3kObjectArtProvider syncProvider = (Sonic3kObjectArtProvider) GameServices.module().getObjectArtProvider();
        int syncConsumeBefore = syncProvider.getPreparedStandaloneArtConsumeCount();
        syncManager.respawnPlayer();
        assertEquals(syncConsumeBefore, syncProvider.getPreparedStandaloneArtConsumeCount(),
                "synchronous reload must not report prepared standalone art consumption");

        Map<String, ObjectSpriteSheet> syncSheets = snapshotStandaloneSheets(
                syncProvider, Sonic3kZoneIds.ZONE_HCZ, 0);
        assertEquals(syncSheets.keySet(), preparedSheets.keySet());
        for (String key : syncSheets.keySet()) {
            assertSheetsEqual(syncSheets.get(key), preparedSheets.get(key), "respawn key " + key);
        }
    }

    @Test
    void mismatchedZoneOrRomRejectsPreparedStandaloneArt() throws Exception {
        HeadlessTestFixture.builder().withZoneAndAct(Sonic3kZoneIds.ZONE_HCZ, 0).build();
        LevelManager manager = GameServices.level();
        Sonic3kLevel level = assertInstanceOf(Sonic3kLevel.class, manager.getCurrentLevel());
        Sonic3kObjectArtProvider provider = (Sonic3kObjectArtProvider) GameServices.module().getObjectArtProvider();
        Rom rom = GameServices.rom().getRom();

        int before = provider.getPreparedStandaloneArtConsumeCount();
        // Attach prepared art for a different zone (AIZ instead of HCZ)
        level.attachPreparedStandaloneArt(new Sonic3kObjectArtProvider.PreparedStandaloneArt(
                rom, Sonic3kZoneIds.ZONE_AIZ, 0, List.of()));
        provider.loadArtForZone(Sonic3kZoneIds.ZONE_HCZ);

        assertEquals(before, provider.getPreparedStandaloneArtConsumeCount(),
                "zone mismatch must reject prepared standalone art and fall back synchronously");
        assertNull(level.takePreparedStandaloneArt(),
                "rejected prepared standalone art must still be drained");

        // Attach prepared art with null ROM identity
        level.attachPreparedStandaloneArt(new Sonic3kObjectArtProvider.PreparedStandaloneArt(
                null, Sonic3kZoneIds.ZONE_HCZ, 0, List.of()));
        provider.loadArtForZone(Sonic3kZoneIds.ZONE_HCZ);

        assertEquals(before, provider.getPreparedStandaloneArtConsumeCount(),
                "ROM identity mismatch must reject prepared standalone art and fall back synchronously");
    }

    private static Map<String, ObjectSpriteSheet> snapshotStandaloneSheets(
            Sonic3kObjectArtProvider provider, int zone, int act) {
        Map<String, ObjectSpriteSheet> result = new LinkedHashMap<>();
        Sonic3kPlcArtRegistry.ZoneArtPlan plan = Sonic3kPlcArtRegistry.getPlan(zone, act);
        for (Sonic3kPlcArtRegistry.StandaloneArtEntry entry : plan.standaloneArt()) {
            ObjectSpriteSheet sheet = provider.getSheet(entry.key());
            assertNotNull(sheet, "missing registered sheet for key " + entry.key());
            result.put(entry.key(), sheet);
        }
        return result;
    }

    private static void assertSheetsEqual(ObjectSpriteSheet expected, ObjectSpriteSheet actual, String label) {
        assertNotNull(expected, label + " expected");
        assertNotNull(actual, label + " actual");
        assertEquals(expected.getPaletteIndex(), actual.getPaletteIndex(), label + " paletteIndex");
        assertEquals(expected.getFrameCount(), actual.getFrameCount(), label + " frameCount");
        Pattern[] expPatterns = expected.getPatterns();
        Pattern[] actPatterns = actual.getPatterns();
        assertEquals(expPatterns.length, actPatterns.length, label + " patternCount");
        for (int i = 0; i < expPatterns.length; i++) {
            for (int y = 0; y < Pattern.PATTERN_HEIGHT; y++) {
                for (int x = 0; x < Pattern.PATTERN_WIDTH; x++) {
                    assertEquals(expPatterns[i].getPixel(x, y), actPatterns[i].getPixel(x, y),
                            label + " pattern[" + i + "](" + x + "," + y + ")");
                }
            }
        }
    }
}
