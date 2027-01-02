package openggf.bossrush;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.GamepadStateSource;
import com.openggf.control.InputHandler;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.ModStateSaveResult;
import com.openggf.mods.code.ModContextTestAccess;
import com.openggf.mods.code.ModFaultBoundary;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.run.RunHost;
import com.openggf.mods.run.RunSpec;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import com.openggf.mods.scene.SceneGameplay;
import com.openggf.mods.scene.SceneStorage;
import com.openggf.mods.scene.host.ModSceneHost;
import com.openggf.mods.scene.host.ModStorageFactory;
import com.openggf.mods.scene.host.SceneServices;
import com.openggf.mods.ui.MenuTheme;
import com.openggf.mods.ui.NameFont;
import com.openggf.mods.ui.SceneMenuChrome;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

class TestBossRushCustomRoute {
    @TempDir Path saveRoot;

    @Test
    void everySelectableHardUnitHasAnEncounterTestAndLaunchesAtItsFirstFight() {
        // Each row belongs to the matching TestBossRushHardS* suite. Extending the
        // catalogue requires an explicit choice of mechanics, tests and retry unit.
        var covered = java.util.Set.of(
                "GHZ", "MZ", "SYZ", "SLZ",
                "LZ", "SBZ", "FZ",
                "EHZ", "CPZ", "ARZ", "CNZ", "HTZ", "MCZ",
                "OOZ", "MTZ", "WFZ", "DEZ1+DEZ2",
                "AIZ1", "AIZ1K", "AIZ2", "AIZ2K", "HCZ1", "HCZ2", "HCZ2K",
                "MGZ1", "MGZ2", "MGZ2K", "CNZ1", "CNZ2",
                "ICZ1", "ICZ1K", "ICZ2", "LBZ1", "LBZ1K", "LBZ2+BEAM", "LBZ2K+BIGARM", "MHZ1", "MHZ2",
                "FBZ1", "FBZ2+HANG", "SOZ1", "SOZ2", "LRZ1", "LRZ3", "HPZ",
                "SSZK+SUPER", "SSZG", "SSZM", "SSZE", "SKDEZ1", "SKDEZ2", "GIANT+CHASE", "DDZ");
        var offered = new java.util.HashSet<String>();
        for (var runner : BossRushSettings.Character.values()) {
            var catalog = BossRushCustomRoute.catalog(List.of("s1", "s2", "s3k"), runner);
            for (var unit : catalog) {
                var group = unit.encounters();
                String name = String.join("+", group.stream().map(BossRushEncounter::id).toList());
                offered.add(name);
                var first = group.getFirst();
                assertTrue(first.spec(runner, true).policy().hardBosses(), name);
                assertFalse(first.spec(runner).policy().hardBosses(), name);
                var exit = group.getLast().departure();
                if (exit != null) {
                    var strip = exit.forView(new RunHandle.Viewport(0, 0, 800, 224));
                    assertTrue(strip.wrapCameraX() - strip.left() >= exit.repeatWidth(), name);
                    assertTrue(strip.right() - strip.wrapCameraX() >= 800, name);
                }
                for (var linked : group.subList(1, group.size())) {
                    assertThrows(IllegalStateException.class, () -> linked.spec(runner, true), name);
                }
            }
        }
        assertEquals(covered, offered);
    }

