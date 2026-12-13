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
    private static final int RINGS_PER_TAKE = 3;
    private final ShieldType[] elements = {ShieldType.FIRE, ShieldType.LIGHTNING, ShieldType.BUBBLE};

    enum Choice { CONTINUE, SHIELD, RINGS }

    record Stock(int rings, int shields) {
        static Stock full() { return new Stock(10, 3); }
    }

    private final BossRushSettings.RestStopSupplies supplies;
    private final int splitCount;
    private Stock stock;
    private PlayerInputState previousInput;
    private Choice selected = Choice.CONTINUE;
    private int splitIndex;
    private final boolean elemental;
    private final BossRushSettings.Carry carry;
    private int element;
    private boolean shieldTaken;
    private boolean ringsTaken;
    private boolean continued;

    BossRushRestStop(BossRushSettings.RestStopSupplies supplies, int splitCount, Stock stock) {
        this(supplies, splitCount, stock, false);
    }

    BossRushRestStop(BossRushSettings.RestStopSupplies supplies, int splitCount, Stock stock, boolean elemental) {
        this(supplies, splitCount, stock, elemental, BossRushSettings.Carry.ALL);
    }

    BossRushRestStop(BossRushSettings.RestStopSupplies supplies, int splitCount, Stock stock, boolean elemental,
                     BossRushSettings.Carry carry) {
        this.carry = carry;
        this.elemental = elemental;
        this.supplies = supplies;
        this.splitCount = splitCount;
        this.stock = stock;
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

        int horizontal = (directions & INPUT_LEFT) != 0 ? -1 : (directions & INPUT_RIGHT) != 0 ? 1 : 0;
        if (horizontal != 0) {
            if (choosingElement(handle.playerShield())) {
                element = Math.floorMod(element + horizontal, elements.length);
            } else {
                splitIndex = Math.floorMod(splitIndex + horizontal, splitCount);
            }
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
                    handle.setPlayerLoadout(handle.playerRings(), offeredShield());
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

    ShieldType offeredShield() { return elemental ? elements[element] : ShieldType.BASIC; }

    boolean choosingElement(ShieldType carried) {
        return elemental && selected == Choice.SHIELD && shieldAvailable(carried);
    }

    int splitIndex() { return splitIndex; }

    boolean usesSharedStock() { return supplies == BossRushSettings.RestStopSupplies.SHARED_STOCK; }

    Stock stock() { return stock; }

    boolean shieldAvailable(ShieldType shield) {
        return carry.shield && shield == null && (usesSharedStock() ? stock.shields() > 0 : !shieldTaken);
    }

    boolean ringsAvailable() { return carry.rings && (usesSharedStock() ? stock.rings() > 0 : !ringsTaken); }

    int ringGrant() { return usesSharedStock() ? Math.min(stock.rings(), RINGS_PER_TAKE) : RINGS_PER_TAKE; }

    boolean continued() { return continued; }
}
