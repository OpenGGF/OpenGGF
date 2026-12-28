# OpenGGF 0.8.prerelease — Development changelog

Unreleased. Changes on `develop` since [0.8.20261228.1](CHANGELOG.0.8.md). Add entries
under the matching area heading; see the
[documentation policy](docs/guide/contributing/documentation-policy.md#release-note-destination).

## Gameplay and presentation

- **Sonic CD’s E key** now gives you all seven Time Stones when Debug tools
  are on. They count just like stones you’ve won: good futures, the good
  ending and Super Sonic if you’ve borrowed a character who can transform.
  It used to do nothing you could see or hear. Thanks to sonic52471 for the
  report.
- **The OpenGGF logo** on the games shelf now flaps its little wings as it
  flies through space. Look out for the golden Super O and the even rarer
  Hyper O, which changes colour and leaves an afterimage.

## Mods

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
