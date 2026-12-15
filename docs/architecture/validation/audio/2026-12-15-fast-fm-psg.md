# Fast FM and PSG synthesis cost

We compared Fast FM and PSG playback on `develop` at `831ee6dc39ad` with
the optimisations in `1eefc0b72b4a`. Both builds support the same chip
features for music, sound effects and mods.

Fast FM stores the envelope output plus the active total level. Register
writes, key changes, envelope steps and SSG-EG transitions refresh it. On an
envelope tick OP1 still sees the new value and OP2–4 use the sampled envelope.
Zero sensitivity skips amplitude modulation for the whole channel. The LFO
and its two history samples continue to advance.

The PSG uses one filter while the two inputs share a history. The first
unequal delta copies the accumulator and all pending taps before applying
either change. Later equal deltas can still produce different samples on the
two channels. A reset or a restore with identical histories lets the PSG
use one filter again.

## Output checks

The two builds produced identical SHA-256 digests of interleaved 16-bit
little-endian stereo PCM for all 425 comparisons.

- 114 catalogue tracks, up to 30 seconds each, and 299 effects at 44.1 kHz
  across Sonic 1, Sonic 2 and Sonic 3 & Knuckles. Each effect includes one
  second after its sequencer stops. That extra second contained nonzero
  samples in 87 cases.
- A minute each of Green Hill, Emerald Hill and Angel Island Act 1 at 44.1
  and 48 kHz, with and without effects. Each mixed render differed from the
  corresponding music-only render.

A separate comparison matched 77 chip cases, including late modulation,
SSG-EG, stereo PSG and snapshot replay. Seeded register and buffer tests
also matched the output and state digests over 600,000 internal FM frames
and 3,200 PSG chunks. These comparisons establish agreement with the previous
engine on those inputs. They do not measure hardware fidelity.

## CPU measurements

AMD Ryzen 9 9950X, Linux x86-64, OpenJDK 25.0.5.0.3, Fast FM. The timing
runs used an exclusive machine allocation and fresh JVMs pinned to the same
logical CPU. Values are microseconds of thread CPU time per 60 Hz frame.
Intervals are descriptive 95% bootstrap intervals over matched rounds.

| Scope | Reference | Optimised | Saved per frame | Reduction |
| --- | ---: | ---: | ---: | ---: |
| Paced synthesis | 101.08 | 90.01 | 11.07 | 11.0% (10.8–11.1%) |
| Gameplay audio | 111.73 | 101.33 | 10.40 | 9.3% (8.4–10.4%) |
| Full headless update | 207.26 | 196.61 | 10.65 | 5.1% (3.3–7.1%) |

The first comparison used eight rounds of four builds in balanced order.
Each JVM ran two warm-up passes and three measured passes of 1,200 frames
per stage and rate. An effect started at frame 17 and every 45 frames after
that. We averaged the six stage and rate medians for each JVM. All six
combinations were faster in every round. The measured thread allocated
806 bytes per frame on both builds. Timings cover the sequencer, effect
starts, synthesis and mixing. ROM loading, session construction and hashing
ran outside the timer.

We repeated the synthesis test in six balanced rounds with two identical
reference builds and four variants. The references differed by 0.2% on
average. Against their mean of 101.41 µs per frame, the level cache alone
saved 5.57 µs. Skipping unnecessary modulation work saved a further 4.27 µs
with the cache in place. Sharing the PSG filter saved another 1.55 µs on top
of both FM changes. Each step was faster in all six rounds. The combined
reduction in this repeat was 11.2%.

The PSG contribution was the smallest and varied most between runs. With
only the PSG change applied, the eight-round test measured a 0.4% reduction
in total synthesis cost (95% interval −1.3% to 1.5%). The six-round repeat
measured 1.7% (1.3% to 2.0%). Both estimates include every round.

The two gameplay rows cover the same six rounds. The headless update
includes audio. A temporary timer around `AudioPresenter` in the
`TraceBenchmarkTool` update path measured the audio share of each frame.
The benchmark ran the `ghz1_fullrun`, `ehz1_fullrun` and `aiz_completerun`
prefixes in both build orders. It checked the consumed timing prefix and
the gameplay trajectory, with a separate first pass for PCM hashing.
Each of the 36 JVMs then contributed two 3,000-frame windows after
500 warm-up frames per iteration, for 216,000 warm frames. We weighted
the three games equally. Every game improved in all six rounds. Audio CPU
time fell by 9.6% in Sonic 1, 10.2% in Sonic 2 and 7.9% in Sonic 3 & Knuckles.
The mean of the per-run 95th percentiles fell from 155.29 to 142.01 µs.

