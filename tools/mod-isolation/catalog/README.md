# Isolated Mod Catalog Distribution & Signing

`com.openggf.isolation.catalog.SessionCatalog` bridges the isolated player UI to
`com.openggf.mods.marketplace.IsolatedPackageManager` over a strict HTTPS transport and
an atomic local signed catalog cache.

**The feed is off.** No JAR, native image or APK carries the settings file, and turning
it on needs the project owner's decision. In the [isolated player](../../../docs/modding/isolated-sessions.md),
**Mods → Discover → Online mods → Marketplace** refreshes this source when a
build supplies one. The adjacent [WebZone packs](../../../docs/modding/formats/catalogue.md)
browser uses a separate signed index and public key. Configuring either
source leaves the other independent.

The [retained settings](isolated-catalog.properties) pin the
[Marketplace envelope](https://openggf-mods.pages.dev/marketplace/catalog.signed.json),
its HTTPS origin and a public key distinct from WebZone's. Without them,
`SessionCatalog.configured()` returns `false`. The Marketplace
makes no requests. Locally installed isolated packages continue to list,
play, uninstall and roll back normally.

For a local test of the real downloader and worker, run the
[loopback catalogue check](../README.md#test-a-signed-catalogue-through-to-playback).
It uses temporary credentials and leaves installed trust settings alone.

## Distribution Configuration (`META-INF/openggf/isolated-catalog.properties`)

The player reads a UTF-8 settings file at this classpath location. For a local
test, put a directory holding your own file ahead of the engine JAR.

```text
META-INF/openggf/isolated-catalog.properties
```

`TestIsolatedFeedNotPackaged` fails if the file returns to the engine's
resources or an Android source set, and the Android packager refuses it.
Use the separate
[`webzone-catalogue.properties`](../../../CONFIGURATION.md#optional-mod-catalogue)
for WebZone. Local play remains available on qualified hosts.

### Example Configuration (Placeholders Only)

```properties
# Exact HTTPS URL of the v1 SignedCatalogEnvelope JSON.
catalog.url=https://github.com/<org>/<repo>/releases/download/<tag>/catalog.signed.json

# Optional HTTPS base URL for relative artifact downloadUri entries.
# Defaults to the parent directory of catalog.url.
catalog.packageBaseUrl=https://github.com/<org>/<repo>/releases/download/<tag>/

# Comma-separated exact HTTPS origins (https://host or https://host:port) allowed
# for catalog fetches, artifact downloads, and HTTP redirects.
# GitHub Releases redirects asset downloads to release-assets.githubusercontent.com.
catalog.allowedOrigins=https://github.com,https://release-assets.githubusercontent.com

# One or more pinned Ed25519 public keys (canonical Base64 of 32 raw bytes or
# 44 RFC 8410 X.509 SPKI bytes). Keep private keys strictly offline.
# Each ID must pin a different public key, including revoked IDs.
catalog.key.release-2026-a=<canonical-base64-ed25519-public-key>

# Optional policy & transport bounds (shown with defaults):
catalog.signatureThreshold=1
catalog.revokedKeyIds=
catalog.maxClockSkewSeconds=300
catalog.maxValidityDays=90
catalog.maxCatalogBytes=1048576
catalog.maxArtifactBytes=134217728
catalog.connectTimeoutMillis=10000
catalog.readTimeoutMillis=15000
catalog.catalogTimeoutMillis=30000
catalog.artifactTimeoutMillis=120000
catalog.maxRedirects=3
```

Configuration loading fails closed on unknown properties, non-HTTPS URLs, wildcards,
userinfo/credentials in URLs, missing `catalog.url` or `catalog.key.<id>`, non-canonical
Base64 keys, or origins omitted from `catalog.allowedOrigins`.

## Security Properties

- **No automatic network activity**: `open()` and `list()` never perform network I/O.
  Metadata is fetched only when the caller invokes `refresh()`.
- **Strict HTTPS transport**: Uses standard `HttpsURLConnection` (JDK 25 and Android
  API 29 compatible) with automatic redirect following disabled, exact operator origin
  allowlisting on every hop, strict byte caps and wall-clock deadline checks. The client
  supplies no credentials or cookies. Keep process-wide authenticators and cookie handlers
  unset in the player since the connection can use those defaults.
- **Ed25519 & anti-rollback verification**: Envelopes are verified by
  `IsolatedPackageManager` / `CatalogVerifier` over exact UTF-8 payload bytes with domain
  separation (`openggf-isolated-catalog-v1\0`), expiry and clock-skew bounds, monotonic
  `catalogVersion` watermarks, and persistent SHA-256 digest revocations.
- **Atomic local signed cache**: Verified raw envelopes are written atomically to
  `<appFiles>/isolated-packages/catalog-cache/catalog-envelope.json` (strictly outside
  legacy `mods/`) and re-verified on reopen.
- **Host isolation & trials**: Artifacts are streamed as opaque bounded bytes verified
  against exact length and SHA-256 without ever parsing JARs in the host. One-time trials
  keep verified read-only file channels open until `releaseTrial()` or `close()` and
  discard trial staging directories on release without mutating the active profile.

## Offline Catalog Signing CLI

For an empty first edition, use empty `packages` and `revocations` arrays
if there is no prior history. Keep a stable `catalogId` and use a higher
`catalogVersion` on each renewal. Preserve previous revocations and refresh
before expiry, even for an empty catalogue. The default validity limit
is 90 days. Publish the signed envelope after any referenced files.

`tools/mod-isolation/catalog/SignCatalog.java` is a dependency-free JDK 25 offline tool
that generates Ed25519 keypairs and signs v1 catalog documents (see
`example-catalog-v1.json`) into the exact `SignedCatalogEnvelope` format verified by
`CatalogVerifier`.

```bash
# 1. Generate an offline Ed25519 signing keypair (keep the private key out of git):
java tools/mod-isolation/catalog/SignCatalog.java keygen \
  --key-id release-2026-a \
  --out-dir /secure/offline/keys

# 2. Sign exact catalog JSON bytes:
java tools/mod-isolation/catalog/SignCatalog.java sign \
  --key-id release-2026-a \
  --private-key /secure/offline/keys/release-2026-a.ed25519.pkcs8.b64 \
  --payload path/to/catalog.json \
  --out path/to/catalog.signed.json

# 3. Optional: add a second signature for M-of-N threshold signing:
java tools/mod-isolation/catalog/SignCatalog.java sign \
  --key-id release-2026-b \
  --private-key /secure/offline/keys/release-2026-b.ed25519.pkcs8.b64 \
  --payload path/to/catalog.json \
  --out path/to/catalog.signed.json \
  --append

# 4. Verify offline before publishing:
java tools/mod-isolation/catalog/SignCatalog.java verify \
  --public-key "$(cat /secure/offline/keys/release-2026-a.ed25519.spki.b64)" \
  --envelope path/to/catalog.signed.json
```
