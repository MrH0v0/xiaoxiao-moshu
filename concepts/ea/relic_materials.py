"""Bake the four continuous local-UV material strips of EA's solid mesh."""
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

rng = np.random.default_rng(74217)
w, h = 128, 512
y, x = np.mgrid[0:h, 0:w]
def noise(cell):
    nums = rng.integers(0, 256, (max(2,h//cell), max(2,w//cell)), np.uint8)
    return np.asarray(Image.fromarray(nums).resize((w,h),Image.Resampling.BICUBIC),float)/255-.5

grain = rng.normal(0,1,(h,w))
brush = np.sin(.83*x + .28*np.sin(y/24)) + .45*np.sin(2.13*x + y/110)
broad = noise(34)
stone = 200 + 40*broad + 28*noise(12) + 16*noise(4) + 4*grain
gold = 225 + 16*broad + 5.3*brush + 3*grain
enamel = 228 + 22*noise(22) + 8*noise(8) + 2*grain
fire = 239 + 10*np.sin(.16*y + x*.061) + 7*noise(14)
def layer(v, rgb):
    return Image.fromarray(np.uint8(np.clip(v[:,:,None]*np.array(rgb),0,255)))
metal = layer(gold,(1,.988,.955))
mark = ImageDraw.Draw(metal)
for _ in range(95):
    a,b = int(rng.integers(w)),int(rng.integers(h))
    shade = int(rng.integers(174,212))
    mark.line((a,b,a+int(rng.integers(-1,2)),b+int(rng.integers(2,22))),fill=(shade,shade-3,shade-8))
rock = layer(stone,(.982,.991,1))
mark = ImageDraw.Draw(rock)
for _ in range(37):
    a,b = int(rng.integers(w)),int(rng.integers(h))
    dx = int(rng.choice([-1,1]))
    for _ in range(int(rng.integers(2,6))):
        end = a+int(rng.integers(1,5))*dx,b+int(rng.integers(2,7))
        mark.line((a,b,*end),fill=(157,160,166))
        a,b=end
atlas = Image.new('RGB',(4*w,h))
for i,im in enumerate((metal,layer(enamel,(.958,.997,1)),rock,layer(fire,(1,1,1)))):
    atlas.paste(im,(i*w,0))
atlas.save(Path(__file__).resolve().parents[2] / 'src/main/resources/assets/cleavetime/textures/item/ea_materials.png')
