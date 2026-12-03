"""Build the two sword inscriptions from the same sealed masters as the rewind ritual."""
import runpy
from pathlib import Path

from PIL import Image

base = runpy.run_path(str(Path(__file__).with_name("build-ritual-marks.py")))
covenant = base["covenant"]
hold, release = covenant["clauses"]["B"], covenant["clauses"]["D1"]
assert hold == ["HOLD", "D8", "SECOND", "THEN", "READY"]
assert release == ["READY", "AND", "RELEASE", "THEN", "RESTORE"]
rows = [
    (["ready"], [hold[0], "D2", *hold[2:]]),
    (["ready"], [hold[0], "D3", *hold[2:]]),
    (["release", "cleave"], [*release[:-1], "CUT"]),
]
atlas = Image.new("RGBA", (512, 256))
for index, (runes, words) in enumerate(rows):
    pieces = []
    x = 0
    for rune in runes:
        pieces.append(f'<g transform="translate({x} 0)">{base["seal"](rune)}</g>')
        x += 32
    pieces.append(f'<g transform="translate({x} 5)" fill="white" stroke="none">'
                  '<circle cx="3" cy="8" r="1.5"/><circle cx="3" cy="14" r="1.5"/></g>')
    pieces.append(f'<path d="M{x+7} 19l6-8"/>')
    x += 17
    for word in words:
        paths = base["paths"](covenant["glyphs"][word]["paths"])
        pieces.append(f'<g transform="translate({x} 4)">{paths}</g>')
        x += 24
    pieces.append(f'<path d="M{x+4} 10v12"/>')
    tile = base["render_tile"](pieces, x+12, (255, 255, 255))
    tile.thumbnail((504, 60), Image.Resampling.LANCZOS)
    atlas.paste(tile, ((512-tile.width)//2, index*64+(64-tile.height)//2))
atlas.save(base["ASSETS"] / "textures/effect/sword_words.png", optimize=True)
