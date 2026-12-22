# Install, update and remove mods

A mod is a `.jar`; keep it intact. Native packages and the JVM jar both load
code mods, music packs and object reskins. Code mods use the same trust prompts,
validation and fault handling on either build.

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

1. Use its distribution directory as the **working directory**.
   Launch the JVM jar with `cd /path/to/OpenGGF` followed by
   `java -jar /path/to/OpenGGF/engine.jar` (or the supplied universal jar).
2. Choose **Advanced → Import content** on the master title, then drop the mod or
   mutator `.jar` onto the window. **Browse files** uses the same importer. Review
   the package name/type and confirm **Install disabled**. A ZIP can contain a
   packed mod or one JAR at its root or inside one enclosing folder. Mutators
   are distributed as mods; they use the same install and trust flow.
   The importer creates `mods/` in the working directory and refreshes the title
   catalog. It preserves existing files and refuses conflicting mod IDs or saved
   preferences. Use the update procedure below for an existing mod.
   You can also copy a JAR directly into `mods/`, then open **MODS** and choose
   Apply to rescan. Nested directories and exploded source projects are not
   installed mods.
3. In **MODS**, which opens after import, select the mod and accept
   to enable it. Code mods ask you to review and trust the exact jar hash; accept
   again to grant trust. Validation is structural; code runs with full permissions.
4. Install the named compatible dependencies first and trust each code dependency
   individually. Enable cascades never grant unseen dependencies code trust.
5. Use Order to arrange independent mods. Dependencies load before their dependents;
   later applicable art/music/startup-scene overrides win. Details/Notices explain
   blocked entries and conflicts. Apply saves pending settings and reloads mods at the title.

If no mod appears, check working directory, `.jar` extension, manifest compatibility
and whether deterministic test/trace/time-attack mode excludes external mods.
If a mod is blocked, read Details and the [finding catalogue](troubleshooting.md).
An incompatible or missing dependency is not fixed by changing the load order.

Dropping a package only inspects it; it does not enable or trust code. Imports
of mods run at the master title. While editing, save or close the project and
return to the title to install a mod or mutator. Deterministic launches exclude
external content as before.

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

Open **Mods → Discover** to browse the examples included in your build. Use
Left and Right to change category, then Up and Down to preview a mod. Select
it to read the full description, credits and version. You can also tap the
category arrows and a listing. **Back** returns to the same place in the list.

**Locate ROM** opens the usual file picker when the title cannot find the
mod's base cartridge. Some mods need more than one game, so check the
description too. **Show in Mods** highlights the installed entry. Switch it
on there and choose **Apply** to save your choices.

Without a configured feed, Discover only appears when the current list
contains a valid bundled mod. It works offline. With a feed, select the
**Bundled with OpenGGF** filter and open the bundled list. Manual installs
and damaged bundles stay in the manager, where **Details** explains any
problems.

Some first-party mods ship inside the JVM distribution and appear in **MODS** with a
**BUNDLED** badge. They are trusted by default, with no trust prompt, because
the engine build itself pins their exact jar hashes; they are still validated like any
other code mod. Time Attack starts enabled. MICA and TALON and the additional mods
in `OpenGGF-universal-all-mods.jar` start disabled. Enable the mod you want to play
and choose Apply. For mods that replace a game's startup scene, enable one at a time.
Saved choices survive upgrades
(see [trust](concepts/trust.md#first-party-bundled-mods-a-deliberate-narrowing)).

- Disable or re-enable one like any mod, then Apply and restart. Your choice is kept in
  `mods/modstate.json` and survives engine upgrades. A bundled mod cannot be uninstalled
  from the manager; disabling it is the supported opt-out.
- The universal jar carries bundled mods inside itself and extracts them to
  `saves/bundled-mod-cache/` (re-verified every start; safe to delete). A distribution
  with a `bundled/` folder beside the engine jar or native executable reads them
  from there instead. That folder is located from the application install directory;
  set `-Dopenggf.installDir=<dir>` only if you moved the executable away from it.
- Do not copy a bundled mod into `mods/`: its id is reserved, so the copy is ignored and
  reported as `BUNDLED_MOD_ID_RESERVED`. A modified or damaged bundled jar is not loaded
  (`BUNDLED_MOD_*` errors); reinstall OpenGGF to repair it.
- Native packages carry the standard bundle of Time Attack and MICA and TALON.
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
