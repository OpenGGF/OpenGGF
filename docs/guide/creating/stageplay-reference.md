# Stageplay reference

This page lists every screenplay field, editor command, key and limit. It is
for looking things up. To learn Stageplay, start with
[your first film](stageplay-first-film.md); for the terminal tools, see
[Stageplay from the terminal](stageplay-authoring.md).

It describes the **0.8.prerelease development line**. The screenplay is
version 8 and the saved scene (`.stageplay`) is version 10. OpenGGF 0.7 wrote
screenplay version 7 and scene version 9; both still load unchanged and are
saved in the current version. Older versions are rejected.

Every actor is **Live** (the game drives it) or **Posed** (you key it by hand).
Objects can also be **Held**: frozen and slid around. The saved files keep their
original spellings: a cast member's `"puppet": true` and the scene's `puppets`
list mean a Live player, and the object modes `FREE`, `PUPPET` and `POSE` mean
Live, Held and Posed.

- [Files](#files)
- [Screenplay format](#screenplay-format)
- [Actions for players](#actions-for-players)
- [Objects](#objects)
- [Props and holds](#props-and-holds)
- [Camera](#camera)
- [Dialogue, typing and styles](#dialogue-typing-and-styles)
- [Speaker voices](#speaker-voices)
- [Audio cues](#audio-cues)
- [Route motion](#route-motion)
- [In-engine editor commands and keys](#in-engine-editor-commands-and-keys)
- [OpenGGF Editor commands and keys](#openggf-editor-commands-and-keys)
- [Limits](#limits)

## Files

| File | What it is |
| --- | --- |
| `NAME.stageplay` | The saved scene. Both editors open and save it, the film exporter renders it and mods play it. JSON, at most 8 MiB. |
| `NAME.screenplay.json` | A screenplay: the same scene written shot by shot for people and scripts. It compiles to a `.stageplay` and a `.stageplay` decompiles back to it without loss. At most 32 MiB. |
| `*.png`, `*.wav`, `*.ogg`, `*.ogfproject` | Optional assets: dialogue decorations and portraits, [prop pictures](#props-and-holds), voice recordings and saved editor levels. Paths are relative to the scene's folder. |

Neither file contains ROM data. Every game picture and sound comes from the
ROMs you supply when the scene plays; prop pictures and the other optional
assets are your own files. Move a scene together with its folder so relative
asset paths keep working.

## Screenplay format

A screenplay is a JSON object. Unknown fields, duplicate fields, numbers
written as strings and anything after the closing brace are errors. All frames
are at 60 frames per second and start at zero.

### Top level

| Field | Required | Default | Meaning |
| --- | --- | --- | --- |
| `version` | yes | | Must be `7`. |
| `name` | yes | | Scene name, 1–256 printable characters. |
| `width`, `height` | no | `400`, `224` | Film size in pixels: width 160–1920, height 112–1080. |
| `cast` | yes | | Player characters ([cast](#cast)). Up to 32; may be empty. |
| `objectCast` | no | `[]` | Game objects ([objects](#objects)). |
| `props` | no | `[]` | Your own pictures ([props](#props-and-holds)). |
| `shots` | yes | | 1–129 shots, played in order. |
| `dialogueTypers` | no | `[]` | Reusable typing speeds ([typers](#typers)). |
| `dialogueSkins` | no | `[]` | Reusable panel styles ([styles](#styles)). |
| `voices` | no | `[]` | Speaker voice overrides ([voices](#speaker-voices)). |
| `order` | no | | Restores list order after a round trip ([order](#order)). |

The whole scene can be up to 36,000 frames (ten minutes).

### Cast

| Field | Required | Default | Meaning |
| --- | --- | --- | --- |
| `id` | yes | | Unique name used everywhere else in the screenplay. 1–64 letters, digits, `.`, `_` or `-`, starting with a letter or digit. |
| `name` | yes | | Name shown on dialogue panels. |
| `gameId` | yes | | `s1`, `s2` or `s3k`: the game the character comes from. |
| `character` | yes | | `sonic` (all games), `tails` (`s2`, `s3k`) or `knuckles` (`s3k`). |
| `puppet` | no | `true` | `true` for a **Live** player (moves with the game's physics; it can switch to Posed at a key), `false` for a player that is **Posed** throughout (you key every position). |
| `snapToFloor` | no | `true` | Live players only. At the start of each shot, attach the feet to a floor within 14 pixels. Turn it off for a deliberate fall. A hand-back from Posed never snaps. |
| `collisionPath` | no | `0` | Live players only. Terrain layer `0` or `1`. |
| `idle` | no | `true` | Live players only. `false` holds the standing frame while the player stands still, so the game's own wait and boredom animation (foot tap, look-back, lying down) never starts mid-line. Movement and actions are unchanged. |

A character from one game can appear in a set from another, for example Sonic
1's Sonic in Sonic 3 & Knuckles' Angel Island. Each character's game must have a
ROM available.

### Shots

| Field | Required | Default | Meaning |
| --- | --- | --- | --- |
| `id` | yes | | Unique shot name, 1–64 characters (`[a-zA-Z0-9][a-zA-Z0-9_.-]*`). Keep it short: it prefixes generated IDs. |
| `durationFrames` | yes | | Length of the shot, at least 1. |
| `set` | yes | | Where the shot takes place ([set](#set)). |
| `transition` | no | cut | How this shot begins. Not allowed on the first shot. |
| `camera` | yes | | Camera keys; the first must be at frame 0. |
| `actors` | no | | Keys for each player in this shot. |
| `actions` | no | | Actions for each Live player ([actions](#actions-for-players)). |
| `objects` | no | | Keys for each object role ([objects](#objects)). |
| `objectActions` | no | | Moves for each Held object. |
| `props` | no | | Keys for each prop ([props](#props-and-holds)). |
| `holds` | no | `[]` | Who carries what, from which frame ([holds](#holds)). |
| `worldCommands` | no | `[]` | Clear or remove objects. |
| `captions` | no | `[]` | On-screen text. |
| `dialogue` | no | `[]` | Spoken lines. |
| `audio` | no | `[]` | Music, sound effects and recordings. |
| `cameraEffects` | no | `[]` | Camera shake. |

Frames inside a shot are local: frame 0 is the shot's first frame. Every shot
starts a fresh copy of its level, with its own objects and rings, so each shot
is a new take of the world.

A cast member with no track in a shot is hidden for that shot. A track must
start at frame 0, and its keys must rise strictly and stay inside the shot.

#### Set

| Field | Required | Default | Meaning |
| --- | --- | --- | --- |
| `gameId` | yes | | `s1`, `s2` or `s3k`. |
| `zone`, `act` | yes | | Zero-based zone and act numbers (0–255). The `catalog` command lists them with their names. |
| `romSha1` | no | `""` | Optional lowercase SHA-1 of the exact ROM. |
| `levelProject` | no | `""` | Relative path to a saved editor level (`.ogfproject`) to use instead of the stock level. |

#### Transition

| Field | Required | Default | Meaning |
| --- | --- | --- | --- |
| `kind` | no | `CUT` | `CUT`, `FADE_BLACK`, `FADE_WHITE`, `WIPE_LEFT` or `WIPE_RIGHT`. |
| `durationFrames` | no | `0` | `0` for a cut; 2–600 for the others. |
| `id` | no | `SHOT.change` | Literal ID, kept through round trips. |

A fade or wipe is centred on the cut: half of it plays at the end of the
previous shot, the screen is fully covered at the cut, and the rest plays at the
start of the new shot. Transitions cannot overlap, and every transition must
finish before the scene ends.

### Player keys

| Field | Default | Meaning |
| --- | --- | --- |
| `frame` | (required) | Local frame. |
| `x`, `y` | `0`, `0` | Position of the character's centre in level pixels. |
| `facing` | `RIGHT` | `LEFT` or `RIGHT`, as seen on screen. |
| `visible` | `true` | Show or hide the character. |
| `animation` | `0` | Posed only: animation number. |
| `pose` | `-1` | Posed only: `-1` plays the animation; a number holds that sprite frame. |
| `scale` | `1` | Posed only: 0.01–64. |
| `interpolation` | `HOLD` (Live), `LINEAR` (Posed) | Posed only: `HOLD`, `LINEAR` or `SMOOTH`, from this key to the next. |
| `mode` | (none) | Live players only: `POSED` or `LIVE`. Switches the player at this key and stays in force until the next switch. |

A Live player's frame-0 key places it at the start of the shot. Later keys in
the same shot may only change `visible`; the game's physics owns position,
facing and animation. Write `facing`, never `flipX` (a screenplay with `flipX`
is rejected).

#### Switching between Live and Posed

A Live player can stop and be hand-keyed for a while, then return to the game:

- `"mode": "POSED"` on a key stops the game's physics at that frame. From
  there the player is shown from its keys, like a Posed actor, and the keys may
  set any position, animation, pose, scale and easing.
- `"mode": "LIVE"` on a later key hands the player back. Physics restarts from
  that key's position with zero speed. The game's own floor check decides on
  the next frame: at floor height the player lands; above it, it falls.

A player starts every scene Live. Actions cannot fall inside a Posed interval,
and a held button (jump, hover, crouch, look up) must be released before the
switch. A frozen input track cannot overlap a Posed interval. A route can be
planned from a hand-back as well as from a shot entry.

### Captions

| Field | Default | Meaning |
| --- | --- | --- |
| `startFrame`, `endFrame` | (required) | Shown from `startFrame` up to, but not including, `endFrame`. |
| `text` | (required) | Up to 4096 characters. |
| `x`, `y` | `12`, `12` | Screen position in film pixels. |
| `argb` | `-1` (white) | Colour as a signed 32-bit ARGB integer. |
| `id` | generated | Optional literal ID. |

A caption, dialogue line or shake starts inside its shot but may end in a later
shot; it is kept whole.

### Camera shake

| Field | Default | Meaning |
| --- | --- | --- |
| `startFrame`, `endFrame` | (required) | Shake from start up to, but not including, end. |
| `amplitudeX`, `amplitudeY` | (required) | Size in level pixels, 0–4096. |
| `frequency` | (required) | Shakes per second, above 0 and at most 30. |
| `seed` | `0` | Changes the pattern; the same seed always shakes the same way. |
| `id` | generated | Optional literal ID. |

Shake moves the picture only. It never moves the characters or the level's own
camera.

### World commands

| Field | Default | Meaning |
| --- | --- | --- |
| `frame` | (required) | Local frame; commands are kept in frame order. |
| `kind` | (required) | `CLEAR_BADNIKS`, `CLEAR_OBJECTS` or `REMOVE_OBJECT`. |
| `actorId` | `""` | `REMOVE_OBJECT` only: an object role to remove. |
| `target` | none | `REMOVE_OBJECT` only: a placed object, `{"layoutIndex":N,"objectId":N,"subtype":N}`. |
| `id` | generated | Optional literal ID. |

`CLEAR_BADNIKS` removes enemies; `CLEAR_OBJECTS` removes every placed object.
Neither removes rings, players or the players' own effects. `REMOVE_OBJECT`
needs exactly one of `actorId` or `target`. A cleared object does not come back
later in the shot; the next shot starts with the full level again.

### Order

`order` may contain `puppets` (actor IDs), `captions`, `audio`, `cameraEffects`
and `dialogue` (event IDs). Each list must name every ID of that kind exactly
once. Decompiling writes it when the saved order differs from the shot-by-shot
order; you rarely need to write it yourself.

### IDs

Every action, cue and command may carry a literal `id`. Without one, the
compiler generates an ID from the shot and position, such as `hello.dialogue0`.
IDs must be unique across the scene.

## Actions for players

The shot's `actions` maps each Live player's ID to a list of actions in frame
order. Actions are button presses for the character. They never move a
character directly, so a destination is an attempt, not a promise.

| `kind` | Extra fields | Effect |
| --- | --- | --- |
| `MOVE_TO` | `x`, `y`; `urgency` (default 0.5); optional `target`, `motion` | Walk or run toward a point. `urgency` (shown as **Effort**) is the share of top speed, above 0 and at most 1. `y` is checked on arrival; it does not make the character climb. |
| `STOP` | | Brake to a stop. |
| `JUMP` | `holdFrames` (default 12, 1–60) | Press jump and hold it; a longer hold jumps higher. |
| `WAIT` | `condition`, `timeoutFrames` (1–36,000); optional `target` | Hold back the following actions until the condition is met or the time runs out. |
| `RELEASE` | | Let go of the ability button and brake. |
| `CROUCH` | `holdFrames` (1–3600) | Hold down. |
| `LOOK_UP` | `holdFrames` (1–3600) | Hold up. |
| `ROLL` | | Roll from a run. |
| `FLY_TO` | like `MOVE_TO` | Sonic 3 & Knuckles Tails only: fly toward a point. |
| `HOVER` | `holdFrames` (1–3600) | Sonic 3 & Knuckles Tails only: keep flying in place. |
| `GLIDE_TO` | like `MOVE_TO` | Sonic 3 & Knuckles Knuckles only: glide toward a point. |
| `SPINDASH` | like `MOVE_TO`; `holdFrames` must be 24 | Charge and release a spin dash. Written by the route planner. |
| `FACE_LEFT`, `FACE_RIGHT` | | Turn left or right. A player still sliding the other way keeps pressing, which brakes it as the game does, and turns once the slide is spent. Written by the route planner; you may also write them. |
| `GESTURE` | `gesture`, `holdFrames` (1–3600) | Show a named pose or animation from the character's own ROM animations for the hold, then return to normal Live control. The player gets no buttons during the hold. `catalog --character` lists the names. |

Rules:

- Two movement actions cannot share a frame; a movement and a jump can.
- Two jumps need at least one released frame between them.
- No other action of the same player may start inside a `GESTURE` hold, and the
  hold must end inside the shot and before a switch to Posed.
- A jump, hover, crouch or look-up hold cannot cross into the next shot.
- Every shot resets the cast to their frame-0 keys and forgets earlier actions.
- Braking in the air turns the character, as holding a direction in the air
  always does in the games. When an arrival or stop brakes in the air, the
  character turns back to face the way it travelled as soon as it stands still,
  unless a later action has chosen a direction.

`WAIT` conditions: `ARRIVED`, `ON_OBJECT`, `GROUNDED`, `AIRBORNE`, `HURT`,
`RECOVERED`, `RING_COLLECTED` and `TARGET_AVAILABLE`. A timed-out wait lets the
following actions run; it never moves the character to make the condition
true.

### Object targets

`MOVE_TO`, `FLY_TO`, `GLIDE_TO` and `WAIT` can aim at a placed object, such as a
moving platform, instead of a fixed point:

```json
"target": {"layoutIndex": 179, "objectId": 74, "subtype": 1, "offsetX": 0, "offsetY": -33}
```

`layoutIndex`, `objectId` and `subtype` identify the placement in the level's
object list; the `level` command prints them. The offset is added to the
object's position every frame, so the target follows a moving platform.
`TARGET_AVAILABLE` requires a target. A target that has not loaded yet reports
`NOT_ACTIVE`; one that has been destroyed reports `DESPAWNED`.

## Objects

`objectCast` declares objects from any of the three games:

| Field | Required | Default | Meaning |
| --- | --- | --- | --- |
| `id`, `name` | yes | | As for players. |
| `gameId` | yes | | `s1`, `s2` or `s3k`. |
| `zone`, `act` | no | `0`, `0` | The level the object comes from. |
| `objectId` | yes | | The game's object number, 0–255. |
| `subtype` | no | `0` | The object's subtype, 0–255. |
| `layoutIndex` | no | `-1` | `-1` adds a new object; a number takes over the object already placed at that index in the level. |
| `sourceKind` | no | `LAYOUT_OBJECT` | `RELEASED_ANIMAL` casts the animal freed from a destroyed badnik (`objectId` and `subtype` 0, `layoutIndex` -1). |

Each shot's `objects` maps role IDs to keys:

| Field | Default | Meaning |
| --- | --- | --- |
| `frame` | (required) | Local frame. |
| `x`, `y` | `0`, `0` | Position in level pixels. |
| `mode` | `FREE` | `FREE` is **Live**: the object runs its own behaviour. `PUPPET` is **Held**: frozen so you can move it with `objectActions`. `POSE` is **Posed**: placed with its frame exactly at each key. |
| `facing` | `RIGHT` | `LEFT` or `RIGHT`, as seen on screen. |
| `visible` | `true` | Show or hide it. |
| `animation`, `pose` | `0`, `-1` | Animation, or a held sprite frame (`pose` ≥ 0). Live keys must keep the defaults; use the cast `idle` switch and `GESTURE` actions instead. In the compiled scene those set the Live keys' pair to `5`, `0` (idle held) or the gesture's script and first entry. |
| `interpolation` | `HOLD` (Live), `LINEAR` (others) | Live keys must use `HOLD`. |
| `parts` | `[]` | Frames for individual parts of a multi-part object: `{"partId":"root/0","animation":0,"pose":0}`. |

Live keys inside a shot must keep the shot's first position and facing: a Live
object goes where its own behaviour takes it. Some bosses always appear at
their arena position; their keys show **Live: native arena position, anchor
ignored**. An object placed from a level (`layoutIndex` ≥ 0) can only appear in
its own level.

In Hidden Palace (`s3k`, zone 22, act 1), a new Live Cutscene Knuckles
(object 130, subtype 40) at his post-fight position (5664, 940) starts the
Master Emerald theft. Keep one Live Master Emerald (object 176) at the altar
(5696, 832). The ship, crane and sparks run on their own. Frame the altar
and follow the ship to the right with camera keys. Stageplay skips the player
lock and camera pan from the fight. Taking over the level placement still
starts the duel.

`objectActions` move Held objects:

| `kind` | Fields | Effect |
| --- | --- | --- |
| `MOVE_TO` | `x`, `y` (required), `speed` (default 1, pixels per frame) | Slide the object's picture toward a point. |
| `STOP` | | Stop sliding. |

An object action needs a visible Held key at or before its frame. Object
actions rise strictly by frame. Sliding is visual: the object's own behaviour,
contact damage and effects stay off while it is Held or Posed.

## Props and holds

A **prop** is a picture of your own, such as an instrument, a sign or a parcel,
drawn into the scene the way the game draws its sprites: as 8×8 tiles on one
16-colour palette line, in a display list, with the same tile priority and
foreground occlusion. A **hold** makes a player or object carry a prop or an
object role: the item follows the holder's position and facing every frame,
including a Live player's own physics, until another hold hands it over or
drops it.

Declare props at the top level:

```json
"props": [
  {"id": "sitar", "name": "Sitar", "picture": "props/sitar.png",
   "frameWidth": 48, "frameHeight": 32, "originX": 24, "originY": 9}
]
```

| Field | Required | Default | Meaning |
| --- | --- | --- | --- |
| `id`, `name` | yes | | As for players. The ID must not repeat any other ID in the scene. |
| `picture` | yes | | A PNG, relative to the scene's folder. |
| `frameWidth`, `frameHeight` | yes | | Size of one frame, 1–256. The picture is cut into equal frames, read left to right, then top to bottom. |
| `originX`, `originY` | no | `0`, `0` | The point in each frame that sits at the prop's position (and that a holder's offset moves). |
| `frameDelay` | no | `8` | Frames each picture frame shows when the prop animates, 1–128. |
| `bucket` | no | `3` | Display list 0–7 when nobody holds it; 0 is in front. Players use 2. |
| `highPriority` | no | `false` | Draw in front of high-priority level tiles when nobody holds it. |

The picture may be up to 1024 pixels on a side with at most 256 frames. Every
pixel must be fully opaque or fully transparent, and the opaque pixels may use
at most 15 colours, because the picture becomes one native palette line.

Each shot's `props` maps prop IDs to keys. Every prop needs a key at frame 0 of
the first shot; later shots may add keys:

| Field | Default | Meaning |
| --- | --- | --- |
| `frame` | (required) | Local frame. |
| `x`, `y` | `0`, `0` | Position in level pixels while nobody holds it. |
| `facing` | `RIGHT` | While held, `RIGHT` faces the same way as the holder and `LEFT` faces against it. |
| `visible` | `true` | Show or hide it, held or not. |
| `pose` | `-1` | `-1` loops through the picture's frames; 0 or more shows that frame only. |
| `interpolation` | `LINEAR` | `HOLD`, `LINEAR` or `SMOOTH` towards the next key. |

### Holds

Each shot's `holds` lists who carries what:

```json
"holds": [
  {"frame": 0, "item": "sitar", "holder": "sonic", "offsetX": 7, "offsetY": 4, "layer": "FRONT"},
  {"frame": 240, "item": "sitar", "holder": "tails", "offsetX": 7, "offsetY": 4},
  {"frame": 400, "item": "sitar", "holder": ""}
]
```

| Field | Default | Meaning |
| --- | --- | --- |
| `id` | `SHOT.holdN` | Optional ID. |
| `frame` | (required) | Local frame the hold starts. |
| `item` | (required) | A prop or an object role. |
| `holder` | (required) | A player or object role. An empty holder drops the item. |
| `offsetX`, `offsetY` | `0`, `0` | Where the item's origin sits, from the holder's centre, for a holder facing right. A holder facing left mirrors it. |
| `layer` | `FRONT` | `FRONT` draws the item one display list in front of the holder, `BEHIND` one behind. The item takes the holder's tile priority, so the level's foreground covers both alike. |

A later hold of the same item hands it to another holder. A drop leaves it where
it was last carried until its next key or hold. An item can't hold anything,
and an object role is never Live while held: give it a Held or Posed key at or
before the hold. Each new shot starts a fresh level, so a dropped item returns
to its keys there.

A held item goes with its holder. While the holder is hidden or not there yet,
the item is hidden too. If the world removes the holder (a remove or clear
command), the item stays hidden at the spot it was last carried until a later
hold hands it to someone else, or a drop leaves it there in view.

Two props can share one picture: hold a neck BEHIND and a body FRONT on the same
holder to put a hand between them.

What holds don't do yet: the item doesn't bob with the holder's run cycle or
tilt on slopes. A Posed player is drawn over the level as a picture, so its
item can't sort between it and the level.

**Older engines and Java playback.** A scene with props or holds won't open in
OpenGGF before this change; scenes without them save exactly as before. Mods
play props when they register the scene by its asset path
(`StageplayPlayback.register`, `StageplayCutscene.load`). A `StageplayDocument`
built or held in Java carries no props: playing one read from a scene that has
them logs a warning and shows the film without them.

## Camera

| Field | Default | Meaning |
| --- | --- | --- |
| `frame` | (required) | Local frame. |
| `x`, `y` | (required) | Top-left corner of the view in level pixels. |
| `zoom` | `1` | 0.05–64; 2 shows the level twice as large. |
| `interpolation` | `LINEAR` | `HOLD`, `LINEAR` or `SMOOTH`, from this key to the next. |
| `follow` | none | Follow one or more Live players (below). |

The camera moves the centre of the view between keys, so two keys with the same
centre and different zoom make a straight push-in. The picture is clamped to the
level's edges.

`follow`:

| Field | Default | Meaning |
| --- | --- | --- |
| `actors` | `[]` | Live player IDs to keep in frame. Several actors are framed together. |
| `deadZoneX`, `deadZoneY` | `0`, `0` | How far the subject can move before the camera follows (0–960, 0–540). |
| `lookAhead` | `0` | Lead in the direction of travel, 0–60. |
| `smoothing` | `1` | 0.001–1; smaller is softer. |
| `offsetX`, `offsetY` | `0`, `0` | Shift of the framing. |

A followed actor must be a Live player that is visible somewhere in the same shot.

## Dialogue, typing and styles

### Dialogue lines

| Field | Default | Meaning |
| --- | --- | --- |
| `startFrame`, `endFrame` | (required) | The line's panel is shown from start up to, but not including, end. |
| `text` | (required) | 1–4096 characters. Line breaks are allowed. |
| `speakerActor` | `""` | A player or object role ID. The panel shows its name and points at it. |
| `speakerName` | `""` | A name to show instead, or the name of an offscreen speaker. One of the two speaker fields is required. |
| `typerId`, `skinId` | `""` | A typer and style from the top level; empty uses the built-in ones. |
| `x`, `y` | `12`, `12` | Panel position in film pixels. |
| `width`, `height` | film width − 24, min(70, film height − 24) | Panel size: width 80–1920, height 36–1080. |
| `portraitAsset` | `""` | Optional PNG drawn in a 32×32 area beside the text. |
| `revealFrames` | `[]` | Hand timing: one frame offset per character, never decreasing, all before the line ends. |
| `id` | generated | Optional literal ID. |

The panel must fit inside the film and hold all of the wrapped text, or the
scene is rejected. Text is wrapped once before it types, so words never jump.
The whole line must finish typing before `endFrame`.

### Typers

| Field | Default | Meaning |
| --- | --- | --- |
| `id` | (required) | Name used by `typerId`. |
| `framesPerGrapheme` | `2` | Frames per character, 0–30; 0 shows the whole line at once. |
| `punctuationPauseFrames` | `6` | Extra pause after punctuation, 0–120. |
| `spacePauseFrames` | `0` | Extra pause after a space, 0–120. |

### Styles

| Field | Default | Meaning |
| --- | --- | --- |
| `id` | (required) | Name used by `skinId`. |
| `textArgb` | `-593700` | Text colour. |
| `nameArgb` | `-11172` | Speaker name colour. |
| `panelArgb` | `-15722457` | Panel fill. |
| `borderArgb` | `-7826009` | Panel border. |
| `padding` | `6` | Inner margin, 4–32. |
| `decorationAsset` | `""` | Optional PNG drawn as a nine-slice frame around the panel. |
| `decorationBorder` | `0` | Width of the PNG's corners and edges in its own pixels, 0–64. |
| `pointer` | `true` | Draw the tail that points at the speaker. |
| `font` | `""` | `""` uses the scene font. `s2-menu` or `s3k-menu` uses that game's level-select capitals, read from its ROM. |

A menu font needs its game's ROM. Its lowercase letters draw as capitals in
8-pixel cells, with rows 10 pixels apart under a 12-pixel name row. Characters
the font lacks, such as `,` `!` `?` and `'`, draw in the scene font in their own
10-pixel cell. Wrapping and the overflow check use these widths, so the text
always fits inside the panel.

Colours are signed 32-bit ARGB integers, so opaque white is `-1`. A scene may
have up to 64 typers and 64 styles. PNGs may be at most 1024×1024 each and
four million pixels in total per scene.

## Speaker voices

Every speaker makes short game-chip sounds as their text appears, unless you
turn them off. Defaults:

| Speaker | Default voice | Tone, blip on | Pitch | Variation | Length | Level |
| --- | --- | --- | --- | --- | --- | --- |
| Sonic | Soft Cool | Hollow, word | 67 | 2 | 7 | 80 |
| Tails | Workshop | Buzz, letter | 79 | 2 | 2 | 70 |
| Knuckles | Red Rattle | Buzz, letter | 62 | 2 | 3 | 78 |
| Motobug | Patrol Buzz | Buzz, word | 69 | 4 | 8 | 80 |
| Buzz Bomber | Wing Chime | Chime, letter | 75 | 4 | 3 | 80 |
| Bosses | | Hollow, word | 48 | 3 | 11 | 90 |
| Offscreen names | | Square | 64 | 2 | 7 | 75 |

Other objects get a voice derived from their object number. Renaming a role
does not change its voice.

The fifteen presets, for any speaker:

| Origin | Preset | Tone, blip on | Pitch / variation / length / level |
| --- | --- | --- | --- |
| Sonic | Blue Spark | Square, word | 72 / 5 / 5 / 80 |
| Sonic | Soft Cool | Hollow, word | 67 / 2 / 7 / 80 |
| Sonic | Speed Talk | Square, letter | 76 / 4 / 2 / 74 |
| Tails | Twin Chime | Chime, letter | 84 / 3 / 2 / 72 |
| Tails | Warm Pips | Square, word | 77 / 3 / 6 / 80 |
| Tails | Workshop | Buzz, letter | 79 / 2 / 2 / 70 |
| Knuckles | Stone Hollow | Hollow, word | 55 / 2 / 8 / 88 |
| Knuckles | Blunt Square | Square, word | 57 / 1 / 9 / 88 |
| Knuckles | Red Rattle | Buzz, letter | 62 / 2 / 3 / 78 |
| Motobug | Patrol Buzz | Buzz, word | 69 / 4 / 8 / 80 |
| Motobug | Little Square | Square, word | 69 / 4 / 8 / 80 |
| Motobug | Rusty Low | Hollow, word | 57 / 3 / 10 / 84 |
| Buzz Bomber | Wing Chime | Chime, letter | 75 / 4 / 3 / 80 |
| Buzz Bomber | Radio Buzz | Buzz, word | 78 / 5 / 5 / 80 |
| Buzz Bomber | Deadpan | Hollow, word | 62 / 1 / 8 / 84 |

A preset copies its values into the scene; the screenplay stores the values,
not the preset's name.

A `voices` entry overrides one speaker for the whole scene:

| Field | Default | Meaning |
| --- | --- | --- |
| `speakerActor` or `speakerName` | | Exactly one: a cast ID, or an offscreen name (matched exactly). |
| `tone` | `SQUARE` | `OFF`, `SQUARE`, `CHIME` (octave), `HOLLOW` (open fifth) or `BUZZ` (chip noise). |
| `rhythm` | `WORD` | `WORD` makes one blip per word, `LETTER` one per letter. |
| `pitch` | `72` | MIDI note 48–96 (C3–C7). |
| `variation` | `4` | Random-but-repeatable pitch spread in semitones, 0–12. |
| `lengthFrames` | `6` | Longest blip, 1–18 frames. |
| `level` | `80` | Volume, 0–100. |

An override uses these defaults for any field you leave out; it does not mix
with the character's default voice. Remove the override to return to the
default. Punctuation and spaces are silent.

## Audio cues

| Field | Default | Meaning |
| --- | --- | --- |
| `frame` | (required) | Local frame. |
| `kind` | (required) | `ROM_MUSIC`, `ROM_SFX`, `VOICE` or `MUSIC_STOP`. |
| `gameId` | the shot's game | Game whose music or sound to play. |
| `soundId` | `0` | `ROM_MUSIC` and `ROM_SFX`: the game's own request number, in decimal. |
| `music` | | `ROM_MUSIC` only, instead of `soundId`: a song name such as `"EMERALD_HILL"` or its title, `"Emerald Hill Zone"` (any letter case). |
| `asset` | `""` | `VOICE` only: relative path to a WAV or Ogg file. |
| `gain` | `1` | `VOICE` only: 0–1. Music and sound effects must use 1. |
| `id` | generated | Optional literal ID. |

Sound numbers are the shipped game's own request numbers, as in its
disassembly: Sonic 2's Emerald Hill is `$82`, written `130`. Sonic 1's music runs
from `$81` (Green Hill, `129`). Sonic 3 & Knuckles uses the combined game's
soundtrack, from `$01` (Angel Island Act 1); its S&K credits are `$DC` (`220`).
A `music` name compiles to the same number, and saved scenes and exported
screenplays always store the number. A cue cannot have both `music` and
`soundId`.

The `catalog` command lists every song's name, title and number for its game,
and every zone with the number of its own music (`musicId`). In the editors, the
**Music** and **Sound** lists show each name with its number in hexadecimal,
such as **Emerald Hill ($82)**; **F2** accepts an exact decimal number. A scene that contains any music or music-stop cue switches off the
level's automatic music while it plays. Cues play only when playback passes
them, never when you seek. Voice recordings are limited per clip, and a scene's
decoded recordings may total at most 64 MiB.

## Route motion

A route planned in either editor, or with the `route` command, stores its
settings on the `MOVE_TO` it writes:

```json
"motion": {"startingAction": "WALK", "travelSpeed": "WALK",
           "endingAction": "GENTLE_STOP", "endingFacing": "INHERIT"}
```

| Field | Values (editor label) | Planner default |
| --- | --- | --- |
| `startingAction` | `WALK` (Walk), `JUMP` (Jump), `SPINDASH` (Spindash) | `WALK` |
| `travelSpeed` | `WALK` (Walk), `RUN` (Run) | `WALK` |
| `endingAction` | `GENTLE_STOP` (Gentle), `HARD_STOP` (Hard), `OVERSHOOT` (Overshoot) | `GENTLE_STOP` |
| `endingFacing` | `INHERIT` (Keep), `LEFT` (Left), `RIGHT` (Right) | `INHERIT` |

A hand-written `MOVE_TO` without `motion` behaves like `WALK`, `RUN`,
`HARD_STOP`, `INHERIT`. `SPINDASH` requires `RUN`. Walk caps the character at a
stroll of 1.5 pixels per frame; Run uses the character's real top speed.

## In-engine editor commands and keys

Open the in-engine editor with **F4** from the level editor. Its panel has
three pages: **Cast**, **Keys / cues** and **Commands**.

![The in-engine Stageplay workspace: the film preview on the left, the Cast page on the right and the timeline along the bottom.](images/stageplay/hud-workspace.png)

### Keys

| Key | Controller | Action |
| --- | --- | --- |
| F4 | | Return to the level editor. |
| Left / Right | D-pad left / right | Step one frame; with Shift, 60 frames. |
| Home / End | | First / last frame. |
| Up / Down | D-pad up / down | Choose a row. |
| Enter | A | Open the chosen row. |
| Space | | Play / pause. |
| Tab | View | Switch between **Cast** and **Keys / cues**. |
| F1 | Start | Open **Commands**. |
| K | X | Direct the selected actor: the action menu while it is Live, a key (or the Live/Posed switch menu) while it is Posed. In camera mode: capture a camera key. |
| R | | Record an actor take; in camera mode, a camera take. |
| C | | Camera mode on / off. |
| | Y | Add actor. |
| | LB / RB | Previous / next cast member. |
| Ctrl+S, Ctrl+Z, Ctrl+Y | | Save, undo, redo. |
| Esc | B | Leave camera mode, close **Commands**, or leave Stageplay. |

The **Stop** button stops playback and returns to frame 0.

The prompt bar along the bottom names the current mode in a chip (**CAMERA**,
**REC CAMERA TAKE**, **REC POSED TAKE**, **REC LIVE TAKE**, **FRACTIONAL ZOOM**,
**COMMANDS**; plain directing leaves the bar to its keys at the smallest window) and
shows the keys that act in that mode, or the pad buttons after a controller press.
Panel buttons and **Commands** rows show their keyboard shortcut as a key cap.

Camera mode: WASD or arrow keys pan (Shift pans faster), Q and E step the zoom
through whole numbers from 1 to 64, K captures a key and R records a camera
take. To zoom below 1, type the zoom in the **Camera key** form.

Recording a take: in a Live take, A and D move, S brakes and W jumps. In a
Posed take, WASD moves the actor 2 pixels per frame; a Live player that is Posed
at the playhead records a Posed take up to its next hand-back. Space or Esc ends the take,
which undoes as one step.

### Forms

| Key | Action |
| --- | --- |
| Up / Down | Move between rows. |
| Left / Right | Change a choice. |
| Enter | Edit a value. On a **Position** or **Column** row, open the position picker. On **Advanced**, open or close the section. |
| F2 | Type a value instead of picking it. A position accepts `X, Y`. |
| F1 | Full help, ranges and error details. |
| Esc | Close. |

### Position picker

![The position picker: a yellow crosshair over Emerald Hill with the tag "320, 600 Snap 633" and a yellow floor line below it.](images/stageplay/position-picker.png)

| Key | Controller | Action |
| --- | --- | --- |
| Arrow keys | D-pad or left stick | Move the crosshair; it speeds up while held. The view follows. |
| Shift | RB | Move one pixel at a time. |
| S | X | Floor snap on / off. |
| Enter | Start or A | Use this point. |
| Esc | Back | Cancel. |

Placement pickers start with floor snap on; the camera framing picker starts
with it off. The tag shows the position and `Snap Y` (the floor it will snap to), `Snap
off` or `No floor`. Picking only fills in the form; the change happens when you
apply the form.

### Commands

![The Commands page listing New scene, Open scene, Import screenplay, Export screenplay and Save with its Ctrl S key cap, "1 / 37" below, and a COMMANDS chip with Up / Down, Enter and Esc key caps in the prompt bar.](images/stageplay/hud-commands.png)

| Command | What it does |
| --- | --- |
| New scene, Open scene, Save, Save as | Scene files. Unsaved changes ask **Save and continue**, **Discard scene changes** or **Keep editing**. |
| Import screenplay, Export screenplay | Open a screenplay as a new unsaved scene, or write the scene as a screenplay. Export does not change the save state or undo history. |
| Scene / set | **Scene and set** form: name, length, game, zone, act. Advanced: width, height, ROM identity, level project. |
| Film format presets | Widescreen 16:9 (384×216), Native (320×224), HD 16:9 (1280×720) or Custom. |
| Add actor, Actor properties, Remove actor | Name, character, **Mode** (`LIVE` or `POSED`) and starting position. Advanced: game, **Start on floor**, collision path. |
| Direct actor / set key | Live: the **Direct** menu (below). Posed: the **Actor key** form; for a Live player that is Posed at the playhead, a menu with **Edit posed key**, **Hand back to Live here** and **Remove mode switch here**. |
| Remove actor key / action | Delete the key or action at the playhead. |
| Live actions | The **Direct** menu for the selected Live player. |
| Plan route | Find a route under the game's physics ([route motion](#route-motion)). |
| Place on floor | Find floors in a column for the selected actor or object. |
| ROM object cast / clear | The **Object cast** menu: add, take over or direct objects; Clear badniks; Clear objects; world commands. |
| Direct camera (`C`), Capture camera key (`K`), Camera keys, Record camera take (`R`) | Camera direction. **Camera keys** also captures 1×–4× pixel framing. |
| Camera shake / quake | Shake intervals. |
| Scene changes / transitions | Shot changes with their transition and set. |
| Captions, Dialogue lines, Dialogue typers, Dialogue decorations, Speaker voice | Text, speech and voices. |
| Audio cues | Music, sound effects, recordings and music stops. |
| Record actor take (`R`) | Record a take from the keyboard. |
| Play / pause, Stop, Undo, Redo | Playback and history. |
| Export film | Save, then render a lossless MKV in a separate process. |
| Direction details | Full status, preview problems and route diagnostics. |
| Level editor | Return to the level editor. |

The **Direct** menu for a Live player offers **Move to destination**, **Jump**,
**Stop / brake**, **Wait**, **Release**, **Crouch**, **Look Up** and **Roll**,
plus **Fly toward target** and **Hover (bounded)** for Sonic 3 & Knuckles
Tails and **Glide toward target** for Sonic 3 & Knuckles Knuckles. **Place
actor** sets where the actor starts the shot and which way it faces;
**Actor visibility** hides or shows it at the playhead. Each existing action is
listed below these, with **Edit** and **Delete**. Last come **Switch to Posed
here**, which stops the game's physics at the playhead and starts a posed key
from where the player is, and, on a switch frame, **Remove mode switch here**.

## OpenGGF Editor commands and keys

The [OpenGGF Editor](https://github.com/OpenGGF/OpenGGF-Editor) desktop app
shows the same scene in docked panels: **Cast** on the left, the preview in the
middle, **Direction** on the right and **Timeline** at the bottom. Its menus
are **File**, **Edit**, **Direct** and **View**, and every form is the same as
in the in-engine editor.

![OpenGGF Editor's Stageplay workspace: menus and toolbar at the top, Cast on the left, the preview in the middle, Direction on the right and the timeline below.](images/stageplay/desktop-workspace.png)

| Key | Action |
| --- | --- |
| F4 | Switch between the level editor and Stageplay. |
| Space | Play / pause. |
| Left / Right | Step one frame; with Shift, 60 frames. |
| Home / End | First / last frame. |
| C | Camera mode on / off. Esc also leaves it. |
| K | Set an actor key, or capture a camera key in camera mode. |
| R | Record an actor take, or a camera take in camera mode. Space or Esc ends it. |
| Delete | Delete the key or action. |
| Ctrl+S / Ctrl+Shift+S | Save / Save as. |
| Ctrl+Z / Ctrl+Y (or Ctrl+Shift+Z) | Undo / redo. |
| F1 | **Stageplay commands**: a searchable list of every command. Inside a form, F1 shows help. |

Cmd works in place of Ctrl on macOS. **View → Reset panel layout** restores the
panels.

In a form, Tab moves between fields, Enter applies and Esc closes. Position
fields have a **Pick** button: hover over the preview to aim, click to choose,
drag or scroll to pan, and press S to toggle floor snap. File fields have
**Browse**. If you last used a controller, forms use the in-engine layout so you
can keep using the controller.

![Picking a position in OpenGGF Editor: the crosshair and its tag over the preview, and the status line "Pick position · Drag / wheel Pan · S Snap · Enter Pick · Esc Cancel".](images/stageplay/desktop-position-picker.png)

## Limits

| Item | Limit |
| --- | --- |
| Scene length | 36,000 frames (10 minutes) at 60 fps |
| Shots | 129 per screenplay; 128 scene changes |
| Film size | 160–1920 wide, 112–1080 high |
| Player cast | 32 |
| Object roles | 1024 |
| Keys | 100,000 in total, including object part frames |
| Actions and commands | 4096 in total |
| Captions, dialogue lines | 1024 each |
| Audio cues, world commands | 4096 each |
| Camera shakes | 256 |
| Typers, styles | 64 each |
| Text | 4096 characters per caption or line |
| Coordinates | ±1,048,576 |
| Camera zoom | 0.05–64 |
| Preview and export view | The visible part of the level (film size ÷ zoom) may be at most 4096 pixels on a side and 8 million pixels in total. |
| Export scale | 1–8 |
| Dialogue images | 1024×1024 each; 4 million pixels per scene |
| Props, holds | 256 props and 4096 holds per scene |
| Prop pictures | 1024×1024 each, frames up to 256×256, 256 frames, 15 colours |
| Voice recordings | 64 MiB decoded per scene |
| Screenplay / scene file | 32 MiB / 8 MiB |

Shots activate the level around each performer. All of them share the game's
object slots; if a shot runs out, the error names the placement. Clear objects
you don't need or split the shot.
