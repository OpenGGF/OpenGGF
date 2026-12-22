#!/usr/bin/env python3
"""Pinned releases, backups and restores for a production OpenGGF master under AMP.

Run as root on the AMP host. Each command names an instance directory under
--instances-root and works on its openggf-multi/ tree:

  releases/<id>/  server builds, each with RELEASE.json and SHA256SUMS
  runtimes/<id>/  Java runtimes, same records
  server, java    symlinks to the active release and runtime
  server.previous, java.previous  the build each replaced, kept for rollback
  data/           master identity, SQLite trust store, recordings, audit log

Installs, rollbacks, backups and restores refuse while the instance's master
port accepts connections: stop the application in AMP first. Nothing is
downloaded here; the operator supplies the file and its expected SHA-256 from
an independent build record. Backups leave out TLS keys and the admin token.
Origin: production master preparation for the 0.8 launch, 2026-12-18
(racing/deploy/README.md "Production master").
"""
import argparse
import datetime
import hashlib
import json
import os
from pathlib import Path, PurePosixPath
import shutil
import socket
import sqlite3
import sys
import tarfile
import tempfile
import zipfile

SHA256_HEX = 64


class OpsError(RuntimeError):
    pass


def sha256_file(path):
    with open(path, "rb") as source:
        return hashlib.file_digest(source, "sha256").hexdigest()


def utc_stamp():
    return datetime.datetime.now(datetime.timezone.utc).strftime("%Y%m%dT%H%M%SZ")


class Instance:
    def __init__(self, root, name, owner=None):
        if not name or "/" in name or name in {".", ".."}:
            raise OpsError(f"invalid instance name: {name!r}")
        self.name = name
        self.dir = Path(root) / name
        self.base = self.dir / "openggf-multi"
        self.owner = owner
        if not self.dir.is_dir():
            raise OpsError(f"no AMP instance directory {self.dir}")

    def master_port(self):
        """The MasterPort from the instance's GenericModule.kvp."""
        kvp = self.dir / "GenericModule.kvp"
        for line in kvp.read_text().splitlines():
            if line.startswith("App.Ports="):
                for port in json.loads(line.split("=", 1)[1]):
                    if port.get("Ref") == "MasterPort":
                        return int(port["Port"])
        raise OpsError(f"{kvp}: no MasterPort")

    def require_stopped(self, probe=None):
        port = self.master_port()
        probe = probe or port_open
        if probe(port):
            raise OpsError(f"{self.name}: master port {port} is accepting connections; "
                           "stop the application in AMP first")

    def chown(self, path):
        if self.owner is None:
            return
        uid, gid = self.owner
        for item in [path, *path.rglob("*")] if path.is_dir() else [path]:
            os.lchown(item, uid, gid)


def port_open(port):
    for family, address in ((socket.AF_INET, "127.0.0.1"), (socket.AF_INET6, "::1")):
        try:
            with socket.socket(family, socket.SOCK_STREAM) as probe:
                probe.settimeout(1)
                if probe.connect_ex((address, port)) == 0:
                    return True
        except OSError:
            continue
    return False


def write_sums(tree):
    """SHA256SUMS for every regular file, checkable with `sha256sum -c` inside the AMP container."""
    lines = []
    for item in sorted(tree.rglob("*")):
        if item.is_file() and not item.is_symlink() and item.name not in {"SHA256SUMS", "RELEASE.json"}:
            lines.append(f"{sha256_file(item)}  {item.relative_to(tree).as_posix()}")
    (tree / "SHA256SUMS").write_text("\n".join(lines) + "\n")


