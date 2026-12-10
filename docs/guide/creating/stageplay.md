# OpenGGF Stageplay

Stageplay is OpenGGF's film and cutscene director. You cast characters and
objects from Sonic 1, Sonic 2 and Sonic 3 & Knuckles, put them in any of their
levels, and direct them: where they go, when they jump, what they say, where
the camera looks and what music plays. Stageplay then plays the scene, exports
it as a film, or hands it to a mod as an in-game cutscene.

![Day Off, a short film made with Stageplay: Sonic 1's Motobug says "Thirty-five years" on a Green Hill ledge.](images/stageplay/day-off-motobug.png)

*A frame from [Day Off](stageplay-day-off.md), made entirely in Stageplay.*

The characters are not animated by hand. A Live character runs on the game's
own physics, so you give it directions and it walks, jumps, skids and lands the
way it does in the game. You can also pose characters exactly, frame by frame,
when a moment calls for it.

This guide follows the **0.8.prerelease development line**; Stageplay first shipped in 0.7.20261105. It is
experimental; use engine build 0.7.20261105 or later and, if you want it, the
desktop editor.

## What you need

- OpenGGF 0.7.20261105 or later.
- Your own ROMs for each game you use. OpenGGF reads all art, music and
  sounds from them; scene files contain none.
- For films: FFmpeg on your `PATH`.
- Optional: [OpenGGF Editor](https://git.openggf.com/OpenGGF/OpenGGF-Editor), the
  desktop app. It edits the same scene files as the editor built into the engine.

## Ways to work

You can direct a scene in three places, and switch between them at any time,
because they all read and write the same `.stageplay` file.

- **The in-engine editor.** Press **F4** in the level editor. It works with a
  keyboard or a controller.
- **OpenGGF Editor.** The desktop app shows the same scene in docked panels,
  with mouse picking in the preview.
- **A screenplay.** A JSON file written shot by shot, which you can edit by hand
  or generate with a script. The terminal tools compile it, check it and render
  it without opening an editor.

## Learn Stageplay

| If you want to… | Read |
| --- | --- |
| Make a first short film, step by step | [Your first film](stageplay-first-film.md) |
| Do one particular thing: cast, routes, objects, camera, dialogue, music, scene changes, export, mods | [Directing guide](stageplay-directing.md) |
| See how a finished film was made | [How Day Off was made](stageplay-day-off.md) |
| Fix a problem or understand a message | [Troubleshooting and glossary](stageplay-troubleshooting.md) |
| Look up a field, key, command or limit | [Reference](stageplay-reference.md) |
| Work from a terminal or with an agent | [Stageplay from the terminal](stageplay-authoring.md) |
| Copy working scenes | [Examples](../../../examples/stageplay-demo/README.md) |

## The ideas in one minute

- A **scene** is a film or cutscene. It is made of **shots**. Each shot takes
  place in one **set**: a level from one of the three games.
- The **cast** are the players (Sonic, Tails and Knuckles) and **objects**
  (badniks, animals, bosses, platforms and other level objects).
- Every actor is **Live** (the game drives it) or **Posed** (you key it by
  hand). You give a Live player **actions** such as *move to*, *jump* or
  *wait*, and the game's physics moves it. You place a Posed player with
  **keys**: exact positions and poses at chosen frames. A Live player can switch
  to Posed at a key and be handed back to the game later.
- Objects can also be **Held**: frozen in place so you can slide them around.
  An object can switch between Live, Held and Posed during a shot.
- **Facing** is simply Left or Right as you see it on screen. The game owns how
  each sprite is drawn when it turns.
- The **camera** has its own keys, with pans, zooms, following and shake.
- **Dialogue** lines name a speaker, type out on screen and give each speaker a
  voice made from the game chip's sounds.
- **Audio cues** start music, sound effects or your own recordings.
- A **scene change** starts a new shot, in the same level or another game, with
  a cut, fade or wipe.

Every shot starts a fresh copy of its level, so what happens in one shot never
leaks into the next.

## Status and limits

Stageplay is new and still changing. In this version:

- Players can be Sonic (all three games), Tails (Sonic 2 and 3 & Knuckles) and
  Knuckles (Sonic 3 & Knuckles).
- Route planning starts at the beginning of a shot and plans one destination at
  a time. It may report that it ran out of search time without proving a place
  is unreachable.
- Floors found by **Place on floor** and the picker are terrain only; moving
  platforms are not included.
- Branching dialogue, reusable shot libraries, lip sync and shared editing are
  not supported.

The [troubleshooting page](stageplay-troubleshooting.md) covers the common
surprises.
