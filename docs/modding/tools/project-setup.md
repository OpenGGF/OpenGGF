# Set up a different build or launch

[First lesson](../getting-started.md) · [Command reference](../ggfmod.md) · [Fix setup](../troubleshooting.md#before-the-game-opens)

The first lesson uses the kit's portable build and runs from the kit folder.
Use this page when you want a separate game configuration, a source build,
Maven plugins or automated checks.

## Choose where to keep settings

From an unpacked kit you can build the same project two ways. For a quick
edit and replay, use these commands.

```sh
python3 tools/build_project.py ../first-game
sh ./ggfmod run ../first-game/target/classes
```

`ggfmod run` uses the current working directory for settings and saves. In these
lessons that's the kit folder. Reuse it to keep your game choices after a restart.
It snapshots the specified project for the launch, so rebuild and restart after edits.
Only run code you trust. A separate folder keeps settings apart but doesn't restrict
what Java code can do.

For an isolated set of saves, supply the media to the build script. This example
uses the [music project](../quickstarts/emerald-hill-music.md).

```sh
python3 tools/build_project.py ../my-music --run --s2 "/absolute/path/own-sonic2.gen"
```

`--run` builds first. It runs `target/classes` from `target/play` in your project.
It **rewrites `target/play/config.yaml` on every launch**, so any setup choices
you made there can be lost. Saves stay under `target/play`. Avoid deleting the
whole `target` folder if you want to keep them. Supply `--s1`, `--s2`, `--s3k`
or `--scd` for other games and donors. For Sonic CD (USA), pass a `.cue` with
its tracks in place or a `.chd`. [More about game files](../../../CONFIGURATION.md#rom-files).

## Optional local paths

If you often use `--run` or `--test`, create `ggfmod.local.json` at the root of
your project, beside `src/`. You only need the fields you use. Keep `schemaVersion`.

```json
{
  "schemaVersion": 1,
  "engine": "../creator-kit/engine.jar",
  "sdk": "../creator-kit/sdk.jar",
  "testkit": "../creator-kit/mod-testkit.jar",
  "s2": "/absolute/path/own-sonic2.gen"
}
```

- Relative paths in the file start at the **file's directory**. Flags override
  them and start at the **current working directory**. Use forward slashes in
  JSON or escape each backslash. Environment variables aren't expanded.
- The allowed path fields are `engine`, `sdk`, `testkit`, `s1`, `s2`, `s3k` and
  `scd`. Use non-empty strings. Duplicate keys, unknown keys and invalid values
  fail even when a command overrides a field.
- By default the launcher looks for `engine.jar` and `sdk.jar` in the kit.
  Supply the testkit and game paths when needed. The default config is optional.
  If you specify `--config /path/to/local.json`, the file must exist.
- The launcher never writes this file. Keep it out of version control. The portable
  resource copier and kit exporter exclude `ggfmod.local.json`. Keep any custom
  config outside source, resource and export folders.

### Check the tools before a test

Run these from the kit folder. Use a project with tests and the matching testkit.

```sh
python3 tools/build_project.py ../first-game --doctor --test --testkit ./mod-testkit.jar --format json
python3 tools/build_project.py ../first-game --test --testkit ./mod-testkit.jar
```

The doctor checks the JDK 25 tools, build identities, local settings, the
presence of a non-empty manifest and any specified media or test prerequisites.
It only runs bounded JDK version checks. It won't write files, fetch dependencies,
launch a game or prove that your ROM is the correct revision.

A failed check exits non-zero. JSON output contains `formatVersion` (1), `command`
(`doctor`), `result` (`pass` or `fail`), `findings` and `limitations`. A finding
has `code`, `severity`, `message`, `path` (which can be null) and `guidance`.
Use [validation](../troubleshooting.md) to check the actual package and
[testing](../testing.md) to check behaviour.

## Inside the kit

| File | When you need it |
| --- | --- |
| `engine.jar` | Runtime code, the API and its dependencies |
| `sdk.jar` | The `ggfmod` launcher, converters, project templates and packager |
| `mod-testkit.jar` | Tests that exercise a packaged mod |
| `api-docs.jar` | Browsable reference for this exact build |
| `creator-kit.json` | Engine version, API status, source commit and hashes for the supplied files |

Keep the JARs together. A native executable or the SDK on its own can't compile
a mod. For the reference, run the following from the kit folder, open
`api-docs/index.html` and return to the kit folder for the next commands.

```sh
mkdir api-docs
cd api-docs
jar --extract --file ../api-docs.jar
cd ..
```

The portable builder copies resources, runs a project's optional
`generate_resources.py`, compiles Java and converts recognised source assets.
Read a downloaded generator before running the build. Starter conversions include
`sample.png` with `sample-sheet.yaml`, `runner.png` with `runner-sheet.yaml` and
the level under `src/main/mod/level-source/`. Edit the source. Generated output in
`target/classes/` is replaced each time.

The default build checks source and compiled code against the supported Mod API.
If an internal symbol fails the check, follow the suggested public alternative.
A few older examples explicitly use `--expert-legacy` while they move off engine
internals. That option keeps warning-based validation without a compatibility
guarantee. A new project shouldn't need it.

## Build a kit from source

Use a clean OpenGGF checkout with JDK 25, Maven 3.8 or newer and Python 3
with Pillow for the MICA and TALON example art. The version probe shows which JDK Maven uses. Check `currentApi` and
`currentStatus` in `mod-api-release-policy.properties` if you're comparing builds.

```sh
python3 tools/testing/maven_queue.py -v
python3 tools/testing/maven_queue.py -Dmse=off -Dmaven.test.skip=true -Puniversal-jar verify
python3 tools/modding/build_creator_kit.py --out ../OpenGGF-creator-kit.zip
```

Unpack the ZIP outside the checkout and [continue with the first project](../getting-started.md#first-project).
The exporter normalises JAR entry order and timestamps, then hashes the distributed
copies. For local work `--allow-dirty` labels the kit as modified. Candidate CI
requires a clean build. Building a kit doesn't publish the API.

If you work directly in a checkout, the wrappers in `docs/modding` take two
**absolute** JAR paths before the command. For example, create a Sonic 2 scene with

```sh
sh docs/modding/ggfmod /absolute/path/engine.jar /absolute/path/sdk.jar init ../my-scene --id my-scene --kind scene --package example.myscene
```

Choose `music`, `reskin`, `object`, `character`, `zone`, `scene` or `standalone`.
Omitting `--kind` gives you the combined object and Sonic 2 zone starter. Its
character stub needs playable art and terrain sensors before you register it.

## Advanced Maven workflow

Use this for a project with custom Maven plugins or existing Maven tooling.
Java 25 and Maven 3.8 or newer are required. Use the matching engine and SDK
with absolute paths. From outside the OpenGGF checkout, run

```sh
mvn -f /absolute/path/my-mod/pom.xml package -Dopenggf.engine.jar=/absolute/path/creator-kit/engine.jar -Dopenggf.sdk.jar=/absolute/path/creator-kit/sdk.jar
```

From the OpenGGF checkout, use the repository queue.

```sh
python3 tools/testing/maven_queue.py -Dmse=off -f /absolute/path/my-mod/pom.xml package -Dopenggf.engine.jar=/absolute/path/creator-kit/engine.jar -Dopenggf.sdk.jar=/absolute/path/creator-kit/sdk.jar
```

Rebuild after edits. The generated project recreates its converted output. Keep
the converter output separate from your authored sources. Share the validated
`*-mod.jar` made by `ggfmod package`. For a complete example with two acts, see
[Tide Circuit](../guides/two-act-campaign.md) and its `examples/tide-circuit`
folder in the kit. You can build it without a ROM. Play it with Sonic 2 World REV01.
