# Paused games that survive closing (state snapshots): Design

**Date:** 2026-12-27
**Status:** Approved for 0.9 on 2026-12-27, with two changes. Nothing is built yet. The maintainer's
words are in [Decisions made](#decisions-made).
**Issue:** [#1322](https://github.com/OpenGGF/OpenGGF/issues/1322)
**Depends on:** the input visualiser, [#1324](https://github.com/OpenGGF/OpenGGF/issues/1324)
**Base:** `next` at `c70eb4bac7`. **Target:** `next` (0.9).
**How it was made:** one agent tested the engine and a second studied the player's side. A third
combined them, and two more tried to break the result. They changed the main engineering choice;
[section 12](#12-what-the-reviews-changed) records how. Claims are marked **measured**, **read** (in
our source) or **judgement**.

## 1. The answer

**It can work.** In 16 test scenes across all four games, a freshly started OpenGGF got back to the
same spot, and the game's logic then matched for 600 more frames (**measured**). The scenes were
short and set up by the test, so this shows it is possible, not that it is done.

Most of what the player sees already exists. Hold Escape and OpenGGF pauses your game, puts it
first on the games shelf and offers Resume. The trouble is that quitting ends it. So the feature to
build is not "save states". It is: **your paused game is still there after you close OpenGGF.**

| | What | Why this order |
|---|---|---|
| **First** | Paused games survive closing, crashing and Android stopping the app | It is what the player asked for, and it needs no new button on keyboard or touch |
| **Second** | Export a bug file from the crash page | It helps us fix whatever the first part gets wrong |
| **Third** | Mods that change the game | Each mod has to prove it can be reopened |
| **Fourth** | Snapshots you take yourself, and go back to | Useful, but a different job with opposite rules |
| **Not planned** | Numbered slots, a key per slot, automatic resume, cloud | [Section 9](#9-what-we-would-not-build) |

The state of the game is saved when you pause, next to your last checkpoint as a safety net. The
first step is a prototype that closes and reopens a real playthrough of each game, on a phone as
well as a PC. Everything else waits for that result.

## 2. Four jobs, not one feature

The issue lists four uses. They do not share one set of rules.

| Job | Who starts it | How many | How long it lives |
|---|---|---|---|
| Stop now, carry on later | Nobody, it just happens | One per game | Until replaced or ended |
| Get back after a crash | Nobody | The same one | The same |
| Practise a section | The player, again and again | One, reused | This sitting |
| Send us the last moments | The player, once | Whatever was last kept | Until sent |

The first two are one feature. The third is deliberate and disposable: if it shared a slot with the
first, going back to a snapshot could destroy the game you paused for the night. The fourth
leaves the player's machine, so it has rules of its own ([section 6](#6-the-bug-file)).

## 3. What the player gets

*You are over a gap in Emerald Hill. Dinner is ready.*

| The card on the shelf | What you come back to |
|---|---|
| ![Paused card](2026-12-27-state-snapshots/1-paused-card.png) | ![Still picture](2026-12-27-state-snapshots/3-still-picture.png) |

These pictures are drawn by OpenGGF's own menu code from a throwaway patch. They are proposals, not a
working feature. The keyboard reminder in the still picture **will not be built**: the held buttons
will light up on the input visualiser from
[#1324](https://github.com/OpenGGF/OpenGGF/issues/1324) instead.

- **Stop:** close the window, or press Home on a phone. The quit prompt changes from "Your paused
  game will end" to "Your paused game will be kept".
- **Come back:** the paused game is first on the shelf. Press Resume.
- **Get your bearings:** the game opens as a still picture, silent, with the zone, act and date. If
  you were holding buttons when you stopped, the input visualiser shows them lit. **Your first move or jump starts play.**
  Start (or Enter, or a tap on the plate) starts it without moving.

That last part is the answer to "you must be able to regain your orientation". A 3-2-1 countdown is
wrong at both ends: a waste after ten seconds, too short after two weeks. Waiting for a press the
player was about to make costs nothing and gives them as long as they need. The held buttons matter
because letting go of Right over a gap means falling into it, and they need care:

- A button you were holding carries on being held when you press it again. It is not a new press, so
  holding Jump cannot set off a shield, a glide or Super Sonic.
- When play starts, the other buttons you were holding stay held for a quarter of a second, so
  Right and Jump do not have to land on the same frame.

We would not add invincibility, slow motion or a pushed-back boss. They change the game.

**A controller cannot get from a game back to the shelf today** (**read**:
`EscapeToMasterTitleController.java:64`). Holding View alone for a second should do it, with the
same on-screen meter as Escape. Pressing anything else with it cancels the hold.

**Closing the window skips the quit prompt today** (**read**: `Engine.java:2274`). It has to keep the
game like any other way out, or the most common way to stop is the one that loses it.

On a touch screen the plate sits at bottom centre, clear of the pad and the jump button, and adds "or
tap here" ([picture](2026-12-27-state-snapshots/3-still-picture-touch.png)).

### Rules the player can rely on

1. **An update never strands you.** Each paused game also carries its last checkpoint. If a new
   version cannot open the exact spot, Resume uses the checkpoint. The card says so before you press
   it, names where you will start, and shows a plain card instead of the picture of where you stopped
   ([picture](2026-12-27-state-snapshots/4-after-an-update.png)).
2. **Resuming never writes over newer progress.** If save slot 3 has changed since you paused, you
   are asked: keep it paused, resume without saving, or end it. The prompt says where the slot is now
   and where the paused game is. While playing without saving, a small mark says so
   ([picture](2026-12-27-state-snapshots/5-save-slot-changed.png)). If both are in the same act, it shows dates instead.
3. **Nothing resumes by itself.** A bad state cannot trap you in a crash loop. If the same moment
   crashes twice, Resume falls back to the checkpoint.
4. **We say so when a game cannot be kept,** before you quit.

| Where | Kept after closing? |
|---|---|
| Ordinary levels, all four games, any supported team | Yes |
| Special and bonus stages | The checkpoint before entering, until returning from a stage is proven |
| Two-player, Competition, every kind of Time Attack, Boss Rush, online, recordings, editor | No |
| A mod that changes the game you are playing | Not at first ([section 7](#7-mods-the-step-after)) |

Time Attack and Boss Rush are mods and are switched on in the desktop download, so "no mods" must mean
no mod that affects *this* game. Otherwise nobody would get the feature.

After a crash you get the last checkpoint, and the crash page says exactly that. The last frame
before a crash is the one most likely to crash again.

## 4. How it works

Four ways to get back to a spot were tested in separate processes, on 16 scenes (**measured**):

| Way | Same game logic for 600 frames | Time to get back | What goes wrong |
|---|---|---|---|
| Save the state | 12 of 16, then 16 of 16 with three missing pieces added | Load, then 0.05–0.09 s | Anything we forget to save is a quiet bug |
| Replay every button press since the level began | 16 of 16 | Load, then up to 11 s for ten minutes of play on a fast PC | The wait, and it needs a perfect starting point |
| Older state plus recent buttons | 11 of 16, then 16 of 16 | As the first | Both |
| Checkpoint | Not the exact spot, by design | Load | Not tested yet |

"Load" is starting up and loading the level: 0.9–3.7 s on the test PC.

The three missing pieces were the previous frame's buttons, whether a shield's art was attached, and
two Sonic CD animation positions. Rewind hides the first two because it runs inside a game that is
still open. So **rewind working does not prove a state can be reopened**, and 16 scenes do not prove
nothing else is missing.

### The proposal: a saved state, with a checkpoint behind it

- **Saved state.** Opens the exact spot, only in the build that made it.
- **Checkpoint.** A small, separate record of where you last restarted and what you had. Its format is
  versioned so later builds can read it. It is written when an act starts, before the first lamppost,
  so there is always one.

Replaying button presses looked tempting. It found no mismatches and its files are tiny. We rejected
it as the way back, for three reasons:

1. **It is too slow.** The aim is 2 seconds beyond a normal level load. Ten minutes of play takes
   3.5–11 s on a fast PC (**measured**), and an estimated 48–144 s on a slow phone. Phones are where
   the system closes the app most often.
2. **It needs a perfect starting point.** Reloading a level does not clear everything. Lives, clocks,
   collected rings, shields, Time Stones, Sonic CD's time warps and Sonic 3 & Knuckles' joined acts
   carry over (**read**), so a playthrough would need a different recipe for every kind of entry.
3. **Nothing limits how much there is to replay.** The ten-minute act timer looks like a limit, but
   in-game pauses, debug mode and joined acts all get round it (**read**).

Button logs keep two smaller jobs: checking saved states in our tests, and the bug file.

### What the save must cope with

Rewind today holds live objects, not a file. Turning it into one means giving about 100 kinds of
saved data a stable written form (**measured**: 101–102 in the test scenes). About 40 are plain
values, 54 need their own format, and the rest must be rebuilt from the player's own game files.
That is most of the work.

The file names the exact build, the cartridge or disc by its contents, the team, the lending game
for borrowed characters and the rules in force. Any mismatch means the checkpoint, never a guess.

While a game is being rebuilt, nothing may write outside it: save slots, Sonic CD's backup memory,
records, Discord status, sound. Today, opening one game destroys the one before it (**read**:
`SessionManager.java:101`). Cartridge games can already be prepared privately first; Sonic CD cannot.
The paused card on the shelf therefore has to be a record on disk, and must survive a failed attempt
to open it.

### What it costs

| | Measured on a fast PC | Budget |
|---|---|---|
| Taking the state, on the game's thread | Usually 0.03 ms, worst 3.4 ms. Allocates 26–299 KB | Only when you pause or leave |
| Turning it into a file | Usually 0.5 ms, worst 18 ms. Allocates up to 3.6 MB | Off the game's thread, into buffers set aside beforehand |
| Memory | | About 2 MB, set aside only when the feature can be used |
| Storage | 6–185 KB a state, compressed | At most 1 MB a state, two copies per game |

The state is taken only when the game is about to stop, so a hitch cannot be seen. Checkpoints are a
few bytes and are written as you play. **There is no timed autosave at first.** The issue asks for no
extra garbage collection. Pausing can live with today's 299 KB, but anything taken during play could
not.

Files are written beside the old one, checked, then swapped, so a power cut leaves the previous copy.
"Your paused game will be kept" appears only once that has succeeded.

## 5. Saves, lives and cheating

A paused game puts back the whole run at once: lives, score, rings, emeralds. Nothing is added to
what you have. You could get lives back by force-closing, but rewind already allows as much, and it
affects nobody else. A run that has reached Game Over has no paused game.

Anything timed or competitive simply does not have this. Our Time Attack and Boss Rush already refuse to
pause to the shelf, but Sonic CD's own Time Attack does not (**read**). So the rule is a list of what
*may* be kept, not a list of what may not. A game opened from somebody else's file stays
marked as such until a clean start, and cannot set records.

## 6. The bug file

The crash page gets **Export bug file**: "Your game just before the crash, to help us fix it. No
game files or names."

![Crash page](2026-12-27-state-snapshots/6-crash-page.png)

The longer button does not fit the crash page's two columns in any language we tried (German, French,
Russian, Brazilian Portuguese), so the page moves to two full-width rows.

**A saved state must never be shared.** It contains pieces of the game: level maps, colours, and in
Sonic CD some of the disc's own program and sound data (**measured** in the captured files). Our
runtime assets come from the player's own copy, and a shared state would break that.

So the bug file is made only from button presses and a short list of fixed choices: the build, which
game, where it started, the team and the rules. There is no free text, path, name or picture. The
exporter is never given the saved state, so it cannot leak it. A small test reader accepted 8 valid
files and refused all 716 damaged or altered ones (**measured**). It covered four fixed starting
points and did not play them back.

- **It will not reproduce everything.** At first it can replay only from starts we have proven. For
  the rest it still tells us where the player was and what they pressed, and it is labelled that way.
- **It covers crashes that reach the crash page.** If the system kills the app, only what had already
  been written survives.
- It is always the player's choice, never sent for them. It reuses the performance report's sharing
  code on Android, and opens the folder on desktop. "Copy report" stays on the page.
- We treat a received file as hostile: size limit first, every field checked, and nothing in it
  chooses what code runs.
- A proven file is a start plus buttons, which is what a developer needs to build a trace-style test.
  It stays out of the trace scores, because those compare against the original hardware.

## 7. Mods: the step after

A paused game remembers which mods were changing it, in order, with their versions. Mods that do not
touch the game being played do not count.

If that list differs when you press Resume, OpenGGF asks before doing anything:

![Mods changed](2026-12-27-state-snapshots/7-mods-changed.png)

- **Use the mods you paused with.** Switches to that set for this game only, and leaves your own mod
  choices alone. If a mod is missing or a different version, this is greyed out and names it.
- **Start again with today's mods.** Ends the paused game, and says so.
- **Keep it paused.** The safe choice, selected first.

The count reads best as "Mods changed since you paused: 2", because the sentence in the picture needs
different plural forms in many of our 19 languages. If several mods are missing, the choice names the
first and counts the rest.

There is no "resume anyway". A game built with one set of mods and opened with another is how
objects go missing and saves break.

The first release needs a small part of this. A game paused without mods, resumed after switching one
on, gets the same question.

Each mod must also promise that it can save and rebuild what it adds, and pass the same close and
reopen test as our own games. A mod that cannot is treated as today: closing ends its paused game,
and the card says so. A total conversion has its own card on the shelf, so it gets its own paused game.
This needs an addition to the Mod API, which is why it is not in the first release.

## 8. Snapshots you take yourself

The first draft called these practice points. **Take snapshot** and **Go to snapshot** are plainer,
and avoid the word "save" in games with real save slots.

Off by default. **M** takes one and **G** goes back; on a controller, **View+Y** and **View+RB**.
One undo covers a mistake. Going back opens on the same still picture, so each retry starts when you
do. Rewind already covers the last few seconds, but not a two-minute walk to a boss.

The first version keeps them in memory while the game is open, which avoids most of section 4.
They can last longer once saved states are proven. Two things must be solved first: controller
buttons cannot be changed today, and the issue asks for that; and the Android pause menu has no room
left for an Undo row.

## 9. What we would not build

- **Numbered slots with a key each.** Ten slots times save and load is 20 settings, each named and
  explained in 19 languages. If slots are ever wanted, one row picks the slot and the same two keys
  act on it.
- **Resuming automatically at startup.** Xbox players spent years asking for a way to turn that off.
- **An "incompatible, sorry" message.** The checkpoint is the answer to an update.
- **The words "save state" on a button.** Over a game with real save slots, "saved" would mislead
  someone. It appears once, in the help for snapshots, so people can find it.

## 10. Plan

| Stage | What | Size | Stop or change course if |
|---|---|---|---|
| 0 | **Input visualiser,** [#1324](https://github.com/OpenGGF/OpenGGF/issues/1324). A feature of its own; stage 2 needs it, stage 1 does not | Small | |
| 1 | **Prototype.** Close and reopen one real mid-playthrough case per game, on a PC and a cheap phone: after a lamppost, after a special stage, in a joined Sonic 3 & Knuckles act and after a Sonic CD warp. Checkpoints too | Medium | Two rounds of fixes still turn up new missing pieces |
| 2 | **First release.** Every level and supported team, save slots, crash recovery, controller, touch, 19 languages | Large | Getting back to play takes more than 2 s beyond a normal level load in more than 5 of 100 tries on the cheap phone |
| 3 | **Bug file** | Small | |
| 4 | **Mods that change the game,** including total conversions | Large | |
| 5 | **Snapshots you take yourself,** with buttons that can be changed on a controller | Medium | |
| Later | Exact returns to special stages, looking back before you resume | | |

If exact states prove too fragile, the work stops and goes back to the maintainer. Checkpoints are the
backup inside this feature, not a feature to ship instead of it: going back to a checkpoint outside
the game's own rules changes how the original games play, and blurs what belongs to the engine and
what belongs to the game.

Stages 1 and 2 do not meet everything in the issue. Sharing arrives in stage 3, and quick save and
load in stage 5.

**Tests that must exist:** close the process and reopen it in another, compared with one that never
stopped. Compare the picture and sound cues as well as the logic, and continue through the next act
change. Kill the process at each step of writing. Fill the disk. Change the save slot, the disc and the
build underneath it. Make opening fail before and after the switch, and check that the card, settings,
slot and Sonic CD memory survive. On a phone: time to play, memory and missed frames.

## 11. Against this design

1. **People asked for save states, by that name.** They may see a paused card and say it is not what
   they wanted. The answer is that the request was about taking breaks, which needs no key. But if a
   handful of testers do not notice that the paused game survives closing, the wording has failed.
2. **Saved states go wrong quietly.** A forgotten piece does not crash; it makes one enemy behave
   differently. Replay does not have this problem. Only wide testing against a game that never
   stopped can find it, and every new feature in the engine adds something to check.
3. **Every update breaks exact resumes.** We update often. Players who update weekly will mostly see
   the checkpoint, so the checkpoint has to be good.
4. **The evidence is narrow.** The scenes were short, mostly first acts and set up by the test. Three
   ended with Sonic dead. Nothing checked the picture, the sound, a real save, a real checkpoint or a
   phone.

## 12. What the reviews changed

The first draft always kept the button log, and added saved states only if a phone test showed that
replaying was too slow. Two reviewers, working separately, both rejected that. They were right: the
draft's own numbers already failed its own target, on a fast PC as well as a phone.

They also found that the ten-minute limit was wrong, that Sonic CD's own Time Attack was not
excluded, that "no mods" would have shut out every desktop player, that closing the window skips the
prompt, that resuming with two held buttons could set off a second jump, and that the costs quoted
left out writing the file.

## Decisions made

By the maintainer, 2026-12-27.

| | Question | Decision |
|---|---|---|
| 1 | One paused game per game, or one in total? | **One per game,** and a total conversion mod counts as its own game |
| 2 | What do the buttons call it? | **Snapshot,** the maintainer's suggestion. "Practice point" was the proposal |
| 3 | Can mods that change the game wait? | **Yes,** they are the step after the first release |
| 4 | Can the startup notice be shorter? | **Yes, as separate work:** the five seconds at most once a day, and a "Don't show again" box after the first run |
| 5 | Should holding View return to the shelf on every controller? | **Yes,** in a 0.8 update of its own |

The decision on the findings, [posted on the issue](https://github.com/OpenGGF/OpenGGF/issues/1322#issuecomment-8120371049)
the same day, in full:

> Generally consistent design and verdicts. I agree checkpoint should be the backup plan; it fits some
> of our use cases but not others. It also changes core game mechanics from the original games with an
> unclear boundary between engine and game and I'd prefer not to do that
>
> >"You'd come back to a still picture, with a reminder of the buttons you were holding."
>
> mockup shows keyboard legend. Would we want this? I think no. It would be better to tie in to
> getting input visualizer into the engine. See issue #1324. Adds a dependency but much better visuals.
>
> Let's move forward and target 0.9

What that changed: the keyboard reminder is replaced by the input visualiser, and releasing with
checkpoints only is no longer the fallback.

The maintainer also asked what happens when the mods have changed since the game was paused.
[Section 7](#7-mods-the-step-after) answers it.

## Sources

Nintendo's [Switch sleep mode](https://www.nintendo.com/my/support/switch/setting/play.html),
[suspend points](https://en-americas-support.nintendo.com/app/answers/detail/a_id/41233/~/how-to-create-a-suspend-point-in-nintendo-classics-games)
and [SNES Classic save warning](https://www.nintendo.co.jp/clvs/manuals/en_us/notice.html);
[Xbox Quick Resume](https://www.engadget.com/gaming/xbox/microsoft-will-finally-let-you-turn-off-quick-resume-for-individual-games-174639730.html);
RetroArch's [missed auto-save](https://github.com/libretro/RetroArch/issues/3432); DuckStation's
[version mismatch](https://github.com/stenzek/duckstation/issues/983); Ship of Harkinian's
[experimental states](https://github.com/HarbourMasters/Shipwright/pull/3095); and the
[Game Accessibility Guidelines](https://gameaccessibilityguidelines.com/provide-a-manual-save-feature/)
on saving at any time.
