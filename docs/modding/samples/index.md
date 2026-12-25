# Maintained sample gallery

These nine projects are small enough to read alongside a lesson. Each link in
the middle column opens the source the engine checks. For a first attempt,
start with the lesson on the right. If you prefer a full game, [find an example
by feature](../guides/example-projects.md).

## Start with one change

| What you'll see | Source | Try it |
| --- | --- | --- |
| A different tune in Sonic 2 | [Generated WAV and loop settings](phase4-gallery-music-pack/README.md) | [Change a song](../quickstarts/emerald-hill-music.md) |
| A different picture with the same behaviour | [Reskin manifest](../../../src/test/resources/mods/sample-reskin-src/META-INF/openggf-mod.yaml) | [Redraw the signpost](../quickstarts/reskin.md) |
| A badnik patrolling a new level | [Object, art and level](../../../src/test/resources/mods/sample-mod-src/README.md) | [Place the enemy](../quickstarts/object.md) or [edit the level](../quickstarts/zone.md) |
| A playable character with its own movement | [Character and sprite sheet](../../../src/test/resources/mods/sample-character-src/README.md) | [Change the jump](../quickstarts/character.md) |

## Put several pieces together

| What you'll see | Source | Follow along |
| --- | --- | --- |
| A game you can start and save without a ROM | [Standalone starter](../../../src/test/resources/mods/sample-standalone-src/README.md) | [Make your first game](../getting-started.md) |
| Tails dodging pipes in Sonic 3 & Knuckles | [Native flight and camera](../../../src/test/resources/mods/sample-flappy-src/README.md) | [Keep the original player](../guides/native-tails-flappy.md) |
| Bolt jumping twice in a level made in Tiled, without a ROM | [Standalone platformer](../../../src/test/resources/mods/sample-platformer-src/README.md) | [Build Bolt Plains](../guides/standalone-platformer.md) or [replace the sprites](../guides/ai-art.md) |
| Tails' flight frames read from the player's Sonic 2 ROM | [ROM-art remix](../../../src/test/resources/mods/sample-rom-art-remix-src/README.md) | [Borrow art at launch](../guides/rom-art-remix.md) |
| Two original Sonic 2 acts with checkpoints and a finish | [Tide Circuit](../../../src/test/resources/mods/sample-two-act-campaign-src/project/README.md) | [Connect two acts](../guides/two-act-campaign.md) |

The engine's package test builds and validates all nine from source. Each uses
original or generated assets. You can build them without a ROM. To play a
patch, supply the game it changes. The kit includes `examples/tide-circuit`
with all 22 original binary assets and the script that generates them.

## Two larger projects

- [Post Two Ambush](../../../examples/hardened-s3k/README.md) places an encounter
  near a checkpoint. [Try dying and retrying it](../quickstarts/hardened-s3k.md).
- [Mutator Lab](../../../examples/example-mutators/README.md) lets you turn
  effects on and off during play. [Change gravity](../guides/mutators.md).
