# Runtime performance waves 1 and 2

Ten lanes were integrated on the fetched develop tip, 24cc978965. The measured
candidate is cc04f4782642b7330811f8db5af211ddeda0d844. The primary matched control is that same fetched develop tip
(24cc978965f02efd1bb1a6acc002d8bf863f1cd4). The initial matrix used
3f42f5a5b28ee009ef21d059d32a4aa50bce4c19, the base of the individual lane
experiments. The fetched tip had advanced by 196 commits.

## Environment and method

- AMD Ryzen 9 9950X with 32 logical CPUs, its integrated Radeon graphics, and
  Radeon RX 9070 XT discrete graphics. A display-free EGL probe confirmed the
  integrated default and the discrete selection with DRI_PRIME=1. Mesa
  26.3.1-arch3.5 exposed OpenGL 4.6.
- OpenJDK 25.0.5.0.3, 1 GiB initial and 2 GiB maximum heap, surfaceless EGL,
  DISPLAY and WAYLAND_DISPLAY unset, and offline audio. The builds accessed
  the verified cartridge ROMs and USA CHD directly from the main checkout.
- The same queued Maven test compilation and dependency classpath goal
  prepared both comparison arms. Clean build identities and classpath hashes
  were checked before and after timing. Each matrix used the same input files
  for both sides, read from its control checkout.
- The [isolated runner](../../../tools/performance/run_isolated.py) took
  exclusive repository test and build-activity leases under an exclusive
  machine lease. Its Linux process scan checked for builds, tests, and
  profilers at 0.5-second intervals. The timed processes launched prebuilt
  Java classes with independent JVMs in baseline/candidate and
  candidate/baseline order on alternating pairs.
- Wall p99 is nearest rank per JVM. Reported baseline and candidate statistics
  are medians across JVMs. The percentage is the median of the within-pair
  percentage changes. Trace render sums the instrumented render sections
  excluding GPU wait. Route render is the probe's measured render interval.
  Allocation covers the measured main thread, and GC counters represent the
  JVM collectors. Launch to first sample includes JVM startup, media
  validation, and boot, with the host page cache left in place.

## Individual lane evidence

These values are median within-pair percentage changes from the isolated lane workloads. Each original report retains the ranges, frame counts, run order and isolation audits. Positive time changes indicate a slowdown.

| Lane | Original measurement | Representative paired results |
| --- | --- | --- |
| 1A | Wave 1 1A-a through 1A-c | Mean frame time −2.017% / −4.750% / −3.671%, allocations −4.320% / −4.005% / −13.044%. AIZ dGPU wait +17.506%, frame p99 +5.111%. |
| 1B | Wave 1 1B-a and 1B-b | Mean audio −7.642% in AIZ and −7.470% in CNZ. CNZ wall p99 +2.546%. |
| 1C | Wave 1 1C-a and 1C-b, 96ee6ccf05 | Rewind capture p99 −7.160% in SSZ1 and −10.311% in AIZ. Frame allocation −2.587% and −0.164%. |
| 1D | Wave 1 1D-a and 1D-b | Decoder time −44.605%, manifest load −78.455%, SSZ1 wall p99 −5.670% and peak allocation on frames over 5 ms −6.381%. Lazy first art lookup adds about 2.7 ms in the AIZ microbenchmark. |
| 1E | Wave 1 1E-a and 1E-b, 680edd8084 | MODE1 −10.273%, FLAC −19.657%, stamp −46.066%. PPZ1 launch −10.353%, frame p99 +10.6%. |
| 2A-v2 | Wave 2A v2 2A2-a and 2A2-b, 3c15b975ea | Allocations −22.460% in SSZ1 and −19.865% in AIZ. Rewind capture mean −5.034% / −5.339%, wall mean +0.597% / −0.573%, wall p99 −1.666% / +26.698%. |
| 2B | Wave 2 Batch 1 2B-a through 2B-c, 7821b8f6ca | Sprite mean −2.123% in SSZ1 and −5.895% in AIZ, full AIZ render mean −7.350%. |
| 2C | Wave 2 Batch 2 2C-a through 2C-c, 9e36d4881f | AIZ sprite p50 +12.82% and render p50 +6.90%, with allocations −3.041%. Dropped. |
| 2D-v2 | Wave 2 Batch 2 2D2-a through 2D2-c, 3dfb52fc5e | PCM matched in all eight microbenchmark pairs. AIZ audio mean −3.489%, steady SSZ1 audio mean −2.856%. Full SSZ1 wall mean +1.460% and render p99 +9.184%. |
| 2E | Wave 2 Batch 1 2E-a through 2E-c, d0f9e34300 | Objects mean −15.494% in PPZ1, −6.337% in CNZ and −8.827% in SSZ1. Allocations −2.443%, −12.944% and −4.536%. |
| 2F | Wave 2 Batch 2 2F-a and 2F-b, 7a2d430b1b | Wall p99 −6.997% in PPZ1 and −4.209% in SSZ1. Overflow warnings 4 → 0 and 3 → 0 across the respective lanes. |

