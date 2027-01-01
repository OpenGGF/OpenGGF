package com.openggf.game.coop;

import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.rewind.RewindSnapshotDiff;
import com.sun.management.ThreadMXBean;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.ToLongFunction;

import static org.junit.jupiter.api.Assertions.*;

/**
 * #1750. Measure extra work due before a single picture, excluding the ordinary update, draw and audio.
 * Uses the same four acts as OnlineCoopProbe. The clock stops before verification or any logging.
 */
class OnlineReplayCostProbe {
    private static final ThreadMXBean THREAD = (ThreadMXBean) ManagementFactory.getThreadMXBean();
    private record Sample(int tick, int objects, int depth, boolean recapture, long capture, long restore,
                          long wall, long cpu, long bytes) { }

    enum Run {
        GHZ(OnlineAct.Route.GHZ, 2),
        EHZ(OnlineAct.Route.EHZ, 2),
        EHZ_FOUR(OnlineAct.Route.EHZ, 4),
        AIZ(OnlineAct.Route.AIZ, 0),
        PPZ(OnlineAct.Route.PPZ, 0);

        final OnlineAct.Route route;
        final int seats;

        Run(OnlineAct.Route route, int seats) {
            this.route = route;
            this.seats = seats;
        }
    }

    @ParameterizedTest
    @EnumSource(Run.class)
    void replay(Run run, @TempDir Path temp) throws Exception {
        sample(run);
        var log = temp.resolve("constrained.log");
        var child = OnlineCoopProbe.start(log, run.route, OnlineReplayCostProbe.class, List.of("-Xmx512m",
                "-XX:ActiveProcessorCount=1", "-XX:TieredStopAtLevel=1", "-XX:+UseSerialGC"), run.name());
        try {
            assertTrue(child.waitFor(4, TimeUnit.MINUTES), "Constrained profile timed out");
            assertEquals(0, child.exitValue(), "Constrained profile failed");
        } finally {
            if (child.isAlive()) child.destroyForcibly().waitFor();
            try (var lines = Files.lines(log)) {
                lines.filter(line -> child.exitValue() != 0 || line.startsWith("COST ") || line.startsWith("CHECK ") || line.startsWith("DIFF "))
                        .forEach(System.out::println);
            }
        }
    }

    public static void main(String[] args) throws Exception {
        sample(Run.valueOf(args[1]));
    }

    private static void sample(Run run) throws Exception {
        var samples = new ArrayList<Sample>();
        var audit = new Audit();
        try (var act = new OnlineAct(run.route, run.seats)) {
            var inputs = new CoopInputFrame[8];
            boolean impairedRoute = run.route == OnlineAct.Route.EHZ;
            int limit = impairedRoute ? 60 + OnlineLink.TICKS : 16_000;
            for (int tick = 0; tick < limit && !act.finished();) {
                if (tick < 240 || tick % 16 != 0 || tick + inputs.length > limit || pending(act)) {
                    act.step(row(act, tick));
                    tick++;
                    continue;
                }
                var level = GameServices.level().getCurrentLevel();
                var owner = GameServices.level().getObjectManager();
                int objects = owner.getActiveObjectSlotCount();
                long started = System.nanoTime();
                var origin = act.capture();
                long capture = System.nanoTime() - started;
                OnlineAct.Point fourth = null;
                byte[] fourthState = null;
                boolean crossed = false;
                for (int i = 0; i < inputs.length && !act.finished(); i++) {
                    inputs[i] = row(act, tick + i);
                    act.step(inputs[i]);
                    crossed |= pending(act) || GameServices.level().getCurrentLevel() != level
                            || GameServices.level().getObjectManager() != owner;
                    if (i == 3 && !crossed) {
                        fourth = act.capture();
                        fourthState = act.state();
                    }
                }
                if (act.finished()) break;
                if (crossed) {
                    tick += inputs.length;
                    continue;
                }
                var eighth = act.capture();
                var eighthState = act.state();
                var history = new OnlineAct.Point[8];
                // Rotate timing order to distribute the effects of caches and the first restore.
                for (int iVariant = 0; iVariant < 4; iVariant++) {
                    int variant = (tick / 16 + iVariant) % 4;
                    int depth = variant < 2 ? 4 : 8;
                    boolean recapture = variant % 2 != 0;
                    long allocated = THREAD.getCurrentThreadAllocatedBytes();
                    long cpu = THREAD.getCurrentThreadCpuTime();
                    long start = System.nanoTime();
                    act.restore(origin);
                    long restored = System.nanoTime();
                    for (int i = 0; i < depth; i++) {
                        act.step(inputs[i]);
                        if (recapture) history[i] = act.capture();
                    }
                    long wall = System.nanoTime() - start;
                    cpu = THREAD.getCurrentThreadCpuTime() - cpu;
                    allocated = THREAD.getCurrentThreadAllocatedBytes() - allocated;
                    samples.add(new Sample(tick, objects, depth, recapture, capture,
                            restored - start, wall, cpu, allocated));
                    audit.compare(act, tick + depth, depth == 4 ? fourth : eighth,
                            depth == 4 ? fourthState : eighthState);
                }
                java.lang.ref.Reference.reachabilityFence(history);
                act.restore(eighth);
                tick += inputs.length;
            }
            assertTrue(impairedRoute || act.finished(), act::here);
            System.out.println("CHECK cost " + run + " " + act.here() + " replayEnds=" + samples.size()
                    + " gameplayDifferences=" + audit.gameplay + " registryDifferences=" + audit.counts);
        }
        for (int depth : new int[]{4, 8}) for (boolean recapture : new boolean[]{false, true}) {
            var sorted = samples.stream().filter(s -> s.depth == depth && s.recapture == recapture)
                    .sorted(Comparator.comparingInt(Sample::objects)).toList();
            assertTrue(sorted.size() >= 20, "Too few sampled windows");
            report(run, sorted, "all");
            report(run, sorted.subList(sorted.size() * 9 / 10, sorted.size()), "busy");
        }
    }

