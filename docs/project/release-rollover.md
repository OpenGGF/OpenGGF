# Release rollover

The process for shipping the version on `develop` and promoting every branch
to the next one. Run it once per major release.

## The invariant

`pom.xml`'s `<version>` is the **only** declaration of which release a branch
carries. Runtime identity and generated artifact coordinates derive from it:

- `src/main/resources-filtered/version.properties` filters `${project.version}`
  into the jar, and `com.openggf.version.AppVersion` reads it at runtime.
- `.github/workflows/release.yml` greps the version out of `pom.xml` to name
  and smoke-validate artifacts.

Each branch is self-describing. Keep the macOS bundle version in
`src/packaging/Info.plist` aligned with the engine release line, and update
runnable artifact examples alongside each POM bump. The Mod API version is
independent: update its branch topology descriptor without implying API
publication or changing compatibility ranges.

## Version naming

| Branch | Role | Version form | Today |
|---|---|---|---|
| `master` | last released | `<major>.<YYYYMMDD>` | `0.8.<YYYYMMDD>` |
| `develop` | updates to the released line | `<major>.prerelease` | `0.8.prerelease` |
| `next` | the next release line | `<major>.prerelease` | `0.9.prerelease` |

A release stamps the date at the moment it is cut; prerelease branches never
carry a date. A second release on the same day adds a number, as in
`0.8.20261227.1`. Keep the three-part date version in `Info.plist`.

## Updates to the released line

Since 26 December 2026 `develop` prepares updates to 0.8, and 0.9 is built on
`next`. `develop` keeps the engine version `0.8.prerelease` and carries master's
published Mod API 0.8.0:

- Its descriptor sets `targetBranch=develop`, `masterLine=0.8`, `developLine=0.8`,
  `nextLine=0.9`, `currentApi=0.8.0`, `currentStatus=published` and
  `publishedBaselines=0.8.0`. This is the only case where `develop` may share
  master's line or name a published API.
- `master` and `next` may name the same shared lines. `master` does so only with its
  published API. `next` does so only with a candidate on its own line (`0.9.0`) and
  an API from the shared line (`0.8.0`) among its `publishedBaselines`. Keep the
  policy parser identical on all three branches.
- The signatures must match the published 0.8.0 list exactly, so an update keeps
  loading mods made for the release. Add new API on `next`.
- New entries go in `CHANGELOG.0.8.prerelease.md`. For a release, move them into
  a dated section at the top of `CHANGELOG.0.8.md` and leave the header of the
  prerelease file for the next update.
