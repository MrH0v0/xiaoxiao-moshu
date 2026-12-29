"""Run local version checks on one or both loaders. Never tag or publish."""
import argparse
from io import BytesIO
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tomllib
from zipfile import BadZipFile, ZipFile

from checkpoint import DESCRIPTOR, ROOT, digest, inspect
from port import input_digest


TARGETS = json.loads((ROOT / "gradle/minecraft-targets.json").read_bytes())
OUT = ROOT / "build/compatibility"


# Independent save/display order. Do not infer the old prefix from the enum under test.
LEGACY_TREASURES = """silverwing tidefork eclipse shellcrescent sunspire blue_lotus
firewing star_ring ivory_fork sun_lotus nightfin skyneedle
jade_ring crimson_fork ripple dawnwing duskspire golden_crescent
jade_lotus frostspire moon_ring azurewing sunfork bloodfin""".split()
NEW_TREASURES = "merodach dainsleif durandal harpe vajra caladbolg".split()


def verify_treasures(z, minor):
    expected = LEGACY_TREASURES + NEW_TREASURES
    enum = (ROOT / "src/main/java/dev/cleavetime/vault/VaultTreasure.java").read_text("utf8")
    order = [s.strip().lower() for s in enum.split("enum VaultTreasure {")[1].split(";")[0].split(",")]
    if order != expected:
        raise ValueError("Vault catalogue IDs or numbering changed")
    base = "assets/cleavetime/"
    models = {Path(k).stem: model["treasure"] for k in z.namelist()
              if k.startswith(base + "models/item/vault_") and k.endswith(".json")
              and "treasure" in (model := json.loads(z.read(k)))}
    if models != {"vault_" + t: t for t in expected}:
        raise ValueError("Vault models must match each registered treasure by ID")
    ids = ["cleavetime:vault_" + t for t in expected]
    swords = json.loads(z.read("data/minecraft/tags/item/swords.json"))["values"]
    unlock = json.loads(z.read("data/cleavetime/advancement/recipes/vault.json"))["rewards"]["recipes"]
    if [i for i in swords if i.startswith("cleavetime:vault_")] != ids or unlock != ids:
        raise ValueError("Vault sword tag or diamond recipe unlocks out of sync")
    languages = [json.loads(z.read(base + "lang/" + lang + ".json")) for lang in ("zh_cn", "en_us")]
    pairs = set()
    for item in models:
        if minor >= 4:
            definition = json.loads(z.read(base + "items/" + item + ".json"))
            if definition["model"].get("model") != f"cleavetime:item/{item}":
                raise ValueError(f"Incorrect item model for {item}")
        for table in languages:
            if not all(table.get(prefix + ".cleavetime." + item) for prefix in ("item", "tooltip")):
                raise ValueError(f"Untranslated treasure {item}")
        recipe = json.loads(z.read("data/cleavetime/recipe/" + item + ".json"))
        if recipe["result"] != {"id": "cleavetime:" + item, "count": 1} or recipe["pattern"] != ["ADC", "GD ", " S "]:
            raise ValueError(f"Invalid treasure craft {item}")
        key = recipe["key"] if minor >= 2 else {k: v["item"] for k, v in recipe["key"].items()}
        pair = key["A"], key["C"]
        if pair in pairs or key != dict(A=pair[0], C=pair[1], D="minecraft:diamond", G="minecraft:gold_ingot", S="minecraft:stick"):
            raise ValueError(f"Duplicate or invalid treasure ingredients for {item}")
        pairs.add(pair)


