# OpenGGF 0.8.prerelease — Development changelog

Unreleased. Changes on `develop` since [0.8.20261229.1](CHANGELOG.0.8.md). Add entries
under the matching area heading; see the
[documentation policy](docs/guide/contributing/documentation-policy.md#release-note-destination).

## Gameplay and presentation

## Mods

## Android

- With a mod such as **MICA and TALON** enabled, drawing the rings you drop when you get hit
  takes less work. The engine was checking which game supplied the drawing rules several times per ring.
  Thank you Ralsei peluche!

## Playback

- **Recording playback** uses less memory to check for desyncs. Opening a long recording could run out of
  memory before playback started, especially when both players changed inputs often.
