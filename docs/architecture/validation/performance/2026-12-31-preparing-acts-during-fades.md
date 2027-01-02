# Preparing acts during fades

On `e4fea08ab9`, a separate JFR recording showed 8.07 ms in
`LevelManager.loadLevelData` on the Spring Yard restart at update 843.
The return from the first Blue Spheres stage at 907 took 5.55 ms in
the same method. The level was already known when the fade began.
An initial trial preparing the stock games brought those calls down
to 0.97 and 0.44 ms. That trial left Knuckles in Sonic 2 unchanged.
A stock Sonic 2 decode cannot stand in for the lock-on layout or palette.

## What may run early

The existing single worker receives a private ROM-backed level build.
The game thread still consumes the destination request, checks the current
module, destination, decoder and ROM, installs the result, publishes
graphics and restores the player on the original update. No request is
consumed when the fade starts. If the inputs have changed or a ready-only
build is late or fails, the game takes the synchronous path. The existing
retirement barrier protects the source while outstanding work drains.
Rewinding discards a pending build.

Sonic 1 and Sonic 2 use the same ready-only policy as their prepared act
transitions. Knuckles in Sonic 2 passes a detached palette and builds
private placement readers for the correct lock-on tier. Casino Night 1
has 286 objects with the stock fallback and 292 with the chip. Tests cover
both and reject a change of tier or game. A patched loader must
opt in. Additive mod zones stay with their own loader.

Ordinary results exits prepare the requested act or the current one.
Sanctuary exits resolve their origin later. Native results and phase-owned
zone entries keep their existing paths. Sonic 3 & Knuckles already prepared
deaths. Its existing death policy stays in place.

## Matched frames

Linux, Ryzen 9 9950X, Radeon RX 9070 XT, Java 25, surfaceless EGL,
320 × 224, rewind, sound synthesis without a device and a GL finish on
each update. Two fresh JVMs per case in opposite orders. Use the same
[isolated runner](../../../../tools/performance/run_isolated.py) for
both builds, with the following [suite](../../../../tools/performance/level_suite.py)
arguments, separate output directories and the same local inputs.
The groups target previously recurring stalls. Include every entry into
`TITLE_CARD` from `LEVEL` or `SPECIAL_STAGE_RESULTS` in the runs, even
when the transition was cheap on the control.

```sh
python3 tools/performance/level_suite.py run --group openings --only '^(s1-(lz1|syz1|fz1|slz2|special)|s2-(cnz1|ooz2|arz2|scz1|special)|kis2-(ooz2|cnz1|arz2|arz1|scz1|mtz3|htz1|special)|s3k-(ssz2|lbz2|hcz1|hcz2|aiz2|dez-boss|cnz2|lrz-boss|special))-open$' --frames 3600 --repeat 2 --out opening
python3 tools/performance/level_suite.py run --group openings --jump --only '^(s1-(lz1|fz1|mz1|slz1|slz3)|s2-(mtz2|arz2|ehz2)|kis2-(arz2|ooz2|mtz2|htz1|scz1|mcz1)|s3k-(hcz1|ssz1|ssz2|hcz2|lrz-boss|dez-boss))-jump$' --frames 3600 --repeat 2 --out jump
```

Each build ran 94 cases including repeats, totalling 338,400 frames.
Times below are unpaced work in milliseconds. A miss means the work
exceeded 1/60 s. It says nothing about a particular display or phone.

| Group | Changes | Median frame before | After | Misses before | After |
| --- | ---: | ---: | ---: | ---: | ---: |
| Sonic 1 | 36 | 18.39 | 14.63 | 22 | 6 |
| Sonic 2 | 24 | 19.85 | 17.80 | 16 | 15 |
| Knuckles in Sonic 2 | 46 | 18.41 | 16.90 | 28 | 24 |
| Sonic 3 & Knuckles | 38 | 20.69 | 20.45 | 31 | 30 |
| All | 144 | 19.21 | 16.93 | 97 | 75 |

Eight were results returns, with a median of 20.43 ms before and 17.47 ms
after. The two Blue Spheres returns took 29.13 and 32.33 ms before,
22.77 and 21.77 ms after. The remaining 36 Sonic 3 & Knuckles observations
are controls for the existing restart path. Across the other three games,
median work fell from 18.75 to 16.05 ms. All 46 lock-on transitions used
less step CPU and 44 finished sooner.

| All 144 changes | Before | After |
| --- | ---: | ---: |
| 90th percentile frame work, nearest rank | 24.01 ms | 22.45 ms |
| Median step elapsed | 15.49 ms | 13.15 ms |
| Median step CPU on the frame thread | 15.19 ms | 12.84 ms |
| Median allocation on that thread | 4.42 MiB | 2.72 MiB |
| Median work including 12 frames either side | 34.41 ms | 31.59 ms |
| Median work including 60 frames either side | 89.73 ms | 88.52 ms |
| Median busiest neighbour within 60 frames | 2.14 ms | 2.71 ms |

Step CPU fell on 123 transitions and wall time fell on 119. The worker
also consumes CPU and allocates memory. Neither is included in the frame
thread counters. Over the wider window, median work on the neighbours alone
rose from 68.41 to 69.25 ms. No neighbouring frame crossed the budget in
either build. Time over the whole fade matters when comparing this on
slower hardware.

All recorded state fields, draw counts and texture bytes agreed. Eight
Sonic 1 updates across six runs issued two fewer uploads each. Buffer
and unpack bytes fell by 64 at Labyrinth 1 (2,186 opening and 1,227
jumping) and by 576 at Spring Yard 1 (843 and 1,831 opening). The prepared
path publishes final patterns together. A separate check compared the
dimensions and SHA-256 of the ARGB output on 807 frames across 11 cases,
including those changes. Every sampled image agreed. This samples pixels
around transitions. It cannot certify every frame of every act.
