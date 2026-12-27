package com.openggf.game.sonic2.titlecard;

import com.openggf.data.RomManager;
import com.openggf.game.GameServices;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

class TestTitleRetry {
    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void firstRequestWithoutArtDoesNotSuppressTheZoneLettersOnRetry() {
        var card = new TitleCardManager();
        var unavailable = mock(RomManager.class);
        try (var services = mockStatic(GameServices.class)) {
            services.when(GameServices::rom).thenReturn(unavailable);
            card.prepareLevelDisplayArt(3);
        }
        int missingZone = card.capture().lastLoadedZone();
        card.prepareLevelDisplayArt(3);
        var loaded = card.capture();
        assertTrue(loaded.artLoaded());
        assertEquals(3, loaded.lastLoadedZone());

        // Zone-specific letters start at $5DE, relative to the base art at $580.
        var tiles = loaded.combinedPatterns();
        int pixels = 0;
        for (int i = 0x5DE - 0x580; i < tiles.length; i++) {
            for (int y = 0; y < 8; y++) {
                for (int x = 0; x < 8; x++) {
                    if (tiles[i].getPixel(x, y) != 0) pixels++;
                }
            }
        }
        assertTrue(pixels > 0, "the title must contain the zone-specific letters");
        assertEquals(-1, missingZone);
    }
}
