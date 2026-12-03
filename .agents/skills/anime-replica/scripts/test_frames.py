"""Offline black-box checks. --demo NEW_DIR makes an inspectable practice clip."""
import argparse
import csv
import json
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory

from PIL import Image

SCRIPT = Path(__file__).with_name("frames.py")


def ensure(ok, reason):
    if not ok:
        raise AssertionError(reason)


def make(root, name="pulse.mkv", color="red"):
    # 21 samples, PTS starts at 0.2. Hold #8 until 0.68; one flash across the page seam.
    subprocess.run([
        "ffmpeg", "-v", "error", "-nostdin", "-n", "-f", "lavfi", "-i",
        "color=c=black:s=96x54:r=25", "-frames:v", "21", "-vf",
        f"drawbox=c={color}:t=fill:enable='eq(n,9)',setpts='PTS+5+3*gte(N,9)'",
        "-fps_mode", "passthrough", "-c:v", "ffv1", str(root / name)], check=True)


def run(root, *args, failure=None):
    p = subprocess.run([sys.executable, "-X", "utf8", str(SCRIPT), *map(str, args)],
                       cwd=root, capture_output=True, text=True, encoding="utf-8")
    if failure is None:
        ensure(p.returncode == 0, f"{args}: {p.stderr}")
    else:
        ensure(p.returncode != 0 and failure in p.stderr, f"{args}: expected {failure}, got {p}")
    return p.stdout


def test(root):
    make(root)
    video = "pulse.mkv"
    run(root, "inspect", video)
    export = ("export", video)
    check = ("check", video)
    all_frames = ("--frames", 0, 21)
    run(root, *export, "whole", *all_frames, "--native")
    folder = root / "whole"
    data = json.loads((folder/"frames.json").read_text())
    ensure(data["source"]["time_base"] == "1/1000" and data["pts"][0] == 200
           and data["pts"][8:11] == [520, 680, 720], "Fixture PTS changed")
    flashes = []
    for i in range(21):
        with Image.open(folder/f"f{i:06d}.png") as im:
            r, g, b = im.getpixel((25, 25))
            if r > 200 and g+b < 20:
                flashes.append(i)
            else:
                ensure(max(r, g, b) < 10, "Unexpected background")
    ensure(flashes == [9], "One-frame pulse lost or duplicated")
    with Image.open(folder/"p000009.png") as im:
        ensure(im.getpixel((25, 25))[0] > 200, "Wrong page at boundary")
    run(root, *check, "whole", *all_frames, "--native", "--export-only")
    run(root, *check, "whole", *all_frames, failure="Review incomplete")
    # Only the known artificial fixture gets simulated review data.
    p = folder / "review.csv"
    with p.open(encoding="utf-8-sig", newline="") as f:
        header, *rows = csv.reader(f)

    def write_review():
        with p.open("w", encoding="utf-8-sig", newline="") as f:
            csv.writer(f).writerows([header, *rows])

    for row in rows:
        row[3] = "seen"
    write_review()
    run(root, *check, "whole", *all_frames, failure="Review incomplete")
    for row, note in zip(rows, ["hold #8", "red #9 only", "black #18-20"], strict=True):
        row[4] = note
    write_review()
    run(root, *check, "whole", *all_frames)
    rows[1] = rows[0]
    write_review()
    run(root, *check, "whole", *all_frames, failure="out of order")
    run(root, *export, "held", "--time", "0.60", "0.72")
    held = json.loads((root/"held"/"frames.json").read_text())
    ensure(held["pts"] == [520, 680], "Lost hold or wrong exclusive end")
    run(root, *export, "held", "--frames", 8, 9, failure="INCOMPLETE")
    run(root, *export, "left", "--frames", 0, 9)
    run(root, *export, "right", "--frames", 10, 21)
    for groups in [("left",), ("right",), ("left", "right")]:
        run(root, *check, *groups, *all_frames, "--export-only", failure="missing frames")
    run(root, *check, "left", "held", "right", *all_frames, "--export-only")
    run(root, *check, "left", "--frames", 0, 9, "--native", failure="Native images unavailable")
    make(root, "other.mkv", "blue")
    run(root, "check", "other.mkv", "held", "--frames", 8, 10, failure="Source or timestamp")
    (root/"held"/"p000008.png").write_bytes(b"changed")
    run(root, *check, "held", "--frames", 8, 10, "--export-only", failure="Image changed")
    (root/"unreadable.mp4").write_bytes(b"bad")
    run(root, "inspect", "unreadable.mp4", failure="Decode problem")
    print("PASS: single-frame pulse, page boundary, holds, nonzero/VFR PTS, coverage, "
          "review, overwrite, source identity, image integrity and decoder failure.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--demo", type=Path)
    args = parser.parse_args()
    if args.demo:
        args.demo.mkdir(parents=True, exist_ok=False)
        make(args.demo)
        print(args.demo / "pulse.mkv")
    else:
        with TemporaryDirectory() as temp:
            test(Path(temp))
