"""Apply Minecraft version ports first, then replace loader-specific integration points."""
import importlib
import json
import re
import tomllib

import port
from fabric import audit

TARGETS = json.loads((port.ROOT / "gradle/fabric-targets.json").read_bytes())
PARTS = ("common", "gameplay", "models", "render", "tests")
REVISION = "$Format:%H$"  # Expanded by git archive only, never by a working-tree build.


def clean(text):
    text = re.sub(r"^import net\.neoforged\.(?:bus\.api\.(?:EventPriority|SubscribeEvent)|api\.distmarker\.Dist|fml\.common\.(?:EventBusSubscriber|Mod));\n", "", text, flags=re.M)
    text = re.sub(r'@(?:net\.neoforged\.[\w.]+\.)?(?:EventBusSubscriber|SubscribeEvent|Mod)\b(?:\([^)]*\))?[ \t]*', '', text)
    return text


def prepare(mc):
    target = TARGETS["targets"][mc]
    minor = 0 if mc == "1.21" else int(mc.split(".")[-1])
    sources, resources = port.prepare(minor)
    for key, data in port.tree(port.ROOT / "src/caps/shared/java" / port.PACKAGE).items():
        sources[key] = data.decode("utf8").replace("\r\n", "\n")
    handlers = audit.bindings(sources)
    meta = tomllib.loads(resources.pop("META-INF/neoforge.mods.toml").decode())["mods"][0]
    # Fabric supplies the appropriate resource and data pack versions per side.
    resources.pop("pack.mcmeta", None)
    mixins = json.loads(resources.pop("cleavetime.mixins.json"))
    mixins["plugin"] = "dev.cleavetime.caps.CapPlugin"
    for part in PARTS:
        folder = port.ROOT / "src/fabric" / ("main" if part == "common" else part)
        for key, body in port.tree(folder / "java" / port.PACKAGE).items():
            sources[key] = body.decode("utf-8").replace("\r\n", "\n")
        resources.update(port.tree(folder / "resources"))
        mod = importlib.import_module("fabric." + part)
        result = mod.apply(sources, resources, minor, mixins)
        if part == "tests":
            tests, cases = result
    sources = {k: clean(v) for k, v in sources.items()}
    audit.check(handlers, sources)
    version = meta["version"]
    if not re.fullmatch(r"[0-9a-f]{40}", REVISION):
        version += "-local"
    elif version.endswith("-dev"):
        version += ".g" + REVISION[:12]
    desc = dict(schemaVersion=1, id=meta["modId"], name=meta["displayName"], version=version,
                environment="*", license="LicenseRef-All-Rights-Reserved",
                entrypoints={"main": ["dev.cleavetime.CleaveTime"], "client": ["dev.cleavetime.fabric.FabricClient"],
                             "fabric-gametest": tests},
                mixins=["cleavetime.mixins.json"],
                depends={"minecraft": mc, "java": ">=21", "fabricloader": ">="+TARGETS["loader"], "fabric-api": ">="+target["api"]})
    resources["fabric.mod.json"] = json.dumps(desc, indent=2).encode()
    resources["cleavetime.mixins.json"] = json.dumps(mixins, indent=2).encode()
    return sources, resources, cases