    @Test
    void catalogAndRouteEditingPreserveNativeInvariants() {
        assertTrue(NameFont.covers('\u2192'), "detail arrow glyph must be covered by NameFont");
        var allInstalled = List.of("s1", "s2", "s3k");

        var sonic = BossRushCustomRoute.catalog(allInstalled, BossRushSettings.Character.SONIC);
        assertEquals(45, sonic.size());
        assertEquals(49, BossRushCustomRoute.expand(sonic).size());
        assertTrue(sonic.getLast().finaleOnly());
        assertEquals("DDZ", sonic.getLast().id());
        assertEquals(50, sonic.getLast().encounters().getFirst().minimumRings());

        var tails = BossRushCustomRoute.catalog(allInstalled, BossRushSettings.Character.TAILS);
        assertEquals(37, tails.size());
        assertEquals(41, BossRushCustomRoute.expand(tails).size());
        assertTrue(tails.stream().noneMatch(BossRushCustomRoute.Unit::finaleOnly));

        var knuckles = BossRushCustomRoute.catalog(allInstalled, BossRushSettings.Character.KNUCKLES);
        assertEquals(20, knuckles.size());
        assertEquals(23, BossRushCustomRoute.expand(knuckles).size());
        assertTrue(knuckles.getLast().finaleOnly());
        assertEquals("SSZK", knuckles.getLast().id());
        assertEquals(List.of("SSZK", "SUPER"), knuckles.getLast().encounters().stream().map(BossRushEncounter::id).toList());

        // Adding a normal boss after a finale-only boss inserts it right before the finale.
        var aiz1 = unit(sonic, "AIZ1");
        var ghz = unit(sonic, "GHZ");
        var ehz = unit(sonic, "EHZ");
        var dez = unit(sonic, "DEZ1");
        var ddz = unit(sonic, "DDZ");

        List<BossRushCustomRoute.Unit> built = List.of();
        built = BossRushCustomRoute.add(built, ddz);
        built = BossRushCustomRoute.add(built, aiz1);
        assertEquals(List.of("AIZ1", "DDZ"), BossRushCustomRoute.ids(built));
        assertFalse(BossRushCustomRoute.canMove(built, 1, -1), "DDZ stays pinned at the end");
        assertFalse(BossRushCustomRoute.canMove(built, 0, 1), "cannot move another boss past DDZ");

        built = BossRushCustomRoute.add(built, ghz);
        built = BossRushCustomRoute.add(built, ehz);
        built = BossRushCustomRoute.add(built, dez);
        assertEquals(List.of("AIZ1", "GHZ", "EHZ", "DEZ1", "DDZ"), BossRushCustomRoute.ids(built));
        assertTrue(BossRushCustomRoute.canMove(built, 2, -1));
        built = BossRushCustomRoute.move(built, 2, -1);
        assertEquals(List.of("AIZ1", "EHZ", "GHZ", "DEZ1", "DDZ"), BossRushCustomRoute.ids(built));

        var expanded = BossRushCustomRoute.expand(built);
        assertEquals(List.of("AIZ1", "EHZ", "GHZ", "DEZ1", "DEZ2", "DDZ"),
                expanded.stream().map(BossRushEncounter::id).toList());
        assertValidRoute(expanded);
    }

    @Test
    void customRecordsKeyByExactEncounterListAndNeverMixWithFullGames() {
        var storage = ModStorageFactory.forOwner(saveRoot, "boss-rush");
        var records = new BossRushRecords(storage);
        var sonicCatalog = BossRushCustomRoute.catalog(List.of("s1", "s2", "s3k"), BossRushSettings.Character.SONIC);

        var ghz = unit(sonicCatalog, "GHZ").encounters().getFirst();
        var ehz = unit(sonicCatalog, "EHZ").encounters().getFirst();
        var aiz1 = unit(sonicCatalog, "AIZ1").encounters().getFirst();

        var forward = BossRushSettings.defaults().withCustomRoute(List.of(ghz, ehz, aiz1));
        var swapped = BossRushSettings.defaults().withCustomRoute(List.of(ehz, ghz, aiz1));
        var shorter = BossRushSettings.defaults().withCustomRoute(List.of(ghz, ehz));
        var customSonic1 = BossRushSettings.defaults().withCustomRoute(BossRushEncounter.sonic1());
        var fullSonic1 = BossRushSettings.defaults().withGames(BossRushGames.SONIC_1);

        assertNotEquals(forward.fingerprint(), swapped.fingerprint(), "order changes custom route key");
        assertNotEquals(forward.fingerprint(), shorter.fingerprint(), "length changes custom route key");
        assertNotEquals(customSonic1.fingerprint(), fullSonic1.fingerprint(),
                "custom route matching full S1 must never collide with full-game S1 records");

        assertTrue(records.save(forward, new BossRushRun.Result(true, List.of(), 900, 0, 0, 10, null,
                Map.of(ghz, 200, ehz, 300, aiz1, 400))));
        assertTrue(records.save(swapped, new BossRushRun.Result(true, List.of(), 850, 0, 0, 10, null,
                Map.of(ehz, 250, ghz, 190, aiz1, 410))));
        assertTrue(records.save(customSonic1, new BossRushRun.Result(true, List.of(), 1200, 0, 0, 10, null,
                Map.of(ghz, 180))));

        var loadedForward = records.load(forward, forward.route());
        var loadedSwapped = records.load(swapped, swapped.route());
        assertEquals(900, loadedForward.total());
        assertEquals(200, loadedForward.split(ghz));
        assertEquals(850, loadedSwapped.total());
        assertEquals(190, loadedSwapped.split(ghz));
        assertEquals(BossRushRecords.NO_BEST, records.load(shorter, shorter.route()).total());
        assertEquals(1200, records.load(customSonic1, customSonic1.route()).total());
        assertEquals(BossRushRecords.NO_BEST, records.load(fullSonic1, fullSonic1.route()).total());
        assertEquals(BossRushRecords.NO_BEST, records.load(fullSonic1, fullSonic1.route()).split(ghz));

        // Worst-case custom filename must stay within SceneStorage's 64-character limit, including PitStops cadence.
        var skdez2 = BossRushSonic3k.route(BossRushSettings.Character.SONIC).stream()
                .filter(e -> e.id().equals("SKDEZ2")).findFirst().orElseThrow();
        var worst = new BossRushSettings(50, 99, BossRushSettings.LifeLoss.RESTART_RUN,
                BossRushSettings.Character.KNUCKLES, BossRushSettings.RestStopSupplies.SHARED_STOCK,
                BossRushSettings.Carry.SHIELD, BossRushGames.SONIC_3K, BossRushSettings.PitStops.EVERY_3RD,
                List.of(skdez2));
        String file = "best-" + worst.fingerprint() + "-" + skdez2.id().toLowerCase(java.util.Locale.ROOT) + ".txt";
        assertTrue(file.length() <= 64, "filename exceeds storage limit (" + file.length() + "): " + file);
        assertTrue(records.save(worst, new BossRushRun.Result(true, List.of(), 500, 0, 0, 50, null,
                Map.of(skdez2, 500))));
        assertEquals(500, records.load(worst, worst.route()).total());
        assertEquals(500, records.load(worst, worst.route()).split(skdez2));

        // Pit-stop cadence keys custom records separately, and Off collapses supply policy just like full-game routes.
        assertNotEquals(forward.withPitStops(BossRushSettings.PitStops.EVERY_BOSS).fingerprint(),
                forward.withPitStops(BossRushSettings.PitStops.EVERY_3RD).fingerprint());
        var offRestock = new BossRushSettings(3, 3, BossRushSettings.LifeLoss.RETRY_BOSS,
                BossRushSettings.Character.SONIC, BossRushSettings.RestStopSupplies.RESTOCK,
                BossRushSettings.Carry.ALL, BossRushGames.ALL, BossRushSettings.PitStops.OFF, forward.route());
        var offShared = new BossRushSettings(3, 3, BossRushSettings.LifeLoss.RETRY_BOSS,
                BossRushSettings.Character.SONIC, BossRushSettings.RestStopSupplies.SHARED_STOCK,
                BossRushSettings.Carry.ALL, BossRushGames.ALL, BossRushSettings.PitStops.OFF, forward.route());
        assertEquals(offRestock.fingerprint(), offShared.fingerprint());

        // Custom routes follow PitStops.dueAfter(index, routeSize) identically to full-game routes.
        var customRun = new BossRushRun(forward, forward.route(),
                new BossRushRecords.Bests(BossRushRecords.NO_BEST, Map.of()));
        assertFalse(customRun.pitStopAfter(0), "EVERY_3RD skips pit stop after boss 1 of 3");
        assertTrue(customRun.pitStopAfter(1), "EVERY_3RD places pit stop before final boss 3 of 3");
        assertFalse(customRun.pitStopAfter(2), "no pit stop after final boss");
    }

