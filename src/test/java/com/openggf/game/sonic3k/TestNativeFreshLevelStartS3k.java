package com.openggf.game.sonic3k;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.LevelStartPosition;
import com.openggf.game.ZoneRegistry;
import com.openggf.game.internal.DeferredLevelFixedObjectInstallation;
import com.openggf.game.patch.DelegatingGameModule;
import com.openggf.game.session.SessionManager;
import com.openggf.mods.code.ModBackedGamePatch;
import com.openggf.mods.code.ModContextTestAccess;
import com.openggf.mods.code.ModZoneRegistry;
import com.openggf.mods.code.PreparedModZone;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.SharedLevel;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/** Fresh launch relocation is distinct from native death and checkpoint reentry. */
@RequiresRom(SonicGame.SONIC_3K)
class TestNativeFreshLevelStartS3k {
    private SharedLevel bootstrap;

    @AfterEach void cleanup() {
        if (bootstrap != null) bootstrap.dispose();
        SonicConfigurationService.getInstance().clearSessionOverrides();
    }

    @Test void bothDeathLoadPathsSkipFreshEntryAndExplicitFullRestartCanReenter() throws Exception {
        bootstrap = SharedLevel.load(SonicGame.SONIC_3K, 7, 0);
        var config = SonicConfigurationService.getInstance();
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
        var queries = new AtomicInteger();
        var module = new DelegatingGameModule(GameServices.module(), "test-native-entry") {
            @Override public Optional<LevelStartPosition> freshLevelStartPosition(int zone, int act) {
                assertEquals(7, zone); assertEquals(0, act); queries.incrementAndGet();
                return Optional.of(new LevelStartPosition(0x1D30, 0x1A8));
            }
        };
        SessionManager.clear();
        GameModuleRegistry.setCurrent(module);
        TestEnvironment.activeGameplayMode();
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(7, 0).withFreshLevelStartLifecycle().build();
        var level = fixture.gameplayMode().getLevelManager();
        // The fixture performs a second cold camera initialization after loading.
        // Observe the actual production load boundary directly, before any such resnap.
        level.loadCurrentLevel();
        assertInstanceOf(Sonic3kLevel.class, level.getCurrentLevel());
        assertEquals(0x1D30, fixture.sprite().getCentreX());
        assertEquals(0x1C90, fixture.camera().getX(), "the first camera already frames the admitted centre");
        assertEquals(0x148, fixture.camera().getY());
        assertEquals(2, queries.get());
        com.openggf.level.LevelCameraInitialization.recenterPositionedEntry(level);
        assertEquals(0x1C90, fixture.camera().getX(), "positioned recenter does not reapply a cold intro focus");

        level.restartCurrentLevelAfterDeath();
        assertEquals(2, queries.get(), "Level-routine death reentry retains the native start");
        assertNotEquals(0x1D30, fixture.sprite().getCentreX());
        assertEquals(0xC0, fixture.camera().getX(), "native death keeps the stock MHZ intro focus");
        int nativeStart = fixture.sprite().getCentreX();
        level.respawnPlayer();
        assertEquals(2, queries.get(), "no-title death respawn also retains the native start");
        assertEquals(nativeStart, fixture.sprite().getCentreX());

        level.loadCurrentLevel(com.openggf.game.LevelLoadMode.FULL, false);
        assertEquals(2, queries.get(), "results backdrop/current-state reload is not a fresh launch");
        assertEquals(nativeStart, fixture.sprite().getCentreX());

        level.loadCurrentLevel();
        assertEquals(3, queries.get(), "a deliberate full restart can apply fresh-entry selection");
        assertEquals(0x1D30, fixture.sprite().getCentreX());
        assertEquals(0x1C90, fixture.camera().getX(), "an explicit fresh restart retains its first camera focus");
        var checkpoint = assertInstanceOf(com.openggf.game.CheckpointState.class, level.getCheckpointState());
        checkpoint.saveCheckpoint(2, 0x1D60, 0x1A8, false);
        level.restartCurrentLevelAfterDeath();
        assertEquals(3, queries.get());
        assertEquals(0x1D60, fixture.sprite().getCentreX(), "physical checkpoint position retains authority");
        assertEquals(0x1CC0, fixture.camera().getX(), "native checkpoint recomputes camera from its restored centre");
    }

    @Test
    void addedZoneKeepsTheNativeFixedSlotsAfterTheTitleCardPrefix() {
        var stock = new Sonic3kGameModule();
        var objects = new ModBackedGamePatch(ModContextTestAccess.freezeWithObject(
                "example", "s3k", "extra", (spawn, registry) -> null)).apply(stock, null);
        var zone = new PreparedModZone("other", "extra", null, null, null, "EXTRA", 0x400, 0x40, 0, 0);
        var zones = ModZoneRegistry.decorate(stock.getZoneRegistry(), List.of(zone));
        var module = new DelegatingGameModule(objects, "zone") {
            @Override public ZoneRegistry getZoneRegistry() { return zones; }
        };
        TestEnvironment.configureGameModuleFixture(module);
        try {
            var registry = module.createObjectRegistry();
            var fixed = assertInstanceOf(DeferredLevelFixedObjectInstallation.class, registry);
            var title = ((Sonic3kLevelInitProfile) stock.getLevelInitProfile()).freshTitleCardSst();
            title.beginPrefixOnly();
            registry.installFixedSstObjects(Sonic3kZoneIds.ZONE_MHZ, 0,
                    (slot, factory) -> fail("Slot " + slot + " installed during the prefix"));
            assertTrue(fixed.defersFixedLevelObjects());
            var slots = new java.util.ArrayList<Integer>();
            fixed.installDeferredFixedLevelObjects(Sonic3kZoneIds.ZONE_MHZ, 0, (slot, factory) -> {
                slots.add(slot);
                return null;
            });
            assertEquals(List.of(4), slots);
            assertFalse(fixed.defersFixedLevelObjects());
        } finally {
            TestEnvironment.resetAll();
        }
    }

    @Test
    void nativeMhzEntryReachesReadinessThroughOrdinaryOwnerPumps() {
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 0)
                .withSkippedZoneIntro().build();
        var coordinator = com.openggf.game.GameServices.runtimeArtCoordinator();
        for (int row = 0; row < 1200 && !coordinator.levelEntryArtReady(); row++) {
            fixture.stepFrame(false, false, false, false, false);
        }
        assertTrue(coordinator.levelEntryArtReady());
        var nativeProvider = (Sonic3kObjectArtProvider) GameModuleRegistry.getCurrent().getObjectArtProvider();
        assertTrue(nativeProvider.levelEntryArtReady());
        assertNotNull(nativeProvider.getSheet("mhz_mushmeanie"), "the native resident mapping remains ROM-backed");
    }
}
