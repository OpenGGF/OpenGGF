package com.openggf.game.sonic2.objects;

import com.openggf.data.RomByteReader;
import com.openggf.game.GameServices;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.sprites.playable.Sonic;
import com.openggf.sprites.playable.Tails;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_2)
class TestArzBubblePartners {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void tailsCanInhaleAloneOrWithTheLeader(boolean shared) throws Exception {
        var lead = new Sonic("sonic", (short) 0, (short) 0);
        var partner = new Tails("tails", (short) 0, (short) 0);
        var bubble = new BubbleObjectInstance(0xF99, 0x58A, 2, 0);
        bubble.setServices(new TestObjectServices()
                .withRomReader(RomByteReader.fromRom(GameServices.rom().getRom()))
                .withSidekicks(List.of(partner)));
        for (int tick = 0; tick < 60; tick++) bubble.update(tick, lead);
        assertFalse(bubble.wasBreathed());
        partner.setInWater(true);
        partner.setRolling(true);
        partner.setCentreX((short) 0xF99);
        partner.setCentreY((short) 0x572);
        partner.setXSpeed((short) 0x100);
        if (shared) {
            lead.setObjectControlled(true);
            lead.setObjectControlAllowsCpu(true); // Low bits only, bit 7 clear.
            lead.setInWater(true);
            lead.setCentreX((short) 0xF99);
            lead.setCentreY((short) 0x572);
        }
        bubble.update(60, lead);
        assertTrue(bubble.wasBreathed());
        assertEquals(0x23, partner.getMoveLockTimer());
        assertEquals(0, partner.getXSpeed());
        assertTrue(partner.getRolling());
        assertEquals(shared ? 0x23 : 0, lead.getMoveLockTimer());
    }
}