    private static CoopInputFrame row(OnlineAct act, int tick) {
        if (act.route == OnlineAct.Route.EHZ) {
            if (tick < 60) return CoopInputFrame.NEUTRAL;
            int i = tick - 60;
            boolean four = act.roster.seats().size() == 4;
            return new CoopInputFrame(OnlineLink.script(0, i), OnlineLink.script(1, i),
                    four ? OnlineLink.script(2, i) : 0, four ? OnlineLink.script(3, i) : 0);
        }
        return new CoopInputFrame(act.nextPad(), act.roster == null ? 0 : OnlineLink.partner(tick), 0, 0);
    }

    private static boolean pending(OnlineAct act) {
        return act.game.loop().getCurrentGameMode() != GameMode.LEVEL || GameServices.fade().hasPendingCompletion();
    }

    // Measurement, separate from the clock. Keep all the strict registry comparisons, including
    // objects with no portable equality, and distinguish them from changes to observable gameplay.
    private static final class Audit {
        final Map<String, Integer> counts = new LinkedHashMap<>();
        int gameplay;

        void compare(OnlineAct act, int tick, OnlineAct.Point expected, byte[] state) throws Exception {
            if (!Arrays.equals(state, act.state()) && ++gameplay == 1) {
                System.out.println("DIFF gameplay " + act.here());
            }
            var original = expected.game().entries();
            var replay = act.capture().game().entries();
            assertEquals(original.keySet(), replay.keySet(), "Changed registry at " + tick);
            original.forEach((key, value) -> {
                if (RewindSnapshotDiff.keyEquals(key, value, replay.get(key))) return;
                if (counts.merge(key, 1, Integer::sum) == 1) {
                    System.out.println("DIFF " + act.route + " input " + tick + " "
                            + RewindSnapshotDiff.diffKey(key, value, replay.get(key)).getFirst());
                }
            });
        }
    }

    private static void report(Run route, List<Sample> rows, String group) {
        var worst = rows.stream().max(Comparator.comparingLong(Sample::wall)).orElseThrow();
        System.out.printf(Locale.ROOT, "COST %s %s %s n=%d slots=%d-%d depth=%d recapture=%s "
                        + "capture50=%.3f restore50=%.3f wall50/95/99=%.3f/%.3f/%.3f "
                        + "cpu50/95=%.3f/%.3f KiB50=%.1f worst=%.3f@%d overBudget=%d%n",
                ManagementFactory.getRuntimeMXBean().getInputArguments().contains("-XX:TieredStopAtLevel=1")
                        ? "C1" : "desktop", route, group, rows.size(), rows.getFirst().objects, rows.getLast().objects, worst.depth,
                worst.recapture, ms(rows, Sample::capture, 50), ms(rows, Sample::restore, 50),
                ms(rows, Sample::wall, 50), ms(rows, Sample::wall, 95), ms(rows, Sample::wall, 99),
                ms(rows, Sample::cpu, 50), ms(rows, Sample::cpu, 95),
                percentile(rows, Sample::bytes, 50) / 1024.0, worst.wall / 1e6, worst.tick,
                rows.stream().filter(s -> s.wall > 1_000_000_000L / 60).count());
    }

    private static double ms(List<Sample> rows, ToLongFunction<Sample> metric, int percent) {
        return percentile(rows, metric, percent) / 1e6;
    }

    private static long percentile(List<Sample> rows, ToLongFunction<Sample> metric, int percent) {
        long[] values = rows.stream().mapToLong(metric).sorted().toArray();
        return values[(int) Math.ceil(values.length * percent / 100.0) - 1];
    }
}
