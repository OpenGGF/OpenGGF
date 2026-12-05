# Publishing a GitHub release

**Pushing `master` automatically publishes a release** after validation and
all native and universal-JAR builds succeed. No manual dispatch is required.
The workflow is `.github/workflows/release.yml`; read its definition at the
commit being investigated when diagnosing a run.

## Trigger and outcome

| Action | Publish job |
|---|---|
| Push to `master` | Publishes after required builds succeed, provided the version tag is new. |
| Pull request (any base, non-draft) | Release workflow does not run. CI runs branch policy, the bounded smoke suite and guards, without native packaging. |
| Manual Release dispatch | Public release preparation: full-suite validation/build run only; does not publish, even on `master`. |
| Push to another branch or delete `master` | Release workflow does not run; `develop`/`next` pushes get CI smoke and branch policy. |
| Re-run a master push run | Can publish if the previous attempt did not create its version tag; inspect partial results first. |

The publish condition requires a non-deletion `push` event on
`refs/heads/master`. Builds or dependency failures can still prevent the
publish job from running. A manual dispatch is not a way to publish.

## Toolchain and platform requirements

Source and universal-JAR builds use JDK 25. Native packaging uses checksum-pinned GraalVM Community
25.4.4.1.1+1.1 for Windows x64, Linux x64, and macOS Apple Silicon; Intel macOS uses the JVM
distribution. The macOS leg is tolerated: since 0.7 its code-mod image needs about 5 GiB of live
compiler heap, more than the free 7 GiB `macos-15` runner keeps resident, so the build pages and
stalls. Its compile step stops after 45 minutes, and the release then publishes without
`OpenGGF-macos.zip`. Windows, Linux and the universal JAR remain required. The Java 25 migration does not enable preview APIs or optional VM
tuning. A manual dispatch on a candidate branch with `validate_roms=false`
checks hosted-platform packaging without publishing; it does not replace required
ROM/trace validation.

The release-policy descriptor selects the destination independently of the
engine version. Clear any `candidateBranchAliases` and set
`targetBranch=master` in the promotion. For the first immutable Mod API
release, follow the [Dec 25 Mod API runbook](v0.8-mod-api-publication-runbook.md).

## Prepare and publish

