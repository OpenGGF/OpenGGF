# Typing of the Hedgehog — type to save South Island

A code mod for OpenGGF, after *The Typing of the Dead*, where on "3, 2, 1, START!"
Sonic runs through selected parts of a real stock act, stopping four times
on open ground where the zone's badniks come for him
carrying words. Type a word and Sonic homing-attacks its badnik. Type the rings that fly
when he is hit to win them back, and type Robotnik's weak points, taunts and trivia answers
to beat each zone's boss. A pulsing **GET READY** banner marks travel between fights.
It waits for the countdown and launch banner to clear, and yields to every fight, warning
and result banner. The HUD and hub fit both
320- and 400-pixel viewports. Freed animals use the current zone's own species and
ROM mapping frames.

Everything you see and hear from the games (zones, Sonic, badniks, bosses, monitors,
animals, explosions, score sprites, music and sound effects) comes from your own ROMs at
runtime. The jar holds code, text tables, an original pixel font and logo, and an original
generated voice cast: a B-movie announcer, Robotnik and Tails.

## Requirements

- An OpenGGF installation with a matching
  [isolation runtime](../../tools/mod-isolation/README.md) (or Java 25 for
  unsandboxed development runs).
- Any of your **Sonic 1**, **Sonic 2** or **Sonic 3 & Knuckles** ROMs, set up as for the
  stock games. Each game you own adds its chapter; the others stay locked.

## Build and run

```bash
examples/typing-of-the-hedgehog/play.sh             # build what changed and play
examples/typing-of-the-hedgehog/play.sh --fresh     # ...after deleting progress, records and settings
examples/typing-of-the-hedgehog/play.sh --rebuild   # ...forcing an engine rebuild
python3 examples/typing-of-the-hedgehog/build.py    # just compile and package target/examples/typing-of-the-hedgehog/typing-of-the-hedgehog.jar
python3 examples/typing-of-the-hedgehog/build.py --help # explicit ROM and matching engine/SDK paths
```

`play.sh` runs trusted local source unsandboxed through `ggfmod run`. To play
the packaged JAR as a player, open **Mods** on the game shelf, import
`target/examples/typing-of-the-hedgehog/typing-of-the-hedgehog.jar` (or place it
in `mods/` on desktop), grant the cartridge you want to play (or **All three
games** when you have all three), choose **Play** or **Try once**, and choose
**Start game**. Launching a mod session requires a matching
[isolation runtime](../../tools/mod-isolation/README.md), with no in-process
fallback. Once inside the session, pause through the player's pause menu and
choose **Typing controls**, then **Allow while focused**, so the isolated game
receives typed letters. Leave the session from the player's pause menu to return
to the ordinary game. See [Installing mods](../../docs/modding/installing-mods.md).
The mod plays at 400×224 (`WIDE_16_9`). Continuous rails are validated at that
width with stock object activation. Selected sections rehearse native terrain
movement in isolation and keep the stock world held during their encounters.

## How to play

Type the word on a badnik's plate. The first letter you type locks on to the most urgent
plate starting with it; the rest must follow. A wrong key is a miss and breaks your chain;
Backspace lets go of a locked word. Escape pauses (Resume, Retry the fight, Quit). The keys
light up on the keyboard Sonic wears as you type: gold for a hit, red for a miss.

- **Fights.** Sonic stops on open ground and the zone's badniks come in. Continuous
  courses convert the stock badniks already there first; selected sections use their
  prepared ROM-art cast. Each has its own move: rushers charge, divers swoop, shooters fire,
  segmented badniks bring a chain of words, orbiters shield a word behind smaller ones,
  surfacers pop up, armoured ones take two words. Each finished word sends Sonic on a homing
  attack: he curls up, strikes the badnik and bounces back to his spot. Clear the wave, and
  after a short celebration he spindashes on.
- **Rings.** Sonic carries rings as a buffer: a badnik that reaches him spills them as
  letter-rings you can type back before they fade. Hit with none, he loses a life and the
  fight starts again (with No-Fail he shrugs it off, rings refilled).
- **Monitors.** Some fights bring a monitor with a word: *shield*, *speed shoes* (slow
  motion), *invincible*, *super ring*, *extra life*. The Eggman monitor is a trap.
