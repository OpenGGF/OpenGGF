package openggf.bossrush;

import com.openggf.mods.run.RunHandle;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestBossRushRestStop {
    private final RunHandle handle = mock(RunHandle.class);
    private final BossRushRestStop stop = new BossRushRestStop(BossRushSettings.RestStopSupplies.RESTOCK,
            BossRushRestStop.Stock.full(), false, BossRushSettings.Carry.ALL);

    @Test
    void onlyTheRightEdgeCanReleaseTheStop() {
        at(BossRushRestStop.EXIT_X - 1, true);
        stop.stockRoom(handle);
        stop.update(handle, false);
        assertFalse(stop.continued());
        verify(handle, never()).setPlayerLoadout(anyInt(), any());
        at(BossRushRestStop.EXIT_X, false);
        stop.update(handle, false);
        assertTrue(stop.continued());
        verify(handle).closeRunwayStop();
    }

    @Test
    void linkedScriptWaitsForTheRoomToPassAndTheRunnerToLand() {
        at(BossRushRestStop.EXIT_X, true);
        stop.stockRoom(handle);
        stop.update(handle, true);
        assertFalse(stop.continued());
        when(handle.runwayStop()).thenReturn(new RunHandle.StopView(-320, 170, 480, false, null));
        stop.update(handle, true);
        assertFalse(stop.continued());
        when(handle.runwayStop()).thenReturn(new RunHandle.StopView(-320, 170, 480, true, null));
        stop.update(handle, true);
        assertTrue(stop.continued());
    }

    private void at(int x, boolean grounded) {
        when(handle.runwayStop()).thenReturn(new RunHandle.StopView(53, 170, x, grounded, null));
    }
}
