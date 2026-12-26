# OpenGGF 0.9.prerelease — Development changelog

Unreleased. Changes on `next` since [0.8.20261226](CHANGELOG.0.8.md). Fixes made on
`develop` for the next 0.8 update are in [its own changelog](CHANGELOG.0.8.prerelease.md)
and are part of this branch too. Add entries under the matching area heading; see the
[documentation policy](docs/guide/contributing/documentation-policy.md#release-note-destination).

## Gameplay and presentation

- Stardust Speedway Act 3's background street lamps hold still with a held
  widescreen picture, like other background-speed scenery. They used to slide
  while the original 320-pixel screen moved inside it.

## Modding and tools

- **Isolated mod player (developer build):** `DesktopHost$IsolatedRun` and the separate
  `isolatedMods` Android app run each group of mods in its own restricted process, with
  no access to your files or the network. See [Isolated mod sessions](docs/modding/isolated-sessions.md).
  Ordinary launches are unchanged from 0.8: a mod you trust runs inside the game, and
  nothing in the menus starts the isolated player.
  - Choose which cartridges a mod can read, including any pair for two-game routes. Each
    selection of mods and games keeps its own save. **Try once** discards it.
  - Two desktop players can pair controllers without giving a mod network access.
  - Android 14 and later can import Java mods prepared with the
    [converter](android/README.md#import-a-mod). Android 10 to 13 accept data packs.
  - The code-mod **Marketplace** has no feed. No build includes one, and the isolated player
    makes no request for it.
- Mod API `0.9.0` is the candidate for this branch. Mods built for the published `0.8.0`
  still load.

## Maintenance and release preparation

- Brought `next` up to 0.8.20261226 and the fixes on `develop` after it. The entries
  previously listed here shipped in 0.8 and are in [its changelog](CHANGELOG.0.8.md).
