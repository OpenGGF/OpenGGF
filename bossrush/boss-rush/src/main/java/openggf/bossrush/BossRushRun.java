package openggf.bossrush;

import com.openggf.control.LogicalInputSnapshot;
import com.openggf.game.ShieldType;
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
    private Entry entry;
    // Successive bosses in one native act keep the first retry point and loadout.
    private Entry linkedOrigin;
    private int remainingLives;
    private int encounterIndex;
    private int deaths;
    private int retries;
    private Result result;
    private BossRushRestStop restStop;
    private boolean controlsHeld;
    private int attemptFrames;
    private int totalFrames;
    private Phase phase = Phase.APPROACH;
    private RunHandle handle;
    private int playerCentreY;
    private int previousRunwayX;
    private int wrappedDistance;
    private int departureX;

    BossRushRun(BossRushSettings settings, List<BossRushEncounter> route, BossRushRecords.Bests previousBests) {
        this.settings = settings;
        this.previousBests = previousBests;
        this.route = List.copyOf(route);
        int last = route.size() - 1;
        while (last > 0 && route.get(last).linked()) last--;
        finalGroupStart = last;
        remainingLives = settings.lives();
        startingEntry = new Entry(Math.max(settings.rings(), route.getFirst().minimumRings()), null,
                BossRushRestStop.Stock.full());
        entry = startingEntry;
    }

    void launch(SceneGameplay gameplay) {
        handle = gameplay.launchBehind(route.get(encounterIndex).spec(settings.character()), this);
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
        handle.setHudTime(totalFrames);
        handle.setHudTimeHundredths(true);
        handle.setHudProfile(new com.openggf.level.objects.HudProfile(List.of()));
    }

    boolean startsRunway() {
        return phase == Phase.START_RUNWAY;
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
            if (next.linked()) {
                // The corridor, live event routine and incoming objects are already in this act.
                handle.startLinkedApproach();
            } else {
                var departure = route.get(encounterIndex).departure();
                handle.startRunway(departure.forView(handle.viewport()));
                if (!handle.prepareEncounter(next.target())) {
                    throw new IllegalStateException("Could not prepare " + next.name());
                }
            }
            // Supplies belong to the current runway. A basic shield keeps
            // travelling until a hit removes it, even on an elemental route.
            restStop = new BossRushRestStop(settings.restStopSupplies(), splits.size(), entry.stock(),
                    route.get(encounterIndex).gameId().equals("s3k"), carry);
            phase = Phase.RUNWAY;
        }
        // Scripted transfers start the next machine by themselves. Keep the
        // normal scene input alive while holding those scripts at their first
        // boundary. A finite walkable corridor can continue with neutral input.
        return phase != Phase.RUNWAY || route.get(encounterIndex).departure() != null || restStop.continued();
    }

    @Override
    public boolean holdsPlayerInput() {
        // Linked fights have a finite corridor. Release the controller while the player
        // chooses supplies, then let them run into the native arena with the same actor.
        return phase == Phase.RUNWAY && route.get(encounterIndex + 1).linked() && !restStop.continued();
    }

    void updateRestStop(LogicalInputSnapshot input) {
        if (handle == null) return;
        boolean accept = restStop != null && !restStop.continued() && restStop.update(input, handle);
        if (controlsHeld != accept) {
            // A menu action owns the controller for one step. The runway keeps moving.
            handle.holdControls(accept);
            controlsHeld = accept;
        }
    }

    @Override
    public void afterStep(RunStep step) {
        playerCentreY = step.player().centreY();
        var encounter = route.get(encounterIndex);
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
                if (step.playerDead()) {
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

        if (phase == Phase.FIGHT && encounter.finished(step)) {
            int target = previousBests.split(encounter);
            Long splitDelta = target == BossRushRecords.NO_BEST ? null : (long) attemptFrames - target;
            Long totalDelta = previousBests.prefixDelta(splits, encounter, totalFrames);
            splits.add(new Split(encounter, attemptFrames, totalFrames, splitDelta, totalDelta));
            clearedBestSplits.merge(encounter, attemptFrames, Math::min);
            if (encounterIndex + 1 == route.size()) {
                finish(true);
            } else {
                phase = Phase.ESCAPE;
                if (encounter.departure() == null || encounter.departure().onResolution()) {
                    armRunwayWhenReleased(encounter.departure(), step);
                }
            }
        } else if (step.playerDead()) {
            onDeath();
        }
    }

    private void armRunwayWhenReleased(BossRushEncounter.Departure departure, RunStep step) {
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
        if (next.linked()) {
            if (restStop.continued()) enterApproach(true);
            return;
        }
        int x = step.player().centreX();
        if (x - previousRunwayX < -departure.repeatWidth() / 2) {
            wrappedDistance += departure.repeatWidth();
        }
        previousRunwayX = x;
        var view = handle.viewport();
        if (!restStop.continued() || x + wrappedDistance < departureX || view.left() + wrappedDistance < departure.arenaRight()
                || !handle.encounterReady()) {
            return;
        }

        if (handle.advanceEncounter(next.target())) enterApproach(false);
    }

    private void enterApproach(boolean linked) {
        if (!linked) linkedOrigin = null;
        else if (linkedOrigin == null) linkedOrigin = entry;
        encounterIndex++;
        int minimum = route.get(encounterIndex).minimumRings();
        if (handle.playerRings() < minimum) handle.setPlayerLoadout(minimum, handle.playerShield());
        entry = new Entry(handle.playerRings(), handle.playerShield(), restStop.stock());
        restStop = null;
        attemptFrames = 0;
        phase = Phase.APPROACH;
    }

    private void onDeath() {
        deaths++;
        restStop = null;
        if (remainingLives > 0) {
            remainingLives--;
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
            while (route.get(encounterIndex).linked()) {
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
                handle.playerRings(), handle.playerShield(), Map.copyOf(clearedBestSplits));
        phase = Phase.DONE;
        handle.leave();
    }

    @Override
    public void drawOverlay(LevelOverlayCanvas canvas) {
        if (handle != null) {
            BossRushPresentation.drawSupport(canvas, handle.runwayJoin());
            BossRushPresentation.drawStatus(canvas, totalFrames, handle.playerRings(), remainingLives);
        }
        if (restStop != null && !restStop.continued()) {
            int playerScreenY = playerCentreY - handle.viewport().top();
            BossRushPresentation.drawRestStop(canvas, restStop, route.get(encounterIndex + 1), splits,
                    handle.playerRings(), handle.playerShield(), playerScreenY);
            return;
        }
        var rows = hudRows();
        if (rows != null) {
            BossRushPresentation.drawSplits(canvas, rows);
        }
    }

    BossRushPresentation.HudRows hudRows() {
        var latest = splits.isEmpty() ? null : splits.getLast();
        return switch (phase) {
            case FIGHT -> BossRushPresentation.liveRows(route.get(encounterIndex), attemptFrames, totalFrames,
                    previousBests, latest);
            case ESCAPE, START_RUNWAY, RUNWAY -> BossRushPresentation.completedRows(latest);
            case DONE -> result.cleared() ? BossRushPresentation.completedRows(latest) : null;
            default -> null;
        };
    }

    BossRushRestStop restStop() {
        return restStop;
    }

    Result result() {
        return result;
    }

    record Result(boolean cleared, List<Split> splits, int totalFrames, int deaths, int retries,
                  int rings, ShieldType shield, Map<BossRushEncounter, Integer> clearedBestSplits) { }

    @Override
    public void onRunEnded(RunEndReason reason) {
        controlsHeld = false;
        handle = null;
    }

    List<Split> splits() {
        return List.copyOf(splits);
    }

    record Split(BossRushEncounter encounter, int frames, int totalFrames, Long splitDelta, Long totalDelta) { }

    private record Entry(int rings, ShieldType shield, BossRushRestStop.Stock stock) { }

    private enum Phase { APPROACH, FIGHT, ESCAPE, START_RUNWAY, RUNWAY, RETRY, RESTART, DONE }
}
