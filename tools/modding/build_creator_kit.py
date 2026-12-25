#!/usr/bin/env python3
"""Create a reproducible, versioned creator kit from local artifacts.

Contains only matching packaged jars, generated API docs, handbook, launchers and
authored starter sources. No ROMs, runtime config, build trees or saves are copied.
Origin: creator readiness 2026-10-07. This command never publishes an API/release.
"""
import argparse
import hashlib
import io
import json
import os
from pathlib import Path
import re
import runpy
import subprocess
from urllib.parse import quote
import xml.etree.ElementTree as ET
import zipfile

from build_project import MEDIA_INPUTS

ROOT = Path(__file__).resolve().parents[2]
CAMPAIGN_SOURCE = Path("src/test/resources/mods/sample-two-act-campaign-src/project")
CAMPAIGN_ASSETS = frozenset(("patterns.bin", "chunks.bin", "blocks.bin", "fg-map.bin", "bg-map.bin",
                             "solid-heights.bin", "solid-widths.bin", "solid-angles.bin",
                             "collision-primary.bin", "collision-secondary.bin", "palettes.bin"))


def version(root):
    return ET.parse(root / "pom.xml").findtext("{http://maven.apache.org/POM/4.0.0}version")


def project_pom(name, has_resource_generator=False):
    generator = '''<execution><id>generate-authored-resources</id><phase>process-resources</phase><goals><goal>exec</goal></goals><configuration><executable>${openggf.python}</executable><arguments><argument>${project.basedir}/generate_resources.py</argument><argument>${project.build.outputDirectory}</argument></arguments></configuration></execution>''' if has_resource_generator else ""
    return f'''<project xmlns="http://maven.apache.org/POM/4.0.0"><modelVersion>4.0.0</modelVersion>
<groupId>example.mods</groupId><artifactId>{name}</artifactId><version>1.0.0</version>
<properties><maven.compiler.release>25</maven.compiler.release><openggf.creator.testSources>src/creator-tests-disabled</openggf.creator.testSources><skipTests>true</skipTests><openggf.python>python3</openggf.python></properties>
<dependencies>
<dependency><groupId>com.openggf</groupId><artifactId>engine-local</artifactId><version>0</version><scope>system</scope><systemPath>${{openggf.engine.jar}}</systemPath></dependency>
<dependency><groupId>com.openggf</groupId><artifactId>sdk-local</artifactId><version>0</version><scope>system</scope><systemPath>${{openggf.sdk.jar}}</systemPath></dependency>
<dependency><groupId>org.junit.jupiter</groupId><artifactId>junit-jupiter</artifactId><version>5.10.3</version><scope>test</scope></dependency>
<dependency><groupId>org.junit.platform</groupId><artifactId>junit-platform-console-standalone</artifactId><version>1.10.3</version><scope>test</scope></dependency>
</dependencies>
<profiles><profile><id>creator-tests</id><activation><property><name>openggf.testkit.version</name></property></activation><properties><openggf.creator.testSources>src/test/java</openggf.creator.testSources><skipTests>false</skipTests></properties><dependencies>
<dependency><groupId>com.openggf</groupId><artifactId>OpenGGF</artifactId><version>${{openggf.testkit.version}}</version><classifier>mod-testkit</classifier><scope>test</scope></dependency>
</dependencies></profile></profiles><build><testSourceDirectory>${{openggf.creator.testSources}}</testSourceDirectory><plugins>
<plugin><groupId>org.apache.maven.plugins</groupId><artifactId>maven-compiler-plugin</artifactId><version>3.14.0</version></plugin>
<plugin><groupId>org.apache.maven.plugins</groupId><artifactId>maven-surefire-plugin</artifactId><version>3.2.5</version><configuration><argLine>--enable-native-access=ALL-UNNAMED</argLine><failIfNoTests>true</failIfNoTests></configuration></plugin>
<plugin><groupId>org.apache.maven.plugins</groupId><artifactId>maven-antrun-plugin</artifactId><version>3.1.0</version><executions><execution><id>clean-package-output</id><phase>initialize</phase><goals><goal>run</goal></goals><configuration><target><delete file="${{project.build.directory}}/{name}-mod.jar" quiet="true"/></target></configuration></execution></executions></plugin>
<plugin><groupId>org.codehaus.mojo</groupId><artifactId>exec-maven-plugin</artifactId><version>3.1.0</version><executions>{generator}<execution><id>validated-mod</id><phase>prepare-package</phase><goals><goal>exec</goal></goals><configuration><executable>${{java.home}}/bin/java</executable><classpathScope>compile</classpathScope><arguments><argument>--enable-native-access=ALL-UNNAMED</argument><argument>-cp</argument><classpath/><argument>com.openggf.tools.modsdk.GgfModCli</argument><argument>package</argument><argument>--input</argument><argument>${{project.build.outputDirectory}}</argument><argument>--out</argument><argument>${{project.build.directory}}/{name}-mod.jar</argument></arguments></configuration></execution></executions></plugin>
</plugins></build></project>'''.encode()


