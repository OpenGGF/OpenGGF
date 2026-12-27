package com.openggf.game.sonic2;

import com.openggf.game.sonic2.scroll.Sonic2ZoneConstants;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.Level;
import com.openggf.level.Pattern;
import com.openggf.level.objects.ObjectSpriteSheet;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestArtReload {
    @Test
    void refreshingLevelArtAllocatesOnlyTheReplacementBarrier() throws Exception {
        var provider = new Sonic2ObjectArtProvider();
        var loader = mock(Sonic2ObjectArt.class);
        var level = mock(Level.class);
        var art = Sonic2ObjectArtProvider.class.getDeclaredField("artLoader");
        art.setAccessible(true);
        art.set(provider, loader);
        var oldSheet = new ObjectSpriteSheet(new Pattern[]{new Pattern()}, List.of(), 0, 1);
        var replacement = new ObjectSpriteSheet(new Pattern[]{new Pattern(), new Pattern()}, List.of(), 0, 1);
        when(loader.loadMtzBarrierSheet(level)).thenReturn(oldSheet, replacement);
        provider.registerLevelTileArt(level, Sonic2ZoneConstants.ROM_ZONE_MTZ);
        provider.registerLevelTileArt(level, Sonic2ZoneConstants.ROM_ZONE_MTZ);
        assertSame(replacement, provider.getSheet(Sonic2ObjectArtKeys.BARRIER));
        assertEquals(102, provider.ensurePatternsCached(mock(GraphicsManager.class), 100));
    }
}
