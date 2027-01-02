# Reusing Sonic 2 halfpipe strips

30 December 2026. The control is `19f451dd9990d75ee10cc94de8344796a2db5293`.
This change isolates the CPU grid from `3f8df3500a` and `502e1a699f` with
the comparison from `9289c11f5a`. It keeps the current sprite admission
code, bounds the copy by the visible grid, and falls back before emitting
a prefix if any required atlas entry is missing or on a second page.

Each terrain pass owns one most-recent grid. Compare all decoded words,
including blank cells, orientation and tile flags. Check display height,
viewport origin, the two palette offsets, tile base, occlusion mask and
every used atlas entry by identity. Rewind needs no cache in its snapshot.
Identical inputs produce the same instances, and changed inputs rebuild.
Commands still copy their own data, bind live textures and apply the current
palette. A stage or context generation change drops the grid.

## Evidence

The Galaxy Tab A7 Lite reported 25.87 and 30.17 ms of draw CPU per picture
in two older halfpipe surveys, at 22.05 and 19.74 pictures/s. The
intervening renderer changes reduce the draw count considerably. The
figures below measure desktop OpenGL ES on an RX 9070 XT. They cannot
predict a new tablet frame rate.

An initial 10-process comparison used the isolated grid at `9289c11f5a`
over the control. Each process drew Stage 5 at 1340 × 750. Eleven-tick
blocks rotated the alternatives and two unchanged controls. After 440
warm-up ticks, the grid reduced median paired draw-thread CPU by 107 µs
and won 29 of 29 complete cycles. Comparing the unchanged controls gave
a 16 µs median shift. Consecutive cycles share processes.

I repeated Stage 5 with the final grid under exclusive scheduler
admission. Eight fresh JVMs rotated two unchanged controls, forced
rebuilds and normal reuse in eleven-tick blocks. Each condition saw
each tick twice. I dropped the first 440 ticks and the incomplete tail.
The grid saved a median 81.3 µs of draw CPU per picture and won 35 of
36 cycles of 44 ticks. The two controls differed by a median of 0.3 µs. The
forced rebuild saved 52.4 µs relative to the controls. Reusing geometry
saved 26.5 µs relative to forced rebuilds. These independent medians
need not add up. The first summary stopped after recording all eight
runs. I checked every saved row against the workload before computing
the medians.

Stages 1 and 5 admitted 5,254 strip batches. The two grids reused 4,600
and rebuilt 654. On this Java 25 VM each owner retained 174,208 bytes,
including four arrays and object headers. The two passes together retained
340.25 KiB. Each includes 3,584 decoded words, 35,840 floats and two tables
of 2,048 entries. Existing atlas entries are shared. Allocation counters
on the render thread measured zero bytes inside track submission on all
2,120 active pictures after tick 440, including 269 rebuild pictures.
The uncached control also allocated zero there. The rest of the picture
still allocated memory. Object layout and driver storage vary by device.

I compared the CPU change alone with the control in the seven recorded
halfpipe stages. All 49,856 rows and 2,645,481 field comparisons passed
with zero errors or warnings. All 27,521 rendered non-lag gameplay
pictures had identical RGBA digests. Draws, texture traffic and buffer
submissions also matched. The comparator checked stage completion, but
did not draw lag rows or the results tail.

In separate scripted runs, all 3,000 pictures, PCM packets and 24 state
observations per tick matched. When presentation skipped ticks, all
1,295 retained pictures matched the corresponding full-rate output.
The scripts also checked the contents of every upload of at least 64 KiB.
All comparisons used the same backend and viewport within each pair.

I also captured 91 production stage snapshots across Stages 1 and 5,
restored them in reverse and shuffled order and drew each twice per
order. All 364 pictures matched the original forward renders and the
control. This exercises the stage adapter separately from live rewind.

## Avoiding redundant terrain setup

Both the native fill and the projected backdrop check the same terrain
resources. When the shader, quad, background and projected target are
ready, there is no setup that needs a GL state save. Validate the
context and atlas first, and retry any failed restoration. Preserve the
pattern binding reset on both paths. The two palette preparations and
the state protection around real drawing still run.

I compared this change with the CPU grid alone at `a5ab9b70eb` on
desktop GLES. After the first 440 ticks, each of the 520 Stage 1 and
1,600 Stage 5 pictures saved two state captures, reducing six to four.
The driver below the state cache received 62 fewer calls per picture,
including 24 fewer queries. Mean calls fell from 372.8 to 310.8 and
374.5 to 312.5 respectively. Draws and upload totals stayed identical.
All seven recording comparisons, both scripted cadences and all 364
pictures after snapshot restores matched the grid.

[The resource tests](../../../../src/test/java/com/openggf/game/sonic2/specialstage/TestSonic2TerrainResourceReuse.java)
exercise a failed sampler restoration, a replacement context identity,
a logical width change from 320 to 400, retirement of only the projected
framebuffer and caller state on both paths. I also switched to a second,
unshared EGL context in a separate probe. It rejected submission and
cleanup there and allowed both on returning to the original context.
Both checks passed on GLES and desktop GL. Physical Android context loss
and tablet performance still need device tests.

## Recheck

Use the [deterministic instance comparison](../../../../src/test/java/com/openggf/graphics/TestGraphicsManagerPatternAtlasPageOrdering.java)
to compare an ordinary submission with a full grid over 400 inputs.
It changes blanks, residency, flipped tiles, palette banks, viewport and
mask. A separate case checks that a page change preserves each prefix
exactly once. Run the two render backends in separate JVMs.

```bash
python3 tools/testing/maven_queue.py -Dmse=off -Dopenggf.headless.egl.api=es \
  -Dtest=TestSonic2TerrainResourceReuse,TestGraphicsManagerPatternAtlasPageOrdering,TestInstancedPatternRenderer,TestPatternRendererIngress test
python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-replay \
  -Dtest=TestSonic2TerrainResourceReuse,TestSonic2SpecialStageTerrainPass,TestS2SpecialStage1TraceReplay,TestS2SpecialStage5TraceReplay,TestS2EhzHalfpipeRoundTripChain test
```

For hardware comparisons, set the [diagnostic property](../../../../CONFIGURATION.md#strip-rendering-diagnostics)
before creating the renderers. Compare the original path, the grid and
the original path again at fixed input, screen size and power mode.
Measure both sustained movement and changed track geometry. Compare
pictures separately from timed runs. Keep gameplay, sound and rewind
settings unchanged across each pair.
