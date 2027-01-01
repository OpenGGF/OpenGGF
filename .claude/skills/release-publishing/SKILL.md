---
name: release-publishing
description: Publish an OpenGGF GitHub release or diagnose a skipped release job in GitHub Actions.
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
  for release preparation. Plain Maven, `maven_queue.py --suite main|all`, PRs
  and routine manual CI use the bounded Main/smoke suite. The Release workflow
  explicitly opts into `-Pfull-suite` under `surfaceless-egl`.
- Before final public-release qualification, rebuild the project atlas with
  `python3 tools/project_atlas/generate.py --ref <reviewed-source-SHA>`, review
  it and commit the refreshed HTML. Follow the publishing guide's atlas refresh
  procedure: its embedded input SHA is provenance; qualify the resulting final
  candidate SHA, and leave tag creation to the authorized master-push workflow.
- Local Linux release preparation runs `maven_queue.py --suite all --forks 2`
  (Main Suite, `-Pguards`, and `i18n` checks/gap warnings), canonical trace
  verification via `maven_queue.py --suite trace --forks 2`, and the full
  replay sweep via `--suite trace-torture --forks 2 --fill-missing`. Check
  all seven inputs with `tools/testing/release_media.py` on a private runner.
  Run the [exact-candidate pilot](../../../docs/project/release-publishing.md#local-exact-candidate-rom-qualification)
  on the reviewed commit. Inspect `classify_surefire_skips.py` and
  `compare_release_traces.py` results, including permitted skips. Keep ROMs local/private, never
  upload/copy/symlink them. Hosted builds and automatic publication remain
  independent of private fixtures; preserve the manual-ROM opt-in. Record
  concise results, not pass receipts.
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
  and downloads before claiming the release is published. Windows x64, Linux x64
  and the universal JAR are required. Include the creator kit for a published
  API and verify macOS and Linux ARM64 when built. Check policy, test and required build
  results and inspect partial publication before retrying a failed run.
