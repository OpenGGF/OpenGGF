package com.openggf.sonic.tools;

import com.openggf.data.RomByteReader;
import com.openggf.game.sonic3k.Sonic3kZoneRegistry;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.objects.Sonic3kObjectRegistry;
import com.openggf.level.LevelData;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.PlaceholderObjectInstance;
import com.openggf.tests.FullReset;
import com.openggf.tests.SingletonResetExtension;
import com.openggf.tools.ObjectDiscoveryTool;
import com.openggf.tools.ObjectDiscoveryTool.ObjectUsage;
import com.openggf.tools.Sonic3kObjectProfile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.nio.ByteBuffer;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * {@link Sonic3kObjectProfile}'s implemented-id lists are transcribed from
 * {@link Sonic3kObjectRegistry}; this test derives the same sets by asking the
 * registry, zone by zone, which ids resolve to a concrete owner rather than a
 * {@link PlaceholderObjectInstance}, so a newly registered (or newly gated)
 * object cannot leave the checklist generator stale. Constructing every factory's
 * product touches ambient singletons that outlive {@code @FullReset} in the reused
 * ordinary fork, so this is a {@code *Guard} class: {@code -Pguards} runs it in a
 * fresh JVM and the ordinary suite excludes it.
 */
@FullReset
@ExtendWith(SingletonResetExtension.class)
class TestSonic3kObjectProfileRegistryGuard {

    private static int[] scannedZones() {
        var levels = new Sonic3kObjectProfile().getLevels().stream()
                .map(ObjectDiscoveryTool.LevelConfig::levelData).toList();
        var zones = new Sonic3kZoneRegistry();
        return IntStream.range(0, zones.getZoneCount())
                .filter(zone -> zones.getLevelDataForZone(zone).stream().anyMatch(levels::contains))
                .toArray();
    }

    @Test
    void stockScanReadsPlayableHiddenPalaceFromTheSecondSlotOfZone16() {
        // Only $1601 points at this synthetic list. $1600 (Lava Reef boss)
        // and $1701 (Super Emerald sanctuary) both have empty lists.
        int pointers = Sonic3kConstants.SPRITE_LOC_PTRS_ADDR;
        ByteBuffer image = ByteBuffer.allocate(pointers + Sonic3kZoneIds.TOTAL_ZONE_COUNT * 2 * Integer.BYTES);
        image.putInt(pointers + (0x16 * 2 + 1) * Integer.BYTES, 0x100);
        image.position(0x100);
        image.putInt(0).put((byte) 0x79).put((byte) 0x4A);
        image.putInt(0).put((byte) 0xB0).put((byte) 0);
        image.putInt(0).put((byte) 0xB4).put((byte) 6);
        image.putShort((short) 0xFFFF);

        var profile = new Sonic3kObjectProfile();
        var report = new ObjectDiscoveryTool(new RomByteReader(image.array()), profile).scan();
        assertEquals(profile.getLevels(), report.zoneReports().stream()
                .map(ObjectDiscoveryTool.ZoneReport::level).toList());
        var hpz = report.zoneReports().stream()
                .filter(zone -> zone.level().levelData() == LevelData.S3K_HIDDEN_PALACE)
                .findFirst().orElseThrow();
        assertEquals(List.of(
                new ObjectUsage(0x79, "SSZHPZTeleporter", 1, true, Set.of(0x4A), Set.of()),
                new ObjectUsage(0xB0, "HPZMasterEmerald", 1, true, Set.of(0), Set.of()),
                new ObjectUsage(0xB4, "HPZSuperEmerald", 1, true, Set.of(6), Set.of())), hpz.objects());
    }

    @Test
    void profileImplementedIdsMatchRegistryForEveryZone() {
        for (int zoneId : scannedZones()) {
            Set<Integer> expected = new TreeSet<>(registryImplementedIds(zoneId));
            Set<Integer> actual = new TreeSet<>(Sonic3kObjectProfile.implementedIdsForZone(zoneId));
            assertEquals(hex(expected), hex(actual),
                    "implemented ids for zone " + zoneId + " (transcribe from the registry probe)");
        }
    }

    @Test
    void sharedIdsAreExactlyTheIdsImplementedInEveryZone() {
        Set<Integer> shared = null;
        for (int zoneId : scannedZones()) {
            Set<Integer> ids = registryImplementedIds(zoneId);
            if (shared == null) {
                shared = new HashSet<>(ids);
            } else {
                shared.retainAll(ids);
            }
        }
        assertEquals(hex(new TreeSet<>(shared)), hex(new TreeSet<>(Sonic3kObjectProfile.SHARED_IMPLEMENTED_IDS)));
    }

    private static Set<Integer> registryImplementedIds(int zoneId) {
        Sonic3kObjectRegistry registry = new Sonic3kObjectRegistry() {
            @Override
            protected int currentRomZoneId() {
                return zoneId;
            }
        };
        Set<Integer> ids = new HashSet<>();
        for (int id = 0; id <= 0xFF; id++) {
            ObjectSpawn spawn = new ObjectSpawn(0, 0, id, 0, 0, false, 0);
            try {
                ObjectInstance instance = registry.create(spawn);
                if (instance != null && !(instance instanceof PlaceholderObjectInstance)) {
                    ids.add(id);
                }
            } catch (IllegalStateException servicesUnavailable) {
                // A concrete constructor that insists on injected services still names an owner.
                ids.add(id);
            }
        }
        return ids;
    }

    private static String hex(Set<Integer> ids) {
        StringBuilder out = new StringBuilder();
        for (int id : ids) {
            out.append(String.format("%02X ", id));
        }
        return out.toString().trim();
    }
}
