# OpenGGF 0.8.prerelease — Development changelog

Unreleased. Changes on `develop` since [0.8.20261228.1](CHANGELOG.0.8.md). Add entries
under the matching area heading; see the
[documentation policy](docs/guide/contributing/documentation-policy.md#release-note-destination).

## Gameplay and presentation

- **The OpenGGF logo** on the games shelf now flaps its little wings as it
  flies through space. Look out for the golden Super O and the even rarer
  Hyper O, which changes colour and leaves an afterimage.
- **Sandopolis 1’s boss room** lines up again in wide pictures. With the Native
  widescreen setting (the usual one on Android) the pyramid was drawn to the
  left of the door and the Golem, with a strip of wrong tiles down the right
  side. Hydrocity 2’s crushing wall, Hill Top’s earthquake caves, Sandopolis 2’s
  boss and Sky Sanctuary 2’s island had the same fault. The pyramid also rises
  without jittering against the floor at any width. Thanks to MILES for the
  pictures.

## Mods

- **Eggman’s Sky** and **Starpost Valley** can now start with a Sonic 3 &
  Knuckles ROM that has the original artwork but differs elsewhere. The same
  fix brings back missing pictures in **Slay the Robotnik** and **Flappy
  Tails**, restores Chaos Mode’s side games and lets Starfall Frontier,
  Robotnik Tower Defense and Hello Scene start. Thanks to Kofun and MILES.

- **Eggman’s Sky** no longer prints the controls over the objective box
  after you land. In languages with taller letters the two take turns. This
  is version 0.1.3, which you can get from Discover.

## Android

## Modding and tools

- **Trace loading** parses level rows directly from the CSV line. This cuts
  temporary allocations during replay, especially on long recordings.
- **Gameplay capture and Boss Rush diagnostics** spend less time compressing
  PNG frames. The pixels stay the same and the files can be slightly larger.
  Requested stills use the final picture already saved for that frame.
- **Trace replay** reads each predecessor’s object, phase and ring events in
  one pass. Repeated segment checks reuse summaries while the recorded data
  stays the same.
- **Trace diagnostics** read common nearby-object records without building a
  temporary JSON tree for each one. Unrecognised fields still go through the
  full decoder.