    @Test
    void scenePickerBuildsReordersRemovesAndPersistsThroughLogicalInput() {
        var installed = List.of("s1", "s2", "s3k");
        var launchedSpec = new AtomicReference<RunSpec>();
        var launchedHost = new AtomicReference<RunHost>();
        var config = SonicConfigurationService.createStandalone(saveRoot);
        config.setConfigValue(SonicConfiguration.CONTROLLER_ENABLED, true);
        var padHolder = new AtomicReference<>(connectedPad(-1));
        var input = new InputHandler(com.openggf.InputBindingFactory.supplier(config), padHolder::get);

        var host = openScene(installed, launchedSpec, launchedHost, 320);
        try {
            // Use keyboard logical input to select Games -> Custom and open the picker.
            tapKey(host, input, config.getInt(SonicConfiguration.DOWN)); // Games
            tapKey(host, input, config.getInt(SonicConfiguration.LEFT)); // Custom
            tapKey(host, input, config.getInt(SonicConfiguration.P1_A)); // Open Custom Route picker

            // Add GHZ (index 0), scroll 7 down to EHZ, add EHZ, scroll 10 down to AIZ1, add AIZ1.
            tapKey(host, input, config.getInt(SonicConfiguration.P1_A)); // GHZ
            for (int i = 0; i < 7; i++) tapKey(host, input, config.getInt(SonicConfiguration.DOWN));
            tapKey(host, input, config.getInt(SonicConfiguration.P1_A)); // EHZ
            for (int i = 0; i < 10; i++) tapKey(host, input, config.getInt(SonicConfiguration.DOWN));
            tapKey(host, input, config.getInt(SonicConfiguration.P1_A)); // AIZ1
            assertDrawWithinBounds(host, 320, 224);

            // Switch to Route pane with gamepad D-pad RIGHT, grab EHZ (index 1 -> routeCursor was at AIZ1 index 2).
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_DPAD_RIGHT); // Route pane (cursor on AIZ1, index 2)
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_DPAD_UP);    // EHZ (index 1)
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_X);          // Grab EHZ
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_DPAD_UP);    // Move EHZ to index 0
            assertDrawWithinBounds(host, 320, 224);
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_A);          // Back cancels move -> GHZ, EHZ, AIZ1

            // Grab EHZ again, move up to index 0, and commit with Confirm (X).
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_X);
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_DPAD_UP);
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_X);          // Commit -> EHZ, GHZ, AIZ1

            // Remove EHZ (index 0) via the inline [x] button (RIGHT -> Confirm).
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_DPAD_RIGHT);
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_X);          // Removes EHZ -> GHZ, AIZ1

            // Move back to Catalog, scroll up 10 from AIZ1 to EHZ, re-add EHZ -> GHZ, AIZ1, EHZ.
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_DPAD_LEFT);
            for (int i = 0; i < 10; i++) tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_DPAD_UP);
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_X);          // Adds EHZ at index 2

            // Reorder EHZ up into slot 1 -> GHZ, EHZ, AIZ1.
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_DPAD_RIGHT); // Route pane (cursor on EHZ, index 2)
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_X);          // Grab EHZ
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_DPAD_UP);    // Move to index 1
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_X);          // Place -> GHZ, EHZ, AIZ1

            // Exit picker back to Setup, switch Character to Knuckles, build AIZ1K -> SSZK, then switch back to Sonic.
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_A);          // Back to setup
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_DPAD_DOWN); // Character
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_DPAD_LEFT);  // Knuckles
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_DPAD_UP);   // Games: Custom
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_X);          // Open Knuckles picker
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_X);          // Add AIZ1K (index 0)
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_DPAD_UP);    // Wrap to SSZK+SUPER (last)
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_X);          // Add SSZK+SUPER
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_A);          // Back to setup
        } finally {
            host.close();
        }

        // Verify persisted custom routes in SceneStorage.
        var storage = ModStorageFactory.forOwner(saveRoot, "boss-rush");
        var stored = BossRushCustomRoute.loadAll(storage).routes();
        assertEquals(List.of("GHZ", "EHZ", "AIZ1"), stored.get(BossRushSettings.Character.SONIC));
        assertEquals(List.of("AIZ1K", "SSZK"), stored.get(BossRushSettings.Character.KNUCKLES));

        // Fresh scene visit at 400px restores Sonic's persisted custom route and launches directly from Setup.
        var reloaded = openScene(installed, launchedSpec, launchedHost, 400);
        try {
            tapPad(reloaded, input, padHolder, GLFW_GAMEPAD_BUTTON_DPAD_DOWN); // Games
            tapPad(reloaded, input, padHolder, GLFW_GAMEPAD_BUTTON_DPAD_LEFT); // Custom
            assertDrawWithinBounds(reloaded, 400, 224);
            tapPad(reloaded, input, padHolder, GLFW_GAMEPAD_BUTTON_DPAD_UP);   // Start run
            tapPad(reloaded, input, padHolder, GLFW_GAMEPAD_BUTTON_X);         // Start!
            assertNotNull(launchedSpec.get());
            assertEquals("s1", launchedSpec.get().gameId());
            assertEquals("sonic", launchedSpec.get().character());
            var run = assertInstanceOf(BossRushRun.class, launchedHost.get());
            assertEquals(List.of("GHZ", "EHZ", "AIZ1"),
                    run.route().stream().map(BossRushEncounter::id).toList());
            assertEquals(List.of("s1", "s2", "s3k"),
                    run.routeEntries().stream().map(RunHandle.Destination::gameId).toList());
        } finally {
            reloaded.close();
        }

        // Reopening without S3K installed gracefully filters AIZ1 out without crashing.
        launchedSpec.set(null);
        launchedHost.set(null);
        var withoutS3k = openScene(List.of("s1", "s2"), launchedSpec, launchedHost, 320);
        try {
            tapPad(withoutS3k, input, padHolder, GLFW_GAMEPAD_BUTTON_DPAD_DOWN); // Games
            tapPad(withoutS3k, input, padHolder, GLFW_GAMEPAD_BUTTON_DPAD_LEFT); // Custom
            tapPad(withoutS3k, input, padHolder, GLFW_GAMEPAD_BUTTON_DPAD_UP);   // Start run
            tapPad(withoutS3k, input, padHolder, GLFW_GAMEPAD_BUTTON_X);         // Start
            var run = assertInstanceOf(BossRushRun.class, launchedHost.get());
            assertEquals(List.of("GHZ", "EHZ"),
                    run.route().stream().map(BossRushEncounter::id).toList());
        } finally {
            withoutS3k.close();
        }
    }

    @Test
    void editingWithMissingCartridgePreservesUnavailableIdsInPlace() {
        var allCatalog = BossRushCustomRoute.catalog(List.of("s1", "s2", "s3k"), BossRushSettings.Character.SONIC);
        var s12Catalog = BossRushCustomRoute.catalog(List.of("s1", "s2"), BossRushSettings.Character.SONIC);

        // Unit-level merge invariants across add, remove, reorder and full clear of available entries.
        assertEquals(List.of("GHZ", "EHZ", "AIZ1", "MZ"),
                BossRushCustomRoute.mergePreservingUnavailable(
                        List.of("GHZ", "EHZ", "AIZ1"),
                        List.of(unit(s12Catalog, "GHZ"), unit(s12Catalog, "EHZ"), unit(s12Catalog, "MZ")),
                        s12Catalog));
        assertEquals(List.of("AIZ1", "EHZ"),
                BossRushCustomRoute.mergePreservingUnavailable(
                        List.of("GHZ", "AIZ1", "EHZ"),
                        List.of(unit(s12Catalog, "EHZ")),
                        s12Catalog));
        assertEquals(List.of("EHZ", "AIZ1", "GHZ"),
                BossRushCustomRoute.mergePreservingUnavailable(
                        List.of("GHZ", "AIZ1", "EHZ"),
                        List.of(unit(s12Catalog, "EHZ"), unit(s12Catalog, "GHZ")),
                        s12Catalog));
        assertEquals(List.of("AIZ1"),
                BossRushCustomRoute.mergePreservingUnavailable(
                        List.of("GHZ", "AIZ1"),
                        List.of(),
                        s12Catalog));
        assertEquals(List.of("GHZ", "EHZ"),
                BossRushCustomRoute.mergePreservingUnavailable(
                        List.of("GHZ", "EHZ", "AIZ1"),
                        List.of(unit(allCatalog, "GHZ"), unit(allCatalog, "EHZ")),
                        allCatalog),
                "removing an available boss when all cartridges are installed really drops it");

        // End-to-end scene test: save GHZ,EHZ,AIZ1, edit with S3K missing to add MZ, restore S3K -> GHZ,EHZ,AIZ1,MZ.
        var storage = ModStorageFactory.forOwner(saveRoot, "boss-rush");
        var initial = BossRushCustomRoute.loadAll(storage);
        initial.routes().put(BossRushSettings.Character.SONIC, List.of("GHZ", "EHZ", "AIZ1"));
        assertTrue(initial.save(storage));

        var config = SonicConfigurationService.createStandalone(saveRoot);
        config.setConfigValue(SonicConfiguration.CONTROLLER_ENABLED, true);
        var padHolder = new AtomicReference<>(connectedPad(-1));
        var input = new InputHandler(com.openggf.InputBindingFactory.supplier(config), padHolder::get);
        var launchedSpec = new AtomicReference<RunSpec>();
        var launchedHost = new AtomicReference<RunHost>();

        var missingS3k = openScene(List.of("s1", "s2"), launchedSpec, launchedHost, 320);
        try {
            tapPad(missingS3k, input, padHolder, GLFW_GAMEPAD_BUTTON_DPAD_DOWN); // Games
            tapPad(missingS3k, input, padHolder, GLFW_GAMEPAD_BUTTON_DPAD_LEFT); // Custom
            tapPad(missingS3k, input, padHolder, GLFW_GAMEPAD_BUTTON_X);         // Open picker (GHZ, EHZ visible)
            tapPad(missingS3k, input, padHolder, GLFW_GAMEPAD_BUTTON_DPAD_DOWN); // MZ (index 1)
            tapPad(missingS3k, input, padHolder, GLFW_GAMEPAD_BUTTON_X);         // Add MZ
            tapPad(missingS3k, input, padHolder, GLFW_GAMEPAD_BUTTON_A);         // Close picker -> saves merged route
        } finally {
            missingS3k.close();
        }

        assertEquals(List.of("GHZ", "EHZ", "AIZ1", "MZ"),
                BossRushCustomRoute.loadAll(storage).routes().get(BossRushSettings.Character.SONIC),
                "missing S3K encounter must remain in its original position");

        var restoredS3k = openScene(List.of("s1", "s2", "s3k"), launchedSpec, launchedHost, 320);
        try {
            tapPad(restoredS3k, input, padHolder, GLFW_GAMEPAD_BUTTON_DPAD_DOWN); // Games
            tapPad(restoredS3k, input, padHolder, GLFW_GAMEPAD_BUTTON_DPAD_LEFT); // Custom
            tapPad(restoredS3k, input, padHolder, GLFW_GAMEPAD_BUTTON_DPAD_UP);   // Start run
            tapPad(restoredS3k, input, padHolder, GLFW_GAMEPAD_BUTTON_X);         // Launch
            var run = assertInstanceOf(BossRushRun.class, launchedHost.get());
            assertEquals(List.of("GHZ", "EHZ", "AIZ1", "MZ"),
                    run.route().stream().map(BossRushEncounter::id).toList());
        } finally {
            restoredS3k.close();
        }
    }

    @Test
    void pickerDefersWritesUntilCloseOrStartAndSurfacesSaveFailureNotice() {
        var config = SonicConfigurationService.createStandalone(saveRoot);
        config.setConfigValue(SonicConfiguration.CONTROLLER_ENABLED, true);
        var padHolder = new AtomicReference<>(connectedPad(-1));
        var input = new InputHandler(com.openggf.InputBindingFactory.supplier(config), padHolder::get);
        var launchedSpec = new AtomicReference<RunSpec>();
        var launchedHost = new AtomicReference<RunHost>();
        var writes = new AtomicInteger();
        var failWrites = new AtomicBoolean(false);

        var host = openObservedScene(List.of("s1", "s2", "s3k"), launchedSpec, launchedHost, writes, failWrites, 320);
        try {
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_DPAD_DOWN); // Games
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_DPAD_LEFT); // Custom
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_X);         // Open picker

            // Multiple edits inside the picker must not touch storage on every keypress.
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_X);          // Add GHZ
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_DPAD_DOWN);  // MZ
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_X);          // Add MZ
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_DPAD_RIGHT); // Route pane (MZ)
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_X);          // Grab MZ
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_DPAD_UP);    // Move up
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_A);          // Cancel move
            assertEquals(0, writes.get(), "no disk writes while editing inside the picker");

            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_A);          // Close picker -> 1 write
            assertEquals(1, writes.get(), "closing after edits writes storage exactly once");

            // Reopen, make no net change (add and remove SYZ), close -> 0 additional writes.
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_X);          // Open picker
            for (int i = 0; i < 2; i++) tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_DPAD_DOWN); // SYZ
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_X);          // Add SYZ
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_X);          // Remove SYZ
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_A);          // Close -> no-op
            assertEquals(1, writes.get(), "closing with no net route change must not write storage");

            // Simulate storage failure on save: scene stays intact and surfaces an AMBER notice on setup.
            failWrites.set(true);
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_X);          // Open picker
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_DPAD_DOWN);  // MZ
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_DPAD_DOWN);  // SYZ
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_X);          // Add SYZ
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_A);          // Close -> save fails
            assertEquals(2, writes.get(), "attempted exactly one save on close");

            host.draw(null, null);
            assertTrue(host.recordedFrame().stream().anyMatch(op -> op.tint() == MenuTheme.AMBER),
                    "failed route save surfaces an AMBER notice on the setup screen");

            // Starting a run from the picker writes once on Start when dirty.
            failWrites.set(false);
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_X);          // Open picker
            for (int i = 0; i < 3; i++) tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_DPAD_DOWN); // LZ
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_X);          // Add LZ
            assertEquals(2, writes.get(), "still no write before Start");
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_DPAD_RIGHT); // Route pane (LZ, index 3)
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_DPAD_DOWN);  // Start run (index 4)
            tapPad(host, input, padHolder, GLFW_GAMEPAD_BUTTON_X);          // Start -> 1 write
            assertEquals(3, writes.get(), "starting after edits writes storage once");
            assertNotNull(launchedSpec.get());
        } finally {
            host.close();
        }
    }

    @Test
    void pickerFooterDropsNavigationArrowsBeforeConfirmAction() {
        var add = SceneMenuChrome.hint("RIGHT SHIFT", "Add");
        var arrows = SceneMenuChrome.hint(MenuTheme.ARROWS_LR, "Route");
        var done = SceneMenuChrome.hint("ESCAPE", "Done");
        int fullWidth = SceneMenuChrome.hintsWidth(List.of(add, arrows, done));
        int withoutArrowsWidth = SceneMenuChrome.hintsWidth(List.of(add, done));

        var trimmedArrows = BossRushRoutePicker.fitFooterHints(add, arrows, done, false, withoutArrowsWidth);
        assertEquals(List.of(add, done), trimmedArrows, "drop arrow hint before dropping confirm or Done");
        assertTrue(fullWidth > withoutArrowsWidth);

        var narrowest = BossRushRoutePicker.fitFooterHints(add, arrows, done, false, withoutArrowsWidth - 1);
        assertEquals(List.of(add), narrowest, "keep the primary confirm action even when Done must drop");

        var moveArrows = SceneMenuChrome.hint("UP/DOWN", "Move");
        var place = SceneMenuChrome.hint("RIGHT SHIFT", "Place");
        var cancel = SceneMenuChrome.hint("ESCAPE", "Cancel");
        int placeAndCancel = SceneMenuChrome.hintsWidth(List.of(place, cancel));
        assertEquals(List.of(place, cancel),
                BossRushRoutePicker.fitFooterHints(place, moveArrows, cancel, true, placeAndCancel),
                "grab mode drops UP/DOWN before dropping Place");
    }

    private ModSceneHost openObservedScene(List<String> installed, AtomicReference<RunSpec> specOut,
                                           AtomicReference<RunHost> hostOut,
                                           AtomicInteger writeCount, AtomicBoolean failWrites, int width) {
        var host = new ModSceneHost();
        var boundary = new ModFaultBoundary(Map.of(), new ModRuntimeFindingStore(),
                owners -> new ModStateSaveResult.Saved(), owners -> { });
        var gameplay = new SceneGameplay() {
            @Override public List<String> availableGames() { return installed; }
            @Override public RunHandle launch(RunSpec spec, RunHost runHost) {
                specOut.set(spec);
                hostOut.set(runHost);
                return new RunHandle() {
                    @Override public void retry() { }
                    @Override public void leave() { }
                    @Override public boolean isActive() { return true; }
                    @Override public void spectate(boolean active, int dx, int dy) { }
                };
            }
        };
        var inner = new BossRushScene();
        ModScene observed = new ModScene() {
            private SceneContext wrap(SceneContext ctx) {
                SceneStorage raw = ctx.storage();
                SceneStorage counted = new SceneStorage() {
                    @Override public Optional<String> read(String name) { return raw.read(name); }
                    @Override public boolean write(String name, String text) {
                        if (BossRushCustomRoute.STORAGE_FILE.equals(name)) {
                            writeCount.incrementAndGet();
                            if (failWrites.get()) return false;
                        }
                        return raw.write(name, text);
                    }
                    @Override public boolean delete(String name) { return raw.delete(name); }
                    @Override public List<String> list() { return raw.list(); }
                    @Override public Optional<byte[]> readBytes(String name) { return raw.readBytes(name); }
                    @Override public boolean writeBytes(String name, byte[] data) { return raw.writeBytes(name, data); }
                };
                return (SceneContext) java.lang.reflect.Proxy.newProxyInstance(
                        SceneContext.class.getClassLoader(),
                        new Class<?>[]{SceneContext.class},
                        (proxy, method, args) -> {
                            if (method.getReturnType() == SceneStorage.class) return counted;
                            try {
                                return method.invoke(ctx, args);
                            } catch (java.lang.reflect.InvocationTargetException e) {
                                throw e.getCause();
                            }
                        });
            }

            @Override public void enter(SceneContext ctx) { inner.enter(wrap(ctx)); }
            @Override public void update(SceneContext ctx) { inner.update(wrap(ctx)); }
            @Override public void draw(SceneContext ctx, SceneCanvas canvas) { inner.draw(wrap(ctx), canvas); }
        };
        host.open(ModContextTestAccess.ownedScene("boss-rush", () -> observed, boundary),
                new SceneServices(null, null, saveRoot, null, () -> { }, () -> { }, null, gameplay), width, 224);
        return host;
    }

    private ModSceneHost openScene(List<String> installed, AtomicReference<RunSpec> specOut,
                                   AtomicReference<RunHost> hostOut, int width) {
        var host = new ModSceneHost();
        var boundary = new ModFaultBoundary(Map.of(), new ModRuntimeFindingStore(),
                owners -> new ModStateSaveResult.Saved(), owners -> { });
        var gameplay = new SceneGameplay() {
            @Override public List<String> availableGames() { return installed; }
            @Override public RunHandle launch(RunSpec spec, RunHost runHost) {
                specOut.set(spec);
                hostOut.set(runHost);
                return new RunHandle() {
                    @Override public void retry() { }
                    @Override public void leave() { }
                    @Override public boolean isActive() { return true; }
                    @Override public void spectate(boolean active, int dx, int dy) { }
                };
            }
        };
        host.open(ModContextTestAccess.ownedScene("boss-rush", BossRushScene::new, boundary),
                new SceneServices(null, null, saveRoot, null, () -> { }, () -> { }, null, gameplay), width, 224);
        return host;
    }

    @Test void oversizedOriginalStillAllowsSavingCustomRoutes() throws java.io.IOException {
        var storage = ModStorageFactory.forOwner(saveRoot, "boss-rush");
        var dir = Files.createDirectories(saveRoot.resolve("mods/boss-rush"));
        var original = Files.write(dir.resolve(BossRushCustomRoute.STORAGE_FILE),
                new byte[SceneStorage.MAX_BINARY_BYTES + 1]);
        var fresh = BossRushCustomRoute.loadAll(storage);
        fresh.routes().put(BossRushSettings.Character.SONIC, List.of("GHZ"));
        assertTrue(fresh.save(storage));
        assertEquals(fresh.routes(), BossRushCustomRoute.loadAll(storage).routes());
        assertEquals(SceneStorage.MAX_BINARY_BYTES + 1, Files.size(original));

        // If even the recovery file exceeds the binary limit, leave it alone too.
        var recovery = Files.copy(original, dir.resolve(fresh.saveFile()), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        var another = BossRushCustomRoute.loadAll(storage);
        another.routes().put(BossRushSettings.Character.SONIC, List.of("MZ"));
        assertTrue(another.save(storage));
        assertEquals(another.routes(), BossRushCustomRoute.loadAll(storage).routes());
        assertEquals(SceneStorage.MAX_BINARY_BYTES + 1, Files.size(recovery));
        Files.delete(original);
        assertEquals(another.routes(), BossRushCustomRoute.loadAll(storage).routes());
    }

    @Test void unreadableRoutesSurviveEditingAnotherRunner() {
        var storage = ModStorageFactory.forOwner(saveRoot, "boss-rush");
        String file = BossRushCustomRoute.STORAGE_FILE;
        byte[] original = {'t','a','i','l','s','=','E','H','Z','\n',(byte) 0xff};
        assertTrue(storage.writeBytes(file, original));
        var config = SonicConfigurationService.createStandalone(saveRoot);
        config.setConfigValue(SonicConfiguration.CONTROLLER_ENABLED, true);
        var pad = new AtomicReference<>(connectedPad(-1));
        var input = new InputHandler(com.openggf.InputBindingFactory.supplier(config), pad::get);
        var host = openScene(List.of("s1", "s2"), new AtomicReference<>(), new AtomicReference<>(), 320);
        try {
            tapPad(host, input, pad, GLFW_GAMEPAD_BUTTON_DPAD_DOWN);
            tapPad(host, input, pad, GLFW_GAMEPAD_BUTTON_DPAD_LEFT);
            tapPad(host, input, pad, GLFW_GAMEPAD_BUTTON_X);
            tapPad(host, input, pad, GLFW_GAMEPAD_BUTTON_X);
            tapPad(host, input, pad, GLFW_GAMEPAD_BUTTON_A);
        } finally {
            host.close();
        }
        assertArrayEquals(original, storage.readBytes(file).orElseThrow());
        var recovered = BossRushCustomRoute.loadAll(storage);
        assertEquals(List.of("GHZ"), recovered.routes().get(BossRushSettings.Character.SONIC));
        byte[] damaged = {(byte) 0xff};
        assertTrue(storage.writeBytes(recovered.saveFile(), damaged));
        var fresh = BossRushCustomRoute.loadAll(storage);
        fresh.routes().put(BossRushSettings.Character.SONIC, List.of("MZ"));
        assertTrue(fresh.save(storage));
        assertEquals(fresh.routes(), BossRushCustomRoute.loadAll(storage).routes());
        assertArrayEquals(original, storage.readBytes(file).orElseThrow());
        assertTrue(storage.delete(file));
        assertEquals(fresh.routes(), BossRushCustomRoute.loadAll(storage).routes());
        assertTrue(storage.write(file, "tails=EHZ\n"));
        assertEquals(Map.of(BossRushSettings.Character.TAILS, List.of("EHZ")), BossRushCustomRoute.loadAll(storage).routes());
    }

    private static void tapKey(ModSceneHost host, InputHandler input, int key) {
        input.handleKeyEvent(key, GLFW_PRESS);
        input.refreshLogicalSnapshot();
        host.update(input);
        input.update();
        input.handleKeyEvent(key, GLFW_RELEASE);
        input.refreshLogicalSnapshot();
        host.update(input);
        input.update();
    }

    private static void tapPad(ModSceneHost host, InputHandler input,
                               AtomicReference<List<GamepadStateSource.DeviceState>> padHolder, int button) {
        padHolder.set(connectedPad(button));
        input.refreshLogicalSnapshot();
        host.update(input);
        input.update();
        padHolder.set(connectedPad(-1));
        input.refreshLogicalSnapshot();
        host.update(input);
        input.update();
    }

    private static List<GamepadStateSource.DeviceState> connectedPad(int button) {
        boolean[] buttons = new boolean[15];
        if (button >= 0) buttons[button] = true;
        return List.of(GamepadStateSource.DeviceState.connected(0, "Xbox Wireless Controller", buttons, 0, 0));
    }

    private static void assertDrawWithinBounds(ModSceneHost host, int width, int height) {
        host.draw(null, null);
        var frame = host.recordedFrame();
        assertFalse(frame.isEmpty());
        for (var op : frame) {
            assertTrue(op.x0() >= 0 && op.x1() <= width && op.y0() >= 0 && op.y1() <= height,
                    "draw op out of bounds: " + op + " in " + width + "x" + height);
        }
    }

    private static BossRushCustomRoute.Unit unit(List<BossRushCustomRoute.Unit> catalog, String id) {
        return catalog.stream().filter(u -> u.id().equals(id)).findFirst()
                .orElseThrow(() -> new AssertionError("Missing unit " + id));
    }

    private static void assertValidRoute(List<BossRushEncounter> route) {
        assertFalse(route.isEmpty());
        assertFalse(route.getFirst().linked());
        assertEquals(route.size(), route.stream().map(BossRushEncounter::id).distinct().count());
        for (int i = 1; i < route.size(); i++) {
            var prev = route.get(i - 1);
            var next = route.get(i);
            if (next.linked()) {
                assertEquals(prev.gameId(), next.gameId());
                assertEquals(prev.zone(), next.zone());
            } else {
                assertNotNull(prev.departure(), prev.id() + " needs a departure before " + next.id());
            }
        }
    }
}
