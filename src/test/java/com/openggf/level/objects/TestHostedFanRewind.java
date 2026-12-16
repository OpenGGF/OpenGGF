package com.openggf.level.objects;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.patch.GameplayLaunchRequest;
import com.openggf.game.rewind.RewindSnapshotDiff;
import com.openggf.game.rewind.snapshot.SolidExecutionSnapshot;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.objects.HCZCGZFanObjectInstance;
import com.openggf.mods.ModApiVersion;
import com.openggf.mods.code.ModDecoratedObjectRegistry;
import com.openggf.mods.code.ModFaultBoundary;
import com.openggf.mods.testing.ModTestKit;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.SharedLevel;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

/** A controller may load or advance stock objects while its creator boundary is active. */
@RequiresRom(SonicGame.SONIC_3K)
class TestHostedFanRewind {
    private static final String OWNER = "dynamic-rewind";
    private static final String PROBE = "example.dynamicrewind.DynamicProbe";
    private static final int X = 10640, Y = 672;

    @Test
    void nativeGraphAndCreatorObjectKeepDistinctReconstructionOwners(@TempDir Path work) throws Exception {
        try (var kit = openFixture(work)) {
            var level = SharedLevel.load(SonicGame.SONIC_3K, Sonic3kZoneIds.ZONE_HCZ, 1);
            var config = SonicConfigurationService.getInstance();
            try {
                var game = kit.launch(GameServices.module(), new GameplayLaunchRequest("s3k", "sonic", List.of()));
                SessionManager.clear();
                GameModuleRegistry.setCurrent(game);
                TestEnvironment.activeGameplayMode();
                config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
                config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
                GameServices.level().setRewindClassResolver(kit.rewindClassResolver());
                var fixture = HeadlessTestFixture.builder().withZoneAndAct(Sonic3kZoneIds.ZONE_HCZ, 1)
                        .startPosition((short) (X - 64), (short) (Y - 20)).startPositionIsCentre().build();
                exercise(fixture, kit);
            } finally {
                level.dispose();
                config.clearSessionOverrides();
            }
        }
    }

