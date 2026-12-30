# Where the level benchmark missed a frame

At 60 updates a second the game has 16.67 ms for each one. The most
frequent recurring slowdowns in this sweep came when the game changed scenes
or reset the level clock. **137 of 170 groups** that missed the budget
on both passes were in that category. Of 804 warm updates classified
as transitions, 318 ran long. The same inputs often restart a level or
finish a special stage. The proportions depend on how often the inputs
hit those events. They cannot predict the frequency in a player session.

## What to look at first

- **A visible pause during a restart.** R81D in Sonic CD still needed
  39–42 ms at a restart with 60 Hz pacing. Separate loading, rewind and
  first use of new objects from drawing the next picture.
- **Judder during otherwise steady play.** Compare when the renderer
  finished with when the picture reached the panel. In Green Hill the
  phone presented 13 uneven intervals in a row while the corresponding
  ready times stayed inside tolerance.
- **A spike in GL traffic.** Measure what was submitted and how long
  the game thread spent preparing and issuing the call. A large transfer
  can fit comfortably inside the budget. In Hill Top, preparing the
  background was itself expensive.

[Run the suite](#how-to-repeat-the-sweep) · [Route coverage](#how-much-ground-the-inputs-reached) ·
[Combined builds](#testing-four-runtime-changes-together) · [Phone pacing](#why-the-suite-includes-a-display-check) ·
[Upload timing](#the-cost-of-measuring-an-upload) · [First draw](#a-wait-at-the-first-draw-with-a-shader) ·
[Rewind](#first-rewind-capture-after-a-level-change)

## Survey totals

The 434 workloads produced 868 runs and 5,024,208 measured updates.
Both passes of each workload matched for the observed state, input
and renderer. The cases include 65 Sonic 1, 66 Sonic 2, 48 Knuckles in
Sonic 2, 106 Sonic 3 & Knuckles and 149 Sonic CD workloads. These counts
include different inputs through the same areas.

| Workload | Cases | Steps after warm-up | Over 16.67 ms | Groups on both passes |
|---|---:|---:|---:|---:|
| Openings including stages and bonus games | 204 | 1,224,000 | 243 | 94 |
| Alternate input in ordinary openings | 157 | 942,000 | 121 | 49 |
| Recorded traces | 60 | 1,687,200 | 52 | 9 |
| Longer input movies | 13 | 650,208 | 51 | 18 |
| All | 434 | 4,503,408 | 467 | 170 |

| Scene after warm-up | Steps | Over 16.67 ms | Groups on both passes |
|---|---:|---:|---:|
| Level play | 4,121,960 | 68 | 1 |
| Special and bonus play | 152,026 | 0 | 0 |
| Scene or level-clock change | 804 | 318 | 137 |
| After returning to title | 172,772 | 77 | 30 |
| Other, including results | 55,846 | 4 | 2 |

The first 600 steps of every run contributed 520,800 cold samples with
1,285 misses. A scene transition inside a later demo stays in the
after-title row. Cold and warm describe the measurement window. A class
or a shader can still be used for the first time late in a level.

The 68 level misses spanned 40 workloads. In 43, stepping took more
than 8.33 ms. In 18, painting did. In 13, waits inside `glFinish` alone
took that long. None spent that long inside the upload calls. Those
sets overlap. Each warrants a check with its own clock.

The ordinary cases include 19 Sonic 1 openings, 20 Sonic 2, 20
Knuckles in Sonic 2, 28 Sonic 3 & Knuckles and 70 US disc variants
for Sonic CD. Sonic CD variants include different eras of an act.
Bonus games, special-stage layouts and input variations are separate
workloads. The 60 standalone traces and 13 input routes use the
supported drivers. This is different from running every fixture in
the correctness suite. Chained, already-in-progress or special-purpose
fixtures can need a different entry contract.

## How much ground the inputs reached

In the 157 ordinary openings I ran one pass holding Right and one
pressing A periodically as well, then repeated each pass. Only count
the leader during level play. Ignore initial entry, resets, absent players,
menus and demos after the game returns to the title. Include warm-up.

| Per-opening coverage | Right | Union of both inputs |
|---|---:|---:|
| Distinct 16 × 16 pixel cells | 22,347 | 69,883 |
| Distinct 16 pixel columns | 13,948 | 28,113 |

Each zone and act has its own coordinates. The totals sum individual
openings. Two openings can reach the same place. The jump input visited
more cells in 137 cases, fewer in 18 and the same number in two. It
added horizontal ground in 113. It can also jump in place.

For example, both inputs together reached just three columns in
Hydrocity Act 2. The `s3k-hcz` recording reached 1,050 columns in
that act, and all 19,438 live positions included in this count matched
the recording exactly. `s1-sbz3` reached 237 columns in Scrap Brain
Act 3, compared with eight across both openings. Conversely,
`s3k-aiz1_to_hcz_fullrun` only contributed level steps from Angel
Island in this survey. Read the reported zone and act IDs alongside
the case name.

The openings do not certify a complete playthrough. The trace driver
reports positions only for the steps it measures. A route movie supplies
input without a reference position. Matching the 14 fields across runs
does not prove visual correctness, special-stage state, or that an
unrecorded input took the right path.

The follow-up report counts columns and cells in each zone and act
separately. The union above also needs the frame logs. Take the first
accepted pass of each input. For each step labelled `level` by
`level_report.scenes` with `has_player=1`, form the set of
`(zone, act, main_x // 16, main_y // 16)`. Omit the final component
for horizontal coverage. Take the union within each opening before
summing.

For the first passes of 60 trace inputs, 808,103 of 879,600 measured
steps had the exact recorded player position. Another 8,778 were within
16 pixels on both axes. The remaining 62,719 were farther away. Eight
traces had at least one difference, including a Sky Sanctuary opening
which stayed within the tolerance. Among the 52 warm updates over
budget on both passes taken together, 50 had the exact recorded position.
The exceptions were Mushroom Hill at 3,435 and 8,467. A trace offset is
a warning about the route. It says nothing about the cost of the
original game.

## Follow-up changes

| Observation | Change tested | What to check |
|---|---|---|
| [Palmtree Panic](https://github.com/OpenGGF/OpenGGF/pull/1769) | Keep background descriptors when only the scroll repeat distance changes. Seven warm transitions saved 7.5 MiB in total across the three tested openings per pass. | Check shifts and partial residency. The p99 did not consistently improve. |
| [Hill Top](https://github.com/OpenGGF/OpenGGF/pull/1773) | Avoid repeated mapping work in the unshifted full background build. Median earthquake work fell from 12.35 to 7.68 ms in Act 1 and from 12.02 to 6.40 ms in Act 2. | The isolated 222 ms upload did not repeat in the pause study. A faster map build cannot prevent driver waits. |
| [Angel Island](https://github.com/OpenGGF/OpenGGF/pull/1775) | Group sparse pattern rows into bands. In the opening the same 3,000 warm updates submitted 28.98 MiB instead of 208.70 MiB. | Upload calls rose from 13,269 to 14,221. Check calls, bytes, pixels and work time separately. |
| [Sonic CD object art](https://github.com/OpenGGF/OpenGGF/pull/1781) | Share private immutable tile data until a write or external access. Median allocation saving across 70 variants was 51.06%. | All 48 warm restart measurements in the paired builds still ran long. |

These comparisons cover different updates and builds. Do not add the
speedups or turn a reduction in submitted bytes into a frame-rate claim.
The timings above are from the focused comparisons in the linked reports.

## Revisiting the five openings with the most GL calls

The original survey predates [water surface batching](https://github.com/OpenGGF/OpenGGF/pull/1596).
The five openings with the most upload calls per warm update all had
water. I replayed those five cases, the full Hydrocity trace and a dry
Green Hill control on `daeaf995ba`, which includes the scaled-tile fix
in `d87f759cab`. For the individual-tile path a local control omitted
only the call to `PatternRenderCommand.groupWaterSurface` in
`GraphicsSceneInternalAccess.drawWaterSurface`. The grouped path used
the unchanged build. The normal, jump and trace groups ran twice per
path, reversing which path ran first for the jump group.

All 28 runs matched their original observed state. The following means
cover every warm update, including those without visible water. Changed
counts the updates in one pass where the draw count fell. Median work is
the average of the two runs' medians, in milliseconds.

| Case | Changed / warm | Upload calls per update | Client KiB per update | Median work |
|---|---:|---:|---:|---:|
| Aquatic Ruin 1 | 3,000 / 3,000 | 159.60 → 6.60 | 9.59 → 11.62 | 0.659 → 0.610 |
| Chemical Plant 2, jump | 2,881 / 3,000 | 154.66 → 7.96 | 7.91 → 9.86 | 0.696 → 0.651 |
| Labyrinth 1 | 3,000 / 3,000 | 148.02 → 7.02 | 7.64 → 9.52 | 0.639 → 0.591 |
| Knuckles, Aquatic Ruin 1, jump | 2,317 / 3,000 | 126.35 → 8.35 | 7.45 → 9.01 | 0.673 → 0.640 |
| Labyrinth 1, jump | 2,441 / 3,000 | 121.92 → 7.19 | 8.37 → 9.89 | 0.628 → 0.587 |
| Hydrocity replay | 9,339 / 28,683 | 58.92 → 13.01 | 12.91 → 13.52 | 0.446 → 0.428 |
| Green Hill 1 | 0 / 3,000 | 4.98 → 4.98 | 18.73 → 18.73 | 0.508 → 0.505 |

Across 46,683 warm updates per pass, grouping eliminated 1,112,366
draws and 3,337,098 uploads. It added 45,413,760 bytes of vertex data.
Each draw has three streams. A grouped tile uses two triangles with
six vertices instead of a four-vertex fan, adding two vertices of five
floats each. That accounts for all of the changes in buffered bytes.
Texture submissions and unpack byte counts matched at every step.

On this desktop the timing effects were much smaller than the call
counts suggest. On the Labyrinth jump input, p99 work increased from
1.53–1.61 to 1.62–1.66 ms. The number of warm misses stayed the same
in every tested case. Retain controls for bytes, call counts and elapsed
work when checking a rendering change.

## Testing four runtime changes together

I compared 18 workloads on `daeaf995ba` with a local build on the
same base (`60a02283c5`). Both include water batching. The second
build combines 23 source, test and benchmark files from that analysis
revision, `7fccef85c8` (background residency), `7d5235a1dd` (full
builds), `f439f4a553` (atlas), `ea0e54607e` (CD art) and `a4136a350b`
(stage selection). Each pair of branches merged cleanly. I used the
merged file where two branches edited the same source. Changes to
the reporting tools after this comparison are outside the tested set.

The workloads include demanding cases from the individual studies.
There were two fresh processes per workload and build, with the build
order varied across batches. All 700,440 updates matched across builds
for the observed state, input and draw counts. The table gives submitted
client data per pass after warm-up. Upload sizes and counts repeated
exactly on each build.

| Scene | Steps per pass | Original MiB | Combined MiB | Upload calls per pass |
|---|---:|---:|---:|---:|
| Level play | 122,080 | 1,633.36 | 1,191.16 | 1,341,860 → 1,344,400 |
| Special and bonus play | 4,555 | 964.57 | 964.57 | 32,219 → 32,219 |
| Scene or clock change | 18 | 14.12 | 13.95 | 8,713 → 8,718 |
| Other | 923 | 3.49 | 3.49 | 1,243 → 1,243 |
| After returning to title | 36,734 | 3,378.68 | 522.75 | 297,725 → 311,287 |
| All | 164,310 | 5,994.22 | 2,695.92 | 1,681,760 → 1,697,867 |

**Level play alone submitted 27.1% less.** Including special and bonus
play gives 17.0% less. Across all scenes the drop was 55.0%, but 86.6%
of the bytes saved came after the return to title on two input movies.
Those were 27,389 steps of `s3k-soz2-route` and 9,345 of `s3k-ssz1-route`.
It would be misleading to attribute those savings to Sandopolis and Sky
Sanctuary gameplay.

Across two passes the original had 24 warm misses and the combined build had 25.
Ten groups recurred on each build, all on transitions or after the title.
In five workloads the combined build's p99 range was higher, in three it
was lower and in ten the ranges overlapped. Two runs measure little of
the variation between launches. The comparison shows a repeatable drop
in traffic. It gives no evidence of a general improvement in frame timing.

Two misses in level play occurred on just one combined run each. On
Hill Top Act 2 at 3,134, the background build took 2.21 ms, but a single
upload took 29.09 ms. The game thread used 33.91 ms of CPU during the
34.91 ms update. The second run took 8.15 ms in total. On Lava Reef
at 37,937, a different pattern appeared. The objects section took
16.96 ms but the game thread consumed just 1.37 ms of CPU across the
entire 18.32 ms update. Neither update reported a collection. The
timers cannot identify what made that upload expensive or why the
thread spent so much of the second update off CPU.

## Why the suite includes a display check

On a Galaxy S21 Ultra (SM-G998B, Exynos, Mali-G78, Android 15), a 60 Hz
update loop could finish on time and still put two pictures on screen at
uneven intervals. The [scheduler experiment](https://github.com/OpenGGF/OpenGGF/pull/1698)
at `8fc068ee0f` on `4fc458f806` had diagnostic instrumentation in the development
app. It used the original water renderer, with 48 water draws in Labyrinth and
none in Green Hill. These were stationary Act 1 runs with rewind and interpolation
off. The track was muted with synthesis and writes active. Each window excludes
the first ten seconds and the last two.

Of 15 calls lasting at least 12 ms in nine scheduling captures, all were clears.
During 13 of them the render thread spent over 90% of that time runnable and
waiting for a CPU. The other two overlapped Android's buffer dequeue for over
90% of the call. The name of a GL call alone tells us little about that delay.
Those data give no GPU execution time.

The six other trials had 30 more calls lasting at least 12 ms, also
clears. They lacked thread scheduling records. Of the 23 with buffer
queue coverage, 16 spent over 90% of the call inside dequeue. I kept
the other seven with partial evidence and the seven without queue
coverage unclassified. The thirteen CPU waits in the first group
cannot be extrapolated to all 45 calls.

| Panel and presentation request | Runs | Intervals outside 16.67 ± 3 ms | Over 25 ms | Median ready to display across runs |
|---|---:|---:|---:|---:|
| 60 Hz | 2 | 6 / 7,440 (0.08%) | 6 | 29.93–33.53 ms |
| 120 Hz | 4 | 2,190 / 19,613 (11.17%) | 649 | 10.91–11.25 ms |
| 120 Hz, experimental 13 ms offset | 2 | 110 / 7,195 (1.53%) | 19 | 14.93–15.34 ms |

The table shows selected conditions. An early picture followed by a late
picture counts twice. Pooled proportions weight longer runs more. For
627 of the 649 long intervals on the ordinary 120 Hz path, the first gap
above 25 ms appeared at display. The rest already showed it at the requested
time. The 13 ms experiment used `eglPresentationTimeANDROID` to request a
later presentation for each tick. Median queue time rose about 4 ms. No
production timing setting changed. Measure touch response before choosing
a delay.

I also paired the same two pictures at readiness and display, using
the 3 ms tolerance at both stages. At 120 Hz without a timestamp
target, 1,867 of the 2,190 uneven display intervals (85.3%) were within
tolerance at readiness. For 207 other intervals the reverse happened.
At 60 Hz, 424 of the 429 uneven ready intervals were steady at display.
With the 13 ms target at 120 Hz, the counts were 67 uneven at display
only, 299 at readiness only, 43 at both and 6,786 at neither. A count
based on just one clock would hide part of this tradeoff.

The longest streak at a fixed 120 Hz came 76.548 seconds into Green
Hill. Over 225.04 ms, 13 successive readiness intervals ranged from
15.00 to 18.23 ms. The corresponding display intervals alternated
between 25.01–25.15 ms and 8.21–8.34 ms. There was a small oscillation
in readiness too. All 13 readiness intervals were within the 3 ms
tolerance. None of the display intervals were.

In the four ordinary 120 Hz trials, 783 of 1,103 late intervals had a
short neighbour such that the two intervals together took 33.33 ± 3 ms.
Each late interval counts once. The 2,190 uneven intervals formed 1,205
runs of consecutive uneven intervals. Only 17 exceeded 30 ms. A strict
25 ms threshold falls close to three panel refreshes and can split very
similar events. Count both sides, report the threshold and inspect the
sequence before treating every gap as lost work.

Across all 15 windows (1,037 seconds), the reader reproduced 62,218 intervals
and handled 44 changes of reported period. The longest gap was 41.73 ms. The
earlier 83 ms and 150 ms stalls remain unexplained. Counters showed no new
AudioTrack underruns or dropped updates over 62,219 updates and audio packets.
A muted run can't establish how the audio sounded.

Two archived Emerald Hill timing files from the benchmark work also show
why the interval matters. Beyond the first 600 frames the maximum recorded
work was 8.27 ms on the held input and 14.72 ms on the replay. Six and ten
start intervals respectively exceeded 25 ms. Start intervals include capture
and pacing outside the work timer. They cannot establish a display hitch.

## Time between measured steps

All 20 recurring post-warm-up gaps of at least 2 ms in the unpaced
survey crossed unmeasured trace rows. The most striking example was
Hidden Palace (`s3k-hpz22`). At step 9,289 the player was at the exact
recorded position. The first pass spent 1.89 ms on that update and
45.67 ms before starting the next. The other pass had a 40.16 ms gap.
The trace index went from 9,332 to 9,464 as the act changed. The 131
intervening rows were outside the gameplay timer. Hydrocity at 23,441
had 1,967 intervening rows. Neither duration measures a pause in ordinary
play. A setup retry can also consume time without advancing the input.

For a timing check without those intervening rows I ran Angel Island
Act 1 with Right for 2,130 steps, and Metallic Madness R81D with the
jump input for 1,530 steps. Two paced runs of each matched the state
and ordered transfer counts and sizes in the corresponding unpaced
prefixes. After warm-up, all 3,058 Angel Island start intervals were
within tolerance. At step 1,994 the renderer submitted 416,008 client
bytes on both passes. The updates took 1.95 and 2.36 ms.

Of the 1,858 R81D intervals, two ran long. Both were the restart at
step 1,309. Paced work lasted 39.47 and 41.96 ms and the next starts
came 39.50 and 41.99 ms later. The pause survived pacing. This probe
has no window, swap chain or touch input.

## The cost of measuring an upload

On `daeaf995ba` I ran six short cases four times each. Two runs used
`--gpu-frame`, two had no markers. I put the two marked runs on the
outside for the first three cases and on the inside for the other
three. The state, input, renderer and per-update draw and upload
counts and byte totals matched across all four runs of each case.
That covers 135,800 updates. The 118 individual host call times and
byte counts in the marked frames matched their aggregate columns.

| Case | Frame | Steps per run | Upload calls in frame | Work without markers (ms) | Work with markers (ms) |
|---|---:|---:|---:|---:|---:|
| `s3k-aiz1-open` | 1,994 | 2,130 | 7 | 0.78–0.79 | 1.14–2.39 |
| `s2-htz` | 6,048 | 6,200 | 24 | 14.37–14.84 | 13.51–14.41 |
| `scd-r11a-open` | 607 | 820 | 7 | 5.39–5.51 | 5.31–5.43 |
| `scd-special-open` | 1,000 | 1,200 | 8 | 0.65–0.67 | 0.78–2.58 |
| `s2-special-open` | 1,000 | 1,200 | 6 | 0.556–0.561 | 1.99–2.84 |
| `s3k-lrz` | 22,264 | 22,400 | 7 | 6.80–7.76 | 7.14–7.95 |

In Hill Top, call 20 submitted 2 MiB from the host. It took 1.95 and
2.41 ms on the game thread's wall clock. Its two GL timestamps were
identical in each run. Call 21 unpacked the same buffer into a 2,048 × 256
texture. It returned in 0.23 and 0.38 µs. The GL intervals were 88.20
and 88.52 µs. A zero span doesn't make the upload free. The clocks
bracket different work, and the unpack reuses the bytes.

The Sonic 2 special stage shows the risk of measuring one frame in
isolation. At step 1,000 the final GL wait grew from 0.15–0.20 ms
to 1.56–2.31 ms with markers. The six marked host calls together took
less than 0.04 ms in either run. The report rejects a direct comparison
of builds with different marker settings. Use an ordinary run to decide
whether there's a hitch. Use the diagnostic to investigate its location.

The original sweep had three recurring jumps in time spent in upload
calls during ordinary level play. I checked the same frames on
`daeaf995ba` with two more marked and two ordinary runs per case.
All four runs of each matched for observed state, input, renderer,
draw counts and transfer totals. The two marked runs agreed on call
order and sizes. The 12 runs covered 118,720 updates. The marked
frames contributed another 80 calls.

| Replay and step | Client bytes | Original calls (ms) | New ordinary calls (ms) | Marked calls (ms) |
|---|---:|---:|---:|---:|
| Angel Island 1,477 | 2,042,224 | 1.33–1.59 | 0.73–1.31 | 0.46–1.38 |
| Flying Battery 5,602 | 26,680 | 1.57–1.65 | 0.10–0.11 | 1.61 both |
| Lava Reef 22,254 | 3,579,264 | 1.37–1.78 | 0.32–1.61 | 0.46–1.19 |

These are total wall times on the game thread. In Flying Battery the
marked runs spent 1.59 and 1.58 ms submitting an 8 KiB buffer at call
12. The two GL timestamps around each write were equal. One marked
run then waited 8.98 ms in `glFinish`. The entire update lasted only
0.73 and 0.68 ms in the ordinary controls. The original pair confirms
a jump, but the controls show how much the timing can vary. None of
the 12 follow-up target updates exceeded 16.67 ms.

## A wait at the first draw with a shader

In Marble Garden Act 2 (`s3k-mgz`), update 16,520 matched trace row
16,523 at (148, 2,236). Drawing went from nine calls to ten. Work took
17.23 and 14.13 ms on the original passes. The game thread used 1.30 and
1.27 ms of CPU. The calls to submit 14,432 client bytes took under 0.01 ms.
Most of the elapsed time was in the final GL wait.

I repeated each prefix four times without instrumentation changes on
`da65e03efb`. The values below are time in `glFinish` in milliseconds.
The last pair ran the stock code in new processes with one dedicated
[Mesa shader cache](https://docs.mesa3d.org/envvars.html#envvar-MESA_SHADER_CACHE_DIR)
per case. Each first run reported 43 misses and no hits. The second
reported 43 hits and no misses. A setup attempt that set the cache
directory after the launcher copied its environment was excluded.

| Case | Steps in prefix | Update | Original pair | Four more runs | Empty cache | Reused cache |
|---|---:|---:|---:|---:|---:|---:|
| Marble Garden | 16,600 | 16,520 | 15.26, 13.24 | 1.09–1.21 | 1.05 | 1.00 |
| Angel Island | 6,200 | 6,049 | 5.83, 6.76 | 1.44–2.11 | 2.92 | 1.84 |
| Tidal Tempest R43C | 3,060 | 1,841 | 2.43, 5.08 | 0.19–0.21 | 0.15 | 0.22 |

A separate diagnostic recorded individual draws on each target update
and its two neighbours on either side. In Marble Garden the tenth draw
used the instanced program with `shader_the_hedgehog.glsl` for 147
instances. That was its first observed draw in the replay. In two runs
with a forced wait after every draw, the wait there took 0.96 and 0.98 ms.
On the next two updates it took 0.10–0.11 ms. In two other runs, GL
timestamps bracketing the first draw spanned only 2.64 and 2.28 µs.
These waits can include earlier work and change the order in which the
driver processes commands. The first use helps locate a repeatable extra
cost. It doesn't explain the original 13–15 ms.

Angel Island also added a draw, but all ten used programs seen earlier.
The largest forced wait was 0.91 ms after a tilemap draw the program
had issued over 24,000 times. Tidal Tempest held at seven draws.
Its first pass peaked at 4.49 ms two steps later, at 1,843. This is
why the group peaks were 4.49–5.08 ms even though
the first run spent 2.43 ms at 1,841. The isolated
73.57 ms finish at R43C update 2,956 also stayed below 0.24 ms in
all four extra runs. Neither a shader preloading change nor
a display policy change follows from these measurements.

With 60 Hz pacing, update 16,520 had the longest post-warm-up GL wait
in both replays. Those waits took 11.49 and 8.18 ms. Total work took
14.36 and 9.42 ms. Both next starts came 16.67 ms later. The waits
grew again, yet neither made the game start the next step late.

The only warm miss in each paced run was the switch to Act 2 at
16,007. It submitted 3,608,608 client bytes in 32 calls. The game
thread consumed 16.40 and 19.04 ms of CPU. The upload calls took 1.36
and 1.73 ms of elapsed time. Work took 18.92 and 21.57 ms.
The following intervals were 19.07 and 21.73 ms, including one skipped
source row. Only the second interval fell outside tolerance. The trace
matched on both passes for the observed state, draws and transfer
counts and sizes across all 16,600 updates.

Two further paced runs recorded the draw commands while a separate
process sampled the child JVM's [Linux scheduling counters](https://docs.kernel.org/scheduler/sched-stats.html).
The first kept the ordinary wait at the end. Draw ten returned in
6.98 µs. The final wait took 8.95 ms of an 11.57 ms update. Between
the starts of that update and the next, `java:gdrv0` used 3.44 ms of
CPU in 42 time slices. The preceding and following intervals used
0.09 and 0.05 ms on that thread. Its recorded runnable wait in the
target interval was just 2.39 µs.

The second run waited after every draw. The extra wait on draw ten took
1.50 ms, followed by 0.11 ms on each of the next two updates. The normal
wait at the end of 16,520 was now 0.006 ms. The whole update took
4.42 ms. This run changed how the driver received the work. Neither
run establishes how long the GPU alone was busy. The two passes
matched the state, draw order in the five measured steps and transfer
totals. Samples were at most 0.55 ms apart in these windows.

Four more passes used the same draw markers and the ordinary final
wait. This time the sampler also read the driver's
[Linux task counters](https://man7.org/linux/man-pages/man5/proc_pid_stat.5.html).
Reversing the order reproduced the split at update 16,520.

| Run in order | Work (ms) | Final wait (ms) | Driver CPU (ms) | Minor faults | Major faults |
| --- | ---: | ---: | ---: | ---: | ---: |
| Unpaced 1 | 1.661 | 1.077 | 0.818 | 2 | 0 |
| Paced 1 | 15.852 | 13.217 | 4.725 | 109 | 132 |
| Paced 2 | 13.529 | 12.226 | 4.650 | 109 | 131 |
| Unpaced 2 | 1.885 | 1.104 | 0.835 | 2 | 0 |

Every increase in the major fault count on `java:gdrv0` fell between
samples inside the final wait, even allowing 100 µs at either end.
Driver samples were at most 0.354 ms apart. This thread registered no
major faults in the two preceding or two following steps in each run.
Both paced runs started the next update after 16.676 ms. The observed
state and transfer counts and sizes agreed across 16,600 updates.
The five instrumented steps also agreed on draw order.

These faults are a lead for investigating long waits on this Linux
host. The counters cannot identify the pages, assign a duration to a
fault or show what happened on the phone.

I repeated the measurement on `667af3e647` using the suite's
`--task-frame 16520` option, with no individual draw markers.
These four runs agreed on state, input rows, draw counts, upload counts
and bytes throughout the 16,600 updates. Keep them separate from the
earlier four. The renderer had changed since `da65e03efb`. It made
one fewer draw on 16,599 of the updates, including nine draws instead
of ten at 16,520. The input rows, observed state and upload counts
and sizes matched the earlier runs.

| Run | Work (ms) | GL finish (ms) | Next start (ms) | Driver reads | Driver CPU (ms) | Major faults |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Unpaced 1 | 1.752 | 1.124 | 1.756 | 6 | 0.861 | 0 |
| Unpaced 2 | 1.659 | 1.068 | 1.663 | 5 | 0.779 | 0 |
| Paced 1 | 14.971 | 14.097 | 16.674 | 57 | 5.817 | 107 |
| Paced 2 | 5.199 | 2.798 | 16.671 | 19 | 1.702 | 56 |

The sampler counted only changes between reads fully inside the
measured work with 100 µs to spare at either end. It sampled
`java:gdrv0` for 14.55 and 4.71 ms on the paced passes. Both showed
major faults, though the second spent much less time waiting in GL.
These samples cover part of each update. There are no per-draw markers
here to locate the faults within the wait. Both passes still reached
the next update on time.

## A boss spawn that needed a third pass

At step 12,323 of Metropolis Act 3 (`s2-mtz3`), the original runs took
23.72 and 19.59 ms. The game thread consumed 8.50 and 7.96 ms of CPU.
Both uploaded 6,360 bytes in less than 0.01 ms. Neither reported a
collection. Sonic was at (11,182, 1,196), matching trace row 12,406.
The level event spawns the boss and requests boss music on this step.

I ran the same 15,622 steps ten more times on the same build. All twelve
runs agreed on the observed state and the player positions matched the
trace. Four more ordinary runs took 8.30, 7.91, 7.35 and 6.43 ms on the
step. With synthesis off the two times were 5.47 and 5.00 ms. With
rewind off they were 6.17 and 6.50 ms. Those settings changed the
workload. The original miss had already disappeared with both enabled.

In two further runs with class loading and method tracing, the step
took 10.07 and 7.45 ms. `Sonic2MTZEvents.spawnMTZBoss` accounted for
8.07 and 5.72 ms. The game thread loaded 26 classes on this step in
each recording. Merging the overlapping load intervals gives 5.01 and
3.34 ms. The public music request took less than 0.03 ms each time,
which does not include all synthesis. The profiles show a first-use
cost. They cannot account for the extra elapsed time in the original
two runs.

Two 60 Hz runs with synthesis and rewind reached the same state over
the first 12,420 updates. The boss update took 12.78 and 12.42 ms and
the next start came 16.67 ms later both times. After warm-up all
23,638 start intervals were within 3 ms of the target. Neither paced
run had a warm update over budget. The original pair remains part of
the survey count. The extra runs give no evidence for treating this
as a persistent pause at the boss.

## Stage entry and return

The [stage extension](https://github.com/OpenGGF/OpenGGF/pull/1780)
adds 39 layouts to the five special stages already in the survey.
I repeated the first five with the new probe for a like-for-like
comparison. Those ten additional runs matched the earlier controls
and are outside the survey total. The probe checks the provider's
layout index and reward set on entry. The three bonus games are
separate. All entries here were at benchmark step 60.

| Game | Layouts | Median entry (ms) | Subsequent steps in first visit | Over 16.67 ms |
|---|---:|---:|---:|---:|
| Sonic 1 | 6 | 25.64 | 21,794 | 0 |
| Sonic 2 | 7 | 26.48 | 34,912 | 1 |
| Knuckles in Sonic 2 | 7 | 25.04 | 34,912 | 0 |
| Sonic 3 & Knuckles | 16 | 16.07 | 53,076 | 0 |
| Sonic CD | 8 | 24.49 | 49,796 | 0 |

Entry itself ran over budget in 65 of 88 visits. The single long step
after entry was 16.74 ms on Sonic 2 layout 2. Eight layouts ended before
the normal 600-step warm-up expired. Count the first contiguous
`SPECIAL_STAGE` visit separately from approach, results and return.
In the 39 new pairs, 31 repeated warm misses were during transitions
and two were in results. Both returns from Sonic CD layout 3 took over
45 ms. A direct CD visit runs the result screen without a campaign
caller. It cannot certify the normal campaign return.

The input stayed in 12 layouts through 3,600 steps. In a separate
10,800-step functional check on `a4136a350b`, Super Emerald visits
1, 6 and 8 stayed in the stage. Visit 2 returned to the sanctuary.
This gives no evidence for the exit paths of the other three.

## What a repeat catches

The jumping openings recorded 1,130,400 updates. After the first 600
in each run, 121 of 942,000 exceeded 16.67 ms. Of those, 84 coincided
with a mode change, a zone or act change, or a level clock reset. Another
35 came after a return to the title. The 49 groups that repeated split
37 and 12 between those two categories.

Two of 889,512 updates in ordinary play ran long. Each happened once.
At Knuckles in Sonic 2, Death Egg frame 1,917, the game thread used
5.65 ms of CPU during 53.01 ms of work. In Sonic CD R71A at 3,474
it used 1.45 ms during 17.85 ms. Neither update reported a collection.
Two follow-up runs on `ece03de6ce` took 5.84 and 5.22 ms at the first
point, 2.47 and 1.41 ms at the second. These are poor leads for a change
to those levels. Time spent waiting can land inside a named section.

The R81D restart at frame 1,309 took 43.75 and 46.10 ms, then 47.33
and 42.33 ms in the follow-up. The inputs and observed states matched.
The recording runs used for attribution are separate. For comparison,
Angel Island Act 1 at 1,216 sent 2,039,368 client bytes on both original
passes and took 10.25 and 8.49 ms. A large transfer can be worth reducing
even if it fits the budget on the test GPU.

The recordings also showed which events sat behind the `LEVEL` label.
Death Egg was setting up a game-over card and R71A was loading a signpost.
On both of those recorded frames the game was back within budget.
In R81D, respawning took 30.44 ms of a 37.79 ms update. A tilemap
upload took 0.16 ms. At Palmtree Panic R11C frame 3,517 the exit code
initialized the CD program flow. Angel Island's large update coincided
with the introductory terrain swap. The stack samples describe those
additional recordings and cannot explain a pause exclusive to a prior run.

## First rewind capture after a level change

On the Mushroom Hill to Hidden Palace Knuckles route
(`s3k-mhz12k-route`), the sanctuary starts at update 36,691.
The first checkpoint is at 36,712, 21 ticks into the level. The game
binds the new rewind owner and the controller takes an initial snapshot.
Two fresh runs with rewind enabled took 12.82 and 31.62 ms on that
update. The capture accounted for 11.40 and 29.46 ms. The same update
with rewind off took 1.82 and 0.51 ms. All seven comparison runs,
including the recording, matched the same 37,300 observed states.

In two instrumented passes the object manager took 3.84 and 8.78 ms
and the module queue took 1.38 and 1.51 ms in the snapshot. Packaging the
game did not remove the cost. On `b0bd384c55`, with four fresh processes
per build, the first checkpoint took a median 13.44 ms with classes
and 13.03 ms from the jar. The next 58 checkpoints per run typically
took less than half a millisecond. One jar run reached 37.19 ms for
that first checkpoint.

Two separate Flight Recorder runs each recorded 30 class loads on the
game thread during that update. Both saw
`ObjectRewindTypeSafety.declaresMethod` asking the JVM for the teleporter's
declared methods. Resolving the types mentioned by those methods loaded
`SszMechaSonicObjectInstance` and its boss dependencies. Neither sample
overlapped a top-level GC pause. Class-load durations include nested loads.
Use `--jfr --class-loads --group routes --only '^s3k-mhz12k-route$' --limit 37300`
and inspect frame 36,712.

I tried a narrower lookup in a scratch build of `b0bd384c55`. It used
method handles only for public, engine-owned classes declaring both
context-aware capture and restore. The dispatch decisions for 1,733
concrete classes agreed. In isolation, checking the teleporter loaded
four classes instead of 36. On the route the same 30 loads remained.
`GenericRewindEligibility.declaresConcreteMethod` now requested them
inside `AbstractObjectInstance.captureRewindState`. Both measurements
came from the game thread on update 36,712.

With four fresh processes per path and recording off, median first
capture time rose from 12.82 to 14.30 ms. The narrow lookup is excluded.
A future change has to account for both checks and the schema's own
field discovery. Avoid moving the work to another live update without
measuring that one too.

## Controls and what the clocks mean

The workload comes from the [native feasibility benchmark](https://github.com/OpenGGF/OpenGGF/pull/1694).
I checked 3,600-step silent openings in Green Hill, Emerald Hill and Angel
Island, with ten seconds of rewind history or with rewind off. Each setting
ran twice. Two more Emerald Hill runs used paced starts with rewind. All
14 captures matched the corresponding Linux JVM and native controls on
all 14 recorded fields in every row. That is 50,400 measured updates and
28 comparisons. The two reference implementations can share a mistake.
These controls give no timing evidence for iOS or Android.

For the paced pair, the two warm windows each had 2,999 intervals. One
in each fell outside 16.67 ± 3 ms. In pass one, frame 1,652 took 7.14 ms,
but the next start came 25.90 ms after its start. In pass two, frame 1,092
took 3.62 ms and the interval was 20.71 ms. Maximum measured work was
8.48 and 12.63 ms respectively. The probe waits for 60 Hz and can wake
late. A long interval alone cannot tell us whether the screen stuttered.

I also ran the Emerald Hill and Hill Top Act 2 traces with the detail
columns on and off. Two passes per setting gave mean elapsed time per
update of 598.16 → 613.77 µs and 605.43 → 613.31 µs respectively. These
short comparisons suggest an overhead of about 2.6% and 1.3% here. A
34.54 ms earthquake frame on the instrumented path spent 34.17 ms on the
game thread and 0.20 ms inside upload calls. A single observation cannot
tell us how much the probe contributed.

Elapsed work includes the enabled simulation, drawing, synthesis and
rewind work. GL finish and upload time can sit inside those sections.
Thread time is CPU consumed by the game thread only. Client bytes count
direct texture writes and buffer writes once. Texture reads of an unpack
buffer are separate. The reports cannot measure physical bus throughput, isolate shader
execution or establish touch latency.

## How to repeat the sweep

Use the [level suite instructions](../../../guide/contributing/testing.md#reproducing-a-slow-frame).
The main and jumping sweeps used `da65e03efb` from [#1746](https://github.com/OpenGGF/OpenGGF/pull/1746)
and verified local cartridge images and the US disc. The additional
special-stage layouts ran on `dfe24921de` with the same settings.
Each case ran in its own Java 25 process on Linux. The machine had a
Ryzen 9 9950X and Radeon RX 9070 XT. Each JVM used surfaceless EGL and
four active processors. The main runs include synthesis
and rewind with no output device. The timing runs had no Flight Recorder, pixel
readback or display pacing. The isolation check detected no competing
builds in the accepted samples. Interrupted batches were repeated. Use
the same GPU for both revisions.

Run `--group all --repeat 2` and separately `--group openings --jump --repeat 2`.
The first revision had five special-stage cases. With all layouts
enabled you can select the extra 39 with `--group openings` and
`--only '.*-(special[2-8]|super[1-8]|secret)-open$'`. Keep different
revisions in separate reports. I split the groups into small batches
with `--only` and reversed the order on pass two within each batch.
Supply the corresponding directories to
`level_report.py report`. The first 600 measured steps per run are cold.
A miss here means elapsed work over 1/60 second. The report matches events
within two steps in the same scene category, with the same observed state,
input and renderer across repeats. Frame numbers start at zero and belong
to the benchmark. A trace's source row can include extra setup.

The recurring-event count describes groups. A single group can cover
several slow updates, and unrelated outliers can happen at nearly the
same point. I used extra repeats, stack traces, separate picture checks
and paired builds to test individual leads. Don't add nested section times
or treat the count of transfers as a count of stalls.

I also split the four Emerald Hill and Hill Top openings into two
batches on `daeaf995ba` as in the guide. A competing compiler interrupted
one attempt. After retrying, passing the two batches to the report in
reverse order gave four matched cases across 28,800 updates. Passing
only the second batch failed with `missing shard 1/2`. These checks are
outside the survey totals.