- **Rescues.** Freed animals carry a short word; typing it rescues them for points.
- **Bosses.** Green Hill 3, Final Zone, Emerald Hill 2 and Death Egg fight the game's own
  boss objects. Sonic walks into the stock arena and stands his ground while the boss runs its
  native routine: its art, animation, attacks and children, palette hit flash, hit sound,
  invulnerability window, hit count, explosions and escape. A completed word (phrase, talk-back
  or trivia answer) sends Sonic's homing strike at the boss's live attackable box, and the
  boss's own hit check decides whether it lands. While the boss is flashing after a hit,
  entering, escaping, off screen or otherwise not hittable by its own routine, Sonic holds
  his stance and leaps the moment it can be struck. Final Zone's Eggman is struck through his
  solid body as in the original. A hazard closing on Sonic raises a short dodge word: type it
  and he runs away from the boss's advance toward open arena, the way you would outrun the
  Death Egg Robot. When the attack is faster than his run or he has no room, he jumps in place
  and lands where he took off. He never passes through or behind the boss. Each boss attack
  raises one dodge word, and the next waits for the boss's own next attack. Between attacks he
  walks back to a spot on his side with room to retreat both ways. When the Death Egg Robot
  rises for its jet stomp, the dodge word charges a spindash and he rolls out from under it as it
  drops. Dodge words are three letters on stock bosses (3–5 letters on puppets) so you can react
  in time, and you can multiplex into a dodge word mid-phrase by typing its opening letter (your
  locked phrase parks with its progress saved and resumes automatically once the dodge finishes,
  is cancelled with Backspace, or expires). Miss the word and he loses rings. Hit counts
  are the boss's own: eight for each, and at Death Egg, Silver Sonic (eight) and then the Death
  Egg Robot (twelve). Talk-back speaks and displays the whole taunt while you echo a short clause
  or quotation. Acts without a forward rail, and Boss Rush, keep ROM-art puppet fights with
  typing attack windows, because they have no live stock boss to fight.
- **Scoring.** Kills chain into a multiplier; consecutive words typed with zero wrong
  characters and no Backspace across badniks, bosses, dodges and Typing School build a
  session-wide **PERFECT** combo that survives hits and pays a tier bonus every ten words
  (`PERFECT x10`, `x20`, …), with your best saved in your profile. The tally adds speed,
  accuracy, ring and perfect bonuses and grades the act S to E.

The menus take typed words too: type STORY, ARCADE, BOSS RUSH, ENDLESS, TYPING SCHOOL,
RECORDS or OPTIONS, or use the arrows and Enter. Leave the title alone for twenty seconds
and it plays a demo, typing by itself; any key returns.

## Modes

- **Story**: one chapter per game you own, one act per zone (the act holding its boss), in
  play order across a chapter map. Clearing an act opens it for Arcade and Boss Rush.
- **Arcade**: any cleared act, with a local top 10 per act and difficulty.
- **Boss Rush**: cleared bosses back to back; each win raises that boss's star level.
- **Endless**: one fight in a cleared zone with escalating waves.
- **Tails' Typing School**: home row, top row, bottom row (your layout's rows), numbers,
  capitals and punctuation lessons; Ring Rush, Sudden Death, Reflex, Long Words, Phrases and Boss
  Training drills graded A to E; a Final Exam once every drill is at C or better; and a
  per-key speed and accuracy map of your keyboard.
