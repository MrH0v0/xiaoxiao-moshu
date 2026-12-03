"""Rebuild with Python, PySide6 and Pillow. Run from any directory."""
import io
import json
from pathlib import Path

from PIL import Image, ImageFilter
from PySide6.QtCore import QByteArray, QBuffer, QIODevice
from PySide6.QtGui import QImage, QPainter
from PySide6.QtSvg import QSvgRenderer

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
ASSETS = ROOT / "src/main/resources/assets/cleavetime"
JAVA = ROOT / "src/main/java/dev/cleavetime/client/RitualMarks.java"
PNG = ASSETS / "textures/effect/ritual_marks.png"
PREFIXES = {"A1": ["anchor"], "A2": ["domain"], "B": ["ready"], "C": ["past"],
            "D1": ["release", "restore"], "D2": ["cancel"]}
NUMBERS = ["1", "2", "3", "4", "5", "6", "7", "8", "10", "15", "20"]


def read(path):
    return json.loads(path.read_text(encoding="utf-8"))


version = read(ASSETS / "runes/foundation.json")["version"]
edition = read(HERE / "editions" / f"{version}.json")
covenant = edition["covenant"]
strokes = edition["strokes"]
runes = {item["id"]: item for item in edition["foundation"]["runes"]}
nodes = next(spell["nodes"] for spell in edition["spells"]["spells"] if spell["id"] == "rewind")


def paths(ds):
    return "".join(f'<path d="{d}"/>' for d in ds)


def seal(name):
    # Identical slot transforms, widths, joins and two-part offset to signs.mjs.
    parts = runes[name]["parts"]
    offset = strokes["twoPartOffsetY"] if len(parts) == 2 else 0
    elements = []
    for pos, primitive in zip(("body", "heart", "foot"), parts, strict=False):
        transform = " ".join(map(str, strokes["layouts"][pos]))
        weight = strokes["weights"][pos]
        elements.append(f'<g transform="matrix({transform})" stroke-width="{weight}">'
                        + paths(strokes["masters"][primitive]["paths"]) + '</g>')
    assert 2 <= len(parts) <= 3
    return (f'<g transform="scale(.49)"><g transform="translate(0 {offset})" '
            'stroke-linecap="square" stroke-linejoin="miter" stroke-miterlimit="3">'
            + "".join(elements) + '</g></g>')


def row(key):
    pieces = []
    x = 0

    def add(body, advance, y=4):
        nonlocal x
        pieces.append(f'<g transform="translate({x} {y})">{body}</g>')
        x += advance

    if key in PREFIXES:
        for name in PREFIXES[key]:
            assert any(n["rune"] == name and key in n["clauses"] for n in nodes)
            add(seal(name), 33, 0)
        x += 5
        add('<g fill="#fff" stroke="none"><circle cx="5" cy="9" r="1.65"/>'
            '<circle cx="5" cy="15" r="1.65"/></g><path d="M11 16l6-8"/>', 21)
        words = covenant["clauses"][key]
    else:
        words = ["D" + digit for digit in key]
    for word in words:
        add(paths(covenant["glyphs"][word]["paths"]), 24)
    if key in PREFIXES:
        add('<path d="M10 6v12"/>', 16)
    return render_tile(pieces, x, (255, 240, 202))


def render_tile(pieces, x, face_color, keep_origin=False):
    svg = (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {x} 36">'
           '<g fill="none" stroke="white" stroke-width="1.9" stroke-linejoin="round" '
           'stroke-linecap="round">' + "".join(pieces) + '</g></svg>')
    renderer = QSvgRenderer(QByteArray(svg.encode()))
    assert renderer.isValid()
    image = QImage(x * 8, 36 * 8, QImage.Format.Format_ARGB32_Premultiplied)
    image.fill(0)
    painter = QPainter(image)
    renderer.render(painter)
    painter.end()
    buffer = QBuffer()
    buffer.open(QIODevice.OpenModeFlag.WriteOnly)
    assert image.save(buffer, "PNG")
    mask = Image.open(io.BytesIO(bytes(buffer.data()))).convert("RGBA").getchannel("A")
    mask = mask.resize((x * 3, 108), Image.Resampling.LANCZOS)
    # Dark enamel follows individual cuts to preserve contrast over bright brass.
    base = Image.new("RGBA", mask.size, (43, 33, 53))
    base.putalpha(mask.filter(ImageFilter.MaxFilter(7)))
    face = Image.new("RGBA", mask.size, face_color)
    face.putalpha(mask)
    base.alpha_composite(face)
    assert mask.histogram()[255] > 10
    cropped = base if keep_origin else base.crop(base.getbbox())
    tile = Image.new("RGBA", (cropped.width + 8, cropped.height + 8))
    tile.paste(cropped, (4, 4))
    return tile


