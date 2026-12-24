# Android tile batch uploads

After `develop` merged into `next`, all three cartridge titles reportedly ran
at about 20 fps on Android. Green Hill stayed slow and the Angel Island
plane intro recovered. Disabling audio on the phone made no difference.

## Isolating the change

The merge at `8cea3898e8` brought in `07376916d6`. That change made both
desktop GL and OpenGL ES append each batch to a 640 KiB buffer with
`glBufferSubData` and move the instance attribute pointers. The ranges
don't overlap, but a driver can still track the whole buffer as busy
after an earlier draw.

We compared the first parent `c52446db1f` and the published merge result
`9320d31cad`, then swapped the instance uploader in both directions.
The extra vertex attribute calls followed the uploader in both runs.
Some Sonic 1 images differed between the two revisions. They stayed with
the rest of the merge in both swaps.

OpenGL ES now uses the pre-merge `glBufferData` upload for each batch,
keeping its starting offset fixed. Desktop GL keeps the stream.
Both paths still use instancing.

## Checks

The comparison used the verified S1 and S2 REV01 and locked-on S3&K ROMs,
a 400 × 224 native widescreen view and surfaceless EGL with Mesa OpenGL ES
3.2 on llvmpipe. Audio and rewind were off. A temporary driver wrapper
counted calls during rendering. Each title ran from boot through 230
active frames without input. The level runs skipped the title card and
kept the Angel Island intro enabled.

| Scene | Frames compared | Median batches per frame | Attribute updates avoided per frame |
| --- | ---: | ---: | ---: |
| Sonic 1 title | 617 | 5 | 30 |
| Sonic 2 title | 700 | 164 | 984 |
| Sonic 3 & Knuckles title | 534 | 4 | 24 |
| Green Hill Act 1 | 316 | 2 | 12 |
| Angel Island Act 1 intro | 316 | 1 | 6 |

The medians use the last 110 active title frames and omit the first 30
level frames. The frame totals include startup. Against `9320d31cad`, the fix
preserved all 2,483 RGBA frame checksums (CRC32), the number of draws,
the number of tiles and the bytes of instance data uploaded per frame.
The 32,973 batches avoided 197,838 attribute calls and 154 stream rollover
calls. We counted GL calls separately from timing to exclude the cost of
the wrapper.

The consecutive-batch regression test runs on either backend. Omit the ES
property to check the desktop stream. Run the atlas page tests on desktop
GL, as `TestTilemapGpuRendererAtlasPages` calls LWJGL's desktop `GL11`
directly and throws the same three errors on ES at `9320d31cad`.

```sh
python3 tools/testing/maven_queue.py -Dmse=off -Dopenggf.headless.egl.api=es -Dtest=TestInstancedPatternRenderer test
```

## Device check

The desktop runs didn't reproduce the phone slowdown. A driver stall
remains a hypothesis. Build `9320d31cad` and the patched branch with
`python3 tools/android/build_apk.py --non-debuggable` and compare the same
five scenes on the affected phone, keeping the display settings and audio
identical.
