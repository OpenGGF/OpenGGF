# Developer Setup

Follow this walkthrough from a fresh clone to your first small pull request.
The worked example adds the missing Sonic CD disassembly to the optional setup
command on this page. The build and the docs change can both be verified
without ROMs. If you have a ROM, you can also verify that the tests find it.

## Prerequisites

| Requirement | Version | Notes |
|-------------|---------|-------|
| Java (JDK) | 25 | [Adoptium](https://adoptium.net/) recommended. Run `java -version` to check. |
| Maven | 3.8+ | Run `mvn -v` to check Maven and confirm it is also using Java 25. |
| Python | 3 | Runs the queue wrapper and category runner in `tools/testing/`. |
| Git and Bash | | The examples use Bash. On Windows, Git Bash can run the examples and PowerShell can run the hook installer. |

## Clone and choose a branch

```bash
git clone --branch develop https://github.com/OpenGGF/OpenGGF.git
cd OpenGGF
git fetch origin
git switch --no-track -c docs/first-change origin/develop
tools/testing/install-hooks.sh
```

Use `origin/develop` for the example and normal contributions. If your issue is
assigned to the later release, use `origin/next` as both the branch starting
point and the PR base. The
[release policy](../../../mod-api-release-policy.properties) records the release
lines and the checked-out branch's `targetBranch`. The selected branch's
[`pom.xml`](../../../pom.xml) gives the exact engine version. Keep that same
destination through the PR. Release maintainers use `master` to publish.

PowerShell users can run `tools/testing/install-hooks.ps1`. The installer prints
`OpenGGF hooks installed for <checkout> (core.hooksPath=.githooks)`. Set your Git
`user.name` and `user.email` for the checkout if Git has no author identity.
Keep the hooks enabled and fix any rejection before retrying.

## ROM Files

Use your own legally obtained ROM dumps. For tests, the Maven queue wrapper
checks root `*.gen` files by SHA-1 and checks the Sonic CD `.chd` by the disc
identity in its header. In a linked worktree it also checks the main checkout.
Keep the original files in place. If a ROM lives outside the scan locations,
pass its absolute path as a test property. There is no need to copy, rename or
link ROMs between checkouts. Keep ROMs and extracted game assets out of commits.

| Game | Expected revision and hash |
|------|----------------------------|
| Sonic 1 | World, REV01; CRC32 `AFE05EEE`; SHA-1 `69E102855D4389C3FD1A8F3DC7D193F8EEE5FE5B` |
| Sonic 2 | World, REV01; CRC32 `7B905383`; SHA-1 `8BCA5DCEF1AF3E00098666FD892DC1C2A76333F9` |
| Sonic 3&K | World, lock-on; CRC32 `63522553`; SHA-1 `CFBF98C36C776677290A872547AC47C53D2761D6` |

## Build

Run builds and tests from the checkout root through the repository's queue
wrapper. Direct Maven builds and tests bypass the shared queue. On a busy
machine, admission can take a long time. Leave the command in the foreground
and let it start automatically when a slot opens. `-Dmse=off` shows the full
Maven logs, including Surefire's test and skip counts.

```bash
python3 tools/testing/maven_queue.py -Dmse=off compile
```

This compiles the engine into `target/classes`. The first build may need
network access to download Maven dependencies.

### Verify ROM detection (optional)

If you have a Sonic 3 & Knuckles lock-on dump in a scan location, run this
optional check after compiling:

```bash
python3 tools/testing/maven_queue.py -Dmse=off "-Dtest=TestSonic3kLevelLoading" test
```

If your ROM is elsewhere, use its actual absolute path in this command:

```bash
python3 tools/testing/maven_queue.py -Dmse=off "-Ds3k.rom.path=/absolute/path/to/your-dump.gen" "-Dtest=TestSonic3kLevelLoading" test
```

Look for `s3k.rom.path` under `found=` or `caller=` in the wrapper's
`ROM properties` line, then check Maven's test count and skips. A missing ROM
can silently skip every `@RequiresRom` test in the class and still yield
`BUILD SUCCESS`. For the other games and Sonic CD, see the
[test properties](testing.md#rom-path-configuration) and the
[disc input settings](../../../CONFIGURATION.md#sonic-cd-disc-and-native-captures).
The engine's own ROM picker and catalogue are described in
[Getting Started](../playing/getting-started.md#first-launch).

## Make and check the change

The [optional references](#optional-references) command for the three Genesis
games used to omit Sonic CD. Git already tracks its reference as a submodule.
Check the pin and add the path to the command in
`docs/guide/contributing/dev-setup.md`:

```bash
git ls-tree HEAD -- docs/scddisasm
```

```diff
-git submodule update --init docs/s1disasm docs/s2disasm docs/skdisasm
+git submodule update --init docs/s1disasm docs/s2disasm docs/skdisasm docs/scddisasm
```

This correction is already shown below. Use it as a model and pick an
equivalently small correction for your own PR. The submodules are optional for
development research. You can verify the command's paths without downloading
them.

For this example, review the rendered Markdown and follow the links you
changed, check the diff for whitespace errors, and run the guard that reads
this setup page and checks that disassemblies stay optional:

```bash
git diff --check
git diff -- docs/guide/contributing/dev-setup.md
python3 tools/testing/maven_queue.py -Dmse=off "-Dtest=TestBuildToolingGuard#canonicalDisassembliesStayOptionalAndTrackableWhileLocalReferencesStayIgnored" test
```

Expect the selected test to pass with zero skips. For a small Java fix, choose
a focused test that exercises the changed behavior. Consult the
[testing guide](testing.md) for shared changes, ROM checks, and the
change-based smoke selection.

## Commit with the hooks

```bash
git add -- docs/guide/contributing/dev-setup.md
git diff --cached --check
git diff --cached --name-only
git commit
```

Review the staged list before running `git commit`. Git opens an editor and the
hook supplies seven `TODO` trailers. Replace each value with `updated` for
the corresponding staged docs and `n/a` for the rest. For this docs-only change,
the complete message is:

```text
docs: include the Sonic CD disassembly in developer setup

Changelog: n/a
Guide: updated
Known-Discrepancies: n/a
S3K-Known-Discrepancies: n/a
Agent-Docs: n/a
Configuration-Docs: n/a
Skills: n/a
```

If you leave `Guide: n/a` while staging a change under `docs/guide/`, the hook
prints:

```text
policy: non-master branch commits must declare the documentation/discrepancy policy explicitly.
- `Guide` says n/a, but `docs/guide/` has staged changes.
```

It then lists the seven trailer names. Correct the message and rerun
`git commit`. Never use `--no-verify`.

On a fresh clone the citation guard can print this warning for each optional
reference. It can still accept this commit because the edit adds no citations.

```text
warning: citation guard: scddisasm: no local repository (git submodule update --init docs/scddisasm)
[docs/first-change 264c1928dd] docs: include the Sonic CD disassembly in developer setup
 1 file changed, 1 insertion(+), 1 deletion(-)
```

This docs fix needs no release note. For an engine change that needs one, use
`CHANGELOG.<version>.md` from the destination branch's `pom.xml`, currently
`CHANGELOG.0.8.prerelease.md` on `develop` and `CHANGELOG.0.9.prerelease.md` on
`next`. The `Changelog` trailer maps to the root release index `CHANGELOG.md`.
For a `feat`, `fix` or `perf` touching `src/main/`, an entry in the versioned
file uses a reason such as `Changelog: n/a: release note recorded in CHANGELOG.0.8.prerelease.md`.
See [Documentation and Branch Policy](documentation-policy.md) for the full
trailer map, other documentation obligations and AI co-author trailers.

## Open the pull request

Before pushing, run the commit policy check over the PR range. For a PR
against `next`, replace both occurrences of `develop` with `next`.

```bash
bash .githooks/validate-policy.sh ci-push "$(git rev-parse origin/develop)" HEAD develop
```

Fork [OpenGGF on GitHub](https://github.com/OpenGGF/OpenGGF) if you have no
fork yet. When creating it, clear **Copy the master branch only** to include
the development branches. Authenticate Git to GitHub for HTTPS pushes and
replace `YOUR-LOGIN` with your GitHub username. Substitute your task branch
if you used a different name.

```bash
git remote add fork https://github.com/YOUR-LOGIN/OpenGGF.git
git fetch fork
git push -u fork docs/first-change
```

If you already added the `fork` remote, start with the fetch. Fetching lets
the pre-push hook see which commits your fork already has. On GitHub, start a
pull request from the pushed branch or choose **compare across forks**. Set the
base repository to `OpenGGF/OpenGGF`, the base to `develop` for this example, and
the head to `YOUR-LOGIN:docs/first-change`. In the description, explain what
changed and why, paste the focused test command and report its outcome and any
skips. Open the PR for review and check its CI results.

## Run the Engine

Running the engine is optional for the docs example. It needs OpenGL 4.1+ and
a supported ROM for the game you want to play. For offscreen Linux tests that
actually render, see the [Mesa/EGL prerequisites](headless-testing.md#offscreen-rendering-prerequisites).

Build and run a distributable jar with the launcher for your platform:

```bash
# Linux
./run.sh

# Windows
run.cmd
```

The normal launchers build into the current worktree's `target/` directory and
launch the exact fat jar produced by that package, even when an older jar is
still present. They resolve their own script directory, so they can be invoked
from outside the worktree; the generated artifact manifest keeps the Maven
`project.build.finalName` setting authoritative. Run queue-wrapper commands from the worktree root so the repository-local JVM
configuration also keeps Maven-side temporary files inside `target/`.

For faster iteration, `dev.sh` (Linux) and `dev.cmd` (Windows) compile only
changed sources and run directly from `target/classes`. The first offline
development launch may require `run.sh` or `run.cmd` to populate Maven's local
dependency cache.

Linux developers can launch a RenderDoc capture with `scripts/run_renderdoc.sh` when
`renderdoccmd` is installed and available on `PATH`.

The engine will open a window showing the master title screen. Select a game with the
arrow keys and press Enter. A game whose ROM is missing stays on the shelf and offers
**Locate ROM**; see [Getting Started](../playing/getting-started.md#first-launch).

## Run Tests

```bash
# Run once before editing. Keep this SHA for validation; do not recalculate it later.
BASE=$(git rev-parse HEAD)

# Inspect the change-based smoke selection, then run it.
python3 tools/testing/run_categories.py --base "$BASE"
python3 tools/testing/run_categories.py --base "$BASE" --workers 2 --run

# Run a single test class or method.
python3 tools/testing/maven_queue.py -Dmse=off -Dtest=TestCollisionLogic test
python3 tools/testing/maven_queue.py -Dmse=off '-Dtest=TestCollisionLogic#decodesRetailEhzAndHtzPrimaryCollisionIndices' test
```

Use focused checks for bounded changes and the change-based smoke selection for
shared or uncertain changes. Routine validation never selects the release-only
`-Pfull-suite`. The category runner checks tool prerequisites automatically and
ends with a `VERDICT` that includes coverage and skip classification. Unexplained
or required skips make the run incomplete. Passing runs clean up automatically;
for failed or incomplete runs, inspect `results.json`, then remove the diagnostics
with `python3 tools/testing/run_categories.py --acknowledge <run-id>`.
See [Testing](testing.md) and the [testing tools](../../../tools/testing/README.md)
for selection, queue admission and diagnostics.

Tests use one reused 3 GiB JVM by default. The optional `test-concurrent` profile
uses two forks; tests remain serial within each fork. ROM-dependent tests are
gated as described under "ROM files" above. Maven's JDK must be Java 25 exactly.

## Optional References

The pinned disassemblies are optional development references. The engine,
Maven build, and ordinary tests do not require them. Contributors doing disassembly-backed
parity research can initialize the exact reference revisions after cloning. You can name just the directory for the
game you are researching:

```bash
git submodule update --init docs/s1disasm docs/s2disasm docs/skdisasm docs/scddisasm
```

Trace recording and analysis are also optional. Those workflows use the exact
TraceChaser release pinned by OpenGGF and the verified official BizHawk 2.11
installation documented there:

```bash
git submodule update --init --recursive tools/tracechaser
tools/tracechaser-bootstrap.sh --check
```

To record a trace from your own BizHawk movie, see
[Making your own traces](making-traces.md).

<details>
<summary>How TraceChaser commands are resolved and what the bootstrap status codes mean</summary>

The submodule never initializes itself and normal builds do not require it.
Compatibility launchers resolve each command through
`tools/tracechaser-bootstrap.sh --require <relative-path>` before execution.
That resolver derives the expected commit from the gitlink and refuses a dirty
checkout, symbolic-link or non-directory path component, or a target that
resolves outside the pinned checkout. Status 2 means uninitialized, status 3
means the wrong commit, and status 4 means an unsafe or missing path.

</details>

## Project Structure

```
OpenGGF/
  pom.xml                    -- Maven build file
  config.yaml                -- Optional runtime configuration (gitignored)
  src/
    main/java/com/openggf/   -- Engine source code
    main/resources/           -- Bundled default config, shaders
    test/java/com/openggf/   -- Test source code
  docs/
    s1disasm/                -- Sonic 1 disassembly (Sonic Retro submodule)
    s2disasm/                -- Sonic 2 disassembly (Sonic Retro submodule)
    skdisasm/                -- Sonic 3&K disassembly (Sonic Retro submodule)
    guide/                   -- This user guide
  tools/                     -- External reference tools
```

For a deeper look at the source layout, see [Architecture](architecture.md).

## GraalVM Native Image (Optional)

The engine supports ahead-of-time compilation via GraalVM native image. This produces
a standalone binary that starts faster and does not require a JVM installation.

To build a native image, you need GraalVM 25 with the `native-image` tool installed
and selected as Maven's JDK. The build is configured in `pom.xml` under the `native`
profile:

```bash
export JAVA_HOME=/path/to/graalvm-25
export PATH="$JAVA_HOME/bin:$PATH"
python3 tools/testing/maven_queue.py -Dmse=off -Pnative -DskipTests package -B
```

On macOS Apple Silicon this produces `target/OpenGGF.app` as well as the direct
`target/OpenGGF` executable. Put `config.yaml` and the user-supplied ROM files
beside the app before launching it. Native image metadata is maintained in
`src/main/resources/META-INF/native-image/`.

## Next Steps

- [Publishing a GitHub release](../../project/release-publishing.md) -- Pushes
  to `master` automatically publish after validation and builds succeed.
- [Architecture](architecture.md) -- Understand the codebase design
- [Tutorial: Implement an Object](tutorial-implement-object.md) -- Learn by doing
- [Testing](testing.md) -- Writing and running tests