def exported_projects(root):
    """Declare portable examples and the maintained campaign; fail on incomplete sources."""
    projects = {}
    for project in sorted((root / "examples").iterdir()):
        if (project / "src/main/resources/META-INF/openggf-mod.yaml").is_file():
            projects[project.name] = project
    campaign = root / CAMPAIGN_SOURCE
    for relative in ("README.md", "tools/generate_assets.py", "src/main/java/example/tide/TideCircuitMod.java",
                     "src/main/resources/META-INF/openggf-mod.yaml"):
        if not (campaign / relative).is_file():
            raise ValueError("Missing maintained campaign source input: " + str(CAMPAIGN_SOURCE / relative))
    for act in (1, 2):
        level = campaign / f"src/main/resources/levels/tide/act{act}/level.json"
        if not level.is_file():
            raise ValueError("Missing maintained campaign level: " + str(level.relative_to(root)))
        assets = json.loads(level.read_text()).get("assets", {})
        if set(assets.values()) != CAMPAIGN_ASSETS:
            raise ValueError("Campaign level must declare its complete original asset inventory: " + str(level.relative_to(root)))
        for name in sorted(CAMPAIGN_ASSETS):
            if not (level.parent / name).is_file():
                raise ValueError("Missing maintained campaign asset: " + str((level.parent / name).relative_to(root)))
    if "tide-circuit" in projects:
        raise ValueError("Export name tide-circuit is reserved for the maintained campaign")
    projects["tide-circuit"] = campaign
    return dict(sorted(projects.items()))


def pending_migration(root):
    """Official examples still building with --expert-legacy; see supported-consumption-pending.txt."""
    listing = root / "tools/modding/supported-consumption-pending.txt"
    if not listing.is_file():
        return set()
    return {line.strip() for line in listing.read_text().splitlines() if line.strip() and not line.startswith("#")}


def bundled_mica_art(project, engine):
    """Use the same authored inventory and converted sheets as the matching player package."""
    with zipfile.ZipFile(io.BytesIO(engine)) as engine_jar:
        try:
            manifest = json.loads(engine_jar.read("META-INF/openggf/bundled-mods.json"))
            records = [mod for mod in manifest["mods"] if mod["id"] == "mica-and-talon"]
            if len(records) != 1 or manifest["formatVersion"] != 1:
                raise ValueError("Expected one bundled MICA and TALON mod in the engine manifest")
            record = records[0]
            packed = engine_jar.read("openggf-bundled/" + record["file"])
        except KeyError as error:
            raise ValueError("Missing bundled MICA and TALON mod; rebuild with -Puniversal-jar") from error
    if len(packed) != record["size"] or hashlib.sha256(packed).hexdigest() != record["sha256"]:
        raise ValueError("Bundled MICA and TALON mod differs from the engine manifest")

    # Read the repository's own resource declaration without running its build.
    # Never scan target/ or copy arbitrary files from the nested jar.
    inventory = runpy.run_path(str(ROOT / "examples/mica-and-talon/build.py"))["INVENTORY"]
    art = {}
    with zipfile.ZipFile(io.BytesIO(packed)) as bundle:
        names = set(bundle.namelist())
        if len(names) != len(bundle.infolist()):
            raise ValueError("Duplicate entry in bundled MICA and TALON mod")
        for _, _, sheet in inventory["sheets"]:
            if sheet not in names or not (data := bundle.read(sheet)).startswith(b"GGFP"):
                raise ValueError(f"Missing or invalid MICA and TALON playable sheet: {sheet}")
            art[sheet] = data
        for source, destination, patterns in inventory["surfaces"]:
            directory = project / source
            for pattern in patterns:
                for file in sorted(directory.glob(pattern)):
                    name = (Path(destination) / file.relative_to(directory)).as_posix()
                    if (not file.is_file() or file.resolve() != file.absolute() or name not in names
                            or bundle.read(name) != file.read_bytes()):
                        raise ValueError(f"Missing, linked or stale MICA and TALON surface: {name}")
                    art[name] = bundle.read(name)
        # A deleted source file disappears from the glob. Do not silently
        # export a partial character from a stale, otherwise valid engine.
        missing = sorted(name for name in names
                         if name.startswith("art/") and not name.endswith("/") and name not in art)
        if missing:
            raise ValueError(f"Undeclared or removed MICA and TALON art: {missing[0]}")
    return art


