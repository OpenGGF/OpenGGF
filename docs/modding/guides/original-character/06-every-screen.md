# Part 6: every screen

*[MICA and TALON tutorial](README.md), part 6 of 9. Checkpoint: the finished example's
[`MicaPresentation`](../../../../examples/mica-and-talon/src/main/java/micaandtalon/MicaPresentation.java)
and the folders it reads.*

| You build | You learn | Checkpoint |
| --- | --- | --- |
| MICA on the HUD, lives, signposts, results, titles, special stages, continue and data select | `CharacterPresentation`, frame tables, title mascots, title music in OpenSMPS-Deck, oriented stage drawings and the native rendering rules | the finished example |

Gameplay is one surface of many. A first playable still shows Sonic's face on the
lives counter and the signpost, and Sonic on the title screen. Each of those is a slot
in `CharacterPresentation`. Fill a slot and the game draws your art there; leave it
empty and the game draws its own.

![The Sonic 2 lives counter, stock and modded: Sonic's face and SONIC, then MICA's face and MICA, in the game's own HUD letters.](images/hud-lives-s2.png)

## The one rule: the game keeps control

Your art replaces pixels, never behaviour. On every surface the game keeps:

- **Which frame is shown, and when**: its selectors, mapping order and animation clocks.
- **Where it is drawn**: native origins and facing. Your hotspots must match the native frames'.
- **What covers what**: sprite priority, plane occlusion and the order of the sprite list.
- **Colour changes**: shadows, palette fades and flashes, applied to your colours too.
- **Everything else on screen**: text, scenery and other characters keep their own palettes.

Each character's art is drawn with its own private palette row, so MICA's jade never
recolours a Sonic 2 signpost's frame or Tails beside her. Work within these rules and
every fade, flash and transition just works.

## Steps

### 1. One presentation, composed

`MicaPresentation.load` builds the whole presentation from the art folders at
registration, then adds the optional surfaces:

```java
// MicaPresentation.java
return new CharacterPresentation("MICA", "MICA", art, glyphs, stages, endings(assets))
        .withReelFaces(ReelPresentation.load(assets, "mica"))
        .withCompetitionPortraits(CompetitionMenuPresentation.load(assets, "mica"))
        .withTitleMascots(TitlePresentation.load(assets, "mica"));
```

The definition passes it through its presentation supplier. Every image is an indexed
PNG read with `PresentationImages.read(assets, path)`, bounded to 256×256 pixels.

### 2. Names and letters

The first two arguments are the display name and the short HUD name (up to five
letters). HUDs and results screens spell them with each game's own font. Where the
font lacks a letter, supply it:

```java
var letters = Map.of('M', image(assets, "s1-name-M"), 'A', image(assets, "s1-name-A"));
var glyphs = Map.of(new Font(Host.S1, Style.HUD), letters);
```

Sonic 1's small HUD font has no M or A, so MICA ships just those two. The game's own
letters always win where they exist. A name that does not fit the HUD's 32×16 cell
keeps the native name. TALON is `TALON` in Sonic 2 and `TALO` in the narrower Sonic 3
& Knuckles cell, chosen per game with `PresentationSupplier.load(code, host)`.

![The Sonic 2 results screen, stock and modded: SONIC GOT THROUGH ACT and MICA GOT THROUGH ACT, in the same results lettering.](images/results-s2.png)

### 3. Lives, monitors and signposts

The `Art` record holds each game's life icon, 1-up monitor face, signpost faces and
spin poses:

```java
return new Art(
        image(assets, prefix + "-hud"),       // 16×16 life icon
        image(assets, prefix + "-monitor"),   // 16×16 1-up face
        face.face(), face.face(),             // signpost and end-sign faces
        sign,                                 // face, alternate and spin poses
        screens);                             // continue, portrait and snowboard banks
```

Each sign pose has a *backing*: the panel behind the face, drawn in the native sign's
own palette line. The pole stays native.

![The Sonic 2 signpost after it lands, stock and modded: Sonic's face, then MICA's, on the same blue-framed panel and pole.](images/signpost-s2.png)

### 4. Frame tables for the bigger banks

Special stages, continue screens and titles have many frames. Their bindings live in
plain-text tables beside the images, not in Java. One row per frame:

```text
# bank selector image hotspotX hotspotY
S2_HALF_PIPE 4 s2-halfpipe-04.png 28 28
```

The bank is a native surface, the selector is the native frame number, and the hotspot
is that frame's origin. The shared `FrameTable` helper reads every table; the example
README explains [the format](../../../../examples/mica-and-talon/README.md#editing-frame-tables).
To change an image, edit its row and rebuild.

### 5. Title mascots

Each game's title screen has a mascot built from native parts. `TitlePresentation`
maps them, per game, to your drawings:

| Game | Parts |
| --- | --- |
| Sonic 1 | `BODY` 0–7: the rise and the finger wag |
| Sonic 2 | Leader `BODY` 5/6/7/18 and `HAND` 9; sidekick `BODY` 0–4 and `HAND` 19 |
| Sonic 3 & Knuckles | Plane halves 1–13, `FINGER` 0/1/4 and `WINK` 2/3 |

![The Sonic 1 title, stock and modded: Sonic, then MICA, raising a finger out of the winged emblem.](images/title-s1.png)

![The Sonic 2 title, stock and modded: Tails and Sonic; then TALON, looking at the camera, and MICA giving a thumbs-up.](images/title-s2.png)

Sonic 3 & Knuckles draws Sonic into the background plane, not as sprites. MICA's art
there comes with *plane masks*: one byte per screen pixel saying which native pixels
belong to the mascot and are removed. The masks must never touch the logo or the ring,
and inside the ring's aperture the removed pixels are filled with black rather than
showing the sky. The reference's
[native title mascots](../../characters.md#native-title-mascots) section is the full
contract.

#### How we made the music in OpenSMPS-Deck

We wanted MICA and TALON to have their own tune and still sound like
each game. We started with the Suno chiptune remix of Raiscan’s
*Run Into the Sunshine*. The clearest synth melody was on the track
labelled *Vocals*. We listened to it on its own, then checked the timing
and pitch bends against the synth track and the full mix. For the last
refrain we went back to the sung original and gave the vocal line to a synth.

We transcribed the notes and pitch changes phrase by phrase. A script
turned them into named clips in the [Timeline Studio score](../../../../examples/mica-and-talon/tools/music/run-into-the-sunshine.smps.json).
We used [OpenSMPS-Deck](https://github.com/raiscan/open-smps-deck) to
compile the score into SMPS sequences, listen to individual parts and
compare the whole arrangement with the recording. OpenGGF plays the
sequences through its Mega Drive sound chip emulators.

**Listen to the hook.** Find `Hook B / Lead` at about **0:29** in the
full score. We had five FM synth channels, three PSG channels for tones
and noise, and one DAC channel for samples.

| Deck lanes | What to listen for |
| --- | --- |
| FM1 and FM2 | The bright Sky Sanctuary lead over the Azure Lake bass |
| FM3 and FM4 | The keyboard chords, split left and right |
| FM5 | A reply in the gaps or a quieter copy of the lead |
| PSG1, PSG2 and PSG3 | A pulse, a chime and the hi-hats |
| DAC | The drum hits. A kick and snare that land together share one sample. |

Listen for the slide from C to D♭ at **0:34**. In `Hook B / Lead` it
starts at tick 336. We split the slide into short notes and used
`DETUNE` to adjust the pitch at each step. `HOLD` joins the notes so
you hear the synth strike just once. That slide became the opening
of the melody in Sonic 1 and 2.

<details>
<summary>Hear the lead with and without its echo in Deck</summary>

In the next phrase, `Stabs / Lead`, FM1 holds a high A♭ at **0:45**.
We put the same note on FM5 at a lower volume, 12 ticks later. At 60
ticks per second that’s a fifth of a second.

From the checkout or creator kit root, set `DECK_JAR` to the
[Deck headless JAR](https://github.com/raiscan/open-smps-deck/blob/master/headless/README.md)
and `S3K_ROM` to your Sonic 3 & Knuckles ROM. Choose fresh output names.

```sh
score=examples/mica-and-talon/tools/music/run-into-the-sunshine.smps.json
java -jar "$DECK_JAR" render-project "$score" lead.wav \
  --rom "$S3K_ROM" --start 44 --end 46 --solo FM1
java -jar "$DECK_JAR" render-project "$score" lead-and-echo.wav \
  --rom "$S3K_ROM" --start 44 --end 46 --solo FM1,FM5
```

Play `lead.wav` first. One second in, the high note holds steady. In
`lead-and-echo.wav` you can hear a quieter second attack over that note.

</details>

**Fit the tune to the mascot.** Compare the ends of the two hooks in the
full song. At **0:39** the lead slides down from a high A♭. At **1:49**
it holds that note. We used the held ending for all four titles and
worked backwards so the note could ring out before the demo. Each
arrangement uses its game’s title instruments.

| Title | How the melody comes in |
| --- | --- |
| [Sonic 1](../../../../examples/mica-and-talon/tools/music/sunshine-s1.smps.json) and [Sonic 2](../../../../examples/mica-and-talon/tools/music/sunshine-s2.smps.json) | Take the second half of the hook. Let the bass and chords establish the beat, then start the slide on the second snare hit of the fill. |
| [Sonic 3](../../../../examples/mica-and-talon/tools/music/sunshine-s3.smps.json) | Play the drum roll as the mascot rolls in. Start one beat before `Hook B / Lead`, on the last E♭ of `Hook A / Lead`. |
| [Sonic 3 & Knuckles](../../../../examples/mica-and-talon/tools/music/sunshine-s3k.smps.json) | Let the synth rise over the choir and hold that same E♭ at a steady volume through the drum hit. That’s the first note. Bring the usual lead in on the second. |

**Put the scores in the mod.** Export a **Portable SMPS package** from
Deck with the editable source included. The full song carries its original
percussion and PSG envelopes. The player’s ROM supplies the stock sounds.
The [example’s export instructions](../../../../examples/mica-and-talon/README.md#edit-and-export-the-music)
explain how to keep the score, compiled bank and manifest together.

In [the mod’s audio manifest](../../../../examples/mica-and-talon/src/main/resources/audio/audio-manifest.yaml),
`titleFor: [mica, talon]` selects the short versions. Sonic 3 and Sonic 3 &
Knuckles share a driver. On a locked-on cartridge, `forRom: S3` tells
OpenGGF to use the attached Sonic 3 cartridge’s instruments for the drum
roll version. `forRom: S3K` selects the version with the rising synth.

Try both **Soundtrack** choices in **Game Setup**. Save and relaunch
after each change. With either character leading, **Sound Test 25** in
Level Select plays the full song through [`soundTestFor`](../../formats/audio-manifest.md#version-2-native-music).

### 6. Special stages

Blue Sphere, the Sonic 2 half-pipe and the slot machine use their own player drawings,
keyed by the native frame numbers in `StageSpriteSet`. The stage keeps the movement,
the jump, the shadow and the flips.

![Blue Sphere, stock and modded: Sonic's back and MICA's jade-armoured back, running on the checkerboard globe with the native shadow beneath.](images/blue-sphere.png)

The flips are the trap. Blue Sphere draws half of its run cycle as the other half,
mirrored; the half-pipe also flips vertically. A lit, asymmetric character drawn once
would have its highlight and tail jump sides every half-cycle. `OrientedStageArt` gives
those phases their own drawings, already facing the final direction:

```java
// OrientedStageArt.java
set = set.withOrientationFrames(bank[1].contains("h"), bank[1].contains("v"), drawings);
```

In the table, `S2_HALF_PIPE/n` rows are normal frames and `/h`, `/v` and `/hv` rows are
the flipped variants. The engine uses a variant only when the native flags match, and
then suppresses that flip.

### 7. Continue, data select and snowboard

`MicaScreenFrames` reads three more banks into `Art.screenFrames`: the continue
screen's player and icon, the Sonic 3 & Knuckles data-select portrait (frame 5), and
the Ice Cap snowboard rider (frames 0–12). Each bank carries its own sixteen colours,
so the continue screen's text and Tails keep theirs.

**It worked if** each screen in [part 9's capture list](09-proving-it.md#3-capture-every-surface)
shows MICA where it showed Sonic, at the same place and timing, and nothing else on
screen changes colour.

<details>
<summary>Which surfaces read which slots</summary>

| Surface | Slot | Games |
| --- | --- | --- |
| HUD name and life icon | `hudName`, `Art.hudLifeIcon`, supplementary glyphs | all three |
| 1-up monitor | `Art.oneUpFace` | all three |
| Act and special-stage results | display or HUD name, in the results font | all three |
| Signposts | `Art.signpostFace`, `endSignFace`, `sign` poses | all three |
| Special-stage players | `stages`: `S2_HALF_PIPE`, `S3K_BLUE_SPHERE`, `S3K_SLOT_MACHINE` | S2, S3K (S1 reuses the roll) |
| Continue | `continue/player`, `continue/icon`, `continue/floor`, `continue/team-idle` | all three |
| Data select | `portrait` frame 5; saved-slot life icons | S3K |
| Snowboard | `snowboard` frames 0–12 | S3K |
| Titles | `withTitleMascots` | all three |

The full contract is the reference's [presentation contract](../../characters.md#presentation-contract).

</details>

<details>
<summary>Sidekick-owned surfaces</summary>

Some surfaces belong to the sidekick, not the leader. In Sonic 2 and 3, the Tails-body
banks on Blue Sphere, the half-pipe and the continue screen are drawn from the first
selected follower, or from a Tails-like solo leader. Supplying a Tails body bank also
removes the native separate tail sprite, so draw any tail or wings into the body
frames. TALON's banks rely on this.

</details>

<details>
<summary>Packaging presentation art</summary>

Presentation images are not part of the `.ggfp` sheet. The example's
[`build.py`](../../../../examples/mica-and-talon/build.py) copies each surface folder's
PNGs, masks and tables into the jar, and the loaders read the same paths. A PNG added to
the source tree but not to that inventory is not packaged. Keep the two in step.

</details>

**Next: [part 7, powered forms](07-powered-forms.md).**