At 60 Hz the gameplay audio saving of 10.40 µs per frame amounts to
0.62 ms of CPU time per second, or 0.062 percentage points of one core.
The runs exclude graphics and the physical audio device. They give no
estimate of GPU cost or rendered frame rate.

## Choices

- In the first shared filter a general-purpose clamp slowed the high-pass
  feedback loop. On synthetic 800-sample buffers with one centred tone,
  explicit integer comparisons cut the mean from 1.65 to 0.81 µs. Skipping
  zero deltas on a panned event then brought the stereo case down from
  4.18 to 3.12 µs, compared with 3.95 µs on develop. Manually unrolling
  the convolution gave mixed results, so both channels use the same loop.
- Copying all 24 levels on every envelope tick saved 9.5% in an earlier
  eight-round comparison using the first shared filter. Keeping the
  sampled envelope saved 10.4%. Sampling the combined level saved 10.7% but
  changed snapshot values, so we kept the sampled envelope.
- The earlier feasibility run at `7e20a7e958f7` duplicated the eight FM
  algorithms and the PSG kernels. The implementation shares one routing
  switch and one kernel. It retains stereo and all special modes. Removing
  capability gave no consistent benefit across the two prototype workloads.
  The optional incubator vector resampler saved only another 0.71 µs per
  gameplay frame in that run and would have added a module dependency.

## Project checks

With the three verified ROMs and Sonic CD disc available, the queued
`python3 tools/testing/maven_queue.py --suite all --forks 2` run passed
19,130 main tests, 767 architecture guards and 13 translation tooling tests.
All 49 skips were classified as optional, covering Sonic CD native reference
files and opt-in diagnostics. The translation check reported existing gaps
in 19 locales. The full run included the focused selection of 256 audio,
rewind and S3K tests.

## Repeat the synthesis check

[SmpsSynthesisProbe](../../../../src/test/java/com/openggf/tools/audio/SmpsSynthesisProbe.java)
is a standalone test utility. Supply the two World REV01 ROMs and the
locked-on S3K image. Use the same probe source against each build. For a
revision that predates the probe, set `probe` to the source file in the
newer checkout. Compile it against each checkout's own classes.

```bash
python3 tools/testing/maven_queue.py -Dmse=off compile dependency:build-classpath \
  -Dmdep.outputFile=target/audio-dependencies.txt
probe=${probe:-src/test/java/com/openggf/tools/audio/SmpsSynthesisProbe.java}
cp="target/classes:$(cat target/audio-dependencies.txt)"
javac -proc:none -cp "$cp" -d target/audio-probe "$probe"
probe_main=com.openggf.tools.audio.SmpsSynthesisProbe
agent-run --cores 2 --mem 256M --est 25s --label smps-check -- \
  java -Xms192m -Xmx192m -XX:ActiveProcessorCount=2 -XX:+UseSerialGC \
  -cp "target/audio-probe:$cp" "$probe_main" check s1.gen s2.gen s3k.gen \
  > target/audio-check.csv
cut -d, -f1-8,10 target/audio-check.csv | LC_ALL=C sort > target/audio-identity.csv
```

Compare the identity files across builds. There must be 425 data rows
plus the header. For timing, choose an available logical CPU and use the
same round number on both builds. Increment it after each pair to rotate the
stage order. Alternate which build runs first. The example runs one JVM.

```bash
cpu=6
round=0
agent-run --exclusive --cores 3 --mem 256M --est 8s --label smps-synthesis -- \
  taskset -c "$cpu" java -Xms256m -Xmx256m -XX:ActiveProcessorCount=3 \
  -XX:CICompilerCount=2 -XX:+UseSerialGC -Xbatch -cp "target/audio-probe:$cp" \
  "$probe_main" "$round" s1.gen s2.gen s3k.gen > "target/audio-round-$round.csv"
```

Check the digests by game and rate before comparing CPU time. Discard rows
with a negative pass number. Divide `thread_ns` by `frames` and by 1,000 for
microseconds per frame.
