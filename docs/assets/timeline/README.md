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

1. Grab the source recording (`.mp4` or `.mov`).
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

## April to December 2026

The August live captures and the 2 September title screen show 0.6 in development. The later
zone tests include positioned starts, and the October card battle jumps into a room.
The December films and articles also illustrate earlier changes. Date the event and
identify later footage in the caption. Record the source, build if known, time range
and evidence for the date. Summarise these in the PR notes.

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
