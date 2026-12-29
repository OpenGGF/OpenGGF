# OpenGGF 0.8.prerelease — Development changelog

Unreleased. Changes on `develop` since [0.8.20261229.1](CHANGELOG.0.8.md). Add entries
under the matching area heading; see the
[documentation policy](docs/guide/contributing/documentation-policy.md#release-note-destination).

## Gameplay and presentation

- In **Sonic 3 & Knuckles**, the Angel Island fire curtain, battleship and IceCap snow pile
  now draw groups of tiles together. This cuts hundreds of draw calls from busy pictures.

- **Audio and drawing** can now run together. When the audio thread is on, the engine can start drawing
  a frame while the thread finishes its sound.
- With **Sonic 3 & Knuckles moves** in Sonic 2, Sonic, Tails and Knuckles stand properly on the Tornado
  at the end of Wing Fortress. They were showing pieces of a running pose. Borrowed characters also no longer flash
  a wrong pose when leaving Death Egg launchers, Flying Battery chains or Mushroom Hill swing bars,
  or as they stop in Sonic 1's ending.

- **Returning Sonic partners** now land on top of the block at the Marble Zone boss
  and jump across the lava to catch up. They also jump over the open capsule
  instead of running against it until the results appear. Thanks to MILES for both reports!

## Mods

## Android

- With a mod such as **MICA and TALON** enabled, drawing the rings you drop when you get hit
  takes less work. The engine was checking which game supplied the drawing rules several times per ring.
  Thank you Ralsei peluche!
