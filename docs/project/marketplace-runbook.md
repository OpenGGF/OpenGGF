# Marketplace runbook

How to put approved mods online, update them, take a bad one away and go back. Farrell or the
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
   in `mods.json` which aren't held back are there. Only [approved creator mods](#which-lists-can-go-with-a-release)
   can join them. At release time the marketplace must be up, the list must be current
   and **our new and changed mods must already be in it**.
   To look before a release:

       python3 tools/modding/marketplace/offline.py --output /path/to/OpenGGF-mods.zip

   It also refuses a packaged game which was built for a rehearsal or with other marketplace settings.

6. **Start the daily renewal check.**

       install -Dm644 -t ~/.config/systemd/user tools/modding/marketplace/openggf-market.{service,timer} && systemctl --user enable --now openggf-market.timer

   Check: `systemctl --user start openggf-market && journalctl --user -u openggf-market -n 4` says there is
   nothing to renew.

## Publish a player-made Java mod

1. **Build host.** Use the approved source export and our sandbox build. Check
   the build report against the owner's approval, including the SHA-256 of **our** `built.jar`.
   Never run the submitted build or use its JAR. Keep source, reports and accounts off the
   signing host. Stop if the export says the mod is hidden or withdrawn.
2. **Build host.** Put only our JAR and the approved cover in a private folder outside Git. Use the exact
   manifest ID for the folder name. The cover is a 104 × 60 opaque, non-interlaced RGB PNG
   (8 bits per channel, at most 24 KiB). Mark it **PLAYER MOD**. Released Discover screens
   show the picture and the manifest authors. They don't show the signed credit in
   `whatsNew`, and changing the author list in the feed would make installation fail.

       mkdir -p /private/approved/cloud-jump
       cp /private/export/cloud-jump/build/built.jar /private/approved/cloud-jump/built.jar
       cp /private/art/cloud-jump.png /private/approved/cloud-jump/cover.png
       sha256sum /private/approved/cloud-jump/{built.jar,cover.png}

3. **Development checkout.** Open a PR for [creators.json](../../tools/modding/marketplace/creators.json).
   On first approval, also append the ID and public credit (e.g. `"cloud-jump": "Sky"`) to
   [owners.json](../../tools/modding/marketplace/owners.json). This record is permanent.
   Never remove or reassign an ID, even after a withdrawal. Reserve our new mods here as
   `OpenGGF` too. Check the same person submitted any update, even if the public names match.
   The credit must match a manifest author. No creator mod can credit OpenGGF.
   Replace the example values and choose a category
   from `mods.json`. Omit `unavailable` if it runs everywhere and `minimumEngine` if the
   shared minimum works. Give a reason for each excluded platform. Java must work for
   the installation check. Keep all private review information out of this file.

   ```json
   {
     "id": "cloud-jump",
     "version": "1.0.0",
     "sha256": "<approved built.jar SHA-256>",
     "coverSha256": "<approved cover.png SHA-256>",
     "credit": "Sky",
     "kind": "CHALLENGE",
     "unavailable": {"android": "Requires a keyboard."},
     "minimumEngine": "0.8.20261230"
   }
   ```

4. **Release lead.** Finish any release in progress first.
   - For a new or returning ID, land the listing on every branch cutting releases **before**
     publishing. An absent creator is fine. An unknown ID stops the release.
   - For an update, review the higher version and fresh hashes in the PR. **Publish from
     the reviewed PR commit first**, then land the updated listing once the new version
     is live. Landing it early would require a version the site doesn't yet offer.
     If supported platforms change, pause releases through both steps. Check that every
     planned release meets the new minimum engine before publishing.
5. **Signing computer.** Transfer just the approved `ID/built.jar` and `ID/cover.png` pairs
   into `/private/approved` here. Use the clean checkout from step 4, Linux with Bubblewrap
   and a dedicated directory for test keys. Reinstall `openggf-market` from this checkout
   (step 1 of [First time](#first-time)) so `prepare` checks the credit and authors against
   every archived revision. Supply every listed creator on each build.

       python3 tools/modding/marketplace/build.py --creators /private/approved --output /private/review

   The builder checks both hashes before conversion. With creators listed, Bubblewrap
   isolates creator Android conversion, package inspection and installation (including
   `--verify`) from the network and signing keys. A sandbox failure stops the command.
   Before accepting the result the host checks every package and cover against the inputs.
   Only use reviewed builds. The tools read classes, manifests, pictures and other assets,
   including Ogg through native code. The sandbox does not establish that a mod is safe.
6. **Signing computer.** Read `review.md` as plain text. Check the authors against the
   approved credit, version, requirements, conflicts, platform exclusions and cover.
   Follow steps 2–5 of [Publish](#publish), including the printed `--verify` command
   before upload. Check its report too.

### Withdraw or hide a creator mod

A portal visibility change alone leaves the signed list untouched. Act on the export's
`withdrawn.json` and check the current list. Pause other publishes until both agree.
Run publication commands on the signing computer. Remove only the listing from
`creators.json` in the development PR. Always leave the entry in `owners.json`.

- **Withdraw** unsafe or recalled packages immediately. Run `openggf-market withdraw cloud-jump`
  to find the **published** SHA-256 values. Android conversion can change the hash. Follow
  [Take a bad mod away](#take-a-bad-mod-away), including upload, then remove the entry by PR.
- **Hide** without disabling installed copies by removing the entry in a clean publishing
  checkout and rebuilding with the remaining inputs. Use
  `openggf-market prepare /private/review --drop cloud-jump` in step 2, verify and upload
  as usual. Land the removal once the list no longer offers it. A hidden package can return
  on rollback, so check the proposed list before rolling back.
- Include dependent creator mods in the same removal. OpenGGF mods cannot require creator mods.
  Back up the revision and run `openggf-market check`. Never republish from a stale checkout.

### Which lists can go with a release?

The release takes the entire signed list. It cannot edit out one package. All our active IDs
are required. Creator IDs are optional so withdrawal or hiding never waits for an engine
change. For a listed ID the release accepts the checked-in version or a newer signed one
with the same supported platforms and a minimum engine the release meets. The approval
hash pins the input to the publisher. The code signature covers the final package.

An unknown ID still stops a release. A checkout predating an approval, including a tag with
the old exact-list check, cannot rebuild against that live list. Use its verified archived
release file for inspection or cut a release from an updated checkout. This doesn't change
what installed games can read. They still read format 3.

Older tags default to running the smallest available code mod, which could be a creator's.
Do not rerun those release workflows without explicitly using
`--check-marketplace hello-scene` on both attempts. New builds default to Hello Scene.

## Publish

Raise the version of every mod that changed. To tell players what is new, add a line to
[`mods.json`](../../tools/modding/marketplace/mods.json). Raise `minimumEngine` there only when a mod needs a
newer build than the first one with a marketplace.

**A mod which isn't ready** stays out with a `"heldBack"` line in `mods.json` that says why. It is then not
built, and neither the check of a signed list nor a release accepts a list which has it. Players who had it on
from an all-mods download are told so, once. To list it, delete that line, then publish.

1. **Build and check the mods**, from a clean checkout of the released code.

       python3 tools/modding/marketplace/build.py --creators /private/approved --output /path/to/new-folder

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
- For our own mods the next release waits until the marketplace has every required mod again.
  Publish the repair, hold the mod back, or take it out of `mods.json` and out of the `all-builtin-mods` list in `pom.xml`.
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
