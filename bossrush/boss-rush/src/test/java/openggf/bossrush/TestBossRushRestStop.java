package openggf.bossrush;

import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PhysicalInput;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.run.RunHost;
import com.openggf.mods.scene.SceneButtons;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import com.openggf.mods.scene.SceneGameplay;
import com.openggf.mods.scene.SceneStorage;
import com.openggf.mods.ui.MenuTheme;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestBossRushRestStop {
    private final RunHandle handle = mock(RunHandle.class);
    private final BossRushRestStop stop = new BossRushRestStop(BossRushSettings.RestStopSupplies.RESTOCK,
            BossRushRestStop.Stock.full(), false, BossRushSettings.Carry.ALL);

    @Test
    void setupMenuCyclesPitStopsAndFitsNineRowsAboveFooter() {
        var scene = new BossRushScene();
        var ctx = mock(SceneContext.class);
        var gameplay = mock(SceneGameplay.class);
        var storage = mock(SceneStorage.class);
        when(ctx.gameplay()).thenReturn(gameplay);
        when(ctx.storage()).thenReturn(storage);
        when(ctx.physicalInput()).thenReturn(PhysicalInput.neutral());
        when(ctx.buttonLabel(any(), anyBoolean())).thenReturn(Optional.empty());
        when(ctx.input()).thenReturn(LogicalInputSnapshot.neutral());
        when(gameplay.availableGames()).thenReturn(List.of("s2"));
        when(storage.read(anyString())).thenReturn(Optional.empty());
        when(storage.list()).thenReturn(List.of());
        var launched = ArgumentCaptor.forClass(RunHost.class);
        when(gameplay.launch(any(), launched.capture())).thenReturn(handle);

        scene.enter(ctx);

        // Draw at native 320x224 and verify every focus band stays above the footer.
        var canvas = mock(SceneCanvas.class);
        when(canvas.width()).thenReturn(320);
        when(canvas.height()).thenReturn(224);
        when(canvas.textWidth(anyString())).thenAnswer(inv -> inv.getArgument(0, String.class).length() * 6);
        doAnswer(inv -> {
            int y = inv.getArgument(1);
            int h = inv.getArgument(3);
            int colour = inv.getArgument(4);
            if (colour == MenuTheme.FOCUS_FILL) {
                assertTrue(y >= MenuTheme.BODY_TOP, "focus band starts below header");
                assertTrue(y + h < MenuTheme.FOOTER_Y, "focus band clears footer: " + (y + h));
            }
            return null;
        }).when(canvas).fill(anyInt(), anyInt(), anyInt(), anyInt(), anyInt());
        scene.draw(ctx, canvas);

        // Move up 3 rows from Start run (row 8) to Pit stops (row 5), then cycle Right -> Off -> Every boss -> Every 2nd boss.
        press(scene, ctx, SceneButtons.UP, 3);
        press(scene, ctx, SceneButtons.RIGHT, 1); // Every 3rd boss -> Off
        scene.draw(ctx, canvas);
        press(scene, ctx, SceneButtons.RIGHT, 1); // Off -> Every boss
        press(scene, ctx, SceneButtons.RIGHT, 1); // Every boss -> Every 2nd boss
        press(scene, ctx, SceneButtons.DOWN, 3);  // Back to Start run (row 8)

        when(ctx.input()).thenReturn(LogicalInputSnapshot.neutral().withMenuPolicy(true, false));
        scene.update(ctx);
        var run = assertInstanceOf(BossRushRun.class, launched.getValue());
        assertEquals(BossRushSettings.PitStops.EVERY_2ND, run.settings().pitStops());
    }

    private static void press(BossRushScene scene, SceneContext ctx, int button, int times) {
        for (int i = 0; i < times; i++) {
            when(ctx.buttonRepeated(anyInt())).thenAnswer(inv -> inv.getArgument(0, Integer.class) == button);
            scene.update(ctx);
        }
        when(ctx.buttonRepeated(anyInt())).thenReturn(false);
    }

    @Test
    void ordinaryExitKeepsVisibleBoxesAndPendingContentsButAllowsAJumpOut() {
        at(BossRushRestStop.EXIT_X - 1, true);
        stop.stockRoom(handle);
        stop.update(handle, false);
        assertFalse(stop.continued());
        verify(handle, never()).setPlayerLoadout(anyInt(), any());
        at(BossRushRestStop.EXIT_X, false);
        stop.update(handle, false);
        assertFalse(stop.continued(), "the platforms and shells are still visible");
        when(handle.runwayStop()).thenReturn(new RunHandle.StopView(-319, 170, 479, false, null));
        stop.update(handle, false);
        assertFalse(stop.continued(), "the last column is still visible");
        when(handle.runwayStop()).thenReturn(new RunHandle.StopView(-320, 170, 480, false, null));
        when(handle.runwayRewardPending()).thenReturn(true, false);
        stop.update(handle, false);
        assertFalse(stop.continued(), "a rising icon still owes its reward");
        verify(handle, never()).closeRunwayStop();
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