def verify_sums(tree):
    sums = tree / "SHA256SUMS"
    if not sums.is_file():
        raise OpsError(f"{tree}: no SHA256SUMS; not a pinned install")
    listed = set()
    for line in sums.read_text().splitlines():
        digest, name = line.split("  ", 1)
        listed.add(name)
        path = tree / name
        if not path.is_file() or sha256_file(path) != digest:
            raise OpsError(f"{tree}: {name} does not match its recorded digest")
    present = {item.relative_to(tree).as_posix() for item in tree.rglob("*")
               if item.is_file() and not item.is_symlink()
               and item.name not in {"SHA256SUMS", "RELEASE.json"}}
    if present != listed:
        raise OpsError(f"{tree}: files added or removed since install: {sorted(present ^ listed)[:5]}")


def safe_member(name):
    path = PurePosixPath(name)
    return name and not path.is_absolute() and ".." not in path.parts


def check_distribution(tree):
    """Every runtime file listed in distribution.json matches; returns the engine build identity."""
    manifest = json.loads((tree / "distribution.json").read_text())
    if manifest.get("formatVersion") != 1 or manifest.get("buildPlatform") != "linux/amd64":
        raise OpsError("not a linux/amd64 racing distribution (formatVersion 1)")
    for name, digest in manifest["files"].items():
        path = tree / name
        if not safe_member(name) or not path.is_file() or sha256_file(path) != digest:
            raise OpsError(f"distribution file {name} is missing or does not match distribution.json")
    with zipfile.ZipFile(tree / "lib" / "openggf-engine.jar") as engine:
        version = engine.read("version.properties")
    if hashlib.sha256(version).hexdigest() != manifest["versionPropertiesSha256"]:
        raise OpsError("engine version.properties does not match distribution.json")
    props = dict(line.split("=", 1) for line in version.decode().splitlines() if "=" in line)
    return props, manifest["versionPropertiesSha256"]


def expect_digest(path, expected):
    expected = expected.lower().removeprefix("sha256:")
    if len(expected) != SHA256_HEX or any(c not in "0123456789abcdef" for c in expected):
        raise OpsError("--sha256 must be 64 hexadecimal digits")
    actual = sha256_file(path)
    if actual != expected:
        raise OpsError(f"{path.name}: SHA-256 {actual} does not match the expected {expected}")
    return actual


def activate(instance, link_name, target_dir):
    """Point link_name at target_dir and keep the replaced target as link_name.previous."""
    link = instance.base / link_name
    previous = instance.base / f"{link_name}.previous"
    relative = target_dir.relative_to(instance.base).as_posix()
    if link.is_symlink():
        old = os.readlink(link)
        if old == relative:
            return None
        if previous.is_symlink():
            previous.unlink()
        previous.symlink_to(old)
    elif link.exists():
        # A template-installed directory: keep it, renamed, as the rollback target.
        kept = instance.base / f"{link_name}.unpinned-{utc_stamp()}"
        link.rename(kept)
        if previous.is_symlink():
            previous.unlink()
        previous.symlink_to(kept.name)
    staged = instance.base / f".{link_name}.new"
    if staged.is_symlink():
        staged.unlink()
    staged.symlink_to(relative)
    os.replace(staged, link)
    for item in (link, previous):
        if item.is_symlink() and instance.owner:
            os.lchown(item, *instance.owner)
    return os.readlink(previous) if previous.is_symlink() else None


