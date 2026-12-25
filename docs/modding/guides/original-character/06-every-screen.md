# Part 6, every screen

*[MICA and TALON tutorial](README.md), part 6 of 9. Checkpoint is the finished example's [`MicaPresentation`](../../../../examples/mica-and-talon/src/main/java/micaandtalon/MicaPresentation.java) and the art folders it loads.*

| You build | You learn | Checkpoint |
| --- | --- | --- |
| MICA on the HUD, lives, signposts, results, titles, special stages, continue and data select | `CharacterPresentation`, frame tables, title mascots, title music in OpenSMPS-Deck, oriented stage drawings and native rendering rules | `examples/mica-and-talon` |

Playable gameplay is only one surface out of many. In part 2, MICA already ran through Emerald Hill, while Sonic's face still sat on the lives icon, the signpost and the title screen. Every one of those screens is an optional slot on `CharacterPresentation`. Fill a slot and the game draws your art there. Leave it empty and the game safely draws its own art, so you can build out one screen at a time instead of tackling everything at once.

![The Sonic 2 lives counter shown stock and modded. On the left, Sonic's face and SONIC. On the right, MICA's face and MICA in the game's own HUD letters.](images/hud-lives-s2.png)

## The one rule, the game keeps control

Presentation art replaces pixels, never game logic. Across every surface, OpenGGF keeps control of five things.

- **Which frame shows and when**, keeping native selectors, mapping order and animation clocks intact.
- **Where it draws**, using native origins and facing (so your hotspots must match the native frames).
- **Layer order**, keeping native sprite priority, background occlusion and sprite draw order.
- **Colour effects**, applying native shadows, fades and flashes to your palette automatically.
- **Everything else on screen**, leaving text, scenery and other characters in their own palettes.

Each character renders with a private palette row, so MICA's jade never tints a Sonic 2 signpost's blue border or turns Tails green beside her. Work inside those rules and every fade, flash and transition behaves naturally.

## Steps

### 1. Compose one presentation

`MicaPresentation.load` assembles the full presentation from the mod's art folders during registration, then chains on the optional surfaces.

```java
// MicaPresentation.java
return new CharacterPresentation("MICA", "MICA", art, glyphs, stages, endings(assets))
        .withReelFaces(ReelPresentation.load(assets, "mica"))
        .withCompetitionPortraits(CompetitionMenuPresentation.load(assets, "mica"))
        .withTitleMascots(TitlePresentation.load(assets, "mica"));
```

`MicaCharacter.definition(...)` supplies that prepared object to the engine. Every image is an indexed PNG loaded through `PresentationImages.read(assets, path)` and bounded to 256×256 pixels.

### 2. Names and letters

The first two constructor arguments are your character's display name and short HUD name (up to five letters). Lives counters and act-clear screens spell those names using each game's own bitmap font. Whenever a host font lacks a letter your name needs, supply just the missing glyphs.

```java
var letters = Map.of('M', image(assets, "s1-name-M"), 'A', image(assets, "s1-name-A"));
var glyphs = Map.of(new Font(Host.S1, Style.HUD), letters);
```

Sonic 1's small HUD font lacks `M` and `A`, so MICA ships just those two letters. Stock letters always take priority where they exist, and a name too wide for the HUD's 32×16 cell falls back to the native name. TALON uses his full five-letter name `TALON` in all three games, because S3K packs five native letters into the 32-pixel cell by trimming empty edge columns. If your own character needs a different short name in one game, `PresentationSupplier.load(code, host)` lets you choose it per host.

![The Sonic 2 results screen shown stock and modded, reading SONIC GOT THROUGH ACT on the left and MICA GOT THROUGH ACT on the right in the same results lettering.](images/results-s2.png)

### 3. Lives, monitors and signposts

The `Art` record bundles each game's lives icon, 1-up monitor face, signpost portraits and spinning sign poses.

```java
return new Art(
        image(assets, prefix + "-hud"),       // 16x16 life icon
        image(assets, prefix + "-monitor"),   // 16x16 1-up face
        face.face(), face.face(),             // signpost and end-sign faces
        sign,                                 // face, alternate and spin poses
        screens);                             // continue, portrait and snowboard banks
```

Every signpost pose pairs your character portrait with a **backing**, the metal plate drawn in the native signpost's palette line while the pole remains stock.

![The Sonic 2 signpost after landing, shown stock and modded. Sonic's face on the left and MICA's face on the right sit on the same blue-framed panel and pole.](images/signpost-s2.png)

### 4. Frame tables for larger banks

Special stages, continue screens and titles contain dozens of frames. Rather than hard-coding every filename in Java, the example stores bindings in plain-text tables beside the PNGs, one row per frame.

```text
# bank selector image hotspotX hotspotY
S2_HALF_PIPE 4 s2-halfpipe-04.png 28 28
```

`bank` names the native surface, `selector` is the native frame index, and `hotspotX`/`hotspotY` give that frame's origin. The shared `FrameTable` helper parses every table (see [editing frame tables](../../../../examples/mica-and-talon/README.md#editing-frame-tables)). Swapping an image means editing one line and rebuilding.

### 5. Title mascots

Each game's title screen animates its mascot from native parts, which `TitlePresentation` maps per game to your drawings.

| Game | Native parts |
| --- | --- |
| Sonic 1 | `BODY` 0 to 7 (the rise and finger wag) |
| Sonic 2 | Leader `BODY` 5, 6, 7, 18 and `HAND` 9, plus sidekick `BODY` 0 to 4 and `HAND` 19 |
| Sonic 3 & Knuckles | Plane halves 1 to 13, `FINGER` 0, 1, 4 and `WINK` 2, 3 |

![The Sonic 1 title screen shown stock and modded, with Sonic on the left and MICA on the right raising a finger out of the winged emblem.](images/title-s1.png)

![The Sonic 2 title screen shown stock and modded. On the left sit Tails and Sonic, and on the right sit TALON looking towards the camera beside MICA giving a thumbs-up.](images/title-s2.png)

Sonic 3 & Knuckles draws Sonic directly into the background plane instead of as sprites. MICA's S3K title art therefore ships **plane masks**, one byte per screen pixel marking which native mascot pixels to erase without ever touching the logo or gold ring. Inside the ring's opening, cleared pixels fill with black rather than leaking the sky behind. Read [native title mascots](../../characters.md#native-title-mascots) for the exact mask contract.

#### How we made the music in OpenSMPS-Deck

We wanted MICA and TALON to have their own tune and still sound like each game. We started with the Suno chiptune remix of Raiscan's *Run Into the Sunshine*. The clearest synth melody was on the track labelled *Vocals*. We listened to it on its own, then checked the timing and pitch bends against the synth track and the full mix. For the last refrain we went back to the sung original and gave the vocal line to a synth.

We transcribed the notes and pitch changes phrase by phrase. A script turned them into named clips in the [Timeline Studio score](../../../../examples/mica-and-talon/tools/music/run-into-the-sunshine.smps.json). We used [OpenSMPS-Deck](https://github.com/raiscan/open-smps-deck) to compile the score into SMPS sequences, listen to individual parts and compare the whole arrangement with the recording. OpenGGF plays the sequences through its Mega Drive sound chip emulators.

**Listen to the hook.** Find `Hook B / Lead` at about **0:29** in the full score. We had five FM synth channels, three PSG channels for tones and noise, and one DAC channel for samples.

| Deck lanes | What to listen for |
| --- | --- |
| FM1 and FM2 | The bright Sky Sanctuary lead over the Azure Lake bass |
| FM3 and FM4 | The keyboard chords, split left and right |
| FM5 | A reply in the gaps or a quieter copy of the lead |
| PSG1, PSG2 and PSG3 | A pulse, a chime and the hi-hats |
| DAC | The drum hits. A kick and snare that land together share one sample. |

Listen for the slide from C to D♭ at **0:34**. In `Hook B / Lead` it starts at tick 336. We split the slide into short notes and used `DETUNE` to adjust the pitch at each step. `HOLD` joins the notes so you hear the synth strike just once. That slide became the opening of the melody in Sonic 1 and 2.

<details>
<summary>Hear the lead with and without its echo in Deck</summary>

In the next phrase, `Stabs / Lead`, FM1 holds a high A♭ at **0:45**. We put the same note on FM5 at a lower volume, 12 ticks later. At 60 ticks per second that's a fifth of a second.

From the checkout or creator kit root, set `DECK_JAR` to the [Deck headless JAR](https://github.com/raiscan/open-smps-deck/blob/master/headless/README.md) and `S3K_ROM` to your Sonic 3 & Knuckles ROM. Choose fresh output names.

```sh
score=examples/mica-and-talon/tools/music/run-into-the-sunshine.smps.json
java -jar "$DECK_JAR" render-project "$score" lead.wav \
  --rom "$S3K_ROM" --start 44 --end 46 --solo FM1
java -jar "$DECK_JAR" render-project "$score" lead-and-echo.wav \
  --rom "$S3K_ROM" --start 44 --end 46 --solo FM1,FM5
```

Play `lead.wav` first. One second in, the high note holds steady. In `lead-and-echo.wav` you can hear a quieter second attack over that note.

</details>

**Fit the tune to the mascot.** Compare the ends of the two hooks in the full song. At **0:39** the lead slides down from a high A♭. At **1:49** it holds that note. We used the held ending for all four titles and worked backwards so the note could ring out before the demo. Each arrangement uses its game's title instruments.

| Title | How the melody comes in |
| --- | --- |
| [Sonic 1](../../../../examples/mica-and-talon/tools/music/sunshine-s1.smps.json) and [Sonic 2](../../../../examples/mica-and-talon/tools/music/sunshine-s2.smps.json) | Take the second half of the hook. Let the bass and chords establish the beat, then start the slide on the second snare hit of the fill. |
| [Sonic 3](../../../../examples/mica-and-talon/tools/music/sunshine-s3.smps.json) | Play the drum roll as the mascot rolls in. Start one beat before `Hook B / Lead`, on the last E♭ of `Hook A / Lead`. |
| [Sonic 3 & Knuckles](../../../../examples/mica-and-talon/tools/music/sunshine-s3k.smps.json) | Let the synth rise over the choir and hold that same E♭ at a steady volume through the drum hit. That's the first note. Bring the usual lead in on the second. |

**Put the scores in the mod.** Export a **Portable SMPS package** from Deck with the editable source included. The full song carries its original percussion and PSG envelopes, while the player's ROM supplies the stock sounds. The [example's export instructions](../../../../examples/mica-and-talon/README.md#edit-and-export-the-music) explain how to keep the score, compiled bank and manifest together.

In [the mod's audio manifest](../../../../examples/mica-and-talon/src/main/resources/audio/audio-manifest.yaml), `titleFor` lists `[mica, talon]` to select the short title arrangements. Sonic 3 and Sonic 3 & Knuckles share a sound driver. On a locked-on cartridge, `forRom` set to `S3` tells OpenGGF to use the attached Sonic 3 cartridge's instruments for the drum-roll version, while `S3K` selects the version with the rising synth.

Try both **Soundtrack** choices in **Game Setup**, saving and relaunching after each change. With either character leading, **Sound Test 25** in Level Select plays the full song through [`soundTestFor`](../../formats/audio-manifest.md#version-2-native-music).

### 6. Special stages

Blue Sphere, Sonic 2's half-pipe and the S3K slot machine each use dedicated player sprite sets keyed by native frame numbers on `StageSpriteSet`, while the game keeps movement, jumping, shadows and flips.

![Blue Sphere shown stock and modded. Sonic's back on the left and MICA's jade-armoured back on the right run across the checkerboard globe with the native shadow beneath.](images/blue-sphere.png)

Watch out for native sprite flips. Blue Sphere mirrors half of its run cycle horizontally, and Sonic 2's half-pipe flips vertically too. If you only draw one side of an asymmetric or upper-left-lit character, the lighting and tail snap back and forth every half-cycle. `OrientedStageArt` solves this by giving the flipped phases dedicated drawings already facing their final direction.

```java
// OrientedStageArt.java
set = set.withOrientationFrames(bank[1].contains("h"), bank[1].contains("v"), drawings);
```

In `special-stage/frames.txt`, `/n` rows hold normal frames while `/h`, `/v` and `/hv` rows hold pre-flipped drawings. OpenGGF picks the oriented variant whenever the native flip flags match, and suppresses the automatic hardware flip.

### 7. Continue, data select and snowboard

`MicaScreenFrames` loads three extra banks into `Art.screenFrames` for the continue screen (player and icon), the Sonic 3 & Knuckles data-select portrait (frame 5) and the Ice Cap snowboard rider (frames 0 to 12). Each bank brings its own 16 colours so text and Tails keep their stock palettes.

**How you know it worked.** Open each game with MICA selected as your default leader (or capture them following [part 9's surface checklist](09-proving-it.md#3-capture-every-surface)). MICA appears where Sonic stood, on the same timing and position, and nothing else on screen shifts colour.

**If something goes wrong.** If a surface still shows Sonic instead of your art, check two things first. Confirm the PNG path matches what your frame table names, and (in a source checkout) confirm your build script copied that folder into the packaged jar (see the packaging note below).

<details>
<summary>Which screens read which presentation slots</summary>

| Surface | Slot | Games |
| --- | --- | --- |
| HUD name and life icon | `hudName`, `Art.hudLifeIcon` and supplementary glyphs | S1, S2, S3K |
| 1-up monitor | `Art.oneUpFace` | S1, S2, S3K |
| Act and special-stage results | Display or HUD name in the results font | S1, S2, S3K |
| Signposts | `Art.signpostFace`, `endSignFace` and `sign` poses | S1, S2, S3K |
| Special-stage players | `stages` (`S2_HALF_PIPE`, `S3K_BLUE_SPHERE`, `S3K_SLOT_MACHINE`) | S2, S3K (S1 reuses `ROLL`) |
| Continue | `continue/player`, `continue/icon`, `continue/floor`, `continue/team-idle` | S1, S2, S3K |
| Data select | `portrait` frame 5 and saved-slot life icons | S3K |
| Snowboard | `snowboard` frames 0 to 12 | S3K |
| Title mascots | `withTitleMascots` | S1, S2, S3K |

See the [presentation contract](../../characters.md#presentation-contract) for the complete specification.

</details>

<details>
<summary>Sidekick-owned surfaces</summary>

A few screens belong to the sidekick rather than the leader. In Sonic 2 and Sonic 3 & Knuckles, the Tails-body banks in Blue Sphere, the half-pipe and the continue screen come from your first selected follower (or a Tails-archetype solo leader). Supplying a Tails body bank also hides the stock spinning tail sprite, so draw wings or tails directly into the body frames, as TALON does.

</details>

<details>
<summary>Packaging presentation art</summary>

Presentation PNGs live outside the `.ggfp` sheet. In a source checkout, [`examples/mica-and-talon/build.py`](../../../../examples/mica-and-talon/build.py) copies every declared surface folder's PNGs, masks and frame tables into the jar, and the loaders read those exact paths. If you drop a new PNG into an art folder without adding it to the build inventory, it will not enter the jar. In an unpacked creator kit, `examples/mica-and-talon` already places these assets under `src/main/resources/art/`, so `tools/build_project.py` copies them automatically.

</details>

Next up is **[Part 7, powered forms](07-powered-forms.md)**, where MICA's plates open into gold Gilded form and TALON ignites into Solar.
