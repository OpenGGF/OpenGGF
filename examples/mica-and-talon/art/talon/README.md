# TALON art surfaces

The playable sheet has 297 frames, 47 animation keys. Runtime art is indexed with transparency
at index zero. [Shared art rules and build commands](../../README.md) apply.
Frame bindings are in adjacent `frames.txt` or host-specific `*-frames.txt` files;
see the [table format](../../README.md#editing-frame-tables).
Paths below are relative to this directory; run repository tool commands from
the repository root. `assemble.py` is `tools/modding/playable_art/assemble.py`.

| Surface | Files | Method | How to regenerate |
| --- | --- | --- | --- |
| `competition/` | `frames.txt` (per host for MICA endings); 46 PNGs | Selected native-pose generation, locked palette and native hotspots | Use the matching production recipe/manifest and selected indexed rows; raw input paths in provenance require the original external scratch inputs. |
| `competition-menu/` | 2 PNGs | Selected native-pose generation, locked palette and native hotspots | Use the matching production recipe/manifest and selected indexed rows; raw input paths in provenance require the original external scratch inputs. |
| `continue/` | `*-frames.txt`; 47 PNGs | Selected native-pose generation, locked palette and native hotspots | Use the matching production recipe/manifest and selected indexed rows; raw input paths in provenance require the original external scratch inputs. |
| `endings/` | `frames.txt` (per host for MICA endings); 18 PNGs | Selected native-pose generation, locked palette and native hotspots | Use the matching production recipe/manifest and selected indexed rows; raw input paths in provenance require the original external scratch inputs. |
| `hud-and-screens/` | 29 PNGs | Selected native-pose generation, locked palette and native hotspots | Use the matching production recipe/manifest and selected indexed rows; raw input paths in provenance require the original external scratch inputs. |
| `portrait/` | `s3k-frames.txt`, `talon-00.png`, `team-talon.png` | TALON’s solo pose and his airborne layer of the 48 × 40 team pose | The solo uses `production/talon/portrait/`. Run `python3 examples/mica-and-talon/production/mica/portrait/build.py --check` to verify both team layers. |
| `reels/` | 2 PNGs | Selected native-pose generation, locked palette and native hotspots | Use the matching production recipe/manifest and selected indexed rows; raw input paths in provenance require the original external scratch inputs. |
| `sheet/` | 297 PNGs | Approved native-pose drawings and deterministic slopes | `assemble.py art/talon/sheet <target-output>` packages the handoff; it does not redraw approved frames. `production/talon/tonal_reshade.py --check` covers the 24 flight and carry frames `production/talon/walk_cleanup.py --check` the 48 WALK/RUN frames `production/talon/pose_cleanup.py --check` the other 209 flat poses and `production/idle_sign_victory.py --check` the eight feather frames of his idle. |
| `special-stage/` | `frames.txt` (per host for MICA endings); 72 PNGs | Canonical indexed parts, native body motion and joint placements | `python3 tools/modding/playable_art/locked_stage.py examples/mica-and-talon/production/talon/consistent-stage --check` (omit `--check` to rebuild). |
| `stage-poses/` | `frames.txt` (per host for MICA endings); 36 PNGs | Selected native-pose generation, locked palette and native hotspots | Use the matching production recipe/manifest and selected indexed rows; raw input paths in provenance require the original external scratch inputs. |
| `titles/` | `*-frames.txt`; 50 PNGs; masks and clear mask | Selected native-pose generation, locked palette and native hotspots | Use the matching production recipe/manifest and selected indexed rows; raw input paths in provenance require the original external scratch inputs. |

| `powered/` | `s2/`, `s3k/`; 162 PNGs; `palettes.txt`; effects | Corona Crest Solar for every common pose at the 37 px rung, one-limb canon, cycle-owned contours | `assemble.py` each host handoff; `production/talon/feedback_art.py --check`; `solar_java.py --check`. |

Production records are in [`production/talon/`](../../production/talon/).
The final special-stage manifests point from that tree to these approved PNGs.
The remaining scripts record individual production steps and may require external
raw generations or ROM references; the ordinary build never runs them. Changes
to approved drawings need the native-style and render checks described above.

S2 title BODY0–4 use the camera-facing face selections in
[`s2-gaze-generation.json`](../../production/talon/titles/s2-gaze-generation.json).
The approved goggles, crest, connected wings and outfit remain outside the face
windows; native hotspots, indexed palette and MICA overlap pixels are retained.

## Powered-form feedback, 2026-11-11

Fresh native-pose generations and selected indexed rows live in
[`feedback-generation.json`](../../production/talon/feedback-generation.json).
Six free-flight phases now match the approved carry profile and material contours;
normal/ascending variants share the native identical torso pose. Goggle/skull
registration removes source-atlas row drift without changing scale or pixels.
Solar has dedicated S2/S3K banks, shared by the S1 creator form, and an animated
five-pose wind-up. Powered silhouette ink belongs to the contour slot. Normal carry
contact geometry is unchanged. Native S2 has no carry state; its picture comparison
is pose-only.

**Corona Crest Solar (2026-11-11).** Fresh owner-concept generations cover wait (crest
flicker), walk and run (with derived slopes), roll, spindash, spring, duck, look up, hurt,
skid, balance, push, free flight and the transformation (wings wrapped, goggles drop,
white flash, wings thrown open as the crest ignites). They are recorded in
[`powered-concepts-generation.json`](../../production/talon/powered-concepts-generation.json).
Every frame keeps the one-limb canon from the
[character reference](../../concept/README.md): the wings are the arms, a gloved hand
can sit anywhere along the wingspan, and no hand or arm extends separately from the wing. Slot 2 stays dark bronze
for the chest bars, moustache and feather breaks; 3–5 are white-gold plumage, 6 the cycling
orange tip, and fixed amber 14/15 and red 10 finish the flames. Each frame is locked to his
skull and registered to his normal frame for the same pose, so the crest rises above his
normal body (42–44 px standing). Carry, swim, hang and other rare poses stay normal-bank
aliases, as native Super Tails reuses Tails' art.

**Owner height rung, 37 px (2026-11-11).** Normal TALON stands 37 px (Tails 31, MICA 39).
The in-level sheet, its slopes and the full-body ending frames were rescaled with feet and
hotspots fixed (hanging and carried poses keep their grip at the top; push keeps the hand on
the wall); collision stays the Tails archetype. 37 frames were re-reduced from their raw
generations; the rest reduce a Scale2x master and restore the original 1 px material
contours. [`rescale-37.json`](../../production/talon/rescale-37.json) lists every frame's route
and reason. Titles, the settled S2 title poses, lives icons, special-stage and slot poses,
ending close-ups, far shots and cockpit heads keep their native scene scale. The carry grip
still touches in all 36 pairings.

**Flight and carry tonal re-shade (2026-11-12).** The owner found the carry frames washed out
beside the 37 px rung set. Measured over opaque pixels the sheet averaged luminance 88 with ink
on every silhouette pixel; the twelve carry frames averaged 126 with no ink at all, and the twelve
free-flight frames drawn to match them 112 with a slate-deep silhouette. Both sets now follow the
rung set's index usage: the pipeline's 1 px ink silhouette (`recipe.json` no longer opts them out
with `outline_mode: material`), ink separator lines, plumage one step darker (slate-shadow base,
slate-deep shade), grey-white feather tips instead of chest cream, and a brown satchel instead of
stray shoe red. They now average 91–100 and every one of the 282 sheet frames has a full ink
silhouette. No pixel was added, removed or moved, so sizes, hotspots and the 36 carry pairings are
unchanged. `production/talon/tonal_reshade.py --check` rebuilds the 24 frames from the original rows
and per-drawing wing-tip boxes in
[`tonal-reshade.json`](../../production/talon/tonal-reshade.json), and keeps `recipe.json`,
`feedback-generation.json` and `rescale-37.json` in step. MICA's three carried frames received the
same treatment (`production/mica/carried_reshade.py`). Titles, special-stage, ending and other
native-scene surfaces keep their host's selective contours and were not changed. Under Solar the
aliased carry frames pick up the bank's flame-tip slot on their feather tips, as his other aliased
wing poses already do.

**Walk and run cleanup (2026-11-12).** The owner found his walk blurry. Measured with
`tools/modding/playable_art/noise_audit.py`, the flat WALK frames had 35% of their body pixels
isolated (RUN 31%), the same as WAIT (38%) and the sheet median (30%), against 11% for the flight
set; the 31 px sheet measured the same, so the rung rescale did not add speckle, though its route-2
frames (`walk-00`..`02`, `run-02`) have softer edges. A loop makes that speckle boil, so
`production/talon/walk_cleanup.py` cleans the twelve flat WALK/RUN drawings: isolated pixels,
one-pixel anti-alias steps and two-pixel flecks are folded into the surrounding shade of their own
material, for plumage and white/cream only, and plumage settles on three bands. Ink, goggles, beak,
strap, satchel and shoes are untouched, white is never darkened, and the silhouette cannot change.
Eleven recorded hand pixels restore the white cheek on the three route-2 walk frames. The 36 slope
frames are re-derived from the cleaned flats with a mode-reduced rotation
(`derive_slopes.derive(method='mode')`) at each frame's existing support distance; ten of them
change size or hotspot by one pixel. Flat WALK now scores 0.22 on the audit's noise measure (was
0.35), RUN 0.20 (0.31) and the 45° sets 0.13–0.14 (0.22–0.24); the flight set is 0.15 and WAIT
0.37. `walk_cleanup.py --check` rebuilds all 48 frames from
[`walk-cleanup.json`](../../production/talon/walk-cleanup.json). The rest of the sheet was measured
and left as it is: WAIT and most other poses score what WALK did before.