def install_server(instance, archive, expected, source, probe=None):
    instance.require_stopped(probe)
    archive = Path(archive)
    digest = expect_digest(archive, expected)
    releases = instance.base / "releases"
    releases.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=releases, prefix=".unpack-") as scratch:
        unpacked = Path(scratch) / "release"
        with zipfile.ZipFile(archive) as bundle:
            for member in bundle.namelist():
                if not safe_member(member):
                    raise OpsError(f"unsafe path in server archive: {member}")
            bundle.extractall(unpacked)
        props, identity = check_distribution(unpacked)
        (unpacked / "bin" / "racing-server").chmod(0o755)
        release_id = f"{props.get('app.version', 'unknown')}-{props.get('app.commit', 'unknown')}-{digest[:12]}"
        if props.get("app.dirty") != "false":
            raise OpsError(f"refusing a dirty or unidentified build ({props.get('app.dirty')!r})")
        target = releases / release_id
        if target.exists():
            verify_sums(target)
        else:
            write_sums(unpacked)
            (unpacked / "RELEASE.json").write_text(json.dumps({
                "releaseId": release_id, "archive": archive.name, "archiveSha256": digest,
                "source": source, "engineVersion": props.get("app.version"),
                "engineCommit": props.get("app.commit"), "buildIdentitySha256": identity,
                "installedAt": utc_stamp()}, indent=2) + "\n")
            unpacked.rename(target)
    instance.chown(releases)
    previous = activate(instance, "server", target)
    print(f"{instance.name}: server -> releases/{release_id}"
          + (f" (previous: {previous})" if previous else ""))
    return release_id


def install_java(instance, archive, expected, source, probe=None):
    instance.require_stopped(probe)
    archive = Path(archive)
    digest = expect_digest(archive, expected)
    runtimes = instance.base / "runtimes"
    runtimes.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=runtimes, prefix=".unpack-") as scratch:
        unpacked = Path(scratch) / "runtime"
        unpacked.mkdir()
        with tarfile.open(archive, "r:gz") as bundle:
            members = bundle.getmembers()
            top = {PurePosixPath(m.name).parts[0] for m in members if m.name}
            if len(top) != 1:
                raise OpsError("Java archive must contain one top-level directory")
            bundle.extractall(Path(scratch) / "extract", filter="data")
        root = Path(scratch) / "extract" / top.pop()
        release = (root / "release").read_text() if (root / "release").is_file() else ""
        fields = dict(line.split("=", 1) for line in release.splitlines() if "=" in line)
        version = fields.get("JAVA_RUNTIME_VERSION", fields.get("JAVA_VERSION", "")).strip('"')
        if not version.startswith("25") or not (root / "bin" / "java").is_file():
            raise OpsError(f"not a Java 25 runtime (release version {version!r})")
        runtime_id = f"{version}-{digest[:12]}"
        target = runtimes / runtime_id
        if target.exists():
            verify_sums(target)
        else:
            root.rename(unpacked / "jre")
            jre = unpacked / "jre"
            write_sums(jre)
            (jre / "RELEASE.json").write_text(json.dumps({
                "runtimeId": runtime_id, "archive": archive.name, "archiveSha256": digest,
                "source": source, "javaVersion": version, "installedAt": utc_stamp()}, indent=2) + "\n")
            jre.rename(target)
    instance.chown(runtimes)
    previous = activate(instance, "java", target)
    print(f"{instance.name}: java -> runtimes/{runtime_id}" + (f" (previous: {previous})" if previous else ""))
    return runtime_id


def verify(instance):
    report = {}
    for link in ("server", "java"):
        path = instance.base / link
        if not path.is_symlink():
            raise OpsError(f"{instance.name}: {link} is not a pinned install")
        verify_sums(path.resolve())
        record = json.loads((path / "RELEASE.json").read_text())
        report[link] = record.get("releaseId") or record.get("runtimeId")
    check_distribution(instance.base / "server")
    print(f"{instance.name}: verified server {report['server']}, java {report['java']}")
    return report


def rollback(instance, probe=None):
    instance.require_stopped(probe)
    for link in ("server",):
        current, previous = instance.base / link, instance.base / f"{link}.previous"
        if not previous.is_symlink():
            raise OpsError(f"{instance.name}: no {link}.previous to roll back to")
        old, new = os.readlink(current), os.readlink(previous)
        for path, target in ((current, new), (previous, old)):
            staged = path.with_name(f".{path.name}.new")
            if staged.is_symlink():
                staged.unlink()
            staged.symlink_to(target)
            os.replace(staged, path)
        print(f"{instance.name}: {link} -> {new} (previous: {old})")