def export_examples(root, *, engine=None, api_description=""):
    entries = {}
    pending = pending_migration(root)
    for name, project in exported_projects(root).items():
        generator = project / "generate_resources.py"
        if generator.is_file():
            entries["examples/" + name + "/generate_resources.py"] = generator.read_bytes()
            if name == "mica-and-talon":
                # Deck opens the portable song directly, without a Java build or a mod install.
                music = runpy.run_path(str(ROOT / "examples/mica-and-talon/generate_resources.py"))
                entries[f"examples/{name}/{music['FULL_SONG']}.smps.zip"] = music["portable_song"](project)
        # Example mods are MIT, unlike the GPL-3 engine (will-it-run is GPL-2.0-or-later); the notice travels with each copy.
        licence = project / "LICENSE"
        if licence.is_file():
            entries["examples/" + name + "/LICENSE"] = licence.read_bytes()
        for tree in ("src/main", "src/test", "tools"):
            for file in sorted((project / tree).rglob("*")):
                relative = file.relative_to(project)
                if (file.is_file() and "__pycache__" not in relative.parts and file.suffix != ".pyc"
                        and file.name != "ggfmod.local.json"):
                    entries["examples/" + name + "/" + relative.as_posix()] = file.read_bytes()
        if name == "mica-and-talon" and engine is not None:
            for resource, data in bundled_mica_art(project, engine).items():
                path = f"examples/{name}/src/main/resources/{resource}"
                if path in entries:
                    raise ValueError(f"Bundled art collides with a source resource: {resource}")
                entries[path] = data
        # Controller recipes are creator inputs; rendered captures, ROMs and
        # runtime state are not. Never follow a linked walkthrough source.
        walkthroughs = project / "walkthroughs"
        if not walkthroughs.is_symlink():
            for file in sorted(walkthroughs.rglob("*")):
                relative = file.relative_to(project)
                if (file.is_symlink() or not file.is_file()
                        or file.suffix not in (".script", ".bk2", ".md")
                        or any(part.startswith(".") or part in ("target", "saves", "__pycache__")
                               for part in relative.parts)):
                    continue
                entries["examples/" + name + "/" + relative.as_posix()] = file.read_bytes()
        adapter = legacy_check_adapter(project)
        if adapter:
            entries[f"examples/{name}/src/test/java/creator/exported/CreatorChecksTest.java"] = adapter
        elif not any((project / "src/test/java").rglob("*.java")):
            mod_id = re.search(r"(?m)^id:\s*([a-z0-9][a-z0-9._-]*)\s*$",
                               (project / "src/main/resources/META-INF/openggf-mod.yaml").read_text()).group(1)
            template = (root / "src/main/resources/META-INF/openggf-mod-sdk/templates/StarterIntegrationTest.java.template")
            # Tiny fixture roots used by export tests may omit SDK templates.
            if template.is_file():
                entries[f"examples/{name}/src/test/java/creator/exported/StarterIntegrationTest.java"] = (
                    template.read_text().replace("{{PACKAGE}}", "creator.exported").replace("{{MOD_ID}}", mod_id).encode())
        readme = project / "README.md"
        manifest = (project / "src/main/resources/META-INF/openggf-mod.yaml").read_text()
        base_game = re.search(r"(?m)^baseGame:\s*(\w+)\s*$", manifest)
        game = base_game.group(1) if base_game else None
        launch_game = game if game in MEDIA_INPUTS else "s2"
        launch_media = ('--scd "/absolute/own-scd.chd"' if launch_game == "scd"
                        else f'--{launch_game} "/absolute/own-{launch_game}.gen"')
        run_media = f" {launch_media}" if game else ""
        test_media = run_media if game in MEDIA_INPUTS else ""
        legacy = " --expert-legacy" if name in pending else ""
        legacy_note = ("\nThis example still references engine internals outside the supported Mod API\n"
                       "while its facades are written, so its commands pass `--expert-legacy`. Do not\n"
                       "copy those references into a new mod.\n") if legacy else ""
        if not game:
            play_help = "This project supplies its own game content. You can play it without a ROM."
        elif game == "any":
            play_help = ("This project can use more than one game. The command shows a Sonic 2 path as an "
                         "example. Check the project notes for the games you need.")
        else:
            play_help = "Replace the sample media path with the path to your own copy of the game."
        instructions = f'''# Build {name} from the creator kit

Open a terminal **in this example's folder**. Use a Java 25 JDK, Python 3 and
the engine and SDK from this kit. For the first lesson, see `handbook/getting-started.md`
in the kit. {api_description}
{legacy_note}
## Build and play

```sh
python3 ../../tools/build_project.py .{legacy}
sh ../../ggfmod run target/classes
```

On Windows, use PowerShell.

```powershell
py -3 ../../tools/build_project.py .{legacy}
../../ggfmod.ps1 run target/classes
```

Look for `Packaged` before starting the game. The file to share is
`target/{name}-mod.jar`. The run command uses the current folder for game
settings and saves. After edits, close the game and repeat the two commands.
Only build and run projects you trust. Some run a source generator during the build.

## Play with separate settings

{play_help} This alternative command builds the project, writes a fresh
`target/play/config.yaml` and keeps saves under `target/play`.

```sh
python3 ../../tools/build_project.py .{legacy} --run{run_media}
```

For a cartridge, use `--s1`, `--s2` or `--s3k`. For Sonic CD (USA), use `--scd`
with a .cue or .chd. Save private paths in `ggfmod.local.json` if needed.
See `handbook/tools/project-setup.md` in the kit for the format and the Maven
workflow. Leave personal paths out of version control.

## Check the example

```sh
python3 ../../tools/build_project.py .{legacy} --test --testkit ../../mod-testkit.jar{test_media}
```

Tests that use the real game need your own media. Add `--s1`, `--s2`, `--s3k` or
`--scd` for other tested games or donors. Add `--doctor --format json` to check
the prerequisites without building.

The launcher uses Maven 3.8 or newer to fetch JUnit Platform Console 1.10.3 if
it isn't cached. It compiles tests into `target/test-classes` and fails if no
tests are discovered. Only main classes and resources enter the mod JAR.

### Optional Maven build

With matching absolute paths, run

```sh
mvn package -Dopenggf.engine.jar="/absolute/kit/engine.jar" -Dopenggf.sdk.jar="/absolute/kit/sdk.jar"
```

## Project behavior and source notes

The original project notes follow. Their checkout paths and scripts refer to the
source repository. Use the creator-kit commands above in this copy.

'''
        entries[f"examples/{name}/README.md"] = instructions.encode() + (readme.read_bytes() if readme.exists() else b"")
        entries[f"examples/{name}/pom.xml"] = project_pom(name, generator.is_file())
        entries[f"examples/{name}/.gitignore"] = b"/target/\nggfmod.local.json\n"
    return entries