**Pose cleanup (2026-11-12).** The owner then asked for the rest of the sheet to match the cleaned
walk and run. `production/talon/pose_cleanup.py` applies the same rules (`walk_cleanup.clean`) to
the other 203 flat drawings: WAIT, BLINK, LOOK_UP, DUCK, SKID, PUSH, the BALANCE sets, SPRING, HURT,
HURT_FALL, DEATH, DROWN, GET_UP, VICTORY, HANG, HANG2, BUBBLE, FLOAT2, SPINDASH 00–02, SUPER_TRANSFORM
00/01/03/04, TAILS_CARRIED, the tired and swim sets and the 113 object poses. Speckle folds into
the surrounding shade inside plumage and inside white/cream only; white is never darkened; alpha,
ink, sizes and hotspots are identical, and there are no hand pixels. These drawings averaged 0.34 on
the audit's noise measure (0.25–0.41 by animation) and now average 0.19 (0.13–0.26); the sheet
median falls from 0.32 to 0.19, with the cleaned WALK/RUN flats at 0.20–0.22 and the flight set at
0.15. Left as drawn, and listed with reasons in
[`pose-cleanup.json`](../../production/talon/pose-cleanup.json): the four ROLL frames and the
SPINDASH blur ball, whose one-pixel steps are curve shading and motion streaks and which already
score 0.10–0.18, and the white transformation flash. `pose_cleanup.py --check` rebuilds the
drawings from their original rows (203 then; 209 since his own idle replaced six of them with twelve).
**Scale rebuild (2026-11-12).** The owner still saw his poses at varying sizes. Frame height cannot
tell (a spread wing or a crouch changes it without changing the bird), so
`production/talon/scale_audit.py` measures two rigid head parts on each frame's high-resolution
source drawing, the thickness of the largest goggle lens and that lens's centre to the beak tip,
divides each by the frame's own reduction factor and by WAIT, and takes their geometric mean as the
head scale. The band alone reads WALK at 1.09–1.17 although WALK stands exactly the reference
height, and the span alone shortens when the beak turns to the viewer; their mean reads WALK 1.05
and RUN 1.03, so one frame is good to roughly 8%. The cause was the 2026-11-10 area-matching
enlargements (×1.10–1.47 per family), a flight set drawn to a larger skull, and object poses each
fitted to its own native box. 68 drawings beyond 8% are rebuilt at the corrected factor, 67 reduced
again from their source and SPRING by the route 2 fallback: the flight set ×0.82, carry ×0.89,
VICTORY ×0.85 (it stood 45–47 px, now 38–40), BUBBLE ×0.76, HURT_FALL ×0.73, BALANCE2 ×0.79,
BALANCE4 01–03 ×0.77–0.84, HANG ×0.86, SUPER_TRANSFORM ×0.70–0.91, TAILS_CARRIED ×0.91, TAILS_SWIM and
its tired set ×0.92, FLOAT2 ×0.92, thirteen object poses ×0.83–0.92 (and the five turned from them),
with DUCK and SPRING enlarged ×1.15 by hand. Hotspots follow the rung's anchors: the sole's distance
for grounded and carrying frames, the top for hanging and carried ones, about the hotspot otherwise,
so MICA's gloves still meet his shoes in all 36 pairings. The rebuilt drawings then pass through
`pose_cleanup.py` and `tonal_reshade.py` like the rest of the sheet.
[`scale-audit.json`](../../production/talon/scale-audit.json) holds the reading, decision and reason
for every drawing, the ones still outside 8% (a standing object pose with a large head for its body,
BALANCE and DEATH read small but stand the right height, 44 object poses hide the lens or beak) and
MICA's audit. `scale_audit.py --check` needs no source drawings; `measure` and `rebuild` need the
external ones its header names.
**Line-art pass (2026-11-12).** The owner's remaining complaint was line art: standing and flying
read crisp while balancing and the air bubble "look like a completely different artist drew them".
Each pose had been reduced from its own separately drawn source, so each sheet arrived with its own
face (a plain white mask where WAIT has a cream cheek, brow and eye stripe), goggles and beak, and a
dark rim inside the ink that reads as a heavier outline. `tools/modding/playable_art/style_audit.py`
scores every frame against WAIT, WALK, RUN and TAILS_FLY, and `production/talon/lineart_pass.py`
redraws instead of cleaning: 87 drawings now carry WAIT's own head, cut from cleaned `wait-00`,
placed on the pose's goggle lens, turned to the pose's head pitch (from WAIT's source drawing, so a
turned head is as crisp as a straight one), mirrored where the pose faces left, with an open-beak
variant for the gasp and shout poses. Bodies keep their pose and size and lose the lit side of the
dark rim. A loop takes the head on every frame or on none, 16 turned object poses are redrawn
from their source pose, and the flagged frames fell from 25 to 11, all accepted with a reason in
[`style-audit.json`](../../production/style-audit.json). Drawings with no head to match keep their
own and are listed with the reason in [`lineart-pass.json`](../../production/talon/lineart-pass.json):
front and back views, balls, hidden beaks, heads turned past 42° (tumbles and dives) and DUCK. The
other idle frames, BLINK and VICTORY were left to the idle lane, below. `pose_cleanup.py`
applies the pass as its second stage, so `pose_cleanup.py --check` reproduces it.

