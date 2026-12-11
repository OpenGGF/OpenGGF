package openggf.bossrush;

import com.openggf.control.LogicalInputSnapshot;
import com.openggf.game.ShieldType;
import com.openggf.mods.run.RunHandle;

final class BossRushRestStop {
    enum Choice { CONTINUE, SHIELD, RINGS }

    private final BossRushSettings.RestStopSupplies supplies;
    private final int splitCount;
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

    void update(LogicalInputSnapshot input, RunHandle handle) {
        if (input.menuLeft()) {
            splitIndex = Math.floorMod(splitIndex - 1, splitCount);
        } else if (input.menuRight()) {
            splitIndex = (splitIndex + 1) % splitCount;
        }
        if (input.menuUp()) {
            move(-1, handle);
        } else if (input.menuDown()) {
            move(1, handle);
        }
        if (!input.menuAccept()) {
            return;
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

    boolean shieldTaken() { return shieldTaken; }

    boolean ringsAvailable() { return !ringsTaken; }

    int ringGrant() { return supplies.rings; }

    boolean continued() { return continued; }
}
