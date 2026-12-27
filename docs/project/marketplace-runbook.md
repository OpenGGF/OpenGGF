# Marketplace runbook

How to put OpenGGF's own mods online, update them, take a bad one away and go back. Farrell or the
release lead runs these steps, on the computer that holds the keys. Each command only says what it
would do until you add `--go`: run it once without, read it, then repeat it with `--go`.

| | |
|---|---|
| Tool | [`store.py`](../../tools/modding/marketplace/store.py), installed as `~/.local/bin/openggf-store` |
| Site | its own Cloudflare Pages project. **Never share one with the WebZone feed:** each upload replaces the whole site |
| Private folder | `~/.local/share/openggf-store`: settings, encrypted keys, every revision ever signed |
| Keys in service | the list key and the code key, encrypted for this account by systemd. They are only unlocked in a short process without a network |
| Backup | all three keys behind a passphrase, on a removable drive. The spare code key is nowhere else |
| Game settings | `src/main/resources/META-INF/openggf/marketplace.properties`, one file for desktop and Android. Empty means no store |

The code key vouches for a mod's exact file. The list key says what is offered. Someone with only the
list key or only the website can't give players new code.

## First time

**Choose the address first. It is fixed in every build that ships.** An address on `openggf.com` can move
to another host later without a new build. A `pages.dev` address can't.

1. **Install the tool.** Repeat this whenever `store.py` changes.

       install -m 755 tools/modding/marketplace/store.py ~/.local/bin/openggf-store

   Check: `openggf-store --help` lists the commands.

2. **Create the site.** The account ID is on the Cloudflare dashboard, under Workers & Pages.

       openggf-store setup --url https://store.openggf.com --project openggf-store --account ACCOUNT_ID

   Then add `store.openggf.com` under the project's **Custom domains**, and let Cloudflare create the DNS
   record. Check: the domain shows **Active**.

3. **Make the keys.** Use an empty folder on a removable drive and keep the passphrase somewhere else.

       openggf-store keys --backup /run/media/$USER/DRIVE/openggf-store-keys

   Check: it says both keys sign and the backup reads back. Unplug the drive.
   **Losing the list key and its backup, or both code keys, means the store only works again after a new
   game update.**

4. **Build and publish the first list**: steps 1 to 5 of [Publish](#publish). No build looks for it yet.

5. **Give the game its settings.** Put the output of this in `marketplace.properties`, in a pull request.

       openggf-store check --pins

   Check: `TestMarketplacePins` passes. Then build that branch with the Release workflow and, on each
   platform, get a mod, play it, restart and remove it. **Merging this pull request is what opens the
   store to players**, with the next release.

6. **Start the daily renewal check.**

       install -Dm644 -t ~/.config/systemd/user tools/modding/marketplace/openggf-store.{service,timer} && systemctl --user enable --now openggf-store.timer

   Check: `systemctl --user start openggf-store && journalctl --user -u openggf-store -n 4` says there is
   nothing to renew.

## Publish

Raise the version of every mod that changed. To tell players what is new, add a line to
[`mods.json`](../../tools/modding/marketplace/mods.json). Raise `minimumEngine` there only when a mod needs a
newer build than the first one with a store.

1. **Build and check the mods**, from a clean checkout of the released code.

       python3 tools/modding/marketplace/build.py --output /path/to/new-folder

   Check: read `review.md` in that folder. This list is signed with test keys only.

2. **Sign it as the next revision.** Nothing is online yet.

       openggf-store prepare /path/to/new-folder

   Check: it names the mods you meant to change and no others. It refuses a mod which changed without a
   new version, went back a version, was withdrawn, or disappeared.

3. **Let the game check it.** Step 2 prints this command with its revision and keys filled in.

       python3 tools/modding/marketplace/build.py --verify REVISION_FOLDER --list-key KEY --code-keys KEYS --output /path/to/checked

   Check: it says how many mods it installed, from the feed and from files. `downloads/` then holds one
   file per mod, for players without a connection.

4. **Put it online.**

       openggf-store upload

   Check: "Every file on the site matches". If it stops halfway, run it again.

5. **Copy the archive to the backup.** It holds no keys.

       rsync -a ~/.local/share/openggf-store/{store.json,revisions} /run/media/$USER/DRIVE/openggf-store-archive/

To give up a revision you signed and did not upload: `openggf-store discard`.

## Take a bad mod away

    openggf-store withdraw MOD_ID

Then `openggf-store upload`. Check: `openggf-store check` counts it as withdrawn.

- That file stops loading for everyone the next time their game reads the list, and **can never be listed
  again**. Saves are kept. Players who are offline keep it until then.
- **To repair it, publish a higher version.** Players who had the bad one are then offered the update.
- The copy built into the game is not affected, and takes over again for those players.
- A mod which another one needs can only be withdrawn together with it.

## Go back

    openggf-store rollback REVISION

Then `openggf-store upload`. It offers the mods of that earlier revision again, except withdrawn ones.
**Players who already updated keep their newer version**, so withdraw a version that does harm.

## Renew

A list lasts 84 days. The timer signs a new date when 28 are left, with the list key only, and compares the
site with the archive every day. Nothing sends a message if that fails, so look once a month:

    openggf-store check

If a list does run out, Discover says so and nobody can get mods. Installed mods still work.
By hand: `openggf-store renew`.

## When something is wrong

| Problem | Do this |
|---|---|
| Someone may have the code key | `openggf-store use-key /path/to/openggf-store-code-spare.pem`, publish, and remove the old key from `marketplace.properties` for the next release. Until players update, **the old key still works with the list key**, so check that one too |
| Someone may have the list key | Lock the Cloudflare account. They can hide or withdraw mods, but not add code. New keys need a new release |
| Someone may have the website | Change the Cloudflare token, then `openggf-store upload` after a new `renew` or `prepare`. The game refuses lists we did not sign |
| The computer is gone | Copy `store.json` and `revisions` back to `~/.local/share/openggf-store`, `chmod -R go= ~/.local/share/openggf-store`, then `use-key` with the list key and the code key |
| The site differs from the archive | Every command stops. Find out who changed it before you do anything else |
| The store must close | Empty `marketplace.properties` for the next release. Builds already out keep the last list until it expires, and keep their mods |

## Rehearse

The same commands work with throwaway keys and a local folder. Use `--home` for a scratch store, and
`setup --directory FOLDER --url https://localhost:PORT` with a local HTTPS server for that folder.
`tools/modding/test_marketplace_store.py` runs every step this way.
