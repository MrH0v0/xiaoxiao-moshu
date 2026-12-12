"""Bake adjacent slices of a periodic volume into one bilinearly filtered RG texture."""
from pathlib import Path

import numpy as np
from PIL import Image

pixels = np.random.default_rng(158042).integers(0, 256, (128, 128), dtype=np.uint8)
next_slice = np.roll(pixels, (-17, -37), axis=(0, 1))
dest = Path(__file__).resolve().parents[2] / "src/main/resources/assets/cleavetime/textures/effect/ea_cloud_noise.png"
dest.parent.mkdir(exist_ok=True, parents=True)
Image.fromarray(np.stack((pixels, next_slice, pixels), axis=2)).save(dest)
