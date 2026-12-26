# Isolated Mod Catalog and Local Package Integrity

Phase 6 introduces a standalone, host-safe package verification and local storage layer under
`com.openggf.mods.marketplace` for distributing user-generated Java mods to the isolated mod
runtime without relying on legacy in-process discovery or `modstate.json` trust.

Only the developer [isolated player](isolated-sessions.md) uses this layer, and no build
carries a feed for it. For the ordinary game, see [Executable-mod trust](concepts/trust.md).

## Security Invariants

1. **No host JAR parsing or classloading:** The package manager treats every mod artifact strictly
   as an opaque byte stream. It never opens `ZipFile`, `JarFile`, `JarInputStream`, `URLClassLoader`,
   or bytecode analyzers in the host process.
2. **Caller-supplied Ed25519 trust anchors:** The player reads its Marketplace URL and public key
   from [distribution settings](../../tools/mod-isolation/catalog/README.md#distribution-configuration-meta-infopenggfisolated-catalogproperties), which no build includes.
   It passes pinned keys to the verifier through `CatalogTrustPolicy`. The feed cannot supply
   its own trust anchor.
3. **Exact raw-byte signatures:** Signatures are verified over
   `"openggf-isolated-catalog-v1\0" || exactPayloadBytes` using the JCA Ed25519
   provider on desktop or Bouncy Castle in the isolated Android apps. Each ID must pin a distinct
   public key, including revoked IDs. The verifier rejects a second ID for the same key even when
   one is raw and the other uses SPKI encoding. It verifies the exact signed payload before
   parsing its JSON.
4. **Strict separation from legacy `mods/` and `modstate.json`:** The isolated store root must be
   absolute, normalized, non-symlink, not named `mods`, disjoint from any configured legacy `mods/`
   directory, and free of `modstate.json`. Installing, updating or trying a package never writes
   to `mods/` or grants `modstate.json` trust.
5. **Bounded ingestion and exact integrity:** Incoming streams are read in fixed chunks up to the
   release's exact pinned `sizeBytes` (and policy `maxArtifactBytes`). Oversized streams abort
   immediately; truncated or SHA-256-mismatched streams leave no partial blobs or profile mutations.
6. **Mandatory reader reverification:** Listing, reading, launching, rolling back, and consuming
   trials re-open files with `LinkOption.NOFOLLOW_LINKS`, reject symlinks and path escapes, and
   reverify exact byte length, constant-time SHA-256, API compatibility, and revocations on disk.

## Scope and Limitations Relative to TUF

This verifier is intentionally compact and does **not** claim full compliance with
[The Update Framework (TUF)](https://theupdateframework.io/).

| Property | Covered here | Full TUF (out of scope here) |
| --- | --- | --- |
| Exact-byte Ed25519 verification | Yes (JCA `Ed25519`, domain-separated, M-of-N key threshold, key revocation) | Multi-role signatures |
| Strict bounded parsing | Yes (Jackson `STRICT_DUPLICATE_DETECTION`, unknown/duplicate field rejection, size/depth bounds) | Canonical metadata rules |
| Expiry and freshness | Yes (`publishedAt`, `expiresAt`, bounded `maxClockSkew` and `maxValidityWindow`) | Short-lived online Timestamp role |
| Rollback and equivocation protection | Yes (persisted monotonic `catalogVersion`, `publishedAt`, and `payloadSha256` per `catalogId`) | Cross-role Snapshot/Timestamp consistency |
| Digest revocation | Yes (signed `revocations[]` persisted monotonically and checked on install/update/rollback/trial/launch/read) | Target removal + metadata refresh |
| Immutable dependency pins | Yes (exact `modId`, `version`, `sha256`, `sizeBytes`, cycle/diamond/pin validation) | Delegated target metadata |
| Role separation (Root / Timestamp / Snapshot / Targets) | **No** — single signed catalog role | Yes |
| Automated root key rotation chain (`1.root -> 2.root`) | **No** — caller updates pinned keys in `CatalogTrustPolicy` | Yes |
| Per-creator delegated target roles | **No** | Yes |
| Mirror consistent snapshots | No. The player uses HTTPS with pinned origins and verifies exact bytes. | Yes |
| Tamper-resistant rollback anchor if local disk wiped | **No** — deleting local `state/catalog-watermark.json` resets rollback history | External/out-of-band root state |

The [distribution settings](../../tools/mod-isolation/catalog/README.md)
pin the catalogue URL, approved origins and public keys independently of
WebZone. The player refreshes only by explicit request and rechecks signed
cached metadata offline. An expired catalogue cannot authorise new installs.
Revocations last across updates and cover local files with matching digests.
A new installation cannot know about revocations it has never received.

In **Mods → Discover → Online mods → Marketplace**, the player shows the
signed name, summary, eligible version, code requirement and size of the
dependency set. Selecting **Options** opens the isolated player actions.
The [WebZone packs](formats/catalogue.md) browser has a different index,
trust pin and store. An identical mod ID never selects a different feed.

## Serialized Metadata Schemas

See `tools/mod-isolation/catalog/example-catalog-v1.json` for a standalone synthetic catalog payload
sample (no private key material is stored in the repository).

### Signed Catalog Envelope (`SignedCatalogEnvelope`, `formatVersion = 1`)

```json
{
  "formatVersion": 1,
  "payloadBase64": "<canonical standard Base64 of exact UTF-8 ModCatalogDocument JSON bytes>",
  "signatures": [
    {
      "keyId": "catalog-key-1",
      "algorithm": "Ed25519",
      "signatureBase64": "<canonical standard Base64 of 64-byte Ed25519 signature>"
    }
  ]
}
```

- `signatures` must contain 1..32 entries with unique `keyId` values and `algorithm == "Ed25519"`.
- Duplicate `keyId` entries are rejected so one key can never satisfy a threshold greater than 1.
- Any invalid signature from a pinned non-revoked key fails verification immediately.
- Signature input bytes are exact: `UTF8("openggf-isolated-catalog-v1\0") || base64Decode(payloadBase64)`.

### Catalog Payload (`ModCatalogDocument`, `formatVersion = 1`)

```json
{
  "formatVersion": 1,
  "catalogId": "openggf-isolated-example",
  "catalogVersion": 1,
  "publishedAt": "2026-12-21T00:00:00Z",
  "expiresAt": "2027-01-20T00:00:00Z",
  "packages": [
    {
      "modId": "shared-runtime-lib",
      "displayName": "Shared Runtime Library",
      "summary": "Pinned dependency example",
      "releases": [
        {
          "version": "1.0.0",
          "modApiRange": ">=0.7.0 <0.8.0",
          "artifact": {
            "fileName": "shared-runtime-lib-1.0.0.jar",
            "sha256": "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            "sizeBytes": 4096,
            "downloadUri": "packages/shared-runtime-lib/1.0.0/shared-runtime-lib-1.0.0.jar",
            "isolationMode": "ISOLATED_CODE"
          },
          "dependencies": []
        }
      ]
    },
    {
      "modId": "example-isolated-mod",
      "displayName": "Example Isolated Mod",
      "summary": "Sample mod with exact pinned dependency",
      "releases": [
        {
          "version": "1.0.0",
          "modApiRange": ">=0.7.0 <0.8.0",
          "artifact": {
            "fileName": "example-isolated-mod-1.0.0.jar",
            "sha256": "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
            "sizeBytes": 16384,
            "downloadUri": "packages/example-isolated-mod/1.0.0/example-isolated-mod-1.0.0.jar",
            "isolationMode": "ISOLATED_CODE"
          },
          "dependencies": [
            {
              "modId": "shared-runtime-lib",
              "version": "1.0.0",
              "sha256": "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
              "sizeBytes": 4096
            }
          ]
        }
      ]
    }
  ],
  "revocations": [
    {
      "sha256": "ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff",
      "reason": "Synthetic revoked artifact example",
      "revokedAt": "2026-12-20T12:00:00Z"
    }
  ]
}
```

Validation constraints:
- All JSON objects reject unknown fields, duplicate keys, and trailing tokens.
- `modId` follows `ModKeySyntax.requireManifestId` (`[a-z0-9][a-z0-9-]{0,63}`).
- `artifact.fileName` must match `[a-z0-9][a-z0-9._-]{0,123}\.jar` with no `..` substring.
- `artifact.downloadUri` (optional) must be either an `https://` URL (no `..`, no whitespace/control chars) or a relative path with no `.` / `..` / scheme prefix.
- Every `PinnedDependency` must resolve to an existing `(modId, version)` in the catalog with identical `sha256` and `sizeBytes`; self-dependencies, cycles, and diamond version/digest conflicts are rejected.

## Local Store Layout and Lifecycle

```text
<storeRoot>/
  .store.lock                          # serializes transactions across running player processes
  blobs/<sha256[0..1]>/<sha256>.jar    # immutable content-addressed verified blobs
  state/
    profile.json                       # installed packages, generation and rollback history
    catalog-watermark.json             # per-catalogId rollback & equivocation high-water marks
    revocations.json                   # monotonically retained verified SHA-256 revocations
  staging/txn-<uuid>/                  # private per-operation temp workspace with owner marker
  trials/<trial-uuid>/
    blobs/<sha256>.jar                 # isolated trial blobs (never linked to profile.json)
    trial.json -> consumed.json        # atomic one-use transition on consumeTrial()
```

### Lifecycle Semantics

- **Install (`install`):** Resolves transitive pinned dependencies, checks API compatibility and
  revocations, rejects conflicts with already-installed packages, streams and verifies missing blobs
  into `blobs/`, records pre-install state in rollback history, and atomically replaces `profile.json`.
- **Update (`update`):** Requires a strictly newer `SemanticVersion`, rejects updates that would
  break another installed package's exact dependency pin or conflict with remaining dependencies,
  stages and verifies new blobs before touching `profile.json`, prunes orphaned implicit dependencies
  from the active profile (retaining blobs for rollback), and commits atomically.
- **Rollback (`rollbackToPreviousGeneration` / `rollbackToGeneration`):** Re-checks every artifact in
  the target snapshot against revocations, API compatibility, dependency consistency, and on-disk
  exact size + SHA-256 before atomically restoring it as a new monotonic generation.
- **Uninstall (`uninstall`):** Rejects uninstalling any package still pinned by another installed
  package, optionally prunes unused implicit dependencies, and commits atomically.
- **Garbage Collection (`garbageCollectUnreferencedBlobs`):** Deletes blobs under `blobs/` referenced
  by neither the active profile nor any retained rollback history generation.
- **One-Use Trials (`stageTrial` / `consumeTrial` / `discardTrial`):** Stages artifacts in
  `trials/<trialId>/` without reading or mutating `profile.json`. `consumeTrial(trialId)` atomically
  renames `trial.json` to `consumed.json` (guaranteeing at-most-once consumption), checks expiry and
  revocations, reverifies every file on disk, and returns an immutable `VerifiedTrialSnapshot`.

## Java package manager

All public types live in `com.openggf.mods.marketplace`:

- `TrustedCatalogKey`: wraps caller-supplied Ed25519 keys (`fromPublicKey`, `fromX509Spki`, `fromRawEd25519`).
- `Ed25519SignatureProvider`: JCA verification abstraction (`jdkDefault()`, `forProvider(Provider)`).
- `CatalogTrustPolicy`: immutable policy builder (trusted keys, threshold, revoked key IDs, clock skew, validity window, catalog/artifact byte caps).
- `CatalogVerifier`: stateless verifier (`verifyEnvelopeJson`, `verify`, `verifyDetached`, plus `signPayload` for offline tooling/tests) returning package-sealed `VerifiedCatalog`.
- `ArtifactStreamSource`: functional interface supplied by the trusted player's downloader to stream raw artifact bytes for a `CatalogRelease`.
- `IsolatedPackageManager`: main thread-safe facade:
  - `verifyAndRecordCatalog(...)` / `verifyCatalogReadOnly(...)` / `catalogWatermark(...)` / `revokedDigests()`
  - `install(...)` / `update(...)` / `uninstall(...)` / `rollbackToPreviousGeneration()` / `rollbackToGeneration(...)`
  - `listInstalledPackages()` -> `List<InstalledPackageStatus>` (live on-disk `PackageHealthStatus`)
  - `readVerifiedPackage(modId)` -> `VerifiedPackageSnapshot`
  - The player selects packages for each session. Installation never starts a package or enables it for later sessions.
  - `stageTrial(...)` / `consumeTrial(trialId)` / `discardTrial(trialId)` / `cleanupExpiredTrials()`
  - `garbageCollectUnreferencedBlobs()`
- `VerifiedArtifactReader`: standalone re-verifying reader (`verify`, `readVerifiedBytes`, `copyVerifiedTo`) enforcing `NOFOLLOW_LINKS`, store-root containment, exact length, constant-time SHA-256, and revocation checks.
- `PackageIntegrityException`: checked exception carrying machine-readable `PackageIntegrityException.ErrorCode`.
