# Loading a Bonus Stage during the fade

A recording of the Sonic 3 & Knuckles Slot Machine visit showed the
game thread spending 3.51 ms in `LevelManager.loadLevelData` on the
way in (update 82) and 5.13 ms on the way back (update 1,035). This
diagnostic build combined the first four transition changes with three
earlier graphics changes on `e4fea08ab9`. Timed method calls have
overhead. The before and after runs below used clean separate builds
with those seven changes absent and no profiler.

## Behaviour at each end of the visit

The stock bonus coordinator knows its destination before the entry
fade. A normal return uses the zone and act saved on entry. The game
can therefore ask the level worker to decode the ROM data when a fade
begins. The original callback still enters or exits the provider, reads
the final ring count and rewards, loads the level and sets up the title
card on the original update. Direct returns without a checkpoint and
exits whose provider has already completed its fade get no new request.
Providers must explicitly support an early destination lookup. The
normal phase and stock-level checks still apply.

Only a finished build with matching inputs can be used. A late or
failed decode takes the usual synchronous path. The first version
passed the gameplay assertions with a deliberately blocked worker but
took 30.9 seconds to finish the test. The next fade was joining the
previous decode before submitting another. The same wait was possible
when finishing a full load without a new slot.

The level preparer now skips optional reloads while the previous
retirement is outstanding. It retains the barrier until the worker is
done. Closing the owner still waits for reads to finish. A test on
`7feed9e8dc` reproduced the second-request block with a two-second
timeout. The replacement test also verifies that closing the owner
waits and that no stale return build is queued. These are deliberate
delay tests, independent of the timings below.

## Measure the change

On both `7feed9e8dc` and the branch, use the
[level suite](../../../guide/contributing/testing.md#run-a-small-sample)
with the verified locked-on cartridge. The command selection for one
batch is

```text
--group openings --only '^s3k-(gumball|glowing-sphere|slot-machine)-open$' --frames 3600 --repeat 2
```

Each batch starts Sonic in Angel Island Act 1, requests one of the
three visits and runs through the return. The second pass reverses
case order. Four blocks each ran one batch of each build in sequence,
starting with the original in blocks A and D and the changed build
in B and C. Each two-build block had its own complete isolation audit. Rebuild
before timing and give each batch its own output directory. Each case
started a fresh Java 25 process with audio synthesis, rewind and
surfaceless EGL on Linux with a Ryzen 9 9950X and Radeon RX 9070 XT.

The 24 pairs reached the same recorded states over 86,400 updates per
build. Both builds entered the title card on update 82. The return
came on update 1,071 for Gumball, 741 for Glowing Spheres and 1,035 for
Slot Machine. Draw calls, upload calls and byte counts matched throughout.
Time and allocation columns show medians. Frame work includes rendering
and waiting for GL completion. Update CPU and allocation cover the frame
thread alone. The worker does part of the decode during the fade.

| Stage | Direction | Pairs | Frame (ms) | Step CPU (ms) | Allocation (MiB) | Faster frames |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| All | Entry | 24 | 42.21 → 38.91 | 32.18 → 30.26 | 9.86 → 8.54 | 19 |
| All | Return | 24 | 32.70 → 28.75 | 24.30 → 19.48 | 10.00 → 7.77 | 19 |
| All | Both | 48 | 36.81 → 33.86 | 27.12 → 21.87 | 9.99 → 8.04 | 38 |
| Gumball | Entry | 8 | 41.90 → 39.98 | 32.08 → 31.02 | 9.86 → 8.54 | 5 |
| Gumball | Return | 8 | 35.43 → 27.76 | 23.29 → 18.33 | 9.99 → 7.77 | 7 |
| Glowing Spheres | Entry | 8 | 45.57 → 39.27 | 35.34 → 30.61 | 10.76 → 9.42 | 7 |
| Glowing Spheres | Return | 8 | 34.12 → 32.84 | 25.43 → 20.14 | 10.21 → 7.99 | 5 |
| Slot Machine | Entry | 8 | 38.85 → 34.15 | 29.07 → 26.36 | 9.22 → 8.08 | 7 |
| Slot Machine | Return | 8 | 30.85 → 27.42 | 23.19 → 18.95 | 9.90 → 7.68 | 7 |

All 48 loads still exceeded 1/60 s. The frame thread allocated less
at every load and used less update CPU at 44 of them, including every
return. The median paired saving was 3.32 ms. The 90th percentile of
frame work fell from 46.13 to 42.50 ms. The four blocks had 10, 11, 7
and 10 faster frames respectively out of 12.

## Check the surrounding play

Across the load and 60 updates either side, median work fell from
184.47 to 181.86 ms. No other update in those windows went over
budget. The number of collections rose from 45 to 68. All of the net
increase was around returns. There were 15 collections in the 22
updates just before a return, up from zero. Timing a single update
can miss costs that move into the fade.

A second check used the same three cases with `--frames 1200`, `--repeat 2`
and `--paced`, one block in each build order. Each build ran 14,400 updates.
Recorded states and graphics counters matched. With the host pacing
the loop at 60 Hz, 18 of 24 loads finished sooner.

| Paced loads | Pairs | Frame work (ms) | 90th percentile (ms) | Next update (ms) |
| --- | ---: | ---: | ---: | ---: |
| Entry | 12 | 39.58 → 36.12 | 44.44 → 45.43 | 39.61 → 36.15 |
| Return | 12 | 30.44 → 27.91 | 33.23 → 39.50 | 30.46 → 27.93 |
| Both | 24 | 33.65 → 33.24 | 44.22 → 44.98 | 33.68 → 33.26 |

Each build had 25 late frames across the 24 windows. Every load was
late, plus one other frame in each build. Across these windows total
work rose from 7,225 to 7,356 ms. The median elapsed time per window
was 2,034.38 and 2,035.43 ms respectively. The 90th percentile was higher for
both directions with pacing. These tests do not establish smoother
play on a display or on a phone.

## Check late workers and pictures

In a separate gameplay test Knuckles entered the Slot Machine from
Sandopolis with 49 rings. He came back with 53, including the checkpoint
count. Holding the worker through both fades gave the same position and
number of updates as making both builds ready. The ready case installed
both preparations and the late case used neither.

Separate replays read back 229 frames across the three visits. All
image dimensions and ARGB hashes matched, along with the observed
game state. The focused tests cover a ready build, a blocked worker,
a changed destination and a discarded request. The source guards
also check where the decision to prepare a level lives.
