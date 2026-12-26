"""Compare the 24 Vault icons in two full-screen creative inventory captures (requires Pillow)."""
import argparse
import json
from pathlib import Path

from PIL import Image


def icons(path, scale):
    with Image.open(path) as image:
        rgb = image.convert("RGB")
    # Vanilla's 195 x 136 creative inventory. Exclude slot borders and the tab icon.
    width, height = rgb.size
    left = ((width + scale - 1) // scale - 195) // 2
    top = ((height + scale - 1) // scale - 136) // 2
    if left < 0 or top < 0:
        raise ValueError("Image is too small for this GUI scale")
    for index in range(24):
        x = (left + 9 + index % 9 * 18) * scale
        y = (top + 18 + index // 9 * 18) * scale
        yield [rgb.getpixel((x + dx, y + dy)) for dy in range(16 * scale) for dx in range(16 * scale)]


def compare(reference, candidate, scale):
    with Image.open(reference) as a, Image.open(candidate) as b:
        if a.size != b.size:
            raise ValueError("Use the same resolution and GUI scale for both screenshots")
    if scale < 1:
        raise ValueError("GUI scale must be positive")
    slots = []
    for index, (a, b) in enumerate(zip(icons(reference, scale), icons(candidate, scale), strict=True), 1):
        # Slots are neutral gray. Use the union so missing or shifted edges count.
        def foreground(pixels):
            return {i for i, color in enumerate(pixels) if max(color) - min(color) > 9}

        left, right = foreground(a), foreground(b)
        if not left or not right:
            raise ValueError(f"Empty or unrecognised icon in slot {index}")
        mask = left | right
        error = sum(abs(c - d) for i in mask for c, d in zip(a[i], b[i]))
        slots.append({"slot": index, "pixels": len(mask), "difference": error / (3 * len(mask))})
    mean = sum(s["pixels"] * s["difference"] for s in slots) / sum(s["pixels"] for s in slots)
    return {"mean": mean, "worst": max(slots, key=lambda s: s["difference"]), "slots": slots}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("reference", type=Path)
    parser.add_argument("candidate", type=Path)
    parser.add_argument("--scale", type=int, default=3, help="Minecraft GUI scale")
    parser.add_argument("--max-delta", type=float, help="fail if any slot exceeds this mean absolute RGB difference")
    args = parser.parse_args()
    report = compare(args.reference, args.candidate, args.scale)
    print(json.dumps(report, indent=2))
    return int(args.max_delta is not None and report["worst"]["difference"] > args.max_delta)


if __name__ == "__main__":
    raise SystemExit(main())
