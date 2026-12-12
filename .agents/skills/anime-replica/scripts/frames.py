"""Native-frame pages for a local clip. Requires Python 3.10+, Pillow, ffmpeg and ffprobe."""
import argparse
import bisect
import csv
from fractions import Fraction
import hashlib
import json
from pathlib import Path
import re
from statistics import median
import subprocess
import sys
import tempfile

from PIL import Image, ImageDraw, ImageFont

GAP = 4
CAPTION_H = 24
CSV_HEADER = ["page", "first", "last", "state", "observation"]


def require(test, message):
    if not test:
        raise ValueError(message)


def digest(file):
    h = hashlib.sha256()
    with file.open("rb") as f:
        for part in iter(lambda: f.read(1 << 20), b""):
            h.update(part)
    return h.hexdigest()


def is_identity_displaymatrix(matrix_text):
    rows = []
    for line in str(matrix_text).splitlines():
        m = re.match(r"^\s*\d+:\s*(-?\d+)\s+(-?\d+)\s+(-?\d+)\s*$", line)
        if m:
            rows.append(tuple(int(x) for x in m.groups()))
    if len(rows) != 3:
        return False
    return (rows[0] == (65536, 0, 0)
            and rows[1] == (0, 65536, 0)
            and rows[2][2] == 1073741824)


def load_caption_font():
    try:
        return ImageFont.load_default(size=14)
    except TypeError:
        return ImageFont.load_default()


def probe(src):
    p = subprocess.run(
        ["ffprobe", "-v", "error", "-protocol_whitelist", "file", "-select_streams", "V:0",
         "-show_frames", "-show_streams", "-show_entries",
         "frame=pts,duration,pkt_duration,width,height:"
         "stream=index,time_base,sample_aspect_ratio,field_order:"
         "stream_side_data=side_data_type,rotation,displaymatrix:"
         "stream_tags=rotate", "-of", "json", str(src)],
        capture_output=True, text=True, encoding="utf-8", errors="replace")
    require(p.returncode == 0 and not p.stderr.strip(), f"Decode problem: {p.stderr[-600:]}")
    data = json.loads(p.stdout)
    frames = data.get("frames", [])
    require(frames, "No moving-picture stream")
    stream = data["streams"][0]
    side_data = stream.get("side_data_list", [])
    has_transform = any(
        s.get("rotation", 0)
        or ("displaymatrix" in s and not is_identity_displaymatrix(s["displaymatrix"]))
        for s in side_data
    )
    rotate_tag = (stream.get("tags") or {}).get("rotate")
    if rotate_tag is not None:
        try:
            has_transform = has_transform or (abs(float(rotate_tag)) % 360 != 0)
        except ValueError:
            has_transform = True
    require(not has_transform
            and stream.get("sample_aspect_ratio", "1:1") in ("1:1", "0:1", "N/A"),
            "Rotation, flip/display matrix, or non-square pixels. "
            "Make a documented display-correct copy retaining PTS.")
    field_order = stream.get("field_order")
    require(field_order in (None, "", "unknown", "progressive"),
            f"Interlaced video (field_order={field_order}). "
            "Make a documented deinterlaced copy retaining PTS.")
    size = [frames[0]["width"], frames[0]["height"]]
    pts = []
    for i, f in enumerate(frames):
        require([f["width"], f["height"]] == size, f"Frame {i} changed dimensions")
        require("pts" in f and (not pts or int(f["pts"]) > pts[-1]),
                f"Missing or non-increasing PTS at frame {i}. Do not infer time from FPS.")
        pts.append(int(f["pts"]))
    last = frames[-1]
    info = dict(sha256=digest(src), stream=stream["index"], time_base=stream["time_base"],
                size=size, total=len(pts), first_pts=pts[0], last_pts=pts[-1],
                last_duration=int(last.get("duration", last.get("pkt_duration", 0))))
    return info, pts


def interval(args, info, pts):
    if args.frames:
        a, b = args.frames
    else:
        unit = Fraction(info["time_base"])
        t, u = (Fraction(x) / unit for x in args.time)
        require(pts[0] <= t < u <= pts[-1] + info["last_duration"],
                "Time outside known frame exposures. Inspect the source or use --frames.")
        # Include the still-displayed frame when the window opens between timestamps.
        a, b = bisect.bisect_right(pts, t) - 1, bisect.bisect_left(pts, u)
    require(0 <= a < b <= len(pts), f"Need 0 <= start < end <= {len(pts)}")
    return a, b