The source reports are wave1_bench/summary.md, wave2_batch1_bench/summary.md, wave2_batch2_bench/summary.md and the per-workload paired.json files under wave2a_v2_bench/ in the performance scratch directory.

## Revisions and tradeoffs

- **2A.** The first packed implementation (0408104ff4) added 5.342% SSZ1 mean wall time while saving 6.909% allocation. The per-frame HUD existence test was scanning a lazy tile list and materializing tile records. 3c15b975ea checks packed layer styles directly. The integration reads cached Pattern words during sprite publication and feeds them to the atlas's residency check without creating a PatternVersion per binding.
- **2C.** 9e36d4881f reduced allocation and regressed both AIZ sprite p50 and render p50 in all three pairs. The affected stage was SAT replay. The original benchmark measured the whole stage.
- **2D.** 119347b3f had an ineffective pair path in the chip facade because incremental input generation usually left only one output ready per check. 3dfb52fc5e bounds input generation at the next resampling event, processes already-ready output pairs, and uses the FM silent-channel mask. The original report retains the SSZ1 timing tradeoff and variance in accurate-core microbenchmarks.
- **1E.** 680edd8084 added 162,304 allocated bytes across the stamp microbenchmark. The integration passes six primitive map values to drawLine, removing the per-call StampMap allocation. The original −46.066% timing figure predates this change.
- **2F.** Larger pages and level reclamation eliminate the logged overflow on the measured workloads. The PPZ1 mapping loader still admits oversized art windows. Reducing the window at its source is a separate loading change.

## Combined benchmark

| Workload | Pairs | Mean wall (ms) | Wall p99 (ms) | Allocation (MiB) |
| --- | ---: | ---: | ---: | ---: |
| COMB-1. S3K AIZ full, dGPU, 3,000 frames | 3/3 | 0.954 → 0.925 (-1.98%) | 2.916 → 3.087 (+5.86%) | 224.6 → 161.3 (-28.15%) |
| COMB-2. S3K AIZ full, iGPU, 2,000 frames | 3/3 | 1.220 → 1.177 (-5.23%) | 5.028 → 4.782 (-4.75%) | 141.0 → 104.4 (-25.96%) |
| COMB-3. S3K AIZ update, 8,000 frames | 3/3 | 0.476 → 0.450 (-5.42%) | 1.961 → 1.799 (-7.29%) | 646.4 → 462.4 (-28.40%) |
| COMB-4. S3K SSZ1, 800 px, dGPU, 12,000 frames | 3/3 | 0.838 → 0.776 (-7.45%) | 2.952 → 2.505 (-14.43%) | 1,598.4 → 933.1 (-41.58%) |
| COMB-5. S2 CNZ update, 5,000 frames | 3/3 | 0.353 → 0.327 (-7.30%) | 1.527 → 1.423 (-4.18%) | 176.3 → 152.4 (-13.58%) |
| COMB-6. Sonic CD PPZ1, dGPU, 960 frames | 4/4 | 1.314 → 1.207 (-6.25%) | 5.609 → 5.439 (-3.01%) | 87.0 → 64.1 (-26.32%) |

### Route workload details

| Metric | COMB-4 full | COMB-4 frames 4,000–11,999 | COMB-6 full |
| --- | ---: | ---: | ---: |
| Launch to first sample (ms) | 1,163.2 → 1,168.5 (+0.45%) | — | 2,548.3 → 2,489.4 (-1.24%) |
| Frame wall mean (ms) | 0.838 → 0.776 (-7.45%) | 0.684 → 0.644 (-7.57%) | 1.314 → 1.207 (-6.25%) |
| Frame wall p99 (ms) | 2.952 → 2.505 (-14.43%) | 1.567 → 1.494 (-4.66%) | 5.609 → 5.439 (-3.01%) |
| Audio mean (ms) | 0.169 → 0.151 (-11.04%) | 0.153 → 0.138 (-9.17%) | 0.267 → 0.238 (-9.22%) |
| Render mean (ms) | 0.313 → 0.292 (-6.38%) | 0.271 → 0.262 (-8.05%) | 0.530 → 0.487 (-9.47%) |
| Objects mean (ms) | 0.060 → 0.057 (-5.23%) | — | 0.051 → 0.044 (-12.52%) |
| Main-thread allocation (MiB) | 1,598.36 → 933.07 (-41.58%) | 1,023.89 → 598.44 (-41.51%) | 86.97 → 64.09 (-26.32%) |
| Peak MiB on frames above 5 ms | 13.668 → 14.938 (+9.29%) | 13.668 → 14.938 (+9.29%) | 11.521 → 11.485 (-0.31%) |
| GC collections | 7.0 → 6.0 (-14.29%) | 2.0 → 1.0 (-50.00%) | 5.0 → 5.0 (+0.00%) |
| GC time (ms) | 22.0 → 18.0 (-18.18%) | 12.0 → 6.0 (-50.00%) | 14.0 → 12.5 (-10.51%) |
| Atlas overflow warnings per JVM | 1 → 0 (-100.00%) | — | 1 → 0 (-100.00%) |

