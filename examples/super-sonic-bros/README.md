# Super Sonic Bros. — a platform fighter for Sonic 3 & Knuckles

A code mod for OpenGGF's JVM build: a Smash-style platform fighter for one to four players
(people or CPUs), played as a full-screen mod scene. Every fighter, stage, monitor, sound and
song comes from the player's own **Sonic 3 & Knuckles** ROM.

Everyone starts at **0%**. Hits add damage, and the more damage you carry the further every
hit launches you. Knock your rivals past the blast lines at the edges of the screen to KO them.

## Fighters

| Fighter | Weight | Style | Specials (neutral / side / up / down) |
| --- | --- | --- | --- |
| Sonic | 85 | Fast and slippery, strong back air and forward smash | Homing Attack / Spin Dash (hold to rev) / Spring Jump / Insta-Shield (reflects shots) |
| Tails | 78 | Featherweight, three jumps, long recovery | Dummy Ring Bomb / Propeller Dash / Flight (tap jump to flap) / Tail Tornado |
| Knuckles | 108 | Heavy hitter with a glide recovery | Maximum Heat (hold to charge, armoured) / Glide / Spiral Upper / Earthquake |
| Robotnik | 128 | Heaviest; floats in the Egg Mobile with three air jumps | Egg Bomb / Egg Missile / Overdrive Thrusters / Spike Mine |
| Mecha Sonic | 102 | Sonic's steel rival: heavier, harder hitting | Chest Laser / Mecha Blitz (hold to charge) / Jet Burst / Reflector Field |
| Egg Robo | 104 | Tall robot trooper, strong at range | Laser Blaster (pierces) / Rocket Punch / Jetpack / Overload (armoured burst) |
| Rhinobot | 92 | Fastest runner, low to the ground, all horn | Horn Charge (hold to charge) / Zig-Zag Dash / Spring Horn / Dust Kick |

Each fighter has a jab, three tilts, a dash attack, three chargeable smash attacks, five aerials,
four specials, a grab with pummel and four throws, and ledge and getup attacks. Sonic, Tails and
Knuckles use their own sprite sets and animation frames; Mecha Sonic and Rhinobot use their
boss and badnik sprites; Robotnik is his Egg Mobile with his head behind the dome, and Egg
Robo is assembled from body, legs and gun arm at the original child-object offsets. Robotnik's
wrecking ball, flames, bombs and missiles are drawn in code.