**His own idle, signposts and victory (2026-11-12).** His idle copied Tails': blink, look at the
camera, yawn. The owner approved one of his own, recorded by `production/idle_sign_victory.py`.
After a 2.7 s stand he preens a flight feather from base to tip twice, squashes into a puffed-up
ruffle with three shakes that slow down, stands sleek, watches a loose feather sway down past his
beak, snatches it in one 50 ms frame and flicks it away. The loop is 7.1 s: twelve new drawings
(`wait-01` to `wait-12`) and eight feather frames (`wait-13` to `wait-20`), which are the loose
feather composited on a finished drawing, so its sway costs no drawing. `wait-21` is his LOOK_UP
drawing on the idle's ground line (as `look_up-00` it stands 3 px higher, and the loop would hop).
The Tails-style `wait-01` to `wait-06` are retired. Native wait frames (`family-wait/*`) now select his own drawings, and the
two blink selectors his BLINK frames, which keep their drawings and their script. VICTORY is
redrawn with his gesture, a two-finger salute off the goggle rim (wind-up, hold, salute flicked
out, wink), in place of the raised-wing frames that smeared.

The new drawings are flat-colour sources with near-black interior lines about one sprite pixel
thick (see [line weight](../../../../tools/modding/playable_art/README.md#source-drawings-for-reduction-line-weight)),
reduced with one factor per sheet and moved one step down his plumage ramp. They are ordinary
drawings of `pose-cleanup.json` and `lineart-pass.json`: nine idle and all four victory drawings
carry WAIT's head, and the three fluffed drawings keep their own. The pass gained two options for
them, a shut eye (the wind-up and the wink) and a hand kept in front of the face (the salute).
`style_audit.py` now passes WAIT, BLINK and VICTORY with no blanket acceptance. His four signpost
plates carry one portrait with that salute, and the six spin plates are the same portrait on the
turning panel. `idle_sign_victory.py --check` rebuilds the feather frames, the WAIT script, the
native-frame map and the plates; the prompts, raw hashes and each drawing's gate numbers are in
[`idle-sign-victory.json`](../../production/idle-sign-victory.json).
Solar TALON was scored with the same audit (`talon-solar-s2`, `talon-solar-s3k`) and not changed:
the Corona Crest set was drawn as one design and reads as one, with three accepted outliers (the
white flash and the two busiest poses, HURT and SPRING), and the cleanup rules leave it as it is.
The pose cleanup also corrected the shared rule: a white or cream patch with no plumage beside it that
touches amber, brown or red is a goggle glint, beak shine or shoe white, and is now put back exactly
as drawn. The walk cleanup had rewritten seven such pixels on `walk-04`, `walk-05`, `walk-07`,
`run-01` and `run-03`; those five flats and their fifteen slope frames are rebuilt.

**Solar slopes on the mode reduction (2026-11-12).** The 48 up45/inverted Solar WALK and RUN
frames (S2 and S3K banks) are re-derived from their unchanged flats with the same reduction, by
`production/slope_sets.py`. Bronze slot 2 (contour, bars, moustache) is lifted from the silhouette
before the turn and the new outline goes back on it; white-gold plumage and cream/white are
despeckled within their own material, and the bars, flame tips, goggles and shoes pass through
untouched. They previously carried the fixed ink of the pre-remap flat inside the body. Each frame
keeps the support distance of the frame it replaces, now recorded as `support_kept` in
`powered-concepts-generation.json`. The audit's noise measure goes from 0.19 to 0.17–0.18.

`production/talon/feedback_art.py` reproduces every selected/converted image from
original indexed rows; raw generations and decoded native references stay outside
Git. `production/talon/PoweredFeedbackCapture.java` is the maintained native-clock
presentation probe: build the example, compile it against `target/classes` and
`target/mica-classpath.txt`, then pass game, character, `true|false|hyper`, jar
(or `-` for stock), and an external output directory. Run with DISPLAY and
WAYLAND_DISPLAY unset, surfaceless EGL and an owned save root. The probe declares
emeralds/rings, an airborne transformation start, camera registration and held
pose speed 0x900; it is art/palette evidence, not route certification.

`TalonEndings` binds MICA's banks as his solo companion: her cockpits (in S3K she takes the
Sonic seat, selector 11) and her figure in the Sonic seat of the final S3 graphics card. In
the S3K ending TALON falls on his own flight frames: a Tails-role lead takes Tails's float
script, whose mapping ids his sheet aliases.

`endings/s1/ending-00..07.png` are his Sonic 1 celebration (`S1_ENDING`, native EndSonic
selectors 0 to 7: stand, look up, the emerald wait, the crouch, the leap and the close-up).
`endings/eyecatch-0a.png` and `-0b.png` are his figure on the final S3 graphics card
(`S3K_EYECATCH` selectors 10 and 11, 24×40), which a MICA lead also seats beside her.
`endings/arrival-rider-0f.png` (`S3K_PASSENGER` selector 15, 16×24) and
`endings/arrival-pilot-0c.png` (`S3K_MINI_TORNADO_PILOT` selector 12, 16×8) are the mid-size
Tornado's rider and cockpit head. The ten larger drawings were generated in the sheet's
flat-colour, heavy-line style and reduced with the sheet pipeline; the two arrival sprites
were placed by hand from his own drawings. Prompts, source hashes, factors and the line and
ink measurements are in `production/talon/endings/celebration-generation.json`.

`endings/final-pilot/` contains the front-view cockpit overlay and binary native
clear mask (184×120, selector 0, hotspot 0,0). It follows the independently
scrolling ending-plane backdrop. The native-pose reference, two candidate rows,
selected reduction, palette and size check are recorded under
`production/talon/endings/final-pilot/provenance.json`. Vehicle pixels come from
the ROM, not the authored overlay.

TALON uses his full five-letter name on S1/S2/S3K lives displays. S3K packs
its native glyphs into 32 pixels by removing only empty edge columns when the
ordinary word is too wide. No glyph ink, shadow, portrait pixels or palettes
change; MICA's name and the S1/S2 words keep their original composition. The
S2 special-stage HUD also retains full TALON. No new art is generated or stored. All three hosts preserve the native lower
counter row, including ×; S3K now replaces only the upper name tiles.