def summarise_store(data_dir):
    """Integrity and row counts of a SQLite store copied into a scratch directory."""
    db = data_dir / "master-identities.db"
    if not db.is_file():
        return {"present": False}
    connection = sqlite3.connect(f"file:{db}?mode=ro", uri=True)
    try:
        integrity = connection.execute("PRAGMA integrity_check").fetchone()[0]
        tables = [row[0] for row in connection.execute(
            "SELECT name FROM sqlite_master WHERE type='table' ORDER BY name")]
        counts = {table: connection.execute(f'SELECT COUNT(*) FROM "{table}"').fetchone()[0]
                  for table in tables}
    finally:
        connection.close()
    return {"present": True, "integrity": integrity, "rows": counts}


def tree_digests(root):
    return {item.relative_to(root).as_posix(): sha256_file(item)
            for item in sorted(root.rglob("*")) if item.is_file()}


def backup(instance, dest, probe=None):
    instance.require_stopped(probe)
    data = instance.base / "data"
    if not data.is_dir():
        raise OpsError(f"{instance.name}: no data directory")
    dest = Path(dest)
    dest.mkdir(parents=True, exist_ok=True, mode=0o700)
    os.chmod(dest, 0o700)
    stamp = utc_stamp()
    name = f"{instance.name}-{stamp}"
    server = instance.base / "server"
    release = json.loads((server / "RELEASE.json").read_text()) if (server / "RELEASE.json").is_file() else None
    with tempfile.TemporaryDirectory(dir=dest, prefix=".backup-") as scratch:
        copy = Path(scratch) / "data"
        shutil.copytree(data, copy, symlinks=True)
        manifest = {"instance": instance.name, "createdAt": stamp, "serverRelease": release,
                    "identity": tree_digests(copy / "master-identity") if (copy / "master-identity").is_dir() else {},
                    "store": summarise_store(copy), "files": tree_digests(copy)}
        if manifest["store"].get("present") and manifest["store"]["integrity"] != "ok":
            raise OpsError(f"SQLite integrity check failed: {manifest['store']['integrity']}")
        (Path(scratch) / "MANIFEST.json").write_text(json.dumps(manifest, indent=2) + "\n")
        archive = dest / f"{name}.tar.gz"
        partial = dest / f".{name}.tar.gz.partial"
        with tarfile.open(partial, "w:gz") as bundle:
            bundle.add(Path(scratch) / "MANIFEST.json", "MANIFEST.json")
            bundle.add(copy, "data")
        os.chmod(partial, 0o600)
        os.replace(partial, archive)
    digest = sha256_file(archive)
    (dest / f"{name}.tar.gz.sha256").write_text(f"{digest}  {archive.name}\n")
    print(f"{instance.name}: backup {archive} sha256 {digest}")
    print(json.dumps({"identity": manifest["identity"], "store": manifest["store"],
                      "serverRelease": (release or {}).get("releaseId")}, indent=2))
    return archive, digest


