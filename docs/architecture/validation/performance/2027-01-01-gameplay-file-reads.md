# A first encounter can block the game thread on a file read

Knuckles landed on a solid object in Sandopolis Act 2. The update took
24.75 ms and used 4.42 ms of CPU on the game thread. Flight Recorder
showed a **19.79 ms read of `PlayableAudioEvents.class`** inside
`ObjectSolidContactController.applyObjectLandingState`. The class load
itself took 19.95 ms, including that read. The entire frame took 26.01 ms.
The name of the class refers to audio, but the delay happened during
collision handling, before sound presentation.

## What repeated

Across the short Sandopolis runs there were 11 misses at nine distinct
updates in the first 1,500 steps of `s3k-soz2-route`. I excluded updates 0–119
and counted a miss when `work_ns × 60 > 1,000,000,000`. Update 1,228
took 27.77 and 30.48 ms in separate passes. Neither result carried a
stack trace.

I replayed the same input four times with class loading logged. In all
four replays, 21 of the 1,380 measured positions had a main-thread engine
class load in the work interval. Those 21 included all nine original
positions. The first load of `SozPushSwitchObjectInstance` landed on
update 1,228 each time. This identifies where to look for a file wait.
It cannot establish what the thread did on a previous run.

These examples come from fresh diagnostic runs. Durations are in ms.
The GL completion wait is part of frame work.

| Update | Build | Work | Game thread CPU | GL finish | Observation |
| ---: | --- | ---: | ---: | ---: | --- |
| 191 | Classes | 26.01 | 5.44 | 0.30 | Flight Recorder read above. Linux also caught 23 samples blocked on that file. |
| 1,153 | Classes | 27.78 | 3.48 | 0.47 | The game thread waited on filesystem metadata and pages. No JVM safepoint overlapped. |
| 1,333 | Classes | 31.90 | 6.56 | 0.39 | Four class files included `PlayerStageHooks` and `PlayableHurtMotion`. |
| 1,333 | JAR | 121.30 | 9.70 | 0.47 | 125 samples found the thread blocked in reads of the application JAR. |
| 1,340 | JAR | 21.38 | 5.80 | 0.48 | 16 more blocked read samples on the same file. |

At 1,333 the player takes damage and loses rings. Packaging still leaves
the game thread exposed to a slow read. The sample counts show what the
thread was doing at those instants. They cannot tell us the exact time
spent waiting or which class a read from the JAR supplied. The comparisons
do not establish that one packaging method generally runs faster.

Logging has its own cost. One 42.05 ms frame in a class-logging run
contained 44 blocked samples in a write. I excluded it from the read
examples. The two packaging runs above used an external observer with
neither verbose JVM logging nor Flight Recorder enabled.

## First loads across 15 workloads

The seven-change build in the earlier level survey missed 60 Hz on 64
of 1,639,082 ordinary gameplay updates. This excludes the first 120 steps,
level changes and the 60 steps either side of a load. One position missed
twice, leaving 63 distinct places to check.

I replayed all 15 affected inputs in fresh JVMs. The renderer, module,
media and input identifiers and the 14-field state digest matched across
361,862 updates. I used these replays only to locate first loads. All
miss counts and frame costs come from the original survey.

| Positions in the replay | With a first engine class load | Total |
| --- | ---: | ---: |
| Where the original run missed 60 Hz | 50 | 63 |
| Other positions within 12 steps of those misses | 38 | 1,300 |

I counted each position once, even where windows overlapped. Counting
both passes separately gives 51 matches for 64 misses. Of the 38 misses
where update time minus game-thread CPU alone exceeded 16.67 ms, 34
matched. A match locates the first use of code. Only a recording of the
slow frame itself can show whether loading that code stalled the game.

The two longest frames occurred on `s3k-lrz-hpz-route`. At update 1,828
(75.28 ms) the replay loaded the checkpoint and its invitation art state.
At 1,830 (90.68 ms) it loaded the stars above the checkpoint. Neither
the 42.46 ms audio interval on `s3k-cnz-reset` at 30,716 nor the 31.33 ms
GL wait on `s3k-soz` at 23,969 had a match. The latter also recorded
garbage collection. Those two delays remain unexplained.

For this check I logged `-Xlog:class+load=info:file=classes.log:timenanos,tid,tags:filecount=0`
to a fresh file per process. I used only definitions from the compiled
engine on the probe's thread and excluded the benchmark tools. I paired
the monotonic and wall clocks before and after each JVM. To exclude
events near frame boundaries I allowed the maximum deviations from the
median clock offsets in the clock samples and the frame log, plus 2 µs.
The margin ranged from 44 µs to 1.05 ms per run. This can miss loads
on short frames.

I repeated six inputs to retain more precise event distances. Using
the same conservative rule with those replays gave 52 matches at the
63 positions and 39 at the 1,300 neighbours. Using each frame's own
clock deviation in place of the worst one in its run gave 54 and 40
respectively. The comparison describes this set of inputs and cannot
predict how often a first encounter will stall.

## A second look at the other 13 misses

I recorded one packaged replay of each of the five traces with a miss
outside the first-load map. These covered Carnival Night, Sandopolis,
Marble Garden, Lava Reef and the Angel Island to Hydrocity run. The
same 14 state fields matched over 199,827 updates. No frame at any of
the 13 positions exceeded 16.67 ms in this replay. The audio interval
at Carnival Night 30,716 took 0.13 ms and the GL wait at Sandopolis
23,969 took 0.25 ms. Four other positions had a class load in the
recording. A first-load map can miss events, even on matching input.

These captures ran while other jobs used the machine. They identify
events inside individual frames. Their timings cannot tell us whether
the package is faster or how often a player would notice a delay.

