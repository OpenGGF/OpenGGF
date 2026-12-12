package openggf.bossrush;

import com.openggf.mods.run.RunEndReason;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.run.RunHost;
import com.openggf.mods.run.RunInput;
import com.openggf.mods.run.RunLevelStart;
import com.openggf.mods.run.RunSpec;
import com.openggf.mods.run.RunStep;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import com.openggf.mods.scene.SceneGameplay;

import java.util.List;

/** Observes the real mod's host through the same API a title-entry scene receives. */
public final class BossRushTestDriver implements ModScene {
    private final BossRushRun run;
    private SceneGameplay launcher;
    private boolean launched;
    public RunHandle handle;
    public RunLevelStart ready;
    public RunStep step;
    public RunEndReason ended;
    public int loads;
    public long arenaStep = -1;

    public BossRushTestDriver(int rings, int lives, boolean restart, boolean tails, int... zones) {
        var settings = new BossRushSettings(rings, lives,
                restart ? BossRushSettings.LifeLoss.RESTART_RUN : BossRushSettings.LifeLoss.RETRY_BOSS,
                tails ? BossRushSettings.Character.TAILS : BossRushSettings.Character.SONIC);
        var catalogue = BossRushEncounter.sonic2();
        var entries = java.util.Arrays.stream(zones).mapToObj(catalogue::get).toList();
        run = new BossRushRun(settings, entries);
    }

    @Override
    public void enter(SceneContext ctx) {
        launcher = new SceneGameplay() {
            @Override public List<String> availableGames() { return ctx.gameplay().availableGames(); }

            @Override
            public RunHandle launch(RunSpec spec, RunHost host) {
                handle = ctx.gameplay().launch(spec, new RunHost() {
                    @Override
                    public void onLevelReady(RunLevelStart start) {
                        loads++;
                        ready = start;
                        step = null;
                        arenaStep = -1;
                        host.onLevelReady(start);
                    }

                    @Override public boolean admitStep(RunInput input) { return host.admitStep(input); }

                    @Override
                    public void afterStep(RunStep next) {
                        if (next.bossArenaActive() && (step == null || !step.bossArenaActive())) {
                            arenaStep = next.ordinal();
                        }
                        step = next;
                        host.afterStep(next);
                    }

                    @Override public void onRunEnded(RunEndReason reason) { host.onRunEnded(reason); }
                });
                return handle;
            }
        };
    }

    @Override
    public void update(SceneContext ctx) {
        if (!launched) {
            launched = true;
            run.launch(launcher);
        }
    }

    @Override
    public void resumed(SceneContext ctx, RunEndReason reason) {
        if (!run.chainFrom(launcher, reason)) {
            ended = reason;
        }
    }

    @Override public void draw(SceneContext ctx, SceneCanvas canvas) { }

    public static RunHandle.Runway runway(int zone) {
        return BossRushEncounter.sonic2().get(zone).departure().runway();
    }

    public static RunHandle.Encounter arrival(int zone) {
        return BossRushEncounter.sonic2().get(zone).destination();
    }

    public static int referenceCameraX(int zone) {
        return BossRushEncounter.sonic2().get(zone).arrival().cameraX();
    }

    public List<Integer> splitFrames() {
        return run.splits().stream().map(BossRushRun.Split::frames).toList();
    }
}