def restore(instance, archive, expected, probe=None):
    instance.require_stopped(probe)
    archive = Path(archive)
    expect_digest(archive, expected)
    stamp = utc_stamp()
    with tempfile.TemporaryDirectory(dir=instance.base, prefix=".restore-") as scratch:
        with tarfile.open(archive, "r:gz") as bundle:
            for member in bundle.getmembers():
                if not (member.name == "MANIFEST.json" or member.name == "data"
                        or member.name.startswith("data/")) or not safe_member(member.name):
                    raise OpsError(f"unexpected path in backup: {member.name}")
            bundle.extractall(scratch, filter="data")
        manifest = json.loads((Path(scratch) / "MANIFEST.json").read_text())
        restored = Path(scratch) / "data"
        if tree_digests(restored) != manifest["files"]:
            raise OpsError("backup contents do not match its manifest")
        check = Path(scratch) / "check"
        shutil.copytree(restored, check)
        store = summarise_store(check)
        if store != manifest["store"]:
            raise OpsError(f"restored store differs from the manifest: {store}")
        data = instance.base / "data"
        if data.exists():
            data.rename(instance.base / f"data.replaced-{stamp}")
        restored.rename(data)
    instance.chown(data)
    os.chmod(data, 0o700)
    source = manifest["instance"]
    server = instance.base / "server" / "RELEASE.json"
    active = json.loads(server.read_text()).get("releaseId") if server.is_file() else None
    backed = (manifest.get("serverRelease") or {}).get("releaseId")
    print(f"{instance.name}: restored data from {source} backup {manifest['createdAt']}"
          + (f"; previous data kept as data.replaced-{stamp}" if (instance.base / f"data.replaced-{stamp}").exists() else ""))
    if source != instance.name:
        print(f"  NOTE: restored into a different instance ({source} -> {instance.name}); "
              "keep it isolated and never run it beside the source master")
    if backed != active:
        print(f"  WARNING: backup was taken under server {backed}; active server is {active}")
    print(json.dumps({"identity": manifest["identity"], "store": store}, indent=2))
    return manifest


def status(instance):
    out = {"instance": instance.name, "masterPort": instance.master_port(),
           "listening": port_open(instance.master_port())}
    for link in ("server", "server.previous", "java", "java.previous"):
        path = instance.base / link
        out[link] = os.readlink(path) if path.is_symlink() else ("directory" if path.is_dir() else None)
    yaml = instance.base / "master.yaml"
    if yaml.is_file():
        text = yaml.read_text()
        out["verifierRegistration"] = "verifierRegistrationToken" in text
        out["plaintextForTest"] = "plaintextForTest: true" in text
        out["officialRoomsFile"] = "\nofficialRoomsFile:" in text
    print(json.dumps(out, indent=2))
    return out


def owner_ids(name):
    import pwd
    entry = pwd.getpwnam(name)
    return entry.pw_uid, entry.pw_gid


def owner_home(name):
    import pwd
    return pwd.getpwnam(name).pw_dir


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--instances-root",
                        help="AMP instance directory (default: <owner's home>/.ampdata/instances)")
    parser.add_argument("--owner", default="amp", help="user that owns instance files (default amp)")
    sub = parser.add_subparsers(dest="command", required=True)
    for name in ("status", "verify", "rollback"):
        sub.add_parser(name).add_argument("instance")
    for name in ("install-server", "install-java"):
        command = sub.add_parser(name)
        command.add_argument("instance")
        command.add_argument("archive")
        command.add_argument("--sha256", required=True, help="expected digest from an independent build record")
        command.add_argument("--source", required=True, help="where the archive came from (URL or build record)")
    command = sub.add_parser("backup")
    command.add_argument("instance")
    command.add_argument("--dest", required=True, help="private backup directory (created mode 0700)")
    command = sub.add_parser("restore")
    command.add_argument("instance")
    command.add_argument("archive")
    command.add_argument("--sha256", required=True)
    args = parser.parse_args(argv)
    try:
        owner = owner_ids(args.owner) if args.owner else None
        root = args.instances_root or os.path.join(owner_home(args.owner or "amp"), ".ampdata", "instances")
        instance = Instance(root, args.instance, owner)
        if args.command == "status":
            status(instance)
        elif args.command == "verify":
            verify(instance)
        elif args.command == "rollback":
            rollback(instance)
        elif args.command == "install-server":
            install_server(instance, args.archive, args.sha256, args.source)
        elif args.command == "install-java":
            install_java(instance, args.archive, args.sha256, args.source)
        elif args.command == "backup":
            backup(instance, args.dest)
        elif args.command == "restore":
            restore(instance, args.archive, args.sha256)
    except (OpsError, OSError, KeyError, ValueError, zipfile.BadZipFile, tarfile.TarError, sqlite3.Error) as error:
        print(f"amp_production: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
