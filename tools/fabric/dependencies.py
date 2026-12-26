"""Resolve pinned Fabric and Mojang inputs, preferring verified local Gradle artifacts."""
import hashlib
import json
import os
from pathlib import Path
import platform
import sys
import tempfile
import urllib.request
from zipfile import ZipFile

from fabric.generate import TARGETS
from port import ROOT


CACHE = Path(os.environ.get("CLEAVETIME_FABRIC_CACHE", ROOT / ".tools/fabric")).resolve()
GRADLE = Path(os.environ.get("GRADLE_USER_HOME", ROOT / ".tools/gradle-home")).resolve() / "caches"
FABRIC = "https://maven.fabricmc.net/"
CENTRAL = "https://repo.maven.apache.org/maven2/"
OS = {"win32": "windows", "darwin": "osx"}.get(sys.platform, "linux")


def digest(path, algorithm="sha256"):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, algorithm).hexdigest()


def applies(library):
    if "rules" not in library:
        return True
    allowed = False
    for rule in library["rules"]:
        if rule.get("os", {}).get("name", OS) == OS:
            allowed = rule["action"] == "allow"
    return allowed


def get(path, url, checksum, offline, existing=()):
    algorithm = "sha1" if len(checksum) == 40 else "sha256"
    for candidate in (path, *existing):
        if candidate.is_file() and digest(candidate, algorithm) == checksum:
            return candidate
    if offline:
        raise FileNotFoundError(f"Missing or invalid offline dependency: {path.name}")
    if not url.startswith("https://"):
        raise ValueError("Expected an HTTPS dependency URL")
    path.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(dir=path.parent, delete=False) as temp:
        tmp = Path(temp.name)
        try:
            with urllib.request.urlopen(url, timeout=90) as src:
                while chunk := src.read(1024 * 1024):
                    temp.write(chunk)
            temp.close()
            if digest(tmp, algorithm) != checksum:
                raise ValueError(f"Checksum mismatch: {url}")
            tmp.replace(path)
        finally:
            temp.close()
            tmp.unlink(missing_ok=True)
    return path


def maven(coordinate, checksum, offline, host=FABRIC):
    group, artifact, version = coordinate.split(":")
    name = f"{artifact}-{version}.jar"
    url = f"{host}{group.replace('.', '/')}/{artifact}/{version}/{name}"
    found = (GRADLE / "modules-2/files-2.1" / group / artifact / version).glob("*/" + name)
    return get(CACHE / "libs" / name, url, checksum, offline, found)


def toolchain(offline):
    remapper = TARGETS["remapper"]
    uri = f"net/fabricmc/tiny-remapper/{remapper}/tiny-remapper-{remapper}-fat.jar"
    return get(CACHE / "tiny-remapper-fat.jar", FABRIC + uri, TARGETS["remapperSha256"], offline)


class Dependencies:
    def __init__(self, mc, offline, test):
        target = TARGETS["targets"][mc]
        directory = CACHE / mc
        manifest = target["manifest"]
        old = GRADLE / "neoformruntime/artifacts"
        url = f"https://piston-meta.mojang.com/v1/packages/{manifest}/{mc}.json"
        meta = json.loads(get(directory / "version.json", url, manifest, offline,
                              [old / f"minecraft_{mc}_version_manifest.json"]).read_bytes())
        if meta["id"] != mc:
            raise ValueError("Incorrect game manifest")

        def mojang(key, suffix):
            entry = meta["downloads"][key]
            name = f"minecraft_{mc}_{key}.{suffix}"
            return get(directory / name, entry["url"], entry["sha1"], offline, [old / name])

        self.client = mojang("client", "jar")
        self.mappings = mojang("client_mappings", "txt")
        if test:
            self.server = mojang("server", "jar")
        self.intermediary = get(directory / "intermediary.jar",
                FABRIC + f"net/fabricmc/intermediary/{mc}/intermediary-{mc}-v2.jar",
                target["intermediarySha256"], offline)

        def module(artifact, key):
            version = target[key]
            jar = f"{artifact}-{version}.jar"
            return get(directory / jar, FABRIC + f"net/fabricmc/fabric-api/{artifact}/{version}/{jar}",
                       target[key + "Sha256"], offline)

        self.api = module("fabric-api", "api")
        if test:
            self.runner = module("fabric-gametest-api-v1", "test")
        loader = TARGETS["libraries"]
        libraries = [maven(name, sha, offline) for name, sha in loader.items()]
        index = list(loader).index("net.fabricmc:fabric-loader:" + TARGETS["loader"])
        self.loader = libraries[index]
        # The Loader profile supersedes Minecraft's older ASM libraries.
        provided = {name.rsplit(":", 1)[0] for name in loader}
        arch = platform.machine().lower()
        variant = "-arm64" if arch in {"arm64", "aarch64"} else ""
        for lib in meta["libraries"]:
            entry = lib["downloads"].get("artifact")
            group, artifact, version, *classifier = lib["name"].split(":")
            if not entry or not applies(lib) or group + ":" + artifact in provided:
                continue
            if classifier and (not test or classifier != ["natives-" + OS + variant]):
                continue
            found = (GRADLE / "modules-2/files-2.1" / group / artifact / version).glob(
                "*/" + Path(entry["path"]).name)
            libraries.append(get(CACHE / "libraries" / entry["path"], entry["url"], entry["sha1"], offline, found))
        self.runtime = libraries
        self.annotations = [
            maven("org.jetbrains:annotations:24.1.0", "7af6a669488450c4a07c2c3254e2151df42d7d04", offline, CENTRAL),
            maven("com.google.code.findbugs:jsr305:3.0.2", "25ea2e8b0c338a877313bd4672d3fe056ea78f0d", offline, CENTRAL),
        ]

    def extras(self, work):
        with ZipFile(self.loader) as loader:
            path, = [k for k in loader.namelist() if "mixinextras" in k and k.endswith(".jar")]
            jar = work / "mixinextras.jar"
            jar.write_bytes(loader.read(path))
            return jar
