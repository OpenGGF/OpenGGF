# Isolated mod sessions

This guide is for OpenGGF developers testing isolated mods on `next`. Players should follow [Installing mods](installing-mods.md). An ordinary launch keeps 0.8's rules: a mod you trust runs inside the game, and no menu or setting switches it to isolated sessions.

The isolated player starts each selection in a fresh, restricted game process. Closing that session returns to the player. The player never enables a package just because you put a file in a folder or installed an update.

## Start the isolated player

On desktop, build the engine JAR and its [matching worker](../../tools/mod-isolation/README.md#exercise-the-packaged-game-on-linux), then run its developer entry point from the repository root. Substitute your version in the file name.

```sh
java --enable-native-access=ALL-UNNAMED \
  -cp target/OpenGGF-0.9.prerelease-jar-with-dependencies.jar \
  'com.openggf.desktop.DesktopHost$IsolatedRun'
```

On Android, build the [separate `isolatedMods` app](../../android/README.md#build-the-isolated-mod-player). It has its own application ID and data.

Without a qualified worker the player opens but refuses to start a mod. It never falls back to running the mod itself.

## Online mods

Choose **Mods → Discover → Online mods**. Opening Mods, Discover or the
source list works offline. Selecting a source checks its signed listings. No package
downloads until you choose to install, update or start a trial.

- **WebZone packs** shares the [public gallery](https://openggf.com/mods/)
  of reviewed music, reskins and campaigns. See
  [Discover a data pack](#discover-a-data-pack) below.
- **Marketplace** is the code-mod source. The isolated builds carry no feed, so it
  shows **Not set up** and makes no request. To test it, supply your own
  [signed catalogue](../../tools/mod-isolation/catalog/README.md) and keys.

Each source has its own keys, installation history and storage. If both
list the same ID, check the source beside the name in Mods. Removing a copy
from one source leaves the other in place. A session cannot load two
packages with the same ID.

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

On desktop, the library also lists regular `.jar` and `.ggfmod` files already in `mods/`. These are references to your own files. The file picker copies an installation into `isolated-imports/`. On [Android](../../android/README.md#import-a-mod), an isolated build on Android 14 or newer can import a package with Android bytecode. A desktop-only Java JAR needs conversion by its author. A package without code needs no conversion. Isolated Android builds support data packages from Android 10. Press **Back** to cancel a copy from a document provider. After installation, the library selects the installed copy.

If the player says the isolated runtime is unavailable, use a build with a [matching worker](../../tools/mod-isolation/README.md). A standalone Java download needs its companion runtime. Never run a downloaded mod with `java -jar`, a developer tool or an authoring command to get around a failure.

A session can use only the games you granted when you started it. If you choose **No game** and a mod supplies only Extras, its Extras menu opens first. To change game access, leave the session and start a new one.

## Play a shared level

Drop a [level from the editor](../guide/creating/level-editor.md#share-your-level) on the title window. A worker checks the file and reports only its text and cover, so the player's own process never opens it. **Play now** starts another worker with the level's game and no save. **Edit a copy** is the exception: it opens the project inside the file in the editor, as opening a project does.

## Leave a session

Press **Esc**, use the controller Back button or tap **II**. **Send Back to game** passes Back to a game menu. **Resume** continues play. **Save and exit** asks the game to finish writing its files. The player also requests a checkpoint every 15 seconds and on pause. This preserves files the game has written. It cannot save an arbitrary moment of gameplay. A crash, timeout or forced exit can lose changes since the last checkpoint.

A mod controls the picture inside its game. It can imitate a dialog. Leave through the player's own pause button before managing files or connections. OpenGGF never asks you to type account credentials into a mod.

The game receives two logical controllers. Each carries the directions, A, B,
C, X, Y, Z and Start. Your keyboard bindings stay in the player. A bound button
works even when typing is off. For compatibility with older scenes, Player 1
Start uses the game's own Start key (Enter by default). A scene that reads
Enter directly can still use it to confirm without also triggering pad Start.

For a typing game, pause and choose **Typing controls**, then **Allow while focused**. The group receives printable ASCII and selected game keys. This option starts off, turns off when focus leaves the game, and is unavailable while paired.

## Pair a second controller

Use matching desktop builds. Six-button pairing uses version 2 invitations
(`ogmp2.`). Older builds cannot join. Both players choose the same package
versions in the same order and grant the same games. Pairing defaults to the same computer. For a private LAN, the host can set `-Dopenggf.modPairAddress=192.168.1.23` when starting Java, substituting the computer's own private IPv4 address.

1. The host chooses **Invite second controller**, then **Copy private invite**. Share it privately with the intended guest. The invitation contains a secret. Clipboard history or sync can retain it.
2. The guest copies the invitation, chooses **Paste invite from clipboard**, checks the displayed address and chooses **Connect**.
3. The host chooses **Allow second controller**. The player clears the copied invitation if it is still on the host clipboard.

Each player runs a separate game. The host uses the normal save profile. The guest has a separate profile, even on the same computer. The peers exchange button states. They do not share a screen or a save, and the games can drift apart. A dropped connection releases the remote buttons. See the [controller protocol](../../tools/mod-isolation/multiplayer.md) for limits.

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

**Included** means the engine build supplied the package. The player checks its size and SHA-256 before use. It runs with the same isolation requirements as other packages. Update it by replacing the whole OpenGGF installation with a matching release. Time Attack and other first-party modes have to be selected in **Mods** too.

## Update or roll back

With a test feed, open **Online mods → Marketplace** to check for updates. **Update** replaces an installed version and checks exact dependency pins. **Undo last catalogue change** restores the preceding marketplace selection if it is still eligible. Known marketplace revocations block the same bytes even if they arrive by another route. Offline installations only know about revocations received so far.

Each combination of package hashes, order and cartridge grants gets a separate save profile. Note the 12-character ID in the pause menu before updating. To transfer progress, select the new version and games, then **Use a previous save**. Choose the previous ID and date. The new combination can read that data. The player keeps the original, and only copies into an empty destination. A mod update might use a different save format.

## Disable or uninstall

Leave the session to stop every selected mod. **Uninstall** removes an import or catalogue installation and keeps its saves. Rollback history can retain package bytes. Delete your own loose files from `mods/` yourself. **Manage session saves** lists profile IDs and dates. Deleting a profile there removes only that profile's progress.

## What the boundary covers

Treat every package as untrusted, including data archives, executable mods, imported files, dependencies and packages shipped with OpenGGF. An unavailable or failed restriction stops the launch.

A session receives only the selected packages, chosen cartridge images, its own save snapshot, language and volume preferences, and logical game input. The worker parses archives and manifests, links and runs mod code, decodes content, renders and rewinds. The player accepts bounded pixels, PCM and an opaque save for the active profile. It never uses a worker message as a host path, URL, class name or command. Profiles are keyed by the actual hashes, order and approved games. **Try once** skips existing saves and all save commits.

Mods in the same session can see and change that session's data. Malicious code can spoil progress, display misleading prompts, use resources or crash its game. A worker shares an operating system with the player. Keep the system up to date. Use a separate trial when unsure, and do not grant games or progress to a mod that should not see them.

The game picture belongs to the selected mods. A mod can draw a convincing login or system prompt. Never type a password, invitation, recovery code or other secret into the game.

Mods have no network access in a session. **Time Attack** offers solo runs only and keeps its bests in the session's save profile, up to 24 of them or 2 MiB. **Sitar Hero**'s direct connect and other [scene networking](guides/mod-scenes.md#direct-peer-messaging) work only in the ordinary game. `ggfmod run` also stays outside isolation: it runs your own source with your own privileges.

A mod's [settings page](settings.md) appears inside its session. Choose **Open game menu**, then **Settings → Mods**. To close Settings, press **Esc** and choose **Send Back to game**.

See [how catalogue releases are signed](isolated-catalog.md) and the [worker protocol](../../tools/mod-isolation/README.md#what-crosses-the-boundary).
