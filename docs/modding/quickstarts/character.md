# Quickstart: playable character

Read [setup and first build](../getting-started.md) first: Java 25, Maven, and matching absolute engine/SDK jars from one commit. Generate a complete starter with `ggfmod init /absolute/my-character --id my-character --kind character --package example.mycharacter`. Build with the jar properties shown there, edit source, and repeat the same package command.

Playable characters combine Java code with playable-v2 art.

1. Open the generated `my-character` project. Its playable art, sensors and
   owner-tagged character registration are already complete.
2. Choose the ROM-routing [behavior archetype](../concepts/character-archetypes.md)
   and edit the character's physics and `CharacterDefinition`.
3. Edit the source PNG/sheet, then repeat the Maven package command. The lifecycle
   runs the playable-art converter; review its reported pattern-bank cost.
4. Select one built-in secondary ability or implement the supported pre-dispatch hook.
5. Validate `target/my-character-mod.jar`, then test your own build with
   `ggfmod run` or launch the JAR in an isolated **Mods** session to verify
   launch, sidekick policy, saves and rewind.

[`sample-character-src`](../../../src/test/resources/mods/sample-character-src/README.md)
is the maintained reference. As an alternative checkout route, follow its build-script
instructions to materialize the encoded assets; copying its raw project is insufficient.

The [character guide](../characters.md) documents exact fallbacks and non-goals;
notably mod super forms are disabled and portrait/HUD art uses stock fallback today.
