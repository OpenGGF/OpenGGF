# Install, update and remove mods

[Creator handbook](index.md) · [Help with a blocked mod](troubleshooting.md)

**If you received a mod**, keep the `.jar` intact and follow the steps below.
Both the native package and the Java version of OpenGGF load music, reskins
and code mods. You don't need the creator kit to play.

**If you're making a mod**, use [the development launcher](getting-started.md#first-project)
while you edit. Come back here to try the final JAR the way a player will.

## Discover a data pack

Apply or discard pending changes in **Mods**, then open **Discover**.
The next step depends on your build.

- If the list opens directly with downloadable mods and bundled examples,
  your build has an official feed. Discover reads saved listings and
  checks for updates on the first visit. Open a listing and choose **Get**
  to download it. Use **Show in Mods** to enable it and choose **Apply**.
  Choose **Refresh** in the listing to check again.
- If you see **Online mods**, choose it to open the data catalogue.
  The steps below describe this screen.
- If you see only bundled examples, you can
  [browse those offline](#mods-bundled-with-openggf).

The standard desktop build uses WebZone unless you
[change or disable the feed](../../CONFIGURATION.md#optional-mod-catalogue).
On Android the data catalogue requires a build with a
[configured feed](formats/catalogue.md). Opening **Online mods** requests
the signed index and its signature. An empty index means there are no
packs to install yet.

- Switch filters with Left and Right or a sideways swipe. **Compatible**
  checks for the required game on this device and a supported Mod API.
  **Featured** is the curators' selection. **Recently added** uses the
  publication date. Music, reskins and campaigns have their own filters.
- Select a pack to read its description, credits, size, version, licence
  and release notes. Scroll with Up and Down. Choose **Screenshots** to
  load the first image, then use Left and Right to see the others.
- Choose **Install** and confirm the name, ID, size and version.
  Discover checks the download before adding it. In Mods, switch the pack
  on and choose **Apply**. An install never grants permission to run code.
- Check **Updates** for newer versions. **Update** keeps one previous copy
  when eligible. **Roll back** restores it and discards the newer one.
  Both leave the restored or updated pack switched off until you enable it.
  No pack downloads in the background.
- In **Installed**, choose a pack and **Remove** to delete both local
  versions. This works even after a listing disappears. Saves are kept.
  If a manual or bundled mod later claims the same ID, **Remove** still
  deletes only the catalogue copies. It leaves the other mod and its
  settings alone.
- **Storage** shows space used by packs, rollback copies and previews.
  Choose **Preview limit** to cycle between 128 MiB, off, 16, 32 and 64 MiB.
  The cache drops older images first. **Clear previews** leaves packs alone.

Offline, Discover shows the last verified listings and cached screenshots.
An expired index blocks new installs, updates and rollback until refreshed.
Existing verified packs can still run. A signed withdrawal blocks the exact
affected version once the device learns about it. Open **Storage → Refresh**
to check again. A missing game, unsupported API or conflict with a manual or
bundled ID can prevent installation.

Keep `mods/.catalogue/` together. It holds the signed history, installed
packages, receipts, rollback copies and preview cache. Moving a JAR out into
`mods/` bypasses catalogue management and can cause an ID conflict.

## Install a local JAR

These steps are for a computer. On Android, you can only add mods from the
Marketplace, under **Mods → Discover**.

1. Start OpenGGF from its own folder. If you're using the Java version, open a
   terminal there and run `java -jar engine.jar`, substituting the name of your
   JAR. This folder is where OpenGGF looks for `mods/`.
2. On the title screen, open **Advanced** (**More** on narrow screens) and
   choose **Import content**. Drop the mod onto the window or use **Browse files**.
   Check the name and type, then choose **Install disabled**.
3. **Mods** opens. Install any required mods first. Select each one and confirm
   to enable it. For a code mod, review the author and exact JAR hash before
   confirming again. **Code runs with your permissions.** Only trust a file
   from a source you trust. Each code dependency needs its own decision.
4. Choose **Apply**. This saves your choices and reloads mods at the title.
   Choose the game the mod is for, or look for a new entry for a standalone game.

**Did it work?** Open **Mods** again. Your mod should be listed and enabled.
If it's blocked, open **Details** and read the [finding](troubleshooting.md).
If the list is empty, check the folder, file extension and game build. Test,
trace and time-attack modes can exclude external mods.

### Other ways to install

- You can import a ZIP with a packed mod or one JAR at the root or inside
  one enclosing folder. Mutators install the same way. Dropping a package
  only inspects it. If you're in the editor, save or close your project and
  return to the title.
- The importer creates `mods/` if needed. It preserves existing files and
  refuses conflicting IDs or saved preferences. See the update steps below
  if you've installed the same mod before.
- You can also put a JAR directly in `mods/`, then choose **Mods → Apply**
  to scan the folder. The scanner skips nested folders and source projects.
- Use **Order** for independent mods. Required mods load before the ones
  that need them. If two mods change the same picture or song,
  the later applicable one wins. Changing the order can't fix a missing or
  incompatible dependency.

## Playing a mod

After **Apply**, select the mod’s card and press Start. **Show card** in the mod’s
details takes you to it. You can leave several
playable mods enabled. Each card runs with its required mods. The Sonic cards
still start the original games with your character mods and mutators. A mod
that adds both a menu and a character or other changes keeps those changes
active on the original game.

To start Sonic Survivors or Putt Putt Paradise as Tails, choose Tails as
the leader in Sonic 2’s **Game Setup**. Infinite Sonic requires Sonic alone.
Starting any of these cards leaves your saved team intact.

Press **L**, press the **right bumper** or tap **All cards** to see every
card. Move with the arrows or D-pad, or swipe to see more. To keep a mod on
the shelf, select it and tap **Pin card**, or press **Tab** or **View** and
confirm. Without pins, the shelf shows up to three mods, most recently
played first.

## Play a level that a friend made

Drop the file on the title window, or choose it under **Import content**. For a [shared level](../guide/creating/level-editor.md#share-your-level)
the page shows its cover, name and author. **Play now** starts the level at once, with its
own game and no save, and adds it to Mods. **Add to my mods** keeps it for later. In Mods,
choose the level and **Play**. A newer version of the same level replaces the older one.
If the ROM of its game is missing, the page names the game and the folder to put the file in.

A shared level holds no code, so there is nothing to trust first. **Edit a copy** opens the
project inside the file in the editor.

## Compatibility evidence

Details and Notices distinguish three levels for the active mod configuration:

- **OVERLAP:** a published contribution replaces another mod's contribution.
  The evidence names the target, winner and replaced owners. Ordinary overrides
  remain allowed; an overlap does not establish broken gameplay.
- **POSSIBLE CONFLICT:** an author declares incompatibility/exclusivity, or an
  attributed callback failed while other relevant mods were prepared. The engine
  reports the evidence without claiming those other mods caused the failure.
- **PLAY BLOCKED:** a mandatory dependency, ordering, allocation or registration
  contract prevents that mod's content from being prepared. A healthy dependency
  can appear as **RELATED BLOCKER** because it is part of the evidence, while its
  own content remains available. Details name the affected owners separately.

Author-declared conflicts and valid exclusive overlaps warn instead of disabling
the combination. Mandatory validation and the existing failed-owner/dependent
recovery still apply. A callback fault alone does not establish an incompatible
pair or justify blacklisting every enabled mod.

Reports include package versions/hashes and identify the active enablement/order
configuration. Pending changes apply only after Apply. Registration reports are
preparation evidence; audio overlaps use successful session publication and expire
when that presentation is retired. The engine retains at most 512 producer-owned
reports, preferring verified blockers when discarding old entries. A clean report
means no conflict was detected in these observed paths; arbitrary code interactions,
hangs and routes that become impossible are not certified compatible.

## Mods bundled with OpenGGF

Open **Mods → Discover** and choose **Bundled with OpenGGF** if prompted.
This works offline. Use Left and Right to change category, then Up and Down to preview a mod. Select
it to read the full description, credits and version. You can also tap the
category arrows and a listing. **Back** returns to the same place in the list.

To change an example, look for the [creator kit instructions](guides/discover-examples.md)
in its details. Work on your own copy of the source. The bundled example stays intact.

**Locate ROM** opens the usual file picker when the title cannot find the
mod's base cartridge. Some mods need more than one game, so check the
description too. **Show in Mods** highlights the installed entry. Switch it
on there and choose **Apply** to save your choices.

Without a configured feed, Discover only appears when the current list
contains a valid bundled example. You can also reach this list from the
**Bundled with OpenGGF** filter in Online mods. Manual installs
and damaged bundles stay in the manager, where **Details** explains any
problems.

The examples in the JVM distribution appear in **Mods** with a
**BUNDLED** badge. They are trusted by default, with no trust prompt, because
the build pins their exact JAR hashes. The engine still validates each example.

On desktop, the Time Attack and Boss Rush examples start enabled.
The MICA and TALON example starts disabled. Enable it and choose **Apply**.
Saved choices survive upgrades
(see [trust](concepts/trust.md#first-party-bundled-mods-a-deliberate-narrowing)).

- Switch an example off or on and choose **Apply**. The title reloads the mods.
  Your choice is kept in
  `mods/modstate.json` and survives engine upgrades. You can disable a bundled
  example. You cannot uninstall it from the manager.
- The universal jar carries bundled mods inside itself and extracts them to
  `saves/bundled-mod-cache/` (re-verified every start; safe to delete). A distribution
  with a `bundled/` folder beside the engine jar or native executable reads them
  from there instead. That folder is located from the application install directory;
  set `-Dopenggf.installDir=<dir>` only if you moved the executable away from it.
- When Discover offers a newer version of a bundled mod, the download is used in its place
  with the same on/off choice, order and saves. Removing the download, or a download
  which can no longer be used, brings the bundled version back.
- Do not copy a bundled mod into `mods/`: its id is reserved, so the copy is ignored and
  reported as `BUNDLED_MOD_ID_RESERVED`. A modified or damaged bundled jar is not loaded
  (`BUNDLED_MOD_*` errors); reinstall OpenGGF to repair it.
- Native packages include the Time Attack, Boss Rush and MICA and TALON examples.
  Trace, test and other deterministic launches never load bundled mods.

## Update or roll back

Replace the previous jar with the new one while at the master title. **Do not leave both
versions in `mods/`**: duplicate manifest IDs block all copies, regardless of filename
or which version you intended to enable. Keep a rollback copy outside `mods/`.

Choose Apply to rescan, select the updated code mod, and accept twice to renew trust for the new
hash. Its existing enablement/order is preserved; Apply loads the update.
Check dependencies again because their required ranges may have changed.
Data-only updates need no trust grant. Existing gameplay sessions retain their loaded files;
the title's Apply action rebuilds the catalog and runtime.
To decline an updated code mod, open Details and accept **Disable without trust**,
then Apply.

For rollback, return to the title, replace the jar with the previous version, Apply to rescan,
renew code trust if needed, and Apply again. Back up saves before changing versions when the author warns
of a save-format migration. Restoring an old mod does not reverse a save migration.

## Disable or uninstall

Disable in the manager, confirm any dependent cascade, and Apply. To
uninstall, return to the title and remove only the selected jar, then Apply to rescan. Keep `mods/modstate.json` and
saves unless you specifically want to reset your settings/progress.

Missing-owner mod-zone saves are preserved and fall back to a safe stock destination.
Reinstalling/re-enabling the owner can resolve their tagged destination again.
Standalone game saves live under `saves/<mod-id>/`; scene storage is under
`saves/mods/<mod-id>/`. A missing or incompatible standalone game has no playable
Continue route. Keep those files for reinstalls; do not assume a different mod with
the same display name shares its identity or save format.

Building distributions now requires Python 3.11+ with Pillow (CI uses 13.0.0) to
assemble the bundled character art. Override the Python executable with
`-Dbundled.python=/path/to/python` or omit bundled packaging with
`-Dopenggf.bundled.skip=true` for development-only builds.
