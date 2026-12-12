package openggf.bossrush;

import com.openggf.game.ShieldType;
import com.openggf.mods.run.RunEndReason;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.run.RunHost;
import com.openggf.mods.run.RunInput;
import com.openggf.mods.run.RunLevelStart;
import com.openggf.mods.run.RunStep;
import com.openggf.mods.scene.SceneGameplay;

import java.util.ArrayList;
import java.util.List;

final class BossRushRun implements RunHost {
    private final BossRushSettings settings;
    private final List<BossRushEncounter> route;
    private final Loadout startingLoadout;
    private final List<Split> splits = new ArrayList<>();
    private Loadout entryLoadout;
    private int remainingLives;
    private int encounterIndex;
    private int attemptFrames;
    private int totalFrames;
    private Phase phase = Phase.APPROACH;
    private RunHandle handle;
    private int previousRunwayX;
    private int wrappedDistance;
    private int departureX;

    BossRushRun(BossRushSettings settings, List<BossRushEncounter> route) {
        this.settings = settings;
        this.route = List.copyOf(route);
        remainingLives = settings.lives();
        startingLoadout = new Loadout(settings.rings(), null);
        entryLoadout = startingLoadout;
    }

    void launch(SceneGameplay gameplay) {
        handle = gameplay.launch(route.get(encounterIndex).spec(settings.character()), this);
    }

    /** Called by the resumed scene while the launcher is still holding black. */
    boolean chainFrom(SceneGameplay gameplay, RunEndReason reason) {
        if (reason != RunEndReason.LEFT || phase != Phase.RESTART) {
            return false;
        }
        encounterIndex = 0;
        entryLoadout = startingLoadout;
        splits.clear();
        launch(gameplay);
        return true;
    }

    @Override
    public void onLevelReady(RunLevelStart start) {
        phase = Phase.APPROACH;
        attemptFrames = 0;
        handle.setPlayerLoadout(entryLoadout.rings(), entryLoadout.shield());
        handle.setHudTime(totalFrames);
        handle.setHudTimeHundredths(true);
    }

    @Override
    public boolean admitStep(RunInput input) {
        if (phase == Phase.START_RUNWAY) {
            // Retire the outgoing arena before the next native collision list is built.
            handle.startRunway(route.get(encounterIndex).departure().runway());
            phase = Phase.RUNWAY;
        }
        return true;
    }

    @Override
    public void afterStep(RunStep step) {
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
            splits.add(new Split(encounter, attemptFrames));
            if (encounterIndex + 1 == route.size()) {
                phase = Phase.DONE;
                handle.leave();
            } else {
                var next = route.get(encounterIndex + 1);
                handle.prepareEncounter(next.zone(), next.act());
                phase = Phase.ESCAPE;
            }
        } else if (step.playerDead()) {
            onDeath();
        }
    }

    private void armRunwayWhenReleased(BossRushEncounter.Departure departure, RunStep step) {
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
        int x = step.player().centreX();
        if (x - previousRunwayX < -BossRushEncounter.REPEAT_WIDTH / 2) {
            wrappedDistance += BossRushEncounter.REPEAT_WIDTH;
        }
        previousRunwayX = x;
        var view = handle.viewport();
        if (x + wrappedDistance < departureX || view.left() + wrappedDistance < departure.arenaRight()
                || !handle.encounterReady()) {
            return;
        }

        var next = route.get(encounterIndex + 1);
        if (handle.advanceEncounter(next.destination())) {
            entryLoadout = new Loadout(handle.playerRings(), handle.playerShield());
            encounterIndex++;
            attemptFrames = 0;
            phase = Phase.APPROACH;
        }
    }

    private void onDeath() {
        if (phase == Phase.ESCAPE || phase == Phase.RUNWAY) {
            splits.removeLast();
        }
        if (remainingLives > 0) {
            remainingLives--;
        }
        if (remainingLives == 0) {
            phase = Phase.DONE;
            handle.leave();
        } else if (settings.lifeLoss() == BossRushSettings.LifeLoss.RESTART_RUN) {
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

    @Override
    public void onRunEnded(RunEndReason reason) {
        handle = null;
    }

    List<Split> splits() {
        return List.copyOf(splits);
    }

    record Split(BossRushEncounter encounter, int frames) { }

    private record Loadout(int rings, ShieldType shield) { }

    private enum Phase { APPROACH, FIGHT, ESCAPE, START_RUNWAY, RUNWAY, RETRY, RESTART, DONE }
}
