# Installing mods

Open **Mods** on the game shelf. On a supported installation, a fresh game process runs your selection. Closing that session returns to the ordinary game. The player never enables a package just because you put a file in a folder or installed an update.

## Discover a data pack

Open **Mods → Discover**. With a configured [catalogue](formats/catalogue.md),
this checks for new listings. Apply or discard pending changes in Mods first.
The first visit only requests a small signed index and its signature.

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

1. Choose an **Included** package, **Import a file**, or a catalogue item. The catalogue appears only when a distributor supplies a signed source. You can still browse your own files offline.
2. **Try once** starts with an empty save area and discards it afterwards. **Install** keeps the package. For an installed, included or local file, choose **Play** to use its separate saves.
3. Choose which available cartridge to share. **No game** opens the game menu without cartridge access. With no cartridges installed, the player goes straight to the **No game** review. Pick **All three games** only when the mod needs all three and you have all three. Every mod in the selection can read the games and saves you share.
4. Choose **Start game** for a title replacement, patch or gameplay mod. **Open game menu** starts at the shelf inside the session, where mods can add items to Extras. Try one startup replacement at a time.

For a combination, use **Add to group** on each package, then **Play selected group**. A catalogue package brings its pinned dependencies. For loose files, add dependencies yourself. Group members share one worker and can affect each other. Never combine private work with an unfamiliar mod.

On desktop, the library also lists regular `.jar` and `.ggfmod` files already in `mods/`. These are references to your own files. The file picker copies an installation into `isolated-imports/`. On [Android](../../android/README.md#build-a-sideload-distribution), a sideload build on Android 14 or newer can import a package with Android bytecode. A desktop-only Java JAR needs conversion by its author. A package without code needs no conversion. Android sideload builds support data packages from Android 10. After installation, the library selects the installed copy.

If the player says the isolated runtime is unavailable, use a build with a [matching worker](../../tools/mod-isolation/README.md). A standalone Java download needs its companion runtime. Never run a downloaded mod with `java -jar`, a developer tool or an authoring command to get around a failure.

A session can use only the games you granted when you started it. If you choose **No game** and a mod supplies only Extras, its Extras menu opens first. To change game access, leave the session and start a new one.

## Leave a session

Press **Esc**, use the controller Back button or tap **II**. **Send Back to game** passes Back to a game menu. **Resume** continues play. **Save and exit** asks the game to finish writing its files. The player also requests a checkpoint every 15 seconds and on pause. This preserves files the game has written. It cannot save an arbitrary moment of gameplay. A crash, timeout or forced exit can lose changes since the last checkpoint.

A mod controls the picture inside its game. It can imitate a dialog. Leave through the player's own pause button before managing files or connections. OpenGGF never asks you to type account credentials into a mod.

For a typing game, pause and choose **Typing controls**, then **Allow while focused**. The group receives printable ASCII and selected game keys. This option starts off, turns off when focus leaves the game, and is unavailable while paired.

## Pair a second controller

On desktop, both players choose the same package versions in the same order and grant the same games. Pairing defaults to the same computer. For a private LAN, the host can set `-Dopenggf.modPairAddress=192.168.1.23` when starting Java, substituting the computer's own private IPv4 address.

1. The host chooses **Invite second controller**, then **Copy private invite**. Share it privately with the intended guest. The invitation contains a secret. Clipboard history or sync can retain it.
2. The guest copies the invitation, chooses **Paste invite from clipboard**, checks the displayed address and chooses **Connect**.
3. The host chooses **Allow second controller**. The player clears the copied invitation if it is still on the host clipboard.

Each computer runs its own game. The peers exchange button states. They do not share a screen or a save, and the games can drift apart. A dropped connection releases the remote buttons. See the [controller protocol](../../tools/mod-isolation/multiplayer.md) for limits.

## Compatibility evidence

The authoring tools and engine use three levels of evidence when diagnosing a combination. The player does not display creator-supplied findings across the isolation boundary.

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

A clean compatibility report covers only the cases that ran. A combination can still hang, corrupt its own saves or block a route.

## Mods bundled with OpenGGF

Open **Mods → Discover** to browse the examples included in your build. Use
Left and Right to change category, then Up and Down to preview a mod. Select
it to read the full description, credits and version. You can also tap the
category arrows and a listing. **Back** returns to the same place in the list.

**Locate ROM** opens the usual file picker when the title cannot find the
mod's base cartridge. Some mods need more than one game, so check the
description too. **Show in Mods** highlights the installed entry.

**Included** means the engine build supplied the package. The player checks its size and SHA-256 before use. It runs with the same isolation requirements as other packages. Update it by replacing the whole OpenGGF installation with a matching release. Time Attack and other first-party modes have to be selected in **Mods** too. Features that need direct network access are unavailable in a mod session.

## Update or roll back

**Refresh catalogue** fetches signed metadata. **Update** replaces an installed version and checks exact dependency pins. **Undo last catalogue change** restores the preceding package selection if it is still eligible. Known revoked digests are blocked even if the same package arrives by another route. Offline installations only know about revocations received so far.

Each combination of package hashes, order and cartridge grants gets a separate save profile. Note the 12-character ID in the pause menu before updating. To transfer progress, select the new version and games, then **Use a previous save**. Choose the previous ID and date. The new combination can read that data. The player keeps the original, and only copies into an empty destination. A mod update might use a different save format.

## Disable or uninstall

Leave the session to stop every selected mod. **Uninstall** removes an import or catalogue installation and keeps its saves. Rollback history can retain package bytes. Delete your own loose files from `mods/` yourself. **Manage session saves** lists profile IDs and dates. Deleting a profile there removes only that profile's progress.

See [what the isolation boundary covers](concepts/trust.md) and [how catalogue releases are signed](isolated-catalog.md).
