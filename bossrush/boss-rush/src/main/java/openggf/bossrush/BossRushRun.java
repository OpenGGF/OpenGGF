package openggf.bossrush;

import com.openggf.game.ShieldType;
import com.openggf.mods.run.RunEndReason;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.run.RunHost;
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
        if (reason != RunEndReason.LEFT) {
            return false;
        }
        switch (phase) {
            case NEXT -> encounterIndex++;
            case RESTART -> {
                encounterIndex = 0;
                entryLoadout = startingLoadout;
                splits.clear();
            }
            default -> {
                return false;
            }
        }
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
            default -> {
                return;
            }
        }

        if (phase == Phase.FIGHT && encounter.finished(step)) {
            splits.add(new Split(encounter, attemptFrames));
            if (encounterIndex + 1 == route.size()) {
                phase = Phase.DONE;
            } else {
                entryLoadout = new Loadout(handle.playerRings(), handle.playerShield());
                phase = Phase.NEXT;
            }
            handle.leave();
        } else if (step.playerDead()) {
            onDeath();
        }
    }

    private void onDeath() {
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
            // The native fast death restart reloads the same encounter and calls onLevelReady.
            phase = Phase.RETRY;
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

    private enum Phase { APPROACH, FIGHT, RETRY, NEXT, RESTART, DONE }
}