1. Prepare the versioned release in a separate `master` worktree, following
   [release rollover](release-rollover.md). Read the version from that commit's
   `pom.xml`. [Rebuild, review and commit the project atlas](#refresh-the-project-atlas-for-a-release)
   before fixing the final candidate SHA and running its release qualification.
   Regenerate the website hero reels from that candidate with
   `python3 tools/media/hero_reels.py build --game all --out <task-dir>`
   ([hero reels](../../tools/media/README.md#website-hero-reels)), review the
   contact sheets, then copy the reels and posters to OpenGGF-WebZone
   `public/media/` on a website branch.
   Run the full ordinary suite explicitly with
   `python3 tools/testing/maven_queue.py -Dmse=off -Pfull-suite test -B`,
   separate guards and required ROM/trace checks. Full suites are reserved for
   preparing a new public release; routine development and CI use smoke.
   `exhaustive-audit` remains separately manual even during release preparation;
   its configuration products and wording/terminology scans are not release gates.
   Complete the release gates on the reviewed final release candidate.
   Run the exact-candidate local route pilot below on the final committed
   candidate too. Qualification of a development ancestor does not qualify a
   later version bump, merge resolution or promotion commit.
2. Check the remote `v<version>` tag before pushing. The workflow rejects an
   existing tag rather than overwriting a published release. A later push
   with the same POM version will build but fail the existing-tag check; use
   a new release version when another release is intended. **Do not create
   the tag yourself** or delete/move an existing tag as a routine retry.
3. Once the reviewed release is ready and publication is authorized, push
   from the `master` worktree:

   ```bash
   git push origin master
   ```

   This is the publication trigger. It starts validation and builds, then
   creates a public, non-draft GitHub release. The workflow tags the exact
   pushed `github.sha`, not whichever commit a branch points to later.
4. Find the push run and verify its commit and job results:

   ```bash
   gh run list --workflow release.yml --branch master --event push --limit 5
   gh run view <run-id> --json headSha,event,status,conclusion,jobs,url
   ```

5. Confirm the `release` job succeeded and the release exists at `v<version>`,
   with Windows, Linux, and both universal-JAR downloads, plus macOS when its
   tolerated leg built. A release carrying a published Mod API also attaches
   `OpenGGF-creator-kit.zip` with the matching engine, SDK, Javadoc and testkit.

   ```bash
   gh release view v<version> --json tagName,isDraft,isPrerelease,url,assets
   ```

   A push accepted by GitHub, a green build, and uploaded Actions artifacts
   are intermediate results. Report publication after checking the release
   itself. For a failed or cancelled run, inspect its tag and any partial
   release before retrying.

## Refresh the project atlas for a release

Rebuilding the [project atlas](../architecture/audits/project-source-atlas.html)
is required during each public release preparation, after the version and source
candidate are prepared and before final candidate qualification or the publishing
push. The [generator guide](../../tools/project_atlas/README.md) describes the
source inventory, historical slider and Git activity/milestone views and their
limits. Generation itself needs Python and local Git history, not ROMs or Maven.

In the isolated release worktree, set `ATLAS_SOURCE` to the reviewed, committed
40-character source SHA with the intended POM version, then run:

```bash
python3 tools/project_atlas/generate.py --ref "$ATLAS_SOURCE"
```

Review the resulting `docs/architecture/audits/project-source-atlas.html` in a
browser. Check its source SHA and version, rightmost time-slider state, historical
presence styles, import/repository views and Git activity/milestone evidence.
Commit the refreshed HTML through the normal trailer/policy flow before final
release checks. If the source or version changes afterwards, refresh from the
new prepared source commit, commit the result and qualify the new final candidate.

The atlas deliberately records its **input** commit. Committing that generated
artifact creates a different SHA; trying to make the embedded SHA equal its own
containing commit would never converge. Record the resulting final committed SHA
as `RELEASE_CANDIDATE` and use it for candidate-bound qualification below. A later
promotion or merge commit likewise needs qualification of its actual pushed SHA.
The atlas's source pin is documentation provenance, not release validation.

Finish this refresh before the authorized `master` publishing push. Do not make
or move a version tag for it: the Release workflow creates the tag at the
validated pushed commit. This runbook step adds no publication trigger or hosted
validation job.

## Local exact-candidate ROM qualification

Keep original ROMs on the maintainer's machine or a private fixture runner.
Do not copy, symlink or upload them for this procedure. Hosted test totals do
not establish ROM qualification. Automatic master publication and the separate
manual `validate_roms` opt-in remain unchanged; neither requires a private
runner to finish hosted builds or publish.

In the isolated final release-candidate checkout, use a full commit SHA taken
from the reviewed candidate, rather than resolving a moving branch or using
the current HEAD as an implicit expectation:

```bash
python3 tools/testing/check_route_obligations.py --run \
  --expected-candidate "$RELEASE_CANDIDATE" \
  --rom "s3k=$S3K_ROM_PATH"
```

Set `RELEASE_CANDIDATE` to that reviewed 40-character lowercase SHA and
`S3K_ROM_PATH` to the absolute existing original locked-on S3&K ROM. Use Java 25;
run the testing guide's actual tool preflight with Lua 5.4 before release checks.
`--preflight` in place of `--run` checks candidate/ROM/fixture prerequisites
without executing or awarding coverage. Omit `--expected-candidate` for routine
mutable development; only the strict `--run` invocation binds qualification.

The strict mode reuses the committed
`tools/testing/aiz-hcz-route-obligations.json` inventory: 26 meaningful native
Sonic+Tails cases across six classes, covering independent AIZ1/HCZ1 routes,
seven AIZ1 and ten HCZ1 rewind spots, five HCZ1 arena widths, and both outgoing
reload boundaries. It does not permit a substituted inventory or old `--reports`.
It enforces HEAD equality, a clean checkout (optional research submodules
excluded), committed build/source contents, and no ignored extra source/fixture
inputs. It verifies the inventory's original S3&K SHA-1 and required fixtures,
then compares commit, source/build, fixture, inventory and ROM state at the
before/after boundaries, including queue waiting. Git `assume-unchanged` cannot
hide edited build inputs. Keep the checkout and inputs stable throughout; this
is boundary fingerprinting, not continuous filesystem surveillance.

Execution queues a clean rebuild with `-Dmse=off` and surfaceless EGL, uses a
unique temporary report directory under this checkout's `target/`, and requires
every exact case once, with no failure, error or skip. XML counters must agree
with individual cases and Maven must succeed. Short worktree locks protect
report creation, inspection and cleanup; no lock is held while requesting test
admission. Reports are consumed and removed on completion/cancellation; no pass
cache or receipt is retained. Record the concise command, commit, outcomes and
coverage limits in the existing release/task validation record.

This remains a **bounded route pilot**, not whole-release certification or a
joined AIZ-to-HCZ campaign. Full ordinary validation, fresh-JVM guards, required
ROM/trace checks and campaign gates remain release obligations. Verify original
S1/S2 ROM identities for their required checks separately; this pilot requires
only S3&K. Use the existing release skip classifier with truthful input
capabilities, trace coverage assertions and baseline/candidate trace comparator
for their respective lanes. They do not turn a missing/skipped pilot case into
coverage. Completion of these other gates, review of permitted skips and known
trace failures, matching the eventual pushed SHA, and authorization to publish
remain procedural: this local tool is not a GitHub status or publication gate.

## Bundled first-party mods

JVM and native distributions carry the first-party mods listed in the `openggf.bundled.mods`
property of `pom.xml` (comma-separated project directories in the `examples/` layout;
currently `racing/time-attack` and `examples/mica-and-talon`). During `package`, `BundledModPackager` compiles each project against
the engine build, packages it with the `ggfmod` validator, and rejects warnings except internal API
references in examples on the supported-consumption migration list. It writes the jars to `target/bundled/`, and pins their id, version, file, size and
SHA-256 in `META-INF/openggf/bundled-mods.json` inside the engine classes. The
`universal-jar` profile embeds the jars as `openggf-bundled/<file>`. The `native`
profile embeds the manifest and packages the same jars in `bundled/` beside the
executable (inside `Contents/MacOS` on macOS). The
[shared native recipe](../../tools/native-image/README.md) owns API/service retention,
runtime-loading checks and the native-only LWJGL JNI/Unsafe core selection.

The release workflow also builds `OpenGGF-universal-all-mods.jar` with
`-Puniversal-jar,all-builtin-mods`. That profile lists Time Attack and the top-level
projects under `examples/`. Add new top-level mods to its project list. Time Attack
starts enabled, and the other mods are available to enable in the Mod Manager.

The `universal-jar` job fails unless the jar contains the manifest and every listed jar
with its pinned size and hash. It checks the catalog and startup defaults for both editions. The native packaging smoke check
requires every manifest-listed jar and Community runtime notices on Windows,
macOS and Linux. Each image also audits retained members and loads bundled Time
Attack through normal Engine boot before packaging. To check the pipeline locally with a test payload:

```bash
python3 tools/testing/maven_queue.py -Dmse=off -DskipTests -Puniversal-jar \
    -Dopenggf.bundled.mods=examples/hello-scene package
```

See [trust](../modding/concepts/trust.md#first-party-bundled-mods-a-deliberate-narrowing)
for why only the pinned hash is trusted by default.

## Website refresh after publication

After `release` succeeds, the separate `notify-website` job sends an
`engine-release` repository dispatch to `OpenGGF/OpenGGF-WebZone`. That site's
refresh workflow updates its release cache and pushes a commit when it changes;
Cloudflare Pages then rebuilds the static site. The notification is part of the
publishing workflow because a release created with `GITHUB_TOKEN` does not
trigger another workflow listening for `release: published`.

Configure the **engine repository's** Actions secret `WEBZONE_DISPATCH_PAT`
with a fine-grained token whose resource owner is `OpenGGF`, repository access
is limited to `OpenGGF-WebZone`, and repository permission is **Contents: write**
(Metadata: read is included). Complete any organization approval required for
the token. The engine's ordinary `GITHUB_TOKEN` cannot write to the website repo.
See GitHub's [repository dispatch permissions](https://docs.github.com/en/rest/repos/repos#create-a-repository-dispatch-event).

A missing secret or rejected API request fails `notify-website`; the engine
release has already been published. Fix the credential and rerun **only the
failed job**, rather than all jobs, to avoid attempting to publish the same tag.
For immediate recovery, run:

```bash
gh workflow run refresh-on-release.yml --repo OpenGGF/OpenGGF-WebZone
```

The website also has a daily scheduled refresh as a backstop. Confirm the cache
refresh run, its Cloudflare Pages check, and the version/download links served
at [openggf.com](https://openggf.com) before reporting that the website updated.

## GitHub outage contingency

GitHub blocked the organization's Actions on 2026-12-04 while `git push` to
github.com kept working. The workflows therefore also run unchanged on a
self-hosted Gitea Actions back end, and publish without GitHub releases:

| Role | Host |
|---|---|
| Public repository, tags and release notes | Codeberg, `codeberg.org/OpenGGF/OpenGGF` (Forgejo). We push to it; it cannot pull-mirror GitHub. |
| Builds and deploys | Gitea at `home.jamesj999.co.uk:3000`, repository `OpenGGF/OpenGGF`, a pull mirror of Codeberg. |
| Downloads | Cloudflare R2, served at `https://downloads.openggf.com`. Binaries never go on Codeberg. |

Each workflow sets `ON_GITHUB` once, from `github.server_url`, and gates the
GitHub-only steps on it. On GitHub nothing changes. Elsewhere:

- `release.yml` stages every release file plus `OpenGGF-<version>-source.tar.gz`
  (a `git archive` of the released commit, for GPL-3 corresponding source) and
  `SHA256SUMS` with [`tools/release/contingency_release.py`](../../tools/release/contingency_release.py),
  uploads them to `releases/<version>/`, pushes tag `v<version>` to Codeberg,
  creates a notes-only Codeberg release that links the R2 files and checksums,
  and only then writes `releases/latest.json` (version, tag, commit, date, and
  each file's name, size, SHA-256 and URL). Before building the release it
  rejects a version whose tag exists on the Gitea mirror, Codeberg or GitHub, or
  whose `releases/<version>/` prefix exists in R2. Versions are never reused.
- `notify-website` prints a reminder instead of dispatching to OpenGGF-WebZone;
  refresh the website by hand. It never fails the release.
- `ci.yml`'s `deploy-multiplayer` uploads the rolling server to
  `multiplayer/<RELEASE_TAG>/openggf-racing-server.zip` in R2, where the AMP
  template downloads it from `https://downloads.openggf.com/multiplayer/{{ReleaseTag}}/`.
  Gitea ignores `environment:`, so the branch values come from repository
  variables, and `smoke` has no 30-minute quiet period.
- Artifact steps use `actions/upload-artifact@v3`/`download-artifact@v3`:
  the official v4 actions treat Gitea as GitHub Enterprise Server and stop.
- The push-policy checks cannot query GitHub's run history, so they validate
  the push's own range (a new branch: everything since `master`). A superseded
  or failed run's commits are not re-checked there; re-run policy locally with
  `bash .githooks/validate-policy.sh ci-push <base> <head> <branch>` when in doubt.

### Gitea setup

- Enable Actions on the mirror repository. Confirm that a mirror sync starts the
  `push` workflows; trigger a sync after pushing to Codeberg with **Synchronize
  now** or `POST /api/v1/repos/OpenGGF/OpenGGF/mirror-sync`.
- Leave `[actions] DEFAULT_ACTIONS_URL = github` so `actions/*` resolve from github.com.
- Runners only build pushes to our own branches. Do not add fork pull-request
  workflows on them.

| Runner label | Runs | Needs |
|---|---|---|
| `ubuntu-latest` | policy, tests, guards, Linux native, universal JARs, release, multiplayer deploy | Ubuntu image with `sudo`/apt, `git`, `curl`, `python3` and `python3-venv` |
| `windows-latest` | Windows native package | MSVC Build Tools, Python 3.12, PowerShell 7 (`pwsh`) and Git Bash (`bash`) on `PATH` |
| `macos-15` | macOS native package (optional; never blocks) | Apple Silicon Mac |
| `self-hosted`, `release-fixtures` | manual ROM validation and trace replay | ROM paths as before |

### Secrets and variables

| Host | Name | Kind | Used by |
|---|---|---|---|
| Gitea | `R2_ACCESS_KEY_ID`, `R2_SECRET_ACCESS_KEY` | secret | release, multiplayer deploy (R2 token with Object Read and Write on the bucket only) |
| Gitea | `R2_ENDPOINT` | variable or secret | `https://<account-id>.r2.cloudflarestorage.com` |
| Gitea | `R2_BUCKET` | variable or secret | the bucket behind `downloads.openggf.com` |
| Gitea | `DOWNLOADS_BASE_URL` | variable, optional | public base URL; defaults to `https://downloads.openggf.com` |
| Gitea | `CODEBERG_TOKEN` | secret | Codeberg tag push and release (`write:repository`, from an account with write access) |
| Gitea | `AMP_URL`, `AMP_USERNAME` | variable | multiplayer deploy, as on GitHub |
| Gitea | `AMP_PASSWORD` | secret | multiplayer deploy (repository-level; no environments) |
| Gitea | `AMP_INSTANCE_ID_DEVELOP`, `AMP_INSTANCE_ID_NEXT` | variable | AMP instance per branch |
| Gitea | `RELEASE_TAG_DEVELOP`, `RELEASE_TAG_NEXT` | variable | R2 folder per branch under `multiplayer/` |
| Gitea | `SONIC1_ROM_PATH`, `SONIC2_ROM_PATH`, `S3K_ROM_PATH` | variable | `release-fixtures` jobs, as on GitHub |
| GitHub | `WEBZONE_DISPATCH_PAT`, environment `AMP_INSTANCE_ID`/`RELEASE_TAG`/`AMP_PASSWORD`, repository `AMP_URL`/`AMP_USERNAME`, ROM paths | unchanged | unchanged |

### Publishing during an outage

1. Prepare the release exactly as above. Push `master` to Codeberg and to
   GitHub, then synchronize the Gitea mirror.
2. Watch the Release run on Gitea. Confirm the Codeberg release, the files under
   `https://downloads.openggf.com/releases/<version>/`, and `releases/latest.json`.
3. Push the same tag to GitHub (`git push origin v<version>` from a fetch of the
   Codeberg tag), so a later GitHub run rejects the reused version.
4. Refresh the website by hand.

**Manual fallback** when the Gitea runners are unavailable too: build the
packages locally from the release commit (or download a finished Gitea run's
artifacts), then from a clean checkout of that commit run
`python3 tools/release/contingency_release.py stage --version <version> --commit <sha> --out <dir> <files...>`.
Upload `<dir>/files/` to `releases/<version>/` with `rclone copy` or
`aws s3 cp --recursive --endpoint-url "$R2_ENDPOINT"`, push `<sha>` to Codeberg
as `refs/tags/v<version>`, run `contingency_release.py codeberg-release --tag v<version> --commit <sha> --notes <dir>/release-notes.md`
with `CODEBERG_TOKEN` exported (never on the command line), and upload
`<dir>/latest.json` to `releases/latest.json` last.

## When `release` is skipped

Inspect the run's event, branch, commit, and required `build` and
`universal-jar` job results. Manual-dispatch runs skip publication by design,
and pull requests do not start the Release workflow at all. A failed or cancelled dependency can skip publication
on a push run. Older commits may still contain the former manual-only gate;
re-running an old run uses that old workflow definition. Deliver the current
workflow to `master` to trigger automatic publishing.

A manual dispatch can opt into the additional `rom-validation`
job with `validate_roms=true` and a configured `release-fixtures` runner.
That job is skipped on push and does not control publication. Packaging steps
for other operating systems are also expected to be skipped.
