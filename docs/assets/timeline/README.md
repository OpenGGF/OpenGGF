# Development-timeline clips — house style

These are the GIFs and audio clips shown in
[`docs/project/development-timeline.md`](../../project/development-timeline.md)
(the visual companion to
[`docs/project/ai-journey.md`](../../project/ai-journey.md)). The clips come from real
builds. The gallery also includes stills, charts and linked thumbnails from the project’s films.

If you're adding a clip, use [`make_clip.py`](make_clip.py) so it matches the rest of the
gallery exactly — same size, frame rate, palette, and trim behaviour.

## Prerequisites

- **ffmpeg + ffprobe** on `PATH` (Windows: `winget install Gyan.FFmpeg`).
- **Python 3** (standard library only).

## The house style

| Setting | GIF | Audio (`--audio`) |
|---|---|---|
| Width | 320px (`scale=320:-2:flags=lanczos`) | — |
| Frame rate | **8 fps** (bump to ~18 for fast motion) | — |
| Length | **4.0 s** | **12.0 s** |
| Trim window | centred on the source's **midpoint** | centred on the **midpoint** |
| Palette | `palettegen=max_colors=64` | — |
| Dither | `paletteuse=dither=bayer:bayer_scale=4` | — |
| Codec | GIF | `libmp3lame -b:a 112k` |

Why the midpoint trim: recordings usually have a few dead seconds at the start (waiting to
confirm the capture is rolling) and trailing nothing at the end, so the middle is where the
interesting moment almost always is.

When a build is only interesting for its **sound** (early audio-engine work), ship a short
`.mp3` instead of a pointless silent GIF — pass `--audio`.

## Adding a clip

1. Grab the source recording. For a new recording on an isolated X11 display,
   give FFmpeg's `x11grab` the game window's `-window_id`. Guessing the window
   position cost us the bottom 32 pixels of Emerald Hill.
2. Encode it to the house style:
   ```bash
   python make_clip.py --src "path/to/recording.mp4" --slug my-clip-name
   #   fast motion: add --fps 18
   #   sound-only:  add --audio
   ```
   It writes `my-clip-name.gif` (or `.mp3`) into this folder and prints the exact
   markdown snippet to paste.
3. Paste that snippet into the right chronological section of
   [`docs/project/development-timeline.md`](../../project/development-timeline.md), filling in the date, caption
   and a description of the action in the alt text.
4. Aim for **0.2–1.2 MB per GIF**. Use `--start` and `--len` in seconds to cut straight to
   the action. Check the first, middle and last frames, including the loop back to the start.
   Compare all four edges with the game window. Look for the lives counter, small
   print on title screens and any unexpected strips of a single colour.

## April to December 2026

Use the recording from the time, or run the original build again. If neither
is available, leave the entry without a picture. A release gets its own tag.
For a bug, keep the last broken build as well as the fix. Write down the
revision, source recording, time window and any positioned start in the PR.

In December we went back to these builds to fill gaps in the recordings.

| Picture | Build | How we got it |
| --- | --- | --- |
| Hydrocity | `v0.5.20260411` | Act 1 from the top of the waterfall |
| Marble Garden, Carnival Night | `c2a8f0310a`, `158d1f4cbf` | Act 1, starting above the platforms and the barrel respectively |
| Emerald Hill rewind | `077cee8534`, `235579e445` | Hold Right, then R, in the May and July builds |
| Sonic 2 title | `b5138c65ac`, `e1aa0c3e30` | Set both builds to 16:9 and let the titles run |
| IceCap | `3490f1d05f`, `1acf9fe66d` | Hold Right from the start of Act 1, then take the same four seconds from each run |
| Sonic 1 title | `v0.6.20260911` | Published Java download |
| Discover | `v0.8.20261228.1` | Open the live list in the released Mod Manager on 30 December |
| Crabmeat | `v0.8.20261229`, `v0.8.20261229.1` | Green Hill Act 1 with Knuckles, frame 21 from the same start by the sunflower |
| Tails | `v0.8.20261229.1`, `2b06406c37` | Green Hill Act 1, frame 59. The release picture matched the original test capture byte for byte. The second picture comes from the fix itself. |

The April and IceCap clips use each build's game loop for tests and its own
renderer. The title screens and Emerald Hill runs use the desktop game on an
isolated display. The Green Hill stills use `GameplayCaptureTool`. Other
gameplay clips come from the original development recordings, including
positioned zone checks and the jump straight into a card battle.

- For a comparison, put the earlier recording first and use the same time window for
  both sides. The Sky Sanctuary pair, for example, uses `--start 1 --len 3` on each
  of the two cloud captures.
- Keep the MP3 link below the audio player. GitHub readers can follow the link even
  when the player is hidden. All paths on the page start from `docs/project/`.
- Link a film thumbnail to the public video. Describe the shot and say what the
  link plays. Check for spoilers, personal details and clearance before using footage.
- The two SVGs include the evidence commits and scales in comments. The replay
  chart shows selected first disagreements. The FM chart uses the first pair of
  measurements for each game in section P7 of the
  [audio report](../../architecture/validation/audio/2026-09-06-fast-fm-release.md).

## Conventions

- **Slugs** are kebab-case and double as the filename (`cnz-flipper` → `cnz-flipper.gif`).
- Captions are short, plain, and honest — bugs and all. No self-congratulation.
- The **prologue section** at the top of `development-timeline.md` (the 2015/2024 clips that
  also live in `../ai-journey/`) is **hand-maintained** — don't auto-regenerate over it.

The original ~40-clip gallery was batch-generated from a manifest; that one-off script lives
in the git history if you ever need to reproduce the whole set at once. For day-to-day
contributions, `make_clip.py` is the supported path.
