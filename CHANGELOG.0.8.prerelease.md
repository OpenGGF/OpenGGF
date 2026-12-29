# OpenGGF 0.8.prerelease — Development changelog

Unreleased. Changes on `develop` since [0.8.20261229.1](CHANGELOG.0.8.md). Add entries
under the matching area heading; see the
[documentation policy](docs/guide/contributing/documentation-policy.md#release-note-destination).

## Gameplay and presentation

- **Audio and drawing** can now run together. When the audio thread is on, the engine can start drawing
  a frame while the thread finishes its sound.
- With **Sonic 3 & Knuckles moves** in Sonic 2, Sonic, Tails and Knuckles stand properly on the Tornado
  at the end of Wing Fortress. They were showing pieces of a running pose. Sonic 2 characters no longer flash
  the wrong pose when a Death Egg light tunnel launches them in Sonic 3 & Knuckles.

## Mods

## Android

- With a mod such as **MICA and TALON** enabled, drawing the rings you drop when you get hit
  takes less work. The engine was checking which game supplied the drawing rules several times per ring.
  Thank you Ralsei peluche!
