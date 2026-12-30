# The AI Journey

This started with a decompressor.

I was trying to load Sonic 2 levels from the ROM and asked ChatGPT to help me
make sense of the compression notes. It took a few goes. By 2026 we could
give an agent a recorded run through a level and ask it to work out why our
engine got a particular frame wrong.

That's how we ended up with this in the [README](../../README.md):

> You can't prompt your way to ROM accuracy (yet!).

The dates here come from Git and my chat with James. Some of the early
experiments only survive in memory. I'm Raiscan on GitHub. If an old commit
or chat says Farrell, that's me too.

## 2013–2024 — James builds the engine

James (jamesj999) made the first commit on **19 May 2013**. He built the
renderer, the movement (including subpixels) and the collision sensors by
hand. Sonic Retro and the ROM hacking guides were what we had to go on at
the time. We started using the disassemblies much later.

Here are a few of his early commit messages:

> *"Added basic acceleration/deceleration algorithm. Sonic now has properly configured run
> rates so our 'Sonic' will now run as if he's moving across a flat surface."*
>
> *"Fixed silly derp that caused camera to move 6 pixels at a time! (oops)"*
>
> *"Angle is now adjustable by pressing up or down"*

By 2017 I'd asked James *"what were we thinking, wanting to make a Java
version of this…"*

### I was supposed to do the audio

The build titles still say "Jamesj999 and Raiscan". James had the engine.
I had the audio. In January 2020 I told him *"I need to do muh audio
bungery"*. In January 2022 his verdict was *"audio is a bit bung"*. By
September 2024 he said he'd never really thought about sound at all.
Fair enough. I'd had a few years to get to it by then.

## September 2024 — Getting levels out of the ROM

Sonic 2 stores its level layouts compressed with Kosinski. If we wanted real
level data in the engine, we'd have to decompress it. I asked ChatGPT to
read the Sonic Retro write-ups and interpret Nemesis's notes. My plan was
to get some working Java out of it, pick it apart, and write a clean
version myself.

The first AI-assisted commit was **`54c7056db`** on **23 September 2024**,
"Kosinski Decompressor for Sonic data that's been compressed." Four days
later came **`eed065ca3`**, "It's not working great yet."

On **21 October**, after trying OpenAI's reasoning model, I told James:

> *"Chatgpt with its new thinking model did most of the conversion of that accurate kosinski"*

We could compare the decompressed bytes with the expected output and tell
where it had gone wrong. James was already wondering whether a model could
read the whole Sonic 2 disassembly and turn it into Java.

