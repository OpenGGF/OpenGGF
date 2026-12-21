# Quickstart: music pack

Read [setup and first build](../getting-started.md) first: Java 25, Maven, and matching absolute engine/SDK jars from one commit. Generate a complete starter with `ggfmod init /absolute/my-music --id my-music --kind music --package example.mymusic`. Build with the jar properties shown there, edit source, and repeat the same package command.

Music packs are the smallest mod and contain only data assets.

1. Open the generated `my-music` project; it includes an original WAV and audio manifest.
2. Keep its unique lower-case id and choose the target stock game in the mod manifest.
3. Put WAV or Ogg assets under `src/main/resources/audio/` and describe them in
   that directory's `audio-manifest.yaml`.
4. Map stock music ids to local track ids in `audioOverrides`.
5. Repeat the Maven package command and validate `target/my-music-mod.jar`.
6. Open **Mods** on the game shelf, import `target/my-music-mod.jar` or place it
   in `mods/` on desktop, grant the target cartridge and start an isolated session.

The [music sample](../samples/phase4-gallery-music-pack/README.md) is an alternative
checkout reference; follow its asset-generator instructions before manual packaging.

Use the [full music guide](../music-packs.md) for loop frames, gain, tempo effects,
codec limits, and per-game stock-id isolation. MP3 and base-game SFX replacement are
not accepted by the current format.

## Using native chip music

For a Sonic 1, Sonic 2 or Sonic 3 & Knuckles patch, follow the [native SMPS package setup](../music-packs.md#native-smps-packages)
to use an external tool's song export. The package replaces the streamed track
declaration and uses the same stock ID mapping and mod packaging steps.