def legacy_check_adapter(project):
    """Keep the authored check programs, and discover their entry points through Jupiter.

    These are deliberately named *Checks/*Probe test-only classes. Ordinary
    helpers and main sources are never treated as tests. Calls are compiled Java,
    so changed signatures fail compilation instead of disappearing from discovery.
    """
    calls = []
    for source in sorted((project / "src/test/java").rglob("*.java")):
        text = source.read_text()
        package = re.search(r"(?m)^package\s+([\w.]+)\s*;", text)
        if not package or not source.stem.endswith(("Checks", "Probe")):
            continue
        owner = package.group(1) + "." + source.stem
        methods = re.findall(r"public\s+static\s+void\s+(\w+)\s*\(\s*\)", text)
        if re.search(r"public\s+static\s+void\s+main\s*\(\s*String\s*\[\s*\]\s+\w+\s*\)", text):
            # The authored program may also invoke private checks: preserve its full entry point.
            calls.append((owner, "main", "new String[0]"))
        elif methods:
            calls.extend((owner, method, "") for method in methods if method != "run" or len(methods) == 1)
    if not calls:
        return None
    tests = "\n".join(f"    @org.junit.jupiter.api.Test void check{i}() throws Exception {{ {owner}.{method}({args}); }}"
                      for i, (owner, method, args) in enumerate(calls))
    return ("package creator.exported;\n\n/** Generated Jupiter adapters for the authored legacy check entry points. */\n"
            + "class CreatorChecksTest {\n" + tests + "\n}\n").encode()


