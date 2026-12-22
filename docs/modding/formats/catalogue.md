# Local mod catalogue v1

A curator can use [`ggfmod`](../ggfmod.md) to sign a directory of reviewed
data packs and rehearse a clean install of each one offline. The game never
opens this directory. These commands have no hosting, upload, remote
download, player install or activation step.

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

Each release describes one mod ID, version, display name, authors, description,
stock base game, engine API range, pack kind, byte length and digest. The CLI
derives these fields from the retained package. No URLs, download paths,
enablement choices or code permissions appear in the index.

## Admission and limits

Choose one self-contained patch for a specific stock game per ID. Both commands
run the SDK validator and reject warnings as well as errors. Include the root
mod manifest and optionally `README.md` and `LICENSE`. The remaining inventory
must match one of these kinds.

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
previously withdrawn digests. An empty input is valid, so the last release
can be withdrawn. To try that after the example, run the following.

```sh
mkdir "$work/empty"
hash=$(python3 -c 'import json, sys
print(json.load(open(sys.argv[1]))["releases"][0]["sha256"])' "$work/repo-1/catalogue.json")
sh ggfmod catalogue build --input "$work/empty" --out "$work/repo-2" \
  --signing-key "$work/signing.der" --revision 2 --expires "$expires" --revoke "$hash"
sh ggfmod catalogue verify --repo "$work/repo-2" \
  --public-key "$work/pin.der" --state "$work/state"
```

The verifier should report zero installs. Verifying revision 1 again with
the same state now fails. A withdrawal applies to those exact bytes. It does
not remove an existing installation.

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
fails closed. This local exercise uses one key. A public service would still
need a trust bootstrap, key rotation and compromise recovery, such as the
separate [TUF metadata roles](https://theupdateframework.io/docs/metadata/).