def verify_jar(mc, loader, log, *, commit=None):
    base = tomllib.loads((ROOT / "src/main/resources" / DESCRIPTOR).read_text(encoding="utf-8"))
    version = base["mods"][0]["version"]
    if commit is None:
        version += "-local"
    elif version.endswith("-dev"):
        version += ".g" + commit[:12]
    build = ROOT / "build" / ("mc" + mc)
    jar = build / "libs" / f"cleavetime-{version}-mc{mc}.jar"
    installed = list((build / "gametest" / version / "mods").glob("*.jar"))
    inspect(jar, version, commit or "local")
    # NeoForge 21.0 omits the mod list. Check a mod-specific test batch there
    # and verify the sole installed JAR by content on every loader.
    identity = "Running test batch 'cleavetime_vault:" if mc == "1.21" else f"{version} (cleavetime)"
    if identity not in log:
        raise ValueError("Unexpected mod version on the GameTest server")
    sha = digest(jar)
    if len(installed) != 1 or digest(installed[0]) != sha:
        raise ValueError("GameTest must load exactly the packaged JAR")
    with ZipFile(jar) as z:
        meta = tomllib.loads(z.read(DESCRIPTOR).decode())
        ranges = {d["modId"]: d["versionRange"] for d in meta["dependencies"]["cleavetime"]
                  if d["type"] == "required" and d["side"] == "BOTH"}
        major, minor, _ = loader.split(".")
        if ranges.get("minecraft") != f"[{mc}]" or ranges.get("neoforge") != f"[{loader},{major}.{int(minor)+1})":
            raise ValueError(f"Incorrect dependency ranges: {ranges}")
        configs = {entry["config"] for entry in meta["mixins"]}
        legacy = "cleavetime.1.21.mixins.json"
        if "cleavetime.mixins.json" not in configs or (legacy in configs) != (mc == "1.21"):
            raise ValueError(f"Incorrect mixins for {mc}: {configs}")
        if (legacy in z.namelist()) != (mc == "1.21"):
            raise ValueError("1.21 cooldown mixin resources do not match target")
        shield = "cleavetime.twilightforest.mixins.json"
        if (shield in configs) != (mc == "1.21.1") or (shield in z.namelist()) != (mc == "1.21.1"):
            raise ValueError("Twilight Forest mixin registration does not match target")
        if any("cataclysm" in name for name in [*configs, *z.namelist()]):
            raise ValueError("Unexpected boss-specific damage adapter")
        z.getinfo("dev/cleavetime/combat/CapGuard.class")
        z.getinfo("dev/cleavetime/combat/NeoEventGuard.class")
        entries = json.loads(z.read("META-INF/jarjar/metadata.json"))["jars"]
        [caps] = [entry for entry in entries if entry["identifier"]["artifact"] == "cleavetime-caps"]
        with ZipFile(BytesIO(z.read(caps["path"]))) as service:
            api = "transformation.ClassProcessorProvider" if int(minor) >= 9 else "coremod.ICoreMod"
            provider = service.read("META-INF/services/net.neoforged.neoforgespi." + api).decode().strip()
            service.getinfo(provider.replace(".", "/") + ".class")
            for name in ("EventCaps", "WindowCaps", "CapTargets"):
                service.getinfo("dev/cleavetime/caps/" + name + ".class")
        verify_treasures(z, int(minor))
        if int(minor) >= 5:
            z.getinfo("dev/cleavetime/check/RegisteredGameTests.class")
        for name in configs:
            config = json.loads(z.read(name))
            for key in ("mixins", "client", "server"):
                for name in config.get(key, []):
                    z.getinfo((config["package"] + "." + name).replace(".", "/") + ".class")
    expected = sum(len(re.findall(r"@GameTest\s*\(", f.read_text(encoding="utf-8")))
                   for tree in ("main", "mc" + mc) for f in (ROOT / "src" / tree / "java").rglob("*.java"))
    started = re.findall(r"(\d+) tests are now running", log)
    passed = re.findall(r"All (\d+) required tests passed", log)
    if not expected or started != [str(expected)] or passed != started:
        raise ValueError(f"Expected {expected} required GameTests, see server log")
    if not re.search(rf"NeoForge mod loading, version {re.escape(loader)}, for MC {re.escape(mc)}\s*$", log, re.M):
        raise ValueError("Unexpected runtime version")
    return dict(tests=expected, jar=jar.relative_to(ROOT).as_posix(), sha256=sha)


