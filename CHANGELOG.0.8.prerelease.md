# OpenGGF 0.8.prerelease — Development changelog

Unreleased. Changes on `develop` since [0.8.20261229.1](CHANGELOG.0.8.md). Add entries
under the matching area heading; see the
[documentation policy](docs/guide/contributing/documentation-policy.md#release-note-destination).

## Gameplay and presentation

- In **Sonic 3 & Knuckles**, the Angel Island fire curtain, battleship and IceCap snow pile
  now draw groups of tiles together. This cuts hundreds of draw calls from busy pictures.

- In **Sonic 3 & Knuckles**, animating scenery in Angel Island and Flying Battery
  sends much less data to the graphics card. The engine skips tiles that already
  have the right pixels when it refreshes a whole sheet.

- **Audio and drawing** can now run together. When the audio thread is on, the engine can start drawing
  a frame while the thread finishes its sound.

## Mods

## Android

- With a mod such as **MICA and TALON** enabled, drawing the rings you drop when you get hit
  takes less work. The engine was checking which game supplied the drawing rules several times per ring.
  Thank you Ralsei peluche!