    private static void exercise(HeadlessTestFixture fixture, ModTestKit kit) throws Exception {
        var manager = GameServices.level().getObjectManager();
        manager.setRewindClassResolver(kit.rewindClassResolver());
        manager.setRewindInPlaceRestoreEnabledForTest(false);
        var registry = assertInstanceOf(ModDecoratedObjectRegistry.class, manager.objectRegistry());
        var boundary = assertInstanceOf(ModFaultBoundary.class,
                assertInstanceOf(Map.Entry.class, registry.get()).getKey());
        // Install the normal player effects before entering the creator callback.
        fixture.stepFrame(false, false, false, false, false);
        var spawn = new ObjectSpawn(X, Y, Sonic3kObjectIds.HCZ_CGZ_FAN, 0xd0, 0, false, Y, -1);
        var authored = new ObjectSpawn(X - 24, Y, 0, 0, 0, false, 0, -1, OWNER, OWNER + ":probe");
        var platform = boundary.call(OWNER, () -> manager.createDynamicObject(() -> registry.create(spawn)));
        int water = manager.getObjectServices().waterSystem().getWaterLevelY(Sonic3kZoneIds.ZONE_HCZ, 1);
        var submerged = new ObjectSpawn(X + 32, water + 192, Sonic3kObjectIds.HCZ_CGZ_FAN,
                0x50, 0, false, water + 192, -1);
        var underwater = boundary.call(OWNER, () -> manager.createDynamicObject(() -> registry.create(submerged)));
        assertNotNull(underwater);
        var probe = boundary.call(OWNER, () -> manager.createDynamicObject(() -> registry.create(authored)));
        assertSame(kit.loadOwned(OWNER, PROBE), probe.getClass());
        assertNotSame(kit.loader(OWNER), platform.getClass().getClassLoader());
        for (int i = 0; i < 6; i++)
            boundary.run(OWNER, () -> fixture.stepFrame(false, false, false, false, false));
        var id = manager.objectQuery().identityOf(platform).orElseThrow();
        var world = SessionManager.getCurrentGameplayMode().getRewindRegistry();
        var baseline = world.capture();
        var solids = assertInstanceOf(SolidExecutionSnapshot.class, baseline.get("solid-execution"));
        assertTrue(solids.previousStanding().stream().anyMatch(entry -> id.equals(entry.objectId())),
                () -> "platform " + id + " missing from " + solids.previousStanding());
        var saved = manager.rewindSnapshottable().capture().dynamicObjects();
        var family = saved.stream().filter(e -> e.className().startsWith(HCZCGZFanObjectInstance.class.getName())).toList();
        assertTrue(family.stream().anyMatch(e -> e.className().endsWith("$FanBubbleChild")), family::toString);
        assertTrue(family.stream().anyMatch(e -> e.className().equals(HCZCGZFanObjectInstance.class.getName())));
        assertTrue(family.stream().anyMatch(e -> id.equals(e.objectId())));
        for (var member : family) assertNull(member.ownerModId(), member.className());
        assertEquals(OWNER, saved.stream().filter(e -> e.className().equals(PROBE)).findFirst().orElseThrow().ownerModId());

        for (int i = 0; i < 10; i++) fixture.stepFrame(false, false, false, false, false);
        var expected = world.capture();
        world.restore(baseline);
        var replacement = manager.objectQuery().activeObjectsOfType(ObjectInstance.class).stream()
                .filter(o -> manager.objectQuery().identityOf(o).filter(id::equals).isPresent()).findFirst().orElseThrow();
        assertNotSame(platform, replacement);
        assertSame(platform.getClass(), replacement.getClass());
        var restoredProbe = manager.objectQuery().activeObjectsOfType(ObjectInstance.class).stream()
                .filter(o -> o.getClass().getName().equals(PROBE)).findFirst().orElseThrow();
        assertNotSame(probe, restoredProbe);
        assertSame(probe.getClass(), restoredProbe.getClass());
        for (int i = 0; i < 10; i++) fixture.stepFrame(false, false, false, false, false);
        var actual = world.capture();
        assertEquals(expected.entries().keySet(), actual.entries().keySet());
        for (String key : expected.entries().keySet()) {
            var diff = RewindSnapshotDiff.diffKey(key, expected.get(key), actual.get(key));
            assertTrue(diff.isEmpty(), () -> key + " " + diff);
        }
        assertTrue(kit.disabledOwners().isEmpty(), () -> kit.findings().toString());

        // Only the trusted registry can mark a stock object. The very same engine class
        // constructed directly by a creator callback keeps that callback's fault boundary.
        var helper = manager.objectCallbacks().call(restoredProbe,
                () -> manager.createDynamicObject(() -> new HCZCGZFanObjectInstance(submerged)));
        assertEquals(OWNER, manager.objectCallbacks().owner(helper));
        var fault = assertThrows(ModFaultBoundary.CallbackAborted.class,
                () -> ObjectCallbackDispatch.run(manager, helper, () -> {
                    throw new IllegalStateException("creator callback failed");
                }));
        assertEquals(OWNER, fault.owner());
        assertTrue(kit.disabledOwners().contains(OWNER));
        assertNull(manager.objectCallbacks().owner(replacement));
    }

    private static ModTestKit openFixture(Path work) throws Exception {
        var src = Path.of("src/test/resources/mods/dynamic-rewind-src");
        var classes = Files.createDirectories(work.resolve("classes"));
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null, "--release", "25",
                "-cp", System.getProperty("java.class.path"), "-d", classes.toString(),
                src.resolve("example/dynamicrewind/DynamicProbe.java").toString()));
        Files.createDirectories(classes.resolve("META-INF"));
        String manifest = Files.readString(src.resolve("META-INF/openggf-mod.yaml"));
        Files.writeString(classes.resolve("META-INF/openggf-mod.yaml"),
                manifest.replace("@current-api@", ModApiVersion.CURRENT.toString()));
        return ModTestKit.packageAndOpen(classes, work.resolve("repository"), work.resolve("storage"));
    }
}
