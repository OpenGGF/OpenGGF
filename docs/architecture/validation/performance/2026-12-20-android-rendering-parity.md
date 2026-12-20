# Rendering parity for the Android optimisations

[PR #986](https://github.com/OpenGGF/OpenGGF/pull/986) started this review at
`1902f57cbf`. We compared the first fixes in `8d7cd0b223` and the follow-up
with the same base on `next`, `43d1c48ca0`. All sampled stock routes
matched. Edited object placements and fractional mod draws exposed
failures that those routes missed.

## What failed and why

- Restricting Sonic 1 object sheets by zone (`de0424eba6`) removed the
  Motobug preview from a Marble Zone project. In a native level edit the
  Motobug was active and lethal, yet its frame matched the empty control.
  Edits and later spawns can keep the original zone number. We restored
  the standalone sheets and gave up that part of the load-time saving.
- The padded atlas (`0468c6a34f`) stopped neighbouring images bleeding
  into one another. It could still change which texel won a tie **inside**
  the same image. On Mesa a flipped 3 × 2 image drawn at (7.5, 0.5) at
  twice its size differed at pixel (9, 3). Fractional sampling now keeps
  the original standalone texture coordinates. Pixel-aligned draws still
  batch. The 516-quad test needs one vertex upload and one draw.
- Replacing `discard` with zero alpha (`0468c6a34f`) looked right over a
  flat colour. With depth testing enabled, alpha 0 and 1/255 blocked the
  next draw at the same depth. We kept the original cutoff. The test
  checks that opaque red still blocks green and the transparent texels
  let green through.
- Reusing the upload buffer across scene closes retained up to 64 MiB
  for a 4096 × 4096 image. Closing the scene now drops that reference.
  Stills over 4 MiB use temporary storage, so a large background cannot
  replace a small streaming buffer. A fill needs only a single texel in a
  scene that never uses a packed image.
- Overlay batches used to defer validation until the frame flush. The
  second rectangle in a batch now fails inside the submitting mod's
  callback if its projection is invalid, just like the first one.

## Frame comparisons

Two independent builds ran the same input through `GameplayCaptureSession`
with Java 25, software Mesa, desktop GL on surfaceless EGL, no audio device
and the verified Sonic 1 REV01 and locked-on S3&K ROMs. Each run used the
same player selection (Sonic alone in S1, Sonic and Tails in S3&K).
The comparison checked route, step, dimensions, game mode and a SHA-256
digest of every frame's ARGB pixels. All 4,860 frames matched. All 560
replayed frames also matched their first pass in each build.

| Route | Logical widths and output widths | Forward frames | Replayed frames |
| --- | --- | ---: | ---: |
| Sonic 1 logo and title | 320, 400 | 960 | 0 |
| Special Stage | 320, 400 | 420 | 0 |
| Green Hill 1 | 320, 400 → 600, 528 in both draw modes | 1,080 | 0 |
| Marble 1 | 320 | 120 | 0 |
| Spring Yard 1 and 3 | 400 | 360 | 0 |
| Angel Island 1 terrain replacement | 320, 400 | 200 | 200 |
| Angel Island 2 fresh load | 320, 400 | 360 | 120 |
| Hydrocity 1 | 320 | 200 | 60 |
| Hydrocity 2 wall chase | 320, 400, 400 → 600 | 600 | 180 |

The height stayed at 224. Each sample rendered after the step. The title
(480 steps per width) and Special Stage (180 at 320, 240 at 400) ran
without input. Level runs held Right. Green Hill used 300 steps at 320,
240 at 400 → 600 and 300 at 528 in `EDGE` mode, plus 240 at 528 in
`NATIVE` mode. Spring Yard used 120 steps in Act 1 and 240 in Act 3.

For Angel Island 1 we used a native start, waited for the plane intro to
release control, then held Right until camera X reached `0x13e0`. Each
100-frame sample spans the terrain change at `0x1400`. Angel Island 2
and Hydrocity used fresh starts with intros skipped. The wall overlay was
active for all 200 forward frames in each of the 320 and 400 pixel
Hydrocity 2 runs at native output size.

We disabled tape coast and VHS effects and used an unlimited live rewind
budget. Rewind covered the entire Angel Island 1 sample and the last 60
frames of each other S3&K run. We released rewind at the target frame
counter and replayed the same input to the previous endpoint.

## Checking publication order

The first mixed-write fixture in `8d7cd0b223` manually applied a module
before animation. Ordinary PLC art then hid the mistake by overwriting
the same tile. The revised test drives `LevelFrameStep.dispatchGameVBlank`
in Flying Battery. One tile receives animation followed by a Kosinski
module. The next also receives ordinary Nemesis art. Each winner must
reach both the level texture and an independent sprite copy. Rewinding
restores the pending work and pre-publication pixels before a second
pass. Both upload paths passed on desktop GL and OpenGL ES. Reversing
the first two writes in an isolated desktop build made the test fail on
the first pixel of the first contested tile (expected 0, got 7).

## Checking the Sonic 2 Boss Rush crossfade

Two runway tests stopped at the first fade frame on both `43d1c48ca0`
and the revised PR. Each reported 4,642 colour channels outside the
linear check's 1.01 allowance. We compared the outgoing, incoming and
blended RGB pixels independently at all 22 steps from Emerald Hill to
Chemical Plant. All 66 images matched between builds.

In the first frame a channel moving from 182 to 73 produced 176. The
ideal value is 177.045. With RGBA8, Mesa rounded the opacity to 12/255
and the two weighted channels separately, yielding 173 + 3. That
calculation predicted every channel at every step. The original check
also flagged 4,171 channels on frame 21. No other frame differed by
more than its allowance.

The test keeps the linear check. The second calculation must match the
whole frame exactly to pass on its own. A negative control changes one
channel in one pixel. The final background must match the incoming
image exactly. Both the completed handoff and leaving during the fade
now reach their checks for preview texture retirement.

## Repeatable checks

The [testing guide](../../../../tools/testing/README.md) gives the
ROM-free OpenGL ES command used for PR checks. The focused run passed 177
desktop tests and 32 ES tests, including the 20 tests in the ROM-free ES
selection. None skipped. With the verified ROMs available, run the
additional pixel fixtures from the project root.

```bash
python3 tools/testing/maven_queue.py -Dmse=off \
  "-Dtest=TestSonic1EditedObjectRendering,TestSonic1TitleScreenPixels,TestS3kPatternAtlasBatches,TestS3kAiz1IntroArtRewind,TestStageplayObjectPriorityRendering,TestS2BossRushRunwayAdvance" test
```

A separate sweep compared immutable images against streaming images with
identical data. It covered nine source widths, seven scales from 0.5× to
4×, integer and fractional positions, both flips and seven canvas/viewport
pairs. All 4,500 pairs matched on each of desktop GL and OpenGL ES. A
standalone image on the same driver supplies the reference at texel ties.
Disabling either the viewport or draw alignment check in isolation made
`TestSceneRenderer` fail on both APIs, even where Mesa happened to pick
the same pixel. The ES workflow rejected missing, empty and skipped test
reports when given each of those cases.

These are software-renderer comparisons. They establish parity for the
sampled routes, with no claim about physical Android frame times, codec
behaviour or visual accuracy outside those frames.