- COMB-4 atlas warnings per run went from [1, 1, 1] to [0, 0, 0].
- COMB-6 atlas warnings per run went from [1, 1, 1, 1] to [0, 0, 0, 0].

Against the matched control, mean frame time and total allocation fell in
all six workloads. The AIZ dGPU p99 rose 5.86%. SSZ1's peak allocation on a
frame over 5 ms rose 9.29% while total allocation fell 41.58%.

## Initial comparison against 3f42f5a5b2

| Workload | Pairs | Mean wall (ms) | Wall p99 (ms) | Allocation (MiB) |
| --- | ---: | ---: | ---: | ---: |
| COMB-1. S3K AIZ full, dGPU, 3,000 frames | 3/3 | 0.910 → 0.851 (-6.49%) | 2.707 → 2.581 (-4.48%) | 224.8 → 161.3 (-28.27%) |
| COMB-2. S3K AIZ full, iGPU, 2,000 frames | 3/3 | 1.180 → 1.120 (-2.48%) | 4.656 → 4.549 (+2.17%) | 141.4 → 104.4 (-26.15%) |
| COMB-3. S3K AIZ update, 8,000 frames | 3/3 | 0.445 → 0.412 (-7.36%) | 1.672 → 1.561 (-5.99%) | 646.1 → 462.8 (-28.37%) |
| COMB-4. S3K SSZ1, 800 px, dGPU, 12,000 frames | 0/3 (unqualified) | 0.785 → 0.734 (-6.98%) | 2.583 → 2.269 (-10.93%) | 1,595.4 → 936.4 (-41.31%) |
| COMB-5. S2 CNZ update, 5,000 frames | 3/3 | 0.337 → 0.318 (-5.84%) | 1.408 → 1.350 (-3.91%) | 174.7 → 152.6 (-12.71%) |
| COMB-6. Sonic CD PPZ1, dGPU, 960 frames | 4/4 | 1.218 → 1.108 (-9.86%) | 5.198 → 4.856 (-5.77%) | 86.9 → 64.1 (-26.29%) |

The initial isolation audits detected no foreign build or test activity.
Five workloads matched all 16 trajectory pairs. COMB-4 produced different
camera Y coordinates in 349 of 12,000 frames per comparison, first at frame
10,836 with control Y 3,016 and candidate Y 3,020. Player coordinates, camera
X and zone/act matched. The mismatch is reproducible against the older control
and disappears against the unmodified develop tip, placing it in the
upstream range. The COMB-4 numbers above are retained as measurements of
different trajectories and are unqualified for performance attribution.

The requested performance scratch directory contains audit_COMB-1.json
through audit_COMB-6.json and each workload's paired.json, run records and
frame CSVs for the initial matrix. The develop-control subdirectory holds
the same artifacts for the matched matrix. The interrupted-matrix
subdirectory retains the rejected attempts after an unrelated Java test
process appeared outside the isolation lease during COMB-4. The accepted
COMB-4 through COMB-6 runs started after the process cleared. Trace workloads
compare the native FNV-1a trajectory digest and the frame CSV trajectory SHA-256.
Route workloads compare the frame CSV trajectory SHA-256. All 19 matched
pairs agree on every compared frame, and all six isolation audits completed
without detected interference. Focused pixel checks and the FM digest tests
cover rendering and sound separately. The 12,000-frame SSZ1 prefix ends
before the route's final Death Egg load.

## Integration checks

- Focused tests with a reused Surefire JVM and surfaceless EGL passed 344/344 on
  7c9fd95b6f, including the Mod API signature and S3K invariant checks. The
  graphics rerun passed 45/45 on cc04f47826 after the final packing and atlas
  upload changes.
- The requested PPZ1 and page-ordering pair passed 13/13 in one JVM. The
  original four-class sequence, including CD stage-load rewind and the
  foreground pixel check, then passed 16/16 in one JVM. The historical
  Surefire crash followed the CD stage-load harness, which closed EGL without
  first retiring process-owned shaders. Its teardown now releases screen
  and graphics resources with its EGL context current.
- The architecture guard identified four new graphics-to-level dependency
  edges during initial integration. Packing now uses a primitive utility,
  and zeroing a reused slot uses the existing byte upload path. The
  broad-catch test also identified three relocated handlers with identical
  normalized try/catch hashes. The inventory tracks their new call sites and
  drops the duplicate layered-scope cleanup. The guards then passed 865/865
  on cc04f47826 with no errors or skips.
- TestFastFmCoreTolerance passed on both sides for all 140 synthetic cases and
  all 38 captured cases using the same external fixtures. The sorted 178
  complete fastDigest lines had an empty diff. Their common SHA-256 was
  5764e48781ef2e24df92f0384fce5b2d8ebe27ef5b13623a05ad6b1bac7e83e4.
- Change-based smoke exposed an inherited DEZ Sonic 1 donor setup error.
  The same test on the clean 24cc978965 control tried the relative s1.gen
  despite the absolute ROM property. The fixture now passes the test ROM
  lookup's path to the donor catalogue through a session override. All 22
  DEZ tests passed with the fix. It changes no benchmarked runtime source.
