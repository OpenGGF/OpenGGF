# Quickstart: standalone game

Read [setup and first build](../getting-started.md) first: Java 25, Maven, and matching absolute engine/SDK jars from one commit. Generate a complete starter with `ggfmod init /absolute/my-standalone --id my-standalone --kind standalone --package example.mystandalone`. Build with the jar properties shown there, edit source, and repeat the same package command.

A standalone mod supplies an original no-ROM game and therefore has the broadest
surface.

1. Open the generated `my-standalone` project. It already contains a no-ROM module,
   playable character, level, art and audio.
2. Keep `type: standalone`, no `baseGame`, and exactly one owner-backed module
   registration while editing the game.
3. Edit its terminal progression route, default owner-tagged character, literal
   physics, source levels/art, and namespaced streamed music/SFX.
4. Repeat the Maven package command to convert and package the authored assets.
   Validate `target/my-standalone-mod.jar`, then test your own build with
   `ggfmod run` or launch the JAR in an isolated **Mods** session with **No game**
   granted. Verify New Game, slot-1 Continue, completion, title return and
   corrupt-save fallback without ROM files present.

[`sample-standalone-src`](../../../src/test/resources/mods/sample-standalone-src/README.md)
is the maintained reference. As an alternative checkout route, follow its build-script
instructions to materialize the encoded assets; copying its raw project is insufficient.

See the [standalone guide](../standalone-games.md) for capability boundaries and the
[identity reference](../concepts/id-semantics.md) for save/object/audio keys.