You can see the result in [the hall of shame](#the-hall-of-shame). We had
real Emerald Hill tiles on screen. Sonic was still a white box.

## June 2025 — Giving Codex jobs in the repo

Online Codex came along in June and could run its own commands in a VM.
I could carry on with my work in IntelliJ and review the PR when it came
back. I put some project rules in `AGENTS.md`, which helped quite a bit
with what it came up with.

> *"Codex stuff: it makes a VM container and runs commands rofl"* — 8 Jun 2025

The first jobs included explaining the repo (PR #32, 9 June) and adding
unit tests (PR #33, 15 June).

## November 2025 — We finally try the audio

I was using online Codex and Google's Jules at the same time. Jules had
generous rate limits and could get quite deep into a job. It took a fair
bit of steering to get something I'd keep. I generally had an easier time
with Codex.

The earliest Jules bot commits are from **24 November 2025**. They cover
agent instructions, sprite flipping and physics angles. Codex's sound
engine PR (#68, 27 November) landed around the time we added the music
docs, Nemesis's Sonic 2 guide and the Sega Retro notes on Saxman compression.

### Getting it to sound right

Jules started on the SMPS/YM2612 engine on **27 November**. "Implement FM
Instrument Loading for SMPS Audio Engine" is `d0c8d5aea` on `develop`.
Over the next few weeks Jules did about 88 commits, covering the FM chip
(including CSM, SSG-EG and attack logic), DAC playback, the SMPS sequencer
and PSG envelopes.

Then I had to listen to it.

I'd get the wrong instrument, a detuned note or a horrible screech, and
spend time in the IntelliJ debugger looking at FM operators, key-on timing
and DAC rates. I made a sound test so I could play any track on demand and
compare it by ear with the original driver. Later I found a wait in the
Sonic 2 sound driver specifically for the Chemical Plant gloop sound
(*"who puts that in the sound driver"*).

This is **3 December 2025**. Casino Night is playing the options-menu theme
and it sounds like a garbled shotgun.

<video src="../assets/ai-journey/2025-12-garbled-shotgun.mp4" controls width="480"></video>

[Listen to the December build (MP4)](../assets/ai-journey/2025-12-garbled-shotgun.mp4)

## February–March 2026 — Specs and plans

We started writing down what we wanted a bigger change to do and how we'd
check it before sending an agent off to implement it. The dated specs and
plans start appearing in mid-March. When the original version of this page
was written, we'd counted **94 specs and 146 plans**.

Claude accounts for most of the credited work around this period and in
the months that followed. We'd still read the disassembly and review what
came back. [Architecture docs](../architecture/)

## 27 March 2026 — The first trace replay tests

Near the end of 0.5 I started dabbling with an idea. What would happen if we
recorded ourselves playing Sonic 1 in an emulator, then played the same
controller inputs in OpenGGF? If we could see the first frame where our
engine got something wrong, we could leave an agent to look into it.

The first commits added the BizHawk trace data types, a Green Hill Act 1
replay test and the comparator. We'd record things like position, speed,
angle and object state from the original game, then compare those values
against each frame of our replay.

The first loop was slow and expensive. It fixed some bugs pretty quickly,
but we'd still desync well before the ends of levels.

### Working through a trace

1. Run the trace replay and get the first frame and field that disagree.
2. Find the routine that writes that value in the disassembly. One report
   pointed to the lead player's `g_speed` changing sign around frame 19089
   on the way to the Angel Island Act 2 boss.
3. Model what the ROM actually does, cite the routine and replay the trace.
   The change has to hold up on another run through the level.
4. If we get further, log it and go again. If we still break in the same
   place, see what we missed.

That Angel Island trace used to fail early. We got it through the
battleship bombing run and to the approach to the end boss. By then we
had dozens of traces across Sonic 1, Sonic 2 and Sonic 3 & Knuckles.
For 0.6 we moved capture into TraceChaser and used headless BizHawk to
record more than movement. That gave us sidekick and object state,
collision data and the time spent waiting for loads.
[TraceChaser](https://git.openggf.com/OpenGGF/TraceChaser)

[Trace frontier log](../status/trace-frontier-log.md)

## July–September 2026 — More things to compare

From **27 July to 19 September**, **5,004 commits** landed on
`origin/develop` (3,772 non-merge commits and 1,232 merges). That covers
the whole branch. Counting by subject gives 823 docs commits, 561 general
fixes, 341 audio fixes, 235 S3K fixes, 157 test commits, 135 trace fixes
and 118 audio tests.

We added ways to compare what was on screen and what was going to the
sound chip. Native checkpoint pixel capture, physical FM chip-bus capture
and the clean-room `FastYm2612Dsp` behind `audio.fmCore=fast` all landed
in this period.
[Checkpoint capture](https://git.openggf.com/OpenGGF/OpenGGF/commit/fc29dcf37) ·
[FM bus capture](https://git.openggf.com/OpenGGF/OpenGGF/commit/aefd59738) ·
[Fast FM core](https://git.openggf.com/OpenGGF/OpenGGF/commit/354104dc0)

### Which models were doing what?

In my usage history, GPT-5.6 Sol, Luna and Terra first appear on 9, 10 and
11 July. Opus 5 appears on 24 July, Fable 5.1 on 2 September and GPT-6
Astra on 4 September. Git trailers tell us who got credit for a commit.
A lot of my Codex work went under my own name, and some of the sessions
we could recover were missing model information.

| Model/tool signal | Git attribution | Project-scoped usage evidence | What it appears to have done |
|---|---:|---:|---|
| Claude Opus 5 | 726 trailers, 24 Jul–18 Sep | 7.88B tokens in recoverable OpenGGF sessions | S3K, trace, documentation, and integration work |
| Claude Fable 5 | 507 trailers, 10 Jun–31 Aug | 194M tokens in recoverable OpenGGF sessions | Trace, S3K, tests, plans, and rewind work |
| Claude Fable 5.1 | 366 trailers, 2–17 Sep | 1.83B tokens in recoverable OpenGGF sessions | Audio-heavy parity work: 189 subjects mention audio |
| GPT-5.6 Sol | no reliable trailer attribution | 9.34B tokens in tagged OpenGGF sessions | High-volume Codex work; commits generally appear under `@raiscan` |
| GPT-5.6 Luna | no reliable trailer attribution | 3.38B tokens in tagged OpenGGF sessions | Codex work visible in the project session log |
| GPT-6 Astra | no reliable trailer attribution | 4.24B tokens in tagged OpenGGF sessions | September Codex work; especially visible around audio/native checks |

From **1 June to 20 September**, my usage was all for OpenGGF. For that
period `ccusage` shows **140.6 billion tokens** and **$93.0k recorded
cost**. The all-history totals (**164.3 billion tokens** and **$107.1k**)
include my earlier work outside the project.

### The first two weeks with each model

I took the first 14 calendar days from the first time each model appeared
in my account. The usage figures come from `ccusage daily --json` from
23 April to 20 September 2026. Commits are counted from `origin/develop`
over the same UTC dates. The GPT-5.5 window includes work outside OpenGGF.
Every commit count covers the whole branch.

| First observed model | Equal window | Active days | Observed tokens | Recorded cost | `develop` commits in window |
|---|---|---:|---:|---:|---:|
| GPT-5.5 | 23 Apr–6 May | 11/14 | 4.86B | $3,654.82 | 954 |
| Claude Opus 4.8 | 23 Jun–6 Jul | 13/14 | 7.65B | $5,816.92 | 1,643 |
| Claude Fable 5 | 2–15 Jul | 11/14 | 1.61B | $2,540.14 | 1,414 |
| GPT-5.6 Sol | 9–22 Jul | 14/14 | 26.85B | $14,365.52 | 1,748 |
| GPT-5.6 Luna | 10–23 Jul | 3/14 | 7.17M | $0.31 | 1,800 |
| GPT-5.6 Terra | 11–24 Jul | 5/14 | 131.30M | $39.85 | 1,778 |
| Claude Opus 5 | 24 Jul–6 Aug | 11/14 | 6.05B | $4,327.49 | 1,039 |
| Claude Fable 5.1 | 2–15 Sep | 12/14 | 2.09B | $1,267.60 | 1,436 |
| GPT-6 Astra | 4–17 Sep | 12/14 | 4.35B | $5,635.84 | 1,515 |

I ran a lot more work through Sol than Luna or Terra in those first two
weeks. Fable 5.1 was particularly visible in the audio work. Audio appears
in **189** of its credited commit subjects. The sessions tell us how much
I used a model, and the trailers tell us what it was credited for.

### Graphics

- [AI × ROM accuracy — fact sheet (PNG)](../assets/ai-journey/ai-journey-fact-sheet.png) ·
  [source SVG](../assets/ai-journey/ai-journey-fact-sheet.svg)
- [Model/tool timeline (PNG)](../assets/ai-journey/ai-journey-model-timeline.png) ·
  [source SVG](../assets/ai-journey/ai-journey-model-timeline.svg)
- [Model roles and evidence (PNG)](../assets/ai-journey/ai-journey-model-roles.png) ·
  [source SVG](../assets/ai-journey/ai-journey-model-roles.svg)

## 5–6 October 2026 — Slay the Robotnik

I wanted to see how far we could go with a mod. At **17:36 BST on
5 October** I sent a brief for a deck-builder called *Slay the Robotnik*.
Sonic would hit things quickly and often, Tails would do the fiddly utility
stuff and Knuckles would hit things very hard. I wanted the act itself to
be the map, with badniks as fights, Egg Robo as the merchant and Starposts
as places to rest.

Opus 5.5 led a few agents in one Claude Code session. The rules went in at
18:25 and full-screen mod scenes at 19:16. The last mod code change came in
at **05:26 the next morning**, **11 hours 50 minutes** after the brief. The
API audit, docs and guard fixes were done by 07:35. PR #211 had 70 commits.
[Rules](https://git.openggf.com/OpenGGF/OpenGGF/commit/975cd17c5) ·
[Scene API](https://git.openggf.com/OpenGGF/OpenGGF/commit/8d668c7d8) ·
[Last mod change](https://git.openggf.com/OpenGGF/OpenGGF/commit/8d9f021b8) ·
[PR #211](https://git.openggf.com/OpenGGF/OpenGGF/pulls/211)

I played the builds as they came back. The map scroll wheel was broken.
We needed tips on the cards and top bar. I wanted the characters to stand
in the real level and the slot machine to spin the actual bonus-stage
reels. We cut some branches from the map and went back over the transitions.

We ended up with three heroes, 139 cards, 55 relics, 16 item monitors,
22 events and 45 encounters. It takes you through Angel Island, Hydrocity
and Launch Base to a Sky Sanctuary finale with Mecha Sonic. The 691 KB jar
contains code and text. The graphics and sound come from the player's ROM.
There were about 29,000 lines of Java and 126 rules tests, including a bot
that plays whole runs. Other modders got a scene API in the candidate,
a two-class starter, capture and sprite tools and a guide.

For the title card we used `ObjArray_TtlCard` for positions and speeds.
Review caught Knuckles gliding backwards and we fixed the mapping frame
using `Knuckles_Set_Gliding_Animation`. Mecha Sonic returns as Super
Mecha Sonic in the finale. For the new game rules, we had
playtesting and tests. We also captured every screen headlessly.
[Knuckles fix](https://git.openggf.com/OpenGGF/OpenGGF/commit/ea03c8d87)

The time above is elapsed time from the brief. We didn't measure the
session's effort or cost for this write-up. The Mod API was still an
unpublished candidate when we wrote it.

## The hall of shame

James and I sent each other clips as we worked. Here's what a few of
those builds looked like.

| | |
|:---:|:---:|
| ![Sonic as a white box sinking under the terrain, v0.05 build from 2015](../assets/ai-journey/2024-10-under-terrain.gif) | ![White-box Sonic on Emerald Hill tiles decompressed from the ROM, Oct 2024](../assets/ai-journey/2024-10-rom-loading.gif) |
| **v0.05 (2015)** — Sonic is a white box who *"sits under the terrain."* **James's original hand-coded physics** — the human half of the build, a decade before any agent. *(Clip captured 2024.)* | **Oct 2024** — *"oh shiiiiit."* Same white box, now standing on **real Emerald Hill tiles decompressed from the ROM** — the moment the ChatGPT-assisted Kosinski work paid off. |
| ![The AIZ swing-vine flinging Sonic around wildly, Feb 2026](../assets/timeline/aiz-vine.gif) | ![Twenty-one Sonics following one Tails through Angel Island Zone, Mar 2026](../assets/timeline/21-sonics.gif) |
| **Feb 2026** — the **AIZ swing-vine completely losing it.** Shown at full speed; you're welcome. | **Mar 2026** — *"what if we could have more than one sidekick?"* **21 Sonics and 1 Tails**, and the perf graph barely flinches. |

The [development timeline](development-timeline.md) started with clips from 40
builds. The [Casino Night recording](../assets/ai-journey/2025-12-garbled-shotgun.mp4)
is the one to play with the sound on.

## Can you prompt your way to ROM accuracy?

I can give an agent a trace and leave it to work on a mismatch. It can
read the assembly, make a change and try the run again. We can see how
far we got. We needed a working engine, the original game and a way to
compare them before I could leave an agent with that job.

With the early sound engine, I could get a build back just as easily.
I still had to sit with the debugger open and listen to every version.
Getting a test I could run again was the bit that made the difference.

---

The GIFs are downscaled, silent clips from my chat with James. The audio
clip is an MP4. For current progress, see the
[trace frontier log](../status/trace-frontier-log.md).

*Claude Opus 4.8 wrote the first version from the history I gave it. The
usage figures were checked against `origin/develop` at `98f5fe5af`, the
local usage history through 20 September 2026 and the sessions we could
recover. Claude Opus 5.5 wrote the October account from the branch and
session transcript. Codex used my writing guide for this pass.*
