# OpenGGF 0.9.prerelease — Development changelog

Unreleased. Changes on `next` since [0.8.20261226](CHANGELOG.0.8.md). Fixes made on
`develop` for the next 0.8 update are in [its own changelog](CHANGELOG.0.8.prerelease.md)
and are part of this branch too. Add entries under the matching area heading; see the
[documentation policy](docs/guide/contributing/documentation-policy.md#release-note-destination).

## Gameplay and presentation

- On a variable refresh rate display with interpolation off, frames are shown at
  even intervals once OpenGGF detects that the display follows the game. The
  performance panel (and Ctrl+P) shows the measured swap interval and the VRR
  result. In a window on a Wayland desktop with several monitors, the **Auto**
  frame rate limit follows the fastest one.
- With interpolation on, shields, invincibility stars and other player effects
  move with the player on every draw path. The picture shows whole frames while the
  Angel Island Act 2 battleship or the fire curtain is on screen, so the ship,
  its propellers and its bombs stay together.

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
