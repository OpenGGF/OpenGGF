# MICA and TALON, an original character in nine parts

This course teaches you how to put an original character into Sonic 1, Sonic 2 and Sonic 3 & Knuckles. Your character runs on the games' own physics, is drawn to match each game's style, and can appear on every screen the games show. Everything follows the official example, [`examples/mica-and-talon`](../../../../examples/mica-and-talon/README.md).

- **MICA** is a jade pangolin who stands in for Sonic. She has a homing attack and a gold Gilded form.
- **TALON** is a slate falcon who stands in for Tails. He can fly, carry MICA, divebomb and turn Solar.

![The Sonic 3 & Knuckles title screen shown twice. On the left, stock Sonic points out of the gold ring. On the right, modded MICA the jade pangolin points out of it in the same baked-3D style.](images/title-s3k.png)

If you have never built an OpenGGF mod before, finish [Make your first game](../../getting-started.md) first. That guide walks you through a no-ROM standalone starter from an unpacked creator kit so the build commands already feel familiar.

Every pixel in `examples/mica-and-talon` is original art. A character mod never ships pixels taken from a ROM.

## Before you start

You need the following tools.

- **Java 25 (a JDK) and Python 3** (with Pillow installed if you want to assemble or check sprite sheets from source).
- **Your own ROMs** for each game you want to playtest (Sonic 1, Sonic 2 or Sonic 3 & Knuckles). Designing, drawing, reducing and assembling art need no ROM at all.
- **An unpacked creator kit or an OpenGGF source checkout**, depending on how far you want to go.
- **Optional for part 3.** An image model that accepts reference images (the example used GPT Image). You can also draw every frame by hand in a pixel editor using the exact same sizing and palette rules.
- **Optional for the music section in part 6.** [OpenSMPS-Deck](https://github.com/raiscan/open-smps-deck) and your Sonic 3 & Knuckles ROM. The example mod already ships with its finished music, so you can skip the Deck exercise and come back to it later.

### Creator kit vs source checkout

An unpacked **creator kit** exports the finished `examples/mica-and-talon` project with its `.ggfp` sprite sheets and screen art already baked under `src/main/resources/`, plus `run-into-the-sunshine.smps.zip` for OpenSMPS-Deck. From the kit root, you can build, test and play the finished mod right away, or generate a clean blank character starter of your own.

Run these two commands from the kit folder. When OpenGGF opens, set up your own
Sonic 2 ROM if prompted, choose **Sonic 2** and look for MICA in character selection.

```sh
python3 tools/build_project.py examples/mica-and-talon
sh ./ggfmod run examples/mica-and-talon/target/classes
```

In Windows PowerShell, use

```powershell
py -3 tools/build_project.py examples/mica-and-talon
.\ggfmod.ps1 run examples/mica-and-talon/target/classes
```

To start drawing your own character, [make a separate project](../../quickstarts/character.md) and leave this one as a reference.

An **OpenGGF source checkout** (built once following [Build from source](../../../guide/playing/getting-started.md#option-b-build-from-source), with Maven) adds the minimal **part 2 checkpoint** (`examples/mica-and-talon/tutorial/part-2-first-playable`), the raw frame folders under `examples/mica-and-talon/art/`, the Python art pipeline under `tools/modding/playable_art/`, and `examples/mica-and-talon/build.py`. Run all source-checkout commands from the repository root.

```bash
# Part 2's minimal playable checkpoint (source checkout)
python3 examples/build_example.py mica-and-talon/tutorial/part-2-first-playable --run

# The finished example rebuilt from raw art (source checkout)
python3 examples/mica-and-talon/build.py --run
```

If your ROMs are not yet listed in `config.yaml`, pass `--s2 /absolute/path/to/your/sonic2.gen` to `examples/build_example.py`.

## How to follow and resume

Nine parts look big, so break the course into three stopping points. You get a working character long before part 9.

- **Milestone 1, first playable (parts 1 and 2).** Sketch a one-page design, then run `tutorial/part-2-first-playable` to see MICA walking, running and rolling in Emerald Hill with only two Java classes and 26 frames. If you are impatient to see something move on screen first, jump straight to [Part 2's Try it first](02-first-playable.md#try-it-first) and come back to part 1 when you design your own character.
- **Milestone 2, full gameplay character (parts 3 to 5).** Draw frames in the game's style, grow the sheet to cover slopes and rarer poses, and wire up custom moves and a partner.
- **Milestone 3, every screen and polish (parts 6 to 9).** Replace HUDs, signposts, titles, special stages, powered forms, Competition, slot reels and endings, then verify your work with lockstep captures and tests. Every screen slot in parts 6 to 8 is optional, because anything you leave out safely falls back to the game's own art.

From part 3 onwards, the finished `examples/mica-and-talon` mod is the working reference. Once you have a basic playable sheet working from part 2, you can jump straight to whichever chapter covers the feature you want to add next.

## The nine parts

| Part | What you build | What you learn | Checkpoint |
| --- | --- | --- | --- |
| [1. The design contract](01-design-contract.md) | A one-page plan for your character | Archetypes, palette limits, and what the engine keeps vs what you draw | None (planning page) |
| [2. A first playable](02-first-playable.md) | MICA running and rolling in Sonic 2 | Registration, `CharacterDefinition`, physics and a minimal 4-animation sheet | [`tutorial/part-2-first-playable`](../../../../examples/mica-and-talon/tutorial/part-2-first-playable) (checkout) |
| [3. Drawing in the game's style](03-drawing-in-style.md) | One frame, from native pose reference to indexed sprite | The native-pose method, the size check and style rules per screen | `examples/mica-and-talon` |
| [4. The full sheet](04-full-sheet.md) | Every gameplay animation, including slopes | Canonical animations, scripts, shared families, `assemble.py` and fallbacks | `examples/mica-and-talon` |
| [5. Moves and the duo](05-moves-and-duo.md) | MICA's homing attack, TALON's flight, carry and divebomb | `onAbilityActivate`, `HomingAttack`, Tails archetype and default sidekicks | `examples/mica-and-talon` |
| [6. Every screen](06-every-screen.md) | HUD, signposts, results, titles, special stages and title music | `CharacterPresentation`, frame tables, native rules and OpenSMPS-Deck | `examples/mica-and-talon` |
| [7. Powered forms](07-powered-forms.md) | Gilded MICA and Solar TALON | `SuperFormProfile`, palette cycles, powered sheets and particle effects | `examples/mica-and-talon` |
| [8. Competition, reels and endings](08-competition-reels-endings.md) | The remaining optional screens | Miniatures, slot symbols, ending actors and seat ownership | `examples/mica-and-talon` |
| [9. Proving it](09-proving-it.md) | Visual and automated evidence that everything works | Stock-vs-mod lockstep captures, Python/kit tests and filming | `examples/mica-and-talon` |

## Where everything lives

Each place the game draws your character (gameplay, HUD, title screen, special stage, ending) is called a **surface**. Each surface pairs one Java class with one art folder under `art/mica/` or `art/talon/`.

```mermaid
flowchart LR
    subgraph Surfaces
        G[Gameplay sprite]
        H[HUD, lives, signs, results]
        T[Title mascots]
        S[Blue Sphere, half-pipe, slots]
        C[Continue, data select, snowboard]
        E[Endings]
        P[Gilded and Solar]
        M[Competition]
        R[Slot reels]
    end
    subgraph Classes
        MC[MicaCharacter / TalonCharacter]
        MP[MicaPresentation / TalonPresentation]
        TP[TitlePresentation]
        OS[OrientedStageArt]
        SF[MicaScreenFrames / TalonScreenFrames]
        EN[MicaEndings / TalonEndings]
        PF[MicaGilded / TalonSolar]
        CP[CompetitionPresentation]
        RP[ReelPresentation]
    end
    subgraph Folders["art/mica/ and art/talon/"]
        A1[sheet/]
        A2[hud-and-screens/, stage-poses/]
        A3[titles/]
        A4[special-stage/]
        A5[continue/, portrait/, snowboard/]
        A6[endings/]
        A7[powered/]
        A8[competition/, competition-menu/]
        A9[reels/]
    end
    G --> MC --> A1
    H --> MP --> A2
    T --> TP --> A3
    S --> OS --> A4
    C --> SF --> A5
    E --> EN --> A6
    P --> PF --> A7
    M --> CP --> A8
    R --> RP --> A9
```

The example's [class map](../../../../examples/mica-and-talon/README.md#class-map) lists every Java class, and each character's art README ([MICA](../../../../examples/mica-and-talon/art/mica/README.md) and [TALON](../../../../examples/mica-and-talon/art/talon/README.md)) lists every art folder.

## How the build turns art into a mod jar

Your playable animations are packed into a single binary container called a **`.ggfp` file**, while the other surfaces stay as indexed PNGs read by your presentation classes at startup. Parts 2 to 4 walk through these four build steps in order.

```mermaid
flowchart TD
    A["art/mica/sheet/<br/>frames.yaml, palette.yaml, PNG frames"] -->|assemble.py| B["atlas PNG + sheet YAML<br/>(under target/)"]
    B -->|ggfmod convert art --playable| C[art/mica.ggfp]
    D["Surface folders<br/>titles/, reels/, endings/ ..."] -->|copied as they are| E[Compiled classes]
    F[src/main/java] -->|javac| E
    C --> E
    E -->|ggfmod package runs the validator| G[Mod jar]
```

## Reading alongside

- The [character reference](../../characters.md) is the full API contract. This course links into it rather than repeating every method signature.
- The [playable-art pipeline notes](../../../../tools/modding/playable_art/README.md) document every art helper script in detail.
- The [design audit](../../../architecture/designs/2026-11-08-original-character-mod.md) records the engineering and art decisions behind MICA and TALON.
- [Flappy Tails](../flappy-tails/README.md) is the other nine-part course, building a standalone scene game from S3K ROM art instead of a playable character.

Start with **[Part 1, the design contract](01-design-contract.md)** (or jump straight into **[Part 2, a first playable](02-first-playable.md)** to see MICA running on screen right away).
