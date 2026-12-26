"""Archive a tested commit locally without reading or staging work in progress."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import tomllib
from zipfile import ZipFile

ROOT = Path(__file__).absolute().parent.parent
OUT = ROOT / "releases"
DESCRIPTOR = "META-INF/neoforge.mods.toml"
TAG = r"v\d+\.\d+\.\d+(?:-dev\.g[0-9a-f]{12})?"


def git(*args):
    return subprocess.check_output(["git", *args], cwd=ROOT, encoding="utf-8").strip()


def digest(path):
    with path.open("rb") as f:
        return hashlib.file_digest(f, "sha256").hexdigest()


def inspect(jar, version, commit):
    with ZipFile(jar) as z:
        mod = tomllib.loads(z.read(DESCRIPTOR).decode())["mods"][0]
        manifest = z.read("META-INF/MANIFEST.MF").decode().splitlines()
        if (mod["modId"] != "cleavetime" or mod["version"] != version or
                f"Git-Commit: {commit}" not in manifest or
                f"Implementation-Version: {version}" not in manifest or z.testzip()):
            raise ValueError("JAR integrity, version or source revision mismatch")


def verify_fabric(folder, record):
    commit, version = record["commit"], record["version"]
    config = json.loads(git("show", f"{commit}:gradle/fabric-targets.json"))
    if (not config["targets"] or config["targets"].keys() != record["targets"].keys()
            or record["fabricloader"] != config["loader"]
            or ("-dev." in version and not version.endswith(".g" + commit[:12]))):
        raise ValueError("Fabric checkpoint differs from the tagged revision")
    checksums = []
    for mc, target in config["targets"].items():
        item = record["targets"][mc]
        jar = folder / f"cleavetime-{version}-fabric-mc{mc}.jar"
        log = folder / f"gametest-mc{mc}.log"
        xml = folder / f"gametest-mc{mc}.xml"
        if (digest(jar) != item["jar_sha256"] or digest(log) != item["log_sha256"]
                or digest(xml) != item["xml_sha256"] or item["gametests"] <= 0
                or item["fabric_api"] != target["api"]):
            raise ValueError(f"Fabric checkpoint files differ from the Git tag for {mc}")
        with ZipFile(jar) as z:
            mod = json.loads(z.read("fabric.mod.json"))
            if (z.testzip() or mod["id"] != "cleavetime" or mod["version"] != version
                    or mod["depends"]["minecraft"] != mc
                    or mod["depends"]["fabricloader"] != ">=" + config["loader"]
                    or mod["depends"]["fabric-api"] != ">=" + target["api"]):
                raise ValueError(f"Fabric JAR metadata mismatch for {mc}")
        checksums.append(f"{item['jar_sha256']}  {jar.name}")
    if (folder / "SHA256SUMS.txt").read_text(encoding="utf-8").splitlines() != checksums:
        raise ValueError("Checksum list differs from the Git tag")
    print(f"Verified v{version} | Fabric | {len(checksums)} Minecraft versions")


def verify(tag):
    if not re.fullmatch(TAG, tag):
        raise ValueError("Expected a checkpoint tag")
    ref = "refs/tags/" + tag
    commit = git("rev-parse", "--verify", ref + "^{commit}")
    record = json.loads(git("for-each-ref", "--format=%(contents)", ref))
    folder = OUT / tag
    version = tag[1:]
    if (record != json.loads((folder / "record.json").read_bytes()) or
            record["commit"] != commit or record["version"] != version):
        raise ValueError("Checkpoint record differs from the Git tag")
    if record.get("loader") == "fabric":
        return verify_fabric(folder, record)
    if "targets" in record:
        targets = json.loads(git("show", f"{commit}:gradle/minecraft-targets.json"))["build"]
        if not targets or targets.keys() != record["targets"].keys():
            raise ValueError("Checkpoint does not cover the tagged Minecraft versions")
        checksums = []
        for mc, loader in targets.items():
            item = record["targets"][mc]
            if not re.fullmatch(r"\d+\.\d+(?:\.\d+)?", mc) or item["neoforge"] != loader:
                raise ValueError(f"Unexpected target: {mc}")
            jar = folder / f"cleavetime-{version}-mc{mc}.jar"
            log = folder / f"gametest-mc{mc}.log"
            if (item["jar_sha256"] != digest(jar) or item["log_sha256"] != digest(log) or
                    item["gametests"] <= 0 or
                    f"All {item['gametests']} required tests passed" not in log.read_text(encoding="utf-8", errors="replace")):
                raise ValueError(f"Checkpoint files differ from the Git tag for {mc}")
            inspect(jar, version, commit)
            checksums.append(f"{item['jar_sha256']}  {jar.name}")
        if (folder / "SHA256SUMS.txt").read_text(encoding="utf-8").splitlines() != checksums:
            raise ValueError("Checksum list differs from the Git tag")
        print(f"Verified {tag} | {len(targets)} Minecraft versions")
        return
    jar = folder / f"cleavetime-{version}.jar"
    if (record["jar_sha256"] != digest(jar) or
            record["log_sha256"] != digest(folder / "gametest.log")):
        raise ValueError("Checkpoint files differ from the Git tag")
    inspect(jar, version, commit)
    print(f"Verified {tag} | {record['gametests']} GameTests | {jar}")


def run_tests(tree, log, commit, cache):
    env = os.environ.copy()
    env.pop("MOD_CLASSES", None)
    cmd = ["gradlew.bat"] if os.name == "nt" else ["sh", "./gradlew"]
    if os.name == "nt":
        cmd[0] = str(tree / "gradlew.bat")
    cmd += ["--no-daemon", "--console=plain", "--max-workers=3", "-PcheckpointCommit=" + commit]
    if cache:
        # Reuse prepared Minecraft artifacts, never previously compiled mod classes.
        cache = cache.absolute()
        moddev = cache / "ritual050-build/moddev"
        target = tree / "build/moddev"
        shutil.copytree(moddev / "artifacts", target / "artifacts")
        shutil.copyfile(moddev / "minecraft_assets.properties", target / "minecraft_assets.properties")
        env["GRADLE_USER_HOME"] = str(cache / "gradle-home")
        env["CLEAVETIME_MAVEN_CACHE"] = str(cache / "version-cache/maven")
        cmd += ["--offline", "-I", "tools/cached.init.gradle", "-x", "createMinecraftArtifacts",
                "-x", "downloadAssets"]
    with log.open("wb") as out:
        for step in (["node", "concepts/rune-foundation/verify.mjs", "--selftest"],
                     cmd + ["runGameTestServer"]):
            result = subprocess.run(step, cwd=tree, env=env, stdout=out, stderr=subprocess.STDOUT)
            if result.returncode:
                raise RuntimeError(f"{step[0]} exited with {result.returncode}")
    output = log.read_text(encoding="utf-8", errors="replace")
    passed = re.search(r"All ([1-9]\d*) required tests passed", output)
    if not passed or "Rune foundation verified." not in output:
        raise ValueError("Missing successful GameTest or rune check")
    return int(passed[1]), output


def checkpoint(stable, cache):
    commit = git("rev-parse", "HEAD")
    base = tomllib.loads(git("show", f"{commit}:src/main/resources/{DESCRIPTOR}"))["mods"][0]["version"]
    if not re.fullmatch(r"\d+\.\d+\.\d+(-dev)?", base) or base.endswith("-dev") == stable:
        raise ValueError("Use X.Y.Z-dev for playtests. X.Y.Z requires --stable.")
    version = base if stable else base + ".g" + commit[:12]
    tag = "v" + version
    folder = OUT / tag
    if folder.exists() or git("tag", "--list", tag):
        raise ValueError(f"{tag} already exists. Use --verify {tag}.")
    dirty = git("status", "--porcelain")
    if stable and (dirty or git("branch", "--show-current") != "main"):
        raise ValueError("Stable builds require clean main")
    print(f"Building {tag} from {commit}. Uncommitted paths excluded: {len(dirty.splitlines())}", flush=True)
    OUT.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(dir=OUT) as work:
        tmp = Path(work)
        tree, result = tmp / "src", tmp / "result"
        git("archive", "--format=zip", "-o", str(tmp / "source.zip"), commit)
        with ZipFile(tmp / "source.zip") as z:
            z.extractall(tree)
        result.mkdir()
        log = result / "gametest.log"
        try:
            count, output = run_tests(tree, log, commit, cache)
            jar = tree / "build/libs" / f"cleavetime-{version}.jar"
            tested = tree / "build/checkpoint-world/mods" / jar.name
            inspect(jar, version, commit)
            if digest(jar) != digest(tested) or f"{version} (cleavetime)" not in output:
                raise ValueError("The server did not load the expected version")
        except Exception:
            if log.exists():
                failed = OUT / f"{tag}-{tmp.name}-failed.log"
                log.rename(failed)
                print(f"Build failed. Log: {failed}")
            raise
        record = dict(version=version, commit=commit, jar_sha256=digest(jar),
                      gametests=count, log_sha256=digest(log))
        jar.rename(result / jar.name)
        (result / "record.json").write_text(json.dumps(record, indent=2) + "\n", encoding="utf-8")
        result.rename(folder)
        # git tag refuses to overwrite an existing ref. Leave artifacts intact on a tagging failure.
        git("tag", "-a", tag, commit, "-F", str(folder / "record.json"))
    verify(tag)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--verify", metavar="TAG")
    mode.add_argument("--stable", action="store_true")
    parser.add_argument("--offline-cache", type=Path, help="local .tools folder with prepared dependencies")
    args = parser.parse_args()
    if args.verify:
        verify(args.verify)
    else:
        checkpoint(args.stable, args.offline_cache)
