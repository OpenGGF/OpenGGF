# Marketplace runbook

How to put OpenGGF's own mods online, update them, take a bad one away and go back. Farrell or the
release lead runs these steps, on the computer that holds the keys. Each command only says what it
would do until you add `--go`: run it once without, read it, then repeat it with `--go`.

| | |
|---|---|
| Tool | [`market.py`](../../tools/modding/marketplace/market.py), installed as `~/.local/bin/openggf-market` |
| Site | its own Cloudflare Pages project. **Never share one with the WebZone feed:** each upload replaces the whole site |
| Private folder | `~/.local/share/openggf-market`: settings, encrypted keys, every revision ever signed |
| Keys in service | the list key and the code key, encrypted for this account by systemd. They are only unlocked in a short process without a network |
| Backup | all four keys behind a passphrase, on a removable drive. The two spare keys are nowhere else. The tool refuses to keep keys or revisions inside a Git checkout |
| Game settings | `src/main/resources/META-INF/openggf/marketplace.properties`, one file for desktop and Android. Empty means no marketplace |

**One computer, one account, one queue.** Only `openggf-market`, on this computer, ever changes the site, and it
runs one command at a time. Never upload or roll back in the Cloudflare dashboard, with `wrangler` or from
another computer: Cloudflare keeps the last of two uploads and tells nobody. Nothing else may use the project.

The code key vouches for a mod's exact file. The list key says what is offered. Someone with only the
list key or only the website can't give players new code.

## First time

**Choose the address first. It is fixed in every build that ships.** An address on `openggf.com` can move
to another host later without a new build. A `pages.dev` address can't.

1. **Install the tool.** Repeat this whenever `market.py` changes.

       install -m 755 tools/modding/marketplace/market.py ~/.local/bin/openggf-market

   Check: `openggf-market --help` lists the commands.

2. **Create the site.** The account ID is on the Cloudflare dashboard, under Workers & Pages.

       openggf-market setup --url https://market.openggf.com --project openggf-market --account ACCOUNT_ID

   It puts up a site without a list. If it stops, run it again. Then add `market.openggf.com` under the
   project's **Custom domains**, and let Cloudflare create the DNS record. Check: the domain shows **Active**,
   and <https://market.openggf.com/catalogue.json> says "The OpenGGF Marketplace has no such file." The first upload
   needs that exact answer. It stops at a timeout, an error page or another site's page.

3. **Make the keys.** Use an empty folder on a removable drive and keep the passphrase somewhere else.

       openggf-market keys --backup /run/media/$USER/DRIVE/openggf-market-keys

   Check: it says both keys sign and the backup reads back. Unplug the drive.
   Every build knows the list key, the code key and a spare of each, so one lost or worn-out key never
   needs a new game update. **Losing both list keys or both code keys does.**

