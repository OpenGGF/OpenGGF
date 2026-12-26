# OpenGGF 0.8.prerelease — Development changelog

Unreleased. Changes on `develop` since [0.8.20261226](CHANGELOG.0.8.md). Add entries
under the matching area heading; see the
[documentation policy](docs/guide/contributing/documentation-policy.md#release-note-destination).

## Gameplay and presentation

- **Sonic 2 with a borrowed game:** the first title screen demo and **2 PLAYER VS**
  no longer crash when **Borrow from** is set. The demo starts by itself if you
  leave the title screen alone, so waiting there was enough to crash 0.8. These
  two-player acts now always use Sonic 2's own Sonic and Tails. Borrowing comes
  back when you return to the title screen.
- **Tails in Sonic 2:** finishing an act as Tails alone shows his continue icon on
  the results screen instead of Sonic's.
- **Angel Island intro:** the lives icon goes back to its normal colours after the
  intro when Sonic uses another game's sprites or moves. It used to stay gold.
- **Sonic CD good futures:** the results screen shows the whole message again. It
  stopped at "SONIC MADE A GOOD" and left out "FUTURE IN ZONE" and the number.
- **Sonic CD goal posts and robot generators:** they are drawn in every zone and
  time period. Most stages left them invisible or drew them from the wrong tiles.
  The same fix restores spikes, floating blocks, springs and the splashes around
  water doors in the stages that lost them, the diagonal springs of Collision
  Chaos, Quartz Quadrant, Stardust Speedway and Metallic Madness, and two swings
  in Palmtree Panic act 2's past.
- **Rewind in Sonic 2:** letting go of rewind while a song is still loading no
  longer closes the level.

## Android

- On Android, skip excess audio still waiting in the engine after a stall.
  Drop stale sound when another app takes audio focus.
- Show static text until Android presents the first picture. The setup guide
  now offers **Performance (Fast FM)** for a smaller picture with rewind and
  interpolation off. Stock flags the extra processor cost of Accurate FM.
- Allocate rewind audio samples when recording history starts. With rewind
  off, a 60-second history at 48 kHz saves about 11 MiB of sample storage.

## Multiplayer

- **Official rooms:** a build with local changes, or one that doesn't know which
  commit it was made from, no longer passes as an official release. Its gameplay
  may differ, so it reports its own name and can't join. The 0.8.20261225 and
  0.8.20261226 downloads still race each other as before.

## Installation

- **Opening a JAR with an older Java version** now tells you which version
  opened it and offers a link to Java 25. This works with Java 8 to 24 for
  both the standard and all-mods JARs. The Windows launcher used to say only
  "A Java Exception has occurred."

## Modding and tools

- **Level editor:** **Import art** works in every desktop download, and **Export
  playable campaign** works in the JARs again. The JARs left out classes that both
  need, so choosing either closed the game. The Windows, macOS and Linux programs
  could export, but **Import art** always failed with an error.