def describe(info, pts, a, b):
    unit = Fraction(info["time_base"])
    print(f"#{a}..#{b-1} inclusive, {b-a} frames, first/last PTS "
          f"{float(pts[a]*unit):.6f}/{float(pts[b-1]*unit):.6f} s")
    if len(pts) > 1:
        usual = median(y - x for x, y in zip(pts, pts[1:]))
        odd = [i for i in range(max(1, a), min(b + 1, len(pts)))
               if not 0.65 * usual <= pts[i] - pts[i - 1] <= 1.5 * usual]
        print(f"Unusual intervals before frames: {odd[:20]} ({len(odd)} total). "
              "Check holds, variable rate and edits in the source.")


def export(args, info, pts, a, b):
    out = args.out
    out.mkdir(parents=True, exist_ok=False)
    trace = ""
    try:
        w, h = info["size"]
        scale = min(1, 320 / w, 240 / h)
        thumb = (max(1, round(w * scale)), max(1, round(h * scale)))
        size = (w, h) if args.native else thumb
        vf = f"trim=start_frame={a}:end_frame={b},showinfo"
        if size != (w, h):
            vf += f",scale={size[0]}:{size[1]}:flags=lanczos"
        cmd = ["ffmpeg", "-nostdin", "-nostats", "-v", "info", "-xerror", "-copyts",
               "-protocol_whitelist", "file", "-noautorotate", "-i", str(args.source),
               "-map", f"0:{info['stream']}", "-vf", vf, "-fps_mode", "passthrough",
               "-pix_fmt", "rgb24", "-f", "rawvideo", "pipe:1"]
        hashes = {}
        pages = []
        font = load_caption_font()
        pitch = max(210, thumb[0])
        cell_h = thumb[1] + CAPTION_H
        page_w = pitch * 3 + GAP * 2
        page_h = cell_h * 3 + GAP * 2
        unit = Fraction(info["time_base"])
        with tempfile.TemporaryFile() as log, subprocess.Popen(
                cmd, stdout=subprocess.PIPE, stderr=log) as proc:
            try:
                for i in range(a, b):
                    rgb = proc.stdout.read(3 * size[0] * size[1])
                    require(len(rgb) == 3 * size[0] * size[1], f"Short frame #{i}. Export incomplete.")
                    im = Image.frombytes("RGB", size, rgb)
                    if args.native:
                        name = f"f{i:06d}.png"
                        im.save(out / name)
                        hashes[name] = digest(out / name)
                        im = im.resize(thumb, Image.Resampling.LANCZOS)
                    cell = (i - a) % 9
                    if cell == 0:
                        first = i
                        page = Image.new("RGB", (page_w, page_h), "#0a0e16")
                    x = (pitch + GAP) * (cell % 3)
                    y = (cell_h + GAP) * (cell // 3)
                    draw = ImageDraw.Draw(page)
                    draw.rectangle((x, y, x + pitch - 1, y + cell_h - 1), fill="#151c29")
                    page.paste(im, (x, y))
                    draw.text((x + 6, y + thumb[1] + 4),
                              f"#{i}   {float(pts[i]*unit):.6f} s", fill="#ffdf99", font=font)
                    if cell == 8 or i == b - 1:
                        name = f"p{first:06d}.png"
                        page.save(out / name)
                        hashes[name] = digest(out / name)
                        pages.append([name, first, i, "pending", ""])
                require(not proc.stdout.read(1) and proc.wait() == 0,
                        "Decoder failed or output extra frames")
            finally:
                if proc.poll() is None:
                    proc.kill()
                log.seek(0)
                trace = log.read().decode("utf-8", errors="replace")
                if sys.exc_info()[0]:
                    print(trace[-600:], file=sys.stderr)
        pairs = re.findall(r"Parsed_showinfo_\d+[^\n]*?\bn:\s*(\d+)\s+pts:\s*(-?\d+)", trace)
        bases = re.findall(r"config in time_base:\s*(\d+/\d+)", trace)
        require(bases and all(Fraction(x) == unit for x in bases)
                and [(int(k), int(v)) for k, v in pairs] == list(enumerate(pts[a:b])),
                "ffmpeg frame sequence disagrees with ffprobe. Export incomplete.")
        with (out / "review.csv").open("w", encoding="utf-8-sig", newline="") as f:
            wr = csv.writer(f)
            wr.writerow(CSV_HEADER)
            wr.writerows(pages)
        manifest = dict(source=info, start=a, end=b, pts=pts[a:b], native=args.native, files=hashes)
        (out / "frames.json").write_text(json.dumps(manifest, indent=2), encoding="utf-8")
        print(f"EXPORTED {b-a} frames; review pending for {len(pages)} pages.")
    except BaseException as err:
        note = f"INCOMPLETE: {err}\n"
        if trace:
            note += "\n--- ffmpeg stderr tail ---\n" + trace[-1200:] + "\n"
        try:
            (out / "INCOMPLETE.txt").write_text(note, encoding="utf-8")
        except OSError:
            pass
        raise


def check(args, info, pts, a, b):
    covered, pending = set(), []
    for folder in args.dirs:
        manifest = json.loads((folder / "frames.json").read_text("utf-8"))
        l, r = manifest["start"], manifest["end"]
        require(manifest["source"] == info and 0 <= l < r <= len(pts)
                and manifest["pts"] == pts[l:r], f"Source or timestamp mismatch in {folder}")
        require(not args.native or manifest["native"], f"Native images unavailable in {folder}")
        with (folder / "review.csv").open(encoding="utf-8-sig", newline="") as f:
            reader = csv.DictReader(f)
            require(reader.fieldnames == CSV_HEADER, f"Unexpected review.csv header in {folder}")
            rows = list(reader)
        require(len(rows) == (r - l + 8) // 9, f"Missing or extra review rows in {folder}")
        files = []
        for i, row in zip(range(l, r, 9), rows):
            require(None not in row and all(v is not None for v in row.values()),
                    f"Malformed CSV row in {folder}/review.csv (quote commas inside observation)")
            page = f"p{i:06d}.png"
            last = min(i + 8, r - 1)
            require((row["page"], int(row["first"]), int(row["last"])) == (page, i, last),
                    f"Review range out of order at {page}")
            require(row["state"] in ("pending", "seen"),
                    f"Invalid review state {row['state']!r} at {page} (expected 'pending' or 'seen')")
            files.append(page)
            if i < b and last >= a:
                if row["state"] != "seen" or not row["observation"].strip():
                    pending.append(str(folder / page))
        if manifest["native"]:
            files.extend(f"f{i:06d}.png" for i in range(l, r))
        require(set(files) == set(manifest["files"]), f"Manifest incomplete in {folder}")
        for name in files:
            require(digest(folder / name) == manifest["files"][name], f"Image changed: {folder/name}")
        covered.update(range(max(a, l), min(b, r)))
    missing = sorted(set(range(a, b)) - covered)
    require(not missing, f"{len(missing)} missing frames, starting with {missing[:10]}")
    print(f"EXPORTED {len(covered)}/{b-a}; pending review pages: {len(pending)}.")
    if not args.export_only:
        require(not pending, f"Review incomplete. First pages: {pending[:3]}")
        print("REVIEW RECORDED (self-reported, not proof of observation).")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="op", required=True)
    for op in ("inspect", "export", "check"):
        cmd = sub.add_parser(op)
        cmd.add_argument("source", type=Path)
        if op == "inspect":
            continue
        span = cmd.add_mutually_exclusive_group(required=True)
        span.add_argument("--frames", type=int, nargs=2, help="[first, end) in decoded display order")
        span.add_argument("--time", nargs=2, help="[start, end) in original PTS seconds")
        cmd.add_argument("--native", action="store_true", help="also save/require original-size RGB PNGs")
        if op == "export":
            cmd.add_argument("out", type=Path, help="new directory")
        else:
            cmd.add_argument("dirs", type=Path, nargs="+")
            cmd.add_argument("--export-only", action="store_true")
    args = parser.parse_args()
    args.source = args.source.resolve(strict=True)
    info, pts = probe(args.source)
    if args.op == "inspect":
        print(json.dumps(info, indent=2))
        describe(info, pts, 0, len(pts))
        return
    a, b = interval(args, info, pts)
    describe(info, pts, a, b)
    (export if args.op == "export" else check)(args, info, pts, a, b)


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError, KeyError, TypeError, ZeroDivisionError) as err:
        sys.exit(f"INCOMPLETE: {err}")