Four colour variants per fighter (Emerald, Shadow and Golden Sonic, Knuckles' 2P green...) let
the same fighter appear more than once.

## Stages

Ten stages, each a floating island carved from a real act: the floor line comes from the act's
collision, a little of the art standing on it is kept (grass, crystals, flowers) and the earth
beneath tapers into a shaded underside. A wall or backdrop behind the floor (Sandopolis's
dunes, Angel Island's jungle) is left out above the floor, so the ground is each piece's top,
and platforms are cut from level ground to match their flat collision. The zone's own parallax background and music play
behind it.

| Stage | Layout |
| --- | --- |
| Angel Island — Jungle Ledge | Floating platforms swing side to side; the top one dips under a rider |
| Hydrocity — Ruin Terrace | Twin platforms; the water rises after a geyser warning, then drains |
| Marble Garden — Hilltop Shrine | Two ledges and a platform swinging round a chained pivot |
| Carnival Night — Bumper Deck | Two lifts and two bumpers |
| IceCap — Crystal Shelf | Twin ledges bobbing up and down |
| Launch Base — Gantry Walk | One shuttle platform sliding across the stage |
| Mushroom Hill — Toadstool Glade | Two mushroom caps that throw fighters up, and a top platform |
| Sandopolis — Pyramid Steps | Low triple |
| Sky Sanctuary — Temple in the Clouds | Two bouncy clouds |
| Death Egg — Final Platform | Two floating pods rising and falling |

Every moving part is the zone's own object, drawn from its ROM art and moved the way the game
moves it (`StageLayouts` cites each routine): Angel Island's floating platforms and Launch
Base's and Death Egg's platforms follow the game's shared oscillators (`OscillateNumDo`),
Marble Garden's swinging platform turns one angle step a frame, Carnival Night's bumpers throw
at `$700` away from their centre, Mushroom Hill's caps squash for five frames then throw at
`$680` (more after a fast fall), and Sky Sanctuary's clouds hold a rider for seven frames on
the ROM's sink table. Hydrocity's water draws `Obj_HCZWaveSplash`'s surface, swaps everything
below the line (stage, background and sprites) to the act's underwater palette, and uses the
ROM's underwater speeds, gravity and jump. **Stage hazards** on the Rules page (on by default)
turns off the bumpers, bouncing platforms and water; the moving platforms stay.

## Classic

One player climbs a six-round ladder at a chosen difficulty (Easy to Intense, CPU levels 2 to
9, rising for the last two rounds): a rival hero on Angel Island, a badnik in Hydrocity, a
tag-team round with a CPU partner in Marble Garden, a two-on-one handicap in Carnival Night,
Mecha Sonic in Sky Sanctuary, and a three-on-one finale on the Death Egg. Each round opens with
its own card; losing offers a continue for 2000 points. Clearing records the hardest difficulty
beaten for that fighter and the high score, and plays the ending theme.

## Modes and rules

- **Stock** (1–9 lives): the last fighter, or team, with lives left wins.
- **Time** (1–10 minutes): +1 per KO, −1 per fall; ties go to **Sudden Death** at 300%.
- **Stamina** (50–300 HP): hit points instead of damage; reach zero and you are out.

The Rules page also sets monitor frequency (off, low, medium, high) and which monitors can
drop, team battle (red, blue, green) with optional friendly fire, up-to-jump, and a damage
ratio, and **Stage hazards** (bumpers, bouncing platforms and rising water). Rules are saved. Two rows switch the AI-generated example voices: **Fighter voices**
(off by default) lets the fighters say their win lines, and **Announcer voice** (on by default)
silences the announcer when off. Screens and the countdown keep their timing either way.

### Monitors

Monitors fall onto the stage; break one with any attack or projectile and its contents go to
whoever broke it.

| Monitor | Effect |
| --- | --- |
| Super Ring | Heals 15% (15 HP in stamina) |
| Flame Shield | Blocks one hit; +15% attack power while held |
| Bubble Shield | Blocks one hit; harder to launch while held |
| Thunder Shield | Blocks one hit; an extra mid-air jump |
| Invincibility | Eight seconds untouchable (with the invincibility theme) |
| Speed Shoes | Ten seconds of extra speed |
| Eggman | A trap: it explodes on whoever opens it |
| Super Emerald ("S") | Twelve seconds of Super form: invincible, faster, stronger (Sonic turns into Super Sonic, from his ROM sprites) |

## Controls

Press attack (or start) on any controller at the character screen to join. Two people can share
the keyboard.

| Action | Keyboard (arrows) | Keyboard (WASD) | Gamepad |
| --- | --- | --- | --- |
| Move | Arrow keys | W A S D | D-pad / left stick |
| Attack | Z (or comma) | F | X / Square |
| Special | X (or full stop) | G | B / Circle |
| Jump | C, Space (or slash) | H | A / Cross, Y / Triangle |
| Shield | V (or right Shift) | R | Shoulders and triggers |
| Pause | Enter | Q | Start |

- **Tilt attacks**: hold a direction (you walk for the first moment), then attack. **Smash
  attacks**: tap a direction and attack together; hold attack to charge (up to 40% more damage).
  Attack while running is the dash attack. With up-to-jump on, up + attack still comes out as
  the up smash.
- **Shield** blocks hits but shrinks as it takes them; a broken shield leaves you dizzy.
  Shield + attack grabs, shield + left/right rolls, shield + down dodges, and shield in the air
  air-dodges.
- **Tech**: press shield just before hitting the ground while tumbling to recover instantly.
- **Directional influence**: hold across your launch line to bend it by up to 15 degrees.
- **Ledges**: fall near the island's edge to catch it. Climb (toward the stage), jump, roll
  (shield) or attack from the ledge.
- Holding down on a platform drops through it.

The main menu's **Move List** shows every fighter's moves with their inputs, damage and frame
data, each played live against a training dummy.

Menus: up/down to choose, attack/jump/start to confirm, special to go back. On the character
screen move your cursor over a fighter and press attack; point at a panel's tab to add or
remove a CPU (or press Tab), at its arrows to change colour, CPU level (1–9) or team. The mouse
works as player 1's cursor.

## Balance

The simulation (`sonicbros.sim`) has no engine dependencies, so it runs thousands of
headless matches. Fighters were tuned against each other with level-9 CPUs, three stocks, on a
288-pixel island with Battlefield platforms: every fighter's overall win rate sits between
roughly 40% and 60%, self-destructs are rare, and average KOs land between 130% and 160%
(heavier fighters later). The CPU picks moves from their frame data (reach, startup, damage,
knockback) rather than from per-character scripts, so these numbers measure the characters,
not the AI. `BalanceTest` in `src/test` repeats a smaller version of the probe.

Knockback follows the familiar formula: `((p/10 + p·d/20) · 200/(w+100) · 1.4 + 18) · growth/100 + base`
for damage `d`, the target's percent `p` after the hit and weight `w`; launch speed is
0.059 px/frame per point, decaying by 0.085 px/frame², and hitstun is 0.4 frames per point.
Repeating the same move stales it (up to 45% weaker), and fresh moves get a 5% bonus.

## Voices

Both voice sets, the announcer and the fighters, are AI-generated example voices made with
Google's Gemini 3.8 Flash TTS through OpenRouter on 19 October 2026 (the announcer is the voice
"Charon"). Each set can be switched off on the Rules page: **Announcer voice** (on by default)
and **Fighter voices** (off by default). See [VOICES.md](VOICES.md#provenance-and-switches).

[VOICES.md](VOICES.md) is the voice brief: style prompts for the announcer and each fighter,
all 55 lines with their ids, when each plays, and the delivery format. The clips ship in
`src/main/resources/audio/voice`. The announcer is recorded dry; its dry masters are kept in
`voice-src/` (outside the jar), and `tools/bake_announcer.py` gives every line its arena sound
(a short hall, a 150 ms slapback, light saturation) and writes the shipped clips.

The game has one voice channel, like an arcade announcer: a line waits for the one before it to
finish speaking (`ui/VoiceChannel`), and the reverb tail rings on under the next line. The
speech length comes from the clip's `SPEECH_SAMPLES` Vorbis comment (written by the bake) and
the whole length from its Ogg pages; `ui/VoiceClips` reads both when the mod registers, and a clip
without the tag speaks for its whole length. A player's newer pick replaces their lines that have not
started yet, countdown and "Game!" calls drop anything still waiting, and a screen change drops
lines the old screen queued before it asked to leave. The countdown opens with a one-second
lead-in, the announcer's room to name the stage or call sudden death; a line still waiting when
the battle starts that could not finish before "Three!" is dropped, so the countdown's lines land
on its beats. A line the host does not start (no audio, or
the clip is unavailable) holds nothing. Fighter lines (`voice-*`) are dropped unless Fighter
voices is on (`ui/Settings`, off by default), and announcer lines (`ann-*`) are dropped when
Announcer voice is off (on by default). A dropped line never enters the channel, so nothing waits
for it. The manifest plays the
announcer at gain 0.631 (-4 dB) and the fighters at 0.668 (-3.5 dB).

## Select poses

When a player confirms a fighter on the character select screen, the fighter strikes a pose taken
from their own Sonic 3 & Knuckles animation data, frames and timings both (`content/SelectPose`
cites each script):

| Fighter | Pose | Then |
| --- | --- | --- |
| Sonic | act-clear finger wag (`AniSonic13`) | holds the raised finger |
| Knuckles | the shadow-boxing end of his wait animation (`AniKnuckles05`) | stands again |
| Robotnik | his laughing head (`AniRaw_RobotnikHead`) | keeps laughing |
| Mecha Sonic | the landing power-up before his Super form (`byte_7D5B6`) | holds the stance |
| Egg Robo | a laser shot (`loc_91756`) | stands once it leaves the panel |
| Rhinobot | the dust of his charge (`AniRaw_RhinobotChargeEffect`) | stands |

Taking the pick back cancels the pose, and a new pick starts it again. Tails has none: his
act-clear animation (`AniTails13`) is a fist-up hop rather than a finger wag. It is his victory
animation on the results screen instead.

## Records

`saves/mods/super-sonic-bros/records.txt` keeps matches played, your wins, and per fighter
picks, wins, KOs, falls and damage dealt; `rules.txt` keeps the last rules; `settings.txt` keeps
the Fighter voices and Announcer voice settings.

## Translate it

Player-facing menus, rules, move names, HUD callouts and help text live in
`src/main/resources/i18n/source/super-sonic-bros.arb` (English) and
`src/main/resources/i18n/locales/<tag>.arb` (all 19 OpenGGF languages), read through
`SceneContext.messages()`. `BigFont` and `Lettering` fall back to `SceneCanvas.text` whenever a
translated string uses characters outside Sonic 3 & Knuckles' ROM lettering. Recorded English
announcer and fighter voice clips stay as audio assets. Check or stamp edits with:

```bash
python3 tools/i18n/catalogs.py --root examples/super-sonic-bros/src/main/resources/i18n status
python3 tools/i18n/catalogs.py --root examples/super-sonic-bros/src/main/resources/i18n check --runtime
```

See [the translation guide](../../docs/guide/contributing/translations.md#translate-a-mod).

## Build and run

```bash
python3 examples/super-sonic-bros/build.py        # compile and package target/super-sonic-bros/super-sonic-bros.jar
python3 examples/super-sonic-bros/build.py --run  # ...then launch an unsandboxed dev session for trusted source
```

To play the packaged JAR as a player, open **Mods** on the game shelf, import
`target/super-sonic-bros/super-sonic-bros.jar` (or place it in `mods/` on
desktop), grant **Sonic 3 & Knuckles**, choose **Play** or **Try once**, and
choose **Start game**. Launching a mod session requires a matching
[isolation runtime](../../tools/mod-isolation/README.md), with no in-process
fallback. The mod lays out for the 400-pixel 16:9 view and switches to it while
it runs. See [Installing mods](../../docs/modding/installing-mods.md).

Debug commands for tests and the capture tool (`BrosScene.debugJump`): `title`, `menu`,
`rules`, `records`, `howto`, `select`, `stage`, `classic`, `moves:<fighter>[:<move>]`, and
`battle:<stage>:<fighter>[/c<level>],...[:stock3|time2|stamina150|items0..3|teams|super|seed<n>|log]`.
`seed<n>` fixes the match's random seed, so a capture reproduces exactly; `log` writes KOs,
monitor breaks and a damage line every second to the mod's storage as `matchlog.txt`, which
is how capture moments are found. For example

```bash
java -XstartOnFirstThread --enable-native-access=ALL-UNNAMED \
  -cp "target/test-classes:target/classes:$(cat target/test-classpath.txt)" \
  com.openggf.mods.code.ExampleModCapture --rom s3k.gen --mod examples/super-sonic-bros \
  --out /tmp/bros --jump "battle:0:sonic/c9,knuckles/c9,tails/c9,robotnik/c9:stock3:items2" --every 60
```

(`-XstartOnFirstThread` is for macOS only.)

## How it is built

- `sim` — the fight itself, free of engine and drawing code: `Fighter` (the state machine:
  running, jumping, attacks, shields, dodges, ledges, hitstun, grabs, respawn), `Move`/`Hit`
  (frame data), `Knockback`, `Projectile`, `Item` (monitors), `Arena` (island floor line,
  underside, platforms, blast lines), `Match` (hit resolution, KOs, modes and placements) and
  `Cpu`. A match is deterministic for a seed and inputs.
- `content` — `Roster` (the seven fighters' stats, poses and moves) and `Stages`.
- `view` — `StageCarver`/`StageBuilder` cut islands from `SceneLevelKit` blocks, `Art` and
  `FighterArt` decode and assemble the ROM sprites (with `Costumes` recolouring), `MatchView`
  draws the camera, effects and HUD, `BigFont` the lettering and `Gfx` the code-drawn props.
  `Lettering` loads the ROM's level-select, title-card and HUD-digit faces through
  `NativeLettering` and draws them at their native size.
- `input/Controls` turns two keyboard layouts and every gamepad into separate controllers.
- `ui` — the screens: title, main menu, Classic, rules, character select, stage select, battle
  (with pause), results, move list, records and how to play.

The mod's own tests (`src/test`) cover the simulation, the voice channel and the countdown's
voice timing without a ROM. `sim/StageGimmickTest` checks each stage mechanic: riders carried
by swinging and circling platforms without slipping, the oscillators against the engine's
`OscillationManager`, the floating platform's dip, the mushroom cap's and cloud's timing and
throw, the bumpers' throw, water speeds and its rise and drain, the hazards rule, and level-9
CPUs on every layout (they must meet the gimmick and not self-destruct). `view/StageArtTest` runs the ROM-backed checks when given
`-Ds3k.rom.path=<absolute path>` (skipped without it): island carving on every stage (no wall
texture or half-faded strip above a floor, no loose pixels, level platforms, standing art whole
or not at all), IceCap's bobbing ledges, the Egg Mobile portrait and pose facing. The engine's
scene test that drove the menus by keyboard was removed in the 2026-10 test-suite cut.

### Animation facing

Pose ids are raw mapping frames, not facing-normalized animations. `FighterArt` combines the
source art's direction, fighter facing and `Roster.FLIP`. Mecha Sonic's art faces left;
Rhinobot frame 3 faces right while 0–1 face left. Sonic/Knuckles wall hangs need explicit pose flips; forward and rear attacks must be checked
against the attacking limb, not inferred from the character's silhouette.
Full spin/dizzy sequences retain their intentional turns. Skids show the previous travel
orientation because the simulation has already accepted the new facing direction.

A multipart pose mirrors both its pixels and child offsets using the final draw flip. Small
flames are authored horizontally, so x-flip can aim fire/exhaust in either direction.
`view/StageArtTest#poseFacingAndMultipartOrigins` checks both facings with real ROM
art, including Super Sonic hangs, rear attacks, skid/lying poses and Egg Robo spin offsets.
