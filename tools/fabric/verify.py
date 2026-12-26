"""Check the packed mod, then prove the production loader ran each common GameTest once."""
from collections import Counter
import json
from pathlib import Path
import re
import shutil
import xml.etree.ElementTree as ET
from zipfile import ZipFile

import port
from fabric.build import classpath, jdk, run
from fabric.dependencies import digest
from fabric.generate import TARGETS


def verify_jar(jar, mc):
    with ZipFile(jar) as mod:
        names = set(mod.namelist())
        if len(names) != len(mod.namelist()) or mod.testzip() or "META-INF/neoforge.mods.toml" in names:
            raise ValueError("Malformed or mixed-loader JAR")
        meta = json.loads(mod.read("fabric.mod.json"))
        depends = {"minecraft": mc, "fabricloader": ">=" + TARGETS["loader"], "java": ">=21",
                   "fabric-api": ">=" + TARGETS["targets"][mc]["api"]}
        if meta["id"] != "cleavetime" or meta["depends"] != depends or meta["environment"] != "*":
            raise ValueError(f"Wrong Fabric target {meta}")
        if not mod.read(meta["accessWidener"]).startswith(b"accessWidener v2 intermediary\n"):
            raise ValueError("Missing production access widener")
        for path in names:
            if path.endswith(".class") and (not path.startswith("dev/cleavetime/") or
                                            b"net/neoforged/" in mod.read(path)):
                raise ValueError("Unexpected dependency or NeoForge reference: " + path)
        for entries in meta["entrypoints"].values():
            for name in entries:
                mod.getinfo(name.replace(".", "/") + ".class")
        for path in meta["mixins"]:
            config = json.loads(mod.read(path))
            if not config["required"] or config["injectors"]["defaultRequire"] != 1:
                raise ValueError("Required injections disabled")
            for side in ("mixins", "server", "client"):
                for name in config.get(side, []):
                    mod.getinfo((config["package"] + "." + name).replace(".", "/") + ".class")

        # Art, audio, structures and attribution must survive platform adaptation intact.
        shared = port.ROOT / "src/main/resources"
        for file in shared.rglob("*"):
            if file.is_file() and file.suffix in {".ogg", ".png", ".nbt", ".txt"}:
                path = file.relative_to(shared).as_posix()
                if file.read_bytes() != mod.read(path):
                    raise ValueError("Changed shared asset: " + path)
        base = "assets/cleavetime/"
        models = base + "models/item/"
        metal = json.loads(mod.read(models + "vault_base.json"))["textures"]["metal"]
        sprite = mod.read(base + "textures/" + metal.removeprefix("cleavetime:") + ".png")
        if any(int.from_bytes(sprite[i:i+4], "big") % 16 for i in (16, 20)):
            raise ValueError("Vault texture would reduce atlas mip levels")
        enum = (port.ROOT / "src/main/java/dev/cleavetime/vault/VaultTreasure.java").read_text("utf8")
        treasures = {t.strip().lower() for t in enum.split("enum VaultTreasure {")[1].split(";")[0].split(",")}
        items = {Path(k).stem: data["treasure"] for k in names
                 if k.startswith(models + "vault_") and k.endswith(".json")
                 and "treasure" in (data := json.loads(mod.read(k)))}
        if items != {"vault_" + t: t for t in treasures}:
            raise ValueError("Treasure models do not match the common registry")
        if mc not in ("1.21", "1.21.1", "1.21.2", "1.21.3"):
            for item in items:
                definition = json.loads(mod.read(base + "items/" + item + ".json"))
                if definition["model"].get("model") != "cleavetime:item/" + item:
                    raise ValueError("Incorrect item model: " + item)
        return meta


def check_report(xml, log, cases, mc, version):
    target = TARGETS["targets"][mc]
    for text in (f"Loading Minecraft {mc} with Fabric Loader {TARGETS['loader']}",
                 "- cleavetime " + version, "- fabric-api " + target["api"],
                 "- fabric-gametest-api-v1 " + target["test"]):
        if not re.search(re.escape(text) + r"\s*$", log, re.M):
            raise ValueError("Missing runtime identity: " + text)
    tests = ET.parse(xml).findall(".//testcase")
    failed = [t.attrib["name"] for t in tests if len(t)]
    if failed:
        raise ValueError(f"Failed or skipped GameTests: {failed}")
    expected = Counter(".".join(test.split(".")[-2:]).lower() for test in cases)
    actual = Counter(t.attrib["name"].removeprefix("cleavetime:") for t in tests)
    if actual["minecraft:always_pass"] == 1:
        del actual["minecraft:always_pass"]
    if not expected or actual != expected or len(expected) != len(cases):
        raise ValueError(f"Missing {expected-actual}, unexpected {actual-expected}")
    started = re.findall(r"(\d+) tests are now running", log)
    passed = re.findall(r"All (\d+) required tests passed", log)
    if started != [str(len(tests))] or started != passed:
        raise ValueError("Incomplete GameTest run")
    return len(expected)


def gametest(jar, cases, mc, version, deps, mapped, work, report):
    game = work / "game"
    mods = game / "mods"
    mods.mkdir(parents=True)
    (game / "server.properties").touch()
    installed = {p.name: digest(p) for p in (jar, deps.api, deps.runner)}
    for path in (jar, deps.api, deps.runner):
        shutil.copyfile(path, mods / path.name)
    cp = classpath([mapped / "server.jar", deps.intermediary, *deps.runtime])
    xml = report.with_suffix(".xml")
    xml.unlink(missing_ok=True)
    with report.open("wb") as log:
        run([jdk("java"), "-Xms64m", "-Xmx1220m", "-XX:ActiveProcessorCount=3", "-Dfile.encoding=UTF-8",
             "-Duser.language=en", "-Dfabric.gameMappingNamespace=intermediary",
             "-Dfabric.gameJarPath=" + str(mapped / "server.jar"), "-Dfabric-api.gametest",
             "-Dfabric-api.gametest.report-file=" + str(xml), "-Dfabric.log.disableAnsi=true",
             "-cp", cp, "net.fabricmc.loader.impl.launch.knot.KnotServer", "nogui"], log, cwd=game)
    if {f.name: digest(f) for f in mods.glob("*.jar")} != installed:
        raise ValueError("GameTest mod directory differs from the packaged inputs")
    return check_report(xml, report.read_text("utf8", errors="replace"), cases, mc, version)
