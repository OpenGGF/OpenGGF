package openggf.bossrush;

import com.openggf.game.ShieldType;
import com.openggf.game.mutators.MonitorContent;
import com.openggf.mods.run.RunHandle;

import java.util.LinkedHashMap;
import java.util.Map;

/** The stop owns stock and grants. The engine owns the floor, movement and monitor hits. */
final class BossRushRestStop {
    private static final int RINGS_PER_TAKE = 3;
    static final int EXIT_X = 288;
    private static final int LEFT = RunHandle.StopView.LEFT_PLATFORM;
    private static final int RIGHT = RunHandle.StopView.RIGHT_PLATFORM;

    record Stock(int rings, int shields) {
        static Stock full() { return new Stock(10, 3); }
    }

    private final BossRushSettings.RestStopSupplies supplies;
    private final boolean elemental;
    private final BossRushSettings.Carry carry;
    private Stock stock;
    private boolean shieldTaken;
    private boolean ringsTaken;
    private boolean continued;
    private boolean paired;
    private ShieldType offeredFor;
    private Map<Integer, MonitorContent> monitors = Map.of();

    BossRushRestStop(BossRushSettings.RestStopSupplies supplies, Stock stock, boolean elemental,
                     BossRushSettings.Carry carry) {
        this.carry = carry;
        this.elemental = elemental;
        this.supplies = supplies;
        this.stock = stock;
    }

    void stockRoom(RunHandle handle) {
        var choices = new LinkedHashMap<Integer, MonitorContent>();
        offeredFor = handle.playerShield();
        // Leave the other box where the runner saw it when one breaks.
        paired |= elemental && ringsAvailable() && shieldAvailable(offeredFor);
        if (ringsAvailable()) choices.put(paired ? LEFT - 16 : LEFT, MonitorContent.RINGS);
        if (shieldAvailable(offeredFor)) {
            if (elemental) {
                choices.put(paired ? LEFT + 16 : LEFT, MonitorContent.FIRE_SHIELD);
                choices.put(RIGHT - 16, MonitorContent.LIGHTNING_SHIELD);
                choices.put(RIGHT + 16, MonitorContent.BUBBLE_SHIELD);
            } else {
                choices.put(RIGHT, MonitorContent.BASIC_SHIELD);
            }
        }
        monitors = Map.copyOf(choices);
        handle.setRunwayMonitors(monitors);
    }

    /** A linked act stays held only while this room exists. */
    boolean update(RunHandle handle, boolean linked) {
        var room = handle.runwayStop();
        if (room == null) return false; // Let afterStep consume the death.
        // A normal runway keeps its player through the exit jump. A
        // held script resumes only after landing back at the old camera
        // position, with the entire 320-pixel room behind the runner.
        if (room.runnerX() >= EXIT_X && (!linked || room.left() <= -320 && room.grounded())) {
            handle.closeRunwayStop();
            continued = true;
            return false;
        }
        var hit = room.hit();
        if (hit != null && monitors.containsValue(hit)) {
            if (hit == MonitorContent.RINGS && ringsAvailable()) {
                int grant = ringGrant();
                handle.setPlayerLoadout(handle.playerRings() + grant, handle.playerShield());
                if (usesSharedStock()) stock = new Stock(stock.rings() - grant, stock.shields());
                else ringsTaken = true;
            } else if (shieldAvailable(handle.playerShield())) {
                var shield = switch (hit) {
                    case BASIC_SHIELD -> ShieldType.BASIC;
                    case FIRE_SHIELD -> ShieldType.FIRE;
                    case LIGHTNING_SHIELD -> ShieldType.LIGHTNING;
                    case BUBBLE_SHIELD -> ShieldType.BUBBLE;
                    default -> throw new IllegalStateException("Unknown supply monitor");
                };
                handle.setPlayerLoadout(handle.playerRings(), shield);
                if (usesSharedStock()) stock = new Stock(stock.rings(), stock.shields() - 1);
                else shieldTaken = true;
            }
            stockRoom(handle);
        } else if (offeredFor != handle.playerShield()) {
            stockRoom(handle);
        }
        return true;
    }

    Map<Integer, MonitorContent> monitors() { return monitors; }
    boolean usesSharedStock() { return supplies == BossRushSettings.RestStopSupplies.SHARED_STOCK; }
    Stock stock() { return stock; }
    boolean shieldAvailable(ShieldType shield) {
        return carry.shield && shield == null && (usesSharedStock() ? stock.shields() > 0 : !shieldTaken);
    }
    boolean ringsAvailable() { return carry.rings && (usesSharedStock() ? stock.rings() > 0 : !ringsTaken); }
    int ringGrant() { return usesSharedStock() ? Math.min(stock.rings(), RINGS_PER_TAKE) : RINGS_PER_TAKE; }
    boolean continued() { return continued; }
}
