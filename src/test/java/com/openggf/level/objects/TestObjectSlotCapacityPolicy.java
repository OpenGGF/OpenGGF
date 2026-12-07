package com.openggf.level.objects;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.session.GameplayRunPolicy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static com.openggf.configuration.SonicConfiguration.OBJECT_SLOT_CAPACITY;
import static com.openggf.configuration.SonicConfiguration.WIDESCREEN_DRAW_MODE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TestObjectSlotCapacityPolicy {
    @ParameterizedTest
    @CsvSource({"AUTO,320,EDGE,0", "AUTO,800,EDGE,128", "AUTO,800,NATIVE,0",
            "ROM,800,EDGE,0", "EXTENDED,320,NATIVE,128"})
    void selectsCapacityAtLevelLoad(String mode, int width, String draw, int expected) {
        var services = mock(ObjectServices.class);
        var configuration = mock(SonicConfigurationService.class);
        when(services.configuration()).thenReturn(configuration);
        when(configuration.getString(OBJECT_SLOT_CAPACITY)).thenReturn(mode);
        when(configuration.getString(WIDESCREEN_DRAW_MODE)).thenReturn(draw);
        assertEquals(expected, ObjectSlotCapacityPolicy.resolve(services, width).overflowSlots());
    }

    @Test
    void timeAttackAndCompetitionForceRomCapacity() {
        var services = mock(ObjectServices.class);
        var configuration = mock(SonicConfigurationService.class);
        when(services.configuration()).thenReturn(configuration);
        when(configuration.getString(OBJECT_SLOT_CAPACITY)).thenReturn("EXTENDED");
        when(services.runPolicy()).thenReturn(GameplayRunPolicy.isolatedAct(), GameplayRunPolicy.competition());
        assertEquals(ObjectSlotCapacityPolicy.ROM, ObjectSlotCapacityPolicy.resolve(services, 800));
        assertEquals(ObjectSlotCapacityPolicy.ROM, ObjectSlotCapacityPolicy.resolve(services, 800));
    }

    @Test
    void afterCurrentSearchReachesOverflowOnlyWhenTheNativeSearchFails() {
        var layout = ObjectSlotLayout.SONIC_3K;
        var rom = new SlotAllocator(layout, SlotEmptyPredicate.ROUTINE_POINTER);
        var extended = new SlotAllocator(layout, SlotEmptyPredicate.ROUTINE_POINTER, 2);
        int lastDynamic = layout.lastDynamicSlotExclusive() - 1;
        assertEquals(lastDynamic, rom.allocateAfter(lastDynamic - 1));
        assertEquals(lastDynamic, extended.allocateAfter(lastDynamic - 1));
        assertEquals(-1, rom.allocateAfter(lastDynamic));
        assertEquals(layout.processSlotCount(), extended.allocateAfter(lastDynamic));
        assertEquals(layout.firstDynamicSlot(), extended.allocate(), "plain allocation still prefers the native range");
        assertEquals(layout.processSlotCount() + 1, extended.allocateAfter(layout.processSlotCount()));
        assertEquals(-1, extended.allocateAfter(lastDynamic));
    }
}
