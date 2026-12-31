# Join two acts in a campaign

For an ordered sequence of authored levels, the editor can now export a campaign
without Java. Save each `.ogfproject`, open **Campaign levels**, append the relative
project paths in order, and choose **Export playable campaign**. The generated
manifest/JSON registers the existing multi-act runtime. **Play** in **Mods** starts
it, and the final act leads back to the OpenGGF title. All acts share one host game and required team. See the
[level editor guide](../../guide/creating/level-editor-reference.md#campaigns-and-art-import)
and [data-only manifest contract](../ggfmod.md#data-only-editor-campaigns).

Place `openggf:authored-goal` in every act to use its native signpost/results
flow, including later acts where numeric stock signposts retire. It is a
host-provided placement in all three games. The playable templates include one.
On export, a later act with just one ordinary Sonic 1 or Sonic 2 signpost gets
the same goal in the campaign copy. The editor leaves the saved project, custom
signposts and levels with several goals alone. Re-export older bundles to get
the fix. The right edge of the terrain is never a goal on its own.

The code-backed example below remains useful for custom gates, streamed assets,
stock-campaign insertion and bespoke runtime services.

[Tide Circuit's complete source](../../../src/test/resources/mods/sample-two-act-campaign-src/project/)
is a small Sonic 2 patch with two original exported acts. The user's Sonic 2 World
REV01 ROM supplies the native player, rings, signpost, music and results services;
the jar contains only original bounded level data and creator code.

## Play the example

From the [creator kit](../getting-started.md) folder, build Tide Circuit
and run it with your own Sonic 2 World REV01 ROM. On macOS or Linux, use

```sh
python3 tools/build_project.py examples/tide-circuit
sh ./ggfmod run examples/tide-circuit/target/classes
```

On Windows, use PowerShell.

```powershell
py -3 tools/build_project.py examples/tide-circuit
.\ggfmod.ps1 run examples/tide-circuit/target/classes
```

Choose Sonic 2 if the game list appears. Finish **Emerald Hill Act 2**.
Look for Tide Circuit Act 1 after the results screen. If Chemical Plant
opens, check that you rebuilt the project and launched with its
`target/classes` folder.

## Follow the route in code

The two acts follow
one tagged destination `sample-tide-circuit:tide-circuit`; their `64`/`1024` export
numbers can be reused by another mod and are never saved as global identity.

`TideCircuitMod.register` is the complete registration path. `multiAct` takes the
ordered exports and inserts one results-driven zone after EHZ2. Act 1
uses the native signpost and receiving-game tally to enter Act 2. Native S2
signposts intentionally retire in later acts, so Act 2 registers an original
`finish-gate` object. Its captured ring bonus and two-second results hold finish
before `ObjectServices.advanceToNextLevel()` follows the authored stock successor. To try starting in Tide Circuit, set `gameStart` to
`true` and [use the borrowed save screen](../quickstarts/zone.md#3-walk-into-your-level).
That route also needs Sonic 3 & Knuckles. The default route after Emerald Hill
only needs Sonic 2.

Each act has a checkpoint. Try losing a life after touching it, then continue
to the signpost or finish gate.
The original gate reuses ROM-backed signpost art, freezes player controls during
its own tally, and recreates through the registered owner factory on load/rewind. Original binary
assets can be reproduced without a ROM using `tools/generate_assets.py --check`
and `tools/generate_assets.py` in the project.

The runtime factory receives the actual act and decoded level. It creates a fresh
state, dynamic water provider, half-speed background scroll handler, animated tile
channel, palette cycle and staged color beacon. Those callbacks are consumed by
the ordinary water/frame/render services. The state serializes a fixed set of
counters through `ZoneRuntimeState`; the event handler independently captures its
tick count through `RewindableZoneEvents`. Neither implementation reports its owner
or chooses a registry key. New loads recreate the handlers; rewind restores the
current handler's captured state before reconciliation.

Useful changes to try are a distinct Act 2 water level, different palette colors,
an additional animation channel targeting a separate tile, or a longer original
foreground. Keep destination identity stable when replacing level data. Attach
adapters for any additional mutable state, and retain the supplied logical zone/act
when implementing runtime state metadata. Use owner storage for persistent settings,
not rewind payloads or engine runtime ids.

## Check both acts

1. Touch a checkpoint, lose a life and check where you restart. Rewind
   across the checkpoint and try again.
2. Finish Act 1. Watch the results and check you arrive in Act 2 with
   the right character, level and water height.
3. Try saving and continuing, then start a fresh game. Compare the settings
   that should carry over with the ones that should reset.
4. Reach the final gate. Rewind across the ring tally, replay it and check
   where the campaign sends you.

The [route matrix](../../architecture/validation/levels/tide-circuit.md)
records which routes have been checked and where coverage is still missing.
