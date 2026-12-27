# Signed mod catalogues

The engine and WebZone can share a static, signed catalogue of reviewed
music packs, object reskins and editor campaigns. The standard desktop
build checks WebZone when you choose **Online mods**. In builds with an
official feed, [Discover](../installing-mods.md#discover-a-data-pack)
checks the configured feeds together when you first open it.
Use [`ggfmod`](../ggfmod.md) to validate and sign a
directory, check an isolated install and rehearse the player experience
locally. Opening Discover does not install packages.

## Try it with the music sample

From an extracted creator kit, use a POSIX shell with Java 25, Python 3 and
OpenSSL with Ed25519 support. The example creates a disposable test key and
generates the sample's original tone in a private working directory.

```sh
umask 077
work=$(mktemp -d)
mkdir "$work/input" "$work/music"
cp -R handbook/samples/phase4-gallery-music-pack/. "$work/music/"
python3 "$work/music/generate-assets.py"
mv "$work/music/generate-assets.py" "$work/"
sh ggfmod package --input "$work/music" --out "$work/input/music.jar"

openssl genpkey -algorithm Ed25519 -outform DER -out "$work/signing.der"
openssl pkey -inform DER -in "$work/signing.der" -pubout -outform DER -out "$work/pin.der"
expires=$(python3 -c 'from datetime import datetime, timedelta, timezone
print((datetime.now(timezone.utc) + timedelta(days=7)).strftime("%Y-%m-%dT%H:%M:%SZ"))')

sh ggfmod catalogue build --input "$work/input" --out "$work/repo-1" \
  --signing-key "$work/signing.der" --revision 1 --expires "$expires"
sh ggfmod catalogue verify --repo "$work/repo-1" \
  --public-key "$work/pin.der" --state "$work/state"
```

Expect one verified temporary install. Keep the PKCS#8 private key separate
from the input and output. Supply the verifier with an independently trusted
X.509 SubjectPublicKeyInfo public key. Both files use binary DER. Never take
the key from the repository being checked.

## Add a reviewed listing

Format 1 still works with the original commands. For format 2, give each
input package one review directory named after its manifest ID. With the
sample above, run these commands in the same shell.

```sh
id=openggf-gallery-music-sample
mkdir -p "$work/reviews/$id"
python3 - "$work" "$id" <<'PY'
import datetime, hashlib, json, pathlib, sys
root = pathlib.Path(sys.argv[1])
review = {
    "version": "1.0.0",
    "baseGame": "s2",
    "kind": "MUSIC",
    "sha256": hashlib.sha256((root / "input/music.jar").read_bytes()).hexdigest(),
    "added": datetime.date.today().isoformat(),
    "featured": False,
    "licence": "Local rehearsal",
    "notes": "An original test tone for the local gallery.",
    "provenance": "Generated using the included music sample."
}
(root / "reviews" / sys.argv[2] / "listing.json").write_text(json.dumps(review))
PY
sh ggfmod catalogue check --input "$work/input" --listings "$work/reviews"
sh ggfmod catalogue build --input "$work/input" --listings "$work/reviews" \
  --out "$work/gallery" --signing-key "$work/signing.der" --revision 2 --expires "$expires"
sh ggfmod catalogue verify --repo "$work/gallery" \
  --public-key "$work/pin.der" --state "$work/state"
```

The SDK checks the game and kind against the package. In-place updates must
keep both fields unchanged. Use a new ID if either changes.
Optionally add one to three non-interlaced PNGs next to `listing.json`.
Name them `1.png`, `2.png` and `3.png` without gaps. Each must fit 640 × 480
and 512 KiB before and after normalisation. The publisher decodes and
re-encodes each image and signs its size, dimensions and SHA-256. The
signed listing contains the ID, feature flag, date, notes, licence and
screenshot descriptors. Provenance stays in the review repository.

### Open the gallery locally

Use a disposable working directory and the matching JVM engine. Paste the
public pin into the configuration separately from the gallery. Never put a
signing key in the game directory, website, catalogue or app.

```sh
engine="$PWD/engine.jar"
pin=$(openssl base64 -A -in "$work/pin.der")
mkdir "$work/player"
(cd "$work/player" && java -Dopenggf.catalogue.directory="$work/gallery" \
  -Dopenggf.catalogue.key="$pin" -jar "$engine")
```

Open [Mods → Discover → Online mods](../installing-mods.md#discover-a-data-pack). The
sample needs a locally available Sonic 2 game to install. The game makes
no network request for this directory. The local example has its own
signing history. Use a fresh player profile if you start over with a new key.

To use a static service, replace the directory option with
`-Dopenggf.catalogue.url=https://catalogue.example.invalid/`. Supply an
HTTPS directory with the same layout and no redirects. Use independent
public pin distribution for every client. WebZone uses
`PUBLIC_MOD_CATALOGUE_URL` and `PUBLIC_MOD_CATALOGUE_KEY` with the same values.
Allow cross-origin GET from the site. Keep metadata short-lived and publish
the immutable objects first. The [desktop configuration](../../../CONFIGURATION.md#optional-mod-catalogue)
lets you replace or disable the public feed. Keep your signing key private.

## Review submissions as a set

The kit includes a starter repository in `tools/catalogue-repository/`.
The engine checkout keeps the same template in `tools/modding/catalogue-repository/`. Its README covers the PR review,
release asset URLs and the protected signing step. The workflow prepares
a downloadable artifact for review. It has no hosting credentials.

For an offline run, start with a copy of the template outside the kit. The
example below uses its empty withdrawal list and the review just created.
Use Python 3.10 or later and a POSIX shell.

```sh
kit="$PWD"
tools="$kit/tools"
cp -R "$tools/catalogue-repository" "$work/submissions-repo"
entry="$work/submissions-repo/submissions/$id/1.0.0"
mkdir -p "$entry" "$work/objects"
cp "$work/reviews/$id/listing.json" "$entry/"
printf '%s\n' 'https://github.com/example/pack/releases/download/v1/music.jar' > "$entry/source.txt"
hash=$(python3 -c 'import json,sys; print(json.load(open(sys.argv[1]))["sha256"])' "$entry/listing.json")
cp "$work/input/music.jar" "$work/objects/$hash.jar"
python3 "$tools/prepare_catalogue.py" "$work/submissions-repo" --kit "$kit" \
  --objects "$work/objects" --signing-key "$work/signing.der" --public-key "$work/pin.der" \
  --revision 3 --expires "$expires" --out "$work/distribution"
```

`--objects` reads local files by digest. Without it, the tool retrieves
the GitHub release assets named in `source.txt`. Omit the five signing and
output arguments for a credential-free validation run. The tool accepts
at most two reviewed versions per ID and up to 8 GiB of package bytes in
total. It advertises the newest by numeric version and retains the older
JAR at its immutable path. To compare a PR against a trusted checkout,
add `--baseline <approved-directory>`.

## What gets signed

`build` reads only regular `.jar` files directly under `--input`. It requires a
fresh output directory and stages all files before publishing it. Choose the
input by hand after reviewing origin, rights, credits, content and compatibility.
Validation checks the package structure and assets. It cannot settle those
editorial questions or prove gameplay quality.

| File | Contents |
| --- | --- |
| `catalogue.json` | UTF-8 [index](catalogue.schema.json) sorted by manifest ID, with a positive revision, a UTC expiry and a sorted list of withdrawn SHA-256 digests. |
| `catalogue.sig` | Raw 64-byte Ed25519 signature over the exact index bytes. Even whitespace changes invalidate it. |
| `packages/<sha256>.jar` | Exact reviewed package bytes, addressed by their lowercase SHA-256 digest. |
| `previews/<sha256>.png` | Format 2 screenshots requested individually by digest. |

Each release describes one mod ID, version, display name, authors, description,
stock base game, engine API range, pack kind, byte length and digest. The CLI
derives these fields from the retained package. No URLs, download paths,
enablement choices or code permissions appear in the index.

## Admission and limits

Choose one self-contained patch for a specific stock game per ID. The SDK and
player share data-only validation. Resolve warnings and errors before review. Include the root
mod manifest and optionally `README.md` and `LICENSE`. Packs can carry English
text in `i18n/source/` and translations in `i18n/locales/`. The remaining
inventory must match one of these kinds.

- **MUSIC** uses audio overrides, an audio manifest and declared WAV or Ogg assets.
- **RESKIN** uses art overrides with declared baked `.ggfs` object sheets.
- **CAMPAIGN** uses an editor-exported `campaign.json` and its baked level
  folders under `levels/`. Use stock music and omit Stageplay sidecars.

Keep build scripts, source images, classes, nested archives and native libraries
out of these packages. Java entrypoints, dependency chains, mixed pack kinds and
stock progression insertions are outside this format. Local mod import keeps its
own rules.

The index is limited to 2 MiB, 512 releases and 4,096 unique withdrawals.
A package can be at most 32 MiB. The total listed size is capped at 8 GiB.
The SDK applies a 128 MiB per-pack validation budget alongside the engine's
asset, decoder and archive limits. A build copies each release once into the
repository. Verification stages one package at a time and removes each test
installation. It keeps only the last authenticated index and signature plus
a lock file in `--state`.

## Withdraw a package

Remove the affected JAR from the input and build a new directory with a
higher revision, passing `--revoke <sha256>[,<sha256>...]`. Include **all**
previously withdrawn digests. Use `--revoke-file <file>` for one digest per
line instead of the comma-separated argument. An empty input is valid, so the last release
can be withdrawn. To try that after the example, run the following.

```sh
mkdir "$work/empty"
hash=$(python3 -c 'import json, sys
print(json.load(open(sys.argv[1]))["releases"][0]["sha256"])' "$work/repo-1/catalogue.json")
sh ggfmod catalogue build --input "$work/empty" --out "$work/repo-4" \
  --signing-key "$work/signing.der" --revision 4 --expires "$expires" --revoke "$hash"
sh ggfmod catalogue verify --repo "$work/repo-4" \
  --public-key "$work/pin.der" --state "$work/state"
```

The verifier should report zero installs. Verifying revision 1 again with
the same state now fails. Discover blocks those exact bytes from loading after it accepts
the withdrawal. The player can remove the stored copy in **Installed**.

## Trust and recovery

Use the same private state directory for each check of a given catalogue.
The verifier authenticates the bounded index before parsing, checks expiry
against the local clock, and rejects lower revisions, changed bytes at the
same revision, and any later index that drops a withdrawal. A higher signed
revision advances the local record **before** package checks. Missing or
damaged downloads therefore cannot undo a withdrawal. Repeating the exact
same unexpired revision lets you retry a failed check.

For every listing, the verifier checks size and digest before opening the
archive. It rechecks data-only admission and matches all fields to the signed
listing before using the ordinary importer in a fresh temporary directory.
Each check is independent of other installed mods, bundled IDs and saved
preferences.

The first check depends on the supplied key and clock. Deleting or restoring
old state loses the corresponding rollback protection. A corrupted checkpoint
fails closed. A configured client pins one public key. Changing it invalidates the old
receipts and cache. Plan key rotation and compromise recovery separately
before any public deployment. For a multi-key design see the
separate [TUF metadata roles](https://theupdateframework.io/docs/metadata/).

## OpenGGF's own mods

Format 3 lists the code mods made by OpenGGF. It carries no reviewed packs
from other creators, and formats 1 and 2 still never carry code. No released
build has a feed or keys for it yet.

Two different keys sign it. The **list key** signs `catalogue.json` like any
other catalogue, and has to be at hand whenever the list is renewed. The
**code key** signs one statement per mod: its listing, package digest, minimum
engine build and unsupported devices. It can stay offline between releases.
The game pins one list key and one or more code keys, so a spare code key can
take over without an engine update. It checks both signatures before it lists,
installs or loads a package, and again at each start.

### If the list key is stolen

A stolen list key can never introduce new code or change a signed package.
Every package still needs the code key. Until an engine update replaces the
pinned list key, its holder can do the following.

- Hide mods, show older signed versions as the current ones, or stop updates
  by publishing a list with a very high revision.
- On a **fresh install**, which has no saved list to compare with, offer any
  version the code key ever signed, including one that was withdrawn later.
- Withdraw good versions, so that they stop loading.
- Change the cover pictures.

These limits still hold. A game that has saved a list refuses a lower revision
and any list that drops a withdrawal it knows. An installed mod only moves to a
newer version unless the player chooses to go back. A version is only offered
if its signed minimum engine build and engine range fit the game. New
downloads start switched off.

### Switched-off mods

At start, the game reads and checks every package that is switched on before
any of its classes load. For the others it checks the signed receipt, the
withdrawal list and that the file is there with the right size. Switching one
on reloads the title, which checks it in full.