def collect(row):
    jar = ROOT / row["jar"]
    folder = OUT / "jars"
    folder.mkdir(parents=True, exist_ok=True)
    copy = folder / jar.name
    shutil.copyfile(jar, copy)
    if digest(copy) != row["sha256"]:
        raise ValueError(f"Copied JAR differs from tested artifact: {copy}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--loader", choices=("neoforge", "fabric", "both"), default="neoforge")
    parser.add_argument("--probe", action="store_true", help="check compilation only, without replacing GameTest reports")
    parser.add_argument("--offline", action="store_true", help="use populated Gradle caches")
    parser.add_argument("versions", nargs="*", help="default: all supported versions")
    args = parser.parse_args()
    targets = TARGETS["build"]
    if unknown := set(args.versions) - targets.keys():
        parser.error(f"Unsupported: {sorted(unknown)}. Choose from {list(targets)}")

    if args.loader == "neoforge":
        return neoforge(args, targets)
    fabric = [sys.executable, "-B", "tools/fabric_build.py"]
    if args.offline:
        fabric.append("--offline")
    if args.probe:
        fabric.append("--package-only")
    if args.loader == "fabric":
        return subprocess.call(fabric + args.versions, cwd=ROOT)

    versions = args.versions or list(targets)
    result = OUT / ("matrix.json" if set(versions) == targets.keys() else "matrix-partial.json")
    if not args.probe:
        result.unlink(missing_ok=True)
    before = input_digest()
    status = neoforge(args, targets)
    fabric_status = subprocess.call(fabric + args.versions, cwd=ROOT)
    if input_digest() != before:
        print("Sources changed during the combined run. Recheck this set before distribution.", file=sys.stderr)
        return 1
    if status or fabric_status or args.probe:
        return status or fabric_status
    rows = []
    for mc in versions:
        records = [json.loads((folder / f"mc{mc}.json").read_bytes()) for folder in (OUT, OUT / "fabric")]
        for record in records:
            jar = ROOT / record["jar"]
            if digest(jar) != record["sha256"] or record["minecraft"] != mc:
                raise ValueError(f"Changed output for {mc}: {jar}")
        if records[0]["tests"] != records[1]["tests"]:
            raise ValueError(f"Different GameTest coverage for {mc}")
        rows.extend(records)
    result.write_text(json.dumps(dict(inputs=before, builds=rows), indent=2) + "\n", encoding="utf8")
    print(f"Verified {len(rows)} JARs: {result}")
    return 0


def neoforge(args, targets):
    output = OUT / "compile" if args.probe else OUT
    output.mkdir(parents=True, exist_ok=True)
    env = os.environ.copy()
    env.pop("MOD_CLASSES", None)
    wrapper = [str(ROOT / "gradlew.bat")] if os.name == "nt" else ["sh", "./gradlew"]
    command = wrapper + ["--no-daemon", "--console=plain", "--max-workers=3"]
    if args.offline:
        command.append("--offline")
    task = "compileJava" if args.probe else "runGameTestServer"
    failed = False
    for mc in args.versions or targets:
        row = dict(minecraft=mc, neoforge=targets[mc], task=task)
        path = output / f"mc{mc}.log"
        print(f"Checking Minecraft {mc} / NeoForge {targets[mc]} ...", flush=True)
        report = path.with_suffix(".json")
        report.unlink(missing_ok=True)
        with path.open("wb") as stream:
            result = subprocess.run(command + ["-PminecraftVersion=" + mc, task], cwd=ROOT,
                                    env=env, stdout=stream, stderr=subprocess.STDOUT)
        log = path.read_text(encoding="utf-8", errors="replace")
        row["exit_code"] = result.returncode
        if args.probe:
            # Gradle repeats the same javac diagnostics indented in the failure summary.
            files = re.findall(r"^(\S[^\r\n]*?\.java):\d+: (?:error|错误):", log, re.M)
            if files:
                row.update(javac_errors=len(files), affected_files=len(set(files)))
        try:
            if result.returncode or "BUILD SUCCESSFUL" not in log:
                raise ValueError(f"Gradle failed, see {path}")
            if not args.probe:
                row.update(verify_jar(mc, targets[mc], log))
                collect(row)
        except (KeyError, ValueError, OSError, BadZipFile) as exc:
            row["error"] = str(exc)
            failed = True
        report.write_text(json.dumps(row, indent=2) + "\n", encoding="utf-8")
        print(row.get("error") or ("Compiled only" if args.probe else f"{row['tests']} tests passed | {row['jar']}"),
              flush=True)
    return int(failed)


if __name__ == "__main__":
    raise SystemExit(main())
