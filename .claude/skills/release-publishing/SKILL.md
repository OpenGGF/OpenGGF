---
name: release-publishing
description: Publish an OpenGGF GitHub release or diagnose a skipped release job in GitHub Actions, or upload the Cloudflare R2 fallback.
---

# Release publishing

Read [the publishing guide](../../../docs/project/release-publishing.md) and
inspect the release workflow at the commit being published or investigated.
Use [release rollover](../../../docs/project/release-rollover.md) when
promoting versions.

- A non-deletion push to `master` is the publication trigger. It runs
  validation/builds, then publishes a public release. Pull requests and
  manual dispatches do not publish; do not add a manual-dispatch step after
  delivering an authorized release to `master`.
- After publication, preserve `release/<version>` at the published tag when
  requested. Follow the rollover guide to synchronize release fixes and promote
  development branches; do not push the unchanged released version to `master`
  as part of branch housekeeping.
- Full ordinary validation is public-release-only: use explicit `-Pfull-suite`
  for release preparation. Plain Maven, category runs, PRs and routine manual CI
  use smoke. The Release workflow explicitly opts into the full suite.
- Before final public-release qualification, rebuild the project atlas with
  `python3 tools/project_atlas/generate.py --ref <reviewed-source-SHA>`, review
  it and commit the refreshed HTML. Follow the publishing guide's atlas refresh
  procedure: its embedded input SHA is provenance; qualify the resulting final
  candidate SHA, and leave tag creation to the authorized master-push workflow.
- Local release preparation also runs the existing AIZ1/HCZ1 obligation pilot
  with `--run --expected-candidate <reviewed-full-SHA>` and an absolute existing
  original S3&K ROM path. Strict mode binds the committed inventory and clean
  candidate inputs, checks before/after source/fixture/ROM state, rebuilds through
  the queue and rejects any missing, duplicate, failed or skipped required case.
  It remains a 26-case pilot; full-suite, guards, required ROM/trace and campaign
  gates remain separate. Keep ROMs local/private, never upload/copy/symlink them.
  Hosted builds and automatic publication remain independent of private fixtures;
  preserve the manual-ROM opt-in. Record concise results, not pass receipts.
- Development branches may intentionally share a candidate commit through
  `candidateBranchAliases`. Before master promotion, clear aliases and set
  `targetBranch=master`; never carry the shared-development alias into publication.
- Read the POM version and check its remote `v<version>` tag before pushing.
  The workflow creates the tag at the validated `github.sha` and rejects an
  existing tag. Do not pre-create, delete, or move tags to make a retry pass.
  A later release needs a new version rather than overwriting existing assets.
- Preserve session authorization: an authorized release push can proceed
  without another approval ceremony. A request to investigate a skipped job
  alone does not authorize a new push or publication. Do not describe a
  `master` push as validation-only.
- For a skipped job, inspect the event, ref, commit, workflow definition, and
  dependency results. Old runs can retain the former manual-only gate.
  Optional ROM validation and packaging steps for other operating systems
  can be skipped independently.
- Report the push-triggered run URL and distinguish queued/running builds
  from completed publication. Confirm the `release` job, release URL, tag,
  and all four downloads before claiming the release is published. Inspect
  partial publication before retrying a failed run.

## Cloudflare R2 download fallback

For an authorized release mirror upload, use the same verified distribution
files as the public release. Keep GitHub as the primary download source and
offer R2 as the fallback on the website. Use the actual release tag, including
its version suffix, as the directory under `releases/`. Mirror only the
release files approved for public distribution, including any required source
archive. Keep ROMs and private fixtures out of the upload directory.

On the release machine, the `openggf-release` S3 profile lives in
`~/.config/openggf/r2-release-s3.ini` with mode `0600`. It has object read/write
access to `openggf-downloads`. Set `AWS_SHARED_CREDENTIALS_FILE` for the
upload process so rclone reads the key directly. Keep the credential out of
Git, command arguments, logs, and the website. On a machine without the
profile, use a bucket-scoped R2 S3 credential provisioned for that machine.

From the directory containing the verified files, set `tag` to the approved
release tag and populate `assets` with the exact filenames available for that
release. Run the following in Bash with those variables set:

```bash
(
  set -euo pipefail
  export AWS_SHARED_CREDENTIALS_FILE="$HOME/.config/openggf/r2-release-s3.ini"
  : "${tag:?Set tag to the approved release tag}"
  : "${assets[0]:?List the verified release files in assets}"
  sha256sum -- "${assets[@]}" > SHA256SUMS
  for asset in "${assets[@]}" SHA256SUMS; do
    rclone copyto --immutable --checksum --s3-provider Cloudflare \
      --s3-endpoint https://a1bd33432673121bbf3947830bd18103.r2.cloudflarestorage.com \
      --s3-env-auth --s3-profile openggf-release --s3-no-check-bucket \
      "$asset" ":s3:openggf-downloads/releases/$tag/$asset"
  done
)
```

`--s3-no-check-bucket` keeps rclone from attempting bucket creation with the
object-only credential. `--immutable` makes a retry fail if it encounters a
different remote file. Verify the public `SHA256SUMS` and download each mirrored
asset from `https://downloads.openggf.com/releases/<tag>/` to compare its
SHA-256 with the local manifest before updating the website fallback. Confirm
the live fallback points at the verified tag and files.
