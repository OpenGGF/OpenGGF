# Can a C host run the headless engine?

**Yes, on Linux.** The native library booted all three local ROMs, matched
the JVM on every sampled field and passed the save and rewind checks.
With a 192 MiB heap cap, peak resident memory reached 121.4 MiB.

[Issue #1333](https://github.com/OpenGGF/OpenGGF/issues/1333) asks what it
would take to run on iOS. The [first experiment](https://github.com/OpenGGF/OpenGGF/pull/1631)
linked a small ROM-free image for both Apple targets and ran it in Simulator.
This test covers a larger engine image on Linux. The [ROM-free iOS startup
check](2026-12-29-ios-community-probe.md#headless-engine-startup) builds the
same benchmark entry point. The [private Simulator comparison](2026-12-29-ios-community-probe.md#private-emerald-hill-comparison)
uses an existing local REV01 file to run Emerald Hill with rewind off and on.

## What ran

Engine revision `f6cbc9667463eb5d784754ccecfd2c4617a5dad2`. Both runtimes
use the same engine JAR, Java dependencies and unmodified
[Android workload](../../../android/art-feasibility/src/com/openggf/tools/ArtFeasibilityProbe.java).
[HeadlessBenchmark](../../../tools/ios/headless/HeadlessBenchmark.java) provides
a Java main method and a C entry point. The [host](../../../tools/ios/headless/host.c)
creates a GraalVM isolate, calls Java once for the entire opening and tears
the isolate down. A failure at any stage fails the run.

- Start Sonic alone with seed zero, press Right and hold it. Use the normal
  headless title-card skip and leave the Angel Island intro on. Run 3,600
  unpaced outer frames without sound or drawing. Repeat with ten seconds
  of rewind history enabled.
- Read S1 and S2 World REV01 and the verified locked-on S3K image in place.
  The [Android study](2026-12-04-android-art-feasibility.md#environment-and-limits)
  used an older engine and a different S3K dump. Use a fresh JVM reference.
- Give each trial its own working directory and home. Native settings live
  beside the executable, so each trial gets a private copy of the small C
  launcher. Alternate which runtime goes first across four rounds.
- Compare all 14 fields with the first JVM run, including when rewind is on.
  They cover mode, zone, act, level clock, player position, X, Y and ground
  speeds, camera position, RNG seed, rings and score. Agreement on these
  fields cannot establish ROM accuracy.

## Which checks passed?

Across the two heap settings, 112 fresh processes produced **173,760 paired rows**.
Each CSV also matched the corresponding JVM reference byte for byte.
Each process read YAML, round-tripped a checksummed JSON save, inspected and
invoked a record accessor, and flipped and read a byte buffer. All 56 native
isolates shut down cleanly.

| Opening | End of the 3,600-frame run with rewind enabled | SHA-256 of the state CSV |
| --- | --- | --- |
| Green Hill 1 | Controller gone after passing through the title screen | `8b6f6d8232291cd77dae90f236d23a3add989855f778f4a733fa7f33f5140ba9` |
| Emerald Hill 1 | 600 frames retained, restored row 3,596 | `e44ee3037d44dce88d707f064d4acc3573f0afdf4bd74691caa8f6e8b102d2d2` |
| Angel Island 1 | 609 frames retained, restored row 3,596 | `71a23fe3cf4d00ba739ff8651b31dd764888e066e35fabbfc6edaf2c189b2b92` |

Green Hill contains 2,505 level frames, 302 title-card frames and 793 title-screen
frames. The separate 120-frame Green Hill control matched the same input prefix,
retained 120 frames and restored row 116 after four rewind steps. It counts
towards parity only. Both other openings stayed in level mode for all 3,600 frames.

Both runtimes logged the same load-time simulation gaps. S1 and S2 had no FAST
manifest and used NONE. Five S3K decompression jobs lacked timing profiles.
The state match says nothing about original loading delays.

A negative control requested S2 with the S1 input. The native host exited 1
before emitting a state CSV. [ROM-free tests](../../../tools/ios/headless/test_benchmark.py)
also check the first changed field, truncated data and incorrect restores.

### Private storage follow-up, 30 December

The [Simulator experiment](2026-12-29-ios-community-probe.md#private-emerald-hill-comparison)
now installs the same private storage host for startup and gameplay.
The S2 entry checks the retail revision before starting the boot timer
and reports a wrong image separately from an I/O failure. We rebuilt
the optimised Linux library and reran one round at 192 MiB. All 21,720
paired rows matched. Each long run reproduced its checksum above, and
the short Green Hill run restored row 116. The timings below are still
from the original four rounds.

## Linux timings and memory

AMD Ryzen 9 9950X, Linux x86-64, one process at a time under an exclusive
`agent-run` reservation. Each cell is **JVM / native**, the median of four
process results for that setting. Frame p99 is the median of the four
within-run p99s. We did not flush the filesystem cache.

- Launch measures process start to the frame-loop marker. Boot is the portion
  inside Java from entry to the frame loop. Launch includes JVM or isolate startup.
- JVM timings include early JIT work. Sampling state, writing the CSV, checking
  the restore and reading the save happen outside the timed steps. These
  short runs cannot predict steady-state throughput.
- Heap is the maximum sampled Java heap in use. RSS is peak resident memory
  for the whole child process from `wait4`. The JVM reported usable heap limits of
  494.94 and 185.625 MiB. The native runtime reported each cap exactly.

### 512 MiB heap cap

| Opening | Rewind | Launch (ms) | Boot (ms) | Frame median (ms) | Frame p99 (ms) | Heap (MiB) | RSS (MiB) |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Green Hill | off | 573.0 / 28.5 | 546.4 / 26.4 | 0.089 / 0.011 | 0.751 / 0.028 | 114.4 / 50.7 | 288.2 / 103.0 |
| Green Hill | on | 592.5 / 28.3 | 564.7 / 26.0 | 0.094 / 0.012 | 1.195 / 0.050 | 122.3 / 58.7 | 316.4 / 111.0 |
| Emerald Hill | off | 584.9 / 43.2 | 557.1 / 40.2 | 0.218 / 0.028 | 0.869 / 0.058 | 126.3 / 68.2 | 313.6 / 124.8 |
| Emerald Hill | on | 583.8 / 42.7 | 556.1 / 39.9 | 0.247 / 0.030 | 1.257 / 0.076 | 126.3 / 70.4 | 322.4 / 129.2 |
| Angel Island | off | 690.7 / 57.7 | 663.5 / 56.1 | 0.245 / 0.030 | 1.111 / 0.066 | 121.5 / 74.1 | 353.1 / 139.2 |
| Angel Island | on | 687.8 / 59.0 | 660.2 / 56.2 | 0.279 / 0.032 | 1.703 / 0.099 | 127.0 / 75.9 | 359.8 / 143.9 |

### 192 MiB heap cap

| Opening | Rewind | Launch (ms) | Boot (ms) | Frame median (ms) | Frame p99 (ms) | Heap (MiB) | RSS (MiB) |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Green Hill | off | 564.9 / 27.2 | 539.1 / 25.5 | 0.090 / 0.011 | 0.788 / 0.026 | 76.6 / 48.1 | 254.1 / 104.6 |
| Green Hill | on | 563.6 / 27.6 | 536.6 / 25.2 | 0.097 / 0.012 | 1.144 / 0.053 | 74.3 / 47.8 | 256.1 / 103.2 |
| Emerald Hill | off | 591.6 / 42.9 | 564.7 / 41.5 | 0.203 / 0.026 | 0.868 / 0.050 | 80.4 / 44.7 | 261.8 / 109.1 |
| Emerald Hill | on | 583.3 / 40.3 | 556.6 / 38.7 | 0.245 / 0.029 | 1.369 / 0.066 | 82.2 / 45.7 | 270.3 / 109.1 |
| Angel Island | off | 678.6 / 59.6 | 652.2 / 57.5 | 0.241 / 0.030 | 1.123 / 0.060 | 87.6 / 52.2 | 286.5 / 118.4 |
| Angel Island | on | 689.6 / 56.9 | 662.8 / 55.4 | 0.274 / 0.032 | 1.649 / 0.092 | 89.8 / 53.6 | 292.9 / 121.1 |

With rewind on in Angel Island, the smaller cap reduced median peak native
RSS from 143.9 to 121.1 MiB. Median simulation time was 0.032 ms in both
cases. The largest individual native p99 in the long runs was 0.124 ms.
Use the smaller cap as a headless test setting. A renderer, audio buffers
and a longer play session would change the memory requirement.

## What crossed the native boundary?

[The build](../../../tools/ios/headless/build_probe.py) used GraalVM Community
25.4.4.1.1+1.1, Native Image `--shared -O2 -march=compatibility`, Serial GC,
`-H:-ForeignAPISupport` and a 2 GiB virtual address reservation. The image
occupies 109 MiB on disk. Neither number measures resident memory. The JVM
used the same Community JDK, Serial GC and three active processors.

The build reuses OpenGGF's [rewind metadata generator](../../../tools/native-image/NativeRewindMetadata.java)
and the JNI/Unsafe LWJGL core. We left desktop runtime mod loading disabled
and omitted platform native JARs. The desktop mod feature normally registers the save
envelope for Jackson. Tracing the JVM run identified that dependency, so
this build registers the envelope and the input record explicitly.
The toolchain check accepted Community and rejected matching version
metadata with the vendor changed to Oracle.

A separate Linux loader check (`LD_DEBUG=libs`, rewind on, 192 MiB cap)
saw the dynamic loader, the benchmark library, libc, libm and zlib across
the three openings. The Java graphics and audio bindings remain on the
compiler classpath. None of these runs loaded a native graphics or audio
library or `libjvm`.

## What should we try on a phone?

Use **Emerald Hill 1** first. It stays in gameplay for the whole sample,
exercises rewind and matches the earlier Android study's checksum. Build
the larger image with the mobile JDK, then run it in a signed local app with a
privately imported REV01 ROM. Compare the rows and check the first differing
field if they diverge. Measure startup, physical memory footprint and frame
times before adding a renderer.

Keep Java in charge of simulation. Let the Apple host own the file picker
and lifecycle. The next architecture question is what one call **per frame**
costs with input and output buffers. This test makes one call per run. We
still need measurements for drawing, sound, sustained thermal load and
backgrounding. App Store distribution and the associated licence review
remain separate decisions.

## Reproduce on Linux

Use a clean checkout, Python 3.12+, Maven, a C toolchain, the repository's
`agent-run` queue and the [pinned Community JDK](../../../tools/native-image/toolchain.py).
Run Maven with Java 25. Set `JAVA_HOME` to the Community JDK for the probe.
Build and run from the repository root.

```bash
python3 tools/testing/maven_queue.py -Dmse=off -Pnative -Dmaven.test.skip=true prepare-package -B
export PATH="$JAVA_HOME/bin:$PATH"
agent-run --exclusive --cores 5 --mem 5056M --est 3m --label 'OpenGGF headless AOT build' -- \
  python3 tools/ios/headless/build_probe.py compile
agent-run --exclusive --cores 3 --mem 512M --est 2m --label 'OpenGGF paired headless benchmark (two heap sizes)' -- bash -eu -s <<'RUNS'
python3 -B tools/ios/headless/benchmark.py --rounds 4
python3 -B tools/ios/headless/benchmark.py --rounds 4 --heap-mib 192
RUNS
```

The [runner](../../../tools/ios/headless/benchmark.py) uses
[the test suite's ROM discovery](../../../tools/testing/rom_inputs.py).
Use `--rom-dir PATH` for an additional directory or `--game s2 --rounds 1`
for a quick paired check. Each run creates a directory under
`target/ios-headless/` with the individual logs, state CSV files and a
`samples.json` on success. Keep these local. The comparator tests need no ROMs.

```bash
python3 -B -m unittest discover -s tools/ios/headless -p 'test_*.py'
```
