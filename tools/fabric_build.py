"""Build Fabric JARs and run the common GameTests through Fabric Loader. No publication."""
import argparse
import json
from pathlib import Path
import shutil
import sys
import tempfile
import traceback

from fabric.build import OUT, compile_mod, compile_tools, prepare_mappings
from fabric.dependencies import Dependencies, digest
from fabric.generate import TARGETS
from fabric.verify import gametest, verify_jar
from port import ROOT, input_digest


def check(mc, offline, test, tool, output):
    report = output / f"mc{mc}.json"
    log = output / f"mc{mc}.build.log"
    row = dict(minecraft=mc, fabricloader=TARGETS["loader"], api=TARGETS["targets"][mc]["api"],
               task="gametest" if test else "package")
    report.unlink(missing_ok=True)
    with log.open("wb") as stream:
        try:
            deps = Dependencies(mc, offline, test)
            mapped = prepare_mappings(mc, deps, tool, stream, test)
            with tempfile.TemporaryDirectory(dir=output, prefix="mc" + mc + "-") as folder:
                work = Path(folder)
                jar, cases = compile_mod(mc, work, mapped, deps, tool, stream)
                meta = verify_jar(jar, mc)
                sha = digest(jar)
                if test:
                    row["tests"] = gametest(jar, cases, mc, meta["version"], deps, mapped, work,
                                            output / f"mc{mc}.log")
                dest = output / "jars" / jar.name
                dest.parent.mkdir(exist_ok=True)
                shutil.copyfile(jar, dest)
                if digest(dest) != sha:
                    raise ValueError(f"Copy differs from the tested JAR: {dest}")
                row.update(jar=dest.relative_to(ROOT).as_posix(), sha256=sha)
        except Exception as exc:
            stream.write(traceback.format_exc().encode("utf8"))
            row["error"] = f"{type(exc).__name__}: {str(exc)[:240]} (see {log})"
    report.write_text(json.dumps(row, indent=2) + "\n", encoding="utf8")
    return row


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--offline", action="store_true", help="require locally cached, verified dependencies")
    parser.add_argument("--package-only", action="store_true", help="build without replacing tested JARs or reports")
    parser.add_argument("versions", nargs="*", help="Minecraft versions, e.g. 1.21 1.21.4 (default: all)")
    args = parser.parse_args()
    targets = TARGETS["targets"]
    if not args.versions and targets.keys() != json.loads((ROOT / "gradle/minecraft-targets.json").read_bytes())["build"].keys():
        parser.error("The NeoForge and Fabric version lists have diverged")
    if unknown := set(args.versions) - targets.keys():
        parser.error(f"Unknown versions: {sorted(unknown)}")
    output = OUT / "packages" if args.package_only else OUT
    output.mkdir(parents=True, exist_ok=True)
    before = input_digest()
    with (output / "toolchain.log").open("wb") as log:
        tool = compile_tools(args.offline, log)
    failed = False
    for mc in args.versions or targets:
        print(f"Checking Minecraft {mc} / Fabric {targets[mc]['api']} ...", flush=True)
        result = check(mc, args.offline, not args.package_only, tool, output)
        if "error" in result:
            print(result["error"], file=sys.stderr, flush=True)
            failed = True
        else:
            status = "package only" if args.package_only else f"{result['tests']} GameTests passed"
            print(f"{mc} | {status} | {result['jar']}", flush=True)
    if before != input_digest():
        print("Sources changed during this run. Rebuild the affected set before distribution.", file=sys.stderr)
        return 1
    return int(failed)


if __name__ == "__main__":
    raise SystemExit(main())