def slash_marks():
    # The cut is written in two beats. Read the original glyphs in their sealed order.
    words = covenant["clauses"]["E"]
    assert words == ["TRACE", "PATH", "THEN", "CUT"]
    cleave_nodes = next(s["nodes"] for s in edition["spells"]["spells"] if s["id"] == "cleave")
    entries = {}
    for key, name in (("TRACE", "trace"), ("FOLLOW", "cleave")):
        assert any(n["rune"] == name and "E" in n["clauses"] for n in cleave_nodes)
        entries[key] = render_tile([seal(name)], 32, (255, 255, 255))
    for key, pair in (("E_FIRST", words[:2]), ("E_SECOND", words[2:])):
        pieces = [f'<g transform="translate({24*i} 4)">{paths(covenant["glyphs"][w]["paths"])}</g>'
                  for i, w in enumerate(pair)]
        entries[key] = render_tile(pieces, 48, (255, 255, 255))
    # Keep both wedges in the same coordinate system so they form the original
    # severing sign at contact, then let the two pieces recoil separately.
    wedge_a, wedge_b = strokes["masters"]["part"]["paths"]
    for key, contours in (("FLOW", strokes["masters"]["flow"]["paths"]),
                          ("WEDGE_A", [wedge_a]), ("WEDGE_B", [wedge_b])):
        source = '<g transform="translate(1 2) scale(.5)" stroke-width="3.8" stroke-linecap="square">' + paths(contours) + '</g>'
        entries[key] = render_tile([source], 34, (255, 255, 255), keep_origin=key.startswith("WEDGE"))

    width, height = 512, 256
    atlas = Image.new("RGBA", (width, height))
    x = y = row_height = 0
    cases = []
    fields = []
    for key, tile in entries.items():
        if x + tile.width > width:
            x, y, row_height = 0, y + row_height + 4, 0
        right, bottom = x + tile.width, y + tile.height
        assert bottom <= height and not atlas.crop((x, y, right, bottom)).getbbox()
        atlas.paste(tile, (x, y))
        fields.append(f'    private static final RitualMarks.Mark {key} = new RitualMarks.Mark('
                      f'{x/width}F, {y/height}F, {right/width}F, {bottom/height}F, {tile.width}.0 / {tile.height});')
        cases.append(f'            case "{key}" -> {key};')
        x, row_height = right + 4, max(row_height, tile.height)
    atlas.save(PNG.with_name("slash_marks.png"), optimize=True)
    JAVA.with_name("SlashMarks.java").write_text(
        'package dev.cleavetime.client;\n\n// Generated by concepts/rune-foundation/build-ritual-marks.py.\n'
        'final class SlashMarks {\n' + '\n'.join(fields)
        + '\n\n    static RitualMarks.Mark get(String key) {\n        return switch (key) {\n' + '\n'.join(cases)
        + '\n            default -> throw new IllegalArgumentException("Unknown slash mark " + key);\n'
          '        };\n    }\n\n    private SlashMarks() {}\n}\n', encoding='utf-8')


def main():
    tiles = {key: row(key) for key in [*PREFIXES, *NUMBERS]}
    assert len(tiles) == 17
    atlas = Image.new("RGBA", (1024, 1024))
    x = y = height = 0
    entries = []
    for key, tile in tiles.items():
        if x + tile.width > atlas.width:
            x, y, height = 0, y + height + 8, 0
        right, bottom = x + tile.width, y + tile.height
        assert bottom <= atlas.height and not atlas.crop((x, y, right, bottom)).getbbox()
        atlas.paste(tile, (x, y))
        entries.append((key, x, y, right, bottom))
        x, height = right + 8, max(height, tile.height)
    used = max(entry[-1] for entry in entries)
    atlas = atlas.crop((0, 0, atlas.width, 1 << (used - 1).bit_length()))
    PNG.parent.mkdir(parents=True, exist_ok=True)
    atlas.save(PNG, optimize=True)
    fields = []
    lookup = []
    with Image.open(PNG) as disk:
        for key, x, y, right, bottom in entries:
            tile = tiles[key]
            assert disk.crop((x, y, right, bottom)).tobytes() == tile.tobytes()
            assert tile.getbbox() == (4, 4, tile.width - 4, tile.height - 4)
            field = "MARK_" + key
            uv = (x / atlas.width, y / atlas.height, right / atlas.width, bottom / atlas.height)
            coords = ", ".join(f"{value}F" for value in uv)
            fields.append(f"    private static final Mark {field} = new Mark("
                          f"{coords}, {tile.width}.0 / {tile.height});")
            lookup.append(f'            case "{key}" -> {field};')
    JAVA.write_text("""package dev.cleavetime.client;

// Generated by concepts/rune-foundation/build-ritual-marks.py.
final class RitualMarks {
    record Mark(float u0, float v0, float u1, float v1, double aspect) {}

""" + "\n".join(fields) + """

    static Mark get(String key) {
        return switch (key) {
""" + "\n".join(lookup) + "\n" + """            default -> throw new IllegalArgumentException("Unknown ritual mark " + key);
        };
    }

    private RitualMarks() {}
}
""", encoding="utf-8")
    print(f"{atlas.size}: {', '.join(tiles)}")


if __name__ == "__main__":
    main()
    slash_marks()
