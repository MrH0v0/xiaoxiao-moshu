"""Prepare version-specific Java and resource trees from the common mod sources."""
import argparse
import hashlib
import importlib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PACKAGE = Path("dev/cleavetime")
PARTS = ("gameplay", "models", "postfx", "render",
         "modern_game", "modern_models", "modern_tests", "modern_render")


def input_digest():
    """Identify the source set used by a multi-target run, including uncommitted changes."""
    files = [ROOT / name for name in ("build.gradle", "settings.gradle", "gradle.properties",
             "tools/port.py", "tools/compatibility.py", "tools/fabric_build.py",
             "gradle/minecraft-targets.json", "gradle/fabric-targets.json")]
    for directory in ("src", "tools/ports", "tools/fabric"):
        files.extend(p for p in (ROOT / directory).rglob("*") if p.is_file() and "__pycache__" not in p.parts)
    result = hashlib.sha256()
    for path in sorted(files):
        result.update(path.relative_to(ROOT).as_posix().encode() + b"\0")
        result.update(hashlib.sha256(path.read_bytes()).digest())
    return result.hexdigest()


def tree(folder):
    return {p.relative_to(folder).as_posix(): p.read_bytes() for p in folder.rglob("*") if p.is_file()}


def save(root, files):
    for path, data in files.items():
        dest = root / path
        if dest.is_file() and dest.read_bytes() == data:
            continue
        dest.parent.mkdir(parents=True, exist_ok=True)
        dest.write_bytes(data)
    # Only remove obsolete generated files within this target's private tree.
    for dest in root.rglob("*"):
        if dest.is_file() and dest.relative_to(root).as_posix() not in files:
            dest.unlink()


def prepare(minor, parts=PARTS, include_resources=True):
    java = tree(ROOT / "src/main/java" / PACKAGE)
    resources = tree(ROOT / "src/main/resources") if include_resources else {}
    sources = {path: data.decode("utf-8").replace("\r\n", "\n") for path, data in java.items()}
    for part in parts if minor >= 2 else ():
        if minor < 5 and part.startswith("modern_"):
            continue
        port = importlib.import_module("ports." + part)
        sources = {path: port.adapt(path, text, minor) for path, text in sources.items()}
        if hasattr(port, "resource"):
            resources = {name: value for path, data in resources.items()
                         for name, value in port.resource(path, data, minor).items()}
        for n in range(2, minor + 1):
            overlay = ROOT / "src/ports" / part / str(n)
            for path, data in tree(overlay / "java" / PACKAGE).items():
                sources[path] = data.decode("utf-8").replace("\r\n", "\n")
            if include_resources:
                resources.update(tree(overlay / "resources"))
        if hasattr(port, "finalize"):
            port.finalize(sources, resources, minor)
    return sources, resources


def generate(minor, output, parts=PARTS, include_resources=True):
    sources, resources = prepare(minor, parts, include_resources)
    save(output / "java" / PACKAGE, {k: v.encode("utf-8") for k, v in sources.items()})
    if include_resources:
        save(output / "resources", resources)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("minor", type=int, choices=range(2, 12))
    minor = parser.parse_args().minor
    generate(minor, ROOT / f"build/mc1.21.{minor}/generated/port")
