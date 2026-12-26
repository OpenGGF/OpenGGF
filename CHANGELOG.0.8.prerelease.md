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

## Multiplayer

- **Official rooms:** a build with local changes, or one that doesn't know which
  commit it was made from, no longer passes as an official release. Its gameplay
  may differ, so it reports its own name and can't join. The 0.8.20261225 and
  0.8.20261226 downloads still race each other as before.
