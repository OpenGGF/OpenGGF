# Publishing a GitHub release

**Pushing `master` automatically publishes a release** after the policy check,
hosted tests, Windows x64 and Linux x64 builds and the universal JAR pass.
The release can proceed if the macOS or Linux ARM64 build fails. Once the
publisher downloads an optional ZIP, a failed licence or build identity check
stops publication. Complete the
[local ROM checks](#local-exact-candidate-rom-qualification) on the exact
commit before pushing. The automatic job does not wait for those checks.
When diagnosing a run, read `.github/workflows/release.yml` at the commit
that ran.

## Trigger and outcome

| Action | Publish job |
|---|---|
| Push to `master` | Publishes after required builds succeed, provided the version tag is new. |
| Pull request (any base, non-draft) | The [CI workflow](../../.github/workflows/ci.yml) checks branch policy, the Main Suite, guards, test tools and translations. It skips native packaging. |
| Manual Release dispatch | Runs validation and builds. It cannot publish, even on `master`. |
| Push to another branch or delete `master` | Cannot publish. Pushes to `develop` and `next` get branch policy and [integration checks](../../.github/workflows/integration-smoke.yml). |
| Re-run a master push run | Can publish if the previous attempt did not create its version tag; inspect partial results first. |

The publish condition requires a non-deletion `push` event on
`refs/heads/master`. Builds or dependency failures can still prevent the
publish job from running. A manual dispatch is not a way to publish.

## Toolchain and platform requirements

Source and universal-JAR builds use JDK 25. Native packaging uses checksum-pinned GraalVM Community
25.4.4.1.1+1.1 for Windows x64, Linux x64, Linux ARM64 and macOS Apple Silicon; Intel macOS uses the JVM
distribution. On the free `macos-15` runner the compiler uses
[its own memory settings](../../tools/native-image/README.md#the-free-mac-runner)
and takes 45 to 60 minutes, with a 90-minute limit. The full mod contract stays.
On `ubuntu-24.04-arm` the native compiler step has a 45-minute limit.
A timeout fails the optional build and the release can proceed without
the ARM64 ZIP. The job also checks AArch64 ELF headers.

Both Linux jobs allow five minutes to install Xvfb and Mesa, including
one retry. A separate five-minute check starts the extracted game under
Xvfb with software Mesa and tests desktop GL, forced ES and automatic
fallback both below GL 3.3 and without GLX. Both use the same `linux`
marketplace compatibility rules. Check the release for
`OpenGGF-linux-arm64.zip` and `OpenGGF-macos.zip` before announcing either.
Windows x64, Linux x64 and the universal JAR remain required. The compiler settings
leave the game's launch options unchanged. A manual dispatch on a candidate
branch with `validate_roms=false` checks hosted packaging without publishing.
Complete the required ROM and trace checks separately.

The release-policy descriptor selects the destination independently of the
engine version. Clear any `candidateBranchAliases` and set
`targetBranch=master` in the promotion. For the first immutable Mod API
release, follow the [Dec 25 Mod API runbook](v0.8-mod-api-publication-runbook.md).

## Check the GitHub remote

Use the same GitHub repository for the promotion base, tag check,
publishing push and release verification. Some checkouts still call
the Forgejo mirror `origin`. A mirror can have the same `master` tip
and different development commits or tags.

Run `git remote` and choose the name that points to
[OpenGGF on GitHub](https://github.com/OpenGGF/OpenGGF). The examples
use `github`. In a fresh GitHub clone this is usually `origin`.

```bash
release_remote=github
git remote get-url --all "$release_remote"
git remote get-url --push --all "$release_remote"
```

Check the fetch URL and **every** push URL. If they point to different
repositories, choose the remote that fetches from and pushes only to
`github.com/OpenGGF/OpenGGF`. Keep that choice in the same shell.
Fetch the two tips before creating the promotion worktree.

```bash
git fetch --no-recurse-submodules --no-tags "${release_remote:?}" \
  "refs/heads/master:refs/remotes/$release_remote/master" \
  "refs/heads/develop:refs/remotes/$release_remote/develop" &&
  git rev-parse "refs/remotes/$release_remote/master" "refs/remotes/$release_remote/develop"
```

Record both commit IDs. Check that the second matches the development
commit selected for release. Use the first as the base for the separate
`master` worktree. If either tip moves, review the difference before
qualifying another candidate.

## Prepare and publish

1. [Check the GitHub remote](#check-the-github-remote). Prepare the
   versioned release in a separate `master` worktree, following
   [release rollover](release-rollover.md). Read the version from that commit's
   `pom.xml`. [Rebuild, review and commit the project atlas](#refresh-the-project-atlas-for-a-release)
   before fixing the final candidate SHA and running its release qualification.
   Before each 0.8 update, decide whether gameplay has changed since 0.8.20261225.
   If it has, set `RACING_BUILD` in
   [`DeterminismFingerprint`](../../src/main/java/com/openggf/mods/run/DeterminismFingerprint.java)
   to the new version. No test enforces this: a forgotten change lets players with
   different gameplay into the same [official rooms](../../racing/deploy/README.md#official-rooms).
   Only a dated version built from one unchanged commit reports `RACING_BUILD`, so
   build every official package, and the signed APK, from a clean checkout of the
   release commit. The release workflow fails if a desktop build recorded no commit
   or any local change.
   Regenerate the website hero reels from that candidate with
   `python3 tools/media/hero_reels.py build --game all --out <task-dir>`
   ([hero reels](../../tools/media/README.md#website-hero-reels)), review the
   contact sheets, then copy the reels and posters to OpenGGF-WebZone
   `public/media/` on a website branch.
   Run the full ordinary suite explicitly with
   `python3 tools/testing/maven_queue.py -Dmse=off -Pfull-suite test -B`,
   separate guards and required ROM/trace checks. The [testing guide](../../tools/testing/README.md)
   lists the suite selections for development and CI.
   `exhaustive-audit` remains separately manual even during release preparation;
   its configuration products and wording/terminology scans are not release gates.
   Complete the release gates on the reviewed final release candidate.
   Run the exact-candidate local route pilot below on the final committed
   candidate too. Qualification of a development ancestor does not qualify a
   later version bump, merge resolution or promotion commit.
2. Set `version` to the release version from the candidate POM, without
   the leading `v`. Check for that exact tag immediately before publishing.

   ```bash
   git ls-remote --tags "${release_remote:?}" "refs/tags/v${version:?}"
   ```

   Continue only on successful exit with empty output. A failed lookup
   leaves the tag status unknown. The workflow rejects an existing tag.
   **Never create the tag first or move a published tag.**
3. Once publication is authorized, set `reviewed_sha` to the full commit
   ID from final qualification. In the separate `master` worktree, check
   that the branch still points to that commit and publish it.

   ```bash
   test "$(git branch --show-current)" = master &&
     test "$(git rev-parse HEAD)" = "${reviewed_sha:?}" &&
     git push --no-follow-tags "${release_remote:?}" "$reviewed_sha:refs/heads/master"
   ```

   This is the publication trigger. It starts validation and builds, then
   creates a public, non-draft GitHub release. The workflow tags the exact
   pushed `github.sha`, not whichever commit a branch points to later.
4. Find the push run for the reviewed commit and set `run_id` to its
   database ID. Check the commit, trigger and results.

   ```bash
   gh run list --repo github.com/OpenGGF/OpenGGF --workflow release.yml \
     --branch master --event push --limit 5 --json databaseId,headSha,url
   gh run view "${run_id:?}" --repo github.com/OpenGGF/OpenGGF \
     --json headSha,event,status,conclusion,jobs,url
   ```

5. Confirm the `release` job succeeded and the release exists at `v<version>`,
   with Windows x64, Linux x64 and the universal JAR, plus macOS and Linux
   ARM64 when available. A release carrying a published Mod API also attaches
   `OpenGGF-creator-kit.zip` with the matching engine, SDK, Javadoc and testkit.

   ```bash
   gh release view "v${version:?}" --repo github.com/OpenGGF/OpenGGF \
     --json tagName,isDraft,isPrerelease,url,assets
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

Strict mode requires all 27 Sonic and Tails cases in the six classes listed in
`tools/testing/aiz-hcz-route-obligations.json`. They cover independent AIZ1 and
HCZ1 routes, a fast restart after the AIZ1 forest fire, seven AIZ1 and ten HCZ1
rewind spots, HCZ1 arena admission at all five menu widths (320, 352, 400, 528
and 800), and both outgoing reloads.
It does not permit a substituted inventory or old `--reports`.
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

### Media on the private fixture runner

Set repository variables to absolute paths on the runner. Both manual trace
jobs use the same [media check](../../tools/testing/release_media.py).
The three primary cartridges use `SONIC1_ROM_PATH`, `SONIC2_ROM_PATH` and
`S3K_ROM_PATH`. Also provide `SONIC1_REV00_ROM_PATH`, `SONIC2_REV00_ROM_PATH`,
`KIS2_ROM_PATH` and `SONICCD_DISC_PATH` (USA CHD v5). These seven files are
required for the complete release selection. The local route pilot needs only
the locked-on S3&K cartridge. Never upload game media as evidence.

Run `python3 tools/testing/release_media.py` with those variables exported
to verify the cartridge hashes and CHD header before dispatch. The disc
reader verifies the full image when opened. The test runner uses
surfaceless EGL. A missing graphics context is a failure. Regional disc
layouts and external native recordings are separate optional inputs.
Review the skip receipt and both trace receipts, including the actual
first failures, before accepting the candidate. Check the
[baseline migration](../architecture/validation/2026-12-16-release-trace-baseline.md)
before updating the pin. Any change to the selected tests or trace payloads
requires a fresh comparison and review.

## Desktop updates

Keep the package names in `DesktopPackage` and the archive layout in
`release.yml` in sync. Launch checks select public game releases by numeric
version and the exact package for that installation. The client trusts the
official GitHub repository over HTTPS. It requires the release asset size
and [SHA-256 digest](https://github.blog/changelog/2025-06-03-releases-now-expose-digests-for-release-assets/).
These come from the same source as the download. There is no independent
publisher signature. An absent digest prevents installation.

Write the opening paragraph under `# OpenGGF <version>` in the release
changelog for someone deciding whether to download it. Keep the
[change types](../guide/contributing/documentation-policy.md#release-note-destination)
when copying entries into the dated release. Each top-level bullet with a
single type contributes once to the localised totals. Performance fixes
have their own count. Untagged entries and bullets with ambiguous tags
stay out of the totals.

[release_artifacts.py](../../tools/testing/release_artifacts.py) reads that
version in `CHANGELOG.<major>.<minor>.md`. It puts the opening paragraph
and one complete example of each type above GitHub’s generated notes.
Examples longer than 800 UTF-8 bytes still count. When there are no tags,
the reader takes one example per section instead, up to six paragraphs
including the introduction. Keep the hidden `openggf-highlights` and
`openggf-counts` comments when editing a release. The game reads them
in the usual release check. Only **What’s new** shows the English text.
A release without highlights still offers the download.

The native jobs run [package_inventory.py](../../tools/native-image/package_inventory.py)
after staging the files and before archiving. Keep `OpenGGF.files` beside
the program or the macOS app. The updater verifies the paths and hashes of
both releases and checks for collisions with player files. Linux x64 uses
ustar. Each job runs `--check-update-package` against its finished archive
using that platform's native executable. The universal JAR updates as one
file. Keep its launcher and the update helper in the JAR.

The universal job runs the [handoff check](../../tools/testing/check_update_handoff.py)
before upload. To repeat it, run
`python3 tools/testing/check_update_handoff.py target/OpenGGF-universal.jar`
with Java 25 on the path. It starts the packaged helper in a temporary
installation, sends the original 0.9 update request and checks the replacement,
backup and settings. It uses a test version for prerelease rehearsals and
the actual incoming JAR for a release. The input file stays untouched.
The Linux check also starts a second copy during play and during a swap.
After an interruption, the next launch reclaims abandoned downloads and
verified stages. An incomplete native package or unexpected files can
remain in `.openggf-updates/job-*` because their contents can’t be verified.

When changing the layout, rehearse the update from a previous release as
well as a fresh install. The **old** build must accept and stage the new
archive, and the **new** helper must accept its handoff and preserve player
files. If either contract has to change, ship a compatible reader first or
document the need for a [manual update](../guide/playing/getting-started.md#update-openggf).

## Bundled first-party mods

JVM and native distributions carry the first-party mods listed in the `openggf.bundled.mods`
property of `pom.xml` (comma-separated project directories in the `examples/` layout;
currently `racing/time-attack`, `bossrush/boss-rush` and `examples/mica-and-talon`). During `package`, `BundledModPackager` compiles each project against
the engine build, packages it with the `ggfmod` validator, and rejects warnings except internal API
references in examples on the supported-consumption migration list. It writes the jars to `target/bundled/`, and pins their id, version, file, size and
SHA-256 in `META-INF/openggf/bundled-mods.json` inside the engine classes. The
`universal-jar` profile embeds the jars as `openggf-bundled/<file>`. The `native`
profile embeds the manifest and packages the same jars in `bundled/` beside the
executable (inside `Contents/MacOS` on macOS). The
[shared native recipe](../../tools/native-image/README.md) owns API/service retention,
runtime-loading checks and the native-only LWJGL JNI/Unsafe core selection.

Every release needs filled-in [marketplace settings](../../src/main/resources/META-INF/openggf/marketplace.properties),
because players get most of our mods from the marketplace. It also carries `OpenGGF-mods.zip`: every mod the
marketplace offers, in one signed file for players without a connection. The workflow downloads it from the live
marketplace, and `release_artifacts.py` stops a release without the settings or the file, with a required mod missing,
or with an unknown or held-back ID. [Approved creator mods](marketplace-runbook.md#which-lists-can-go-with-a-release)
may leave the list at any time. The native builds also run the packaged game with
`--check-marketplace hello-scene`, which gets, runs and removes our own Hello Scene example.
If two tries fail on Windows or Linux x64, the release stops. On Linux ARM64 the release goes ahead
without the optional ZIP. On macOS the check gives a warning.

The `all-builtin-mods` profile lists Time Attack, Boss Rush and the top-level projects
under `examples/`. No release package uses it. The Marketplace and the local Android
example build read their mods from it, so add new top-level mods to its project list.
Time Attack and Boss Rush start enabled. The Mod Manager can enable MICA and TALON. Each distribution must carry the shared first-party MIT text in
`LICENSES/OpenGGF-Mods-MIT.txt` (under `META-INF/openggf` in the JARs).

Only list trusted source projects. Maven passes `bundled.python` to the first-party
packager so each selected project's `generate_resources.py`, if present, runs on
the copied files before overlays, validation and hashing. Starpost Valley compacts
its catalogs there and Three Islands builds the High Tide music bank. To check
these steps locally, package with that profile. The release packages include
neither project. Installing a mod or using `ggfmod package` never runs this script.

The `universal-jar` job fails unless the jar contains the manifest and every listed jar
with its pinned size and hash. It checks the catalog and startup defaults.
It also runs the JAR on Java 8 in headless mode to check that the launcher reports
the detected version, the required version and the Java 25 download link.
The native packaging smoke check
requires every manifest-listed jar and Community runtime notices on Windows,
macOS and Linux. Each image also audits retained members and loads bundled Time
Attack through normal Engine boot before packaging. To check the pipeline locally with a test payload:

```bash
python3 tools/testing/maven_queue.py -Dmse=off -Dmaven.test.skip=true -Puniversal-jar \
    -Dopenggf.bundled.mods=examples/hello-scene package
```

See [trust](../modding/concepts/trust.md#first-party-bundled-mods-a-deliberate-narrowing)
for why only the pinned hash is trusted by default.

## Website refresh after publication

After `release` succeeds, the separate `notify-website` job sends an
`engine-release` repository dispatch to `OpenGGF/OpenGGF-WebZone`. That site's
refresh workflow updates its release cache from GitHub Releases and pushes a
commit when it changes; Cloudflare Pages then rebuilds the static site. The
notification is part of the publishing workflow because a release created with
`GITHUB_TOKEN` does not trigger another workflow listening for `release: published`.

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

The website links to the GitHub releases page for a missing platform. It also
has a daily scheduled refresh as a backstop. Confirm the cache
refresh run, its Cloudflare Pages check, and the version/download links served
at [openggf.com](https://openggf.com) before reporting that the website updated.

## Tell the Discord bugs channel

`discord-issues.yml` posts one line when an issue opens or gets the `fixed in next update` label.
Once the release is public, list everything it delivered before you move those issues to `fixed`:

```bash
gh workflow run discord-issues.yml --repo OpenGGF/OpenGGF -f version=X.Y.Z
```

It reads the `fixed in next update` label, so relabelling first leaves nothing to list. Run it once:
a second run posts the list again.

## Manual macOS package

If the tolerated `macos-15` leg did not complete, build on Apple Silicon from
the exact published release tag in a clean tree. Follow the
[native build recipe](../../tools/native-image/README.md) with the pinned macOS
ARM64 toolchain and run the native audit. Use the `Package (macOS)` step in
[release.yml](../../.github/workflows/release.yml) for the ZIP layout, then
check the archive contains the app, configuration, bundled mods and notices.
Confirm that the tag still points to the published commit, the release allows
new assets and the ZIP is absent. Upload to the existing release without
replacing any files or rerunning the publisher.

```bash
gh release upload "v${version:?}" OpenGGF-macos.zip --repo github.com/OpenGGF/OpenGGF
```

Download the uploaded asset and compare its SHA-256 with the tested ZIP.
Refresh the website cache as above and check that the Mac link now downloads
the ZIP for the same version.

## When `release` is skipped

Check the event, ref, SHA and dependency results. Publication requires a
non-deletion push to `master` and successful `policy`, `test`, `build` (Windows
and Linux x64) and `universal-jar` jobs. The publish job waits for
`build-macos` and `build-linux-arm64` to end. Neither result blocks publication. Cancelling the
whole run or skipping a required job does. The publisher downloads
each optional ZIP only by the artifact ID from its successful build. A skipped or
failed download leaves the ZIP out of the release. Once downloaded,
`release_artifacts.py` checks the bundled mods licence, build version, commit,
clean build and marketplace settings. A mismatch stops the release, including
for `OpenGGF-linux-arm64.zip`.
A tag lookup must confirm absence with exit code 2. Investigate any transport
failure and check for a partial release before retrying.

If GitHub cancels `build-macos` before checkout, check the job annotations.
The page shows "cancelled", but inside the workflow the result is `abandoned`.
Don't list accepted Mac results in the publish condition: that skipped the
release job in runs 51751714145 and 52108738875.
When no runner was assigned and GitHub reports a capacity shortage, increasing
the compiler timeout cannot fix the queue delay. If the release already exists,
follow the [manual Mac procedure](#manual-macos-package). For an unpublished
rehearsal, retry just the Mac job on the same commit if needed. Retrying a job
on a `master` push can also run the dependent publish job.

The publisher checks the required archives, including the shared mod licence,
before creating the tag. When the API is published it also checks that the
creator kit carries this clean commit, engine and API versions, all required
members and matching file digests. Confirm each download against the run,
including the kit and any macOS and Linux ARM64 packages. Never delete or reuse a published tag.

Manual dispatch skips publication. Pull requests do not start Release.
Rerunning an older run uses its original workflow definition.

A manual dispatch can opt into the additional `rom-validation`
job with `validate_roms=true` and a configured `release-fixtures` runner.
That job is skipped on push and does not control publication. Packaging steps
for other operating systems are also expected to be skipped.
