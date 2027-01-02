package openggf.bossrush;

import com.openggf.game.ShieldType;
import com.openggf.mods.ModMessages;
import com.openggf.mods.run.RunEndReason;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.run.RunHost;
import com.openggf.mods.run.RunInput;
import com.openggf.mods.run.RunLevelStart;
import com.openggf.mods.run.RunStep;
import com.openggf.mods.scene.SceneGameplay;
import com.openggf.mods.ui.LevelOverlayCanvas;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class BossRushRun implements RunHost {
    private final BossRushSettings settings;
    private final List<BossRushEncounter> route;
    private final Entry startingEntry;
    private final int finalGroupStart;
    private final List<Split> splits = new ArrayList<>();
    private final Map<BossRushEncounter, Integer> clearedBestSplits = new HashMap<>();
    private final BossRushRecords.Bests previousBests;
    private final ModMessages messages;
    private final String hardLabel;
    private final String fuelLabel;
    private int lastFuel = -1;
    private String fuelBalance;
    private Entry entry;
    // Successive bosses in one native act keep the first retry point and loadout.
    private Entry linkedOrigin;
    private int remainingLives;
    private int encounterIndex;
    private int deaths;
    private int retries;
    private Result result;
    private BossRushRestStop restStop;
    private int attemptFrames;
    private int totalFrames;
    private Phase phase = Phase.APPROACH;
    private RunHandle handle;
    private int previousRunwayX;
    private int wrappedDistance;
    private int departureX;

    BossRushRun(BossRushSettings settings, List<BossRushEncounter> route, BossRushRecords.Bests previousBests) {
        this(settings, route, previousBests, null);
    }

    BossRushRun(BossRushSettings settings, List<BossRushEncounter> route, BossRushRecords.Bests previousBests,
                ModMessages messages) {
        this.settings = settings;
        this.previousBests = previousBests;
        this.messages = messages;
        hardLabel = settings.hard() ? BossRushText.hard(messages) : "";
        fuelLabel = settings.hard() ? hardLabel + " / " + BossRushText.msg(messages, "hard.hud.fuel", "Fuel") : "";
        this.route = List.copyOf(route);
        int last = route.size() - 1;
        while (last > 0 && route.get(last).linked()) last--;
        finalGroupStart = last;
        remainingLives = settings.lives();
        startingEntry = new Entry(Math.max(settings.rings(), route.getFirst().minimumRings()), null,
                BossRushRestStop.Stock.full());
        entry = startingEntry;
    }

    BossRushSettings settings() { return settings; }

    List<BossRushEncounter> route() { return route; }

    @Override
    public List<RunHandle.Destination> routeEntries() {
        var entries = new java.util.LinkedHashMap<String, RunHandle.Destination>();
        for (var fight : route) {
            if (!fight.linked()) entries.computeIfAbsent(fight.gameId(), ignored -> fight.target());
        }
        return List.copyOf(entries.values());
    }

    // Preserved at finish, even if a kill split was recorded before the runway handoff.
    BossRushEncounter currentEncounter() { return route.get(encounterIndex); }

    void launch(SceneGameplay gameplay) {
        handle = gameplay.launch(currentEncounter().spec(settings.character(), settings.hard()), this);
    }

    /** Called by the resumed scene while the launcher is still holding black. */
    boolean chainFrom(SceneGameplay gameplay, RunEndReason reason) {
        if (reason != RunEndReason.LEFT || phase != Phase.RESTART) {
            return false;
        }
        encounterIndex = 0;
        entry = startingEntry;
        splits.clear();
        launch(gameplay);
        return true;
    }

    @Override
    public void onLevelReady(RunLevelStart start) {
        phase = Phase.APPROACH;
        attemptFrames = 0;
        handle.setPlayerLoadout(entry.rings(), entry.shield());
        updateFuelBalance(entry.rings());
        handle.setHudTime(totalFrames);
        handle.setHudTimeHundredths(true);
        handle.setHudLives(remainingLives);
    }

    boolean startsRunway() {
        return phase == Phase.START_RUNWAY;
    }

    boolean inFight() {
        return phase == Phase.FIGHT;
    }

    boolean pitStopAfter(int index) {
        return settings.pitStops().dueAfter(index, route.size());
    }

    @Override
    public boolean admitStep(RunInput input) {
        if (startsRunway()) {
            var next = route.get(encounterIndex + 1);
            // Linked fights share a retry point. Apply the filter once, on
            // arrival at the first of them. Keep excluded supplies off the
            // later stops without stripping items earned during the fight.
            var carry = encounterIndex + 1 >= finalGroupStart ? settings.finalCarry() : BossRushSettings.Carry.ALL;
            if (encounterIndex + 1 == finalGroupStart && carry != BossRushSettings.Carry.ALL) {
                handle.setPlayerLoadout(carry.rings ? handle.playerRings() : 0, carry.shield ? handle.playerShield() : null);
            }
            boolean pitStop = pitStopAfter(encounterIndex);
            if (next.linked()) {
                // The corridor, live event routine and incoming objects are already in this act.
                handle.startLinkedApproach();
                if (!pitStop) {
                    enterApproach(true);
                    return true;
                }
            } else {
                var departure = currentEncounter().departure();
                handle.startRunway(departure.forView(handle.viewport()));
                if (!handle.prepareEncounter(next.target())) {
                    throw new IllegalStateException("Could not prepare " + next.name());
                }
            }
            if (pitStop) {
                // Supplies belong to the current runway. A basic shield keeps
                // travelling until a hit removes it, even on an elemental route.
                restStop = new BossRushRestStop(settings.restStopSupplies(), entry.stock(),
                        currentEncounter().gameId().equals("s3k"), carry);
                next.openRestArea(handle);
                restStop.stockRoom(handle);
            }
            phase = Phase.RUNWAY;
        }
        if (phase != Phase.RUNWAY || restStop == null || restStop.continued()) return true;
        boolean linked = route.get(encounterIndex + 1).linked();
        boolean inRoom = restStop.update(handle, linked);
        // Keep the live script on its final hit. A linked room advances its
        // own runner on host input until that runner reaches the exit.
        if (!linked) return true;
        if (inRoom) return false;
        if (!restStop.continued()) return true; // The engine retired a dead actor's room.
        // This input already moved the local runner. The following step is
        // the script's first input and can itself raise the arena flag.
        enterApproach(true);
        return false;
    }

    @Override
    public void afterStep(RunStep step) {
        var encounter = currentEncounter();
        if (settings.hard() && encounter.minimumRings() > 0) updateFuelBalance(handle.playerRings());
        switch (phase) {
            case APPROACH -> {
                // The preceding step was inactive (or this is the first step after a load).
                if (encounter.started(step)) {
                    phase = Phase.FIGHT;
                }
            }
            case FIGHT -> {
                attemptFrames++;
                handle.setHudTime(++totalFrames);
            }
            case ESCAPE -> {
                if (encounterIndex + 1 == route.size()) {
                    // The hit already won the run. Let native objects finish
                    // dispatching without charging time or losing the win.
                    if (!handle.bossDefeatPlaying() || step.playerDead()) finish(true);
                } else if (step.playerDead()) {
                    onDeath();
                } else {
                    armRunwayWhenReleased(encounter.departure(), step);
                }
                return;
            }
            case RUNWAY -> {
                if (step.playerDead()) {
                    onDeath();
                } else {
                    advanceWhenReady(encounter.departure(), step);
                }
                return;
            }
            default -> {
                return;
            }
        }

        // A trade before the last fight cannot start a held room with a
        // dead player. A simultaneous final victory still clears the run.
        if (step.playerDead() && encounterIndex + 1 < route.size()) {
            onDeath();
        } else if (phase == Phase.FIGHT && encounter.finished(step)) {
            int target = previousBests.split(encounter);
            Long splitDelta = target == BossRushRecords.NO_BEST ? null : (long) attemptFrames - target;
            Long totalDelta = previousBests.prefixDelta(splits, encounter, totalFrames);
            splits.add(new Split(encounter, attemptFrames, totalFrames, splitDelta, totalDelta));
            clearedBestSplits.merge(encounter, attemptFrames, Math::min);
            phase = Phase.ESCAPE;
            if (encounterIndex + 1 == route.size()) {
                if (step.playerDead() || !handle.bossDefeatPlaying()) finish(true);
            } else {
                var exit = encounter.departure();
                if (exit != null && exit.bank().extensionX() >= 0) {
                    handle.extendRunway(exit.forView(handle.viewport()), exit.bank().extensionX());
                }
                if (exit == null || exit.onResolution()) armRunwayWhenReleased(exit, step);
            }
        } else if (step.playerDead()) {
            onDeath();
        }
    }

    private void armRunwayWhenReleased(BossRushEncounter.Departure departure, RunStep step) {
        if (handle.bossDefeatPlaying()) return;
        if (departure == null) {
            phase = Phase.START_RUNWAY;
            return;
        }
        var view = handle.viewport();
        if (!departure.released(step, view)) {
            return;
        }
        previousRunwayX = step.player().centreX();
        wrappedDistance = 0;
        // Clear exactly the part of the old locked arena still visible at departure.
        departureX = previousRunwayX + departure.arenaRight() - view.left();
        phase = Phase.START_RUNWAY;
    }

    private void advanceWhenReady(BossRushEncounter.Departure departure, RunStep step) {
        var next = route.get(encounterIndex + 1);
        int x = step.player().centreX();
        if (x - previousRunwayX < -departure.repeatWidth() / 2) {
            wrappedDistance += departure.repeatWidth();
        }
        previousRunwayX = x;
        var view = handle.viewport();
        if ((restStop != null && !restStop.continued())
                || x + wrappedDistance < departureX || view.left() + wrappedDistance < departure.arenaRight()
                || !handle.encounterReady()) {
            return;
        }

        if (handle.advanceEncounter(next.target())) enterApproach(false);
    }

    private void enterApproach(boolean linked) {
        if (!linked) linkedOrigin = null;
        else if (linkedOrigin == null) linkedOrigin = entry;
        encounterIndex++;
        int minimum = currentEncounter().minimumRings();
        if (settings.hard()) {
            // A linked fight may retain the same live player. Only required flight fuel carries a balance.
            handle.setPlayerLoadout(minimum, null);
            updateFuelBalance(minimum);
        } else if (handle.playerRings() < minimum) {
            handle.setPlayerLoadout(minimum, handle.playerShield());
        }
        entry = new Entry(handle.playerRings(), handle.playerShield(),
                restStop != null ? restStop.stock() : entry.stock());
        restStop = null;
        attemptFrames = 0;
        phase = Phase.APPROACH;
    }

    private void onDeath() {
        deaths++;
        if (restStop != null && !restStop.continued()) handle.closeRunwayStop();
        restStop = null;
        if (remainingLives > 0) {
            remainingLives--;
            handle.setHudLives(remainingLives);
        }
        if (remainingLives == 0) {
            finish(false);
            return;
        }
        retries++;
        if (phase == Phase.ESCAPE || phase == Phase.RUNWAY) {
            splits.removeLast();
        }
        if (linkedOrigin != null) {
            while (currentEncounter().linked()) {
                encounterIndex--;
                splits.removeLast();
            }
            entry = new Entry(linkedOrigin.rings(), linkedOrigin.shield(), entry.stock());
            linkedOrigin = null;
        }
        if (settings.lifeLoss() == BossRushSettings.LifeLoss.RESTART_RUN) {
            phase = Phase.RESTART;
            handle.leave();
        } else {
            phase = Phase.RETRY;
            // The hosted retry arms the positioned arrival recorded by a seamless install.
            // The original launch uses the native fast restart and its ordinary run entry.
            if (encounterIndex > 0) {
                handle.retry();
            }
        }
    }

    private void finish(boolean cleared) {
        result = new Result(cleared, List.copyOf(splits), totalFrames, deaths, retries,
                handle.playerRings(), handle.playerShield(), Map.copyOf(clearedBestSplits), settings.hard());
        phase = Phase.DONE;
        handle.leave();
    }

    @Override
    public void drawRunwayJoin(LevelOverlayCanvas canvas, RunHandle.RunwayJoin join) {
        BossRushPresentation.drawSupport(canvas, join);
    }

    @Override
    public void drawOverlay(LevelOverlayCanvas canvas) {
        if (handle == null) return;
        if (settings.hard()) {
            BossRushPresentation.drawHardBadge(canvas, fuelBalance == null ? hardLabel : fuelBalance);
            return;
        }
        var room = restStop != null && !restStop.continued() ? handle.runwayStop() : null;
        if (room != null) {
            BossRushPresentation.drawRestStop(canvas, restStop, route.get(encounterIndex + 1), splits.getLast(), room, messages);
        }
    }

    private void updateFuelBalance(int rings) {
        if (!settings.hard() || currentEncounter().minimumRings() == 0) {
            fuelBalance = null;
            lastFuel = -1;
        } else if (rings != lastFuel) {
            lastFuel = rings;
            fuelBalance = fuelLabel + " " + rings;
        }
    }

    BossRushRestStop restStop() {
        return restStop;
    }

    Result result() {
        return result;
    }

    record Result(boolean cleared, List<Split> splits, int totalFrames, int deaths, int retries,
                  int rings, ShieldType shield, Map<BossRushEncounter, Integer> clearedBestSplits, boolean hard) {
        Result(boolean cleared, List<Split> splits, int totalFrames, int deaths, int retries,
               int rings, ShieldType shield, Map<BossRushEncounter, Integer> clearedBestSplits) {
            this(cleared, splits, totalFrames, deaths, retries, rings, shield, clearedBestSplits, false);
        }
    }

    @Override
    public void onRunEnded(RunEndReason reason) {
        handle = null;
    }

    List<Split> splits() {
        return List.copyOf(splits);
    }

    record Split(BossRushEncounter encounter, int frames, int totalFrames, Long splitDelta, Long totalDelta) { }

    private record Entry(int rings, ShieldType shield, BossRushRestStop.Stock stock) { }

    private enum Phase { APPROACH, FIGHT, ESCAPE, START_RUNWAY, RUNWAY, RETRY, RESTART, DONE }
}
