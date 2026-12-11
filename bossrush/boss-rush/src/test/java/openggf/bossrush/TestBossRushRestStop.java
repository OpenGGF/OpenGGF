package openggf.bossrush;

import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.mods.run.RunHandle;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static com.openggf.control.InputActionMasks.ACTION_A;
import static com.openggf.control.InputActionMasks.ACTION_C;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_DOWN;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class TestBossRushRestStop {
    private final RunHandle handle = mock(RunHandle.class);

    @Test
    void heldDirectionsLeaveTheLatestSplitAndContinueSelectedUntilRepressed() {
        int held = INPUT_RIGHT | INPUT_DOWN;
        var opening = PlayerInputState.of(held, held, 0, 0, false, false);
        var card = new BossRushRestStop(BossRushSettings.RestStopSupplies.RESTOCK, 3, BossRushRestStop.Stock.full());

        card.update(menuInput(opening), handle);
        card.update(menuInput(opening), handle);
        assertEquals(2, card.splitIndex(), "Right held at opening leaves the newest split selected");
        assertEquals(BossRushRestStop.Choice.CONTINUE, card.selected(), "Down held at opening leaves focus alone");

        card.update(LogicalInputSnapshot.neutral(), handle);
        var right = PlayerInputState.of(INPUT_RIGHT, INPUT_RIGHT, 0, 0, false, false);
        card.update(menuInput(right), handle);
        assertEquals(0, card.splitIndex(), "a fresh Right press wraps to the first split");
        assertEquals(BossRushRestStop.Choice.CONTINUE, card.selected());
    }

    @ParameterizedTest
    @ValueSource(ints = {ACTION_A, ACTION_C, 0})
    void heldConfirmWaitsForReleaseAndAnotherPress(int action) {
        boolean start = action == 0;
        var confirm = PlayerInputState.of(0, 0, action, action, start, start);
        var card = new BossRushRestStop(BossRushSettings.RestStopSupplies.RESTOCK, 3, BossRushRestStop.Stock.full());

        assertFalse(card.update(menuInput(confirm), handle));
        assertFalse(card.update(menuInput(confirm), handle));
        assertFalse(card.continued(), "the opening confirm edge belongs to gameplay");
        assertEquals(BossRushRestStop.Choice.CONTINUE, card.selected());

        card.update(LogicalInputSnapshot.neutral(), handle);
        assertTrue(card.update(menuInput(confirm), handle));
        assertTrue(card.continued());
    }

    private static LogicalInputSnapshot menuInput(PlayerInputState player) {
        return LogicalInputSnapshot.ofPlayers(player, PlayerInputState.neutral())
                .withMenuPolicy(player.startPressed() || (player.actionPressedMask() & (ACTION_A | ACTION_C)) != 0, false);
    }
}
