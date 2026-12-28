"""Original moon and rising water for the spell wheel."""
import math
from pathlib import Path

from PIL import Image, ImageDraw

OUT = Path(__file__).resolve().parents[1] / "src/main/resources/assets/cleavetime/textures/gui/mind"
S = 4
TAU = math.tau


def bubble(frame):
    selected = frame >= 16
    t = TAU * (frame / 16 if not selected else (frame - 16) / 24)
    image = Image.new("RGBA", (64*S, 64*S))
    pen = ImageDraw.Draw(image)
    def circle(x, y, r, color):
        pen.ellipse(tuple(v*S for v in (x-r, y-r, x+r, y+r)), fill=color)
    def path(points, width, color):
        pen.line([(round(x*S), round(y*S)) for x,y in points], fill=color, width=round(width*S), joint="curve")
    r = (18.5 if selected else 16.5) + .38*math.sin(t)
    for i in range(8,0,-1):
        circle(32,32,r+i*.85,(66,205,255,int((9-i)**1.9)))
    for size,tint in [(r,"#faffee"),(r-.8,"#328ec6"),(r-1.5,"#102e59"),(r-2.2,"#153764")]:
        circle(32,32,size,tint)
    y=29+math.sin(t)*.75
    circle(30,y,9.3,"#ffe197")
    circle(30.5,y-.5,8.65,"#fffadc")
    circle(34.3,y-3.1,8.7,"#153764")
    for i,(x,dy) in enumerate([(38,-1),(34,2),(42,3),(24,-7)]):
        a=1.6+.52*math.sin(t+i)
        path([(x,y+dy-a),(x,y+dy+a)],.8,"#fff7df")
        path([(x-a*.72,y+dy),(x+a*.72,y+dy)],.85,"#f4ffff")
    for row,tint in enumerate(["#1f8bbc","#47deed","#befdff"]):
        curve=[(x,38+row*1.8+1.25*math.sin(x*.31+t+row*.55)) for x in range(20+row*2,45-row*2)]
        path(curve,2.4-row*.42,tint)
    for i in range(3):
        path([(28+i,42.8+i*1.35),(34-i,42.8+i*1.35)],.73,"#ffecb3")
    if selected:
        for j in (0,math.pi):
            trail=[(32+22*math.cos(t+j+k*.05),32+22*math.sin(t+j+k*.05)) for k in range(22)]
            path(trail,1,"#74dfff")
            x,z=trail[-1]
            circle(x,z,1.75,"#fff4aa")
    return image.resize((64,64),Image.Resampling.LANCZOS)


def stream(frame):
    w,h=132,72
    im=Image.new("RGBA",(w*S,h*S))
    d=ImageDraw.Draw(im)
    for j in range(4):
        pts=[]
        for i in range(103):
            u=i/102
            y=15+42*u+math.sin(math.pi*u)*(7*math.sin(u*6.3+frame*TAU/16+j*.5)-j*1.35)
            pts.append((S*(i+15),round(y*S)))
        d.line(pts,(118,241,255,80),width=S*2)
        d.line(pts,(211,250,255,220),width=2)
        x,y=pts[(frame*6+j*26)%102]
        d.ellipse((x-5,y-5,x+5,y+5),fill="#fff9ce")
    return im.resize((w,h),Image.Resampling.LANCZOS)


def atlas(name,draw,n):
    w,h=draw(0).size
    page=Image.new("RGBA",(w*n,h*n))
    for i in range(n*n):
        page.paste(draw(i),(w*(i%n),h*(i//n)))
    page.save(OUT/f"{name}_moon.png",optimize=True)


if __name__ == "__main__":
    atlas("bubble",bubble,8)
    atlas("stream",stream,4)
