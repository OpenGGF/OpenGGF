package openggf.bossrush;

import com.openggf.control.LogicalInputSnapshot;
import com.openggf.game.ShieldType;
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
import com.openggf.mods.ui.LevelOverlayCanvas;

import java.util.HashMap;
import java.util.List;

/** Observes the real mod's host through the same API a title-entry scene receives. */
public final class BossRushTestDriver implements ModScene {
    private BossRushSettings settings;
    private List<BossRushEncounter> route;
    private BossRushRun run;
    private BossRushRecords records;
    private BossRushTally tally;
    private BossRushRecords.Bests previousBests;
    private boolean saved;
    private int comparisonTotal;
    private int[] comparisonSplits;
    private SceneGameplay launcher;
    private boolean launched;
    private BossRushScene menu;
    private SceneContext menuContext;
    public boolean entered;
    public RunHandle handle;
    public RunLevelStart ready;
    public RunStep step;
    public LogicalInputSnapshot input;
    public RunEndReason ended;
    public int loads;
    public long arenaStep = -1;

    public static void drawBarrier(LevelOverlayCanvas canvas, RunHandle.RunwayJoin join) {
        BossRushPresentation.drawSupport(canvas, join);
    }

    public BossRushTestDriver(String... ids) {
        this(false, ids);
    }

    /** Use the actual setup, launch, results and storage path, with the same frame observer. */
    public static BossRushTestDriver menu(List<String> installed) {
        return menu(installed, "sonic");
    }

    public static BossRushTestDriver menu(List<String> installed, String expectedRunner) {
        var choices = BossRushGames.available(installed);
        var character = BossRushSettings.Character.valueOf(expectedRunner.toUpperCase(java.util.Locale.ROOT));
        var settings = new BossRushSettings(3, 3, BossRushSettings.LifeLoss.RETRY_BOSS, character);
        if (!choices.isEmpty()) {
            var scope = choices.getFirst();
            if (!scope.characters().contains(character)) {
                throw new IllegalArgumentException("Unsupported runner for " + scope.label);
            }
            settings = settings.withGames(scope);
        }
        return new BossRushTestDriver(settings);
    }

    private BossRushTestDriver(BossRushSettings setup) {
        settings = setup;
        route = settings.route();
        menu = new BossRushScene();
    }

    public int storedTotal() {
        return records.load(settings, route).total();
    }

    public int storedFullGameTotal(String gamesCode) {
        var preset = java.util.Arrays.stream(BossRushGames.values())
                .filter(g -> g.code.equals(gamesCode)).findFirst().orElseThrow();
        var fullSettings = settings.withGames(preset);
        return records.load(fullSettings, fullSettings.route()).total();
    }

    public String encounterGame(int index) {
        return route.get(index).gameId();
    }

    public static BossRushTestDriver island(String characterCode) {
        var character = BossRushSettings.Character.valueOf(characterCode.toUpperCase(java.util.Locale.ROOT));
        return new BossRushTestDriver(character, BossRushSonic3k.route(character));
    }

    public String activeArena() {
        if (run == null || step == null || !step.bossArenaActive()) return null;
        // The defeating hit stops the split before the escape releases the arena.
        if (!run.splits().isEmpty() && run.splits().getLast().encounter() == run.currentEncounter()) return null;
        return settings.character().code + "-" + run.currentEncounter().id();
    }

    public List<String> encounterIds() {
        return route.stream().map(BossRushEncounter::id).toList();
    }

    public static List<String> customUnits(String game, String runner) {
        var character = BossRushSettings.Character.valueOf(runner.toUpperCase(java.util.Locale.ROOT));
        return BossRushCustomRoute.catalog(List.of(game), character).stream()
                .map(unit -> String.join("+", unit.encounters().stream().map(BossRushEncounter::id).toList()))
                .toList();
    }

    public boolean linkedEncounter(int index) {
        return route.get(index).linked();
    }

    public int exitExtensionX() {
        return run.splits().getLast().encounter().departure().bank().extensionX();
    }

