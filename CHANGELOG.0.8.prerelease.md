# OpenGGF 0.8.prerelease — Development changelog

Unreleased. Changes on `develop` since [0.8.20261227](CHANGELOG.0.8.md). Add entries
under the matching area heading; see the
[documentation policy](docs/guide/contributing/documentation-policy.md#release-note-destination).

## Gameplay and presentation

## Mods

- **Tractor Factor** keeps the tractor on the finish sign until the screen
  fades to black. The fuel gauge now fades back in with the level after a
  crash. Other mods that run an act get the same fades for custom player
  sprites, signposts and HUDs.
- **Second Strike** uses the requested ROM, character and partner when creating a launch profile.
- **The Typing of the Hedgehog** protects unreadable profiles and keeps your score when a result cannot be written. Endless remains endless after a retry, and the pause menu respects arrow keys after typing. A wrong pillar answer no longer blocks the next attack. Word highlights, rescue scores, menu clicks and the custom dictionary path now match what you type, earn or select.
- **Starfall Frontier** keeps saves made just as enemies fall and preserves backup data after a read error. Menu and toolbar clicks now follow the displayed controls. Treasure rooms no longer bury shrines.
- **Eggman’s Sky** recovers expeditions with a stranded Starpost, saves your current position, and leaves cargo that does not fit at the wreck. Failed saves keep the menu open for another try.
- **Slay the Robotnik** no longer crashes when you land on the boss at the end of an act.
  You can also return to the title after victory or defeat, and leave a Starpost
  when your relics rule out every action. Losing your last HP in an event now
  uses a spare life or ends the run. Shop discounts and combat bonuses apply
  when their descriptions say they do.
- **Mod preferences** survive a temporary read error. If OpenGGF cannot
  safely save your changes, the Mods page tells you to check access to
  `modstate.json` and restart the game.
- **Slay the Robotnik** keeps your Tornado offers and skipped rewards when you continue. The victory prompt works as soon as it appears.
- **A mod that fails during play now says so.** When a mod's code fails and the
  game turns the mod off, a crash report is saved in `crash-reports/` with the
  mod's name, version, the game and zone, and where the mod's code failed. The
  games menu then names the mod and the report's file. Each mod saves at most one
  report per session. On desktop and Android.
- **Three Islands** protects your party when Retry cannot read its save. Comparing gear preserves HP and EP, and battle effects last for their advertised turns.
- **Will It Run** ignores save commands in demos and can save on the next map after taking a hit near the exit. Changing the look keeps paused games silent.
- **Mica & Talon and Mutator Lab** can save settings on Windows. If a save
  fails, you can still start, resume, restart or return to the Game Hub.
- **Starpost Valley** resumes the winter evaluation after loading a farm. Full bags protect harvests, finds and one-time rewards. You can dig in town again, and leaving a contest early no longer awards a prize.

## Android

## Multiplayer

- **Racing master** repairs damaged recordings on upload and keeps the job
  leased if saving its verdict fails. A failed maintenance tick no longer stops
  later ticks. Admin requests reject malformed sanctions and an unwritable
  audit log prevents an attack mode change. These fixes need a server update.

- **Official rooms:** a build with local changes, or one that doesn't know which
  commit it was made from, no longer passes as an official release. Its gameplay
  may differ, so it reports its own name and can't join. The 0.8.20261225 and
  0.8.20261226 downloads still race each other as before.
- **Putt Putt Paradise** shows guests the score for the hole they just finished.
- **Sitar Hero** lets either player bend a shared part and lets a guest retry from pause. Both players now observe autoplay rests, the full dialogue box accepts clicks, and returning from settings keeps the results tally.
- **Super Sonic Bros** keeps unreadable records safe and counts last-second falls before settling timed matches. A disconnected controller no longer traps you in the menu. Back throws launch behind you, buffered get-up attacks work, and pausing no longer repeats attack effects.

## Installation

## Modding and tools

- **Rewind checks** now report 228 object types whose cited tests no longer demonstrate a restore. The sweep lists these separately from isolated checks and the 38 remaining graph test references.

- **MICA and TALON** art tools find the indexed sheets, ending poses and title art in the example again. The TALON family review accepts a generated sheet with `--sheet`.

- **Route editing** keeps a stopped repair with its own route. Finishing
  a save no longer overwrites goals you changed while it was running.

- **Hello Scene** lets the runner come to a stop when you click at the edge of the screen.
- **Act Practice** keeps your ghost across retries and clears it when you switch games.
- **Robotnik Tower Defense** accepts clicks right up to the edges of its menu buttons.
- **Flappy Tails** clears the Super Tails banner on restart and announces medals only when you earn a new tier outside practice.
- **Sonic Survivors** clears enemies hit just before the boss falls, applies Elite Horde to the opening wave and shows the correct starting level bonus.
- **Level editor:** **Import art** works in every desktop download, and **Export
  playable campaign** works in the JARs again. The JARs left out classes that both
  need, so choosing either closed the game. The Windows, macOS and Linux programs
  could export, but **Import art** always failed with an error.
- Leaving a startup scene with `exitToGameTitle()` now shows the game's title
  screen again. The screen used to stay black and block Start.
