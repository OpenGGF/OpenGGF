# Installing mods

Open **Mods** on the game shelf. On a supported installation, a fresh game process runs your selection. Closing that session returns to the ordinary game. The player never enables a package just because you put a file in a folder or installed an update.

## Online mods

Choose **Mods → Discover → Online mods**. Desktop and Android session
builds include both sources. Opening Mods, Discover or the source list
works offline. Selecting a source checks its signed listings. No package
downloads until you choose to install, update or start a trial.

- **WebZone packs** shares the [public gallery](https://openggf.com/mods/)
  of reviewed music, reskins and campaigns. See
  [Discover a data pack](#discover-a-data-pack) below.
- **Marketplace** has [isolated packages](isolated-catalog.md). Browse by
  content type and open a listing for its summary, version and total size
  including dependencies. **Options** offers **Try once** or **Install**.
  Installed items have **Play** and show **Update** when available.
  If a refresh fails, **Browse saved listings** uses the previous verified
  catalogue while it is valid. A new download still needs a connection.

Each source has its own keys, installation history and storage. If both
list the same ID, check the source beside the name in Mods. Removing a copy
from one source leaves the other in place. A session cannot load two
packages with the same ID. An unconfigured source shows **Not set up**.
Distributors can [configure either or both sources](../../CONFIGURATION.md#optional-mod-catalogue).

## Discover a data pack

Open **Online mods → WebZone packs**. The first visit requests the
[signed index](formats/catalogue.md) and its signature.

- Switch filters with Left and Right or a sideways swipe. **Compatible**
  checks for the required game on this device and a supported Mod API.
  The worker can receive S1, S2 and S3K cartridges. Packs that need a Sonic CD disc are unavailable.
  **Featured** is the curators' selection. **Recently added** uses the
  publication date. Music, reskins and campaigns have their own filters.
- Select a pack to read its description, credits, size, version, licence
  and release notes. Scroll with Up and Down. Choose **Screenshots** to
  load the first image, then use Left and Right to see the others.
- Choose **Install** and confirm the name, ID, size and version.
  A separate worker checks the data pack before installation. In Mods,
  choose **Play** and select the required cartridge to start a session.
- Check **Updates** for newer versions. **Update** keeps one previous copy
  when eligible. **Roll back** restores it and discards the newer one.
  Neither starts a session.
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
Existing verified packs can still run. Once the device accepts a signed
withdrawal, it blocks matching files from every source, including local
imports. The player checks again before launch, even after a wait for a
second controller. Open **Storage → Refresh**
to check again. A missing or unsupported game, an incompatible API or a
reserved bundled ID can prevent installation.

Keep `webzone-packs/` together. It holds the signed history, installed
packages, receipts, rollback copies and preview cache. The marketplace
stores its packages separately in `isolated-packages/`.

## Install a local JAR

1. Choose an **Included** package, **Import a file**, or an installed package. You can browse your own files offline.
2. **Try once** starts with an empty save area and discards it afterwards. **Install** keeps the package. For an installed, included or local file, choose **Play** to use its separate saves.
3. Choose which cartridges to share. For a two-game route, choose the pair that route uses. **No game** opens the game menu without cartridge access. With no cartridges installed, the player goes straight to the **No game** review. Pick **All three games** only when the mod needs all three and you have all three. Every mod in the selection can read the games and saves you share.
4. Choose **Start game** for a title replacement, patch or gameplay mod. **Open game menu** starts at the shelf inside the session, where mods can add items to Extras. Try one startup replacement at a time.

For a combination, use **Add to group** on each package, then **Play selected group**. A catalogue package brings its pinned dependencies. For loose files, add dependencies yourself. Group members share one worker and can affect each other. Never combine private work with an unfamiliar mod.

On desktop, the library also lists regular `.jar` and `.ggfmod` files already in `mods/`. These are references to your own files. The file picker copies an installation into `isolated-imports/`. On [Android](../../android/README.md#build-a-sideload-distribution), a sideload build on Android 14 or newer can import a package with Android bytecode. A desktop-only Java JAR needs conversion by its author. A package without code needs no conversion. Android sideload builds support data packages from Android 10. Press **Back** to cancel a copy from a document provider. After installation, the library selects the installed copy.

If the player says the isolated runtime is unavailable, use a build with a [matching worker](../../tools/mod-isolation/README.md). A standalone Java download needs its companion runtime. Never run a downloaded mod with `java -jar`, a developer tool or an authoring command to get around a failure.

A session can use only the games you granted when you started it. If you choose **No game** and a mod supplies only Extras, its Extras menu opens first. To change game access, leave the session and start a new one.

## Play a level that a friend made

Drop the file on the title window, or choose it under **Import a file**. For a [shared level](../guide/creating/level-editor.md#share-your-level)
the page shows its cover, name and author. **Play now** starts the level at once, with its
own game and no save, and adds it to Mods. **Add to my mods** keeps it for later. In Mods,
choose the level and **Play**. A newer version of the same level replaces the older one.
If the ROM of its game is missing, the page names the game and the folder to put the file in.

A worker checks the file and reports only its text and cover; the player's own process never
opens it. **Edit a copy** is the exception: it opens the project inside the file in the editor,
as opening a project does.

## Leave a session

Press **Esc**, use the controller Back button or tap **II**. **Send Back to game** passes Back to a game menu. **Resume** continues play. **Save and exit** asks the game to finish writing its files. The player also requests a checkpoint every 15 seconds and on pause. This preserves files the game has written. It cannot save an arbitrary moment of gameplay. A crash, timeout or forced exit can lose changes since the last checkpoint.

A mod controls the picture inside its game. It can imitate a dialog. Leave through the player's own pause button before managing files or connections. OpenGGF never asks you to type account credentials into a mod.

For a typing game, pause and choose **Typing controls**, then **Allow while focused**. The group receives printable ASCII and selected game keys. This option starts off, turns off when focus leaves the game, and is unavailable while paired.

## Pair a second controller

On desktop, both players choose the same package versions in the same order and grant the same games. Pairing defaults to the same computer. For a private LAN, the host can set `-Dopenggf.modPairAddress=192.168.1.23` when starting Java, substituting the computer's own private IPv4 address.

1. The host chooses **Invite second controller**, then **Copy private invite**. Share it privately with the intended guest. The invitation contains a secret. Clipboard history or sync can retain it.
2. The guest copies the invitation, chooses **Paste invite from clipboard**, checks the displayed address and chooses **Connect**.
3. The host chooses **Allow second controller**. The player clears the copied invitation if it is still on the host clipboard.

Each player runs a separate game. The host uses the normal save profile. The guest has a separate profile, even on the same computer. The peers exchange button states. They do not share a screen or a save, and the games can drift apart. A dropped connection releases the remote buttons. See the [controller protocol](../../tools/mod-isolation/multiplayer.md) for limits.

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

Open **Mods → Discover → Bundled with OpenGGF** to browse the examples included in your build. Use
Left and Right to change category, then Up and Down to preview a mod. Select
it to read the full description, credits and version. You can also tap the
category arrows and a listing. **Back** returns to the same place in the list.

To change an example, look for the [creator kit instructions](guides/discover-examples.md)
in its details. Work on your own copy of the source. The bundled mod stays intact.

**Locate ROM** opens the usual file picker when the title cannot find the
mod's base cartridge. Some mods need more than one game, so check the
description too. Choose **Options** to play the mod or add it to a group.

**Included** means the engine build supplied the package. The player checks its size and SHA-256 before use. It runs with the same isolation requirements as other packages. Update it by replacing the whole OpenGGF installation with a matching release. Time Attack and other first-party modes have to be selected in **Mods** too. Features that need direct network access are unavailable in a mod session.

## Update or roll back

Open **Online mods → Marketplace** to check for updates. **Update** replaces an installed version and checks exact dependency pins. **Undo last catalogue change** restores the preceding marketplace selection if it is still eligible. Known marketplace revocations block the same bytes even if they arrive by another route. Offline installations only know about revocations received so far.

Each combination of package hashes, order and cartridge grants gets a separate save profile. Note the 12-character ID in the pause menu before updating. To transfer progress, select the new version and games, then **Use a previous save**. Choose the previous ID and date. The new combination can read that data. The player keeps the original, and only copies into an empty destination. A mod update might use a different save format.

## Disable or uninstall

Leave the session to stop every selected mod. **Uninstall** removes an import or catalogue installation and keeps its saves. Rollback history can retain package bytes. Delete your own loose files from `mods/` yourself. **Manage session saves** lists profile IDs and dates. Deleting a profile there removes only that profile's progress.

See [what the isolation boundary covers](concepts/trust.md) and [how catalogue releases are signed](isolated-catalog.md).
