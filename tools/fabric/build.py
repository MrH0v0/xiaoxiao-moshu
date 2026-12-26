"""Compile the shared Mojang-named sources, then remap the mod to Fabric intermediary."""
import hashlib
import io
import json
import os
from pathlib import Path
import subprocess
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

import port
from fabric.access import widen
from fabric.dependencies import digest, toolchain
from fabric.generate import TARGETS, prepare


OUT = port.ROOT / "build/compatibility/fabric"
SOURCE = Path(__file__).parent / "java/FabricTools.java"


def jdk(executable):
    home = os.environ.get("JAVA_HOME")
    if os.name == "nt":
        executable += ".exe"
    return str(Path(home) / "bin" / executable) if home else executable


def classpath(paths):
    return os.pathsep.join(map(str, paths))


def run(command, log, cwd=port.ROOT, timeout=240):
    env = os.environ.copy()
    for key in ("MOD_CLASSES", "JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS", "CLASSPATH"):
        env.pop(key, None)
    log.flush()
    subprocess.run(list(map(str, command)), cwd=cwd, env=env, check=True, stdout=log,
                   stderr=subprocess.STDOUT, timeout=timeout)


def compile_tools(offline, log):
    remapper = toolchain(offline)
    classes = OUT / "tool" / digest(SOURCE)[:16]
    classes.mkdir(parents=True, exist_ok=True)
    run([jdk("javac"), "-J-XX:ActiveProcessorCount=3", "-proc:none", "--release", "21",
         "-encoding", "UTF-8", "-cp", remapper, "-d", classes, SOURCE], log)
    return [jdk("java"), "-Xmx1152m", "-XX:ActiveProcessorCount=3", "-Dfile.encoding=UTF-8",
            "-cp", classpath([remapper, classes]), "FabricTools"]


def merge_api(api, target):
    # Fabric API is a jar-in-jar distribution. Expose nested classes to javac only.
    with ZipFile(target, "w") as dest:
        def copy(src):
            for name in src.namelist():
                if name.startswith("META-INF/jars/") and name.endswith(".jar"):
                    with ZipFile(io.BytesIO(src.read(name))) as nested:
                        copy(nested)
                elif name.endswith(".class") and name not in dest.NameToInfo:
                    dest.writestr(name, src.read(name))
        with ZipFile(api) as src:
            copy(src)


def mod_mappings(full, target):
    # Keep inherited method names from their actual owner. A missing intermediary
    # entry filled with its obfuscated name would override that inherited mapping.
    with full.open(encoding="utf8") as src, target.open("w", encoding="utf8", newline="\n") as out:
        for line in src:
            if line.startswith(("\tm\t", "\tf\t")):
                row = line.split("\t")
                if row[3] == row[4]:
                    continue
            out.write(line)


def remap_server(deps, work, tool, log):
    original = work / "vanilla.jar"
    with ZipFile(deps.server) as src:
        sha, _, filename = src.read("META-INF/versions.list").decode().strip().split("\t")
        original.write_bytes(src.read("META-INF/versions/" + filename))
    if digest(original) != sha:
        raise ValueError("Invalid server archive")
    server = work / "server.jar"
    run([*tool, "remap", original, server, work / "obf.tiny", "official", "intermediary"], log)
    with ZipFile(original) as src, ZipFile(server, "a", ZIP_DEFLATED, compresslevel=1) as dest:
        for name in src.namelist():
            if name != "META-INF/MANIFEST.MF" and not name.endswith((".class", ".RSA", ".SF", ".DSA", "/")):
                dest.writestr(name, src.read(name))
    original.unlink()


def prepare_mappings(mc, deps, tool, log, test):
    # Only dependency artifacts are cached. Mod classes and resources always start empty.
    signature = hashlib.sha256(json.dumps([TARGETS["targets"][mc], TARGETS["remapperSha256"],
            digest(SOURCE), digest(Path(__file__))], sort_keys=True).encode()).hexdigest()
    work = OUT / "mappings" / mc / signature[:16]
    work.mkdir(parents=True, exist_ok=True)
    stamp = work / "inputs.json"
    cached = json.loads(stamp.read_bytes()) if stamp.exists() else {}
    expected = ["obf.tiny", "full.tiny", "mod.tiny", "mc.jar", "api.jar"]
    if test:
        expected.append("server.jar")

    def valid(name):
        return name in cached and (work / name).is_file() and digest(work / name) == cached[name]

    if not all(valid(k) for k in expected[:5]):
        with ZipFile(deps.intermediary) as z:
            (work / "obf.tiny").write_bytes(z.read("mappings/mappings.tiny"))
        run([*tool, "names", work / "obf.tiny", work / "full.tiny", deps.mappings], log)
        mod_mappings(work / "full.tiny", work / "mod.tiny")
        merge_api(deps.api, work / "nested.jar")
        for src, dest, namespace in [(work / "nested.jar", "api.jar", "intermediary"),
                                      (deps.client, "mc.jar", "official")]:
            run([*tool, "remap", src, work / dest, work / "full.tiny", namespace, "named"], log)
        (work / "nested.jar").unlink()
    if test and not valid("server.jar"):
        remap_server(deps, work, tool, log)
    cached.update({k: digest(work / k) for k in expected})
    stamp.write_text(json.dumps(cached, indent=2), encoding="utf8")
    return work


def compile_mod(mc, work, mapped, deps, tool, log):
    minor = 0 if mc == "1.21" else int(mc.split(".")[-1])
    sources, resources, cases = prepare(mc)
    dev, prod = widen(mapped / "full.tiny", minor)
    (work / "named.aw").write_bytes(dev)
    run([*tool, "widen", mapped / "mc.jar", work / "access.jar", work / "named.aw"], log)
    java = work / "sources" / port.PACKAGE
    port.save(java, {key: text.encode("utf8") for key, text in sources.items()})
    cp = [work / "access.jar", mapped / "mc.jar", mapped / "api.jar", deps.extras(work),
          *deps.runtime, *deps.annotations]
    args = ["-proc:none", "--release", "21", "-encoding", "UTF-8", "-classpath", classpath(cp),
            "-d", work / "classes", *sorted(java.rglob("*.java"))]
    argfile = work / "javac.args"
    argfile.write_text("".join('"' + str(a).replace("\\", "/") + '"\n' for a in args), encoding="utf8")
    run([jdk("javac"), "-J-Xmx832m", "-J-XX:ActiveProcessorCount=3", "-J-Dfile.encoding=UTF-8",
         "-J-Duser.language=en", "@" + str(argfile)], log)
    run([*tool, "remap", work / "classes", work / "prod.jar", mapped / "mod.tiny", "named",
         "intermediary", mapped / "mc.jar", mapped / "api.jar"], log)
    meta = json.loads(resources["fabric.mod.json"])
    meta["accessWidener"] = "cleavetime.accesswidener"
    resources["fabric.mod.json"] = json.dumps(meta, indent=2).encode()
    resources[meta["accessWidener"]] = prod
    jar = work / f"cleavetime-{meta['version']}-fabric-mc{mc}.jar"
    with ZipFile(work / "prod.jar") as compiled, ZipFile(jar, "w") as out:
        for name in sorted(compiled.namelist()):
            out.writestr(ZipInfo(name), compiled.read(name), ZIP_DEFLATED, compresslevel=4)
        for name, data in sorted(resources.items()):
            out.writestr(ZipInfo(name), data, ZIP_DEFLATED, compresslevel=4)
    return jar, cases
