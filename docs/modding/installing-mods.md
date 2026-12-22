# Install, update and remove mods

[Creator handbook](index.md) · [Help with a blocked mod](troubleshooting.md)

**If you received a mod**, keep the `.jar` intact and follow the steps below.
Both the native package and the Java version of OpenGGF load music, reskins
and code mods. You don't need the creator kit to play.

**If you're making a mod**, use [the development launcher](getting-started.md#first-project)
while you edit. Come back here to try the final JAR the way a player will.

## Install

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
  that need them. If two mods change the same picture, song or startup scene,
  the later applicable one wins. Changing the order can't fix a missing or
  incompatible dependency.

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
