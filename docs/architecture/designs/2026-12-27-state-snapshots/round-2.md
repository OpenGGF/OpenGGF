# Close and reopen, round 2

On `1986a88e57` all four original routes now matched through the next act change.
The [unseen stops](holdout.md) failed the decision test. Stop here.

| Route | Rows, including the stop | Requests | Different logic / pictures / cues |
| --- | ---: | ---: | ---: |
| Green Hill, second lamp with borrowed Tails | 1,531 | 38 | 0 / 0 / 0 |
| Emerald Hill, Sonic and Tails back from the special stage | 2,424 | 118 | 0 / 0 / 0 |
| Angel Island, after fire reload through the apparent act change | 2,481 | 155 | 0 / 0 / 0 |
| Palmtree Panic, future through next act | 2,001 | 174 | 0 / 0 / 0 |
| Total | 8,437 | 485 | 0 / 0 / 0 |

Three more gaps explain the two remaining symptoms in [round 1](round-1.md).

1. Angel Island differed by 7,708 and 7,788 pixels at +0 and +1. Hiding sprites removed
   the difference. The same tile numbers sampled different art in the cold atlas.
   Retain the tile samples used by both tables and bind conflicting versions separately.
2. The first 114 different Palmtree Panic pixels sat over the lost ring at (131, 43).
   The object was present. Refreshing the cold camera bounds before drawing fixed culling.
3. Palette rows diverged from +1. The PPZ palette clock keeps timers and steps outside
   rewind. Keeping both arrays fixed the later pictures.

That makes three omissions from the original experiment, two from round 1, three from
round 2. These are affected owners or derived dependencies, not a count of fields.

## Cost of the first save

Single observations on the shared PC with Java 25 and EGL. Times in milliseconds.
Publish includes compression, force, verification and atomic move. Open measures the
additional work after cold boot through applying state, before drawing. Boot excludes
JVM startup. Its CD path includes going through the title when starting in the present.

| Route | Capture | Encode | Publish | Bytes on disk | Reader boot | Open | Capture MB | Capture + encode MB |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Green Hill | 45.0 | 44.6 | 4.3 | 9,071 | 1,186 | 147 | 4.21 | 8.42 |
| Emerald Hill | 37.3 | 35.3 | 4.6 | 16,197 | 938 | 127 | 4.46 | 9.49 |
| Angel Island | 45.0 | 24.1 | 6.7 | 51,869 | 1,349 | 177 | 5.80 | 11.28 |
| Palmtree Panic | 32.4 | 26.9 | 3.8 | 8,572 | 3,685 | 132 | 5.05 | 9.37 |

All three write phases ran synchronously. ThreadMXBean counts allocated bytes through
encoding only. Publication adds more. These cold numbers include first-use work and
do not measure live heap, GC pauses or a distribution. In the second Green Hill close
in the separate two-stop test, capture took 0.56 ms and 52 KB, and capture plus encode
allocated 398 KB. That different scene gives a reason to measure warm and cold separately.

**Phone estimate only.** At an assumed 3–6 times the PC CPU time, cold capture alone
would occupy a slow core for about 0.10–0.27 s. Keeping encoding on it too would bring
that to roughly 0.18–0.54 s before storage and any GC stall. Allocation volume by itself
cannot predict a pause. None of these figures is a phone measurement. Set up schemas
and buffers at load, detach a bounded immutable snapshot on the game thread, then
encode, compress, sync, check and swap on a worker. Live references in the current
capture make handing that graph directly to a worker unsafe. The design's 2 MB reserve
and in-play checkpoint cost are unproven.

The four writers also produced 17 local v1 checkpoint observations (78–115 bytes on
disk). Only same-code encode/decode equality was checked. The design stop was invoked
before cross-build migration, intentional channel corruptions or an Android build.