    public static BossRushTestDriver cartridges(String characterCode, String... ids) {
        var character = java.util.Arrays.stream(BossRushSettings.Character.values())
                .filter(option -> option.code.equals(characterCode)).findFirst().orElseThrow();
        var catalogue = java.util.stream.Stream.of(BossRushEncounter.sonic1(), BossRushEncounter.sonic2(),
                BossRushSonic3k.route(character)).flatMap(List::stream).toList();
        var route = java.util.Arrays.stream(ids).map(id -> catalogue.stream()
                .filter(entry -> entry.id().equals(id)).findFirst().orElseThrow(() -> new IllegalArgumentException(id)))
                .toList();
        return new BossRushTestDriver(character, route);
    }

    /** Launch a specific route through the same fixed rules and record scope as the Hard picker. */
    public static BossRushTestDriver hard(String characterCode, String... ids) {
        var driver = cartridges(characterCode, ids);
        driver.settings = driver.settings.withCustomRoute(driver.route).hardMode();
        return driver;
    }

    private BossRushTestDriver(BossRushSettings.Character character, List<BossRushEncounter> catalogue) {
        this(character, catalogue, BossRushSettings.Carry.ALL);
    }

    public static BossRushTestDriver finale(String character, String carry, String... ids) {
        var run = cartridges(character, ids);
        return new BossRushTestDriver(run.settings.character(), run.route, BossRushSettings.Carry.valueOf(carry));
    }

    private BossRushTestDriver(BossRushSettings.Character character, List<BossRushEncounter> catalogue,
                               BossRushSettings.Carry carry) {
        settings = new BossRushSettings(3, 3, BossRushSettings.LifeLoss.RETRY_BOSS, character,
                BossRushSettings.RestStopSupplies.RESTOCK, carry);
        route = catalogue;
    }

    public BossRushTestDriver(boolean tails, String... ids) {
        settings = new BossRushSettings(3, 3, BossRushSettings.LifeLoss.RETRY_BOSS,
                tails ? BossRushSettings.Character.TAILS : BossRushSettings.Character.SONIC);
        var catalogue = java.util.stream.Stream.concat(BossRushEncounter.sonic1().stream(),
                BossRushEncounter.sonic2().stream()).toList();
        route = java.util.Arrays.stream(ids).map(id -> catalogue.stream()
                .filter(entry -> entry.id().equals(id)).findFirst().orElseThrow()).toList();
    }

    public BossRushTestDriver(int rings, int lives, boolean restart, boolean tails, int... zones) {
        this(rings, lives, restart, tails, false, zones);
    }

    public BossRushTestDriver(int rings, int lives, boolean restart, boolean tails, boolean sharedStock, int... zones) {
        settings = new BossRushSettings(rings, lives,
                restart ? BossRushSettings.LifeLoss.RESTART_RUN : BossRushSettings.LifeLoss.RETRY_BOSS,
                tails ? BossRushSettings.Character.TAILS : BossRushSettings.Character.SONIC,
                sharedStock ? BossRushSettings.RestStopSupplies.SHARED_STOCK : BossRushSettings.RestStopSupplies.RESTOCK);
        var catalogue = BossRushEncounter.sonic2();
        route = java.util.Arrays.stream(zones).mapToObj(catalogue::get).toList();
    }

    /** Two real encounters without advertising an unfinished catalogue in the scene. */
    public record Fight(String id, String name, RunHandle.Destination target) { }

    /** Cold standalone entry for validating terrain and event owners before cataloguing an encounter. */
    public BossRushTestDriver(Fight source, String characterCode) {
        var character = java.util.Arrays.stream(BossRushSettings.Character.values())
                .filter(option -> option.code.equals(characterCode)).findFirst().orElseThrow();
        settings = new BossRushSettings(3, 3, BossRushSettings.LifeLoss.RETRY_BOSS, character);
        route = List.of(encounter(source, null));
    }

    /** Use the shipping departure even when testing a closer starting position. */
    public BossRushTestDriver(Fight source, Fight destination) {
        settings = new BossRushSettings(17, 3, BossRushSettings.LifeLoss.RETRY_BOSS, BossRushSettings.Character.SONIC);
        var first = java.util.stream.Stream.concat(BossRushEncounter.sonic1().stream(), BossRushEncounter.sonic2().stream())
                .filter(e -> e.gameId().equals(source.target().gameId()) && e.id().equals(source.id()))
                .findFirst().orElseThrow();
        route = List.of(encounter(source, first.departure()), encounter(destination, null));
    }

