# Hello Scene: the smallest useful mod scene

A starting point for your own **mod scene**, a mod that owns the whole screen. When you choose
Sonic 3 & Knuckles on the master title, the engine opens this scene instead of the stock title.
Sonic runs and jumps over Angel Island's background, collecting rings. Everything on screen
and every sound comes from your own ROM at runtime; the mod holds only code.

It is two classes, a manifest and a text catalog:

```
src/main/resources/META-INF/openggf-mod.yaml      who the mod is: id, base game (s3k), entry point
src/main/resources/META-INF/openggf-settings.yaml optional host-managed controls (slider, choice, switch)
src/main/java/hello/HelloSceneMod.java            the entry point: registers the startup scene
src/main/java/hello/HelloScene.java               the scene: enter, update, draw
src/main/resources/i18n/source/hello-scene.arb    every word on screen, in English
src/main/resources/i18n/locales/<tag>.arb         the same words in each of OpenGGF's 19 languages
```

`HelloScene` uses each part of the scene API once: a zone background, a playable character
and a ROM sprite by address, the controller and the mouse, music and sound effects, saved data
(the best ring count and host-saved settings), text and plain fills, and leaving for the stock game.

## Standard mod settings

`META-INF/openggf-settings.yaml` declares three controls (`ring-count`, `sky-theme`, and
`high-jump`) with no custom menu code. Choose **Play**, grant **Sonic 3 & Knuckles** and
choose **Open game menu**. In that session, open **Settings → Mods → Hello Scene** to adjust,
reset or save the controls. After saving, press **Esc** or the controller's **Back** button.
Choose **Send Back to game** to close Settings, then start Sonic 3 & Knuckles from the
game shelf to try the change.

OpenGGF validates the schema, renders standard switches,
choices, and bounded sliders, and writes the saved values to this mod's owner-scoped
`settings.txt`. `HelloScene.loadSettings` reads that file from `ctx.storage()` with
`VersionedSettings.parse(...)` whenever the scene loads. See [mod settings](../../docs/modding/settings.md).

A rejected `best.txt` remains untouched. New bests stay in memory after a failed write; the scene
displays a save notice and retries periodically and on exit, even without another collected ring.

## Build and run

You need Java 25 and Maven as for the engine, and your Sonic 3 & Knuckles ROM set up for
OpenGGF in the repository root.

```bash
python3 examples/build_example.py hello-scene --run   # build the engine and the mod, then play
python3 examples/build_example.py hello-scene         # just package target/examples/hello-scene/hello-scene.jar
```

`--run` launches an unsandboxed development session with your own privileges for
trusted local source. To play the packaged JAR as a player, open **Mods** on the
game shelf, import `target/examples/hello-scene/hello-scene.jar` (or place it in
`mods/` on desktop), choose **Play** or **Try once** and grant **Sonic 3 & Knuckles**.
Choose **Start game** to play immediately or **Open game menu** to change settings
first. Launching a mod session requires a
matching [isolation runtime](../../tools/mod-isolation/README.md), with no
in-process fallback. Leave the session from the player's pause menu to return to
the ordinary game.

## Translate it

The scene never draws a literal string: it draws `ctx.messages().text("hud.rings",
Map.of("count", rings))` and friends, which read the catalog in `src/main/resources/i18n/` in
the player's OpenGGF language and follow it when Settings change it. `mod.name` and
`mod.description` in the same catalog translate the Mod Manager's name and description; the
manifest's English stays the fallback. Add a message to `source/hello-scene.arb`, then check and
fill the locales with the host's tools:

```bash
python3 tools/i18n/catalogs.py --root examples/hello-scene/src/main/resources/i18n status
python3 tools/i18n/catalogs.py --root examples/hello-scene/src/main/resources/i18n check --runtime
```

The [translation guide](../../docs/guide/contributing/translations.md#translate-a-mod) covers the
catalog format, reserved IDs and how to stamp a translation.

## Make it yours

1. Copy `examples/hello-scene` to `examples/<your-mod>`.
2. In the manifest, change `id`, `name`, `description` and `entrypoint`, and rename the
   `hello` package to match.
3. Build it with `python3 examples/build_example.py <your-mod> --run`.

Then read the [mod scene guide](../../docs/modding/guides/mod-scenes.md) for the whole API
(ROM sprites and palettes, level pictures, title cards, input, storage, testing) and the
[Slay the Robotnik example](../slay-the-robotnik/README.md) for a complete game built on it.

Things that trip people up:

- **No static state.** The mod validator accepts constrained immutable enums, but rejects mutable
  enum payloads, static collections and arbitrary initialisers. Keep state in fields of your scene; `static final` numbers and strings are
  fine.
- **Change state only in `update`.** The engine may skip or repeat `draw` (headless capture
  draws only some frames), so `draw` should only read your fields.
- **ROM addresses** come from the disassembly's listing file (`sonic3k.lst`), not from line
  numbers. `ggfmod sprites` draws every frame of a sprite at those addresses so you can check
  them before writing code.


## Use matching creator artifacts

See [setup](../../docs/modding/getting-started.md) for Java 25 and matching engine/SDK jar paths. From this checkout the shared launcher supports artifact-only builds and explicit ROM paths:

```sh
python3 examples/build_example.py hello-scene --engine /absolute/engine.jar --sdk /absolute/sdk.jar --run --s3k /absolute/own-s3k.gen
```

Use `--s1`, `--s2`, or `--s3k` for the games this example consumes. Explicit paths create isolated development configuration and saves; no ROM is copied or linked. The creator kit exports this example with a portable POM and `tools/build_project.py`; it needs no engine source checkout. Only production sources/resources enter the validated mod jar. Read [recipient installation](../../docs/modding/installing-mods.md) before sharing.
