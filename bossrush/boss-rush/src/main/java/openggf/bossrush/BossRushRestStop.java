package openggf.bossrush;

import com.openggf.control.LogicalInputSnapshot;
import com.openggf.game.ShieldType;
import com.openggf.mods.run.RunHandle;

final class BossRushRestStop {
    private static final int RINGS_PER_TAKE = 3;

    enum Choice { CONTINUE, SHIELD, RINGS }

    record Stock(int rings, int shields) {
        static Stock full() { return new Stock(10, 3); }
    }

    private final BossRushSettings.RestStopSupplies supplies;
    private final int splitCount;
    private Stock stock;
    private Choice selected = Choice.CONTINUE;
    private int splitIndex;
    private boolean shieldTaken;
    private boolean ringsTaken;
    private boolean continued;

    BossRushRestStop(BossRushSettings.RestStopSupplies supplies, int splitCount, Stock stock) {
        this.supplies = supplies;
        this.splitCount = splitCount;
        this.stock = stock;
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
                    if (usesSharedStock()) {
                        stock = new Stock(stock.rings(), stock.shields() - 1);
                    } else {
                        shieldTaken = true;
                    }
                }
            }
            case RINGS -> {
                if (ringsAvailable()) {
                    int grant = ringGrant();
                    handle.setPlayerLoadout(handle.playerRings() + grant, handle.playerShield());
                    if (usesSharedStock()) {
                        stock = new Stock(stock.rings() - grant, stock.shields());
                    } else {
                        ringsTaken = true;
                    }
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

    boolean usesSharedStock() { return supplies == BossRushSettings.RestStopSupplies.SHARED_STOCK; }

    Stock stock() { return stock; }

    boolean shieldAvailable(ShieldType shield) {
        return shield == null && (usesSharedStock() ? stock.shields() > 0 : !shieldTaken);
    }

    boolean ringsAvailable() { return usesSharedStock() ? stock.rings() > 0 : !ringsTaken; }

    int ringGrant() { return usesSharedStock() ? Math.min(stock.rings(), RINGS_PER_TAKE) : RINGS_PER_TAKE; }

    boolean continued() { return continued; }
}