    private static BossRushEncounter encounter(Fight fight, BossRushEncounter.Departure departure) {
        var target = fight.target();
        var e = target.encounter();
        return new BossRushEncounter(fight.id(), fight.name(), target.gameId(), e.zone(), e.act(), target.apparentAct(),
                new BossRushEncounter.Arrival(e.centreX(), e.centreY(), 0, e.musicId()), departure,
                BossRushEncounter.Tier.ZONE);
    }

    private boolean declareRoute = true;

    /** Exercise the API's unplanned-route path as a first-fight control. */
    public void omitRouteHint() { declareRoute = false; }

    public void launchPassage(SceneGameplay gameplay) {
        previousBests = new BossRushRecords.Bests(BossRushRecords.NO_BEST, java.util.Map.of());
        observe(gameplay);
        run.launch(launcher);
    }

    public boolean startsRunway() { return run.startsRunway(); }

    public boolean inFight() { return run.inFight(); }

    public BossRushTestDriver withComparisonTimes(int total, int... splits) {
        comparisonTotal = total;
        comparisonSplits = splits.clone();
        return this;
    }

    public BossRushTestDriver withPitStops(String mode) {
        settings = settings.withPitStops(BossRushSettings.PitStops.valueOf(mode));
        return this;
    }

    public boolean pitStopDueAfter(int encounterIndex) {
        return run.pitStopAfter(encounterIndex);
    }

    public String currentEncounterId() {
        return run.currentEncounter().id();
    }

    public String pitStops() {
        return settings.pitStops().name();
    }

    @Override
    public void enter(SceneContext ctx) {
        records = new BossRushRecords(ctx.storage());
        if (comparisonSplits != null) {
            var frames = new HashMap<BossRushEncounter, Integer>();
            for (int index = 0; index < comparisonSplits.length; index++) {
                frames.put(route.get(index), comparisonSplits[index]);
            }
            if (!records.save(settings, new BossRushRun.Result(true, List.of(), comparisonTotal, 0, 0, 0, null, frames))) {
                throw new IllegalStateException("Could not seed the fixture's previous times");
            }
        }
        previousBests = records.load(settings, route);
        observe(ctx.gameplay());
        if (menu != null) {
            menuContext = observing(ctx);
            menu.enter(menuContext);
        }
        entered = true;
    }

    /** Forward input, canvas, storage and launch to the actual scene context.
     * Decorate only the gameplay port so the fixture can see the native callbacks. */
    private SceneContext observing(SceneContext ctx) {
        return (SceneContext) java.lang.reflect.Proxy.newProxyInstance(SceneContext.class.getClassLoader(),
                new Class<?>[]{SceneContext.class}, (proxy, method, args) -> {
                    if (method.getReturnType() == SceneGameplay.class) return launcher;
                    try {
                        return method.invoke(ctx, args);
                    } catch (java.lang.reflect.InvocationTargetException failure) {
                        throw failure.getCause();
                    }
                });
    }

    private void observe(SceneGameplay gameplay) {
        if (menu == null) run = new BossRushRun(settings, route, previousBests);
        launcher = new SceneGameplay() {
            @Override public List<String> availableGames() { return gameplay.availableGames(); }

            @Override
            public RunHandle launch(RunSpec spec, RunHost host) {
                if (menu != null) {
                    run = (BossRushRun) host;
                    settings = run.settings();
                    route = run.route();
                    previousBests = records.load(settings, route);
                    ended = null;
                }
                handle = gameplay.launch(spec, new RunHost() {
                    private long setup;
                    private boolean planned;

                    @Override public List<RunHandle.Destination> routeEntries() {
                        planned = declareRoute;
                        if (Boolean.getBoolean("openggf.test.measureRouteSetup")) {
                            planned &= !Boolean.getBoolean("openggf.test.omitRouteHint");
                            setup = System.nanoTime();
                        }
                        return planned ? host.routeEntries() : List.of();
                    }

                    @Override
                    public void onLevelReady(RunLevelStart start) {
                        if (setup != 0) {
                            long elapsed = System.nanoTime() - setup;
                            System.out.printf("Menu setup %d fights planned=%s %d ns%n", route.size(), planned, elapsed);
                            setup = 0;
                        }
                        loads++;
                        ready = start;
                        step = null;
                        arenaStep = -1;
                        host.onLevelReady(start);
                    }

                    @Override public boolean holdsPlayerInput() { return host.holdsPlayerInput(); }
                    @Override public boolean admitStep(RunInput frame) {
                        input = frame.input();
                        return host.admitStep(frame);
                    }

                    @Override
                    public void afterStep(RunStep next) {
                        if (next.bossArenaActive() && (step == null || !step.bossArenaActive())) {
                            arenaStep = next.ordinal();
                        }
                        step = next;
                        host.afterStep(next);
                    }

                    @Override public void drawRunwayJoin(LevelOverlayCanvas canvas, RunHandle.RunwayJoin join) {
                        host.drawRunwayJoin(canvas, join);
                    }

                    @Override public void drawOverlay(LevelOverlayCanvas canvas) { host.drawOverlay(canvas); }

                    @Override public void onRunEnded(RunEndReason reason) { host.onRunEnded(reason); }
                });
                return handle;
            }
        };
    }

