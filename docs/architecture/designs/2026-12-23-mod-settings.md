# Mod settings in the hub

A player can open **Settings → Mods → Sitar Hero** before starting a song.
Each player has five fret bindings, both strum directions, whammy, Star Power
and pause. The bongo profile has four pads, kick, Star Power and pause.
A controller alone can edit all 34 bindings across the two players.

## Ownership

The [settings resource](../../modding/guides/mod-scenes.md#add-a-page-to-settings)
is optional. The catalog validator reads it from the verified snapshot that
supplies the mod's translations. Only a successful registration contributes a
page. The host takes the owner from that transaction and supplies the storage
handle and translated labels. Reopening Settings picks up the current set of
owners, including runtime disables.

At `249d41a832` the Java API candidate was
[frozen](../../project/v0.8-mod-api-publication-runbook.md). Calling a mod to
construct or draw its own settings would also let a failure interrupt the hub.
The host renders a bounded set of switches, sliders, choices and binding rows.
It runs no creator code when showing or saving a page. A malformed resource
produces a warning and the rest of the mod can still run.

Each group has its own draft. Saving checks the previous contents before writing
one versioned text file in the mod's save folder. Other groups and unknown keys
survive edits. Failed writes retain the draft. A newer file version or a change
since opening the group blocks the write. The engine's draft is independent.

## Controls

In the old Sitar Hero editor, Tab chose which device to listen to. Now the
next physical input chooses the alternative to edit. A pad press leaves the
key intact and vice versa. The menus ignore a held stick until it returns
to neutral. A tap on the east button binds it on release. Holding it for
600 ms cancels capture. This keeps the usual Back button available for play.

Sitar Hero reads the existing player files on entry. Tap calibration stays
in the scene because it needs the song clock. The input timestamps used for
scoring are unchanged. Each player's HUD follows their own mapped input, so
a key press by player 2 leaves player 1's controller prompts alone.

## Verification

- `TestSitarHeroSettings` packages the example, drives both menus with synthetic
  physical input and reads the saved files back through the mod's own parser.
  It covers held directions, hot-plugged controllers, separate player profiles,
  keyboard alternatives, reset, discard and independent engine settings.
- `TestModSettingsSchema` and `TestModCatalogValidator` cover invalid resources,
  changed packages, owner isolation, unsupported saves and write retries.
- The example's portable tests cover mixed keyboard and controller play, and
  saving eight calibration taps when Start or B is the kick.
- Offscreen EGL checks at 320 and 400 pixels exposed clipped tab labels and
  a truncated Arabic capture prompt. Smaller tab gutters and shorter prompts
  leave room for both. These checks used simulated Xbox and PlayStation input.
