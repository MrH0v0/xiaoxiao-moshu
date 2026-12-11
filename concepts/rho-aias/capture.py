"""Render the development JAR in a hidden LWJGL context. No game client or server is started."""
from pathlib import Path
import argparse
import os
import re
import subprocess
import sys
from PIL import Image

here = Path(__file__).resolve().parent
root = here.parents[1]
java = Path(os.environ["APPDATA"]) / ".minecraft/runtime/java-runtime-delta/bin"
parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument("--jar",type=Path,default=root/"build/libs/cleavetime-0.5.0-rho-aias-petals.jar")
parser.add_argument("--stills",action="store_true")
parser.add_argument("--measure-layers",action="store_true",help="measure each bright silhouette in the same orthographic side view")
parser.add_argument("--elevation",type=float,help="caster's aim above the horizon, in degrees")
parser.add_argument("--cache",type=Path,default=root/".tools")
args=parser.parse_args()
cache=args.cache.resolve()
stage = root / "build/rho-aias-petals"
if args.elevation is not None:
    if not -89 <= args.elevation <= 89:
        parser.error("elevation must be between -89 and 89 degrees")
    stage = stage / f"elevation-{args.elevation:g}"
stage.mkdir(parents=True,exist_ok=True)
jar=args.jar.resolve(strict=True)
build_args = (cache / "gesture-javac.args").read_text(encoding="utf-8-sig")
deps = os.pathsep.join(p for p in re.search(r'"-classpath"\s+"([^"]+)"',build_args)[1].split(os.pathsep) if p.endswith(".jar"))
minecraft=cache/"ritual050-build/moddev/artifacts/neoforge-21.1.268.jar"
classpath = os.pathsep.join([str(stage), str(jar), str(minecraft), deps])
vanilla = cache / "ritual050-build/moddev/artifacts/neoforge-21.1.268-client-extra-aka-minecraft-resources.jar"

def run(exe, args):
    argfile = stage / ("capture-" + exe + ".args")
    # The Windows java launcher reads @files using the system code page.
    encoding="mbcs" if os.name=="nt" and exe=="java" else "utf8"
    argfile.write_text("\n".join('"'+str(arg).replace(os.sep, "/")+'"' for arg in args), encoding=encoding)
    result = subprocess.run([str(java / (exe + ".exe")), "@" + str(argfile)], cwd=stage, capture_output=True)
    if result.stderr:
        print(result.stderr.decode("utf8", errors="replace").strip(), file=sys.stderr)
    if result.returncode:
        print(result.stdout.decode("utf8", errors="replace")[-1800:], file=sys.stderr)
        raise SystemExit(result.returncode)
    return result.stdout.decode("utf8",errors="replace")

run("javac", ["-proc:none", "-cp", classpath, "-d", stage, here / "WardCapture.java"])
stills = args.stills
aim=[] if args.elevation is None else [f"-Dward.capture.elevation={args.elevation}"]
mode = ["measure"] if args.measure_layers else ["stills"] if stills else []
output=run("java", [*aim, "-Djava.awt.headless=true", "-Xmx512m", "-XX:ActiveProcessorCount=3",
    "-Dorg.lwjgl.librarypath=" + str(cache / "space-cut/preview/natives"),
    "-cp", classpath, "WardCapture", stage, vanilla, jar] + mode)
if args.measure_layers:
    print(output.strip())
    raise SystemExit(0)
for shot, name in enumerate(["rear", "side", "caster"]):
    raw = (stage / f"view-{shot}.rgb").read_bytes()
    image = Image.frombytes("RGB",(960,540),raw).transpose(Image.Transpose.FLIP_TOP_BOTTOM)
    image.save(stage / f"rho-aias-petals-{name}.png", optimize=True)
if not stills:
    sequence = stage / "film.txt"
    sequence.write_text("\n".join(f"file 'shot-{i}.mp4'" for i in range(3)), encoding="utf8")
    subprocess.run(["ffmpeg","-nostdin","-loglevel","error","-y","-f","concat","-safe","0","-i",str(sequence),
                    "-c","copy","-movflags","+faststart",str(stage / "rho-aias-petals.mp4")],check=True)