    @Override
    public void update(SceneContext ctx) {
        if (menu != null) {
            input = ctx.input();
            menu.update(menuContext);
            return;
        }
        if (!launched) {
            launched = true;
            run.launch(launcher);
        } else if (ended == null) {
            input = ctx.input();
        }
    }

    @Override
    public void resumed(SceneContext ctx, RunEndReason reason) {
        if (menu != null) {
            ended = reason;
            menu.resumed(menuContext, reason);
            if (run.result() != null) saved = storedTotal() == run.result().totalFrames();
            return;
        }
        if (!run.chainFrom(launcher, reason)) {
            ended = reason;
            if (run.result() != null) {
                saved = records.save(settings, run.result());
                tally = BossRushTally.load(ctx.art(), run);
            }
        }
    }

    @Override
    public void draw(SceneContext ctx, SceneCanvas canvas) {
        if (menu != null) {
            menu.draw(ctx, canvas);
            return;
        }
        if (ended != null && run.result() != null) {
            BossRushPresentation.drawResults(canvas, run.result(), previousBests, saved, 0, 0, "A", "B", tally);
        }
    }

    public boolean restStopVisible() {
        return run.restStop() != null && !run.restStop().continued();
    }

    public RunHandle.StopView stopView() { return handle.runwayStop(); }

    public java.util.Map<Integer, com.openggf.game.mutators.MonitorContent> monitors() {
        return run.restStop().monitors();
    }

    public int monitorX(com.openggf.game.mutators.MonitorContent content) {
        return run.restStop().monitors().entrySet().stream()
                .filter(e -> e.getValue() == content).mapToInt(java.util.Map.Entry::getKey).findFirst().orElseThrow();
    }

    public String restStopSplitId() {
        return run.splits().getLast().encounter().id();
    }

    public boolean restStopOffersShield() {
        return run.restStop().shieldAvailable(handle.playerShield());
    }

    public boolean restStopOffersRings() {
        return run.restStop().ringsAvailable();
    }

    public record Comparison(String id, int split, int total, Long splitDelta, Long totalDelta) { }

    public Comparison lastComparison() {
        var last = run.splits().getLast();
        return new Comparison(last.encounter().id(), last.frames(), last.totalFrames(),
                last.splitDelta(), last.totalDelta());
    }

    public int previousBestTotal() {
        return previousBests.total();
    }

    public int previousBestSplit(int encounter) {
        return previousBests.split(route.get(encounter));
    }

    public Result result() {
        var result = run.result();
        return result == null ? null : new Result(result.cleared(), result.totalFrames(), result.deaths(),
                result.retries(), result.rings(), result.shield(), saved);
    }

    public record Result(boolean cleared, int totalFrames, int deaths, int retries, int rings, ShieldType shield,
                         boolean saved) { }

    public static int runwayRepeatWidth() {
        return BossRushEncounter.REPEAT_WIDTH;
    }

    public static RunHandle.Runway runway(int zone) {
        return BossRushEncounter.sonic2().get(zone).departure().runway();
    }

    public static RunHandle.Destination arrival(int zone) {
        return BossRushEncounter.sonic2().get(zone).target();
    }

    public static int referenceCameraX(int zone) {
        return BossRushEncounter.sonic2().get(zone).arrival().cameraX();
    }

    public List<Integer> splitFrames() {
        return run.splits().stream().map(BossRushRun.Split::frames).toList();
    }

    public List<String> splitIds() {
        return run.splits().stream().map(s -> s.encounter().id()).toList();
    }
}
