package com.openggf.game.sonic3k.events;

import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.Sonic3kLevelEventManager;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.runtime.S3kRuntimeStates;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestLbzDeathEggTerrain {
    @Test
    void boardingLedgeLosesSolidityBeforeDeathEggArtFinishes() {
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(Sonic3kZoneIds.ZONE_LBZ, 1)
                .startPosition((short) 0x3C60, (short) 0x600).startPositionIsCentre().build();
        var level = GameServices.level();
        var manager = (Sonic3kLevelEventManager) level.getObjectManager().getObjectServices().levelEventProvider();
        var events = manager.getLbzEvents();
        var state = S3kRuntimeStates.currentLbz(GameServices.zoneRuntimeRegistry()).orElseThrow();

        // Tails can balance here beside the Egg Mobile, with his feet at $0640.
        assertTrue(level.getChunkDescAt((byte) 0, 0x3BBD, 0x640).hasPrimarySolidity());
        int[] background = level.getCurrentLevel().getBlock(0xE0).saveState();
        fixture.camera().setX((short) 0x3BC0);
        fixture.camera().setY((short) 0x5A0);
        fixture.camera().setScrollLocked(true);
        events.update(1, 0);
        assertTrue(state.isDeathEggTerrainSwapQueued());
        for (int i = 0; i < 180 && level.getChunkDescAt((byte) 0, 0x3BBD, 0x640).hasPrimarySolidity(); i++) {
            fixture.stepIdleFrames(1);
        }
        assertFalse(state.isDeathEggTerrainSwapApplied(), "the art modules are still loading");
        assertFalse(level.getChunkDescAt((byte) 0, 0x3BBD, 0x640).hasPrimarySolidity(),
                "the direct Kos writes must remove the boarding ledge independently of the pattern load");
        assertArrayEquals(background, level.getCurrentLevel().getBlock(0xE0).saveState(),
                "a redraw must not combine Death Egg definitions with the old patterns");

        // A rewind between the two transfers has only art and block handles left.
        byte[] duringLoad = events.captureLbzState();
        events.restoreLbzState(duringLoad);
        events.discardHardwareWorkFacadesAfterRewind();
        assertArrayEquals(duringLoad, events.captureLbzState());
        for (int i = 0; i < 180 && !state.isDeathEggTerrainSwapApplied(); i++) {
            fixture.stepIdleFrames(1);
        }
        assertTrue(state.isDeathEggTerrainSwapApplied());
        assertFalse(java.util.Arrays.equals(background, level.getCurrentLevel().getBlock(0xE0).saveState()));
    }
}
