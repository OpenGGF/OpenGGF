# Releasing the previous act's graphics

On `e4fea08ab9`, JFR showed `reclaimLevelPatterns` taking 1.37 ms on
the Spring Yard restart at update 843, 1.82 ms on the Angel Island
return at 907 and 1.07 ms in Collision Chaos at 1,033. A level can give
several IDs to the same physical tile. Freeing that tile requires knowing
when its last reference disappears.

Each atlas page now keeps an integer per slot. It counts the references
to a live slot. Once the last ID goes away, the same integer points to
the next slot available on that page. The first page with space still
wins, with the most recently released slot used first. The level bank
walk clears its own cells directly. A session ID referencing a level
tile keeps the tile alive, including across a prepared level load.

This costs 256 KiB up front per 2,048 × 2,048 page, including sparsely
used pages. The previous map and queue grew with usage. Lower churn does
not imply a smaller heap in every scene.

## Isolate the allocator

[AtlasCycle](../../../../tools/performance/AtlasCycle.java) starts with
2,048 persistent tiles. Each cycle installs 4,096 object tiles and 256
aliases, checks available space and a retained sample, releases the level
and checks both again. It accumulates the physical slot sequence in a
rolling hash. There is no GPU in this experiment.

The two builds ran on the same Linux Ryzen 9 9950X with Java 25. Each
side used three fresh JVMs with 100 warm-up and 120 measured cycles
per JVM. The second comparison used the checked-in probe, with the changed
build first. Each row gives the median of 360 cycles.

| Run | Reclaim CPU | Allocated | Install CPU | Allocated |
| --- | ---: | ---: | ---: | ---: |
| Original | 157.36 µs | 176,144 B | 191.65 µs | 444,416 B |
| Page counters | 29.57 µs | 16 B | 149.64 µs | 208,896 B |
| Original, repeat | 153.76 µs | 176,144 B | 180.34 µs | 444,416 B |
| Page counters, repeat | 30.99 µs | 16 B | 150.23 µs | 208,896 B |

All recorded hashes matched at each iteration. One original fork had
a median of 71,696 B during reclamation. The byte counts include reading
the measurement counters and vary with the JVM.

For each prebuilt worktree use the [isolation wrapper](../../../guide/contributing/testing.md#run-a-small-sample).
Point `probe` to the same Java file for both builds. Generate `target/cp.txt`
with `compile dependency:build-classpath -Dmdep.outputFile=target/cp.txt`.
Give each build an empty `out` directory outside the checkout. Compile
the probe in the preparation step. If `javac` is still running when the
isolation guard samples processes, the wrapper rejects the timing batch.

```bash
export cp="target/classes:$(cat target/cp.txt)" out
printf -v prepare '%q ' javac -proc:none -cp "$cp" -d "$out" "$probe"
python3 tools/performance/run_isolated.py --audit-report "$out/audit.json" \
  --prepare 3 "$prepare" --estimate-seconds 6 --cores 3 --mem 384M -- \
  bash -e -c '
    for fork in 1 2 3; do
      java -XX:ActiveProcessorCount=3 -Xms128m -Xmx256m -cp "$out:$cp" \
        com.openggf.graphics.AtlasCycle > "$out/cycle-$fork.csv"
    done'
```

## Measure the entire transition

In separate unpaced EGL runs on a Radeon RX 9070 XT, all 53,100 updates
per build agreed on the 14 state fields, draw and upload counts and
texture, unpack and buffer bytes. The sample includes every level reset,
return from results and restart into a title card before a title demo
in the following two batches. The runs include rewind, audio synthesis
without a device and a GL finish on each update.

```text
--group openings --only '^(s1-syz1|s2-ooz2|kis2-ooz2|s3k-special|s3k-hcz1|scd-r31a|scd-r71c)-open$' --frames 2250 --repeat 2
--group openings --jump --only '^(scd-r81d|scd-r52a|s1-lz1|s3k-ssz1)-jump$' --frames 2700 --repeat 2
```

| Across 36 matched transitions | Original | Page counters |
| --- | ---: | ---: |
| Median frame work | 24.02 ms | 22.51 ms |
| 90th percentile, nearest rank | 39.22 ms | 37.71 ms |
| Median update CPU | 16.00 ms | 15.27 ms |
| Median frame thread allocation | 8.75 MiB | 7.62 MiB |
| Median total work including 12 frames on either side | 41.96 ms | 39.55 ms |
| Frames over 1/60 s | 29 | 28 |

All 36 allocated less. CPU during the step fell on 28, and 27 completed
sooner overall. The median paired CPU saving was 0.73 ms. Paint and
collection times varied too. The roughly fivefold improvement in the
isolated release loop applies only to that operation.
