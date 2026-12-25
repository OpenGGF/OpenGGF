package tractor;

import com.openggf.game.ShieldType;
import com.openggf.mods.run.RunHandle;

import java.util.List;

/** One attempt. Harvest counts positive changes in held rings, excluding our own grants. */
final class Garage {
    record Pair(int cost, String harvest, String protection) {
        String key(boolean armour) { return armour ? protection : harvest; }
    }

    final List<Pair> parts = List.of(
            new Pair(5,  "corn_drill", "hay_blender"),
            new Pair(12, "jet_kettle", "bee_booster"),
            new Pair(22, "disco_biscuit", "emergency_duck"),
            new Pair(34, "jam_cannon", "muck_spreader"),
            new Pair(50, "windmill", "helicopter_hen"),
            new Pair(75, "orbital_cow", "flying_pig"));

    static final int ARRIVE = 24, FIT = 37, THUMBS = 47, LEAVE = 86, GONE = 108;
    private static final int BONUS_TICKS = 72;
    final Nitro nitro = new Nitro();
    private final boolean manual;
    private int lastRings, collected, installed, guards, spares;
    private int visit = -1;
    private int previousAngle, turn, circleTicks, circleBonus;
    private boolean tracking;
    private int job;
    private boolean cover;
    private boolean choosing;

    Garage(boolean manual, int startingRings) {
        this.manual = manual;
        lastRings = startingRings;
    }

    int collected() { return collected; }
    int installed() { return installed; }
    int level() { return installed + 1; }
    int guards() { return guards; }
    int spares() { return spares; }
    int circleBonus() { return circleTicks > 0 ? circleBonus : 0; }
    boolean madeCircle() { return circleTicks == BONUS_TICKS && circleBonus > 0; }
    boolean visiting() { return visit >= 0; }
    boolean choosing() { return choosing; }
    boolean cover() { return cover; }
    int time() { return visit; }
    int slot() { return job; }
    Pair part() { return parts.get(job); }
    boolean waiting() {
        return installed < parts.size() && collected >= parts.get(installed).cost();
    }
    int progress(int width) {
        if (installed == parts.size()) return width;
        int from = installed == 0 ? 0 : parts.get(installed - 1).cost();
        return Math.min(width, (collected - from) * width / (parts.get(installed).cost() - from));
    }

    void toggle() { if (choosing) cover = !cover; }
    void confirm() { choosing = false; }

    /** Called once per admitted step. Healing and tractor bonuses never buy another part. */
    void step(RunHandle handle, long tick, RunHandle.PlayerMotion motion) {
        int held = handle.playerRings();
        int before = collected;
        collected += Math.max(0, held - lastRings);
        nitro.step(collected - before);
        int harvesters = installed - Integer.bitCount(guards);
        int bonus = (collected / 10 - before / 10) * harvesters;
        if (circleTicks > 0) circleTicks--;
        if (fullTurn(motion)) {
            circleTicks = BONUS_TICKS;
            circleBonus = Math.min(level(), Math.max(0, 999 - held - bonus));
            bonus += circleBonus;
        }
        if (service(tick)) {
            if (cover) spares++;
            else bonus += 5;
        }
        var shield = handle.playerShield();
        boolean deploy = spares > 0 && shield == null;
        if (deploy || bonus > 0) {
            if (deploy) spares--;
            int grant = Math.min(bonus, Math.max(0, 999 - held));
            handle.setPlayerLoadout(held + grant, deploy ? ShieldType.BASIC : shield);
        }
        lastRings = handle.playerRings();
    }

    /** Integrate the signed angle between grounded samples. The two sides of a
     * half-pipe cancel. An airborne spin or an abrupt orientation change breaks the turn. */
    private boolean fullTurn(RunHandle.PlayerMotion motion) {
        boolean grounded = !motion.airborne() && !motion.objectDriven();
        int angle = motion.angle();
        int delta = (byte) (angle - previousAngle);
        previousAngle = angle;
        if (!grounded || Math.abs(delta) > 48) tracking = false;
        if (tracking) turn += delta;
        if (!grounded || Math.abs((byte) angle) > 16) return false;
        boolean full = tracking && Math.abs(turn) >= 224;
        tracking = true;
        turn = 0;
        return full;
    }

    /**
     * Complete every earned visit, including a pickup on the finish step. In the yard there's
     * no longer a live player to grant supplies to, but the new equipment still gets fitted.
     */
    boolean service(long tick) {
        if (choosing) return false;
        if (!visiting()) {
            if (!waiting()) return false;
            job = installed;
            // Mix up even a single giant haul that bought all six visits at once.
            cover = ((tick * 157 + collected * 71 + job * 109) & 256) != 0;
            visit = 0;
        } else {
            visit++;
        }
        if (visit == ARRIVE && manual) choosing = true;
        if (visit == FIT) {
            if (cover) guards |= 1 << job;
            installed++;
            return true;
        }
        if (visit >= GONE) visit = -1;
        return false;
    }
}
