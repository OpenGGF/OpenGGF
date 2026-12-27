package com.openggf.game.titlecard;

import com.openggf.game.ZoneRegistry;
import com.openggf.game.internal.NamedAct;
import com.openggf.level.LevelDescriptor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TestOwnTitleArt {
    private record Stock(int levelIndex, int startX, int startY) implements LevelDescriptor { }
    private record Own(int levelIndex, int startX, int startY, String actName) implements LevelDescriptor, NamedAct { }

    @Test
    void actsThatShareANameAreNumberedAndOthersStandAlone() {
        var zones = mock(ZoneRegistry.class);
        when(zones.getZoneCount()).thenReturn(2);
        when(zones.getLevelDataForZone(0)).thenReturn(List.of(new Stock(0, 0, 0)));
        var acts = new ArrayList<LevelDescriptor>();
        for (String name : List.of("Hill", "Hill", "Cave", "Hill")) acts.add(new Own(acts.size(), 0, 0, name));
        when(zones.getLevelDataForZone(1)).thenReturn(acts);
        assertNull(OwnActTitle.of(zones, 0, 0), "a stock act keeps the ROM's card");
        assertNull(OwnActTitle.of(zones, 1, 4));
        assertNull(OwnActTitle.of(null, 0, 0));
        assertEquals(List.of(new OwnActTitle("Hill", 1), new OwnActTitle("Hill", 2), new OwnActTitle("Cave", 0),
                new OwnActTitle("Hill", 3)), java.util.stream.IntStream.range(0, 4).mapToObj(act -> OwnActTitle.of(zones, 1, act)).toList());
    }

    /** 256 pixels are the narrowest line of the three cards. */
    @ParameterizedTest
    @ValueSource(strings = {"A", "The Very Long Name of a Level That Never Seems to End", "Donaudampfschifffahrtsgesellschaft",
            "Donaudampfschifffahrtsgesellschaftskapitänsmützenabzeichen", "とてもとてもとてもとてもとてもとてもながいなまえ"})
    void aNameOfAnyLengthFitsItsLines(String name) {
        for (var style : List.of(new OwnTitleArt.Style(2, 256, 24, false, 15, 2, 6, 1, 0),
                new OwnTitleArt.Style(3, 256, 32, false, 20, 2, 1, 0, 15))) {
            var art = OwnTitleArt.of(name, style, OwnTitleArt.Letters.NONE);
            assertTrue(art.width() > 0 && art.width() <= 257, name + " takes " + art.width());
            assertTrue(art.tileCount() > 0);
        }
    }
}