4. **Build and publish the first list**: steps 1 to 5 of [Publish](#publish). No build looks for it yet.

5. **Give the game its settings.** Put the output of this in `marketplace.properties`, in a pull request.

       openggf-market check --pins

   Check: `TestMarketplacePins` passes. Then build that branch with the Release workflow and, on each
   platform, get a mod, play it, restart and remove it. **Merging this pull request is what opens the
   marketplace to players**, with the next release. From then on the Release workflow also attaches
   `OpenGGF-mods.zip`, made by [`offline.py`](../../tools/modding/marketplace/offline.py) from the live list,
   and the release check refuses a release without it. It checks our signatures, every file, and that all mods
   in `mods.json` which aren't held back are there, and no other, in the version of that checkout or a newer
   one. So whenever a release is built, the marketplace must be up, its list must not have expired, and **new
   and changed mods must already be in it**.
   To look before a release:

       python3 tools/modding/marketplace/offline.py --output /path/to/OpenGGF-mods.zip

   It also refuses a packaged game which was built for a rehearsal or with other marketplace settings.

6. **Start the daily renewal check.**

       install -Dm644 -t ~/.config/systemd/user tools/modding/marketplace/openggf-market.{service,timer} && systemctl --user enable --now openggf-market.timer

   Check: `systemctl --user start openggf-market && journalctl --user -u openggf-market -n 4` says there is
   nothing to renew.

## Publish

Raise the version of every mod that changed. To tell players what is new, add a line to
[`mods.json`](../../tools/modding/marketplace/mods.json). Raise `minimumEngine` there only when a mod needs a
newer build than the first one with a marketplace.

**A mod which isn't ready** stays out with a `"heldBack"` line in `mods.json` that says why. It is then not
built, and neither the check of a signed list nor a release accepts a list which has it. Players who had it on
from an all-mods download are told so, once. To list it, delete that line, then publish.

1. **Build and check the mods**, from a clean checkout of the released code.

       python3 tools/modding/marketplace/build.py --output /path/to/new-folder

   Check: read `review.md` in that folder. This list is signed with test keys only.

2. **Sign it as the next revision.** Nothing is online yet.

       openggf-market prepare /path/to/new-folder

   Check: it names the mods you meant to change and no others. It refuses a mod which changed without a
   new version, went back a version, was withdrawn, or disappeared. It never signs Time Attack: online
   races compare its results, so it only comes with the game, and the game refuses it from the marketplace too.
   Boss Rush may be updated, because it has no online mode and changes no gameplay outside its own runs.
   If that ever changes, add it to `GAME_ONLY` in `market.py` and `CatalogueClient` first.

3. **Let the game check it.** Step 2 prints this command with its revision and keys filled in.

       python3 tools/modding/marketplace/build.py --verify REVISION_FOLDER --list-keys KEYS --code-keys KEYS --output /path/to/checked

   Check: it says how many mods it installed, from the feed and from files. `downloads/` then holds one
   file per mod, and `OpenGGF-mods.zip` with all of them, for players without a connection.

4. **Put it online.**

       openggf-market upload

   Check: "Every file on the site matches". If it stops halfway, run it again. It only continues while the
   site still serves the last list or this one. The timer never finishes it for you.

5. **Copy the archive to the backup.** It holds no keys.

       rsync -a ~/.local/share/openggf-market/{market.json,revisions} /run/media/$USER/DRIVE/openggf-market-archive/

To give up a revision you signed: `openggf-market discard`. Its number is never used again. If an upload was
tried, a player may have seen it: the archive keeps it, its versions count as published, and a withdrawal
can't be given up.

## Take a bad mod away

Name the exact file. With a mod's ID, this lists its files, old and current, and stops:

    openggf-market withdraw MOD_ID

Then name every bad one. The version offered now stays, unless you name it.

    openggf-market withdraw SHA256 [SHA256...]

Then `openggf-market upload`. Check: `openggf-market check` counts them as withdrawn.

- That file stops loading for everyone the next time their game reads the list, and **can never be listed
  again**. Saves are kept. Players who are offline keep it until then.
- **To repair it, publish a higher version.** Players who had the bad one are then offered the update.
- The next release waits until the marketplace has every mod again: publish the repair, hold the mod back, or
  take it out of `mods.json` and out of the `all-builtin-mods` list in `pom.xml`.
- The copy built into the game is not affected, and takes over again for those players.
- A mod which another one needs can only be withdrawn together with it.

## Go back

    openggf-market rollback REVISION

Then `openggf-market upload`. It offers the mods of that earlier revision again, except withdrawn ones.
**Players who already updated keep their newer version**, so withdraw a version that does harm.

## Renew

A list lasts 84 days. The timer signs a new date when 28 are left, with the list key only, and compares the
site with the archive every day. It only ever extends the date of exactly what is live. It stops with an
error if the site serves anything else, if a revision which changes more than the date is waiting when the
date is due, or if someone's upload was not confirmed. Nothing sends a message then, so look once a month:

    openggf-market check

If a list does run out, Discover says so and nobody can get mods. Installed mods still work.
By hand: `openggf-market renew`.

## Change a key

Nobody loses the marketplace or an installed mod this way, because builds accept every key they know, and
`marketplace.properties` keeps the old public keys **for good**.

1. **Use the spare**, from the backup. Every build already knows it. For the list key, put it to
   use with `openggf-market renew --now`. For the code key, [publish](#publish) again.

       openggf-market use-key /path/to/openggf-market-list-spare.pem

   Check: it says it is in service as the list key. For the code key, use `openggf-market-code-spare.pem`.

2. **Make the next spare**, in another empty folder on the drive. `code` works the same way.

       openggf-market spare list --backup /run/media/$USER/DRIVE/openggf-market-keys-2

   Check: the printed settings have one key more than before, and none less. Put them in
   `marketplace.properties` for the next release.

3. **Keep that new spare unused** until 84 days, the life of one list, after that release. Players on an older
   build then can't read the marketplace until they update. Their installed mods still work.

## When something is wrong

| Problem | Do this |
|---|---|
| Someone may have the code key | `use-key` the code spare and publish, then `use-key` the list spare and `renew --now`. The stolen key is only useful together with a list key and the website, so change the Cloudflare token too |
| Someone may have the list key | Lock the Cloudflare account, `use-key` the list spare and `renew --now`. A thief who also has the website can hide or withdraw mods, but not add code |
| A stolen key should stop counting | **Do not just delete it from `marketplace.properties`.** Players whose saved list or installed mods only that key signed would lose those mods, and Discover would stop with a storage error, because the game can't tell what that list had withdrawn. It needs a developer, a change to the game that handles those players, and a test of it. Until then the rows above keep players safe |
| Someone may have the website | Change the Cloudflare token, then `openggf-market restore` puts back the last list we published. The game refuses lists we did not sign |
| The computer is gone | Change the Cloudflare token first, so that the old computer can't publish. Copy `market.json` and `revisions` back to `~/.local/share/openggf-market`, `chmod -R go= ~/.local/share/openggf-market`, then `use-key` with the list key and the code key. If you published after that copy was made, stop and ask: the site is then newer than the archive |
| The site differs from the archive | Every command stops. Find out who changed it first. If it should not have changed, `openggf-market restore` |
| The marketplace must close | Empty `marketplace.properties` for the next release. Builds already out keep the last list until it expires, and keep their mods |

## Rehearse

The same commands work with throwaway keys and a local folder. Use `--home` for a scratch marketplace, and
`setup --directory FOLDER --url https://localhost:PORT` with a local HTTPS server for that folder.
`tools/modding/test_market.py` runs every step this way.
