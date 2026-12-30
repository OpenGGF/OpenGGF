# Find an example by feature

[Creator handbook](../index.md) · [Small, tested samples](../samples/index.md) · [Task recipes](../task-recipes.md)

Start with the smallest project that does the thing you need. In a creator kit, open
the project's README under `examples/` for its build command, game requirements and
any special steps. Some links open the full source checkout on GitHub. The larger
projects are experiments. A feature in one of them can depend on that engine build.

## Add something to an existing game

| I want to learn about… | Start here |
| --- | --- |
| Loading art and mappings from the player's Sonic 2 ROM | [ROM-art remix](rom-art-remix.md) walks through one sprite, including how to check its tiles. |
| A checkpoint, recovery ring and one new encounter | [Post Two Ambush](../../../examples/hardened-s3k/README.md) covers solo Sonic in Mushroom Hill, at 320 pixels with no donor or save. [Try the encounter](../quickstarts/hardened-s3k.md). |
| Changing enemy behaviour throughout an act | [Second Strike](../../../examples/second-strike/README.md) gives enemies different roles and preserves the original rings. Check its route matrix to see which runs start from the beginning. |
| Temporary changes to gameplay | [Mutator Lab](../../../examples/example-mutators/README.md) shows how to combine effects. The [mutator guide](mutators.md) explains when to apply and remove them. |
| Choosing and scheduling effects | [Sonic3K Chaos Mode](../../../examples/sonic3k-chaos-mode/README.md) lets players mix effects and choose how often they change. |
| Reusing the stock character and camera | [Native-Tails Flappy](native-tails-flappy.md) keeps the S3&K game running and changes the controls, camera and obstacles. |
| Moving between games | [Tractor Factor](../../../examples/tractor-factor/README.md) builds an itinerary from the available cartridges and disc, then saves progress between acts. |

## Draw your own screen

Start with [Hello Scene](../../../examples/hello-scene/README.md) and the [scene guide](mod-scenes.md).
A scene gives your mod the whole screen and lets it decide what input means.
Compare these examples once you can draw something and respond to a button.

| Feature | Example |
| --- | --- |
| Flight, obstacles, scoring and title cards | [Flappy Tails](../../../examples/flappy-tails/README.md) builds its own game in a scene. [Follow the nine lessons](flappy-tails/README.md) to see how that differs from the stock-game version above. |
| Cards, shops and encounters | [Slay the Robotnik](../../../examples/slay-the-robotnik/README.md) draws a deck-building game with S3&K art. |
| Mouse and controller input | [Robotnik Tower Defence](../../../examples/robotnik-tower-defense/README.md) lets players place, upgrade and repair defences. |
| Lighting and touch controls | [Robotnik’s Mansion](../../../examples/robotniks-mansion/README.md) draws a moving torch beam from two views of a room, shows which way to pull and [replays a complete game](../../../examples/robotniks-mansion/README.md#replay-a-complete-game) from button presses. |
| Turn-based battles and map travel | [Three Islands](../../../examples/three-islands/README.md) uses `SceneRomArt.levelKit` for stock acts and each game's art for its heroes. |
| Building and saving a world | [Starfall Frontier](../../../examples/starfall-frontier/README.md) combines a seeded tile world, crafting and persistent progress. |
| Streaming images to a canvas | [Eggman's Sky](../../../examples/eggmans-sky/README.md) renders a cockpit and remixes terrain from the player's games. |
| Hosting a whole engine of your own | [Will It Run?](../../../examples/will-it-run/README.md) plays the player's Doom WAD, with its own renderer, timing and saves. It also writes songs for the engine's sound driver while it runs. Its code is under the GPL, unlike the other examples. |

## Control a run or connect players

- **Time a run.** [Title entries and gameplay runs](gameplay-runs.md) explains how the
  bundled Time Attack mod starts a stock act, draws a ghost and returns to its own menu.
- **Build a longer challenge.** [Sonic Survivors](../../../examples/sonic-survivors/README.md)
  uses arenas and upgrades in Sonic 2. [Infinite Sonic](../../../examples/infinite-sonic/README.md)
  recycles sections of Sonic 1 terrain.
- **Respond to typed words.** [Typing of the Hedgehog](../../../examples/typing-of-the-hedgehog/README.md)
  combines text input and checkpoints with stock acts.
- **Coordinate more than one game.** [Three Openings](../../../examples/three-openings/README.md)
  runs three games in separate Java processes. [Read the host walkthrough](three-openings.md).
- **Play over a direct connection.** [Putt Putt Paradise](../../../examples/putt-putt-paradise/README.md)
  takes turns between golfers. [Sitar Hero](../../../examples/sitar-hero/README.md) times
  controller input against the music and supports practice, local play and network play.

[Choose your next lesson](../index.md#what-you-can-build) · [Look up a format or API](../reference.md)
