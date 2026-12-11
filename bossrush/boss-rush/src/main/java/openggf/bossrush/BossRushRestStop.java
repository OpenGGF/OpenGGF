package openggf.bossrush;

import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.game.ShieldType;
import com.openggf.mods.run.RunHandle;

import static com.openggf.control.InputActionMasks.ACTION_A;
import static com.openggf.control.InputActionMasks.ACTION_C;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_DOWN;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_LEFT;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_UP;

final class BossRushRestStop {
    enum Choice { CONTINUE, SHIELD, RINGS }

    private final BossRushSettings.RestStopSupplies supplies;
    private final int splitCount;
    private PlayerInputState previousInput;
    private Choice selected = Choice.CONTINUE;
    private int splitIndex;
    private boolean shieldTaken;
    private boolean ringsTaken;
    private boolean continued;

    BossRushRestStop(BossRushSettings.RestStopSupplies supplies, int splitCount) {
        this.supplies = supplies;
        this.splitCount = splitCount;
        splitIndex = splitCount - 1;
    }

    boolean update(LogicalInputSnapshot input, RunHandle handle) {
        var player = input.player1();
        var previous = previousInput;
        previousInput = player;
        // The first scene sample can still carry a gameplay press from runway entry.
        if (previous == null) return false;

        int directions = player.pressedMask() & ~previous.heldMask();
        int actions = player.actionPressedMask() & ~previous.actionHeldMask();
        boolean start = player.startPressed() && !previous.startHeld();

        if ((directions & INPUT_LEFT) != 0) {
            splitIndex = Math.floorMod(splitIndex - 1, splitCount);
        } else if ((directions & INPUT_RIGHT) != 0) {
            splitIndex = (splitIndex + 1) % splitCount;
        }
        if ((directions & INPUT_UP) != 0) {
            move(-1, handle);
        } else if ((directions & INPUT_DOWN) != 0) {
            move(1, handle);
        }
        if (!input.menuAccept() || ((actions & (ACTION_A | ACTION_C)) == 0 && !start)) {
            return false;
        }
        switch (selected) {
            case CONTINUE -> continued = true;
            case SHIELD -> {
                if (shieldAvailable(handle.playerShield())) {
                    handle.setPlayerLoadout(handle.playerRings(), ShieldType.BASIC);
                    shieldTaken = true;
                }
            }
            case RINGS -> {
                if (ringsAvailable()) {
                    handle.setPlayerLoadout(handle.playerRings() + ringGrant(), handle.playerShield());
                    ringsTaken = true;
                }
            }
        }
        return true;
    }

    private void move(int direction, RunHandle handle) {
        var choices = Choice.values();
        do {
            selected = choices[Math.floorMod(selected.ordinal() + direction, choices.length)];
        } while (selected == Choice.SHIELD && !shieldAvailable(handle.playerShield())
                || selected == Choice.RINGS && !ringsAvailable());
    }

    Choice selected() { return selected; }

    int splitIndex() { return splitIndex; }

    boolean shieldAvailable(ShieldType shield) { return !shieldTaken && shield == null; }

    boolean ringsAvailable() { return !ringsTaken; }

    int ringGrant() { return supplies.rings; }

    boolean continued() { return continued; }
}