- **Records**: your best scores, grades and keys.
- **Options**: difficulty (Easy, Normal, Hard, Expert: enemy speed and word length), word
  lists mixed as you like (Standard, Sonic Lore, Tricky, and your own `words.txt` in the
  mod's save folder, one word or phrase per line), Capitals, Punctuation, No-Fail,
  Slow-Motion, VOICE: MEGA DRIVE (the engine renders the voice cast through a Mega
  Drive-style DAC), CLEAN, or OFF, and KEYBOARD (below).

## Your keyboard

Typing always scores the characters your operating system sends, so any layout types the
English words correctly. The keyboard guide (Tails' keyboard, the one on Sonic's back and the
next-key and Shift highlights) and the Typing School's row lessons follow your layout:

- **AUTO** (the default) reads your computer's layout and redraws the guide when you switch
  layouts. Where the layout cannot be read (some platforms, headless runs), AUTO guesses from
  OpenGGF's language: French AZERTY, German QWERTZ, Spanish, Italian, Portuguese, Brazilian
  ABNT2 or Japanese JIS, otherwise US QWERTY (UK QWERTY for British English). The first time
  it has to guess for a language other than English, the hub asks you to confirm the guess.
- **OPTIONS > KEYBOARD** picks a layout by hand: US or UK QWERTY, French AZERTY, German
  QWERTZ, Spanish, Italian, Portuguese, Brazilian ABNT2, Japanese JIS, Dvorak or Colemak.
- The row lessons use your board's rows: the home row is `qsdfghjklm` on AZERTY and
  `aoeuidhtns` on Dvorak. When a row cannot spell enough words, key groups such as
  `qsd lkj` fill the lesson. The per-key accuracy map keys on characters, so it stays right
  if you change layout.
- If your keyboard is typing another script (Cyrillic, Arabic, Thai, an input method's
  Chinese or Japanese...), a notice asks you to switch to a Latin layout. Those letters never
  count as misses.

## Translations

The player-visible UI — title, hub, menus, Options and keyboard layout names, the first-launch
keyboard confirm screen, non-Latin script notice, Tails' School lessons and speech bubbles,
in-game HUD, results and records — follows OpenGGF's language setting through an ARB catalog
under `src/main/resources/i18n/` (English source plus machine-draft translations for all 19
languages). The English words, drills, phrases and boss prompts you type stay in English so
typing practice and typed-text matching remain unchanged across languages.

## Acts

The story covers all 31 zone stops: seven in Sonic 1, eleven in Sonic 2 and thirteen in
Sonic 3 & Knuckles. Four retained courses traverse the stock act continuously:

| Game | Story stops | Continuous courses |
|---|---:|---|
| Sonic 1 | 7 | Green Hill 3; Final Zone (boss only) |
| Sonic 2 | 11 | Emerald Hill 2; Death Egg (boss only) |
| Sonic 3 & Knuckles | 13 | All use selected sections |

The other ground stages use shorter sections chosen from the loaded ROM terrain. Sonic
runs and brakes at four separate fights, then meets the zone's boss. Each section is
rehearsed through native movement and collision before it starts; fight delays, pause,
slow motion and retries preserve its continuation. Sky Chase is four airborne escort
waves on the native Tornado, and Doomsday is a flying finale with Super Sonic and the
ROM ship. Boss Rush lists stages with bosses; Endless lists stages with regular waves.

Selected sections hold the stock world while the isolated native player drives Sonic's
presentation. Their typed enemies and bosses use independent ROM-backed sprite sheets,
including boss art normally loaded near the end of an act. They do not certify a
continuous stock-start route or reproduce the stock boss's AI.

## How it is built

- **Selected sections.** `sections.txt` names each stage and its ground, escort or finale
  role. The ground selector finds real supported terrain and rehearses four arrivals plus
  the boss destination through native physics, using Stageplay's shared steering and
  braking policy. A route checkpoint travels with the combat checkpoint. ROM art is
  decoded into private sprite sheets and uses owned atlas space; native sheets and VRAM
  remain with the stock world. Stageplay's scoped scroll and palette presentation draws
  the held world at the current camera. The section gate completes every enabled stage through
  the real course, including pause, slow motion and retry; the art gate checks all 31 stops
  and rejects blank or incorrectly mapped frames.
- **Forward routes.** Each act's route (`rails/*.rail`) is a validated controller program
  (pad masks per row) that drives the stock act from a cold start: the spindash countdown
  (Sonic 1 runs in place to the ROM roll sound, then releases at top speed),
  the run, four or five fights and the boss arena. A bounded search over the headless engine
  builds it (`TypingHedgehogForwardRailBuilder`). It shares Stageplay's native movement,
  braking and stopping policy: authors can give ordered centre-coordinate destinations
  instead of planning individual button holds, and the search suggests braked fight stops.
  Stageplay keeps its scene qualification; this builder checks the continuous act, including
  every row for hurt, death,
  backtracking, native kills and long stationary/slow-roll stretches, and each fight site for
  open, near-flat ground. At a fight
  the course captures a checkpoint, converts the stock badniks on screen into typing targets
  and lets the world live on; when the wave is cleared it restores the checkpoint and removes
  the same badniks again, so the run continues exactly as authored however long the fight
  took. `TestTypingHedgehogRails` plays every shipped route through the real course, typed at
  once, held, retried and from another clock phase, and compares the native state.
- **Stock bosses.** On a continuous course the arena fight is the stock boss object
  (`GenuineBoss`). The course reads it through the Mod API: `CourseControl.bosses()` gives each
  live boss's position, remaining hits, defeat state and own attack window, and `CourseControl.touchBoxes()` gives
  the row's live touch boxes as boss, badnik or hazard. A landed homing strike calls
  `CourseControl.directAttack()`: for that row the held player meets the native touch response
  and solid contacts as an attacking free player would, so the boss's own hit routine runs
  (flash, sound, cooldown and count), while harmful contact cannot hurt him. The mod draws only
  its word plates, the HUD pips (read from the boss's count) and Sonic's homing path.
- **Puppets.** Typing badniks, effects and bosses are records in the course's stagehand,
  drawn by slotless auxiliary objects with the zone's ROM art; they never touch native
  object slots and stay out of rewind snapshots. The public `AuxiliaryObjectCollection`
  retains their presentation ownership, recreates missing puppets after checkpoint restores,
  and retires them through the original manager on removal or level replacement. The course
  calls it at presentation boundaries, including while the native world is held.
- **Cast and bosses as data.** `cast/<game>.txt` lists each zone's badniks with their stock
  art keys and ROM animation frames; `bosses/<game>.txt` builds each boss from ROM sprite
  parts per mood (idle, window open, lunge, hit, laugh, defeat, flee), with pendulums
  (Green Hill's wrecking ball), orbits (Metropolis's orb shield) and per-act minibosses.
  `TestTypingHedgehogArt{Sonic1,Sonic2,S3k}` load every route's act and fail on any frame
  the act cannot draw.
- **Frame controller.** The course is a Mod API `GameplayFrameController`: it supplies the
  native pad input from the rail, captures keyboard text, and draws the HUD and plates as
  screen-space fills in an original 5×9 font.

The design record, with the feasibility tests and rejected approaches, is
[docs/architecture/designs/2026-10-09-typing-of-the-hedgehog.md](../../docs/architecture/designs/2026-10-09-typing-of-the-hedgehog.md).
