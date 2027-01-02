"""Check a built universal JAR against the first desktop update handoff (#1539).

Input is a trusted local OpenGGF build. Run the actual helper without a
network request or a window. Only copies in the temporary installation
are changed. Keep the original request format here so a newer helper
must still understand a request sent by players on the older release.
"""
import hashlib
import os
from pathlib import Path
import shutil
import struct
import subprocess
import sys
import tempfile
import zipfile


PROGRAM = "OpenGGF-universal.jar"
FIXTURE = "0.9.19700102"  # Only the disposable test copy has this identity.


def digest(path):
    with path.open("rb") as file:
        return hashlib.file_digest(file, "sha256").hexdigest()


def fixture(jar, path):
    with zipfile.ZipFile(jar) as source, zipfile.ZipFile(path, "w") as copy:
        for item in source.infolist():
            data = source.read(item)
            if item.filename == "version.properties":
                data = (f"app.version={FIXTURE}\napp.baseVersion={FIXTURE}\n"
                        "app.commit=000000000\napp.dirty=false\napp.marketTest=false\n").encode("ascii")
            copy.writestr(item, data)


def request(pid, version, before, after):
    # DataOutputStream.writeLong and three writeUTF fields, all ASCII.
    wire = struct.pack(">q", pid)
    for value in (version, before, after):
        wire += struct.pack(">H", len(value)) + value.encode("ascii")
    return wire


def check_launch(root, cache):
    """A second copy can play alongside a player, but cannot outlive a package swap."""
    if os.name != "posix":
        return  # This contention check runs on the Linux release builder.
    import fcntl
    (cache / "mode").write_text("MANUAL", encoding="ascii")
    download = cache / "job-2" / "download"
    download.parent.mkdir()
    download.write_bytes(b"unfinished download")
    source = root / "Launch.java"
    source.write_text("""
        import com.openggf.desktop.DesktopHost;
        class Launch {
            public static void main(String[] args) {
                var host = new DesktopHost();
                host.runPlayer(() -> System.out.println("player " + host.updates().status().step()));
            }
        }
        """, encoding="ascii")
    command = ["java", "-Djava.awt.headless=true", "-cp", PROGRAM, source.name]
    with (cache / "in-use").open("a+b") as lock:
        fcntl.lockf(lock, fcntl.LOCK_SH)
        shared = subprocess.run(command, cwd=root, capture_output=True, check=True, timeout=30)
        if b"player IDLE" not in shared.stdout or not download.exists():
            raise RuntimeError("Reopening interfered with a running player")
        fcntl.lockf(lock, fcntl.LOCK_EX)
        (cache / "incomplete").write_text(FIXTURE, encoding="ascii")
        # The player can open the lock even if it cannot list old jobs. Recovery is optional.
        cache.chmod(0o300)
        try:
            busy = subprocess.run(command, cwd=root, capture_output=True, check=True, timeout=30)
        finally:
            cache.chmod(0o700)
        if b"player " in busy.stdout or b"finishing an update" not in busy.stderr:
            raise RuntimeError("An old player started while the installation was changing")
        (cache / "incomplete").unlink()
    subprocess.run(command, cwd=root, capture_output=True, check=True, timeout=30)
    if download.exists():
        raise RuntimeError("The next player did not reclaim an abandoned download")


def verify(jar, root):
    cache = root / ".openggf-updates"
    stage = cache / "job-1" / "package"
    stage.mkdir(parents=True)
    current = root / PROGRAM
    with zipfile.ZipFile(jar) as source:
        properties = dict(line.split("=", 1) for line in
                          source.read("version.properties").decode("ascii").splitlines() if "=" in line)
    version = properties["app.baseVersion"]
    if "prerelease" in version or properties.get("app.marketTest") == "true":
        # These builds deliberately refuse to install themselves.
        shutil.copyfile(jar, current)
        fixture(jar, stage / PROGRAM)
        version = FIXTURE
    else:
        # Exercise the exact bytes going to players on a release.
        fixture(jar, current)
        shutil.copyfile(jar, stage / PROGRAM)
    before, after = digest(current), digest(stage / PROGRAM)
    if before == after:
        raise RuntimeError("The update rehearsal needs two distinct builds")
    (root / "config.yaml").write_text("keep this", encoding="utf-8")
    (cache / "incomplete").write_text(version, encoding="ascii")

    command = ["java", "-cp", PROGRAM, "com.openggf.desktop.update.UpdateInstaller"]
    # Give the helper a real process to wait for, without launching a game in CI.
    with subprocess.Popen([sys.executable, "-c", "import sys; sys.stdin.read()"], stdin=subprocess.PIPE) as game:
        helper = subprocess.Popen(command, cwd=stage, stdin=subprocess.PIPE)
        try:
            helper.stdin.write(request(game.pid, version, before, after))
            helper.stdin.close()
            if digest(current) != before:
                raise RuntimeError("The running game was replaced")
            game.communicate(timeout=10)
            if helper.wait(timeout=120):
                raise RuntimeError("The packaged update helper failed")
        finally:
            if helper.poll() is None:
                helper.kill()
                helper.wait()

    if (digest(current) != after or digest(cache / "previous" / PROGRAM) != before
            or (root / "config.yaml").read_text(encoding="utf-8") != "keep this"
            or (cache / "incomplete").exists() or not (stage.parent / "finished").is_file()):
        raise RuntimeError("The update did not preserve the game, backup and settings")
    check_launch(root, cache)


if __name__ == "__main__":
    build = Path(sys.argv[1]).resolve(strict=True)
    with tempfile.TemporaryDirectory(prefix="update rehearsal ", dir=build.parent) as folder:
        verify(build, Path(folder))
    print("Verified the packaged desktop update helper and previous JAR")
