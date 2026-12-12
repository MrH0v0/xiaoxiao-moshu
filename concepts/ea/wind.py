"""Build the two sharp, tapering pressure filaments pulled into Ea's blade grooves."""
from pathlib import Path

import numpy as np
from PIL import Image


def render():
    y, x = np.mgrid[0:96, 0:384]
    u, v = (x + .5) / 384, (y + .5) / 96
    phase = 2 * np.pi * u
    fold = .44 + .085 * np.sin(phase) + .025 * np.sin(phase * 3)
    edge = np.abs(v - fold)
    ridge = np.clip(1 - edge / .092, 0, 1)
    bevel = np.clip(1 - np.abs(v - fold - .115) / .17, 0, 1)
    secondary = np.clip(1 - np.abs(v - .70 - .065 * np.sin(phase + 1.8)) / .031, 0, 1)
    taper = .24 + .76 * (.5 + .5 * np.cos(phase - .76)) ** .6
    light = np.clip(.98 * ridge + .54 * secondary + .12 * bevel, 0, 1)
    r = np.interp(light, [0, .35, .7, 1], [104, 200, 249, 255])
    g = np.interp(light, [0, .35, .7, 1], [30, 48, 102, 217])
    b = np.interp(light, [0, .35, .7, 1], [50, 60, 79, 185])
    a = 255 * taper * np.clip(.86 * ridge + .19 * bevel + .52 * secondary, 0, 1)
    image = Image.fromarray(np.uint8(np.stack([r, g, b, a], axis=2)))
    root = Path(__file__).resolve().parents[2]
    image.save(root / "src/main/resources/assets/cleavetime/textures/effect/ea_wind.png")


if __name__ == "__main__":
    render()
