# Submit a data pack

OpenGGF accepts music packs, object reskins and playable editor campaigns.
You can put a single exported level in a campaign. Include only material
you can redistribute. Leave out ROMs, extracted game assets, native libraries,
scripts and compiled Java.

1. Build a data-only package with the matching OpenGGF creator kit.
   Give every change a new version. Keep the ID of a pack you already own.
2. Attach the JAR to a GitHub release in your project. Calculate its SHA-256.
3. Open a pull request adding `submissions/<manifest-id>/<version>/`.
   Put a direct GitHub release asset URL on one line in `source.txt`.
   Add `listing.json` as shown below. Optionally include `1.png`, `2.png`
   and `3.png`, in sequence. Use non-interlaced PNGs up to 640 × 480 and
   512 KiB each before and after normalisation.
4. Keep the newest version and at most one older approved version of that
   pack. The catalogue lists the newest version. Git stores the review
   records and screenshots. The release assets stay with the creator.

```json
{
  "version": "1.0.0",
  "baseGame": "s2",
  "kind": "MUSIC",
  "sha256": "<64 lower-case digits from sha256sum>",
  "added": "2026-12-22",
  "featured": false,
  "licence": "CC0-1.0",
  "notes": "Adds an original title track.",
  "provenance": "I composed and recorded the track. The screenshots show my own project."
}
```

The SDK checks `baseGame` and `kind` (`MUSIC`, `RESKIN` or `CAMPAIGN`)
against the package. Use a new ID if either changes. The package manifest
supplies the title, description, authors and API range.
Give sources and permission evidence for every contribution in
`provenance`. It stays in this public review repository. Leave out private
details. Only curators set `featured` and confirm the original publication
date in `added`.

## Review

- Confirm ownership of the ID, continuity with prior releases, increasing
  versions, licence, sources and screenshot rights. Check the displayed ID,
  title and claims. Review binary contents, including the audio or art.
- Inspect the diff for unrelated workflow or policy changes. Check the
  exact download digest. The automated check allows only self-contained
  data and inspects assets and exported levels within fixed budgets.
  It cannot establish rights or reliably identify every disguised asset.
- Try the submitted version with the required game on a clean profile.
  Check the intended change, disable it and check that the original returns.
  Record results and the reviewed digest in the pull request.
- Remove withdrawn versions from submissions and append their package
  hashes to `withdrawn.txt`, one per line. Preserve earlier entries.
- When removing the last version, keep only `submissions/<id>/retired.json`
  with the approved game and kind, for example `{"baseGame":"s2","kind":"MUSIC"}`.
  This record reserves the ID without publishing a listing or fetching an asset.
  Replace it with a new version directory to resume publishing the same pack.
  A different game or kind needs a new ID.

## Maintainers

Copy this template into the separate catalogue repository. Create an empty
`withdrawn.txt` and `submissions/` with an empty `.gitkeep` if missing.
Protect the default branch, require maintainer approval and the validation
job, and restrict the `catalogue-signing` environment to the protected
default branch with an independent required reviewer. Store an immutable
40-digit OpenGGF commit containing the tools in `CATALOGUE_ENGINE_COMMIT`.
Set the repository variable `CATALOGUE_PUBLIC_KEY` to Base64 SPKI DER and
the protected environment secret `CATALOGUE_SIGNING_KEY` to Base64 PKCS#8
DER. Distribute the public pin independently to WebZone and the engine.

PR checks compare withdrawal history, pack identities and package hashes
for retained versions against the protected base. Only the trusted engine checkout runs
the validator. Pull requests have no signing step. After approval and merge,
dispatch the workflow on the reviewed default branch with a strictly increasing revision
and a future UTC expiry. Renew before expiry even if no packs changed.
The workflow outputs a seven-day review artifact. It has no deployment
credentials. Compare its revision, packages and cumulative withdrawals
with the current distribution before publishing. Rehearse the exact bytes
with the player and the WebZone checker. Upload immutable files first, then
the metadata pair together. A mismatched pair is rejected. Never upload
keys, review files or the checkout.

A withdrawal needs a new signed revision. Remove access to the withdrawn
object on the host, including cached copies. Publish a new revision for a
correction too. Never replace the bytes under an existing version or reuse
a revision. Make the preview and package paths immutable and reclaim objects
outside the approved two versions once prior indices have expired.

For an offline rehearsal use the engine checkout's
`tools/modding/prepare_catalogue.py` with the instructions in
`docs/modding/formats/catalogue.md`. Keep the checkout and keys separate.
