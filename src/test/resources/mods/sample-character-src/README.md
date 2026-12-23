# The Phase Runner character

[Follow the walkthrough](../../../../../docs/modding/quickstarts/character.md) · [See all nine samples](../../../../../docs/modding/samples/index.md)

This is a complete source fixture for a Sonic 2 character mod, not a distributable
game asset. It contains original generated art, a trusted entrypoint, an owner-tagged
`CharacterDefinition`, a distinct physics-provider patch, and a Maven build that
converts playable art and packages a validated mod jar.

## Build

The scripts take three positional arguments: an OpenGGF engine jar, the matching
`openggf-mod-sdk` classifier jar, and a new output directory. The scripts copy
`project/` into the output directory and decode the checked-in base64 PNG before
running Maven.

Use a Java 25 JDK, Maven and a matching [creator kit](../../../../../docs/modding/getting-started.md).
Run these commands from this README's folder. Substitute your own paths and
choose an output folder that doesn't exist yet.

**Windows PowerShell**

```powershell
./build.ps1 "C:/path/to/kit/engine.jar" "C:/path/to/kit/sdk.jar" "C:/work/phase3-character"
```

**POSIX shell**

```sh
sh ./build.sh /absolute/kit/engine.jar /absolute/kit/sdk.jar "$HOME/phase3-character"
```

The packed output is:

```text
<output>/target/phase3-character-mod.jar
```

The Maven lifecycle runs the real
`ggfmod convert art --playable ... --out target/classes/art/runner.ggfp`
command before compiling and runs `ggfmod package` over `target/classes` during
`prepare-package`.

## What to check

`TestSampleModsPackage` builds and validates this project. The list below
describes what to check in the source and during play. Passing the package
test alone doesn't check gameplay.

- the canonical `phase3-character:runner` identity and `Phase Runner` launch label;
- a nonempty playable-v2 art set and palette loaded from `runner.ggfp`;
- the mod's distinct `PhysicsProfile`, `SONIC_ALONE` route, `NONE` ability, and
  disabled super form;
- owner-class-loader construction with no sidekick;
- rewind recreation retaining the character identity and position;
- save payload round-trip of the canonical main-character key; and
- deterministic launch policy excluding the external character and leaving the
  stock Sonic 2 module undecorated.

For the creator contract, see
[`docs/modding/characters.md`](../../../../../docs/modding/characters.md).
