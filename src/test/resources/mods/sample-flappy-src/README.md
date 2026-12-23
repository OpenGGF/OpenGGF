# Native Tails Flappy

[Follow the walkthrough](../../../../../docs/modding/guides/native-tails-flappy.md) · [See all nine samples](../../../../../docs/modding/samples/index.md)

`project/` is the checked-in output of `ggfmod init --id sample-flappy --package
example.flappysample`, adapted into a Mod API 0.7 Sonic 3 & Knuckles patch. It
inserts an anchorless game-start level, launches native Tails alone, pins the
camera, suppresses horizontal input, and keeps Tails' ROM-faithful flight active
without replacing or hiding the playable sprite. The level contains only a short
generated sky strip and one controller placement; no ROM-derived art is packaged.

For the maintained chapter-by-chapter tour, see
[`docs/modding/guides/native-tails-flappy.md`](../../../../../docs/modding/guides/native-tails-flappy.md)
in the OpenGGF source tree.

## Build

The scripts take three positional arguments: an OpenGGF engine jar, the matching
`openggf-mod-sdk` classifier jar, and a new output directory. They copy `project/`,
decode the checked-in base64 level binaries, then run Maven.

Use a Java 25 JDK, Maven and a matching [creator kit](../../../../../docs/modding/getting-started.md).
Run these commands from this README's folder. Substitute your own paths and
choose an output folder that doesn't exist yet.

**Windows PowerShell**

```powershell
./build.ps1 "C:/path/to/kit/engine.jar" "C:/path/to/kit/sdk.jar" "C:/work/sample-flappy"
```

**POSIX shell**

```sh
sh ./build.sh /absolute/kit/engine.jar /absolute/kit/sdk.jar "$HOME/sample-flappy"
```

The packed output is:

```text
<output>/target/sample-flappy-mod.jar
```

The Maven lifecycle runs the real `ggfmod convert art` and `ggfmod convert level`
commands during `generate-resources`, then packages `target/classes` with
`ggfmod package` during `prepare-package`.

## Playtest

`TestSampleModsPackage` builds and validates this project. For the
[flight checks](../../../../../docs/modding/guides/native-tails-flappy.md#8-verification),
use your own Sonic 3 & Knuckles ROM and start a new game.
Check the fixed camera, flight, scoring, collisions and rewind. No built JAR is checked in.
