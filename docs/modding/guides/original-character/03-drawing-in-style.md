# Part 3, drawing in the game's style

*[MICA and TALON tutorial](README.md), part 3 of 9. Checkpoint is the finished example's `walk-02` in [`art/mica/sheet/frames`](../../../../examples/mica-and-talon/art/mica/sheet/frames).*

| You build | You learn | Checkpoint |
| --- | --- | --- |
| One finished frame taken from a native pose reference to an indexed sprite | The native-pose method, the size check and the style rules for each surface | MICA's `walk-02` in `examples/mica-and-talon/art/mica/sheet/frames` |

An image model can draw a charming character, yet left on its own it almost always gets three things wrong, drawing the wrong size, from the wrong angle, in the wrong shading style. The **native-pose method** solves all three. You show the model the game's own sprite frame as a pose guide, ask it to draw your character in that exact pose, and then reduce the result back into the native box, hotspot and 15-colour indexed palette.

*(Drawing pixel art by hand instead of using an image model? Skip step 3 and draw directly at 1× against the native box, hotspot and palette. Steps 1, 2, 5 and 6 apply just as much to hand-drawn pixel art.)*

![Three panels of one walk frame. On the left, native Sonic mid-stride at 4x in his real palette. In the middle, a fresh GPT Image drawing of MICA in the same stride. On the right, MICA's shipped indexed frame at the same scale after reduction and cleanup.](images/pipeline-walk.png)

The Python art helpers in this chapter live under `tools/modding/playable_art/` in an **OpenGGF source checkout**.

## The method

```mermaid
flowchart LR
    A[Native frame,<br/>real palette, 8x] --> B[Fresh generation,<br/>several attempts]
    M[Approved model sheet] --> B
    B --> C[Choose the best]
    C --> D[Reduce into native box,<br/>hotspot and locked palette]
    D --> E{Size check<br/>and side-by-side}
    E -->|fails| B
    E -->|passes| F[Indexed frame<br/>in art/]
```

Keep all native pose references and raw generations outside Git in a scratch folder such as `/tmp/my-character`. Only your original indexed frames, prompts, source hashes and measurements belong in your mod repository.

## Steps

### 1. Render the native frame at 8×, in its real palette

Scale the native sprite up by 8× using **nearest-neighbour scaling** (crisp square pixels, zero blurring), using the exact palette the game shows on that surface rather than the character's default gameplay colours. Sonic 2's ending photos are sepia, for example, and rendering them in bright blue caused the model to misread their contrast.

In a source checkout with the optional disassembly submodule initialised, `native_pose.py` exports MICA's reference poses directly into `/tmp`.

```bash
python3 -I tools/modding/playable_art/native_pose.py --core --output /tmp/my-character/native
```

For any other surface, crop the native frame from an engine capture and scale it 8× nearest-neighbour.

### 2. Remove body parts your character does not have

TALON's earliest flight generations grew a thin spike sticking out of his head because the model copied Tails' spinning rotor tails from the reference. Mask unwanted native appendages out of the reference image before prompting, or explicitly exclude them in the prompt.

### 3. Generate fresh, several times

Hand the image model both the 8× native pose reference and your approved model sheet from part 1. Ask for the same pose, facing direction and aspect ratio on a transparent or flat solid background, with cleanly separated cells and no text. MICA's walk prompt started like this.

> Create an ORIGINAL MICA pangolin 16-bit game WALK cycle. Input1 is exact native S2 Sonic eight-frame pose guide at 8x real palette; input2 approved MICA concept for identity only. ... Keep native silhouette proportions and each pose aspect; NO horizontal stretch.

Generate several candidates and pick the strongest one. **Never feed a generated image back into the model for iterative edits.** Each round adds compression and model noise, turning crisp shapes blotchy within two or three passes. Adjust the prompt and generate fresh from the original references instead.

### 4. Reduce into the native frame

The reducer (`pipeline.py`) strips the keyed background, scales down with Lanczos filtering, thresholds transparency to hard on/off pixels (no semi-transparent edges), maps every pixel onto your locked 15-colour palette without dithering and applies the contour. A JSON recipe lists each source cell, target box and hotspot.

```bash
python3 tools/modding/playable_art/pipeline.py examples/mica-and-talon/production/mica/recipe.json --review /tmp/my-character/review
```

**Lock the scale to your character's body, not to the frame's outer edges.** Measure head and torso height on your approved standing frame against the native standing reference, then reduce every other pose at that exact same scale. Scaling each frame to fit its own bounding box or wingspan was what made TALON's early flight frames shrink into tiny sprites.

Plan for light pixel cleanup after reduction, touching up a pixel or two around eyes, gloves or ground contact (recorded as patches in the recipe). If a pose's silhouette or limbs are wrong, regenerate rather than repainting by hand.

### 5. Run the size check

Compare the opaque pixel area of your reduced animation against the native frames it replaces.

```python
from math import sqrt
from PIL import Image

def area(path):
    return sum(1 for a in Image.open(path).convert("RGBA").getchannel("A").getdata() if a)

ratio = sqrt(sum(map(area, mine)) / sum(map(area, native)))   # lists of 1x PNG paths
```

A well-matched animation sits close to `1.0`. TALON's rejected early batches measured between `0.70` and `0.90`, and the reviewer immediately spotted tiny sprites before anyone even ran the numbers. When a family measures too small or too large, re-reduce it from the original generation at your locked character scale rather than generating from scratch.

### 6. Compare side by side, then check in the game

Place your frame next to the native frame without labels at both 1× and 4×, then verify it inside a real engine capture ([part 9](09-proving-it.md)). Review sheets can hide subtle palette mismatches that jump right out against a real level background.

In a source checkout, you can also run the style audit against MICA and TALON's shipped sheets to see how OpenGGF flags outline breaks, stray lone pixels and uneven shading bands.

```bash
python3 tools/modding/playable_art/style_audit.py examples/mica-and-talon/production/style-audit.json --check
```

**How you know it worked.** The size ratio lands close to `1.0`, `style_audit.py --check` passes cleanly, and in an unlabelled side-by-side comparison your frame reads as the same pose, at the same scale, belonging to the same game.

**If something goes wrong.** If your reduced frame looks muddy or loses its outline, check whether the source image had an anti-aliased coloured background (which bleeds halo pixels into the outline during flood-fill removal) and whether your palette colours all sit on the Mega Drive ladder from part 1.

## Match the style of each surface

Not every screen in the Sonic games uses the same art style. Measure the native art before prompting, checking outline colour, number of shading steps, light direction, dithering and colour budget, then prompt and reduce for that specific surface.

| Surface | What the native art does | How MICA and TALON match it |
| --- | --- | --- |
| Gameplay sprites | Cel shading in two or three steps, dark contour, upper-left lighting | Material-shadow contours, compact upper-left highlights and clean stepped colour clusters |
| Sonic 3 & Knuckles title | Pre-rendered "baked 3D" shading with smooth tonal transitions | MICA's title bank is drawn and reduced in that same baked-3D look |
| Sonic 1 title | Sonic rises and wags a finger across eight body frames (`BODY` 0 to 7) | MICA's eight frames match Sonic's timing so her gesture lands on the same beats |
| Blue Sphere (back view) | Half of the run cycle mirrors the other half horizontally | Dedicated drawings for the mirrored phases so light stays on the upper left |
| Ending photos | Sepia monochrome line art | References rendered directly in the sepia photo palette |

![The Sonic 3 & Knuckles title screen, stock and modded. MICA's portrait matches the native art's soft pre-rendered shading rather than flat cel colours.](images/title-s3k.png)

<details>
<summary>Animation cycles, locking identity while keeping motion</summary>

Generating each frame of a cycle independently causes ears, heads and shading to drift from frame to frame. Early Blue Sphere back-view drawings for MICA and TALON suffered from morphing ears. Native back-view art actually reuses one steady head drawing that bobs while only the legs move. Locking one approved head-and-torso layer at native offsets, drawing limbs per frame and applying the native lean, sway and bob solved it cleanly. The special-stage helpers under `tools/modding/playable_art/` (`locked_stage.py` and `stage_body_motion.py`) automate this, documented in the [pipeline notes](../../../../tools/modding/playable_art/README.md#locked-special-stage-identity-body-motion-and-native-limb-phases).

Whole-cycle contact sheets keep identity consistent, though models sometimes stretch wide strips horizontally. Per-frame runs hold proportions better, though they can jitter. Always scrub through foot alternation and ground-contact phases frame by frame, because a run missing a contact phase never loops smoothly.

</details>

<details>
<summary>Keeping provenance records</summary>

For each frame you adopt, record its prompt, source image hash, reference metadata (label, native size and hotspot) and cleanup notes. MICA stores hers in [`production/mica/native-pose-core.json`](../../../../examples/mica-and-talon/production/mica/native-pose-core.json) and TALON stores his in [`production/talon/provenance.json`](../../../../examples/mica-and-talon/production/talon/provenance.json). That keeps raw generations out of the normal build while letting any reviewer trace every shipped pixel back to its prompt.

</details>

<details>
<summary>What never belongs in a mod repository</summary>

Never commit decoded ROM frames, native reference crops, or repainted/recoloured native sprites. Every shipped frame must be an original drawing. OpenGGF reads stock game art from the player's own ROM at runtime, and shipping Sega pixels in a mod violates that boundary.

</details>

Next up is **[Part 4, the full sheet](04-full-sheet.md)**, where your four starter animations grow into a full gameplay sheet with slopes and object poses.
