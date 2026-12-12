# Publishing an OpenGGF release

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
distribution. Forgejo builds the Windows and Linux native packages and the universal JARs.
James builds and uploads the Apple Silicon package from the public release tag. The
GitHub workflow retains its optional macOS job. The Java 25 migration does not enable
preview APIs or optional VM tuning. A manual dispatch on a candidate branch with `validate_roms=false`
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
   creates a public, non-draft Forgejo release. The workflow tags the exact
   pushed `github.sha`, not whichever commit a branch points to later.
4. Find the push run and verify its commit and job results:

   Open the [Forgejo Actions runs](https://git.openggf.com/OpenGGF/OpenGGF/actions)
   and select the Release workflow for the pushed SHA.

5. Confirm the `release` job succeeded and the release exists at `v<version>`,
   with Windows, Linux, and both universal-JAR downloads. James attaches
   the macOS package after publication. A release carrying a published Mod API also attaches
   `OpenGGF-creator-kit.zip` with the matching engine, SDK, Javadoc and testkit.

   ```bash
   fj -H git.openggf.com release view v<version>
   ```

   A push accepted by Forgejo, a green build, and uploaded Actions artifacts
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

WebZone's deployment timer rebuilds Cloudflare Pages when the public Forgejo
game releases change. After publication, check the displayed release and its
download links at [openggf.com](https://openggf.com).

## Forgejo rollout

The primary forge is [git.openggf.com](https://git.openggf.com/OpenGGF/OpenGGF).
The Release workflow publishes the packages, corresponding source archive
and checksums as Forgejo release assets.

The multiplayer deploy job publishes separate rolling prereleases. Configure
`AMP_INSTANCE_ID_DEVELOP`, `AMP_INSTANCE_ID_NEXT`, `AMP_URL` and `AMP_USERNAME`
as repository variables and `AMP_PASSWORD` as a repository secret. Set
`RELEASE_TAG_DEVELOP` to `multi-dev-latest` and `RELEASE_TAG_NEXT` to
`multi-next-latest`. Configure AMP to download from Forgejo before enabling
that deployment job.

| Runner label | Used by |
|---|---|
| `openggf-ci-linux` | Lightweight pull-request and push policy checks |
| `openggf-ci-maven` | Maven CI (`smoke`, `guards`, `test`) and candidate creator kits |
| `ubuntu-latest` | Linux releases, publishing, multiplayer and older workflow revisions |
| `windows-latest` | Windows package, with MSVC Build Tools, Python and PowerShell |
| `self-hosted`, `release-fixtures` | Manual ROM validation and trace replay |

Use dedicated x64 guests for the two runners. Budget 16 GiB RAM per guest for
native-image and the OS. The Windows and Linux builds can run concurrently, and
the Linux release runner also handles both universal JARs. Account for
that overlap and reserve capacity for Forgejo if the guests share its host.
Register the runners for this repository and give each a job capacity of one.
The VPS advertises all three Linux labels in two runner slots, each limited
to 4 CPUs and 9 GiB. BigDaddy's overflow instances advertise only
`openggf-ci-linux` and `openggf-ci-maven`. Each one reserves memory through
`agent-run` before booting its guest, so they yield to local work. Keep
`ubuntu-latest` off those guests so they cannot claim a release or publishing
job, including a rerun defined by an older revision. A pull request whose
branch predates `openggf-ci-maven` still asks for `ubuntu-latest` and runs
only on the VPS until it merges the current base.

The Ubuntu runner needs Git, Bash, Node.js, Maven, PowerShell, a C toolchain,
and the permissions required for the workflow's apt steps. The Windows runner
needs Git for Windows (including Bash), Node.js, Maven, PowerShell 7 and MSVC
Build Tools with the x64 C++ toolchain and Windows SDK. The workflow selects
Java and Python. With both runners online, dispatch Release with
`validate_roms=false` from the candidate branch and check the Windows and Linux
archives and both universal JARs in the run artifacts.

### Manual macOS package

On Apple Silicon, check out the exact published release tag in a clean tree.
Follow the [native build recipe](../../tools/native-image/README.md) with the
pinned macOS ARM64 toolchain and run the native audit. Use the
`Package (macOS)` step in [release.yml](../../.github/workflows/release.yml)
for the ZIP layout, then check the archive contains the app, configuration,
bundled mods and notices. Upload `OpenGGF-macos.zip` to the existing Forgejo
release for that tag and publish its SHA-256 alongside it as
`OpenGGF-macos.zip.sha256`. Download both assets from the release and verify
the checksum.

Check the exact build SHA, the release tag and each download on Forgejo after
a master push. Local Linux verification uses
`python3 tools/testing/maven_queue.py --suite all --forks 2` (see the
[testing guide](../../tools/testing/README.md)).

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
