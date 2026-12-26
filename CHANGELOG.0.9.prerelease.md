# OpenGGF 0.9.prerelease — Development changelog

Unreleased. Changes on `next` since [0.8.20261226](CHANGELOG.0.8.md). Fixes made on
`develop` for the next 0.8 update are in [its own changelog](CHANGELOG.0.8.prerelease.md)
and are part of this branch too. Add entries under the matching area heading; see the
[documentation policy](docs/guide/contributing/documentation-policy.md#release-note-destination).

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
- Start an OpenGGF project from a Sonic 3 A.I.R. mod you made with
  [`ggfmod import-air`](docs/modding/ggfmod.md#start-from-a-sonic-3-air-mod-you-made).
  It carries over replacement music, redrawn characters and monitors, then lists
  what is missing in `IMPORT.md`. Scripts and ROM changes don't come across, and
  A.I.R. mods still can't be played in OpenGGF directly.
- `ggfmod validate` and `package` warn when a mod's music would need too much
  memory. OpenGGF switches such a mod off at launch, which packaging never showed.
- Mod API `0.9.0` is the candidate for this branch. Mods built for the published `0.8.0`
  still load.

## Maintenance and release preparation

- Brought `next` up to 0.8.20261226 and the fixes on `develop` after it. The entries
  previously listed here shipped in 0.8 and are in [its changelog](CHANGELOG.0.8.md).