def build_identity(data, path):
    with zipfile.ZipFile(io.BytesIO(data)) as archive:
        return dict(line.split("=", 1) for line in archive.read(path).decode().splitlines()
                    if "=" in line and not line.startswith("#"))


def normalize_jar(data):
    """Preserve payload bytes while fixing Maven archive order/time/permissions."""
    output = io.BytesIO()
    with zipfile.ZipFile(io.BytesIO(data)) as source, zipfile.ZipFile(output, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as target:
        names = source.namelist()
        if len(names) != len(set(names)):
            raise ValueError("Creator artifact contains duplicate ZIP entries")
        for name in sorted(names, key=lambda value: (value != "META-INF/MANIFEST.MF", value)):
            info = zipfile.ZipInfo(name, date_time=(1980, 1, 1, 0, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = (0o40755 if name.endswith("/") else 0o100644) << 16
            target.writestr(info, source.read(name))
    return output.getvalue()


def verify_testkit(data):
    """Reject incomplete or mixed classifier contents before distributing them."""
    prefix = "com/openggf/mods/testing/"
    required = {prefix + name + ".class" for name in
                ("ModTestKit", "DeterministicInput", "CreatorTestLauncher")}
    metadata = {"META-INF/MANIFEST.MF", "META-INF/openggf-build.properties",
                "META-INF/maven/com.openggf/OpenGGF/pom.xml",
                "META-INF/maven/com.openggf/OpenGGF/pom.properties"}
    with zipfile.ZipFile(io.BytesIO(data)) as archive:
        files = {name for name in archive.namelist() if not name.endswith("/")}
        if not required <= files:
            raise ValueError("Testkit classifier is incomplete: " + ", ".join(sorted(required - files)))
        unexpected = {name for name in files if name not in metadata
                      and not (name.startswith(prefix) and name.endswith(".class"))}
        if unexpected:
            raise ValueError("Testkit classifier contains unrelated inputs: " + ", ".join(sorted(unexpected)))


def relocate_markdown_links(root, entries, commit):
    """Keep exported links local, and pin checkout-only references to source SHA."""
    source_to_export = {}
    for name in entries:
        if name.startswith("handbook/"):
            source_to_export[(root / "docs/modding" / name.removeprefix("handbook/")).resolve()] = name
    projects = exported_projects(root)
    for name in entries:
        if name.startswith("examples/"):
            _, project, relative = name.split("/", 2)
            source_to_export[(projects[project] / relative).resolve()] = name
    documents = tuple(source_to_export.items())
    # Source guides often link a complete project directory; open its portable README.
    for name, source in projects.items():
        source_to_export[source.resolve()] = f"examples/{name}/README.md"
    for source, exported in documents:
        if not exported.endswith(".md"):
            continue
        def replace(match):
            target = match.group(1)
            if target.startswith(("#", "http:", "https:", "mailto:")) or " " in target:
                return match.group(0)
            path, mark, anchor = target.partition("#")
            destination = (source.parent / path).resolve()
            if destination in source_to_export:
                target = Path(os.path.relpath(source_to_export[destination], Path(exported).parent)).as_posix()
            else:
                try:
                    target = "https://github.com/OpenGGF/OpenGGF/blob/" + commit + "/" + quote(destination.relative_to(root.resolve()).as_posix())
                except ValueError:
                    return match.group(0)
            return "](" + target + (mark + anchor if mark else "") + ")"
        entries[exported] = re.sub(r"\]\(([^)]+)\)", replace, entries[exported].decode()).encode()


def collect(root, commit, allow_dirty=False, source_dirty=False):
    release = version(root)
    final = "OpenGGF-" + release
    artifacts = {"engine.jar": final + "-jar-with-dependencies.jar", "sdk.jar": final + "-openggf-mod-sdk.jar",
                 "mod-testkit.jar": final + "-mod-testkit.jar", "api-docs.jar": final + "-openggf-mod-sdk-javadoc.jar"}
    entries = {name: normalize_jar((root / "target" / source).read_bytes()) for name, source in artifacts.items()}
    identity = build_identity(entries["engine.jar"], "version.properties")
    for name in ("sdk.jar", "mod-testkit.jar", "api-docs.jar"):
        if build_identity(entries[name], "META-INF/openggf-build.properties") != identity:
            raise ValueError(f"Creator artifacts do not match: {name}")
    verify_testkit(entries["mod-testkit.jar"])
    if identity.get("app.baseVersion") != release or not identity.get("app.commit") or not commit.startswith(identity["app.commit"]):
        raise ValueError("Creator artifacts do not match this checkout's version/commit; rebuild them")
    dirty = identity.get("app.dirty") == "true" or source_dirty
    if dirty and not allow_dirty:
        raise ValueError("Artifact or current kit sources were dirty; commit and rebuild, or use --allow-dirty for a labelled local development kit")
    policy = dict(line.split("=", 1) for line in (root / "mod-api-release-policy.properties").read_text().splitlines() if "=" in line and not line.startswith("#"))
    # Keep the notices readable without unpacking engine.jar. Some notices
    # refer to licence texts without a .txt suffix.
    for name in ("LICENSE", "NOTICE.md", "CREDITS.md"):
        entries[name] = (root / name).read_bytes()
    for path in sorted((root / "LICENSES").iterdir()):
        if path.is_file() and not path.is_symlink() and path.name.endswith((".txt", "-LICENSE")):
            entries["LICENSES/" + path.name] = path.read_bytes()
    for file in sorted((root / "docs/modding").rglob("*")):
        if file.is_file():
            entries["handbook/" + file.relative_to(root / "docs/modding").as_posix()] = file.read_bytes()
    for file in ("build_project.py", "copy_example.py", "prepare_catalogue.py", "catalogue-repository/README.md",
                 "catalogue-repository/.github/workflows/catalogue.yml", "catalogue-repository/withdrawn.txt",
                 "catalogue-repository/submissions/.gitkeep"):
        entries["tools/" + file] = (root / "tools/modding" / file).read_bytes()
    api_version = policy["currentApi"]
    if policy["currentStatus"] == "published":
        api_description = f"Published Mod API {api_version}. Its immutable signature baseline is tracked with the release."
    else:
        api_description = f"Mutable unpublished Mod API {api_version} candidate."
    entries.update(export_examples(root, engine=entries["engine.jar"], api_description=api_description))
    relocate_markdown_links(root, entries, commit)
    entries["ggfmod"] = b'#!/bin/sh\nset -eu\nkit=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)\nexec "${JAVA_HOME:+$JAVA_HOME/bin/}java" --enable-native-access=ALL-UNNAMED -cp "$kit/engine.jar:$kit/sdk.jar" com.openggf.tools.modsdk.GgfModCli "$@"\n'
    entries["ggfmod.ps1"] = b'param([Parameter(ValueFromRemainingArguments=$true)][string[]]$CommandArgs)\n$javaExe = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME "bin/java" } else { "java" }\n& $javaExe --enable-native-access=ALL-UNNAMED -cp "$PSScriptRoot/engine.jar$([IO.Path]::PathSeparator)$PSScriptRoot/sdk.jar" com.openggf.tools.modsdk.GgfModCli @CommandArgs\nexit $LASTEXITCODE\n'
    entries["README.md"] = f"""# OpenGGF {release} creator kit

**[Make your first game](handbook/getting-started.md)**. Play the built-in starter,
move the starting point and play it again. You need a Java 25 JDK and Python 3.
You can finish this lesson without a ROM, Maven or any previous Java experience.

Open a terminal here, beside `ggfmod` and `engine.jar`. Keep this kit separate
from your usual game and saves. The first lesson gives commands for macOS, Linux
and Windows and shows you which game to pick.

## Change the music in Angel Island

On macOS or Linux, run these commands. In PowerShell, replace `sh ggfmod`
with `.\\ggfmod.ps1`.

```sh
sh ggfmod init island-song --id island-song --kind music --game s3k
sh ggfmod package --input island-song/src/main/resources --out island-song.jar --warnings error
```

The JAR contains a short test tone. Follow the [music lesson](handbook/quickstarts/music-pack.md)
to replace it with your own tune. [Preview your changes](handbook/quickstarts/preview.md)
before you package again. Choose a new output name for each JAR. You only need
your Sonic 3 & Knuckles ROM to play the result in the game.

## Choose a different project

- Have Sonic 2? [Replace a tune](handbook/quickstarts/emerald-hill-music.md) or
  [redraw the signpost](handbook/quickstarts/reskin.md) without writing code.
- [Change one playable pose](handbook/quickstarts/playable-skin.md) or
  [add mod settings](handbook/settings.md).
- [Edit a bundled example from Discover](handbook/guides/discover-examples.md).
  Run `python3 tools/copy_example.py hello-scene ../my-scene` for a fresh copy.
- [Choose a lesson](handbook/index.md) or [find a worked example](handbook/guides/example-projects.md).
  Each project in `examples/` includes its own README. For games that use a
  cartridge or disc, supply your own copy.
- [Get help with a build](handbook/troubleshooting.md), [test a mod](handbook/testing.md)
  or [open the API reference](handbook/getting-started.md#open-the-api-reference).

## About this build

{api_description} Source commit `{commit}`. Keep `engine.jar`, `sdk.jar` and
`mod-testkit.jar` together. See `creator-kit.json` for versions and file hashes.
""".encode()
    entries["creator-kit.json"] = json.dumps({"formatVersion": 1, "engineVersion": release, "apiVersion": policy["currentApi"], "apiStatus": policy["currentStatus"], "sourceCommit": commit, "sourceDirty": dirty, "sha256": {name: hashlib.sha256(data).hexdigest() for name, data in sorted(entries.items())}}, indent=2, sort_keys=True).encode() + b"\n"
    return entries


def write_zip(entries, output):
    output = Path(output).resolve()
    output.parent.mkdir(parents=True, exist_ok=True)
    # Exclusive output prevents accidental replacement of another candidate kit.
    with output.open("xb") as stream, zipfile.ZipFile(stream, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as archive:
        for name, data in sorted(entries.items()):
            info = zipfile.ZipInfo(name, date_time=(1980, 1, 1, 0, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = (0o100755 if name == "ggfmod" else 0o100644) << 16
            archive.writestr(info, data)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out", required=True, type=Path)
    parser.add_argument("--allow-dirty", action="store_true", help="label a local development kit built from uncommitted sources")
    args = parser.parse_args()
    commit = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip()
    source_dirty = bool(subprocess.check_output(["git", "status", "--porcelain", "-z"], cwd=ROOT))
    write_zip(collect(ROOT, commit, args.allow_dirty, source_dirty), args.out)
    print(args.out.resolve())


if __name__ == "__main__":
    main()
