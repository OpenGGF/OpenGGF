package com.openggf.game;

import com.openggf.data.Rom;
import com.openggf.game.sonic1.Sonic1GameModule;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.sonic2.kis2.Kis2GamePatch;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TestStockGameModuleProviderIdentity {
    @ParameterizedTest
    @EnumSource(value = GameId.class, names = {"S1", "S2", "S3K", "SCD"})
    void stockProviderQueriesReuseTheRuntimeInstances(GameId game) {
        GameModule module = GameModuleRegistry.createStockModule(game);
        assertSame(module.getPhysicsProvider(), module.getPhysicsProvider(), "physics");
        assertSame(module.getScrollHandlerProvider(), module.getScrollHandlerProvider(), "scroll");
        assertSame(module.getWaterDataProvider(), module.getWaterDataProvider(), "water");
        assertSame(module.getObjectArtProvider(), module.getObjectArtProvider(), "object art");
        assertSame(module.getRomOffsetProvider(), module.getRomOffsetProvider(), "ROM offsets");
        assertSame(module.getZoneArtProvider(), module.getZoneArtProvider(), "zone art");
        assertSame(module.getModLevelSettingsProvider(), module.getModLevelSettingsProvider(), "level settings");
        assertSame(module.getModZoneAdapter(), module.getModZoneAdapter(), "mod zones");
        assertSame(module.getTitlePreviewProvider(), module.getTitlePreviewProvider(), "title preview");
        assertSame(module.getSaveSnapshotProvider(), module.getSaveSnapshotProvider(), "save capture");
    }

    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void sonic1ReplacesLevelArtAndFeaturesOnFreshAssemblyAndScrollOnSessionReset() throws Exception {
        var module = new Sonic1GameModule();
        var rom = TestEnvironment.currentRom();
        module.createGame(rom);
        var scroll = module.getScrollHandlerProvider();
        scroll.load(rom);
        var firstHandler = scroll.getHandler(0);
        var physics = module.getPhysicsProvider();
        var water = module.getWaterDataProvider();
        var features = module.getZoneFeatureProvider();
        var art = module.getObjectArtProvider();
        assertSame(features, module.getZoneFeatureProvider());
        assertSame(art, module.getObjectArtProvider());

        module.createGame(rom);
        assertNotSame(features, module.getZoneFeatureProvider(), "the new level owns fresh zone features");
        assertNotSame(art, module.getObjectArtProvider(), "same-ROM reload must discard the level art cache");
        assertSame(scroll, module.getScrollHandlerProvider(), "one parallax owner across level loads");
        assertSame(firstHandler, scroll.getHandler(0));

        scroll.load(rom);
        assertNotSame(firstHandler, scroll.getHandler(0), "a new parallax owner needs fresh handlers");
        assertSame(scroll, module.getScrollHandlerProvider());

        module.resetModuleScopedState();
        var newScroll = module.getScrollHandlerProvider();
        assertNotSame(scroll, newScroll, "the next parallax owner starts with new handlers");
        assertSame(newScroll, module.getScrollHandlerProvider());
        assertSame(physics, module.getPhysicsProvider());
        assertSame(water, module.getWaterDataProvider());
    }

    @Test
    void sonic1DoesNotPublishHandlersAfterAFailedReload() throws Exception {
        var scroll = new Sonic1GameModule().getScrollHandlerProvider();
        scroll.load(null);
        assertNotNull(scroll.getHandler(0));

        try (var closedRom = new Rom()) {
            assertThrows(IllegalStateException.class, () -> scroll.load(closedRom));
        }
        assertNull(scroll.getHandler(0));
    }

    @Test
    void knucklesInSonic2ReplacesTheScrollProviderOnSessionReset() {
        var module = new Kis2GamePatch().apply(new Sonic2GameModule(), null);
        var scroll = module.getScrollHandlerProvider();

        module.resetModuleScopedState();

        assertNotSame(scroll, module.getScrollHandlerProvider());
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void sonic2ReplacesTheOffsetProviderWhenTheRomRevisionBecomesKnown() throws Exception {
        var module = new Sonic2GameModule();
        var unbound = module.getRomOffsetProvider();
        module.bindRetailRom(TestEnvironment.currentRom());
        var bound = module.getRomOffsetProvider();
        assertNotSame(unbound, bound);
        assertSame(bound, module.getRomOffsetProvider());
    }
}
