package com.openggf.level;

import com.openggf.game.GameServices;
import com.openggf.game.internal.BackgroundRowLayout;
import com.openggf.game.sonic1.Sonic1Level;
import com.openggf.game.sonic1.Sonic1ZoneFeatureProvider;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_1)
class TestLevelTilemapManagerSonic1Background {
    @Test
    void wideGreenHillWindowOnlyBuildsTheRowsSampledByTheFullLayout() throws Exception {
        HeadlessTestFixture.builder().withZoneAndAct(0, 0).build();
        var stock = (Sonic1Level) GameServices.level().getCurrentLevel();
        assertEquals(8, stock.getLayerHeightBlocks(1), "world lookups retain the native layout");
        // Exercise the layout path used outside the native-width retained plane.
        var features = new Sonic1ZoneFeatureProvider();
        var geometry = LevelGeometry.forLevel(stock);
        LevelTilemapManager.BlockLookup lookup = (layer, x, y) ->
                LevelLayoutLookup.blockAt(stock, geometry, false, layer, x, y);
        var tiles = new LevelTilemapManager(geometry, GameServices.graphics(), null);
        tiles.setCurrentBgPeriodWidth(8192);
        tiles.ensureBackgroundTilemapData(lookup, features, 0, null, false);
        assertEquals(32, tiles.getBackgroundTilemapHeightTiles());
        assertEquals(1024 * 32 * 4, tiles.getBackgroundTilemapData().length);
        tiles.requestBgWindowBaseX(16);
        tiles.ensureBackgroundTilemapData(lookup, features, 0, null, false);
        assertEquals(1, tiles.bgIncrementalShiftCount);

        // Keep the ROM row addressing but omit the storage optimization.
        class FullLayout extends DelegatingLevel implements BackgroundRowLayout {
            FullLayout() { super(stock); }
            @Override public int backgroundLayoutX(int x, int y, int width) {
                return stock.backgroundLayoutX(x, y, width);
            }
        }
        var full = new LevelTilemapManager(LevelGeometry.forLevel(new FullLayout()), GameServices.graphics(), null);
        full.setCurrentBgPeriodWidth(8192);
        full.setBgTilemapBaseX(16);
        full.ensureBackgroundTilemapData(lookup, features, 0, null, false);
        assertEquals(256, full.getBackgroundTilemapHeightTiles());
        assertEquals(32, full.getBackgroundVdpWrapHeightTiles());
        assertEquals(full.getBackgroundVdpWrapHeightTiles(), tiles.getBackgroundVdpWrapHeightTiles());
        assertArrayEquals(Arrays.copyOf(full.getBackgroundTilemapData(), 1024 * 32 * 4),
                tiles.getBackgroundTilemapData());
    }

    @Test
    void springYardDoesNotRepeatTheTopOfTheLayoutBelowItsSecondRow() throws Exception {
        HeadlessTestFixture.builder().withZoneAndAct(2, 2).build();
        var level = GameServices.level();
        level.ensureBackgroundTilemapData();
        assertEquals(256, level.tilemapManager.getBackgroundTilemapHeightTiles());
        assertEquals(0, level.tilemapManager.getBackgroundVdpWrapHeightTiles());
        assertEquals(0, level.getCurrentLevel().getMap().getValue(1, 0, 2));
    }
}