- [Decide on the racing build](release-publishing.md#prepare-and-publish) before
  each 0.8 update.

The rollover steps below apply when 0.9 ships.

## Shared development line

From 2026-10-20 until the 0.7 release, `develop` and `next` shared one commit and
`0.7.prerelease`, with `targetBranch=develop` and `candidateBranchAliases=next`.
The 0.7 promotion ended that arrangement: master carries `targetBranch=master`
with no alias, and develop (0.8) and next (0.9) have separate lines with their
own `targetBranch`. The integration record
[explains the fixed imported-history boundary](../architecture/validation/2026-10-20-shared-development-line.md#imported-history-audit)
for old next trailer/API-coupling debt; it never exempts resource checks or later work.

To share a line again, give the follower branch the leader's POM, bundle version
and examples, keep the leader's `targetBranch`, and name the follower in
`candidateBranchAliases`. A release promotion to master must always clear aliases
and use its own destination.

## 0.8 promotion

Use the [Dec 25 Mod API runbook](v0.8-mod-api-publication-runbook.md) alongside
the engine rollover below. The `0.7.0` candidate is retired at promotion.
Master freezes `0.8.0`. `develop` carries that published pin unchanged for
[updates to 0.8](#updates-to-the-released-line). `next` carries it as a baseline
and starts the compatible `0.9.0` candidate.

## Rollover steps

The September 12 rollover preserves `release/0.6.20260911` at the published
tag, synchronizes `master` into `develop`, merges `develop` into `next`, then
`next` back into `develop` before advancing the two development versions.
Keep the release branch at the tag; ordinary rollover work does not push
`master` and retrigger publication of an existing version.

Worked below as "0.6 ships", which promotes master 0.5 → 0.6, develop 0.6 →
0.7, next 0.7 → 0.8. Substitute your own numbers.

### 1. Gate

Do not start until `develop` satisfies the release gates: explicit
`python3 tools/testing/maven_queue.py -Dmse=off -Pfull-suite test -B`,
`python3 tools/testing/maven_queue.py -Dmse=off -Pguards test -B` separately, the trace no-regression policy in
`docs/status/trace-scope-release-<n>.md`, and the human end-to-end gameplay and
audio QA that automated gates cannot cover. Record the evidence in
`docs/changelog/v0.6-release-summary.md`.

### 2. Finalize 0.6 on `develop`

- `pom.xml` → `0.6.<YYYYMMDD>`, dropping `.prerelease`.
- `CHANGELOG.0.6.md`: final pass. It is frozen after release and changes only
  for factual corrections.
- `docs/changelog/v0.6-release-summary.md`: final validation results, known
  limitations, and the blockers that were accepted rather than fixed.
- `README.md` release section: rewrite the 0.6 entry as shipped rather than a
  development snapshot, and drop the "not a final release yet" status block.
  Keep it a **high-level summary** — see
  [the documentation obligation checklist](../agent-workflow/documentation-obligation-checklist.md).
- `RELEASE_NOTES_v0.6.prerelease.md` → `RELEASE_NOTES_v0.6.<YYYYMMDD>.md`,
  still a pointer to the release summary.
- After committing the intended source/version metadata, rebuild, review and
  commit the [project atlas](release-publishing.md#refresh-the-project-atlas-for-a-release)
  from that reviewed source SHA. Use the resulting final candidate SHA for
  release qualification; the atlas retains its input SHA as provenance.

### 3. Release

Merge the reviewed release into `master` in its separate worktree. Follow
[Publishing a GitHub release](release-publishing.md): check that the remote
version tag does not already exist, then push `master` when publication is
authorized. **The push automatically publishes** after validation and builds
succeed; no manual dispatch is needed.

Do not create `v0.6.<YYYYMMDD>` yourself; the workflow creates it at the pushed
commit and rejects an existing tag. Manual dispatch runs validation only.
Confirm the GitHub release and all four downloads before promoting branches.

### 4. Promote `develop` to 0.7

- `pom.xml` → `0.7.prerelease`.
- Create `CHANGELOG.0.7.md` from the accumulated "Unreleased (next / 0.7)"
  section of `CHANGELOG.md`, which is where next-branch prose lives until its
  release file is cut.
- `CHANGELOG.md`: move `0.6.<YYYYMMDD>` into the release-files list, point the
  0.7 line at the new file, and replace the 0.6 release-documentation section
  with 0.7's.
- Create `docs/changelog/v0.7-release-summary.md` and
  `docs/changelog/v0.7-prerelease-detailed.md`.
- Create `docs/status/trace-scope-release-7.md` with the no-regression policy
  for the new cycle.
- `README.md`: new 0.7 development-snapshot section; move 0.6 into previous
  releases.

### 5. Promote `next` to 0.8

- `pom.xml` → `0.8.prerelease`.
- `CHANGELOG.md`: retitle the unreleased section to "Unreleased (next / 0.8)"
  and empty it — its 0.7 contents moved to `CHANGELOG.0.7.md` in step 4.

### 6. Update the stated mapping

The following files describe the current branch topology. Update them:

- `AGENTS.md` — delivery and documentation section.
- `docs/agent-workflow/documentation-obligation-checklist.md` — "Which version
  am I writing for?".
- This guide, the README, and the current roadmap.
- `mod-api-release-policy.properties` — engine branch lines and candidate
  ownership; retain the API version and publication state unless separately
  releasing the API. Independent branches use their own `targetBranch`; shared
  development candidates may explicitly name the other branch in
  `candidateBranchAliases`. Clear aliases before release: the master
  push's release tests and any pull request into `master` pass
  `-DmodApi.destinationBranch=master`, so the promoted descriptor (and the
  `TestModApiReleasePolicy` expectation for it) must read `master` or the
  release is not published.

### 7. Sweep for stragglers

Version numbers leak into guides and status docs. After the bumps:

```bash
rg -l '0\.6' -g '*.md' . \
  | rg -v '\.worktrees|docs/(s1|s2|sk)disasm|target/|tools/tracechaser|CHANGELOG\.0|docs/changelog|docs/architecture'
```

Historical references stay as they are; only forward-looking statements ("the
current release is…", "deferred to 0.7") need editing. `CONTRIBUTING.md`,
`CONFIGURATION.md`, `ROADMAP.md`, `docs/guide/**`, and `docs/status/**` were
the ones that needed it last time.

## Verification

- Confirm the [required atlas refresh](release-publishing.md#refresh-the-project-atlas-for-a-release)
  is committed before final candidate qualification and the publishing push.
  Source/version changes require a new refresh and qualification of the resulting
  candidate. Do not pre-create a tag; the master-push workflow owns it.
- After committing the final promotion/version metadata, run the
  [local exact-candidate ROM pilot](release-publishing.md#local-exact-candidate-rom-qualification)
  with `--expected-candidate` set to the reviewed final SHA in that candidate's
  own checkout. Any subsequent commit needs qualification of its new SHA.
  The 27-case AIZ1/HCZ1 pilot supplements full-suite/guards, required ROM/trace
  validation and campaign gates; it does not certify them. Original ROMs remain
  local/private. Hosted builds and automatic master publication retain their
  existing graph; the manual ROM job stays opt-in.
- After the required release checks, run
  `python3 tools/testing/maven_queue.py -Dmse=off -Dmaven.test.skip=true clean package`
  in each promoted branch's own worktree and confirm `AppVersion` reports the new
  version. Cleaning prevents stale filtered `version.properties`; skipping tests
  avoids repeating unchanged validation during packaging.
- `git show <branch>:pom.xml | grep -m1 '<version>'` for all three branches:
  independent lines have different versions; intentionally shared development
  refs have the same version and an explicit candidate alias. Verify policy checks
  for both destinations. Master never uses a candidate alias.
- No `.prerelease` on `master`, and no date suffix on `develop` or `next`.


### Reviewed pre-rollover next resource history

The September 2026 promotion pins the already-published `next` snapshot
`218b8fff1a829c7a509331c453d2f3be7e51533b` as
`NEXT_ROLLOVER_RESOURCE_BASELINE` in both policy implementations. Its complete
9,689-entry tree passed the release resource audit before promotion. The pin
bounds resource-history replay alongside the existing released snapshot; it
is an immutable commit, not a moving branch or remote reference.

When that snapshot is an ancestor of the delivered tip, policy audits the
complete delivered tree and excludes only the pinned snapshots' ancestor
histories from per-commit resource replay. New commits and merge resolutions
remain checked, including violations introduced and removed after the pin.
This prevents old, already-published intermediate documentation from blocking
promotion while preserving checks on current work.

The same immutable snapshot separately bounds historical trailer and Mod API
coupling replay through `NEXT_ROLLOVER_TRAILER_BASELINE`. Promotion exposed
commit `262d46cc497bd98777f7fdc710f72f9984da6e02`, whose
`Known-Discrepancies: updated` declaration has no matching change to the
currently mapped discrepancy file. Rewriting this already-published history
would replace shared commits. Instead, the explicit frozen boundary admits
its ancestor declarations while every subsequent nonmerge commit retains
trailer mapping and API-coupling checks. The existing merge-trailer exemption
is unchanged. This declaration boundary does not bypass the complete resource
audit or extend resource admission to later commits.


`PUBLISHED_RELEASE_TRAILER_BASELINE` additionally pins published release commit
`37aeb6b84d6634457616c942187cdd40dd93c24f`, whose 8,415-entry tree passed the
resource audit. This admits only its ancestor trailer/API-coupling history
when that exact release is an ancestor of the delivered tip. In particular,
master dependency commit `53bf83e60721138622e21f4394655f40463577a2` predates
the release and has no seven-trailer declaration; master publication already
excluded it as previously published target history. Promotion must preserve
those shared commits rather than rewrite their messages. The existing master
release range handling is unchanged. Every commit after the immutable release
boundary retains normal checks, and the complete delivered resource tree is
still audited independently.

`REVIEWED_TRAILER_EXEMPT_COMMITS` admits two exact published `develop` commits
to the trailer and API-coupling replay only (approved 2026-11-05). Both
landed while CI did not validate `develop`/`next` pushes, and both fail the
0.7 promotion replay. `aafbb4ba77d87b91050a3ab982dbf2398038bf92` (2026-11-02)
has no documentation trailers; its changelog entry landed in `2c87d32a6`.
`306b960af2be7cea46dc8d1358d6c4507962fa40` (2026-10-22) changed the `@ModApi`
surface without updating the candidate pin; the current pin covers it. The list
names commits rather than an ancestor boundary, so their neighbours, the
resource audit and current pin checks are unaffected. `push-policy.yml` now
validates those pushes from the last successful check, so new debt is
reported on `develop` before promotion.
