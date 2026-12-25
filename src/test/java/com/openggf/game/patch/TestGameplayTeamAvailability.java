package com.openggf.game.patch;

import com.openggf.game.GameStateManager;
import com.openggf.game.save.RuntimeSaveCapture;
import com.openggf.game.save.RuntimeSaveContext;
import com.openggf.game.save.SaveManager;
import com.openggf.game.save.SaveReason;
import com.openggf.game.save.SaveSessionContext;
import com.openggf.game.sonic3k.dataselect.S3kSaveSnapshotProvider;
import com.openggf.game.save.SelectedTeam;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.level.LevelManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TestGameplayTeamAvailability {

    @Test
    void unavailableMainCharacterIsReplacedWithStockSonic() {
        SaveSessionContext context = SaveSessionContext.forSlot("s2", 1,
                new SelectedTeam("knuckles", List.of()), 0, 0);

        SaveSessionContext sanitized = GameplayTeamAvailability.sanitizeForLaunch(
                context, "s2", List.of("sonic", "tails"));

        assertEquals("sonic", sanitized.selectedTeam().mainCharacter());
        assertEquals(1, sanitized.activeSlot().orElseThrow());
    }

    @Test
    void sonicCdDonorFallbackKeepsTheOriginalTeamOnDisk(@TempDir Path root) throws Exception {
        var saves = new SaveManager(root);
        var snapshots = new S3kSaveSnapshotProvider();
        var original = SaveSessionContext.forSlot("s3k", 1,
                new SelectedTeam("knuckles", List.of("tails")), 2, 0);
        original.requestSave(SaveReason.NEW_SLOT_START, RuntimeSaveContext.forNewGame(original), snapshots, saves);
        var launched = GameplayTeamAvailability.sanitizeForLaunch(original, "s3k", List.of("sonic"));
        assertEquals(new SelectedTeam("sonic", List.of()), launched.selectedTeam());

        var mode = mock(GameplayModeContext.class);
        var level = mock(LevelManager.class);
        when(mode.getLevelManager()).thenReturn(level);
        when(mode.getGameStateManager()).thenReturn(new GameStateManager());
        when(level.getCurrentZone()).thenReturn(3);
        launched.requestSaveAsync(SaveReason.PROGRESSION_SAVE, RuntimeSaveCapture.capture(mode, launched),
                snapshots, saves);
        saves.flushPendingWrites();
        var stored = new SaveManager(root).readSlotSummary("s3k", 1).payload();
        assertEquals(original.selectedTeam().mainCharacter(), stored.get("mainCharacter"));
        assertEquals(original.selectedTeam().sidekicks(), stored.get("sidekicks"));
    }

    @Test
    void availableTeamPassesThroughUnchanged() {
        SaveSessionContext context = SaveSessionContext.forSlot("s2", 1,
                new SelectedTeam("knuckles", List.of("tails")), 0, 0);

        assertSame(context, GameplayTeamAvailability.sanitizeForLaunch(
                context, "s2", List.of("sonic", "tails", "knuckles")));
    }

    @Test
    void unavailableSidekicksAreDroppedWithoutRewritingOtherContextState() {
        SaveSessionContext context = SaveSessionContext.noSave("s2",
                new SelectedTeam("sonic", List.of("knuckles", "tails")), 3, 1);
        context.markClear();

        SaveSessionContext sanitized = GameplayTeamAvailability.sanitizeForLaunch(
                context, "s2", List.of("sonic", "tails"));

        assertEquals(List.of("tails"), sanitized.selectedTeam().sidekicks());
        assertEquals(3, sanitized.startZone());
        assertEquals(1, sanitized.startAct());
        assertEquals(true, sanitized.isClear());
    }
}
