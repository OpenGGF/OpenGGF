# Testing a mod

Start small. Build the project, try the change in a game, then make the same
check repeatable. A package can pass validation while a sprite is invisible or
an enemy is in the wrong place.

| What should I check? | Quickest useful check |
| --- | --- |
| Does it build? | [Check the tools](getting-started.md#first-project) and build until you see `Packaged`. |
| Will the player get the right files? | [Validate the JAR](getting-started.md#verify-and-share), then [install it](installing-mods.md) in a separate game folder. |
| Can I catch a mistake next time? | Run a [test from the kit](#run-your-first-test) and add one expectation for your own change. |
| What about movement or menus? | [Play a sequence of inputs and check the result](#input-drawing-faults-and-rewind). Test the look and sound in the running game too. |

For automated tests, use `engine.jar`, `sdk.jar` and `mod-testkit.jar` from the
same build. Compare the source commit in `creator-kit.json`. Keep testkit,
JUnit and test classes out of the mod you share.

## Run your first test

If you made [first-game](getting-started.md#first-project), it already has
a test. Open `first-game/src/test/java/example/firstgame/StarterIntegrationTest.java`.
It checks that the packaged mod loads, registers as `first-game` and reports
no faults. You don't need a ROM.

For the first test in each project, have Maven 3.8 or newer on your path.
The launcher uses it to put the JUnit console in `target/test-libs/`.
If the console is already there, you can run the tests without Maven.
Ordinary builds don't need Maven.

**macOS or Linux** from the kit folder

```sh
python3 tools/build_project.py ../first-game --doctor --test --testkit ./mod-testkit.jar
python3 tools/build_project.py ../first-game --test --testkit ./mod-testkit.jar
```

**Windows PowerShell** from the kit folder

```powershell
py -3 tools/build_project.py ../first-game --doctor --test --testkit ./mod-testkit.jar
py -3 tools/build_project.py ../first-game --test --testkit ./mod-testkit.jar
```

Look for `Doctor: pass` after the first command and one successful test with
zero failures after the second. Doctor checks your setup. Only the second
command downloads anything or runs the test.

**Try making it fail.** In the assertion that compares the mod ID to
`"first-game"`, change only the expected text to `"another-game"`. Run the
second command again and find the expected and actual values in the failure.
Put `"first-game"` back, save and rerun. You should be back to one passing test.

## Portable integration test

The exported `hello-scene` project includes
[`HelloSceneIntegrationTest`](../../examples/hello-scene/src/test/java/hello/HelloSceneIntegrationTest.java).
It packages `target/classes` through the SDK, scans the packed repository, validates
the jar, loads its immutable snapshot through the production dependency loader,
registers through the creator transaction, and resolves its launch through the
normal module resolver. It opens the real scene host, feeds input, records drawing,
and checks runtime findings. No checkout-only test harness is required.

Every exported fork includes its authored tests and test resources. Source
generators, including Three Islands' map generator, retain their authored paths.
A project-root `generate_resources.py` runs after resource copying in both portable
and exported Maven builds. Maven uses `python3`; override `-Dopenggf.python=` for
another Python 3 executable. Older `*Checks` and `*Probe` programs receive compiled Jupiter
adapters in exported sources; the engine still discovers and reports actual tests.
Projects without authored tests receive a packed-mod registration test.

### Check the tools and test files

Add `--format json` to the doctor command to get a single report for a script.
Doctor checks JDK 25, matching kit files, a nonempty manifest, test source,
any supplied ROM paths and Maven availability if the console isn't cached.
It can't tell you whether the manifest is valid or a given ROM is the right
revision. [Check local paths and the report format](tools/project-setup.md#optional-local-paths).
An explicit testkit is checked even without `--test`. Use `--verify-only` to
check the kit files without building.

### Run a larger example

```sh
python3 tools/build_project.py examples/hello-scene --test --testkit mod-testkit.jar
python3 tools/build_project.py examples/flappy-tails --test --testkit mod-testkit.jar
```

Optionally put `testkit` and ROM paths alongside engine/SDK in the project-root
`ggfmod.local.json`. CLI flags override those paths; config-relative paths resolve
against the config file. No personal config is generated or included in the mod.

The launcher verifies all three artifact identities before changing build output,
resolves JUnit Platform Console 1.10.3 through Maven, compiles tests into a separate
directory, and runs Jupiter with empty discovery treated as failure. Pass explicit
`--s1`, `--s2` or `--s3k` paths when a test requires supplied ROMs. Test classes,
fixtures and test dependencies stay out of the mod's main jar.

### Use the Maven test profile

First verify the artifacts before installing the separate test
dependency locally:

```sh
cd /absolute/kit
KIT_VERSION=$(python3 -c 'import json; print(json.load(open("creator-kit.json"))["engineVersion"])')
python3 tools/build_project.py examples/hello-scene --testkit /absolute/kit/mod-testkit.jar --verify-only
mvn org.apache.maven.plugins:maven-install-plugin:3.1.4:install-file -Dfile=/absolute/kit/mod-testkit.jar -DgroupId=com.openggf -DartifactId=OpenGGF "-Dversion=$KIT_VERSION" -Dclassifier=mod-testkit -Dpackaging=jar -DgeneratePom=true
mvn -f examples/hello-scene/pom.xml package -Pcreator-tests "-Dopenggf.testkit.version=$KIT_VERSION" -Dopenggf.engine.jar=/absolute/kit/engine.jar -Dopenggf.sdk.jar=/absolute/kit/sdk.jar
```

In an OpenGGF checkout, route Maven commands through
`python3 tools/testing/maven_queue.py` as in the getting-started guide. Doctor never
uses an ad hoc Maven version probe.

The version comes from the kit's metadata. This installs the supplied artifact in your local Maven cache; it
does not publish an API or require an OpenGGF Maven repository. The exported POM
pins compiler/Surefire plugins and Jupiter 5.10.3. Its `creator-tests` profile
activates test sources and the separate classifier. Exported forks and all
`ggfmod init` starters include this profile and a packed-mod integration test.
Ordinary starter builds do not require the testkit.

The starter test packages production output, checks its identity in the engine's
effective catalog, and verifies registration when it supplies code or art overrides.
Audio-only content such as the music starter has no runtime registration plan;
its validated, enabled catalog entry is the integration boundary.

Extend your starter's `StarterIntegrationTest`, or use the exported
`HelloSceneIntegrationTest` for a scene-host test. Add tests under
`src/test/java`; adapt the base module and launch request
to your manifest's game. Use the same matching artifact/profile properties above,
with `-f` pointing to your project's POM. Keep testkit/JUnit dependencies at test
scope and package only `target/classes`, so test classes stay out of the mod jar.

Jupiter runs discovery, lifecycle hooks, extensions, parameterized tests and
dynamic tests. Repository checks use the same Jupiter engine through the pinned
[JUnit Platform Console 1.10.3](https://docs.junit.org/5.10.3/user-guide/#running-tests-console-launcher),
including classes named `*Checks` where they use Jupiter annotations. The exported
adapters call older check entry points from Jupiter test methods. A failing test or
empty discovery produces a nonzero result.

## Testing packed mods

`ModTestKit.openTrusted(repository, storageRoot)` opens packed jars with exact,
locally granted scanned-hash trust. It does not alter the player's enabled-mod
state, remembered trust, configuration or saves. Supply fresh test directories,
and close the kit with try-with-resources. `packageAndOpen(classes, repository,
storageRoot)` first runs the matching SDK's package command. It requires an empty
dedicated repository so it cannot overwrite an artifact or silently load another
project's jar; the matching SDK must be on the test classpath.

The default logical-ROM resolver has no available ROM. Tests needing stock
content pass `LogicalRomResolver.fromRomManager(...)`, the appropriate
configuration and any required built-in patch registrations to the full
`openTrusted` overload. Required ROMs remain required; this path never pretends
that prerequisites are available. Keep user ROM paths explicit and outside the
distributed project.

Use `launch(root, request)` for a patch mod and `standalone(owner)` for a standalone
module. `plan(owner)` exposes the actual successful registration from the latest
production registration pass. It neither calls the creator entry point again
nor manually applies explicit patches. Failed or disabled owners have no
successful current plan. `loadOwned(owner, name)` uses the actual owner loader,
so dependency tests exercise real visibility and class identity.

## Input, drawing, faults and rewind

`kit.input()` controls physical keys, gamepad samples and a monotonic timestamp
source. `tick()` samples the engine's real input handler, updates the scene and
advances edges; it defaults to a deterministic 60 Hz clock. Test taps, held
alternatives, remapping, disconnects and scene transitions, rather than just a
single held key. Dropped physical events remain observable through normal input
diagnostics.
The full `openTrusted` overload uses its supplied configuration as the same live
input-binding source. Change that test configuration to exercise a remap on the
next sample. Standalone input checks can construct `DeterministicInput` with a
configuration or `Supplier<InputBindings>`; the no-argument constructor uses
isolated default bindings.

`draw()` records the production canvas without a GL context and returns immutable
draw operations. This checks layout and image selection. Pixel/rendering checks
still need the appropriate renderer or gameplay capture. A no-ROM scene test
does not verify the appearance or correctness of its ROM art.
The default scene host is silent. Catalog validation checks audio declarations;
prepared music playback, process atlas allocation and complete engine-session
activation need supplied production services or the corresponding engine session
tests.

Callbacks run through the engine's owner fault boundary. Inspect `findings()` and
`disabledOwners()` after the triggering callback; test both the owner's outcome
and required-dependent disable. A registration/load rejection fails opening with
diagnostics, while a later callback failure follows the normal runtime abort
behavior. Do not swallow a callback abort and describe the mod as healthy.
The runtime's save/load warning sink writes to the same `findings()` store, so
missing-owner recovery can be asserted together with its normal save outcome.

`moduleState(module)` registers the module's production-owned rewind adapters.
Capture, change state, restore, then replay the same input and compare the result.
This is **module-state coverage only**. Full gameplay rewind uses the active
session's real `RewindRegistry`, including objects, character physics, camera,
events and managers; pass that registry to the capture/restore helpers. The
isolated kit also supplies `rewindClassResolver()` backed by its actual private
owner loaders. When constructing a gameplay session for a packed-mod test, set
`session.getLevelManager().setRewindClassResolver(kit.rewindClassResolver())`
before loading its level. This lets captured mod objects resolve their original
class and verified owner without installing the test runtime into the player's
process-wide mod subsystem. It does not activate other engine-session services.
The
[zone and act testing standard](../guide/contributing/level-test-standard.md)
defines the wider matrix required for authored playable routes. A scene draw or
successful level load alone does not certify a gameplay route.

Keep domain rules in ordinary small Jupiter tests. Use production-backed tests
for registration, assets, dependencies, services, callbacks, save/load and rewind
boundaries, and use route/capture tests for complete playable behavior.

## Maintaining SDK starters

From the engine checkout, check the generated projects, package the nine
maintained samples and check the handbook links with

```sh
python3 tools/testing/maven_queue.py -Dmse=off "-Dtest=TestPurposeStarters,TestSampleModsPackage,TestModdingDocumentationLinks" test
```

These checks catch problems with generated files, compilation, packaging and
relative links. Also unpack the new kit in a clean directory, follow the
[first lesson](getting-started.md) and replay an edit. For a project that uses
a ROM, check the actual act, rewind and saving with your own verified media.