| Trace and update | Frame work | Evidence from that frame |
| --- | ---: | --- |
| Carnival Night 33,320 | 35.25 ms | Loading `CnzWaterLevelButtonInstance` took 33.37 ms including a 32.55 ms JAR read. Linux recorded 34 samples blocked reading the same file. |
| Lava Reef 23,439 | 21.03 ms | A rewind type check loaded `LrzFlameObjectInstance` in 18.74 ms. Two reads took 9.71 and 8.19 ms. |
| Lava Reef 6,338 | 53.88 ms | The probe measured 49.71 ms around GL completion. Flight Recorder also saw a 47.19 ms garbage collection pause. These durations overlap. A timer around the call cannot isolate GPU work. |
| Angel Island 677 | 33.12 ms | A log write in `Sonic3kSmpsLoader.loadMusic` took 26.71 ms. The probe redirected console output to disk. |

I used the same build and inputs described below. I recorded file
operations, class loads, monitor waits, thread parks and GC pauses with
a 100 µs threshold. I aligned the frame starts to the median offset
between the monotonic and wall clocks in each frame log. I also
sampled the game thread's Linux task state, syscall and wait channel
at roughly 0.8 ms intervals. The scheduler samples exclude the clock
margin at both ends of each frame.

## Would reading ahead prevent a hitch?

I tried two changes in a temporary launcher for the same seven-change
build. One loaded 42 shared contact, damage, audio and lost-ring classes
with `Class.forName(name, false, loader)` before entering the benchmark.
The other read the 53,850,843-byte JAR once in 64 KiB chunks. A third
case ran the same launcher without either change.

I rotated the order across three rounds with the filesystem cache left
alone. I then ran three more rounds, checking that the test JAR had zero
resident bytes before each invocation. Only the private JAR was evicted.
Reading the build identity and starting the JVM could bring pages back
before the first frame. Each run used a fresh JVM and the same 1,500
Sandopolis updates. State and transfer counts matched.

The table gives medians of three runs in ms. Preparation measures the
extra call itself. Damage sums frame work at 1,333 and 1,340 in each
run. It spans two separate frames.

| Cache | Action | Preparation | Damage |
| --- | --- | ---: | ---: |
| Left alone | None | <0.01 | 10.88 |
| Left alone | Load classes | 7.35 | 8.12 |
| Left alone | Read JAR | 9.15 | 9.30 |
| JAR evicted | None | <0.01 | 8.03 |
| JAR evicted | Load classes | 11.49 | 6.46 |
| JAR evicted | Read JAR | 13.35 | 8.63 |

No run missed 60 Hz after warm-up, including the six controls. The
smaller damage timings do not establish that loading classes early
prevents a stall. The experiment also cannot tell us the net change to
startup time. Neither change went into the game.

I also ran the unmodified probe twice per build in both orders with
no recording or scheduler sampling. All eight runs met the budget
on updates 120–1,499. The slowest frame took 6.96 ms with loose
classes and 8.13 ms with the JAR. A short, clean replay can miss the
long waits entirely.

## Reproduction

The original runtime combined the `src/main` changes from #1808
(`98660702dc`), #1773 (`934aa47cbf`), #1810 (`0bf611a1df`), #1813
(`f2445ce7b8`), #1828 (`c84965505b`), #1883 (`0d9b06435e`) and #1854
(`200529267b`) on `e4fea08ab9`. The measurements used a Linux
desktop, Btrfs, a Ryzen 9 9950X, a Radeon RX 9070 XT, Java 25, surfaceless
EGL, rewind and sound synthesis. Each replay had its own JVM. The recorded
movie, renderer, game module, cartridge and 14 state fields matched the
original prefix. The two packaging variants also agreed on draw calls,
upload calls and byte counts for each update.

For the wider check I used these workload IDs in the level suite.
The original timings came from two passes. Each pass used a new JVM per
case with no pacing. The first-load check used one pass per case.

| Selection | Workloads |
| --- | --- |
| 3,600-step opening | `s1-slz2-open` |
| 3,600-step openings with `--jump` | `kis2-scz1-jump`, `s1-lz1-jump`, `s3k-ssz1-jump`, `scd-r71b-jump` |
| Full traces | `s3k-aiz`, `s3k-aiz1_to_hcz_fullrun`, `s3k-cnz-reset`, `s3k-lrz`, `s3k-mgz`, `s3k-soz` |
| Full input movies | `s3k-cnz2-route`, `s3k-fbz1-route`, `s3k-lrz-hpz-route`, `s3k-soz2-route` |

To check another build, follow the
[packaged game procedure](../../../guide/contributing/testing.md#check-the-packaged-game).
In both commands use `--only '^s3k-soz2-route$' --limit 1500`, keeping
the same repeat count and using a new output directory each time.
Use `--warmup 120` when building the reports. First check the controls
without a profiler. Then make a separate capture with `--jfr --repeat 1`
and inspect it with the corresponding frame file.

```bash
casefile="$work/profile/s3k-soz2-route-r1"
python3 tools/performance/level_sweep.py attribute \
    --csv "$casefile.csv" --jfr "$casefile.jfr" --warmup 120 --threshold 16.666667
```

The original diagnosis used a separate Flight Recorder profile with a
100 µs read threshold and class load events. The suite records file reads
and writes lasting at least 1 ms. The report clips each operation to
the part inside the frame. For example, the 19.79 ms read at update 191
is part of the 19.95 ms class load. Adding those durations would count the
read twice.

The benchmark waits for offscreen GL completion. It cannot determine
display latency, audible underruns or the cost of loading Android code.
